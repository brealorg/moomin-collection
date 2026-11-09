package no.mummi.samling.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import no.mummi.samling.ui.rememberPhotoFile

/** One picture in a [PhotoStrip]: the user's own photo ([photo] = file name) or a bundled catalog picture ([catalogUri]). */
data class StripPhoto(val label: Int, val photo: String? = null, val catalogUri: String? = null)

/**
 * A row of pictures to compare (own photos and the catalog picture). Tapping one opens all of them
 * full screen, swipe to move between them.
 */
@Composable
fun PhotoStrip(photos: List<StripPhoto>, modifier: Modifier = Modifier, tile: androidx.compose.ui.unit.Dp = 150.dp) {
    var open by remember { mutableStateOf<Int?>(null) }
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(photos) { i, p ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(p.label), style = MaterialTheme.typography.labelMedium)
                Box(
                    Modifier.size(tile).clip(MaterialTheme.shapes.large)
                        .background(if (p.catalogUri != null) Color.White else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { open = i },
                ) { StripImage(p, ContentScale.Crop.takeIf { p.catalogUri == null } ?: ContentScale.Fit, Modifier.fillMaxSize().padding(if (p.catalogUri != null) 4.dp else 0.dp)) }
            }
        }
    }
    open?.let { start ->
        Dialog(onDismissRequest = { open = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            val pager = rememberPagerState(initialPage = start) { photos.size }
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { open = null }) {
                HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                        StripImage(photos[page], ContentScale.Fit, Modifier.fillMaxSize())
                    }
                }
                Text(
                    stringResource(photos[pager.currentPage].label),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.TopCenter).padding(24.dp),
                )
            }
        }
    }
}

@Composable
private fun StripImage(p: StripPhoto, scale: ContentScale, modifier: Modifier) {
    AsyncImage(
        model = p.catalogUri ?: rememberPhotoFile(p.photo),
        contentDescription = stringResource(p.label),
        contentScale = scale,
        modifier = modifier,
    )
}
