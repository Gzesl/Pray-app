package com.example.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.AlarmKind
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerType
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.ChronometerGold
import com.example.ui.theme.DailyPrayerAlarmTheme
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.HairlineActive
import com.example.ui.theme.SageSecondary
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

class AlarmRingingActivity : ComponentActivity() {

    private val ringingEndedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenBehavior()
        enableEdgeToEdge()

        ContextCompat.registerReceiver(
            this,
            ringingEndedReceiver,
            IntentFilter(AlarmRingingService.ACTION_RINGING_ENDED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        renderIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderIntent(intent)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(ringingEndedReceiver) }
        super.onDestroy()
    }

    private fun configureLockScreenBehavior() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun renderIntent(intent: Intent?) {
        val prayerType = PrayerType.fromId(
            intent?.getStringExtra(PrayerAlarmScheduler.EXTRA_PRAYER_ID)
        )
        val customLabel = intent?.getStringExtra(PrayerAlarmScheduler.EXTRA_CUSTOM_LABEL)
            ?: prayerType.defaultReminderLabel
        val offsetMinutes = intent?.getIntExtra(
            PrayerAlarmScheduler.EXTRA_OFFSET_MINUTES,
            PrayerAlarmConfig.DEFAULT_OFFSET_MINUTES,
        ) ?: PrayerAlarmConfig.DEFAULT_OFFSET_MINUTES
        val snoozeDuration = intent?.getIntExtra(
            PrayerAlarmScheduler.EXTRA_SNOOZE_DURATION,
            5,
        ) ?: 5
        val snoozeMax = intent?.getIntExtra(
            PrayerAlarmScheduler.EXTRA_SNOOZE_MAX_COUNT,
            3,
        ) ?: 3
        val snoozeCount = intent?.getIntExtra(
            PrayerAlarmScheduler.EXTRA_SNOOZE_CURRENT_COUNT,
            0,
        ) ?: 0
        val isTest = intent?.getBooleanExtra(PrayerAlarmScheduler.EXTRA_IS_TEST, false) ?: false
        val kind = AlarmKind.fromId(intent?.getStringExtra(PrayerAlarmScheduler.EXTRA_ALARM_KIND))
        val eventTimeMillis = intent?.getLongExtra(PrayerAlarmScheduler.EXTRA_EVENT_TIME_MILLIS, 0L) ?: 0L
        val playsAdhan = com.example.model.AlertSound.fromId(
            intent?.getStringExtra(PrayerAlarmScheduler.EXTRA_SOUND_MODE),
        ) == com.example.model.AlertSound.ADHAN && com.example.audio.AdhanAudioStore.hasAdhan(this)

        setContent {
            DailyPrayerAlarmTheme {
                AlarmRingingScreen(
                    prayerType = prayerType,
                    customLabel = customLabel,
                    offsetMinutes = offsetMinutes,
                    kind = kind,
                    eventTimeMillis = if (isTest) 0L else eventTimeMillis,
                    snoozeDuration = snoozeDuration,
                    canSnooze = !isTest && kind != AlarmKind.ADHAN_CALL && snoozeCount < snoozeMax,
                    isTest = isTest,
                    playsAdhan = playsAdhan,
                    onDismiss = {
                        sendServiceAction(AlarmRingingService.ACTION_DISMISS)
                        finish()
                    },
                    onSnooze = {
                        sendServiceAction(AlarmRingingService.ACTION_SNOOZE)
                        finish()
                    },
                )
            }
        }
    }

    private fun sendServiceAction(action: String) {
        val intent = Intent(this, AlarmRingingService::class.java).apply {
            this.action = action
        }
        startService(intent)
    }
}

