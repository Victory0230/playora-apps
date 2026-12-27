package al.overboost.x

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

enum class Grade(val label: String) { WORKS("Works"), ASK("Not allowed yet"), NONE("Not on this phone"), FAILS("Does not work") }

data class Check(val name: String, val grade: Grade, val text: String)

/**
 * Tries the app's functions on this very phone. Every line comes from doing the thing and reading the result
 * back, and everything it changes is put back right after.
 */
object SelfCheck {
    suspend fun run(c: Context, emit: (Check) -> Unit) {
        val s = withContext(Dispatchers.IO) {
            val cpu = CpuReader()
            cpu.read() // usage is a difference between two readings
            delay(300)
            DeviceStats.read(c, cpu)
        }
        emit(
            s.tempTenths?.let { Check("Battery temperature", Grade.WORKS, DeviceStats.tempText(it)) }
                ?: Check("Battery temperature", Grade.NONE, "The phone does not report it"),
        )
        emit(
            if (s.ramTotal > 0) Check("Memory", Grade.WORKS, "${DeviceStats.gbText(s.ramFree)} free of ${DeviceStats.gbText(s.ramTotal)}")
            else Check("Memory", Grade.FAILS, "No reading"),
        )
        emit(
            when (val cpu = s.cpu) {
                is CpuReading.Usage -> Check("Processor", Grade.WORKS, "Usage ${cpu.percent}%")
                is CpuReading.Clock -> Check("Processor", Grade.WORKS, "Clock speed ${cpu.percent}% of maximum. Android hides the usage.")
                CpuReading.Blocked -> Check("Processor", Grade.NONE, "This phone hides usage and clock speed")
            },
        )
        val gpu = withContext(Dispatchers.Default) { DeviceStats.gpu() }
        emit(if (gpu != null) Check("GPU", Grade.WORKS, gpu.name) else Check("GPU", Grade.FAILS, "The graphics driver gave no answer"))
        emit(
            if (s.supportedHz.isNotEmpty()) Check("Refresh rates", Grade.WORKS, s.supportedHz.joinToString(", ") + " Hz")
            else Check("Refresh rates", Grade.FAILS, "No reading"),
        )
        emit(profile(c))
        emit(games(c))
        emit(quiet(c))
        emit(sync(c))
        floating(c, emit)
        val notes = Build.VERSION.SDK_INT < 33 ||
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        emit(Check("Notification", if (notes) Grade.WORKS else Grade.ASK, if (notes) "Allowed" else "You can still end a session in the app"))
        emit(
            if (PhoneSettings.hasGameTurbo(c)) Check("Game Turbo", Grade.WORKS, "Found on this phone")
            else Check("Game Turbo", Grade.NONE, "Only Xiaomi phones have it"),
        )
    }

    private fun profile(c: Context): Check {
        val probe = Game("al.overboost.x.check", "Check")
        val want = GameSettings(brightness = 60, dnd = true, edgeGuard = true, edgeArea = 2)
        val store = ProfileStore(c)
        store.saveCustom(probe, want)
        val same = ProfileStore(c).settings(probe) == want
        store.forget(probe)
        return Check("Saving profiles", if (same) Grade.WORKS else Grade.FAILS, if (same) "Written and read back" else "The value read back differs")
    }

    private suspend fun games(c: Context): Check = withContext(Dispatchers.IO) {
        val all = GameLibrary(c).games()
        val open = all.count { c.packageManager.getLaunchIntentForPackage(it.game.pkg) != null }
        when {
            all.isEmpty() -> Check("Games", Grade.NONE, "No game found")
            open == all.size -> Check("Games", Grade.WORKS, "$open found, all can be opened")
            else -> Check("Games", Grade.FAILS, "$open of ${all.size} can be opened")
        }
    }

    private suspend fun quiet(c: Context): Check {
        val name = "Do Not Disturb"
        if (!SystemTweaks.dndAllowed(c)) return Check(name, Grade.ASK, "Allow it in Settings")
        if (SystemTweaks.isQuiet(c)) return Check(name, Grade.WORKS, "Already on, left alone")
        SystemTweaks.apply(c, GameSettings(dnd = true))
        val on = until { SystemTweaks.isQuiet(c) }
        SystemTweaks.restore(c)
        val off = until { !SystemTweaks.isQuiet(c) }
        return when {
            !on -> Check(name, Grade.FAILS, "The phone did not turn it on")
            !off -> Check(name, Grade.FAILS, "It turned on, but turn it off by hand")
            else -> Check(name, Grade.WORKS, "Turned on, then off again")
        }
    }

    private suspend fun sync(c: Context): Check {
        val name = "Background sync"
        if (!SystemTweaks.syncs()) return Check(name, Grade.WORKS, "Already off, left alone")
        SystemTweaks.apply(c, GameSettings(pauseSync = true))
        val off = until { !SystemTweaks.syncs() }
        SystemTweaks.restore(c)
        val on = until { SystemTweaks.syncs() }
        return when {
            !off -> Check(name, Grade.FAILS, "The phone did not pause it")
            !on -> Check(name, Grade.FAILS, "It paused, but turn it on by hand")
            else -> Check(name, Grade.WORKS, "Paused, then on again")
        }
    }

    /** One see-through pixel over everything, which is what the panel, the edges and the display request need. */
    private suspend fun floating(c: Context, emit: (Check) -> Unit) {
        if (!Settings.canDrawOverlays(c)) {
            emit(Check("Floating window", Grade.ASK, "Allow it in Settings"))
            emit(Check("Display request", Grade.ASK, "Needs the floating window"))
            return
        }
        val wm = c.getSystemService(WindowManager::class.java)
        val top = DeviceStats.rateFor(c, 1000)
        val v = View(c.applicationContext)
        val p = LayoutParams(
            1, 1, LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT,
        ).apply { preferredRefreshRate = top }
        try {
            wm.addView(v, p)
        } catch (e: RuntimeException) {
            emit(Check("Floating window", Grade.FAILS, "The phone refused it"))
            emit(Check("Display request", Grade.FAILS, "Needs the floating window"))
            return
        }
        try {
            val shown = until { v.isShown && v.windowVisibility == View.VISIBLE }
            emit(Check("Floating window", if (shown) Grade.WORKS else Grade.FAILS, if (shown) "Shown over the screen" else "It did not appear"))
            val want = Math.round(top)
            val held = until { abs(DeviceStats.currentHz(c) - want) <= 1 }
            emit(
                Check(
                    "Display request", if (held) Grade.WORKS else Grade.FAILS,
                    if (held) "Runs at ${DeviceStats.currentHz(c)} Hz"
                    else "Asked for $want Hz, it stays at ${DeviceStats.currentHz(c)} Hz. Choose $want Hz in the phone’s display settings.",
                ),
            )
        } finally {
            wm.removeViewImmediate(v)
        }
    }

    private suspend fun until(done: () -> Boolean): Boolean {
        repeat(20) {
            if (done()) return true
            delay(100)
        }
        return done()
    }
}
