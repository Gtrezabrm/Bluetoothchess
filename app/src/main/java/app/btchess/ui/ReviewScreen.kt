package app.btchess.ui

import app.btchess.game.GameUi
import app.btchess.review.ReviewState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btchess.R
import app.btchess.engine.Review

private fun clsColor(c: Int): Color = when (c) {
    Review.BEST -> Color(0xFF6FD08C)
    Review.EXCELLENT -> Color(0xFF8CCB6A)
    Review.GOOD -> Color(0xFF9DB7A8)
    Review.INACCURACY -> Color(0xFFE6B422)
    Review.MISTAKE -> Color(0xFFE58F2A)
    else -> Color(0xFFFF6B6B)
}

private fun clsGlyph(c: Int): String = when (c) {
    Review.BEST -> "\u2605"
    Review.EXCELLENT -> "!"
    Review.GOOD -> "\u2713"
    Review.INACCURACY -> "?!"
    Review.MISTAKE -> "?"
    else -> "??"
}

private fun clsName(c: Int): Int = when (c) {
    Review.BEST -> R.string.cls_best
    Review.EXCELLENT -> R.string.cls_excellent
    Review.GOOD -> R.string.cls_good
    Review.INACCURACY -> R.string.cls_inaccuracy
    Review.MISTAKE -> R.string.cls_mistake
    else -> R.string.cls_blunder
}

@Composable
fun ReviewScreen(
    rv: ReviewState,
    whiteName: String,
    blackName: String,
    onSelect: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val res = rv.result
    val n = rv.moves.size
    val sel = rv.selected
    val g = GameUi(
        board = rv.boards[sel], myWhite = true, local = true, opponent = "", legal = emptyList(),
        lastMove = if (sel > 0) rv.moves[sel - 1] else -1,
        sans = rv.sans.take(sel),
    )
    Box(Modifier.fillMaxSize()) {
        AppBackdrop()
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                Spacer(Modifier.weight(1f))
                Text(stringResource(R.string.review_title), fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(64.dp))
            }
            if (res == null) {
                LinearProgressIndicator(
                    progress = { rv.done.toFloat() / rv.total.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.review_running), color = Muted, style = MaterialTheme.typography.bodySmall)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccuracyCard(whiteName, res.accWhite, Modifier.weight(1f))
                    AccuracyCard(blackName, res.accBlack, Modifier.weight(1f))
                }
                EvalGraph(res.evalWhite, sel, onSelect)
            }
            BoardView(g, flipped = rv.flipped, onSquare = {}, modifier = Modifier.fillMaxWidth())
            if (res != null && sel > 0) {
                val c = res.cls[sel - 1]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        clsGlyph(c), color = clsColor(c), fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp, modifier = Modifier.width(34.dp),
                    )
                    Text(
                        "${rv.sans[sel - 1]}  ${stringResource(clsName(c))}",
                        color = Ink, fontWeight = FontWeight.SemiBold,
                    )
                    val better = res.best[sel - 1]
                    if (c >= Review.INACCURACY && better >= 0 && better != rv.moves[sel - 1]) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            stringResource(R.string.review_better, rv.boards[sel - 1].san(better)),
                            color = Gold, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = { onSelect((sel - 1).coerceAtLeast(0)) }, enabled = sel > 0,
                    modifier = Modifier.weight(1f),
                ) { Text("\u25C0") }
                FilledTonalButton(
                    onClick = { onSelect((sel + 1).coerceAtMost(n)) }, enabled = sel < n,
                    modifier = Modifier.weight(1f),
                ) { Text("\u25B6") }
            }
            val state = rememberLazyListState()
            LaunchedEffect(sel) { if (sel > 0) state.animateScrollToItem((sel - 1) / 2) }
            LazyColumn(Modifier.weight(1f), state = state) {
                itemsIndexed(List((n + 1) / 2) { it }) { _, r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${r + 1}.", color = Muted, fontSize = 12.sp, modifier = Modifier.width(30.dp))
                        for (k in 0..1) {
                            val ply = r * 2 + k
                            if (ply < n) {
                                val on = sel - 1 == ply
                                Row(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (on) PanelHi else Color.Transparent)
                                        .clickable { onSelect(ply + 1) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(rv.sans[ply], color = if (on) Ink else Muted, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                                    if (res != null) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(clsGlyph(res.cls[ply]), color = clsColor(res.cls[ply]), fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                                    }
                                }
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccuracyCard(name: String, acc: Double, modifier: Modifier) {
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, modifier = modifier.hairline(22.dp)) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, color = Muted, maxLines = 1, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
            Text("%.0f%%".format(acc), color = Gold, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
            Text(stringResource(R.string.accuracy), color = Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun EvalGraph(ev: IntArray, sel: Int, onSelect: (Int) -> Unit) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Panel)
            .pointerInput(ev.size) {
                detectTapGestures { p ->
                    val i = (p.x / size.width * (ev.size - 1)).toInt().coerceIn(0, ev.size - 1)
                    onSelect(i)
                }
            },
    ) {
        val mid = size.height / 2
        val cap = 600f
        fun x(i: Int) = if (ev.size <= 1) 0f else i * size.width / (ev.size - 1)
        fun y(i: Int) = mid - (ev[i].coerceIn(-600, 600) / cap) * (mid - 4f)
        val line = Path()
        val fill = Path()
        fill.moveTo(0f, mid)
        for (i in ev.indices) {
            if (i == 0) line.moveTo(x(0), y(0)) else line.lineTo(x(i), y(i))
            fill.lineTo(x(i), y(i))
        }
        fill.lineTo(x(ev.size - 1), mid)
        fill.close()
        drawPath(fill, Ink.copy(alpha = 0.22f))
        drawLine(Muted.copy(alpha = 0.5f), Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
        drawPath(line, Gold, style = Stroke(2.dp.toPx()))
        drawLine(Teal, Offset(x(sel), 0f), Offset(x(sel), size.height), 2.dp.toPx())
    }
}
