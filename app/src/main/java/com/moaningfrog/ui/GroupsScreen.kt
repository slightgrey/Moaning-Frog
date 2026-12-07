package com.moaningfrog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moaningfrog.AppContainer
import com.moaningfrog.Online
import com.moaningfrog.data.Profile
import com.moaningfrog.data.remote.GroupInfo
import com.moaningfrog.data.remote.Member
import com.moaningfrog.data.remote.WeekId
import com.moaningfrog.data.remote.WorldStanding
import com.moaningfrog.ui.components.BigButton
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.raised
import com.moaningfrog.ui.components.ScreenScaffold
import com.moaningfrog.ui.components.SoftButton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val PUBLIC_GROUP_HINT = "Anyone you give the code to can join and see the group's scores."

/** Every group the player made or joined, plus joining and starting one. */
@Composable
fun GroupsScreen(container: AppContainer, profile: Profile, onOpen: (code: String) -> Unit, onBack: () -> Unit) {
    val online = container.online
    val scope = rememberCoroutineScope()
    ScreenScaffold(title = "Groups", onBack = onBack) {
        if (online == null) {
            Panel { Text("Online groups aren't set up in this build.", color = PondLight) }
            return@ScreenScaffold
        }
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val made = profile.groups.filter { it.mine }
            val joined = profile.groups.filterNot { it.mine }
            if (!profile.hasGroup) {
                Panel {
                    Text("You're not in a group yet", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text("Join a friend's group with their code, or start your own. Then press Play on the group's page to compete in it.", color = Color.White)
                }
            }
            if (made.isNotEmpty()) GroupList("Groups you made", made, onOpen)
            if (joined.isNotEmpty()) GroupList("Groups you joined", joined, onOpen)
            if (profile.hasNickname) {
                GroupPicker(online, profile.nickname) { group, _ ->
                    scope.launch {
                        container.addGroup(group)
                        onOpen(group.code)
                    }
                }
            } else {
                Panel { Text("Pick a nickname in Settings first.", color = Sun) }
            }
        }
    }
}

