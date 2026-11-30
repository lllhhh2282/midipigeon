// MIDIPigeon native engine (W-native).
// Wraps FluidSynth + Oboe into the contract-C entry points exported by
// libmidipigeon.so. See docs/CONTRACTS.md (contract C / A2).
#pragma once

#include <atomic>
#include <cstdint>
#include <mutex>
#include <string>
#include <vector>

#include <fluidsynth.h>
#include <oboe/Oboe.h>

namespace mp {

// Packed event type ordinals, mirroring Kotlin EventType.ordinal()
// (io.geekpigeon.midiplayer.core.midi.EventType). Must stay in sync with
// contract A in docs/CONTRACTS.md.
enum EventType : uint8_t {
    T_NOTE_OFF = 0,
    T_NOTE_ON = 1,
    T_POLY_AFTERTOUCH = 2,
    T_CC = 3,
    T_PROGRAM_CHANGE = 4,
    T_CHANNEL_AFTERTOUCH = 5,
    T_PITCH_BEND = 6,
    T_SYSEX = 7,  // engine never consumes sysex; accepted and dropped
};

// Extended control-number space for mp_cc (contract C).
enum CcExt {
    CTL_MUTE = 0x70,
    CTL_PROGRAM_OVERRIDE = 0x71,
    CTL_REVERB_ROOM = 0x72,
    CTL_REVERB_DAMP = 0x73,
    CTL_REVERB_LEVEL = 0x74,
    CTL_CHORUS_VOICES = 0x75,
    CTL_CHORUS_LEVEL = 0x76,
    CTL_EQ_BASE = 0x80,  // CTL_EQ_BASE + band (0..9)
};

struct EngineEvent {
    int64_t absMs;
    uint8_t type;
    uint8_t channel;
    int32_t p1;
    int32_t p2;
};

// Single biquad (RBJ peaking EQ) with per-channel state.
struct Biquad {
    double b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0;
    double x1 = 0.0, x2 = 0.0, y1 = 0.0, y2 = 0.0;

    void setPeaking(double freqHz, double q, double gainDb, double sampleRate);
    inline float process(float x) {
        double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
        x2 = x1;
        x1 = x;
        y2 = y1;
        y1 = y;
        return static_cast<float>(y);
    }
    void resetState() { x1 = x2 = y1 = y2 = 0.0; }
};

// Lock-free SPSC ring of interleaved stereo float pairs, used to feed the
// Kotlin-side visualizer through mp_read_pcm (contract C).
class PcmRing {
public:
    explicit PcmRing(size_t capacityFrames);

    size_t write(const float* interleaved, size_t frames);  // drops oldest on overflow
    size_t read(float* out, size_t maxFrames);

private:
    std::vector<float> buf_;  // capacityFrames * 2
    size_t cap_;
    std::atomic<size_t> rd_{0};
    std::atomic<size_t> wr_{0};
};

class Engine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    static Engine& instance();

    // Contract C entry points (plain C linkage wrappers live in jni_bridge.cpp).
    bool init();          // idempotent; creates synth, does not require an audio device
    void shutdown();
    std::string fluidVersion();
    bool loadSoundfont(const std::string& path);
    void unloadSoundfont();
    void submitEvents(std::vector<EngineEvent> events);  // replaces current list, rewinds to 0
    void submitLive(std::vector<EngineEvent> events);    // P4: immediate dispatch, not sequencer-timed
    void play();
    void pause();
    void seekMs(int64_t ms);
    void setTempoScale(float x);
    void allNotesOff();
    void cc(int channel, int ctl, int val);
    /** Master output gain (P6 UI: 音量滑杆), applied on the PCM chain. */
    void setMasterGain(float gain);
    int readPcm(float* out, int maxFrames);  // returns frames read (<= maxFrames)
    int64_t positionMs();
    int renderOffline(const char* outPath, int format);  // 0 = WAV, 1 = OGG; 0 = OK
    /**
     * Snapshot-isolated offline render (user-reported: export must not hijack
     * the live transport): under one m_ hold, saves the live event stream /
     * position / per-channel state, renders [events] from 0, restores
     * everything and resumes the stream if it was playing. Live playback
     * continues where it left off (no return to 0:00, no state churn).
     */
    int renderOfflineIsolated(std::vector<EngineEvent> events, const char* outPath, int format);

