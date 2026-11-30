package no.mummi.samling.ui.screens

import no.mummi.samling.data.Category
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import no.mummi.samling.MummiApplication
import no.mummi.samling.R
import no.mummi.samling.ai.PriceBasis
import no.mummi.samling.ai.PriceConfidence
import no.mummi.samling.ai.PriceEstimate
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.Marketplace
import no.mummi.samling.data.PriceLinks
import no.mummi.samling.data.PricePoint
import no.mummi.samling.ui.DetailViewModel
import no.mummi.samling.ui.message
import no.mummi.samling.work.PriceJob
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

/**
 * Ready-made searches on the marketplaces; the user looks at the real listings and sold prices.
 * The search words can be corrected per mug ([key] = catalog id, or the item id for a mug without one).
 */
@Composable
fun PriceLinksSection(name: String, nameFi: String? = null, key: String, kind: Category = Category.Kopp, finnWords: String? = null) {
    val context = LocalContext.current
    val store = (context.applicationContext as MummiApplication).searchWords
    var version by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    val defaults = mapOf(
        Marketplace.Finn to PriceLinks.finnQuery(name, kind, finnWords),
        Marketplace.Tori to PriceLinks.toriQuery(name, nameFi, kind),
        Marketplace.Ebay to PriceLinks.ebayQuery(name, kind),
    )
    val words = remember(version, key, name, kind) { Marketplace.entries.associateWith { store.get(it, key) ?: defaults.getValue(it) } }

    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.price_links_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { context.openUrl(PriceLinks.finnUrl(words.getValue(Marketplace.Finn))) }) { Text(stringResource(R.string.price_link_finn)) }
            OutlinedButton(onClick = { context.openUrl(PriceLinks.toriUrl(words.getValue(Marketplace.Tori))) }) { Text(stringResource(R.string.price_link_tori)) }
            OutlinedButton(onClick = { context.openUrl(PriceLinks.ebaySoldUrl(words.getValue(Marketplace.Ebay))) }) { Text(stringResource(R.string.price_link_ebay)) }
        }
        TextButton(onClick = { editing = true }) { Text(stringResource(R.string.search_words_edit)) }
    }

    if (editing) {
        var finn by remember { mutableStateOf(words.getValue(Marketplace.Finn)) }
        var tori by remember { mutableStateOf(words.getValue(Marketplace.Tori)) }
        var ebay by remember { mutableStateOf(words.getValue(Marketplace.Ebay)) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.search_words_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.search_words_hint), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(finn, { finn = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.price_link_finn)) })
                    OutlinedTextField(tori, { tori = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.price_link_tori)) })
                    OutlinedTextField(ebay, { ebay = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.price_link_ebay)) })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    store.set(Marketplace.Finn, key, finn, defaults.getValue(Marketplace.Finn))
                    store.set(Marketplace.Tori, key, tori, defaults.getValue(Marketplace.Tori))
                    store.set(Marketplace.Ebay, key, ebay, defaults.getValue(Marketplace.Ebay))
                    version++; editing = false
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        finn = defaults.getValue(Marketplace.Finn); tori = defaults.getValue(Marketplace.Tori); ebay = defaults.getValue(Marketplace.Ebay)
                    }) { Text(stringResource(R.string.search_words_reset)) }
                    TextButton(onClick = { editing = false }) { Text(stringResource(R.string.action_cancel)) }
                }
            },
        )
    }
}

