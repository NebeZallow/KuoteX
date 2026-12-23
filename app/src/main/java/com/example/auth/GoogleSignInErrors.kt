package com.example.auth

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.CancellationException
import java.io.IOException

internal fun isGoogleIdCredentialType(type: String): Boolean =
    type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL ||
        type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL

internal fun invalidGoogleCredential() = AuthResult.Error(
    "Не удалось проверить ответ Google. Обновите Сервисы Google Play и повторите вход.",
    code = "INVALID_GOOGLE_CREDENTIAL"
)

internal fun googleConfigurationError() = AuthResult.Error(
    "Вход через Google не настроен для этой сборки KuoteX. Попробуйте войти по электронной почте.",
    code = "GOOGLE_CONFIGURATION"
)

private val developerError = Regex("""(?:^|\s|statuscode=)10\s*(?::|$)""")

/** Play Services can report provider failures as a cancelled account picker. */
internal fun googleSignInError(error: Exception): AuthResult.Error {
    if (error is CancellationException) throw error
    val causes = generateSequence<Throwable>(error) { it.cause }.take(5).toList()
    val code = causes.filterIsInstance<FirebaseAuthException>().firstOrNull()?.errorCode
    // Only use the provider message for classification. It can include private data.
    val details = causes.joinToString(" ") { it.message.orEmpty() }.lowercase()
    return when {
        "28444" in details || "developer_error" in details ||
            "developer console is not set up" in details || developerError.containsMatchIn(details) ||
            // An unregistered signing SHA-1 can surface as a "cancellation" after the account is picked.
            "account reauth failed" in details ||
            "app_not_authorized" in details || "unauthorized_client" in details ||
            code == "ERROR_APP_NOT_AUTHORIZED" || code == "ERROR_INVALID_API_KEY" -> googleConfigurationError()
        code == "ERROR_OPERATION_NOT_ALLOWED" || "operation_not_allowed" in details ->
            AuthResult.Error("Вход через Google отключён для KuoteX. Войдите по электронной почте.", "GOOGLE_DISABLED")
        code == "ERROR_NETWORK_REQUEST_FAILED" || causes.any { it is FirebaseNetworkException || it is IOException } ||
            "network" in details || "timed out" in details ->
            AuthResult.Error("Не удалось подключиться к Google. Проверьте интернет и повторите вход.", "NETWORK")
        code == "ERROR_USER_DISABLED" ->
            AuthResult.Error("Этот аккаунт KuoteX заблокирован.", code)
        code == "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
            AuthResult.Error("Для этой почты уже есть аккаунт. Войдите прежним способом.", code)
        code == "ERROR_TOO_MANY_REQUESTS" ->
            AuthResult.Error("Слишком много попыток входа. Повторите позже.", code)
        code == "ERROR_INVALID_CREDENTIAL" || code == "ERROR_INVALID_LOGIN_CREDENTIALS" ||
            error is GoogleIdTokenParsingException -> invalidGoogleCredential()
        error is GetCredentialProviderConfigurationException || error is GetCredentialUnsupportedException ->
            AuthResult.Error(
                "Вход через Google недоступен на устройстве. Проверьте, что Сервисы Google Play включены и обновлены.",
                "GOOGLE_PROVIDER_UNAVAILABLE"
            )
        error is NoCredentialException ->
            AuthResult.Error("Добавьте аккаунт Google в настройках устройства и повторите вход.", "NO_CREDENTIAL")
        error is GetCredentialInterruptedException ->
            AuthResult.Error("Вход через Google прерван. Попробуйте ещё раз.", "INTERRUPTED")
        error is GetCredentialCancellationException ->
            AuthResult.Error("Вход через Google отменён.", "CANCELLED")
        error is GetCredentialException ->
            AuthResult.Error("Не удалось выбрать аккаунт Google. Обновите Сервисы Google Play и повторите вход.", "GOOGLE_PROVIDER")
        else -> AuthResult.Error("Не удалось войти через Google. Попробуйте ещё раз.", "GOOGLE_SIGN_IN")
    }
}
