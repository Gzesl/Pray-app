package com.example.alarm

import android.content.Context
import com.example.R
import com.example.model.AlarmKind

/** Arabic "time left until Adhan / Iqamah" texts for the ringing notification and screen. */
object RemainingTimeFormatter {

    /** Whole minutes left, rounded up so "1 minute" is shown until the moment itself. */
    fun minutesLeft(eventTimeMillis: Long, nowMillis: Long): Long =
        ((eventTimeMillis - nowMillis).coerceAtLeast(0L) + 59_999L) / 60_000L

    fun notificationText(
        context: Context,
        kind: AlarmKind,
        prayerName: String,
        eventTimeMillis: Long,
        nowMillis: Long,
    ): String? {
        if (eventTimeMillis <= 0L) return null
        val minutes = minutesLeft(eventTimeMillis, nowMillis)
        val isIqamah = kind == AlarmKind.IQAMAH
        return when {
            minutes > 0 -> context.getString(
                if (isIqamah) R.string.remaining_to_iqamah else R.string.remaining_to_adhan,
                context.getString(R.string.remaining_minutes, minutes.toInt()),
                prayerName,
            )
            isIqamah -> context.getString(R.string.ringing_at_iqamah, prayerName)
            else -> context.getString(R.string.ringing_adhan_call, prayerName)
        }
    }

    /** "12:05" style countdown for the full-screen ringing UI. */
    fun clock(eventTimeMillis: Long, nowMillis: Long): String {
        val totalSeconds = ((eventTimeMillis - nowMillis).coerceAtLeast(0L) + 999L) / 1000L
        return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
    }
}
