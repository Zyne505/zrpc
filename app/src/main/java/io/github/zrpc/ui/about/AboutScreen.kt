package io.github.zrpc.ui.about

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.zrpc.BuildConfig
import io.github.zrpc.ui.components.InfoCard
import io.github.zrpc.ui.components.ScreenColumn
import io.github.zrpc.ui.components.SectionCard
import io.github.zrpc.ui.components.ZrpcMark
import io.github.zrpc.ui.components.ZrpcScaffold

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    fun open(url: String) = ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    ZrpcScaffold(title = "About", onBack = onBack) { padding ->
        ScreenColumn(padding) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ZrpcMark(96.dp)
                Spacer(Modifier.height(16.dp))
                Text("Zrpc", style = MaterialTheme.typography.headlineLarge)
                Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text(
                    "A custom Discord Rich Presence app for Android, built around protecting your token.",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }

            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape).background(
                            Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))
                        ),
                        contentAlignment = Alignment.Center,
                    ) { Text("Z", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimary) }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Built by Zyne505", style = MaterialTheme.typography.titleLarge)
                        Text("Junior Kotlin developer", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { open("https://github.com/Zyne505") }) { Text("GitHub profile") }
                    TextButton(onClick = { open("https://github.com/Zyne505/zrpc") }) { Text("Source code") }
                }
            }

            InfoCard(
                Icons.Filled.Shield, "Security model",
                "Token encrypted with a hardware-backed Keystore key · sent only to Discord (enforced by a host allowlist, " +
                    "no redirects) · user-installed CAs not trusted · never logged, backed up or included in crash reports · " +
                    "login session wiped after sign-in · biometric gate for reveal/copy · optional app lock and FLAG_SECURE.",
            )
            InfoCard(
                Icons.Filled.Gavel, "Disclaimer",
                "Not affiliated with Discord. Using a user token on the gateway goes against Discord's Terms of Service. " +
                    "Use at your own risk. Licensed under GPL-3.0. Outfit font under the SIL Open Font License.",
                container = MaterialTheme.colorScheme.surfaceContainerLow,
                content = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
