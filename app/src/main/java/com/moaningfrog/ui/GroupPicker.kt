package com.moaningfrog.ui

import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.moaningfrog.Online
import com.moaningfrog.data.remote.GroupCode
import com.moaningfrog.data.remote.GroupInfo
import com.moaningfrog.data.remote.GroupName
import com.moaningfrog.data.remote.GroupRepository
import com.moaningfrog.ui.components.BigButton
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.SoftButton
import kotlinx.coroutines.launch

/** Join a group with a code a friend sent, or create a new named group (its code is generated). */
@Composable
fun GroupPicker(online: Online, nickname: String, onGroupChosen: (group: GroupInfo, created: Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var groupName by remember { mutableStateOf("") }
    var makePrivate by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var joinMessage by remember { mutableStateOf<String?>(null) }
    var createMessage by remember { mutableStateOf<String?>(null) }

    Panel {
        Text("Join a group", style = MaterialTheme.typography.titleLarge, color = Color.White)
        Text("Type the code a friend sent you. Then play on the group's page to compete in it.", color = Color.White)
        OutlinedTextField(
            value = code,
            onValueChange = { code = GroupCode.normalize(it).take(GroupCode.LENGTH) },
            label = { Text("Group code") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            modifier = Modifier.fillMaxWidth(),
        )
        BigButton("Join group", enabled = !busy && GroupCode.isValid(code), onClick = {
            busy = true
            joinMessage = null
            scope.launch {
                when (val r = online.groups.joinGroup(code, nickname)) {
                    is GroupRepository.Result.Ok -> onGroupChosen(r.group, false)
                    GroupRepository.Result.NotFound -> joinMessage = "No group with code $code."
                    GroupRepository.Result.InvalidCode -> joinMessage = "Codes are 6 letters and numbers."
                    is GroupRepository.Result.Failed -> joinMessage = r.message
                }
                busy = false
            }
        })
        joinMessage?.let { Text(it, color = Sun) }
    }
    Panel {
        Text("Start a new group", style = MaterialTheme.typography.titleLarge, color = Color.White)
        Text("Name it, and you'll get a code to share.", color = Color.White)
        OutlinedTextField(
            value = groupName,
            onValueChange = { groupName = it.take(GroupName.MAX) },
            label = { Text("Group name") },
            placeholder = { Text("e.g. Friday Karaoke Crew") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )
        ToggleRow("Private group", makePrivate) { makePrivate = it }
        Text(
            if (makePrivate) PRIVATE_GROUP_HINT else "Anyone you give the code to can join and see the group's scores.",
            color = PondLight,
        )
        SoftButton("Create group", enabled = !busy && GroupName.isValid(groupName), onClick = {
            busy = true
            createMessage = null
            scope.launch {
                when (val r = online.groups.createGroup(groupName, makePrivate, nickname)) {
                    is GroupRepository.Result.Ok -> onGroupChosen(r.group, true)
                    is GroupRepository.Result.Failed -> createMessage = r.message
                    else -> createMessage = "Couldn't create the group."
                }
                busy = false
            }
        })
        createMessage?.let { Text(it, color = Sun) }
    }
}

/** What a private group means, in the player's words. */
const val PRIVATE_GROUP_HINT =
    "Only people with the code can see the group, its players and its scores."

@Composable
fun ShareCodeButton(code: String, name: String) {
    val context = LocalContext.current
    SoftButton("Share code $code", onClick = {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            val group = GroupName.clean(name)
            val who = if (group.isBlank()) "my Moaning Frog group" else "\"$group\" on Moaning Frog"
            putExtra(Intent.EXTRA_TEXT, "Join $who! Code: $code")
        }
        context.startActivity(Intent.createChooser(send, "Share group code"))
    })
}
