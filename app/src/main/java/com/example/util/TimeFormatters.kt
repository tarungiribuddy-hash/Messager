package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object TimeFormatters {

    fun formatRelative(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diff = (nowMillis - timestampMillis).coerceAtLeast(0L)
        val minutes = diff / 60_000L
        val hours = minutes / 60L

        return when {
            minutes < 1 -> "Now"
            minutes < 60 -> "${minutes}m"
            isSameDay(timestampMillis, nowMillis) -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestampMillis))
            isYesterday(timestampMillis, nowMillis) -> "Yesterday"
            hours < 24 * 6 -> SimpleDateFormat("EEE", Locale.getDefault()).format(Date(timestampMillis))
            else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timestampMillis))
        }
    }

    fun formatMessageTime(timestampMillis: Long): String =
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestampMillis))

    fun formatDateDivider(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): String = when {
        isSameDay(timestampMillis, nowMillis) -> "Today"
        isYesterday(timestampMillis, nowMillis) -> "Yesterday"
        else -> SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(timestampMillis))
    }

    fun formatCurrencyTotal(symbol: String, value: Double): String {
        val formatted = if (value % 1.0 == 0.0) {
            String.format(Locale.US, "%,.0f", value)
        } else {
            String.format(Locale.US, "%,.2f", value)
        }
        return "$symbol$formatted"
    }

    private fun isSameDay(a: Long, b: Long): Boolean {
        val ca = Calendar.getInstance().apply { timeInMillis = a }
        val cb = Calendar.getInstance().apply { timeInMillis = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
            ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
    }

    private fun isYesterday(ts: Long, now: Long): Boolean {
        val yesterday = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val target = Calendar.getInstance().apply { timeInMillis = ts }
        return target.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR)
    }
}
