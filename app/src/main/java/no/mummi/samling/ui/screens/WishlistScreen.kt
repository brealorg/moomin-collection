package no.mummi.samling.ui.screens

import no.mummi.samling.ui.LocalUndoDelete
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import java.text.NumberFormat
import no.mummi.samling.ui.share.printPdf
import no.mummi.samling.ui.share.sharePdf
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import no.mummi.samling.R
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.yearsText
import no.mummi.samling.ui.MummiViewModelFactory
import no.mummi.samling.ui.WishlistViewModel

/** How to share the wishlist: a PDF with pictures (to send or print) or plain text, with or without what is owned. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WishShareSheet(vm: WishlistViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    val includeOwned by vm.includeOwned.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    fun withPdf(action: (java.io.File) -> Unit) {
        if (busy) return
        busy = true; failed = false
        scope.launch {
            runCatching { vm.writeSheet(resources, context.assets, context.cacheDir) }
                .onSuccess { action(it); onDismiss() }
                .onFailure { android.util.Log.w("WishShare", "PDF failed", it); failed = true }
            busy = false
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                stringResource(R.string.wish_share),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            ListItem(
                modifier = Modifier.clickable { vm.includeOwned.value = !includeOwned },
                headlineContent = { Text(stringResource(R.string.wish_share_include_owned)) },
                supportingContent = { Text(stringResource(R.string.wish_share_include_owned_hint)) },
                trailingContent = { Switch(checked = includeOwned, onCheckedChange = { vm.includeOwned.value = it }) },
            )
            HorizontalDivider()
            ListItem(
                modifier = Modifier.clickable(enabled = !busy) {
                    withPdf { sharePdf(context, it, resources.getString(R.string.wish_share_title)) }
                },
                leadingContent = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.wish_share_pdf)) },
                supportingContent = { Text(stringResource(R.string.wish_share_pdf_hint)) },
            )
            ListItem(
                modifier = Modifier.clickable(enabled = !busy) {
                    withPdf { printPdf(context, it, resources.getString(R.string.wish_share_title)) }
                },
                leadingContent = { Icon(Icons.Rounded.Print, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.wish_share_print)) },
            )
            ListItem(
                modifier = Modifier.clickable(enabled = !busy) {
                    scope.launch {
                        val text = vm.text(resources)
                        val title = resources.getString(R.string.wish_share_title)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, title)
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(send, title))
                        onDismiss()
                    }
                },
                leadingContent = { Icon(Icons.AutoMirrored.Rounded.Notes, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.wish_share_text)) },
            )
            if (busy) {
                Text(
                    stringResource(R.string.wish_share_making),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp))
            }
            if (failed) Text(
                stringResource(R.string.wish_share_failed),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
fun WishlistScreen(onOpenCatalog: (String) -> Unit) {
    val vm: WishlistViewModel = viewModel(factory = MummiViewModelFactory)
    val items by vm.items.collectAsState()
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val undo = LocalUndoDelete.current
    val list = items ?: return

    fun yearsOf(item: CollectionItem): String? = vm.catalog.find(item.catalogId)?.yearsText() ?: item.year?.toString()

    val prices by vm.prices.collectAsState()
    val nf = remember(resources) { NumberFormat.getIntegerInstance(resources.configuration.locales[0]) }
    /** The shared catalog price as a rough used price: what a gift giver can expect to pay. */
    fun priceOf(item: CollectionItem): String? {
        val p = prices[item.catalogId + "|" + item.category.name] ?: return null
        return when {
            p.lowNok != null && p.highNok != null && p.lowNok != p.highNok -> resources.getString(R.string.wish_sheet_price, nf.format(p.lowNok), nf.format(p.highNok))
            (p.lowNok ?: p.highNok) != null -> resources.getString(R.string.wish_sheet_price_single, nf.format(p.lowNok ?: p.highNok))
            else -> null
        }
    }
    var sharing by rememberSaveable { mutableStateOf(false) }
    if (sharing) WishShareSheet(vm, onDismiss = { sharing = false })

    var draft by rememberSaveable { mutableStateOf("") }
    fun submit() { if (draft.isNotBlank()) { vm.addWish(draft); draft = "" } }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
            label = { Text(stringResource(R.string.wish_add_label)) },
            supportingText = { Text(stringResource(R.string.wish_add_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                IconButton(onClick = { submit() }, enabled = draft.isNotBlank()) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.wish_add_button))
                }
            },
        )
        if (list.isEmpty()) {
            EmptyState(Icons.Rounded.Favorite, stringResource(R.string.wish_empty), stringResource(R.string.wish_empty_hint))
            return@Column
        }
        FilledTonalButton(onClick = { sharing = true }, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Icon(Icons.Rounded.Share, contentDescription = null)
            Text(stringResource(R.string.wish_share), modifier = Modifier.padding(start = 8.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.id }) { item ->
                ListItem(
                    modifier = Modifier.clickable(enabled = item.catalogId != null) { item.catalogId?.let(onOpenCatalog) },
                    leadingContent = { CatalogThumb(vm.catalog, item.catalogId, item.motifPhotoPath) },
                    headlineContent = { Text(item.name) },
                    supportingContent = listOfNotNull(yearsOf(item), priceOf(item)).takeIf { it.isNotEmpty() }?.let { lines ->
                        { Column { lines.forEach { Text(it) } } }
                    },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { vm.markOwned(item.id) }) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = stringResource(R.string.wish_have_it))
                            }
                            IconButton(onClick = { undo(item.id, item.name); vm.remove(item.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.action_delete))
                            }
                        }
                    },
                )
            }
        }
    }
}
