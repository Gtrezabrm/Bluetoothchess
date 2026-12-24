package app.btchess.ui

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btchess.R
import app.btchess.engine.Board
import kotlin.math.abs

/** Types of the [white] pieces captured so far, replayed from the moves so promotions stay correct. */
internal fun captured(moves: List<Int>, white: Boolean): List<Int> {
    var b = Board.start()
    val out = ArrayList<Int>()
    for (m in moves) {
        val from = Board.fromSq(m)
        val to = Board.toSq(m)
        val enPassant = b.sq[to] == 0 && abs(b.sq[from]) == Board.P && (from and 7) != (to and 7)
        val victim = if (enPassant) (if (b.white) -Board.P else Board.P) else b.sq[to]
        if (victim != 0 && (victim > 0) == white) out.add(abs(victim))
        b = b.make(m)
    }
    return out.sortedByDescending { it }
}

internal fun material(b: Board, white: Boolean) = b.sq.sumOf { p ->
    if (p != 0 && (p > 0) == white && abs(p) != Board.K) pieceValue(abs(p)) else 0
}

private fun pieceValue(t: Int) = when (t) {
    Board.Q -> 9
    Board.R -> 5
    Board.B, Board.N -> 3
    else -> 1
}

@Composable
private fun CapturedRow(types: List<Int>, capturedAreWhite: Boolean, lead: Int) {
    val counts = types.groupingBy { it }.eachCount()
    val chipBg = if (capturedAreWhite) PanelHi else Color(0xFFDCE4F0)
    val ink = if (capturedAreWhite) Color(0xFFFDFDFD) else Color(0xFF14161C)
    Row(
        Modifier.heightIn(min = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        counts.forEach { (t, n) ->
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).background(chipBg).padding(horizontal = 6.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(glyph(t), fontSize = 24.sp, color = ink)
                if (n > 1) Text("\u00D7$n", fontSize = 13.sp, color = ink, fontWeight = FontWeight.SemiBold)
            }
        }
        if (lead > 0) Text("+$lead", color = Teal, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
internal fun PlayerCard(
    name: String,
    white: Boolean,
    captured: List<Int>,
    lead: Int,
    active: Boolean,
    check: Boolean,
    clockMs: Long = -1,
) {
    val pulse by rememberInfiniteTransition(label = "turn").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse",
    )
    Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.hairline(26.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(BoardDark)
                    .border(2.dp, if (active) Teal.copy(alpha = pulse) else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                PieceGlyph(Board.K, white, 28f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                CapturedRow(captured, capturedAreWhite = !white, lead = lead)
            }
            if (check && active) {
                Text(stringResource(R.string.check), color = Danger, fontWeight = FontWeight.Bold)
            } else if (active && clockMs < 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Teal.copy(alpha = pulse)))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.turn), color = Teal, fontWeight = FontWeight.Bold)
                }
            }
            if (clockMs >= 0) {
                val secs = (clockMs + 999) / 1000
                val low = secs <= 10
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) (if (low) Danger.copy(alpha = 0.22f) else Gold.copy(alpha = 0.18f)) else PanelHi)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        if (clockMs in 1 until 10_000) "%d.%d".format(clockMs / 1000, clockMs % 1000 / 100)
                        else "%d:%02d".format(secs / 60, secs % 60),
                        color = if (low && active) Danger else if (active) Gold else Muted,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}
