package com.jamnic.diceroller.geometry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class Vec3QuaternionTest {

    private val random = Random(42)

    private fun randomVec(): Vec3 =
        Vec3(random.nextFloat() * 2f - 1f, random.nextFloat() * 2f - 1f, random.nextFloat() * 2f - 1f)

    private fun randomUnitQuaternion(): Quaternion =
        Quaternion.fromAxisAngle(randomVec(), random.nextFloat() * 2f * PI.toFloat())

    @Test
    fun vec3_basicMath() {
        val a = Vec3(1f, 2f, 3f)
        val b = Vec3(4f, 5f, 6f)
        assertEquals(Vec3(5f, 7f, 9f), a + b)
        assertEquals(Vec3(-3f, -3f, -3f), a - b)
        assertEquals(Vec3(2f, 4f, 6f), a * 2f)
        assertEquals(32f, a.dot(b), 1e-5f)
        assertEquals(Vec3(-3f, 6f, -3f), a.cross(b))
        assertEquals(sqrt(14f), a.length(), 1e-5f)
        assertEquals(1f, a.normalized().length(), 1e-5f)
    }

    @Test
    fun rotationPreservesLength() {
        repeat(1_000) {
            val q = randomUnitQuaternion()
            val v = randomVec()
            assertEquals(v.length(), q.rotate(v).length(), 1e-4f)
        }
    }

    @Test
    fun rotationAboutZ_mapsXtoY() {
        val q = Quaternion.fromAxisAngle(Vec3.Z, (PI / 2f).toFloat())
        val r = q.rotate(Vec3.X)
        assertEquals(0f, r.x, 1e-5f)
        assertEquals(1f, r.y, 1e-5f)
        assertEquals(0f, r.z, 1e-5f)
    }

    @Test
    fun quaternionMultiplication_composesRotations() {
        val q1 = Quaternion.fromAxisAngle(Vec3.Z, (PI / 2f).toFloat())
        val q2 = Quaternion.fromAxisAngle(Vec3.Z, (PI / 2f).toFloat())
        val composed = (q1 * q2).rotate(Vec3.X)
        // 180 degrees about Z: X -> -X
        assertEquals(-1f, composed.x, 1e-4f)
        assertEquals(0f, composed.y, 1e-4f)
    }

    @Test
    fun slerp_endpointsMatchInputs() {
        repeat(100) {
            val a = randomUnitQuaternion()
            val b = randomUnitQuaternion()
            val at0 = Quaternion.slerp(a, b, 0f)
            val at1 = Quaternion.slerp(a, b, 1f)
            // q and -q are the same rotation.
            assertEquals(1f, abs(at0.dot(a)), 1e-4f)
            assertEquals(1f, abs(at1.dot(b)), 1e-4f)
        }
    }

    @Test
    fun slerp_halfwayIsHalfRotation() {
        val a = Quaternion.IDENTITY
        val b = Quaternion.fromAxisAngle(Vec3.Z, (PI / 2f).toFloat())
        val half = Quaternion.slerp(a, b, 0.5f)
        val r = half.rotate(Vec3.X)
        val expected = PI / 4f
        assertEquals(cos(expected).toFloat(), r.x, 1e-4f)
        assertEquals(sin(expected).toFloat(), r.y, 1e-4f)
    }

    @Test
    fun rotationBetween_mapsFromOntoTo() {
        repeat(100) {
            val from = randomVec().normalized()
            val to = randomVec().normalized()
            val q = Quaternion.rotationBetween(from, to)
            val r = q.rotate(from).normalized()
            assertEquals(1f, r.dot(to.normalized()), 1e-4f)
        }
    }

    @Test
    fun rotationBetween_handlesAntiParallel() {
        val q = Quaternion.rotationBetween(Vec3.Z, -Vec3.Z)
        val r = q.rotate(Vec3.Z)
        assertEquals(-1f, r.z, 1e-4f)
    }

    @Test
    fun normalizedQuaternionHasUnitLength() {
        val q = Quaternion(2f, 3f, 4f, 5f).normalized()
        assertEquals(1f, sqrt(q.w * q.w + q.x * q.x + q.y * q.y + q.z * q.z), 1e-5f)
    }
}
