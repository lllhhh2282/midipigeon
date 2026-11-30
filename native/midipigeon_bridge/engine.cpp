// Copyright (C) 2026 GeekPigeon
// MIDIPigeon native engine implementation (W-native).
#include "engine.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstring>

#include <android/log.h>
#include <vorbis/vorbisenc.h>

#define LOG_TAG "Midipigeon"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace mp {

namespace {
constexpr double kPi = 3.14159265358979323846;
constexpr float kSynthGain = 1.2f;   // must match across live/export synths
constexpr int kOfflineBlock = 128;   // ~3 ms dispatch granularity for exports
}

const double Engine::kEqFreqs[kEqBands] = {32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};

void Biquad::setPeaking(double freqHz, double q, double gainDb, double sampleRate) {
    const double A = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi * freqHz / sampleRate;
    const double alpha = std::sin(w0) / (2.0 * q);
    const double cw = std::cos(w0);
    const double b0 = 1.0 + alpha * A;
    const double b1 = -2.0 * cw;
    const double b2 = 1.0 - alpha * A;
    const double a0 = 1.0 + alpha / A;
    const double a1 = -2.0 * cw;
    const double a2 = 1.0 - alpha / A;
    this->b0 = b0 / a0;
    this->b1 = b1 / a0;
    this->b2 = b2 / a0;
    this->a1 = a1 / a0;
    this->a2 = a2 / a0;
    resetState();
}

PcmRing::PcmRing(size_t capacityFrames) : cap_(capacityFrames) {
    buf_.resize(cap_ * 2);
}

size_t PcmRing::write(const float* interleaved, size_t frames) {
    const size_t rd = rd_.load(std::memory_order_acquire);
    size_t wr = wr_.load(std::memory_order_relaxed);
    if (frames > cap_) {  // never accept more than capacity
        interleaved += (frames - cap_) * 2;
        frames = cap_;
    }
    if (frames > cap_ - (wr - rd)) {  // overflow: drop oldest
        rd_.store(wr + frames - cap_, std::memory_order_release);
    }
    for (size_t i = 0; i < frames * 2; ++i) {
        buf_[(wr * 2 + i) % (cap_ * 2)] = interleaved[i];
    }
    wr_.store(wr + frames, std::memory_order_release);
    return frames;
}

size_t PcmRing::read(float* out, size_t maxFrames) {
    const size_t wr = wr_.load(std::memory_order_acquire);
    const size_t rd = rd_.load(std::memory_order_relaxed);
    const size_t n = std::min(maxFrames, wr - rd);
    for (size_t i = 0; i < n * 2; ++i) {
        out[i] = buf_[(rd * 2 + i) % (cap_ * 2)];
    }
    rd_.store(rd + n, std::memory_order_release);
    return n;
}

Engine& Engine::instance() {
    static Engine e;
    return e;
}

bool Engine::init() {
    std::lock_guard<std::mutex> lk(m_);
    if (synth_ != nullptr) {
        return true;  // idempotent (contract C)
    }
    for (int ch = 0; ch < 16; ++ch) {
        vol_[ch] = 100;
        pan_[ch] = 64;
        mute_[ch] = 0;
        programOverride_[ch] = -1;
        lastProgram_[ch] = 0;
    }
    for (int b = 0; b < kEqBands; ++b) {
        eqGainDb_[b] = 0.0f;
        eqLeft_[b].setPeaking(kEqFreqs[b], 1.0, 0.0, synthRate_);
        eqRight_[b].setPeaking(kEqFreqs[b], 1.0, 0.0, synthRate_);
    }
    scratchL_.resize(kScratchFrames);
    scratchR_.resize(kScratchFrames);
    ensureSynth(synthRate_);
    if (synth_ == nullptr) {
        LOGE("engine init failed: synth could not be created");
        return false;
    }
    return true;
}

