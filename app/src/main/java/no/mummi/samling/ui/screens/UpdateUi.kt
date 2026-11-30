package no.mummi.samling.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import no.mummi.samling.R
import no.mummi.samling.update.UpdateInstaller
import no.mummi.samling.update.UpdateManager
import no.mummi.samling.update.UpdateState

private fun Long.mb(): String = "%.1f".format(this / 1_000_000.0)

/** Starts the install and explains when it cannot start. */
private fun install(activity: android.content.Context, file: java.io.File) {
    when (UpdateInstaller.install(activity, file)) {
        UpdateInstaller.Result.Started -> Unit
        UpdateInstaller.Result.NeedsPermission -> Toast.makeText(activity, R.string.update_allow_install, Toast.LENGTH_LONG).show()
        UpdateInstaller.Result.WrongSignature -> Toast.makeText(activity, R.string.update_wrong_signature, Toast.LENGTH_LONG).show()
        UpdateInstaller.Result.Unreadable -> {
            // the file was cleared from the cache: offer the download again instead of failing on every tap
            val app = activity.applicationContext as no.mummi.samling.MummiApplication
            if (!app.updates.downloadGone()) Toast.makeText(activity, R.string.update_unreadable, Toast.LENGTH_LONG).show()
        }
    }
}

private fun UpdateState.Reason.message(): Int = when (this) {
    UpdateState.Reason.NoRelease -> R.string.update_err_no_release
    UpdateState.Reason.BadRelease -> R.string.update_err_bad_release
    UpdateState.Reason.Unauthorized -> R.string.update_err_unauthorized
    UpdateState.Reason.Network -> R.string.update_err_network
    UpdateState.Reason.Checksum -> R.string.update_err_checksum
}

/** The update controls in Settings. */
@Composable
fun UpdateSection(updates: UpdateManager, first: Boolean = false) {
    val state by updates.state.collectAsState()
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(stringResource(R.string.update_title), divider = !first)
        when (val s = state) {
            UpdateState.NotConfigured -> Text(stringResource(R.string.update_not_configured), style = MaterialTheme.typography.bodyMedium)
            UpdateState.Idle -> OutlinedButton(onClick = { updates.check() }) { Text(stringResource(R.string.update_check)) }
            UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.update_checking))
            }
            UpdateState.UpToDate -> {
                Text(stringResource(R.string.update_up_to_date), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { updates.check() }) { Text(stringResource(R.string.update_check)) }
            }
            is UpdateState.Available -> {
                Text(stringResource(R.string.update_available, s.info.versionName), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (s.info.notes.isNotBlank()) Text(s.info.notes, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { updates.download() }) { Text(stringResource(R.string.update_download, s.info.sizeBytes.mb())) }
            }
            is UpdateState.Downloading -> {
                Text(stringResource(R.string.update_downloading, s.info.versionName))
                LinearProgressIndicator(progress = { if (s.total > 0) s.done.toFloat() / s.total else 0f }, modifier = Modifier.fillMaxWidth())
            }
            is UpdateState.Ready -> {
                Text(stringResource(R.string.update_ready, s.info.versionName), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Button(onClick = { install(context, s.file) }) { Text(stringResource(R.string.update_install)) }
            }
            is UpdateState.Failed -> {
                Text(stringResource(s.reason.message()), color = MaterialTheme.colorScheme.error)
                s.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                OutlinedButton(onClick = { updates.reset(); updates.check() }) { Text(stringResource(R.string.action_try_again)) }
            }
        }
    }
}

/** Shown on top of the app when a newer version has been found; "Not now" hides it for this session. */
@Composable
fun UpdateDialog(updates: UpdateManager) {
    val state by updates.state.collectAsState()
    val context = LocalContext.current
    var dismissedCode by rememberSaveable { mutableIntStateOf(-1) }
    val info = when (val s = state) {
        is UpdateState.Available -> s.info
        is UpdateState.Downloading -> s.info
        is UpdateState.Ready -> s.info
        else -> null
    } ?: return
    if (info.versionCode == dismissedCode) return

    AlertDialog(
        onDismissRequest = { dismissedCode = info.versionCode },
        title = { Text(stringResource(R.string.update_dialog_title, info.versionName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (info.notes.isNotBlank()) Text(info.notes)
                (state as? UpdateState.Downloading)?.let { d ->
                    LinearProgressIndicator(progress = { if (d.total > 0) d.done.toFloat() / d.total else 0f }, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            when (val s = state) {
                is UpdateState.Available -> Button(onClick = { updates.download() }) { Text(stringResource(R.string.update_download, info.sizeBytes.mb())) }
                is UpdateState.Ready -> Button(onClick = { install(context, s.file) }) { Text(stringResource(R.string.update_install)) }
                else -> Unit
            }
        },
        dismissButton = { TextButton(onClick = { dismissedCode = info.versionCode }) { Text(stringResource(R.string.update_not_now)) } },
    )
}
