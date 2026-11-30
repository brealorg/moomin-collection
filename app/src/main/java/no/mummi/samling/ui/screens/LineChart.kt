package no.mummi.samling.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

/**
 * Small line chart of (time, value) points, oldest first. Material 3 has no chart component, so
 * this is a minimal Canvas drawing: a line with dots, the highest and lowest value, and the first
 * and last date. Needs at least two points.
 */
@Composable
fun LineChart(points: List<Pair<Long, Long>>, description: String, modifier: Modifier = Modifier, height: Dp = 120.dp) {
    if (points.size < 2) return
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val nf = NumberFormat.getIntegerInstance()
    val df = DateFormat.getDateInstance(DateFormat.SHORT, androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
    val minV = points.minOf { it.second }; val maxV = points.maxOf { it.second }
    val minT = points.first().first; val maxT = points.last().first

    Column(modifier.fillMaxWidth().semantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(androidx.compose.ui.res.stringResource(no.mummi.samling.R.string.nok_amount, nf.format(maxV)), style = MaterialTheme.typography.labelSmall)
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val pad = 8.dp.toPx()
            val w = size.width - 2 * pad; val h = size.height - 2 * pad
            fun x(t: Long) = pad + if (maxT == minT) w / 2 else w * (t - minT) / (maxT - minT).toFloat()
            fun y(v: Long) = pad + if (maxV == minV) h / 2 else h * (1f - (v - minV) / (maxV - minV).toFloat())
            // light baseline and top guide
            drawLine(grid, Offset(pad, pad), Offset(size.width - pad, pad), 1.dp.toPx())
            drawLine(grid, Offset(pad, size.height - pad), Offset(size.width - pad, size.height - pad), 1.dp.toPx())
            val path = Path()
            points.forEachIndexed { i, (t, v) -> if (i == 0) path.moveTo(x(t), y(v)) else path.lineTo(x(t), y(v)) }
            drawPath(path, line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            points.forEach { (t, v) -> drawCircle(line, radius = 4.dp.toPx(), center = Offset(x(t), y(v))) }
        }
        Text(androidx.compose.ui.res.stringResource(no.mummi.samling.R.string.nok_amount, nf.format(minV)), style = MaterialTheme.typography.labelSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(df.format(Date(minT)), style = MaterialTheme.typography.labelSmall)
            Text(df.format(Date(maxT)), style = MaterialTheme.typography.labelSmall)
        }
    }
}
