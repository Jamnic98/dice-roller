package com.jamnic.diceroller.physics

import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt
import kotlin.random.Random

class PhysicsEngineTest {

    private val dt = 1f / 60f
    private val maxSimSeconds = 10f

    private fun newEngine(seed: Long = 7L): PhysicsEngine =
        PhysicsEngine(Random(seed), Polyhedra.D6)

    /** Simulates until settled; returns simulated seconds. Fails if not settled in time. */
    private fun simulateUntilSettled(engine: PhysicsEngine): Float {
        var t = 0f
        while (!engine.die.settled && t < maxSimSeconds) {
            engine.step(dt)
            t += dt
        }
        assertTrue("die did not settle within ${maxSimSeconds}s", engine.die.settled)
        return t
    }

    @Test
    fun rollAlwaysSettlesWithinBoundedTime() {
        repeat(200) { seed ->
            val engine = newEngine(seed.toLong())
            engine.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
            engine.roll(value = (seed % 6) + 1)
            val t = simulateUntilSettled(engine)
            assertTrue("settle took ${t}s", t < maxSimSeconds)
        }
    }

    @Test
    fun settledOrientationBringsRolledFaceToViewer() {
        for (value in 1..6) {
            repeat(20) { seed ->
                val engine = newEngine(seed.toLong() * 31 + value)
                engine.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
                engine.roll(value)
                simulateUntilSettled(engine)
                val n = Polyhedra.D6.faceNormalForValue(value)
                val world = engine.die.orientation.rotate(n).normalized()
                val dot = world.dot(Vec3.Z)
                assertTrue(
                    "value $value face normal $world dot(+Z)=$dot",
                    dot > 0.99f,
                )
            }
        }
    }

    @Test
    fun landedEventFiresExactlyOncePerRoll() {
        val engine = newEngine(99L)
        engine.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
        engine.roll(4)
        var landed = 0
        var t = 0f
        while (!engine.die.settled && t < maxSimSeconds) {
            landed += engine.step(dt).count { it == PhysicsEvent.Landed }
            t += dt
        }
        assertEquals(1, landed)
        // Further steps emit nothing.
        assertTrue(engine.step(dt).isEmpty())
    }

    @Test
    fun stepIsNoOpWhenSettled() {
        val engine = newEngine(5L)
        assertTrue(engine.die.settled)
        assertTrue(engine.step(dt).isEmpty())
        assertEquals(Vec3.ZERO, engine.die.position)
    }

    @Test
    fun tumbleStaysInPlaceDuringStage1Roll() {
        val engine = newEngine(11L)
        engine.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
        engine.roll(2)
        var t = 0f
        while (!engine.die.settled && t < maxSimSeconds) {
            engine.step(dt)
            t += dt
            val dist = sqrt(
                engine.die.position.x * engine.die.position.x +
                    engine.die.position.y * engine.die.position.y,
            )
            assertEquals("stage-1 roll must not translate the die", 0f, dist, 1e-4f)
        }
    }

    @Test
    fun spinDecaysMonotonically() {
        val engine = newEngine(13L)
        engine.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
        engine.roll(1)
        var prev = engine.die.angularVelocity.length()
        var t = 0f
        while (!engine.die.settled && t < maxSimSeconds) {
            engine.step(dt)
            t += dt
            val now = engine.die.angularVelocity.length()
            assertTrue("spin increased: $prev -> $now", now <= prev + 1e-4f)
            prev = now
        }
    }

    /**
     * Cold-launch regression: a persisted multi-dice selection is applied in
     * onCreate BEFORE the first composition sets the real geometry, so dice
     * are first laid out with the default radius and no boundary. Once
     * setGeometry applies the real radius they must be re-laid-out — never
     * left overlapping.
     */
    @Test
    fun coldLaunchSelectionDoesNotOverlapAfterGeometryArrives() {
        repeat(20) { seed ->
            val engine = newEngine(seed.toLong())
            // onCreate path: selection applied before any geometry is known.
            engine.setDieCount(2)
            // First composition path: real round-screen geometry arrives later.
            engine.setGeometry(boundaryRadiusDp = 203f, dieRadiusDp = 60.9f)
            val (a, b) = engine.dice
            val dist = (a.position - b.position).length()
            assertTrue(
                "dice overlap after cold launch (seed $seed): dist=$dist, radii=${a.radius}+${b.radius}",
                dist >= a.radius + b.radius - 1e-3f,
            )
            for (d in engine.dice) {
                assertTrue(
                    "die outside boundary after cold launch (seed $seed)",
                    d.position.length() + d.radius <= 203f + 1e-3f,
                )
            }
        }
    }
}
