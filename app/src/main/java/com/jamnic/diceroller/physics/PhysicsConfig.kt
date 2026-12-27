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

    // --- Settling ---
    /** Linear speed below which the die counts as "slow" (dp/s). */
    const val SETTLE_SPEED_THRESHOLD = 8f
    /** Spin below which the die counts as "slow" (rad/s). */
    const val SETTLE_SPIN_THRESHOLD = 1.2f
    /** How long the die must stay below both thresholds before settling starts (s). */
    const val SETTLE_DURATION = 0.15f
    /** Duration of the slerp that brings the rolled face to +Z (s). */
    const val SETTLE_TIME = 0.45f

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
}
