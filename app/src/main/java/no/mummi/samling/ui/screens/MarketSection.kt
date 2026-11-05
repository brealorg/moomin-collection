package no.mummi.samling.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import no.mummi.samling.R
import no.mummi.samling.ai.PriceBasis
import no.mummi.samling.ai.PriceConfidence
import no.mummi.samling.ai.PriceEstimate
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.PriceLinks
import no.mummi.samling.data.PricePoint
import no.mummi.samling.ui.DetailViewModel
import no.mummi.samling.ui.message
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

/** Ready-made searches on the marketplaces; the user looks at the real listings and sold prices. */
@Composable
fun PriceLinksSection(name: String, year: Int?) {
    val context = LocalContext.current
    fun open(url: String) = context.openUrl(url)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.price_links_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { open(PriceLinks.finn(name, year)) }) { Text(stringResource(R.string.price_link_finn)) }
            OutlinedButton(onClick = { open(PriceLinks.tori(name, year)) }) { Text(stringResource(R.string.price_link_tori)) }
            OutlinedButton(onClick = { open(PriceLinks.ebaySold(name, year)) }) { Text(stringResource(R.string.price_link_ebay)) }
        }
    }
}

/** The stored web-search estimate (if any) and the button that fetches or refreshes it. */
@Composable
fun MarketEstimateSection(item: CollectionItem, vm: DetailViewModel) {
    val busy by vm.estimating.collectAsState()
    val error by vm.estimateError.collectAsState()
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
                            stringResource(R.string.market_checked, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e.checkedAt))),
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
            busy -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.market_working))
            }
            !hasKey -> Text(stringResource(R.string.error_no_key), style = MaterialTheme.typography.bodyMedium)
            else -> {
                Button(onClick = { vm.estimate() }) {
                    Text(stringResource(if (estimate == null) R.string.market_estimate else R.string.market_update))
                }
            }
        }
        error?.let { Text(stringResource(it.message), color = MaterialTheme.colorScheme.error) }
        val noData by vm.estimateNoData.collectAsState()
        noData?.let {
            Text(stringResource(R.string.market_no_data), style = MaterialTheme.typography.bodyMedium)
            if (it.isNotBlank()) Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val detail by vm.estimateErrorDetail.collectAsState()
        detail?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

private fun PriceBasis.label(): Int = when (this) {
    PriceBasis.Sold -> R.string.market_basis_sold
    PriceBasis.Asking -> R.string.market_basis_asking
    PriceBasis.Mixed -> R.string.market_basis_mixed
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
    val df = DateFormat.getDateInstance(DateFormat.MEDIUM)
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
                        e.lowNok != null && e.highNok != null && e.lowNok != e.highNok -> "NOK ${nf.format(e.lowNok)} – ${nf.format(e.highNok)}"
                        e.midNok != null -> "NOK ${nf.format(e.midNok)}"
                        else -> "–"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
