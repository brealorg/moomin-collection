package no.mummi.samling.ui.screens

import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.SearchOff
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
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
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
import androidx.compose.ui.platform.LocalContext
import java.text.NumberFormat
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import no.mummi.samling.data.CollectionSort
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.ui.draw.clip
import no.mummi.samling.data.Catalog
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.ViewMode
import no.mummi.samling.data.yearsText
import no.mummi.samling.ui.CollectionRow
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
    val sort by vm.settings.collectionSort.collectAsState()
    val refreshing by vm.refreshing.collectAsState()
    val snackbar = no.mummi.samling.ui.LocalSnackbarHost.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    LaunchedEffect(vm) {
        for (ok in vm.refreshResult) {
            snackbar?.currentSnackbarData?.dismiss()
            snackbar?.showSnackbar(resources.getString(if (ok) R.string.refresh_done else R.string.refresh_failed))
        }
    }

    // Give focus to the screen itself so the search field does not get the initial focus (and open
    // the keyboard) when the screen appears. The user can still tap the field.
    val screenFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { screenFocus.requestFocus() }

    Column(Modifier.fillMaxSize().focusRequester(screenFocus).focusable()) {
        SearchField(query, { vm.query.value = it }, stringResource(R.string.search_hint), Modifier.align(Alignment.CenterHorizontally))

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
        if (list != null) CountAndSort(list.size, sort, vm.settings::setCollectionSort)
        // "Added 30 Nov" on each row while the list is sorted by when things were added
        val added: (CollectionItem) -> String? = if (sort == CollectionSort.RecentlyAdded) addedLabel() else { _ -> null }
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = vm::refresh,
            modifier = Modifier.fillMaxSize(),
        ) {
        when {
            list == null -> Unit
            // empty states sit in a scrollable list so pull to refresh also works on an empty collection
            list.isEmpty() -> PullableEmpty {
                when {
                    query.isBlank() && filter == CollectionFilter.IkkeKoblet ->
                        EmptyState(Icons.Rounded.Check, stringResource(R.string.empty_all_matched), stringResource(R.string.empty_all_matched_hint))
                    query.isNotBlank() || filter != CollectionFilter.Alle ->
                        EmptyState(Icons.Rounded.SearchOff, stringResource(R.string.empty_no_matches), stringResource(R.string.empty_no_matches_hint))
                    else -> EmptyState(
                        Icons.Rounded.LocalCafe, stringResource(R.string.empty_collection), stringResource(R.string.empty_collection_hint),
                    ) {
                        androidx.compose.material3.FilledTonalButton(onClick = onAdd, modifier = Modifier.padding(top = 8.dp)) {
                            Text(stringResource(R.string.action_add_manually))
                        }
                    }
                }
            }
            else -> when (viewMode) {
                ViewMode.Grid -> ItemGrid(list, vm.catalog, added, onOpenItem)
                ViewMode.List -> ItemList(list, vm.catalog, vm.prices.collectAsState().value, added, onOpenItem)
                ViewMode.Gallery -> ItemGallery(list, vm.catalog, added, onOpenItem)
            }
        }
        }
    }
}

/** "1990–1993" from the catalog when linked, else the single year the user entered. */
private fun yearsLabel(item: CollectionItem, catalog: Catalog): String? =
    catalog.find(item.catalogId)?.yearsText() ?: item.year?.toString()

/** The line under a row's name: "In set: <name>" for a piece of a set, else years, plus "4 pieces" for a set. */
@Composable
private fun rowDetail(row: CollectionRow, catalog: Catalog): String? {
    row.inSet?.let { return stringResource(R.string.set_in, it) }
    return listOfNotNull(yearsLabel(row.item, catalog), row.pieces?.let { stringResource(R.string.set_pieces, it) })
        .joinToString(" · ").ifEmpty { null }
}

