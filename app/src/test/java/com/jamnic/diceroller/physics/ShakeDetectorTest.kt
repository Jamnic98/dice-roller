package com.jamnic.diceroller.physics

import com.jamnic.diceroller.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

class ShakeDetectorTest {

    private val sampleHz = 100f
    private val dt = 1f / sampleHz
    private val gravity = PhysicsConfig.GRAVITY

    /** Feeds [seconds] of quiet samples (gravity + small noise); returns events. */
    private fun feedQuiet(
        detector: ShakeDetector,
        startT: Float,
        seconds: Float,
        noise: Float = 0.3f,
        random: Random = Random(1),
    ): List<ShakeDetector.ShakeEvent> {
        val events = mutableListOf<ShakeDetector.ShakeEvent>()
        val steps = (seconds * sampleHz).toInt()
        for (i in 0 until steps) {
            val t = startT + i * dt
            val e = detector.feed(
                (random.nextFloat() * 2f - 1f) * noise,
                (random.nextFloat() * 2f - 1f) * noise,
                gravity + (random.nextFloat() * 2f - 1f) * noise,
                t,
            )
            if (e != null) events.add(e)
        }
        return events
    }

    /**
     * Feeds a synthetic shake: quiet baseline, then [burstSeconds] of
     * `amplitude * sin(2*PI*5*t)` on the X axis, then quiet again.
     */
    private fun feedShake(
        detector: ShakeDetector,
        amplitude: Float,
        axis: Vec3 = Vec3.X,
        burstSeconds: Float = 0.4f,
        startT: Float = 0f,
    ): List<ShakeDetector.ShakeEvent> {
        val events = mutableListOf<ShakeDetector.ShakeEvent>()
        var t = startT
        fun feedSample(ax: Float, ay: Float, az: Float) {
            val e = detector.feed(ax, ay, az, t)
            if (e != null) events.add(e)
            t += dt
        }
        repeat((0.3f * sampleHz).toInt()) { feedSample(0f, 0f, gravity) }
        val burstSteps = (burstSeconds * sampleHz).toInt()
        for (i in 0 until burstSteps) {
            val a = amplitude * sin(2f * PI.toFloat() * 5f * (i * dt))
            feedSample(axis.x * a, axis.y * a, gravity + axis.z * a)
        }
        repeat((0.3f * sampleHz).toInt()) { feedSample(0f, 0f, gravity) }
        return events
    }

    @Test
    fun quietSamplesProduceNoEvent() {
        val detector = ShakeDetector()
        val events = feedQuiet(detector, startT = 0f, seconds = 3f)
        assertTrue("quiet samples must not trigger a shake: $events", events.isEmpty())
    }

    @Test
    fun constantGravityProducesNoEvent() {
        val detector = ShakeDetector()
        var t = 0f
        repeat(300) {
            val e = detector.feed(0f, 0f, gravity, t)
            assertTrue("constant gravity must not trigger a shake", e == null)
            t += dt
        }
    }

    @Test
    fun syntheticShakeFiresEventWithValidStrengthAndDirection() {
        val detector = ShakeDetector()
        val events = feedShake(detector, amplitude = 25f)
        assertTrue("synthetic shake must fire at least one event", events.isNotEmpty())
        for (e in events) {
            assertTrue("strength ${e.strength} out of 0..1", e.strength in 0f..1f)
            assertTrue("strength must be positive", e.strength > 0f)
            assertEquals(1f, e.direction.length(), 1e-4f)
            assertTrue(
                "shake along X must dominate X, got ${e.direction}",
                abs(e.direction.x) > 0.8f,
            )
        }
    }

    @Test
    fun strengthScalesWithAmplitude() {
        val weak = feedShake(ShakeDetector(), amplitude = 20f).maxOfOrNull { it.strength }
        val strong = feedShake(ShakeDetector(), amplitude = 40f).maxOfOrNull { it.strength }
        assertTrue("weak shake must fire", weak != null && weak > 0f)
        assertTrue("strong shake must fire", strong != null && strong > 0f)
        assertTrue(
            "stronger shake must give higher strength: weak=$weak strong=$strong",
            strong!! > weak!!,
        )
    }

    @Test
    fun directionReflectsDominantAxis() {
        val events = feedShake(ShakeDetector(), amplitude = 25f, axis = Vec3.Y)
        assertTrue(events.isNotEmpty())
        assertTrue(
            "shake along Y must dominate Y, got ${events.first().direction}",
            abs(events.first().direction.y) > 0.8f,
        )
    }

    @Test
    fun minIntervalSuppressesRapidRepeatedShakes() {
        val detector = ShakeDetector()
        var t = 0f
        val events = mutableListOf<ShakeDetector.ShakeEvent>()

        fun baseline(steps: Int) {
            repeat(steps) {
                val e = detector.feed(0f, 0f, gravity, t)
                if (e != null) events.add(e)
                t += dt
            }
        }

        fun shock() {
            // One sharp sample far above the threshold, then back to baseline.
            val e1 = detector.feed(30f, 0f, gravity, t)
            if (e1 != null) events.add(e1)
            t += dt
            baseline(1)
        }

        baseline(100) // 1s quiet
        shock()       // event 1 at ~t=1.0
        baseline(10)  // 0.1s later
        shock()       // inside the 0.25s cooldown: suppressed
        baseline(100) // 1s quiet (cooldown expires)
        shock()       // event 2

        assertEquals("rapid repeat must be suppressed", 2, events.size)
    }

    @Test
    fun subThresholdShakeProducesNoEvent() {
        // Amplitude 8 m/s^2: magnitude swing ~ sqrt(64+96.2)-9.81 = 3.7 < threshold.
        val events = feedShake(ShakeDetector(), amplitude = 8f)
        assertTrue("sub-threshold shake must not fire: $events", events.isEmpty())
    }

    @Test
    fun resetClearsState() {
        val detector = ShakeDetector()
        feedShake(detector, amplitude = 25f)
        detector.reset()
        val events = feedQuiet(detector, startT = 100f, seconds = 1f)
        assertTrue(events.isEmpty())
    }
}