void Engine::ensureSynth(double sampleRate) {
    if (synth_ != nullptr && sampleRate == synthRate_) {
        return;
    }
    if (synth_ != nullptr) {
        delete_fluid_synth(synth_);
        synth_ = nullptr;
    }
    if (settings_ != nullptr) {
        delete_fluid_settings(settings_);
        settings_ = nullptr;
    }
    synthRate_ = sampleRate;
    // EQ biquad coefficients are sample-rate dependent; rebuild them whenever
    // the synth is (re)created at a new rate (first init, stream open, device
    // switch) so bands stay tuned to kEqFreqs.
    for (int b = 0; b < kEqBands; ++b) updateEqBand(b);
    settings_ = new_fluid_settings();
    fluid_settings_setnum(settings_, "synth.sample-rate", sampleRate);
    fluid_settings_setnum(settings_, "synth.gain", kSynthGain);
    synth_ = new_fluid_synth(settings_);
    if (synth_ == nullptr) {
        LOGE("new_fluid_synth failed");
        return;
    }
    sfLoaded_ = false;
    if (!sfPath_.empty()) {
        sfId_ = fluid_synth_sfload(synth_, sfPath_.c_str(), 1);
        sfLoaded_ = sfId_ != FLUID_FAILED;
        if (!sfLoaded_) {
            sfId_ = -1;
            LOGW("sfload failed after rate change: %s", sfPath_.c_str());
        }
    }
    reapplyChannelState();
}

void Engine::reapplyChannelState() {
    for (int ch = 0; ch < 16; ++ch) {
        fluid_synth_cc(synth_, ch, 7, mute_[ch] ? 0 : vol_[ch]);
        fluid_synth_cc(synth_, ch, 10, pan_[ch]);
        fluid_synth_program_change(synth_, ch,
                                   programOverride_[ch] >= 0 ? programOverride_[ch] : lastProgram_[ch]);
    }
    fluid_synth_set_reverb_roomsize(synth_, reverbRoom_);
    fluid_synth_set_reverb_damp(synth_, reverbDamp_);
    fluid_synth_set_reverb_level(synth_, reverbLevel_);
    fluid_synth_set_chorus_nr(synth_, chorusVoices_);
    fluid_synth_set_chorus_level(synth_, chorusLevel_);
}

void Engine::shutdown() {
    {
        std::lock_guard<std::mutex> lk(m_);
        playing_ = false;
    }
    closeStream();
    std::lock_guard<std::mutex> lk(m_);
    if (synth_ != nullptr) {
        delete_fluid_synth(synth_);
        synth_ = nullptr;
    }
    if (settings_ != nullptr) {
        delete_fluid_settings(settings_);
        settings_ = nullptr;
    }
    sfLoaded_ = false;
    events_.clear();
    nextEvent_ = 0;
    songPosMs_ = 0.0;
}

std::string Engine::fluidVersion() {
    return fluid_version_str();
}

bool Engine::loadSoundfont(const std::string& path) {
    std::lock_guard<std::mutex> lk(m_);
    if (synth_ == nullptr && !init()) {
        return false;
    }
    if (sfId_ >= 0) {
        fluid_synth_sfunload(synth_, sfId_, 0);
        sfId_ = -1;
    }
    sfId_ = fluid_synth_sfload(synth_, path.c_str(), 1);
    sfLoaded_ = sfId_ != FLUID_FAILED;
    if (!sfLoaded_) {
        sfId_ = -1;
        LOGW("sfload failed: %s", path.c_str());
    } else {
        sfPath_ = path;
        reapplyChannelState();
    }
    return sfLoaded_;
}

void Engine::unloadSoundfont() {
    std::lock_guard<std::mutex> lk(m_);
    if (synth_ != nullptr && sfId_ >= 0) {
        fluid_synth_sfunload(synth_, sfId_, 0);
    }
    sfId_ = -1;
    sfLoaded_ = false;
    sfPath_.clear();
}

void Engine::submitEvents(std::vector<EngineEvent> events) {
    std::lock_guard<std::mutex> lk(m_);
    std::stable_sort(events.begin(), events.end(),
                     [](const EngineEvent& a, const EngineEvent& b) { return a.absMs < b.absMs; });
    events_ = std::move(events);
    nextEvent_ = 0;
    songPosMs_ = 0.0;
    if (synth_ != nullptr) {
        fluid_synth_all_notes_off(synth_, -1);
        fluid_synth_all_sounds_off(synth_, -1);
        // Reset per-channel performance controllers that LEAK ACROSS SONGS in
        // the synth itself. A file that ends with the hold pedal down (CC64
        // never released — common) would otherwise latch the pedal forever:
        // every later note-off is deferred and voices stack without bound
        // (user-diagnosed: only happens when the song is not the first one
        // played after launch, because a fresh synth starts with a clean state).
        for (int ch = 0; ch < 16; ++ch) {
            fluid_synth_cc(synth_, ch, 64, 0);       // hold pedal off
            fluid_synth_cc(synth_, ch, 66, 0);       // sostenuto off
            fluid_synth_cc(synth_, ch, 67, 0);       // soft pedal off
            fluid_synth_pitch_bend(synth_, ch, 0x2000);  // bend back to center
        }
    }
    std::memset(keyOn_, 0, sizeof(keyOn_));
    std::memset(pedal_, 0, sizeof(pedal_));
}

