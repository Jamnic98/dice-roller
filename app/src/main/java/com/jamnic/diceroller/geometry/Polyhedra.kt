package com.jamnic.diceroller.geometry

import com.jamnic.diceroller.dice.DieType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Polyhedra meshes built from tables — no model files.
 *
 * For each solid we store the vertices and one normal per face; each face
 * polygon is derived in code as the *k* vertices with the highest
 * `dot(vertex, normal)` (k = 3 for D4/D8/D20, 4 for D6/D10, 5 for D12),
 * ordered angularly around the normal. The shading normal is recomputed with
 * Newell's method over the ordered polygon (aligned with the table normal).
 *
 * Value assignment: values 1..N, each exactly once; where the solid has
 * opposite face pairs (D6/D8/D10/D12/D20) opposite faces sum to N+1
 * ([assignValues]); the D4 has no opposite faces and gets sequential values.
 *
 * Dual-table note (D12/D20): the vertex tables below are the standard
 * Wikipedia coordinates, but a solid's face normals point along its dual's
 * vertices in the *cyclically permuted* orientation — e.g. the dodecahedron
 * table (±1,±1,±1), (0,±1/φ,±φ), (±1/φ,±φ,0), (±φ,0,±1/φ) has face normals
 * along (0,±φ,±1), (±1,0,±φ), (±φ,±1,0), not along (0,±1,±φ), (±1,±φ,0),
 * (±φ,0,±1). The normal tables below use the orientation that actually
 * matches the vertex table (verified numerically: max-dot face derivation,
 * planarity, Newell alignment).
 */
object Polyhedra {

    private val PHI = ((1f + sqrt(5f)) / 2f)

