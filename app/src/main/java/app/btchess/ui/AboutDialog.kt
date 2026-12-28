package app.btchess.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btchess.R

private const val SOURCE_URL = "https://github.com/Gtrezabrm/Bluetoothchess"

private fun appVersion(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

/** First line of a shared diagnostic report, so a bug can be matched to a build and a phone. */
internal fun reportHeader(context: Context): String =
    "BluetoothChess ${appVersion(context)} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | " +
        "${Build.MANUFACTURER} ${Build.MODEL}"

/** Version, privacy promise and licences. */
@Composable
internal fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_name)) },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                Text(stringResource(R.string.about_version, appVersion(context)), color = Gold)
                Text(stringResource(R.string.about_privacy))
                Text(stringResource(R.string.about_licenses), color = Muted, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        dismissButton = {
            // a phone with no browser must not crash on the link
            TextButton(onClick = { runCatching { links.openUri(SOURCE_URL) } }) {
                Text(stringResource(R.string.about_source))
            }
        },
    )
}
