package al.overboost.x

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONException
import org.json.JSONObject

enum class Game(val pkg: String, val label: String) {
    FREE_FIRE("com.dts.freefireth", "Free Fire"),
    FREE_FIRE_MAX("com.dts.freefiremax", "Free Fire MAX"),
}

enum class Mode(val label: String, val about: String) {
    PERFORMANCE("Performance", "120 Hz request, quiet, edges protected"),
    BALANCED("Balanced", "90 Hz request, notifications quiet"),
    BATTERY("Battery saver", "60 Hz request, lower brightness"),
    CUSTOM("Custom", "Your own mix, saved for this game"),
}

enum class EdgeSize(val dp: Int, val label: String) { SMALL(12, "Small"), MEDIUM(22, "Medium"), BIG(34, "Big") }

data class GameSettings(
    // Applied for real while a session runs
    val hud: Boolean = true,
    val frameRate: Int = 60,
    val brightness: Int = 0, // percent; 0 = leave it to the phone
    val dnd: Boolean = false,
    val pauseSync: Boolean = false,
    val edgeGuard: Boolean = false,
    val edgeArea: Int = 0, // index in EdgeSize
    // Notes only: no Android API lets an app change these in another game
    val res720: Boolean = false,
    val aniso: Int = 1,
    val texture: Int = 0,
    val lod: Float = 0f,
    val multithread: Boolean = true,
    val gestureTracking: Boolean = true,
    val sensitivity: Int = 1, // 0 low, 1 medium, 2 high
    val stabilization: Boolean = true,
    val smallGestures: Int = 1,
) {
    fun toJson(): String = JSONObject()
        .put("hud", hud).put("frameRate", frameRate).put("brightness", brightness)
        .put("dnd", dnd).put("pauseSync", pauseSync).put("res720", res720)
        .put("aniso", aniso).put("texture", texture).put("lod", lod.toDouble())
        .put("multithread", multithread).put("edgeGuard", edgeGuard).put("edgeArea", edgeArea)
        .put("gestureTracking", gestureTracking).put("sensitivity", sensitivity)
        .put("stabilization", stabilization).put("smallGestures", smallGestures).toString()

    companion object {
        val FRAME_RATES = listOf(30, 60, 90, 120)
        val BRIGHTNESS = listOf(0, 20, 40, 60, 80, 100)
        val ANISO = listOf(1, 2, 4, 8, 16)
        val LOD = (-4..4).map { it / 2f }
        val TEXTURE = listOf("High speed", "Balanced", "High quality")
        val LEVELS = listOf("Low", "Medium", "High")

        fun fromJson(text: String): GameSettings? = try {
            val j = JSONObject(text)
            val d = GameSettings()
            GameSettings(
                hud = j.optBoolean("hud", d.hud),
                frameRate = j.optInt("frameRate", d.frameRate).takeIf { it in FRAME_RATES } ?: d.frameRate,
                brightness = j.optInt("brightness", d.brightness).takeIf { it in BRIGHTNESS } ?: d.brightness,
                dnd = j.optBoolean("dnd", d.dnd),
                pauseSync = j.optBoolean("pauseSync", d.pauseSync),
                edgeGuard = j.optBoolean("edgeGuard", d.edgeGuard),
                edgeArea = j.optInt("edgeArea", d.edgeArea).coerceIn(0, 2),
                res720 = j.optBoolean("res720", d.res720),
                aniso = j.optInt("aniso", d.aniso).takeIf { it in ANISO } ?: d.aniso,
                texture = j.optInt("texture", d.texture).coerceIn(0, 2),
                lod = j.optDouble("lod", 0.0).toFloat().takeIf { it in LOD } ?: d.lod,
                multithread = j.optBoolean("multithread", d.multithread),
                gestureTracking = j.optBoolean("gestureTracking", d.gestureTracking),
                sensitivity = j.optInt("sensitivity", d.sensitivity).coerceIn(0, 2),
                stabilization = j.optBoolean("stabilization", d.stabilization),
                smallGestures = j.optInt("smallGestures", d.smallGestures).coerceIn(0, 2),
            )
        } catch (e: JSONException) {
            null
        }
    }
}

/** One selected mode and one Custom profile per game. */
class ProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)

    /** The game that Start gaming opens, or null before the first choice. */
    var game: Game?
        get() = Game.entries.firstOrNull { it.name == prefs.getString("game", null) }
        set(g) = prefs.edit().putString("game", g?.name).apply()

    fun mode(game: Game): Mode =
        Mode.entries.firstOrNull { it.name == prefs.getString("mode_${game.pkg}", null) } ?: Mode.PERFORMANCE

    fun setMode(game: Game, mode: Mode) {
        // The first time Custom is opened it starts from what is on screen.
        if (mode == Mode.CUSTOM && !prefs.contains("custom_${game.pkg}")) saveCustom(game, settings(game))
        prefs.edit().putString("mode_${game.pkg}", mode.name).apply()
    }

    fun settings(game: Game): GameSettings = when (mode(game)) {
        Mode.PERFORMANCE -> GameSettings(
            frameRate = 120, dnd = true, pauseSync = true, edgeGuard = true, sensitivity = 2,
        )
        Mode.BALANCED -> GameSettings(frameRate = 90, dnd = true, aniso = 4, texture = 1)
        Mode.BATTERY -> GameSettings(frameRate = 60, brightness = 40, pauseSync = true, res720 = true)
        Mode.CUSTOM -> prefs.getString("custom_${game.pkg}", null)?.let(GameSettings::fromJson) ?: GameSettings()
    }

    fun saveCustom(game: Game, s: GameSettings) {
        prefs.edit().putString("custom_${game.pkg}", s.toJson())
            .putString("mode_${game.pkg}", Mode.CUSTOM.name).apply()
    }
}

enum class PanelItem(val label: String) {
    DISPLAY("Display"), TEMPERATURE("Temperature"), RAM("RAM"), BATTERY("Battery"), CLOCK("Clock")
}

data class PanelConfig(
    val items: Set<PanelItem> = setOf(PanelItem.DISPLAY, PanelItem.TEMPERATURE),
    val size: Int = 100,
    val opacity: Int = 90,
)

/** How the floating panel looks. The app edits it and the running panel follows at once. */
object PanelStore {
    private val flow = MutableStateFlow(PanelConfig())
    val config: StateFlow<PanelConfig> = flow
    private var loaded = false

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = c.getSharedPreferences("panel", Context.MODE_PRIVATE)
        val d = PanelConfig()
        flow.value = PanelConfig(
            items = p.getStringSet("items", null)
                ?.mapNotNull { n -> PanelItem.entries.firstOrNull { it.name == n } }?.toSet() ?: d.items,
            size = p.getInt("size", d.size).coerceIn(80, 120),
            opacity = p.getInt("opacity", d.opacity).coerceIn(40, 100),
        )
    }

    fun save(c: Context, config: PanelConfig) {
        flow.value = config
        c.getSharedPreferences("panel", Context.MODE_PRIVATE).edit()
            .putStringSet("items", config.items.map { it.name }.toSet())
            .putInt("size", config.size).putInt("opacity", config.opacity).apply()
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
