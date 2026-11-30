package no.mummi.samling.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import no.mummi.samling.R
import no.mummi.samling.ui.OverviewState
import no.mummi.samling.ui.message
import java.text.NumberFormat
import no.mummi.samling.data.ProgressGroup
import no.mummi.samling.data.yearsText
import no.mummi.samling.ui.MummiViewModelFactory
import no.mummi.samling.ui.OverviewViewModel

@Composable
fun OverviewScreen(onOpenCatalog: (String) -> Unit) {
    val vm: OverviewViewModel = viewModel(factory = MummiViewModelFactory)
    val state by vm.state.collectAsState()
    val s = state ?: return
    // Which groups have their "missing" list open. Kept across rotation.
    var open by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard(
                    title = stringResource(R.string.overview_in_collection),
                    value = s.itemCount.toString(),
                    caption = stringResource(R.string.overview_cups_other, s.cupCount, s.itemCount - s.cupCount),
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    title = stringResource(R.string.overview_value),
                    value = if (s.totalValueNok > 0) stringResource(R.string.price_nok_long, s.totalValueNok) else "–",
                    caption = stringResource(R.string.overview_value_hint),
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item { MarketValueCard(vm, s) }
        if (s.groups.isNotEmpty()) {
            item { Text(stringResource(R.string.overview_series), style = MaterialTheme.typography.titleMedium) }
        }
        for (group in s.groups) {
            val key = "${group.kind}:${group.label}"
            val expanded = open == key
            item(key = key) {
                GroupCard(group, expanded) { open = if (expanded) "" else key }
            }
            if (expanded) {
                items(group.missing, key = { "$key/${it.id}" }) { entry ->
                    ListItem(
                        modifier = Modifier.clickable { onOpenCatalog(entry.id) },
                        leadingContent = { CatalogThumb(vm.catalog, entry.id, s.ownPhotos[entry.id]) },
                        headlineContent = { Text(entry.name) },
                        supportingContent = entry.yearsText()?.let { { Text(it) } },
                        trailingContent = {
                            WishHeart(entry.id in s.wishIds) { vm.toggleWish(entry) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCard(title: String, value: String, caption: String, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GroupCard(group: ProgressGroup, expanded: Boolean, onToggle: () -> Unit) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    val content: @Composable () -> Unit = {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val title = when (group.kind) {
                ProgressGroup.Kind.Series -> group.label
                ProgressGroup.Kind.Decade -> stringResource(R.string.group_decade, group.label.toInt())
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.overview_progress, group.ownedCount, group.total),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(progress = { group.progress }, modifier = Modifier.fillMaxWidth())
            if (group.missing.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (expanded) stringResource(R.string.overview_hide_missing)
                        else stringResource(R.string.overview_show_missing, group.missing.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
    if (group.missing.isNotEmpty()) Card(onClick = onToggle, modifier = Modifier.fillMaxWidth(), colors = colors) { content() }
    else Card(Modifier.fillMaxWidth(), colors = colors) { content() }
}

@Composable
private fun MarketValueCard(vm: OverviewViewModel, s: OverviewState) {
    val pending by vm.pending.collectAsState()
    val outcomes by vm.outcomes.collectAsState()
    val askForNotifications = rememberAskForNotifications()
    val hasKey by vm.settings.hasKey.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    val nf = NumberFormat.getIntegerInstance()
    // Items whose search found nothing less than a day ago are left off the button: asking again now gives the same answer.
    val notFound = remember(s.missingEstimateIds, outcomes) {
        val now = System.currentTimeMillis()
        s.missingEstimateIds.filter { outcomes[it]?.recentNoData(now) == true }
    }
    val toTry = remember(s.missingEstimateIds, notFound) { s.missingEstimateIds - notFound.toSet() }

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.overview_market_value), style = MaterialTheme.typography.labelLarge)
            Text(
                if (s.estimatedCount > 0) stringResource(R.string.price_nok_long, s.marketValueNok) else "–",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(R.string.overview_market_basis, s.estimatedCount, s.ownedCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.market_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            s.marketChange?.let { c ->
                val sign = if (c.deltaNok >= 0) "+" else "–"
                Text(
                    pluralStringResource(
                        R.plurals.overview_market_change, c.items, c.items,
                        "$sign${nf.format(kotlin.math.abs(c.deltaNok))}", "%.1f".format(kotlin.math.abs(c.percent)),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            when {
                pending > 0 -> {
                    Text(pluralStringResource(R.plurals.bulk_pending, pending, pending))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        stringResource(R.string.market_background_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { vm.cancelBulk() }) { Text(stringResource(R.string.bulk_stop)) }
                }
                !hasKey -> Text(
                    stringResource(R.string.error_no_key),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                toTry.isNotEmpty() ->
                    Button(onClick = { confirm = true }) {
                        Text(stringResource(R.string.bulk_estimate_all, toTry.size))
                    }
            }
            // Items still without a price because their last check failed: say why (the button above tries them again).
            if (pending == 0) {
                val failed = s.missingEstimateIds.mapNotNull { outcomes[it]?.error }
                failed.firstOrNull()?.let { kind ->
                    Text(pluralStringResource(R.plurals.bulk_failed, failed.size, failed.size, stringResource(kind.message)), color = MaterialTheme.colorScheme.error)
                }
                if (notFound.isNotEmpty()) {
                    Text(
                        pluralStringResource(R.plurals.bulk_not_found, notFound.size, notFound.size, notFound.mapNotNull { s.missingNames[it] }.joinToString(", ")),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(pluralStringResource(R.plurals.bulk_confirm_title, toTry.size, toTry.size)) },
            text = { Text(stringResource(R.string.bulk_confirm_text)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; askForNotifications { vm.estimateAll(toTry) } }) {
                    Text(stringResource(R.string.bulk_start))
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
