package com.genoma.shiftrecorder.cloud

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.genoma.shiftrecorder.BuildConfig
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import java.security.SecureRandom
import java.util.Base64

/**
 * Login Google con Credential Manager: un ID token firmato, non un access token.
 *
 * Due passi: prima gli account gia' autorizzati (rientro silenzioso), poi il consenso
 * completo. Il nonce e' generato qui e viaggia col token: il server puo' scartarne il riuso.
 */
class GoogleSignIn(
    context: Context,
    private val serverClientId: String = BuildConfig.GOOGLE_WEB_CLIENT_ID,
) {

    private val appContext = context.applicationContext
    private val credentialManager: CredentialManager = CredentialManager.create(appContext)

    sealed interface Result {
        data class Success(val idToken: String, val nonce: String) : Result
        data object Cancelled : Result
        data object NoAccount : Result
        data class Failed(val reason: String) : Result
    }

    suspend fun signIn(): Result {
        if (serverClientId.isBlank()) return Result.Failed("missing_server_client_id")
        val nonce = newNonce()
        return try {
            val response = try {
                credentialManager.getCredential(appContext, request(nonce, authorisedOnly = true))
            } catch (_: NoCredentialException) {
                // Primo accesso: il flusso di consenso completo e' la via normale, non un errore.
                credentialManager.getCredential(appContext, request(nonce, authorisedOnly = false))
            }
            parse(response.credential, nonce)
        } catch (_: GetCredentialCancellationException) {
            Result.Cancelled
        } catch (_: NoCredentialException) {
            Result.NoAccount
        } catch (error: GetCredentialException) {
            Log.w(TAG, "Credential Manager: ${error.type}")
            Result.Failed(error.type)
        }
    }

    /** Logout lato provider: senza, l'account resterebbe "gia' autorizzato". */
    suspend fun signOut() {
        runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
            .onFailure { Log.w(TAG, "clearCredentialState: ${it.message}") }
    }

    private fun request(nonce: String, authorisedOnly: Boolean): GetCredentialRequest {
        val option = if (authorisedOnly) {
            GetGoogleIdOption.Builder()
                .setServerClientId(serverClientId)
                .setFilterByAuthorizedAccounts(true)
                .setAutoSelectEnabled(false)
                .setNonce(nonce)
                .build()
        } else {
            GetSignInWithGoogleOption.Builder(serverClientId)
                .setNonce(nonce)
                .build()
        }
        return GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()
    }

    private fun parse(credential: androidx.credentials.Credential, nonce: String): Result {
        if (credential !is CustomCredential) return Result.Failed("unexpected_credential")
        if (credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return Result.Failed("unexpected_type")
        }
        return try {
            val google = GoogleIdTokenCredential.createFrom(credential.data)
            Result.Success(idToken = google.idToken, nonce = nonce)
        } catch (_: GoogleIdTokenParsingException) {
            Result.Failed("parsing_error")
        }
    }

    private fun newNonce(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private companion object {
        const val TAG = "ShiftRecorderAuth"
    }
}
