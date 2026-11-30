package no.mummi.samling.ui.screens

import no.mummi.samling.data.Category
import no.mummi.samling.data.kindIn
import no.mummi.samling.ui.LocalUndoDelete
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import no.mummi.samling.data.CatalogEntry
import no.mummi.samling.data.sameKindEntry
import no.mummi.samling.data.yearsText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.carousel.HorizontalUncontainedCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import no.mummi.samling.R
import no.mummi.samling.ai.StampReading
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.ui.DetailViewModel
import no.mummi.samling.ui.MummiViewModelFactory
import no.mummi.samling.ui.label
import no.mummi.samling.ui.rememberPhotoFile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(onBack: () -> Unit, onEdit: (String) -> Unit, onRecognize: (CollectionItem) -> Unit) {
    val vm: DetailViewModel = viewModel(factory = MummiViewModelFactory)
    val item by vm.item.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    val undo = LocalUndoDelete.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                actions = {
                    item?.let { i ->
                        IconButton(onClick = { onEdit(i.id) }) {
                            Icon(Icons.Rounded.Edit, stringResource(R.string.action_edit))
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Rounded.Delete, stringResource(R.string.action_delete))
                        }
                    }
                },
            )
        },
    ) { padding ->
        item?.let { Content(it, vm, onRecognize, Modifier.padding(padding)) }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    item?.let { undo(it.id, it.name) }
                    vm.delete(onBack)
                }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun Content(item: CollectionItem, vm: DetailViewModel, onRecognize: (CollectionItem) -> Unit, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState())) {
        PhotoCarousel(item, vm.catalog.sameKindEntry(item)?.let { vm.catalog.imageUri(it.id) })
        Column(Modifier.padding(horizontal = 16.dp, vertical = 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.name, style = MaterialTheme.typography.headlineMedium)
            Text(
                listOfNotNull(
                    stringResource(item.category.label),
                    vm.catalog.find(item.catalogId)?.maker,
                    no.mummi.samling.data.SetParts.decode(item.setContents).size
                        .takeIf { item.category == Category.Sett && it > 1 }?.let { stringResource(R.string.set_pieces, it) },
                    stringResource(R.string.chip_original_box).takeIf { item.originalBox },
                    stringResource(R.string.chip_original_sticker).takeIf { item.originalSticker },
                    stringResource(R.string.chip_hang_tag).takeIf { item.hangTag },
                    stringResource(R.string.chip_sealed).takeIf { item.sealed },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            item.addedBy?.let { who ->
                val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                val date = remember(item.createdAt, locale) { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, locale).format(java.util.Date(item.createdAt)) }
                Text(
                    stringResource(R.string.added_by, who, date),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        CatalogMatchSection(item, vm, onRecognize)

        val parts = remember(item.setContents) { no.mummi.samling.data.SetParts.decode(item.setContents) }
        if (item.category == Category.Sett && parts.isNotEmpty()) Section(R.string.set_contents_title) {
            parts.forEach { p ->
                androidx.compose.material3.ListItem(
                    leadingContent = p.catalogId?.let { id -> { CatalogThumb(vm.catalog, id, null) } },
                    headlineContent = { Text(p.name) },
                    supportingContent = listOfNotNull(
                        p.kindIn(vm.catalog)?.let { stringResource(it.label) }, vm.catalog.find(p.catalogId)?.yearsText(),
                    ).takeIf { it.isNotEmpty() }?.let { { Text(it.joinToString(" · ")) } },
                )
            }
        }

        val hasAbout = listOf(item.series, item.year?.toString(), item.season?.name, item.designer, item.motifSource).any { !it.isNullOrBlank() }
        if (hasAbout) Section(R.string.section_about) {
            Row2(R.string.field_series, item.series)
            Row2(R.string.field_year, item.year?.toString())
            Row2(R.string.field_season, item.season?.let { stringResource(it.label) })
            Row2(R.string.field_designer, item.designer)
            Row2(R.string.field_motif_source, item.motifSource)
        }
        vm.catalog.find(item.catalogId)?.description?.let { text ->
            Section(if (vm.catalog.sameKindEntry(item) != null) R.string.catalog_about else R.string.catalog_about_motif) {
                Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        Section(R.string.section_market) { MarketEstimateSection(item, vm) }
        Section(R.string.price_links_title) {
            PriceLinksSection(item.name, vm.catalog.find(item.catalogId)?.nameFi, key = (item.catalogId ?: item.id) + (if (item.category == Category.Kopp) "" else ":" + item.category.name), kind = item.category, finnWords = vm.catalog.find(item.catalogId)?.finnQuery)
        }
        StampReading.fromJson(item.stampInfo)?.let { reading ->
            Section(R.string.section_stamp) { StampReadingView(reading) }
        }
        val hasMine = listOf(item.condition?.name, item.purchasePriceNok?.toString(), item.ownValueNok?.toString(), item.note).any { !it.isNullOrBlank() }
        if (hasMine) Section(R.string.section_mine) {
            Row2(R.string.field_condition, item.condition?.let { stringResource(it.label) })
            Row2(R.string.field_purchase_price, item.purchasePriceNok?.let { stringResource(R.string.price_nok, it) })
            Row2(R.string.field_own_value, item.ownValueNok?.let { stringResource(R.string.price_nok, it) })
            Row2(R.string.field_note, item.note)
        }
    }
}

/** Which catalog entry this item is matched with, with the ways to fix a wrong match. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogMatchSection(item: CollectionItem, vm: DetailViewModel, onRecognize: (CollectionItem) -> Unit) {
    val linked = vm.catalog.find(item.catalogId)
    val hasKey by vm.settings.hasKey.collectAsState()
    var picking by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<CatalogEntry?>(null) }
    Section(R.string.section_match) {
        ListItem(
            leadingContent = if (linked != null) { { CatalogThumb(vm.catalog, linked.id, null) } } else null,
            headlineContent = { Text(linked?.name ?: stringResource(R.string.match_none)) },
            supportingContent = (
                if (linked?.custom == true) stringResource(R.string.match_in_catalog)
                else linked?.yearsText() ?: if (linked == null) stringResource(R.string.match_none_hint) else null
                )?.let { { Text(it) } },
        )
        FlowRow(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { picking = true }) { Text(stringResource(R.string.match_change)) }
            if (item.inCatalog) TextButton(onClick = { vm.removeFromCatalog() }) { Text(stringResource(R.string.match_remove_from_catalog)) }
            else if (linked != null) TextButton(onClick = { vm.relink(null) }) { Text(stringResource(R.string.match_remove)) }
            if (linked == null) OutlinedButton(onClick = { vm.addToCatalog() }) { Text(stringResource(R.string.match_add_to_catalog)) }
            if (item.motifPhotoPath != null && hasKey) {
                OutlinedButton(onClick = { onRecognize(item) }) { Text(stringResource(R.string.match_recognize_again)) }
            }
        }
    }
    if (picking) CatalogPickerSheet(vm.catalog, onPick = { picking = false; chosen = it }, onDismiss = { picking = false })
    chosen?.let { entry ->
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text(stringResource(R.string.match_replace_title)) },
            text = { Text(stringResource(R.string.match_replace_text)) },
            confirmButton = { TextButton(onClick = { vm.relink(entry); chosen = null }) { Text(stringResource(R.string.match_replace_confirm)) } },
            dismissButton = { TextButton(onClick = { chosen = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private data class PhotoSlide(val name: String?, val catalogUri: String?, val label: Int)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoCarousel(item: CollectionItem, catalogImage: String?) {
    // The bundled catalog picture comes first or last, following the "Pictures" setting; own photos are always there.
    val pictures by (LocalContext.current.applicationContext as no.mummi.samling.MummiApplication).settings.listPictures.collectAsState()
    val own = listOfNotNull(
        item.motifPhotoPath?.let { it to R.string.photo_motif },
        item.motifBackPhotoPath?.let { it to R.string.photo_motif_back },
        item.bottomPhotoPath?.let { it to R.string.photo_bottom },
    ).map { (name, label) -> PhotoSlide(name, null, label) }
    val reference = listOfNotNull(catalogImage?.let { PhotoSlide(null, it, R.string.photo_catalog) })
    val photos = if (pictures == no.mummi.samling.data.ListPictures.Catalog) reference + own else own + reference
    if (photos.isEmpty()) return
    var viewing by remember { mutableStateOf<Int?>(null) }
    viewing?.let { start ->
        PhotoViewer(photos.map { StripPhoto(it.label, it.name, it.catalogUri) }, start, onDismiss = { viewing = null })
    }
    HorizontalUncontainedCarousel(
        state = rememberCarouselState { photos.size },
        itemWidth = 280.dp,
        itemSpacing = 8.dp,
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.fillMaxWidth().height(280.dp).padding(bottom = 16.dp),
    ) { index ->
        val slide = photos[index]
        val shape = Modifier.fillMaxSize().maskClip(MaterialTheme.shapes.extraLarge).clickable { viewing = index }
        if (slide.catalogUri != null) {
            // Product shots on white: shown whole, so the handle is not cut off.
            androidx.compose.foundation.layout.Box(shape.background(androidx.compose.ui.graphics.Color.White)) {
                AsyncImage(slide.catalogUri, stringResource(slide.label), Modifier.fillMaxSize().padding(12.dp), contentScale = ContentScale.Fit)
            }
        } else {
            AsyncImage(rememberPhotoFile(slide.name), stringResource(slide.label), shape, contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun Section(title: Int, content: @Composable () -> Unit) {
    HorizontalDivider(Modifier.padding(top = 16.dp))
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
    )
    content()
}

/** Shows a labelled value; skipped when the value is missing. */
@Composable
private fun Row2(label: Int, value: String?) {
    if (value.isNullOrBlank()) return
    ListItem(
        overlineContent = { Text(stringResource(label)) },
        headlineContent = { Text(value) },
    )
}
