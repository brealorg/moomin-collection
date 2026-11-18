package no.mummi.samling.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import no.mummi.samling.data.Catalog
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.focusable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import no.mummi.samling.R
import no.mummi.samling.data.CatalogEntry
import no.mummi.samling.data.Category
import no.mummi.samling.data.isNew
import no.mummi.samling.data.yearsText
import no.mummi.samling.ui.CatalogViewModel
import no.mummi.samling.ui.MummiViewModelFactory

@Composable
fun CatalogScreen(onOpen: (String) -> Unit) {
    val vm: CatalogViewModel = viewModel(factory = MummiViewModelFactory)
    val query by vm.query.collectAsState()
    val entries by vm.entries.collectAsState()
    val owned by vm.ownedIds.collectAsState()
    val wished by vm.wishIds.collectAsState()
    val ownPhotos by vm.ownPhotos.collectAsState()

    // Give focus to the screen itself so the search field does not get the initial focus (and open
    // the keyboard) when the tab appears. The user can still tap the field.
    val screenFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { screenFocus.requestFocus() }

    Column(Modifier.fillMaxSize().focusRequester(screenFocus).focusable()) {
        SearchField(query, { vm.query.value = it }, stringResource(R.string.catalog_search), Modifier.align(Alignment.CenterHorizontally))
        val kind by vm.kind.collectAsState()
        val newOnly by vm.newOnly.collectAsState()
        val hasNew by vm.hasNew.collectAsState()
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        ) {
            item {
                androidx.compose.material3.FilterChip(kind == null && !newOnly, { vm.kind.value = null; vm.newOnly.value = false }, { Text(stringResource(R.string.filter_alle)) })
            }
            // what the weekly shop check added; only there when it found something
            if (hasNew) item {
                androidx.compose.material3.FilterChip(newOnly, { vm.newOnly.value = !newOnly }, { Text(stringResource(R.string.catalog_filter_new)) })
            }
            items(listOf(Category.Kopp, Category.MiniKopp, Category.Bolle, Category.Tallerken, Category.Kanne, Category.Sett, Category.Annet)) { c ->
                androidx.compose.material3.FilterChip(
                    selected = kind == c,
                    onClick = { vm.kind.value = if (kind == c) null else c },
                    label = { Text(stringResource(c.catalogFilterLabel())) },
                )
            }
        }
        if (entries.isEmpty()) {
            EmptyState(Icons.Rounded.SearchOff, stringResource(R.string.catalog_empty), stringResource(R.string.empty_no_matches_hint))
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(entries, key = { it.id }) { entry ->
                CatalogRow(
                    entry = entry,
                    catalog = vm.catalog,
                    ownPhoto = ownPhotos[entry.id],
                    owned = entry.id in owned,
                    wished = entry.id in wished,
                    onWish = { vm.toggleWish(entry) },
                    onAdd = { vm.addToCollection(entry) },
                    onClick = { onOpen(entry.id) },
                )
            }
        }
    }
}

@Composable
private fun CatalogRow(
    entry: CatalogEntry,
    catalog: Catalog,
    ownPhoto: String?,
    owned: Boolean,
    wished: Boolean,
    onWish: () -> Unit,
    onAdd: () -> Unit,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            Box {
                CatalogThumb(catalog, entry.id, ownPhoto)
                if (owned) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = stringResource(R.string.catalog_owned),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.BottomEnd).size(20.dp)
                            .background(MaterialTheme.colorScheme.surface, CircleShape),
                    )
                }
            }
        },
        headlineContent = { Text(entry.name) },
        supportingContent = listOfNotNull(
            if (entry.isNew) stringResource(R.string.catalog_new_label) else null, entry.yearsText(), entry.series,
        ).takeIf { it.isNotEmpty() }
            ?.let { parts -> { Text(parts.joinToString(" · ")) } },
        trailingContent = {
            androidx.compose.foundation.layout.Row {
                if (!owned) WishHeart(wished, onWish)
                if (!owned) {
                    IconButton(onClick = onAdd) {
                        Icon(Icons.Rounded.AddCircle, contentDescription = stringResource(R.string.catalog_add))
                    }
                }
            }
        },
    )
}

private fun Category.catalogFilterLabel(): Int = when (this) {
    Category.Kopp -> R.string.filter_kopper
    Category.MiniKopp -> R.string.filter_mini
    Category.Bolle -> R.string.filter_boller
    Category.Tallerken -> R.string.filter_tallerkener
    Category.Kanne -> R.string.filter_kanner
    Category.Sett -> R.string.filter_sett
    Category.Annet -> R.string.filter_annet
}
