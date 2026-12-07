package com.moaningfrog.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.moaningfrog.data.Profile
import com.moaningfrog.data.Settings
import com.moaningfrog.game.GameRenderer.drawMenuTadpole
import com.moaningfrog.game.GameRenderer.softShadow
import com.moaningfrog.ui.components.BigButton
import com.moaningfrog.ui.components.ExtrudedText
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.PondBackground
import com.moaningfrog.ui.components.SoftButton
import com.moaningfrog.ui.components.SkinPicker
import com.moaningfrog.ui.components.SwimPrompt
import com.moaningfrog.ui.components.UpdateCard
import com.moaningfrog.ui.components.activeSkin
import com.moaningfrog.game.Skin

@Composable
fun MenuScreen(
    settings: Settings,
    profile: Profile,
    onlineAvailable: Boolean,
    onPlay: () -> Unit,
    onPractice: () -> Unit,
    onLeaderboard: () -> Unit,
    onGroups: () -> Unit,
    onSettings: () -> Unit,
    onCredits: () -> Unit,
    onPickSkin: (Skin) -> Unit,
) {
    val skin = settings.activeSkin()
    var clock by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) clock += (now - last) / 1e9f
            last = now
        }
    }
    PondBackground {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ExtrudedText("Moaning Frog", MaterialTheme.typography.displayLarge, textAlign = TextAlign.Center)
            SwimPrompt(backdrop = false)
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                val r = size.height * 0.22f
                val bob = kotlin.math.sin(clock * 2f) // -1 high .. 1 low
                // A shadow below that firms up as the tadpole bobs down toward it.
                softShadow(Offset(size.width * 0.5f, size.height * 0.93f), r * (2.6f + 0.4f * bob), 0.22f, 0.22f + 0.08f * bob)
                drawMenuTadpole(Offset(size.width * 0.58f, size.height * 0.5f + bob * 8f), r, clock, skin = skin)
            }
            Panel {
                Text("Hi, ${profile.nickname.ifBlank { "swimmer" }}!", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Text(
                    "Best: ${settings.highScore} obstacles" + if (settings.highScore > 0) " (level ${settings.highScoreLevel})" else "",
                    color = Color.White,
                )
                Text(
                    when {
                        !onlineAvailable -> "Online leaderboard not set up yet"
                        profile.groups.size == 1 -> "Group: ${profile.groups[0].label}"
                        profile.hasGroup -> "Groups: " + profile.groups.joinToString(", ") { it.label }
                        else -> "No group yet – tap Groups to join one"
                    },
                    color = PondLight,
                )
                SkinPicker(selected = skin, best = settings.highScore, clock = clock, onPick = onPickSkin)
            }
            UpdateCard() // only shows when there's an update
            Spacer(Modifier.weight(1f))
            BigButton("Play", onPlay)
            if (onlineAvailable) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Groups", onGroups, Modifier.weight(1f))
                    SoftButton("Leaderboard", onLeaderboard, Modifier.weight(1f))
                }
            } else {
                SoftButton("Leaderboard", onLeaderboard)
            }
            SoftButton("Settings", onSettings)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onPractice) { Text("How to play", color = Color.White) }
                TextButton(onClick = onCredits) { Text("Credits", color = Color.White) }
            }
        }
    }
}
