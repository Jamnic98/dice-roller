package com.jamnic.diceroller.physics

import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Quaternion
import com.jamnic.diceroller.geometry.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure Kotlin physics for one die: 2D screen-plane motion (dp, origin at
 * screen center) plus full 3D orientation.
 *
 * Stage 1: in-place tumble + settle. Stage 2 adds [throwDie] (impulse + spin
 * scaled by strength) and the circular boundary bounce with restitution and
 * [PhysicsEvent.Bounced] events.
 *
 * The roll result is always chosen BEFORE calling [roll]/[throwDie]; the
 * engine only animates toward it. All tuning lives in [PhysicsConfig].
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
     * Throws the die across the screen: linear impulse plus random spin, both
     * scaled by [strength] (coerced to 0..1). The result [value] must already
     * be chosen; the die will settle showing it toward +Z. [direction] is the
     * throw direction in the screen plane (x, y); a near-zero direction picks
     * a random one.
     */
    fun throwDie(value: Int, strength: Float, direction: Vec3) {
        val s = strength.coerceIn(0f, 1f)
        die.targetValue = value
        die.settled = false
        settling = false
        belowThresholdSeconds = 0f
        var dir = Vec3(direction.x, direction.y, 0f)
        dir = if (dir.length() < 1e-3f) randomDirection2d() else dir.normalized()
        val impulse = PhysicsConfig.THROW_IMPULSE_MIN +
            s * (PhysicsConfig.THROW_IMPULSE_MAX - PhysicsConfig.THROW_IMPULSE_MIN)
        die.velocity = Vec3(dir.x * impulse, dir.y * impulse, 0f)
        val spin = PhysicsConfig.THROW_SPIN_MIN +
            s * (PhysicsConfig.THROW_SPIN_MAX - PhysicsConfig.THROW_SPIN_MIN)
        die.angularVelocity = randomSpin(spin, spin)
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

        // Integrate position.
        die.position = die.position + die.velocity * dt

        // Circular boundary bounce (round screen): reflect the radial velocity
        // component with restitution and emit Bounced(impactSpeed).
        if (boundaryRadius > 0f) {
            val maxDist = boundaryRadius - die.radius
            if (maxDist > 0f) {
                val dist = sqrt(
                    die.position.x * die.position.x + die.position.y * die.position.y,
                )
                if (dist > maxDist && dist > 1e-6f) {
                    val nx = die.position.x / dist
                    val ny = die.position.y / dist
                    // Positional correction back inside the circle.
                    die.position = Vec3(nx * maxDist, ny * maxDist, 0f)
                    val vn = die.velocity.x * nx + die.velocity.y * ny
                    if (vn > 0f) {
                        // v' = v - (1+e)*vn*n: tangential unchanged, radial
                        // scaled by e < 1, so the bounce never adds energy.
                        die.velocity = Vec3(
                            die.velocity.x - (1f + PhysicsConfig.RESTITUTION) * vn * nx,
                            die.velocity.y - (1f + PhysicsConfig.RESTITUTION) * vn * ny,
                            0f,
                        )
                        if (vn >= PhysicsConfig.BOUNCE_MIN_IMPACT) {
                            events.add(PhysicsEvent.Bounced(vn))
                        }
                    }
                }
            }
        }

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
     * Target orientation: the minimal rotation that brings the rolled value's
     * face normal onto +Z. Deliberately no random in-plane spin: each face's
     * number baseline ([Polyhedra.Face.textBaseline]) is defined so the number
     * ends upright and readable once settled.
     */
    private fun computeTargetOrientation(value: Int): Quaternion {
        val n = solid.faceNormalForValue(value)
        return Quaternion.rotationBetween(n, Vec3.Z).normalized()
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

    private fun randomDirection2d(): Vec3 {
        val angle = random.nextFloat() * 2f * PI.toFloat()
        return Vec3(cos(angle), sin(angle), 0f)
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
