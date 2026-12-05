package com.polylingy.app.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.polylingy.app.ui.Look
import com.polylingy.client.SyncResult
import kotlinx.coroutines.delay

/** How long a notice stays before it goes by itself. */
private const val NOTICE_MILLIS = 12_000L

/** What a sync that changed something says, line by line. */
internal fun syncNoticeLines(sync: SyncResult.Synced): List<String> = buildList {
    for (name in sync.addedNames) add("“$name” was added from your library.")
    val unnamed = sync.installed - sync.addedNames.size
    if (unnamed > 0) add(if (unnamed == 1) "1 course was added from your library." else "$unnamed courses were added from your library.")
    for (name in sync.removedNames) add("“$name” was removed here: you took it off on another device.")
    if (sync.needUpdate > 0) add(if (sync.needUpdate == 1) "1 course needs a newer version of the app." else "${sync.needUpdate} courses need a newer version of the app.")
    if (sync.pulled > 0) add(if (sync.pulled == 1) "1 answer came from your other devices." else "${sync.pulled} answers came from your other devices.")
}

/** A small message at the bottom of the window when a sync brought something: courses added or removed, answers from other devices. */
@Composable
fun SyncNotice(controller: AccountController, modifier: Modifier = Modifier) {
    val state by controller.state.collectAsState()
    val notice = state.notice ?: return
    LaunchedEffect(notice) {
        delay(NOTICE_MILLIS)
        controller.dismissNotice()
    }
    Row(
        modifier.padding(16.dp).widthIn(max = 520.dp).background(Look.Card, RoundedCornerShape(12.dp)).border(1.dp, Look.Line, RoundedCornerShape(12.dp)).padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Synced", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            for (line in syncNoticeLines(notice)) Text(line, color = Look.Muted, fontSize = 13.sp)
        }
        TextButton(onClick = controller::dismissNotice) { Text("OK") }
    }
}
