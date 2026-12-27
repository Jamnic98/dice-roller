package com.jamnic.diceroller.geometry

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Immutable quaternion (w, x, y, z) representing a rotation.
 * [rotate] maps model-space vectors to world space.
 */
data class Quaternion(val w: Float, val x: Float, val y: Float, val z: Float) {

    /** Hamilton product: applying [o] first, then this rotation. */
    operator fun times(o: Quaternion): Quaternion = Quaternion(
        w * o.w - x * o.x - y * o.y - z * o.z,
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
    )

    /** Rotates [v] by this quaternion (assumes unit quaternion). */
    fun rotate(v: Vec3): Vec3 {
        val qv = Vec3(x, y, z)
        val t = qv.cross(v) * 2f
        return v + t * w + qv.cross(t)
    }

    fun dot(o: Quaternion): Float = w * o.w + x * o.x + y * o.y + z * o.z

    /** Conjugate; equals the inverse for unit quaternions. */
    fun conjugate(): Quaternion = Quaternion(w, -x, -y, -z)

    fun normalized(): Quaternion {
        val len = sqrt(w * w + x * x + y * y + z * z)
        if (len < 1e-6f) return IDENTITY
        return Quaternion(w / len, x / len, y / len, z / len)
    }

    companion object {
        val IDENTITY = Quaternion(1f, 0f, 0f, 0f)

        fun fromAxisAngle(axis: Vec3, angleRadians: Float): Quaternion {
            val a = axis.normalized()
            val half = angleRadians / 2f
            val s = sin(half)
            return Quaternion(cos(half), a.x * s, a.y * s, a.z * s)
        }

        /**
         * Shortest-arc rotation that maps direction [from] onto direction [to].
         * Handles parallel and anti-parallel inputs.
         */
        fun rotationBetween(from: Vec3, to: Vec3): Quaternion {
            val a = from.normalized()
            val b = to.normalized()
            val d = a.dot(b).coerceIn(-1f, 1f)
            if (d > 0.999999f) return IDENTITY
            if (d < -0.999999f) {
                // 180 degrees: any axis perpendicular to [a] works.
                val ref = if (abs(a.x) < 0.9f) Vec3.X else Vec3.Y
                return fromAxisAngle(a.cross(ref), Math.PI.toFloat())
            }
            return fromAxisAngle(a.cross(b), acos(d))
        }

        /** Spherical linear interpolation between [a] and [b]; t in [0,1]. */
        fun slerp(a: Quaternion, b: Quaternion, t: Float): Quaternion {
            var cosOmega = a.dot(b)
            var end = b
            if (cosOmega < 0f) {
                // Negate to take the shortest path; q and -q are the same rotation.
                cosOmega = -cosOmega
                end = Quaternion(-b.w, -b.x, -b.y, -b.z)
            }
            return if (cosOmega > 0.9995f) {
                // Nearly identical: linear interpolation + normalize.
                Quaternion(
                    a.w + (end.w - a.w) * t,
                    a.x + (end.x - a.x) * t,
                    a.y + (end.y - a.y) * t,
                    a.z + (end.z - a.z) * t,
                ).normalized()
            } else {
                val omega = acos(cosOmega.coerceIn(-1f, 1f))
                val sinOmega = sin(omega)
                val s0 = sin((1f - t) * omega) / sinOmega
                val s1 = sin(t * omega) / sinOmega
                Quaternion(
                    a.w * s0 + end.w * s1,
                    a.x * s0 + end.x * s1,
                    a.y * s0 + end.y * s1,
                    a.z * s0 + end.z * s1,
                )
            }
        }
    }
}
