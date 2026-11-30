package no.mummi.samling.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.filterNotNull
import no.mummi.samling.ui.EditViewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import no.mummi.samling.R
import no.mummi.samling.ai.Candidate
import no.mummi.samling.ai.RecognitionException
import no.mummi.samling.data.CatalogEntry
import no.mummi.samling.data.yearsText
import no.mummi.samling.ui.MummiViewModelFactory
import no.mummi.samling.ui.RecognitionViewModel
import no.mummi.samling.ui.label
import no.mummi.samling.ui.message
import no.mummi.samling.ui.rememberPhotoFile
import kotlin.math.roundToInt

/**
 * "Does this match?" step: photo, best match with how sure the model is, a few alternatives.
 * [onConfirm] gets the chosen candidate, or null to add the item without a match.
 */
@Composable
fun SuggestionScreen(
    onRetake: () -> Unit,
    onConfirm: (photo: String, second: String?, bottom: String?, candidate: Candidate?, type: no.mummi.samling.data.Category?, tags: no.mummi.samling.ai.SeenTags, forItem: String?) -> Unit,
    onOpenSettings: () -> Unit,
    onTakeSecondSide: () -> Unit,
    results: SavedStateHandle,
) {
    val vm: RecognitionViewModel = viewModel(factory = MummiViewModelFactory)
    val second by vm.second.collectAsState()

    // The camera hands the second-side photo back through this back stack entry.
    LaunchedEffect(results) {
        results.getStateFlow<String?>(EditViewModel.KEY_MOTIF_BACK_RESULT, null).filterNotNull().collect {
            vm.addSecondSide(it)
            results[EditViewModel.KEY_MOTIF_BACK_RESULT] = null
        }
    }
    val confirm = confirm@{ candidate: Candidate? ->
        // a second tap would open a second form with the same photo files
        if (vm.isHandedOver) return@confirm
        val result = (vm.state.value as? RecognitionViewModel.State.Done)?.result
        val list = result?.candidates.orEmpty()
        vm.recordOutcome(candidate?.let { c -> list.indexOf(c).takeIf { it >= 0 } })
        vm.handOver()
        onConfirm(vm.photo, vm.second.value, vm.bottom, candidate, result?.takeIf { it.isMoomin }?.itemType, result?.tags ?: no.mummi.samling.ai.SeenTags(), vm.forItem)
    }
    val state by vm.state.collectAsState()
    val selected by vm.selected.collectAsState()
    val file = rememberPhotoFile(vm.photo)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().height(200.dp)) {
            AsyncImage(
                model = file,
                contentDescription = stringResource(R.string.photo_motif),
                contentScale = ContentScale.Crop,
                modifier = Modifier.weight(1f).fillMaxSize().clip(MaterialTheme.shapes.extraLarge),
            )
            second?.let {
                AsyncImage(
                    model = rememberPhotoFile(it),
                    contentDescription = stringResource(R.string.photo_motif_back),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.weight(1f).fillMaxSize().clip(MaterialTheme.shapes.extraLarge),
                )
            }
        }

        when (val s = state) {
            RecognitionViewModel.State.Loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.suggest_loading))
                }
            }

            is RecognitionViewModel.State.Failed -> {
                Text(stringResource(s.kind.message), style = MaterialTheme.typography.bodyLarge)
                when (s.kind) {
                    RecognitionException.Kind.NoKey, RecognitionException.Kind.Auth ->
                        Button(onClick = onOpenSettings) { Text(stringResource(R.string.action_open_settings)) }
                    else -> Button(onClick = { vm.run() }) { Text(stringResource(R.string.action_try_again)) }
                }
                TextButton(onClick = { confirm(null) }) { Text(stringResource(if (vm.forItem != null) R.string.suggest_keep_unlinked else R.string.suggest_add_myself)) }
            }

            is RecognitionViewModel.State.Done -> {
                val list = s.result.candidates
                if (list.isEmpty() || !s.result.isMoomin) {
                    Text(stringResource(R.string.suggest_none), style = MaterialTheme.typography.bodyLarge)
                } else {
                    Text(
                        stringResource(R.string.suggest_looks_like, stringResource(s.result.itemType.label)),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val found = listOfNotNull(
                        stringResource(R.string.field_original_sticker).takeIf { s.result.sticker },
                        stringResource(R.string.field_hang_tag).takeIf { s.result.hangTag },
                        stringResource(R.string.field_sealed).takeIf { s.result.sealed },
                    )
                    val parts = s.result.tags.parts
                    if (parts.isNotEmpty()) {
                        Text(
                            stringResource(R.string.suggest_set_contents, parts.joinToString(", ") { it.name }),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    if (found.isNotEmpty()) {
                        Text(
                            stringResource(R.string.suggest_found_tags, found.joinToString(", ")),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (list.first().catalogId == null) {
                        Text(
                            stringResource(R.string.suggest_not_in_catalog_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(stringResource(R.string.suggest_best), style = MaterialTheme.typography.titleMedium)
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        list.forEachIndexed { i, c ->
                            val entry = vm.catalog.find(c.catalogId)
                            CandidateCard(c, entry, vm.catalog, best = i == 0, selected = i == selected) { vm.selected.value = i }
                        }
                    }
                }
                if (second == null && vm.forItem == null) {
                    OutlinedButton(onClick = onTakeSecondSide, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.suggest_second_side))
                    }
                }
                TextButton(onClick = { confirm(null) }) { Text(stringResource(if (vm.forItem != null) R.string.suggest_keep_unlinked else R.string.suggest_add_myself)) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    // Re-reading an item already in the collection uses its saved photos; new photos are taken in Edit.
                    if (vm.forItem == null) OutlinedButton(onClick = onRetake, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.action_new_photo))
                    }
                    Button(
                        onClick = { confirm(list.getOrNull(selected)) },
                        enabled = list.isNotEmpty() && s.result.isMoomin,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(if (vm.forItem != null) R.string.suggest_use_match else R.string.action_yes_add)) }
                }
            }
        }
    }
}

@Composable
private fun CandidateCard(c: Candidate, entry: CatalogEntry?, catalog: no.mummi.samling.data.Catalog, best: Boolean, selected: Boolean, onSelect: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, onClick = onSelect, role = Role.RadioButton),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RadioButton(selected = selected, onClick = null)
            // The catalog picture, so the user can compare it with their own photo above (editions look alike).
            if (entry != null) CatalogThumb(catalog, entry.id, null, size = 96.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(c.name, style = if (best) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
                // Years help tell near-identical items apart (e.g. a mug re-released later).
                val years = entry?.yearsText()
                Text(
                    when {
                        entry == null -> stringResource(R.string.suggest_not_in_catalog)
                        years != null -> stringResource(R.string.suggest_catalog_years, years)
                        else -> stringResource(R.string.suggest_in_catalog)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                val pct = (c.confidence * 100).roundToInt()
                Text(stringResource(R.string.suggest_confidence, pct), style = MaterialTheme.typography.labelLarge)
                LinearProgressIndicator(progress = { c.confidence.toFloat() }, modifier = Modifier.fillMaxWidth())
                c.reason?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
