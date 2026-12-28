package io.github.zrpc.ui.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.zrpc.data.AppSettings
import io.github.zrpc.data.StartTime
import io.github.zrpc.discord.gateway.GatewayState
import io.github.zrpc.discord.model.Activity
import io.github.zrpc.discord.model.DiscordUser
import io.github.zrpc.log.CrashHandler
import io.github.zrpc.rpc.RpcMode
import io.github.zrpc.ui.LocalContainer
import io.github.zrpc.ui.Routes
import io.github.zrpc.ui.components.GatewayStatusDot
import io.github.zrpc.ui.components.InfoCard
import io.github.zrpc.ui.components.ZrpcScaffold
import io.github.zrpc.ui.components.PresencePreview
import io.github.zrpc.ui.components.ScreenColumn
import io.github.zrpc.ui.components.SectionHeader
import io.github.zrpc.ui.components.describe
import io.github.zrpc.ui.theme.accent
import kotlinx.coroutines.launch
import java.util.Date

fun RpcMode.icon(): ImageVector = when (this) {
    RpcMode.CUSTOM -> Icons.Filled.Brush
    RpcMode.APPS -> Icons.Filled.Apps
    RpcMode.MEDIA -> Icons.Filled.MusicNote
    RpcMode.CONSOLE -> Icons.Filled.SportsEsports
    RpcMode.EXPERIMENTAL -> Icons.Filled.Science
}

@Composable
fun rememberUser(): DiscordUser? {
    val container = LocalContainer.current
    val user by produceState<DiscordUser?>(initialValue = UserCache.user) {
        if (value == null) value = runCatching { container.api.me() }.getOrNull()?.also { UserCache.user = it }
    }
    return user
}

/** Tiny in-memory cache so screens don't refetch /users/@me. Cleared on logout. */
object UserCache { @Volatile var user: DiscordUser? = null }

