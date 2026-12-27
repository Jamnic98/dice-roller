package com.jamnic.diceroller.dice

/**
 * Maps raw roll values to the face a die must show and the label drawn on
 * that face. Pure Kotlin (no Android imports).
 *
 * For every type except D100 this is the identity: raw value == face value
 * and the label is the value itself. D100 is ONE roll of TWO D10 meshes
 * ([DiceRoller] returns values = [tens, ones] with tens in {0,10,...,90} and
 * ones in 0..9); each D10 mesh has faces valued 1..10, so:
 * - tens die (index 0): raw 0 shows face 10 labeled "00", raw 10..90 shows
 *   face raw/10 labeled "10".."90";
 * - ones die (index 1): raw 0 shows face 10 labeled "0", raw 1..9 shows face
 *   raw labeled "1".."9".
 * 00 + 0 therefore reads "00" + "0" and counts as 100.
 */
object DieLabels {

    /** Number of dice meshes one roll of [type] uses (D100 = two D10s). */
    fun meshCount(type: DieType): Int = if (type == DieType.D100) 2 else 1

    /**
     * Face value (1..face count of the die's solid) that die [dieIndex] must
     * settle showing for the raw rolled value [rawValue].
     */
    fun faceValue(type: DieType, dieIndex: Int, rawValue: Int): Int {
        if (type != DieType.D100) return rawValue
        return when (dieIndex) {
            0 -> if (rawValue == 0) 10 else rawValue / 10 // tens: 0->"00" is face 10
            1 -> if (rawValue == 0) 10 else rawValue       // ones: 0 is face 10
            else -> throw IllegalArgumentException("D100 has exactly 2 dice, got index $dieIndex")
        }
    }

    /** Text label drawn on the face showing [faceValue] on die [dieIndex]. */
    fun label(type: DieType, dieIndex: Int, faceValue: Int): String {
        if (type != DieType.D100) return faceValue.toString()
        return when (dieIndex) {
            0 -> if (faceValue == 10) "00" else "${faceValue}0"
            1 -> if (faceValue == 10) "0" else faceValue.toString()
            else -> throw IllegalArgumentException("D100 has exactly 2 dice, got index $dieIndex")
        }
    }
}
