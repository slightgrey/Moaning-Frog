package com.moaningfrog.game

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/** Pond colors. The palette darkens from a sunny teal toward dusk as the speed climbs. */
private class Palette(
    val surface: Color,
    val deep: Color,
    val farWeed: Color,
    val nearWeed: Color,
    val sand: Color,
)

private val Sunny = Palette(
    surface = Color(0xFF8FE3D3),
    deep = Color(0xFF1B6E7A),
    farWeed = Color(0xFF2E8C7A),
    nearWeed = Color(0xFF237060),
    sand = Color(0xFFD9C58E),
)
private val Dusk = Palette(
    surface = Color(0xFF6C7FD8),
    deep = Color(0xFF1A1845),
    farWeed = Color(0xFF3B3F8A),
    nearWeed = Color(0xFF2A2C66),
    sand = Color(0xFF8D7A9E),
)

private val Mouth = Color(0xFFE85D75)
private val ReedGreen = Color(0xFF3F8F45)
private val ReedDark = Color(0xFF2C6B33)
private val RootBrown = Color(0xFF6E4B2C)
private val RootDark = Color(0xFF4E3420)
private val RockGrey = Color(0xFF7D858C)
private val RockDark = Color(0xFF5B6268)
private val KelpGreen = Color(0xFF4FA35A)
private val KelpDark = Color(0xFF357A40)

object GameRenderer {

    /** Draws a whole frame. [volume] is the normalized mic level (0..1), used for the mouth. */
    fun DrawScope.drawPond(state: GameState, config: GameConfig, volume: Float, skin: Skin = Skin.Default) {
        val s = size.height / config.worldHeight
        withTransform({ scale(s, s, pivot = Offset.Zero) }) {
            val w = state.worldWidth
            val h = config.worldHeight
            val bedTop = h - config.bedHeight
            // 0 at level 1 speed, 1 at max speed: drives the dusk tint.
            val dusk = ((state.speed / config.baseSpeed - 1f) / (DifficultyCurve.MAX_SPEED_MULTIPLIER - 1f)).coerceIn(0f, 1f)
            val pal = blend(Sunny, Dusk, dusk)

            drawRect(Brush.verticalGradient(listOf(pal.surface, pal.deep), startY = 0f, endY = h), size = Size(w, h))
            drawLightRays(state, w, h)
            drawWeeds(state.distance * 0.25f, w, bedTop, pal.farWeed.copy(alpha = 0.45f), spacing = 95f, minH = 120f, maxH = 230f, width = 9f, clock = state.clock)
            drawWeeds(state.distance * 0.55f + 40f, w, bedTop, pal.nearWeed.copy(alpha = 0.7f), spacing = 170f, minH = 160f, maxH = 300f, width = 14f, clock = state.clock * 1.2f)

            for (o in state.obstacles) drawObstacle(o, config, bedTop)

            drawBed(state.distance, w, h, bedTop, pal.sand)
            for (b in state.bubbles) drawBubble(b)
            drawTadpole(
                tadpole = state.tadpole,
                radius = config.tadpoleRadius,
                volume = if (state.phase == Phase.Dead) 0f else volume,
                dead = state.phase == Phase.Dead,
                skin = skin,
                clock = state.clock,
            )
        }
    }

    /** A tadpole alone, for menus. Draws in pixels at [center] with head radius [radius]. */
    fun DrawScope.drawMenuTadpole(center: Offset, radius: Float, clock: Float, volume: Float = 0f, skin: Skin = Skin.Default) {
        val t = Tadpole(x = center.x, y = center.y, tilt = sin(clock * 2f) * 8f, tailPhase = clock * 7f, tailEnergy = 0.4f)
        drawTadpole(t, radius, volume, dead = false, skin = skin, clock = clock)
    }

    /** A rainbow hue that drifts with time; [offset] in degrees shifts it along the body. */
    private fun rainbow(clock: Float, offset: Float = 0f): Color {
        val hue = ((clock * 80f + offset) % 360f + 360f) % 360f
        return Color.hsv(hue, 0.7f, 0.95f)
    }

    private fun blend(a: Palette, b: Palette, t: Float) = Palette(
        surface = lerp(a.surface, b.surface, t),
        deep = lerp(a.deep, b.deep, t),
        farWeed = lerp(a.farWeed, b.farWeed, t),
        nearWeed = lerp(a.nearWeed, b.nearWeed, t),
        sand = lerp(a.sand, b.sand, t),
    )

