package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.util.Log
import android.util.Patterns
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.analytics.AnalyticsTracker
import com.example.analytics.FirebaseAnalyticsHelper
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Clean data model representing authenticated Firebase User details.
 */
data class FirebaseUserInfo(
    val uid: String,
    val email: String?,
    val phoneNumber: String?,
    val displayName: String?,
    val photoUrl: String?,
    val isEmailVerified: Boolean,
    val isAnonymous: Boolean = false
)

/**
 * Generic Auth result wrapper for Firebase operations.
 */
sealed class AuthResult<out T> {
    data class Success<out T>(val data: T) : AuthResult<T>()
    data class Error(val message: String, val code: String? = null, val throwable: Throwable? = null) : AuthResult<Nothing>()
}

sealed class AuthState {
    object Unauthenticated : AuthState()
    object Authenticating : AuthState()
    data class Authenticated(val user: FirebaseUserInfo) : AuthState()
    data class Error(val message: String) : AuthState()
}

sealed class PhoneVerificationResult {
    data class CodeSent(
        val verificationId: String,
        val resendToken: PhoneAuthProvider.ForceResendingToken?
    ) : PhoneVerificationResult()
    data class InstantVerified(val user: FirebaseUserInfo) : PhoneVerificationResult()
    data class Error(val message: String, val code: String? = null) : PhoneVerificationResult()
}

/**
 * FirebaseAuthManager
 *
 * Central service for Firebase Authentication in KuoteX messenger.
 * Supports Google Sign-In (Credential Manager), Email/Password, and Phone SMS verification.
 */
object FirebaseAuthManager {

    private const val TAG = "Auth"

    private var firebaseAuthInstance: FirebaseAuth? = null

    private val _currentUser = MutableStateFlow<FirebaseUserInfo?>(null)
    val currentUser: StateFlow<FirebaseUserInfo?> = _currentUser.asStateFlow()

    private val _authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private var authStateListener: FirebaseAuth.AuthStateListener? = null

    init {
        initFirebaseAuth()
    }

    private fun isFirebaseInitialized(): Boolean {
        return runCatching { FirebaseApp.getInstance() }.isSuccess
    }

    private fun ensureFirebaseInitialized(context: Context): Boolean {
        if (isFirebaseInitialized()) return true
        return try {
            val app = FirebaseApp.initializeApp(context.applicationContext)
            val ready = app != null || isFirebaseInitialized()
            if (ready && firebaseAuthInstance == null) {
                initFirebaseAuth()
            }
            ready
        } catch (e: Exception) {
            Log.w(TAG, "FirebaseApp.initializeApp failed: ${e.message}")
            false
        }
    }

    private fun initFirebaseAuth() {
        if (!isFirebaseInitialized()) {
            Log.i(TAG, "FirebaseApp is not configured; skipping FirebaseAuth initialization.")
            return
        }
        try {
            val auth = FirebaseAuth.getInstance()
            firebaseAuthInstance = auth

            val initialUser = auth.currentUser
            if (initialUser != null) {
                val userInfo = mapFirebaseUser(initialUser)
                _currentUser.value = userInfo
                _authState.value = AuthState.Authenticated(userInfo)
            } else {
                _currentUser.value = null
                _authState.value = AuthState.Unauthenticated
            }

            if (authStateListener == null) {
                authStateListener = FirebaseAuth.AuthStateListener { fbAuth ->
                    val user = fbAuth.currentUser
                    if (user != null) {
                        val info = mapFirebaseUser(user)
                        _currentUser.value = info
                        _authState.value = AuthState.Authenticated(info)
                        Log.d(TAG, "FirebaseAuth state changed: Authenticated (${info.email ?: info.uid})")
                    } else {
                        _currentUser.value = null
                        _authState.value = AuthState.Unauthenticated
                        Log.d(TAG, "FirebaseAuth state changed: Unauthenticated")
                    }
                }
                auth.addAuthStateListener(authStateListener!!)
            }
        } catch (e: Exception) {
            Log.w(TAG, "FirebaseAuth initialization warning: ${e.message}")
        }
    }

