package com.example.data.repository

import android.content.Context
import com.example.auth.AuthResult
import com.example.auth.AuthState
import com.example.auth.FirebaseAuthManager
import com.example.auth.FirebaseUserInfo
import com.example.auth.PhoneVerificationResult
import com.example.data.UserDao
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.flow.StateFlow

/**
 * Clean repository abstraction for Authentication lifecycle and Firebase Auth operations.
 */
interface AuthRepository {
    val authState: StateFlow<AuthState>
    val currentUser: StateFlow<FirebaseUserInfo?>

    suspend fun attemptAutoSignIn(context: Context): AuthResult<FirebaseUserInfo>?
    suspend fun signInWithGoogle(context: Context): AuthResult<FirebaseUserInfo>
    suspend fun signInWithEmail(email: String, password: String): AuthResult<FirebaseUserInfo>
    suspend fun registerWithEmail(email: String, password: String, displayName: String? = null): AuthResult<FirebaseUserInfo>
    suspend fun sendPasswordReset(email: String): AuthResult<Unit>
    suspend fun sendPhoneVerificationCode(
        context: Context,
        phoneNumberE164: String,
        displayName: String? = null,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null
    ): PhoneVerificationResult
    suspend fun verifyPhoneCode(
        verificationId: String,
        smsCode: String,
        displayName: String? = null
    ): AuthResult<FirebaseUserInfo>
    suspend fun signOut(context: Context? = null)
    suspend fun checkPhoneExists(phone: String): Boolean
}

class AuthRepositoryImpl(
    private val userDao: UserDao,
    private val authManager: FirebaseAuthManager = FirebaseAuthManager
) : AuthRepository {

    override val authState: StateFlow<AuthState> = authManager.authState
    override val currentUser: StateFlow<FirebaseUserInfo?> = authManager.currentUser

    override suspend fun attemptAutoSignIn(context: Context): AuthResult<FirebaseUserInfo>? {
        return authManager.attemptAutoSignIn(context)
    }

    override suspend fun signInWithGoogle(context: Context): AuthResult<FirebaseUserInfo> {
        return authManager.signInWithGoogle(context)
    }

    override suspend fun signInWithEmail(email: String, password: String): AuthResult<FirebaseUserInfo> {
        return authManager.signInWithEmail(email, password)
    }

    override suspend fun registerWithEmail(
        email: String,
        password: String,
        displayName: String?
    ): AuthResult<FirebaseUserInfo> {
        return authManager.registerWithEmail(email, password, displayName)
    }

    override suspend fun sendPasswordReset(email: String): AuthResult<Unit> {
        return authManager.sendPasswordReset(email)
    }

    override suspend fun sendPhoneVerificationCode(
        context: Context,
        phoneNumberE164: String,
        displayName: String?,
        resendToken: PhoneAuthProvider.ForceResendingToken?
    ): PhoneVerificationResult {
        return authManager.sendPhoneVerificationCode(context, phoneNumberE164, displayName, resendToken)
    }

    override suspend fun verifyPhoneCode(
        verificationId: String,
        smsCode: String,
        displayName: String?
    ): AuthResult<FirebaseUserInfo> {
        return authManager.verifyPhoneCode(verificationId, smsCode, displayName)
    }

    override suspend fun signOut(context: Context?) {
        authManager.signOut(context)
    }

    override suspend fun checkPhoneExists(phone: String): Boolean {
        return userDao.checkPhoneNumberExists(phone)
    }
}
