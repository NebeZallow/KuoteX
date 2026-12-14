package com.example.ui.phone

import com.example.auth.FirebaseUserInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneChangeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val gateway = FakePhoneGateway()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun model(phone: String? = OLD, email: String? = null) = PhoneChangeViewModel(
        FirebaseUserInfo(
            uid = "test-account",
            email = email,
            phoneNumber = phone,
            displayName = null,
            photoUrl = null,
            isEmailVerified = email != null
        ),
        gateway
    )

    private fun PhoneChangeViewModel.enterNumber() {
        continueToNumber()
        submitNumber(NEW)
        assertEquals(PhoneStep.CURRENT_METHOD, state.value.step)
    }

    @Test
    fun invalidAndUnchangedNumbersStayOnEntryScreen() {
        val vm = model()
        vm.continueToNumber()
        for (invalid in listOf("123", "+0123456789", "+1234567890123456", OLD)) {
            vm.submitNumber(invalid)
            assertEquals(PhoneStep.NUMBER, vm.state.value.step)
            assertNotNull(vm.state.value.error)
        }
        vm.submitNumber(NEW)
        assertNull(vm.state.value.error)
        assertEquals(PhoneStep.CURRENT_METHOD, vm.state.value.step)
        assertTrue(gateway.requests.isEmpty())
    }

    @Test
    fun currentSmsThenNewCallRequiresBothCodesBeforeRefresh() = runTest(dispatcher) {
        val vm = model()
        vm.enterNumber()
        vm.send(PhoneMethod.SMS)
        assertTrue(vm.state.value.busy)
        vm.send(PhoneMethod.CALL)
        assertTrue(vm.back())
        runCurrent()
        assertEquals(listOf(Request(NEW, PhoneMethod.SMS, "")), gateway.requests)
        assertEquals(PhoneStep.CURRENT_CODE, vm.state.value.step)
        assertEquals(6, vm.state.value.codeLength)
        vm.confirm("12345")
        vm.confirm("12345x")
        runCurrent()
        assertTrue(gateway.confirmations.isEmpty())

        vm.confirm("012345")
        runCurrent()
        assertEquals(PhoneStep.NEW_METHOD, vm.state.value.step)
        assertEquals(OLD, vm.state.value.currentPhone)
        assertEquals(0, gateway.refreshes)
        vm.send(PhoneMethod.CALL)
        runCurrent()
        assertEquals(Request(NEW, PhoneMethod.CALL, PROOF), gateway.requests.last())
        assertEquals(PhoneStep.NEW_CODE, vm.state.value.step)
        assertEquals(4, vm.state.value.codeLength)
        vm.confirm("012345")
        runCurrent()
        assertEquals(1, gateway.confirmations.size)
        vm.confirm("0007")
        runCurrent()
        assertEquals(
            listOf(Confirmation(NEW, "challenge-1", "012345"), Confirmation(NEW, "challenge-2", "0007")),
            gateway.confirmations
        )
        assertEquals(PhoneStep.SUCCESS, vm.state.value.step)
        assertEquals(NEW, vm.state.value.currentPhone)
        assertEquals(1, gateway.refreshes)
        assertFalse(vm.state.value.busy)
        assertNull(vm.state.value.error)
        assertFalse(vm.back())
    }

    @Test
    fun firstBindingUsesRegisteredEmailOnlyForTheCurrentAccount() = runTest(dispatcher) {
        val vm = model(phone = null, email = "alice@example.org")
        vm.enterNumber()
        assertEquals("a***@example.org", vm.state.value.emailHint)
        vm.send(PhoneMethod.SMS)
        vm.send(PhoneMethod.CALL)
        runCurrent()
        assertTrue(gateway.requests.isEmpty())
        vm.send(PhoneMethod.EMAIL)
        runCurrent()
        assertEquals(Request(NEW, PhoneMethod.EMAIL, ""), gateway.requests.single())
        vm.confirm("123456")
        runCurrent()
        vm.send(PhoneMethod.EMAIL)
        runCurrent()
        assertEquals(1, gateway.requests.size)
        assertEquals(PhoneStep.NEW_METHOD, vm.state.value.step)
        vm.send(PhoneMethod.SMS)
        runCurrent()
        assertEquals(Request(NEW, PhoneMethod.SMS, PROOF), gateway.requests.last())
        vm.confirm("654321")
        runCurrent()
        assertEquals(PhoneStep.SUCCESS, vm.state.value.step)
    }

    @Test
    fun missingRegisteredMethodsCannotStartConfirmation() = runTest(dispatcher) {
        val vm = model(phone = null)
        vm.enterNumber()
        for (method in PhoneMethod.entries) vm.send(method)
        runCurrent()
        assertTrue(gateway.requests.isEmpty())
        assertEquals(PhoneStep.CURRENT_METHOD, vm.state.value.step)
    }

    @Test
    fun wrongAndExpiredCodesAllowRetryWithoutChangingTheAccount() = runTest(dispatcher) {
        val vm = model()
        vm.enterNumber()
        vm.send(PhoneMethod.CALL)
        runCurrent()
        gateway.confirmError = PhoneError("INVALID_CODE")
        vm.confirm("4321")
        runCurrent()
        assertEquals(PhoneStep.CURRENT_CODE, vm.state.value.step)
        assertEquals("Неверный код. Попробуйте ещё раз.", vm.state.value.error)
        assertFalse(vm.state.value.busy)
        vm.clearError()
        assertNull(vm.state.value.error)
        vm.confirm("0123")
        runCurrent()
        vm.send(PhoneMethod.SMS)
        runCurrent()
        gateway.confirmError = PhoneError("EXPIRED")
        vm.confirm("111111")
        runCurrent()
        assertEquals(PhoneStep.NEW_CODE, vm.state.value.step)
        assertEquals("Запросите новый код подтверждения", vm.state.value.error)
        assertEquals(OLD, vm.state.value.currentPhone)
        assertEquals(0, gateway.refreshes)
        vm.resend()
        runCurrent()
        assertNull(vm.state.value.error)
        assertEquals(Request(NEW, PhoneMethod.SMS, PROOF), gateway.requests.last())
        vm.confirm("222222")
        runCurrent()
        assertEquals("challenge-3", gateway.confirmations.last().challenge)
        assertEquals(PhoneStep.SUCCESS, vm.state.value.step)
    }

    @Test
    fun resendWaitsForCountdownAndReplacesTheChallenge() = runTest(dispatcher) {
        val vm = model()
        vm.enterNumber()
        gateway.retrySeconds = 2
        vm.send(PhoneMethod.SMS)
        runCurrent()
        assertEquals(2, vm.state.value.retrySeconds)
        advanceTimeBy(1_999)
        assertEquals(1, vm.state.value.retrySeconds)
        vm.resend()
        runCurrent()
        assertEquals(1, gateway.requests.size)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(0, vm.state.value.retrySeconds)
        vm.resend()
        runCurrent()
        assertEquals(2, gateway.requests.size)
        assertEquals(2, vm.state.value.retrySeconds)
        vm.confirm("123456")
        runCurrent()
        assertEquals("challenge-2", gateway.confirmations.single().challenge)
        assertEquals(PhoneStep.NEW_METHOD, vm.state.value.step)
        assertEquals(0, vm.state.value.retrySeconds)
    }

    @Test
    fun backDiscardsPendingChallengesAndRestartsAccountConfirmation() = runTest(dispatcher) {
        val vm = model()
        assertFalse(vm.back())
        vm.enterNumber()
        vm.send(PhoneMethod.SMS)
        runCurrent()
        assertTrue(vm.back())
        assertEquals(PhoneStep.CURRENT_METHOD, vm.state.value.step)
        assertNull(vm.state.value.method)
        vm.confirm("123456")
        vm.resend()
        runCurrent()
        assertTrue(gateway.confirmations.isEmpty())
        assertEquals(1, gateway.requests.size)
        vm.send(PhoneMethod.CALL)
        runCurrent()
        vm.confirm("1234")
        runCurrent()
        vm.send(PhoneMethod.SMS)
        runCurrent()
        assertTrue(vm.back())
        assertEquals(PhoneStep.NEW_METHOD, vm.state.value.step)
        assertTrue(vm.back())
        assertEquals(PhoneStep.NUMBER, vm.state.value.step)
        vm.submitNumber(NEW)
        vm.send(PhoneMethod.SMS)
        runCurrent()
        assertEquals(Request(NEW, PhoneMethod.SMS, ""), gateway.requests.last())
        assertEquals(PhoneStep.CURRENT_CODE, vm.state.value.step)
        repeat(3) { assertTrue(vm.back()) }
        assertEquals(PhoneStep.INTRO, vm.state.value.step)
    }

    @Test
    fun expiredAccountProofRequiresFreshVerification() = runTest(dispatcher) {
        val vm = model()
        vm.enterNumber()
        vm.send(PhoneMethod.SMS)
        runCurrent()
        vm.confirm("012345")
        runCurrent()
        vm.send(PhoneMethod.CALL)
        runCurrent()
        gateway.confirmError = PhoneError("PROOF_EXPIRED")
        vm.confirm("1234")
        runCurrent()
        assertEquals(PhoneStep.NUMBER, vm.state.value.step)
        assertNotNull(vm.state.value.error)
        assertNull(vm.state.value.method)
        assertEquals(0, gateway.refreshes)
        vm.submitNumber(NEW)
        assertEquals(PhoneStep.CURRENT_METHOD, vm.state.value.step)
    }

    private data class Request(val number: String, val method: PhoneMethod, val proof: String)
    private data class Confirmation(val number: String, val challenge: String, val code: String)

    private class FakePhoneGateway : PhoneGateway {
        val requests = mutableListOf<Request>()
        val confirmations = mutableListOf<Confirmation>()
        var retrySeconds = 0
        var confirmError: PhoneError? = null
        var refreshes = 0

        override suspend fun send(number: String, method: PhoneMethod, proof: String): PhoneResult {
            requests += Request(number, method, proof)
            return PhoneResult(challenge = "challenge-${requests.size}", retrySeconds = retrySeconds)
        }

        override suspend fun confirm(number: String, challenge: String, code: String): PhoneResult {
            confirmations += Confirmation(number, challenge, code)
            confirmError?.let {
                confirmError = null
                throw it
            }
            return if (requests.last().proof.isEmpty()) PhoneResult(proof = PROOF)
            else PhoneResult(changed = true)
        }

        override suspend fun refresh(): String {
            refreshes++
            return NEW
        }
    }

    private companion object {
        const val OLD = "+12025550111"
        const val NEW = "+12025550122"
        const val PROOF = "test-current-account-proof"
    }
}
