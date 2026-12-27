package com.jamnic.diceroller.physics

/**
 * ALL physics and shake tuning constants live in this one file.
 * Units: dp and seconds for screen motion, rad/s for spin, m/s^2 for shake.
 */
object PhysicsConfig {

    // --- Geometry / round-screen safe zone ---
    /** Margin kept between the die containment circle and the round screen edge. */
    const val SCREEN_MARGIN_DP = 24f
    /** Die collision radius as a fraction of the containment (boundary) radius. */
    const val DIE_RADIUS_FRACTION = 0.30f

    // --- Stage 1: in-place tumble ---
    const val TUMBLE_SPIN_MIN = 6f    // rad/s
    const val TUMBLE_SPIN_MAX = 14f   // rad/s

    // --- Damping (exponential, per second) ---
    const val LINEAR_DAMPING = 3.0f
    const val ANGULAR_DAMPING = 2.2f

    // --- Landing: face steered up during the tumble, then a Z-axis-only
    // presentation spin that brings the number into view ---
    /**
     * During the tumble the winning face's normal is continuously steered
     * toward +Z (toward the viewer) at a CONSTANT moderate rate, so it
     * converges early and never surges late. Only the tilt is corrected; the
     * in-plane angle stays free until the final presentation spin.
     */
    const val NORMAL_STEER_RATE = 10f    // 1/s (desired exponential approach rate)
    /** Steering may use at most this share of the current spin as its speed budget. */
    const val STEER_SHARE = 1.5f
    /** Floor for the steering speed budget so late convergence still finishes (rad/s). */
    const val MIN_STEER_SPEED = 1.2f
    /** Settle thresholds — all must hold together: */
    const val SETTLE_SPIN_EPS = 0.5f          // rad/s
    const val SETTLE_SPEED_EPS = 4f           // dp/s
    const val SETTLE_NORMAL_EPS_RAD = 0.052f  // ~3 deg: winning face essentially up
    const val SETTLE_SUSTAIN_SECONDS = 0.05f
    /**
     * Final presentation: a scripted rotation around the Z axis ONLY (the axis
     * pointing perpendicularly out through the screen) that spins the settled
     * face's number upright into view. Bounded peak speed, eased in and out;
     * no rotation around any other axis, ever.
     */
    const val Z_PEAK_SPEED = 4.5f        // rad/s
    const val Z_MIN_TIME = 0.15f         // s
    const val Z_MAX_TIME = 1.2f          // s
    const val Z_ANGLE_EPS_RAD = 0.035f   // ~2 deg: skip the spin if already upright

    // --- Roll-coupled tumble: a proper die roll ---
    /** Roll spin magnitude = speed / radius x this factor: the die tumbles end-over-end along its motion. */
    const val ROLL_SPIN_FACTOR = 1.2f
    /** Radius floor/ceil for the roll coupling (dp) and cap on roll spin (rad/s). */
    const val MIN_ROLL_RADIUS_DP = 10f
    const val MAX_ROLL_SPIN = 25f
    /** Chaotic free-spin component on top of the roll (rad/s), decaying faster than the roll. */
    const val FREE_SPIN_MIN = 2f
    const val FREE_SPIN_MAX = 6f
    const val FREE_SPIN_DAMPING = 3.5f  // 1/s

    // --- Stage 2: throw ---
    /** Linear impulse at strength 0 (dp/s). */
    const val THROW_IMPULSE_MIN = 120f
    /** Linear impulse at strength 1 (dp/s). */
    const val THROW_IMPULSE_MAX = 420f
    /** Spin magnitude at strength 0 (rad/s). */
    const val THROW_SPIN_MIN = 4f
    /** Spin magnitude at strength 1 (rad/s). */
    const val THROW_SPIN_MAX = 16f
    /** Fixed strength used for tap-to-throw. */
    const val TAP_THROW_STRENGTH = 0.5f
    /** Boundary restitution in [0,1); < 1 so a bounce never adds energy. */
    const val RESTITUTION = 0.55f
    /** Impacts below this speed (dp/s) do not emit a Bounced event. */
    const val BOUNCE_MIN_IMPACT = 20f

