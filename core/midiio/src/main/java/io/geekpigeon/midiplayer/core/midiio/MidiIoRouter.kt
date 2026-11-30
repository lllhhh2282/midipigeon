// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.midiio

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiDeviceStatus
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiReceiver
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.synth.SynthEngine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 输出路由模式（plan §9：内放+外发 / 仅外发 / 内放）。 */
enum class OutputRouteMode {
    /** 内放 + 外发：本地合成出声，同时把播放事件转发到外部音源。 */
    INTERNAL_AND_EXTERNAL,

    /** 仅外发：本地静音，事件只送外部音源（MIDI 文件阅读器模式）。 */
    EXTERNAL_ONLY,

    /** 仅内放（默认）：不转发。 */
    INTERNAL_ONLY,
}

/** 一个可连接的 MIDI 设备（枚举快照；[key] 在同一物理设备上保持稳定）。 */
data class MidiDeviceRef(
    val key: String,
    val name: String,
    /** [MidiDeviceInfo.TYPE_USB] / [MidiDeviceInfo.TYPE_BLUETOOTH] / [MidiDeviceInfo.TYPE_VIRTUAL] */
    val type: Int,
    /** 设备 OUTPUT 端口（数据从设备流出，如键盘）→ 可作输入源。 */
    val sourcePorts: List<Int>,
    /** 设备 INPUT 端口（数据流入设备，如音源模块）→ 可作输出目标。 */
    val sinkPorts: List<Int>,
)

/** Router 对外状态（UI 订阅入口）。 */
data class MidiIoState(
    val devices: List<MidiDeviceRef> = emptyList(),
    val inputDeviceKey: String? = null,
    val outputDeviceKey: String? = null,
    val outputPortIndex: Int = -1,
    val outputMode: OutputRouteMode = OutputRouteMode.INTERNAL_ONLY,
    /** API 31+ 运行期蓝牙权限是否已授予（未授予则 BLE 设备不出现在 [devices]）。 */
    val blePermissionGranted: Boolean = true,
    /** 有挂起中的 USB 权限请求（系统对话框弹出中）。 */
    val usbPermissionPending: Boolean = false,
)

/**
 * MIDI IO 编排（T4.1–T4.3，plan §9）：
 *
 * **输入（T4.1）**：`MidiManager` 枚举 + 插拔监听（[MidiManager.DeviceCallback]）；
 * USB 设备走 `UsbManager.requestPermission` 权限流；BLE 设备依赖 API 31+
 * `BLUETOOTH_CONNECT/SCAN` 运行期权限（本类不负责弹权限框，UI 用
 * [requiredBlePermissions] + [refreshPermissions] 接线）。选中设备的输出端口
 * 字节流经 [MidiWire.decode] 还原为 [MidiEvent]，直接
 * `SynthEngine.sendLiveEvent`（契约 B P4：立即注入、与文件播放混合发声，
 * native 侧 `mp_submit_live` 持锁调度，线程安全）。USB 输入设备插入时
 * [autoConnectUsbInput] 为 true 则自动走权限→连接流程。
 *
 * **输出路由（T4.3）**：订阅 [PlaybackController.eventTap]（W-playback 预留的
 * 接线点）拿到每次装载的完整扁平事件流；按 [OutputRouteMode]：
 * - [OutputRouteMode.INTERNAL_ONLY]：不外发；
 * - [OutputRouteMode.INTERNAL_AND_EXTERNAL]：内放 + 协程按 absMs 相对当前
 *   位置重放调度（墙钟 = 原速时间 / tempoScale），逐事件 [MidiWire.encode]
 *   写入所选输出设备的输入端口；
 * - [OutputRouteMode.EXTERNAL_ONLY]：在以上基础上把 16 通道全部静音
 *   （引擎 setChannel，不经 controller，避免污染混音台状态），并对混音台
 *   变化做再静音守卫。
 *
 * 已知 v1 限制：外发调度按「装载/切模式时刻」快照启动，播放中 seek 与
 * pause/resume 不重建外发时间线（暂停时外发仍会继续走完）。
 */
