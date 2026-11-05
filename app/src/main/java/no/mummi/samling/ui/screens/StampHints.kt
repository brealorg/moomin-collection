package no.mummi.samling.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import no.mummi.samling.R
import no.mummi.samling.ai.StampHint
import no.mummi.samling.ai.StampLabel
import no.mummi.samling.ai.StampReading
import no.mummi.samling.ai.hints

/** What was read from the bottom, plus collector tips. Shared by the form and the detail page. */
@Composable
fun StampReadingView(reading: StampReading, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(0.dp)) {
        if (!reading.legible) {
            ListItem(headlineContent = { Text(stringResource(R.string.stamp_unreadable)) })
        }
        // Always list every field so "nothing found" is visible rather than an empty box.
        val notFound = stringResource(R.string.stamp_not_found)
        row(R.string.stamp_crown, stringResource(if (reading.crownStamp) R.string.stamp_yes else R.string.stamp_no))
        row(R.string.stamp_year, reading.yearStamp?.toString() ?: notFound)
        row(R.string.stamp_ghost, reading.ghostStamp ?: notFound)
        row(R.string.stamp_label, if (reading.label == StampLabel.None) notFound else stringResource(reading.label.text()))
        reading.notes?.let { row(R.string.stamp_notes, it) }
        reading.hints().forEach { hint ->
            ListItem(
                overlineContent = { Text(stringResource(R.string.stamp_tip)) },
                headlineContent = { Text(hint.text()) },
            )
        }
    }
}

@Composable
private fun row(label: Int, value: String) {
    ListItem(overlineContent = { Text(stringResource(label)) }, headlineContent = { Text(value) })
}

private fun StampLabel.text(): Int = when (this) {
    StampLabel.MadeInFinland -> R.string.label_made_in_finland
    StampLabel.MadeInThailand -> R.string.label_made_in_thailand
    StampLabel.DesignedInFinland -> R.string.label_designed_in_finland
    StampLabel.Other -> R.string.label_other
    StampLabel.None -> R.string.label_other
}

@Composable
private fun StampHint.text(): String = when (this) {
    StampHint.CrownStamp -> stringResource(R.string.hint_crown)
    is StampHint.YearStamp -> stringResource(R.string.hint_year_stamp, year)
    is StampHint.YearStampOutOfRange -> stringResource(R.string.hint_year_stamp_other, year)
    is StampHint.GhostStamp -> stringResource(R.string.hint_ghost, code, month, year)
    StampHint.MadeInFinland -> stringResource(R.string.hint_made_in_finland)
    StampHint.MadeInThailand -> stringResource(R.string.hint_made_in_thailand)
    StampHint.DesignedInFinland -> stringResource(R.string.hint_designed_in_finland)
}
