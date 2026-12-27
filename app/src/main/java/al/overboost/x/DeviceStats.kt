package al.overboost.x

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.view.Display
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

sealed interface CpuReading {
    data class Usage(val percent: Int) : CpuReading
    data class Clock(val percent: Int) : CpuReading
    data object Blocked : CpuReading
}

/** Real usage where /proc/stat is readable, otherwise clock speed, otherwise an honest "blocked". */
class CpuReader {
    private var lastIdle = 0L
    private var lastTotal = 0L

    private val maxClocks: Map<File, Long> by lazy {
        (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { n ->
            val dir = File("/sys/devices/system/cpu/cpu$n/cpufreq")
            readLong(File(dir, "cpuinfo_max_freq"))?.takeIf { it > 0 }?.let { File(dir, "scaling_cur_freq") to it }
        }.toMap()
    }

    fun read(): CpuReading = usage() ?: clock() ?: CpuReading.Blocked

    private fun usage(): CpuReading? {
        val t = readLine(File("/proc/stat"))?.split(Regex("\\s+"))?.drop(1)?.mapNotNull { it.toLongOrNull() }
        if (t == null || t.size < 5) return null
        val idle = t[3] + t[4]
        val total = t.take(8).sum()
        val dIdle = idle - lastIdle
        val dTotal = total - lastTotal
        lastIdle = idle
        lastTotal = total
        if (dTotal <= 0) return null
        return CpuReading.Usage((100 * (dTotal - dIdle) / dTotal).toInt().coerceIn(0, 100))
    }

    private fun clock(): CpuReading? {
        val parts = maxClocks.mapNotNull { (file, max) -> readLong(file)?.let { it.toDouble() / max } }
        return if (parts.isEmpty()) null else CpuReading.Clock((parts.average() * 100).roundToInt().coerceIn(0, 100))
    }

    private fun readLine(f: File): String? = try {
        f.bufferedReader().use { it.readLine() }
    } catch (e: IOException) {
        null
    } catch (e: SecurityException) {
        null
    }

    private fun readLong(f: File): Long? = readLine(f)?.trim()?.toLongOrNull()
}

data class GpuInfo(val name: String, val api: String, val maxAniso: Int)

data class Snapshot(
    val cpu: CpuReading,
    val ramFree: Long, val ramTotal: Long, val ramLow: Boolean,
    val batteryPercent: Int?, val tempTenths: Int?, val charging: Boolean, val powerSave: Boolean,
    val storageFree: Long, val storageTotal: Long,
    val thermal: Int,
    val hz: Int, val supportedHz: List<Int>,
) {
    val cpuPercent: Int?
        get() = when (cpu) {
            is CpuReading.Usage -> cpu.percent
            is CpuReading.Clock -> cpu.percent
            CpuReading.Blocked -> null
        }
    val ramUsedPercent: Int? get() = if (ramTotal > 0) ((ramTotal - ramFree) * 100 / ramTotal).toInt() else null
}

enum class Fix(val label: String) { DISPLAY("Open display settings"), BATTERY("Open battery saver settings") }

/** One piece of advice, with the settings page that solves it when there is one. */
data class Tip(val text: String, val fix: Fix? = null)

/** Advice that follows from what was just measured. Nothing here is changed for the user. */
fun Snapshot.tips(): List<Tip> = buildList {
    val t = tempTenths
    if (t != null && t >= 430) {
        add(Tip("The battery is at ${DeviceStats.tempText(t)}. Stop charging and let the phone cool, or it will slow itself down."))
    } else if (t != null && t >= 400) {
        add(Tip("The battery is at ${DeviceStats.tempText(t)}. If FPS drops, take the case off and lower the graphics."))
    }
    if (charging) add(Tip("The phone is charging. It stays cooler without the charger."))
    if (batteryPercent != null && batteryPercent <= 20 && !charging) {
        add(Tip("The battery is at $batteryPercent%. Charge before a long match."))
    }
    if (powerSave) add(Tip("Battery saver is on and can limit speed and refresh rate.", Fix.BATTERY))
    val top = supportedHz.lastOrNull() ?: 0
    if (hz in 1 until top - 1) add(Tip("The display is at $hz Hz but supports $top Hz.", Fix.DISPLAY))
    if (ramLow || (ramTotal > 0 && ramFree * 7 < ramTotal)) {
        add(Tip("Little memory is free. Restart the phone before playing if the game stutters."))
    }
    if (storageTotal > 0 && storageFree * 10 < storageTotal) {
        add(Tip("Storage is almost full. Free some space for game updates."))
    }
}

/** Short verdict for the home screen: is it fine, a headline and a reason. */
fun Snapshot.verdict(): Triple<Boolean, String, String> {
    val t = tempTenths ?: 0
    val cool = if (tempTenths != null) "Cool, " else ""
    return when {
        t >= 430 || thermal >= 3 -> Triple(false, "Too hot.", "Let the phone cool before you play.")
        batteryPercent != null && batteryPercent <= 20 && !charging ->
            Triple(false, "Battery is low.", "$batteryPercent% left.")
        powerSave -> Triple(false, "Battery saver is on.", "It can hold the phone back.")
        t >= 400 -> Triple(false, "Getting warm.", "Keep an eye on the temperature.")
        else -> Triple(true, "Ready to play.", "$cool${batteryPercent?.let { "$it% battery, " }.orEmpty()}display up to ${supportedHz.lastOrNull() ?: hz} Hz.".replaceFirstChar { it.uppercase() })
    }
}

object DeviceStats {
    private val gb = 1024.0 * 1024 * 1024