@Composable
private fun ItemGrid(list: List<CollectionRow>, catalog: Catalog, added: (CollectionItem) -> String?, onOpenItem: (String) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(list, key = { it.key }) { row ->
            val item = row.item
            Card(onClick = { onOpenItem(item.id) }, modifier = Modifier.fillMaxWidth()) {
                ItemImage(item, catalog, Modifier.fillMaxWidth().aspectRatio(1f))
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    // Two title lines and a years line are always reserved, so every card in a row is equally tall.
                    Text(item.name, style = MaterialTheme.typography.titleSmall, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        added(item) ?: rowDetail(row, catalog) ?: " ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ItemList(list: List<CollectionRow>, catalog: Catalog, prices: Map<String, Int>, added: (CollectionItem) -> String?, onOpenItem: (String) -> Unit) {
    val resources = LocalContext.current.resources
    val nf = remember(resources) { NumberFormat.getIntegerInstance(resources.configuration.locales[0]) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        items(list, key = { it.key }) { row ->
            val item = row.item
            ListItem(
                modifier = Modifier.clickable { onOpenItem(item.id) },
                leadingContent = { ItemImage(item, catalog, Modifier.size(ThumbSize).clip(MaterialTheme.shapes.medium)) },
                headlineContent = { Text(item.name) },
                supportingContent = run {
                    val parts = if (row.inSet != null) listOfNotNull(added(item), rowDetail(row, catalog))
                    else listOfNotNull(added(item), rowDetail(row, catalog), item.series)
                    // The estimate's midpoint; a piece shown from inside a set has no price of its own (the set has it).
                    val price = prices[item.id]?.takeIf { row.inSet == null }
                    if (parts.isEmpty() && price == null) null
                    else {
                        {
                            Column {
                                if (parts.isNotEmpty()) Text(parts.joinToString(" · "))
                                if (price != null) SuggestionChip(
                                    onClick = { onOpenItem(item.id) },
                                    label = { Text(stringResource(R.string.collection_row_price, nf.format(price))) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                    border = null,
                                )
                            }
                        }
                    }
                },
            )
        }
    }
}

/** Large pictures in a Material 3 multi-browse carousel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemGallery(list: List<CollectionRow>, catalog: Catalog, added: (CollectionItem) -> String?, onOpenItem: (String) -> Unit) {
    HorizontalMultiBrowseCarousel(
        state = rememberCarouselState { list.size },
        preferredItemWidth = 260.dp,
        itemSpacing = 8.dp,
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.fillMaxWidth().height(440.dp).padding(top = 16.dp),
    ) { index ->
        val row = list[index]
        val item = row.item
        Box(
            Modifier.fillMaxSize().maskClip(MaterialTheme.shapes.extraLarge).clickable { onOpenItem(item.id) },
        ) {
            ItemImage(item, catalog, Modifier.fillMaxSize())
            if (carouselItemDrawInfo.size >= carouselItemDrawInfo.maxSize * 0.9f) {
                Column(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)).padding(12.dp),
                ) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    (added(item) ?: rowDetail(row, catalog))?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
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
    CollectionFilter.Tallerkener -> R.string.filter_tallerkener
    CollectionFilter.Kanner -> R.string.filter_kanner
    CollectionFilter.Sett -> R.string.filter_sett
    CollectionFilter.Sesong -> R.string.filter_sesong
    CollectionFilter.Annet -> R.string.filter_annet
    CollectionFilter.IkkeKoblet -> R.string.filter_unmatched
}

/** An empty state that fills the screen inside a scrollable list, so the pull to refresh around it can be pulled. */
@Composable
private fun PullableEmpty(content: @Composable () -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) { item { Box(Modifier.fillParentMaxSize()) { content() } } }
}

/** "28 items" on the left, the sort menu on the right. */
@Composable
private fun CountAndSort(count: Int, sort: CollectionSort, onSort: (CollectionSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            pluralStringResource(R.plurals.collection_count, count, count),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Box {
            TextButton(onClick = { open = true }) {
                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = stringResource(R.string.sort_label), Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(sort.label()))
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                CollectionSort.entries.forEach { s ->
                    DropdownMenuItem(
                        text = { Text(stringResource(s.label())) },
                        onClick = { onSort(s); open = false },
                        trailingIcon = if (s == sort) { { Icon(Icons.Rounded.Check, contentDescription = null) } } else null,
                    )
                }
            }
        }
    }
}

private fun CollectionSort.label(): Int = when (this) {
    CollectionSort.Name -> R.string.sort_name
    CollectionSort.RecentlyAdded -> R.string.sort_recent
    CollectionSort.Year -> R.string.sort_year
}

/** "Added 30 Nov" (with the year when it is not this year), in the phone's language. */
@Composable
private fun addedLabel(): (CollectionItem) -> String {
    val resources = androidx.compose.ui.platform.LocalResources.current
    val locale = resources.configuration.locales[0]
    return remember(resources, locale) {
        val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val short = java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM"), locale)
        val long = java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMMyyyy"), locale)
        val cal = java.util.Calendar.getInstance()
        val label: (CollectionItem) -> String = { item ->
            cal.timeInMillis = item.createdAt
            val date = java.util.Date(item.createdAt)
            resources.getString(R.string.collection_added, (if (cal.get(java.util.Calendar.YEAR) == thisYear) short else long).format(date))
        }
        label
    }
}
