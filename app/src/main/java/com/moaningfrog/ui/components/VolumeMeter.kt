package com.moaningfrog.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.moaningfrog.ui.Coral
import com.moaningfrog.ui.Lily
import com.moaningfrog.ui.Sun

/**
 * Live voice meter with the trigger threshold marked, so players can see why the tadpole
 * did or didn't kick. Vertical by default (game HUD); horizontal for settings/calibration.
 */
@Composable
fun VolumeMeter(level: Float, threshold: Float, modifier: Modifier = Modifier, vertical: Boolean = true) =
    VolumeMeter({ level }, threshold, modifier, vertical)

/** Reads [level] while drawing, so a fast-changing level only redraws, never recomposes. */
@Composable
fun VolumeMeter(level: () -> Float, threshold: Float, modifier: Modifier = Modifier, vertical: Boolean = true) {
    // Own layer: it redraws every frame with the mic level, and that shouldn't redraw the screen around it.
    Canvas(modifier.graphicsLayer()) {
        val l = level().coerceIn(0f, 1f)
        val radius = CornerRadius(if (vertical) size.width / 2f else size.height / 2f)
        drawRoundRect(Color.Black.copy(alpha = 0.35f), cornerRadius = radius)
        val fill = if (l >= threshold) Lily else Sun.copy(alpha = 0.85f)
        if (vertical) {
            val h = size.height * l
            drawRoundRect(fill, topLeft = Offset(0f, size.height - h), size = Size(size.width, h), cornerRadius = radius)
            val y = size.height * (1f - threshold)
            drawLine(Coral, Offset(-4f, y), Offset(size.width + 4f, y), strokeWidth = 5f)
        } else {
            val w = size.width * l
            drawRoundRect(fill, size = Size(w, size.height), cornerRadius = radius)
            val x = size.width * threshold
            drawLine(Coral, Offset(x, -4f), Offset(x, size.height + 4f), strokeWidth = 5f)
        }
    }
}
