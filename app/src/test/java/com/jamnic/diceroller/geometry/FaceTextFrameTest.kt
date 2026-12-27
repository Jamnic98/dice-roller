package com.jamnic.diceroller.geometry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Locks the face text-frame convention the renderer relies on for gluing
 * numbers to faces:
 * - [Polyhedra.Face.textBaseline] is a unit tangent (perpendicular to the
 *   face normal),
 * - glyph-down = normal x baseline is also a unit tangent,
 * - (right, down, normal) is right-handed (no mirrored text),
 * - at the settle orientation (normal rotated onto +Z) the baseline maps to
 *   world +X (screen right) and glyph-down maps to world +Y (screen down),
 *   so the number reads upright and unskewed once the die settles.
 */
class FaceTextFrameTest {

    @Test
    fun textFrameIsWellDefinedForEveryFace() {
        for (face in Polyhedra.D6.faces) {
            val n = face.normal.normalized()
            val right = face.textBaseline
            assertEquals("baseline not unit for value ${face.value}", 1f, right.length(), 1e-4f)
            assertEquals(
                "baseline not perpendicular to normal for value ${face.value}",
                0f,
                right.dot(n),
                1e-4f,
            )

            val down = n.cross(right)
            assertEquals("down not unit for value ${face.value}", 1f, down.length(), 1e-4f)
            assertEquals("down not perpendicular to normal", 0f, down.dot(n), 1e-4f)
            assertEquals("down not perpendicular to right", 0f, down.dot(right), 1e-4f)

            // Right-handed frame: right x down == normal (no mirrored text).
            val handed = right.cross(down)
            assertEquals("frame not right-handed for value ${face.value}", 1f, handed.dot(n), 1e-3f)

            // At the settle orientation the number must read upright:
            // baseline -> world +X (screen right), down -> world +Y (screen down).
            val settle = Quaternion.rotationBetween(n, Vec3.Z)
            val rightWorld = settle.rotate(right).normalized()
            val downWorld = settle.rotate(down).normalized()
            assertEquals("baseline does not map to +X at settle", 1f, rightWorld.dot(Vec3.X), 1e-3f)
            assertEquals("down does not map to +Y at settle", 1f, downWorld.dot(Vec3.Y), 1e-3f)
            assertTrue(
                "settle must bring the normal exactly onto +Z",
                abs(settle.rotate(n).normalized().dot(Vec3.Z) - 1f) < 1e-3f,
            )
        }
    }
}