void Engine::submitLive(std::vector<EngineEvent> events) {
    std::lock_guard<std::mutex> lk(m_);
    if (synth_ == nullptr) return;
    // Live events bypass the sequencer clock entirely (contract C, P4):
    // dispatch immediately in submission order; absMs is ignored and
    // SYSEX falls through dispatchEvent's default case and is dropped.
    for (const EngineEvent& ev : events) {
        dispatchEvent(ev);
    }
}

void Engine::dispatchEvent(const EngineEvent& ev) {
    fluid_synth_t* synth = synth_;
    bool (*keyOn)[128] = keyOn_;
    bool* pedal = pedal_;
    switch (ev.type) {
        case T_NOTE_ON:
            if (ev.p2 == 0) {  // defensive: velocity-0 noteon means noteoff
                fluid_synth_noteoff(synth, ev.channel, ev.p1);
                keyOn[ev.channel][ev.p1] = false;
                break;
            }
            if (keyOn[ev.channel][ev.p1]) {
                // Same-pitch re-noteon while the key is still sounding (hold
                // pedal, overlapped ties): FluidSynth would layer another
                // voice on top, stacking volume without bound. Worse, under
                // the hold pedal a plain noteoff is DEFERRED — so when the
                // pedal is down we hard-kill the channel's voices instead
                // (user-reported: one note stacking forever on God Knows).
                if (pedal[ev.channel]) {
                    fluid_synth_all_sounds_off(synth, ev.channel);
                    std::memset(keyOn[ev.channel], 0, sizeof(keyOn[ev.channel]));
                } else {
                    fluid_synth_noteoff(synth, ev.channel, ev.p1);
                }
            }
            fluid_synth_noteon(synth, ev.channel, ev.p1, ev.p2);
            keyOn[ev.channel][ev.p1] = true;
            break;
        case T_NOTE_OFF:
            fluid_synth_noteoff(synth, ev.channel, ev.p1);
            keyOn[ev.channel][ev.p1] = false;
            break;
        case T_POLY_AFTERTOUCH:
            fluid_synth_key_pressure(synth, ev.channel, ev.p1, ev.p2);
            break;
        case T_CC:
            // vol_/pan_/pedal_/lastProgram_/programOverride_ are member state
            // shared by every chain (they describe the live mixer); the
            // export synth snapshots them at creation time.
            if (ev.p1 == 7) vol_[ev.channel] = ev.p2;
            if (ev.p1 == 10) pan_[ev.channel] = ev.p2;
            if (ev.p1 == 64) pedal[ev.channel] = ev.p2 >= 64;
            fluid_synth_cc(synth, ev.channel, ev.p1, ev.p2);
            break;
        case T_PROGRAM_CHANGE:
            lastProgram_[ev.channel] = ev.p1;
            fluid_synth_program_change(
                synth, ev.channel,
                programOverride_[ev.channel] >= 0 ? programOverride_[ev.channel] : ev.p1);
            break;
        case T_CHANNEL_AFTERTOUCH:
            fluid_synth_channel_pressure(synth, ev.channel, ev.p1);
            break;
        case T_PITCH_BEND:
            fluid_synth_pitch_bend(synth, ev.channel, (ev.p2 << 7) | (ev.p1 & 0x7f));
            break;
        case T_SYSEX:
        default:
            break;  // v1 engine never consumes sysex
    }
}

void Engine::dispatchUntil(double endMs) {
    while (nextEvent_ < events_.size() && events_[nextEvent_].absMs <= endMs) {
        dispatchEvent(events_[nextEvent_]);
        ++nextEvent_;
    }
}

void Engine::applyEq(float* interleaved, int frames) {
    for (int b = 0; b < kEqBands; ++b) {
        if (eqGainDb_[b] == 0.0f) continue;
        Biquad& l = eqLeft_[b];
        Biquad& r = eqRight_[b];
        for (int i = 0; i < frames; ++i) {
            interleaved[2 * i] = l.process(interleaved[2 * i]);
            interleaved[2 * i + 1] = r.process(interleaved[2 * i + 1]);
        }
    }
}

