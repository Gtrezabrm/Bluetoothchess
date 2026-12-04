package app.btchess.ui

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btchess.GameUi
import app.btchess.engine.Board
import kotlin.math.abs

/** Filled chess glyph for a piece type 1..6; U+FE0E forces text (not emoji) rendering. */
fun glyph(type: Int): String = when (type) {
    Board.P -> "♟"
    Board.N -> "♞"
    Board.B -> "♝"
    Board.R -> "♜"
    Board.Q -> "♛"
    else -> "♚"
} + "︎"

@Composable
fun PieceGlyph(type: Int, white: Boolean, sizeSp: Float, modifier: Modifier = Modifier) {
    Text(
        text = glyph(type),
        modifier = modifier,
        style = LocalTextStyle.current.copy(
            fontSize = sizeSp.sp,
            color = if (white) Color(0xFFFDFDFD) else Color(0xFF14161C),
            shadow = Shadow(
                color = if (white) Color(0xE6000000) else Color(0xB3FFFFFF),
                offset = Offset(0f, 1.5f),
                blurRadius = 4f,
            ),
        ),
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
                .clip(RoundedCornerShape(16.dp))
                .border(2.dp, Color(0xFF2B3757), RoundedCornerShape(16.dp)),
        ) {
            val cell = maxWidth / 8
            val fontSp = with(LocalDensity.current) { (cell * 0.78f).toSp().value }
            val labelSp = with(LocalDensity.current) { (cell * 0.2f).toSp() }
            val b = g.board
            val checkSq = if (b.inCheck()) b.kingSq(b.white) else -1
            val lastFrom = if (g.lastMove >= 0) Board.fromSq(g.lastMove) else -1
            val lastTo = if (g.lastMove >= 0) Board.toSq(g.lastMove) else -1

            Column {
                for (row in 0..7) {
                    Row {
                        for (col in 0..7) {
                            val file = if (flipped) 7 - col else col
                            val rank = if (flipped) row else 7 - row
                            val s = rank * 8 + file
                            val dark = (file + rank) % 2 == 0
                            val base = if (dark) BoardDark else BoardLight
                            val labelColor = if (dark) BoardLight else BoardDark
                            val p = b.sq[s]
                            Box(
                                Modifier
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
                                if (s == checkSq) {
                                    Box(
                                        Modifier.size(cell).background(
                                            Brush.radialGradient(
                                                listOf(Danger.copy(alpha = 0.9f), Color.Transparent),
                                            ),
                                        ),
                                    )
                                }
                                if (p != 0) {
                                    PieceGlyph(abs(p), p > 0, fontSp)
                                }
                                if (s in g.targets) {
                                    if (p != 0) {
                                        Box(
                                            Modifier
                                                .size(cell * 0.92f)
                                                .border(3.dp, Gold.copy(alpha = 0.85f), CircleShape),
                                        )
                                    } else {
                                        Box(
                                            Modifier
                                                .size(cell * 0.3f)
                                                .background(Gold.copy(alpha = 0.85f), CircleShape),
                                        )
                                    }
                                }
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
