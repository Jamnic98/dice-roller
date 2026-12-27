package com.jamnic.diceroller.physics

import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Regression test for "the settled face must show the rolled value".
 *
 * Replicates the renderer's visibility rule at rest: a face is front-facing
 * when its rotated normal z > 0.05, and the visible number is the front face
 * with the greatest mean depth (painter's algorithm draws it last, on top).
 * Asserts that face's value equals the rolled value, for every value and many
 * random throws. Uses only the stage 1-2 compatible engine API.
 */
class SettledFaceVisibilityTest {

    private val dt = 1f / 60f

    @Test
    fun visibleFaceAtRestMatchesRolledValue() {
        val solid = Polyhedra.D6
        for (value in 1..6) {
            repeat(20) { seed ->
                val engine = PhysicsEngine(Random(seed.toLong() * 7 + value), solid)
                engine.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
                engine.throwDie(value, strength = 0.5f, direction = Vec3(1f, 0.3f, 0f))
                var t = 0f
                while (!engine.die.settled && t < 10f) {
                    engine.step(dt)
                    t += dt
                }
                assertTrue("did not settle", engine.die.settled)

                val q = engine.die.orientation
                val frontFaces = solid.faces.map { f ->
                    val nWorld = q.rotate(f.normal).normalized()
                    val depth = f.vertices.map { q.rotate(it).z }.average()
                    Triple(f.value, nWorld.z, depth)
                }.filter { it.second > 0.05f }

                val visible = frontFaces.maxByOrNull { it.third }
                assertTrue("no front face at rest for value $value", visible != null)
                assertEquals(
                    "rolled $value but the face toward the viewer shows ${visible!!.first}",
                    value,
                    visible.first,
                )
                // Exactly one face may be front-facing at rest (axis-aligned).
                assertEquals(
                    "expected exactly one front face at rest, got ${frontFaces.size}",
                    1,
                    frontFaces.size,
                )
            }
        }
    }
}
