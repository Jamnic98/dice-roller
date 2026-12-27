package com.jamnic.diceroller.physics

import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Quaternion
import com.jamnic.diceroller.geometry.Vec3
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Locks the settle behavior: the die decelerates onto the rolled face and the
 * number then rotates into view around the Z axis ONLY (the axis pointing out
 * through the screen) — no flipping around any other axis, no acceleration
 * after the die has slowed down.
 *
 * Metrics per throw:
 * - settles within bounded time, landing exactly face-up AND number-upright;
 * - after the die has visibly slowed (spin < 1 rad/s): the winning face normal
 *   never tilts further away from +Z by more than [MAX_NORMAL_FLARE_DEG], and
 *   the total rotation around axes OTHER than Z stays under
 *   [MAX_NON_Z_ROTATION_DEG] (the in-plane Z presentation spin is allowed).
 */
class SettleBehaviorTest {

    private val dt = 1f / 60f
    private val maxSimSeconds = 10f

    companion object {
        const val SLOW_SPIN_RAD_S = 1.0f
        const val MAX_NORMAL_FLARE_DEG = 8f
        const val MAX_NON_Z_ROTATION_DEG = 15f
        /** Early frame delta may not exceed this multiple of the throw spin alone. */
        const val MAX_EARLY_DELTA_SPIN_MULTIPLE = 2.6f
    }

    private fun angleDeg(a: Quaternion, b: Quaternion): Float {
        val dot = abs(a.dot(b)).coerceIn(0f, 1f)
        return Math.toDegrees((2f * acos(dot)).toDouble()).toFloat()
    }

    /** Fraction of a delta rotation that is around axes other than Z. */
    private fun nonZFraction(delta: Quaternion): Float {
        val vlen = sqrt(delta.x * delta.x + delta.y * delta.y + delta.z * delta.z)
        if (vlen < 1e-6f) return 0f
        return sqrt(delta.x * delta.x + delta.y * delta.y) / vlen
    }

    private data class Metrics(
        val settleSeconds: Float,
        val normalFlareDeg: Float,
        val nonZRotationDeg: Float,
        val earlyFrameDeltaDeg: Float,
        val finalNormalDotZ: Float,
        val finalBaselineDotX: Float,
    )

    private fun runThrow(engine: PhysicsEngine, solid: Polyhedra.Solid, value: Int): Metrics {
        // Bound: steering may at most ~double the tumble speed (share 1.5 + spin).
        val spin0 = engine.die.angularVelocity.length()
        val earlyBoundDeg = MAX_EARLY_DELTA_SPIN_MULTIPLE * spin0 * dt * (180f / Math.PI.toFloat()) + 2f
        var t = 0f
        var slowReached = false
        var normalAngleAtSlow = 0f
        var maxNormalAngleAfterSlow = 0f
        var nonZDeg = 0f
        var earlyMaxDelta = 0f
        var prev = engine.die.orientation
        while (!engine.die.settled && t < maxSimSeconds) {
            engine.step(dt)
            t += dt
            val now = engine.die.orientation
            val spin = engine.die.angularVelocity.length()
            val n = now.rotate(solid.faceNormalForValue(value)).normalized()
            val normalAngle = Math.toDegrees(acos(n.dot(Vec3.Z).coerceIn(-1f, 1f)).toDouble()).toFloat()
            if (!slowReached && spin < SLOW_SPIN_RAD_S) {
                slowReached = true
                normalAngleAtSlow = normalAngle
            }
            val frameDelta = angleDeg(prev, now)
            if (t <= 0.3f && frameDelta > earlyMaxDelta) earlyMaxDelta = frameDelta
            if (slowReached) {
                if (normalAngle > maxNormalAngleAfterSlow) maxNormalAngleAfterSlow = normalAngle
                val delta = now * prev.conjugate()
                nonZDeg += frameDelta * nonZFraction(delta)
            }
            prev = now
        }
        assertTrue("did not settle within ${maxSimSeconds}s", engine.die.settled)
        assertTrue("snap at throw time: ${earlyMaxDelta} deg/frame > $earlyBoundDeg bound",
            earlyMaxDelta <= earlyBoundDeg)
        val q = engine.die.orientation
        val nFinal = q.rotate(solid.faceNormalForValue(value)).normalized()
        val baseline = q.rotate(solid.faceForValue(value).textBaseline).normalized()
        return Metrics(
            settleSeconds = t,
            normalFlareDeg = maxNormalAngleAfterSlow - normalAngleAtSlow,
            nonZRotationDeg = nonZDeg,
            earlyFrameDeltaDeg = earlyMaxDelta,
            finalNormalDotZ = nFinal.dot(Vec3.Z),
            finalBaselineDotX = baseline.dot(Vec3.X),
        )
    }

