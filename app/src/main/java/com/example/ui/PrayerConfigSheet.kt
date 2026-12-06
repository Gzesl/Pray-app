package com.example.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AlertSound
import com.example.model.PrayerAlarmConfig
import com.example.ui.theme.AlabasterPrimary
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.ChronometerGold
import com.example.ui.theme.ChronometerGoldDim
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.HairlineActive
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SageSecondary
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PrayerConfigSheet(
    initialConfig: PrayerAlarmConfig,
    onDismiss: () -> Unit,
    onSave: (PrayerAlarmConfig) -> Unit,
    hasAdhanAudio: Boolean = false,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var enabled by remember(initialConfig) { mutableStateOf(initialConfig.enabled) }
    var offsetMinutes by remember(initialConfig) { mutableIntStateOf(initialConfig.offsetMinutes) }
    var customLabel by remember(initialConfig) { mutableStateOf(initialConfig.customLabel) }
    var vibrationEnabled by remember(initialConfig) { mutableStateOf(initialConfig.vibrationEnabled) }
    var soundUriString by remember(initialConfig) { mutableStateOf(initialConfig.soundUriString) }
    var soundTitle by remember(initialConfig) { mutableStateOf(initialConfig.soundTitle) }
    var snoozeDuration by remember(initialConfig) { mutableIntStateOf(initialConfig.snoozeDurationMinutes) }
    var snoozeMaxCount by remember(initialConfig) { mutableIntStateOf(initialConfig.snoozeMaxCount) }
    var iqamahEnabled by remember(initialConfig) { mutableStateOf(initialConfig.iqamahEnabled) }
    var iqamahDelay by remember(initialConfig) { mutableIntStateOf(initialConfig.iqamahDelayMinutes) }
    var iqamahReminder by remember(initialConfig) {
        mutableIntStateOf(initialConfig.iqamahReminderMinutes.coerceIn(0, initialConfig.iqamahDelayMinutes))
    }
    var iqamahLabel by remember(initialConfig) { mutableStateOf(initialConfig.iqamahLabel) }
    var reminderSound by remember(initialConfig) { mutableStateOf(initialConfig.reminderSound) }
    var adhanCallEnabled by remember(initialConfig) { mutableStateOf(initialConfig.adhanCallEnabled) }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            soundUriString = pickedUri?.toString()
            soundTitle = if (pickedUri == null) {
                context.getString(R.string.default_alarm_sound)
            } else {
                runCatching {
                    RingtoneManager.getRingtone(context, pickedUri)?.getTitle(context)
                }.getOrNull() ?: context.getString(R.string.default_alarm_sound)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = AlabasterPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(
                        R.string.edit_prayer_alarm,
                        initialConfig.prayerType.arabicName,
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = ChronometerGold,
                )
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                    modifier = Modifier.testTag("sheet_enable_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AmoledBlack,
                        checkedTrackColor = EmeraldPulse,
                    ),
                )
            }

            HorizontalDivider(color = HairlineDivider)

            // Offset Minutes Stepper + Quick Chips
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.offset_minutes_label),
                    style = MaterialTheme.typography.titleMedium,
                    color = AlabasterPrimary,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ElevatedSlate)
                        .border(1.dp, HairlineActive, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = { offsetMinutes = (offsetMinutes - 1).coerceAtLeast(-90) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("offset_minus_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Remove,
                            contentDescription = "إنقاص دقيقة",
                            tint = ChronometerGold,
                        )
                    }

                    Text(
                        text = when {
                            offsetMinutes < 0 -> "قبل الأذان بـ ${abs(offsetMinutes)} دقيقة"
                            offsetMinutes > 0 -> "بعد الأذان بـ $offsetMinutes دقيقة"
                            else -> "عند وقت الأذان تماماً"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = ChronometerGold,
                        modifier = Modifier.testTag("offset_value_text"),
                    )

                    IconButton(
                        onClick = { offsetMinutes = (offsetMinutes + 1).coerceAtMost(30) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("offset_plus_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "زيادة دقيقة",
                            tint = ChronometerGold,
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(-30, -20, -15, -10, -5, 0).forEach { preset ->
                        FilterChip(
                            selected = offsetMinutes == preset,
                            onClick = { offsetMinutes = preset },
                            label = {
                                Text(
                                    text = if (preset == 0) "مع الأذان" else "$preset د",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ChronometerGoldDim,
                                selectedLabelColor = ChronometerGold,
                                labelColor = SageSecondary,
                            ),
                        )
                    }
                }
            }

            // Custom Label Input
            OutlinedTextField(
                value = customLabel,
                onValueChange = { customLabel = it },
                label = { Text(stringResource(R.string.custom_label_input)) },
                singleLine = true,
                trailingIcon = {
                    IconButton(
                        onClick = { customLabel = initialConfig.prayerType.defaultReminderLabel },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RestartAlt,
                            contentDescription = "استعادة النص الافتراضي",
                            tint = SageSecondary,
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ChronometerGold,
                    unfocusedBorderColor = HairlineActive,
                    focusedTextColor = AlabasterPrimary,
                    unfocusedTextColor = AlabasterPrimary,
                    focusedLabelColor = ChronometerGold,
                    unfocusedLabelColor = SageSecondary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_label_input"),
            )

            HorizontalDivider(color = HairlineDivider)

            // Pre-Iqamah second alarm ("التنبيه قبل الإقامة")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.iqamah_alert_label),
                            style = MaterialTheme.typography.titleMedium,
                            color = AlabasterPrimary,
                        )
                        Text(
                            text = stringResource(R.string.iqamah_alert_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = SageSecondary,
                        )
                    }
                    Switch(
                        checked = iqamahEnabled,
                        onCheckedChange = { iqamahEnabled = it },
                        modifier = Modifier.testTag("iqamah_enable_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = AmoledBlack,
                            checkedTrackColor = EmeraldPulse,
                        ),
                    )
                }

                if (iqamahEnabled) {
                    // Iqamah time = Adhan + delay
                    Text(
                        text = stringResource(R.string.iqamah_delay_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = SageSecondary,
                    )
                    MinuteStepper(
                        valueText = stringResource(R.string.iqamah_delay_value, iqamahDelay),
                        onMinus = {
                            iqamahDelay = (iqamahDelay - 1).coerceAtLeast(1)
                            iqamahReminder = iqamahReminder.coerceAtMost(iqamahDelay)
                        },
                        onPlus = {
                            iqamahDelay = (iqamahDelay + 1)
                                .coerceAtMost(PrayerAlarmConfig.MAX_IQAMAH_DELAY_MINUTES)
                        },
                        testTagPrefix = "iqamah_delay",
                    )
                    MinuteChips(
                        presets = listOf(10, 15, 20, 25, 30),
                        selected = iqamahDelay,
                        labelFor = { "$it ${stringResource(R.string.minutes_unit)}" },
                        onSelect = {
                            iqamahDelay = it
                            iqamahReminder = iqamahReminder.coerceAtMost(it)
                        },
                    )

                    // Second ring = Iqamah - reminder
                    Text(
                        text = stringResource(R.string.iqamah_reminder_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = SageSecondary,
                    )
                    MinuteStepper(
                        valueText = if (iqamahReminder == 0) {
                            stringResource(R.string.iqamah_reminder_at_iqamah)
                        } else {
                            stringResource(R.string.iqamah_reminder_value, iqamahReminder)
                        },
                        onMinus = { iqamahReminder = (iqamahReminder - 1).coerceAtLeast(0) },
                        onPlus = { iqamahReminder = (iqamahReminder + 1).coerceAtMost(iqamahDelay) },
                        testTagPrefix = "iqamah_reminder",
                    )
                    MinuteChips(
                        presets = listOf(5, 10, 15, 0).filter { it <= iqamahDelay },
                        selected = iqamahReminder,
                        labelFor = {
                            if (it == 0) {
                                stringResource(R.string.iqamah_chip_at_iqamah)
                            } else {
                                "$it ${stringResource(R.string.minutes_unit)}"
                            }
                        },
                        onSelect = { iqamahReminder = it },
                    )

                    Text(
                        text = stringResource(
                            R.string.iqamah_summary,
                            (iqamahDelay - iqamahReminder).coerceAtLeast(0),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = EmeraldPulse,
                        modifier = Modifier.testTag("iqamah_summary_text"),
                    )

                    OutlinedTextField(
                        value = iqamahLabel,
                        onValueChange = { iqamahLabel = it },
                        label = { Text(stringResource(R.string.iqamah_label_input)) },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { iqamahLabel = PrayerAlarmConfig.DEFAULT_IQAMAH_LABEL }) {
                                Icon(
                                    imageVector = Icons.Filled.RestartAlt,
                                    contentDescription = "استعادة النص الافتراضي",
                                    tint = SageSecondary,
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ChronometerGold,
                            unfocusedBorderColor = HairlineActive,
                            focusedTextColor = AlabasterPrimary,
                            unfocusedTextColor = AlabasterPrimary,
                            focusedLabelColor = ChronometerGold,
                            unfocusedLabelColor = SageSecondary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("iqamah_label_input"),
                    )
                }
            }

            HorizontalDivider(color = HairlineDivider)

            // Sound Picker Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ElevatedSlate)
                    .border(1.dp, HairlineActive, RoundedCornerShape(12.dp))
                    .clickable {
                        val existingUri = soundUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
                        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, context.getString(R.string.sound_selection_label))
                            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        }
                        ringtonePickerLauncher.launch(intent)
                    }
                    .padding(horizontal = 14.dp, vertical = 14.dp)
                    .testTag("sound_picker_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = EmeraldPulse,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.sound_selection_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = SageSecondary,
                        )
                        Text(
                            text = soundTitle,
                            style = MaterialTheme.typography.bodyLarge,
                            color = AlabasterPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.choose_sound),
                    style = MaterialTheme.typography.labelLarge,
                    color = ChronometerGold,
                )
            }

            // Main alert sound: alarm tone or the Adhan recording
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.main_alert_sound_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = SageSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AlertSound.TONE, AlertSound.ADHAN).forEach { option ->
                        FilterChip(
                            selected = reminderSound == option,
                            onClick = { reminderSound = option },
                            label = {
                                Text(
                                    stringResource(
                                        if (option == AlertSound.ADHAN) R.string.sound_option_adhan
                                        else R.string.sound_option_tone,
                                    ),
                                )
                            },
                            modifier = Modifier.testTag("main_sound_${option.id}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ChronometerGoldDim,
                                selectedLabelColor = ChronometerGold,
                            ),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.adhan_call_label),
                            style = MaterialTheme.typography.bodyLarge,
                            color = AlabasterPrimary,
                        )
                        Text(
                            text = stringResource(R.string.adhan_call_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = SageSecondary,
                        )
                    }
                    Switch(
                        checked = adhanCallEnabled,
                        onCheckedChange = { adhanCallEnabled = it },
                        modifier = Modifier.testTag("adhan_call_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = AmoledBlack,
                            checkedTrackColor = EmeraldPulse,
                        ),
                    )
                }

                if ((reminderSound == AlertSound.ADHAN || adhanCallEnabled) && !hasAdhanAudio) {
                    Text(
                        text = stringResource(R.string.adhan_audio_missing_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = ChronometerGold,
                    )
                }
                if (iqamahEnabled) {
                    Text(
                        text = stringResource(R.string.iqamah_uses_tone_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = SageSecondary,
                    )
                }
            }

            // Vibration Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.vibration_label),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AlabasterPrimary,
                )
                Switch(
                    checked = vibrationEnabled,
                    onCheckedChange = { vibrationEnabled = it },
                    modifier = Modifier.testTag("vibration_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AmoledBlack,
                        checkedTrackColor = EmeraldPulse,
                    ),
                )
            }

            // Snooze Duration & Max Count
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.snooze_duration_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = SageSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 5, 10, 15).forEach { mins ->
                        FilterChip(
                            selected = snoozeDuration == mins,
                            onClick = { snoozeDuration = mins },
                            label = { Text("$mins ${stringResource(R.string.minutes_unit)}") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ChronometerGoldDim,
                                selectedLabelColor = ChronometerGold,
                            ),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.snooze_count_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = SageSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 5).forEach { count ->
                        FilterChip(
                            selected = snoozeMaxCount == count,
                            onClick = { snoozeMaxCount = count },
                            label = { Text("$count ${stringResource(R.string.times_unit)}") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ChronometerGoldDim,
                                selectedLabelColor = ChronometerGold,
                            ),
                        )
                    }
                }
            }

            // Save / Cancel Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = {
                        val finalLabel = customLabel.trim()
                            .ifBlank { initialConfig.prayerType.defaultReminderLabel }
                        onSave(
                            initialConfig.copy(
                                enabled = enabled,
                                offsetMinutes = offsetMinutes,
                                customLabel = finalLabel,
                                vibrationEnabled = vibrationEnabled,
                                soundUriString = soundUriString,
                                soundTitle = soundTitle,
                                snoozeDurationMinutes = snoozeDuration,
                                snoozeMaxCount = snoozeMaxCount,
                                iqamahEnabled = iqamahEnabled,
                                iqamahDelayMinutes = iqamahDelay,
                                iqamahReminderMinutes = iqamahReminder.coerceIn(0, iqamahDelay),
                                iqamahLabel = iqamahLabel.trim()
                                    .ifBlank { PrayerAlarmConfig.DEFAULT_IQAMAH_LABEL },
                                reminderSound = reminderSound,
                                adhanCallEnabled = adhanCallEnabled,
                            )
                        )
                    },
                    modifier = Modifier
                        .weight(2f)
                        .height(50.dp)
                        .testTag("save_prayer_config_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ChronometerGold,
                        contentColor = AmoledBlack,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.save_changes),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun MinuteStepper(
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    testTagPrefix: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ElevatedSlate)
            .border(1.dp, HairlineActive, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(
            onClick = onMinus,
            modifier = Modifier
                .size(48.dp)
                .testTag("${testTagPrefix}_minus_button"),
        ) {
            Icon(Icons.Filled.Remove, contentDescription = "إنقاص دقيقة", tint = ChronometerGold)
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = ChronometerGold,
            modifier = Modifier.testTag("${testTagPrefix}_value_text"),
        )
        IconButton(
            onClick = onPlus,
            modifier = Modifier
                .size(48.dp)
                .testTag("${testTagPrefix}_plus_button"),
        ) {
            Icon(Icons.Filled.Add, contentDescription = "زيادة دقيقة", tint = ChronometerGold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MinuteChips(
    presets: List<Int>,
    selected: Int,
    labelFor: @Composable (Int) -> String,
    onSelect: (Int) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        presets.forEach { preset ->
            FilterChip(
                selected = selected == preset,
                onClick = { onSelect(preset) },
                label = { Text(text = labelFor(preset), style = MaterialTheme.typography.labelMedium) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ChronometerGoldDim,
                    selectedLabelColor = ChronometerGold,
                    labelColor = SageSecondary,
                ),
            )
        }
    }
}
