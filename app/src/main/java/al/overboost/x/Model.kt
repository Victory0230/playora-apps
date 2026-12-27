package al.overboost.x

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Any installed app the player treats as a game. Everything is saved under its package name. */
data class Game(val pkg: String, val label: String)

enum class Mode(val label: String, val about: String) {
    PERFORMANCE("Performance", "Up to 120 Hz, quiet, edges protected"),
    BALANCED("Balanced", "Up to 90 Hz, notifications quiet"),
    BATTERY("Battery saver", "60 Hz, lower brightness, sync paused"),
    CUSTOM("Custom", "Your own mix, saved for this game"),
}

enum class EdgeSize(val dp: Int, val label: String) { SMALL(12, "Small"), MEDIUM(22, "Medium"), BIG(34, "Big") }

data class GameSettings(
    // Every one of these does something while a session runs. Nothing is kept only as a note.
    val hud: Boolean = true,
    val frameRate: Int = 60,
    val brightness: Int = 0, // percent; 0 = leave it to the phone
    val dnd: Boolean = false,
    val pauseSync: Boolean = false,
    val edgeGuard: Boolean = false,
    val edgeArea: Int = 0, // index in EdgeSize
) {
    fun toJson(): String = JSONObject()
        .put("hud", hud).put("frameRate", frameRate).put("brightness", brightness)
        .put("dnd", dnd).put("pauseSync", pauseSync)
        .put("edgeGuard", edgeGuard).put("edgeArea", edgeArea).toString()

    companion object {
        val BRIGHTNESS = listOf(0, 20, 40, 60, 80, 100)

        fun fromJson(text: String): GameSettings? = try {
            val j = JSONObject(text)
            val d = GameSettings()
            GameSettings(
                hud = j.optBoolean("hud", d.hud),
                frameRate = j.optInt("frameRate", d.frameRate).takeIf { it in 24..240 } ?: d.frameRate,
                brightness = j.optInt("brightness", d.brightness).takeIf { it in BRIGHTNESS } ?: d.brightness,
                dnd = j.optBoolean("dnd", d.dnd),
                pauseSync = j.optBoolean("pauseSync", d.pauseSync),
                edgeGuard = j.optBoolean("edgeGuard", d.edgeGuard),
                edgeArea = j.optInt("edgeArea", d.edgeArea).coerceIn(0, 2),
            )
        } catch (e: JSONException) {
            null
        }
    }
}

/** One selected mode and one Custom profile per game. */
class ProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)

    /** The last selected game, or null before the first choice. */
    var game: Game?
        get() = when (val pkg = prefs.getString("game", null)) {
            null -> null
            "FREE_FIRE" -> Game("com.dts.freefireth", "Free Fire") // written by v3
            "FREE_FIRE_MAX" -> Game("com.dts.freefiremax", "Free Fire MAX")
            else -> Game(pkg, prefs.getString("game_label", null) ?: pkg)
        }
        set(g) = prefs.edit().putString("game", g?.pkg).putString("game_label", g?.label).apply()

    fun mode(game: Game): Mode =
        Mode.entries.firstOrNull { it.name == prefs.getString("mode_${game.pkg}", null) } ?: Mode.PERFORMANCE

    fun setMode(game: Game, mode: Mode) {
        // The first time Custom is opened it starts from what is on screen.
        if (mode == Mode.CUSTOM && !prefs.contains("custom_${game.pkg}")) saveCustom(game, settings(game))
        prefs.edit().putString("mode_${game.pkg}", mode.name).apply()
    }

    fun settings(game: Game): GameSettings = when (mode(game)) {
        Mode.PERFORMANCE -> GameSettings(frameRate = 120, dnd = true, pauseSync = true, edgeGuard = true)
        Mode.BALANCED -> GameSettings(frameRate = 90, dnd = true)
        Mode.BATTERY -> GameSettings(frameRate = 60, brightness = 40, pauseSync = true)
        Mode.CUSTOM -> prefs.getString("custom_${game.pkg}", null)?.let(GameSettings::fromJson) ?: GameSettings()
    }

    fun saveCustom(game: Game, s: GameSettings) {
        prefs.edit().putString("custom_${game.pkg}", s.toJson())
            .putString("mode_${game.pkg}", Mode.CUSTOM.name).apply()
    }

    fun forget(game: Game) = prefs.edit().remove("custom_${game.pkg}").remove("mode_${game.pkg}").apply()
}

/** A setup the player saved by name: the game's settings and how its panel looks. */
data class SavedSetup(val name: String, val settings: GameSettings, val panel: PanelConfig)

