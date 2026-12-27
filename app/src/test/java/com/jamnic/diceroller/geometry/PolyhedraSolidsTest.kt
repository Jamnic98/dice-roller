package com.jamnic.diceroller.geometry

import com.jamnic.diceroller.dice.DieType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Stage 4: per-solid verification for every die mesh (D4/D6/D8/D10/D12/D20).
 * Checks face counts, polygon vertex counts, unit/distinct normals, value
 * assignment (1..N each once, opposite faces summing to N+1 where the solid
 * has opposite pairs), max-dot polygon derivation with a strict gap,
 * planarity, Newell consistency, and the text-frame contract the renderer
 * relies on (generalizing FaceTextFrameTest to all solids).
 */
class PolyhedraSolidsTest {

    private data class Spec(
        val name: String,
        val solid: Polyhedra.Solid,
        val faceCount: Int,
        val verticesPerFace: Int,
        val hasOppositePairs: Boolean,
    )

    private val specs = listOf(
        Spec("D4", Polyhedra.D4, 4, 3, hasOppositePairs = false),
        Spec("D6", Polyhedra.D6, 6, 4, hasOppositePairs = true),
        Spec("D8", Polyhedra.D8, 8, 3, hasOppositePairs = true),
        Spec("D10", Polyhedra.D10, 10, 4, hasOppositePairs = true),
        Spec("D12", Polyhedra.D12, 12, 5, hasOppositePairs = true),
        Spec("D20", Polyhedra.D20, 20, 3, hasOppositePairs = true),
    )

