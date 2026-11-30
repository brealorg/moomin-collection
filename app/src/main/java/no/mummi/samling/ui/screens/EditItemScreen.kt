package no.mummi.samling.ui.screens

import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.graphics.Color
import no.mummi.samling.data.yearsText
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import no.mummi.samling.R
import no.mummi.samling.ai.StampReading
import no.mummi.samling.data.Category
import no.mummi.samling.data.kindIn
import no.mummi.samling.data.Condition
import no.mummi.samling.data.PhotoKind
import no.mummi.samling.data.Season
import no.mummi.samling.ui.EditViewModel
import no.mummi.samling.ui.FormState
import no.mummi.samling.ui.MummiViewModelFactory
import no.mummi.samling.ui.label
import no.mummi.samling.ui.message
import no.mummi.samling.ui.rememberPhotoFile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditItemScreen(
    onBack: () -> Unit,
    onCamera: (PhotoKind) -> Unit,
    onOpenSettings: () -> Unit,
    results: SavedStateHandle,
) {
    val vm: EditViewModel = viewModel(factory = MummiViewModelFactory)
    val form by vm.draft.collectAsState()

    // The camera screen hands photos back through this back stack entry's saved state.
    LaunchedEffect(results) {
        launch {
            results.getStateFlow<String?>(EditViewModel.KEY_MOTIF_RESULT, null).filterNotNull().collect {
                vm.setPhoto(PhotoKind.Motif, it)
                results[EditViewModel.KEY_MOTIF_RESULT] = null
            }
        }
        launch {
            results.getStateFlow<String?>(EditViewModel.KEY_MOTIF_BACK_RESULT, null).filterNotNull().collect {
                vm.setPhoto(PhotoKind.MotifBack, it)
                results[EditViewModel.KEY_MOTIF_BACK_RESULT] = null
            }
        }
        launch {
            results.getStateFlow<String?>(EditViewModel.KEY_BOTTOM_RESULT, null).filterNotNull().collect {
                vm.setPhotoAndRead(PhotoKind.Bottom, it)
                results[EditViewModel.KEY_BOTTOM_RESULT] = null
            }
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(vm) {
        for (u in vm.photoFailed) android.widget.Toast.makeText(context, R.string.photo_import_failed, android.widget.Toast.LENGTH_LONG).show()
    }
    val saving by vm.saving.collectAsState()

    val duplicate by vm.duplicateOf.collectAsState()
    duplicate?.let { name ->
        AlertDialog(
            onDismissRequest = { vm.duplicateOf.value = null },
            title = { Text(stringResource(R.string.duplicate_title)) },
            text = { Text(stringResource(R.string.duplicate_text, name)) },
            confirmButton = {
                TextButton(onClick = { vm.duplicateOf.value = null; vm.save(onBack, allowDuplicate = true) }) {
                    Text(stringResource(R.string.duplicate_add_another))
                }
            },
            dismissButton = { TextButton(onClick = { vm.duplicateOf.value = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (vm.isNew) R.string.title_new_item else R.string.title_edit_item)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                actions = {
                    TextButton(onClick = { vm.save(onBack) }, enabled = form?.name?.isNotBlank() == true && !saving) {
                        Text(stringResource(if (vm.isNew) R.string.action_add else R.string.action_save))
                    }
                },
            )
        },
    ) { padding ->
        form?.let { f ->
            Form(f, vm, onCamera, onOpenSettings, modifier = Modifier.padding(padding))
        }
    }
}

@Composable
private fun Form(
    f: FormState,
    vm: EditViewModel,
    onCamera: (PhotoKind) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier,
) {
    val digits = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)
    val words = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)
    val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next)
    // The name is only flagged once the user has been in the field and left it empty, not on a fresh form.
    var nameVisited by remember { mutableStateOf(false) }
    var nameLeft by remember { mutableStateOf(false) }
    Column(
        modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PhotoSlot(R.string.photo_motif, f.motifPhoto, Modifier.weight(1f),
                onCamera = { onCamera(PhotoKind.Motif) },
                onPicked = { vm.importPhoto(PhotoKind.Motif, it) },
                onRemove = { vm.setPhoto(PhotoKind.Motif, null) })
            PhotoSlot(R.string.photo_motif_back, f.motifBackPhoto, Modifier.weight(1f),
                onCamera = { onCamera(PhotoKind.MotifBack) },
                onPicked = { vm.importPhoto(PhotoKind.MotifBack, it) },
                onRemove = { vm.setPhoto(PhotoKind.MotifBack, null) })
            PhotoSlot(R.string.photo_bottom, f.bottomPhoto, Modifier.weight(1f),
                onCamera = { onCamera(PhotoKind.Bottom) },
                onPicked = { vm.importPhoto(PhotoKind.Bottom, it) },
                onRemove = { vm.setPhoto(PhotoKind.Bottom, null) })
        }

        if (f.bottomPhoto != null) StampSection(f, vm, onOpenSettings)

        OutlinedTextField(
            f.name, { v -> vm.update { it.copy(name = v) } },
            Modifier.fillMaxWidth().onFocusChanged { st ->
                if (st.isFocused) nameVisited = true else if (nameVisited) nameLeft = true
            },
            label = { Text(stringResource(R.string.field_name)) }, singleLine = true,
            isError = nameLeft && f.name.isBlank(),
            supportingText = if (nameLeft && f.name.isBlank()) ({ Text(stringResource(R.string.field_name_required)) }) else null,
            keyboardOptions = words,
        )

        ChipRow(R.string.field_category) {
            Category.entries.forEach { c ->
                FilterChip(f.category == c, { vm.update { it.copy(category = c) } }, { Text(stringResource(c.label)) })
            }
        }
        if (f.category in setOf(Category.MiniKopp, Category.Bolle, Category.Tallerken)) MugLinkSection(f, vm)
        if (f.category == Category.Sett) SetContentsSection(f, vm)
        OutlinedTextField(f.series, { v -> vm.update { it.copy(series = v) } }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.field_series)) }, singleLine = true, keyboardOptions = words)
        OutlinedTextField(f.year, { v -> vm.update { it.copy(year = v.filter(Char::isDigit).take(4)) } }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.field_year)) }, singleLine = true, keyboardOptions = digits)
        ChipRow(R.string.field_season) {
            Season.entries.forEach { s ->
                FilterChip(f.season == s, { vm.update { it.copy(season = if (it.season == s) null else s) } },
                    { Text(stringResource(s.label)) })
            }
        }
        OutlinedTextField(f.designer, { v -> vm.update { it.copy(designer = v) } }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.field_designer)) }, singleLine = true, keyboardOptions = words)
        OutlinedTextField(f.motifSource, { v -> vm.update { it.copy(motifSource = v) } }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.field_motif_source)) }, singleLine = true, keyboardOptions = sentences)

        ChipRow(R.string.field_condition) {
            Condition.entries.forEach { c ->
                FilterChip(f.condition == c, { vm.update { it.copy(condition = if (it.condition == c) null else c) } },
                    { Text(stringResource(c.label)) })
            }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(f.originalBox, role = Role.Switch) { v -> vm.update { it.copy(originalBox = v) } },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.field_original_box), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(f.originalBox, null)
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(f.originalSticker, role = Role.Switch) { v -> vm.update { it.copy(originalSticker = v) } },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.field_original_sticker), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(f.originalSticker, null)
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(f.hangTag, role = Role.Switch) { v -> vm.update { it.copy(hangTag = v) } },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.field_hang_tag), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(f.hangTag, null)
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(f.sealed, role = Role.Switch) { v -> vm.update { it.copy(sealed = v) } },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.field_sealed), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(f.sealed, null)
        }
        OutlinedTextField(f.price, { v -> vm.update { it.copy(price = v.filter(Char::isDigit).take(7)) } }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.field_purchase_price)) }, singleLine = true, keyboardOptions = digits)
        OutlinedTextField(f.value, { v -> vm.update { it.copy(value = v.filter(Char::isDigit).take(7)) } }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.field_own_value)) }, singleLine = true, keyboardOptions = digits)
        OutlinedTextField(f.note, { v -> vm.update { it.copy(note = v) } }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.field_note)) }, minLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
    }
}

