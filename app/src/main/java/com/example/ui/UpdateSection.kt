package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.update.UpdateState
import com.example.ui.theme.AlabasterPrimary
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.ChronometerGold
import com.example.ui.theme.ChronometerGoldDim
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.SageSecondary

/** "تحديث التطبيق" block: current version, the "البحث عن تحديث" button and download progress. */
@Composable
fun UpdateSectionContent(
    state: UpdateState,
    currentVersion: String,
    onCheckForUpdate: () -> Unit,
    onStartUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.update_current_version, currentVersion),
            style = MaterialTheme.typography.bodyMedium,
            color = SageSecondary,
        )

        val busy = state is UpdateState.Checking || state is UpdateState.Downloading
        val (label, action) = when (state) {
            is UpdateState.Available ->
                stringResource(R.string.update_now_button, state.release.versionName) to onStartUpdate
            is UpdateState.ReadyToInstall, is UpdateState.NeedsInstallPermission ->
                stringResource(R.string.update_install_button) to onInstallUpdate
            else -> stringResource(R.string.check_for_update_button) to onCheckForUpdate
        }

        Button(
            onClick = action,
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("check_for_update_button"),
            colors = ButtonDefaults.buttonColors(
                containerColor = ChronometerGold,
                contentColor = AmoledBlack,
                disabledContainerColor = ChronometerGoldDim,
                disabledContentColor = ChronometerGold,
            ),
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = ChronometerGold,
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = label, fontWeight = FontWeight.Bold)
        }

        when (state) {
            UpdateState.Idle -> Unit
            UpdateState.Checking -> StatusText(stringResource(R.string.update_checking), SageSecondary)
            is UpdateState.UpToDate ->
                StatusText(stringResource(R.string.update_up_to_date_version, state.latestVersion), EmeraldPulse)
            UpdateState.NoReleasePublished ->
                StatusText(stringResource(R.string.update_no_release), SageSecondary)
            UpdateState.NetworkError ->
                StatusText(stringResource(R.string.update_network_error), AlertCrimson)
            is UpdateState.Available -> {
                StatusText(
                    stringResource(R.string.update_available_status, state.release.versionName),
                    ChronometerGold,
                )
                ReleaseNotes(state.release.notes)
            }
            is UpdateState.Downloading -> {
                ReleaseNotes(state.release.notes)
                if (state.progress in 0f..1f) {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = ChronometerGold,
                        trackColor = ElevatedSlate,
                    )
                    StatusText(
                        stringResource(R.string.update_downloading_percent, (state.progress * 100).toInt()),
                        SageSecondary,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = ChronometerGold,
                        trackColor = ElevatedSlate,
                    )
                    StatusText(stringResource(R.string.update_downloading), SageSecondary)
                }
            }
            is UpdateState.NeedsInstallPermission ->
                StatusText(stringResource(R.string.update_needs_install_permission), ChronometerGold)
            is UpdateState.ReadyToInstall ->
                StatusText(stringResource(R.string.update_ready_to_install), EmeraldPulse)
            is UpdateState.Failed ->
                StatusText(stringResource(R.string.update_failed, state.message), AlertCrimson)
        }
    }
}

@Composable
private fun ReleaseNotes(notes: String, maxLines: Int = 8) {
    if (notes.isBlank()) return
    Text(
        text = stringResource(R.string.update_changelog_title),
        style = MaterialTheme.typography.labelLarge,
        color = AlabasterPrimary,
    )
    Text(
        text = notes.trim(),
        style = MaterialTheme.typography.bodySmall,
        color = SageSecondary,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun StatusText(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = color)
}

/** Prompt shown when the app is opened from the "update available" notification. */
@Composable
fun UpdatePromptDialog(
    state: UpdateState.Available,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onLater,
        containerColor = ElevatedSlate,
        icon = { Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = ChronometerGold) },
        title = {
            Text(
                text = stringResource(R.string.update_available_notification_title),
                color = AlabasterPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.update_available_status, state.release.versionName),
                    color = SageSecondary,
                )
                ReleaseNotes(state.release.notes, maxLines = 10)
            }
        },
        confirmButton = {
            TextButton(onClick = onUpdateNow) {
                Text(stringResource(R.string.update_now_button, state.release.versionName), color = ChronometerGold)
            }
        },
        dismissButton = {
            TextButton(onClick = onLater) {
                Text(stringResource(R.string.update_later), color = SageSecondary)
            }
        },
    )
}
