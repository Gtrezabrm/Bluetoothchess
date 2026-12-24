package app.btchess.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val DESIGN_WIDTH_DP = 360f // the narrowest width the screens are drawn for
private const val MAX_FONT_SCALE = 1.15f

/**
 * Keeps the layout usable whatever the phone's settings are: a very large system font is capped,
 * and on a screen narrower than the design (small phone, or a large "display size") all sizes
 * shrink together.
 */
@Composable
internal fun AdaptiveDensity(content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val narrow = (LocalConfiguration.current.screenWidthDp / DESIGN_WIDTH_DP).coerceIn(0.8f, 1f)
    val density = Density(base.density * narrow, base.fontScale.coerceAtMost(MAX_FONT_SCALE))
    CompositionLocalProvider(LocalDensity provides density, content = content)
}

/**
 * Shrinks [content] evenly, keeping the full width, when it is taller than [available]. Below
 * [minScale] it stops shrinking, and the surrounding scroll takes over. [content] must be a single
 * child that supports intrinsic measurement (no lazy lists).
 */
@Composable
internal fun FitHeight(
    available: Dp,
    modifier: Modifier = Modifier,
    minScale: Float = 0.72f,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val child = measurables.single()
        val width = constraints.maxWidth
        val natural = child.minIntrinsicHeight(width)
        val scale = if (natural <= 0) 1f else (available.toPx() / natural).coerceIn(minScale, 1f)
        val inner = (width / scale).roundToInt()
        val placeable = child.measure(Constraints(minWidth = inner, maxWidth = inner))
        layout(width, ceil(placeable.height * scale).toInt()) {
            placeable.placeWithLayer((width - inner) / 2, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
        }
    }
}
