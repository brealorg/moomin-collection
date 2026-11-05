package no.mummi.samling.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.focusable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import no.mummi.samling.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.ui.draw.clip
import no.mummi.samling.data.Catalog
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.ViewMode
import no.mummi.samling.data.yearsText
import no.mummi.samling.ui.CollectionFilter
import no.mummi.samling.ui.CollectionViewModel
import no.mummi.samling.ui.MummiViewModelFactory
import no.mummi.samling.ui.rememberPhotoFile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(onOpenItem: (String) -> Unit, onAdd: () -> Unit) {
    val vm: CollectionViewModel = viewModel(factory = MummiViewModelFactory)
    val query by vm.query.collectAsState()
    val filter by vm.filter.collectAsState()
    val items by vm.items.collectAsState()
    val viewMode by vm.settings.viewMode.collectAsState()

    // Give focus to the screen itself so the search field does not get the initial focus (and open
    // the keyboard) when the screen appears. The user can still tap the field.
    val screenFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { screenFocus.requestFocus() }

    Column(Modifier.fillMaxSize().focusRequester(screenFocus).focusable()) {
        SearchBar(
            inputField = {
                SearchBarDefaults.InputField(
                    query = query,
                    onQueryChange = { vm.query.value = it },
                    onSearch = {},
                    expanded = false,
                    onExpandedChange = {},
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                )
            },
            expanded = false,
            onExpandedChange = {},
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 16.dp),
        ) {}

        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CollectionFilter.entries.forEach { f ->
                FilterChip(
                    selected = f == filter,
                    onClick = { vm.filter.value = f },
                    label = { Text(stringResource(f.label())) },
                )
            }
        }

        val list = items
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyState(onAdd)
            else -> when (viewMode) {
                ViewMode.Grid -> ItemGrid(list, vm.catalog, onOpenItem)
                ViewMode.List -> ItemList(list, vm.catalog, onOpenItem)
                ViewMode.Gallery -> ItemGallery(list, vm.catalog, onOpenItem)
            }
        }
    }
}

/** "1990–1993" from the catalog when linked, else the single year the user entered. */
private fun yearsLabel(item: CollectionItem, catalog: Catalog): String? =
    catalog.find(item.catalogId)?.yearsText() ?: item.year?.toString()

@Composable
private fun ItemGrid(list: List<CollectionItem>, catalog: Catalog, onOpenItem: (String) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(list, key = { it.id }) { item ->
            Card(onClick = { onOpenItem(item.id) }, modifier = Modifier.fillMaxWidth()) {
                ItemImage(item, catalog, Modifier.fillMaxWidth().aspectRatio(1f))
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                    yearsLabel(item, catalog)?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemList(list: List<CollectionItem>, catalog: Catalog, onOpenItem: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        items(list, key = { it.id }) { item ->
            ListItem(
                modifier = Modifier.clickable { onOpenItem(item.id) },
                leadingContent = { ItemImage(item, catalog, Modifier.size(ThumbSize).clip(MaterialTheme.shapes.medium)) },
                headlineContent = { Text(item.name) },
                supportingContent = listOfNotNull(yearsLabel(item, catalog), item.series).takeIf { it.isNotEmpty() }
                    ?.let { parts -> { Text(parts.joinToString(" · ")) } },
            )
        }
    }
}

/** Large pictures in a Material 3 multi-browse carousel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemGallery(list: List<CollectionItem>, catalog: Catalog, onOpenItem: (String) -> Unit) {
    HorizontalMultiBrowseCarousel(
        state = rememberCarouselState { list.size },
        preferredItemWidth = 260.dp,
        itemSpacing = 8.dp,
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.fillMaxWidth().height(440.dp).padding(top = 16.dp),
    ) { index ->
        val item = list[index]
        Box(
            Modifier.fillMaxSize().maskClip(MaterialTheme.shapes.extraLarge).clickable { onOpenItem(item.id) },
        ) {
            ItemImage(item, catalog, Modifier.fillMaxSize())
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)).padding(12.dp),
            ) {
                Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                yearsLabel(item, catalog)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun CollectionFilter.label(): Int = when (this) {
    CollectionFilter.Alle -> R.string.filter_alle
    CollectionFilter.Kopper -> R.string.filter_kopper
    CollectionFilter.Mini -> R.string.filter_mini
    CollectionFilter.Boller -> R.string.filter_boller
    CollectionFilter.Sesong -> R.string.filter_sesong
    CollectionFilter.Annet -> R.string.filter_annet
}

@Composable
private fun EmptyState(onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.empty_collection), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.empty_collection_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        androidx.compose.material3.FilledTonalButton(onClick = onAdd, modifier = Modifier.padding(top = 16.dp)) {
            Text(stringResource(R.string.action_add_manually))
        }
    }
}