void Engine::renderInto(float* interleaved, int frames) {
    if (synth_ == nullptr) {
        std::memset(interleaved, 0, frames * 2 * sizeof(float));
        return;
    }
    if (static_cast<int>(scratchL_.size()) < frames) {
        scratchL_.resize(frames);
        scratchR_.resize(frames);
    }
    fluid_synth_write_float(synth_, frames, scratchL_.data(), 0, 1, scratchR_.data(), 0, 1);
    const float gain = masterGain_;
    for (int i = 0; i < frames; ++i) {
        interleaved[2 * i] = scratchL_[i] * gain;
        interleaved[2 * i + 1] = scratchR_[i] * gain;
    }
    applyEq(interleaved, frames);
}

bool Engine::openStream() {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setUsage(oboe::Usage::Media)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(2)
        ->setDataCallback(this)
        ->setErrorCallback(this);
    oboe::Result r = builder.openStream(&stream_);
    if (r != oboe::Result::OK) {
        LOGE("oboe openStream failed: %s", oboe::convertToText(r));
        stream_ = nullptr;
        return false;
    }
    ensureSynth(static_cast<double>(stream_->getSampleRate()));
    return synth_ != nullptr;
}

void Engine::closeStream() {
    if (stream_ != nullptr) {
        stream_->close();
        stream_ = nullptr;
    }
}

void Engine::play() {
    std::lock_guard<std::mutex> lk(m_);
    if (playing_.load()) return;
    if (stream_ == nullptr && !openStream()) {
        return;  // offline-render-only environment; play() is a no-op
    }
    if (stream_->requestStart() != oboe::Result::OK) {
        LOGE("oboe requestStart failed");
        return;
    }
    playing_ = true;
}

void Engine::pause() {
    {
        std::lock_guard<std::mutex> lk(m_);
        playing_ = false;
    }
    if (stream_ != nullptr) {
        stream_->requestStop();
    }
    allNotesOff();
}

oboe::DataCallbackResult Engine::onAudioReady(oboe::AudioStream* stream, void* audioData,
                                              int32_t numFrames) {
    std::lock_guard<std::mutex> lk(m_);
    if (!playing_.load() || synth_ == nullptr) {
        std::memset(audioData, 0, numFrames * 2 * sizeof(float));
        return oboe::DataCallbackResult::Continue;
    }
    const double rate = stream->getSampleRate();
    const double advanceMs = numFrames * 1000.0 / rate;
    dispatchUntil(songPosMs_ + advanceMs * tempoScale_);
    songPosMs_ += advanceMs * tempoScale_;
    renderInto(static_cast<float*>(audioData), numFrames);
    ring_.write(static_cast<const float*>(audioData), numFrames);
    return oboe::DataCallbackResult::Continue;
}

void Engine::onErrorAfterClose(oboe::AudioStream*, oboe::Result result) {
    LOGW("oboe stream error: %s", oboe::convertToText(result));
    playing_ = false;
    stream_ = nullptr;
}

void Engine::seekMs(int64_t ms) {
    std::lock_guard<std::mutex> lk(m_);
    if (synth_ != nullptr) {
        fluid_synth_all_notes_off(synth_, -1);
        fluid_synth_all_sounds_off(synth_, -1);
    }
    std::memset(keyOn_, 0, sizeof(keyOn_));
    std::memset(pedal_, 0, sizeof(pedal_));
    songPosMs_ = std::max<int64_t>(0, ms);
    nextEvent_ = static_cast<size_t>(std::lower_bound(
                                         events_.begin(), events_.end(), songPosMs_,
                                         [](const EngineEvent& e, double ms) { return e.absMs < ms; }) -
                                     events_.begin());
}

void Engine::setTempoScale(float x) {
    std::lock_guard<std::mutex> lk(m_);
    tempoScale_ = x > 0.0f ? static_cast<double>(x) : 1.0;
}

void Engine::allNotesOff() {
    std::lock_guard<std::mutex> lk(m_);
    if (synth_ != nullptr) {
        fluid_synth_all_notes_off(synth_, -1);
        fluid_synth_all_sounds_off(synth_, -1);
    }
    std::memset(keyOn_, 0, sizeof(keyOn_));
    std::memset(pedal_, 0, sizeof(pedal_));
}

