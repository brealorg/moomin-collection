package no.mummi.samling.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import no.mummi.samling.data.yearsText
import no.mummi.samling.ui.rememberPhotoFile
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import no.mummi.samling.R
import no.mummi.samling.data.Category
import no.mummi.samling.ui.MummiViewModelFactory
import no.mummi.samling.ui.ReviewTypesViewModel
import no.mummi.samling.ui.label

/**
 * One mug at a time with the user's own photo: tap what it really is (the current type is "Mug").
 * Tapping a type saves it and moves to the next one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewTypesScreen(onDone: () -> Unit) {
    val vm: ReviewTypesViewModel = viewModel(factory = MummiViewModelFactory)
    val queue by vm.queue.collectAsState()
    val index by vm.index.collectAsState()
    val list = queue ?: return

    if (list.isEmpty() || index >= list.size) {
        EmptyState(
            Icons.Rounded.CheckCircle,
            stringResource(R.string.review_done_title),
            stringResource(R.string.review_done_hint),
        )
        return
    }
    val item = list[index]
    val linked = vm.catalog.find(item.catalogId)
    var picking by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.review_progress, index + 1, list.size), style = MaterialTheme.typography.labelLarge)
        LinearProgressIndicator(progress = { index.toFloat() / list.size }, modifier = Modifier.fillMaxWidth())
        // All of the user's photos next to the catalog picture it is matched with, so a wrong match is easy to see.
        // Tap a picture to see them all large.
        val strip = listOfNotNull(
            item.motifPhotoPath?.let { StripPhoto(R.string.photo_motif, photo = it) },
            item.motifBackPhotoPath?.let { StripPhoto(R.string.photo_motif_back, photo = it) },
            item.bottomPhotoPath?.let { StripPhoto(R.string.photo_bottom, photo = it) },
            linked?.id?.let(vm.catalog::imageUri)?.let { StripPhoto(R.string.photo_catalog, catalogUri = it) },
        )
        if (strip.isEmpty()) Text(stringResource(R.string.review_no_photo), style = MaterialTheme.typography.bodyMedium)
        else PhotoStrip(strip)
        if (linked == null) Text(stringResource(R.string.review_no_match), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(item.name, style = MaterialTheme.typography.headlineSmall)
        linked?.yearsText()?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (linked == null) R.string.review_choose_mug else R.string.review_wrong_mug))
        }
        if (linked != null) {
            TextButton(onClick = { vm.relink(item, null) }) { Text(stringResource(R.string.mug_link_clear)) }
        }
        Text(stringResource(R.string.review_question), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Category.entries.forEach { c ->
                FilterChip(
                    selected = item.category == c,
                    onClick = { vm.choose(item, c) },
                    label = { Text(stringResource(c.label)) },
                )
            }
        }
        Text(stringResource(R.string.review_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { vm.back() }, enabled = index > 0, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.review_back))
            }
            OutlinedButton(onClick = { vm.skip() }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.review_skip))
            }
        }
    }
    if (picking) CatalogPickerSheet(vm.catalog, onPick = { vm.relink(item, it); picking = false }, onDismiss = { picking = false })
}
