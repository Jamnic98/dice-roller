package com.jamnic.diceroller.render

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
private const val FRONT_FACE_Z = 0.05f
private val LIGHT = Vec3(0.35f, 0.5f, 1f).normalized()

/** Glyph-space text size: 1 glyph unit ≈ one face radius in px. */
private const val TEXT_SIZE_GLYPH_UNITS = 0.9f
/** Skip numbers whose apparent glyph unit is below this many px (illegible). */
private const val MIN_GLYPH_UNIT_PX = 6f

private class ProjectedFace(
    val face: Polyhedra.Face,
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
 */
fun DrawScope.drawDie(
    solid: Polyhedra.Solid,
    body: DieBody,
    centerPx: Offset,
    pixelsPerDp: Float,
    radiusPx: Float,
    baseColor: Color,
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
        // right (maps to world +Y, i.e. screen down, once settled). Projecting
        // centroid, centroid+right and centroid+down through the same
        // perspective projection yields the exact affine transform of the face
        // plane, so the number inherits the face's rotation, skew and
        // foreshortening.
        val rightWorld = q.rotate(face.textBaseline)
        val downWorld = q.rotate(face.normal.cross(face.textBaseline))
        val glyphUnit = modelToPx * face.radius
        val textMatrix = buildTextMatrix(
            nWorld,
            project(c3),
            project(c3 + rightWorld * glyphUnit),
            project(c3 + downWorld * glyphUnit),
        )

        val brightness = (AMBIENT + DIFFUSE * max(0f, nWorld.dot(LIGHT))).coerceIn(0f, 1f)
        ProjectedFace(
            face = face,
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
            drawFaceNumber(pf)
        }
    }
}

/**
 * Affine transform mapping glyph space (origin at the face centroid, +x along
 * the face's text baseline, +y down the face) onto the screen. Returns null
 * for back-facing or near-degenerate (edge-on) faces so no mirrored or
 * garbled numbers are drawn.
 */
private fun buildTextMatrix(
    normalWorld: Vec3,
    p0: Offset,
    p1: Offset,
    p2: Offset,
): Matrix? {
    if (normalWorld.z <= FRONT_FACE_Z) return null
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
    val src = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f)
    val dst = floatArrayOf(p0.x, p0.y, p1.x, p1.y, p2.x, p2.y)
    return if (matrix.setPolyToPoly(src, 0, dst, 0, 3)) matrix else null
}

/** Draws the face value through the face's own glyph-space transform. */
private fun DrawScope.drawFaceNumber(pf: ProjectedFace) {
    val matrix = pf.textMatrix ?: return
    drawIntoCanvas { canvas ->
        val paint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = TEXT_SIZE_GLYPH_UNITS
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val native = canvas.nativeCanvas
        native.save()
        native.concat(matrix)
        // Baseline offset ≈ half the cap height so the glyph is vertically
        // centered on the face centroid in glyph space.
        native.drawText(
            pf.face.value.toString(),
            0f,
            TEXT_SIZE_GLYPH_UNITS * 0.35f,
            paint,
        )
        native.restore()
    }
}