void Engine::cc(int channel, int ctl, int val) {
    std::lock_guard<std::mutex> lk(m_);
    if (synth_ == nullptr || channel < 0 || channel > 15) return;
    switch (ctl) {
        case CTL_MUTE:
            mute_[channel] = val ? 1 : 0;
            fluid_synth_cc(synth_, channel, 7, mute_[channel] ? 0 : vol_[channel]);
            break;
        case CTL_PROGRAM_OVERRIDE:
            if (val == 255) {
                programOverride_[channel] = -1;
                fluid_synth_program_change(synth_, channel, lastProgram_[channel]);
            } else {
                programOverride_[channel] = val & 0x7f;
                fluid_synth_program_change(synth_, channel, programOverride_[channel]);
            }
            break;
        case CTL_REVERB_ROOM:
            reverbRoom_ = val / 127.0;
            fluid_synth_set_reverb_roomsize(synth_, reverbRoom_);
            break;
        case CTL_REVERB_DAMP:
            reverbDamp_ = val / 127.0;
            fluid_synth_set_reverb_damp(synth_, reverbDamp_);
            break;
        case CTL_REVERB_LEVEL:
            reverbLevel_ = val / 127.0;
            fluid_synth_set_reverb_level(synth_, reverbLevel_);
            break;
        case CTL_CHORUS_VOICES:
            chorusVoices_ = std::min(val, 99);
            fluid_synth_set_chorus_nr(synth_, chorusVoices_);
            break;
        case CTL_CHORUS_LEVEL:
            chorusLevel_ = 10.0 * val / 127.0;
            fluid_synth_set_chorus_level(synth_, chorusLevel_);
            break;
        default:
            if (ctl >= CTL_EQ_BASE && ctl < CTL_EQ_BASE + kEqBands) {
                const int band = ctl - CTL_EQ_BASE;
                eqGainDb_[band] = 24.0f * val / 127.0f - 12.0f;
                updateEqBand(band);
            } else {
                fluid_synth_cc(synth_, channel, ctl, val);
            }
            break;
    }
}

void Engine::updateEqBand(int band) {
    eqLeft_[band].setPeaking(kEqFreqs[band], 1.0, eqGainDb_[band], synthRate_);
    eqRight_[band].setPeaking(kEqFreqs[band], 1.0, eqGainDb_[band], synthRate_);
}

void Engine::setMasterGain(float gain) {
    std::lock_guard<std::mutex> lk(m_);
    masterGain_ = gain < 0.0f ? 0.0f : (gain > 2.0f ? 2.0f : gain);
}

int Engine::readPcm(float* out, int maxFrames) {
    return static_cast<int>(ring_.read(out, static_cast<size_t>(maxFrames)));
}

int64_t Engine::positionMs() {
    std::lock_guard<std::mutex> lk(m_);
    return static_cast<int64_t>(songPosMs_);
}

namespace {

// ---- WAV writer: RIFF/WAVE 16-bit PCM stereo, no external deps (plan §10). ----
class WavWriter {
public:
    explicit WavWriter(const char* path) {
        if (path != nullptr) f_ = std::fopen(path, "wb");
    }

    ~WavWriter() {
        if (f_ != nullptr) std::fclose(f_);
    }

    bool valid() const { return f_ != nullptr; }

    void writePcm(const float* interleaved, int frames) {
        for (int i = 0; i < frames * 2; ++i) {
            float s = std::max(-1.0f, std::min(1.0f, interleaved[i]));
            int16_t v = static_cast<int16_t>(s * 32767.0f);
            std::fwrite(&v, sizeof(v), 1, f_);
            dataBytes_ += sizeof(v);
        }
    }

