package no.mummi.samling

import android.content.Context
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
    /** Uses the language chosen in Settings instead of the phone's language. */
    override fun attachBaseContext(newBase: Context) {
        val saved = newBase.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("language", null)
        val config = Configuration(newBase.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(AppLanguage.from(saved).tag))
        }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
            }
        }
    }
}
