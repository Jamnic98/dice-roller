package com.jamnic.diceroller.dice

/**
 * Result of one roll action.
 *
 * @param values individual die values. For D100 this is [tens, ones] where
 *   tens is one of {0, 10, ..., 90} (00 shown as 0) and ones is 0..9.
 * @param total sum of the values; for D100, 00+0 counts as 100.
 */
data class RollResult(val values: List<Int>, val total: Int)
