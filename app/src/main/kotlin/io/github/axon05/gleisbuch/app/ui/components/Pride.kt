package io.github.axon05.gleisbuch.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R
import io.github.axon05.gleisbuch.app.ui.theme.PrideColors

/** Abschluss der Einstellungen: sechs Linien nebeneinander wie auf dem Netzplan, dazu der Dank. */
@Composable
fun MadeWithPride(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(132.dp, 34.dp)) {
            val gap = size.height / PrideColors.size
            PrideColors.forEachIndexed { i, color ->
                val y = gap * (i + 0.5f)
                drawLine(color, Offset(gap, y), Offset(size.width - gap, y), strokeWidth = gap * 0.72f, cap = StrokeCap.Round)
            }
        }
        Text(stringResource(R.string.made_with_pride), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text("${stringResource(R.string.thanks_title)}: ${stringResource(R.string.thanks_testing)}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
