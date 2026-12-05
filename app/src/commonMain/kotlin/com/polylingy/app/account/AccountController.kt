package com.polylingy.app.account

import com.polylingy.client.Account
import com.polylingy.client.AccountException
import com.polylingy.client.AccountSession
import com.polylingy.client.DeviceSession
import com.polylingy.client.GoogleSignIn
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
)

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

    private val flow = MutableStateFlow(AccountState(account.current(), account.lastSynced()))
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
        when (result) {
            is SyncResult.Synced -> it.copy(session = account.current(), lastSynced = result.at, problem = null, busy = false, notice = if (result.changedSomething) result else it.notice)
            SyncResult.SignedOutElsewhere -> it.copy(session = null, problem = result, busy = false)
            else -> it.copy(session = account.current(), problem = result, busy = false)
        }
    }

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

    fun signOut() {
        scope.launch {
            blocking { account.signOut() }
            flow.update { it.copy(session = null, problem = null, busy = false) }
        }
    }

    /** The devices of the learner, or the reason they can't be listed. */
    suspend fun devices(): Result<List<DeviceSession>> = blocking { runCatching { account.devices() } }

    suspend fun revokeDevice(id: String): Result<Unit> = blocking { runCatching { account.revokeDevice(id) } }

    suspend fun signOutEverywhere(): Result<Unit> = blocking { runCatching { account.signOutEverywhere() } }.also { result ->
        if (result.isSuccess) flow.update { it.copy(session = null, problem = null, busy = false) }
    }

    fun dismissNotice() = flow.update { it.copy(notice = null) }

    fun dismissSignInError() = flow.update { it.copy(signInError = null) }

    private companion object {
        val log = KotlinLogging.logger {}
    }
}
