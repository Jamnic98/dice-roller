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
 * UI-facing game state for the dice screen. The roll result is always picked
 * FIRST via [DiceRoller]; the physics engine then throws/tumbles the dice so
 * the rolled faces settle toward the viewer.
 *
 * Stage 3: supports 1 or 2 dice of the same type ([dieCount], changed through
 * the TEMPORARY 1x/2x toggle until the stage-5 menu exists). Both dice throw
 * together; the total is the sum of their values.
 */
class DiceGameState(private val random: Random = Random.Default) {

    val solid: Polyhedra.Solid = Polyhedra.D6
    private val roller = DiceRoller(random)
    val engine = PhysicsEngine(random, solid)

    /** Number of dice rolled together (1 or 2). TEMPORARY until stage 5. */
    var dieCount by mutableStateOf(1)
        private set

    var result by mutableStateOf<RollResult?>(null)
        private set
    var moving by mutableStateOf(false)
        private set
    /** Incremented on every physics step to invalidate the Canvas draw. */
    var frame by mutableIntStateOf(0)
        private set

    /** Called with the impact speed (dp/s) on every bounce (boundary or die-die). */
    var onBounced: ((Float) -> Unit)? = null
    /** Called once per die when it settles. */
    var onLanded: (() -> Unit)? = null

    /**
     * TEMPORARY 1x/2x toggle (replaced by the stage-5 menu). Cancels any
     * in-progress roll and re-lays-out the dice without overlap.
     */
    fun changeDieCount(count: Int) {
        require(count == 1 || count == 2) { "count must be 1 or 2, was $count" }
        if (count == dieCount) return
        dieCount = count
        engine.setDieCount(count)
        result = null
        moving = false
    }

    /** Tap: throw with a medium fixed strength in a random direction. */
    fun roll() {
        throwWithStrength(PhysicsConfig.TAP_THROW_STRENGTH, randomDirection())
    }

    /**
     * Shake (or tap): pick the result FIRST, then throw all dice with the given
     * strength (0..1) and screen-plane direction.
     */
    fun throwWithStrength(strength: Float, direction: Vec3) {
        val res = roller.roll(DieType.D6, dieCount)
        result = res
        engine.throwAll(res.values, strength, direction)
        moving = true
    }

    /** Updates the containment circle and die radius (dp). Idempotent. */
    fun setGeometry(boundaryRadiusDp: Float, dieRadiusDp: Float) {
        engine.setGeometry(boundaryRadiusDp, dieRadiusDp)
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
        if (engine.allSettled) moving = false
    }

    private fun randomDirection(): Vec3 {
        val angle = random.nextFloat() * 2f * PI.toFloat()
        return Vec3(cos(angle), sin(angle), 0f)
    }
}