    // --- Stage 3: two dice, die-vs-die collision ---
    /** Die-vs-die restitution in [0,1); < 1 so collisions never add energy. */
    const val DIE_DIE_RESTITUTION = 0.5f
    /** Die-die impacts below this speed (dp/s) do not emit a Bounced event. */
    const val DIE_DIE_MIN_IMPACT = 20f
    /** Overlap (dp) at or below which two dice count as touching, not colliding. */
    const val COLLISION_SLOP_DP = 0.05f
    /** Position-solver iterations per step for overlap/boundary resolution. */
    const val POSITION_SOLVER_ITERATIONS = 16
    /** Random jitter (radians) added to each die's throw direction in multi-die throws. */
    const val THROW_DIRECTION_JITTER_RADIANS = 0.35f
    /**
     * Distance of dice from the screen center in the initial multi-die layout,
     * as a fraction of the free radius (boundary radius - die radius).
     */
    const val INITIAL_DIE_OFFSET_FRACTION = 0.5f

    // --- Stage 2: shake detection ---
    /** Acceleration-magnitude swing (m/s^2) inside the window that counts as a shake. */
    const val SHAKE_THRESHOLD = 10f
    /** Swing (m/s^2) mapped to shake strength 1.0. */
    const val SHAKE_MAX_SWING = 40f
    /** Sliding window length for shake detection (s). */
    const val SHAKE_WINDOW_SECONDS = 0.5f
    /** Minimum time between two shake events (s). */
    const val SHAKE_MIN_INTERVAL_SECONDS = 0.25f
    /** Minimum samples inside the window before a shake can fire. */
    const val SHAKE_MIN_SAMPLES = 3
    /**
     * Fraction of [SHAKE_THRESHOLD] the magnitude must drop back down from the
     * window peak before the event fires (fires at the shake's peak).
     */
    const val SHAKE_PEAK_CONFIRM_DROP = 0.5f
    /** Standard gravity (m/s^2), the at-rest accelerometer magnitude. */
    const val GRAVITY = 9.81f

    // --- Roll duration: minimum tumble window (a proper ~3 s dice roll) ---
    /**
     * Minimum time a thrown roll keeps visibly tumbling before it may settle
     * (s). Settle detection is suspended during the window and damping is
     * scaled by [TUMBLE_DAMPING_SCALE], so the throw's own energy carries the
     * roll for ~3 s total. No energy is ever added — damping is only reduced.
     */
    const val MIN_TUMBLE_SECONDS = 1.8f
    /** Damping multiplier inside the tumble window (0..1); smaller = longer roll. */
    const val TUMBLE_DAMPING_SCALE = 0.15f
    /**
     * Tumble-window length restarted by each continued-shake [energize] (s).
     * Shakes arriving faster than this keep the dice rolling indefinitely;
     * when the shaking stops, the window expires and the dice decelerate.
     */
    const val SHAKE_TAIL_SECONDS = 0.6f
    /**
     * Gap between shake events that starts a NEW roll (result re-picked)
     * instead of energizing the current one (s).
     */
    const val SHAKE_SESSION_GAP_SECONDS = 0.8f
    /** Impulse added per continued-shake energize at strength 0 / 1 (dp/s). */
    const val ENERGIZE_IMPULSE_MIN = 150f
    const val ENERGIZE_IMPULSE_MAX = 350f
    /** Speed cap after an energize so continuous shaking cannot run away (dp/s). */
    const val ENERGIZE_MAX_SPEED_DP = 500f
    /** Total spin cap after an energize (rad/s). */
    const val ENERGIZE_MAX_SPIN_RAD_S = 30f
    /** Free-spin cap after an energize, so long shaking sessions cannot accumulate spin (rad/s). */
    const val ENERGIZE_FREE_SPIN_CAP_RAD_S = 10f
}
