package no.mummi.samling.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import no.mummi.samling.R
import no.mummi.samling.data.CatalogEntry
import no.mummi.samling.data.yearsText
import no.mummi.samling.ui.CatalogDetailViewModel
import no.mummi.samling.ui.MummiViewModelFactory

/** One catalog entry: picture, facts and the description from the moomin.com guide. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogDetailScreen(onBack: () -> Unit, onOpenOwned: (String) -> Unit) {
    val vm: CatalogDetailViewModel = viewModel(factory = MummiViewModelFactory)
    val owned by vm.ownedItem.collectAsState()
    val wished by vm.wished.collectAsState()
    val entry = vm.entry

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        if (entry == null) return@Scaffold
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            vm.catalog.imageUri(entry.id)?.let {
                AsyncImage(
                    model = it,
                    contentDescription = entry.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(260.dp).padding(horizontal = 16.dp).clip(MaterialTheme.shapes.extraLarge),
                )
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(entry.name, style = MaterialTheme.typography.headlineMedium)
                entry.yearsText()?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (owned != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            if (owned?.category == no.mummi.samling.data.Category.Sett && owned?.catalogId != entry.id)
                                stringResource(R.string.catalog_you_have_in_set, owned?.name.orEmpty())
                            else stringResource(R.string.catalog_you_have),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Actions(vm, owned?.id, wished, onOpenOwned)
            }

            Facts(entry)

            HorizontalDivider(Modifier.padding(top = 8.dp))
            Column(Modifier.padding(top = 8.dp)) {
                Text(
                    stringResource(R.string.price_links_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                PriceLinksSection(entry.name, entry.nameFi, key = entry.id, finnWords = entry.finnQuery)
            }

            entry.description?.let {
                HorizontalDivider(Modifier.padding(top = 8.dp))
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.catalog_about), style = MaterialTheme.typography.titleMedium)
                    Text(it, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.catalog_description_source),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    entry.moreUrl?.let { url -> ReadMore(url) }
                }
            }
        }
    }
}

@Composable
private fun Actions(vm: CatalogDetailViewModel, ownedId: String?, wished: Boolean, onOpenOwned: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (ownedId != null) {
            Button(onClick = { onOpenOwned(ownedId) }) { Text(stringResource(R.string.catalog_open_mine)) }
        } else {
            FilledTonalButton(onClick = { vm.addToCollection() }) {
                Icon(Icons.Rounded.AddCircle, contentDescription = null)
                Text(stringResource(R.string.catalog_add), Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = { vm.toggleWish() }) {
                Icon(if (wished) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, contentDescription = null)
                Text(
                    stringResource(if (wished) R.string.wish_remove else R.string.wish_add),
                    Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun Facts(entry: CatalogEntry) {
    entry.otherNames.takeIf { it.isNotEmpty() }?.let { Fact(R.string.catalog_also_known, it.joinToString(", ")) }
    Fact(R.string.field_series, entry.series)
    Fact(R.string.field_designer, entry.designer)
    Fact(R.string.field_motif_source, entry.motifSource)
    entry.season?.let { Fact(R.string.field_season, stringResource(if (it.name == "Sommer") R.string.season_sommer else R.string.season_vinter)) }
}

@Composable
private fun Fact(label: Int, value: String?) {
    if (value.isNullOrBlank()) return
    ListItem(overlineContent = { Text(stringResource(label)) }, headlineContent = { Text(value) })
}

@Composable
private fun ReadMore(url: String) {
    val context = LocalContext.current
    TextButton(onClick = { context.openUrl(url) }) {
        Text(stringResource(R.string.catalog_read_more))
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.padding(start = 8.dp))
    }
}
