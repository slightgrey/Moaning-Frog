package com.moaningfrog.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moaningfrog.ui.PondDeep
import com.moaningfrog.ui.Sun
import kotlinx.coroutines.delay

/** The words that take turns in the prompt: "Make some ___ to swim!". */
private val PromptWords = listOf("UNGOL", "NOISE")
private const val PROMPT_WORD_MS = 1200L

/**
 * The big "Make some [UNGOL / NOISE] to swim!" prompt. The key word sits in a glowing, pulsing
 * pill and slides to the next word every [PROMPT_WORD_MS]. With [useMic] false it says
 * "Tap to swim!" instead. [backdrop] adds a dark plate for reading over the moving pond.
 */
@Composable
fun SwimPrompt(useMic: Boolean = true, modifier: Modifier = Modifier, backdrop: Boolean = true) {
    val line = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black)
    Column(
        modifier
            .then(if (backdrop) Modifier.background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(24.dp)) else Modifier)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!useMic) {
            Text("Tap to swim!", color = Color.White, style = line)
            return@Column
        }
        var index by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(PROMPT_WORD_MS)
                index = (index + 1) % PromptWords.size
            }
        }
        val pulse by rememberInfiniteTransition(label = "prompt").animateFloat(
            initialValue = 1f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
            label = "pulse",
        )
        val pill = RoundedCornerShape(14.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Make some ", color = Color.White, style = line)
            // The pill stays put and only the word rolls inside it, clipped to the pill.
            Box(
                Modifier
                    .graphicsLayer { scaleX = pulse; scaleY = pulse }
                    .shadow(12.dp, pill, ambientColor = Sun, spotColor = Sun)
                    .background(Sun, pill)
                    .clip(pill)
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Invisible copies of every word size the pill to the widest one, so it never jumps.
                PromptWords.forEach { PromptWord(it, Modifier.alpha(0f)) }
                AnimatedContent(
                    targetState = PromptWords[index],
                    modifier = Modifier.matchParentSize(),
                    contentAlignment = Alignment.Center,
                    transitionSpec = {
                        (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                    },
                    label = "word",
                ) { word ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { PromptWord(word) }
                }
            }
        }
        Text("to swim!", color = Color.White, style = line, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun PromptWord(word: String, modifier: Modifier = Modifier) {
    Text(word, modifier, color = PondDeep, fontSize = 40.sp, fontWeight = FontWeight.Black, maxLines = 1)
}