    fun gbText(bytes: Long): String = String.format(java.util.Locale.US, "%.1f GB", bytes / gb)

    fun tempText(tenths: Int): String = "${(tenths / 10f).roundToInt()}°C"

    fun ram(c: Context): ActivityManager.MemoryInfo =
        ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }

    /** Battery broadcast is sticky: reading it needs no receiver and no permission. */
    fun battery(c: Context): Intent? = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

    fun tempTenths(battery: Intent?): Int? =
        battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it in -400..1200 && it != 0 }

    fun display(c: Context): Display? =
        c.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

    fun currentHz(c: Context): Int = display(c)?.refreshRate?.roundToInt() ?: 0

    fun supportedHz(c: Context): List<Int> =
        display(c)?.supportedModes?.map { it.refreshRate.roundToInt() }?.distinct()?.sorted().orEmpty()

    /** The exact rate this display has that comes closest to [want] without going over it. */
    fun rateFor(c: Context, want: Int): Float = pickRate(display(c)?.supportedModes?.map { it.refreshRate }.orEmpty(), want)

    fun pickRate(rates: List<Float>, want: Int): Float = rates.filter { it < want + 1.5f }.maxOrNull() ?: rates.minOrNull() ?: 0f

    fun read(c: Context, cpu: CpuReader): Snapshot {
        val mem = ram(c)
        val bat = battery(c)
        val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val power = c.getSystemService(PowerManager::class.java)
        val fs = StatFs(Environment.getDataDirectory().path)
        return Snapshot(
            cpu = cpu.read(),
            ramFree = mem.availMem, ramTotal = mem.totalMem, ramLow = mem.lowMemory,
            batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else null,
            tempTenths = tempTenths(bat),
            charging = (bat?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
            powerSave = power.isPowerSaveMode,
            storageFree = fs.availableBytes, storageTotal = fs.totalBytes,
            thermal = power.currentThermalStatus,
            hz = currentHz(c), supportedHz = supportedHz(c),
        )
    }

    /** Asks the graphics driver itself, through a tiny off-screen context. Call off the main thread. */
    fun gpu(): GpuInfo? {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, version, 0, version, 1)) return null
        var context = EGL14.EGL_NO_CONTEXT
        var surface = EGL14.EGL_NO_SURFACE
        try {
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            val want = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE,
            )
            if (!EGL14.eglChooseConfig(display, want, 0, configs, 0, 1, count, 0) || count[0] == 0) return null
            context = EGL14.eglCreateContext(
                display, configs[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
            )
            surface = EGL14.eglCreatePbufferSurface(
                display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0,
            )
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return null
            val aniso = FloatArray(1)
            if (GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty().contains("texture_filter_anisotropic")) {
                GLES20.glGetFloatv(0x84FF /* GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT */, aniso, 0)
            }
            return GpuInfo(
                name = GLES20.glGetString(GLES20.GL_RENDERER) ?: return null,
                api = GLES20.glGetString(GLES20.GL_VERSION).orEmpty().split(" ").take(3).joinToString(" "),
                maxAniso = aniso[0].toInt(),
            )
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread()
        }
    }
}