    @Test
    fun diesSettleFaceUpThenNumberRotatesIntoViewAroundZOnly() {
        val solid = Polyhedra.D6
        var worstFlare = 0f
        var worstNonZ = 0f
        var worstSettle = 0f
        var worstEarly = 0f
        var worstDesc = ""
        for (strength in listOf(0.3f, 0.5f, 0.8f, 1.0f)) {
            for (value in 1..6) {
                repeat(8) { seed ->
                    val engine = PhysicsEngine(Random(seed.toLong() * 3 + value), solid)
                    engine.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
                    engine.throwDie(value, strength, Vec3(1f, 0.2f, 0f))
                    val m = runThrow(engine, solid, value)
                    val desc = "strength=$strength value=$value seed=$seed"
                    if (m.normalFlareDeg > worstFlare) { worstFlare = m.normalFlareDeg; worstDesc = desc }
                    if (m.nonZRotationDeg > worstNonZ) worstNonZ = m.nonZRotationDeg
                    if (m.settleSeconds > worstSettle) worstSettle = m.settleSeconds
                    if (m.earlyFrameDeltaDeg > worstEarly) worstEarly = m.earlyFrameDeltaDeg
                    assertTrue("face not up at rest ($desc): dotZ=${m.finalNormalDotZ}",
                        m.finalNormalDotZ > 0.999f)
                    assertTrue("number not upright at rest ($desc): dotX=${m.finalBaselineDotX}",
                        m.finalBaselineDotX > 0.999f)
                    assertTrue("face flipped away after slowdown ($desc): flare=${m.normalFlareDeg} deg",
                        m.normalFlareDeg <= MAX_NORMAL_FLARE_DEG)
                    assertTrue("non-Z rotation after slowdown ($desc): ${m.nonZRotationDeg} deg",
                        m.nonZRotationDeg <= MAX_NON_Z_ROTATION_DEG)
                }
            }
        }
        println("worst normal flare after slow: $worstFlare deg; worst non-Z rotation: $worstNonZ deg; " +
            "worst early frame delta: $worstEarly deg; slowest settle: $worstSettle s ($worstDesc)")
    }

    @Test
    fun inPlaceTumbleAlsoPresentsFaceUpAndUpright() {
        val solid = Polyhedra.D6
        for (value in 1..6) {
            repeat(8) { seed ->
                val engine = PhysicsEngine(Random(seed.toLong() * 5 + value), solid)
                engine.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
                engine.roll(value)
                val m = runThrow(engine, solid, value)
                assertTrue("in-place: face not up (dotZ=${m.finalNormalDotZ})", m.finalNormalDotZ > 0.999f)
                assertTrue("in-place: number not upright (dotX=${m.finalBaselineDotX})",
                    m.finalBaselineDotX > 0.999f)
                assertTrue("in-place: non-Z rotation ${m.nonZRotationDeg} deg",
                    m.nonZRotationDeg <= MAX_NON_Z_ROTATION_DEG)
            }
        }
    }
}

/** Roll-quality: a thrown die tumbles end-over-end along its motion. */
class RollQualityTest {

    private val dt = 1f / 60f

    @Test
    fun throwRollsEndOverEndAlongMotion() {
        val solid = Polyhedra.D6
        for (strength in listOf(0.3f, 0.6f, 1.0f)) {
            repeat(6) { seed ->
                val engine = PhysicsEngine(Random(seed.toLong() * 11 + 1), solid)
                engine.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
                engine.throwDie(value = 3, strength, Vec3(0.6f, 0.8f, 0f))
                var t = 0f
                var checked = 0
                while (t < 0.6f && !engine.die.settled) {
                    engine.step(dt)
                    t += dt
                    val v = engine.die.velocity
                    val speed = sqrt(v.x * v.x + v.y * v.y)
                    val w = engine.die.angularVelocity
                    val spin = sqrt(w.x * w.x + w.y * w.y + w.z * w.z)
                    if (speed > 40f && spin > 1e-3f) {
                        val dot = (w.x * v.x + w.y * v.y + w.z * v.z) / (spin * speed)
                        assertTrue("spin axis not perpendicular to motion at t=$t: dot=$dot",
                            abs(dot) < 0.6f)
                        // roll magnitude tracks speed (omega ~ v/r x factor, within free-spin noise)
                        val expected = speed / 20f * PhysicsConfig.ROLL_SPIN_FACTOR
                        assertTrue("roll spin too small at t=$t: $spin vs $expected",
                            spin > 0.4f * expected)
                        checked++
                    }
                }
                assertTrue("no flight frames checked", checked > 5)
            }
        }
    }
}
