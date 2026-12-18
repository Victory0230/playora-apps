package com.playora.mausmap

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import rikka.shizuku.Shizuku
import kotlin.math.max
import kotlin.math.min

/** Saves the layout on the phone. */
object ConfigStore {
    private const val PREFS = "mausmap"
    private const val KEY = "config"

    fun load(ctx: Context): Config =
        Config.parse(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    fun save(ctx: Context, c: Config) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, c.toJson()).apply()
    }

    /** Full screen size in landscape (long side, short side). */
    fun screen(ctx: Context): Pair<Int, Int> {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val a: Int
        val b: Int
        if (Build.VERSION.SDK_INT >= 30) {
            val r = wm.maximumWindowMetrics.bounds
            a = r.width()
            b = r.height()
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(m)
            a = m.widthPixels
            b = m.heightPixels
        }
        return max(a, b) to min(a, b)
    }
}

/** Connection from the app to the Shizuku service. */
object Bridge {
    enum class State { NO_SHIZUKU, NO_PERMISSION, READY }

    @Volatile var service: IMapper? = null
        private set
    @Volatile var lastError: String? = null
    private var binding = false
    private var appCtx: Context? = null

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(BuildConfig.APPLICATION_ID, MapperService::class.java.name))
            .daemon(false)
            .processNameSuffix("mapper")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            binding = false
            if (binder != null && binder.pingBinder()) {
                service = IMapper.Stub.asInterface(binder)
                appCtx?.let { pushConfig(it) }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            binding = false
        }
    }

    fun state(): State {
        return try {
            if (!Shizuku.pingBinder()) State.NO_SHIZUKU
            else if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) State.NO_PERMISSION
            else State.READY
        } catch (t: Throwable) {
            State.NO_SHIZUKU
        }
    }

    fun bind(ctx: Context) {
        appCtx = ctx.applicationContext
        if (service != null || binding) return
        if (state() != State.READY) return
        binding = true
        try {
            Shizuku.bindUserService(args, conn)
        } catch (t: Throwable) {
            binding = false
            lastError = t.toString()
        }
    }

    fun unbind() {
        try {
            Shizuku.unbindUserService(args, conn, true)
        } catch (_: Throwable) {
        }
        service = null
        binding = false
    }

    fun pushConfig(ctx: Context) {
        val c = ConfigStore.load(ctx)
        val (w, h) = ConfigStore.screen(ctx)
        c.w = w.toFloat()
        c.h = h.toFloat()
        try {
            service?.setConfig(c.toJson())
        } catch (t: Throwable) {
            lastError = t.toString()
        }
    }

    fun setEnabled(on: Boolean) {
        try {
            service?.setEnabled(on)
        } catch (t: Throwable) {
            lastError = t.toString()
        }
    }

    fun isEnabled(): Boolean = try {
        service?.isEnabled ?: false
    } catch (t: Throwable) {
        false
    }

    fun status(): String? = try {
        service?.status()
    } catch (t: Throwable) {
        null
    }
}
