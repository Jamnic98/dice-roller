package com.jamnic.diceroller.physics

/** Events emitted by [PhysicsEngine.step]. */
sealed interface PhysicsEvent {
    /** The die hit the round-screen boundary; [impactSpeed] is the radial impact speed (dp/s). */
    data class Bounced(val impactSpeed: Float) : PhysicsEvent

    /** The die finished settling; the rolled value now faces the viewer (+Z). */
    data object Landed : PhysicsEvent
}
