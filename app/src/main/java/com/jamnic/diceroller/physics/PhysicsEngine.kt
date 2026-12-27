package com.jamnic.diceroller.physics

import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Quaternion
import com.jamnic.diceroller.geometry.Vec3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure Kotlin physics for N dice: 2D screen-plane motion (dp, origin at
 * screen center) plus full 3D orientation per die.
 *
 * Stage 1: in-place tumble + settle. Stage 2 adds [throwDie] (impulse + spin
 * scaled by strength) and the circular boundary bounce with restitution.
 * Stage 3 generalizes to N dice ([dice], [setDieCount], [throwAll]) with
 * equal-mass elastic die-vs-die collision: impulse along the center line plus
 * iterative positional correction so dice never overlap, and [PhysicsEvent.Bounced]
 * events for die-die impacts too.
 *
 * The roll result is always chosen BEFORE calling [roll]/[throwDie]/[throwAll];
 * the engine only animates toward it. All tuning lives in [PhysicsConfig].
 *
 * Settled dice act as static obstacles: a moving or aligning die bounces off
 * them, but they are never woken, moved or re-oriented by a collision.
 * Aligning dice still glide with damped velocity and stay fully collidable.
 */
class PhysicsEngine(
    private val random: Random,
    private var solid: Polyhedra.Solid,
) {

    /** Per-die simulation bookkeeping around a [DieBody]. */
    private class DieSim(val body: DieBody) {
        var belowThresholdSeconds = 0f
        /** Final in-plane (Z-axis only) presentation spin state. */
        var zActive = false
        var zElapsed = 0f
        var zDuration = PhysicsConfig.Z_MIN_TIME
        var zAngle = 0f // signed total Z rotation of the presentation spin
        var zStart: Quaternion = Quaternion.IDENTITY
        /** Roll-coupled tumble state (throws only; direct-mutation callers keep manual spin). */
        var rollCoupled = false
        var freeSpin: Vec3 = Vec3.ZERO
        var rollAxis: Vec3 = Vec3.X

        fun cancelMotion() {
            body.velocity = Vec3.ZERO
            body.angularVelocity = Vec3.ZERO
            body.settled = true
            belowThresholdSeconds = 0f
            zActive = false
            zElapsed = 0f
            rollCoupled = false
            freeSpin = Vec3.ZERO
        }
    }

    private val sims = mutableListOf(DieSim(DieBody(radius = 1f)))

    /** All dice, in order. Stage 1-2 call sites use [die] (the first die). */
    val dice: List<DieBody> get() = sims.map { it.body }

    /** The first die (stage 1-2 compatibility). */
    val die: DieBody get() = sims[0].body

    val dieCount: Int get() = sims.size

    /** True when every die has finished settling. */
    val allSettled: Boolean get() = sims.all { it.body.settled }

    /** Containment circle radius in dp; <= 0 disables the boundary. */
    var boundaryRadius: Float = 0f
        private set

    // --- Minimum tumble window (user-requested ~3 s rolls) ---
    /** Seconds since the last throw/energize; only meaningful while [tumbleWindow] > 0. */
    private var tumbleElapsed = 0f
    /** Current tumble-window length (s); 0 = inactive. Set by throws and [energize]. */
    private var tumbleWindow = 0f
    /**
     * True while the minimum-tumble window runs: settle detection is suspended
     * and damping is reduced (never negative — no energy is ever added), so a
     * throw keeps visibly tumbling for [PhysicsConfig.MIN_TUMBLE_SECONDS].
     */
    private val tumbleActive: Boolean get() = tumbleWindow > 0f && tumbleElapsed < tumbleWindow

    /** Starts the minimum-tumble window for [seconds]. */
    private fun startTumbleWindow(seconds: Float) {
        tumbleElapsed = 0f
        tumbleWindow = seconds
    }

    /** Clears the tumble window (motion cancelled or all dice settled). */
    private fun clearTumbleWindow() {
        tumbleElapsed = 0f
        tumbleWindow = 0f
    }

    /** Updates the containment circle and all die radii (dp). Idempotent. */
    fun setGeometry(boundaryRadiusDp: Float, dieRadiusDp: Float) {
        boundaryRadius = boundaryRadiusDp
        for (s in sims) s.body.radius = dieRadiusDp
        // Dice laid out before the geometry was known (e.g. a persisted
        // multi-dice selection applied in onCreate, before the first
        // composition) sit at stale offsets that overlap once the real radius
        // is applied. Re-lay them out whenever nothing is moving so resting
        // dice never render overlapping; a roll in progress keeps its positions.
        if (allSettled) layoutDice()
        resolvePositions(moveSettled = true, slop = 0f)
    }

    /**
     * Switches the die solid (stage 4 die-type selector). Any in-progress
     * motion is cancelled and all dice restart settled with identity
     * orientation; positions are kept (re-resolved against overlap).
     */
    fun setSolid(newSolid: Polyhedra.Solid) {
        if (newSolid === solid) return
        solid = newSolid
        clearTumbleWindow()
        for (s in sims) {
            s.cancelMotion()
            s.body.orientation = Quaternion.IDENTITY
            s.body.targetValue = 1
        }
        resolvePositions(moveSettled = true, slop = 0f)
    }

    /**
     * Adds or removes dice. Any in-progress motion is cancelled, all dice are
     * re-laid-out symmetrically inside the boundary (initial positions never
     * overlap) and start settled with identity orientation.
     */
    fun setDieCount(count: Int) {
        require(count >= 1) { "need at least one die, was $count" }
        if (count == sims.size) return
        clearTumbleWindow()
        while (sims.size > count) sims.removeAt(sims.lastIndex)
        while (sims.size < count) sims.add(DieSim(DieBody(radius = die.radius)))
        for (s in sims) {
            s.cancelMotion()
            s.body.orientation = Quaternion.IDENTITY
            s.body.targetValue = 1
        }
        layoutDice()
        resolvePositions(moveSettled = true, slop = 0f)
    }

    /** Places all dice evenly on a circle inside the boundary (initial layout). */
    private fun layoutDice() {
        val n = sims.size
        if (n == 1) {
            sims[0].body.position = Vec3.ZERO
            return
        }
        val radius = sims[0].body.radius
        val free = if (boundaryRadius > 0f) {
            (boundaryRadius - radius).coerceAtLeast(0f)
        } else {
            radius * 2f
        }
        val minDist = radius * 1.2f
        val dist = if (free > minDist) {
            (free * PhysicsConfig.INITIAL_DIE_OFFSET_FRACTION).coerceIn(minDist, free)
        } else {
            free
        }
        for (i in sims.indices) {
            val angle = -PI.toFloat() / 2f + i * 2f * PI.toFloat() / n
            sims[i].body.position = Vec3(cos(angle) * dist, sin(angle) * dist, 0f)
        }
    }

    /**
     * Starts an in-place tumble of the FIRST die that will settle showing
     * [value] toward +Z. Stage 1-2 compatibility: single-die semantics, the
     * die is re-centered. Multi-die call sites should use [rollAll].
     */
    fun roll(value: Int) {
        val s = sims[0]
        s.body.targetValue = value
        s.body.settled = false
        s.belowThresholdSeconds = 0f
        s.zActive = false
        s.rollCoupled = false
        s.freeSpin = Vec3.ZERO
        s.body.position = Vec3.ZERO
        s.body.velocity = Vec3.ZERO
        s.body.angularVelocity = randomSpin(
            PhysicsConfig.TUMBLE_SPIN_MIN,
            PhysicsConfig.TUMBLE_SPIN_MAX,
        )
        clearTumbleWindow() // legacy in-place tumble: no minimum-duration window
    }

    /**
     * Starts an in-place tumble of ALL dice; die i will settle showing
     * [values][i] toward +Z. Dice keep their current (non-overlapping)
     * positions.
     */
    fun rollAll(values: List<Int>) {
        require(values.size == sims.size) {
            "expected ${sims.size} values, got ${values.size}"
        }
        for (i in sims.indices) {
            val s = sims[i]
            s.body.targetValue = values[i]
            s.body.settled = false
            s.belowThresholdSeconds = 0f
            s.zActive = false
            s.rollCoupled = false
            s.freeSpin = Vec3.ZERO
            s.body.velocity = Vec3.ZERO
            s.body.angularVelocity = randomSpin(
                PhysicsConfig.TUMBLE_SPIN_MIN,
                PhysicsConfig.TUMBLE_SPIN_MAX,
            )
        }
        clearTumbleWindow() // legacy in-place tumble: no minimum-duration window
    }

    /**
     * Throws the FIRST die across the screen: linear impulse plus random spin,
     * both scaled by [strength] (coerced to 0..1). The result [value] must
     * already be chosen; the die will settle showing it toward +Z. [direction]
     * is the throw direction in the screen plane (x, y); a near-zero direction
     * picks a random one. Stage 1-2 compatibility; see [throwAll] for N dice.
     */
    fun throwDie(value: Int, strength: Float, direction: Vec3) {
        val s = strength.coerceIn(0f, 1f)
        val sim = sims[0]
        sim.body.targetValue = value
        sim.body.settled = false
        sim.belowThresholdSeconds = 0f
        sim.zActive = false
        sim.rollCoupled = true
        sim.freeSpin = randomSpin(PhysicsConfig.FREE_SPIN_MIN, PhysicsConfig.FREE_SPIN_MAX)
        var dir = Vec3(direction.x, direction.y, 0f)
        dir = if (dir.length() < 1e-3f) randomDirection2d() else dir.normalized()
        val impulse = PhysicsConfig.THROW_IMPULSE_MIN +
            s * (PhysicsConfig.THROW_IMPULSE_MAX - PhysicsConfig.THROW_IMPULSE_MIN)
        sim.body.velocity = Vec3(dir.x * impulse, dir.y * impulse, 0f)
        updateRollSpin(sim, 0f)
        startTumbleWindow(PhysicsConfig.MIN_TUMBLE_SECONDS)
    }

    /**
     * Throws ALL dice together: die i gets result [values][i] (chosen beforehand)
     * and settles showing it toward +Z. Throw directions are spread around
     * [direction] (die i rotated by i*PI/(n-1), plus random jitter) so multi-die
     * throws fly apart and collide; a near-zero [direction] picks a random base
     * direction. With one die this matches [throwDie].
     */
    fun throwAll(values: List<Int>, strength: Float, direction: Vec3) {
        require(values.size == sims.size) {
            "expected ${sims.size} values, got ${values.size}"
        }
        val s = strength.coerceIn(0f, 1f)
        var base = Vec3(direction.x, direction.y, 0f)
        base = if (base.length() < 1e-3f) randomDirection2d() else base.normalized()
        val impulse = PhysicsConfig.THROW_IMPULSE_MIN +
            s * (PhysicsConfig.THROW_IMPULSE_MAX - PhysicsConfig.THROW_IMPULSE_MIN)
        val n = sims.size
        for (i in sims.indices) {
            val spread = if (n <= 1) 0f else {
                i * PI.toFloat() / (n - 1) +
                    (random.nextFloat() * 2f - 1f) * PhysicsConfig.THROW_DIRECTION_JITTER_RADIANS
            }
            val dir = rotate2d(base, spread)
            val sim = sims[i]
            sim.body.targetValue = values[i]
            sim.body.settled = false
            sim.belowThresholdSeconds = 0f
            sim.zActive = false
            sim.rollCoupled = true
            sim.freeSpin = randomSpin(PhysicsConfig.FREE_SPIN_MIN, PhysicsConfig.FREE_SPIN_MAX)
            sim.body.velocity = Vec3(dir.x * impulse, dir.y * impulse, 0f)
            updateRollSpin(sim, 0f)
        }
        startTumbleWindow(PhysicsConfig.MIN_TUMBLE_SECONDS)
    }

    /**
     * Continued shaking: adds impulse and spin to every die WITHOUT changing
     * the already-picked target values, and restarts the tumble window for
     * [PhysicsConfig.SHAKE_TAIL_SECONDS]. Shakes that keep arriving within
     * that tail keep the dice rolling indefinitely; when the shaking stops
     * the window expires and the dice decelerate and settle on the picked
     * result. Speed and spin are capped so vigorous shaking cannot run away.
     */
    fun energize(strength: Float, direction: Vec3) {
        val s = strength.coerceIn(0f, 1f)
        var base = Vec3(direction.x, direction.y, 0f)
        base = if (base.length() < 1e-3f) randomDirection2d() else base.normalized()
        val impulse = PhysicsConfig.ENERGIZE_IMPULSE_MIN +
            s * (PhysicsConfig.ENERGIZE_IMPULSE_MAX - PhysicsConfig.ENERGIZE_IMPULSE_MIN)
        val n = sims.size
        for (i in sims.indices) {
            val spread = if (n <= 1) 0f else {
                i * PI.toFloat() / (n - 1) +
                    (random.nextFloat() * 2f - 1f) * PhysicsConfig.THROW_DIRECTION_JITTER_RADIANS
            }
            val dir = rotate2d(base, spread)
            val sim = sims[i]
            sim.body.settled = false
            sim.zActive = false
            sim.belowThresholdSeconds = 0f
            sim.rollCoupled = true
            var v = sim.body.velocity + Vec3(dir.x * impulse, dir.y * impulse, 0f)
            val speed = v.length()
            if (speed > PhysicsConfig.ENERGIZE_MAX_SPEED_DP) {
                v = v * (PhysicsConfig.ENERGIZE_MAX_SPEED_DP / speed)
            }
            sim.body.velocity = v
            sim.freeSpin = sim.freeSpin + randomSpin(
                PhysicsConfig.FREE_SPIN_MIN,
                PhysicsConfig.FREE_SPIN_MAX,
            )
            val freeSpinMag = sim.freeSpin.length()
            if (freeSpinMag > PhysicsConfig.ENERGIZE_FREE_SPIN_CAP_RAD_S) {
                sim.freeSpin = sim.freeSpin * (PhysicsConfig.ENERGIZE_FREE_SPIN_CAP_RAD_S / freeSpinMag)
            }
            updateRollSpin(sim, 0f)
            val spin = sim.body.angularVelocity.length()
            if (spin > PhysicsConfig.ENERGIZE_MAX_SPIN_RAD_S) {
                sim.body.angularVelocity =
                    sim.body.angularVelocity * (PhysicsConfig.ENERGIZE_MAX_SPIN_RAD_S / spin)
            }
        }
        startTumbleWindow(PhysicsConfig.SHAKE_TAIL_SECONDS)
    }

    /**
     * Advances the simulation by [dtSeconds] (clamped to 50 ms) and returns
     * the events that occurred during the step. No-op once all dice settled.
     */
    fun step(dtSeconds: Float): List<PhysicsEvent> {
        if (allSettled || dtSeconds <= 0f) return emptyList()
        val dt = dtSeconds.coerceAtMost(0.05f)
        if (tumbleWindow > 0f) tumbleElapsed += dt
        val events = mutableListOf<PhysicsEvent>()

        for (s in sims) {
            if (s.body.settled) continue
            if (s.zActive) {
                zStep(s, dt, events)
                continue
            }
            integrate(s, dt)
            steerNormal(s, dt)
        }

        if (boundaryRadius > 0f) {
            for (s in sims) {
                if (s.body.settled) continue
                boundaryBounce(s, events)
            }
        }
        if (sims.size > 1) dieDieBounce(events)
        resolvePositions(moveSettled = false)
        for (s in sims) {
            if (s.body.settled || s.zActive) continue
            detectSettle(s, dt, events)
        }
        if (allSettled) clearTumbleWindow()
        return events
    }

    /**
     * Continuous steering of the winning face's normal toward +Z during the
     * tumble, at a CONSTANT moderate rate: it converges early and never surges
     * late (no acceleration, no late flips). Only the tilt is corrected — the
     * pull axis is normal x Z, so the in-plane angle is left to the free spin
     * until the final Z-axis presentation spin.
     */
    private fun steerNormal(s: DieSim, dt: Float) {
        val n = winningNormal(s)
        val dotZ = n.dot(Vec3.Z).coerceIn(-1f, 1f)
        if (dotZ > 0.9999f) return
        val angle = acos(dotZ) // remaining tilt of the winning face
        val qAlign = Quaternion.rotationBetween(n, Vec3.Z)
        // Nearest orientation with the winning face exactly up, same in-plane angle.
        val target = (qAlign * s.body.orientation).normalized()
        // Budget: the steering may never rotate the die faster than a share of
        // its current spin (plus a small floor so late convergence still
        // finishes). It therefore always blends into the tumble — never a
        // sudden snap at throw time, never a surge after the die slows down.
        val spin = s.body.angularVelocity.length()
        val maxSpeed = max(spin * PhysicsConfig.STEER_SHARE, PhysicsConfig.MIN_STEER_SPEED)
        val desiredStep = PhysicsConfig.NORMAL_STEER_RATE * angle * dt
        val step = minOf(desiredStep, maxSpeed * dt).coerceAtMost(angle)
        val k = (step / angle).coerceIn(0f, 1f)
        s.body.orientation = Quaternion.slerp(s.body.orientation, target, k).normalized()
    }

    /** World-space normal of the rolled value's face. */
    private fun winningNormal(s: DieSim): Vec3 =
        s.body.orientation.rotate(solid.faceNormalForValue(s.body.targetValue)).normalized()

    /**
     * Roll-coupled spin: the die tumbles end-over-end around the horizontal axis
     * perpendicular to its velocity (like a wheel rolling along the screen), with
     * magnitude coupled to speed (omega = v / r x ROLL_SPIN_FACTOR), plus a
     * decaying chaotic free-spin component. Bounces change the velocity, so the
     * tumble axis follows the motion — like a real die bouncing and rolling.
     */
    private fun updateRollSpin(s: DieSim, dt: Float) {
        val dampingScale = if (tumbleActive) PhysicsConfig.TUMBLE_DAMPING_SCALE else 1f
        s.freeSpin = s.freeSpin * exp(-PhysicsConfig.FREE_SPIN_DAMPING * dampingScale * dt)
        val v = s.body.velocity
        val speed = sqrt(v.x * v.x + v.y * v.y)
        if (speed > 1e-3f) {
            s.rollAxis = Vec3(-v.y, v.x, 0f) * (1f / speed)
        }
        val radius = max(s.body.radius, PhysicsConfig.MIN_ROLL_RADIUS_DP)
        val rollMag = (speed / radius * PhysicsConfig.ROLL_SPIN_FACTOR)
            .coerceAtMost(PhysicsConfig.MAX_ROLL_SPIN)
        s.body.angularVelocity = s.rollAxis * rollMag + s.freeSpin
    }

    /** Orientation integration, exponential damping and position integration. */
    private fun integrate(s: DieSim, dt: Float) {
        if (s.rollCoupled) {
            updateRollSpin(s, dt)
        }
        // Integrate orientation: orientation = deltaQ * orientation (world-frame spin).
        val spin = s.body.angularVelocity.length()
        if (spin > 1e-6f) {
            val axis = s.body.angularVelocity * (1f / spin)
            val dq = Quaternion.fromAxisAngle(axis, spin * dt)
            s.body.orientation = (dq * s.body.orientation).normalized()
        }

        // Exponential damping (never adds energy). Inside the minimum-tumble
        // window damping is only REDUCED ([TUMBLE_DAMPING_SCALE]) so the
        // throw's own energy carries a ~3 s roll; energy still only decreases.
        val dampingScale = if (tumbleActive) PhysicsConfig.TUMBLE_DAMPING_SCALE else 1f
        if (!s.rollCoupled) {
            s.body.angularVelocity =
                s.body.angularVelocity * exp(-PhysicsConfig.ANGULAR_DAMPING * dampingScale * dt)
        }
        s.body.velocity = s.body.velocity * exp(-PhysicsConfig.LINEAR_DAMPING * dampingScale * dt)

        // Integrate position.
        s.body.position = s.body.position + s.body.velocity * dt
    }

    /**
     * Circular boundary bounce (round screen): reflects the radial velocity
     * component with restitution and emits Bounced(impactSpeed). The positional
     * clamp back inside the circle happens in [resolvePositions].
     */
    private fun boundaryBounce(s: DieSim, events: MutableList<PhysicsEvent>) {
        val maxDist = boundaryRadius - s.body.radius
        if (maxDist <= 0f) return
        val pos = s.body.position
        val dist = sqrt(pos.x * pos.x + pos.y * pos.y)
        if (dist > maxDist && dist > 1e-6f) {
            val nx = pos.x / dist
            val ny = pos.y / dist
            val vn = s.body.velocity.x * nx + s.body.velocity.y * ny
            if (vn > 0f) {
                // v' = v - (1+e)*vn*n: tangential unchanged, radial
                // scaled by e < 1, so the bounce never adds energy.
                s.body.velocity = Vec3(
                    s.body.velocity.x - (1f + PhysicsConfig.RESTITUTION) * vn * nx,
                    s.body.velocity.y - (1f + PhysicsConfig.RESTITUTION) * vn * ny,
                    0f,
                )
                if (vn >= PhysicsConfig.BOUNCE_MIN_IMPACT) {
                    events.add(PhysicsEvent.Bounced(vn, PhysicsEvent.BounceSource.BOUNDARY))
                }
            }
        }
    }

    /**
     * Die-vs-die collision response: for every overlapping pair, an impulse
     * along the center line. Two moving dice get an equal-mass elastic
     * impulse (restitution [PhysicsConfig.DIE_DIE_RESTITUTION] < 1, so kinetic
     * energy never increases); a moving die hitting a settled die
     * reflects off it as off a static wall. Emits Bounced(DIE_DIE) for impacts
     * above [PhysicsConfig.DIE_DIE_MIN_IMPACT].
     */
    private fun dieDieBounce(events: MutableList<PhysicsEvent>) {
        for (i in 0 until sims.size) {
            for (j in i + 1 until sims.size) {
                val a = sims[i]
                val b = sims[j]
                if (a.body.settled && b.body.settled) continue
                val pa = a.body.position
                val pb = b.body.position
                val dx = pb.x - pa.x
                val dy = pb.y - pa.y
                val dist = sqrt(dx * dx + dy * dy)
                val minDist = a.body.radius + b.body.radius
                if (dist >= minDist) continue
                val nx: Float
                val ny: Float
                if (dist > 1e-6f) {
                    nx = dx / dist
                    ny = dy / dist
                } else {
                    val angle = random.nextFloat() * 2f * PI.toFloat()
                    nx = cos(angle)
                    ny = sin(angle)
                }
                // Relative velocity of b w.r.t. a along the center line.
                val vn = (b.body.velocity.x - a.body.velocity.x) * nx +
                    (b.body.velocity.y - a.body.velocity.y) * ny
                if (vn >= 0f) continue // separating
                val aMovable = !a.body.settled
                val bMovable = !b.body.settled
                if (!aMovable && !bMovable) continue
                val e = PhysicsConfig.DIE_DIE_RESTITUTION
                if (aMovable && bMovable) {
                    // Equal-mass elastic impulse: J = -(1+e)*vn/2 per die.
                    val j = -(1f + e) * vn / 2f
                    a.body.velocity = Vec3(
                        a.body.velocity.x - j * nx,
                        a.body.velocity.y - j * ny,
                        0f,
                    )
                    b.body.velocity = Vec3(
                        b.body.velocity.x + j * nx,
                        b.body.velocity.y + j * ny,
                        0f,
                    )
                } else if (aMovable) {
                    // b is static: reflect a's normal velocity component.
                    val van = a.body.velocity.x * nx + a.body.velocity.y * ny
                    a.body.velocity = Vec3(
                        a.body.velocity.x - (1f + e) * van * nx,
                        a.body.velocity.y - (1f + e) * van * ny,
                        0f,
                    )
                } else {
                    // a is static: reflect b's normal velocity component.
                    val vbn = b.body.velocity.x * nx + b.body.velocity.y * ny
                    b.body.velocity = Vec3(
                        b.body.velocity.x - (1f + e) * vbn * nx,
                        b.body.velocity.y - (1f + e) * vbn * ny,
                        0f,
                    )
                }
                val impact = -vn
                if (impact >= PhysicsConfig.DIE_DIE_MIN_IMPACT) {
                    events.add(PhysicsEvent.Bounced(impact, PhysicsEvent.BounceSource.DIE_DIE))
                }
            }
        }
    }

    /**
     * Iteratively separates overlapping dice and clamps every die inside the
     * boundary circle. With [moveSettled] = false only freely moving dice are
     * moved (settled dice are static obstacles); with true, all dice
     * may be moved (initial layout / geometry changes). [slop] is the overlap
     * at or below which a pair counts as separated.
     */
    private fun resolvePositions(
        moveSettled: Boolean,
        slop: Float = PhysicsConfig.COLLISION_SLOP_DP,
    ) {
        repeat(PhysicsConfig.POSITION_SOLVER_ITERATIONS) {
            var moved = false
            for (i in 0 until sims.size) {
                for (j in i + 1 until sims.size) {
                    if (separatePair(sims[i], sims[j], moveSettled, slop)) moved = true
                }
            }
            for (s in sims) {
                if (clampInsideBoundary(s.body)) moved = true
            }
            if (!moved) return
        }
    }

    /** Pushes an overlapping pair apart; returns true if anything moved. */
    private fun separatePair(a: DieSim, b: DieSim, moveSettled: Boolean, slop: Float): Boolean {
        val pa = a.body.position
        val pb = b.body.position
        val dx = pb.x - pa.x
        val dy = pb.y - pa.y
        val dist = sqrt(dx * dx + dy * dy)
        val minDist = a.body.radius + b.body.radius
        val overlap = minDist - dist
        if (overlap <= slop) return false
        val aMovable = moveSettled || !a.body.settled
        val bMovable = moveSettled || !b.body.settled
        if (!aMovable && !bMovable) return false
        val nx: Float
        val ny: Float
        if (dist > 1e-6f) {
            nx = dx / dist
            ny = dy / dist
        } else {
            val angle = random.nextFloat() * 2f * PI.toFloat()
            nx = cos(angle)
            ny = sin(angle)
        }
        // Each movable die takes half the overlap (all of it if the other is
        // static), pushed directly away from the other die.
        val aShare = if (!aMovable) 0f else if (bMovable) overlap / 2f else overlap
        val bShare = if (!bMovable) 0f else if (aMovable) overlap / 2f else overlap
        if (aMovable) {
            a.body.position = Vec3(pa.x - nx * aShare, pa.y - ny * aShare, 0f)
        }
        if (bMovable) {
            b.body.position = Vec3(pb.x + nx * bShare, pb.y + ny * bShare, 0f)
        }
        return true
    }

    /** Clamps one die inside the containment circle; returns true if moved. */
    private fun clampInsideBoundary(body: DieBody): Boolean {
        if (boundaryRadius <= 0f) return false
        val maxDist = boundaryRadius - body.radius
        if (maxDist <= 0f) return false
        val dist = sqrt(body.position.x * body.position.x + body.position.y * body.position.y)
        if (dist > maxDist && dist > 1e-6f) {
            val s = maxDist / dist
            body.position = Vec3(body.position.x * s, body.position.y * s, 0f)
            return true
        }
        return false
    }

    /**
     * Landing detection: once speed and spin stay below the alignment
     * thresholds, the final alignment begins — while the die is still visibly
     * spinning — and eases it onto the rolled face.
     */
    /**
     * Settle detection: when translation and spin have decayed and the winning
     * face is essentially up, the die settles — the last ~3 degrees of tilt are
     * snapped (invisible), then a scripted Z-axis-only spin brings the number
     * upright into view (or it rests immediately if already upright).
     */
    private fun detectSettle(s: DieSim, dt: Float, events: MutableList<PhysicsEvent>) {
        // Minimum tumble window: no settling while it runs, so even a weak
        // throw keeps visibly rolling for the full window (user-requested).
        if (tumbleActive) {
            s.belowThresholdSeconds = 0f
            return
        }
        val speed = sqrt(
            s.body.velocity.x * s.body.velocity.x + s.body.velocity.y * s.body.velocity.y,
        )
        val spinNow = s.body.angularVelocity.length()
        val n = winningNormal(s)
        val normalAngle = acos(n.dot(Vec3.Z).coerceIn(-1f, 1f))
        if (speed < PhysicsConfig.SETTLE_SPEED_EPS &&
            spinNow < PhysicsConfig.SETTLE_SPIN_EPS &&
            normalAngle < PhysicsConfig.SETTLE_NORMAL_EPS_RAD
        ) {
            s.belowThresholdSeconds += dt
            if (s.belowThresholdSeconds >= PhysicsConfig.SETTLE_SUSTAIN_SECONDS) {
                beginPresentation(s, events)
            }
        } else {
            s.belowThresholdSeconds = 0f
        }
    }

    /**
     * Snaps the winning face exactly up, then starts the Z-axis-only
     * presentation spin that rotates the number into view — or finishes
     * immediately if the number is already upright.
     */
    private fun beginPresentation(s: DieSim, events: MutableList<PhysicsEvent>) {
        val n = winningNormal(s)
        s.body.orientation = (Quaternion.rotationBetween(n, Vec3.Z) * s.body.orientation).normalized()
        s.body.velocity = Vec3.ZERO
        s.body.angularVelocity = Vec3.ZERO

        // In-plane angle of the winning face's number baseline. The Z spin
        // brings it to +X (screen right), which reads upright (see
        // FaceTextFrameTest). With the face normal at +Z the baseline lies
        // fully in the screen plane, so this angle is well defined.
        val face = solid.faceForValue(s.body.targetValue)
        val b = s.body.orientation.rotate(face.textBaseline)
        val twoPi = 2f * PI.toFloat()
        var phi = atan2(b.y, b.x)
        while (phi <= -PI.toFloat()) phi += twoPi
        while (phi > PI.toFloat()) phi -= twoPi
        val zAngle = -phi // rotate around +Z by -phi to bring the baseline to +X
        if (abs(zAngle) <= PhysicsConfig.Z_ANGLE_EPS_RAD) {
            finishSettle(s, events)
            return
        }
        s.zActive = true
        s.zElapsed = 0f
        s.zStart = s.body.orientation
        s.zAngle = zAngle
        // Duration from the angle at a bounded peak speed (smoothstep peak is
        // 1.5x average), clamped: a gentle in-plane spin, never a flip.
        s.zDuration = (1.5f * abs(zAngle) / PhysicsConfig.Z_PEAK_SPEED).coerceIn(
            PhysicsConfig.Z_MIN_TIME,
            PhysicsConfig.Z_MAX_TIME,
        )
    }

    /**
     * Scripted presentation spin around the Z axis ONLY (the axis pointing
     * perpendicularly out through the screen). The winning face normal stays
     * exactly at +Z throughout — no flipping around any other axis. Smoothstep
     * easing: zero angular speed at both ends, bounded peak speed.
     */
    private fun zStep(s: DieSim, dt: Float, events: MutableList<PhysicsEvent>) {
        s.zElapsed += dt
        val t = (s.zElapsed / s.zDuration).coerceIn(0f, 1f)
        val eased = t * t * (3f - 2f * t)
        s.body.orientation =
            (Quaternion.fromAxisAngle(Vec3.Z, s.zAngle * eased) * s.zStart).normalized()
        if (t >= 1f) {
            s.body.orientation =
                (Quaternion.fromAxisAngle(Vec3.Z, s.zAngle) * s.zStart).normalized()
            s.zActive = false
            finishSettle(s, events)
        }
    }

    private fun finishSettle(s: DieSim, events: MutableList<PhysicsEvent>) {
        s.body.velocity = Vec3.ZERO
        s.body.angularVelocity = Vec3.ZERO
        s.body.settled = true
        s.belowThresholdSeconds = 0f
        events.add(PhysicsEvent.Landed)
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

    /** Rotates a 2D screen-plane vector by [angleRadians] around +Z. */
    private fun rotate2d(v: Vec3, angleRadians: Float): Vec3 {
        val c = cos(angleRadians)
        val s = sin(angleRadians)
        return Vec3(v.x * c - v.y * s, v.x * s + v.y * c, 0f)
    }
}
