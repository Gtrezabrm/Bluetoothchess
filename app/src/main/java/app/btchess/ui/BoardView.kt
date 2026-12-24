package app.btchess.ui

import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.btchess.game.GameUi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.btchess.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.btchess.engine.Board
import kotlin.math.abs

/** Filled chess glyph for a piece type 1..6; U+FE0E forces text (not emoji) rendering. */
fun glyph(type: Int): String = when (type) {
    Board.P -> "\u265F"
    Board.N -> "\u265E"
    Board.B -> "\u265D"
    Board.R -> "\u265C"
    Board.Q -> "\u265B"
    else -> "\u265A"
} + "\uFE0E"

private fun pieceName(type: Int): Int = when (type) {
    Board.P -> R.string.piece_pawn
    Board.N -> R.string.piece_knight
    Board.B -> R.string.piece_bishop
    Board.R -> R.string.piece_rook
    Board.Q -> R.string.piece_queen
    else -> R.string.piece_king
}

@Composable
fun PieceGlyph(type: Int, white: Boolean, sizeSp: Float, modifier: Modifier = Modifier) {
    val style = LocalTextStyle.current.copy(fontSize = sizeSp.sp, fontFamily = FontFamily.Default)
    Box(modifier) {
        if (white) {
            // a hairline, half-transparent edge so white pieces stay readable on light squares
            val width = with(LocalDensity.current) { (sizeSp * 0.05f).sp.toPx() }
            Text(
                text = glyph(type),
                modifier = Modifier.clearAndSetSemantics {},
                style = style.copy(color = Color(0x80241C10), drawStyle = Stroke(width = width, join = StrokeJoin.Round)),
            )
        }
        Text(
            text = glyph(type),
            style = style.copy(
                color = if (white) Color(0xFFFDFDFD) else Color(0xFF14161C),
                shadow = Shadow(
                    color = if (white) Color(0xB3000000) else Color(0xB3FFFFFF),
                    offset = Offset(0f, 1.5f),
                    blurRadius = 4f,
                ),
            ),
        )
    }
}

@Composable
private fun TargetMark(show: Boolean, capture: Boolean, cell: Dp) {
    AnimatedVisibility(
        visible = show,
        enter = scaleIn(tween(150)) + fadeIn(tween(150)),
        exit = scaleOut(tween(100)) + fadeOut(tween(100)),
    ) {
        if (capture) {
            Box(Modifier.size(cell * 0.92f).border(3.dp, Gold.copy(alpha = 0.85f), CircleShape))
        } else {
            Box(Modifier.size(cell * 0.3f).background(Gold.copy(alpha = 0.85f), CircleShape))
        }
    }
}

@Composable
private fun CheckGlow(cell: Dp) {
    val a by rememberInfiniteTransition(label = "check").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
        label = "glow",
    )
    Box(
        Modifier
            .size(cell)
            .graphicsLayer { alpha = a }
            .background(Brush.radialGradient(listOf(Danger.copy(alpha = 0.95f), Color.Transparent))),
    )
}

@Composable
fun BoardView(
    g: GameUi,
    flipped: Boolean,
    onSquare: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The board geometry must stay left-to-right even in RTL languages (Persian).
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier
                .aspectRatio(1f)
                .shadow(14.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .border(2.dp, Gold.copy(alpha = 0.55f), RoundedCornerShape(16.dp)),
        ) {
            val cell = maxWidth / 8
            val cellPx = with(LocalDensity.current) { cell.toPx() }
            val fontSp = with(LocalDensity.current) { (cell * 0.78f).toSp().value }
            val labelSp = with(LocalDensity.current) { (cell * 0.2f).toSp() }
            val b = g.board
            val checkSq = if (b.inCheck()) b.kingSq(b.white) else -1
            val lastFrom = if (g.lastMove >= 0) Board.fromSq(g.lastMove) else -1
            val lastTo = if (g.lastMove >= 0) Board.toSq(g.lastMove) else -1

            fun colOf(s: Int) = if (flipped) 7 - (s and 7) else (s and 7)
            fun rowOf(s: Int) = if (flipped) (s shr 3) else 7 - (s shr 3)

            // the moved piece slides from its old square to the new one
            val slide = remember { Animatable(0f) }
            LaunchedEffect(g.sans.size, g.lastMove) {
                if (g.lastMove >= 0) {
                    slide.snapTo(1f)
                    slide.animateTo(0f, tween(230, easing = FastOutSlowInEasing))
                } else {
                    slide.snapTo(0f)
                }
            }
            val slideDx = if (lastFrom >= 0) (colOf(lastFrom) - colOf(lastTo)) * cellPx else 0f
            val slideDy = if (lastFrom >= 0) (rowOf(lastFrom) - rowOf(lastTo)) * cellPx else 0f

            Column {
                for (row in 0..7) {
                    Row(Modifier.zIndex(if (lastTo >= 0 && rowOf(lastTo) == row) 1f else 0f)) {
                        for (col in 0..7) {
                            val file = if (flipped) 7 - col else col
                            val rank = if (flipped) row else 7 - row
                            val s = rank * 8 + file
                            val dark = (file + rank) % 2 == 0
                            val base = if (dark) BoardDark else BoardLight
                            val labelColor = if (dark) BoardLight else BoardDark
                            val p = b.sq[s]
                            val square = Board.name(s)
                            val label = if (p == 0) square else stringResource(
                                R.string.square_piece, square,
                                stringResource(if (p > 0) R.string.white else R.string.black),
                                stringResource(pieceName(abs(p))),
                            )
                            Box(
                                Modifier
                                    .semantics { contentDescription = label }
                                    .zIndex(if (s == lastTo) 1f else 0f)
                                    .size(cell)
                                    .background(base)
                                    .clickable { onSquare(s) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (s == lastFrom || s == lastTo) {
                                    Box(Modifier.size(cell).background(Gold.copy(alpha = 0.32f)))
                                }
                                if (s == g.selected) {
                                    Box(Modifier.size(cell).background(Gold.copy(alpha = 0.6f)))
                                }
                                if (s == checkSq) CheckGlow(cell)
                                if (p != 0) {
                                    val lift by animateFloatAsState(
                                        if (s == g.selected) 1.14f else 1f,
                                        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
                                        label = "lift",
                                    )
                                    val sliding = s == lastTo
                                    PieceGlyph(
                                        abs(p), p > 0, fontSp,
                                        Modifier.graphicsLayer {
                                            scaleX = lift
                                            scaleY = lift
                                            if (sliding) {
                                                translationX = slideDx * slide.value
                                                translationY = slideDy * slide.value
                                            }
                                        },
                                    )
                                }
                                TargetMark(s in g.targets, p != 0, cell)
                                if (col == 0) {
                                    Text(
                                        text = (rank + 1).toString(),
                                        color = labelColor,
                                        fontSize = labelSp,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(start = 2.dp, top = 1.dp),
                                    )
                                }
                                if (row == 7) {
                                    Text(
                                        text = ('a' + file).toString(),
                                        color = labelColor,
                                        fontSize = labelSp,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(end = 2.dp, bottom = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