    fun getAuth(): FirebaseAuth? {
        if (firebaseAuthInstance == null) {
            if (!isFirebaseInitialized()) {
                return null
            }
            try {
                firebaseAuthInstance = FirebaseAuth.getInstance()
            } catch (e: Exception) {
                Log.w(TAG, "FirebaseAuth unavailable: ${e.message}")
            }
        }
        return firebaseAuthInstance
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    private fun resolveWebClientId(context: Context): String? {
        return try {
            val resId = context.resources.getIdentifier(
                "default_web_client_id",
                "string",
                context.packageName
            )
            if (resId != 0) {
                context.getString(resId).takeIf { it.isNotBlank() }
            } else {
                Log.w(TAG, "Google Sign-In configuration missing: default_web_client_id not found")
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In configuration missing: default_web_client_id not found", e)
            null
        }
    }

    /**
     * Silent auto-sign-in attempt on startup using authorized Google accounts only.
     * Uses a dedicated single-option GetCredentialRequest with GetGoogleIdOption.
     */
    suspend fun attemptAutoSignIn(context: Context): AuthResult<FirebaseUserInfo>? {
        if (!ensureFirebaseInitialized(context)) {
            return null
        }
        val existingUser = getAuth()?.currentUser
        if (existingUser != null) {
            val info = mapFirebaseUser(existingUser)
            _currentUser.value = info
            _authState.value = AuthState.Authenticated(info)
            return AuthResult.Success(info)
        }

        val webClientId = resolveWebClientId(context) ?: return null
        val credentialManager = CredentialManager.create(context)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(true)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val credentialContext: Context = context.findActivity() ?: context
        return try {
            val result = withTimeoutOrNull(2_000L) {
                credentialManager.getCredential(credentialContext, request)
            } ?: run {
                Log.d(TAG, "Google Auto Sign-In timed out waiting for CredentialManager")
                return null
            }
            completeFirebaseGoogleSignIn(result.credential, method = "google_auto")
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            Log.d(TAG, "No authorized Google credentials available for auto sign-in: ${e.message}")
            null
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Auto Sign-In cancelled or dismissed: ${e.message}", e)
            null
        } catch (e: Exception) {
            Log.w(TAG, "Google Auto Sign-In skipped: ${e.message}")
            null
        }
    }

    /**
     * Interactive Google Sign-In flow triggered by the Sign in with Google button.
     * Uses a single-option GetCredentialRequest with GetSignInWithGoogleOption.
     */
    suspend fun signInWithGoogle(context: Context): AuthResult<FirebaseUserInfo> {
        if (!ensureFirebaseInitialized(context)) {
            return AuthResult.Error("Firebase не настроен в этом проекте.")
        }
        val webClientId = resolveWebClientId(context)
            ?: return AuthResult.Error("Google Sign-In configuration missing: default_web_client_id not found")

        _authState.value = AuthState.Authenticating
        return try {
            val credentialManager = CredentialManager.create(context)
            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()

            val credentialContext: Context = context.findActivity() ?: context
            val result = credentialManager.getCredential(credentialContext, request)
            val authResult = completeFirebaseGoogleSignIn(result.credential, method = "google")
            if (authResult is AuthResult.Error) {
                _authState.value = AuthState.Error(authResult.message)
            }
            authResult
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            _authState.value = AuthState.Unauthenticated
            AuthResult.Error("Вход через Google отменён пользователем.", code = "CANCELLED", throwable = e)
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google accounts found on device: ${e.message}", e)
            val msg = "На устройстве не найдено аккаунтов Google для входа."
            _authState.value = AuthState.Error(msg)
            AuthResult.Error(msg, code = "NO_CREDENTIAL", throwable = e)
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed", e)
            val friendlyMsg = mapFirebaseAuthException(e)
            _authState.value = AuthState.Error(friendlyMsg)
            AuthResult.Error(friendlyMsg, throwable = e)
        }
    }

    private suspend fun completeFirebaseGoogleSignIn(
        credential: androidx.credentials.Credential,
        method: String
    ): AuthResult<FirebaseUserInfo> {
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
            val auth = getAuth() ?: return AuthResult.Error("Firebase Auth not initialized")

            val authResult = auth.signInWithCredential(firebaseCredential).await()
            val user = authResult.user
            return if (user != null) {
                val userInfo = mapFirebaseUser(user)
                _currentUser.value = userInfo
                _authState.value = AuthState.Authenticated(userInfo)
                FirebaseAnalyticsHelper.logCustomEvent("auth_login_success", mapOf("method" to method, "uid" to user.uid))
                AnalyticsTracker.logUserLogin(user.uid, "firebase_$method")
                AuthResult.Success(userInfo)
            } else {
                AuthResult.Error("Firebase Auth returned null user after Google Sign-In")
            }
        }
        return AuthResult.Error("Unexpected credential type: ${credential.type}")
    }

    /**
     * Signs in an existing user using Email and Password.
     */
    suspend fun signInWithEmail(email: String, password: String): AuthResult<FirebaseUserInfo> {
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail)) {
            return AuthResult.Error("Введите корректный адрес электронной почты.", code = "INVALID_EMAIL")
        }
        if (password.isBlank()) {
            return AuthResult.Error("Введите пароль.", code = "EMPTY_PASSWORD")
        }
        val auth = getAuth() ?: return AuthResult.Error("Firebase Auth не инициализирован.")
        _authState.value = AuthState.Authenticating
        return try {
            val result = auth.signInWithEmailAndPassword(trimmedEmail, password).await()
            val user = result.user ?: return AuthResult.Error("Не удалось получить данные пользователя.")
            val userInfo = mapFirebaseUser(user)
            _currentUser.value = userInfo
            _authState.value = AuthState.Authenticated(userInfo)
            FirebaseAnalyticsHelper.logCustomEvent("auth_login_success", mapOf("method" to "email", "uid" to user.uid))
            AnalyticsTracker.logUserLogin(user.uid, "firebase_email")
            AuthResult.Success(userInfo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Email sign-in failed: ${e.message}")
            val msg = mapFirebaseAuthException(e)
            _authState.value = AuthState.Error(msg)
            AuthResult.Error(msg, code = (e as? FirebaseAuthException)?.errorCode, throwable = e)
        }
    }

