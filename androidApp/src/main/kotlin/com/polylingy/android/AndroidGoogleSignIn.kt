package com.polylingy.android

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.polylingy.client.AccountException
import com.polylingy.client.GoogleSignIn
import kotlinx.coroutines.runBlocking
import java.lang.ref.WeakReference

/**
 * "Sign in with Google" through Android's Credential Manager: the system's own sheet with the accounts of the phone, then an ID token for
 * [webClientId] (the client the server checks). Credential Manager needs a visible screen, so the app tells this class which one is in front.
 */
class AndroidGoogleSignIn(application: Application, private val webClientId: String) : GoogleSignIn {
    @Volatile private var front = WeakReference<Activity>(null)

    init {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) { front = WeakReference(activity) }
            override fun onActivityPaused(activity: Activity) { if (front.get() === activity) front = WeakReference(null) }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    override fun idToken(): String {
        val activity = front.get() ?: throw AccountException(unreachable = false, "The app isn't in front")
        val request = GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build()).build()
        val result = try {
            runBlocking { CredentialManager.create(activity).getCredential(activity, request) }
        } catch (e: GetCredentialCancellationException) {
            throw AccountException(unreachable = false, "Sign-in was cancelled")
        } catch (e: NoCredentialException) {
            throw AccountException(unreachable = false, "There is no Google account on this phone")
        } catch (e: GetCredentialException) {
            throw AccountException(unreachable = false, e.message ?: "Google refused to sign in")
        }
        return GoogleIdTokenCredential.createFrom(result.credential.data).idToken
    }
}
