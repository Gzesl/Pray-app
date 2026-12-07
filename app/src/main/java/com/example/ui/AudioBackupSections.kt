package com.example.ui

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.Alignment
import com.example.model.AlertSound
import com.example.model.PrayerTimelineItem
import com.example.ui.theme.AlabasterPrimary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AdhanAudioStore
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.ChronometerGold
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.SageSecondary

/**
 * One switch for all five prayers: main alert plays the Adhan or the alarm tone, and whether the
 * Adhan also sounds exactly at prayer time. Pre-Iqamah alerts always stay on the alarm tone.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun GlobalAlertSoundContent(
    timeline: List<PrayerTimelineItem>,
    hasAdhanAudio: Boolean,
    onSetSound: (AlertSound) -> Unit,
    onSetAdhanCall: (Boolean) -> Unit,
) {
    val configs = timeline.map { it.config }
    val allAdhan = configs.isNotEmpty() && configs.all { it.reminderSound == AlertSound.ADHAN }
    val allTone = configs.isNotEmpty() && configs.all { it.reminderSound == AlertSound.TONE }
    val allCall = configs.isNotEmpty() && configs.all { it.adhanCallEnabled }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.global_sound_title),
            style = MaterialTheme.typography.titleSmall,
            color = AlabasterPrimary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = allTone,
                onClick = { onSetSound(AlertSound.TONE) },
                label = { Text(stringResource(R.string.global_sound_tone)) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ChronometerGold, selectedLabelColor = AmoledBlack),
                modifier = Modifier.testTag("global_sound_tone_chip"),
            )
            FilterChip(
                selected = allAdhan,
                onClick = { onSetSound(AlertSound.ADHAN) },
                label = { Text(stringResource(R.string.global_sound_adhan)) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ChronometerGold, selectedLabelColor = AmoledBlack),
                modifier = Modifier.testTag("global_sound_adhan_chip"),
            )
        }
        if (!allAdhan && !allTone && configs.isNotEmpty()) {
            Text(
                text = stringResource(R.string.global_sound_mixed),
                style = MaterialTheme.typography.labelMedium,
                color = SageSecondary,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.global_adhan_call),
                style = MaterialTheme.typography.bodyMedium,
                color = AlabasterPrimary,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = allCall,
                onCheckedChange = onSetAdhanCall,
                colors = SwitchDefaults.colors(checkedThumbColor = AmoledBlack, checkedTrackColor = ChronometerGold),
                modifier = Modifier.testTag("global_adhan_call_switch"),
            )
        }
        Text(
            text = stringResource(R.string.global_sound_hint),
            style = MaterialTheme.typography.labelMedium,
            color = SageSecondary,
        )
        if (!hasAdhanAudio && (allAdhan || allCall)) {
            Text(
                text = stringResource(R.string.adhan_audio_missing_hint),
                style = MaterialTheme.typography.labelMedium,
                color = AlertCrimson,
            )
        }
    }
}

/** Choose / preview / remove the Adhan recording used by the "الأذان" sound option. */
@Composable
fun AdhanAudioSectionContent(
    adhanAudioName: String?,
    onPick: () -> Unit,
    onClear: () -> Unit,
) {
    val context = LocalContext.current
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    val stopPreview = {
        runCatching { previewPlayer?.apply { if (isPlaying) stop(); release() } }
        previewPlayer = null
    }
    DisposableEffect(adhanAudioName) { onDispose { stopPreview() } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.adhan_audio_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = SageSecondary,
        )
        Text(
            text = adhanAudioName?.let { stringResource(R.string.adhan_audio_current, it) }
                ?: stringResource(R.string.adhan_audio_none),
            style = MaterialTheme.typography.bodyLarge,
            color = if (adhanAudioName != null) EmeraldPulse else AlertCrimson,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("adhan_audio_name"),
        )
        Button(
            onClick = {
                stopPreview()
                onPick()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("pick_adhan_audio_button"),
            colors = ButtonDefaults.buttonColors(containerColor = ChronometerGold, contentColor = AmoledBlack),
        ) {
            ButtonContent(Icons.Filled.LibraryMusic, stringResource(R.string.adhan_audio_pick))
        }
        if (adhanAudioName != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val playing = previewPlayer != null
                OutlinedButton(
                    onClick = {
                        if (playing) {
                            stopPreview()
                        } else {
                            previewPlayer = runCatching {
                                MediaPlayer().apply {
                                    setAudioAttributes(
                                        AudioAttributes.Builder()
                                            .setUsage(AudioAttributes.USAGE_MEDIA)
                                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                            .build(),
                                    )
                                    setDataSource(AdhanAudioStore.file(context).absolutePath)
                                    setOnCompletionListener { stopPreview() }
                                    prepare()
                                    start()
                                }
                            }.getOrNull()
                        }
                    },
                    modifier = Modifier.weight(1f).height(46.dp).testTag("preview_adhan_button"),
                ) {
                    ButtonContent(
                        if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        stringResource(if (playing) R.string.adhan_audio_stop else R.string.adhan_audio_preview),
                    )
                }
                OutlinedButton(
                    onClick = {
                        stopPreview()
                        onClear()
                    },
                    modifier = Modifier.weight(1f).height(46.dp),
                ) {
                    ButtonContent(Icons.Filled.Delete, stringResource(R.string.adhan_audio_remove))
                }
            }
        }
    }
}

@Composable
fun BackupSectionContent(
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.backup_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = SageSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onExport,
                modifier = Modifier.weight(1f).height(48.dp).testTag("export_settings_button"),
            ) {
                ButtonContent(Icons.Filled.FileUpload, stringResource(R.string.backup_export))
            }
            OutlinedButton(
                onClick = onImport,
                modifier = Modifier.weight(1f).height(48.dp).testTag("import_settings_button"),
            ) {
                ButtonContent(Icons.Filled.FileDownload, stringResource(R.string.backup_import))
            }
        }
    }
}

@Composable
private fun ButtonContent(icon: ImageVector, label: String) {
    Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(modifier = Modifier.width(8.dp))
    Text(text = label, fontWeight = FontWeight.Bold)
}
