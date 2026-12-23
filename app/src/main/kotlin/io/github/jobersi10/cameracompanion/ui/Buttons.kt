package io.github.jobersi10.cameracompanion.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip as MaterialFilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/*
 * The app's own versions of Material's buttons. All of them are filled, so that nothing that can be
 * pressed looks like plain text, and all of them change their shape while a finger is on them.
 */

val roundShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(36.dp),
)

val boldType = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = titleSmall.copy(fontWeight = FontWeight.Bold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

fun <T> bouncy() = spring<T>(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)

/** Corners in percent of the height, from 0 for square to 50 for fully round. */
@Composable
fun rememberPressShape(interactions: InteractionSource, resting: Int = 50, pressed: Int = 22): Shape {
    val isPressed by interactions.collectIsPressedAsState()
    val corner by animateFloatAsState((if (isPressed) pressed else resting).toFloat(), bouncy(), label = "corners")
    // The spring overshoots, but corners cannot be rounder than round.
    return RoundedCornerShape(corner.coerceIn(0f, 50f).toInt())
}

/** A circle with soft waves around it. */
fun wavyShape(waves: Int = 9, depth: Float = 0.07f): Shape = GenericShape { size, _ ->
    val radius = min(size.width, size.height) / 2
    for (step in 0..STEPS) {
        val angle = 2 * PI * step / STEPS
        val reach = radius * (1 - depth + depth * cos(angle * waves))
        val x = size.width / 2 + (reach * sin(angle)).toFloat()
        val y = size.height / 2 - (reach * cos(angle)).toFloat()
        if (step == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private const val STEPS = 180

/** A quiet, rounded surface for things that belong together. */
@Composable
fun SoftCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(
    modifier, MaterialTheme.shapes.large, CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer), content = content,
)

@Composable
private fun ShapedButton(
    onClick: () -> Unit, modifier: Modifier, enabled: Boolean, colors: ButtonColors, content: @Composable RowScope.() -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    MaterialButton(
        onClick, modifier, enabled, rememberPressShape(interactions), colors,
        elevation = null, interactionSource = interactions, content = content,
    )
}

/** The main thing to do. */
@Composable
fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    ShapedButton(onClick, modifier, enabled, ButtonDefaults.buttonColors(), content)

/** One of several things to do. */
@Composable
fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    ShapedButton(onClick, modifier, enabled, ButtonDefaults.filledTonalButtonColors(), content)

/** Something on the side, such as cancelling. */
@Composable
fun QuietButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    ShapedButton(
        onClick, modifier, enabled,
        ButtonDefaults.buttonColors(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface), content,
    )

/** A choice. The chosen one becomes round, so it does not depend on colour alone. */
@Composable
fun FilterChip(
    selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, leadingIcon: @Composable (() -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    MaterialFilterChip(
        selected, onClick, label, modifier, enabled, leadingIcon,
        shape = rememberPressShape(interactions, resting = if (selected) 50 else 28, pressed = 15),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surfaceContainerHighest, labelColor = colors.onSurface,
            selectedContainerColor = colors.primary, selectedLabelColor = colors.onPrimary, selectedLeadingIconColor = colors.onPrimary,
        ),
        border = null, interactionSource = interactions,
    )
}
