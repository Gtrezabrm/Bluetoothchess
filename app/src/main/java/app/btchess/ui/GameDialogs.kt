package app.btchess.ui

import app.btchess.game.GameUi
import app.btchess.game.EndKind
import app.btchess.game.GameEnd
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.btchess.R
import app.btchess.engine.Board

@Composable
internal fun resultTitle(g: GameUi): String {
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
internal fun resultReason(end: GameEnd): String = stringResource(
    when (end.kind) {
        EndKind.CHECKMATE -> R.string.reason_checkmate
        EndKind.STALEMATE -> R.string.reason_stalemate
        EndKind.RESIGN -> R.string.reason_resign
        EndKind.AGREED -> R.string.reason_agreed
        EndKind.FIFTY -> R.string.reason_fifty
        EndKind.MATERIAL -> R.string.reason_material
        EndKind.REPETITION -> R.string.reason_repetition
        EndKind.DISCONNECT -> R.string.reason_disconnect
        EndKind.TIMEOUT -> if (end.whiteWins == null) R.string.reason_timeout_draw else R.string.reason_timeout
    },
)

/** Every dialog the game screen can show. */
@Composable
internal fun GameDialogs(
    actions: GameActions,
    g: GameUi,
    oppName: String,
    confirmResign: Boolean,
    onCloseResign: () -> Unit,
    onAskResign: () -> Unit,
    showOver: Boolean,
    onCloseOver: () -> Unit,
    onHome: () -> Unit,
) {
    val over = g.over != null
    if (g.paused && !confirmResign) {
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
            confirmButton = { TextButton(onClick = onHome) { Text(stringResource(R.string.continue_later)) } },
            dismissButton = { TextButton(onClick = onAskResign) { Text(stringResource(R.string.resign)) } },
        )
    }
    if (confirmResign) {
        AlertDialog(
            onDismissRequest = { onCloseResign() },
            title = { Text(stringResource(R.string.resign_title)) },
            text = { Text(stringResource(R.string.resign_body)) },
            confirmButton = {
                TextButton(onClick = { onCloseResign(); actions.resign() }) { Text(stringResource(R.string.resign)) }
            },
            dismissButton = {
                TextButton(onClick = { onCloseResign() }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    // promotion chooser
    g.pendingPromo?.let {
        AlertDialog(
            onDismissRequest = actions::cancelPromotion,
            title = { Text(stringResource(R.string.promote_title)) },
            text = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    val white = g.board.white
                    for (t in intArrayOf(Board.Q, Board.R, Board.B, Board.N)) {
                        Box(
                            Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(BoardDark)
                                .clickable { actions.choosePromotion(t) },
                            contentAlignment = Alignment.Center,
                        ) { PieceGlyph(t, white, 38f) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = actions::cancelPromotion) { Text(stringResource(R.string.cancel)) } },
        )
    }

    // incoming draw offer
    if (g.drawOffered && !over) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.draw_offered_title)) },
            text = { Text(stringResource(R.string.draw_offered_body, oppName)) },
            confirmButton = { TextButton(onClick = { actions.answerDraw(true) }) { Text(stringResource(R.string.accept)) } },
            dismissButton = { TextButton(onClick = { actions.answerDraw(false) }) { Text(stringResource(R.string.decline)) } },
        )
    }

    if (g.takebackOffered > 0 && !over) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.takeback_title)) },
            text = { Text(stringResource(R.string.takeback_body, oppName)) },
            confirmButton = { TextButton(onClick = { actions.answerTakeback(true) }) { Text(stringResource(R.string.accept)) } },
            dismissButton = { TextButton(onClick = { actions.answerTakeback(false) }) { Text(stringResource(R.string.decline)) } },
        )
    }

    // game over
    val end = g.over
    if (end != null && showOver) {
        AlertDialog(
            onDismissRequest = { onCloseOver() },
            title = { Text(resultTitle(g), fontWeight = FontWeight.Bold) },
            text = { Text(resultReason(end)) },
            confirmButton = {
                if (end.kind != EndKind.DISCONNECT && !g.opponentGone) {
                    TextButton(onClick = { onCloseOver(); actions.rematch() }, enabled = !g.rematchMine) {
                        Text(stringResource(R.string.rematch))
                    }
                } else {
                    TextButton(onClick = onHome) { Text(stringResource(R.string.back_home)) }
                }
            },
            dismissButton = { TextButton(onClick = { onCloseOver() }) { Text(stringResource(R.string.view_board)) } },
        )
    }
}
