package app.apogeehabits.android.data

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await

/**
 * Optional "Sign in with Google". Habits stay on the phone either way; signing in lets the app keep
 * a backup in the person's own Google Drive and bring it back on a new phone.
 * Firebase is only used to sign in (no habit data is stored there).
 */
object Auth {
    data class Account(val uid: String, val name: String, val email: String, val photo: String?)

    private val _account = MutableStateFlow<Account?>(null)
    val account: StateFlow<Account?> = _account
    private var listening = false

    /** False in a build without google-services.json: the app then works fully, just without sign-in. */
    fun available(context: Context): Boolean = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    fun load(context: Context) {
        if (listening || !available(context)) return
        listening = true
        Firebase.auth.addAuthStateListener { a -> _account.value = a.currentUser?.toAccount() }
        _account.value = Firebase.auth.currentUser?.toAccount()
    }

    private fun FirebaseUser.toAccount() = Account(
        uid, displayName.orEmpty().ifBlank { email.orEmpty().substringBefore('@') }, email.orEmpty(), photoUrl?.toString(),
    )

    val email: String? get() = _account.value?.email?.takeIf { it.isNotBlank() }

    private suspend fun googleCredential(activity: Activity, autoSelect: Boolean): AuthCredential {
        // default_web_client_id is generated from google-services.json by the Google Services plugin
        val res = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
        if (res == 0) error("Sign-in isn't set up in this build")
        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(activity.getString(res))
            .setAutoSelectEnabled(autoSelect)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            error("Unexpected sign-in response")
        }
        val google = GoogleIdTokenCredential.createFrom(credential.data)
        return GoogleAuthProvider.getCredential(google.idToken, null)
    }

    suspend fun signIn(activity: Activity): Result<Account> = runCatching {
        if (!available(activity)) error("Sign-in isn't set up in this build")
        load(activity)
        val user = Firebase.auth.signInWithCredential(googleCredential(activity, autoSelect = false)).await().user
            ?: error("Sign-in failed")
        user.toAccount().also { _account.value = it }
    }

    /** True when the person simply closed the account picker; nothing to report. */
    fun cancelled(t: Throwable): Boolean = t is GetCredentialCancellationException

    /** A friendly message plus a short code, so a screenshot tells the developer what went wrong. */
    fun describeFailure(t: Throwable): Pair<String, String> {
        val number = Regex("""\[(\d+)]""").find(t.message ?: "")?.groupValues?.get(1)
        val generic = "Couldn’t sign in. Check your connection and try again."
        val (msg, code) = when (t) {
            is NoCredentialException ->
                "No Google account found on this phone. Add one in your phone’s Settings, then try again." to "no-account"
            is GetCredentialException ->
                generic to t.type.substringAfterLast('.').removePrefix("TYPE_").lowercase().ifBlank { "credential" }
            is FirebaseNetworkException -> "No internet connection. Check it and try again." to "network"
            is FirebaseAuthException -> generic to t.errorCode.lowercase()
            is IllegalStateException -> (t.message ?: generic) to "setup"
            else -> generic to "other"
        }
        return msg to (if (number != null) "$code-$number" else code)
    }

    suspend fun signOut(activity: Activity) {
        if (available(activity)) Firebase.auth.signOut()
        _account.value = null
        runCatching { CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest()) }
    }

    /**
     * Deletes the app account (Google Play requires apps with sign-in to offer this) and the Drive backup.
     * Habits on this phone are left alone; the person can erase those separately in Settings.
     */
    suspend fun deleteAccount(activity: Activity): Result<Unit> = runCatching {
        val user = Firebase.auth.currentUser ?: error("Not signed in")
        // confirm the account first, so the backup can't be deleted from the wrong account
        user.reauthenticate(googleCredential(activity, autoSelect = false)).await()
        runCatching { DriveBackup.deleteBackup(activity) }
        user.delete().await()
        _account.value = null
        runCatching { CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest()) }
        Unit
    }
}
