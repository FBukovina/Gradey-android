package com.bukovinafilip.gradey

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.bukovinafilip.gradey.domain.AccountFailureException
import com.bukovinafilip.gradey.domain.AccountFailureReason
import com.bukovinafilip.gradey.domain.UserFacingFailure
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

suspend fun googleIdentity(context: Context): GoogleIdTokenCredential {
    if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) {
        throw AccountFailureException(AccountFailureReason.NOT_CONFIGURED)
    }
    val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()
    val result = CredentialManager.create(context).getCredential(
        context = context,
        request = GetCredentialRequest.Builder().addCredentialOption(option).build(),
    ).credential
    if (result !is CustomCredential || result.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        throw AccountFailureException(AccountFailureReason.IDENTITY_TOKEN_MISSING)
    }
    return GoogleIdTokenCredential.createFrom(result.data)
}

internal fun googleSignInErrorResource(error: Exception): Int = when (error) {
    is GetCredentialCancellationException -> R.string.app_error_auth_cancelled
    is NoCredentialException -> R.string.app_error_google_no_account
    is UserFacingFailure -> error.failureReason.localizedResource()
    else -> R.string.app_error_google_sign_in
}
