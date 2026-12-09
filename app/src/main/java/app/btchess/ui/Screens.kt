package app.btchess.ui

import androidx.compose.animation.core.LinearEasing
import app.btchess.bt.ScanPhase
import android.content.Intent
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.LayoutDirection
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btchess.ChessViewModel
import app.btchess.EndKind
import app.btchess.GameUi
import app.btchess.R
import app.btchess.bt.Peer
import app.btchess.engine.Board
import kotlin.math.abs

// ---------------------------------------------------------------- shared bits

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

@Composable
fun CheckerBackdrop() {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Navy, NavyDeep)))
        val s = 64.dp.toPx()
        val cols = (size.width / s).toInt() + 1
        val rows = (size.height / s).toInt() + 1
        for (r in 0..rows) for (c in 0..cols) {
            if ((r + c) % 2 == 0) {
                drawRect(Color.White.copy(alpha = 0.025f), Offset(c * s, r * s), Size(s, s))
            }
        }
    }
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
        Box(
            Modifier
                .size((size * 0.72f).dp)
                .clip(CircleShape)
                .background(PanelHi)
                .border(2.dp, Gold, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("♞︎", fontSize = (size * 0.42f).sp, color = Gold)
        }
    }
}

// ---------------------------------------------------------------- home

@Composable
fun LanguageSwitch(modifier: Modifier = Modifier) {
    val current = LocalConfiguration.current.locales[0].language
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("fa" to "\u0641\u0627\u0631\u0633\u06CC", "en" to "English").forEach { (tag, label) ->
            val on = current == tag
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Gold else PanelHi)
                    .clickable(enabled = !on) {
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                    }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    label,
                    color = if (on) Color(0xFF2A1B00) else Ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
fun HomeScreen(
    name: String,
    onName: (String) -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onLocal: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        CheckerBackdrop()
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Logo()
            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = Ink,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.tagline),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(36.dp))
            OutlinedTextField(
                value = name,
                onValueChange = onName,
                label = { Text(stringResource(R.string.your_name)) },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Muted),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
            val createSrc = remember { MutableInteractionSource() }
            val joinSrc = remember { MutableInteractionSource() }
            Button(
                onClick = onCreate,
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(26.dp),
                interactionSource = createSrc,
                modifier = Modifier.fillMaxWidth().height(56.dp).pressScale(createSrc),
            ) { Text(stringResource(R.string.create_game), fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(
                onClick = onJoin,
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(26.dp),
                interactionSource = joinSrc,
                modifier = Modifier.fillMaxWidth().height(56.dp).pressScale(joinSrc),
            ) { Text(stringResource(R.string.join_game), fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onLocal) { Text(stringResource(R.string.local_play)) }
        }
        // drawn last = on top, so it receives the taps
        LanguageSwitch(Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(12.dp))
    }
}

// ---------------------------------------------------------------- host waiting

@Composable
fun HostWaitScreen(hostStatus: String, onVisible: () -> Unit, onCancel: () -> Unit) {
    val t by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "t",
    )
    Box(Modifier.fillMaxSize()) {
        CheckerBackdrop()
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    for (i in 0..2) {
                        val ph = (t + i / 3f) % 1f
                        drawCircle(
                            color = Gold.copy(alpha = (1f - ph) * 0.55f),
                            radius = size.minDimension / 2f * (0.35f + 0.65f * ph),
                            style = Stroke(width = 3.dp.toPx()),
                        )
                    }
                }
                Logo(96)
            }
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.waiting_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Ink,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.waiting_body),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                hostStatus,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            FilledTonalButton(onClick = onVisible, shape = RoundedCornerShape(22.dp)) {
                Text(stringResource(R.string.make_visible))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onCancel, shape = RoundedCornerShape(22.dp)) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

// ---------------------------------------------------------------- join

