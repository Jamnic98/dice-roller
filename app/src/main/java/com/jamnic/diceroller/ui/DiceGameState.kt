package com.jamnic.diceroller.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jamnic.diceroller.dice.DiceRoller
import com.jamnic.diceroller.dice.DieLabels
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
 * Stage 3: 1 or 2 dice of the same type ([dieCount]).
 * Stage 4: all die types ([dieType]). D100 is ONE
 * roll of TWO D10 meshes (tens + ones) and ignores [dieCount]; per-die face
 * values and labels come from [DieLabels]. Type and count are chosen on the
 * separate die-select page (DieSelectScreen) and persisted via SettingsStore.
 */
class DiceGameState(private val random: Random = Random.Default) {

    private val roller = DiceRoller(random)
    val engine = PhysicsEngine(random, Polyhedra.D6)

    /** Currently selected die type (chosen on the die-select page). */
    var dieType by mutableStateOf(DieType.D6)
        private set

    /** User-facing die count (1 or 2). D100 always rolls two D10 meshes. */
    var dieCount by mutableStateOf(1)
        private set

    /** Mesh of the currently selected type (D100 reuses the D10 mesh twice). */
    val solid: Polyhedra.Solid get() = Polyhedra.solidFor(dieType)

    /** Number of dice meshes on screen (D100 = two D10s, else [dieCount]). */
    val meshCount: Int get() = if (dieType == DieType.D100) 2 else dieCount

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
     * Selects the die type (from the die-select page or a deep link). Cancels
     * any in-progress roll; D100 switches to two D10 meshes.
     */
    fun selectType(type: DieType) {
        if (type == dieType) return
        dieType = type
        engine.setSolid(solid)
        engine.setDieCount(meshCount)
        result = null
        moving = false
        frame++ // invalidate the Canvas: at-rest engine changes must redraw
    }

    /**
     * Sets the 1/2-dice count (from the die-select page or a deep link).
     * Cancels any in-progress roll. D100 ignores the count (always two D10
     * meshes).
     */
    fun changeDieCount(count: Int) {
        require(count == 1 || count == 2) { "count must be 1 or 2, was $count" }
        if (count == dieCount) return
        dieCount = count
        engine.setDieCount(meshCount)
        result = null
        moving = false
        frame++ // invalidate the Canvas: at-rest engine changes must redraw
    }

    /** Tap: throw with a medium fixed strength in a random direction. */
    fun roll() {
        throwWithStrength(PhysicsConfig.TAP_THROW_STRENGTH, randomDirection())
    }

    /**
     * Shake (or tap): pick the result FIRST, then throw all dice with the given
     * strength (0..1) and screen-plane direction. Each die's target face value
     * is mapped from its raw rolled value via [DieLabels].
     */
    fun throwWithStrength(strength: Float, direction: Vec3) {
        val res = roller.roll(dieType, dieCount)
        result = res
        val faceValues = res.values.mapIndexed { i, raw ->
            DieLabels.faceValue(dieType, i, raw)
        }
        engine.throwAll(faceValues, strength, direction)
        moving = true
    }

    /** Timestamp (s) of the last shake event; -inf so the first shake starts a session. */
    private var lastShakeSeconds = Float.NEGATIVE_INFINITY

    /**
     * Shake input. The first shake of a session — or any shake after the dice
     * settled — starts a NEW roll (result picked first, then thrown). Shakes
     * that keep arriving within [PhysicsConfig.SHAKE_SESSION_GAP_SECONDS]
     * energize the current roll instead: the dice keep tumbling with the SAME
     * picked result until the shaking stops, then they decelerate and settle
     * on it. [timestampSeconds] must be non-decreasing (sensor timestamps).
     */
    fun onShake(strength: Float, direction: Vec3, timestampSeconds: Float) {
        val newSession = !moving ||
            timestampSeconds - lastShakeSeconds > PhysicsConfig.SHAKE_SESSION_GAP_SECONDS
        lastShakeSeconds = timestampSeconds
        if (newSession) {
            throwWithStrength(strength, direction)
        } else {
            engine.energize(strength, direction)
        }
    }

    /** Label drawn on the face showing [faceValue] on die [dieIndex]. */
    fun labelFor(dieIndex: Int, faceValue: Int): String =
        DieLabels.label(dieType, dieIndex, faceValue)

    /** Updates the containment circle and die radius (dp). Idempotent. */
    fun setGeometry(boundaryRadiusDp: Float, dieRadiusDp: Float) {
        engine.setGeometry(boundaryRadiusDp, dieRadiusDp)
        frame++ // setGeometry runs after the first draw; force a redraw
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
