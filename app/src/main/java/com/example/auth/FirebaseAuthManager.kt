package com.example.auth

import android.annotation.SuppressLint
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    val isAnonymous: Boolean = false,
    val isNewUser: Boolean = false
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

    private val initLock = Any()
    private val credentialMutex = Mutex()
    private val analyticsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var firebaseAuthInstance: FirebaseAuth? = null

    @Volatile
    private var credentialManagerInstance: CredentialManager? = null

    @Volatile
    private var activeAutoSignInJob: Job? = null

    private val _currentUser = MutableStateFlow<FirebaseUserInfo?>(null)
    val currentUser: StateFlow<FirebaseUserInfo?> = _currentUser.asStateFlow()

    private val _authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _isCredentialFlowActive = MutableStateFlow(false)
    val isCredentialFlowActive: StateFlow<Boolean> = _isCredentialFlowActive.asStateFlow()

    @Volatile
    private var authStateListener: FirebaseAuth.AuthStateListener? = null

    init {
        initFirebaseAuth()
    }

    private fun isFirebaseInitialized(): Boolean {
        return runCatching { FirebaseApp.getInstance() }.isSuccess
    }

    private fun ensureFirebaseInitialized(context: Context): Boolean {
        if (isFirebaseInitialized()) {
            if (firebaseAuthInstance == null) {
                initFirebaseAuth()
            }
            return true
        }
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
        synchronized(initLock) {
            if (firebaseAuthInstance != null && authStateListener != null) {
                return
            }
            if (!isFirebaseInitialized()) {
                Log.i(TAG, "FirebaseApp is not configured; skipping FirebaseAuth initialization.")
                return
            }
            try {
                val auth = FirebaseAuth.getInstance()
                runCatching { auth.useAppLanguage() }
                firebaseAuthInstance = auth

                val initialUser = auth.currentUser
                if (initialUser != null) {
                    val userInfo = mapFirebaseUser(initialUser)
                    _currentUser.value = userInfo
                    _authState.value = AuthState.Authenticated(userInfo)
                } else if (_authState.value !is AuthState.Authenticating) {
                    _currentUser.value = null
                    _authState.value = AuthState.Unauthenticated
                }

                if (authStateListener == null) {
                    val listener = FirebaseAuth.AuthStateListener { fbAuth ->
                        val user = fbAuth.currentUser
                        if (user != null) {
                            val info = mapFirebaseUser(user)
                            _currentUser.value = info
                            _authState.value = AuthState.Authenticated(info)
                            Log.d(TAG, "FirebaseAuth state changed: Authenticated (${info.email ?: info.uid})")
                        } else {
                            _currentUser.value = null
                            if (_authState.value !is AuthState.Authenticating && _authState.value !is AuthState.Error) {
                                _authState.value = AuthState.Unauthenticated
                            }
                            Log.d(TAG, "FirebaseAuth state changed: Unauthenticated")
                        }
                    }
                    authStateListener = listener
                    auth.addAuthStateListener(listener)
                }
            } catch (e: Exception) {
                Log.w(TAG, "FirebaseAuth initialization warning: ${e.message}")
            }
        }
    }

    fun getAuth(): FirebaseAuth? {
        if (firebaseAuthInstance == null) {
            initFirebaseAuth()
        }
        return firebaseAuthInstance
    }

    private fun getCredentialManager(context: Context): CredentialManager {
        return credentialManagerInstance ?: synchronized(initLock) {
            credentialManagerInstance ?: CredentialManager.create(context.applicationContext).also {
                credentialManagerInstance = it
            }
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    private fun resolveActiveActivity(context: Context): Activity? {
        val activity = context.findActivity() ?: return null
        return if (!activity.isFinishing && !activity.isDestroyed) activity else null
    }

    @SuppressLint("DiscouragedApi")
    private fun resolveWebClientId(context: Context): String? {
        return try {
            val resId = context.resources.getIdentifier(
                "default_web_client_id",
                "string",
                context.packageName
            )
            if (resId == 0) {
                Log.e(TAG, "Google Sign-In configuration missing: default_web_client_id not found")
                null
            } else {
                context.getString(resId).takeIf { it.isNotBlank() }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In configuration missing: default_web_client_id not found", e)
            null
        }
    }

    /**
     * Silent auto-sign-in attempt on startup using authorized Google accounts only.
     * Uses a dedicated single-option GetCredentialRequest with GetGoogleIdOption.
     * Skips silently when another Credential Manager operation is active so it never conflicts.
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

        val activity = resolveActiveActivity(context) ?: return null
        val webClientId = resolveWebClientId(context) ?: return null
        if (!credentialMutex.tryLock()) {
            Log.d(TAG, "Skipping auto sign-in because another credential flow is already active")
            return null
        }

        activeAutoSignInJob = currentCoroutineContext()[Job]
        _isCredentialFlowActive.value = true
        return try {
            val credentialManager = getCredentialManager(activity)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(true)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val result = withTimeoutOrNull(2_000L) {
                withContext(Dispatchers.Main.immediate) {
                    credentialManager.getCredential(activity, request)
                }
            } ?: run {
                Log.d(TAG, "Google Auto Sign-In timed out waiting for CredentialManager")
                return null
            }

            withContext(Dispatchers.IO) {
                completeFirebaseGoogleSignIn(result.credential, method = "google_auto")
            }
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
        } finally {
            activeAutoSignInJob = null
            _isCredentialFlowActive.value = false
            credentialMutex.unlock()
        }
    }

    /**
     * Interactive Google Sign-In flow triggered by the Sign in with Google button.
     * Cancels any active silent auto sign-in first and serializes Credential Manager access via Mutex.
     */
    suspend fun signInWithGoogle(context: Context): AuthResult<FirebaseUserInfo> {
        if (!ensureFirebaseInitialized(context)) {
            return AuthResult.Error("Firebase не настроен в этом проекте.")
        }
        val webClientId = resolveWebClientId(context)
            ?: return AuthResult.Error("Google Sign-In configuration missing: default_web_client_id not found")
        val activity = resolveActiveActivity(context)
            ?: return AuthResult.Error("Не удалось открыть окно входа Google. Повторите попытку.", code = "NO_ACTIVITY")

        val pendingAutoJob = activeAutoSignInJob
        if (pendingAutoJob != null && pendingAutoJob.isActive) {
            withTimeoutOrNull(400L) {
                pendingAutoJob.cancelAndJoin()
            }
        }

        return credentialMutex.withLock {
            _isCredentialFlowActive.value = true
            _authState.value = AuthState.Authenticating
            try {
                val credentialManager = getCredentialManager(activity)
                val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId).build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInOption)
                    .build()

                val result = withContext(Dispatchers.Main.immediate) {
                    credentialManager.getCredential(activity, request)
                }
                val authResult = withContext(Dispatchers.IO) {
                    completeFirebaseGoogleSignIn(result.credential, method = "google")
                }
                if (authResult is AuthResult.Error) {
                    _authState.value = AuthState.Error(authResult.message)
                }
                authResult
            } catch (e: CancellationException) {
                if (_authState.value is AuthState.Authenticating) {
                    _authState.value = AuthState.Unauthenticated
                }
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
            } finally {
                _isCredentialFlowActive.value = false
            }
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
                analyticsScope.launch {
                    FirebaseAnalyticsHelper.logCustomEvent(
                        "auth_login_success",
                        mapOf("method" to method, "uid" to user.uid)
                    )
                    AnalyticsTracker.logUserLogin(user.uid, "firebase_$method")
                }
                AuthResult.Success(userInfo.copy(isNewUser = authResult.additionalUserInfo?.isNewUser == true))
            } else {
                AuthResult.Error("Firebase Auth returned null user after Google Sign-In")
            }
        }
        return AuthResult.Error("Unexpected credential type: ${credential.type}")
    }

    /**
     * Signs in an existing user using Email and Password.
     */
    suspend fun signInWithEmail(
        email: String,
        password: String,
        context: Context? = null
    ): AuthResult<FirebaseUserInfo> {
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail)) {
            return AuthResult.Error("Введите корректный адрес электронной почты.", code = "INVALID_EMAIL")
        }
        if (password.isBlank()) {
            return AuthResult.Error("Введите пароль.", code = "EMPTY_PASSWORD")
        }
        if (context != null && !ensureFirebaseInitialized(context)) {
            return AuthResult.Error("Firebase не настроен в этом проекте.")
        }
        val auth = getAuth() ?: return AuthResult.Error("Firebase Auth не инициализирован.")
        runCatching { auth.useAppLanguage() }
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
        displayName: String? = null,
        context: Context? = null
    ): AuthResult<FirebaseUserInfo> {
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail)) {
            return AuthResult.Error("Введите корректный адрес электронной почты.", code = "INVALID_EMAIL")
        }
        if (password.length < 6) {
            return AuthResult.Error("Пароль должен содержать не менее 6 символов.", code = "WEAK_PASSWORD")
        }
        if (context != null && !ensureFirebaseInitialized(context)) {
            return AuthResult.Error("Firebase не настроен в этом проекте.")
        }
        val auth = getAuth() ?: return AuthResult.Error("Firebase Auth не инициализирован.")
        runCatching { auth.useAppLanguage() }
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
    suspend fun sendPasswordReset(
        email: String,
        context: Context? = null
    ): AuthResult<Unit> {
        val trimmedEmail = email.trim()
        if (!isValidEmail(trimmedEmail)) {
            return AuthResult.Error("Введите корректный адрес электронной почты.", code = "INVALID_EMAIL")
        }
        if (context != null && !ensureFirebaseInitialized(context)) {
            return AuthResult.Error("Firebase не настроен в этом проекте.")
        }
        val auth = getAuth() ?: return AuthResult.Error("Firebase Auth не инициализирован.")
        runCatching { auth.useAppLanguage() }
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
        if (!ensureFirebaseInitialized(context)) {
            return PhoneVerificationResult.Error("Firebase не настроен в этом проекте.")
        }
        val activity = resolveActiveActivity(context) ?: context.findActivity()
            ?: return PhoneVerificationResult.Error(
                "Не удалось получить окно приложения для SMS-проверки.",
                code = "NO_ACTIVITY"
            )
        val auth = getAuth()
            ?: return PhoneVerificationResult.Error("Firebase Auth не инициализирован.")
        runCatching { auth.useAppLanguage() }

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
        displayName: String? = null,
        context: Context? = null
    ): AuthResult<FirebaseUserInfo> {
        val cleanCode = smsCode.filter { it.isDigit() }
        if (cleanCode.length < 6) {
            return AuthResult.Error("Введите 6-значный код из SMS.", code = "INVALID_CODE")
        }
        if (context != null && !ensureFirebaseInitialized(context)) {
            return AuthResult.Error("Firebase не настроен в этом проекте.")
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

    suspend fun reloadAccount(uid: String): FirebaseUserInfo {
        val user = checkNotNull(getAuth()?.currentUser?.takeIf { it.uid == uid })
        user.reload().await()
        val fresh = checkNotNull(getAuth()?.currentUser?.takeIf { it.uid == uid })
        val info = mapFirebaseUser(fresh)
        _currentUser.value = info
        _authState.value = AuthState.Authenticated(info)
        return info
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
        activeAutoSignInJob?.cancel()
        withContext(NonCancellable + Dispatchers.IO) {
            credentialMutex.withLock {
                try {
                    if (context != null) {
                        getCredentialManager(context).clearCredentialState(ClearCredentialStateRequest())
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to clear credential state: ${e.message}")
                } finally {
                    signOut()
                }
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
        val rawMessage = e.message.orEmpty()
        if (rawMessage.contains("BILLING_NOT_ENABLED", ignoreCase = true) ||
            rawMessage.contains("17499")
        ) {
            return "Для отправки реальных SMS в Firebase требуется тариф Blaze. На бесплатном тарифе Spark добавьте тестовый номер в Firebase Console (Authentication → Sign-in method → Phone → Phone numbers for testing) или войдите по почте / Google."
        }
        if (rawMessage.contains("region", ignoreCase = true) ||
            rawMessage.contains("SMS unable to be sent", ignoreCase = true) ||
            rawMessage.contains("17006")
        ) {
            return "Отправка SMS для этой страны ограничена в Firebase Console (Authentication → Settings → SMS region policy). Разрешите этот регион, добавьте тестовый номер в разделе Phone или войдите по почте."
        }
        if (rawMessage.contains("reCAPTCHA", ignoreCase = true) ||
            rawMessage.contains("Recaptcha", ignoreCase = true) ||
            rawMessage.contains("play integrity", ignoreCase = true) ||
            rawMessage.contains("MISSING_CLIENT_IDENTIFIER", ignoreCase = true)
        ) {
            return "Проверка устройства (Play Integrity / reCAPTCHA) не пройдена. На эмуляторе используйте тестовый номер из Firebase Console (Phone → Phone numbers for testing) или вход по почте / Google."
        }
        if (rawMessage.contains("APP_NOT_AUTHORIZED", ignoreCase = true) ||
            rawMessage.contains("17028")
        ) {
            return "Приложение не авторизовано для Firebase Auth. Проверьте SHA-1/SHA-256 отпечатки и package name в Firebase Console."
        }
        if (e is FirebaseAuthException) {
            return when (e.errorCode) {
                "ERROR_INVALID_CUSTOM_TOKEN" -> "Неверный формат токена авторизации."
                "ERROR_CUSTOM_TOKEN_MISMATCH" -> "Токен авторизации не соответствует конфигурации."
                "ERROR_INVALID_CREDENTIAL",
                "ERROR_INVALID_LOGIN_CREDENTIALS",
                "INVALID_LOGIN_CREDENTIALS" -> "Неверный email или пароль. Если вы ранее входили с этой почтой через Google, используйте «Продолжить через Google» или «Забыли пароль?»."
                "ERROR_INVALID_EMAIL" -> "Некорректный формат электронной почты."
                "ERROR_USER_NOT_FOUND" -> "Пользователь с таким адресом не найден."
                "ERROR_WRONG_PASSWORD" -> "Неверный пароль. Попробуйте снова."
                "ERROR_EMAIL_ALREADY_IN_USE" -> "Эта почта уже зарегистрирована (или привязана к входу через Google). Войдите через Google или нажмите «Забыли пароль?»."
                "ERROR_WEAK_PASSWORD" -> "Слишком простой пароль. Используйте минимум 6 символов."
                "ERROR_INVALID_PHONE_NUMBER",
                "ERROR_MISSING_PHONE_NUMBER" -> "Некорректный номер телефона. Проверьте код страны и цифры."
                "ERROR_INVALID_VERIFICATION_CODE" -> "Неверный код подтверждения из SMS."
                "ERROR_SESSION_EXPIRED" -> "Срок действия кода истёк. Запросите новый код."
                "ERROR_QUOTA_EXCEEDED" -> "Превышен лимит SMS. Попробуйте немного позже."
                "ERROR_MISSING_CLIENT_IDENTIFIER",
                "ERROR_CAPTCHA_CHECK_FAILED" -> "Проверка безопасности устройства (Play Integrity / reCAPTCHA) не пройдена. Для эмулятора добавьте тестовый номер в Firebase Console или войдите по почте."
                "ERROR_APP_NOT_AUTHORIZED" -> "Приложение не авторизовано для Firebase Auth. Проверьте SHA-1/SHA-256 и package name."
                "ERROR_USER_MISMATCH" -> "Учетные данные не соответствуют текущему пользователю."
                "ERROR_REQUIRES_RECENT_LOGIN" -> "Для выполнения этого действия требуется повторный вход."
                "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" -> "Аккаунт с таким email уже существует с другим методом входа."
                "ERROR_CREDENTIAL_ALREADY_IN_USE" -> "Эти учетные данные уже используются другим аккаунтом."
                "ERROR_USER_DISABLED" -> "Этот аккаунт отключен администратором."
                "ERROR_INVALID_USER_TOKEN" -> "Сессия истекла. Пожалуйста, войдите заново."
                "ERROR_NETWORK_REQUEST_FAILED" -> "Ошибка сети при обращении к Firebase. Проверьте подключение к интернету."
                "ERROR_OPERATION_NOT_ALLOWED" -> {
                    if (rawMessage.contains("SMS", ignoreCase = true) || rawMessage.contains("phone", ignoreCase = true)) {
                        "Отправка SMS отклонена настройками Firebase Console (проверьте SMS region policy или добавьте тестовый номер в Phone)."
                    } else {
                        "Этот способ авторизации отключён в настройках Firebase Console."
                    }
                }
                "ERROR_TOO_MANY_REQUESTS" -> "Слишком много попыток входа. Пожалуйста, подождите немного."
                else -> e.localizedMessage ?: "Ошибка авторизации Firebase (${e.errorCode})"
            }
        }
        return e.localizedMessage ?: "Произошла ошибка при аутентификации."
    }
}
