package com.jamnic.diceroller.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.jamnic.diceroller.dice.DieLabels
import com.jamnic.diceroller.dice.DieType
import com.jamnic.diceroller.geometry.Polyhedra
import com.jamnic.diceroller.geometry.Quaternion
import com.jamnic.diceroller.geometry.Vec3
import com.jamnic.diceroller.physics.DieBody
import com.jamnic.diceroller.render.dieColor
import com.jamnic.diceroller.render.drawDie

/** All die types in selection order. */
private val ALL_TYPES = listOf(
    DieType.D4, DieType.D6, DieType.D8, DieType.D10, DieType.D12, DieType.D20, DieType.D100,
)

/** Fixed pleasant 3/4 view used for the model shown on each select button. */
private val SHOW_ORIENTATION: Quaternion =
    (Quaternion.fromAxisAngle(Vec3.Y, -0.6f) * Quaternion.fromAxisAngle(Vec3.X, 0.45f)).normalized()

/**
 * Separate die-selection page, reached with the back button from the roll
 * page. Each button shows the actual 3D die model with its "DX" label under
 * it (D100 shows its two D10 meshes). Also hosts the 1/2-dice count selector
 * so the roll page stays completely clean. Back returns to the roll page.
 */
@Composable
fun DieSelectScreen(
    state: DiceGameState,
    onBack: () -> Unit,
    onSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }
    ScalingLazyColumn(
        modifier = modifier.fillMaxSize(),
        state = rememberScalingLazyListState(),
        contentPadding = PaddingValues(horizontal = 26.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Select die",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                ) {
                    CountChip("1 die", selected = state.dieCount == 1) { state.changeDieCount(1) }
                    CountChip("2 dice", selected = state.dieCount == 2) { state.changeDieCount(2) }
                }
            }
        }
        ALL_TYPES.chunked(2).forEach { rowTypes ->
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rowTypes.forEach { type ->
                        DieButton(
                            type = type,
                            selected = state.dieType == type,
                            modifier = Modifier.weight(1f),
                        ) {
                            state.selectType(type)
                            onSelected()
                        }
                    }
                    if (rowTypes.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (state.dieType == DieType.D100) {
            item {
                Text(
                    text = "D100 = two D10s (tens + ones); 00+0 = 100",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** One select button: the die's 3D model with its "DX" label underneath. */
@Composable
private fun DieButton(
    type: DieType,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .clickable { onClick() }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val density = LocalDensity.current
        Canvas(modifier = Modifier.size(64.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val body = DieBody(radius = 1f, orientation = SHOW_ORIENTATION, settled = true)
            if (type == DieType.D100) {
                // Two D10 meshes side by side (tens + ones), as in the roll page.
                val r = 15.dp.value * density.density
                val dx = 13.dp.value * density.density
                drawDie(
                    solid = Polyhedra.solidFor(DieType.D10),
                    body = body,
                    centerPx = Offset(cx - dx, cy),
                    pixelsPerDp = density.density,
                    radiusPx = r,
                    baseColor = dieColor(type, 0),
                    labelFor = { fv -> DieLabels.label(type, 0, fv) },
                )
                drawDie(
                    solid = Polyhedra.solidFor(DieType.D10),
                    body = body,
                    centerPx = Offset(cx + dx, cy),
                    pixelsPerDp = density.density,
                    radiusPx = r,
                    baseColor = dieColor(type, 1),
                    labelFor = { fv -> DieLabels.label(type, 1, fv) },
                )
            } else {
                drawDie(
                    solid = Polyhedra.solidFor(type),
                    body = body,
                    centerPx = Offset(cx, cy),
                    pixelsPerDp = density.density,
                    radiusPx = 24.dp.value * density.density,
                    baseColor = dieColor(type),
                    labelFor = { fv -> fv.toString() },
                )
            }
        }
        Text(
            text = type.label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun CountChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        color = if (selected) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
