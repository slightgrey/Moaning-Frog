package com.moaningfrog.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.moaningfrog.game.light
import com.moaningfrog.game.shade
import com.moaningfrog.ui.Lily
import com.moaningfrog.ui.LilyDeep
import com.moaningfrog.ui.PondDeep
import com.moaningfrog.ui.PondLight
import com.moaningfrog.ui.PondMid
import com.moaningfrog.ui.SoftBase
import com.moaningfrog.ui.SoftFace

/** Full-screen pond gradient behind menu screens, lit from above and darker at the edges. */
@Composable
fun PondBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PondLight.copy(alpha = 0.85f), PondMid, PondDeep)))
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width / 2f, 0f),
                        radius = size.width * 0.9f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        0.6f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.35f),
                        center = center,
                        radius = size.maxDimension * 0.75f,
                    ),
                )
            }
            .safeDrawingPadding(),
        content = content,
    )
}

/** A screen with a title row (back button) and scrollable-free column content. */
@Composable
fun ScreenScaffold(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    PondBackground {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    TextButton(onClick = onBack) { Text("‹ Back", color = Color.White) }
                }
                ExtrudedText(title, MaterialTheme.typography.headlineMedium, Modifier.padding(start = 4.dp), layers = 3)
            }
            Column(Modifier.fillMaxSize().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

/**
 * Text that looks like a thick block: dark copies stacked below the face, 1dp apart, over a
 * soft drop shadow. The face is lit from the top.
 */
@Composable
fun ExtrudedText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    depthColor: Color = PondDeep,
    layers: Int = 6,
    textAlign: TextAlign? = null,
) {
    // The text is laid out once; the depth copies redraw that same layout, shifted down. (One
    // Text per copy meant up to 8 layouts each time the score changed, which hitched the game.)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text,
        modifier.drawBehind {
            val l = layout ?: return@drawBehind
            val step = 1.dp.toPx()
            drawText(l, color = Color.Black.copy(alpha = 0.25f), topLeft = Offset(2 * step, (layers + 3) * step))
            for (i in layers downTo 1) {
                drawText(l, color = shade(depthColor, 0.35f * i / layers), topLeft = Offset(0f, i * step))
            }
        },
        style = style.copy(brush = Brush.verticalGradient(listOf(color, lerp(color, depthColor, 0.18f)))),
        textAlign = textAlign,
        onTextLayout = { layout = it },
    )
}

@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button3D(text, onClick, modifier, enabled, height = 58.dp, depth = 6.dp, face = Lily, base = LilyDeep, textColor = MaterialTheme.colorScheme.onPrimary)
}

@Composable
fun SoftButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button3D(text, onClick, modifier, enabled, height = 52.dp, depth = 4.dp, face = SoftFace, base = SoftBase, textColor = Color.White)
}

/**
 * A chunky toy button: a glossy [face] sitting [depth] above a darker [base]. Pressing pushes
 * the face down onto the base. The whole button, base included, is [height] tall.
 */
@Composable
private fun Button3D(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    height: Dp,
    depth: Dp,
    face: Color,
    base: Color,
    textColor: Color,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateDpAsState(if (pressed && enabled) depth - 1.dp else 0.dp, tween(70), label = "press")
    val shape = RoundedCornerShape(20.dp)
    val faceHeight = height - depth
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().height(faceHeight).offset(y = depth).background(base, shape))
        Box(
            Modifier
                .fillMaxWidth()
                .height(faceHeight)
                .offset(y = press)
                .background(Brush.verticalGradient(listOf(light(face, 0.22f), face, shade(face, 0.08f))), shape),
            contentAlignment = Alignment.Center,
        ) {
            // Glossy strip along the top edge.
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(Color.White.copy(alpha = 0.32f), RoundedCornerShape(50)),
            )
            Text(text, style = MaterialTheme.typography.labelLarge, color = textColor)
        }
    }
}

private val RaisedDepth = 5.dp

/**
 * Makes a block look like a raised slab: a [tint] face, lighter at the top with a highlight
 * edge, sitting on a dark lip [depth] tall that shows below it.
 */
fun Modifier.raised(
    tint: Color = Color.Black.copy(alpha = 0.28f),
    shape: Shape = RoundedCornerShape(24.dp),
    depth: Dp = RaisedDepth,
): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    translate(top = depth.toPx()) { drawOutline(outline, Color.Black.copy(alpha = 0.22f)) }
    drawOutline(outline, tint)
    drawOutline(
        outline,
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Black.copy(alpha = 0.10f))),
    )
    drawOutline(
        outline,
        Brush.verticalGradient(0f to Color.White.copy(alpha = 0.35f), 0.4f to Color.Transparent),
        style = Stroke(width = 1.dp.toPx()),
    )
}

/** Translucent raised panel; [tint] is its face color. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    tint: Color = Color.Black.copy(alpha = 0.28f),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            // Room for the slab's lip, which draws below the panel: a scrolling parent would clip it.
            .padding(bottom = RaisedDepth)
            .raised(tint, depth = RaisedDepth)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}