class SetupStore(context: Context) {
    private val prefs = context.getSharedPreferences("setups", Context.MODE_PRIVATE)

    fun all(pkg: String): List<SavedSetup> = try {
        val a = JSONArray(prefs.getString(pkg, "[]"))
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            val s = GameSettings.fromJson(o.getString("settings")) ?: return@mapNotNull null
            SavedSetup(o.getString("name"), s, PanelConfig.fromJson(o.optString("panel")))
        }
    } catch (e: JSONException) {
        emptyList()
    }

    /** Saving under a name that exists replaces it. */
    fun save(pkg: String, setup: SavedSetup) = write(pkg, all(pkg).filter { it.name != setup.name } + setup)

    fun delete(pkg: String, name: String) = write(pkg, all(pkg).filter { it.name != name })

    private fun write(pkg: String, list: List<SavedSetup>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("name", it.name).put("settings", it.settings.toJson()).put("panel", it.panel.toJson()))
        }
        prefs.edit().putString(pkg, a.toString()).apply()
    }
}

enum class PanelItem(val label: String) {
    DISPLAY("Display"), TEMPERATURE("Temperature"), RAM("RAM"), BATTERY("Battery"), CLOCK("Clock")
}

data class PanelConfig(
    val items: Set<PanelItem> = setOf(PanelItem.DISPLAY, PanelItem.TEMPERATURE),
    val size: Int = 100,
    val opacity: Int = 90,
) {
    fun toJson(): String = JSONObject().put("items", JSONArray(items.map { it.name }))
        .put("size", size).put("opacity", opacity).toString()

    companion object {
        const val MIN = 80
        const val MAX = 140

        fun fromJson(text: String?): PanelConfig {
            val d = PanelConfig()
            if (text.isNullOrEmpty()) return d
            return try {
                val j = JSONObject(text)
                val a = j.getJSONArray("items")
                PanelConfig(
                    items = (0 until a.length()).mapNotNull { i -> PanelItem.entries.firstOrNull { it.name == a.getString(i) } }.toSet(),
                    size = j.optInt("size", d.size).coerceIn(MIN, MAX),
                    opacity = j.optInt("opacity", d.opacity).coerceIn(40, 100),
                )
            } catch (e: JSONException) {
                d
            }
        }
    }
}

/** How the floating panel looks in each game. The app edits it and a running panel follows at once. */
object PanelStore {
    private val flows = mutableMapOf<String, MutableStateFlow<PanelConfig>>()

    private fun flow(c: Context, pkg: String) = flows.getOrPut(pkg) {
        val p = c.getSharedPreferences("panel", Context.MODE_PRIVATE)
        MutableStateFlow(p.getString("game_$pkg", null)?.let(PanelConfig::fromJson) ?: v3(p))
    }

    /** v3 had one look for all games. It stays the starting point of every game. */
    private fun v3(p: android.content.SharedPreferences): PanelConfig {
        val d = PanelConfig()
        return PanelConfig(
            items = p.getStringSet("items", null)
                ?.mapNotNull { n -> PanelItem.entries.firstOrNull { it.name == n } }?.toSet() ?: d.items,
            size = p.getInt("size", d.size).coerceIn(PanelConfig.MIN, PanelConfig.MAX),
            opacity = p.getInt("opacity", d.opacity).coerceIn(40, 100),
        )
    }

    fun config(c: Context, pkg: String): StateFlow<PanelConfig> = flow(c, pkg)

    /** Changes the look without storing it, while a finger is still resizing. */
    fun show(c: Context, pkg: String, config: PanelConfig) {
        flow(c, pkg).value = config
    }

    fun save(c: Context, pkg: String, config: PanelConfig) {
        flow(c, pkg).value = config
        c.getSharedPreferences("panel", Context.MODE_PRIVATE).edit().putString("game_$pkg", config.toJson()).apply()
    }
}

/** Battery temperature of the last ten minutes, in memory only. Fed by the app and by a running session. */
object TempHistory {
    private const val SPAN = 10 * 60_000L
    private val flow = MutableStateFlow<List<Pair<Long, Int>>>(emptyList())
    val points: StateFlow<List<Pair<Long, Int>>> = flow

    fun add(now: Long, tenths: Int?) {
        if (tenths == null) return
        val old = flow.value
        if (old.isNotEmpty() && now - old.last().first < 5_000) return
        flow.value = old.filter { now - it.first <= SPAN } + (now to tenths)
    }
}