    bool finalize(uint32_t sampleRate) {
        auto w32 = [&](uint32_t v) { std::fwrite(&v, 4, 1, f_); };
        auto w16 = [&](uint16_t v) { std::fwrite(&v, 2, 1, f_); };
        std::fseek(f_, 0, SEEK_SET);
        std::fwrite("RIFF", 1, 4, f_);
        w32(36u + dataBytes_);
        std::fwrite("WAVE", 1, 4, f_);
        std::fwrite("fmt ", 1, 4, f_);
        w32(16);
        w16(1);        // PCM
        w16(2);        // stereo
        w32(sampleRate);
        w32(sampleRate * 2 * 2);
        w16(4);        // block align
        w16(16);       // bits
        std::fwrite("data", 1, 4, f_);
        w32(dataBytes_);
        return std::fflush(f_) == 0;
    }

private:
    std::FILE* f_ = nullptr;
    uint32_t dataBytes_ = 0;
};

// ---- OGG writer via libvorbisenc (DP-4 route A). ----
class OggWriter {
public:
    OggWriter(const char* path, long sampleRate) : f_(path != nullptr ? std::fopen(path, "wb") : nullptr) {
        if (f_ == nullptr) return;
        vorbis_info_init(&vi_);
        if (vorbis_encode_init_vbr(&vi_, 2, static_cast<int>(sampleRate), 0.4f) != 0) {
            vorbis_info_clear(&vi_);
            return;
        }
        vorbis_comment_init(&vc_);
        vorbis_analysis_init(&vd_, &vi_);
        vorbis_block_init(&vd_, &vb_);
        ogg_stream_init(&os_, 0x4d50474e);  // 'MPGN' serial
        ogg_packet hdr, hdr_comm, hdr_code;
        vorbis_analysis_headerout(&vd_, &vc_, &hdr, &hdr_comm, &hdr_code);
        ogg_stream_packetin(&os_, &hdr);
        ogg_stream_packetin(&os_, &hdr_comm);
        ogg_stream_packetin(&os_, &hdr_code);
        ogg_page og;
        while (ogg_stream_flush(&os_, &og) != 0) {
            std::fwrite(og.header, 1, og.header_len, f_);
            std::fwrite(og.body, 1, og.body_len, f_);
        }
        ok_ = true;
    }

    ~OggWriter() {
        if (f_ != nullptr) std::fclose(f_);
        if (ok_) {
            ogg_stream_clear(&os_);
            vorbis_block_clear(&vb_);
            vorbis_dsp_clear(&vd_);
            vorbis_comment_clear(&vc_);
            vorbis_info_clear(&vi_);
        }
    }

    bool valid() const { return ok_; }

    void writePcm(const float* interleaved, int frames) {
        float** buf = vorbis_analysis_buffer(&vd_, frames);
        for (int i = 0; i < frames; ++i) {
            buf[0][i] = interleaved[2 * i];
            buf[1][i] = interleaved[2 * i + 1];
        }
        vorbis_analysis_wrote(&vd_, frames);
        pump(false);
    }

    bool finalize() {
        vorbis_analysis_wrote(&vd_, 0);
        pump(true);
        return std::fflush(f_) == 0;
    }

private:
    void pump(bool flushPages) {
        ogg_page og;
        while (vorbis_analysis_blockout(&vd_, &vb_) == 1) {
            vorbis_analysis(&vb_, nullptr);
            vorbis_bitrate_addblock(&vb_);
            ogg_packet op;
            while (vorbis_bitrate_flushpacket(&vd_, &op) == 1) {
                ogg_stream_packetin(&os_, &op);
                while ((flushPages ? ogg_stream_flush(&os_, &og) : ogg_stream_pageout(&os_, &og)) != 0) {
                    std::fwrite(og.header, 1, og.header_len, f_);
                    std::fwrite(og.body, 1, og.body_len, f_);
                }
            }
        }
    }

    std::FILE* f_ = nullptr;
    bool ok_ = false;
    vorbis_info vi_;
    vorbis_comment vc_;
    vorbis_dsp_state vd_;
    vorbis_block vb_;
    ogg_stream_state os_;
};

/**
 * Self-contained offline render chain: a synth + per-key/pedal tracking + EQ +
 * master gain + private scratch buffers. It never touches Engine member state
 * (except reading the arrays handed to it), so exports can run on a private
 * synth concurrently with the live stream.
 */
struct OfflineRenderer {
    fluid_synth_t* synth;
    const float* eqGainsDb;  // kEqBands dB values (borrowed)
    float gain;
    double rate;
    Biquad eqL[Engine::kEqBands];
    Biquad eqR[Engine::kEqBands];
    bool keyOn[16][128] = {};
    bool pedal[16] = {};
    std::vector<float> scratchL;
    std::vector<float> scratchR;

    OfflineRenderer(fluid_synth_t* s, const float* gains, float g, double r)
        : synth(s), eqGainsDb(gains), gain(g), rate(r) {
        scratchL.resize(4096);
        scratchR.resize(4096);
        for (int b = 0; b < Engine::kEqBands; ++b) {
            eqL[b].setPeaking(Engine::kEqFreqs[b], 1.0, gains[b], rate);
            eqR[b].setPeaking(Engine::kEqFreqs[b], 1.0, gains[b], rate);
        }
    }

