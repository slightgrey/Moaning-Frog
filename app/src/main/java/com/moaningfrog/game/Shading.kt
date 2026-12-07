package com.moaningfrog.game

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/*
 * Fake-3D shading shared by the game renderer and the menus. Everything is lit from the
 * top left, so highlights sit up and left and shadows fall down and right.
 */

/** [color] mixed toward black by [amount] (0..1), keeping its alpha. */
fun shade(color: Color, amount: Float): Color = lerp(color, Color.Black.copy(alpha = color.alpha), amount)

/** [color] mixed toward white by [amount] (0..1), keeping its alpha. */
fun light(color: Color, amount: Float): Color = lerp(color, Color.White.copy(alpha = color.alpha), amount)

/** Makes a circle at [center] with [radius] look like a ball: bright top left, dark rim. */
fun sphereBrush(base: Color, center: Offset, radius: Float): Brush = Brush.radialGradient(
    0f to light(base, 0.45f),
    0.45f to base,
    1f to shade(base, 0.45f),
    center = Offset(center.x - radius * 0.35f, center.y - radius * 0.35f),
    radius = radius * 1.35f,
)

/**
 * Gradients made once and reused every frame. Creating a gradient per shape per frame (dozens,
 * more with every kick's bubbles) churns memory and causes hitches, so shapes are drawn with
 * these in local coordinates and moved into place with translate/scale instead.
 * Draw code runs on the main thread only, so no locking.
 */
object BrushCache {
    private val cylinders = HashMap<Long, Brush>()
    private val spheres = HashMap<ULong, Brush>()

    /** [cylinderBrush] for a column from x = 0 to [width]. */
    fun cylinder(base: Color, width: Float): Brush =
        cylinders.getOrPut(base.value.toLong() * 31 + width.toRawBits()) { cylinderBrush(base, 0f, width) }

    /** [sphereBrush] for a circle of radius 1 at the origin: draw it scaled by the radius. */
    fun unitSphere(base: Color): Brush = spheres.getOrPut(base.value) { sphereBrush(base, Offset.Zero, 1f) }

    /** A soft black blob for radius 1 at the origin, fading out at the edge. Set its strength with alpha. */
    val unitShadow: Brush = Brush.radialGradient(
        0f to Color.Black,
        0.6f to Color.Black.copy(alpha = 0.5f),
        1f to Color.Transparent,
        center = Offset.Zero,
        radius = 1f,
    )

    /** A glass bubble's fill for radius 1 at the origin: clear in the middle, bright at the rim. */
    val unitBubble: Brush = Brush.radialGradient(
        0f to Color.Transparent,
        0.65f to Color.White.copy(alpha = 0.06f),
        1f to Color.White.copy(alpha = 0.3f),
        center = Offset.Zero,
        radius = 1f,
    )
}

/** Makes a vertical column between [left] and [right] look round: shine at 30%, dark edges. */
fun cylinderBrush(base: Color, left: Float, right: Float): Brush = Brush.horizontalGradient(
    0f to shade(base, 0.25f),
    0.3f to light(base, 0.3f),
    0.6f to base,
    1f to shade(base, 0.5f),
    startX = left,
    endX = right,
)
