package com.jamnic.diceroller.render

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Vec3
import com.jamnic.diceroller.physics.DieBody
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/* Rendering-only visual constants (not physics tuning). */
private const val AMBIENT = 0.45f
private const val DIFFUSE = 0.55f
private const val CAMERA_DISTANCE_FACTOR = 3.5f
/** Grazing-angle margin for the camera visibility test (fraction of view distance). */
private const val VISIBILITY_EPS = 0.02f
private val LIGHT = Vec3(0.35f, 0.5f, 1f).normalized()

/**
 * Text is laid out in a glyph space [GLYPH_SPACE_SCALE] times larger than the
 * face frame and scaled down by the matrix. Laying text out at ~1px textSize
 * (then scaling up) rounds baselines and glyph advances to whole pixels and
 * visibly shifts numbers off the face center. The frame is radius-based
 * (GLYPH_SPACE_SCALE glyph units = one face circumradius); the text em size
 * itself comes from [TextFit] (inradius-based, so high-face-count solids get
 * smaller numbers that fit their smaller faces).
 */
private const val GLYPH_SPACE_SCALE = 256f
/** Skip numbers whose apparent glyph unit is below this many px (illegible). */
private const val MIN_GLYPH_UNIT_PX = 6f

private class ProjectedFace(
    val face: Polyhedra.Face,
    val label: String,
    val points: List<Offset>,
    val depth: Float,
    val normalWorld: Vec3,
    val centroid: Offset,
    val brightness: Float,
    /** Glyph-space -> screen affine transform, null when back-facing/degenerate. */
    val textMatrix: Matrix?,
)

/**
 * Draws one die with a simple perspective projection (camera on +Z looking
 * along -Z), painter's algorithm over faces sorted by mean depth, flat
 * shading, and face numbers that are glued to their face: each number is
 * drawn through the affine transform that maps the face's own tangent frame
 * (right = [Polyhedra.Face.textBaseline], down = normal x right) onto the
 * screen, so it rotates, skews and foreshortens exactly with the face like a
 * number printed on a real die. Numbers are only drawn on front-facing,
 * non-degenerate faces.
 *
 * @param centerPx screen center in pixels
 * @param pixelsPerDp converts the body's dp position to pixels
 * @param radiusPx die circumradius in pixels
 * @param labelFor maps a face value to the text drawn on that face (default:
 *   the value itself; D100 dice pass tens/ones labels like "00".."90"/"0".."9")
 */
fun DrawScope.drawDie(
    solid: Polyhedra.Solid,
    body: DieBody,
    centerPx: Offset,
    pixelsPerDp: Float,
    radiusPx: Float,
    baseColor: Color,
    labelFor: (Int) -> String = { it.toString() },
) {
    val cameraDist = radiusPx * CAMERA_DISTANCE_FACTOR
    val circum = solid.vertices.maxOf { it.length() }
    val modelToPx = radiusPx / circum
    val q = body.orientation
    val posX = body.position.x * pixelsPerDp
    val posY = body.position.y * pixelsPerDp

    fun project(p: Vec3): Offset {
        val s = cameraDist / (cameraDist - p.z)
        return Offset(centerPx.x + p.x * s, centerPx.y + p.y * s)
    }

    val projected = solid.faces.map { face ->
        val world = face.vertices.map { v ->
            val r = q.rotate(v) * modelToPx
            Vec3(r.x + posX, r.y + posY, r.z)
        }
        val nWorld = q.rotate(face.normal).normalized()
        val points = world.map(::project)
        val depth = world.map { it.z }.average().toFloat()

        val c3 = world.reduce { a, b -> a + b } * (1f / world.size)
        val centroid = project(c3)

        // Face-glued text frame. Model-space glyph axes: right = textBaseline
        // (maps to world +X, i.e. screen right, once settled), down = normal x
        // right (maps to world +Y, i.e. screen down, once settled). The number
        // is anchored at the PROJECTED 3D CENTROID — the same point the axes
        // are measured at — so the glyph (which fits inside the face's
        // inscribed circle in face coordinates by construction, see TextFit)
        // maps inside the projected polygon: an affine map preserves
        // containment. Anchoring at the 2D vertex average instead mismatches
        // anchor and axes under perspective, which made glyphs on grazing
        // faces spill out of their face and get covered by the neighbouring
        // face drawn later (sharp cut-off numbers). The number is additionally
        // clipped to the face polygon in the draw loop as a safety net.
        val rightWorld = q.rotate(face.textBaseline)
        val downWorld = q.rotate(face.normal.cross(face.textBaseline))
        val glyphUnit = modelToPx * face.radius
        val originProjected = project(c3)
        val axisRight = project(c3 + rightWorld * glyphUnit) - originProjected
        val axisDown = project(c3 + downWorld * glyphUnit) - originProjected
        // Proper camera-based visibility: the camera sits at (0, 0, cameraDist)
        // in this world space, so a face is visible when its normal points toward
        // the camera — not merely when normal.z > 0. This keeps numbers on every
        // genuinely visible face (including side faces of an off-center die at
        // rest) instead of hiding them behind a crude z-threshold.
        val toCamera = Vec3(0f, 0f, cameraDist) - c3
        val visible = nWorld.dot(toCamera) > VISIBILITY_EPS * toCamera.length()
        val textMatrix = buildTextMatrix(
            visible,
            originProjected,
            originProjected + axisRight,
            originProjected + axisDown,
        )

        val brightness = (AMBIENT + DIFFUSE * max(0f, nWorld.dot(LIGHT))).coerceIn(0f, 1f)
        ProjectedFace(
            face = face,
            label = labelFor(face.value),
            points = points,
            depth = depth,
            normalWorld = nWorld,
            centroid = centroid,
            brightness = brightness,
            textMatrix = textMatrix,
        )
    }.sortedBy { it.depth } // painter's algorithm: far faces first

    for (pf in projected) {
        val path = Path().apply {
            moveTo(pf.points[0].x, pf.points[0].y)
            for (i in 1 until pf.points.size) lineTo(pf.points[i].x, pf.points[i].y)
            close()
        }
        val shaded = Color(
            red = baseColor.red * pf.brightness,
            green = baseColor.green * pf.brightness,
            blue = baseColor.blue * pf.brightness,
            alpha = baseColor.alpha,
        )
        drawPath(path, shaded)
        drawPath(path, Color.Black.copy(alpha = 0.35f), style = Stroke(width = 2f))

        if (pf.textMatrix != null) {
            // Clip the number to its own face polygon: it can never spill onto
            // a neighbouring face (which is drawn later and would cover the
            // spill, cutting the glyph) or onto the background.
            clipPath(path) { drawFaceNumber(pf) }
        }
    }
}