@Composable
private fun StampSection(f: FormState, vm: EditViewModel, onOpenSettings: () -> Unit) {
    val hasKey by vm.settings.hasKey.collectAsState()
    val busy by vm.stampBusy.collectAsState()
    val error by vm.stampError.collectAsState()
    val reading = remember(f.stampInfo) { StampReading.fromJson(f.stampInfo) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.section_stamp), style = MaterialTheme.typography.titleMedium)
        when {
            busy -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.stamp_reading))
            }
            !hasKey && reading == null -> {
                Text(stringResource(R.string.error_no_key), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = onOpenSettings) { Text(stringResource(R.string.action_open_settings)) }
            }
            error != null -> {
                Text(stringResource(error!!.message), color = MaterialTheme.colorScheme.error)
                Button(onClick = { vm.readStamp() }) { Text(stringResource(R.string.action_try_again)) }
            }
        }
        reading?.let {
            StampReadingView(it)
            if (!busy && hasKey) {
                TextButton(onClick = { vm.readStamp() }) { Text(stringResource(R.string.action_read_stamp_again)) }
            }
        }
        if (reading == null && !busy && hasKey && error == null) {
            // Only reached if the automatic reading did not start (e.g. a key was added afterwards).
            Button(onClick = { vm.readStamp() }) { Text(stringResource(R.string.action_read_stamp)) }
        }
    }
}

