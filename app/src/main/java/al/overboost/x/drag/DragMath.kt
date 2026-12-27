package al.overboost.x.drag

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The measuring and the calibration, with nothing from Android in it, so the unit tests can check it.
 * It is statistics on the player's own drags. There is no AI model and nothing is random: the same drags
 * always give the same advice.
 */

/** The five Free Fire settings that change aim. [head] is the radius of the head in the simulator, in dp. */
enum class Sight(val label: String, val head: Float) {
    GENERAL("General", 10f), RED_DOT("Red Dot", 11f), X2("2X Scope", 13f), X4("4X Scope", 15f), SNIPER("Sniper Scope", 17f)
}

/** One position of the finger: time in ms, place in dp. */
data class Sample(val t: Long, val x: Float, val y: Float)

/** Where the head is, seen from the crosshair, when the target appears. Up is negative y. */
data class Task(val sight: Sight, val long: Boolean, val needX: Float, val needY: Float) {
    val need: Float get() = hypot(needX, needY)
}

enum class Hit { HEAD, BODY, MISS }

/** Everything measured in one drag. */
data class Drag(
    val task: Task,
    val hit: Hit,
    /** Distance from the crosshair to the middle of the head at release, in head radii. */
    val error: Float,
    val reactionMs: Int,
    val durationMs: Int,
    /** Fastest 24 ms of the drag, dp per second. */
    val peakSpeed: Float,
    /** Length of the finger's path, dp. */
    val distance: Float,
    /** Angle between the first stroke and the way to the head. Positive is clockwise. */
    val angle: Float,
    /** 1 is a perfectly straight path. */
    val straight: Float,
    /**
     * How far the first stroke carried the crosshair, as a share of the way to the head. Corrections that
     * follow are left out: they come from the eye, and only the first stroke shows what the hand expects.
     */
    val firstStroke: Float,
)

object DragMath {
    /** The crosshair moves this many dp for one dp of finger when a setting is at its maximum. */
    const val FULL_GAIN = 1.8f
    private const val ONSET = 3f
    private const val WINDOW = 24L

    /** Nobody reacts faster than this. An earlier start was a guess. */
    const val FASTEST_REACTION = 90

    fun gain(value: Int, scale: Int, speed: Int) = FULL_GAIN * value / scale * speed / 100f

    /** Null when there was no drag, or when it started before the target could be seen. */
    fun measure(task: Task, gain: Float, shownAt: Long, s: List<Sample>): Drag? {
        if (s.size < 3) return null
        val from = s.first()
        val onset = s.firstOrNull { hypot(it.x - from.x, it.y - from.y) >= ONSET } ?: return null
        val reaction = (onset.t - shownAt).toInt()
        if (reaction < FASTEST_REACTION) return null
        val moving = s.dropWhile { it.t < onset.t }
        val end = s.last()

        val speeds = moving.indices.map { i -> speedAt(moving, i) }
        val peakAt = speeds.indices.maxByOrNull { speeds[it] } ?: return null
        val peak = speeds[peakAt]
        // The first stroke is over when the finger has slowed to a fifth of its best speed.
        val stop = (peakAt until moving.size).firstOrNull { speeds[it] < peak * 0.2f } ?: moving.lastIndex
        val first = moving[stop]

        val fx = (first.x - from.x) * gain
        val fy = (first.y - from.y) * gain
        val ex = (end.x - from.x) * gain - task.needX
        val ey = (end.y - from.y) * gain - task.needY
        val head = task.sight.head
        val miss = hypot(ex, ey)
        var path = 0f
        for (i in 1 until s.size) path += hypot(s[i].x - s[i - 1].x, s[i].y - s[i - 1].y)
        var angle = Math.toDegrees((atan2(fy, fx) - atan2(task.needY, task.needX)).toDouble()).toFloat()
        if (angle > 180) angle -= 360
        if (angle < -180) angle += 360
        return Drag(
            task = task,
            hit = when {
                miss <= head -> Hit.HEAD
                abs(ex) <= head * 1.7f && ey > 0 && ey <= head * 6.5f -> Hit.BODY
                else -> Hit.MISS
            },
            error = miss / head,
            reactionMs = reaction,
            durationMs = (end.t - onset.t).toInt(),
            peakSpeed = peak,
            distance = path,
            angle = angle,
            straight = if (path > 0) (hypot(end.x - from.x, end.y - from.y) / path).coerceIn(0f, 1f) else 0f,
            firstStroke = (fx * task.needX + fy * task.needY) / (task.need * task.need),
        )
    }

    private fun speedAt(s: List<Sample>, i: Int): Float {
        var j = i
        while (j > 0 && s[i].t - s[j].t < WINDOW) j--
        val dt = s[i].t - s[j].t
        return if (dt <= 0) 0f else hypot(s[i].x - s[j].x, s[i].y - s[j].y) * 1000f / dt
    }