    data class Face(
        val normal: Vec3,
        val vertices: List<Vec3>, // ordered polygon, counter-clockwise seen from outside
        val value: Int,
        val centroid: Vec3,
        val radius: Float, // mean distance of polygon vertices from the centroid (model units)
        /**
         * Inradius: the minimum in-plane distance from the face centroid to any
         * polygon edge (model units) — the radius of the largest circle centered
         * at the centroid that fits inside the face. Triangular faces have
         * inradius ≈ 0.5 × radius, squares ≈ 0.707 × radius, so this is the
         * right basis for sizing face numbers on high-face-count solids.
         */
        val inradius: Float,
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

    /** D4 tetrahedron: face opposite each vertex, normal = negated vertex direction. */
    val D4: Solid by lazy {
        val vertices = listOf(
            Vec3(1f, 1f, 1f), Vec3(1f, -1f, -1f), Vec3(-1f, 1f, -1f), Vec3(-1f, -1f, 1f),
        )
        val normals = vertices.map { -it.normalized() }
        Solid(vertices, deriveFaces(vertices, normals, assignValues(normals, 4), verticesPerFace = 3))
    }

    /** D8 octahedron: vertices (+-1,0,0),(0,+-1,0),(0,0,+-1); normals (+-1,+-1,+-1)/sqrt(3). */
    val D8: Solid by lazy {
        val vertices = listOf(
            Vec3(1f, 0f, 0f), Vec3(-1f, 0f, 0f),
            Vec3(0f, 1f, 0f), Vec3(0f, -1f, 0f),
            Vec3(0f, 0f, 1f), Vec3(0f, 0f, -1f),
        )
        val normals = buildList {
            for (sx in listOf(1f, -1f)) {
                for (sy in listOf(1f, -1f)) {
                    for (sz in listOf(1f, -1f)) {
                        add(Vec3(sx, sy, sz).normalized())
                    }
                }
            }
        }
        Solid(vertices, deriveFaces(vertices, normals, assignValues(normals, 8), verticesPerFace = 3))
    }

    /**
     * D10 pentagonal trapezohedron: apexes (0,0,+-a); upper ring of 5 vertices
     * at z=+b, angles 72k°; lower ring of 5 at z=-b, angles 72k°+36°; kite
     * faces [top, upper_k, lower_k, upper_{k+1}] and the mirrored bottom kites.
     * The kites are exactly planar (for any ring radius r) when
     * b/a = (2 sin36° - sin72°) / (2 sin36° + sin72°) (~0.1056); face normals
     * are computed from the combinatorial kites via Newell's method.
     */
    val D10: Solid by lazy {
        val a = 1f
        val r = 1f
        val s36 = sin(36f * PI.toFloat() / 180f)
        val s72 = sin(72f * PI.toFloat() / 180f)
        val b = (2f * s36 - s72) / (2f * s36 + s72)
        val top = Vec3(0f, 0f, a)
        val bottom = Vec3(0f, 0f, -a)
        val upper = List(5) { k ->
            val ang = 72f * k * PI.toFloat() / 180f
            Vec3(r * cos(ang), r * sin(ang), b)
        }
        val lower = List(5) { k ->
            val ang = (72f * k + 36f) * PI.toFloat() / 180f
            Vec3(r * cos(ang), r * sin(ang), -b)
        }
        val vertices = listOf(top, bottom) + upper + lower
        val kites = buildList {
            for (k in 0 until 5) add(listOf(top, upper[k], lower[k], upper[(k + 1) % 5]))
            for (k in 0 until 5) add(listOf(bottom, lower[k], upper[(k + 1) % 5], lower[(k + 1) % 5]))
        }
        val normals = kites.map { poly ->
            val n = newellNormal(poly).normalized()
            val c = poly.reduce { p, q -> p + q } * (1f / poly.size)
            if (n.dot(c) < 0f) -n else n // outward
        }
        Solid(vertices, deriveFaces(vertices, normals, assignValues(normals, 10), verticesPerFace = 4))
    }

    /**
     * D12 dodecahedron: vertices (+-1,+-1,+-1), (0,+-1/φ,+-φ), (+-1/φ,+-φ,0),
     * (+-φ,0,+-1/φ); face normals along the cyclically permuted icosahedron
     * table (0,+-φ,+-1), (+-1,0,+-φ), (+-φ,+-1,0) (see the dual-table note).
     */
    val D12: Solid by lazy {
        val vertices = buildList {
            for (sx in listOf(1f, -1f)) {
                for (sy in listOf(1f, -1f)) {
                    for (sz in listOf(1f, -1f)) {
                        add(Vec3(sx, sy, sz))
                    }
                }
            }
            for (sy in listOf(1f, -1f)) {
                for (sz in listOf(1f, -1f)) {
                    add(Vec3(0f, sy / PHI, sz * PHI))
                }
            }
            for (sx in listOf(1f, -1f)) {
                for (sy in listOf(1f, -1f)) {
                    add(Vec3(sx / PHI, sy * PHI, 0f))
                }
            }
            for (sx in listOf(1f, -1f)) {
                for (sz in listOf(1f, -1f)) {
                    add(Vec3(sx * PHI, 0f, sz / PHI))
                }
            }
        }
        val normals = buildList {
            for (sy in listOf(1f, -1f)) {
                for (sz in listOf(1f, -1f)) {
                    add(Vec3(0f, sy * PHI, sz).normalized())
                }
            }
            for (sx in listOf(1f, -1f)) {
                for (sz in listOf(1f, -1f)) {
                    add(Vec3(sx, 0f, sz * PHI).normalized())
                }
            }
            for (sx in listOf(1f, -1f)) {
                for (sy in listOf(1f, -1f)) {
                    add(Vec3(sx * PHI, sy, 0f).normalized())
                }
            }
        }
        Solid(vertices, deriveFaces(vertices, normals, assignValues(normals, 12), verticesPerFace = 5))
    }

    /**
     * D20 icosahedron: vertices (0,+-1,+-φ), (+-1,+-φ,0), (+-φ,0,+-1); face
     * normals along the cyclically permuted dodecahedron table (see the
     * dual-table note).
     */
    val D20: Solid by lazy {
        val vertices = buildList {
            for (sy in listOf(1f, -1f)) {
                for (sz in listOf(1f, -1f)) {
                    add(Vec3(0f, sy, sz * PHI))
                }
            }
            for (sx in listOf(1f, -1f)) {
                for (sy in listOf(1f, -1f)) {
                    add(Vec3(sx, sy * PHI, 0f))
                }
            }
            for (sx in listOf(1f, -1f)) {
                for (sz in listOf(1f, -1f)) {
                    add(Vec3(sx * PHI, 0f, sz))
                }
            }
        }
        val normals = buildList {
            for (sx in listOf(1f, -1f)) {
                for (sy in listOf(1f, -1f)) {
                    for (sz in listOf(1f, -1f)) {
                        add(Vec3(sx, sy, sz).normalized())
                    }
                }
            }
            for (sy in listOf(1f, -1f)) {
                for (sz in listOf(1f, -1f)) {
                    add(Vec3(0f, sy * PHI, sz / PHI).normalized())
                }
            }
            for (sx in listOf(1f, -1f)) {
                for (sz in listOf(1f, -1f)) {
                    add(Vec3(sx / PHI, 0f, sz * PHI).normalized())
                }
            }
            for (sx in listOf(1f, -1f)) {
                for (sy in listOf(1f, -1f)) {
                    add(Vec3(sx * PHI, sy / PHI, 0f).normalized())
                }
            }
        }
        Solid(vertices, deriveFaces(vertices, normals, assignValues(normals, 20), verticesPerFace = 3))
    }

    /**
     * Mesh for a die type. D100 reuses the D10 mesh twice (tens + ones dice;
     * per-die labels live in [com.jamnic.diceroller.dice.DieLabels]).
     */
    fun solidFor(type: DieType): Solid = when (type) {
        DieType.D4 -> D4
        DieType.D6 -> D6
        DieType.D8 -> D8
        DieType.D10 -> D10
        DieType.D12 -> D12
        DieType.D20 -> D20
        DieType.D100 -> D10
    }

    /**
     * Assigns values 1..N to faces deterministically: opposite face pairs
     * (normals pointing in opposite directions) get complementary values
     * summing to N+1; a face without an opposite (D4) gets the next sequential
     * value.
     */
    private fun assignValues(normals: List<Vec3>, faceCount: Int): List<Int> {
        val values = IntArray(normals.size) { -1 }
        var nextLow = 1
        for (i in normals.indices) {
            if (values[i] >= 0) continue
            val j = normals.indices.firstOrNull {
                it != i && values[it] < 0 && normals[i].dot(normals[it]) < -0.9999f
            }
            if (j != null) {
                values[i] = nextLow
                values[j] = faceCount + 1 - nextLow
                nextLow++
            } else {
                values[i] = nextLow
                nextLow++
            }
        }
        return values.toList()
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

    /** Newell's method normal over an ordered polygon (not normalized). */
    private fun newellNormal(polygon: List<Vec3>): Vec3 {
        var n = Vec3.ZERO
        for (idx in polygon.indices) {
            val a = polygon[idx]
            val b = polygon[(idx + 1) % polygon.size]
            n = n + Vec3(
                (a.y - b.y) * (a.z + b.z),
                (a.z - b.z) * (a.x + b.x),
                (a.x - b.x) * (a.y + b.y),
            )
        }
        return n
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
        val newell = newellNormal(ordered)
        val shaded = newell.normalized().let { if (it.dot(normal) < 0f) -it else it }
        val radius = ordered.map { (it - centroid).length() }.average().toFloat()
        // Inradius: minimum distance from the centroid to any edge line. The
        // centroid lies in the face plane, so the 3D point-to-line distance
        // |(c-a) x (b-a)| / |b-a| is exactly the in-plane distance.
        val inradius = ordered.indices.map { i ->
            val a = ordered[i]
            val b = ordered[(i + 1) % ordered.size]
            val edge = b - a
            val edgeLen = edge.length()
            if (edgeLen < 1e-6f) Float.MAX_VALUE
            else (centroid - a).cross(edge).length() / edgeLen
        }.min()
        // Text baseline: inverse-settle rotation of world +X, so the number is
        // upright once the face is brought onto +Z (it is already perpendicular
        // to the normal because rotations preserve dot products).
        val settle = Quaternion.rotationBetween(shaded, Vec3.Z)
        val textBaseline = settle.conjugate().rotate(Vec3.X).normalized()
        return Face(shaded, ordered, value, centroid, radius, inradius, textBaseline)
    }
}
