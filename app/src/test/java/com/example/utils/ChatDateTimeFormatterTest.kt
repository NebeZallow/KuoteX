package com.example.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ChatDateTimeFormatterTest {

    @Test
    fun `formatChatListTimestamp returns HH_mm for same day`() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 2, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val msgMillis = cal.timeInMillis
        val nowMillis = cal.apply { set(Calendar.HOUR_OF_DAY, 16) }.timeInMillis

        val formatted = ChatDateTimeFormatter.formatChatListTimestamp(msgMillis, nowMillis)
        assertTrue(formatted.contains(":"))
        assertEquals("14:30", formatted)
    }

    @Test
    fun `formatChatListTimestamp returns dd_MM for older than 7 days`() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 20, 12, 0, 0)
        }
        val oldCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 1, 9, 15, 0)
        }

        val formatted = ChatDateTimeFormatter.formatChatListTimestamp(oldCal.timeInMillis, nowCal.timeInMillis)
        assertEquals("01.12", formatted)
    }

    @Test
    fun `formatMessageTime formats hours and minutes cleanly`() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 2, 8, 5, 0)
        }
        assertEquals("08:05", ChatDateTimeFormatter.formatMessageTime(cal.timeInMillis))
    }
}
