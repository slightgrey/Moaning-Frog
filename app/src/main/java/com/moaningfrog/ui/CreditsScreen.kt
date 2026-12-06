package com.moaningfrog.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.moaningfrog.BuildConfig
import com.moaningfrog.R
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.ScreenScaffold
import com.moaningfrog.ui.components.UpdateCard

/** Credits shown from the menu. A link with a blank URL is hidden. */
private object Credits {
    const val DEVELOPER = "Vincent Layte"
    val LINKS = listOf(
        "GitHub" to "https://github.com/slightgrey/",
        "Website" to "https://vincelayte.me/",
        "Blog" to "https://blog.vincelayte.me/",
    ).filter { it.second.isNotBlank() }
    const val STORY =
        "I made this game just for fun, for when friends get together. At a party or a hangout, " +
            "everyone grabs their own phone and plays at the same time, and the only controller is " +
            "your voice. So the whole room ends up moaning, shouting and going \"ungol!\" at their " +
            "phones, and nobody can keep a straight face. Make a group, share the code, and see " +
            "who's still the loudest frog at the end of the night."
}

@Composable
fun CreditsScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    ScreenScaffold(title = "Credits", onBack = onBack) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .size(96.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(PondLight),
                contentAlignment = Alignment.Center,
            ) {
                Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, Modifier.size(96.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Moaning Frog", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = PondLight)
            }

            UpdateCard(showIdle = true)

            Panel {
                Text(Credits.STORY, style = MaterialTheme.typography.bodyLarge, color = Color.White)
            }

            Panel {
                Text("Developer", style = MaterialTheme.typography.labelLarge, color = PondLight)
                Text(Credits.DEVELOPER, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White)
                if (Credits.LINKS.isNotEmpty()) HorizontalDivider(color = Color.White.copy(alpha = 0.2f))
                for ((label, url) in Credits.LINKS) {
                    OutlinedButton(
                        onClick = { runCatching { uriHandler.openUri(url) } },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label)
                            Text(
                                url.removePrefix("https://").removeSuffix("/"),
                                style = MaterialTheme.typography.bodySmall,
                                color = PondLight,
                            )
                        }
                    }
                }
            }

            Text(
                "Your voice stays on your phone: the game only measures how loud it is and whether it's a " +
                    "voice. Nothing is recorded or sent. The leaderboard keeps just your nickname and scores, " +
                    "and the game checks GitHub for updates.",
                style = MaterialTheme.typography.bodySmall,
                color = PondLight,
                textAlign = TextAlign.Center,
            )
        }
    }
}
