package com.polylingy.app.account

import com.polylingy.client.Account
import com.polylingy.client.AccountException
import com.polylingy.client.AccountSession
import com.polylingy.client.DeviceSession
import com.polylingy.client.GoogleSignIn
import com.polylingy.client.SignOutResult
import com.polylingy.client.SyncResult
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** What the account looks like to the person right now. */
data class AccountState(
    val session: AccountSession? = null,
    val lastSynced: Instant? = null,
    /** True while a sign-in or a sync is under way. */
    val busy: Boolean = false,
    /** Something is wrong with syncing (the clock, no connection, an old app, signed out elsewhere); null when all is well. */
    val problem: SyncResult? = null,
    /** What the last sign-in attempt said when it failed. */
    val signInError: String? = null,
    /** What the last sync changed, for a short message on screen until the person closes it; null when nothing is waiting to be told. */
    val notice: SyncResult.Synced? = null,
    /** True while the person is in the browser, finishing Google's sign-in. */
    val waitingForGoogle: Boolean = false,
    /** Answers written here that the server does not have yet. */
    val unsent: Int = 0,
    /** The account whose data is on this computer while nobody is signed in (the session ended elsewhere), for the sign-in screen. */
    val previousEmail: String? = null,
    /** Where signing out is, or null when it is not under way. */
    val signOut: SignOutStage? = null,
    /** Somebody else signed in while the previous person's unsent answers are here: the sign-in screen asks what to do. */
    val otherAccount: SyncResult.OtherAccount? = null,
)

/** The steps of signing out (docs/i4-design-decisions.md, round 6): the question, the saving, and the answer when saving is not possible. */
sealed interface SignOutStage {
    /** Asking; [everywhere] ends the sessions of every device. */
    data class Confirm(val everywhere: Boolean = false) : SignOutStage
    data class Saving(val everywhere: Boolean = false) : SignOutStage

    /** Saving didn't work; nothing was cleared. */
    data class Blocked(val unsent: Int, val reason: SyncResult, val everywhere: Boolean = false) : SignOutStage
}

/**
 * The account for the screens: its state as a flow, and the actions run off the screen's thread. Nothing here decides what syncing
 * does; that is [Account] and the engine below it.
 */
