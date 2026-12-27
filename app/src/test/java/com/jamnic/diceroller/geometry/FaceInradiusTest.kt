package com.jamnic.diceroller.geometry

import com.jamnic.diceroller.render.TextFit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Verifies [Polyhedra.Face.inradius] and the inradius-based text sizing in
 * [TextFit]: numbers must fit inside each face's inscribed circle, the D6
 * must keep its legacy appearance, and higher-face-count solids must get
 * smaller numbers (normalized by solid circumradius).
 */
class FaceInradiusTest {

    private val solids = listOf(
        "D4" to Polyhedra.D4,
        "D6" to Polyhedra.D6,
        "D8" to Polyhedra.D8,
        "D10" to Polyhedra.D10,
        "D12" to Polyhedra.D12,
        "D20" to Polyhedra.D20,
    )

    @Test
    fun inradiusIsPositiveAndNotAboveRadius() {
        for ((name, solid) in solids) {
            for (face in solid.faces) {
                assertTrue("$name face ${face.value}: inradius ${face.inradius} <= 0",
                    face.inradius > 0f)
                assertTrue(
                    "$name face ${face.value}: inradius ${face.inradius} > radius ${face.radius}",
                    face.inradius <= face.radius + 1e-6f,
                )
            }
        }
    }

    @Test
    fun textEmFitsInsideTheInscribedCircle() {
        for ((name, solid) in solids) {
            for (face in solid.faces) {
                val em = TextFit.textEmModelUnits(face)
                val capHeight = em * TextFit.CAP_HEIGHT_PER_EM
                assertTrue(
                    "$name face ${face.value}: cap height $capHeight does not fit " +
                        "inscribed circle (2 x inradius x 0.95 = ${2f * face.inradius * 0.95f})",
                    capHeight <= 2f * face.inradius * 0.95f,
                )
            }
        }
    }

    @Test
    fun d6KeepsLegacyAppearance() {
        for (face in Polyhedra.D6.faces) {
            val legacyEm = TextFit.LEGACY_EM_PER_RADIUS * face.radius
            val em = TextFit.textEmModelUnits(face)
            assertEquals(
                "D6 face ${face.value}: em $em vs legacy $legacyEm",
                legacyEm,
                em,
                legacyEm * 0.10f,
            )
        }
    }

    @Test
    fun moreFacesMeansSmallerNumbersNormalizedByCircumradius() {
        fun normalizedEm(solid: Polyhedra.Solid): Float {
            val circumradius = solid.vertices.maxOf { it.length() }
            return solid.faces.map { TextFit.textEmModelUnits(it) }.average().toFloat() / circumradius
        }
        val d6 = normalizedEm(Polyhedra.D6)
        val d12 = normalizedEm(Polyhedra.D12)
        val d20 = normalizedEm(Polyhedra.D20)
        assertTrue("D6 ($d6) should exceed D12 ($d12)", d6 > d12)
        assertTrue("D12 ($d12) should exceed D20 ($d20)", d12 > d20)
    }

    @Test
    fun maxLabelWidthScalesWithInradius() {
        for ((name, solid) in solids) {
            for (face in solid.faces) {
                assertEquals(
                    "$name face ${face.value} max label width",
                    TextFit.MAX_LABEL_WIDTH_PER_INRADIUS * face.inradius,
                    TextFit.maxLabelWidthModelUnits(face),
                    1e-6f,
                )
            }
        }
    }

    @Test
    fun triangularFacesHaveSmallerInradiusRatioThanSquares() {
        // The root cause of the overflow: triangles have inradius ~0.5x their
        // circumradius, squares ~0.707x.
        val d20Ratio = Polyhedra.D20.faces.first().inradius / Polyhedra.D20.faces.first().radius
        val d6Ratio = Polyhedra.D6.faces.first().inradius / Polyhedra.D6.faces.first().radius
        assertTrue("D20 triangle ratio $d20Ratio should be ~0.5", abs(d20Ratio - 0.5f) < 0.05f)
        assertTrue("D6 square ratio $d6Ratio should be ~0.707", abs(d6Ratio - 0.7071f) < 0.05f)
        assertTrue(d20Ratio < d6Ratio)
    }
}
