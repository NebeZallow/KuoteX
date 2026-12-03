package com.example.utils

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Lightweight ThreadLocal date/time formatters so scrolling RecyclerViews/LazyColumns
 * never allocate SimpleDateFormat or Calendar instances per row on the main thread.
 */
object ChatDateTimeFormatter {

    private val timeFormatThreadLocal = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("HH:mm", Locale.getDefault())
    }

    private val dayOfWeekFormatThreadLocal = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("EEE", Locale("ru"))
    }

    private val shortDateFormatThreadLocal = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("dd.MM", Locale.getDefault())
    }

    private val msgCalThreadLocal = object : ThreadLocal<Calendar>() {
        override fun initialValue(): Calendar = Calendar.getInstance()
    }

    private val nowCalThreadLocal = object : ThreadLocal<Calendar>() {
        override fun initialValue(): Calendar = Calendar.getInstance()
    }

    fun formatMessageTime(timestamp: Long): String {
        val fmt = timeFormatThreadLocal.get() ?: SimpleDateFormat("HH:mm", Locale.getDefault())
        return fmt.format(Date(timestamp))
    }

    fun formatChatListTimestamp(timestamp: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (timestamp <= 0L) return ""
        val date = Date(timestamp)
        val nowCal = (nowCalThreadLocal.get() ?: Calendar.getInstance()).apply { timeInMillis = nowMillis }
        val msgCal = (msgCalThreadLocal.get() ?: Calendar.getInstance()).apply { time = date }
        val diff = nowMillis - timestamp

        return when {
            nowCal.get(Calendar.YEAR) == msgCal.get(Calendar.YEAR) &&
                nowCal.get(Calendar.DAY_OF_YEAR) == msgCal.get(Calendar.DAY_OF_YEAR) -> {
                (timeFormatThreadLocal.get() ?: SimpleDateFormat("HH:mm", Locale.getDefault())).format(date)
            }
            diff in 0 until (7 * 86_400_000L) -> {
                (dayOfWeekFormatThreadLocal.get() ?: SimpleDateFormat("EEE", Locale("ru"))).format(date)
            }
            else -> {
                (shortDateFormatThreadLocal.get() ?: SimpleDateFormat("dd.MM", Locale.getDefault())).format(date)
            }
        }
    }
}
