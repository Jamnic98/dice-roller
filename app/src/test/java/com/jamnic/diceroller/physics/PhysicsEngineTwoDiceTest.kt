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
 * Stage 3: two-dice physics — die-vs-die collision, containment, settling.
 */
class PhysicsEngineTwoDiceTest {

    private val dt = 1f / 60f
    private val boundary = 100f
    private val dieRadius = 20f
    private val maxSimSeconds = 10f
    /** Allowed residual overlap after the position solver ran (dp). */
    private val overlapEpsilon = 0.5f

    private fun newEngine(seed: Long): PhysicsEngine =
        PhysicsEngine(Random(seed), Polyhedra.D6).apply {
            setGeometry(boundaryRadiusDp = boundary, dieRadiusDp = dieRadius)
            setDieCount(2)
        }

    private fun dist2d(a: Vec3, b: Vec3): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }

    private fun distFromCenter(p: Vec3): Float = sqrt(p.x * p.x + p.y * p.y)

    /** Worst pairwise overlap (dp); <= 0 means no pair overlaps. */
    private fun worstOverlap(engine: PhysicsEngine): Float {
        val d = engine.dice
        var worst = 0f
        for (i in 0 until d.size) {
            for (j in i + 1 until d.size) {
                worst = maxOf(worst, d[i].radius + d[j].radius - dist2d(d[i].position, d[j].position))
            }
        }
        return worst
    }

    private fun kineticEnergy(engine: PhysicsEngine): Float =
        engine.dice.sumOf { die ->
            0.5f * (die.velocity.x * die.velocity.x + die.velocity.y * die.velocity.y).toDouble()
        }.toFloat()

    @Test
    fun initialPositionsDoNotOverlapAndStayInside() {
        repeat(100) { seed ->
            val engine = newEngine(seed.toLong())
            assertEquals(2, engine.dieCount)
            assertTrue(engine.allSettled)
            assertTrue(
                "initial overlap ${worstOverlap(engine)}",
                worstOverlap(engine) <= 1e-3f,
            )
            for (die in engine.dice) {
                assertTrue(
                    "die outside boundary: ${distFromCenter(die.position)}",
                    distFromCenter(die.position) + die.radius <= boundary + 1e-3f,
                )
            }
        }
    }

    @Test
    fun setDieCountSwitchesBetweenOneAndTwoDice() {
        val engine = PhysicsEngine(Random(1L), Polyhedra.D6)
        engine.setGeometry(boundary, dieRadius)
        assertEquals(1, engine.dieCount)
        engine.setDieCount(2)
        assertEquals(2, engine.dieCount)
        assertEquals(2, engine.dice.size)
        assertTrue(worstOverlap(engine) <= 1e-3f)
        engine.setDieCount(1)
        assertEquals(1, engine.dieCount)
        assertTrue(engine.allSettled)
        // Changing the count cancels in-progress motion.
        engine.setDieCount(2)
        engine.throwAll(listOf(1, 2), strength = 1f, direction = Vec3.X)
        assertTrue(!engine.allSettled)
        engine.setDieCount(1)
        assertTrue(engine.allSettled)
        assertTrue(engine.step(dt).isEmpty())
    }

    @Test
    fun headOnThrowProducesDieDieBounceEvents() {
        val engine = newEngine(7L)
        // Dice are laid out vertically; throw them straight at each other.
        engine.throwAll(listOf(3, 4), strength = 1f, direction = Vec3(0f, 1f, 0f))
        var dieDieBounces = 0
        var t = 0f
        while (!engine.allSettled && t < maxSimSeconds) {
            for (e in engine.step(dt)) {
                if (e is PhysicsEvent.Bounced &&
                    e.source == PhysicsEvent.BounceSource.DIE_DIE
                ) {
                    dieDieBounces++
                    assertTrue(e.impactSpeed >= PhysicsConfig.DIE_DIE_MIN_IMPACT)
                }
            }
            t += dt
        }
        assertTrue(engine.allSettled)
        assertTrue("head-on throw must collide", dieDieBounces > 0)
    }

    @Test
    fun twoDice_tenThousandRandomThrows_neverOverlap_stayInside_alwaysSettle() {
        val random = Random(20260627)
        val engine = newEngine(20260627L)
        var dieDieBounces = 0
        var boundaryBounces = 0
        var maxOverlapSeen = 0f
        repeat(10_000) { throwIndex ->
            val strength = random.nextFloat()
            val angle = random.nextFloat() * 2f * PI.toFloat()
            val direction = Vec3(cos(angle), sin(angle), 0f)
            val v1 = random.nextInt(1, 7)
            val v2 = random.nextInt(1, 7)
            engine.throwAll(listOf(v1, v2), strength, direction)

            var t = 0f
            while (!engine.allSettled && t < maxSimSeconds) {
                val keBefore = kineticEnergy(engine)
                val events = engine.step(dt)
                t += dt

                // Containment and overlap sampled every step.
                for (die in engine.dice) {
                    assertTrue(
                        "throw $throwIndex left the boundary: dist=${distFromCenter(die.position)}",
                        distFromCenter(die.position) + die.radius <= boundary + 0.01f,
                    )
                }
                val overlap = worstOverlap(engine)
                maxOverlapSeen = maxOf(maxOverlapSeen, overlap)
                assertTrue(
                    "throw $throwIndex dice overlap by $overlap dp",
                    overlap <= overlapEpsilon,
                )
                // No collision, damping or settle may ever add kinetic energy.
                val keAfter = kineticEnergy(engine)
                assertTrue(
                    "throw $throwIndex added energy: $keBefore -> $keAfter",
                    keAfter <= keBefore * 1.0001f + 0.01f,
                )
                for (e in events) {
                    if (e is PhysicsEvent.Bounced) {
                        when (e.source) {
                            PhysicsEvent.BounceSource.DIE_DIE -> dieDieBounces++
                            PhysicsEvent.BounceSource.BOUNDARY -> boundaryBounces++
                        }
                        assertTrue("bounce impact must be positive", e.impactSpeed > 0f)
                    }
                }
            }
            assertTrue(
                "throw $throwIndex did not settle within ${maxSimSeconds}s",
                engine.allSettled,
            )
            // Both dice settled showing their own rolled value toward the viewer.
            val values = listOf(v1, v2)
            for ((i, die) in engine.dice.withIndex()) {
                assertEquals(values[i], die.targetValue)
                val n = Polyhedra.D6.faceNormalForValue(values[i])
                val dot = die.orientation.rotate(n).normalized().dot(Vec3.Z)
                assertTrue(
                    "throw $throwIndex die $i value ${values[i]} not facing viewer (dot=$dot)",
                    dot > 0.99f,
                )
                // Renderer rule: the number actually visible at rest must be
                // the rolled value (front face with max mean vertex depth).
                assertEquals(
                    "throw $throwIndex die $i visible number != ${values[i]}",
                    values[i],
                    visibleFaceValueAtRest(Polyhedra.D6, die),
                )
            }
            // At rest the dice do not overlap (beyond the designed slop).
            assertTrue(
                "throw $throwIndex rest overlap ${worstOverlap(engine)}",
                worstOverlap(engine) <= PhysicsConfig.COLLISION_SLOP_DP + 1e-3f,
            )
        }
        assertTrue("expected at least some die-die bounces", dieDieBounces > 0)
        assertTrue("expected at least some boundary bounces", boundaryBounces > 0)
        println("max residual overlap seen: $maxOverlapSeen dp")
    }

    /**
     * Replicates the renderer's visibility rule at rest (see
     * SettledFaceVisibilityTest): a face is front-facing when its rotated
     * normal z > 0.05, and the visible number is the front face with the
     * greatest mean vertex depth. Returns that face's value, or null when no
     * face is front-facing.
     */
    private fun visibleFaceValueAtRest(solid: Polyhedra.Solid, die: DieBody): Int? {
        val q = die.orientation
        return solid.faces.map { f ->
            val nWorld = q.rotate(f.normal).normalized()
            val depth = f.vertices.map { q.rotate(it).z }.average()
            Triple(f.value, nWorld.z, depth)
        }.filter { it.second > 0.05f }
            .maxByOrNull { it.third }
            ?.first
    }

    @Test
    fun visibleNumberAtRestMatchesEachDieTargetValue_manySeeds_bothDieCounts() {
        val solid = Polyhedra.D6
        for (count in listOf(1, 2)) {
            repeat(500) { seed ->
                val random = Random(seed.toLong() * 31 + count)
                val engine = PhysicsEngine(Random(seed.toLong() * 17 + count), solid)
                engine.setGeometry(boundaryRadiusDp = boundary, dieRadiusDp = dieRadius)
                engine.setDieCount(count)
                val values = List(count) { random.nextInt(1, 7) }
                val strength = random.nextFloat()
                val angle = random.nextFloat() * 2f * PI.toFloat()
                engine.throwAll(values, strength, Vec3(cos(angle), sin(angle), 0f))

                var t = 0f
                while (!engine.allSettled && t < maxSimSeconds) {
                    engine.step(dt)
                    t += dt
                }
                assertTrue("count=$count seed=$seed did not settle", engine.allSettled)
                for ((i, die) in engine.dice.withIndex()) {
                    val visible = visibleFaceValueAtRest(solid, die)
                    assertEquals(
                        "count=$count seed=$seed die=$i rolled ${values[i]} but the visible " +
                            "number at rest is $visible",
                        values[i],
                        visible,
                    )
                }
            }
        }
    }

    @Test
    fun settledDieActsAsStaticObstacleAndIsNeverDisturbed() {
        // Die 0 is parked (settled) below center; die 1 is sent straight at
        // it. The settled die must never be woken, moved or re-oriented, and
        // the moving die must bounce off it and still settle on its own value.
        val engine = newEngine(11L)
        val die0 = engine.dice[0]
        val die1 = engine.dice[1]
        die0.position = Vec3(0f, -40f, 0f)
        val parkedOrientation = die0.orientation
        die1.position = Vec3.ZERO
        die1.settled = false
        die1.targetValue = 5
        die1.velocity = Vec3(0f, -300f, 0f)
        die1.angularVelocity = Vec3(0f, 0f, 2f)

        var hits = 0
        var t = 0f
        while (!engine.allSettled && t < maxSimSeconds) {
            for (e in engine.step(dt)) {
                if (e is PhysicsEvent.Bounced &&
                    e.source == PhysicsEvent.BounceSource.DIE_DIE
                ) {
                    hits++
                }
            }
            t += dt
            assertEquals("settled die must not move", Vec3(0f, -40f, 0f), die0.position)
            assertEquals("settled die must not re-orient", parkedOrientation, die0.orientation)
            assertTrue("settled die must not wake", die0.settled)
            assertTrue(
                "moving die left the boundary",
                distFromCenter(die1.position) + die1.radius <= boundary + 0.01f,
            )
            assertTrue(
                "moving die overlapped the settled one",
                die0.radius + die1.radius - dist2d(die0.position, die1.position) <= overlapEpsilon,
            )
        }
        assertTrue(engine.allSettled)
        assertTrue("moving die must bounce off the settled one", hits > 0)
        val n = Polyhedra.D6.faceNormalForValue(5)
        assertTrue(die1.orientation.rotate(n).normalized().dot(Vec3.Z) > 0.99f)
    }
}