@Composable
private fun PhotoSlot(
    label: Int,
    photo: String?,
    modifier: Modifier,
    onCamera: () -> Unit,
    onPicked: (Uri) -> Unit,
    onRemove: () -> Unit,
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }
    val file = rememberPhotoFile(photo)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (file == null) {
                Icon(
                    Icons.Rounded.AddAPhoto, contentDescription = null,
                    modifier = Modifier.align(Alignment.Center).size(32.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (file != null) {
                AsyncImage(file, contentDescription = stringResource(label),
                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                FilledTonalIconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(40.dp)) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.photo_remove_slot, stringResource(label)))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalIconButton(onClick = onCamera) {
                Icon(Icons.Rounded.PhotoCamera, stringResource(R.string.photo_take_slot, stringResource(label)))
            }
            FilledTonalIconButton(onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) {
                Icon(Icons.Rounded.PhotoLibrary, stringResource(R.string.photo_pick_slot, stringResource(label)))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(label: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

/** For a mini mug, bowl or plate: pick the mug whose illustration it carries; the mug's facts fill in. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MugLinkSection(f: FormState, vm: EditViewModel) {
    val linked = vm.catalog.find(f.base.catalogId)
    var picking by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.mug_link_title), style = MaterialTheme.typography.labelLarge)
        Text(stringResource(R.string.mug_link_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (linked != null) {
            ListItem(
                leadingContent = { CatalogThumb(vm.catalog, linked.id, null) },
                headlineContent = { Text(linked.name) },
                supportingContent = linked.yearsText()?.let { { Text(it) } },
                trailingContent = {
                    IconButton(onClick = { vm.linkMug(null) }) { Icon(Icons.Rounded.Close, stringResource(R.string.mug_link_clear)) }
                },
            )
        }
        OutlinedButton(onClick = { picking = true }) {
            Text(stringResource(if (linked == null) R.string.mug_link_choose else R.string.mug_link_change))
        }
    }
    if (picking) CatalogPickerSheet(vm.catalog, onPick = { vm.linkMug(it); picking = false }, onDismiss = { picking = false })
}

/**
 * What is inside a set: catalog entries or plain names, each with what kind of piece it is. Identical pieces are
 * separate rows ("one more" copies a row), so a box of four mini mugs counts as four.
 */
@Composable
private fun SetContentsSection(f: FormState, vm: EditViewModel) {
    var picking by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    // A typed piece gets this kind; it follows the last piece, so a box of mini mugs needs choosing once.
    var typedKind by remember { mutableStateOf(f.parts.lastOrNull()?.kind ?: Category.MiniKopp) }
    val add = { p: no.mummi.samling.data.SetPart -> vm.update { it.copy(parts = it.parts + p) } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (f.parts.size > 1) stringResource(R.string.set_contents_title_count, f.parts.size) else stringResource(R.string.set_contents_title),
            style = MaterialTheme.typography.labelLarge,
        )
        Text(stringResource(R.string.set_contents_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (f.parts.isEmpty()) {
            Text(stringResource(R.string.set_contents_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        f.parts.forEachIndexed { i, p ->
            ListItem(
                leadingContent = p.catalogId?.let { id -> { CatalogThumb(vm.catalog, id, null) } },
                headlineContent = { Text(p.name) },
                supportingContent = listOfNotNull(
                    p.kindIn(vm.catalog)?.let { stringResource(it.label) }, vm.catalog.find(p.catalogId)?.yearsText(),
                ).takeIf { it.isNotEmpty() }?.let { { Text(it.joinToString(" · ")) } },
                trailingContent = {
                    Row {
                        IconButton(onClick = { add(p) }) {
                            Icon(Icons.Rounded.ContentCopy, stringResource(R.string.set_one_more, p.name))
                        }
                        IconButton(onClick = { vm.update { it.copy(parts = it.parts.filterIndexed { j, _ -> j != i }) } }) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.set_remove, p.name))
                        }
                    }
                },
            )
        }
        OutlinedButton(onClick = { picking = true }) { Text(stringResource(R.string.set_add_from_catalog)) }
        Text(stringResource(R.string.set_piece_kind), style = MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Category.Kopp, Category.MiniKopp, Category.Bolle, Category.Tallerken, Category.Kanne, Category.Annet).forEach { k ->
                FilterChip(selected = typedKind == k, onClick = { typedKind = k }, label = { Text(stringResource(k.label)) })
            }
        }
        OutlinedTextField(
            typed, { typed = it.take(80) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.set_add_by_name)) }, singleLine = true,
            trailingIcon = {
                IconButton(enabled = typed.isNotBlank(), onClick = { add(no.mummi.samling.data.SetPart(null, typed.trim(), typedKind)); typed = "" }) {
                    Icon(Icons.Rounded.Add, stringResource(R.string.set_add_by_name))
                }
            },
        )
    }
    if (picking) CatalogPickerSheet(vm.catalog, onPick = { add(no.mummi.samling.data.SetPart(it.id, it.name, it.category)); picking = false }, onDismiss = { picking = false })
}

/** Full-height search list of the catalog; [onPick] gets the chosen mug. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogPickerSheet(catalog: no.mummi.samling.data.Catalog, onPick: (no.mummi.samling.data.CatalogEntry) -> Unit, onDismiss: () -> Unit) {
    // Full height from the start and padded for the keyboard, so the results stay visible while typing.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.imePadding()) {
            var q by remember { mutableStateOf("") }
            SearchField(q, { q = it }, stringResource(R.string.catalog_search), Modifier.padding(bottom = 8.dp))
            val list = remember(q) {
                catalog.entries.filter { e -> catalog.matches(e, q) }
            }
            LazyColumn(contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
                items(list, key = { it.id }) { e ->
                    ListItem(
                        modifier = Modifier.clickable { onPick(e) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = { CatalogThumb(catalog, e.id, null) },
                        headlineContent = { Text(e.name) },
                        supportingContent = e.yearsText()?.let { { Text(it) } },
                    )
                }
            }
        }
    }
}