class AccountController(
    private val account: Account,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val every: kotlin.time.Duration = 5.minutes,
    /** Google's sign-in, or null while the app has no Google client (then the button says it isn't set up). */
    private val google: GoogleSignIn? = null,
) {
    val googleAvailable: Boolean get() = google != null
    private var googleJob: Job? = null

    private val flow = MutableStateFlow(AccountState(account.current(), account.lastSynced(), unsent = account.unsent(), previousEmail = account.previousEmail()))
    val state: StateFlow<AccountState> = flow.asStateFlow()

    /** Syncs now and then every few minutes while somebody is signed in. Called once when the app starts. */
    fun start() {
        scope.launch {
            while (true) {
                if (flow.value.session != null && !flow.value.busy) sync()
                delay(every)
            }
        }
    }

    private suspend fun <T> blocking(block: () -> T): T = withContext(io) { block() }

    private fun apply(result: SyncResult) = flow.update {
        val base = it.copy(unsent = account.unsent(), previousEmail = account.previousEmail(), otherAccount = null)
        when (result) {
            is SyncResult.Synced -> base.copy(session = account.current(), lastSynced = result.at, problem = null, busy = false, notice = if (result.changedSomething) result else it.notice)
            SyncResult.SignedOutElsewhere -> base.copy(session = null, problem = result, busy = false, signOut = null)
            is SyncResult.OtherAccount -> base.copy(session = null, busy = false, otherAccount = result)
            else -> base.copy(session = account.current(), problem = result, busy = false)
        }
    }

    /** Counts what waits to be saved (the account menu does it when it opens). */
    fun refresh() = flow.update { it.copy(unsent = account.unsent()) }

    /** Signs in with the development address (Google comes later); [onDone] is told when it is over. */
    fun signInDev(email: String, onDone: () -> Unit = {}) {
        flow.update { it.copy(busy = true, signInError = null) }
        scope.launch {
            try {
                apply(blocking { account.signInDev(email) })
            } catch (e: AccountException) {
                flow.update { it.copy(busy = false, signInError = e.message) }
            } catch (e: Exception) {
                log.warn(e) { "Sign-in failed" }
                flow.update { it.copy(busy = false, signInError = e.message ?: "Sign-in failed") }
            }
            onDone()
        }
    }

    /** Signs in through Google's page in the browser; [cancelGoogle] ends the wait. [onDone] is told when it is over, well or not. */
    fun signInGoogle(onDone: () -> Unit = {}) {
        val source = google ?: return
        if (flow.value.busy) return
        flow.update { it.copy(busy = true, waitingForGoogle = true, signInError = null) }
        googleJob = scope.launch {
            var failed = false
            try {
                val token = withContext(io) { runInterruptible { source.idToken() } }
                flow.update { it.copy(waitingForGoogle = false) }
                apply(blocking { account.signInGoogle(token) })
            } catch (e: CancellationException) {
                flow.update { it.copy(busy = false, waitingForGoogle = false) }
                throw e
            } catch (e: AccountException) {
                failed = true
                flow.update { it.copy(busy = false, waitingForGoogle = false, signInError = e.message) }
            } catch (e: Exception) {
                failed = true
                log.warn(e) { "Google sign-in failed" }
                flow.update { it.copy(busy = false, waitingForGoogle = false, signInError = e.message ?: "Sign-in failed") }
            }
            if (!failed) onDone()
        }
    }

    /** The person gave up waiting for the browser. */
    fun cancelGoogle() { googleJob?.cancel() }

    /** A sync of the signed-in account; the result goes into [state]. */
    fun syncNow() {
        if (flow.value.session == null || flow.value.busy) return
        scope.launch { sync() }
    }

    private suspend fun sync() {
        flow.update { it.copy(busy = true) }
        apply(blocking { account.sync() })
    }

    /** The person asked to sign out: the question comes first. */
    fun askSignOut(everywhere: Boolean = false) = flow.update { it.copy(signOut = SignOutStage.Confirm(everywhere), unsent = account.unsent()) }

    fun cancelSignOut() = flow.update { it.copy(signOut = null) }

    /** Saves everything to the account, then signs out and clears this computer; when saving fails, tells so and clears nothing. */
    fun confirmSignOut() { runSignOut((flow.value.signOut as? SignOutStage.Confirm)?.everywhere ?: return) }

    /** "Try again" after saving failed. */
    fun confirmSignOutAgain() { runSignOut((flow.value.signOut as? SignOutStage.Blocked)?.everywhere ?: return) }

    private fun runSignOut(everywhere: Boolean) {
        flow.update { it.copy(signOut = SignOutStage.Saving(everywhere)) }
        scope.launch {
            val result = blocking { if (everywhere) account.signOutEverywhere() else account.signOut() }
            flow.update {
                val base = it.copy(unsent = account.unsent(), previousEmail = account.previousEmail())
                when (result) {
                    SignOutResult.Done -> base.copy(session = null, problem = null, busy = false, signOut = null, lastSynced = null, notice = null)
                    SignOutResult.SessionEnded -> base.copy(session = null, problem = SyncResult.SignedOutElsewhere, busy = false, signOut = null)
                    is SignOutResult.Blocked -> base.copy(signOut = SignOutStage.Blocked(result.unsent, result.reason, everywhere), problem = result.reason.takeUnless { r -> r is SyncResult.Synced })
                }
            }
        }
    }

    /** Signing in on a computer that holds another person's unsent answers: delete them and continue with the new account. */
    fun discardAndContinue() {
        flow.update { it.copy(busy = true, otherAccount = null) }
        scope.launch { apply(blocking { account.discardAndContinue() }) }
    }

    /** Signing in on a computer that holds another person's unsent answers: go back, to sign in as that person. */
    fun signInAsPrevious() {
        scope.launch { blocking { account.signInAgainAsPrevious() } }
        flow.update { it.copy(otherAccount = null) }
    }

    /** The sign-in screen's "start over": delete what this computer holds of an account whose session ended. */
    fun discardLocalData() {
        scope.launch {
            blocking { account.discardLocalData() }
            flow.update { it.copy(unsent = account.unsent(), previousEmail = account.previousEmail(), problem = null) }
        }
    }

    /** The devices of the learner, or the reason they can't be listed. */
    suspend fun devices(): Result<List<DeviceSession>> = blocking { runCatching { account.devices() } }

    suspend fun revokeDevice(id: String): Result<Unit> = blocking { runCatching { account.revokeDevice(id) } }

    fun dismissNotice() = flow.update { it.copy(notice = null) }

    fun dismissSignInError() = flow.update { it.copy(signInError = null) }

    private companion object {
        val log = KotlinLogging.logger {}
    }
}
