package com.canonly.app.data.sync

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.canonly.app.R
import com.canonly.app.util.CanonlyLogger
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed interface GoogleAuthResult {
    data class Success(val user: AuthUser) : GoogleAuthResult
    data object Cancelled : GoogleAuthResult
    data class Error(val message: String) : GoogleAuthResult
}

sealed interface DeleteAccountResult {
    data object Success : DeleteAccountResult
    data object Cancelled : DeleteAccountResult
    data class Error(val message: String) : DeleteAccountResult
}

/**
 * Google reports some setup problems (such as a missing app fingerprint) as if the user had
 * cancelled, with a code like "[16] Account reauth failed". Those must not fail silently.
 * Returns null when the user really closed the sign-in window.
 */
internal fun signInSetupErrorMessage(rawMessage: String?): String? {
    val code = Regex("""\[(\d+)]""").find(rawMessage.orEmpty())?.groupValues?.get(1) ?: return null
    return "Google sign-in is not set up correctly for this build (code $code)."
}

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun FirebaseUser.toAuthUser(): AuthUser = AuthUser(
    uid = uid,
    email = email,
    displayName = displayName
)

class AuthRepository(
    appContext: Context,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private val context = appContext.applicationContext
    private val credentialManager = CredentialManager.create(context)

    private val _authUser = MutableStateFlow(auth.currentUser?.toAuthUser())
    val authUser: StateFlow<AuthUser?> = _authUser.asStateFlow()

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        _authUser.value = firebaseAuth.currentUser?.toAuthUser()
    }

    init {
        auth.addAuthStateListener(authStateListener)
    }

    fun currentUid(): String? = auth.currentUser?.uid

    suspend fun signInWithGoogle(activityContext: Context): GoogleAuthResult {
        val tokenResult = requestGoogleIdToken(activityContext)
        return when (tokenResult) {
            is TokenResult.Success -> {
                try {
                    val credential = GoogleAuthProvider.getCredential(tokenResult.idToken, null)
                    val result = auth.signInWithCredential(credential).await()
                    val firebaseUser = result.user
                        ?: return GoogleAuthResult.Error("Sign-in succeeded without a Firebase user.")
                    val user = firebaseUser.toAuthUser()
                    _authUser.value = user
                    GoogleAuthResult.Success(user)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    CanonlyLogger.e(TAG, "Firebase credential sign-in failed", e)
                    GoogleAuthResult.Error(e.localizedMessage ?: "Sign-in failed")
                }
            }
            TokenResult.Cancelled -> GoogleAuthResult.Cancelled
            is TokenResult.Error -> GoogleAuthResult.Error(tokenResult.message)
        }
    }

    suspend fun signOut(
        onBeforeSignOut: suspend () -> Unit,
        onClearLocalData: suspend (String?) -> Unit
    ) {
        val uid = auth.currentUser?.uid
        withContext(NonCancellable) {
            onBeforeSignOut()
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                CanonlyLogger.w(TAG, "Failed to clear credential state: ${e.message}")
            }
            auth.signOut()
            _authUser.value = null
            onClearLocalData(uid)
        }
    }

    suspend fun deleteAccount(
        activityContext: Context,
        onBeforeDelete: suspend () -> Unit,
        onDeleteCloudData: suspend (String) -> Result<Unit>,
        onClearLocalData: suspend (String) -> Unit
    ): DeleteAccountResult {
        val user = auth.currentUser ?: return DeleteAccountResult.Error("Not signed in")
        val uid = user.uid

        // 1. FIRST re-authenticate with Google via Credential Manager
        val tokenResult = requestGoogleIdToken(activityContext)
        val idToken = when (tokenResult) {
            is TokenResult.Success -> tokenResult.idToken
            TokenResult.Cancelled -> return DeleteAccountResult.Cancelled
            is TokenResult.Error -> return DeleteAccountResult.Error(tokenResult.message)
        }

        try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            user.reauthenticate(credential).await()
        } catch (e: CancellationException) {
            throw e
        } catch (reauthError: Exception) {
            CanonlyLogger.e(TAG, "Google re-authentication failed", reauthError)
            return DeleteAccountResult.Error(
                reauthError.localizedMessage ?: "Google re-authentication failed."
            )
        }

        // Pause sync session only after re-authentication succeeds
        onBeforeDelete()

        // 2. THEN batch-delete users/{uid}/list
        val cloudDelete = onDeleteCloudData(uid)
        if (cloudDelete.isFailure) {
            return DeleteAccountResult.Error(
                cloudDelete.exceptionOrNull()?.localizedMessage
                    ?: "Could not delete cloud data. Please check your connection and try again."
            )
        }

        // 3. THEN user.delete(), then clear Credential Manager state and local Room data
        return try {
            user.delete().await()
            finalizeAccountDeletion(uid = uid, onClearLocalData = onClearLocalData)
            DeleteAccountResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CanonlyLogger.e(TAG, "Account deletion failed", e)
            DeleteAccountResult.Error(e.localizedMessage ?: "Could not delete account.")
        }
    }

    private suspend fun finalizeAccountDeletion(
        uid: String,
        onClearLocalData: suspend (String) -> Unit
    ) {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                CanonlyLogger.w(TAG, "Failed to clear credential state after delete: ${e.message}")
            }
            auth.signOut()
            _authUser.value = null
            onClearLocalData(uid)
        }
    }

    private sealed interface TokenResult {
        data class Success(val idToken: String) : TokenResult
        data object Cancelled : TokenResult
        data class Error(val message: String) : TokenResult
    }

    private suspend fun requestGoogleIdToken(activityContext: Context): TokenResult {
        val activity = activityContext.findActivity()
            ?: return TokenResult.Error("Unable to launch Google Sign-In without an Activity.")
        val clientId = try {
            context.getString(R.string.default_web_client_id)
        } catch (_: Exception) {
            return TokenResult.Error("Google Sign-In configuration missing.")
        }

        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val credential = credentialManager.getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                TokenResult.Success(googleCred.idToken)
            } else {
                TokenResult.Error("Unexpected sign-in credential type.")
            }
        } catch (e: GetCredentialCancellationException) {
            CanonlyLogger.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
            val setupError = signInSetupErrorMessage(e.message)
            if (setupError != null) TokenResult.Error(setupError) else TokenResult.Cancelled
        } catch (e: NoCredentialException) {
            CanonlyLogger.w(TAG, "No Google account available: ${e.message}", e)
            TokenResult.Error("No Google account found. Add one in your phone's Settings, then try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CanonlyLogger.e(TAG, "Google Sign-In failed", e)
            TokenResult.Error("Google sign-in failed: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }
    }

    private companion object {
        const val TAG = "CanonlyAuth"
    }
}
