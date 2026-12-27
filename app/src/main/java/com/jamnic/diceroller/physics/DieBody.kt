package com.jamnic.diceroller.physics

import com.jamnic.diceroller.geometry.Quaternion
import com.jamnic.diceroller.geometry.Vec3

/**
 * Mutable state of one die.
 *
 * Position/velocity live in the 2D screen plane (dp, origin = screen center,
 * z always 0); orientation is a full 3D quaternion. The die is treated as a
 * circle of [radius] dp for boundary and die-vs-die collision.
 */
class DieBody(
    var radius: Float,
    var position: Vec3 = Vec3.ZERO,
    var velocity: Vec3 = Vec3.ZERO,
    var orientation: Quaternion = Quaternion.IDENTITY,
    var angularVelocity: Vec3 = Vec3.ZERO, // rad/s, world axes
    var settled: Boolean = true,
    var targetValue: Int = 1,
)
