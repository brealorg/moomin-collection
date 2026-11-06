package no.mummi.samling.ui.screens

import no.mummi.samling.data.Category
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import no.mummi.samling.data.Catalog
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.ui.rememberPhotoFile

/**
 * The picture for a collection item: the user's own Side 1 photo if there is one, otherwise the
 * catalog picture, otherwise a cup icon. Fills the space given by [modifier].
 */
@Composable
fun ItemImage(item: CollectionItem, catalog: Catalog, modifier: Modifier = Modifier) {
    val own = rememberPhotoFile(item.motifPhotoPath)
    // The catalog picture is a mug: a bowl or plate that is linked to one must not show it as its own.
    val bundled = item.catalogId?.takeIf { item.category == Category.Kopp }?.let(catalog::imageUri)
    when {
        own != null -> AsyncImage(own, item.name, modifier, contentScale = ContentScale.Crop)
        // Catalog pictures are product shots on white: show them whole on white.
        bundled != null -> Box(modifier.background(Color.White)) {
            AsyncImage(bundled, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        else -> Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Coffee, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