/** The stored web-search estimate (if any) and the button that fetches or refreshes it. */
@Composable
fun MarketEstimateSection(item: CollectionItem, vm: DetailViewModel) {
    val job by vm.priceJob.collectAsState()
    val outcome by vm.priceOutcome.collectAsState()
    val askForNotifications = rememberAskForNotifications()
    val hasKey by vm.settings.hasKey.collectAsState()
    val points by vm.points.collectAsState()
    val estimate = remember(points) { points.lastOrNull()?.let(PriceEstimate::fromPoint) }
    val context = LocalContext.current

    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        estimate?.let { e ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val nf = NumberFormat.getIntegerInstance()
                    Text(
                        when {
                            e.lowNok != null && e.highNok != null && e.lowNok != e.highNok ->
                                stringResource(R.string.market_range, nf.format(e.lowNok), nf.format(e.highNok))
                            e.midNok != null -> stringResource(R.string.market_single, nf.format(e.midNok))
                            else -> stringResource(R.string.market_none)
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        listOf(
                            stringResource(e.basis.label()),
                            stringResource(e.confidence.label()),
                            stringResource(R.string.market_checked, DateFormat.getDateInstance(DateFormat.MEDIUM, androidx.compose.ui.platform.LocalConfiguration.current.locales[0]).format(Date(e.checkedAt))),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    e.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Text(stringResource(R.string.market_disclaimer), style = MaterialTheme.typography.labelSmall)
                    if (e.sources.isNotEmpty()) {
                        Text(stringResource(R.string.market_sources), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                        e.sources.take(4).forEach { src ->
                            TextButton(onClick = { context.openUrl(src.url) }) {
                                Text(src.title.ifBlank { Uri.parse(src.url).host.orEmpty() }, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        if (points.size >= 2) PriceHistory(points)

        when {
            job != PriceJob.None -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Column {
                    Text(stringResource(if (job == PriceJob.Running) R.string.market_working else R.string.market_queued))
                    Text(
                        stringResource(R.string.market_background_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            !hasKey -> Text(stringResource(R.string.error_no_key), style = MaterialTheme.typography.bodyMedium)
            else -> {
                Button(onClick = { askForNotifications { vm.estimate() } }) {
                    Text(stringResource(if (estimate == null) R.string.market_estimate else R.string.market_update))
                }
            }
        }
        // The last check that gave no price, until the next one is queued.
        outcome?.takeIf { job == PriceJob.None }?.let { o ->
            if (o.error != null) Text(stringResource(o.error.message), color = MaterialTheme.colorScheme.error)
            else Text(stringResource(R.string.market_no_data), style = MaterialTheme.typography.bodyMedium)
            o.detail?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun PriceBasis.label(): Int = when (this) {
    PriceBasis.Sold -> R.string.market_basis_sold
    PriceBasis.Asking -> R.string.market_basis_asking
    PriceBasis.Mixed -> R.string.market_basis_mixed
    PriceBasis.Retail -> R.string.market_basis_retail
    PriceBasis.Unknown -> R.string.market_basis_unknown
}

private fun PriceConfidence.label(): Int = when (this) {
    PriceConfidence.Low -> R.string.market_conf_low
    PriceConfidence.Medium -> R.string.market_conf_medium
    PriceConfidence.High -> R.string.market_conf_high
}

/** Dated estimates, newest first: the price development, one line per lookup. */
@Composable
private fun PriceHistory(points: List<PricePoint>) {
    val nf = NumberFormat.getIntegerInstance()
    val df = DateFormat.getDateInstance(DateFormat.MEDIUM, androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.market_history), style = MaterialTheme.typography.titleSmall)
        val series = points.mapNotNull { p -> PriceEstimate.fromPoint(p).midNok?.let { p.checkedAt to it.toLong() } }
        LineChart(series, stringResource(R.string.market_chart_description, series.size))
        points.asReversed().forEach { p ->
            val e = PriceEstimate.fromPoint(p)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(df.format(Date(p.checkedAt)), style = MaterialTheme.typography.bodyMedium)
                Text(
                    when {
                        e.lowNok != null && e.highNok != null && e.lowNok != e.highNok ->
                            stringResource(R.string.nok_range, nf.format(e.lowNok), nf.format(e.highNok))
                        e.midNok != null -> stringResource(R.string.nok_amount, nf.format(e.midNok))
                        else -> "–"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
