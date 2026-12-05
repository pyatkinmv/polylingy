package com.polylingy.client

import com.polylingy.core.sync.SyncEngine
import com.polylingy.core.sync.SyncOutcome
import com.polylingy.core.sync.SyncServer
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid

private val log = KotlinLogging.logger {}

/** The server answered, but with something this client can't use (an error status that is not one of the agreed ones). */
class SyncHttpException(val status: Int, message: String) : RuntimeException(message)

/** A signed-in learner on this device: the server's session [token] and who it is. */
data class AccountSession(val userId: String, val token: String, val email: String)

/** One device (session) of the learner, for the list of devices. */
data class DeviceSession(val id: String, val name: String, val lastUsedAt: Instant, val current: Boolean)

/** Why the account's server couldn't be used. */
class AccountException(val unreachable: Boolean, message: String) : RuntimeException(message)

/** The server's sign-in and sessions (not the sync itself). Implemented over HTTP on desktops. */
interface AccountApi {
    /** Signs in without Google; only a server started for development accepts it. */
    fun signInDev(email: String, deviceId: Uuid, deviceName: String): AccountSession

    /** Signs in with the ID token Google gave this app (D35); the server checks it and answers with its own session. */
    fun signInWithGoogle(idToken: String, deviceId: Uuid, deviceName: String): AccountSession = throw AccountException(false, "Signing in with Google isn't available")
    fun devices(token: String): List<DeviceSession>
    fun revoke(token: String, sessionId: String)
    fun signOutEverywhere(token: String)
}

/**
 * Brings the person through Google's sign-in and returns the ID token (blocking; the app runs it off the screen's thread and may
 * interrupt it when the person cancels). Throws [AccountException] when Google refuses or doesn't answer.
 */
fun interface GoogleSignIn {
    fun idToken(): String
}

/** The e-mail in an ID token, for showing who signed in; the server is the one that checks the token. Empty when it has none. */
fun idTokenEmail(idToken: String): String = runCatching {
    val payload = idToken.split('.')[1]
    val json = kotlin.io.encoding.Base64.UrlSafe.withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT_OPTIONAL).decode(payload).decodeToString()
    kotlinx.serialization.json.Json.parseToJsonElement(json).let { it as kotlinx.serialization.json.JsonObject }["email"]
        ?.let { it as? kotlinx.serialization.json.JsonPrimitive }?.content.orEmpty()
}.getOrDefault("")

/** The app run without a server: every call says so. */
object NoAccountApi : AccountApi {
    private fun nope(): Nothing = throw AccountException(unreachable = true, "The server address isn't set")
    override fun signInDev(email: String, deviceId: Uuid, deviceName: String) = nope()
    override fun devices(token: String) = nope()
    override fun revoke(token: String, sessionId: String) = nope()
    override fun signOutEverywhere(token: String) = nope()
}

/** How a sync ended, for the person: something to show. */
sealed interface SyncResult {
    /**
     * Everything is up to date at [at]; [installed] courses were added from the library, [needUpdate] want a newer app. For the person:
     * the names of the courses added ([addedNames]) and taken off here because they were taken off on another device ([removedNames]),
     * and how many answers came from other devices ([pulled]).
     */
    data class Synced(
        val at: Instant, val installed: Int, val needUpdate: Int,
        val addedNames: List<String> = emptyList(), val removedNames: List<String> = emptyList(), val pulled: Int = 0,
    ) : SyncResult {
        /** Whether a sync changed anything the person would want to hear about. */
        val changedSomething get() = installed > 0 || needUpdate > 0 || removedNames.isNotEmpty() || pulled > 0
    }

    /** The clock of this computer is [skew] off the server's: nothing was sent. */
    data class ClockOff(val skew: Duration) : SyncResult

    /** The server speaks other versions of the protocol: the app must be updated. */
    data object NeedsAppUpdate : SyncResult

    /** No connection or the server is down; answers stay on this device and go later. */
    data class Offline(val reason: String) : SyncResult

    /** The server doesn't know this session any more (signed out elsewhere); the data stays here. */
    data object SignedOutElsewhere : SyncResult

    data class Failed(val reason: String) : SyncResult
}

/**
 * The learner's account on this device (docs/i4-design-decisions.md): signing in and out, the session kept in the installation's
 * settings, and syncing. Calls block; the app runs them off the screen's thread. Signing out leaves every course and answer here (D19);
 * signing in as another person first forgets what tied the device to the previous one.
 */
