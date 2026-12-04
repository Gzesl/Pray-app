package com.example.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.example.R

object NotificationChannels {
    const val ALARM_RINGING_CHANNEL_ID = "daily_prayer_alarm_ringing"

    fun ensureCreated(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = manager.getNotificationChannel(ALARM_RINGING_CHANNEL_ID)
        if (existing != null) return

        val alarmChannel = NotificationChannel(
            ALARM_RINGING_CHANNEL_ID,
            context.getString(R.string.alarm_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.alarm_channel_desc)
            enableLights(true)
            // Sound and vibration are handled directly by AlarmRingingService via USAGE_ALARM
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(alarmChannel)
    }
}
