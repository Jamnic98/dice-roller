package com.jamnic.diceroller.physics

import com.jamnic.diceroller.dice.DieType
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
 * Stage 4: physics with 2 dice of EVERY type — containment, no overlap,
 * bounded settling, and the settled face (renderer visibility rule) matching
 * each die's rolled value, plus every value of every type settling face-up
 * with its number upright.
 */
class PhysicsEngineAllTypesTest {

    private val dt = 1f / 60f
    private val boundary = 100f
    private val dieRadius = 20f
    private val maxSimSeconds = 10f
    private val overlapEpsilon = 0.5f

    /** All mesh types (D100 reuses the D10 mesh; its mapping is tested in DieLabelsTest). */
    private val types = listOf(
        DieType.D4, DieType.D6, DieType.D8, DieType.D10, DieType.D12, DieType.D20,
    )

    private fun dist2d(a: Vec3, b: Vec3): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }

    private fun distFromCenter(p: Vec3): Float = sqrt(p.x * p.x + p.y * p.y)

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

    /** Renderer visibility rule at rest (see SettledFaceVisibilityTest). */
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
    fun twoDicePerType_200RandomThrowsEach_containmentOverlapSettlingVisibility() {
        for (type in types) {
            val solid = Polyhedra.solidFor(type)
            val random = Random(type.faceCount * 1000L + 7)
            val engine = PhysicsEngine(Random(type.faceCount * 100L + 3), solid)
            engine.setGeometry(boundaryRadiusDp = boundary, dieRadiusDp = dieRadius)
            engine.setDieCount(2)
            repeat(200) { throwIndex ->
                val strength = random.nextFloat()
                val angle = random.nextFloat() * 2f * PI.toFloat()
                val values = List(2) { random.nextInt(1, type.faceCount + 1) }
                engine.throwAll(values, strength, Vec3(cos(angle), sin(angle), 0f))

                var t = 0f
                while (!engine.allSettled && t < maxSimSeconds) {
                    val keBefore = kineticEnergy(engine)
                    engine.step(dt)
                    t += dt
                    for (die in engine.dice) {
                        assertTrue(
                            "${type.label} throw $throwIndex left the boundary",
                            distFromCenter(die.position) + die.radius <= boundary + 0.01f,
                        )
                    }
                    assertTrue(
                        "${type.label} throw $throwIndex overlap ${worstOverlap(engine)}",
                        worstOverlap(engine) <= overlapEpsilon,
                    )
                    assertTrue(
                        "${type.label} throw $throwIndex added energy",
                        kineticEnergy(engine) <= keBefore * 1.0001f + 0.01f,
                    )
                }
                assertTrue("${type.label} throw $throwIndex did not settle", engine.allSettled)
                for ((i, die) in engine.dice.withIndex()) {
                    assertEquals(values[i], die.targetValue)
                    // Winning normal exactly toward the viewer.
                    val n = solid.faceNormalForValue(values[i])
                    val dot = die.orientation.rotate(n).normalized().dot(Vec3.Z)
                    assertTrue(
                        "${type.label} throw $throwIndex die $i value ${values[i]} " +
                            "not facing viewer (dot=$dot)",
                        dot > 0.99f,
                    )
                    // Renderer rule: the visible number is the rolled value.
                    assertEquals(
                        "${type.label} throw $throwIndex die $i visible number != ${values[i]}",
                        values[i],
                        visibleFaceValueAtRest(solid, die),
                    )
                    // Number upright: the face baseline maps to world +X.
                    val baseline = die.orientation.rotate(solid.faceForValue(values[i]).textBaseline)
                        .normalized()
                    assertTrue(
                        "${type.label} throw $throwIndex die $i number not upright " +
                            "(baseline.$baseline)",
                        baseline.dot(Vec3.X) > 0.99f,
                    )
                }
            }
        }
    }

    @Test
    fun everyValueOfEveryTypeSettlesFaceUpAndUpright() {
        for (type in types) {
            val solid = Polyhedra.solidFor(type)
            for (value in 1..type.faceCount) {
                repeat(10) { seed ->
                    val engine = PhysicsEngine(Random(seed.toLong() * 31 + value), solid)
                    engine.setGeometry(boundaryRadiusDp = boundary, dieRadiusDp = dieRadius)
                    val angle = (seed * 37 % 360) * PI.toFloat() / 180f
                    engine.throwDie(value, strength = 0.2f + 0.08f * (seed % 10),
                        Vec3(cos(angle), sin(angle), 0f))
                    var t = 0f
                    while (!engine.die.settled && t < maxSimSeconds) {
                        engine.step(dt)
                        t += dt
                    }
                    assertTrue("${type.label} value $value seed $seed did not settle", engine.die.settled)
                    val face = solid.faceForValue(value)
                    val n = engine.die.orientation.rotate(face.normal).normalized()
                    assertTrue(
                        "${type.label} value $value seed $seed normal not +Z (dot=${n.dot(Vec3.Z)})",
                        n.dot(Vec3.Z) > 0.99f,
                    )
                    assertEquals(
                        "${type.label} value $value seed $seed visible number",
                        value,
                        visibleFaceValueAtRest(solid, engine.die),
                    )
                    val baseline = engine.die.orientation.rotate(face.textBaseline).normalized()
                    assertTrue(
                        "${type.label} value $value seed $seed number not upright",
                        baseline.dot(Vec3.X) > 0.99f,
                    )
                }
            }
        }
    }
}