@Composable
fun JoinScreen(
    devices: List<Peer>,
    phase: ScanPhase,
    scanNote: String,
    probingName: String,
    diag: List<String>,
    connecting: Boolean,
    onRescan: () -> Unit,
    onBack: () -> Unit,
    onPick: (Peer) -> Unit,
    onPair: () -> Unit,
) {
    var showDiag by remember { mutableStateOf(false) }
    val busy = phase != ScanPhase.IDLE
    val list = devices.sortedWith(
        compareByDescending<Peer> { it.host }
            .thenByDescending { it.probe == "OK" }
            .thenByDescending { it.paired }
            .thenByDescending { it.rssi },
    )
    Box(Modifier.fillMaxSize()) {
        CheckerBackdrop()
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onPair) { Text(stringResource(R.string.pair_phone)) }
                TextButton(onClick = onRescan, enabled = !busy && !connecting) {
                    Text(stringResource(R.string.rescan))
                }
            }
            Text(
                stringResource(R.string.join_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Ink,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.join_hint),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(4.dp))
                Text(
                    when (phase) {
                        ScanPhase.BONDED -> stringResource(R.string.phase_bonded)
                        ScanPhase.SEARCH -> stringResource(R.string.scanning)
                        else -> stringResource(R.string.probing, probingName)
                    },
                    color = Teal,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (scanNote.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(scanNote, color = Danger, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.weight(1f)) {
                if (list.isEmpty() && !busy) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.no_devices),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(list, key = { it.address }) { p ->
                            Surface(
                                shape = RoundedCornerShape(26.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .animateItem()
                                    .fillMaxWidth()
                                    .clickable(enabled = !connecting) { onPick(p) },
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(if (p.host) Gold.copy(alpha = 0.25f) else PanelHi),
                                        contentAlignment = Alignment.Center,
                                    ) { Text("\u265F\uFE0E", color = Gold, fontSize = 22.sp) }
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            p.name,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            buildString {
                                                append(p.address)
                                                if (p.rssi != Int.MIN_VALUE) append("  ${p.rssi} dBm")
                                                if (p.probe.isNotEmpty()) append("  ${p.probe}")
                                            },
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (p.host) {
                                        Text(
                                            stringResource(R.string.host_badge),
                                            color = Gold,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    } else if (p.paired) {
                                        Text(
                                            stringResource(R.string.paired),
                                            color = Teal,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            TextButton(onClick = { showDiag = true }) { Text(stringResource(R.string.report)) }
        }
        if (connecting) {
            Box(
                Modifier.fillMaxSize().background(Color(0xCC000000)).clickable(enabled = false) {},
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.connecting), fontWeight = FontWeight.SemiBold, color = Ink)
                }
            }
        }
    }
    if (showDiag) {
        val text = diag.joinToString("\n")
        val ctx = LocalContext.current
        AlertDialog(
            onDismissRequest = { showDiag = false },
            title = { Text(stringResource(R.string.report)) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    SelectionContainer {
                        Text(text, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    ctx.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                            null,
                        ),
                    )
                }) { Text(stringResource(R.string.share)) }
            },
            dismissButton = { TextButton(onClick = { showDiag = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}

// ---------------------------------------------------------------- game

private fun missing(b: Board, white: Boolean): List<Int> {
    val start = intArrayOf(0, 8, 2, 2, 2, 1, 0)
    val have = IntArray(7)
    for (p in b.sq) if (p != 0 && (p > 0) == white) have[abs(p)]++
    val out = ArrayList<Int>()
    for (t in intArrayOf(Board.Q, Board.R, Board.B, Board.N, Board.P)) {
        repeat((start[t] - have[t]).coerceAtLeast(0)) { out.add(t) }
    }
    return out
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
) {
    val pulse by rememberInfiniteTransition(label = "turn").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse",
    )
    Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surface) {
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
            } else if (active) {
                Text(stringResource(R.string.turn), color = Teal, fontWeight = FontWeight.Bold)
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
    val oppWhite = if (g.local) false else !g.myWhite
    val flipped = !g.local && !g.myWhite
    val oppName = if (g.local) stringResource(R.string.black)
    else g.opponent.ifBlank { stringResource(R.string.opponent) }
    val meName = if (g.local) stringResource(R.string.white) else myName
    val check = b.inCheck()
    val over = g.over != null
    // material the opponent has captured minus what I captured (positive = opponent ahead)
    val oppLead = missing(b, !oppWhite).sumOf { pieceValue(it) } - missing(b, oppWhite).sumOf { pieceValue(it) }

    Box(Modifier.fillMaxSize()) {
        CheckerBackdrop()
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!g.local) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ToggleChip(if (sound) "\uD83D\uDD0A" else "\uD83D\uDD07", stringResource(R.string.sound), sound, vm::toggleSound)
                    Spacer(Modifier.width(8.dp))
                    ToggleChip(if (vibrate) "\uD83D\uDCF3" else "\uD83D\uDCF4", stringResource(R.string.vibration), vibrate, vm::toggleVibrate)
                }
            }
            PlayerCard(
                name = oppName, white = oppWhite, captured = missing(b, !oppWhite),
                lead = (oppLead).coerceAtLeast(0),
                active = !over && b.white == oppWhite, check = check,
            )
            BoardView(g, flipped, vm::onSquare, Modifier.fillMaxWidth())
            PlayerCard(
                name = meName, white = !oppWhite, captured = missing(b, oppWhite),
                lead = (-oppLead).coerceAtLeast(0),
                active = !over && b.white != oppWhite, check = check,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { MoveStrip(g.sans) }
            if (!over) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { confirmResign = true }, shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f).height(50.dp),
                    ) { Text(stringResource(R.string.resign)) }
                    if (!g.local) {
                        FilledTonalButton(
                            onClick = vm::offerDraw, enabled = !g.drawPending,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.weight(1f).height(50.dp),
                        ) { Text(stringResource(R.string.offer_draw)) }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onHome, shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f).height(50.dp),
                    ) { Text(stringResource(R.string.back_home)) }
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
