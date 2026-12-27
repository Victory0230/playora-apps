package al.overboost.x

import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context

data class ReportLine(val text: String, val ok: Boolean)

/**
 * The system settings a session changes. The old value is stored first, and every change is read
 * back afterwards, so the report says what really happened.
 */
object SystemTweaks {
    private fun prefs(c: Context) = c.getSharedPreferences("session", Context.MODE_PRIVATE)
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    fun dndAllowed(c: Context): Boolean = nm(c).isNotificationPolicyAccessGranted

    fun pendingRestore(c: Context): Boolean = prefs(c).all.isNotEmpty()

    fun apply(c: Context, s: GameSettings): List<ReportLine> = buildList {
        if (s.dnd) add(dnd(c))
        if (s.pauseSync) add(sync(c))
    }

    fun quietNow(c: Context): Boolean =
        nm(c).currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL

    /** The Quiet button of the floating panel. Returns what the phone says afterwards. */
    fun setQuiet(c: Context, on: Boolean): Boolean {
        if (on) {
            dnd(c)
        } else if (prefs(c).getBoolean("dnd", false) && dndAllowed(c)) {
            nm(c).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            prefs(c).edit().remove("dnd").commit()
        }
        return on && dndAllowed(c)
    }

    private fun dnd(c: Context): ReportLine {
        val m = nm(c)
        if (!dndAllowed(c)) return ReportLine("Do Not Disturb unchanged: not allowed yet", false)
        if (m.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) {
            return ReportLine("Do Not Disturb was already on", true)
        }
        prefs(c).edit().putBoolean("dnd", true).commit()
        return try {
            m.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            ReportLine("Do Not Disturb is on", true)
        } catch (e: SecurityException) {
            prefs(c).edit().remove("dnd").commit()
            ReportLine("Do Not Disturb unchanged: the phone refused", false)
        }
    }

    private fun sync(c: Context): ReportLine {
        if (!ContentResolver.getMasterSyncAutomatically()) {
            return ReportLine("Background sync was already off", true)
        }
        prefs(c).edit().putBoolean("sync", true).commit()
        try {
            ContentResolver.setMasterSyncAutomatically(false)
        } catch (e: SecurityException) {
            // Reported below: the value will not have changed.
        }
        if (!ContentResolver.getMasterSyncAutomatically()) return ReportLine("Background sync is paused", true)
        prefs(c).edit().remove("sync").commit()
        return ReportLine("Background sync unchanged: the phone refused", false)
    }

    fun restore(c: Context) {
        val p = prefs(c)
        try {
            if (p.getBoolean("dnd", false) && dndAllowed(c)) {
                nm(c).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            }
            if (p.getBoolean("sync", false)) ContentResolver.setMasterSyncAutomatically(true)
        } catch (e: SecurityException) {
            // Access was taken away during the session; there is nothing left that we may change.
        }
        p.edit().clear().commit()
    }
}
