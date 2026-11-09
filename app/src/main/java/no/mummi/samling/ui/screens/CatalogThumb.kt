package no.mummi.samling.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import no.mummi.samling.data.Catalog
import no.mummi.samling.ui.rememberPhotoFile

/** Thumbnail size shared by every list in the app (collection list, catalog, overview, wishlist). */
val ThumbSize: Dp = 72.dp

/**
 * Picture for a catalog entry: the user's own photo if they have the item, otherwise the bundled
 * catalog picture, otherwise a cup icon.
 */
@Composable
fun CatalogThumb(catalog: Catalog, catalogId: String?, ownPhoto: String?, size: Dp = ThumbSize, modifier: Modifier = Modifier) {
    val own = rememberPhotoFile(ownPhoto)
    val bundled = catalogId?.let(catalog::imageUri)
    val model: Any? = own ?: bundled
    Box(
        modifier.size(size).clip(MaterialTheme.shapes.medium)
            .background(if (own == null && bundled != null) Color.White else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        if (model != null) {
            // Own photos are cropped to fill; catalog pictures are shown whole so the handle is not cut off.
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = if (own != null) ContentScale.Crop else ContentScale.Fit,
                modifier = if (own != null) Modifier.size(size) else Modifier.size(size).padding(3.dp).graphicsLayer { translationX = this.size.width * HANDLE_SHIFT },
            )
        } else {
            Icon(Icons.Rounded.Coffee, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
