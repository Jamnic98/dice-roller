package com.jamnic.diceroller.geometry

import com.jamnic.diceroller.dice.DieType
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Polyhedra meshes built from tables — no model files.
 *
 * For each solid we store the vertices and one normal per face; each face
 * polygon is derived in code as the *k* vertices with the highest
 * `dot(vertex, normal)` (k = 3 for D4/D8/D20, 4 for D6/D10, 5 for D12),
 * ordered angularly around the normal. The shading normal is recomputed with
 * Newell's method over the ordered polygon (aligned with the table normal).
 *
 * Stage 1 implements the D6; stages 3-4 add the other solids here.
 */
object Polyhedra {

    data class Face(
        val normal: Vec3,
        val vertices: List<Vec3>, // ordered polygon, counter-clockwise seen from outside
        val value: Int,
        val centroid: Vec3,
        val radius: Float, // mean distance of polygon vertices from the centroid (model units)
        /**
         * Model-space unit tangent (perpendicular to [normal]) used as the text
         * baseline for the face number. Chosen so that when the face is rotated
         * onto +Z by the minimal rotation (the settle target), the baseline maps
         * to world +X and the number reads upright.
         */
        val textBaseline: Vec3,
    )

    data class Solid(val vertices: List<Vec3>, val faces: List<Face>) {
        fun faceNormalForValue(value: Int): Vec3 =
            faces.firstOrNull { it.value == value }?.normal
                ?: throw IllegalArgumentException("no face with value $value")

        fun faceForValue(value: Int): Face =
            faces.firstOrNull { it.value == value }
                ?: throw IllegalArgumentException("no face with value $value")
    }

    /** D6 cube: vertices (+-1,+-1,+-1); normals +-X, +-Y, +-Z; opposite faces sum to 7. */
    val D6: Solid by lazy {
        val vertices = listOf(
            Vec3(-1f, -1f, -1f), Vec3(1f, -1f, -1f), Vec3(1f, 1f, -1f), Vec3(-1f, 1f, -1f),
            Vec3(-1f, -1f, 1f), Vec3(1f, -1f, 1f), Vec3(1f, 1f, 1f), Vec3(-1f, 1f, 1f),
        )
        // Value assignment: opposite faces sum to 7 (1<->6, 2<->5, 3<->4).
        val normals = listOf(Vec3.X, -Vec3.X, Vec3.Y, -Vec3.Y, Vec3.Z, -Vec3.Z)
        val values = listOf(1, 6, 2, 5, 3, 4)
        Solid(vertices, deriveFaces(vertices, normals, values, verticesPerFace = 4))
    }

    /**
     * Mesh for a die type. Only D6 exists so far; the other solids are added
     * in stages 3-4. D100 reuses the D10 mesh twice (tens + ones labels).
     */
    fun solidFor(type: DieType): Solid = when (type) {
        DieType.D6 -> D6
        else -> throw UnsupportedOperationException("${type.label} mesh is added in a later stage")
    }

    private fun deriveFaces(
        vertices: List<Vec3>,
        normals: List<Vec3>,
        values: List<Int>,
        verticesPerFace: Int,
    ): List<Face> {
        require(normals.size == values.size)
        return normals.mapIndexed { i, tableNormal ->
            buildFace(vertices, tableNormal.normalized(), values[i], verticesPerFace)
        }
    }

    private fun buildFace(vertices: List<Vec3>, normal: Vec3, value: Int, k: Int): Face {
        val chosen = vertices.sortedByDescending { it.dot(normal) }.take(k)
        require(chosen.size == k) { "not enough vertices for face $value" }
        // Order the polygon angularly around the normal so it is not self-intersecting.
        val ref = if (abs(normal.x) < 0.9f) Vec3.X else Vec3.Y
        val u = normal.cross(ref).normalized()
        val v = normal.cross(u).normalized()
        val centroid = chosen.reduce { a, b -> a + b } * (1f / chosen.size)
        val ordered = chosen.sortedBy { p ->
            val d = p - centroid
            atan2(d.dot(v), d.dot(u))
        }
        // Shading normal via Newell's method over the ordered polygon, aligned
        // with the table normal so the outward direction is preserved.
        var newell = Vec3.ZERO
        for (idx in ordered.indices) {
            val a = ordered[idx]
            val b = ordered[(idx + 1) % ordered.size]
            newell = newell + Vec3(
                (a.y - b.y) * (a.z + b.z),
                (a.z - b.z) * (a.x + b.x),
                (a.x - b.x) * (a.y + b.y),
            )
        }
        val shaded = newell.normalized().let { if (it.dot(normal) < 0f) -it else it }
        val radius = ordered.map { (it - centroid).length() }.average().toFloat()
        // Text baseline: inverse-settle rotation of world +X, so the number is
        // upright once the face is brought onto +Z (it is already perpendicular
        // to the normal because rotations preserve dot products).
        val settle = Quaternion.rotationBetween(shaded, Vec3.Z)
        val textBaseline = settle.conjugate().rotate(Vec3.X).normalized()
        return Face(shaded, ordered, value, centroid, radius, textBaseline)
    }
}
