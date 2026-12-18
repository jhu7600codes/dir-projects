package app.rmc.root

import android.os.Build
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** the touchscreen as `getevent -pl` describes it */
data class TouchDevice(
    val path: String,
    val name: String,
    val maxX: Int,
    val maxY: Int,
    val maxSlot: Int,
    val hasTrackingId: Boolean,
    val maxPressure: Int,
    val maxTouchMajor: Int,
    val hasBtnTouch: Boolean,
)

object GeteventParser {
    /** picks the first device with multitouch x/y axes */
    fun parse(text: String): TouchDevice? {
        val blocks = text.split(Regex("(?m)^add device \\d+: "))
        for (b in blocks) {
            val path = b.lineSequence().firstOrNull()?.trim() ?: continue
            if (!path.startsWith("/dev/input/")) continue
            val name = Regex("name:\\s+\"([^\"]*)\"").find(b)?.groupValues?.get(1) ?: ""
            fun max(axis: String): Int? =
                Regex("$axis\\s*:.*?max (-?\\d+)").find(b)?.groupValues?.get(1)?.toIntOrNull()
            val mx = max("ABS_MT_POSITION_X") ?: continue
            val my = max("ABS_MT_POSITION_Y") ?: continue
            return TouchDevice(
                path = path,
                name = name,
                maxX = mx,
                maxY = my,
                maxSlot = max("ABS_MT_SLOT") ?: 0,
                hasTrackingId = b.contains("ABS_MT_TRACKING_ID"),
                maxPressure = max("ABS_MT_PRESSURE") ?: 0,
                maxTouchMajor = max("ABS_MT_TOUCH_MAJOR") ?: 0,
                hasBtnTouch = b.contains("BTN_TOUCH"),
            )
        }
        return null
    }
}

/** linux input event codes we need */
object Ev {
    const val SYN = 0; const val KEY = 1; const val ABS = 3
    const val SYN_REPORT = 0
    const val BTN_TOUCH = 0x14a
    const val MT_SLOT = 0x2f; const val MT_TOUCH_MAJOR = 0x30; const val MT_POSITION_X = 0x35
    const val MT_POSITION_Y = 0x36; const val MT_TRACKING_ID = 0x39; const val MT_PRESSURE = 0x3a
}

data class RawEvent(val type: Int, val code: Int, val value: Int)

object TapEvents {
    /** a type-B multitouch press at device coords (x, y). uses the highest slot so a real finger on slot 0 isn't touched */
    fun down(d: TouchDevice, x: Int, y: Int, trackingId: Int): List<RawEvent> = buildList {
        if (d.maxSlot > 0) add(RawEvent(Ev.ABS, Ev.MT_SLOT, d.maxSlot))
        if (d.hasTrackingId) add(RawEvent(Ev.ABS, Ev.MT_TRACKING_ID, trackingId))
        add(RawEvent(Ev.ABS, Ev.MT_POSITION_X, x))
        add(RawEvent(Ev.ABS, Ev.MT_POSITION_Y, y))
        if (d.maxTouchMajor > 0) add(RawEvent(Ev.ABS, Ev.MT_TOUCH_MAJOR, minOf(d.maxTouchMajor, 8)))
        if (d.maxPressure > 0) add(RawEvent(Ev.ABS, Ev.MT_PRESSURE, maxOf(1, d.maxPressure / 2)))
        if (d.hasBtnTouch) add(RawEvent(Ev.KEY, Ev.BTN_TOUCH, 1))
        add(RawEvent(Ev.SYN, Ev.SYN_REPORT, 0))
    }

    fun up(d: TouchDevice): List<RawEvent> = buildList {
        if (d.maxSlot > 0) add(RawEvent(Ev.ABS, Ev.MT_SLOT, d.maxSlot))
        if (d.hasTrackingId) add(RawEvent(Ev.ABS, Ev.MT_TRACKING_ID, -1))
        if (d.hasBtnTouch) add(RawEvent(Ev.KEY, Ev.BTN_TOUCH, 0))
        add(RawEvent(Ev.SYN, Ev.SYN_REPORT, 0))
        // put the slot back so the driver's next slot-0 report isn't misread
        if (d.maxSlot > 0) {
            add(RawEvent(Ev.ABS, Ev.MT_SLOT, 0))
            add(RawEvent(Ev.SYN, Ev.SYN_REPORT, 0))
        }
    }

    /** struct input_event: timeval (2 longs) + u16 type + u16 code + s32 value. the kernel ignores the time on write */
    fun pack(events: List<RawEvent>, is64: Boolean): ByteArray {
        val size = if (is64) 24 else 16
        val bb = ByteBuffer.allocate(events.size * size).order(ByteOrder.LITTLE_ENDIAN)
        for (e in events) {
            if (is64) { bb.putLong(0); bb.putLong(0) } else { bb.putInt(0); bb.putInt(0) }
            bb.putShort(e.type.toShort()); bb.putShort(e.code.toShort()); bb.putInt(e.value)
        }
        return bb.array()
    }

    fun sendeventCmd(dev: String, events: List<RawEvent>) =
        events.joinToString("; ") { "sendevent $dev ${it.type} ${it.code} ${it.value}" }
}

/**
 * injects the death tap. "fast" writes prebuilt input_event structs straight into the device node
 * with one cat per edge (a couple of ms through the open root shell); sendevent is the slow fallback.
 */
class TapInjector(private val cacheDir: File, private val fast: Boolean) {
    var device: TouchDevice? = null
        private set
    private var shell: RootShell? = null
    private lateinit var downFile: File
    private lateinit var upFile: File
    private var trackingId = 4000

    /** finds the touchscreen and opens the shell. returns an error text or null */
    fun prepare(): String? {
        val d = GeteventParser.parse(Su.text("getevent -pl", 20)) ?: return "no multitouch screen found in getevent -pl"
        device = d
        val is64 = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        downFile = File(cacheDir, "tap_down.bin")
        upFile = File(cacheDir, "tap_up.bin")
        downFile.writeBytes(TapEvents.pack(TapEvents.down(d, d.maxX / 2, d.maxY / 2, trackingId), is64))
        upFile.writeBytes(TapEvents.pack(TapEvents.up(d), is64))
        shell?.close()
        shell = try { RootShell() } catch (t: Throwable) { return "can't open root shell: ${t.message}" }
        return null
    }

    /** fires a ~40 ms tap at the screen center. returns immediately */
    fun tap() {
        val d = device ?: return
        val sh = shell ?: return
        if (fast) {
            sh.send("cat ${Su.q(downFile.absolutePath)} > ${d.path}; sleep 0.04; cat ${Su.q(upFile.absolutePath)} > ${d.path}")
        } else {
            trackingId++
            val down = TapEvents.sendeventCmd(d.path, TapEvents.down(d, d.maxX / 2, d.maxY / 2, trackingId))
            val up = TapEvents.sendeventCmd(d.path, TapEvents.up(d))
            sh.send("$down; sleep 0.04; $up")
        }
    }

    fun close() {
        shell?.close()
        shell = null
    }
}
