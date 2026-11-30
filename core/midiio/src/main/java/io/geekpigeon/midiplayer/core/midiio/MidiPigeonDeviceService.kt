// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midiio

import android.media.midi.MidiDeviceService
import android.media.midi.MidiReceiver
import dagger.hilt.android.AndroidEntryPoint
import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import javax.inject.Inject

/**
 * 虚拟 MIDI 音源（T4.2，plan §9）：对外暴露一个虚拟 MIDI 设备
 * （manifest 已声明本服务 + `midi_device_info.xml` 的 "MIDIPigeon Synth"
 * 输入端口）。
 *
 * MidiDeviceService 的新式接线：框架把「其他 app 写入我们输入端口」的字节
 * 直接投递到 [onGetInputPortReceivers] 返回的 receiver（每输入端口一个，
 * 本设备仅声明 1 个）→ [MidiWire.decode] → `SynthEngine.sendLiveEvent`
 * 立即注入引擎发声（与本地文件播放混音；native `mp_submit_live` 持锁，
 * binder 线程直接调用安全）。
 */
@AndroidEntryPoint
class MidiPigeonDeviceService : MidiDeviceService() {

    @Inject lateinit var engine: SynthEngine

    private val wireEvents = ArrayList<MidiEvent>()

    private val receiver = object : MidiReceiver() {
        override fun onSend(data: ByteArray, offset: Int, count: Int, timestamp: Long) {
            wireEvents.clear()
            MidiWire.decode(data, offset, count, wireEvents)
            for (ev in wireEvents) engine.sendLiveEvent(ev)
        }
    }

    /** 与 midi_device_info.xml 声明的输入端口一一对应（1 个）。 */
    override fun onGetInputPortReceivers(): Array<MidiReceiver> = arrayOf(receiver)
}