/**
 * Affine transform mapping glyph space (origin at the face centroid, +x along
 * the face's text baseline, +y down the face) onto the screen. Returns null
 * for back-facing or near-degenerate (edge-on) faces so no mirrored or
 * garbled numbers are drawn. [visible] comes from the camera-based visibility
 * test in [drawDie].
 */
private fun buildTextMatrix(
    visible: Boolean,
    p0: Offset,
    p1: Offset,
    p2: Offset,
): Matrix? {
    if (!visible) return null
    val ax = p1.x - p0.x
    val ay = p1.y - p0.y
    val bx = p2.x - p0.x
    val by = p2.y - p0.y
    val unitPx = hypot(ax, ay)
    if (unitPx < MIN_GLYPH_UNIT_PX) return null
    // Reject near-singular frames (face almost edge-on): the projected axes
    // are nearly parallel, so the transform would squash text into garbage.
    val det = ax * by - ay * bx
    if (abs(det) < 0.02f * unitPx * unitPx) return null
    val matrix = Matrix()
    // Source triangle is GLYPH_SPACE_SCALE units per face-frame unit so text
    // layout happens at a large text size (no sub-pixel rounding), while the
    // destination triangle is one face-frame unit per axis.
    val s = GLYPH_SPACE_SCALE
    val src = floatArrayOf(0f, 0f, s, 0f, 0f, s)
    val dst = floatArrayOf(p0.x, p0.y, p1.x, p1.y, p2.x, p2.y)
    return if (matrix.setPolyToPoly(src, 0, dst, 0, 3)) matrix else null
}

/** Draws the face label through the face's own glyph-space transform. */
private fun DrawScope.drawFaceNumber(pf: ProjectedFace) {
    val matrix = pf.textMatrix ?: return
    drawIntoCanvas { canvas ->
        // The glyph-space frame is radius-based (GLYPH_SPACE_SCALE units = one
        // face circumradius), while [TextFit] sizes the em from the face
        // INRADIUS in model units — so convert with GLYPH_SPACE_SCALE/radius.
        // Solids whose faces have a small inradius/radius ratio (D4/D8/D20
        // triangles) get proportionally smaller numbers that fit the face.
        val glyphUnitsPerModelUnit = GLYPH_SPACE_SCALE / pf.face.radius
        val baseSize = TextFit.textEmModelUnits(pf.face) * glyphUnitsPerModelUnit
        val paint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = baseSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        // Shrink multi-character labels (D100 "00".."90") so they fit the face:
        // keep the measured width within the inradius-based cap.
        val maxWidth = TextFit.maxLabelWidthModelUnits(pf.face) * glyphUnitsPerModelUnit
        val measured = paint.measureText(pf.label)
        if (measured > maxWidth) {
            paint.textSize = baseSize * maxWidth / measured
        }
        val native = canvas.nativeCanvas
        native.save()
        native.concat(matrix)
        // Baseline offset ≈ half the cap height so the glyph is vertically
        // centered on the face center in glyph space.
        native.drawText(
            pf.label,
            0f,
            paint.textSize * 0.35f,
            paint,
        )
        native.restore()
    }
}
