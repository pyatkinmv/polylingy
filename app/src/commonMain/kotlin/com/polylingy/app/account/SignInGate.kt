package com.polylingy.app.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.polylingy.app.ui.AppLogo
import com.polylingy.app.ui.Look
import com.polylingy.client.SyncResult

/**
 * The screen shown instead of the app while nobody is signed in (docs/server-and-sync.md, D38; docs/i4-design-decisions.md, round 6): the
 * app works only with an account. A fresh computer gets the short welcome (MA1). A computer whose session ended on another device keeps
 * its data and asks to sign in again as the same account, so what was not sent gets saved (MR2).
 */
@Composable
fun SignInGate(controller: AccountController) {
    val state by controller.state.collectAsState()
    var googleNote by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var confirmDiscard by remember { mutableStateOf(false) }
    val previous = state.previousEmail
    Column(Modifier.fillMaxSize().background(Look.Paper)) {
        Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppLogo(30.dp)
            Text("Polylingy", color = Look.Green, fontWeight = FontWeight.Bold, fontSize = 19.sp)
        }
        HorizontalDivider(color = Look.Line)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 460.dp).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AppLogo(96.dp)
                if (previous == null) {
                    Text("Welcome to Polylingy", fontSize = 32.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Text("Sign in to start. Your courses and progress are kept in your account.", color = Look.Muted, textAlign = TextAlign.Center)
                } else {
                    Text("Sign in again", fontSize = 32.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    SelectionContainer {
                        Text(
                            "You were signed out on another device. " +
                                if (state.unsent > 0) "${answerCount(state.unsent)} on this computer ${if (state.unsent == 1) "is" else "are"} not saved to your account yet. Sign in as $previous and they will be saved."
                                else "Sign in as $previous to continue.",
                            color = Look.Muted, textAlign = TextAlign.Center,
                        )
                    }
                }
                if (state.waitingForGoogle) {
                    Text("Finish signing in in your browser…", color = Look.Muted, fontSize = 14.sp)
                    OutlinedButton(onClick = controller::cancelGoogle) { Text("Cancel") }
                } else {
                    Button(
                        onClick = { if (controller.googleAvailable) controller.signInGoogle() else googleNote = true },
                        enabled = !state.busy, colors = Look.buttonColors(),
                    ) { Text(if (state.busy) "Signing in…" else "Continue with Google") }
                    if (googleNote) Text("Signing in with Google isn't set up yet.", color = Look.Muted, fontSize = 13.sp)
                }
                // Only when asked for (`-Dpolylingy.devSignIn=true`): an address the development server accepts.
                if (LocalDevSignIn.current) {
                    HorizontalDivider(color = Look.Line)
                    Text("Test sign-in (development server)", color = Look.Faint, fontSize = 12.sp)
                    OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Email") })
                    OutlinedButton(onClick = { controller.signInDev(email) }, enabled = email.contains('@') && !state.busy) { Text("Sign in") }
                }
                state.signInError?.let { Text(it, color = Look.Wrong, fontSize = 13.sp, textAlign = TextAlign.Center) }
                if (previous != null && state.unsent > 0) TextButton(onClick = { confirmDiscard = true }) {
                    Text("Discard these answers and start over", color = Look.Wrong, fontSize = 13.sp)
                }
            }
        }
    }
    if (confirmDiscard) AlertDialog(
        onDismissRequest = { confirmDiscard = false },
        title = { Text("Delete ${answerCount(state.unsent)}?") },
        text = { Text("They were never saved to your account and cannot be brought back. This computer will be cleared.") },
        confirmButton = { TextButton(onClick = { confirmDiscard = false; controller.discardLocalData() }) { Text("Delete them", color = Look.Wrong) } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Cancel") } },
    )
    state.otherAccount?.let { other ->
        AlertDialog(
            onDismissRequest = controller::signInAsPrevious,
            title = { Text("These answers belong to ${other.previousEmail}") },
            text = {
                Text(
                    "${answerCount(other.unsent)} on this computer ${if (other.unsent == 1) "was" else "were"} never sent. You signed in as somebody else, so they cannot go to that account.",
                )
            },
            confirmButton = { Button(onClick = controller::signInAsPrevious, colors = Look.buttonColors()) { Text("Sign in as ${other.previousEmail} instead") } },
            dismissButton = { TextButton(onClick = controller::discardAndContinue) { Text("Discard them", color = Look.Wrong) } },
        )
    }
}

/** The questions and the waiting of signing out (round 6: MB0, MB1, MB3); shown over the app by [com.polylingy.app.App]. */
@Composable
fun SignOutDialogs(controller: AccountController) {
    val state by controller.state.collectAsState()
    val email = state.session?.email ?: return
    when (val stage = state.signOut ?: return) {
        is SignOutStage.Confirm -> AlertDialog(
            onDismissRequest = controller::cancelSignOut,
            title = { Text(if (stage.everywhere) "Sign out everywhere?" else "Sign out of $email?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.unsent == 0 && state.problem == null) Text("Everything is saved to your account.", color = Look.Green, fontWeight = FontWeight.Medium)
                    else Text("${answerCount(state.unsent)} will be saved to your account first.", color = Look.Warn, fontWeight = FontWeight.Medium)
                    Text(
                        if (stage.everywhere) "Every device will be asked to sign in again. This computer will be cleared; sign in again and your courses and progress come back."
                        else "This computer will be cleared. Sign in again and your courses and progress come back.",
                        color = Look.Muted, fontSize = 14.sp,
                    )
                }
            },
            confirmButton = { Button(onClick = controller::confirmSignOut, colors = Look.buttonColors()) { Text(if (stage.everywhere) "Sign out everywhere" else "Sign out") } },
            dismissButton = { TextButton(onClick = controller::cancelSignOut) { Text("Cancel") } },
        )
        is SignOutStage.Saving -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Saving your answers…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("You will be signed out when they are all in your account.", color = Look.Muted, fontSize = 14.sp)
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Look.Green)
                }
            },
            confirmButton = {},
        )
        is SignOutStage.Blocked -> AlertDialog(
            onDismissRequest = controller::cancelSignOut,
            title = { Text("Can't sign out yet") },
            text = {
                Text(
                    (if (stage.unsent > 0) "${answerCount(stage.unsent)} not in your account yet. " else "") +
                        when (val r = stage.reason) {
                            is SyncResult.Offline -> "The app can't reach the server."
                            is SyncResult.ClockOff -> "The clock on this computer is ${r.skew.inWholeMinutes} minutes off."
                            SyncResult.NeedsAppUpdate -> "This version of the app is too old for the server."
                            is SyncResult.Failed -> r.reason
                            else -> "Saving did not finish."
                        } + " Sign out works once they are saved: try again when the connection is back.",
                )
            },
            confirmButton = { Button(onClick = controller::confirmSignOutAgain, colors = Look.buttonColors()) { Text("Try again") } },
            dismissButton = { TextButton(onClick = controller::cancelSignOut) { Text("Close") } },
        )
    }
}
