package com.jamnic.diceroller.physics

/** Events emitted by [PhysicsEngine.step]. */
sealed interface PhysicsEvent {

    /** What a [Bounced] impact was against. */
    enum class BounceSource { BOUNDARY, DIE_DIE }

    /**
     * A die hit something; [impactSpeed] is the impact speed along the
     * collision normal (dp/s) and [source] what was hit (round-screen boundary
     * or another die).
     */
    data class Bounced(
        val impactSpeed: Float,
        val source: BounceSource = BounceSource.BOUNDARY,
    ) : PhysicsEvent

    /** A die finished settling; its rolled value now faces the viewer (+Z). */
    data object Landed : PhysicsEvent
}
