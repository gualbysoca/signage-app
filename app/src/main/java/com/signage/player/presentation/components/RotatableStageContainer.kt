package com.signage.player.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import com.signage.player.domain.model.ScreenOrientation

/**
 * Root rotation container supporting 0, 90, 180, and 270 degrees.
 * For 90 and 270 degrees (Portrait retail screens on horizontal HDMI output), swaps measured
 * width/height constraints so videos and images fill 100% of the physical panel without clipping.
 */
@Composable
fun RotatableStageContainer(
    orientation: ScreenOrientation,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val swapAxes = orientation == ScreenOrientation.DEG_90 || orientation == ScreenOrientation.DEG_270

    Layout(
        modifier = modifier.graphicsLayer {
            rotationZ = orientation.degrees.toFloat()
        },
        content = content,
    ) { measurables, constraints ->
        val childConstraints = if (swapAxes) {
            Constraints(
                minWidth = constraints.minHeight,
                maxWidth = constraints.maxHeight,
                minHeight = constraints.minWidth,
                maxHeight = constraints.maxWidth,
            )
        } else {
            constraints
        }

        val placeables = measurables.map { it.measure(childConstraints) }
        val layoutWidth = constraints.maxWidth
        val layoutHeight = constraints.maxHeight

        layout(layoutWidth, layoutHeight) {
            placeables.forEach { placeable ->
                val x = (layoutWidth - placeable.width) / 2
                val y = (layoutHeight - placeable.height) / 2
                placeable.place(x, y)
            }
        }
    }
}

