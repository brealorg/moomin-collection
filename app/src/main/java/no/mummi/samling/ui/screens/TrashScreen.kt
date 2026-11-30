package no.mummi.samling.ui.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import no.mummi.samling.R
import no.mummi.samling.ui.MummiViewModelFactory
import no.mummi.samling.ui.TrashViewModel
import java.text.DateFormat
import java.util.Date

/** Deleted items, newest first, each with "Restore". Deleted things stay here until restored. */
@Composable
fun TrashScreen() {
    val vm: TrashViewModel = viewModel(factory = MummiViewModelFactory)
    val items by vm.items.collectAsState()
    val list = items ?: return
    if (list.isEmpty()) {
        EmptyState(Icons.Rounded.DeleteOutline, stringResource(R.string.trash_empty), stringResource(R.string.trash_empty_hint))
        return
    }
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM, androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
    LazyColumn(Modifier.fillMaxSize()) {
        items(list, key = { it.id }) { item ->
            ListItem(
                leadingContent = { CatalogThumb(vm.catalog, item.catalogId, item.motifPhotoPath) },
                headlineContent = { Text(item.name) },
                supportingContent = item.deletedAt?.let { { Text(stringResource(R.string.trash_deleted_on, date.format(Date(it)))) } },
                trailingContent = { TextButton(onClick = { vm.restore(item.id) }) { Text(stringResource(R.string.trash_restore)) } },
            )
        }
    }
}
