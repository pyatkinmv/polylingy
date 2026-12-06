package com.polylingy.app.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.polylingy.app.ui.Look
import com.polylingy.client.DeviceSession
import com.polylingy.client.SyncResult
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** The account of the running app, for the avatar in the top bar; null where the screen has no account (tests of other screens). */
val LocalAccount = compositionLocalOf<AccountController?> { null }

/** Where "now" comes from, so that "2 min ago" can be tested. */
val LocalNow = compositionLocalOf<() -> Instant> { { kotlin.time.Clock.System.now() } }

/** Whether the guest panel also offers the sign-in without Google (for a development server started with `POLYLINGY_DEV_LOGIN=true`); off for the learner. */
val LocalDevSignIn = compositionLocalOf { false }

private val ProblemDot = Color(0xFFE08A2B)
private val OkDot = Color(0xFF5DB07E)

/** The avatar in the top bar (docs/i4-design-decisions.md, A1 and B1, C2): a dashed one for a guest, initials for a signed-in learner, a dot for the state of syncing. */
@Composable
fun AccountButton(controller: AccountController) {
    val state by controller.state.collectAsState()
    var open by remember { mutableStateOf(false) }
    var devices by remember { mutableStateOf(false) }
    LaunchedEffect(open) { if (open) controller.refresh() }
    Box {
        val session = state.session
        Box(
            Modifier.size(34.dp)
                .semantics { contentDescription = if (session == null) "Account: not signed in" else "Account: ${session.email}" }
                .clip(CircleShape)
                .then(if (session == null) Modifier.border(BorderStroke(1.5.dp, Look.Rule), CircleShape) else Modifier.background(Look.Green, CircleShape))
                .clickable { open = true },
            contentAlignment = Alignment.Center,
        ) {
            if (session == null) Canvas(Modifier.size(18.dp)) {
                val stroke = Stroke(1.6.dp.toPx())
                drawCircle(Look.Muted, radius = size.width * 0.2f, center = Offset(size.width / 2, size.height * 0.32f), style = stroke)
                drawArc(Look.Muted, 200f, 140f, false, Offset(size.width * 0.12f, size.height * 0.6f), Size(size.width * 0.76f, size.height * 0.7f), style = stroke)
            }
            else Text(initialsOf(session.email), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        if (session != null) Box(
            Modifier.align(Alignment.BottomEnd).size(12.dp).background(Look.Paper, CircleShape).padding(2.dp)
                .background(if (state.problem != null) ProblemDot else OkDot, CircleShape),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false; controller.dismissSignInError() }, containerColor = Look.Card, shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.width(320.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (session == null) GuestPanel(controller, state, onSignedIn = { open = false })
                else SignedInPanel(controller, state, onDevices = { open = false; devices = true }, onSignOut = { open = false; controller.askSignOut() })
            }
        }
    }
    if (devices) DevicesDialog(controller, onClose = { devices = false })
}

private fun initialsOf(email: String) = email.substringBefore('@').take(2).uppercase().ifEmpty { "?" }

@Composable
private fun GuestPanel(controller: AccountController, state: AccountState, onSignedIn: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var googleNote by remember { mutableStateOf(false) }
    Text("Keep your progress on every device", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    Text(
        "Without an account everything works here, offline. Sign in and your answers, courses and settings follow you to your other devices.",
        color = Look.Muted, fontSize = 13.sp,
    )
    if (state.waitingForGoogle) {
        Text("Finish signing in in your browser…", color = Look.Muted, fontSize = 13.sp)
        OutlinedButton(onClick = controller::cancelGoogle, Modifier.fillMaxWidth()) { Text("Cancel") }
    } else {
        Button(
            onClick = { if (controller.googleAvailable) controller.signInGoogle(onSignedIn) else googleNote = true },
            Modifier.fillMaxWidth(), enabled = !state.busy, colors = Look.buttonColors(),
        ) { Text("Continue with Google") }
        if (googleNote) Text("Signing in with Google isn't set up yet.", color = Look.Muted, fontSize = 13.sp)
    }
    // Only when asked for (`-Dpolylingy.devSignIn=true`): an address the development server accepts.
    if (LocalDevSignIn.current) {
        HorizontalDivider(color = Look.Line)
        Text("Test sign-in (development server)", color = Look.Faint, fontSize = 12.sp)
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Email") })
        OutlinedButton(onClick = { controller.signInDev(email, onSignedIn) }, enabled = email.contains('@') && !state.busy) {
            Text(if (state.busy) "Signing in…" else "Sign in")
        }
    }
    state.signInError?.let { Text(it, color = Look.Wrong, fontSize = 13.sp) }
    if (state.problem == SyncResult.SignedOutElsewhere) {
        Text("You were signed out on another device. Your data is safe here. Sign in again to keep syncing.", color = Look.Warn, fontSize = 13.sp)
    }
}

@Composable
private fun SignedInPanel(controller: AccountController, state: AccountState, onDevices: () -> Unit, onSignOut: () -> Unit) {
    val session = state.session ?: return
    Text(session.email, fontWeight = FontWeight.SemiBold)
    HorizontalDivider(color = Look.Line)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).background(if (state.problem != null) ProblemDot else OkDot, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(statusTitle(state, LocalNow.current()), fontWeight = FontWeight.Medium, fontSize = 14.sp)
            problemText(state.problem)?.let { Text(it, color = Look.Muted, fontSize = 13.sp) }
        }
        TextButton(onClick = controller::syncNow, enabled = !state.busy) { Text(if (state.busy) "Syncing…" else if (state.problem != null) "Retry" else "Sync now") }
    }
    HorizontalDivider(color = Look.Line)
    Row(Modifier.fillMaxWidth().clickable(onClick = onDevices).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Devices", Modifier.weight(1f))
        Text("›", color = Look.Faint)
    }
    HorizontalDivider(color = Look.Line)
    // Signing out saves the answers first; while that cannot work the row is off, and says why (round 6, MB3).
    val blocked = state.unsent > 0 && state.problem != null
    if (blocked) {
        Text("Sign out", Modifier.fillMaxWidth().padding(vertical = 6.dp), color = Look.Faint)
        Text(
            "${answers(state.unsent)} not in your account yet. Sign out is off until they are sent; it turns on by itself when the connection is back.",
            color = Look.Muted, fontSize = 13.sp,
        )
    } else Text("Sign out", Modifier.fillMaxWidth().clickable(onClick = onSignOut).padding(vertical = 6.dp), color = Look.Wrong)
}

