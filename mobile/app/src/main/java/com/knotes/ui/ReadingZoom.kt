package com.knotes.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.knotes.R
import kotlin.math.roundToInt

/**
 * The reading panes' zoom: one factor shared by the note reader (notes, AI answers, homeworks,
 * opened files), the Resources full text and the highlights gallery, so zooming in one carries
 * over to the next thing read.
 *
 * It multiplies each pane's own default size (Settings → Reading text size, or the Resources
 * font size) and lasts until the app is closed: the default is the lasting choice, the slider is
 * for the moment — a long article, a far-off tablet.
 */
object ReadingZoom {
    const val MIN = 0.6f
    const val MAX = 2.5f
    private const val STEP = 0.05f

    var factor by mutableFloatStateOf(1f)

    /** A compact row: small A, slider, large A, and the percentage (tap it for 100 %). */
    @Composable
    fun Slider(modifier: Modifier = Modifier) {
        val zoomLabel = stringResource(R.string.reading_zoom)
        Row(
            modifier = modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("A", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = factor,
                onValueChange = { v -> factor = ((v / STEP).roundToInt() * STEP).coerceIn(MIN, MAX) },
                valueRange = MIN..MAX,
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp).semantics { contentDescription = zoomLabel },
            )
            Text("A", fontSize = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { factor = 1f }, modifier = Modifier.widthIn(min = 64.dp)) {
                Text("${(factor * 100).roundToInt()} %", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
