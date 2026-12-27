package com.jamnic.diceroller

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
import androidx.activity.compose.setContent
import androidx.wear.compose.material3.MaterialTheme
import com.jamnic.diceroller.physics.ShakeDetector
import com.jamnic.diceroller.ui.DiceGameState
import com.jamnic.diceroller.ui.DiceScreen

/**
 * Stage 2: shake to throw + bounce off the round edge + vibration.
 *
 * The accelerometer is registered only between [onResume] and [onPause] and
 * feeds the pure [ShakeDetector]; a detected shake throws the die. Taps throw
 * with a medium fixed strength. Light vibration on bounces, stronger on
 * landing (VIBRATE is a normal permission, declared in the manifest).
 */
class MainActivity : ComponentActivity(), SensorEventListener {

    private val gameState = DiceGameState()
    private val shakeDetector = ShakeDetector()
    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sensorManager = getSystemService(SensorManager::class.java)
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        gameState.onBounced = { vibrate(durationMs = 20L, amplitude = 60) }
        gameState.onLanded = { vibrate(durationMs = 60L, amplitude = 180) }
        setContent {
            MaterialTheme {
                DiceScreen(gameState)
            }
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
        val timestampSeconds = event.timestamp / 1_000_000_000f
        val shake = shakeDetector.feed(
            event.values[0],
            event.values[1],
            event.values[2],
            timestampSeconds,
        )
        if (shake != null) {
            gameState.throwWithStrength(shake.strength, shake.direction)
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
}
