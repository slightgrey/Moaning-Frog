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
import com.moaningfrog.data.remote.GroupRepository
import com.moaningfrog.ui.components.BigButton
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.SoftButton
import kotlinx.coroutines.launch

/** Create a new group (and share its code) or join one with a code. */
@Composable
fun GroupPicker(online: Online, nickname: String, onGroupChosen: (code: String, created: Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Panel {
        Text("Play with your group", style = MaterialTheme.typography.titleLarge, color = Color.White)
        Text("Everyone in a group sees one shared ranking. Create a group and share the code, or type the code a friend sent you.", color = Color.White)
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
            message = null
            scope.launch {
                when (val r = online.groups.joinGroup(code)) {
                    is GroupRepository.Result.Ok -> onGroupChosen(r.code, false)
                    GroupRepository.Result.NotFound -> message = "No group with code $code."
                    GroupRepository.Result.InvalidCode -> message = "Codes are 6 letters and numbers."
                    is GroupRepository.Result.Failed -> message = r.message
                }
                busy = false
            }
        })
        SoftButton("Create a new group", enabled = !busy, onClick = {
            busy = true
            message = null
            scope.launch {
                when (val r = online.groups.createGroup(nickname)) {
                    is GroupRepository.Result.Ok -> onGroupChosen(r.code, true)
                    is GroupRepository.Result.Failed -> message = r.message
                    else -> message = "Couldn't create the group."
                }
                busy = false
            }
        })
        message?.let { Text(it, color = Sun) }
    }
}

@Composable
fun ShareCodeButton(code: String) {
    val context = LocalContext.current
    SoftButton("Share code $code", onClick = {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Join my Moaning Frog group! Code: $code")
        }
        context.startActivity(Intent.createChooser(send, "Share group code"))
    })
}
