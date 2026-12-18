package com.playora.mausmap

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private lateinit var status: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val refresher = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    private val permListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) Bridge.bind(this)
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permListener)

        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * dp).toInt(), (24 * dp).toInt(), (20 * dp).toInt(), (24 * dp).toInt())
            setBackgroundColor(Color.parseColor("#12131A"))
        }
        fun text(s: String, size: Float, bold: Boolean = false, color: String = "#FFFFFF") =
            TextView(this).apply {
                text = s
                textSize = size
                setTextColor(Color.parseColor(color))
                if (bold) typeface = Typeface.DEFAULT_BOLD
                setPadding(0, (6 * dp).toInt(), 0, (6 * dp).toInt())
            }
        fun button(s: String, onClick: () -> Unit) = Button(this).apply {
            text = s
            isAllCaps = false
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * dp).toInt() }
        }

        root.addView(text("MausMap v${BuildConfig.VERSION_NAME}", 26f, bold = true))
        root.addView(text("Luaj me tastierë dhe maus në telefon", 15f, color = "#AAB0C0"))
        status = text("", 14f, color = "#7CFFB2")
        root.addView(status)

        root.addView(button("1. Lidhu me Shizuku") { connectShizuku() })
        root.addView(button("2. Jep leje për overlay") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        root.addView(button("3. Nis butonin lundrues") { startBubble() })
        root.addView(button("Ndal gjithçka") {
            Bridge.setEnabled(false)
            stopService(Intent(this, OverlayService::class.java))
            Toast.makeText(this, "U ndal", Toast.LENGTH_SHORT).show()
        })

        root.addView(text("Si përdoret", 18f, bold = true).apply { setPadding(0, (20 * dp).toInt(), 0, 0) })
        root.addView(text(HELP, 14f, color = "#D0D4E0"))

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        Bridge.bind(this)
        handler.post(refresher)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresher)
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener)
        super.onDestroy()
    }

    private fun connectShizuku() {
        when (Bridge.state()) {
            Bridge.State.NO_SHIZUKU -> {
                Toast.makeText(this, "Instalo dhe nis Shizuku fillimisht", Toast.LENGTH_LONG).show()
                val launch = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                val intent = launch ?: Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api"))
                try { startActivity(intent) } catch (_: Throwable) {}
            }
            Bridge.State.NO_PERMISSION -> Shizuku.requestPermission(1)
            Bridge.State.READY -> {
                Bridge.bind(this)
                Toast.makeText(this, "Shizuku është gati", Toast.LENGTH_SHORT).show()
            }
        }
        refresh()
    }

    private fun startBubble() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Jep lejen për overlay (hapi 2)", Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        val i = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
        Toast.makeText(this, "Hap lojën dhe shtyp butonin M", Toast.LENGTH_LONG).show()
    }

    private fun refresh() {
        val sb = StringBuilder()
        sb.append(when (Bridge.state()) {
            Bridge.State.NO_SHIZUKU -> "✗ Shizuku nuk po punon"
            Bridge.State.NO_PERMISSION -> "✗ Shizuku pa leje"
            Bridge.State.READY -> "✓ Shizuku gati"
        }).append('\n')
        sb.append(if (Settings.canDrawOverlays(this)) "✓ Leje overlay" else "✗ Pa leje overlay").append('\n')
        if (Bridge.service != null) {
            sb.append("✓ Shërbimi aktiv — ").append(if (Bridge.isEnabled()) "MAPIMI NDEZUR" else "mapimi fikur").append('\n')
            Bridge.status()?.let { sb.append(it).append('\n') }
        } else {
            sb.append("… Shërbimi jo i lidhur\n")
        }
        Bridge.lastError?.let { sb.append("Gabim: ").append(it) }
        status.text = sb.toString().trim()
    }

    companion object {
        private val HELP = """
            1) Instalo Shizuku nga Play Store dhe nise me "Wireless debugging" (s'duhet kompjuter).
            2) Këtu shtyp "Lidhu me Shizuku" dhe lejo.
            3) Jep lejen e overlay dhe nis butonin lundrues.
            4) Lidh tastierën dhe mausin (OTG ose Bluetooth).
            5) Hap lojën horizontalisht, shtyp butonin "M" që del në ekran dhe vendos butonat mbi butonat e lojës. Shtyp "Ruaj".
            6) Shtyp tastin ` (poshtë Esc, ku është ~) për ta NDEZUR ose FIKUR mapimin. Ose mbaj shtypur butonin M.

            • W A S D = lëvizja (joystick)
            • Mausi = kamera
            • Klik majtas / djathtas dhe çdo tast tjetër = prekje në vendin që zgjodhe

            Kujdes: lojërat me anti-cheat mund ta shohin tastierën/mausin si avantazh. Përdore me rrezikun tënd.
        """.trimIndent()
    }
}
