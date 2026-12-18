package com.playora.mausmap

import android.os.Build
import android.os.SystemClock
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File
import kotlin.system.exitProcess

/**
 * Runs inside a separate process started by Shizuku with shell (ADB) rights.
 * Reads the keyboard/mouse and injects touches.
 */
class MapperService : IMapper.Stub() {
    private val mapper = Mapper()
    @Volatile private var running = true
    @Volatile private var devices = "Duke nisur…"
    @Volatile private var fatal: String? = null

    init {
        try {
            if (Build.VERSION.SDK_INT >= 28) HiddenApiBypass.addHiddenApiExemptions("")
        } catch (_: Throwable) {
        }
        var ok = true
        try {
            System.loadLibrary("evdev")
        } catch (t: Throwable) {
            ok = false
            fatal = "Libraria native nuk u ngarkua: $t"
        }
        if (ok) Thread({ loop() }, "mausmap-reader").start()
    }

    private fun inputNames(): String =
        File("/dev/input").list()?.sorted()?.joinToString(",") ?: ""

    private fun loop() {
        val buf = IntArray(3 * 128)
        devices = Native.scan()
        var names = inputNames()
        var lastCheck = SystemClock.uptimeMillis()
        while (running) {
            val n = try {
                Native.read(buf, if (mapper.needsTick()) 16 else 1000)
            } catch (t: Throwable) {
                fatal = "read: $t"
                return
            }
            if (n < 0) {
                devices = Native.scan()
                names = inputNames()
                mapper.onDevicesChanged()
                continue
            }
            for (i in 0 until n) mapper.onEvent(buf[i * 3], buf[i * 3 + 1], buf[i * 3 + 2])
            mapper.tick()

            // Look for keyboards/mice plugged in later
            val now = SystemClock.uptimeMillis()
            if (now - lastCheck > 2000) {
                lastCheck = now
                val cur = inputNames()
                if (cur != names) {
                    names = cur
                    devices = Native.scan()
                    mapper.onDevicesChanged()
                }
            }
        }
    }

    override fun setConfig(json: String?) {
        if (json != null) mapper.setConfig(json)
    }

    override fun setEnabled(on: Boolean) {
        if (fatal == null) mapper.setEnabled(on)
    }

    override fun isEnabled(): Boolean = mapper.enabled

    override fun status(): String {
        val sb = StringBuilder()
        fatal?.let { sb.append("GABIM: ").append(it).append('\n') }
        Injector.lastError?.let { sb.append("Gabim prekjeje: ").append(it).append('\n') }
        sb.append(devices.trim())
        return sb.toString()
    }

    override fun destroy() {
        running = false
        try {
            mapper.setEnabled(false)
        } catch (_: Throwable) {
        }
        exitProcess(0)
    }
}