    // oboe::AudioStreamDataCallback
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData,
                                          int32_t numFrames) override;
    // oboe::AudioStreamErrorCallback
    void onErrorBeforeClose(oboe::AudioStream*, oboe::Result) override {}
    void onErrorAfterClose(oboe::AudioStream*, oboe::Result result) override;

private:
    Engine() = default;
    ~Engine() = default;
    Engine(const Engine&) = delete;
    Engine& operator=(const Engine&) = delete;

    bool openStream();   // lazily called from play(); (re)creates synth at stream rate
    void closeStream();
    void ensureSynth(double sampleRate);
    void dispatchEvent(const EngineEvent& ev);
    void dispatchUntil(double endMs);
    void renderInto(float* interleaved, int frames);  // synth -> EQ -> out
    void applyEq(float* interleaved, int frames);
    void reapplyChannelState();  // after synth recreation (rate change / reload)
    int renderOfflineLocked(const char* outPath, int format);  // body; m_ held by caller

    std::mutex m_;
    fluid_settings_t* settings_ = nullptr;
    fluid_synth_t* synth_ = nullptr;
    double synthRate_ = 48000.0;
    bool sfLoaded_ = false;
    std::string sfPath_;
    int sfId_ = -1;  // engine owns at most one soundfont (contract B)

    std::vector<EngineEvent> events_;
    size_t nextEvent_ = 0;
    double songPosMs_ = 0.0;
    double tempoScale_ = 1.0;
    float masterGain_ = 1.0f;

    oboe::AudioStream* stream_ = nullptr;
    std::atomic<bool> playing_{false};
    std::atomic<bool> streamRestartNeeded_{false};

    PcmRing ring_{32768};

    // Per-key "currently sounding" flags (maintained under m_). FluidSynth
    // layers repeated noteons of the same key, so overlapping same-pitch notes
    // (e.g. sustained by the hold pedal) would stack voices indefinitely and
    // grow louder; we force noteoff before a re-noteon of an already-on key.
    bool keyOn_[16][128] = {};

    // Hold-pedal (CC64) state per channel. Under the pedal, plain noteoff is
    // deferred by FluidSynth, so the same-key dedup in dispatchEvent would
    // still let voices stack (user-reported: a single note growing forever on
    // pedal-heavy songs like God Knows) — a re-noteon while the pedal is held
    // hard-kills the channel's voices instead.
    bool pedal_[16] = {};

    // Per-channel mixer state (mirrors what we last sent to the synth so that
    // mute / program-override survive synth recreation).
    int vol_[16];
    int pan_[16];
    int mute_[16];
    int programOverride_[16];
    int lastProgram_[16];

    // FX state
    double reverbRoom_ = 0.2, reverbDamp_ = 0.0, reverbLevel_ = 0.9;
    int chorusVoices_ = 3;
    double chorusLevel_ = 2.0;

    // 10-band EQ (contract C: CTL_EQ_BASE + band), dB gains, applied on PCM path.
    static constexpr int kEqBands = 10;
    static const double kEqFreqs[kEqBands];
    // Scratch capacity preallocated outside the audio callback (covers any
    // realistic Oboe burst; renderInto keeps a grow fallback for safety).
    static constexpr int kScratchFrames = 16384;
    float eqGainDb_[kEqBands];
    Biquad eqLeft_[kEqBands];
    Biquad eqRight_[kEqBands];
    void updateEqBand(int band);

    std::vector<float> scratchL_, scratchR_;
};

}  // namespace mp
