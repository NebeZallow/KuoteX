package com.example.ui.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class BlockUserConfirmHelpersTest {

    @Test
    fun buildBlockConfirmationMessage_referencesKuoteXAndName() {
        assertEquals(
            "Запретить Иван писать Вам сообщения и звонить через KuoteX?",
            buildBlockConfirmationMessage("Иван")
        )
        assertEquals(
            "Запретить пользователю писать Вам сообщения и звонить через KuoteX?",
            buildBlockConfirmationMessage("   ")
        )
    }

    @Test
    fun resolvePeerPhoneCountry_requiresValidInternationalPrefix() {
        val indonesia = resolvePeerPhoneCountry("+62 812 3456 7890")
        assertNotNull(indonesia)
        assertEquals("Индонезия", indonesia?.nameRu)

        val russia = resolvePeerPhoneCountry("+79991234567")
        assertNotNull(russia)
        assertEquals("+7", russia?.dialCode)

        assertNull(resolvePeerPhoneCountry(null))
        assertNull(resolvePeerPhoneCountry(""))
        assertNull(resolvePeerPhoneCountry("89991234567"))
        assertNull(resolvePeerPhoneCountry("+123"))
    }

    @Test
    fun formatPeerRegistrationMonth_formatsRussianMonthAndYear() {
        assertNull(formatPeerRegistrationMonth(null))
        assertNull(formatPeerRegistrationMonth(0L))

        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2023, Calendar.JULY, 15, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val formatted = formatPeerRegistrationMonth(cal.timeInMillis)
        assertNotNull(formatted)
        assertEquals("Июль 2023", formatted)
    }
}