    /** Stable pseudo-random 0..1 for an index, so scenery doesn't flicker. */
    private fun hash(i: Int): Float {
        val x = sin(i * 12.9898f + 78.233f) * 43758.547f
        return x - floor(x)
    }

    private fun DrawScope.drawLightRays(state: GameState, w: Float, h: Float) {
        val count = 4
        for (i in 0 until count) {
            val base = (i + 0.5f) / count * w * 1.3f - (state.distance * 0.05f) % (w * 1.3f / count)
            val sway = sin(state.clock * 0.35f + i * 1.7f) * 30f
            val top = base + sway
            val path = Path().apply {
                moveTo(top - 22f, 0f)
                lineTo(top + 22f, 0f)
                lineTo(top + 140f + sway, h * 0.85f)
                lineTo(top + 40f + sway, h * 0.85f)
                close()
            }
            drawPath(
                path,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent), startY = 0f, endY = h * 0.85f),
            )
        }
    }

    private fun DrawScope.drawWeeds(
        offset: Float, w: Float, bedTop: Float, color: Color,
        spacing: Float, minH: Float, maxH: Float, width: Float, clock: Float,
    ) {
        val first = floor(offset / spacing).toInt() - 1
        val last = first + (w / spacing).toInt() + 3
        for (i in first..last) {
            val x = i * spacing - offset + hash(i) * spacing * 0.6f
            val height = minH + (maxH - minH) * hash(i * 7 + 3)
            val sway = sin(clock * 1.3f + i) * 14f
            val path = Path().apply {
                moveTo(x, bedTop + 10f)
                quadraticTo(x - 18f + sway * 0.5f, bedTop - height * 0.35f, x + sway * 0.6f, bedTop - height * 0.6f)
                quadraticTo(x + 18f + sway, bedTop - height * 0.8f, x + sway * 1.4f, bedTop - height)
            }
            drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round))
        }
    }

    private fun DrawScope.drawBed(distance: Float, w: Float, h: Float, bedTop: Float, sand: Color) {
        drawRect(
            Brush.verticalGradient(listOf(sand, lerp(sand, Color.Black, 0.25f)), startY = bedTop, endY = h),
            topLeft = Offset(0f, bedTop),
            size = Size(w, h - bedTop),
        )
        drawRect(lerp(sand, Color.White, 0.25f), topLeft = Offset(0f, bedTop), size = Size(w, 5f))
        val spacing = 55f
        val first = floor(distance / spacing).toInt() - 1
        val last = first + (w / spacing).toInt() + 3
        for (i in first..last) {
            val x = i * spacing - distance + hash(i * 3) * 30f
            val y = bedTop + 18f + hash(i * 5 + 1) * (h - bedTop - 30f)
            val r = 4f + hash(i * 11) * 7f
            drawOval(lerp(sand, Color.Black, 0.3f).copy(alpha = 0.6f), topLeft = Offset(x - r, y - r * 0.6f), size = Size(r * 2, r * 1.2f))
        }
    }

    private fun DrawScope.drawObstacle(o: Obstacle, config: GameConfig, bedTop: Float) {
        val w = config.obstacleWidth
        val x = o.x
        // --- Top column, hanging from the surface down to the gap.
        when (o.topStyle) {
            TopStyle.Reed -> {
                val stalk = w / 3f
                for (k in 0 until 3) {
                    val sx = x + k * stalk
                    val len = o.gapTop - 18f + (if (k == 1) 18f else 0f)
                    drawRoundRect(
                        if (k == 1) ReedGreen else ReedDark,
                        topLeft = Offset(sx + 2f, -20f),
                        size = Size(stalk - 4f, len + 20f),
                        cornerRadius = CornerRadius(stalk / 2f),
                    )
                }
                // Fuzzy cattail heads at the gap edge.
                drawRoundRect(RootBrown, topLeft = Offset(x + stalk + 4f, o.gapTop - 58f), size = Size(stalk - 8f, 56f), cornerRadius = CornerRadius(stalk / 2f))
            }
            TopStyle.Root -> {
                drawRect(RootBrown, topLeft = Offset(x + 6f, -10f), size = Size(w - 12f, o.gapTop - 30f))
                val tip = Path().apply {
                    moveTo(x + 6f, o.gapTop - 41f)
                    lineTo(x + w - 6f, o.gapTop - 41f)
                    quadraticTo(x + w * 0.7f, o.gapTop - 10f, x + w * 0.5f, o.gapTop)
                    quadraticTo(x + w * 0.3f, o.gapTop - 10f, x + 6f, o.gapTop - 41f)
                    close()
                }
                drawPath(tip, RootBrown)
                // Knobbly bark.
                var yy = 30f
                var k = o.id * 5
                while (yy < o.gapTop - 60f) {
                    val side = if (k % 2 == 0) x + 6f else x + w - 6f
                    drawCircle(RootDark, radius = 9f + hash(k) * 6f, center = Offset(side, yy))
                    yy += 55f + hash(k + 1) * 40f
                    k++
                }
                drawLine(RootDark, Offset(x + w * 0.5f, 0f), Offset(x + w * 0.45f, o.gapTop - 40f), strokeWidth = 4f)
            }
        }
        // --- Bottom column, rising from the bed up to the gap.
        val bottomH = bedTop - o.gapBottom + 12f
        when (o.bottomStyle) {
            BottomStyle.Rock -> {
                drawRoundRect(RockGrey, topLeft = Offset(x, o.gapBottom), size = Size(w, bottomH), cornerRadius = CornerRadius(34f))
                var yy = o.gapBottom + 40f
                var k = o.id * 7
                while (yy < bedTop - 20f) {
                    val cx = x + 18f + hash(k) * (w - 36f)
                    drawOval(RockDark.copy(alpha = 0.6f), topLeft = Offset(cx - 12f, yy), size = Size(24f + hash(k + 2) * 14f, 14f))
                    yy += 50f + hash(k + 1) * 40f
                    k++
                }
                drawRoundRect(Color.White.copy(alpha = 0.15f), topLeft = Offset(x + 10f, o.gapBottom + 8f), size = Size(w * 0.35f, 14f), cornerRadius = CornerRadius(7f))
            }
            BottomStyle.Weed -> {
                drawRoundRect(KelpDark, topLeft = Offset(x + 4f, o.gapBottom), size = Size(w - 8f, bottomH), cornerRadius = CornerRadius(26f))
                drawRoundRect(KelpGreen, topLeft = Offset(x + w * 0.3f, o.gapBottom + 6f), size = Size(w * 0.4f, bottomH - 6f), cornerRadius = CornerRadius(18f))
                var yy = o.gapBottom + 30f
                var left = true
                while (yy < bedTop - 20f) {
                    val leaf = Path().apply {
                        val sx = if (left) x + 8f else x + w - 8f
                        val dir = if (left) -1f else 1f
                        moveTo(sx, yy)
                        quadraticTo(sx + dir * 26f, yy - 10f, sx + dir * 30f, yy + 18f)
                        quadraticTo(sx + dir * 10f, yy + 14f, sx, yy + 22f)
                        close()
                    }
                    drawPath(leaf, KelpGreen)
                    yy += 46f
                    left = !left
                }
            }
        }
    }

    private fun DrawScope.drawBubble(b: Bubble) {
        val cx = b.x + sin(b.wobble) * 3f
        drawCircle(Color.White.copy(alpha = 0.55f), radius = b.radius, center = Offset(cx, b.y), style = Stroke(width = 1.6f))
        drawCircle(Color.White.copy(alpha = 0.7f), radius = b.radius * 0.28f, center = Offset(cx - b.radius * 0.35f, b.y - b.radius * 0.35f))
    }

    private fun DrawScope.drawTadpole(tadpole: Tadpole, radius: Float, volume: Float, dead: Boolean, skin: Skin, clock: Float) {
        val r = radius
        val isRainbow = skin.pattern == SkinPattern.Rainbow
        val body = if (isRainbow) rainbow(clock) else Color(skin.body)
        val belly = Color(skin.belly)
        val accent = Color(skin.accent)
        translate(tadpole.x, tadpole.y) {
            rotate(tadpole.tilt, pivot = Offset.Zero) {
                // Tail: a tapered ribbon driven by a sine wave.
                val segments = 16
                val length = r * 3.3f
                val amp = r * (0.22f + 0.45f * tadpole.tailEnergy + 0.25f * tadpole.holdLevel)
                val top = ArrayList<Offset>(segments + 1)
                val bottom = ArrayList<Offset>(segments + 1)
                for (i in 0..segments) {
                    val f = i.toFloat() / segments
                    val px = -r * 0.5f - length * f
                    val py = sin(tadpole.tailPhase - i * 0.55f) * amp * f
                    val half = r * 0.5f * (1f - f).pow(1.3f) + 1.2f
                    top += Offset(px, py - half)
                    bottom += Offset(px, py + half)
                }
                val fin = Path().apply {
                    moveTo(top[0].x, top[0].y - 3f)
                    for (p in top) lineTo(p.x, p.y - 5f * (p.x / -length))
                    for (p in bottom.asReversed()) lineTo(p.x, p.y + 5f * (p.x / -length))
                    close()
                }
                drawPath(fin, body.copy(alpha = body.alpha * 0.35f))
                val tail = Path().apply {
                    moveTo(top[0].x, top[0].y)
                    for (p in top) lineTo(p.x, p.y)
                    for (p in bottom.asReversed()) lineTo(p.x, p.y)
                    close()
                }
                if (isRainbow) {
                    // The colors run down the tail and drift with time.
                    val colors = List(7) { rainbow(clock, offset = it * 50f) }
                    drawPath(tail, Brush.horizontalGradient(colors, startX = -r * 0.5f, endX = -r * 0.5f - length))
                } else {
                    drawPath(tail, body)
                }

                // Head.
                drawOval(body, topLeft = Offset(-r * 1.15f, -r), size = Size(r * 2.3f, r * 2f))
                drawOval(belly, topLeft = Offset(-r * 0.7f, r * 0.15f), size = Size(r * 1.5f, r * 0.7f))
                when (skin.pattern) {
                    SkinPattern.Spots -> {
                        drawCircle(accent, radius = r * 0.3f, center = Offset(-r * 0.45f, -r * 0.45f))
                        drawCircle(accent, radius = r * 0.17f, center = Offset(r * 0.08f, -r * 0.74f))
                        drawCircle(accent, radius = r * 0.2f, center = Offset(-r * 0.85f, r * 0.05f))
                    }
                    SkinPattern.Shine -> drawOval(
                        accent.copy(alpha = 0.6f),
                        topLeft = Offset(-r * 0.65f, -r * 0.85f),
                        size = Size(r * 0.9f, r * 0.32f),
                    )
                    SkinPattern.Plain, SkinPattern.Rainbow -> Unit
                }
                drawCircle(Mouth.copy(alpha = 0.3f), radius = r * 0.2f, center = Offset(r * 0.55f, r * 0.3f))

                // Eye.
                val eye = Offset(r * 0.45f, -r * 0.3f)
                if (dead) {
                    val e = r * 0.22f
                    drawLine(Color.White, eye + Offset(-e, -e), eye + Offset(e, e), strokeWidth = r * 0.12f, cap = StrokeCap.Round)
                    drawLine(Color.White, eye + Offset(-e, e), eye + Offset(e, -e), strokeWidth = r * 0.12f, cap = StrokeCap.Round)
                } else {
                    drawCircle(Color.White, radius = r * 0.34f, center = eye)
                    drawCircle(Color.Black, radius = r * 0.17f, center = eye + Offset(r * 0.09f, r * 0.02f))
                    drawCircle(Color.White, radius = r * 0.06f, center = eye + Offset(r * 0.04f, -r * 0.07f))
                }

                // Mouth opens with your voice.
                val open = r * (0.08f + 0.5f * volume.coerceIn(0f, 1f))
                val mouthCenter = Offset(r * 0.98f, r * 0.28f)
                drawOval(
                    Color(0xFF3A1018),
                    topLeft = Offset(mouthCenter.x - r * 0.2f - 1.5f, mouthCenter.y - open / 2f - 1.5f),
                    size = Size(r * 0.4f + 3f, open + 3f),
                )
                drawOval(Mouth, topLeft = Offset(mouthCenter.x - r * 0.2f, mouthCenter.y - open / 2f), size = Size(r * 0.4f, open))
            }
        }
    }
}
