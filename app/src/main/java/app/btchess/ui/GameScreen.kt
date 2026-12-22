package app.btchess.ui

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btchess.ChessViewModel
import app.btchess.EndKind
import app.btchess.GameUi
import app.btchess.R
import app.btchess.engine.Board
import kotlin.math.abs

/** Types of the [white] pieces captured so far, replayed from the moves so promotions stay correct. */
private fun captured(moves: List<Int>, white: Boolean): List<Int> {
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

private fun material(b: Board, white: Boolean) = b.sq.sumOf { p ->
    if (p != 0 && (p > 0) == white && abs(p) != Board.K) pieceValue(abs(p)) else 0
}

private fun pieceValue(t: Int) = when (t) {
    Board.Q -> 9
    Board.R -> 5
    Board.B, Board.N -> 3
    else -> 1
}

@Composable
private fun ToggleChip(symbol: String, label: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (on) PanelHi else Panel)
            .border(1.5.dp, if (on) Teal else MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(symbol, fontSize = 16.sp)
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp, color = if (on) Ink else Muted, fontWeight = FontWeight.Medium)
    }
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
private fun PlayerCard(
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
                        "%d:%02d".format(secs / 60, secs % 60),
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

@Composable
private fun MoveStrip(sans: List<String>) {
    val pairs = sans.chunked(2)
    val state = rememberLazyListState()
    LaunchedEffect(pairs.size) { if (pairs.isNotEmpty()) state.animateScrollToItem(pairs.size - 1) }
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface) {
        if (pairs.isEmpty()) {
            Text(
                stringResource(R.string.moves_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            LazyRow(
                state = state,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(pairs.size) { i ->
                    Text(
                        "${i + 1}. " + pairs[i].joinToString(" "),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (i == pairs.size - 1) FontWeight.Bold else FontWeight.Normal,
                        color = if (i == pairs.size - 1) Gold else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun resultTitle(g: GameUi): String {
    val e = g.over ?: return ""
    return when {
        e.kind == EndKind.DISCONNECT -> stringResource(R.string.res_disconnected)
        e.whiteWins == null -> stringResource(R.string.res_draw)
        g.local -> stringResource(if (e.whiteWins == true) R.string.white_wins else R.string.black_wins)
        e.whiteWins == g.myWhite -> stringResource(R.string.res_win)
        else -> stringResource(R.string.res_loss)
    }
}

@Composable
private fun resultReason(kind: EndKind): String = stringResource(
    when (kind) {
        EndKind.CHECKMATE -> R.string.reason_checkmate
        EndKind.STALEMATE -> R.string.reason_stalemate
        EndKind.RESIGN -> R.string.reason_resign
        EndKind.AGREED -> R.string.reason_agreed
        EndKind.FIFTY -> R.string.reason_fifty
        EndKind.MATERIAL -> R.string.reason_material
        EndKind.REPETITION -> R.string.reason_repetition
        EndKind.DISCONNECT -> R.string.reason_disconnect
        EndKind.TIMEOUT -> R.string.reason_timeout
    },
)

@Composable
fun GameScreen(
    vm: ChessViewModel,
    g: GameUi,
    myName: String,
    sound: Boolean,
    vibrate: Boolean,
    onHome: () -> Unit,
) {
    var showOver by remember(g.over) { mutableStateOf(true) }
    var confirmResign by remember { mutableStateOf(false) }
    val b = g.board
    val flipped = if (g.local) g.autoFlip && !g.board.white else !g.myWhite
    val oppWhite = flipped
    val oppName = if (g.local) stringResource(if (oppWhite) R.string.white else R.string.black)
    else g.opponent.ifBlank { stringResource(R.string.opponent) }
    val meName = if (g.local) stringResource(if (oppWhite) R.string.black else R.string.white) else myName
    val check = b.inCheck()
    val over = g.over != null
    // positive = the opponent has more material on the board
    val oppLead = material(b, oppWhite) - material(b, !oppWhite)
    val lostWhite = remember(g.moves) { captured(g.moves, true) }
    val lostBlack = remember(g.moves) { captured(g.moves, false) }

    Box(Modifier.fillMaxSize()) {
        AppBackdrop()
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (g.local) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ToggleChip("\u21BB", stringResource(R.string.rotate), g.autoFlip, vm::toggleFlip)
                }
            }
            if (!g.local) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ToggleChip(if (sound) "\uD83D\uDD0A" else "\uD83D\uDD07", stringResource(R.string.sound), sound, vm::toggleSound)
                    Spacer(Modifier.width(8.dp))
                    ToggleChip(if (vibrate) "\uD83D\uDCF3" else "\uD83D\uDCF4", stringResource(R.string.vibration), vibrate, vm::toggleVibrate)
                }
            }
            androidx.compose.animation.AnimatedVisibility(visible = g.slowLink && !over) {
                Text(
                    stringResource(R.string.slow_link),
                    color = Gold,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Gold.copy(alpha = 0.14f))
                        .padding(vertical = 8.dp),
                )
            }
            PlayerCard(
                name = oppName, white = oppWhite, captured = if (oppWhite) lostBlack else lostWhite,
                lead = (oppLead).coerceAtLeast(0),
                active = !over && b.white == oppWhite, check = check,
                clockMs = if (g.clockMin > 0) (if (oppWhite) g.whiteMs else g.blackMs) else -1,
            )
            BoardView(g, flipped, vm::onSquare, Modifier.fillMaxWidth())
            PlayerCard(
                name = meName, white = !oppWhite, captured = if (oppWhite) lostWhite else lostBlack,
                lead = (-oppLead).coerceAtLeast(0),
                active = !over && b.white != oppWhite, check = check,
                clockMs = if (g.clockMin > 0) (if (oppWhite) g.blackMs else g.whiteMs) else -1,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { MoveStrip(g.sans) }
            if (!over) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { confirmResign = true }, shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f).height(50.dp),
                    ) { Text(stringResource(R.string.resign)) }
                    FilledTonalButton(
                        onClick = vm::requestTakeback,
                        enabled = !g.takebackPending && g.moves.isNotEmpty(),
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier.weight(1f).height(50.dp),
                    ) { Text(stringResource(R.string.takeback), maxLines = 1, fontSize = 13.sp) }
                    if (!g.local) {
                        FilledTonalButton(
                            onClick = vm::offerDraw, enabled = !g.drawPending,
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.weight(1f).height(50.dp),
                        ) { Text(stringResource(R.string.offer_draw), maxLines = 1, fontSize = 13.sp) }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onHome, shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f).height(50.dp),
                    ) { Text(stringResource(R.string.back_home)) }
                    if (g.moves.size >= 2) {
                        FilledTonalButton(
                            onClick = vm::openReview, shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.weight(1f).height(50.dp),
                        ) { Text(stringResource(R.string.review_btn), maxLines = 1, fontSize = 13.sp) }
                    }
                    if (g.over?.kind != EndKind.DISCONNECT && !g.opponentGone) {
                        Button(
                            onClick = vm::rematch, enabled = !g.rematchMine,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.weight(1f).height(50.dp),
                        ) {
                            Text(
                                stringResource(
                                    when {
                                        g.rematchMine -> R.string.rematch_waiting
                                        g.rematchTheirs -> R.string.rematch_accept
                                        else -> R.string.rematch
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    if (g.paused) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.reconnect_title)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.reconnect_body))
                    Spacer(Modifier.height(14.dp))
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                }
            },
            confirmButton = { TextButton(onClick = vm::endReconnect) { Text(stringResource(R.string.end_game)) } },
        )
    }
    if (confirmResign) {
        AlertDialog(
            onDismissRequest = { confirmResign = false },
            title = { Text(stringResource(R.string.resign_title)) },
            text = { Text(stringResource(R.string.resign_body)) },
            confirmButton = {
                TextButton(onClick = { confirmResign = false; vm.resign() }) { Text(stringResource(R.string.resign)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmResign = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    // promotion chooser
    g.pendingPromo?.let {
        AlertDialog(
            onDismissRequest = vm::cancelPromotion,
            title = { Text(stringResource(R.string.promote_title)) },
            text = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    val white = b.white
                    for (t in intArrayOf(Board.Q, Board.R, Board.B, Board.N)) {
                        Box(
                            Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(BoardDark)
                                .clickable { vm.choosePromotion(t) },
                            contentAlignment = Alignment.Center,
                        ) { PieceGlyph(t, white, 38f) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = vm::cancelPromotion) { Text(stringResource(R.string.cancel)) } },
        )
    }

    // incoming draw offer
    if (g.drawOffered && !over) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.draw_offered_title)) },
            text = { Text(stringResource(R.string.draw_offered_body, oppName)) },
            confirmButton = { TextButton(onClick = { vm.answerDraw(true) }) { Text(stringResource(R.string.accept)) } },
            dismissButton = { TextButton(onClick = { vm.answerDraw(false) }) { Text(stringResource(R.string.decline)) } },
        )
    }

    if (g.takebackOffered > 0 && !over) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.takeback_title)) },
            text = { Text(stringResource(R.string.takeback_body, oppName)) },
            confirmButton = { TextButton(onClick = { vm.answerTakeback(true) }) { Text(stringResource(R.string.accept)) } },
            dismissButton = { TextButton(onClick = { vm.answerTakeback(false) }) { Text(stringResource(R.string.decline)) } },
        )
    }

    // game over
    val end = g.over
    if (end != null && showOver) {
        AlertDialog(
            onDismissRequest = { showOver = false },
            title = { Text(resultTitle(g), fontWeight = FontWeight.Bold) },
            text = { Text(resultReason(end.kind)) },
            confirmButton = {
                if (end.kind != EndKind.DISCONNECT && !g.opponentGone) {
                    TextButton(onClick = { showOver = false; vm.rematch() }, enabled = !g.rematchMine) {
                        Text(stringResource(R.string.rematch))
                    }
                } else {
                    TextButton(onClick = onHome) { Text(stringResource(R.string.back_home)) }
                }
            },
            dismissButton = { TextButton(onClick = { showOver = false }) { Text(stringResource(R.string.view_board)) } },
        )
    }
}
