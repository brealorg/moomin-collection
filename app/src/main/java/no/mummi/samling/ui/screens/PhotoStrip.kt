package no.mummi.samling.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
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
    open?.let { start -> PhotoViewer(photos, start, onDismiss = { open = null }) }
}

/** Full-screen viewer for [photos] starting at [start]: swipe between them, pinch or double-tap to zoom. */
@Composable
fun PhotoViewer(photos: List<StripPhoto>, start: Int, onDismiss: () -> Unit) {
    run {
        Dialog(onDismissRequest = { onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            val pager = rememberPagerState(initialPage = start) { photos.size }
            // Swiping between pictures is off while the current one is zoomed in (then a drag pans it).
            var zoomed by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed) { page ->
                    ZoomableImage(
                        photos[page],
                        onZoomChange = { if (pager.currentPage == page) zoomed = it },
                        onClose = { onDismiss() },
                    )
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

/** Full-screen picture: pinch or double-tap to zoom (up to 5x), drag to pan, tap to close. Loaded at full resolution. */
@Composable
private fun ZoomableImage(p: StripPhoto, onZoomChange: (Boolean) -> Unit, onClose: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    fun clampOffset(o: Offset, s: Float) = Offset(
        o.x.coerceIn(-box.width * (s - 1) / 2, box.width * (s - 1) / 2),
        o.y.coerceIn(-box.height * (s - 1) / 2, box.height * (s - 1) / 2),
    )
    val state = rememberTransformableState { zoom, pan, _ ->
        val s = (scale * zoom).coerceIn(1f, 5f)
        scale = s
        offset = clampOffset(offset + pan, s)
        onZoomChange(s > 1.01f)
    }
    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { box = it }
            .transformable(state, canPan = { scale > 1.01f })
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onClose() },
                    onDoubleTap = {
                        if (scale > 1.01f) { scale = 1f; offset = Offset.Zero; onZoomChange(false) }
                        else { scale = 2.5f; onZoomChange(true) }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(p.catalogUri ?: rememberPhotoFile(p.photo))
                .size(Size.ORIGINAL)
                .build(),
            contentDescription = stringResource(p.label),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(8.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
        )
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
