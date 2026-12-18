package com.playora.mausmap

import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import java.lang.reflect.Method

/** Injects touches into the screen. Works only with shell/ADB rights (Shizuku). */
object Injector {
    private var target: Any? = null
    private var method: Method? = null
    @Volatile var lastError: String? = null

    init {
        val intType = Int::class.javaPrimitiveType!!
        try {
            val c = Class.forName("android.hardware.input.InputManagerGlobal")
            target = c.getMethod("getInstance").invoke(null)
            method = c.getMethod("injectInputEvent", InputEvent::class.java, intType)
        } catch (t: Throwable) {
            try {
                val c = Class.forName("android.hardware.input.InputManager")
                target = c.getDeclaredMethod("getInstance").invoke(null)
                method = c.getMethod("injectInputEvent", InputEvent::class.java, intType)
            } catch (t2: Throwable) {
                lastError = "InputManager: $t2"
            }
        }
    }

    fun inject(ev: InputEvent) {
        val m = method ?: return
        try {
            m.invoke(target, ev, 0) // 0 = async
        } catch (t: Throwable) {
            lastError = "inject: ${t.cause ?: t}"
        }
    }
}

/** Keeps track of virtual fingers and sends multi-touch MotionEvents. */
class Touch {
    private class P(val id: Int, var x: Float, var y: Float)

    private val ptrs = LinkedHashMap<Int, P>()
    private var downTime = 0L

    fun isDown(key: Int) = ptrs.containsKey(key)

    fun down(key: Int, x: Float, y: Float) {
        if (ptrs.containsKey(key)) { move(key, x, y); return }
        if (ptrs.size >= 10) return
        var id = 0
        while (ptrs.values.any { it.id == id }) id++
        val now = SystemClock.uptimeMillis()
        if (ptrs.isEmpty()) downTime = now
        ptrs[key] = P(id, x, y)
        val idx = ptrs.keys.indexOf(key)
        val action = if (ptrs.size == 1) MotionEvent.ACTION_DOWN
        else MotionEvent.ACTION_POINTER_DOWN or (idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        send(action, now)
    }

    fun move(key: Int, x: Float, y: Float) {
        val p = ptrs[key] ?: return
        p.x = x
        p.y = y
        send(MotionEvent.ACTION_MOVE, SystemClock.uptimeMillis())
    }

    fun up(key: Int) {
        if (!ptrs.containsKey(key)) return
        val idx = ptrs.keys.indexOf(key)
        val action = if (ptrs.size == 1) MotionEvent.ACTION_UP
        else MotionEvent.ACTION_POINTER_UP or (idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        send(action, SystemClock.uptimeMillis())
        ptrs.remove(key)
    }

    fun upAll() {
        for (k in ptrs.keys.toList().asReversed()) up(k)
    }

    private fun send(action: Int, now: Long) {
        val n = ptrs.size
        val props = Array(n) { MotionEvent.PointerProperties() }
        val coords = Array(n) { MotionEvent.PointerCoords() }
        var i = 0
        for (p in ptrs.values) {
            props[i].id = p.id
            props[i].toolType = MotionEvent.TOOL_TYPE_FINGER
            coords[i].x = p.x
            coords[i].y = p.y
            coords[i].pressure = 1f
            coords[i].size = 1f
            i++
        }
        val ev = MotionEvent.obtain(downTime, now, action, n, props, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        Injector.inject(ev)
        ev.recycle()
    }
}
