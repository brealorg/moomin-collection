package no.mummi.samling.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import no.mummi.samling.R

/** Opens [url] in the browser (or the marketplace's app); tells the user if nothing can open it. */
fun Context.openUrl(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, R.string.error_no_browser, Toast.LENGTH_SHORT).show()
    }
}
