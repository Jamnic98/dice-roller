package com.jamnic.diceroller.geometry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PolyhedraD6Test {

    private val d6 = Polyhedra.D6

    @Test
    fun cubeHasEightVerticesAndSixFaces() {
        assertEquals(8, d6.vertices.size)
        assertEquals(6, d6.faces.size)
        assertEquals(setOf(1, 2, 3, 4, 5, 6), d6.faces.map { it.value }.toSet())
    }

    @Test
    fun eachFaceHasFourVerticesOnItsPlane() {
        for (face in d6.faces) {
            assertEquals(4, face.vertices.size)
            for (v in face.vertices) {
                // Every polygon vertex lies on the face plane through the centroid.
                assertEquals(0f, (v - face.centroid).dot(face.normal), 1e-4f)
            }
        }
    }

    @Test
    fun faceNormalsAreDistinctUnitVectors() {
        val normals = (1..6).map { d6.faceNormalForValue(it) }
        assertEquals(6, normals.toSet().size)
        for (n in normals) {
            assertEquals(1f, n.length(), 1e-5f)
        }
    }

    @Test
    fun oppositeFacesSumToSeven() {
        for (value in 1..6) {
            val n = d6.faceNormalForValue(value)
            val opposite = d6.faceNormalForValue(7 - value)
            assertEquals("faces $value and ${7 - value} not opposite", -1f, n.dot(opposite), 1e-4f)
        }
    }

    @Test
    fun faceNormalsAreAxisAligned() {
        val expected = setOf(
            Vec3.X, -Vec3.X, Vec3.Y, -Vec3.Y, Vec3.Z, -Vec3.Z,
        )
        for (value in 1..6) {
            val n = d6.faceNormalForValue(value)
            assertTrue("normal $n not axis aligned", expected.any { (it - n).length() < 1e-4f })
        }
    }

    @Test
    fun polygonVerticesAreTheMaxDotOnes() {
        for (face in d6.faces) {
            val dots = d6.vertices.map { it.dot(face.normal) }.sortedDescending()
            // The 4 chosen vertices have the top-4 dots; the rest are lower.
            val chosen = face.vertices.map { it.dot(face.normal) }
            assertEquals(dots.take(4).sum(), chosen.sum(), 1e-4f)
            assertTrue(dots[3] > dots[4])
        }
    }

    @Test
    fun identityOrientationShowsValueThreeTowardViewer() {
        // With identity orientation the model +Z face (value 3) faces the viewer.
        assertEquals(Vec3.Z, d6.faceNormalForValue(3))
        assertEquals(0f, abs(d6.faceNormalForValue(3).dot(Vec3.Z)) - 1f, 1e-5f)
    }

    @Test
    fun textBaselineIsPerpendicularToNormal() {
        for (face in d6.faces) {
            assertEquals(0f, face.textBaseline.dot(face.normal), 1e-4f)
            assertEquals(1f, face.textBaseline.length(), 1e-4f)
        }
    }

    @Test
    fun textBaselineEndsUprightWhenFaceSettlesToViewer() {
        // The settle target is the minimal rotation bringing the face normal
        // onto +Z; the number baseline must then map to world +X (upright).
        for (face in d6.faces) {
            val settle = Quaternion.rotationBetween(face.normal, Vec3.Z)
            val baselineWorld = settle.rotate(face.textBaseline).normalized()
            assertEquals("face ${face.value} baseline not upright", 1f, baselineWorld.dot(Vec3.X), 1e-4f)
        }
    }
}