    void dispatch(const EngineEvent& ev) {
        switch (ev.type) {
            case T_NOTE_ON:
                if (ev.p2 == 0) {
                    fluid_synth_noteoff(synth, ev.channel, ev.p1);
                    keyOn[ev.channel][ev.p1] = false;
                    break;
                }
                if (keyOn[ev.channel][ev.p1]) {
                    // Same-pitch retrigger: under the hold pedal a plain
                    // noteoff is deferred (voices would stack) — hard-kill
                    // the channel instead.
                    if (pedal[ev.channel]) {
                        fluid_synth_all_sounds_off(synth, ev.channel);
                        std::memset(keyOn[ev.channel], 0, sizeof(keyOn[ev.channel]));
                    } else {
                        fluid_synth_noteoff(synth, ev.channel, ev.p1);
                    }
                }
                fluid_synth_noteon(synth, ev.channel, ev.p1, ev.p2);
                keyOn[ev.channel][ev.p1] = true;
                break;
            case T_NOTE_OFF:
                fluid_synth_noteoff(synth, ev.channel, ev.p1);
                keyOn[ev.channel][ev.p1] = false;
                break;
            case T_POLY_AFTERTOUCH:
                fluid_synth_key_pressure(synth, ev.channel, ev.p1, ev.p2);
                break;
            case T_CC:
                if (ev.p1 == 64) pedal[ev.channel] = ev.p2 >= 64;
                fluid_synth_cc(synth, ev.channel, ev.p1, ev.p2);
                break;
            case T_PROGRAM_CHANGE:
                fluid_synth_program_change(synth, ev.channel, ev.p1);
                break;
            case T_CHANNEL_AFTERTOUCH:
                fluid_synth_channel_pressure(synth, ev.channel, ev.p1);
                break;
            case T_PITCH_BEND:
                fluid_synth_pitch_bend(synth, ev.channel, (ev.p2 << 7) | (ev.p1 & 0x7f));
                break;
            default:
                break;  // SYSEX dropped (v1)
        }
    }

    void renderBlock(float* interleaved, int frames) {
        if (static_cast<int>(scratchL.size()) < frames) {
            scratchL.resize(frames);
            scratchR.resize(frames);
        }
        fluid_synth_write_float(synth, frames, scratchL.data(), 0, 1,
                                scratchR.data(), 0, 1);
        for (int i = 0; i < frames; ++i) {
            interleaved[2 * i] = scratchL[i] * gain;
            interleaved[2 * i + 1] = scratchR[i] * gain;
        }
        for (int b = 0; b < Engine::kEqBands; ++b) {
            if (eqGainsDb[b] == 0.0f) continue;
            for (int i = 0; i < frames; ++i) {
                interleaved[2 * i] = eqL[b].process(interleaved[2 * i]);
                interleaved[2 * i + 1] = eqR[b].process(interleaved[2 * i + 1]);
            }
        }
    }
};

// Offline body shared by the legacy and the isolated entry points. Events
// dispatch at kOfflineBlock-frame granularity (~3 ms): the old 4096-frame
// blocks quantized note onsets to ~93 ms, which made exports sound choppy.
int renderOfflineToFile(const std::vector<EngineEvent>& events, OfflineRenderer& r,
                          double rate, double tempoScale, const char* outPath, int format) {
    WavWriter wav(format == 0 ? outPath : nullptr);
    OggWriter ogg(format == 1 ? outPath : nullptr, static_cast<long>(rate));
    if (format == 0 && !wav.valid()) return -1;
    if (format == 1 && !ogg.valid()) return -1;

    std::vector<float> block(kOfflineBlock * 2);
    fluid_synth_all_notes_off(r.synth, -1);
    fluid_synth_all_sounds_off(r.synth, -1);

    const double stepMs = kOfflineBlock * 1000.0 / rate * tempoScale;
    double endMs = events.empty() ? 0.0 : events.back().absMs;
    endMs += 2000.0 * tempoScale;  // reverb tail

    size_t next = 0;
    for (double pos = 0.0; pos <= endMs; pos += stepMs) {
        while (next < events.size() && events[next].absMs <= pos) {
            r.dispatch(events[next]);
            ++next;
        }
        r.renderBlock(block.data(), kOfflineBlock);
        if (format == 0) {
            wav.writePcm(block.data(), kOfflineBlock);
        } else {
            ogg.writePcm(block.data(), kOfflineBlock);
        }
    }

    if (format == 0) {
        return wav.finalize(static_cast<uint32_t>(rate)) ? 0 : -1;
    }
    return ogg.finalize() ? 0 : -1;
}

}  // namespace

