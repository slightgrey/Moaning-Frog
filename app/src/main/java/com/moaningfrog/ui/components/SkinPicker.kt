package com.moaningfrog.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.moaningfrog.data.Settings
import com.moaningfrog.game.GameRenderer.drawMenuTadpole
import com.moaningfrog.game.Skin
import com.moaningfrog.ui.PondLight
import com.moaningfrog.ui.Sun

/** The skin to draw: the chosen one, or Classic if it's locked (e.g. after resetting the best score). */
fun Settings.activeSkin(): Skin = Skin.byId(skinId).takeIf { it.isUnlocked(highScore) } ?: Skin.Default

/** A small tadpole in [skin], for pickers and leaderboard rows. [clock] animates the tail. */
@Composable
fun SkinIcon(skin: Skin, size: Dp, modifier: Modifier = Modifier, clock: Float = 0f) {
    Canvas(modifier.size(size)) {
        // The tail reaches about 4.6 head radii left of the head center.
        val r = this.size.height * 0.2f
        drawMenuTadpole(Offset(this.size.width * 0.66f, this.size.height * 0.5f), r, clock, skin = skin)
    }
}

/** A glass bubble behind a skin: dark inside, bright rim, shine at the top left. */
private fun DrawScope.glassBubble(raised: Boolean) {
    val r = size.minDimension / 2f
    if (raised) drawCircle(Color.Black.copy(alpha = 0.25f), radius = r * 0.9f, center = center + Offset(0f, 7.dp.toPx()))
    drawCircle(Color.Black.copy(alpha = if (raised) 0.32f else 0.16f), radius = r)
    drawCircle(
        Brush.radialGradient(
            0f to Color.Transparent,
            0.7f to Color.White.copy(alpha = 0.05f),
            1f to Color.White.copy(alpha = 0.25f),
            center = center,
            radius = r,
        ),
        radius = r,
    )
    drawOval(
        Color.White.copy(alpha = 0.35f),
        topLeft = Offset(center.x - r * 0.6f, center.y - r * 0.78f),
        size = Size(r * 0.55f, r * 0.26f),
    )
}

/**
 * A row of all skins. Unlocked ones can be picked; locked ones are dimmed, and the line under
 * the row says what the next unlock needs.
 */
@Composable
fun SkinPicker(selected: Skin, best: Int, clock: Float, onPick: (Skin) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            for (skin in Skin.entries) {
                val unlocked = skin.isUnlocked(best)
                val isSelected = skin == selected
                Box(
                    Modifier
                        .size(48.dp)
                        // The picked skin's bubble floats up above its shadow.
                        .offset(y = if (isSelected) (-3).dp else 0.dp)
                        .drawBehind { glassBubble(isSelected) }
                        .then(if (isSelected) Modifier.border(2.dp, Sun, CircleShape) else Modifier)
                        .clip(CircleShape)
                        .clickable(enabled = unlocked, role = Role.RadioButton) { onPick(skin) },
                    contentAlignment = Alignment.Center,
                ) {
                    SkinIcon(skin, 42.dp, Modifier.alpha(if (unlocked) 1f else 0.3f), clock = if (isSelected) clock else 0f)
                    if (!unlocked) Text("🔒", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        val next = Skin.nextLocked(best)
        Text(
            if (next == null) "${selected.displayName} · every skin unlocked!"
            else "${selected.displayName} · next: ${next.displayName} at a best of ${next.unlockAt}",
            color = PondLight,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}
