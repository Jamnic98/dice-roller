package com.jamnic.diceroller

import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.wear.compose.material3.MaterialTheme
import com.jamnic.diceroller.dice.DieType
import com.jamnic.diceroller.physics.ShakeDetector
import com.jamnic.diceroller.ui.DiceGameState
import com.jamnic.diceroller.ui.DiceScreen
import com.jamnic.diceroller.ui.DieSelectScreen
import com.jamnic.diceroller.ui.SettingsStore

/**
 * Two pages: the button-free roll page and the die-select page.
 *
 * - Roll page (default): tap/shake to roll. The BACK button opens the
 *   die-select page.
 * - Select page: pick a die type (3D model buttons) and the 1/2-dice count;
 *   tapping a die returns to the roll page, back returns without changes.
 *
 * The last selection is persisted via [SettingsStore]. Deep-link extras
 * ([EXTRA_DIE_TYPE], [EXTRA_COUNT], [EXTRA_OPEN_SELECT]) are read on create
 * and on new intents — the stage-6 tile uses them.
 *
 * The accelerometer is registered only between [onResume] and [onPause], and
 * shakes only throw while the roll page is showing.
 */
class MainActivity : ComponentActivity(), SensorEventListener {

    private enum class Screen { ROLL, SELECT }

    private val gameState = DiceGameState()
    private val shakeDetector = ShakeDetector()
    private lateinit var settingsStore: SettingsStore
    private var screen by mutableStateOf(Screen.ROLL)
    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sensorManager = getSystemService(SensorManager::class.java)
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        settingsStore = SettingsStore(this)
        gameState.onBounced = { vibrate(durationMs = 20L, amplitude = 60) }
        gameState.onLanded = { vibrate(durationMs = 60L, amplitude = 180) }

        // Restore the last selection, then apply any deep-link extras.
        val (savedType, savedCount) = settingsStore.load()
        gameState.selectType(savedType)
        gameState.changeDieCount(savedCount)
        handleIntent(intent)

        setContent {
            MaterialTheme {
                when (screen) {
                    Screen.ROLL -> {
                        BackHandler { screen = Screen.SELECT }
                        DiceScreen(gameState)
                    }
                    Screen.SELECT -> {
                        BackHandler { screen = Screen.ROLL }
                        DieSelectScreen(
                            state = gameState,
                            onBack = { screen = Screen.ROLL },
                            onSelected = { screen = Screen.ROLL },
                        )
                    }
                }
                // Persist the selection whenever it changes.
                LaunchedEffect(gameState.dieType, gameState.dieCount) {
                    settingsStore.save(gameState.dieType, gameState.dieCount)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Applies tile/deep-link extras: die type, count, and "open the select page". */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        intent.getStringExtra(EXTRA_DIE_TYPE)?.let { name ->
            runCatching { DieType.valueOf(name) }.getOrNull()?.let { gameState.selectType(it) }
        }
        if (intent.hasExtra(EXTRA_COUNT)) {
            gameState.changeDieCount(intent.getIntExtra(EXTRA_COUNT, 1).coerceIn(1, 2))
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_SELECT, false)) {
            screen = Screen.SELECT
        }
    }

    override fun onResume() {
        super.onResume()
        shakeDetector.reset()
        accelerometer?.let { sensor ->
            sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        sensorManager?.unregisterListener(this)
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        if (screen != Screen.ROLL) return // no throws while the select page is showing
        val timestampSeconds = event.timestamp / 1_000_000_000f
        val shake = shakeDetector.feed(
            event.values[0],
            event.values[1],
            event.values[2],
            timestampSeconds,
        )
        if (shake != null) {
            gameState.onShake(shake.strength, shake.direction, timestampSeconds)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /** Best-effort vibration; silently ignored on devices without a vibrator. */
    private fun vibrate(durationMs: Long, amplitude: Int) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Vibrator::class.java)
            }
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            }
        } catch (e: RuntimeException) {
            // No vibrator available (e.g. emulator): ignore.
        }
    }

    companion object {
        /** Deep-link extras (used by the stage-6 tile). */
        const val EXTRA_DIE_TYPE = "dieType"
        const val EXTRA_COUNT = "count"
        const val EXTRA_OPEN_SELECT = "openSelect"
    }
}
