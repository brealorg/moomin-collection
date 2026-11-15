package no.mummi.samling

import android.content.Context
import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.stringResource
import no.mummi.samling.sync.InviteLink
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import no.mummi.samling.data.AppLanguage
import no.mummi.samling.data.Appearance
import no.mummi.samling.nav.MummiApp
import no.mummi.samling.ui.theme.MummiTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    /** An invite opened from a link; the user is asked before anything is merged. */
    private val pendingInvite = mutableStateOf<String?>(null)

    private fun readInvite(intent: Intent?) {
        val data = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        val text = if (data.scheme == "moomin") "/join" + data.path.orEmpty() else data.toString()
        InviteLink.parse(text)?.let { pendingInvite.value = it }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readInvite(intent)
    }

    /** Uses the language chosen in Settings instead of the phone's language. */
    override fun attachBaseContext(newBase: Context) {
        val saved = newBase.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("language", null)
        super.attachBaseContext(newBase)
        // Override only the language. Replacing the base context (createConfigurationContext) made system services
        // such as printing see a plain context instead of this activity ("Can print only from an activity").
        applyOverrideConfiguration(Configuration().apply { setLocale(Locale.forLanguageTag(AppLanguage.from(saved).tag)) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readInvite(intent)
        val settings = (application as MummiApplication).settings
        setContent {
            val colors by settings.colors.collectAsState()
            val appearance by settings.appearance.collectAsState()
            val dark = when (appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            // Status and navigation bar icons must follow the app's light/dark, not the phone's;
            // otherwise a forced Light app on a dark phone gets white icons on a light background.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(
                        Color.argb(0xe6, 0xFF, 0xFF, 0xFF), Color.argb(0x80, 0x1b, 0x1b, 0x1b),
                    ) { dark },
                )
                onDispose {}
            }
            MummiTheme(colors, appearance) {
                MummiApp()
                no.mummi.samling.ui.screens.UpdateDialog((application as MummiApplication).updates)
                pendingInvite.value?.let { code ->
                    AlertDialog(
                        onDismissRequest = { pendingInvite.value = null },
                        title = { Text(stringResource(R.string.invite_join_title)) },
                        text = { Text(stringResource(R.string.invite_join_text)) },
                        confirmButton = {
                            TextButton(onClick = {
                                (application as MummiApplication).sharing.join(code)
                                pendingInvite.value = null
                            }) { Text(stringResource(R.string.invite_join_confirm)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingInvite.value = null }) { Text(stringResource(R.string.action_cancel)) }
                        },
                    )
                }
            }
        }
    }
}
