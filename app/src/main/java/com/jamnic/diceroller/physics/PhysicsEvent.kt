package com.jamnic.diceroller.physics

/** Events emitted by [PhysicsEngine.step]. */
sealed interface PhysicsEvent {
    /** The die finished settling; the rolled value now faces the viewer (+Z). */
    data object Landed : PhysicsEvent
}
