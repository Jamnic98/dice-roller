package com.jamnic.diceroller.dice

import kotlin.random.Random

/**
 * Pure game logic. The result is always picked FIRST (randomly); animation
 * code then orients the dice so the rolled faces end up facing the viewer.
 */
class DiceRoller(private val random: Random) {

    /**
     * @param count 1 or 2 dice. D100 always counts as ONE roll (two D10s:
     *   a tens die and a ones die) and ignores [count].
     */
    fun roll(type: DieType, count: Int): RollResult {
        require(count == 1 || count == 2) { "count must be 1 or 2, was $count" }
        return when (type) {
            DieType.D100 -> rollD100()
            else -> {
                val values = List(count) { random.nextInt(1, type.faceCount + 1) }
                RollResult(values = values, total = values.sum())
            }
        }
    }

    /** D100 = tens die {00,10,...,90} + ones die {0..9}; 00+0 counts as 100. */
    private fun rollD100(): RollResult {
        val tens = random.nextInt(0, 10) * 10
        val ones = random.nextInt(0, 10)
        val total = if (tens == 0 && ones == 0) 100 else tens + ones
        return RollResult(values = listOf(tens, ones), total = total)
    }
}
