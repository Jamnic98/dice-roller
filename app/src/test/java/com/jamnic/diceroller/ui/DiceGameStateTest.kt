package com.jamnic.diceroller.ui

import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Stage 3: game-state wiring for two dice — result picked first, total is the
 * sum, both dice settle showing their own value toward the viewer.
 */
class DiceGameStateTest {

    private val dt = 1f / 60f
    private val maxSimSeconds = 10f

    private fun newState(seed: Long): DiceGameState =
        DiceGameState(Random(seed)).apply {
            setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
        }

    @Test
    fun oneDiceRoll_totalEqualsValue() {
        val state = newState(1L)
        state.roll()
        val res = state.result!!
        assertEquals(1, res.values.size)
        assertEquals(res.values[0], res.total)
        var t = 0f
        while (state.moving && t < maxSimSeconds) {
            state.step(dt)
            t += dt
        }
        assertTrue("did not settle", !state.moving)
        assertTrue(state.engine.allSettled)
    }

    @Test
    fun twoDiceRoll_totalIsSumAndBothDiceShowTheirOwnValue() {
        repeat(50) { seed ->
            val state = newState(seed.toLong())
            state.changeDieCount(2)
            assertEquals(2, state.dieCount)
            assertEquals(2, state.engine.dieCount)
            state.roll()
            val res = state.result!!
            assertEquals(2, res.values.size)
            assertEquals(res.values.sum(), res.total)
            assertTrue(res.total in 2..12)

            var t = 0f
            while (state.moving && t < maxSimSeconds) {
                state.step(dt)
                t += dt
            }
            assertTrue("seed $seed did not settle", !state.moving)
            assertTrue(state.engine.allSettled)
            for ((i, die) in state.engine.dice.withIndex()) {
                assertEquals(res.values[i], die.targetValue)
                val n = Polyhedra.D6.faceNormalForValue(res.values[i])
                val dot = die.orientation.rotate(n).normalized().dot(Vec3.Z)
                assertTrue("seed $seed die $i not facing viewer (dot=$dot)", dot > 0.99f)
            }
        }
    }

    @Test
    fun switchingDieCountCancelsRollAndClearsResult() {
        val state = newState(2L)
        state.changeDieCount(2)
        state.roll()
        assertTrue(state.moving)
        state.changeDieCount(1)
        assertTrue(!state.moving)
        assertEquals(null, state.result)
        assertTrue(state.engine.allSettled)
        assertEquals(1, state.engine.dieCount)
    }
}
