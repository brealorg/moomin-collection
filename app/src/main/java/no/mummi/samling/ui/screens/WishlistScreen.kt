package no.mummi.samling.ui.screens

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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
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

@Composable
fun WishlistScreen(onOpenCatalog: (String) -> Unit) {
    val vm: WishlistViewModel = viewModel(factory = MummiViewModelFactory)
    val items by vm.items.collectAsState()
    val context = LocalContext.current
    val list = items ?: return

    fun yearsOf(item: CollectionItem): String? = vm.catalog.find(item.catalogId)?.yearsText() ?: item.year?.toString()

    var draft by rememberSaveable { mutableStateOf("") }
    fun submit() { if (draft.isNotBlank()) { vm.addWish(draft); draft = "" } }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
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
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.wish_empty), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.wish_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }
        FilledTonalButton(
            onClick = {
                val title = context.getString(R.string.wish_share_title)
                val body = list.joinToString("\n") { item ->
                    "• " + listOfNotNull(item.name, yearsOf(item)?.let { "($it)" }).joinToString(" ")
                }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    putExtra(Intent.EXTRA_TEXT, "$title\n\n$body")
                }
                context.startActivity(Intent.createChooser(send, title))
            },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            Icon(Icons.Rounded.Share, contentDescription = null)
            Text(stringResource(R.string.wish_share), modifier = Modifier.padding(start = 8.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.id }) { item ->
                ListItem(
                    modifier = Modifier.clickable(enabled = item.catalogId != null) { item.catalogId?.let(onOpenCatalog) },
                    leadingContent = { CatalogThumb(vm.catalog, item.catalogId, item.motifPhotoPath) },
                    headlineContent = { Text(item.name) },
                    supportingContent = yearsOf(item)?.let { { Text(it) } },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { vm.markOwned(item.id) }) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = stringResource(R.string.wish_have_it))
                            }
                            IconButton(onClick = { vm.remove(item.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.action_delete))
                            }
                        }
                    },
                )
            }
        }
    }
}