class Account(
    private val storage: LocalStorage,
    private val api: AccountApi,
    private val serverFor: (token: String) -> SyncServer,
    private val engineFor: (SyncServer) -> SyncEngine,
    private val clock: () -> Instant,
    private val deviceName: String = "This computer",
) {
    /** Who is signed in, or null. */
    fun current(): AccountSession? {
        val token = storage.setting(TOKEN) ?: return null
        return AccountSession(storage.setting(USER) ?: "", token, storage.setting(EMAIL) ?: "")
    }

    /** When the last sync of this account ended well, or null. */
    fun lastSynced(): Instant? = storage.setting(LAST_SYNC)?.let { runCatching { Instant.parse(it) }.getOrNull() }

    /** Signs in and syncs for the first time (the journals are merged, D19). Throws [AccountException] when the sign-in fails. */
    fun signInDev(email: String): SyncResult = signedIn(api.signInDev(email.trim(), storage.deviceId, deviceName))

    /** The same with the ID token of Google's sign-in. */
    fun signInGoogle(idToken: String): SyncResult = signedIn(api.signInWithGoogle(idToken, storage.deviceId, deviceName))

    private fun signedIn(session: AccountSession): SyncResult {
        val previous = storage.setting(USER)
        if (previous != null && previous != session.userId) {
            log.info { "Another person signs in on this device: forgetting what tied it to the previous account" }
            storage.forgetAccount()
        }
        storage.saveSetting(USER, session.userId)
        storage.saveSetting(EMAIL, session.email)
        storage.saveSetting(TOKEN, session.token)
        return run { it.signIn() }
    }

    /** A regular sync; [SyncResult.Failed] when nobody is signed in. */
    fun sync(): SyncResult = run { it.sync() }

    private fun run(action: (SyncEngine) -> SyncOutcome): SyncResult {
        val token = storage.setting(TOKEN) ?: return SyncResult.Failed("Not signed in")
        var server: SyncServer? = null
        return try {
            server = serverFor(token)
            val namesBefore = storage.courses.all().associate { it.id to it.name }
            when (val outcome = action(engineFor(server))) {
                is SyncOutcome.Done -> SyncResult.Synced(
                    clock(), outcome.installed.size, outcome.needUpdate.size,
                    addedNames = outcome.installed.mapNotNull { storage.courses.get(it)?.name },
                    removedNames = outcome.removed.mapNotNull { namesBefore[it] },
                    pulled = outcome.pulled,
                ).also { storage.saveSetting(LAST_SYNC, it.at.toString()) }
                is SyncOutcome.ClockOff -> SyncResult.ClockOff(outcome.skew)
                is SyncOutcome.Unsupported -> SyncResult.NeedsAppUpdate
            }
        } catch (e: SyncHttpException) {
            if (e.status == 401) {
                log.info { "The server no longer knows this session; signing out here, data stays" }
                signOutHere()
                SyncResult.SignedOutElsewhere
            } else SyncResult.Failed(e.message ?: "Server error")
        } catch (e: AccountException) {
            SyncResult.Offline(e.message ?: "No connection")
        } catch (e: Exception) {
            log.info(e) { "Sync did not finish" }
            SyncResult.Offline(e.message ?: e::class.simpleName ?: "No connection")
        } finally {
            (server as? AutoCloseable)?.close()
        }
    }

    /** Signs out of this device only; courses and answers stay (D19). The server is told if it can be reached. */
    fun signOut() {
        val token = storage.setting(TOKEN)
        if (token != null) runCatching { api.devices(token).firstOrNull { it.current }?.let { api.revoke(token, it.id) } }
        signOutHere()
    }

    private fun signOutHere() = storage.clearSetting(TOKEN)

    fun devices(): List<DeviceSession> = api.devices(requireNotNull(storage.setting(TOKEN)) { "Not signed in" })

    fun revokeDevice(id: String) = api.revoke(requireNotNull(storage.setting(TOKEN)) { "Not signed in" }, id)

    /** Ends every session of the learner, this one too. */
    fun signOutEverywhere() {
        api.signOutEverywhere(requireNotNull(storage.setting(TOKEN)) { "Not signed in" })
        signOutHere()
    }

    private companion object {
        const val TOKEN = "account_token"
        const val USER = "account_user_id"
        const val EMAIL = "account_email"
        const val LAST_SYNC = "account_last_sync"
    }
}
