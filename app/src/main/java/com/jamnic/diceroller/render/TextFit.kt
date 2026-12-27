package com.jamnic.diceroller.render

import com.jamnic.diceroller.geometry.Polyhedra
import kotlin.math.sqrt

/**
 * Pure text-sizing math for die face numbers — NO Android imports, so it is
 * JVM-unit-testable (see geometry/FaceInradiusTest).
 *
 * Face numbers are sized from the face's INRADIUS (the inscribed-circle radius
 * around the centroid), not its circumradius: a triangular face's inradius is
 * only ~0.5x its circumradius, so radius-based sizing overflowed D4/D8/D20
 * faces. The em-per-inradius constant is calibrated so a D6 square
 * (inradius = radius / sqrt(2)) keeps exactly its legacy appearance.
 */
object TextFit {

    /** Legacy em size per unit of face circumradius — the D6 look today. */
    const val LEGACY_EM_PER_RADIUS = 0.9f

    /**
     * Em size per unit of face inradius. Calibrated so a D6 face keeps the
     * legacy em exactly: legacy em = LEGACY_EM_PER_RADIUS x radius, and a D6
     * square has inradius = radius / sqrt(2), so
     * TEXT_EM_PER_INRADIUS = LEGACY_EM_PER_RADIUS x sqrt(2) (~1.2728).
     */
    val TEXT_EM_PER_INRADIUS: Float = LEGACY_EM_PER_RADIUS * sqrt(2f)

    /** Cap height as a fraction of the em size (used by fit checks). */
    const val CAP_HEIGHT_PER_EM = 0.75f

    /**
     * Maximum label width per unit of face inradius; wider labels (D100
     * "00".."90") are shrunk by the renderer to fit.
     */
    const val MAX_LABEL_WIDTH_PER_INRADIUS = 1.6f

    /** On-screen em size in model units for the number on [face]. */
    fun textEmModelUnits(face: Polyhedra.Face): Float = TEXT_EM_PER_INRADIUS * face.inradius

    /** Maximum label width in model units before the renderer shrinks the text. */
    fun maxLabelWidthModelUnits(face: Polyhedra.Face): Float =
        MAX_LABEL_WIDTH_PER_INRADIUS * face.inradius
}
