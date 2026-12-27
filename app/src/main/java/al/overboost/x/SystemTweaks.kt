package al.overboost.x

import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context

/** ON was read back from the phone. ASKED was sent, but Android has not confirmed it. OFF did not happen. */
enum class State(val label: String) { ON("On"), ASKED("Asked"), OFF("Off") }

data class ReportLine(val text: String, val state: State)

/**
 * The system settings a session changes. The old state is stored first. Nothing here reports success by
 * itself: [lines] asks the phone every time, so the report says what is true at that moment.
 */
object SystemTweaks {
    private const val DND = "dnd"
    private const val SYNC = "sync"
    private fun prefs(c: Context) = c.getSharedPreferences("session", Context.MODE_PRIVATE)
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    fun dndAllowed(c: Context): Boolean = nm(c).isNotificationPolicyAccessGranted
    fun isQuiet(c: Context): Boolean = nm(c).currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    fun syncs(): Boolean = ContentResolver.getMasterSyncAutomatically()

    fun pendingRestore(c: Context): Boolean = prefs(c).all.isNotEmpty()

    fun apply(c: Context, s: GameSettings) {
        if (s.dnd && dndAllowed(c) && !isQuiet(c)) {
            // Written before the change, so it can be undone even if the phone stops the app in between.
            prefs(c).edit().putBoolean(DND, true).commit()
            attempt { nm(c).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) }
        }
        if (s.pauseSync && syncs()) {
            prefs(c).edit().putBoolean(SYNC, true).commit()
            attempt { ContentResolver.setMasterSyncAutomatically(false) }
        }
    }

    fun lines(c: Context, s: GameSettings): List<ReportLine> = buildList {
        val p = prefs(c)
        if (s.dnd) add(
            when {
                !dndAllowed(c) -> ReportLine("Do Not Disturb unchanged: not allowed yet", State.OFF)
                !isQuiet(c) -> ReportLine("Do Not Disturb is off: the phone refused it or it was turned off", State.OFF)
                p.contains(DND) -> ReportLine("Do Not Disturb is on", State.ON)
                else -> ReportLine("Do Not Disturb was already on", State.ON)
            },
        )
        if (s.pauseSync) add(
            when {
                syncs() -> ReportLine("Background sync is running: the phone refused the pause or it was turned on", State.OFF)
                p.contains(SYNC) -> ReportLine("Background sync is paused", State.ON)
                else -> ReportLine("Background sync was already off", State.ON)
            },
        )
    }

    /** What a restore tried to put back. Ask [missing] a moment later whether the phone did it. */
    class Restored(private val dnd: Boolean, private val sync: Boolean) {
        fun missing(c: Context): List<String> = buildList {
            if (dnd && isQuiet(c)) add("Do Not Disturb")
            if (sync && !syncs()) add("Background sync")
        }
    }

    fun restore(c: Context): Restored? {
        val p = prefs(c)
        if (p.all.isEmpty()) return null
        val done = Restored(p.getBoolean(DND, false), p.getBoolean(SYNC, false))
        if (p.getBoolean(DND, false)) attempt { nm(c).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
        if (p.getBoolean(SYNC, false)) attempt { ContentResolver.setMasterSyncAutomatically(true) }
        p.edit().clear().commit()
        return done
    }

    /** A refusal is not hidden: whoever reads the value afterwards sees that nothing changed. */
    private fun attempt(change: () -> Unit) = try {
        change()
    } catch (e: SecurityException) {
        Unit
    }
}
