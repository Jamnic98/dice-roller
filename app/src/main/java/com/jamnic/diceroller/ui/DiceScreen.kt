package com.jamnic.diceroller.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
 * One or two D6 on the round screen (stage 3). Tap anywhere rolls: the results
 * are picked first, then the dice tumble and settle showing those values.
 * The total is shown once all dice have settled. A small TEMPORARY 1x/2x
 * toggle (top, inside the safe zone) switches the die count until the stage-5
 * menu replaces it. Everything stays inside the round-screen safe zone
 * (containment radius = min(width,height)/2 - margin).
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
            state.setGeometry(boundaryDp.value, dieRadiusDp.value)
        }

        // Frame loop runs ONLY while any die is moving.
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
            for (body in state.engine.dice) {
                drawDie(
                    solid = state.solid,
                    body = body,
                    centerPx = Offset(size.width / 2f, size.height / 2f),
                    pixelsPerDp = density.density,
                    radiusPx = dieRadiusDp.value * density.density,
                    baseColor = D6_COLOR,
                )
            }
        }

        // TEMPORARY 1x/2x toggle (stage 5 replaces it with the swipe-up menu).
        // Marked TEMPORARY on purpose; consumes taps so it does not roll.
        Text(
            text = "TEMP ${state.dieCount}\u00D7",
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = minDp * 0.06f)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { state.changeDieCount(if (state.dieCount == 1) 2 else 1) }
                .padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val res = state.result
        if (res != null && !state.moving) {
            // Show the total on the opposite side of the settled dice (physics
            // +y renders as screen-down) so text and dice never overlap. If the
            // dice rest below center the text goes to the top, below the
            // TEMPORARY toggle.
            val meanY = state.engine.dice.map { it.position.y }.average()
            val text = if (res.values.size > 1) {
                "Total: ${res.total}  (${res.values.joinToString(" + ")})"
            } else {
                "Total: ${res.total}"
            }
            Text(
                text = text,
                modifier = if (meanY > 0f) {
                    Modifier.align(Alignment.TopCenter).padding(top = minDp * 0.06f + 26.dp)
                } else {
                    Modifier.align(Alignment.BottomCenter).padding(bottom = minDp * 0.16f)
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}
