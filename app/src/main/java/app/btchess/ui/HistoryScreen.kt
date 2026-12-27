package app.btchess.ui

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import app.btchess.data.GameRecord
import app.btchess.data.History
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.btchess.R
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen(
    history: List<GameRecord>,
    myName: String,
    onOpen: (GameRecord) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val tallies = History.tallies(history)
    val fmt = DateFormat.getDateInstance(DateFormat.MEDIUM)
    Box(Modifier.fillMaxSize()) {
        AppBackdrop()
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            ScreenHeader(stringResource(R.string.history_title), onBack)
            if (history.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(Space.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Logo(72)
                    Spacer(Modifier.height(Space.l))
                    Text(stringResource(R.string.history_empty), color = Muted, textAlign = TextAlign.Center)
                }
                return@Column
            }
            LazyColumn {
                if (tallies.isNotEmpty()) {
                    item {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(Corner.panel)).background(Panel).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(stringResource(R.string.stats_title), color = Gold, style = MaterialTheme.typography.labelLarge)
                            tallies.take(6).forEach { t ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(t.name, color = Ink, modifier = Modifier.weight(1f), maxLines = 1)
                                    Text(
                                        "${stringResource(R.string.won_n)} ${t.won}  ${stringResource(R.string.draw_n)} ${t.drawn}  " +
                                            "${stringResource(R.string.lost_n)} ${t.lost}",
                                        color = Muted,
                                    )
                                }
                            }
                        }
                    }
                }
                items(history) { r ->
                    val mine = r.mine()
                    val badge = when (mine) {
                        1 -> stringResource(R.string.won_n)
                        0 -> stringResource(R.string.draw_n)
                        -1 -> stringResource(R.string.lost_n)
                        else -> if (r.result == "*") stringResource(R.string.unfinished) else r.result
                    }
                    val col = when (mine) { 1 -> Teal; -1 -> Danger; else -> Gold }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(Corner.row))
                            .clickable { onOpen(r) }.padding(vertical = Space.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(width = 3.dp, height = 34.dp).clip(RoundedCornerShape(2.dp)).background(col))
                        Spacer(Modifier.width(Space.m))
                        Column(Modifier.weight(1f)) {
                            Text(r.opponent.ifBlank { stringResource(R.string.one_phone) }, color = Ink, maxLines = 1, fontWeight = FontWeight.SemiBold)
                            Text(
                                fmt.format(Date(r.time)) + " · " + stringResource(R.string.moves_n, (r.moves.size + 1) / 2) +
                                    (if (r.minutes > 0) " · ${r.minutes}+${r.inc}" else ""),
                                color = Muted, style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Text(badge, color = col, fontWeight = FontWeight.Bold)
                        TextButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, History.pgn(r, myName))
                            ctx.startActivity(Intent.createChooser(send, null))
                        }) { Text("PGN") }
                    }
                    HorizontalDivider(color = Gold.copy(alpha = 0.14f))
                }
            }
        }
    }
}
