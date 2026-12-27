package al.overboost.x.drag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

class DragMathTest {
    private val side = 392f

    /**
     * A made-up player whose hand is trained for one setting: it always moves the finger as far as that setting
     * needs, whatever the simulator is set to. The wobble is a fixed list, so the test is the same every time.
     */
    private fun play(sight: Sight, value: Int, trainedFor: Float, wobble: Float, correct: Boolean = false): SightResult {
        val gain = DragMath.gain(value, 200, 100)
        val handGain = DragMath.gain(100, 200, 100) * trainedFor / 100f
        val noise = floatArrayOf(0.6f, -1f, 0.2f, 1f, -0.4f, -0.7f, 0.9f, -0.1f)
        val drags = Course.tasks(listOf(sight), side).mapIndexedNotNull { i, t ->
            val k = 1 + noise[i] * wobble
            DragMath.measure(t, gain, 1000, stroke(t.needX / handGain * k, t.needY / handGain * k, 1300, if (correct) t else null, gain))
        }
        return SightResult.of(sight, value, Course.PER_SIGHT, drags)
    }

    /** A smooth stroke of 160 ms, then, if asked, a slow correction that ends on the head. */
    private fun stroke(dx: Float, dy: Float, at: Long, fix: Task? = null, gain: Float = 1f): List<Sample> {
        val s = mutableListOf(Sample(at - 20, 300f, 300f))
        for (ms in 0..160 step 8) {
            val u = ms / 160f
            val p = 10 * u.pow(3) - 15 * u.pow(4) + 6 * u.pow(5)
            s += Sample(at + ms, 300 + dx * p, 300 + dy * p)
        }
        if (fix != null) {
            val tx = fix.needX / gain
            val ty = fix.needY / gain
            for (ms in 8..400 step 8) s += Sample(at + 160 + ms, 300 + dx + (tx - dx) * ms / 400f, 300 + dy + (ty - dy) * ms / 400f)
        }
        return s
    }

    @Test fun exactDragHitsTheHead() {
        val t = Task(Sight.GENERAL, false, 0f, -80f)
        val d = DragMath.measure(t, 1f, 1000, stroke(0f, -80f, 1300))!!
        assertEquals(Hit.HEAD, d.hit)
        assertEquals(0f, d.error, 0.01f)
        assertEquals(1f, d.firstStroke, 0.05f)
        assertEquals(0f, d.angle, 0.5f)
        assertEquals(1f, d.straight, 0.01f)
        assertEquals(80f, d.distance, 0.5f)
        assertTrue("reaction ${d.reactionMs}", d.reactionMs in 300..360)
    }

    @Test fun shortOfTheHeadIsBodyAndPastItIsMiss() {
        val t = Task(Sight.GENERAL, false, 0f, -80f)
        assertEquals(Hit.BODY, DragMath.measure(t, 1f, 1000, stroke(0f, -50f, 1300))!!.hit)
        assertEquals(Hit.MISS, DragMath.measure(t, 1f, 1000, stroke(0f, -120f, 1300))!!.hit)
    }

    @Test fun directionIsSigned() {
        val t = Task(Sight.GENERAL, false, 0f, -80f)
        assertTrue(DragMath.measure(t, 1f, 1000, stroke(20f, -80f, 1300))!!.angle > 10)
        assertTrue(DragMath.measure(t, 1f, 1000, stroke(-20f, -80f, 1300))!!.angle < -10)
    }

    @Test fun guessesAndTapsAreNotMeasured() {
        val t = Task(Sight.GENERAL, false, 0f, -80f)
        assertNull(DragMath.measure(t, 1f, 1290, stroke(0f, -80f, 1300)))
        assertNull(DragMath.measure(t, 1f, 1000, stroke(0f, -1f, 1300)))
    }

    @Test fun findsTheSettingTheHandIsTrainedFor() {
        for (trained in listOf(70f, 110f, 150f, 185f)) for (start in listOf(60, 100, 190)) {
            var v = start
            repeat(9) { v = Calibration.advise(play(Sight.RED_DOT, v, trained, 0.04f), 200)!!.next }
            assertTrue("trained for $trained, from $start, got $v", abs(v - trained) / trained < 0.08f)
        }
    }

    @Test fun correctionsAfterTheFirstStrokeDoNotHideIt() {
        val r = play(Sight.GENERAL, 150, 100f, 0.03f, correct = true)
        assertEquals("the eye fixed every drag", 8, r.heads)
        assertTrue("still too fast", Calibration.advise(r, 200)!!.next < 135)
    }

    @Test fun unsteadyHandGetsASmallerStepAndLessTrust() {
        val steady = Calibration.advise(play(Sight.GENERAL, 130, 100f, 0.02f), 200)!!
        val shaky = Calibration.advise(play(Sight.GENERAL, 130, 100f, 0.5f), 200)!!
        assertTrue(abs(shaky.next - 130) < abs(steady.next - 130))
        assertEquals(Trust.HIGH, steady.trust)
        assertTrue(shaky.trust < Trust.HIGH)
    }

    @Test fun oneTestNeverMovesASettingTooFar() {
        assertTrue(Calibration.advise(play(Sight.X4, 200, 40f, 0.02f), 200)!!.next >= 153)
        assertTrue(Calibration.advise(play(Sight.X4, 50, 200f, 0.02f), 200)!!.next <= 65)
    }

    @Test fun tooFewDragsGiveNoAdvice() {
        val t = Task(Sight.GENERAL, false, 0f, -80f)
        val d = DragMath.measure(t, 1f, 1000, stroke(0f, -80f, 1300))!!
        assertNull(Calibration.advise(SightResult.of(Sight.GENERAL, 100, 8, listOf(d, d, d)), 200))
        assertNotNull(Calibration.advise(SightResult.of(Sight.GENERAL, 100, 8, listOf(d, d, d, d)), 200))
    }

    @Test fun sameDragsGiveTheSameAdvice() {
        assertEquals(Calibration.advise(play(Sight.X2, 120, 90f, 0.1f), 200), Calibration.advise(play(Sight.X2, 120, 90f, 0.1f), 200))
    }

    @Test fun betterSettingScoresHigher() {
        assertTrue(play(Sight.GENERAL, 100, 100f, 0.05f).score > play(Sight.GENERAL, 160, 100f, 0.05f).score + 20)
    }

    @Test fun everyTargetFitsOnTheScreen() {
        Course.tasks(Sight.entries, side).forEach {
            assertTrue(abs(it.needY) + it.sight.head * 1.2f < side / 2)
            assertEquals(it.long, it.need > side * 0.25f)
        }
        assertEquals(40, Course.tasks(Sight.entries, side).size)
    }
}
