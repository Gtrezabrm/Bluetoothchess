package app.btchess.ui

import androidx.compose.animation.core.LinearEasing
import kotlinx.coroutines.delay
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.btchess.R

@Composable
fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.96f else 1f,
        spring(stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Staggered entrance: fades in and rises a little, [index] x 70 ms after the screen appears. */
@Composable
fun Modifier.enter(index: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 70L)
        a.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
    }
    return this.graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * 36.dp.toPx()
    }
}

/** Very faint geometric (eight-point star) pattern, only in the top and bottom margins. */
@Composable
private fun Arabesque() {
    Canvas(Modifier.fillMaxSize()) {
        val tile = 72.dp.toPx()
        val h = tile * 0.30f
        val d = h * 1.4142f
        val col = Gold.copy(alpha = 0.06f)
        val st = Stroke(1.dp.toPx())
        val bands = listOf(0f to size.height * 0.15f, size.height * 0.85f to size.height)
        for ((y0, y1) in bands) {
            var y = y0
            while (y < y1) {
                var x = 0f
                while (x < size.width + tile) {
                    val cx = x + tile / 2
                    val cy = y + tile / 2
                    val sqr = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx - h, cy - h); lineTo(cx + h, cy - h); lineTo(cx + h, cy + h); lineTo(cx - h, cy + h); close()
                    }
                    val dia = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx, cy - d); lineTo(cx + d, cy); lineTo(cx, cy + d); lineTo(cx - d, cy); close()
                    }
                    drawPath(sqr, col, style = st)
                    drawPath(dia, col, style = st)
                    x += tile
                }
                y += tile
            }
        }
    }
}

@Composable
fun GoldDivider(modifier: Modifier = Modifier) {
    Canvas(modifier.width(150.dp).height(10.dp)) {
        val y = size.height / 2
        val c = size.width / 2
        val gap = 10.dp.toPx()
        drawLine(Gold.copy(alpha = 0.4f), Offset(0f, y), Offset(c - gap, y), 1.dp.toPx())
        drawLine(Gold.copy(alpha = 0.4f), Offset(c + gap, y), Offset(size.width, y), 1.dp.toPx())
        val d = 4.dp.toPx()
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(c, y - d); lineTo(c + d, y); lineTo(c, y + d); lineTo(c - d, y); close()
        }
        drawPath(p, Gold.copy(alpha = 0.9f))
    }
}

@Composable
fun AppBackdrop(animated: Boolean = false) {
    val drift = if (animated) {
        rememberInfiniteTransition(label = "aurora").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse),
            label = "drift",
        )
    } else {
        null
    }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Navy, NavyDeep)))
        val d = drift?.value ?: 0.5f // read while drawing: no recomposition per frame
        val w = size.width
        val h = size.height
        drawCircle(
            Brush.radialGradient(
                listOf(Gold.copy(alpha = 0.16f), Color.Transparent),
                center = Offset(w * (0.15f + 0.3f * d), h * (0.12f + 0.08f * d)), radius = w * 0.8f,
            ),
            radius = w * 0.8f, center = Offset(w * (0.15f + 0.3f * d), h * (0.12f + 0.08f * d)),
        )
        drawCircle(
            Brush.radialGradient(
                listOf(Teal.copy(alpha = 0.13f), Color.Transparent),
                center = Offset(w * (0.9f - 0.3f * d), h * (0.88f - 0.1f * d)), radius = w * 0.85f,
            ),
            radius = w * 0.85f, center = Offset(w * (0.9f - 0.3f * d), h * (0.88f - 0.1f * d)),
        )
    }
    Arabesque()
}

@Composable
fun Logo(size: Int = 104) {
    val breathe by rememberInfiniteTransition(label = "logo").animateFloat(
        initialValue = 0.97f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe",
    )
    Box(
        Modifier
            .size(size.dp)
            .graphicsLayer {
                scaleX = breathe
                scaleY = breathe
            }
            .background(Brush.radialGradient(listOf(Gold.copy(alpha = 0.35f), Color.Transparent)), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.logo),
            contentDescription = null,
            modifier = Modifier.size((size * 0.9f).dp),
        )
    }
}
