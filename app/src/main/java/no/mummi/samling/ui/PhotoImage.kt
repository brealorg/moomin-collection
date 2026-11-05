package no.mummi.samling.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import no.mummi.samling.MummiApplication
import java.io.File

/** Resolves a stored photo name to its file, or null when there is no photo. */
@Composable
fun rememberPhotoFile(name: String?): File? {
    val context: Context = LocalContext.current
    return remember(name) {
        name?.let { (context.applicationContext as MummiApplication).photoStore.file(it) }
    }
}
