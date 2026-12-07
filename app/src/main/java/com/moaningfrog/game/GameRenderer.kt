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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** Pond colors. The palette darkens from a sunny teal toward dusk as the speed climbs. */
private class Palette(
    val surface: Color,
    val deep: Color,
    val farWeed: Color,
    val nearWeed: Color,
    val sand: Color,
) {
    /** The water color halfway down, which distant things fade toward. */
    val water: Color get() = lerp(surface, deep, 0.55f)
}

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
private val KnobBrown = light(RootDark, 0.15f)

/** The fade where a column meets the surface; x-independent, so one brush serves them all. */
private val SurfaceShade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.3f), Color.Transparent), startY = 0f, endY = 70f)

/** A kelp leaf's light-to-dark fill, for a leaf drawn from y = 0. */
private val KelpLeaf = Brush.verticalGradient(listOf(light(KelpGreen, 0.25f), shade(KelpGreen, 0.3f)), startY = -10f, endY = 22f)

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
            // Background layers, farthest first; the farther, the more they fade into the water.
            // The hills' color as it shows over the water behind them, pre-mixed so they can be opaque.
            val hill = lerp(pal.farWeed, pal.water, 0.55f)
            drawFarHills(
                state.distance * 0.1f, w, bedTop,
                top = lerp(lerp(pal.surface, pal.deep, 0.65f), hill, 0.27f),
                bottom = lerp(lerp(pal.surface, pal.deep, 0.85f), hill, 0.55f),
            )
            drawWeeds(state.distance * 0.25f, w, bedTop, lerp(pal.farWeed, pal.water, 0.35f).copy(alpha = 0.45f), spacing = 95f, minH = 120f, maxH = 230f, width = 9f, clock = state.clock)
            drawWeeds(state.distance * 0.55f + 40f, w, bedTop, pal.nearWeed.copy(alpha = 0.7f), spacing = 170f, minH = 160f, maxH = 300f, width = 14f, clock = state.clock * 1.2f)

            for (o in state.obstacles) drawObstacle(o, config, bedTop)

            drawBed(state.distance, state.clock, w, h, bedTop, pal)
            // Shadows on the sand: obstacles and the tadpole, lit from the top left.
            clipRect(0f, bedTop, w, h) {
                for (o in state.obstacles) {
                    softShadow(Offset(o.x + config.obstacleWidth * 0.75f, bedTop + 8f), config.obstacleWidth * 0.8f, 0.28f, 0.32f)
                }
                val r = config.tadpoleRadius
                val near = (1f - (bedTop - state.tadpole.y) / bedTop).coerceIn(0f, 1f) // 1 on the bed, 0 at the top
                softShadow(Offset(state.tadpole.x + r * 0.4f, bedTop + 10f), r * (1.1f + 1.1f * near), 0.3f, 0.06f + 0.3f * near)
            }
            for (b in state.bubbles) drawBubble(b)
            drawTadpole(
                tadpole = state.tadpole,
                radius = config.tadpoleRadius,
                volume = if (state.phase == Phase.Dead) 0f else volume,
                dead = state.phase == Phase.Dead,
                skin = skin,
                clock = state.clock,
            )
            drawVignette(w, h)
        }
    }

    /** A tadpole alone, for menus. Draws in pixels at [center] with head radius [radius]. */
    fun DrawScope.drawMenuTadpole(center: Offset, radius: Float, clock: Float, volume: Float = 0f, skin: Skin = Skin.Default) {
        val t = Tadpole(x = center.x, y = center.y, tilt = sin(clock * 2f) * 8f, tailPhase = clock * 7f, tailEnergy = 0.4f)
        drawTadpole(t, radius, volume, dead = false, skin = skin, clock = clock)
    }

    /** A soft oval shadow at [center], [halfWidth] wide each way and [squash] times as tall. */
    fun DrawScope.softShadow(center: Offset, halfWidth: Float, squash: Float, alpha: Float) {
        unitCircle(center, halfWidth, halfWidth * squash, BrushCache.unitShadow, alpha)
    }

    /** Draws a [BrushCache] unit-circle brush as an oval at [c] with radii [rx] and [ry]. */
    private fun DrawScope.unitCircle(c: Offset, rx: Float, ry: Float, brush: Brush, alpha: Float = 1f) {
        withTransform({
            translate(c.x, c.y)
            scale(rx, ry, pivot = Offset.Zero)
        }) {
            drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = alpha)
        }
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

    /** Distant rolling hills behind everything else, almost lost in the water. */
    /**
     * Distant hills behind everything else, almost lost in the water: overlapping ovals whose
     * lower halves hide behind the bed. They are opaque ([top] to [bottom]), so overlaps don't
     * show. (One big new Path per frame had to be rasterised from scratch, which lagged.)
     */
    private fun DrawScope.drawFarHills(offset: Float, w: Float, bedTop: Float, top: Color, bottom: Color) {
        val spacing = 260f
        val first = floor(offset / spacing).toInt() - 1
        val last = first + (w / spacing).toInt() + 3
        val base = bedTop + 10f
        val fill = Brush.verticalGradient(listOf(top, bottom), startY = bedTop - 180f, endY = bedTop)
        val rx = spacing * 0.65f
        for (i in first..last) {
            val cx = i * spacing - offset + spacing * 0.5f
            val peak = 70f + hash(i * 13 + 5) * 110f
            drawOval(fill, topLeft = Offset(cx - rx, base - peak), size = Size(rx * 2f, peak * 2f))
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

    /**
     * The sandy floor, seen slightly from above: pebbles in three depth rows that get bigger
     * and scroll faster toward the viewer, plus drifting caustic light.
     */
    private fun DrawScope.drawBed(distance: Float, clock: Float, w: Float, h: Float, bedTop: Float, pal: Palette) {
        val sand = pal.sand
        drawRect(
            Brush.verticalGradient(listOf(sand, shade(sand, 0.25f)), startY = bedTop, endY = h),
            topLeft = Offset(0f, bedTop),
            size = Size(w, h - bedTop),
        )
        // The far edge of the floor fades into the water.
        drawRect(
            Brush.verticalGradient(listOf(pal.water.copy(alpha = 0.4f), Color.Transparent), startY = bedTop, endY = bedTop + 24f),
            topLeft = Offset(0f, bedTop),
            size = Size(w, 24f),
        )
        val depth = h - bedTop
        for (row in 0 until 3) {
            val f = row / 2f // 0 = far, 1 = near
            val spacing = 40f + 35f * f
            val scroll = distance * (0.8f + 0.4f * f)
            val rowY = bedTop + depth * (0.2f + 0.33f * row)
            val alpha = 0.35f + 0.3f * f
            val first = floor(scroll / spacing).toInt() - 1
            val last = first + (w / spacing).toInt() + 3
            for (i in first..last) {
                val k = i * 3 + row * 101
                val x = i * spacing - scroll + hash(k) * spacing * 0.6f
                val y = rowY + (hash(k * 5 + 1) - 0.5f) * 8f
                val r = (2.5f + 4f * f) + hash(k * 11) * (2.5f + 2f * f)
                val c = Offset(x, y)
                drawOval(shade(sand, 0.35f).copy(alpha = alpha), topLeft = Offset(x - r, y - r * 0.6f), size = Size(r * 2, r * 1.2f))
                // A lit top on the nearer pebbles makes them look rounded.
                if (row > 0) drawOval(light(sand, 0.4f).copy(alpha = alpha * 0.6f), topLeft = c + Offset(-r * 0.6f, -r * 0.55f), size = Size(r * 0.9f, r * 0.4f))
            }
        }
        // Caustics: thin wavy light lines that ripple and scroll with the floor. Drawn as straight
        // segments: a new curved Path each frame had to be rasterised from scratch, which lagged.
        val step = 28f
        val caustic = Color.White.copy(alpha = 0.09f)
        for (i in 0 until 4) {
            val y0 = bedTop + 12f + i * (depth - 20f) / 4f
            val phase = clock * 1.5f + i * 1.7f
            var x = 0f
            var y = y0 + sin(distance * 0.02f + phase) * 4f
            while (x < w) {
                val nx = x + step
                val ny = y0 + sin((nx + distance) * 0.02f + phase) * 4f
                drawLine(caustic, Offset(x, y), Offset(nx, ny), strokeWidth = 2.5f, cap = StrokeCap.Round)
                x = nx
                y = ny
            }
        }
        drawRect(light(sand, 0.25f), topLeft = Offset(0f, bedTop), size = Size(w, 5f))
    }

    /** Darkens the top of a column where it meets the surface, so it reads as going up and away. */
    private fun DrawScope.drawSurfaceShade(left: Float, width: Float) {
        drawRect(SurfaceShade, topLeft = Offset(left, 0f), size = Size(width, 70f))
    }

    /** A round-cornered column from [left], [width] wide, shaded with a cached cylinder brush. */
    private fun DrawScope.drawColumn(base: Color, left: Float, top: Float, width: Float, height: Float, corner: Float) {
        translate(left, 0f) {
            drawRoundRect(BrushCache.cylinder(base, width), topLeft = Offset(0f, top), size = Size(width, height), cornerRadius = CornerRadius(corner))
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
                    drawColumn(if (k == 1) ReedGreen else ReedDark, sx + 2f, -20f, stalk - 4f, len + 20f, stalk / 2f)
                    drawSurfaceShade(sx + 2f, stalk - 4f)
                }
                // Fuzzy cattail heads at the gap edge.
                drawColumn(RootBrown, x + stalk + 4f, o.gapTop - 58f, stalk - 8f, 56f, stalk / 2f)
            }
            TopStyle.Root -> {
                // Drawn from the bark's left edge, so the cached brush lines up.
                val bw = w - 12f
                translate(x + 6f, 0f) {
                    val bark = BrushCache.cylinder(RootBrown, bw)
                    drawRect(bark, topLeft = Offset(0f, -10f), size = Size(bw, o.gapTop - 30f))
                    val tip = Path().apply {
                        moveTo(0f, o.gapTop - 41f)
                        lineTo(bw, o.gapTop - 41f)
                        quadraticTo(w * 0.7f - 6f, o.gapTop - 10f, w * 0.5f - 6f, o.gapTop)
                        quadraticTo(w * 0.3f - 6f, o.gapTop - 10f, 0f, o.gapTop - 41f)
                        close()
                    }
                    drawPath(tip, bark)
                }
                // Knobbly bark.
                var yy = 30f
                var k = o.id * 5
                while (yy < o.gapTop - 60f) {
                    val side = if (k % 2 == 0) x + 6f else x + w - 6f
                    val r = 9f + hash(k) * 6f
                    unitCircle(Offset(side, yy), r, r, BrushCache.unitSphere(KnobBrown))
                    yy += 55f + hash(k + 1) * 40f
                    k++
                }
                drawLine(RootDark, Offset(x + w * 0.5f, 0f), Offset(x + w * 0.45f, o.gapTop - 40f), strokeWidth = 4f)
                drawSurfaceShade(x + 6f, w - 12f)
            }
        }
        // --- Bottom column, rising from the bed up to the gap.
        val bottomH = bedTop - o.gapBottom + 12f
        when (o.bottomStyle) {
            BottomStyle.Rock -> {
                drawColumn(RockGrey, x, o.gapBottom, w, bottomH, 34f)
                var yy = o.gapBottom + 40f
                var k = o.id * 7
                while (yy < bedTop - 20f) {
                    val cx = x + 18f + hash(k) * (w - 36f)
                    drawOval(RockDark.copy(alpha = 0.6f), topLeft = Offset(cx - 12f, yy), size = Size(24f + hash(k + 2) * 14f, 14f))
                    // A lit lower lip makes each pock look dented in.
                    drawOval(Color.White.copy(alpha = 0.12f), topLeft = Offset(cx - 8f, yy + 10f), size = Size(16f + hash(k + 2) * 10f, 5f))
                    yy += 50f + hash(k + 1) * 40f
                    k++
                }
                drawRoundRect(Color.White.copy(alpha = 0.22f), topLeft = Offset(x + 10f, o.gapBottom + 8f), size = Size(w * 0.35f, 14f), cornerRadius = CornerRadius(7f))
            }
            BottomStyle.Weed -> {
                drawColumn(KelpDark, x + 4f, o.gapBottom, w - 8f, bottomH, 26f)
                drawColumn(KelpGreen, x + w * 0.3f, o.gapBottom + 6f, w * 0.4f, bottomH - 6f, 18f)
                var yy = o.gapBottom + 30f
                var left = true
                while (yy < bedTop - 20f) {
                    // Each leaf is drawn from y = 0, so the one cached leaf brush fits them all.
                    val leaf = Path().apply {
                        val sx = if (left) x + 8f else x + w - 8f
                        val dir = if (left) -1f else 1f
                        moveTo(sx, 0f)
                        quadraticTo(sx + dir * 26f, -10f, sx + dir * 30f, 18f)
                        quadraticTo(sx + dir * 10f, 14f, sx, 22f)
                        close()
                    }
                    translate(0f, yy) { drawPath(leaf, KelpLeaf) }
                    yy += 46f
                    left = !left
                }
            }
        }
    }

    private fun DrawScope.drawBubble(b: Bubble) {
        val cx = b.x + sin(b.wobble) * 3f
        val c = Offset(cx, b.y)
        // Glassy: clear in the middle, brighter toward the rim.
        unitCircle(c, b.radius, b.radius, BrushCache.unitBubble)
        drawCircle(Color.White.copy(alpha = 0.55f), radius = b.radius, center = c, style = Stroke(width = 1.6f))
        drawCircle(Color.White.copy(alpha = 0.8f), radius = b.radius * 0.28f, center = Offset(cx - b.radius * 0.35f, b.y - b.radius * 0.35f))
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
                // Light on top of the tail and shadow underneath make it look round.
                drawPath(
                    tail,
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.3f)),
                        startY = -r * 0.55f,
                        endY = r * 0.55f,
                    ),
                )

                // Head: a shaded ball.
                drawOval(sphereBrush(body, Offset.Zero, r * 1.15f), topLeft = Offset(-r * 1.15f, -r), size = Size(r * 2.3f, r * 2f))
                drawOval(
                    Brush.verticalGradient(listOf(belly, shade(belly, 0.2f)), startY = r * 0.15f, endY = r * 0.85f),
                    topLeft = Offset(-r * 0.7f, r * 0.15f),
                    size = Size(r * 1.5f, r * 0.7f),
                )
                when (skin.pattern) {
                    SkinPattern.Spots -> {
                        for ((c, sr) in listOf(
                            Offset(-r * 0.45f, -r * 0.45f) to r * 0.3f,
                            Offset(r * 0.08f, -r * 0.74f) to r * 0.17f,
                            Offset(-r * 0.85f, r * 0.05f) to r * 0.2f,
                        )) unitCircle(c, sr, sr, BrushCache.unitSphere(accent))
                    }
                    SkinPattern.Shine -> drawOval(
                        accent.copy(alpha = 0.6f),
                        topLeft = Offset(-r * 0.65f, -r * 0.85f),
                        size = Size(r * 0.9f, r * 0.32f),
                    )
                    SkinPattern.Plain, SkinPattern.Rainbow -> Unit
                }
                // Glossy shine at the top left.
                drawOval(Color.White.copy(alpha = 0.55f), topLeft = Offset(-r * 0.62f, -r * 0.82f), size = Size(r * 0.5f, r * 0.24f))
                drawCircle(Color.White.copy(alpha = 0.7f), radius = r * 0.07f, center = Offset(-r * 0.02f, -r * 0.72f))
                drawCircle(Mouth.copy(alpha = 0.3f), radius = r * 0.2f, center = Offset(r * 0.55f, r * 0.3f))

                // Eye.
                val eye = Offset(r * 0.45f, -r * 0.3f)
                if (dead) {
                    val e = r * 0.22f
                    drawLine(Color.White, eye + Offset(-e, -e), eye + Offset(e, e), strokeWidth = r * 0.12f, cap = StrokeCap.Round)
                    drawLine(Color.White, eye + Offset(-e, e), eye + Offset(e, -e), strokeWidth = r * 0.12f, cap = StrokeCap.Round)
                } else {
                    drawCircle(Color.Black.copy(alpha = 0.18f), radius = r * 0.36f, center = eye + Offset(r * 0.03f, r * 0.04f))
                    unitCircle(eye, r * 0.34f, r * 0.34f, BrushCache.unitSphere(Color.White))
                    drawCircle(Color.Black, radius = r * 0.17f, center = eye + Offset(r * 0.09f, r * 0.02f))
                    drawCircle(Color.White, radius = r * 0.06f, center = eye + Offset(r * 0.04f, -r * 0.07f))
                }

                // Mouth opens with your voice; darker at the top, so it looks like it goes in.
                val open = r * (0.08f + 0.5f * volume.coerceIn(0f, 1f))
                val mouthCenter = Offset(r * 0.98f, r * 0.28f)
                drawOval(
                    Color(0xFF3A1018),
                    topLeft = Offset(mouthCenter.x - r * 0.2f - 1.5f, mouthCenter.y - open / 2f - 1.5f),
                    size = Size(r * 0.4f + 3f, open + 3f),
                )
                drawOval(
                    Brush.verticalGradient(listOf(shade(Mouth, 0.5f), Mouth), startY = mouthCenter.y - open / 2f, endY = mouthCenter.y + open / 2f),
                    topLeft = Offset(mouthCenter.x - r * 0.2f, mouthCenter.y - open / 2f),
                    size = Size(r * 0.4f, open),
                )
            }
        }
    }

    /** Darkens the corners, which pulls the eye to the middle and adds depth. */
    private fun DrawScope.drawVignette(w: Float, h: Float) {
        drawRect(
            Brush.radialGradient(
                0.55f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.35f),
                center = Offset(w / 2f, h / 2f),
                radius = max(w, h) * 0.75f,
            ),
            size = Size(w, h),
        )
    }
}