    /**
     * Creates a new Firebase user account using Email and Password.
     */
    suspend fun registerWithEmail(
        email: String,
        password: String,
        displayName: String? = null
    ): AuthResult<FirebaseUserInfo> {
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail)) {
            return AuthResult.Error("Введите корректный адрес электронной почты.", code = "INVALID_EMAIL")
        }
        if (password.length < 6) {
            return AuthResult.Error("Пароль должен содержать не менее 6 символов.", code = "WEAK_PASSWORD")
        }
        val auth = getAuth() ?: return AuthResult.Error("Firebase Auth не инициализирован.")
        _authState.value = AuthState.Authenticating
        return try {
            val result = auth.createUserWithEmailAndPassword(trimmedEmail, password).await()
            val user = result.user ?: return AuthResult.Error("Не удалось создать пользователя.")
            val trimmedName = displayName?.trim()?.takeIf { it.isNotEmpty() }
            if (trimmedName != null) {
                runCatching {
                    val req = UserProfileChangeRequest.Builder().setDisplayName(trimmedName).build()
                    user.updateProfile(req).await()
                }
            }
            runCatching { user.sendEmailVerification() }
            val userInfo = mapFirebaseUser(user).let { info ->
                if (trimmedName != null) info.copy(displayName = trimmedName) else info
            }
            _currentUser.value = userInfo
            _authState.value = AuthState.Authenticated(userInfo)
            FirebaseAnalyticsHelper.logCustomEvent("auth_register_success", mapOf("method" to "email", "uid" to user.uid))
            AnalyticsTracker.logUserLogin(user.uid, "firebase_email_register")
            AuthResult.Success(userInfo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Email registration failed: ${e.message}")
            val msg = mapFirebaseAuthException(e)
            _authState.value = AuthState.Error(msg)
            AuthResult.Error(msg, code = (e as? FirebaseAuthException)?.errorCode, throwable = e)
        }
    }

    /**
     * Sends a password reset email to the given address.
     */
    suspend fun sendPasswordReset(email: String): AuthResult<Unit> {
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail)) {
            return AuthResult.Error("Введите корректный адрес электронной почты.", code = "INVALID_EMAIL")
        }
        val auth = getAuth() ?: return AuthResult.Error("Firebase Auth не инициализирован.")
        return try {
            auth.sendPasswordResetEmail(trimmedEmail).await()
            AuthResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AuthResult.Error(mapFirebaseAuthException(e), throwable = e)
        }
    }

    private sealed class InternalPhoneCallbackOutcome {
        data class CodeSent(
            val verificationId: String,
            val resendToken: PhoneAuthProvider.ForceResendingToken?
        ) : InternalPhoneCallbackOutcome()
        data class CredentialReady(val credential: PhoneAuthCredential) : InternalPhoneCallbackOutcome()
        data class Failed(val message: String, val code: String? = null) : InternalPhoneCallbackOutcome()
    }

    /**
     * Initiates Firebase Phone Auth SMS verification for an E.164 phone number (e.g. +79991234567).
     */
    suspend fun sendPhoneVerificationCode(
        context: Context,
        phoneNumberE164: String,
        displayName: String? = null,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null
    ): PhoneVerificationResult {
        val normalizedPhone = phoneNumberE164.trim()
        val digitsCount = normalizedPhone.count { it.isDigit() }
        if (!normalizedPhone.startsWith("+") || digitsCount < 7 || digitsCount > 15) {
            return PhoneVerificationResult.Error(
                "Введите корректный номер телефона с кодом страны.",
                code = "INVALID_PHONE"
            )
        }
        val activity = context.findActivity()
            ?: return PhoneVerificationResult.Error(
                "Не удалось получить окно приложения для SMS-проверки.",
                code = "NO_ACTIVITY"
            )
        val auth = getAuth()
            ?: return PhoneVerificationResult.Error("Firebase Auth не инициализирован.")

        _authState.value = AuthState.Authenticating
        val outcome = suspendCancellableCoroutine<InternalPhoneCallbackOutcome> { cont ->
            val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                    if (cont.isActive) {
                        cont.resume(InternalPhoneCallbackOutcome.CredentialReady(credential))
                    }
                }

                override fun onVerificationFailed(e: FirebaseException) {
                    Log.w(TAG, "Phone verification failed: ${e.message}")
                    if (cont.isActive) {
                        cont.resume(
                            InternalPhoneCallbackOutcome.Failed(
                                message = mapFirebaseAuthException(e),
                                code = (e as? FirebaseAuthException)?.errorCode
                            )
                        )
                    }
                }

                override fun onCodeSent(
                    verificationId: String,
                    token: PhoneAuthProvider.ForceResendingToken
                ) {
                    if (cont.isActive) {
                        cont.resume(InternalPhoneCallbackOutcome.CodeSent(verificationId, token))
                    }
                }
            }

            try {
                val optionsBuilder = PhoneAuthOptions.newBuilder(auth)
                    .setPhoneNumber(normalizedPhone)
                    .setTimeout(60L, TimeUnit.SECONDS)
                    .setActivity(activity)
                    .setCallbacks(callbacks)
                if (resendToken != null) {
                    optionsBuilder.setForceResendingToken(resendToken)
                }
                PhoneAuthProvider.verifyPhoneNumber(optionsBuilder.build())
            } catch (e: Exception) {
                if (cont.isActive) {
                    cont.resume(
                        InternalPhoneCallbackOutcome.Failed(
                            message = mapFirebaseAuthException(e),
                            code = (e as? FirebaseAuthException)?.errorCode
                        )
                    )
                }
            }
        }

        return when (outcome) {
            is InternalPhoneCallbackOutcome.CodeSent -> {
                _authState.value = AuthState.Unauthenticated
                PhoneVerificationResult.CodeSent(outcome.verificationId, outcome.resendToken)
            }
            is InternalPhoneCallbackOutcome.Failed -> {
                _authState.value = AuthState.Error(outcome.message)
                PhoneVerificationResult.Error(outcome.message, outcome.code)
            }
            is InternalPhoneCallbackOutcome.CredentialReady -> {
                when (val signIn = completePhoneCredentialSignIn(outcome.credential, displayName)) {
                    is AuthResult.Success -> PhoneVerificationResult.InstantVerified(signIn.data)
                    is AuthResult.Error -> PhoneVerificationResult.Error(signIn.message, signIn.code)
                }
            }
        }
    }

    /**
     * Completes Phone Auth sign-in or registration with the SMS code entered by the user.
     */
    suspend fun verifyPhoneCode(
        verificationId: String,
        smsCode: String,
        displayName: String? = null
    ): AuthResult<FirebaseUserInfo> {
        val cleanCode = smsCode.filter { it.isDigit() }
        if (cleanCode.length < 6) {
            return AuthResult.Error("Введите 6-значный код из SMS.", code = "INVALID_CODE")
        }
        val credential = try {
            PhoneAuthProvider.getCredential(verificationId, cleanCode)
        } catch (e: Exception) {
            return AuthResult.Error("Неверный формат кода подтверждения.", throwable = e)
        }
        return completePhoneCredentialSignIn(credential, displayName)
    }

    private suspend fun completePhoneCredentialSignIn(
        credential: PhoneAuthCredential,
        displayName: String?
    ): AuthResult<FirebaseUserInfo> {
        val auth = getAuth() ?: return AuthResult.Error("Firebase Auth не инициализирован.")
        _authState.value = AuthState.Authenticating
        return try {
            val authResult = auth.signInWithCredential(credential).await()
            val user = authResult.user ?: return AuthResult.Error("Не удалось завершить вход по номеру телефона.")
            val trimmedName = displayName?.trim()?.takeIf { it.isNotEmpty() }
            if (trimmedName != null && user.displayName.isNullOrBlank()) {
                runCatching {
                    val req = UserProfileChangeRequest.Builder().setDisplayName(trimmedName).build()
                    user.updateProfile(req).await()
                }
            }
            val userInfo = mapFirebaseUser(user).let { info ->
                if (trimmedName != null) info.copy(displayName = trimmedName) else info
            }
            _currentUser.value = userInfo
            _authState.value = AuthState.Authenticated(userInfo)
            FirebaseAnalyticsHelper.logCustomEvent("auth_login_success", mapOf("method" to "phone", "uid" to user.uid))
            AnalyticsTracker.logUserLogin(user.uid, "firebase_phone")
            AuthResult.Success(userInfo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Phone sign-in failed: ${e.message}")
            val msg = mapFirebaseAuthException(e)
            _authState.value = AuthState.Error(msg)
            AuthResult.Error(msg, code = (e as? FirebaseAuthException)?.errorCode, throwable = e)
        }
    }

    private fun isValidEmail(email: String): Boolean {
        if (email.isBlank()) return false
        return try {
            Patterns.EMAIL_ADDRESS.matcher(email).matches()
        } catch (_: Throwable) {
            email.contains("@") && email.substringAfter("@").contains(".")
        }
    }

    private fun mapFirebaseUser(user: FirebaseUser): FirebaseUserInfo {
        return FirebaseUserInfo(
            uid = user.uid,
            email = user.email,
            phoneNumber = user.phoneNumber,
            displayName = user.displayName
                ?: user.email?.substringBefore("@")
                ?: user.phoneNumber
                ?: "User_${user.uid.take(5)}",
            photoUrl = user.photoUrl?.toString(),
            isEmailVerified = user.isEmailVerified,
            isAnonymous = user.isAnonymous
        )
    }

    /**
     * Updates user display name and profile picture URL.
     */
    suspend fun updateUserProfile(displayName: String?, photoUrl: String?): AuthResult<Unit> {
        val user = getAuth()?.currentUser ?: return AuthResult.Error("Пользователь не авторизован.")
        val profileUpdates = UserProfileChangeRequest.Builder().apply {
            if (displayName != null) setDisplayName(displayName)
            if (photoUrl != null) setPhotoUri(Uri.parse(photoUrl))
        }.build()

        return try {
            user.updateProfile(profileUpdates).await()
            _currentUser.value = mapFirebaseUser(user)
            AuthResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Failed to update profile", throwable = e)
        }
    }

    /**
     * Signs out current user and clears Credential Manager state when context is provided.
     * Runs inside NonCancellable so UI teardown does not cancel credential cleanup.
     */
    suspend fun signOut(context: Context?) {
        withContext(NonCancellable) {
            try {
                if (context != null) {
                    CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                signOut()
            }
        }
    }

    /**
     * Immediate FirebaseAuth sign-out without CredentialManager state clearing.
     */
    fun signOut() {
        try {
            getAuth()?.signOut()
        } catch (e: Exception) {
            Log.w(TAG, "Error during signOut: ${e.message}")
        }
        _currentUser.value = null
        _authState.value = AuthState.Unauthenticated
        AnalyticsTracker.logUserLogout()
    }

    /**
     * Translates Firebase Auth exception codes into user-friendly localized messages.
     */
    fun mapFirebaseAuthException(e: Throwable): String {
        if (e is FirebaseAuthException) {
            return when (e.errorCode) {
                "ERROR_INVALID_CUSTOM_TOKEN" -> "Неверный формат токена авторизации."
                "ERROR_CUSTOM_TOKEN_MISMATCH" -> "Токен авторизации не соответствует конфигурации."
                "ERROR_INVALID_CREDENTIAL" -> "Неверный email, пароль или учетные данные."
                "ERROR_INVALID_EMAIL" -> "Некорректный формат электронной почты."
                "ERROR_USER_NOT_FOUND" -> "Пользователь с таким адресом не найден."
                "ERROR_WRONG_PASSWORD" -> "Неверный пароль. Попробуйте снова."
                "ERROR_EMAIL_ALREADY_IN_USE" -> "Эта электронная почта уже зарегистрирована."
                "ERROR_WEAK_PASSWORD" -> "Слишком простой пароль. Используйте минимум 6 символов."
                "ERROR_INVALID_PHONE_NUMBER" -> "Некорректный номер телефона. Проверьте код страны и цифры."
                "ERROR_INVALID_VERIFICATION_CODE" -> "Неверный код подтверждения из SMS."
                "ERROR_SESSION_EXPIRED" -> "Срок действия кода истёк. Запросите новый код."
                "ERROR_QUOTA_EXCEEDED" -> "Превышен лимит SMS. Попробуйте немного позже."
                "ERROR_MISSING_CLIENT_IDENTIFIER" -> "Проверка безопасности устройства не пройдена. Попробуйте вход по почте или Google."
                "ERROR_USER_MISMATCH" -> "Учетные данные не соответствуют текущему пользователю."
                "ERROR_REQUIRES_RECENT_LOGIN" -> "Для выполнения этого действия требуется повторный вход."
                "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" -> "Аккаунт с таким email уже существует с другим методом входа."
                "ERROR_CREDENTIAL_ALREADY_IN_USE" -> "Эти учетные данные уже используются другим аккаунтом."
                "ERROR_USER_DISABLED" -> "Этот аккаунт отключен администратором."
                "ERROR_INVALID_USER_TOKEN" -> "Сессия истекла. Пожалуйста, войдите заново."
                "ERROR_OPERATION_NOT_ALLOWED" -> "Этот способ авторизации отключён в настройках Firebase Console."
                "ERROR_TOO_MANY_REQUESTS" -> "Слишком много попыток входа. Пожалуйста, подождите немного."
                else -> e.localizedMessage ?: "Ошибка авторизации Firebase (${e.errorCode})"
            }
        }
        return e.localizedMessage ?: "Произошла ошибка при аутентификации."
    }
}