@Singleton
class MidiIoRouter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: SynthEngine,
    private val controller: PlaybackController,
) {

    private val midiManager =
        context.getSystemService(Context.MIDI_SERVICE) as MidiManager
    private val usbManager =
        context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val callbackHandler = Handler(Looper.getMainLooper())

    /** USB 键盘插入时自动请求权限并接入输入（默认开）。 */
    @Volatile var autoConnectUsbInput: Boolean = true

    private val _state = MutableStateFlow(MidiIoState())
    val state: StateFlow<MidiIoState> = _state.asStateFlow()

    // ---- 连接句柄（仅 callback/主线程访问，加锁保护） ----

    private val lock = Any()
    private var inputDevice: MidiDevice? = null
    private var inputDeviceKey: String? = null
    private var outputDevice: MidiDevice? = null
    private var outputDeviceKey: String? = null
    private var outputPort: MidiInputPort? = null
    private var outputPortIndex: Int = -1
    private var pendingUsbOpen: ((MidiDevice) -> Unit)? = null

    @Volatile private var tappedEvents: List<MidiEvent> = emptyList()
    private var externalJob: Job? = null

    private val liveEvents = ArrayList<MidiEvent>()

    /** 键盘/外部 app 字节流入口：解码 → 立即注入引擎（与文件播放混音）。 */
    private val liveReceiver = object : MidiReceiver() {
        override fun onSend(data: ByteArray, offset: Int, count: Int, timestamp: Long) {
            liveEvents.clear()
            MidiWire.decode(data, offset, count, liveEvents)
            for (ev in liveEvents) engine.sendLiveEvent(ev)
        }
    }

    private val deviceCallback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(device: MidiDeviceInfo) {
            refreshDevices()
            if (autoConnectUsbInput && device.type == MidiDeviceInfo.TYPE_USB) {
                val ref = toRef(device)
                // 有输出端口的 USB 设备才可能是键盘/控制器
                if (ref.sourcePorts.isNotEmpty() &&
                    synchronized(lock) { inputDevice == null }
                ) {
                    connectInput(ref)
                }
            }
        }

        override fun onDeviceRemoved(device: MidiDeviceInfo) {
            val key = keyOf(device)
            synchronized(lock) {
                if (inputDeviceKey == key) {
                    runCatching { inputDevice?.close() }
                    inputDevice = null; inputDeviceKey = null
                    _state.update { it.copy(inputDeviceKey = null) }
                }
                if (outputDeviceKey == key) {
                    externalJob?.cancel(); externalJob = null
                    runCatching { outputPort?.close() }
                    runCatching { outputDevice?.close() }
                    outputPort = null; outputDevice = null; outputDeviceKey = null
                    _state.update { it.copy(outputDeviceKey = null, outputPortIndex = -1) }
                }
            }
        }

        override fun onDeviceStatusChanged(status: MidiDeviceStatus) = Unit
    }

    /** USB 权限结果广播（动态注册，manifest 不动）。 */
    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action != ACTION_USB_PERMISSION) return
            val device = usbDeviceFrom(intent)
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val open: ((MidiDevice) -> Unit)?
            synchronized(lock) { open = pendingUsbOpen; pendingUsbOpen = null }
            _state.update { it.copy(usbPermissionPending = false) }
            if (granted && device != null && open != null) {
                val info = deviceInfoForUsb(device) ?: return
                openDevice(info, open)
            }
        }
    }

    /** BLE 绑定/ACL 连接变化 → 刷新枚举（BLE MIDI 设备配对后才出现）。 */
    private val bleReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) = refreshDevices()
    }

    init {
        // P4 输出路由接线点：接管 eventTap（PlaybackController 预留，单订阅方）。
        controller.eventTap = { events -> onEventTap(events) }
        midiManager.registerDeviceCallback(deviceCallback, callbackHandler)
        ContextCompat.registerReceiver(
            context, usbPermissionReceiver,
            IntentFilter(ACTION_USB_PERMISSION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        ContextCompat.registerReceiver(
            context, bleReceiver,
            IntentFilter().apply {
                addAction("android.bluetooth.device.action.ACL_CONNECTED")
                addAction("android.bluetooth.device.action.BOND_STATE_CHANGED")
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // EXTERNAL_ONLY 期间用户/混音台改动会解除静音 → 再静音守卫。
        scope.launch {
            controller.state.map { it.mixer }.distinctUntilChanged().collect {
                if (_state.value.outputMode == OutputRouteMode.EXTERNAL_ONLY) {
                    applyInternalSilence(true)
                }
            }
        }
        refreshDevices()
    }

    // ---- 设备枚举 ----

    fun refreshDevices() {
        val bleGranted = hasBlePermission()
        val list = runCatching { midiManager.devices.toList() }.getOrDefault(emptyList())
            .asSequence()
            .filter { info ->
                info.type != MidiDeviceInfo.TYPE_BLUETOOTH || bleGranted
            }
            .map(::toRef)
            .sortedBy { it.name }
            .toList()
        _state.update { it.copy(devices = list, blePermissionGranted = bleGranted) }
    }

    /** API 31+ 需 UI 侧 ActivityResult 请求；返回值供 UI 使用。 */
    fun requiredBlePermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                android.Manifest.permission.BLUETOOTH_SCAN,
                android.Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            emptyArray()
        }

    /** UI 拿到权限结果后调用，刷新 BLE 可见性。 */
    fun refreshPermissions() = refreshDevices()

    // ---- 输入（T4.1） ----

    /** 选择输入设备（键盘/控制器）；null 断开。自动处理 USB 权限与 BLE 权限门。 */
    fun connectInput(ref: MidiDeviceRef?) {
        synchronized(lock) {
            runCatching { inputDevice?.close() }
            inputDevice = null
            inputDeviceKey = null
        }
        _state.update { it.copy(inputDeviceKey = ref?.key) }
        val r = ref ?: return
        val info = infoForKey(r.key) ?: return
        openDevice(info) { device ->
            synchronized(lock) {
                inputDevice = device
                inputDeviceKey = r.key
            }
            for (port in r.sourcePorts) {
                runCatching { device.openOutputPort(port)?.connect(liveReceiver) }
            }
        }
    }

    // ---- 输出路由（T4.3） ----

    /** 选择外发目标设备与其输入端口；null 断开（停止外发）。 */
    fun selectOutput(ref: MidiDeviceRef?, portIndex: Int = 0) {
        synchronized(lock) {
            externalJob?.cancel(); externalJob = null
            runCatching { outputPort?.close() }
            runCatching { outputDevice?.close() }
            outputPort = null
            outputDevice = null
            outputDeviceKey = null
            outputPortIndex = -1
        }
        _state.update { it.copy(outputDeviceKey = ref?.key, outputPortIndex = -1) }
        val r = ref ?: return
        val info = infoForKey(r.key) ?: return
        openDevice(info) { device ->
            val port = runCatching { device.openInputPort(portIndex) }.getOrNull() ?: return@openDevice
            synchronized(lock) {
                outputDevice = device
                outputDeviceKey = r.key
                outputPort = port
                outputPortIndex = portIndex
            }
            _state.update { it.copy(outputDeviceKey = r.key, outputPortIndex = portIndex) }
            restartExternalSchedule()
        }
    }

    fun setOutputMode(mode: OutputRouteMode) {
        val prev = _state.value.outputMode
        if (prev == mode) return
        _state.update { it.copy(outputMode = mode) }
        when (mode) {
            OutputRouteMode.EXTERNAL_ONLY -> {
                applyInternalSilence(true)
                restartExternalSchedule()
            }
            OutputRouteMode.INTERNAL_AND_EXTERNAL -> {
                if (prev == OutputRouteMode.EXTERNAL_ONLY) applyInternalSilence(false)
                restartExternalSchedule()
            }
            OutputRouteMode.INTERNAL_ONLY -> {
                externalJob?.cancel(); externalJob = null
                if (prev == OutputRouteMode.EXTERNAL_ONLY) applyInternalSilence(false)
            }
        }
    }

    private fun onEventTap(events: List<MidiEvent>) {
        tappedEvents = events
        val mode = _state.value.outputMode
        if (mode != OutputRouteMode.INTERNAL_ONLY) restartExternalSchedule()
        if (mode == OutputRouteMode.EXTERNAL_ONLY) {
            // eventTap 先于 PlaybackController.reapplyMixer() 触发，
            // 排回主线程再压一次静音。
            callbackHandler.post { applyInternalSilence(true) }
        }
    }

    /**
     * 从当前播放位置启动外发时间线：墙钟偏移 = (absMs - 位置) / tempoScale。
     * 事件流为 tap 快照；seek/pause 不重建（v1 限制，见类注释）。
     */
    private fun restartExternalSchedule() {
        externalJob?.cancel()
        externalJob = null
        val port: MidiInputPort
        synchronized(lock) { port = outputPort ?: return }
        val events = tappedEvents.filter { it.type != EventType.SYSEX }
        if (events.isEmpty()) return
        val snapshot = controller.state.value
        if (snapshot.currentSongUri == null) return
        val tempo = snapshot.tempoScale.takeIf { it > 0f } ?: 1f
        val skipMs = (snapshot.positionMs / tempo).coerceAtLeast(0f).toLong()
        externalJob = scope.launch {
            val t0 = System.nanoTime()
            for (ev in events) {
                if (!isActive) return@launch
                if (ev.absMs < skipMs) continue
                val dueNs = t0 + ((ev.absMs - skipMs) * NS_PER_MS / tempo).toLong()
                var remainMs = (dueNs - System.nanoTime()) / NS_PER_MS
                while (remainMs > 0) {
                    delay(min(remainMs, DELAY_CHUNK_MS).toLong())
                    if (!isActive) return@launch
                    remainMs = (dueNs - System.nanoTime()) / NS_PER_MS
                }
                val bytes = MidiWire.encode(ev) ?: continue
                runCatching { port.send(bytes, 0, bytes.size) }
            }
        }
    }

    /** 引擎侧整轨静音/还原（不经 controller，避免污染混音台 UI 状态）。 */
    private fun applyInternalSilence(silence: Boolean) {
        val mixer = controller.state.value.mixer
        for (ch in 0..15) {
            val m = mixer.firstOrNull { it.channel == ch }
            engine.setChannel(
                ch = ch,
                mute = silence || (m?.mute ?: false),
                solo = m?.solo ?: false,
                volume = m?.volume ?: 100,
                pan = m?.pan ?: 64,
                programOverride = m?.programOverride,
            )
        }
    }

    // ---- 设备打开（权限门） ----

    private fun openDevice(info: MidiDeviceInfo, onOpen: (MidiDevice) -> Unit) {
        when (info.type) {
            MidiDeviceInfo.TYPE_USB -> {
                val usb = usbDeviceOf(info) ?: return
                if (usbManager?.hasPermission(usb) == true) {
                    midiManager.openDevice(
                        info,
                        MidiManager.OnDeviceOpenedListener { d -> if (d != null) onOpen(d) },
                        callbackHandler,
                    )
                } else {
                    requestUsbPermission(usb, onOpen)
                }
            }
            MidiDeviceInfo.TYPE_BLUETOOTH -> {
                if (!hasBlePermission()) {
                    _state.update { it.copy(blePermissionGranted = false) }
                    return
                }
                midiManager.openDevice(
                    info,
                    MidiManager.OnDeviceOpenedListener { d -> if (d != null) onOpen(d) },
                    callbackHandler,
                )
            }
            else -> midiManager.openDevice(
                info,
                MidiManager.OnDeviceOpenedListener { d -> if (d != null) onOpen(d) },
                callbackHandler,
            )
        }
    }

    private fun requestUsbPermission(usb: UsbDevice, onOpen: (MidiDevice) -> Unit) {
        val mgr = usbManager ?: return
        synchronized(lock) { pendingUsbOpen = onOpen }
        _state.update { it.copy(usbPermissionPending = true) }
        val intent = PendingIntent.getBroadcast(
            context, 0,
            Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        runCatching { mgr.requestPermission(usb, intent) }
    }

    // ---- 描述/查找 ----

    private fun toRef(info: MidiDeviceInfo): MidiDeviceRef {
        val sources = mutableListOf<Int>()
        val sinks = mutableListOf<Int>()
        for (port in info.ports) {
            if (port.type == MidiDeviceInfo.PortInfo.TYPE_OUTPUT) sources += port.portNumber
            if (port.type == MidiDeviceInfo.PortInfo.TYPE_INPUT) sinks += port.portNumber
        }
        return MidiDeviceRef(keyOf(info), nameOf(info), info.type, sources, sinks)
    }

    private fun keyOf(info: MidiDeviceInfo): String = when (info.type) {
        MidiDeviceInfo.TYPE_USB ->
            usbDeviceOf(info)?.let { "usb:${it.deviceName}" } ?: "usb:${info.hashCode()}"
        MidiDeviceInfo.TYPE_BLUETOOTH ->
            bleAddressOf(info)?.let { "ble:$it" } ?: "ble:${info.hashCode()}"
        else -> "virt:${nameOf(info)}"
    }

    private fun nameOf(info: MidiDeviceInfo): String {
        val props = info.properties
        return props.getString("name")
            ?: listOfNotNull(
                props.getString("manufacturer"),
                props.getString("product"),
            ).joinToString(" ").ifBlank { null }
            ?: when (info.type) {
                MidiDeviceInfo.TYPE_USB -> "USB MIDI"
                MidiDeviceInfo.TYPE_BLUETOOTH -> "BLE MIDI"
                else -> "MIDI 设备"
            }
    }

    private fun infoForKey(key: String): MidiDeviceInfo? =
        runCatching { midiManager.devices.firstOrNull { keyOf(it) == key } }.getOrNull()

    private fun deviceInfoForUsb(usb: UsbDevice): MidiDeviceInfo? =
        runCatching {
            midiManager.devices.firstOrNull { usbDeviceOf(it)?.deviceName == usb.deviceName }
        }.getOrNull()

    private fun usbDeviceOf(info: MidiDeviceInfo): UsbDevice? = runCatching {
        val props = info.properties
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            props.getParcelable(
                MidiDeviceInfo.PROPERTY_USB_DEVICE, UsbDevice::class.java,
            )
        } else {
            @Suppress("DEPRECATION")
            props.getParcelable(MidiDeviceInfo.PROPERTY_USB_DEVICE)
        }
    }.getOrNull()

    private fun bleAddressOf(info: MidiDeviceInfo): String? = runCatching {
        val dev: android.bluetooth.BluetoothDevice? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                info.properties.getParcelable(
                    MidiDeviceInfo.PROPERTY_BLUETOOTH_DEVICE,
                    android.bluetooth.BluetoothDevice::class.java,
                )
            } else {
                @Suppress("DEPRECATION")
                info.properties.getParcelable(MidiDeviceInfo.PROPERTY_BLUETOOTH_DEVICE)
            }
        dev?.address
    }.getOrNull()

    private fun usbDeviceFrom(intent: Intent): UsbDevice? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }.getOrNull()

    private fun hasBlePermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.BLUETOOTH_CONNECT,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    companion object {
        private const val ACTION_USB_PERMISSION =
            "io.geekpigeon.midiplayer.core.midiio.USB_PERMISSION"
        private const val NS_PER_MS = 1_000_000.0
        private const val DELAY_CHUNK_MS = 50.0
    }
}