@Composable
private fun GroupList(title: String, groups: List<GroupInfo>, onOpen: (String) -> Unit) {
    Panel {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White)
        groups.forEach { g ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .raised(Color.Black.copy(alpha = 0.22f), RoundedCornerShape(14.dp), depth = 3.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpen(g.code) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(g.label, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Code ${g.code}", color = PondLight, style = MaterialTheme.typography.bodyMedium)
                }
                PrivacyBadge(g.isPrivate)
                Text("›", color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
}

@Composable
private fun PrivacyBadge(isPrivate: Boolean) {
    Text(
        if (isPrivate) "Private" else "Public",
        color = if (isPrivate) Color.Black else Color.White,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .raised(if (isPrivate) Sun else Color.White.copy(alpha = 0.18f), RoundedCornerShape(50), depth = 2.dp)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** One group: its code, privacy, top players, this week, and its players. */
@Composable
fun GroupDetailScreen(container: AppContainer, profile: Profile, code: String, onPlay: (code: String) -> Unit, onBack: () -> Unit) {
    val online = container.online
    val group = profile.group(code)
    val scope = rememberCoroutineScope()
    ScreenScaffold(title = group?.label ?: "Group", onBack = onBack) {
        if (online == null || group == null) {
            Panel { Text("You're not in this group any more.", color = Color.White) }
            return@ScreenScaffold
        }
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Code ${group.code}" + if (group.mine) " · you made it" else "",
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                PrivacyBadge(group.isPrivate)
            }
            Text(if (group.isPrivate) PRIVATE_GROUP_HINT else PUBLIC_GROUP_HINT, color = PondLight)
            if (group.mine) {
                var switching by remember { mutableStateOf(false) }
                var switchError by remember { mutableStateOf<String?>(null) }
                ToggleRow("Private group", group.isPrivate, enabled = !switching) { v ->
                    switching = true
                    switchError = null
                    scope.launch {
                        if (!container.setGroupPrivate(code, v)) switchError = "Couldn't change it. Check your connection."
                        switching = false
                    }
                }
                switchError?.let { Text(it, color = Sun) }
            }
            ShareCodeButton(group.code, group.name)
            var confirmLeave by remember { mutableStateOf(false) }
            SoftButton("Leave group", onClick = { confirmLeave = true })
            if (confirmLeave) {
                AlertDialog(
                    onDismissRequest = { confirmLeave = false },
                    title = { Text("Leave ${group.label}?") },
                    text = { Text("Your scores come off its boards. You can join again with the code.") },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmLeave = false
                            scope.launch {
                                container.leaveGroup(code)
                                onBack()
                            }
                        }) { Text("Leave") }
                    },
                    dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Stay") } },
                )
            }
        }
        BigButton("Play on this group", { onPlay(code) })
        Text(
            "Runs you play here count for ${group.label} only. Play on the home screen counts for Global and This week.",
            color = PondLight,
        )

        var tab by rememberSaveable(code) { mutableIntStateOf(0) }
        PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent, contentColor = Color.White) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Top players", maxLines = 1) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("This week", maxLines = 1) })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Players", maxLines = 1) })
        }
        val now = rememberMinuteClock()
        val week = WeekId.of(now)
        val members by remember(code) { online.groups.observeMembers(code) }.collectAsState(initial = null)
        val boardFlow = remember(tab, code, week) {
            if (tab == 1) online.leaderboard.observeGroupWeekly(code, week) else online.leaderboard.observeGroup(code)
        }
        val board by boardFlow.collectAsState(initial = null)
        // A public group shows where each player stands on the world boards.
        val uids = (members.orEmpty().map { it.uid } + board?.top.orEmpty().map { it.uid }).distinct()
        val standings = rememberStandings(online, uids, enabled = !group.isPrivate, week = week)
        fun standingOf(uid: String): String? = if (group.isPrivate) null else standingText(standings[uid])

        when (tab) {
            0 -> BoardList(board) { standingOf(it.uid) }
            1 -> {
                WeekResetLine(group.label, now)
                BoardList(board) { standingOf(it.uid) }
            }
            else -> Players(
                members = members,
                myUid = online.auth.uid,
                standing = ::standingOf,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

@Composable
private fun Players(members: List<Member>?, myUid: String?, standing: (String) -> String?, modifier: Modifier) {
    when {
        members == null -> Text("Loading players…", color = PondLight)
        members.isEmpty() -> Panel { Text("No players to show yet.", color = Color.White) }
        else -> LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(members, key = { it.uid }) { m ->
                val isMe = m.uid == myUid
                Column(
                    Modifier
                        .fillMaxWidth()
                        .raised(if (isMe) Lily.copy(alpha = 0.3f) else Color.Black.copy(alpha = 0.22f), RoundedCornerShape(14.dp), depth = 3.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(m.nickname + if (isMe) " (you)" else "", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    standing(m.uid)?.let { Text(it, color = Sun, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

/** World ranks of [uids], fetched once each per week. Nothing when [enabled] is false. */
@Composable
private fun rememberStandings(online: Online, uids: List<String>, enabled: Boolean, week: Long): Map<String, WorldStanding> {
    val standings = remember(week) { mutableStateMapOf<String, WorldStanding>() }
    LaunchedEffect(uids, enabled, week) {
        if (!enabled) return@LaunchedEffect
        val missing = uids.filter { it !in standings }
        coroutineScope {
            missing.map { uid -> async { uid to online.leaderboard.worldStanding(uid, week) } }.awaitAll()
        }.forEach { (uid, s) -> standings[uid] = s }
    }
    return standings
}

private fun standingText(s: WorldStanding?): String? = when {
    s == null -> null
    s.global == null && s.week == null -> "Not on the world boards yet"
    else -> listOfNotNull(s.global?.let { "#$it worldwide" }, s.week?.let { "#$it this week" }).joinToString(" · ")
}