    fun median(v: List<Float>): Float {
        if (v.isEmpty()) return 0f
        val s = v.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    /** Spread that one wild drag cannot blow up: the scaled median distance from the median. */
    fun spread(v: List<Float>): Float {
        val m = median(v)
        return 1.4826f * median(v.map { abs(it - m) })
    }
}

/** What one sight showed in one test. [tries] also counts targets that got no drag. */
data class SightResult(
    val sight: Sight,
    val value: Int,
    val tries: Int,
    val drags: Int,
    val heads: Int,
    val bodies: Int,
    val error: Float,
    val reactionMs: Int,
    val peakSpeed: Float,
    val distance: Float,
    val angle: Float,
    val angleSpread: Float,
    val straight: Float,
    val shortStroke: Float,
    val longStroke: Float,
    val shortHeads: Int,
    val longHeads: Int,
    val strokeSpread: Float,
) {
    /**
     * 0 to 100. Half is hits, a fifth is how close the drags ended, and the rest is a steady stroke length,
     * a steady direction and reaction.
     */
    val score: Int
        get() {
            if (tries == 0 || drags == 0) return 0
            val hits = (heads + 0.35f * bodies) / tries
            val close = 1f / (1f + (error / 1.5f) * (error / 1.5f))
            val steady = 1f - min(1f, strokeSpread / 0.4f)
            val aim = 1f - min(1f, (abs(angle) + angleSpread) / 30f)
            val quick = ((700f - reactionMs) / 450f).coerceIn(0f, 1f)
            return (50 * hits + 20 * close + 12 * steady + 10 * aim + 8 * quick).roundToInt().coerceIn(0, 100)
        }

    companion object {
        fun of(sight: Sight, value: Int, tries: Int, d: List<Drag>): SightResult {
            val near = d.filter { !it.task.long }
            val far = d.filter { it.task.long }
            val strokes = d.map { it.firstStroke }
            return SightResult(
                sight, value, tries, d.size,
                heads = d.count { it.hit == Hit.HEAD }, bodies = d.count { it.hit == Hit.BODY },
                error = DragMath.median(d.map { it.error }),
                reactionMs = DragMath.median(d.map { it.reactionMs.toFloat() }).roundToInt(),
                peakSpeed = DragMath.median(d.map { it.peakSpeed }),
                distance = DragMath.median(d.map { it.distance }),
                angle = DragMath.median(d.map { it.angle }), angleSpread = DragMath.spread(d.map { it.angle }),
                straight = DragMath.median(d.map { it.straight }),
                shortStroke = DragMath.median(near.map { it.firstStroke }), longStroke = DragMath.median(far.map { it.firstStroke }),
                shortHeads = near.count { it.hit == Hit.HEAD }, longHeads = far.count { it.hit == Hit.HEAD },
                strokeSpread = DragMath.spread(strokes),
            )
        }
    }
}

enum class Trust(val label: String) { LOW("Low"), MEDIUM("Medium"), HIGH("High") }

data class Advice(val sight: Sight, val now: Int, val next: Int, val trust: Trust, val why: String)

object Calibration {
    const val MIN_DRAGS = 4

    /** One test may not move a setting further than this, so a bad test cannot ruin it. */
    private val STEP = ln(1.30f)

    /** Differences this small are within what a steady hand does anyway. */
    private val CLOSE_ENOUGH = ln(1.05f)

    /**
     * If the first stroke carries the crosshair 1.2 times the way, the hand expects a setting 1.2 times lower.
     * The correction is that ratio, made smaller when there are few drags or when they differ a lot.
     * Null when there is too little to go on.
     */
    fun advise(r: SightResult, scale: Int): Advice? {
        if (r.drags < MIN_DRAGS) return null
        val parts = listOf(r.shortStroke, r.longStroke).filter { it > 0.05f }
        if (parts.isEmpty()) return null
        val off = parts.map { ln(it) }.average().toFloat()
        val noise = r.strokeSpread / 0.3f
        val weight = r.drags / (r.drags + 2f) / (1f + noise * noise)
        val trust = if (weight >= 0.6f) Trust.HIGH else if (weight >= 0.35f) Trust.MEDIUM else Trust.LOW
        val pct = ((exp(off) - 1) * 100).roundToInt()
        val split = parts.size == 2 && ln(parts[0]) * ln(parts[1]) < 0 && abs(ln(parts[0] / parts[1])) > ln(1.25f)
        if (abs(off) < CLOSE_ENOUGH) {
            return Advice(r.sight, r.value, r.value, trust, if (split) splitText(parts) else "Your first stroke already stops at the head. Keep it.")
        }
        val change = (-off * weight).coerceIn(-STEP, STEP)
        val next = (r.value * exp(change)).roundToInt().coerceIn(1, scale)
        val why = when {
            split -> splitText(parts)
            next == r.value && r.value == scale -> "Your drags stop short, but the setting is at its maximum. Use longer drags."
            pct > 0 -> "Your first stroke goes $pct% past the head."
            else -> "Your first stroke stops ${-pct}% before the head."
        }
        return Advice(r.sight, r.value, next, trust, why)
    }

    private fun splitText(p: List<Float>) =
        if (p[0] > p[1]) "Short drags go too far and long drags stop short. One setting cannot fix both, so practise the length."
        else "Short drags stop early and long drags go too far. One setting cannot fix both, so practise the length."
}

/** The order of targets. Fixed, so that two tests can be compared. */
object Course {
    const val PER_SIGHT = 8
    private val angles = floatArrayOf(0f, 14f, -14f, 26f, -26f, 8f, -8f, 0f)

    /** [side] is the short side of the screen in dp. */
    fun tasks(sights: List<Sight>, side: Float): List<Task> = sights.flatMap { s ->
        (0 until PER_SIGHT).map { i ->
            val long = i % 2 == 1
            val d = side * (if (long) 0.34f else 0.17f)
            val a = Math.toRadians(angles[(i + s.ordinal) % angles.size].toDouble())
            Task(s, long, (d * sin(a)).toFloat(), (-d * cos(a)).toFloat())
        }
    }

    /** Waiting time before a target. It varies so that it cannot be guessed, and is the same in every test. */
    fun waitMs(i: Int): Long = 700L + (i * 379L) % 900L
}