int Engine::renderOffline(const char* outPath, int format) {
    std::lock_guard<std::mutex> lk(m_);
    if (playing_.load()) {
        playing_ = false;
        if (stream_ != nullptr) stream_->requestStop();
    }
    if (synth_ == nullptr) {
        LOGE("renderOffline: engine not initialized");
        return -1;
    }
    if (!sfLoaded_) {
        LOGE("renderOffline: no soundfont loaded");
        return -1;
    }
    OfflineRenderer r(synth_, eqGainDb_, masterGain_, synthRate_);
    const int rc = renderOfflineToFile(events_, r, synthRate_, tempoScale_, outPath, format);
    reapplyChannelState();  // CC drift from the offline dispatch pass
    return rc;
}

int Engine::renderOfflineIsolated(std::vector<EngineEvent> events,
                                  const char* outPath, int format) {
    // Short-lock snapshot: soundfont path, sample rate, tempo, EQ gains,
    // master gain, and channel state. The render itself runs WITHOUT m_ on a
    // private synth — the live stream is never starved, so playback continues
    // during the whole export.
    std::string sfPath;
    double rate, tempo;
    float gains[kEqBands];
    float master;
    int vol[16], pan[16], mute[16], prog[16], ov[16];
    double reverbRoom, reverbDamp, reverbLevel;
    int chorusVoices;
    double chorusLevel;
    {
        std::lock_guard<std::mutex> lk(m_);
        if (synth_ == nullptr || sfPath_.empty()) {
            LOGE("renderOfflineIsolated: engine/soundfont not ready");
            return -1;
        }
        sfPath = sfPath_;
        rate = synthRate_;
        tempo = tempoScale_;
        master = masterGain_;
        std::memcpy(gains, eqGainDb_, sizeof(gains));
        for (int ch = 0; ch < 16; ++ch) {
            vol[ch] = vol_[ch];
            pan[ch] = pan_[ch];
            mute[ch] = mute_[ch];
            prog[ch] = lastProgram_[ch];
            ov[ch] = programOverride_[ch];
        }
        reverbRoom = reverbRoom_;
        reverbDamp = reverbDamp_;
        reverbLevel = reverbLevel_;
        chorusVoices = chorusVoices_;
        chorusLevel = chorusLevel_;
    }

    fluid_settings_t* es = new_fluid_settings();
    fluid_settings_setnum(es, "synth.sample-rate", rate);
    fluid_settings_setnum(es, "synth.gain", kSynthGain);
    fluid_synth_t* esyn = new_fluid_synth(es);
    if (esyn == nullptr) {
        delete_fluid_settings(es);
        LOGE("renderOfflineIsolated: export synth creation failed");
        return -1;
    }
    int rc = -1;
    if (fluid_synth_sfload(esyn, sfPath.c_str(), 1) == FLUID_FAILED) {
        LOGE("renderOfflineIsolated: sfload failed: %s", sfPath.c_str());
    } else {
        for (int ch = 0; ch < 16; ++ch) {
            fluid_synth_cc(esyn, ch, 7, mute[ch] ? 0 : vol[ch]);
            fluid_synth_cc(esyn, ch, 10, pan[ch]);
            fluid_synth_program_change(esyn, ch, ov[ch] >= 0 ? ov[ch] : prog[ch]);
        }
        fluid_synth_set_reverb_roomsize(esyn, reverbRoom);
        fluid_synth_set_reverb_damp(esyn, reverbDamp);
        fluid_synth_set_reverb_level(esyn, reverbLevel);
        fluid_synth_set_chorus_nr(esyn, chorusVoices);
        fluid_synth_set_chorus_level(esyn, chorusLevel);

        std::stable_sort(events.begin(), events.end(),
                         [](const EngineEvent& a, const EngineEvent& b) { return a.absMs < b.absMs; });
        OfflineRenderer r(esyn, gains, master, rate);
        rc = renderOfflineToFile(events, r, rate, tempo, outPath, format);
    }
    delete_fluid_synth(esyn);
    delete_fluid_settings(es);
    return rc;
}

}  // namespace mp
