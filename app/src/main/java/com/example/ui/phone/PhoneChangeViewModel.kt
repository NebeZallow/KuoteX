package com.example.ui.phone

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.FirebaseAuthManager
import com.example.auth.FirebaseUserInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PhoneStep { INTRO, NUMBER, CURRENT_METHOD, CURRENT_CODE, NEW_METHOD, NEW_CODE, SUCCESS }
enum class PhoneMethod { SMS, CALL, EMAIL }

data class PhoneChangeState(
    val step: PhoneStep = PhoneStep.INTRO,
    val currentPhone: String = "",
    val emailHint: String = "",
    val newPhone: String = "",
    val method: PhoneMethod? = null,
    val retrySeconds: Int = 0,
    val busy: Boolean = false,
    val error: String? = null
) {
    val codeLength get() = if (method == PhoneMethod.CALL) 4 else 6
}

class PhoneChangeViewModel internal constructor(
    user: FirebaseUserInfo?,
    private val gateway: PhoneGateway
) : ViewModel() {
    private constructor(user: FirebaseUserInfo?) : this(user, PhoneChangeApi(user?.uid.orEmpty()))
    constructor() : this(FirebaseAuthManager.currentUser.value)

    private val mutable = MutableStateFlow(PhoneChangeState(
        currentPhone = user?.phoneNumber.orEmpty(),
        emailHint = user?.email?.takeIf { '@' in it }?.let { it.take(1) + "***@" + it.substringAfter('@') }.orEmpty()
    ))
    val state = mutable.asStateFlow()
    private var timer: Job? = null
    private var challenge = ""
    private var proof = ""

    fun clearError() = mutable.update { it.copy(error = null) }

    fun continueToNumber() {
        if (state.value.step == PhoneStep.INTRO) mutable.update { it.copy(step = PhoneStep.NUMBER) }
    }

    fun submitNumber(e164: String) {
        val s = state.value
        if (s.step != PhoneStep.NUMBER || s.busy) return
        val error = when {
            !e164.matches(Regex("[+][1-9][0-9]{7,14}")) -> "Проверьте код страны и номер телефона"
            e164 == s.currentPhone -> "Этот номер уже привязан к аккаунту"
            else -> null
        }
        if (error != null) mutable.update { it.copy(error = error) }
        else mutable.update { it.copy(step = PhoneStep.CURRENT_METHOD, newPhone = e164, error = null) }
    }

    fun send(method: PhoneMethod) {
        val s = state.value
        if (s.retrySeconds > 0 || s.busy) return
        val current = when (s.step) {
            PhoneStep.CURRENT_METHOD, PhoneStep.CURRENT_CODE -> true
            PhoneStep.NEW_METHOD, PhoneStep.NEW_CODE -> false
            else -> return
        }
        if (method == PhoneMethod.EMAIL && (!current || s.emailHint.isEmpty())) return
        if (current && method != PhoneMethod.EMAIL && s.currentPhone.isEmpty()) return
        request {
            val response = gateway.send(s.newPhone, method, if (current) "" else proof)
            if (response.challenge.isBlank()) throw PhoneError("UNAVAILABLE")
            challenge = response.challenge
            mutable.update { it.copy(
                step = if (current) PhoneStep.CURRENT_CODE else PhoneStep.NEW_CODE,
                method = method
            ) }
            cooldown(response.retrySeconds)
        }
    }

    fun resend() { state.value.method?.let(::send) }

    fun confirm(code: String) {
        val s = state.value
        if (s.step != PhoneStep.CURRENT_CODE && s.step != PhoneStep.NEW_CODE) return
        if (code.length != s.codeLength || code.any { it !in '0'..'9' } || challenge.isEmpty()) return
        request {
            val response = gateway.confirm(s.newPhone, challenge, code)
            if (s.step == PhoneStep.CURRENT_CODE && response.proof.isNotBlank()) {
                challenge = ""
                proof = response.proof
                cooldown(0)
                mutable.update { it.copy(step = PhoneStep.NEW_METHOD, method = null) }
            } else if (s.step == PhoneStep.NEW_CODE && response.changed) {
                challenge = ""
                proof = ""
                cooldown(0)
                mutable.update { it.copy(step = PhoneStep.SUCCESS, currentPhone = s.newPhone, method = null) }
                try {
                    check(gateway.refresh() == s.newPhone)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    mutable.update { it.copy(error = "Номер изменён. Войдите снова для обновления профиля.") }
                }
            } else throw PhoneError("UNAVAILABLE")
        }
    }

    fun changeMethod() {
        if (state.value.busy) return
        val step = when (state.value.step) {
            PhoneStep.CURRENT_CODE -> PhoneStep.CURRENT_METHOD
            PhoneStep.NEW_CODE -> PhoneStep.NEW_METHOD
            else -> return
        }
        challenge = ""
        mutable.update { it.copy(step = step, method = null, error = null) }
    }

    fun back(): Boolean {
        if (state.value.busy) return true
        when (state.value.step) {
            PhoneStep.INTRO, PhoneStep.SUCCESS -> return false
            PhoneStep.NUMBER -> mutable.update { it.copy(step = PhoneStep.INTRO, error = null) }
            PhoneStep.CURRENT_CODE, PhoneStep.NEW_CODE -> changeMethod()
            PhoneStep.CURRENT_METHOD, PhoneStep.NEW_METHOD -> {
                challenge = ""
                proof = ""
                mutable.update { it.copy(step = PhoneStep.NUMBER, error = null, method = null) }
            }
        }
        return true
    }

    private fun cooldown(seconds: Int) {
        timer?.cancel()
        mutable.update { it.copy(retrySeconds = seconds) }
        if (seconds > 0) timer = viewModelScope.launch {
            repeat(seconds) {
                delay(1000)
                mutable.update { it.copy(retrySeconds = it.retrySeconds - 1) }
            }
        }
    }

    private fun request(action: suspend () -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = e as? PhoneError
                if (failure != null && failure.retrySeconds > 0) cooldown(failure.retrySeconds)
                if (failure?.reason in setOf("PROOF_EXPIRED", "PHONE_IN_USE", "ACCOUNT_CHANGED")) {
                    proof = ""
                    challenge = ""
                    mutable.update { it.copy(step = PhoneStep.NUMBER, method = null) }
                }
                mutable.update { it.copy(error = when (failure?.reason) {
                    "INVALID_NUMBER" -> "Проверьте номер телефона"
                    "PHONE_IN_USE" -> "Этот номер уже используется"
                    "AUTH_REQUIRED", "ACCOUNT_CHANGED" -> "Данные аккаунта изменились. Войдите снова."
                    "PROOF_EXPIRED" -> "Подтвердите доступ к аккаунту заново"
                    "INVALID_CODE" -> "Неверный код. Попробуйте ещё раз."
                    "EXPIRED", "LOCKED" -> "Запросите новый код подтверждения"
                    "RATE_LIMITED" -> "Слишком много запросов. Попробуйте позже."
                    "NOT_CONFIGURED", "METHOD_UNAVAILABLE" -> "Этот способ подтверждения пока недоступен"
                    "DELIVERY_FAILED" -> "Не удалось отправить код. Выберите другой способ или повторите позже."
                    else -> "Не удалось связаться с сервером. Проверьте подключение и повторите попытку."
                }) }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }
}
