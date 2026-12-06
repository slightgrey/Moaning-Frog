package com.moaningfrog.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.moaningfrog.AppContainer
import com.moaningfrog.data.Profile
import com.moaningfrog.data.ProfileRepository
import com.moaningfrog.ui.components.BigButton
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.ScreenScaffold
import kotlinx.coroutines.launch

/** First launch: pick a nickname, then create or join a group (or play solo). */
@Composable
fun OnboardingScreen(container: AppContainer, profile: Profile, onFinished: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(profile.nickname) }
    var step by remember { mutableStateOf(if (profile.hasNickname) 1 else 0) }
    var created by remember { mutableStateOf<Pair<String, String>?>(null) } // code, name
    val online = container.online

    ScreenScaffold(title = "Welcome to Moaning Frog", onBack = null) {
        when {
            step == 0 -> {
                Panel {
                    Text("What's your name?", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text("It's shown on the leaderboard.", color = Color.White)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(ProfileRepository.MAX_NICKNAME) },
                        label = { Text("Nickname") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                BigButton("Next", enabled = ProfileRepository.isValidNickname(name), onClick = {
                    scope.launch {
                        container.profile.setNickname(name)
                        if (online == null) onFinished() else step = 1
                    }
                })
            }
            created != null -> {
                val (code, groupName) = created!!
                Panel {
                    Text(groupName, style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text("Group code", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(code, style = MaterialTheme.typography.displayMedium, color = Sun)
                    Text("Send it to your friends so they can join.", color = Color.White)
                }
                ShareCodeButton(code, groupName)
                BigButton("Let's swim!", onFinished)
            }
            online != null -> {
                GroupPicker(online) { code, groupName, isNew ->
                    scope.launch {
                        container.profile.setGroup(code, groupName)
                        container.syncLocalBest()
                        // A new group: show its code so it can be shared. A joined group: go play.
                        if (isNew) created = code to groupName else onFinished()
                    }
                }
                TextButton(onClick = onFinished, modifier = Modifier.fillMaxWidth()) {
                    Text("Skip – play solo for now", color = Color.White)
                }
            }
        }
    }
}
