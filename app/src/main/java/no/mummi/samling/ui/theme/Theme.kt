package no.mummi.samling.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import no.mummi.samling.data.AppColors
import no.mummi.samling.data.Appearance

/** The fixed palette for [colors] (Moomin blue is also the fallback where dynamic colour is unavailable). */
private fun fixedScheme(colors: AppColors, dark: Boolean): ColorScheme = when (colors) {
    AppColors.MoominGreen -> if (dark) Palettes.MoominGreenDark else Palettes.MoominGreenLight
    AppColors.MoominRose -> if (dark) Palettes.MoominRoseDark else Palettes.MoominRoseLight
    else -> if (dark) Palettes.MoominBlueDark else Palettes.MoominBlueLight
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MummiTheme(
    colors: AppColors = AppColors.Dynamic,
    appearance: Appearance = Appearance.System,
    content: @Composable () -> Unit,
) {
    val dark = when (appearance) {
        Appearance.System -> isSystemInDarkTheme()
        Appearance.Light -> false
        Appearance.Dark -> true
    }
    val scheme = if (colors == AppColors.Dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        fixedScheme(colors, dark)
    }
    MaterialExpressiveTheme(colorScheme = scheme, content = content)
}
