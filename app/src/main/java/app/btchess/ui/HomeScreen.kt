package app.btchess.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.LocalConfiguration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import app.btchess.R

@Composable
fun LanguageSwitch(modifier: Modifier = Modifier) {
    val current = LocalConfiguration.current.locales[0].language
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Panel)
            .border(1.dp, Gold.copy(alpha = 0.3f), RoundedCornerShape(50))
            .padding(3.dp),
    ) {
        listOf("fa" to "\u0641\u0627\u0631\u0633\u06CC", "en" to "English").forEach { (tag, label) ->
            val on = current == tag
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Gold else Color.Transparent)
                    .clickable(enabled = !on) {
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                    }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    label,
                    color = if (on) Color(0xFF0B1F1A) else Muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun OptionRow(
    label: String,
    items: List<Pair<String, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Column {
        Text(label, color = Muted, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEachIndexed { i, (glyph, text) ->
                val on = i == selected
                val bg by animateColorAsState(if (on) Gold.copy(alpha = 0.18f) else Navy.copy(alpha = 0.6f), tween(200), label = "bg")
                val br by animateColorAsState(if (on) Gold.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.07f), tween(200), label = "br")
                val src = remember { MutableInteractionSource() }
                Column(
                    Modifier
                        .weight(1f)
                        .pressScale(src)
                        .clip(RoundedCornerShape(18.dp))
                        .background(bg)
                        .border(1.dp, br, RoundedCornerShape(18.dp))
                        .clickable(interactionSource = src, indication = null) { onSelect(i) }
                        .padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (glyph.isNotEmpty()) Text(glyph, fontSize = 18.sp, color = if (on) Gold else Muted, fontFamily = FontFamily.Default)
                    Text(
                        text,
                        fontSize = 12.sp,
                        color = if (on) Ink else Muted,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    name: String,
    color: Int,
    minutes: Int,
    inc: Int,
    onColor: (Int) -> Unit,
    onTime: (Int, Int) -> Unit,
    onName: (String) -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onLocal: () -> Unit,
    onHistory: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        AppBackdrop(animated = true)
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { LanguageSwitch() }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.enter(0)) { Logo(76) }
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = Ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.enter(1),
            )
            Spacer(Modifier.height(8.dp))
            GoldDivider(Modifier.enter(2))
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .enter(3)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(32.dp))
                    .background(Panel.copy(alpha = 0.72f))
                    .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(32.dp))
                    .hairline(32.dp)
                    .padding(16.dp),
            ) {
            OutlinedTextField(
                value = name,
                onValueChange = onName,
                label = { Text(stringResource(R.string.your_name)) },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Muted),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            OptionRow(
                label = stringResource(R.string.color_label),
                items = listOf(
                    "\u2654" to stringResource(R.string.color_white),
                    "\u21C4" to stringResource(R.string.color_random),
                    "\u265A" to stringResource(R.string.color_black),
                ),
                selected = when (color) { 0 -> 0; 2 -> 1; else -> 2 },
                onSelect = { onColor(when (it) { 0 -> 0; 1 -> 2; else -> 1 }) },
            )
            Spacer(Modifier.height(10.dp))
            val times = listOf(0 to 0, 1 to 0, 3 to 0, 3 to 2, 5 to 0, 10 to 0, 10 to 5)
            OptionRow(
                label = stringResource(R.string.time_label),
                items = times.map { (m, i) -> "" to (if (m == 0) "\u221E" else if (i == 0) "$m" else "$m+$i") },
                selected = times.indexOf(minutes to inc).coerceAtLeast(0),
                onSelect = { onTime(times[it].first, times[it].second) },
            )
            Spacer(Modifier.height(14.dp))
            val createSrc = remember { MutableInteractionSource() }
            val joinSrc = remember { MutableInteractionSource() }
            Button(
                onClick = onCreate,
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(26.dp),
                interactionSource = createSrc,
                modifier = Modifier.fillMaxWidth().height(58.dp).pressScale(createSrc),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.create_game), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text(stringResource(R.string.create_sub), fontSize = 11.sp, modifier = Modifier.graphicsLayer { alpha = 0.75f })
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onJoin,
                border = androidx.compose.foundation.BorderStroke(1.dp, Teal.copy(alpha = 0.7f)),
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(26.dp),
                interactionSource = joinSrc,
                modifier = Modifier.fillMaxWidth().height(54.dp).pressScale(joinSrc),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.join_game), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(stringResource(R.string.join_sub), fontSize = 11.sp, modifier = Modifier.graphicsLayer { alpha = 0.7f })
                }
            }
            }
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onLocal, modifier = Modifier.enter(4)) { Text(stringResource(R.string.local_play)) }
                TextButton(onClick = onHistory, modifier = Modifier.enter(4)) { Text(stringResource(R.string.history_btn)) }
            }
        }
    }
}
