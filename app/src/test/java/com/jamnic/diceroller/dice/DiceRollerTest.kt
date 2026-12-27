package com.jamnic.diceroller.dice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DiceRollerTest {

    private val roller = DiceRoller(Random(1234))

    @Test
    fun d6_tenThousandRolls_allInRange_andEveryFaceReachable() {
        val seen = mutableSetOf<Int>()
        repeat(10_000) {
            val res = roller.roll(DieType.D6, 1)
            assertEquals(1, res.values.size)
            val v = res.values[0]
            assertTrue("value $v out of range", v in 1..6)
            assertEquals(v, res.total)
            seen.add(v)
        }
        assertEquals(setOf(1, 2, 3, 4, 5, 6), seen)
    }

    @Test
    fun d6_countTwo_totalsAreSumOfValues() {
        repeat(10_000) {
            val res = roller.roll(DieType.D6, 2)
            assertEquals(2, res.values.size)
            assertTrue(res.values.all { it in 1..6 })
            assertEquals(res.values.sum(), res.total)
            assertTrue(res.total in 2..12)
        }
    }

    @Test
    fun allTypes_resultsInRange_andEveryFaceReachable() {
        for (type in DieType.values()) {
            if (type == DieType.D100) continue
            val seen = mutableSetOf<Int>()
            repeat(10_000) {
                val res = roller.roll(type, 1)
                val v = res.values[0]
                assertTrue("${type.label} value $v out of range", v in 1..type.faceCount)
                assertEquals(v, res.total)
                seen.add(v)
            }
            assertEquals("${type.label} faces not all reachable", (1..type.faceCount).toSet(), seen)
        }
    }

    @Test
    fun d100_tensPlusOnes_andZeroZeroCountsAs100() {
        val seenTotals = mutableSetOf<Int>()
        repeat(10_000) {
            val res = roller.roll(DieType.D100, 1)
            assertEquals(2, res.values.size)
            val tens = res.values[0]
            val ones = res.values[1]
            assertTrue("tens $tens", tens in listOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90))
            assertTrue("ones $ones", ones in 0..9)
            val expected = if (tens == 0 && ones == 0) 100 else tens + ones
            assertEquals(expected, res.total)
            assertTrue("total ${res.total} out of range", res.total in 1..100)
            seenTotals.add(res.total)
        }
        assertEquals("not all D100 totals reachable", (1..100).toSet(), seenTotals)
    }

    @Test
    fun d100_countsAsOneRollEvenWhenCountIsTwo() {
        repeat(1_000) {
            val res = roller.roll(DieType.D100, 2)
            assertEquals("D100 is one roll of two D10s", 2, res.values.size)
            assertTrue(res.total in 1..100)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidCountRejected() {
        roller.roll(DieType.D6, 3)
    }

    @Test
    fun allTypes_countTwo_totalsAreSumOfValues() {
        for (type in DieType.values()) {
            if (type == DieType.D100) continue
            repeat(2_000) {
                val res = roller.roll(type, 2)
                assertEquals("${type.label} count=2 values", 2, res.values.size)
                assertTrue(res.values.all { it in 1..type.faceCount })
                assertEquals("${type.label} total", res.values.sum(), res.total)
                assertTrue("${type.label} total range", res.total in 2..2 * type.faceCount)
            }
        }
    }

    @Test
    fun d100_zeroZeroCaseOccurs() {
        var zeroZero = 0
        repeat(10_000) {
            val res = roller.roll(DieType.D100, 1)
            if (res.values[0] == 0 && res.values[1] == 0) {
                zeroZero++
                assertEquals(100, res.total)
            }
        }
        assertTrue("00+0 never occurred in 10k rolls", zeroZero > 0)
    }
}
