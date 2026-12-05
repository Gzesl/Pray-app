package com.example.alarm

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.model.AlarmKind
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerType
import kotlin.math.abs

class AlarmRingingService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    private val autoSilenceRunnable = Runnable { stopAlarmService() }

    private var currentPrayerType: PrayerType = PrayerType.FAJR
    private var currentLabel: String = PrayerType.FAJR.defaultReminderLabel
    private var currentOffsetMinutes: Int = PrayerAlarmConfig.DEFAULT_OFFSET_MINUTES
    private var currentVibrationEnabled: Boolean = true
    private var currentSoundUriString: String? = null
    private var currentSnoozeDuration: Int = 5
    private var currentSnoozeMaxCount: Int = 3
    private var currentSnoozeCount: Int = 0
    private var isTestAlarm: Boolean = false
    private var currentKind: AlarmKind = AlarmKind.ADHAN

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NotificationChannels.ensureCreated(this)

        when (intent?.action) {
            ACTION_DISMISS -> {
                stopAlarmService()
                return START_NOT_STICKY
            }

            ACTION_SNOOZE -> {
                if (!isTestAlarm && currentSnoozeCount < currentSnoozeMaxCount) {
                    val base = PrayerAlarmConfig(
                        prayerType = currentPrayerType,
                        enabled = true,
                        vibrationEnabled = currentVibrationEnabled,
                        soundUriString = currentSoundUriString,
                        snoozeDurationMinutes = currentSnoozeDuration,
                        snoozeMaxCount = currentSnoozeMaxCount,
                    )
                    // Snoozing keeps the ringing alarm's own label/minutes and kind
                    val config = if (currentKind == AlarmKind.IQAMAH) {
                        base.copy(
                            iqamahEnabled = true,
                            iqamahLabel = currentLabel,
                            iqamahReminderMinutes = currentOffsetMinutes,
                        )
                    } else {
                        base.copy(offsetMinutes = currentOffsetMinutes, customLabel = currentLabel)
                    }
                    PrayerAlarmScheduler(applicationContext).scheduleSnoozeAlarm(
                        prayerType = currentPrayerType,
                        config = config,
                        nextSnoozeCount = currentSnoozeCount + 1,
                        kind = currentKind,
                    )
                }
                stopAlarmService()
                return START_NOT_STICKY
            }

            else -> {
                extractExtras(intent)
                val notification = buildRingingNotification()
                startForeground(ALARM_NOTIFICATION_ID, notification)
                startAudioAndVibration()
                launchFullScreenActivity()

                handler.removeCallbacks(autoSilenceRunnable)
                handler.postDelayed(autoSilenceRunnable, AUTO_SILENCE_MS)
                return START_STICKY
            }
        }
    }

    private fun extractExtras(intent: Intent?) {
        currentPrayerType = PrayerType.fromId(
            intent?.getStringExtra(PrayerAlarmScheduler.EXTRA_PRAYER_ID)
        )
        currentLabel = intent?.getStringExtra(PrayerAlarmScheduler.EXTRA_CUSTOM_LABEL)
            ?: currentPrayerType.defaultReminderLabel
        currentOffsetMinutes = intent?.getIntExtra(
            PrayerAlarmScheduler.EXTRA_OFFSET_MINUTES,
            PrayerAlarmConfig.DEFAULT_OFFSET_MINUTES,
        ) ?: PrayerAlarmConfig.DEFAULT_OFFSET_MINUTES
        currentVibrationEnabled = intent?.getBooleanExtra(
            PrayerAlarmScheduler.EXTRA_VIBRATION_ENABLED,
            true,
        ) ?: true
        currentSoundUriString = intent?.getStringExtra(PrayerAlarmScheduler.EXTRA_SOUND_URI)
        currentSnoozeDuration = intent?.getIntExtra(
            PrayerAlarmScheduler.EXTRA_SNOOZE_DURATION,
            5,
        ) ?: 5
        currentSnoozeMaxCount = intent?.getIntExtra(
            PrayerAlarmScheduler.EXTRA_SNOOZE_MAX_COUNT,
            3,
        ) ?: 3
        currentSnoozeCount = intent?.getIntExtra(
            PrayerAlarmScheduler.EXTRA_SNOOZE_CURRENT_COUNT,
            0,
        ) ?: 0
        isTestAlarm = intent?.getBooleanExtra(PrayerAlarmScheduler.EXTRA_IS_TEST, false) ?: false
        currentKind = AlarmKind.fromId(intent?.getStringExtra(PrayerAlarmScheduler.EXTRA_ALARM_KIND))
    }

    private fun buildRingingNotification(): Notification {
        val fullScreenIntent = buildRingingActivityIntent()
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            9001,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val dismissIntent = Intent(this, AlarmRingingService::class.java).apply {
            action = ACTION_DISMISS
        }
        val dismissPendingIntent = PendingIntent.getService(
            this,
            9002,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeIntent = Intent(this, AlarmRingingService::class.java).apply {
            action = ACTION_SNOOZE
        }
        val snoozePendingIntent = PendingIntent.getService(
            this,
            9003,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val subtitle = when {
            isTestAlarm -> getString(R.string.ringing_test_subtitle)
            currentKind == AlarmKind.IQAMAH && currentOffsetMinutes > 0 -> getString(
                R.string.ringing_before_iqamah,
                currentPrayerType.arabicName,
                currentOffsetMinutes,
            )
            currentKind == AlarmKind.IQAMAH ->
                getString(R.string.ringing_at_iqamah, currentPrayerType.arabicName)
            else -> getString(
                R.string.ringing_before_adhan,
                currentPrayerType.arabicName,
                abs(currentOffsetMinutes),
            )
        }

        val builder = NotificationCompat.Builder(this, NotificationChannels.ALARM_RINGING_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(currentLabel)
            .setContentText(subtitle)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .addAction(0, getString(R.string.dismiss_alarm), dismissPendingIntent)

        if (!isTestAlarm && currentSnoozeCount < currentSnoozeMaxCount) {
            builder.addAction(
                0,
                getString(R.string.snooze_alarm, currentSnoozeDuration),
                snoozePendingIntent,
            )
        }

        return builder.build()
    }

    private fun launchFullScreenActivity() {
        runCatching {
            startActivity(buildRingingActivityIntent())
        }
    }

    private fun buildRingingActivityIntent(): Intent =
        Intent(this, AlarmRingingActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(PrayerAlarmScheduler.EXTRA_PRAYER_ID, currentPrayerType.id)
            putExtra(PrayerAlarmScheduler.EXTRA_CUSTOM_LABEL, currentLabel)
            putExtra(PrayerAlarmScheduler.EXTRA_OFFSET_MINUTES, currentOffsetMinutes)
            putExtra(PrayerAlarmScheduler.EXTRA_SNOOZE_DURATION, currentSnoozeDuration)
            putExtra(PrayerAlarmScheduler.EXTRA_SNOOZE_MAX_COUNT, currentSnoozeMaxCount)
            putExtra(PrayerAlarmScheduler.EXTRA_SNOOZE_CURRENT_COUNT, currentSnoozeCount)
            putExtra(PrayerAlarmScheduler.EXTRA_IS_TEST, isTestAlarm)
            putExtra(PrayerAlarmScheduler.EXTRA_ALARM_KIND, currentKind.id)
        }

    private fun startAudioAndVibration() {
        stopAudioAndVibration()

        val uri: Uri = currentSoundUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        runCatching {
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmRingingService, uri)
                isLooping = true
                prepare()
                start()
            }
        }

        if (currentVibrationEnabled) {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator = vib
            val pattern = longArrayOf(0, 650, 450)
            vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
        }
    }

    private fun stopAudioAndVibration() {
        runCatching {
            mediaPlayer?.apply {
                if (isPlaying) stop()
                release()
            }
        }
        mediaPlayer = null
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    private fun stopAlarmService() {
        handler.removeCallbacks(autoSilenceRunnable)
        stopAudioAndVibration()
        sendBroadcast(Intent(ACTION_RINGING_ENDED).setPackage(packageName))
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(ALARM_NOTIFICATION_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoSilenceRunnable)
        stopAudioAndVibration()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_ALARM = "com.example.action.START_ALARM"
        const val ACTION_DISMISS = "com.example.action.DISMISS_ALARM"
        const val ACTION_SNOOZE = "com.example.action.SNOOZE_ALARM"
        const val ACTION_RINGING_ENDED = "com.example.action.RINGING_ENDED"
        private const val ALARM_NOTIFICATION_ID = 7701
        private const val AUTO_SILENCE_MS = 5 * 60 * 1000L
    }
}
