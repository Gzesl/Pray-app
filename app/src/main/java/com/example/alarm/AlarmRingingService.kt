package com.example.alarm

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.audio.AdhanAudioStore
import com.example.model.AlarmKind
import com.example.model.AlertSound
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerType
import kotlin.math.abs

class AlarmRingingService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var focusRequest: AudioFocusRequest? = null
    private val handler = Handler(Looper.getMainLooper())
    private val autoSilenceRunnable = Runnable { stopAlarmService() }

    /** True between the start of a ring and its dismiss / snooze / auto-silence. */
    private var hasActiveAlarm = false

    /** Extras of the alarm that is ringing now (used for snooze and the full-screen UI). */
    private var currentExtras: Bundle = Bundle()
    private var currentPrayerType: PrayerType = PrayerType.FAJR
    private var currentKind: AlarmKind = AlarmKind.ADHAN
    private var currentLabel: String = PrayerType.FAJR.defaultReminderLabel
    private var currentOffsetMinutes: Int = PrayerAlarmConfig.DEFAULT_OFFSET_MINUTES
    private var currentVibrationEnabled: Boolean = true
    private var currentSoundUriString: String? = null
    private var currentSoundMode: AlertSound = AlertSound.TONE
    private var currentEventTimeMillis: Long = 0L
    private var currentSnoozeDuration: Int = 5
    private var currentSnoozeMaxCount: Int = 3
    private var currentSnoozeCount: Int = 0
    private var isTestAlarm: Boolean = false

    /** True while the Adhan recording itself is playing (it is never cut by another alarm). */
    private var isPlayingAdhan = false

    /** An alarm that arrived during the Adhan; it rings as soon as the Adhan ends. */
    private var queuedAlarm: Bundle? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NotificationChannels.ensureCreated(this)

        // Restarted by the system with no alarm to play (or an empty start): never ring a
        // placeholder alarm, just go away cleanly.
        if (intent == null) {
            if (!hasActiveAlarm) stopSelf(startId)
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_DISMISS -> {
                queuedAlarm = null
                stopAlarmService()
                return START_NOT_STICKY
            }

            ACTION_SNOOZE -> {
                if (hasActiveAlarm && canSnooze()) {
                    PrayerAlarmScheduler(applicationContext).scheduleSnoozeAlarm(
                        ringingExtras = currentExtras,
                        prayerType = currentPrayerType,
                        kind = currentKind,
                        snoozeMinutes = currentSnoozeDuration,
                        nextSnoozeCount = currentSnoozeCount + 1,
                    )
                }
                queuedAlarm = null
                stopAlarmService()
                return START_NOT_STICKY
            }

            else -> {
                val incoming = intent?.extras ?: Bundle()
                val incomingIsAdhan = AlertSound.fromId(
                    incoming.getString(PrayerAlarmScheduler.EXTRA_SOUND_MODE),
                ) == AlertSound.ADHAN
                if (isPlayingAdhan && !incomingIsAdhan) {
                    // Don't interrupt the call to prayer: ring this one right after it.
                    queuedAlarm = incoming
                    return START_NOT_STICKY
                }
                startRinging(incoming)
                return START_NOT_STICKY
            }
        }
    }

    private fun startRinging(extras: Bundle) {
        readExtras(extras)
        hasActiveAlarm = true
        startForeground(ALARM_NOTIFICATION_ID, buildRingingNotification())
        startAudioAndVibration()
        launchFullScreenActivity()

        handler.removeCallbacks(autoSilenceRunnable)
        handler.postDelayed(autoSilenceRunnable, AUTO_SILENCE_MS)
    }

    private fun readExtras(extras: Bundle) {
        currentExtras = Bundle(extras)
        currentPrayerType = PrayerType.fromId(extras.getString(PrayerAlarmScheduler.EXTRA_PRAYER_ID))
        currentKind = AlarmKind.fromId(extras.getString(PrayerAlarmScheduler.EXTRA_ALARM_KIND))
        currentLabel = extras.getString(PrayerAlarmScheduler.EXTRA_CUSTOM_LABEL)
            ?: currentPrayerType.defaultReminderLabel
        currentOffsetMinutes = extras.getInt(
            PrayerAlarmScheduler.EXTRA_OFFSET_MINUTES,
            PrayerAlarmConfig.DEFAULT_OFFSET_MINUTES,
        )
        currentVibrationEnabled = extras.getBoolean(PrayerAlarmScheduler.EXTRA_VIBRATION_ENABLED, true)
        currentSoundUriString = extras.getString(PrayerAlarmScheduler.EXTRA_SOUND_URI)
        currentSoundMode = AlertSound.fromId(extras.getString(PrayerAlarmScheduler.EXTRA_SOUND_MODE))
        currentEventTimeMillis = extras.getLong(PrayerAlarmScheduler.EXTRA_EVENT_TIME_MILLIS, 0L)
        currentSnoozeDuration = extras.getInt(PrayerAlarmScheduler.EXTRA_SNOOZE_DURATION, 5)
        currentSnoozeMaxCount = extras.getInt(PrayerAlarmScheduler.EXTRA_SNOOZE_MAX_COUNT, 3)
        currentSnoozeCount = extras.getInt(PrayerAlarmScheduler.EXTRA_SNOOZE_CURRENT_COUNT, 0)
        isTestAlarm = extras.getBoolean(PrayerAlarmScheduler.EXTRA_IS_TEST, false)
    }

    private fun willPlayAdhan(): Boolean =
        currentSoundMode == AlertSound.ADHAN && AdhanAudioStore.hasAdhan(this)

    private fun canSnooze(): Boolean =
        !isTestAlarm && currentKind != AlarmKind.ADHAN_CALL && currentSnoozeCount < currentSnoozeMaxCount

    private fun subtitleText(): String = when {
        isTestAlarm -> getString(R.string.ringing_test_subtitle)
        currentKind == AlarmKind.ADHAN_CALL ->
            getString(R.string.ringing_adhan_call, currentPrayerType.arabicName)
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

    private fun buildRingingNotification(): Notification {
        val fullScreenIntent = buildRingingActivityIntent()
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            9001,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val dismissPendingIntent = PendingIntent.getService(
            this,
            9002,
            Intent(this, AlarmRingingService::class.java).apply { action = ACTION_DISMISS },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val snoozePendingIntent = PendingIntent.getService(
            this,
            9003,
            Intent(this, AlarmRingingService::class.java).apply { action = ACTION_SNOOZE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val remaining = RemainingTimeFormatter.notificationText(
            context = this,
            kind = currentKind,
            prayerName = currentPrayerType.arabicName,
            eventTimeMillis = currentEventTimeMillis,
            nowMillis = System.currentTimeMillis(),
        )
        val body = listOfNotNull(subtitleText(), remaining).joinToString("\n")

        val builder = NotificationCompat.Builder(this, NotificationChannels.ALARM_RINGING_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(currentLabel)
            .setContentText(remaining ?: subtitleText())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .addAction(
                0,
                getString(if (willPlayAdhan()) R.string.stop_adhan else R.string.dismiss_alarm),
                dismissPendingIntent,
            )

        // Live countdown to the Adhan / Iqamah moment, readable at a glance
        if (!isTestAlarm && currentEventTimeMillis > System.currentTimeMillis()) {
            builder.setWhen(currentEventTimeMillis)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }

        if (canSnooze()) {
            builder.addAction(
                0,
                getString(R.string.snooze_alarm, currentSnoozeDuration),
                snoozePendingIntent,
            )
        }

        return builder.build()
    }

    private fun launchFullScreenActivity() {
        runCatching { startActivity(buildRingingActivityIntent()) }
    }

    private fun buildRingingActivityIntent(): Intent =
        Intent(this, AlarmRingingActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtras(currentExtras)
        }

    private fun startAudioAndVibration() {
        stopAudioAndVibration()
        requestAudioFocus()

        val adhanFile = AdhanAudioStore.file(this)
        val playAdhan = currentSoundMode == AlertSound.ADHAN && AdhanAudioStore.hasAdhan(this)
        isPlayingAdhan = playAdhan && startPlayer(Uri.fromFile(adhanFile), looping = false)

        if (!isPlayingAdhan) {
            // Alarm tone (custom pick, else the system alarm tone) — also the fallback when the
            // Adhan file is missing or cannot be played, so an alarm is never silent.
            val custom = currentSoundUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
            val systemTone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val started = custom != null && startPlayer(custom, looping = true)
            if (!started && systemTone != null) startPlayer(systemTone, looping = true)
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
            // The Adhan gets one short pattern; tones vibrate until stopped
            if (isPlayingAdhan) {
                vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 650, 450, 650), -1))
            } else {
                vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 650, 450), 0))
            }
        }
    }

    private fun startPlayer(uri: Uri, looping: Boolean): Boolean = runCatching {
        mediaPlayer = MediaPlayer().apply {
            setAudioAttributes(ALARM_AUDIO_ATTRIBUTES)
            setDataSource(this@AlarmRingingService, uri)
            isLooping = looping
            if (!looping) {
                setOnCompletionListener { onAdhanFinished() }
                setOnErrorListener { _, _, _ ->
                    onAdhanFinished()
                    true
                }
            }
            prepare()
            start()
        }
        true
    }.getOrElse {
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        false
    }

    /** The Adhan ended: ring any alarm that waited for it, otherwise finish. */
    private fun onAdhanFinished() {
        isPlayingAdhan = false
        val next = queuedAlarm
        queuedAlarm = null
        if (next != null) startRinging(next) else stopAlarmService()
    }

    private fun requestAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(ALARM_AUDIO_ATTRIBUTES)
            .setOnAudioFocusChangeListener { } // alarms keep playing; others duck/pause
            .build()
        runCatching { am.requestAudioFocus(request) }
        focusRequest = request
    }

    private fun abandonAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        focusRequest?.let { runCatching { am.abandonAudioFocusRequest(it) } }
        focusRequest = null
    }

    private fun stopAudioAndVibration() {
        runCatching {
            mediaPlayer?.apply {
                setOnCompletionListener(null)
                setOnErrorListener(null)
                if (isPlaying) stop()
                release()
            }
        }
        mediaPlayer = null
        isPlayingAdhan = false
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    private fun stopAlarmService() {
        hasActiveAlarm = false
        handler.removeCallbacks(autoSilenceRunnable)
        stopAudioAndVibration()
        abandonAudioFocus()
        sendBroadcast(Intent(ACTION_RINGING_ENDED).setPackage(packageName))
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(ALARM_NOTIFICATION_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoSilenceRunnable)
        stopAudioAndVibration()
        abandonAudioFocus()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_ALARM = "com.example.action.START_ALARM"
        const val ACTION_DISMISS = "com.example.action.DISMISS_ALARM"
        const val ACTION_SNOOZE = "com.example.action.SNOOZE_ALARM"
        const val ACTION_RINGING_ENDED = "com.example.action.RINGING_ENDED"
        private const val ALARM_NOTIFICATION_ID = 7701
        private const val AUTO_SILENCE_MS = 5 * 60 * 1000L

        private val ALARM_AUDIO_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}
