package no.mummi.samling.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext

/**
 * Asks for the notification permission (Android 13+) in context, when the user starts background price checks,
 * so the "prices checked" notification can reach them. Runs [then] either way; a "no" only means no notification.
 */
@Composable
fun rememberAskForNotifications(): (then: () -> Unit) -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return { then ->
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            then() // the check is queued right away; the answer only decides the notification
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else then()
    }
}
