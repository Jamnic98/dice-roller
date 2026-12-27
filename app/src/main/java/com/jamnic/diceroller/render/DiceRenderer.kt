package com.jamnic.diceroller.render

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
import kotlin.math.atan2
import kotlin.math.max

/* Rendering-only visual constants (not physics tuning). */
private const val AMBIENT = 0.45f
private const val DIFFUSE = 0.55f
private const val CAMERA_DISTANCE_FACTOR = 3.5f
private const val FRONT_FACE_Z = 0.05f
private val LIGHT = Vec3(0.35f, 0.5f, 1f).normalized()

private class ProjectedFace(
    val face: Polyhedra.Face,
    val points: List<Offset>,
    val depth: Float,
    val normalWorld: Vec3,
    val centroid: Offset,
    val brightness: Float,
    val textAngleRad: Float,
    val faceRadiusPx: Float,
)

/**
 * Draws one die with a simple perspective projection (camera on +Z looking
 * along -Z), painter's algorithm over faces sorted by mean depth, flat
 * shading, and face numbers that rotate with their face. Numbers are only
 * drawn on front-facing faces (rotated normal z > 0).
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
        val perspScale = cameraDist / (cameraDist - c3.z)

        // Text rotation: project the centroid and a point offset along the
        // face's canonical text baseline; the 2D direction between them is
        // the text baseline angle (upright once the face settles onto +Z).
        val baselineWorld = q.rotate(face.textBaseline)
        val o0 = project(c3)
        val o1 = project(c3 + baselineWorld * (modelToPx * 0.5f))
        val dx = o1.x - o0.x
        val dy = o1.y - o0.y
        val textAngle = if (dx * dx + dy * dy > 1e-6f) atan2(dy, dx) else 0f

        val brightness = (AMBIENT + DIFFUSE * max(0f, nWorld.dot(LIGHT))).coerceIn(0f, 1f)
        ProjectedFace(
            face = face,
            points = points,
            depth = depth,
            normalWorld = nWorld,
            centroid = centroid,
            brightness = brightness,
            textAngleRad = textAngle,
            faceRadiusPx = face.radius * modelToPx * perspScale,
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

        if (pf.normalWorld.z > FRONT_FACE_Z) {
            drawFaceNumber(pf)
        }
    }
}

/** Draws the face value at the projected centroid, rotated into the face plane. */
private fun DrawScope.drawFaceNumber(pf: ProjectedFace) {
    val textSize = pf.faceRadiusPx * 0.9f
    if (textSize < 8f) return
    drawIntoCanvas { canvas ->
        val paint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            this.textSize = textSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val native = canvas.nativeCanvas
        native.save()
        native.rotate(
            Math.toDegrees(pf.textAngleRad.toDouble()).toFloat(),
            pf.centroid.x,
            pf.centroid.y,
        )
        native.drawText(
            pf.face.value.toString(),
            pf.centroid.x,
            pf.centroid.y + textSize * 0.35f,
            paint,
        )
        native.restore()
    }
}
