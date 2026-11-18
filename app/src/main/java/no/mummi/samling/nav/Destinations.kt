package no.mummi.samling.nav

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.ui.graphics.vector.ImageVector
import no.mummi.samling.R
import no.mummi.samling.data.PhotoKind

object Routes {
    const val CAMERA = "kamera?result={result}&kind={kind}"
    const val NEW = "ny?motif={motif}&motifBack={motifBack}&bottom={bottom}&catalog={catalog}&name={name}&type={type}&sticker={sticker}&hangTag={hangTag}&sealed={sealed}&parts={parts}"
    const val SUGGEST = "forslag/{photo}?second={second}&bottom={bottom}&item={item}"
    const val SETTINGS = "innstillinger"
    const val SETTINGS_PAGE = "innstillinger/{page}"
    fun settingsPage(page: String) = "innstillinger/$page"
    const val TRASH = "slettet"
    const val REVIEW_TYPES = "gjennomgang-type"
    const val CATALOG_DETAIL = "katalog/{id}"
    fun catalogDetail(id: String) = "katalog/$id"
    /** [item]: re-read the photos of this existing item instead of adding a new one. */
    fun suggest(photo: String, second: String? = null, bottom: String? = null, item: String? = null): String {
        val args = listOfNotNull(second?.let { "second=$it" }, bottom?.let { "bottom=$it" }, item?.let { "item=$it" })
        return "forslag/$photo" + if (args.isEmpty()) "" else "?" + args.joinToString("&")
    }
    const val DETAIL = "ting/{id}"
    const val EDIT = "rediger/{id}"
    fun camera(forResult: Boolean, kind: PhotoKind) = "kamera?result=$forResult&kind=${kind.name}"
    fun newItem(
        motif: String? = null,
        motifBack: String? = null,
        bottom: String? = null,
        catalogId: String? = null,
        name: String? = null,
        type: String? = null,
        sticker: Boolean = false,
        hangTag: Boolean = false,
        sealed: Boolean = false,
        parts: String? = null,
    ): String {
        val args = buildList {
            motif?.let { add("motif=$it") }
            motifBack?.let { add("motifBack=$it") }
            bottom?.let { add("bottom=$it") }
            catalogId?.let { add("catalog=${Uri.encode(it)}") }
            name?.let { add("name=${Uri.encode(it)}") }
            type?.let { add("type=$it") }
            if (sticker) add("sticker=1")
            if (hangTag) add("hangTag=1")
            if (sealed) add("sealed=1")
            parts?.let { add("parts=${Uri.encode(it)}") }
        }
        return if (args.isEmpty()) "ny" else "ny?" + args.joinToString("&")
    }
    fun detail(id: String) = "ting/$id"
    fun edit(id: String) = "rediger/$id"
}

enum class TopLevel(
    val route: String,
    @StringRes val label: Int,
    @StringRes val title: Int,
    val icon: ImageVector,
) {
    Samling("samling", R.string.nav_samling, R.string.title_samling, Icons.Rounded.GridView),
    Katalog("katalog", R.string.nav_katalog, R.string.title_katalog, Icons.Rounded.MenuBook),
    Onsker("onsker", R.string.nav_onsker, R.string.title_onsker, Icons.Rounded.Favorite),
    Oversikt("oversikt", R.string.nav_oversikt, R.string.title_oversikt, Icons.Rounded.Dashboard),
}
