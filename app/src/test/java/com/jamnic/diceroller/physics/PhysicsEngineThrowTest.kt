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

class PhysicsEngineThrowTest {

    private val dt = 1f / 60f
    private val boundary = 100f
    private val dieRadius = 20f
    private val maxSimSeconds = 10f

    private fun newEngine(seed: Long): PhysicsEngine =
        PhysicsEngine(Random(seed), Polyhedra.D6).apply {
            setGeometry(boundaryRadiusDp = boundary, dieRadiusDp = dieRadius)
        }

    private fun distFromCenter(engine: PhysicsEngine): Float = sqrt(
        engine.die.position.x * engine.die.position.x +
            engine.die.position.y * engine.die.position.y,
    )

    @Test
    fun thrownDieStaysInsideBoundary_for10000RandomThrows() {
        val random = Random(2024)
        val engine = newEngine(2024L)
        var totalBounces = 0
        repeat(10_000) { throwIndex ->
            val strength = random.nextFloat()
            val angle = random.nextFloat() * 2f * PI.toFloat()
            val direction = Vec3(cos(angle), sin(angle), 0f)
            val value = random.nextInt(1, 7)
            engine.throwDie(value, strength, direction)

            var t = 0f
            while (!engine.die.settled && t < maxSimSeconds) {
                val speedBefore = engine.die.velocity.length()
                val events = engine.step(dt)
                t += dt

                // Containment sampled every step.
                val dist = distFromCenter(engine)
                assertTrue(
                    "throw $throwIndex left the boundary: dist=$dist",
                    dist + dieRadius <= boundary + 0.01f,
                )
                for (e in events) {
                    if (e is PhysicsEvent.Bounced) {
                        totalBounces++
                        assertTrue("bounce impact must be positive", e.impactSpeed > 0f)
                        // Restitution (< 1) plus damping must never add energy.
                        val speedAfter = engine.die.velocity.length()
                        assertTrue(
                            "bounce added energy: $speedBefore -> $speedAfter",
                            speedAfter <= speedBefore + 1e-3f,
                        )
                    }
                }
            }
            assertTrue("throw $throwIndex did not settle within ${maxSimSeconds}s", engine.die.settled)
        }
        assertTrue("expected at least some boundary bounces", totalBounces > 0)
    }

    @Test
    fun bounceEventsFireWithPositiveStrength() {
        val engine = newEngine(77L)
        // Full-strength throw straight at the boundary.
        engine.throwDie(value = 3, strength = 1f, direction = Vec3.X)
        val impacts = mutableListOf<Float>()
        var t = 0f
        while (!engine.die.settled && t < maxSimSeconds) {
            for (e in engine.step(dt)) {
                if (e is PhysicsEvent.Bounced) impacts.add(e.impactSpeed)
            }
            t += dt
        }
        assertTrue("a full-strength throw must bounce off the boundary", impacts.isNotEmpty())
        assertTrue(impacts.all { it > 0f })
        assertTrue(impacts.all { it >= PhysicsConfig.BOUNCE_MIN_IMPACT })
    }

    @Test
    fun thrownDieAlwaysSettlesWithinBoundedTime() {
        repeat(500) { seed ->
            val engine = newEngine(seed.toLong())
            val random = Random(seed.toLong())
            val angle = random.nextFloat() * 2f * PI.toFloat()
            engine.throwDie(
                value = random.nextInt(1, 7),
                strength = random.nextFloat(),
                direction = Vec3(cos(angle), sin(angle), 0f),
            )
            var t = 0f
            while (!engine.die.settled && t < maxSimSeconds) {
                engine.step(dt)
                t += dt
            }
            assertTrue("throw $seed did not settle", engine.die.settled)
        }
    }

    @Test
    fun settledOrientationBringsRolledFaceToViewerAfterThrow() {
        for (value in 1..6) {
            repeat(10) { seed ->
                val engine = newEngine(seed.toLong() * 17 + value)
                engine.throwDie(value, strength = 0.8f, direction = Vec3.X)
                var t = 0f
                while (!engine.die.settled && t < maxSimSeconds) {
                    engine.step(dt)
                    t += dt
                }
                assertTrue(engine.die.settled)
                val n = Polyhedra.D6.faceNormalForValue(value)
                val dot = engine.die.orientation.rotate(n).normalized().dot(Vec3.Z)
                assertTrue("value $value face dot(+Z)=$dot", dot > 0.99f)
            }
        }
    }

    @Test
    fun strengthScalesImpulseAndSpin() {
        val engine = newEngine(3L)
        engine.throwDie(value = 1, strength = 0f, direction = Vec3.X)
        val slowSpeed = engine.die.velocity.length()
        val slowSpin = engine.die.angularVelocity.length()
        engine.throwDie(value = 1, strength = 1f, direction = Vec3.X)
        val fastSpeed = engine.die.velocity.length()
        val fastSpin = engine.die.angularVelocity.length()

        assertEquals(PhysicsConfig.THROW_IMPULSE_MIN, slowSpeed, 1e-3f)
        assertEquals(PhysicsConfig.THROW_IMPULSE_MAX, fastSpeed, 1e-3f)
        assertEquals(PhysicsConfig.THROW_SPIN_MIN, slowSpin, 1e-3f)
        assertEquals(PhysicsConfig.THROW_SPIN_MAX, fastSpin, 1e-3f)
        assertTrue(fastSpeed > slowSpeed)
        assertTrue(fastSpin > slowSpin)
    }

    @Test
    fun throwDirectionIsRespected() {
        val engine = newEngine(4L)
        engine.throwDie(value = 1, strength = 0.5f, direction = Vec3(0f, 1f, 0f))
        assertTrue(engine.die.velocity.y > 0f)
        assertEquals(0f, engine.die.velocity.x, 1e-4f)
    }

    @Test
    fun zeroDirectionPicksARandomDirection() {
        val engine = newEngine(5L)
        engine.throwDie(value = 1, strength = 0.5f, direction = Vec3.ZERO)
        assertEquals(
            PhysicsConfig.THROW_IMPULSE_MIN +
                0.5f * (PhysicsConfig.THROW_IMPULSE_MAX - PhysicsConfig.THROW_IMPULSE_MIN),
            engine.die.velocity.length(),
            1e-3f,
        )
    }

    @Test
    fun landedEventFiresOnceAfterThrow() {
        val engine = newEngine(6L)
        engine.throwDie(value = 5, strength = 0.7f, direction = Vec3.X)
        var landed = 0
        var t = 0f
        while (!engine.die.settled && t < maxSimSeconds) {
            landed += engine.step(dt).count { it == PhysicsEvent.Landed }
            t += dt
        }
        assertEquals(1, landed)
        assertTrue(engine.step(dt).isEmpty())
    }
}
