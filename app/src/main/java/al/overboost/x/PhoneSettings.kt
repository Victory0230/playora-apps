package al.overboost.x

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast

/** Opens settings pages of the phone. Pages that do not exist end in a message, never in a crash. */
object PhoneSettings {
    private const val NO_PAGE = "This phone has no page for that"
    private const val SECURITY = "com.miui.securitycenter"

    val isXiaomi: Boolean = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)

    fun display(c: Context) = openOrSay(c, Intent(Settings.ACTION_DISPLAY_SETTINGS))
    fun batterySaver(c: Context) = openOrSay(c, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
    fun dnd(c: Context) = openOrSay(c, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    fun overlay(c: Context) =
        openOrSay(c, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}")))

    fun notifications(c: Context) = openOrSay(
        c, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName),
    )
    fun appInfo(c: Context) =
        openOrSay(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))

    fun store(c: Context, pkg: String) {
        if (!open(c, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))) {
            openOrSay(c, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
        }
    }

    /** Xiaomi's Game Turbo page is undocumented, so known ways are tried in turn. Android has no common page. */
    fun gameSettings(c: Context) {
        val pm = c.packageManager
        val action = Intent("com.miui.gamebooster.action.ACCESS_MAINACTIVITY")
        val tries = mutableListOf<Intent>()
        pm.resolveActivity(action, 0)?.activityInfo?.takeIf(::usable)?.let { tries += action.setPackage(it.packageName) }
        try {
            pm.getPackageInfo(SECURITY, PackageManager.GET_ACTIVITIES).activities
                ?.filter { usable(it) && it.name.contains("gamebooster", true) && it.name.contains("main", true) }
                ?.forEach { tries += Intent().setClassName(SECURITY, it.name) }
        } catch (e: PackageManager.NameNotFoundException) {
            // Not a Xiaomi phone.
        }
        if (tries.any { open(c, it) }) return
        val security = pm.getLaunchIntentForPackage(SECURITY)
        if (security != null && open(c, security)) say(c, "Tap Game Turbo on this page") else say(c, NO_PAGE)
    }

    private fun usable(a: ActivityInfo) = a.exported && a.enabled && a.permission == null

    private fun openOrSay(c: Context, i: Intent) {
        if (!open(c, i)) say(c, NO_PAGE)
    }

    private fun open(c: Context, i: Intent): Boolean = try {
        if (c !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) // called from the floating icon
        c.startActivity(i)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private fun say(c: Context, text: String) = Toast.makeText(c, text, Toast.LENGTH_LONG).show()
}
