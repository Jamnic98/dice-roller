package com.jamnic.diceroller.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.jamnic.diceroller.physics.PhysicsConfig
import com.jamnic.diceroller.render.dieColor
import com.jamnic.diceroller.render.drawDie
import kotlin.math.sqrt

/**
 * One or two dice of the selected type on the round screen (stages 3-4).
 * Tap anywhere rolls: the results are picked first, then the dice tumble and
 * settle showing those values, numbers upright. The total is shown once all
 * dice have settled. D100 is one roll of two D10 meshes (tens + ones labels).
 * The page is intentionally button-free so dice are never covered: the back
 * button opens the separate die-select page (DieSelectScreen), which also
 * hosts the 1/2-dice count selector. Everything stays inside the round-screen
 * safe zone (containment radius = min(width,height)/2 - margin).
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
        // Containment circle keeps clear of the round edge only — the page has
        // no buttons, so dice use the full safe zone.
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
            state.engine.dice.forEachIndexed { i, body ->
                drawDie(
                    solid = state.solid,
                    body = body,
                    centerPx = Offset(size.width / 2f, size.height / 2f),
                    pixelsPerDp = density.density,
                    radiusPx = dieRadiusDp.value * density.density,
                    baseColor = dieColor(state.dieType, i),
                    labelFor = { faceValue -> state.labelFor(i, faceValue) },
                )
            }
        }

        val res = state.result
        if (res != null && !state.moving) {
            // Show the total in whichever of the two free slots (top / bottom
            // inside the round safe zone) has more clearance from the settled
            // dice, on a translucent chip so it stays readable even if a die
            // rests nearby. The roll page has no buttons: back opens the
            // die-select page.
            val text = if (res.values.size > 1) {
                "Total: ${res.total}  (${res.values.joinToString(" + ")})"
            } else {
                "Total: ${res.total}"
            }
            val halfScreen = minDp.value / 2f
            val topSlotY = -(halfScreen - 30f - 11f)    // text center, dp from center
            val bottomSlotY = halfScreen - 66f - 11f
            val dice = state.engine.dice
            fun clearance(slotY: Float): Float {
                val halfWidth = 70f
                val halfHeight = 11f
                return dice.minOfOrNull { die ->
                    val dx = maxOf(kotlin.math.abs(die.position.x) - halfWidth, 0f)
                    val dy = maxOf(kotlin.math.abs(die.position.y - slotY) - halfHeight, 0f)
                    sqrt(dx * dx + dy * dy) - die.radius
                } ?: Float.MAX_VALUE
            }
            val atTop = clearance(topSlotY) >= clearance(bottomSlotY)
            Text(
                text = text,
                modifier = (
                    if (atTop) {
                        Modifier.align(Alignment.TopCenter).padding(top = 30.dp)
                    } else {
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 66.dp)
                    }
                    )
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