internal fun answerCount(n: Int) = if (n == 1) "1 answer" else "$n answers"

internal fun answers(n: Int) = answerCount(n) + if (n == 1) " is" else " are"

internal fun statusTitle(state: AccountState, now: Instant): String = when {
    state.problem != null -> when (state.problem) {
        is SyncResult.ClockOff -> "Can't sync"
        SyncResult.NeedsAppUpdate -> "Can't sync"
        is SyncResult.Offline -> "Can't reach the server"
        else -> "Can't sync"
    }
    state.lastSynced == null -> "Not synced yet"
    else -> "Synced " + ago(now - state.lastSynced)
}

internal fun problemText(problem: SyncResult?): String? = when (problem) {
    null, is SyncResult.Synced -> null
    is SyncResult.ClockOff -> "The clock on this computer is ${problem.skew.inWholeMinutes} minutes off. Fix the time and it will sync by itself."
    SyncResult.NeedsAppUpdate -> "This version of the app is too old for the server. Update the app."
    is SyncResult.Offline -> "Answers are saved here and will sync when the connection is back."
    SyncResult.SignedOutElsewhere -> "You were signed out on another device. Sign in again."
    is SyncResult.Failed -> problem.reason
    is SyncResult.OtherAccount -> null
}

private fun ago(since: kotlin.time.Duration): String = when {
    since < 1.minutes -> "just now"
    since.inWholeMinutes < 60 -> "${since.inWholeMinutes} min ago"
    since.inWholeHours < 24 -> "${since.inWholeHours} h ago"
    else -> "${since.inWholeDays} d ago"
}

@Composable
private fun DevicesDialog(controller: AccountController, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<DeviceSession>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    val now = LocalNow.current()
    suspend fun load() {
        controller.devices().onSuccess { devices = it; error = null }.onFailure { error = it.message ?: "Can't load the devices" }
    }
    LaunchedEffect(Unit) { load() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Devices") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Signed in on these devices. Sign out one you no longer use or have lost.", color = Look.Muted, fontSize = 13.sp)
                error?.let { Text(it, color = Look.Wrong) }
                for (d in devices.orEmpty()) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.name, fontWeight = FontWeight.Medium)
                        Text(if (d.current) "active now" else ago(now - d.lastUsedAt), color = Look.Muted, fontSize = 13.sp)
                    }
                    if (d.current) Text("This device", color = Look.Green, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    else TextButton(onClick = { scope.launch { controller.revokeDevice(d.id); load() } }) { Text("Sign out", color = Look.Wrong) }
                }
                if (confirmAll) Text("Every device, this one too, will be signed out. Your answers here are saved first, then this computer is cleared.", color = Look.Wrong, fontSize = 13.sp)
            }
        },
        confirmButton = {
            if (!confirmAll) OutlinedButton(onClick = { confirmAll = true }) { Text("Sign out everywhere", color = Look.Wrong) }
            else Button(onClick = { onClose(); controller.askSignOut(everywhere = true) }) { Text("Yes, sign out everywhere") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}
