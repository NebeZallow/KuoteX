package com.example.auth

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class GoogleSignInErrorsTest {
    @Test
    fun accountPickerConfigurationFailuresAreNotSilentCancellations() {
        for (detail in listOf(
            "16: [28444] Developer console is not set up correctly.",
            "10: DEVELOPER_ERROR",
            "10: sign-in configuration",
            "[16] Account reauth failed.",
            "APP_NOT_AUTHORIZED"
        )) {
            val result = googleSignInError(GetCredentialCancellationException(detail))
            assertEquals("GOOGLE_CONFIGURATION", result.code)
            assertFalse(result.message.contains(detail))
        }
        val wrapped = IllegalStateException("Provider error", GetCredentialUnknownException("DEVELOPER_ERROR"))
        assertEquals("GOOGLE_CONFIGURATION", googleSignInError(wrapped).code)
    }

    @Test
    fun dismissalAndInterruptionAreDistinct() {
        assertEquals("CANCELLED", googleSignInError(GetCredentialCancellationException("16: cancelled")).code)
        assertEquals("INTERRUPTED", googleSignInError(GetCredentialInterruptedException("Interrupted")).code)
        assertEquals("NO_CREDENTIAL", googleSignInError(NoCredentialException("No accounts")).code)
    }

    @Test
    fun missingProviderAndNetworkErrorsHaveDifferentRecoveryAdvice() {
        listOf(
            GetCredentialUnsupportedException("Unsupported"),
            GetCredentialProviderConfigurationException("Missing provider")
        ).forEach { assertEquals("GOOGLE_PROVIDER_UNAVAILABLE", googleSignInError(it).code) }
        assertEquals("NETWORK", googleSignInError(IOException("Offline")).code)
        assertEquals("NETWORK", googleSignInError(GetCredentialCancellationException("NETWORK_ERROR")).code)
        assertEquals("GOOGLE_DISABLED", googleSignInError(Exception("OPERATION_NOT_ALLOWED")).code)
    }

    @Test
    fun bothGoogleTypesAreSupportedAndUnrelatedCredentialsAreRejected() {
        assertTrue(isGoogleIdCredentialType(GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL))
        assertTrue(isGoogleIdCredentialType(GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL))
        assertFalse(isGoogleIdCredentialType("android.credentials.TYPE_PASSWORD_CREDENTIAL"))
        assertFalse(isGoogleIdCredentialType(""))
        assertEquals("INVALID_GOOGLE_CREDENTIAL", invalidGoogleCredential().code)
    }

    @Test
    fun providerDetailsStayOutOfErrorState() {
        val error = googleSignInError(GetCredentialUnknownException("private diagnostics"))
        assertEquals("GOOGLE_PROVIDER", error.code)
        assertFalse(error.message.contains("private diagnostics"))
        assertNull(error.throwable)
    }

    @Test(expected = CancellationException::class)
    fun coroutineCancellationIsPropagated() {
        googleSignInError(CancellationException("Screen closed"))
    }
}
