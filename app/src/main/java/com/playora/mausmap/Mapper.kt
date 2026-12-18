package com.playora.mausmap

import android.os.SystemClock
import kotlin.math.hypot

/** Turns keyboard/mouse events into touches. Runs in the Shizuku (shell) process. */
class Mapper {
    private val lock = Any()
    @Volatile var enabled = false
        private set
    @Volatile var grabbedDevices = 0
        private set

    private var cfg = Config.default()
    private var w = 2400f
    private var h = 1080f
    private val touch = Touch()
    private val held = HashSet<Int>()

    private var dx = 0
    private var dy = 0
    private var lookActive = false
    private var lx = 0f
    private var ly = 0f
    private var lastLook = 0L

    fun setConfig(json: String) {
        synchronized(lock) {
            val c = Config.parse(json)
            cfg = c
            if (c.w > 0 && c.h > 0) {
                w = c.w
                h = c.h
            }
            if (enabled) releaseAll()
            Unit
        }
    }

    fun setEnabled(on: Boolean) {
        synchronized(lock) {
            if (on != enabled) {
                enabled = on
                if (!on) releaseAll()
                grabbedDevices = Native.grab(on)
            }
            Unit
        }
    }

    /** Called after devices were re-opened (the grab is re-applied in native code). */
    fun onDevicesChanged() {
        synchronized(lock) {
            releaseAll()
            Unit
        }
    }

    fun needsTick(): Boolean = lookActive

    fun tick() {
        synchronized(lock) {
            if (lookActive && SystemClock.uptimeMillis() - lastLook > 150) {
                touch.up(LOOK)
                lookActive = false
            }
            Unit
        }
    }

    fun onEvent(type: Int, code: Int, value: Int) {
        synchronized(lock) {
            if (type == EV_KEY) {
                onKey(code, value)
            } else if (type == EV_REL && enabled) {
                if (code == REL_X) dx += value
                if (code == REL_Y) dy += value
            } else if (type == EV_SYN && enabled && code == 0) {
                applyLook()
            }
            Unit
        }
    }

    private fun onKey(code: Int, value: Int) {
        if (value == 2) return // auto-repeat
        if (code == cfg.toggle) {
            if (value == 1) {
                enabled = !enabled
                if (!enabled) releaseAll()
                grabbedDevices = Native.grab(enabled)
            }
            return
        }
        if (!enabled) return
        if (value == 1) held.add(code) else held.remove(code)

        if (code == cfg.joyUp || code == cfg.joyLeft || code == cfg.joyDown || code == cfg.joyRight) {
            updateJoystick()
        }
        val kp = cfg.keys.firstOrNull { it.code == code } ?: return
        if (value == 1) touch.down(code, kp.x * w, kp.y * h) else touch.up(code)
    }

    private fun updateJoystick() {
        var vx = 0f
        var vy = 0f
        if (cfg.joyRight in held) vx += 1f
        if (cfg.joyLeft in held) vx -= 1f
        if (cfg.joyDown in held) vy += 1f
        if (cfg.joyUp in held) vy -= 1f
        val cx = cfg.joyX * w
        val cy = cfg.joyY * h
        if (vx == 0f && vy == 0f) {
            touch.up(JOY)
            return
        }
        val len = hypot(vx, vy)
        val r = cfg.joyR * h
        val tx = cx + vx / len * r
        val ty = cy + vy / len * r
        if (!touch.isDown(JOY)) touch.down(JOY, cx, cy)
        touch.move(JOY, tx, ty)
    }

    private fun applyLook() {
        if (dx == 0 && dy == 0) return
        val cx = cfg.lookX * w
        val cy = cfg.lookY * h
        val r = cfg.lookR * h
        val mx = dx * cfg.sens
        val my = dy * cfg.sens
        dx = 0
        dy = 0
        if (!lookActive) {
            touch.down(LOOK, cx, cy)
            lx = cx
            ly = cy
            lookActive = true
        }
        lx += mx
        ly += my
        if (hypot(lx - cx, ly - cy) > r) {
            // Finger reached the edge: lift and start again from the center
            touch.up(LOOK)
            touch.down(LOOK, cx, cy)
            lx = cx + mx
            ly = cy + my
        }
        touch.move(LOOK, lx, ly)
        lastLook = SystemClock.uptimeMillis()
    }

    private fun releaseAll() {
        touch.upAll()
        held.clear()
        lookActive = false
        dx = 0
        dy = 0
    }

    companion object {
        const val EV_SYN = 0
        const val EV_KEY = 1
        const val EV_REL = 2
        const val REL_X = 0
        const val REL_Y = 1
        private const val JOY = -1
        private const val LOOK = -2
    }
}
