package com.example.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object TimeFormatters {

    private const val DAY_MILLIS = 86_400_000L

    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("h:mm a", Locale.getDefault())
    }
    private val weekdayFormat = ThreadLocal.withInitial {
        SimpleDateFormat("EEE", Locale.getDefault())
    }
    private val monthDayFormat = ThreadLocal.withInitial {
        SimpleDateFormat("d MMM", Locale.getDefault())
    }
    private val dividerFormat = ThreadLocal.withInitial {
        SimpleDateFormat("EEE, d MMM", Locale.getDefault())
    }

    fun formatRelative(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diff = (nowMillis - timestampMillis).coerceAtLeast(0L)
        val minutes = diff / 60_000L
        val hours = minutes / 60L

        return when {
            minutes < 1 -> "Now"
            minutes < 60 -> "${minutes}m"
            else -> {
                val tz = TimeZone.getDefault()
                val targetDay = localEpochDay(timestampMillis, tz)
                val today = localEpochDay(nowMillis, tz)
                when {
                    targetDay == today -> timeFormat.get()!!.format(Date(timestampMillis))
                    targetDay == today - 1L -> "Yesterday"
                    hours < 24 * 6 -> weekdayFormat.get()!!.format(Date(timestampMillis))
                    else -> monthDayFormat.get()!!.format(Date(timestampMillis))
                }
            }
        }
    }

    fun formatMessageTime(timestampMillis: Long): String =
        timeFormat.get()!!.format(Date(timestampMillis))

    fun formatDateDivider(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val tz = TimeZone.getDefault()
        val targetDay = localEpochDay(timestampMillis, tz)
        val today = localEpochDay(nowMillis, tz)
        return when {
            targetDay == today -> "Today"
            targetDay == today - 1L -> "Yesterday"
            else -> dividerFormat.get()!!.format(Date(timestampMillis))
        }
    }

    fun formatCurrencyTotal(symbol: String, value: Double): String {
        val formatted = if (value % 1.0 == 0.0) {
            String.format(Locale.US, "%,.0f", value)
        } else {
            String.format(Locale.US, "%,.2f", value)
        }
        return "$symbol$formatted"
    }

    private fun localEpochDay(timestampMillis: Long, tz: TimeZone): Long =
        Math.floorDiv(timestampMillis + tz.getOffset(timestampMillis), DAY_MILLIS)
}
