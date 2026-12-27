package com.jamnic.diceroller.ui

import com.jamnic.diceroller.dice.DieLabels
import com.jamnic.diceroller.dice.DieType
import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Vec3
import com.jamnic.diceroller.physics.PhysicsConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Stage 3-4: game-state wiring — result picked first, totals, both dice
 * settling showing their own value, type switching, D100 dual-D10 mapping.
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

    @Test
    fun selectTypeSwitchesSolidAndMeshCount() {
        val state = newState(3L)
        assertEquals(DieType.D6, state.dieType)
        assertEquals(Polyhedra.D6, state.solid)
        state.selectType(DieType.D20)
        assertEquals(DieType.D20, state.dieType)
        assertEquals(Polyhedra.D20, state.solid)
        assertEquals(1, state.meshCount)
        assertEquals(1, state.engine.dieCount)
        state.changeDieCount(2)
        state.selectType(DieType.D100)
        // D100 = two D10 meshes regardless of the count toggle.
        assertEquals(Polyhedra.D10, state.solid)
        assertEquals(2, state.meshCount)
        assertEquals(2, state.engine.dieCount)
        state.selectType(DieType.D4)
        assertEquals(Polyhedra.D4, state.solid)
        assertEquals(2, state.meshCount) // user count is still 2
        assertEquals(2, state.engine.dieCount)
    }

    @Test
    fun d100RollIsTwoD10MeshesWithTensOnesLabels() {
        repeat(30) { seed ->
            val state = newState(100L + seed)
            state.selectType(DieType.D100)
            state.roll()
            val res = state.result!!
            assertEquals(2, res.values.size)
            assertTrue("D100 total ${res.total}", res.total in 1..100)
            val tens = res.values[0]
            val ones = res.values[1]
            assertTrue(tens in listOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90))
            assertTrue(ones in 0..9)

            var t = 0f
            while (state.moving && t < maxSimSeconds) {
                state.step(dt)
                t += dt
            }
            assertTrue("seed $seed did not settle", !state.moving)
            assertEquals(2, state.engine.dice.size)
            for ((i, die) in state.engine.dice.withIndex()) {
                val raw = res.values[i]
                val expectedFace = DieLabels.faceValue(DieType.D100, i, raw)
                assertEquals(expectedFace, die.targetValue)
                // Renderer rule: the visible number is the mapped face value.
                val solid = Polyhedra.D10
                val q = die.orientation
                val visible = solid.faces.map { f ->
                    val nWorld = q.rotate(f.normal).normalized()
                    val depth = f.vertices.map { q.rotate(it).z }.average()
                    Triple(f.value, nWorld.z, depth)
                }.filter { it.second > 0.05f }.maxByOrNull { it.third }?.first
                assertEquals("seed $seed die $i visible face", expectedFace, visible)
                // Label on that face reads back to the raw value.
                assertEquals(raw, state.labelFor(i, expectedFace).toInt())
            }
        }
    }

    @Test
    fun d100IgnoresCountToggle() {
        val state = newState(7L)
        state.selectType(DieType.D100)
        state.changeDieCount(2)
        assertEquals(2, state.meshCount)
        state.changeDieCount(1)
        assertEquals(2, state.meshCount) // still two D10 meshes
        assertEquals(2, state.engine.dieCount)
        state.roll()
        assertEquals(2, state.result!!.values.size)
    }

    @Test
    fun everyTypeRollsAndSettlesShowingMappedFaces() {
        for (type in DieType.values()) {
            val state = newState(type.faceCount.toLong())
            state.selectType(type)
            state.roll()
            val res = state.result!!
            assertEquals(state.meshCount, res.values.size)
            var t = 0f
            while (state.moving && t < maxSimSeconds) {
                state.step(dt)
                t += dt
            }
            assertTrue("${type.label} did not settle", !state.moving)
            val solid = Polyhedra.solidFor(type)
            for ((i, die) in state.engine.dice.withIndex()) {
                val expectedFace = DieLabels.faceValue(type, i, res.values[i])
                assertEquals(expectedFace, die.targetValue)
                val n = die.orientation.rotate(solid.faceNormalForValue(expectedFace)).normalized()
                assertTrue("${type.label} die $i not facing viewer", n.dot(Vec3.Z) > 0.99f)
            }
        }
    }

    /**
     * Regression: the roll-page Canvas only redraws when [DiceGameState.frame]
     * changes, so every at-rest engine mutation (geometry arriving after the
     * first draw, type/count switches) must bump it — otherwise the screen
     * keeps showing stale pixels (e.g. dice drawn at their pre-geometry
     * positions after a cold launch).
     */
    @Test
    fun atRestMutationsInvalidateTheCanvas() {
        val state = DiceGameState(Random(5L))
        val f0 = state.frame
        state.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
        assertTrue("setGeometry must bump frame", state.frame > f0)
        val f1 = state.frame
        state.selectType(DieType.D20)
        assertTrue("selectType must bump frame", state.frame > f1)
        val f2 = state.frame
        state.changeDieCount(2)
        assertTrue("changeDieCount must bump frame", state.frame > f2)
    }

    /**
     * Shake sessions: shakes within [PhysicsConfig.SHAKE_SESSION_GAP_SECONDS]
     * energize the current roll (no re-pick); a shake after the gap — or after
     * the dice settled — starts a new roll (re-pick). Rolls are counted via a
     * [CountingRandom] because `result` uses structural equality: a re-pick
     * that rolls the same value keeps the old state reference.
     */
    private class CountingRandom(seed: Long) : Random() {
        /** Counts only DiceRoller rolls (nextInt); engine randomness uses nextFloat. */
        var rollCalls = 0
        private val delegate = Random(seed)
        override fun nextBits(bitCount: Int): Int = delegate.nextBits(bitCount)
        override fun nextInt(from: Int, until: Int): Int {
            rollCalls++
            return delegate.nextInt(from, until)
        }
    }

    @Test
    fun continuedShakesEnergizeSameRollWithoutRepicking() {
        val random = CountingRandom(11L)
        val state = DiceGameState(random)
        state.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
        state.onShake(0.6f, Vec3.X, timestampSeconds = 1.0f)
        val rollsAfterFirst = random.rollCalls
        assertTrue(state.moving)
        assertTrue(state.result != null)
        assertTrue(rollsAfterFirst > 0)
        // Same session (within the gap): energize — NO re-pick.
        state.onShake(0.6f, Vec3.X, timestampSeconds = 1.3f)
        assertEquals("energize must not re-pick the result",
            rollsAfterFirst, random.rollCalls)
        assertTrue(state.moving)
        // A shake after the session gap starts a NEW roll (re-picked).
        state.onShake(
            0.6f, Vec3.X,
            timestampSeconds = 1.3f + PhysicsConfig.SHAKE_SESSION_GAP_SECONDS + 0.1f,
        )
        assertTrue("new session must re-pick the result",
            random.rollCalls > rollsAfterFirst)
        assertTrue(state.moving)
    }

    @Test
    fun shakeAfterSettleStartsNewRoll() {
        val random = CountingRandom(12L)
        val state = DiceGameState(random)
        state.setGeometry(boundaryRadiusDp = 100f, dieRadiusDp = 20f)
        state.onShake(0.5f, Vec3.X, timestampSeconds = 2.0f)
        val rollsAfterFirst = random.rollCalls
        var t = 0f
        while (state.moving && t < 10f) {
            state.step(dt)
            t += dt
        }
        assertTrue("did not settle", !state.moving)
        state.onShake(0.5f, Vec3.X, timestampSeconds = 2.0f + t + 1.0f)
        assertTrue("shake after settle must start a new roll", state.moving)
        assertTrue("shake after settle must re-pick", random.rollCalls > rollsAfterFirst)
    }
}
