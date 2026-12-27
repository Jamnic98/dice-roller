package com.jamnic.diceroller.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.jamnic.diceroller.physics.PhysicsConfig
import com.jamnic.diceroller.render.drawDie

/** Bright solid base color per die type (D6 = blue). */
private val D6_COLOR = Color(0xFF1E88E5)

/**
 * One D6 centered on the round screen. Tap anywhere rolls: the result is
 * picked first, then the die tumbles and settles showing that value.
 * The total is shown once the die has settled. Everything stays inside the
 * round-screen safe zone (containment radius = min(width,height)/2 - margin).
 */
@Composable
fun DiceScreen(state: DiceGameState, modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(state) {
                detectTapGestures { state.roll() }
            },
        contentAlignment = Alignment.Center,
    ) {
        val minDp: Dp = if (maxWidth < maxHeight) maxWidth else maxHeight
        val boundaryDp = minDp / 2f - PhysicsConfig.SCREEN_MARGIN_DP.dp
        val dieRadiusDp = boundaryDp * PhysicsConfig.DIE_RADIUS_FRACTION

        LaunchedEffect(boundaryDp, dieRadiusDp) {
            state.engine.setGeometry(boundaryDp.value, dieRadiusDp.value)
        }

        // Frame loop runs ONLY while the die is moving.
        LaunchedEffect(state.moving) {
            if (!state.moving) return@LaunchedEffect
            var lastNanos = 0L
            while (state.moving) {
                withFrameNanos { now ->
                    val dt = if (lastNanos == 0L) 0f
                    else ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    lastNanos = now
                    state.step(dt)
                }
            }
        }

        val density = LocalDensity.current
        Canvas(modifier = Modifier.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val frame = state.frame // read state so the draw invalidates each step
            drawDie(
                solid = state.solid,
                body = state.engine.die,
                centerPx = Offset(size.width / 2f, size.height / 2f),
                pixelsPerDp = density.density,
                radiusPx = dieRadiusDp.value * density.density,
                baseColor = D6_COLOR,
            )
        }

        val res = state.result
        if (res != null && !state.moving) {
            // Show the total on the opposite side of the settled die (physics
            // +y renders as screen-down) so text and die never overlap.
            val dieBelowCenter = state.engine.die.position.y > 0f
            val pad = minDp * 0.16f
            Text(
                text = "Total: ${res.total}",
                modifier = if (dieBelowCenter) {
                    Modifier.align(Alignment.TopCenter).padding(top = pad)
                } else {
                    Modifier.align(Alignment.BottomCenter).padding(bottom = pad)
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}
