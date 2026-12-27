package com.jamnic.diceroller.render

import androidx.compose.ui.graphics.Color
import com.jamnic.diceroller.dice.DieType

/**
 * Bright solid base color per die type (distinct hues). D100 is two D10
 * meshes, so its tens die (index 0) and ones die (index 1) get two distinct
 * shades of orange/amber.
 */
fun dieColor(type: DieType, dieIndex: Int = 0): Color = when (type) {
    DieType.D4 -> Color(0xFFE53935)       // red
    DieType.D6 -> Color(0xFF1E88E5)       // blue
    DieType.D8 -> Color(0xFF43A047)       // green
    DieType.D10 -> Color(0xFFFB8C00)      // orange
    DieType.D12 -> Color(0xFF8E24AA)      // purple
    DieType.D20 -> Color(0xFF00ACC1)      // cyan
    DieType.D100 -> if (dieIndex == 0) {
        Color(0xFFF4511E)                 // deep orange (tens die)
    } else {
        Color(0xFFFFB300)                 // amber (ones die)
    }
}
