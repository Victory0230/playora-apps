package al.overboost.x

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.text.Collator

/** Why a game is in the library. */
enum class Found(val label: String) {
    KNOWN("Recognized"),
    DETECTED("Detected as a game"),
    ADDED("Added by you"),
}

/** An installed app that can be opened. [tint] is the main color of its icon. */
data class InstalledApp(val game: Game, val icon: ImageBitmap?, val tint: Int, val found: Found?)

/** Games known by name. Only a help: any app that calls itself a game is found without being listed here. */
object Catalog {
    val games: Map<String, List<String>> = linkedMapOf(
        "Free Fire" to listOf("com.dts.freefireth"),
        "Free Fire MAX" to listOf("com.dts.freefiremax"),
        "PUBG Mobile" to listOf("com.tencent.ig", "com.pubg.krmobile", "com.vng.pubgmobile", "com.rekoo.pubgm"),
        "BGMI" to listOf("com.pubg.imobile"),
        "Call of Duty Mobile" to listOf(
            "com.activision.callofduty.shooter", "com.garena.game.codm", "com.tencent.tmgp.kr.codm", "com.vng.codmvn",
        ),
        "Delta Force" to listOf("com.proxima.dfm", "com.garena.game.df"),
        "Fortnite" to listOf("com.epicgames.fortnite"),
        "Roblox" to listOf("com.roblox.client"),
        "Minecraft" to listOf("com.mojang.minecraftpe"),
        "Mobile Legends" to listOf("com.mobile.legends"),
        "Asphalt Legends" to listOf("com.gameloft.android.ANMP.GloftA9HM"),
        "Genshin Impact" to listOf("com.miHoYo.GenshinImpact"),
        "Honkai: Star Rail" to listOf("com.HoYoverse.hkrpgoversea"),
        "Wuthering Waves" to listOf("com.kurogame.wutheringwaves.global"),
        "Standoff 2" to listOf("com.axlebolt.standoff2"),
        "Blood Strike" to listOf("com.netease.newspike"),
        "Arena Breakout" to listOf("com.proximabeta.mf.uamo"),
        "eFootball" to listOf("jp.konami.pesam"),
        "EA SPORTS FC Mobile" to listOf("com.ea.gp.fifamobile"),
    )
    private val packages = games.values.flatten().toSet()

    /** Regional versions have other package names, so a game with a listed name counts too. */
    fun knows(pkg: String, label: String, isGame: Boolean) =
        pkg in packages || (isGame && games.keys.any { label.contains(it, ignoreCase = true) })
}

/**
 * Finds the games on this phone. It only sees apps with a launcher icon, which the manifest declares in
 * <queries>, so the restricted "see all apps" permission is not needed. Call off the main thread.
 */
class GameLibrary(private val context: Context) {
    private val pm = context.packageManager
    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val icons = HashMap<String, Pair<ImageBitmap?, Int>>()

    private fun set(key: String): Set<String> = prefs.getStringSet(key, null)?.toSet().orEmpty()

    fun add(pkg: String) =
        prefs.edit().putStringSet("added", set("added") + pkg).putStringSet("removed", set("removed") - pkg).apply()

    fun remove(pkg: String) =
        prefs.edit().putStringSet("added", set("added") - pkg).putStringSet("removed", set("removed") + pkg).apply()

    fun games(): List<InstalledApp> {
        val added = set("added")
        val removed = set("removed")
        return launchable().mapNotNull { info ->
            val label = info.loadLabel(pm).toString()
            val isGame = isGame(info)
            val found = when {
                info.packageName in removed -> null
                Catalog.knows(info.packageName, label, isGame) -> Found.KNOWN
                isGame -> Found.DETECTED
                info.packageName in added -> Found.ADDED
                else -> null
            } ?: return@mapNotNull null
            entry(info, label, found)
        }.sortedWith(compareBy<InstalledApp> { it.found }.thenBy(Collator.getInstance()) { it.game.label })
    }

    /** Everything else that can be opened, for adding by hand. */
    fun others(): List<InstalledApp> {
        val shown = games().map { it.game.pkg }.toSet()
        return launchable().filter { it.packageName !in shown }
            .map { entry(it, it.loadLabel(pm).toString(), null) }
            .sortedWith(compareBy(Collator.getInstance()) { it.game.label })
    }

    private fun launchable(): List<ApplicationInfo> =
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.applicationInfo }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }

    /** What the app's own developer declared. */
    @Suppress("DEPRECATION")
    private fun isGame(info: ApplicationInfo) = info.packageName != "com.google.android.play.games" &&
        (info.category == ApplicationInfo.CATEGORY_GAME || info.flags and ApplicationInfo.FLAG_IS_GAME != 0)

    private fun entry(info: ApplicationInfo, label: String, found: Found?): InstalledApp {
        val (icon, tint) = icons.getOrPut(info.packageName) {
            try {
                val d: Drawable = info.loadIcon(pm)
                val b = d.toBitmap(168, 168, Bitmap.Config.ARGB_8888)
                b.asImageBitmap() to mainColor(b)
            } catch (e: RuntimeException) { // a broken icon must not hide the game
                null to DEFAULT_TINT
            }
        }
        return InstalledApp(Game(info.packageName, label), icon, tint, found)
    }

    /** Average of the colorful pixels, made bright enough to glow on a dark card. */
    private fun mainColor(b: Bitmap): Int {
        val hsv = FloatArray(3)
        var r = 0f
        var g = 0f
        var bl = 0f
        var n = 0f
        for (x in 0 until b.width step 8) for (y in 0 until b.height step 8) {
            val c = b.getPixel(x, y)
            if (Color.alpha(c) < 200) continue
            Color.colorToHSV(c, hsv)
            val w = hsv[1] * hsv[2]
            r += Color.red(c) * w
            g += Color.green(c) * w
            bl += Color.blue(c) * w
            n += w
        }
        if (n < 8f) return DEFAULT_TINT
        Color.RGBToHSV((r / n).toInt(), (g / n).toInt(), (bl / n).toInt(), hsv)
        hsv[1] = hsv[1].coerceIn(0.45f, 0.85f)
        hsv[2] = 0.9f
        return Color.HSVToColor(hsv)
    }

    private companion object {
        const val DEFAULT_TINT = 0xFF6E8BFF.toInt()
    }
}