@Composable
private fun AlarmRingingScreen(
    prayerType: PrayerType,
    customLabel: String,
    offsetMinutes: Int,
    kind: AlarmKind,
    eventTimeMillis: Long,
    snoozeDuration: Int,
    canSnooze: Boolean,
    isTest: Boolean,
    playsAdhan: Boolean = false,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit,
) {
    var currentTime by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            currentTime = LocalTime.now()
            delay(1000L)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "ringing_pulse")
    val pulseRadius by pulseTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_radius",
    )

    val timeFormatted = remember(currentTime) {
        currentTime.format(DateTimeFormatter.ofPattern("HH:mm"))
    }
    val secondsFormatted = remember(currentTime) {
        currentTime.format(DateTimeFormatter.ofPattern(":ss"))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .systemBarsPadding()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top badge
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = prayerType.arabicName,
                    tint = ChronometerGold,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = when {
                        isTest -> stringResource(R.string.ringing_test_subtitle)
                        kind == AlarmKind.ADHAN_CALL ->
                            stringResource(R.string.ringing_adhan_call, prayerType.arabicName)
                        kind == AlarmKind.IQAMAH && offsetMinutes > 0 -> stringResource(
                            R.string.ringing_before_iqamah,
                            prayerType.arabicName,
                            offsetMinutes,
                        )
                        kind == AlarmKind.IQAMAH ->
                            stringResource(R.string.ringing_at_iqamah, prayerType.arabicName)
                        else -> stringResource(
                            R.string.ringing_before_adhan,
                            prayerType.arabicName,
                            abs(offsetMinutes),
                        )
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = EmeraldPulse,
                    textAlign = TextAlign.Center,
                )

                // Live time left until the Adhan / Iqamah moment
                if (eventTimeMillis > 0L) {
                    val nowMillis = remember(currentTime) { System.currentTimeMillis() }
                    val isIqamah = kind == AlarmKind.IQAMAH
                    Text(
                        text = if (eventTimeMillis > nowMillis) {
                            stringResource(
                                if (isIqamah) R.string.remaining_to_iqamah else R.string.remaining_to_adhan,
                                RemainingTimeFormatter.clock(eventTimeMillis, nowMillis),
                                prayerType.arabicName,
                            )
                        } else if (isIqamah) {
                            stringResource(R.string.ringing_at_iqamah, prayerType.arabicName)
                        } else {
                            stringResource(R.string.ringing_adhan_call, prayerType.arabicName)
                        },
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = ChronometerGold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("ringing_remaining_text"),
                    )
                }
            }

            // Center Chronometer Halo + Current Time + Reminder Label
            Box(
                modifier = Modifier.size(280.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxRadius = size.minDimension / 2f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ChronometerGold.copy(alpha = 0.22f * pulseRadius),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = maxRadius,
                        ),
                        radius = maxRadius,
                        center = center,
                    )
                    drawCircle(
                        color = HairlineActive,
                        radius = maxRadius * 0.88f,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    drawCircle(
                        color = ChronometerGold.copy(alpha = 0.7f),
                        radius = maxRadius * 0.88f * pulseRadius,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = timeFormatted,
                            style = MaterialTheme.typography.displayLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = secondsFormatted,
                            style = MaterialTheme.typography.headlineMedium,
                            color = SageSecondary,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = customLabel,
                        style = MaterialTheme.typography.headlineMedium,
                        color = ChronometerGold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

            // Bottom Dismiss / Snooze Controls
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .testTag("dismiss_alarm_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ChronometerGold,
                        contentColor = AmoledBlack,
                    ),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Icon(
                        imageVector = Icons.Filled.AlarmOff,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 10.dp),
                    )
                    Text(
                        text = stringResource(if (playsAdhan) R.string.stop_adhan else R.string.dismiss_alarm),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }

                if (canSnooze) {
                    OutlinedButton(
                        onClick = onSnooze,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("snooze_alarm_button"),
                        shape = MaterialTheme.shapes.large,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onBackground,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Snooze,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 10.dp),
                        )
                        Text(
                            text = stringResource(R.string.snooze_alarm, snoozeDuration),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        }
    }
}
