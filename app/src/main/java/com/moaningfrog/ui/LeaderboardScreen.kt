package com.moaningfrog.ui

import androidx.compose.ui.text.style.TextAlign
import com.moaningfrog.data.remote.WeekId
import kotlinx.coroutines.delay
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moaningfrog.Online
import com.moaningfrog.data.Settings
import com.moaningfrog.data.remote.Board
import com.moaningfrog.data.remote.LeaderboardEntry
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.raised
import com.moaningfrog.ui.components.ScreenScaffold
import com.moaningfrog.ui.components.SkinIcon
import com.moaningfrog.game.Skin

@Composable
fun LeaderboardScreen(online: Online?, settings: Settings, onBack: () -> Unit) {
    ScreenScaffold(title = "Leaderboard", onBack = onBack) {
        if (online == null) {
            Panel {
                Text("The online leaderboard isn't set up yet.", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text("Your best on this phone: ${settings.highScore} obstacles.", color = Color.White)
                Text("See README: add app/google-services.json from Firebase and rebuild.", color = PondLight)
            }
            return@ScreenScaffold
        }
        // Tabs: 0 = this week, 1 = global (all-time). Group boards live on each group's page.
        var tab by rememberSaveable { mutableIntStateOf(0) }
        PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent, contentColor = Color.White) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("This week", maxLines = 1) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Global") })
        }
        val now = rememberMinuteClock()
        val week = WeekId.of(now)
        if (tab == 0) WeekResetLine("Everyone", now)
        val flow = remember(tab, week) {
            if (tab == 0) online.leaderboard.observeWeekly(week) else online.leaderboard.observeGlobal()
        }
        val board by flow.collectAsState(initial = null)
        BoardList(board)
    }
}

/** Ticks once a minute: the weekly reset countdown, and a new board when the week rolls over. */
@Composable
fun rememberMinuteClock(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
fun WeekResetLine(who: String, now: Long) {
    Text("$who · " + WeekId.resetsIn(now), color = PondLight, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
}

/** A board's top list, with my own row pinned below when I'm outside it. [extra]: an optional second line per player. */
@Composable
fun BoardList(board: Board?, extra: (LeaderboardEntry) -> String? = { null }) {
    when {
        board == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        board.error != null && board.top.isEmpty() -> Panel { Text(board.error, color = Sun) }
        board.top.isEmpty() -> Panel { Text("No scores yet. Be the first!", color = Color.White) }
        else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val me = board.me
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(board.top, key = { it.uid }) { EntryRow(it, isMe = it.uid == me?.uid, extra(it)) }
            }
            // Pin my own row when I'm outside the top list.
            if (me != null && board.top.none { it.uid == me.uid }) {
                Text("…", color = Color.White, modifier = Modifier.fillMaxWidth().padding(start = 12.dp))
                EntryRow(me, isMe = true, extra(me))
            }
        }
    }
}

@Composable
private fun EntryRow(entry: LeaderboardEntry, isMe: Boolean, extra: String?) {
    Row(
        Modifier
            .fillMaxWidth()
            .raised(if (isMe) Lily.copy(alpha = 0.3f) else Color.Black.copy(alpha = 0.22f), RoundedCornerShape(14.dp), depth = 3.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val medal = when (entry.rank) { 1 -> Sun; 2 -> Color(0xFFD8DEE4); 3 -> Color(0xFFE0A46B); else -> Color.White }
        Text(if (entry.rank > 0) "#${entry.rank}" else "–", color = medal, fontWeight = FontWeight.Black, modifier = Modifier.width(48.dp))
        SkinIcon(Skin.byId(entry.skin), 40.dp, Modifier.padding(end = 8.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.nickname + if (isMe) " (you)" else "", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Level ${entry.level}", color = PondLight, style = MaterialTheme.typography.bodyMedium)
            extra?.let { Text(it, color = Sun, style = MaterialTheme.typography.bodyMedium) }
        }
        Text("${entry.best}", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
    }
}
