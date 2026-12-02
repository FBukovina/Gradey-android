package com.bukovinafilip.gradey

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import org.junit.Assert.assertEquals
import org.junit.Test

class GoogleSignInTest {
    @Test fun credentialFailuresHaveUserFacingMessages() {
        assertEquals(R.string.app_error_auth_cancelled, googleSignInErrorResource(GetCredentialCancellationException()))
        assertEquals(R.string.app_error_google_no_account, googleSignInErrorResource(NoCredentialException()))
        assertEquals(R.string.app_error_google_sign_in, googleSignInErrorResource(GetCredentialProviderConfigurationException()))
    }
}