@Composable
fun HomeScreen(settings: AppSettings, open: (String) -> Unit) {
    val container = LocalContainer.current
    val ctx = LocalContext.current
    val controller = container.controller
    val mode by controller.mode.collectAsState()
    val gw by controller.gateway.collectAsState()
    val activity by controller.activity.collectAsState()
    val scheduledFor by controller.scheduledFor.collectAsState()
    val scope = rememberCoroutineScope()
    val authFailed by controller.authFailed.collectAsState()
    val user = rememberUser()
    var crash by remember { mutableStateOf(CrashHandler.pending(ctx)) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    ZrpcScaffold(
        title = "Zrpc",
        actions = {
            IconButton(onClick = { open(Routes.LOGS) }) { Icon(Icons.Filled.Description, "Logs") }
            IconButton(onClick = { open(Routes.SETTINGS) }) { Icon(Icons.Filled.Settings, "Settings") }
            IconButton(onClick = { open(Routes.PROFILE) }) {
                AsyncImage(
                    model = user?.avatarUrl(64),
                    contentDescription = "Profile",
                    modifier = Modifier.size(32.dp).clip(CircleShape),
                )
            }
        },
    ) { padding ->
        ScreenColumn(padding) {
            if (settings.applicationId.isBlank()) {
                InfoCard(
                    Icons.Filled.Settings,
                    "Set an Application ID for images",
                    "Text-only presences work right away. To show images (URLs, app icons, album art) create a free " +
                        "application in the Discord Developer Portal and paste its ID in Settings.",
                    action = { FilledTonalButton(onClick = { open(Routes.SETTINGS) }) { Text("Open settings") } },
                )
            }

            NowCard(
                mode = mode,
                gateway = gw,
                scheduledFor = scheduledFor,
                user = user,
                activity = activity,
                onStop = controller::stop,
            )

            SectionHeader("Presence modes")
            val toggle: (RpcMode, Boolean) -> Unit = { m, on ->
                if (!on) controller.stop() else scope.launch {
                    // A start time picked on an earlier day would show a huge timer: start fresh instead.
                    val last = settings.lastCustom
                    if (m == RpcMode.CUSTOM && last.startMs?.let { StartTime.isToday(it) } == false) {
                        container.settings.setLastCustom(last.copy(startMs = null, endMs = null))
                    }
                    controller.start(m)
                }
            }
            ModeTile(RpcMode.CUSTOM, mode == RpcMode.CUSTOM, { open(Routes.mode(RpcMode.CUSTOM)) }, { toggle(RpcMode.CUSTOM, it) }, Modifier.fillMaxWidth())
            RpcMode.entries.filter { it != RpcMode.CUSTOM }.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { m ->
                        ModeTile(m, mode == m, { open(Routes.mode(m)) }, { toggle(m, it) }, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }

    if (authFailed) {
        AlertDialog(
            onDismissRequest = controller::acknowledgeAuthFailure,
            title = { Text("Logged out") },
            text = { Text("Discord rejected your token (it may have been reset by a password change). It has been erased from this device. Please log in again.") },
            confirmButton = { TextButton(onClick = controller::acknowledgeAuthFailure) { Text("OK") } },
        )
    }

    crash?.let { report ->
        AlertDialog(
            onDismissRequest = { CrashHandler.dismiss(ctx); crash = null },
            title = { Text("Zrpc crashed last time") },
            text = {
                Text(
                    report.take(1500),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                    ctx.startActivity(Intent.createChooser(send, "Share crash report (token-free)"))
                    CrashHandler.dismiss(ctx); crash = null
                }) { Text("Share") }
            },
            dismissButton = { TextButton(onClick = { CrashHandler.dismiss(ctx); crash = null }) { Text("Dismiss") } },
        )
    }
}

/** What Discord shows right now: the hero of the home screen. */
@Composable
private fun NowCard(
    mode: RpcMode?,
    gateway: GatewayState,
    scheduledFor: Long?,
    user: DiscordUser?,
    activity: Activity?,
    onStop: () -> Unit,
) {
    val accent = mode?.accent() ?: MaterialTheme.colorScheme.primary
    val glow by animateColorAsState(accent.copy(alpha = if (mode != null) 0.30f else 0.16f), label = "glow")
    val base = MaterialTheme.colorScheme.surfaceContainerLow
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(base)
            .background(Brush.linearGradient(listOf(glow, Color.Transparent)))
            .padding(18.dp)
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    mode?.title ?: "Hey, ${user?.displayName ?: "there"}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GatewayStatusDot(gateway)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (mode == null) "Nothing on your profile yet. Turn on a mode below." else gateway.describe(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (mode != null) FilledTonalButton(onClick = onStop) { Text("Stop") }
        }
        if (scheduledFor != null) {
            val ctx = LocalContext.current
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Schedule, null, tint = accent)
                Spacer(Modifier.width(10.dp))
                Text("Starts at ${ctx.timeText(scheduledFor)}", style = MaterialTheme.typography.titleMedium)
            }
        } else if (mode != null) {
            PresencePreview(activity = activity, user = user)
        }
    }
}

/** A mode in its own color. Tap to open it, flip the switch to run it. */
@Composable
private fun ModeTile(mode: RpcMode, running: Boolean, onOpen: () -> Unit, onToggle: (Boolean) -> Unit, modifier: Modifier) {
    val accent = mode.accent()
    val container by animateColorAsState(
        if (running) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerLow, label = "tile",
    )
    Surface(
        onClick = onOpen,
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = container,
        border = if (running) BorderStroke(1.dp, accent.copy(alpha = 0.6f)) else null,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(mode.icon(), null, tint = accent) }
                Spacer(Modifier.weight(1f))
                Switch(
                    checked = running,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(checkedTrackColor = accent, checkedThumbColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.semantics { contentDescription = mode.title },
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(mode.title, style = MaterialTheme.typography.titleMedium)
            Text(mode.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "5:00 PM" or "17:00", following the phone's clock setting. */
fun Context.timeText(ms: Long): String = DateFormat.getTimeFormat(this).format(Date(ms))
