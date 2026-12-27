package com.jamnic.diceroller.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jamnic.diceroller.dice.DiceRoller
import com.jamnic.diceroller.dice.DieType
import com.jamnic.diceroller.dice.RollResult
import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Vec3
import com.jamnic.diceroller.physics.PhysicsConfig
import com.jamnic.diceroller.physics.PhysicsEngine
import com.jamnic.diceroller.physics.PhysicsEvent
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * UI-facing game state for the single-D6 screen. The roll result is always
 * picked FIRST via [DiceRoller]; the physics engine then throws/tumbles the
 * die so the rolled face settles toward the viewer.
 */
class DiceGameState(private val random: Random = Random.Default) {

    val solid: Polyhedra.Solid = Polyhedra.D6
    private val roller = DiceRoller(random)
    val engine = PhysicsEngine(random, solid)

    var result by mutableStateOf<RollResult?>(null)
        private set
    var moving by mutableStateOf(false)
        private set
    /** Incremented on every physics step to invalidate the Canvas draw. */
    var frame by mutableIntStateOf(0)
        private set

    /** Called with the impact speed (dp/s) on every boundary bounce. */
    var onBounced: ((Float) -> Unit)? = null
    /** Called once when the die settles. */
    var onLanded: (() -> Unit)? = null

    /** Tap: throw with a medium fixed strength in a random direction. */
    fun roll() {
        throwWithStrength(PhysicsConfig.TAP_THROW_STRENGTH, randomDirection())
    }

    /**
     * Shake (or tap): pick the result FIRST, then throw the die with the given
     * strength (0..1) and screen-plane direction.
     */
    fun throwWithStrength(strength: Float, direction: Vec3) {
        val res = roller.roll(DieType.D6, 1)
        result = res
        engine.throwDie(res.values.first(), strength, direction)
        moving = true
    }

    /** Advances physics by [dtSeconds]; call only from the frame loop. */
    fun step(dtSeconds: Float) {
        if (!moving) return
        val events = engine.step(dtSeconds)
        for (e in events) {
            when (e) {
                is PhysicsEvent.Bounced -> onBounced?.invoke(e.impactSpeed)
                PhysicsEvent.Landed -> onLanded?.invoke()
            }
        }
        frame++
        if (engine.die.settled) moving = false
    }

    private fun randomDirection(): Vec3 {
        val angle = random.nextFloat() * 2f * PI.toFloat()
        return Vec3(cos(angle), sin(angle), 0f)
    }
}
