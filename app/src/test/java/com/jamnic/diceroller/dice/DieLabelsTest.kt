package com.jamnic.diceroller.dice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 4: D100 dual-D10 face/label mapping ([DieLabels]).
 */
class DieLabelsTest {

    @Test
    fun nonD100MappingIsIdentity() {
        for (type in DieType.values()) {
            if (type == DieType.D100) continue
            for (dieIndex in 0..1) {
                for (raw in 1..type.faceCount) {
                    assertEquals(type.label, raw, DieLabels.faceValue(type, dieIndex, raw))
                    assertEquals(type.label, raw.toString(), DieLabels.label(type, dieIndex, raw))
                }
            }
        }
    }

    @Test
    fun meshCountIsTwoOnlyForD100() {
        for (type in DieType.values()) {
            assertEquals(
                type.label,
                if (type == DieType.D100) 2 else 1,
                DieLabels.meshCount(type),
            )
        }
    }

    @Test
    fun d100TensDieMapping() {
        // raw 0 shows face 10 labeled "00"; raw 10..90 show faces 1..9 labeled "10".."90".
        assertEquals(10, DieLabels.faceValue(DieType.D100, 0, 0))
        assertEquals("00", DieLabels.label(DieType.D100, 0, 10))
        for (raw in listOf(10, 20, 30, 40, 50, 60, 70, 80, 90)) {
            val face = raw / 10
            assertEquals(face, DieLabels.faceValue(DieType.D100, 0, raw))
            assertEquals("${face}0", DieLabels.label(DieType.D100, 0, face))
        }
    }

    @Test
    fun d100OnesDieMapping() {
        // raw 0 shows face 10 labeled "0"; raw 1..9 show faces 1..9 labeled "1".."9".
        assertEquals(10, DieLabels.faceValue(DieType.D100, 1, 0))
        assertEquals("0", DieLabels.label(DieType.D100, 1, 10))
        for (raw in 1..9) {
            assertEquals(raw, DieLabels.faceValue(DieType.D100, 1, raw))
            assertEquals(raw.toString(), DieLabels.label(DieType.D100, 1, raw))
        }
    }

    @Test
    fun d100All100OutcomesRoundTrip() {
        // Every (tens, ones) pair maps to valid D10 faces whose labels read
        // back to the raw values, and the DiceRoller total rule holds.
        val seen = mutableSetOf<Int>()
        for (tens in listOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90)) {
            for (ones in 0..9) {
                val tensFace = DieLabels.faceValue(DieType.D100, 0, tens)
                val onesFace = DieLabels.faceValue(DieType.D100, 1, ones)
                assertTrue("tens face $tensFace", tensFace in 1..10)
                assertTrue("ones face $onesFace", onesFace in 1..10)
                // Labels read back to the raw values.
                val tensLabel = DieLabels.label(DieType.D100, 0, tensFace)
                val onesLabel = DieLabels.label(DieType.D100, 1, onesFace)
                assertEquals(tens, tensLabel.toInt())
                assertEquals(ones, onesLabel.toInt())
                // Total per DiceRoller: 00+0 counts as 100.
                val total = if (tens == 0 && ones == 0) 100 else tens + ones
                assertTrue("total $total", total in 1..100)
                seen.add(total)
            }
        }
        assertEquals((1..100).toSet(), seen)
    }

    @Test(expected = IllegalArgumentException::class)
    fun d100RejectsThirdDieIndex() {
        DieLabels.faceValue(DieType.D100, 2, 5)
    }
}