    /** Newell's method over an ordered polygon (test-side reimplementation). */
    private fun newell(polygon: List<Vec3>): Vec3 {
        var n = Vec3.ZERO
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[(i + 1) % polygon.size]
            n = n + Vec3(
                (a.y - b.y) * (a.z + b.z),
                (a.z - b.z) * (a.x + b.x),
                (a.x - b.x) * (a.y + b.y),
            )
        }
        return n
    }

    @Test
    fun faceCountMatchesAndValuesAreOneToN() {
        for (spec in specs) {
            assertEquals("${spec.name} face count", spec.faceCount, spec.solid.faces.size)
            assertEquals(
                "${spec.name} values must be exactly 1..N",
                (1..spec.faceCount).toSet(),
                spec.solid.faces.map { it.value }.toSet(),
            )
        }
    }

    @Test
    fun everyFaceHasTheRightVertexCount() {
        for (spec in specs) {
            for (face in spec.solid.faces) {
                assertEquals(
                    "${spec.name} face ${face.value} vertex count",
                    spec.verticesPerFace,
                    face.vertices.size,
                )
            }
        }
    }

    @Test
    fun normalsAreUnitLengthAndDistinct() {
        for (spec in specs) {
            val normals = (1..spec.faceCount).map { spec.solid.faceNormalForValue(it) }
            assertEquals("${spec.name} distinct normals", spec.faceCount, normals.toSet().size)
            for (n in normals) {
                assertEquals("${spec.name} normal not unit: $n", 1f, n.length(), 1e-4f)
            }
        }
    }

    @Test
    fun oppositeFacesSumToNPlus1WhereApplicable() {
        for (spec in specs) {
            for (value in 1..spec.faceCount) {
                val n = spec.solid.faceNormalForValue(value)
                val opposite = spec.solid.faces.firstOrNull {
                    it.value != value && n.dot(it.normal) < -0.999f
                }
                if (spec.hasOppositePairs) {
                    assertTrue("${spec.name} value $value has no opposite face", opposite != null)
                    assertEquals(
                        "${spec.name} opposite of $value must be ${spec.faceCount + 1 - value}",
                        spec.faceCount + 1 - value,
                        opposite!!.value,
                    )
                } else {
                    assertTrue(
                        "${spec.name} value $value unexpectedly has an opposite face",
                        opposite == null,
                    )
                }
            }
        }
    }

    @Test
    fun polygonsAreTheMaxDotVerticesWithAStrictGap() {
        for (spec in specs) {
            for (face in spec.solid.faces) {
                val dots = spec.solid.vertices.map { it.dot(face.normal) }.sortedDescending()
                val chosen = face.vertices.map { it.dot(face.normal) }
                assertEquals(
                    "${spec.name} face ${face.value} not the top-${spec.verticesPerFace} dots",
                    dots.take(spec.verticesPerFace).sum(),
                    chosen.sum(),
                    1e-3f,
                )
                val k = spec.verticesPerFace
                assertTrue(
                    "${spec.name} face ${face.value}: no strict max-dot gap " +
                        "(${dots[k - 1]} vs ${dots.getOrElse(k) { Float.NaN }})",
                    dots.size == k || dots[k - 1] - dots[k] > 1e-4f,
                )
            }
        }
    }

    @Test
    fun polygonsArePlanar() {
        for (spec in specs) {
            for (face in spec.solid.faces) {
                for (v in face.vertices) {
                    assertEquals(
                        "${spec.name} face ${face.value} vertex off the face plane",
                        0f,
                        (v - face.centroid).dot(face.normal),
                        1e-3f,
                    )
                }
            }
        }
    }

    @Test
    fun newellNormalIsConsistentWithStoredNormal() {
        for (spec in specs) {
            for (face in spec.solid.faces) {
                var n = newell(face.vertices).normalized()
                if (n.dot(face.normal) < 0f) n = -n
                assertTrue(
                    "${spec.name} face ${face.value}: Newell normal dot " +
                        "${n.dot(face.normal)} <= 0.9",
                    n.dot(face.normal) > 0.9f,
                )
            }
        }
    }

    @Test
    fun textFrameIsWellDefinedForEveryFace() {
        for (spec in specs) {
            for (face in spec.solid.faces) {
                val n = face.normal.normalized()
                val right = face.textBaseline
                assertEquals("${spec.name} f${face.value} baseline not unit", 1f, right.length(), 1e-3f)
                assertEquals(
                    "${spec.name} f${face.value} baseline not perpendicular",
                    0f, right.dot(n), 1e-3f,
                )
                val down = n.cross(right)
                assertEquals("${spec.name} f${face.value} down not unit", 1f, down.length(), 1e-3f)
                // Right-handed frame: right x down == normal (no mirrored text).
                assertEquals(
                    "${spec.name} f${face.value} frame not right-handed",
                    1f, right.cross(down).dot(n), 1e-2f,
                )
                // At the settle orientation the number must read upright:
                // baseline -> +X (screen right), down -> +Y (screen down).
                val settle = Quaternion.rotationBetween(n, Vec3.Z)
                val rightWorld = settle.rotate(right).normalized()
                val downWorld = settle.rotate(down).normalized()
                assertEquals(
                    "${spec.name} f${face.value} baseline not upright at settle",
                    1f, rightWorld.dot(Vec3.X), 1e-2f,
                )
                assertEquals(
                    "${spec.name} f${face.value} down not +Y at settle",
                    1f, downWorld.dot(Vec3.Y), 1e-2f,
                )
                assertTrue(
                    "${spec.name} f${face.value} normal not exactly +Z at settle",
                    abs(settle.rotate(n).normalized().dot(Vec3.Z) - 1f) < 1e-2f,
                )
            }
        }
    }

    @Test
    fun solidForMapsEveryType() {
        assertEquals(Polyhedra.D4, Polyhedra.solidFor(DieType.D4))
        assertEquals(Polyhedra.D6, Polyhedra.solidFor(DieType.D6))
        assertEquals(Polyhedra.D8, Polyhedra.solidFor(DieType.D8))
        assertEquals(Polyhedra.D10, Polyhedra.solidFor(DieType.D10))
        assertEquals(Polyhedra.D12, Polyhedra.solidFor(DieType.D12))
        assertEquals(Polyhedra.D20, Polyhedra.solidFor(DieType.D20))
        // D100 reuses the D10 mesh twice (tens + ones dice).
        assertTrue(Polyhedra.solidFor(DieType.D100) === Polyhedra.D10)
    }

    @Test
    fun d10KitesArePlanarQuadsWithApexAndRingVertices() {
        // Pentagonal trapezohedron structure: 2 apexes + 2 rings of 5.
        assertEquals(12, Polyhedra.D10.vertices.size)
        for (face in Polyhedra.D10.faces) {
            assertEquals(4, face.vertices.size)
            val apexes = face.vertices.count { abs(it.x) < 1e-6f && abs(it.y) < 1e-6f }
            assertEquals("D10 face ${face.value} must contain exactly one apex", 1, apexes)
        }
    }
}
