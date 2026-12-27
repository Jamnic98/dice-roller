package com.jamnic.diceroller

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.wear.compose.material3.MaterialTheme
import com.jamnic.diceroller.ui.DiceGameState
import com.jamnic.diceroller.ui.DiceScreen

/**
 * Stage 1: one D6, tap to roll. Sensor wiring and vibration arrive in stage 2.
 */
class MainActivity : ComponentActivity() {

    private val gameState = DiceGameState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                DiceScreen(gameState)
            }
        }
    }
}
