package app.jobersi10.cameracompanion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Places that are visited one after the other, as numbers on a line with the time between them. [chosen] is the one that is set up below,
 * and [here] where it is right now. The same for places of the gimbal and for the focus, so that it has to be learned only once.
 */
@Composable
internal fun Stations(
    count: Int, chosen: Int?, here: Int?, modifier: Modifier = Modifier, size: Dp = 40.dp, way: (Int) -> Float?, nameOf: @Composable (Int) -> String,
    onChoose: (Int) -> Unit, addName: String, isAddable: Boolean = true, onAdd: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    // What was just added is at the end.
    LaunchedEffect(count) { scroll.animateScrollTo(scroll.maxValue) }
    Row(modifier.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
        for (index in 0 until count) {
            if (index > 0) Leg(way(index), index == chosen)
            val name = nameOf(index)
            val isChosen = index == chosen
            Box(
                Modifier.size(size).clip(CircleShape).background(if (isChosen) colors.primary else colors.surfaceContainerHighest)
                    .border(2.5.dp, if (index == here) TrackingOrange else Color.Transparent, CircleShape)
                    .clickable(role = Role.Button) { onChoose(index) }.semantics { contentDescription = name; selected = isChosen },
                Alignment.Center,
            ) { Text("${index + 1}", color = if (isChosen) colors.onPrimary else colors.onSurface, style = MaterialTheme.typography.titleSmall) }
        }
        if (count > 0) Leg(null, false)
        Box(
            Modifier.size(size).clip(CircleShape).border(1.5.dp, colors.primary.copy(alpha = if (isAddable) 1f else 0.4f), CircleShape)
                .clickable(isAddable, role = Role.Button, onClick = onAdd).semantics { contentDescription = addName },
            Alignment.Center,
        ) { Text("+", color = colors.primary.copy(alpha = if (isAddable) 1f else 0.4f), style = MaterialTheme.typography.titleMedium) }
    }
}

/** The way to the next place, and how long it takes. */
@Composable
private fun Leg(seconds: Float?, isChosen: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.width(if (seconds == null) 16.dp else 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (seconds != null) Text(shortSeconds(seconds), color = if (isChosen) colors.primary else colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Box(Modifier.fillMaxWidth().height(2.dp).background(if (isChosen) colors.primary else colors.outlineVariant))
        // The line belongs to the middle of the numbers.
        if (seconds != null) Text("", style = MaterialTheme.typography.labelSmall)
    }
}

/** "2 s" or "2.5 s". */
internal fun shortSeconds(seconds: Float): String =
    (if (seconds == seconds.roundToInt().toFloat()) seconds.roundToInt().toString() else String.format(Locale.getDefault(), "%.1f", seconds)) + " s"

/** A time that is changed by two buttons. They take larger steps the longer it gets, so that nobody has to hit a tiny place on a slider. */
@Composable
internal fun TimeStepper(title: String, seconds: Float, range: ClosedFloatingPointRange<Float>, smallest: Float, modifier: Modifier = Modifier, onChange: (Float) -> Unit) {
    fun change(wanted: Float) = onChange(wanted.coerceIn(range))
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.semantics {
            contentDescription = title
            progressBarRangeInfo = ProgressBarRangeInfo(seconds, range)
            setProgress { change(it); true }
        },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        @Composable
        fun Button(sign: String, wanted: Float) = IconButton({ change(wanted) }, Modifier.size(40.dp).background(colors.surfaceContainerHighest, CircleShape), enabled = wanted.coerceIn(range) != seconds) {
            Text(sign, Modifier.semantics { contentDescription = "$title $sign" }, style = MaterialTheme.typography.titleMedium)
        }
        Button("−", stepped(seconds, smallest, isUp = false))
        Text(shortSeconds(seconds), Modifier.width(60.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        Button("+", stepped(seconds, smallest, isUp = true))
    }
}

/** The next round value above or below. */
internal fun stepped(seconds: Float, smallest: Float, isUp: Boolean): Float {
    val from = if (isUp) seconds else seconds - 0.01f
    val step = if (from < 5f) smallest else if (from < 20f) 1f else 5f
    val count = seconds / step
    return if (isUp) (kotlin.math.floor(count + 0.001f) + 1) * step else (kotlin.math.ceil(count - 0.001f) - 1) * step
}
