package no.mummi.samling.ui.screens

import no.mummi.samling.data.Category
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import no.mummi.samling.MummiApplication
import no.mummi.samling.data.ListPictures
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import no.mummi.samling.data.Catalog
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.sameKindEntry
import no.mummi.samling.ui.rememberPhotoFile

/**
 * The handle sticks out to the right, so a mug centred by its outline looks pushed left. Moving the
 * picture right by this share of its width puts the mug body in the middle instead (handle overhangs).
 */
internal const val HANDLE_SHIFT = 0.04f

/**
 * The picture for a collection item: the user's own Side 1 photo if there is one, otherwise the
 * catalog picture, otherwise a cup icon. Fills the space given by [modifier].
 */
@Composable
fun ItemImage(item: CollectionItem, catalog: Catalog, modifier: Modifier = Modifier, ownFirst: Boolean = false) {
    val ownFile = rememberPhotoFile(item.motifPhotoPath)
    // The catalog picture is a mug: a bowl or plate that is linked to one must not show it as its own.
    val bundled = catalog.sameKindEntry(item)?.let { catalog.imageUri(it.id) }
    val pictures by (LocalContext.current.applicationContext as MummiApplication).settings.listPictures.collectAsState()
    // "Catalog" preference: use the catalog picture where there is one, the own photo otherwise.
    val own = if (!ownFirst && pictures == ListPictures.Catalog && bundled != null) null else ownFile
    when {
        own != null -> AsyncImage(own, item.name, modifier, contentScale = ContentScale.Crop)
        // Catalog pictures are product shots on white: show them whole on white.
        bundled != null -> Box(modifier.background(Color.White)) {
            // Padding: the product shots run edge to edge, so the handle would touch the border.
            AsyncImage(bundled, item.name, Modifier.fillMaxSize().padding(4.dp).graphicsLayer { translationX = size.width * HANDLE_SHIFT }, contentScale = ContentScale.Fit)
        }
        else -> Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Coffee, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
