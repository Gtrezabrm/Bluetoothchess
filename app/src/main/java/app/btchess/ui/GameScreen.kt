package app.btchess.ui

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.BoxWithConstraints
import app.btchess.game.GameUi
import app.btchess.game.EndKind
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btchess.ChessViewModel
import app.btchess.R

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
            // everything else keeps its size; the board takes what is left, so nothing needs scrolling
            BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.Center) {
                BoardView(g, flipped, vm::onSquare, Modifier.size(minOf(maxWidth, maxHeight)))
            }
            PlayerCard(
                name = meName, white = !oppWhite, captured = if (oppWhite) lostWhite else lostBlack,
                lead = (-oppLead).coerceAtLeast(0),
                active = !over && b.white != oppWhite, check = check,
                clockMs = if (g.clockMin > 0) (if (oppWhite) g.blackMs else g.whiteMs) else -1,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { MoveStrip(g.sans) }
            if (g.canClaimWin && !over) {
                Button(
                    onClick = vm::claimWin, shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) { Text(stringResource(R.string.claim_win)) }
            }
            if (!over) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { confirmResign = true }, shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        modifier = Modifier.weight(1f).height(54.dp),
                    ) { ActionLabel(stringResource(R.string.resign)) }
                    FilledTonalButton(
                        onClick = vm::requestTakeback,
                        enabled = !g.takebackPending && g.moves.isNotEmpty(),
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        modifier = Modifier.weight(1f).height(54.dp),
                    ) { ActionLabel(stringResource(R.string.takeback)) }
                    if (!g.local) {
                        FilledTonalButton(
                            onClick = vm::offerDraw, enabled = !g.drawPending,
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f).height(54.dp),
                        ) { ActionLabel(stringResource(R.string.offer_draw)) }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onHome, shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        modifier = Modifier.weight(1f).height(54.dp),
                    ) { ActionLabel(stringResource(R.string.back_home)) }
                    if (g.moves.size >= 2) {
                        FilledTonalButton(
                            onClick = vm::openReview, shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f).height(54.dp),
                        ) { ActionLabel(stringResource(R.string.review_btn)) }
                    }
                    if (g.over?.kind != EndKind.DISCONNECT && !g.opponentGone) {
                        Button(
                            onClick = vm::rematch, enabled = !g.rematchMine,
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f).height(54.dp),
                        ) {
                            ActionLabel(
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

    GameDialogs(vm, g, oppName, confirmResign, onCloseResign = { confirmResign = false }, onAskResign = { confirmResign = true }, showOver, onCloseOver = { showOver = false }, onHome)
}

/** A button label that may wrap onto a second line instead of being cut off on narrow phones. */
@Composable
private fun ActionLabel(text: String) =
    Text(text, maxLines = 2, fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
