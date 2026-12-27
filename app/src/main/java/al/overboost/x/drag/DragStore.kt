package al.overboost.x.drag

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One finished test. */
data class Run(val time: Long, val scale: Int, val speed: Int, val cmPerDp: Float, val results: List<SightResult>) {
    val score: Int get() = if (results.isEmpty()) 0 else results.map { it.score }.average().toInt()
}

/** The setting that scored best in a real test, for one sight. */
data class Best(val value: Int, val score: Int)

data class Player(
    val name: String,
    /** What the player has in Free Fire now, typed in by hand. */
    val values: Map<Sight, Int> = Sight.entries.associateWith { 100 },
    val scale: Int = 200,
    /** Makes the simulator turn as fast as the player's game does. */
    val speed: Int = 100,
    val best: Map<Sight, Best> = emptyMap(),
    /** Newest last. */
    val runs: List<Run> = emptyList(),
)

data class DragBook(val players: List<Player> = listOf(Player("Player 1")), val current: Int = 0) {
    val player: Player get() = players[current.coerceIn(players.indices)]
}

/** Players, their settings and their results. Everything stays on this phone. */
object DragStore {
    private const val KEEP = 30
    private val flow = MutableStateFlow(DragBook())
    private var loaded = false

    fun book(c: Context): StateFlow<DragBook> {
        if (!loaded) {
            loaded = true
            prefs(c).getString("book", null)?.let { read(it) }?.let { flow.value = it }
        }
        return flow
    }

    private fun prefs(c: Context) = c.getSharedPreferences("drag", Context.MODE_PRIVATE)

    private fun set(c: Context, b: DragBook) {
        flow.value = b
        prefs(c).edit().putString("book", write(b)).apply()
    }

    fun edit(c: Context, change: (Player) -> Player) {
        val b = book(c).value
        set(c, b.copy(players = b.players.mapIndexed { i, p -> if (i == b.current) change(p) else p }))
    }

    fun pick(c: Context, i: Int) = set(c, book(c).value.copy(current = i))

    fun add(c: Context, name: String) {
        val b = book(c).value
        set(c, DragBook(b.players + Player(name), b.players.size))
    }

    fun remove(c: Context) {
        val b = book(c).value
        if (b.players.size > 1) set(c, DragBook(b.players.filterIndexed { i, _ -> i != b.current }, 0))
    }

    /** Another scale means other numbers, so the values are converted and old tests are left out of "best". */
    fun rescale(c: Context, scale: Int) = edit(c) { p ->
        if (p.scale == scale) p else p.copy(
            scale = scale,
            values = p.values.mapValues { (_, v) -> (v * scale / p.scale).coerceIn(1, scale) },
            best = p.best.mapValues { (_, b) -> b.copy(value = (b.value * scale / p.scale).coerceIn(1, scale)) },
        )
    }

    fun finish(c: Context, run: Run) = edit(c) { p ->
        val best = p.best.toMutableMap()
        run.results.forEach { r ->
            if (r.drags >= Calibration.MIN_DRAGS && r.score > (best[r.sight]?.score ?: -1)) best[r.sight] = Best(r.value, r.score)
        }
        p.copy(runs = (p.runs + run).takeLast(KEEP), best = best)
    }

    // ---- Storage

    private fun write(b: DragBook): String = JSONObject().put("current", b.current).put("players", JSONArray().also { a ->
        b.players.forEach { p ->
            a.put(JSONObject().put("name", p.name).put("scale", p.scale).put("speed", p.speed)
                .put("values", JSONObject().also { o -> p.values.forEach { (s, v) -> o.put(s.name, v) } })
                .put("best", JSONObject().also { o -> p.best.forEach { (s, v) -> o.put(s.name, JSONArray(listOf(v.value, v.score))) } })
                .put("runs", JSONArray().also { r -> p.runs.forEach { r.put(writeRun(it)) } }))
        }
    }).toString()

    private fun writeRun(r: Run) = JSONObject().put("time", r.time).put("scale", r.scale).put("speed", r.speed)
        .put("cm", r.cmPerDp.toDouble()).put("results", JSONArray().also { a ->
            r.results.forEach { s ->
                a.put(JSONObject().put("sight", s.sight.name).put("i", JSONArray(listOf(
                    s.value, s.tries, s.drags, s.heads, s.bodies, s.reactionMs, s.shortHeads, s.longHeads,
                ))).put("f", JSONArray(listOf(
                    s.error, s.peakSpeed, s.distance, s.angle, s.angleSpread, s.straight, s.shortStroke, s.longStroke, s.strokeSpread,
                ).map { it.toDouble() })))
            }
        })

    private fun sight(n: String) = Sight.entries.firstOrNull { it.name == n }

    private fun read(text: String): DragBook? = try {
        val o = JSONObject(text)
        val a = o.getJSONArray("players")
        val players = (0 until a.length()).map { i ->
            val p = a.getJSONObject(i)
            val v = p.getJSONObject("values")
            val b = p.getJSONObject("best")
            val r = p.getJSONArray("runs")
            Player(
                name = p.getString("name"), scale = p.getInt("scale"), speed = p.getInt("speed"),
                values = Sight.entries.associateWith { v.optInt(it.name, 100) },
                best = Sight.entries.mapNotNull { s -> b.optJSONArray(s.name)?.let { s to Best(it.getInt(0), it.getInt(1)) } }.toMap(),
                runs = (0 until r.length()).map { readRun(r.getJSONObject(it)) },
            )
        }
        if (players.isEmpty()) null else DragBook(players, o.getInt("current").coerceIn(players.indices))
    } catch (e: JSONException) {
        null
    }

    private fun readRun(o: JSONObject): Run {
        val a = o.getJSONArray("results")
        return Run(o.getLong("time"), o.getInt("scale"), o.getInt("speed"), o.getDouble("cm").toFloat(), (0 until a.length()).mapNotNull { k ->
            val r = a.getJSONObject(k)
            val s = sight(r.getString("sight")) ?: return@mapNotNull null
            val i = r.getJSONArray("i")
            val f = r.getJSONArray("f")
            fun n(x: Int) = i.getInt(x)
            fun d(x: Int) = f.getDouble(x).toFloat()
            SightResult(s, n(0), n(1), n(2), n(3), n(4), d(0), n(5), d(1), d(2), d(3), d(4), d(5), d(6), d(7), n(6), n(7), d(8))
        })
    }
}
