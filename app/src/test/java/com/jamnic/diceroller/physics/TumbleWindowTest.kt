package com.jamnic.diceroller.physics

import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Locks the user-requested roll feel:
 * - a thrown roll keeps visibly tumbling for the full minimum window
 *   ([PhysicsConfig.MIN_TUMBLE_SECONDS]) — no more 0.1 s slides — and then
 *   decelerates and settles, for a ~3 s total roll;
 * - continued shaking ([energize]) keeps the dice rolling indefinitely with
 *   the SAME picked result, and when the shaking stops they decelerate and
 *   settle on that result;
 * - energize is capped so vigorous shaking cannot run away.
 */
class TumbleWindowTest {

    private val dt = 1f / 60f
    private val boundary = 100f
    private val dieRadius = 20f

    private fun newEngine(seed: Long, dice: Int = 1): PhysicsEngine =
        PhysicsEngine(Random(seed), Polyhedra.D6).apply {
            setGeometry(boundaryRadiusDp = boundary, dieRadiusDp = dieRadius)
            if (dice > 1) setDieCount(dice)
        }

    private fun distFromCenter(d: DieBody): Float =
        sqrt(d.position.x * d.position.x + d.position.y * d.position.y)

    private fun assertContained(engine: PhysicsEngine, ctx: String) {
        for (d in engine.dice) {
            assertTrue(
                "$ctx: die outside boundary (dist=${distFromCenter(d)})",
                distFromCenter(d) + d.radius <= boundary + 0.01f,
            )
        }
    }

    @Test
    fun weakThrowKeepsTumblingForFullWindowThenSettles() {
        repeat(30) { seed ->
            val engine = newEngine(seed.toLong())
            engine.throwDie(value = 3, strength = 0.2f, direction = Vec3(1f, 0.3f, 0f))
            var t = 0f
            var maxSpinInWindow = 0f
            while (!engine.die.settled && t < PhysicsConfig.MIN_TUMBLE_SECONDS + 4f) {
                engine.step(dt)
                t += dt
                assertContained(engine, "seed $seed t=$t")
                if (t < PhysicsConfig.MIN_TUMBLE_SECONDS - 0.02f) {
                    assertTrue(
                        "seed $seed settled early at t=$t (window is ${PhysicsConfig.MIN_TUMBLE_SECONDS}s)",
                        !engine.die.settled,
                    )
                    maxSpinInWindow = maxOf(maxSpinInWindow, engine.die.angularVelocity.length())
                }
            }
            assertTrue("seed $seed did not settle", engine.die.settled)
            assertTrue(
                "seed $seed barely tumbled during the window (max spin $maxSpinInWindow rad/s)",
                maxSpinInWindow >= 2f,
            )
            // Landed on the picked value, face up.
            val n = engine.die.orientation.rotate(Polyhedra.D6.faceNormalForValue(3)).normalized()
            assertTrue("seed $seed not face-up: dotZ=${n.dot(Vec3.Z)}", n.dot(Vec3.Z) > 0.99f)
        }
    }

    @Test
    fun tapStyleRollLastsAboutThreeSeconds() {
        val settleTimes = mutableListOf<Float>()
        repeat(40) { seed ->
            val engine = newEngine(seed.toLong() * 7 + 1)
            val angle = (seed % 8) * PI.toFloat() / 4f
            engine.throwDie(
                value = (seed % 6) + 1,
                strength = PhysicsConfig.TAP_THROW_STRENGTH,
                direction = Vec3(cos(angle), sin(angle), 0f),
            )
            var t = 0f
            while (!engine.die.settled && t < 10f) {
                engine.step(dt)
                t += dt
            }
            assertTrue("seed $seed did not settle", engine.die.settled)
            settleTimes.add(t)
        }
        val min = settleTimes.minOrNull()!!
        val max = settleTimes.maxOrNull()!!
        // No more instant slides: every roll tumbles at least the full window...
        assertTrue("fastest roll ${min}s < window ${PhysicsConfig.MIN_TUMBLE_SECONDS}s",
            min >= PhysicsConfig.MIN_TUMBLE_SECONDS)
        // ...and none drags on far past ~3 s.
        assertTrue("slowest roll ${max}s too long", max <= PhysicsConfig.MIN_TUMBLE_SECONDS + 3.5f)
        println("tap-style roll settle times: min=$min s max=$max s " +
            "(window ${PhysicsConfig.MIN_TUMBLE_SECONDS}s)")
    }

    @Test
    fun continuedShakingKeepsRollingThenDeceleratesOnSameResult() {
        val engine = newEngine(99L, dice = 2)
        engine.throwAll(listOf(3, 5), strength = 0.5f, direction = Vec3.X)
        val targets = engine.dice.map { it.targetValue }
        var t = 0f
        while (t < 0.5f) { engine.step(dt); t += dt }

        // Continuous shaking: an energize every 0.3 s for 5 s — the dice must
        // never stop rolling and must keep the SAME picked targets.
        var shakeT = 0f
        while (shakeT < 5f) {
            engine.energize(strength = 0.6f, direction = Vec3(0f, 1f, 0f))
            var sub = 0f
            while (sub < 0.3f) {
                engine.step(dt)
                sub += dt
                shakeT += dt
                assertTrue("dice stopped rolling during continuous shaking at ${shakeT}s",
                    !engine.allSettled)
                assertContained(engine, "shaking t=$shakeT")
            }
        }
        assertEquals("energize must not change the picked result",
            targets, engine.dice.map { it.targetValue })

        // Shaking stops: the dice decelerate and settle on the same result.
        var tail = 0f
        val maxTail = PhysicsConfig.SHAKE_TAIL_SECONDS + 4f
        while (!engine.allSettled && tail < maxTail) {
            engine.step(dt)
            tail += dt
            assertContained(engine, "tail t=$tail")
        }
        assertTrue("did not settle within ${maxTail}s after shaking stopped", engine.allSettled)
        for ((i, d) in engine.dice.withIndex()) {
            val n = d.orientation.rotate(Polyhedra.D6.faceNormalForValue(targets[i])).normalized()
            assertTrue("die $i not face-up after shake session: dotZ=${n.dot(Vec3.Z)}",
                n.dot(Vec3.Z) > 0.99f)
            val b = d.orientation.rotate(Polyhedra.D6.faceForValue(targets[i]).textBaseline)
                .normalized()
            assertTrue("die $i number not upright: dotX=${b.dot(Vec3.X)}", b.dot(Vec3.X) > 0.999f)
        }
    }

    @Test
    fun energizeIsCappedSoVigorousShakingCannotRunAway() {
        val engine = newEngine(5L, dice = 2)
        repeat(40) { engine.energize(strength = 1f, direction = Vec3.X) }
        for (d in engine.dice) {
            assertTrue("speed runaway: ${d.velocity.length()}",
                d.velocity.length() <= PhysicsConfig.ENERGIZE_MAX_SPEED_DP + 1e-3f)
            assertTrue("spin runaway: ${d.angularVelocity.length()}",
                d.angularVelocity.length() <= PhysicsConfig.ENERGIZE_MAX_SPIN_RAD_S + 1e-3f)
            assertTrue("free spin runaway: ${d.angularVelocity.length()}",
                d.angularVelocity.length() <= PhysicsConfig.ENERGIZE_MAX_SPIN_RAD_S + 1e-3f)
        }
        // ...and it still settles afterwards.
        var t = 0f
        while (!engine.allSettled && t < 10f) { engine.step(dt); t += dt }
        assertTrue("did not settle after capped energizes", engine.allSettled)
    }
}
