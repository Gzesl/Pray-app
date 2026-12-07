package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AlarmKind
import com.example.model.QuickProfiles
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilterChip
import com.example.model.PrayerAlarmConfig
import com.example.model.PrayerTimelineItem
import com.example.model.PrayerType
import com.example.ui.theme.AlabasterPrimary
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.AlertCrimsonDim
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.ChronometerGold
import com.example.ui.theme.ChronometerGoldDim
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.EmeraldPulseDim
import com.example.ui.theme.HairlineActive
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SageSecondary
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val TIME_24H_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

@Composable
fun TimelineScreen(
    uiState: MainUiState,
    onTogglePrayer: (PrayerType, Boolean) -> Unit,
    onEditPrayer: (PrayerAlarmConfig) -> Unit,
    onRefreshClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onTestAlarmClick: () -> Unit,
    onApplyProfile: (String) -> Unit = {},
) {
    val hasPermissionIssue = !uiState.permissionStatus.exactAlarmsGranted ||
        !uiState.permissionStatus.notificationsGranted ||
        !uiState.permissionStatus.batteryUnrestricted

    Scaffold(
        containerColor = AmoledBlack,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AmoledBlack)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
            ) {
                // Top Chronometer Strip
                ChronometerHeaderStrip(
                    uiState = uiState,
                    onRefreshClick = onRefreshClick,
                    onOpenSettings = onOpenSettings,
                )

                HorizontalDivider(color = HairlineDivider, thickness = 1.dp)

                val statusText = uiState.statusBannerMessage
                    ?: if (uiState.isFetchingGps) stringResource(R.string.gps_fetching) else null

                // Main Daily Prayer Timeline
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("prayer_timeline_list"),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    if (statusText != null) {
                        item(key = "sync_status") {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ChronometerGold,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 8.dp)
                                    .testTag("sync_status_text"),
                            )
                            HorizontalDivider(color = HairlineDivider, thickness = 1.dp)
                        }
                    }

                    item(key = "quick_profiles") {
                        QuickProfilesRow(
                            activeProfileId = uiState.activeProfileId,
                            onApplyProfile = onApplyProfile,
                        )
                        HorizontalDivider(color = HairlineDivider, thickness = 1.dp)
                    }

                    if (hasPermissionIssue) {
                        item(key = "permission_warning") {
                            OneUiReliabilityBanner(onOpenSettings = onOpenSettings)
                            HorizontalDivider(color = HairlineDivider, thickness = 1.dp)
                        }
                    }

                    itemsIndexed(
                        items = uiState.timeline,
                        key = { _, item -> item.prayerType.id },
                    ) { index, item ->
                        PrayerTimelineRow(
                            item = item,
                            isFirst = index == 0,
                            isLast = index == uiState.timeline.lastIndex,
                            onRowClick = { onEditPrayer(item.config) },
                            onToggle = { enabled -> onTogglePrayer(item.prayerType, enabled) },
                        )
                        HorizontalDivider(color = HairlineDivider, thickness = 1.dp)
                    }

                    item(key = "timeline_footer") {
                        TimelineFooterBar(
                            onTestAlarmClick = onTestAlarmClick,
                            onOpenSettings = onOpenSettings,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChronometerHeaderStrip(
    uiState: MainUiState,
    onRefreshClick: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            ChronometerGold.copy(alpha = 0.11f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.25f, size.height * 0.65f),
                        radius = size.width * 0.75f,
                    )
                )
            }
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        // Row 1: App Title + City Pill + Action Icons
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = AlabasterPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenSettings)
                        .padding(vertical = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = null,
                        tint = EmeraldPulse,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = uiState.location.cityNameArabic,
                        style = MaterialTheme.typography.labelLarge,
                        color = EmeraldPulse,
                    )
                    Text(
                        text = "· ${stringResource(R.string.calc_method_umm_al_qura)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SageSecondary,
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onRefreshClick,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("refresh_schedule_button"),
                ) {
                    if (uiState.isSyncingOnline || uiState.isFetchingGps) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = ChronometerGold,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = stringResource(R.string.refresh_schedule),
                            tint = SageSecondary,
                        )
                    }
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("open_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.settings_content_desc),
                        tint = AlabasterPrimary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Row 2: Hijri + Gregorian Date & Source Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = listOf(uiState.hijriDateDisplay, uiState.gregorianDateDisplay)
                    .filter { it.isNotBlank() }
                    .joinToString("  •  "),
                style = MaterialTheme.typography.bodyMedium,
                color = SageSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(ElevatedSlate)
                    .border(1.dp, HairlineActive, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = uiState.source.arabicLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = SageSecondary,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Row 3: Live Chronometer Countdown Strip
        val next = uiState.nextEvent
        val eventTitle = when (next?.kind) {
            AlarmKind.IQAMAH -> stringResource(R.string.next_event_iqamah)
            AlarmKind.ADHAN_CALL -> stringResource(R.string.next_event_adhan_call)
            else -> stringResource(R.string.next_event_adhan)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianSurface)
                .border(
                    width = 1.dp,
                    color = if (next != null) ChronometerGold.copy(alpha = 0.35f) else HairlineDivider,
                    shape = RoundedCornerShape(12.dp),
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (next != null) {
                        "$eventTitle · ${next.prayerType.arabicName}"
                    } else {
                        stringResource(R.string.no_active_alarms)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (next != null) ChronometerGold else SageSecondary,
                )
                if (next != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = next.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AlabasterPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = uiState.countdownText,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 26.sp,
                        letterSpacing = 0.5.sp,
                    ),
                    color = if (next != null) ChronometerGold else MutedSlate,
                    modifier = Modifier.testTag("countdown_chronometer_text"),
                )
                if (next != null) {
                    Text(
                        text = stringResource(R.string.next_event_time_format, formatTime(next.at.toLocalTime())) +
                            if (next.at.toLocalDate().isAfter(java.time.LocalDate.now())) " (${stringResource(R.string.tomorrow_suffix)})" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = SageSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PrayerTimelineRow(
    item: PrayerTimelineItem,
    isFirst: Boolean,
    isLast: Boolean,
    onRowClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val isNext = item.isNextAlarm && item.config.enabled
    val rowBg by animateColorAsState(
        targetValue = if (isNext) ChronometerGold.copy(alpha = 0.06f) else AmoledBlack,
        label = "row_bg",
    )

    val alarmTimeColor = when {
        !item.config.enabled -> MutedSlate
        isNext -> ChronometerGold
        else -> AlabasterPrimary
    }

    val offsetLabel = when {
        item.config.offsetMinutes < 0 -> stringResource(
            R.string.offset_before_format,
            abs(item.config.offsetMinutes),
        )
        item.config.offsetMinutes > 0 -> stringResource(
            R.string.offset_after_format,
            item.config.offsetMinutes,
        )
        else -> stringResource(R.string.offset_exact)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(onClick = onRowClick)
            .padding(horizontal = 20.dp)
            .testTag("prayer_row_${item.prayerType.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Chronometer Vertical Timeline Rail
        Canvas(
            modifier = Modifier
                .width(24.dp)
                .height(92.dp),
        ) {
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val railColor = HairlineActive

            if (!isFirst) {
                drawLine(
                    color = railColor,
                    start = Offset(centerX, 0f),
                    end = Offset(centerX, centerY - 10.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
            if (!isLast) {
                drawLine(
                    color = railColor,
                    start = Offset(centerX, centerY + 10.dp.toPx()),
                    end = Offset(centerX, size.height),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }

            when {
                isNext -> {
                    drawCircle(
                        color = ChronometerGold.copy(alpha = 0.25f),
                        radius = 11.dp.toPx(),
                        center = Offset(centerX, centerY),
                    )
                    drawCircle(
                        color = ChronometerGold,
                        radius = 5.5.dp.toPx(),
                        center = Offset(centerX, centerY),
                    )
                }
                item.config.enabled -> {
                    drawCircle(
                        color = EmeraldPulse,
                        radius = 4.5.dp.toPx(),
                        center = Offset(centerX, centerY),
                    )
                }
                else -> {
                    drawCircle(
                        color = MutedSlate,
                        radius = 4.5.dp.toPx(),
                        center = Offset(centerX, centerY),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Prayer Name + Custom Label + Adhan Time
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.prayerType.arabicName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (item.config.enabled) AlabasterPrimary else SageSecondary,
                )

                // Offset Pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            when {
                                !item.config.enabled -> ElevatedSlate
                                isNext -> ChronometerGoldDim
                                else -> EmeraldPulseDim
                            }
                        )
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = offsetLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            !item.config.enabled -> MutedSlate
                            isNext -> ChronometerGold
                            else -> EmeraldPulse
                        },
                    )
                }

                if (item.isScheduledForTomorrow && item.config.enabled) {
                    Text(
                        text = stringResource(R.string.tomorrow_suffix),
                        style = MaterialTheme.typography.labelSmall,
                        color = SageSecondary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(3.dp))

            Text(
                text = item.config.customLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = if (item.config.enabled) SageSecondary else MutedSlate,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "${stringResource(R.string.adhan_time_label)} ${formatTime(item.adhanTime)}",
                style = MaterialTheme.typography.labelMedium,
                color = MutedSlate,
            )

            val iqamahAlarm = item.displayIqamahAlarmTime
            if (item.config.iqamahEnabled && iqamahAlarm != null) {
                Text(
                    text = "${stringResource(R.string.iqamah_alarm_time_label)} ${formatTime(iqamahAlarm)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.config.enabled) EmeraldPulse else MutedSlate,
                    modifier = Modifier.testTag("iqamah_time_${item.prayerType.id}"),
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        // Calculated Alarm Time (High-Contrast Tabular Numerals)
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.padding(end = 10.dp),
        ) {
            Text(
                text = formatTime(item.displayAlarmTime),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = alarmTimeColor,
            )
            Text(
                text = stringResource(R.string.alarm_time_label),
                style = MaterialTheme.typography.labelSmall,
                color = if (item.config.enabled) SageSecondary else MutedSlate,
            )
        }

        // Per-Prayer Enable Switch
        Switch(
            checked = item.config.enabled,
            onCheckedChange = onToggle,
            modifier = Modifier.testTag("prayer_switch_${item.prayerType.id}"),
            colors = SwitchDefaults.colors(
                checkedThumbColor = AmoledBlack,
                checkedTrackColor = if (isNext) ChronometerGold else EmeraldPulse,
                uncheckedThumbColor = SageSecondary,
                uncheckedTrackColor = ElevatedSlate,
                uncheckedBorderColor = HairlineActive,
            ),
        )
    }
}

@Composable
private fun OneUiReliabilityBanner(
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(AlertCrimsonDim.copy(alpha = 0.65f))
            .clickable(onClick = onOpenSettings)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("permission_warning_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.WarningAmber,
            contentDescription = null,
            tint = AlertCrimson,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = "بعض صلاحيات التنبيه أو البطارية غير مفعّلة لضمان دقة الرنين على One UI",
            style = MaterialTheme.typography.bodyMedium,
            color = AlabasterPrimary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.perm_open_settings),
            style = MaterialTheme.typography.labelLarge,
            color = ChronometerGold,
        )
    }
}

@Composable
private fun TimelineFooterBar(
    onTestAlarmClick: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianSurface)
                    .border(1.dp, HairlineActive, RoundedCornerShape(12.dp))
                    .clickable(onClick = onTestAlarmClick)
                    .padding(horizontal = 12.dp)
                    .testTag("footer_test_alarm_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    tint = ChronometerGold,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.test_alarm_button),
                    style = MaterialTheme.typography.labelLarge,
                    color = AlabasterPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianSurface)
                    .border(1.dp, HairlineActive, RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 16.dp)
                    .testTag("footer_settings_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    tint = EmeraldPulse,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = AlabasterPrimary,
                )
            }
        }

        Text(
            text = stringResource(R.string.daily_reschedule_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MutedSlate,
        )
    }
}

private fun formatTime(time: LocalTime): String = rememberOrFormat(time)

private fun rememberOrFormat(time: LocalTime): String = time.format(TIME_24H_FORMATTER)

/** One-tap switch between saved timing profiles ("الأوضاع السريعة"). */
@Composable
private fun QuickProfilesRow(
    activeProfileId: String,
    onApplyProfile: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.quick_profiles_title),
            style = MaterialTheme.typography.labelLarge,
            color = SageSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickProfiles.ORDER.forEach { id ->
                val selected = id == activeProfileId
                FilterChip(
                    selected = selected,
                    onClick = { if (!selected) onApplyProfile(id) },
                    label = {
                        Text(
                            text = QuickProfiles.defaultName(id),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                    modifier = Modifier.testTag("profile_chip_$id"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ChronometerGoldDim,
                        selectedLabelColor = ChronometerGold,
                        labelColor = AlabasterPrimary,
                        containerColor = ElevatedSlate,
                    ),
                )
            }
        }
        Text(
            text = stringResource(R.string.quick_profiles_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MutedSlate,
        )
    }
}
