package com.playora.mausmap

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.round

/** Full-screen overlay where the user places the buttons over the game. */
@SuppressLint("ViewConstructor")
class EditorView(
    ctx: Context,
    private val cfg: Config,
    screen: Pair<Int, Int>,
    private val onDone: (save: Boolean, cfg: Config?) -> Unit,
) : FrameLayout(ctx) {

    private val sw = screen.first.toFloat()
    private val sh = screen.second.toFloat()
    private val dp = resources.displayMetrics.density
    private val loc = IntArray(2)
    private var waitingKey = false
    private val hint: TextView
    private val info: TextView
    private val board: Board

    init {
        setBackgroundColor(Color.argb(70, 0, 0, 0))
        isFocusable = true
        isFocusableInTouchMode = true

        board = Board(ctx)
        addView(board, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.argb(200, 18, 19, 26))
            setPadding((4 * dp).toInt(), 0, (4 * dp).toInt(), 0)
        }
        fun btn(label: String, action: () -> Unit) {
            bar.addView(Button(ctx).apply {
                text = label
                isAllCaps = false
                textSize = 12f
                minWidth = 0
                minimumWidth = 0
                setPadding((10 * dp).toInt(), 0, (10 * dp).toInt(), 0)
                setOnClickListener { action() }
            })
        }
        btn("+ Tast") {
            waitingKey = true
            showHint("Shtyp një tast në tastierë…")
        }
        btn("+ Klik M") { addMouse(Codes.BTN_LEFT, "Klik M") }
        btn("+ Klik D") { addMouse(Codes.BTN_RIGHT, "Klik D") }
        btn("Joystick −") { cfg.joyR = max(0.04f, cfg.joyR - 0.01f); changed() }
        btn("Joystick +") { cfg.joyR = minOf(0.30f, cfg.joyR + 0.01f); changed() }
        btn("Ndjesh. −") { cfg.sens = max(0.2f, cfg.sens - 0.1f); changed() }
        btn("Ndjesh. +") { cfg.sens = minOf(5f, cfg.sens + 0.1f); changed() }
        btn("Rivendos") {
            val d = Config.default()
            cfg.keys.clear(); cfg.keys.addAll(d.keys)
            cfg.joyX = d.joyX; cfg.joyY = d.joyY; cfg.joyR = d.joyR
            cfg.lookX = d.lookX; cfg.lookY = d.lookY; cfg.lookR = d.lookR; cfg.sens = d.sens
            changed()
        }
        btn("Anulo") { onDone(false, null) }
        btn("Ruaj ✓") { onDone(true, cfg) }

        val scroll = HorizontalScrollView(ctx).apply { addView(bar) }
        addView(scroll, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL))

        info = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            setBackgroundColor(Color.argb(160, 0, 0, 0))
            setPadding((8 * dp).toInt(), (4 * dp).toInt(), (8 * dp).toInt(), (4 * dp).toInt())
        }
        addView(info, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.START))

        hint = TextView(ctx).apply {
            setTextColor(Color.YELLOW)
            textSize = 18f
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(190, 0, 0, 0))
            setPadding((16 * dp).toInt(), (10 * dp).toInt(), (16 * dp).toInt(), (10 * dp).toInt())
            visibility = View.GONE
        }
        addView(hint, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        updateInfo()
    }

    private fun showHint(s: String?) {
        if (s == null) hint.visibility = View.GONE
        else {
            hint.text = s
            hint.visibility = View.VISIBLE
        }
    }

    private fun changed() {
        updateInfo()
        board.invalidate()
    }

    private fun updateInfo() {
        val portrait = height > width && width > 0
        val s = "Ndjeshmëria: ${round(cfg.sens * 10) / 10}   Joystick: ${round(cfg.joyR * 100).toInt()}   " +
            "Tërhiq rrathët mbi butonat e lojës • Mbaj 1 sek një tast dhe lëshoje për ta fshirë" +
            if (portrait) "\n⚠ Ktheje telefonin horizontal (hap lojën fillimisht)" else ""
        info.text = s
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        post { updateInfo() }
    }

    private fun addMouse(code: Int, label: String) {
        if (cfg.keys.any { it.code == code }) {
            showHint("$label ekziston tashmë")
            postDelayed({ showHint(null) }, 1500)
            return
        }
        cfg.keys.add(KeyPoint(code, label, 0.5f, 0.5f))
        changed()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (waitingKey && event.action == KeyEvent.ACTION_DOWN) {
            val code = linuxCode(event)
            waitingKey = false
            when {
                code <= 0 -> showHint("Ky tast nuk njihet, provo një tjetër")
                code == cfg.toggle -> showHint("Tasti ` përdoret për ndezje/fikje")
                code == cfg.joyUp || code == cfg.joyLeft || code == cfg.joyDown || code == cfg.joyRight ->
                    showHint("W A S D janë për joystick-un")
                cfg.keys.any { it.code == code } -> showHint("Ky tast është vendosur tashmë")
                else -> {
                    val label = KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_")
                    cfg.keys.add(KeyPoint(code, label, 0.5f, 0.5f))
                    showHint(null)
                    changed()
                    return true
                }
            }
            postDelayed({ showHint(null) }, 1500)
            return true
        }
        if (waitingKey) return true
        return super.dispatchKeyEvent(event)
    }

    private fun linuxCode(e: KeyEvent): Int {
        if (e.scanCode > 0) return e.scanCode
        return FALLBACK[e.keyCode] ?: 0
    }

    private sealed class Target {
        class Key(val k: KeyPoint) : Target()
        object Joy : Target()
        object Look : Target()
    }

    private inner class Board(ctx: Context) : View(ctx) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f * dp
        }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        private val keyR = 24 * dp

        private var drag: Target? = null
        private var downAt = 0L
        private var downX = 0f
        private var downY = 0f
        private var moved = false

        private fun vx(nx: Float) = nx * sw - loc[0]
        private fun vy(ny: Float) = ny * sh - loc[1]

        override fun onDraw(c: Canvas) {
            this@EditorView.getLocationOnScreen(loc)

            // Joystick
            val jx = vx(cfg.joyX); val jy = vy(cfg.joyY); val jr = cfg.joyR * sh
            fill.color = Color.argb(60, 61, 90, 254); c.drawCircle(jx, jy, jr, fill)
            stroke.color = Color.argb(230, 120, 150, 255); c.drawCircle(jx, jy, jr, stroke)
            text.textSize = 15 * dp; c.drawText("W A S D", jx, jy + 5 * dp, text)

            // Camera
            val lx = vx(cfg.lookX); val ly = vy(cfg.lookY); val lr = cfg.lookR * sh
            stroke.color = Color.argb(200, 255, 200, 0); c.drawCircle(lx, ly, lr, stroke)
            fill.color = Color.argb(200, 255, 200, 0); c.drawCircle(lx, ly, 10 * dp, fill)
            text.textSize = 13 * dp; c.drawText("Kamera (maus)", lx, ly - 16 * dp, text)

            // Keys
            for (k in cfg.keys) {
                val x = vx(k.x); val y = vy(k.y)
                fill.color = if (k.code == Codes.BTN_LEFT || k.code == Codes.BTN_RIGHT)
                    Color.argb(200, 255, 82, 82) else Color.argb(200, 0, 200, 83)
                c.drawCircle(x, y, keyR, fill)
                stroke.color = Color.WHITE; c.drawCircle(x, y, keyR, stroke)
                text.textSize = if (k.label.length > 4) 10 * dp else 13 * dp
                c.drawText(k.label, x, y + 4 * dp, text)
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    this@EditorView.getLocationOnScreen(loc)
                    val x = e.x; val y = e.y
                    drag = cfg.keys.lastOrNull { hypot(vx(it.x) - x, vy(it.y) - y) < keyR + 6 * dp }
                        ?.let { Target.Key(it) }
                        ?: if (hypot(vx(cfg.joyX) - x, vy(cfg.joyY) - y) < max(36 * dp, cfg.joyR * sh * 0.6f)) Target.Joy
                        else if (hypot(vx(cfg.lookX) - x, vy(cfg.lookY) - y) < 40 * dp) Target.Look
                        else null
                    downAt = SystemClock.uptimeMillis()
                    downX = e.rawX; downY = e.rawY
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val t = drag ?: return true
                    if (hypot(e.rawX - downX, e.rawY - downY) > 6 * dp) moved = true
                    if (!moved) return true
                    val nx = (e.rawX / sw).coerceIn(0f, 1f)
                    val ny = (e.rawY / sh).coerceIn(0f, 1f)
                    when (t) {
                        is Target.Key -> { t.k.x = nx; t.k.y = ny }
                        Target.Joy -> { cfg.joyX = nx; cfg.joyY = ny }
                        Target.Look -> { cfg.lookX = nx; cfg.lookY = ny }
                    }
                    invalidate()
                }
                MotionEvent.ACTION_UP -> {
                    val t = drag
                    if (t is Target.Key && !moved && SystemClock.uptimeMillis() - downAt > 800) {
                        cfg.keys.remove(t.k)
                        invalidate()
                    }
                    drag = null
                }
                MotionEvent.ACTION_CANCEL -> drag = null
            }
            return true
        }
    }

    companion object {
        /** Android keycode -> Linux key code, used when a keyboard reports no scan code. */
        private val FALLBACK: Map<Int, Int> = buildMap {
            val letters = "QWERTYUIOP" to 16
            letters.first.forEachIndexed { i, ch -> put(KeyEvent.KEYCODE_A + (ch - 'A'), letters.second + i) }
            "ASDFGHJKL".forEachIndexed { i, ch -> put(KeyEvent.KEYCODE_A + (ch - 'A'), 30 + i) }
            "ZXCVBNM".forEachIndexed { i, ch -> put(KeyEvent.KEYCODE_A + (ch - 'A'), 44 + i) }
            for (d in 1..9) put(KeyEvent.KEYCODE_0 + d, 1 + d)
            put(KeyEvent.KEYCODE_0, 11)
            put(KeyEvent.KEYCODE_SPACE, 57)
            put(KeyEvent.KEYCODE_TAB, 15)
            put(KeyEvent.KEYCODE_SHIFT_LEFT, 42)
            put(KeyEvent.KEYCODE_CTRL_LEFT, 29)
            put(KeyEvent.KEYCODE_ALT_LEFT, 56)
            put(KeyEvent.KEYCODE_ENTER, 28)
            put(KeyEvent.KEYCODE_ESCAPE, 1)
            put(KeyEvent.KEYCODE_GRAVE, 41)
        }
    }
}
