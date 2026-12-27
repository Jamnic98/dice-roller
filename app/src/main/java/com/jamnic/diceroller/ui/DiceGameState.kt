package com.jamnic.diceroller.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jamnic.diceroller.dice.DiceRoller
import com.jamnic.diceroller.dice.DieType
import com.jamnic.diceroller.dice.RollResult
import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.physics.PhysicsEngine
import com.jamnic.diceroller.physics.PhysicsEvent
import kotlin.random.Random

/**
 * UI-facing game state for the single-D6 screen. The roll result is picked
 * FIRST via [DiceRoller]; the physics engine then animates the die so the
 * rolled face settles toward the viewer.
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

    var onLanded: (() -> Unit)? = null

    /** Tap to roll: pick the result first, then tumble in place. */
    fun roll() {
        val res = roller.roll(DieType.D6, 1)
        result = res
        engine.roll(res.values.first())
        moving = true
    }

    /** Advances physics by [dtSeconds]; call only from the frame loop. */
    fun step(dtSeconds: Float) {
        if (!moving) return
        val events = engine.step(dtSeconds)
        for (e in events) {
            when (e) {
                PhysicsEvent.Landed -> onLanded?.invoke()
            }
        }
        frame++
        if (engine.die.settled) moving = false
    }
}
