package com.jamnic.diceroller.physics

import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Quaternion
import com.jamnic.diceroller.geometry.Vec3
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure Kotlin physics for one die: 2D screen-plane motion (dp, origin at
 * screen center) plus full 3D orientation.
 *
 * Stage 1: in-place tumble + settle. [roll] gives the die a random spin; the
 * spin is damped; once spin stays low for [PhysicsConfig.SETTLE_DURATION] the
 * orientation slerps to the target quaternion that brings the rolled value's
 * face normal onto +Z (toward the viewer), then the die is marked settled and
 * [PhysicsEvent.Landed] is emitted. Throwing and boundary bounce are added in
 * stage 2.
 *
 * The roll result is always chosen BEFORE calling [roll]; the engine only
 * animates toward it.
 */
class PhysicsEngine(
    private val random: Random,
    private val solid: Polyhedra.Solid,
) {

    val die = DieBody(radius = 1f)

    /** Containment circle radius in dp; <= 0 disables the boundary (stage 2). */
    var boundaryRadius: Float = 0f
        private set

    private var belowThresholdSeconds = 0f
    private var settling = false
    private var settleElapsed = 0f
    private var settleStart = Quaternion.IDENTITY
    private var settleTarget = Quaternion.IDENTITY

    /** Updates the containment circle and die radius (dp). Idempotent. */
    fun setGeometry(boundaryRadiusDp: Float, dieRadiusDp: Float) {
        boundaryRadius = boundaryRadiusDp
        die.radius = dieRadiusDp
        clampInsideBoundary()
    }

    /** Starts an in-place tumble that will settle showing [value] toward +Z. */
    fun roll(value: Int) {
        die.targetValue = value
        die.settled = false
        settling = false
        belowThresholdSeconds = 0f
        die.position = Vec3.ZERO
        die.velocity = Vec3.ZERO
        die.angularVelocity = randomSpin(
            PhysicsConfig.TUMBLE_SPIN_MIN,
            PhysicsConfig.TUMBLE_SPIN_MAX,
        )
    }

    /**
     * Advances the simulation by [dtSeconds] (clamped to 50 ms) and returns
     * the events that occurred during the step. No-op once settled.
     */
    fun step(dtSeconds: Float): List<PhysicsEvent> {
        if (die.settled || dtSeconds <= 0f) return emptyList()
        val dt = dtSeconds.coerceAtMost(0.05f)
        val events = mutableListOf<PhysicsEvent>()

        if (settling) {
            settleElapsed += dt
            val t = (settleElapsed / PhysicsConfig.SETTLE_TIME).coerceIn(0f, 1f)
            die.orientation = Quaternion.slerp(settleStart, settleTarget, t).normalized()
            if (t >= 1f) {
                die.orientation = settleTarget.normalized()
                die.settled = true
                settling = false
                events.add(PhysicsEvent.Landed)
            }
            return events
        }

        // Integrate orientation: orientation = deltaQ * orientation (world-frame spin).
        val spin = die.angularVelocity.length()
        if (spin > 1e-6f) {
            val axis = die.angularVelocity * (1f / spin)
            val dq = Quaternion.fromAxisAngle(axis, spin * dt)
            die.orientation = (dq * die.orientation).normalized()
        }

        // Exponential damping (never adds energy).
        die.angularVelocity = die.angularVelocity * exp(-PhysicsConfig.ANGULAR_DAMPING * dt)
        die.velocity = die.velocity * exp(-PhysicsConfig.LINEAR_DAMPING * dt)

        // Integrate position (stage 1: velocity is always zero).
        die.position = die.position + die.velocity * dt
        if (boundaryRadius > 0f) clampInsideBoundary()

        // Settle detection: both speed and spin must stay low continuously.
        val speed = sqrt(die.velocity.x * die.velocity.x + die.velocity.y * die.velocity.y)
        val spinNow = die.angularVelocity.length()
        if (speed < PhysicsConfig.SETTLE_SPEED_THRESHOLD &&
            spinNow < PhysicsConfig.SETTLE_SPIN_THRESHOLD
        ) {
            belowThresholdSeconds += dt
            if (belowThresholdSeconds >= PhysicsConfig.SETTLE_DURATION) {
                settling = true
                settleElapsed = 0f
                settleStart = die.orientation
                settleTarget = computeTargetOrientation(die.targetValue)
                die.velocity = Vec3.ZERO
                die.angularVelocity = Vec3.ZERO
            }
        } else {
            belowThresholdSeconds = 0f
        }
        return events
    }

    /**
     * Target orientation: rotates the rolled value's face normal onto +Z,
     * then spins randomly about the world Z axis (which keeps the face at +Z).
     */
    private fun computeTargetOrientation(value: Int): Quaternion {
        val n = solid.faceNormalForValue(value)
        val align = Quaternion.rotationBetween(n, Vec3.Z)
        val spinAboutZ = Quaternion.fromAxisAngle(Vec3.Z, random.nextFloat() * 2f * PI.toFloat())
        return (spinAboutZ * align).normalized()
    }

    private fun randomSpin(min: Float, max: Float): Vec3 {
        val axis = Vec3(
            random.nextFloat() * 2f - 1f,
            random.nextFloat() * 2f - 1f,
            random.nextFloat() * 2f - 1f,
        )
        val safeAxis = if (axis.length() < 1e-3f) Vec3.X else axis.normalized()
        val magnitude = min + random.nextFloat() * (max - min)
        return safeAxis * magnitude
    }

    private fun clampInsideBoundary() {
        val maxDist = boundaryRadius - die.radius
        if (maxDist <= 0f) return
        val dist = sqrt(die.position.x * die.position.x + die.position.y * die.position.y)
        if (dist > maxDist && dist > 1e-6f) {
            val s = maxDist / dist
            die.position = Vec3(die.position.x * s, die.position.y * s, 0f)
        }
    }
}
