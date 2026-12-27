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
    const val DIE_RADIUS_FRACTION = 0.22f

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
}
