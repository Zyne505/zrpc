package io.github.zrpc.rpc

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.PowerManager
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.github.zrpc.ZrpcApp
import io.github.zrpc.MainActivity
import io.github.zrpc.R
import io.github.zrpc.data.AppSettings
import io.github.zrpc.data.StartTime
import io.github.zrpc.discord.gateway.DiscordGateway
import io.github.zrpc.discord.gateway.GatewayClient
import io.github.zrpc.discord.gateway.GatewayState
import io.github.zrpc.discord.model.Activity
import io.github.zrpc.discord.model.Presence
import io.github.zrpc.log.AppLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Date

/**
 * Foreground service that owns the gateway connection while any RPC mode is
 * active. One mode at a time, like the original app.
 */
class RpcService : LifecycleService() {

    private val container by lazy { (application as ZrpcApp).container }
    private lateinit var gateway: DiscordGateway
    @Volatile private var latestSettings = AppSettings()
    private var modeJob: Job? = null
    private var mode: RpcMode? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    /** Last default network seen; only touched on the ConnectivityManager callback thread. */
    @Volatile private var lastNetwork: Network? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        gateway = DiscordGateway(
            client = container.gatewayClient,
            tokenProvider = { container.vault.get() },
            clientType = { GatewayClient.fromName(latestSettings.gatewayClient) },
            parentScope = lifecycleScope,
        )
        gateway.onAuthFailed = {
            AppLog.e(TAG, "Token rejected by Discord, wiping it from the vault")
            container.vault.wipe()
            container.controller.setAuthFailed()
            lifecycleScope.launch { stopEverything() }
        }
        lifecycleScope.launch {
            container.settings.settings.collect { latestSettings = it; applyWakeLock(it.wakeLock) }
        }
        // The wake lock has a timeout (lint-friendly); keep extending it so a
        // long session doesn't silently lose it after a few hours.
        lifecycleScope.launch {
            while (isActive) {
                delay(WAKE_LOCK_RENEW_MS)
                applyWakeLock(latestSettings.wakeLock)
            }
        }
        lifecycleScope.launch {
            gateway.state.collect {
                container.controller.setGateway(it)
                updateNotification()
            }
        }
        registerNetworkCallback()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }
        val requested = intent?.getStringExtra(EXTRA_MODE)?.let { runCatching { RpcMode.valueOf(it) }.getOrNull() }
            ?: mode ?: run { stopSelf(); return START_NOT_STICKY }

        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification(requested, gateway.state.value),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        )
        if (!container.vault.hasToken.value) {
            AppLog.w(TAG, "Not logged in")
            stopEverything()
            return START_NOT_STICKY
        }
        run(requested)
        return START_STICKY
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun run(newMode: RpcMode) {
        mode = newMode
        container.controller.setMode(newMode)
        // The settings collector may have run before `mode` was set, in which
        // case applyWakeLock() ignored it. Apply again now that we're active.
        applyWakeLock(latestSettings.wakeLock)
        logBatteryState()
        modeJob?.cancel()
        gateway.start()
        AppLog.i(TAG, "${newMode.title} started")

        val settings = container.settings.settings
        val composer = container.composer
        val activities: Flow<Activity?> = when (newMode) {
            RpcMode.CUSTOM -> settings.distinctUntilChanged { a, b -> a.lastCustom == b.lastCustom && a.applicationId == b.applicationId && a.allowImageUpload == b.allowImageUpload }
                .transformLatest { s ->
                    val at = StartTime.scheduled(s.lastCustom)
                    if (at == null) {
                        emit(composer.custom(s.lastCustom, s))
                    } else {
                        emit(null) // nothing shows until the picked time
                        // Upload pictures now so the presence appears on time.
                        val ready = composer.custom(s.lastCustom, s)
                        waitUntil(at)
                        emit(ready)
                    }
                }
            RpcMode.CONSOLE -> settings.distinctUntilChanged { a, b -> a.console == b.console && a.applicationId == b.applicationId }
                .mapLatest { composer.console(it.console, it) }
            RpcMode.APPS -> {
                val fg = if (container.appDetector.hasPermission()) container.appDetector.foreground() else flowOf(null)
                combine(fg, settings) { pkg, s -> pkg to s }
                    .distinctUntilChanged { a, b -> a.first == b.first && a.second.enabledApps == b.second.enabledApps && a.second.applicationId == b.second.applicationId }
                    .mapLatest { (pkg, s) -> composer.app(pkg, s) }
            }
            RpcMode.MEDIA -> combine(container.mediaWatcher.media(), settings, covers()) { m, s, c -> Triple(m, s, c) }
                .mapLatest { (m, s, c) -> composer.media(m, s, c.takeIf { it.artId == m?.artId }?.image) }
            RpcMode.EXPERIMENTAL -> {
                val fg = if (container.appDetector.hasPermission()) container.appDetector.foreground() else flowOf(null)
                combine(combine(fg, settings) { pkg, s -> pkg to s }, container.mediaWatcher.media(), covers()) { (pkg, s), m, c -> Triple(pkg to s, m, c) }
                    .mapLatest { (app, m, c) -> composer.experimental(app.first, m, app.second, c.takeIf { it.artId == m?.artId }?.image) }
            }
        }

        modeJob = lifecycleScope.launch {
            combine(activities, settings.map { it.status }.distinctUntilChanged()) { a, status -> a to status }
                .distinctUntilChanged { (a1, s1), (a2, s2) -> s1 == s2 && sameActivity(a1, a2) }
                .collect { (activity, status) ->
                    container.controller.setActivity(activity)
                    gateway.setPresence(Presence(activities = listOfNotNull(activity), status = status))
                    updateNotification()
                }
        }
    }

    /** Song timers are recomputed on every event and wobble a little; that alone isn't worth an update. */
    private fun sameActivity(a: Activity?, b: Activity?): Boolean {
        if (a == null || b == null) return a == b
        fun near(x: Long?, y: Long?) = if (x == null || y == null) x == y else kotlin.math.abs(x - y) < TIMER_WOBBLE_MS
        return a.copy(timestamps = null) == b.copy(timestamps = null) &&
            near(a.timestamps?.start, b.timestamps?.start) && near(a.timestamps?.end, b.timestamps?.end)
    }

    private class Cover(val artId: Int, val image: String?)

    /**
     * Album art as its own flow. The song title goes out right away and the cover
     * follows when Discord can load it. Play/pause/seek don't restart an upload;
     * a new cover does.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun covers(): Flow<Cover> = combine(container.mediaWatcher.media(), container.settings.settings) { m, s -> m to s }
        .distinctUntilChanged { (m1, s1), (m2, s2) ->
            m1?.artId == m2?.artId && s1.uploadAlbumArt == s2.uploadAlbumArt &&
                s1.allowImageUpload == s2.allowImageUpload && s1.applicationId == s2.applicationId
        }
        .transformLatest { (m, s) ->
            emit(Cover(m?.artId ?: 0, null))
            if (m?.art == null || !s.uploadAlbumArt || !s.allowImageUpload) return@transformLatest
            repeat(COVER_TRIES) { attempt ->
                if (attempt > 0) delay(COVER_RETRY_MS)
                val image = container.composer.cover(m, s)
                if (image != null) {
                    emit(Cover(m.artId, image))
                    return@transformLatest
                }
            }
        }

    /** Waits for a wall-clock time. The alarm wakes the CPU, the loop covers clock changes. */
    private suspend fun waitUntil(at: Long) {
        val alarms = getSystemService(AlarmManager::class.java)
        val fired = CompletableDeferred<Unit>()
        val listener = AlarmManager.OnAlarmListener { fired.complete(Unit) }
        container.controller.setScheduledFor(at)
        updateNotification()
        AppLog.i(TAG, "Presence scheduled for ${timeText(at)}")
        // Listener alarms need no exact-alarm permission.
        runCatching { alarms.setExact(AlarmManager.RTC_WAKEUP, at, "Zrpc:start", listener, null) }
        try {
            while (true) {
                val left = at - System.currentTimeMillis()
                if (left <= 0) break
                if (withTimeoutOrNull(left.coerceAtMost(SCHEDULE_CHECK_MS)) { fired.await() } != null) break
            }
            AppLog.i(TAG, "Scheduled time reached, showing the presence")
        } finally {
            alarms.cancel(listener)
            container.controller.setScheduledFor(null)
        }
    }

    private fun timeText(ms: Long): String = DateFormat.getTimeFormat(this).format(Date(ms))

    private fun stopEverything() {
        modeJob?.cancel()
        gateway.stop()
        mode = null
        container.controller.setMode(null)
        container.controller.setActivity(null)
        applyWakeLock(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        // Covers destruction that didn't go through stopEverything(); stop() is
        // idempotent and survives lifecycleScope being cancelled below.
        gateway.stop()
        netCallback?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        applyWakeLock(false)
        container.controller.setMode(null)
        container.controller.setGateway(GatewayState.Idle)
        super.onDestroy()
    }

    // ------------------------------------------------------------- helpers

    private fun registerNetworkCallback() {
        val cb = object : ConnectivityManager.NetworkCallback() {
            // Called once on registration and again whenever the *default*
            // network changes. A different Network object means the existing
            // socket is bound to a network we're leaving.
            override fun onAvailable(network: Network) {
                val previous = lastNetwork
                lastNetwork = network
                if (previous != null && previous != network) gateway.networkChanged() else gateway.nudge()
            }

            override fun onLost(network: Network) {
                if (network == lastNetwork) AppLog.w(TAG, "Default network lost")
            }
        }
        runCatching { getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(cb) }
            .onSuccess { netCallback = cb }
    }

    private fun applyWakeLock(on: Boolean) {
        if (on && mode != null) {
            val wl = wakeLock ?: getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Zrpc:gateway")
                .apply { setReferenceCounted(false) }
                .also { wakeLock = it; AppLog.i(TAG, "Wake lock on") }
            // Not reference-counted, so acquiring again just extends the timeout.
            wl.acquire(WAKE_LOCK_TIMEOUT_MS)
        } else if (wakeLock != null) {
            wakeLock?.takeIf { it.isHeld }?.release()
            wakeLock = null
            AppLog.i(TAG, "Wake lock off")
        }
    }

    /** Records the power state that most often explains heartbeats missed with the screen off. */
    private fun logBatteryState() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        val exempt = runCatching { pm.isIgnoringBatteryOptimizations(packageName) }.getOrDefault(false)
        AppLog.i(TAG, "Battery optimization exempt=$exempt, wake lock=${latestSettings.wakeLock}, power saver=${pm.isPowerSaveMode}")
        if (!exempt && !latestSettings.wakeLock) {
            AppLog.w(TAG, "With the screen off the CPU may sleep through heartbeats and Discord will drop the session. " +
                "Turn on the wake lock setting or allow Zrpc to run unrestricted in battery settings.")
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.notif_channel_name), NotificationManager.IMPORTANCE_LOW)
                .apply { description = getString(R.string.notif_channel_desc); setShowBadge(false) }
        )
    }

    private fun updateNotification() {
        val m = mode ?: return
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(m, gateway.state.value))
    }

    private fun buildNotification(m: RpcMode, state: GatewayState): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RpcService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val scheduled = container.controller.scheduledFor.value
        val status = if (scheduled != null) "Starts at ${timeText(scheduled)}" else when (state) {
            is GatewayState.Connected -> container.controller.activity.value?.name?.let { "Showing: $it" } ?: "Connected"
            GatewayState.Connecting -> "Connecting…"
            is GatewayState.Reconnecting -> "Reconnecting…"
            is GatewayState.Failed -> state.reason
            GatewayState.Idle -> "Starting…"
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(m.title)
            .setContentText(status)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, getString(R.string.notif_stop), stop)
            .build()
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val ACTION_STOP = "io.github.zrpc.STOP"
        private const val CHANNEL = "rpc"
        private const val NOTIF_ID = 42
        private const val TAG = "RpcService"
        private const val COVER_TRIES = 4
        private const val COVER_RETRY_MS = 6_000L
        private const val TIMER_WOBBLE_MS = 2_000L
        private const val SCHEDULE_CHECK_MS = 15_000L
        private const val WAKE_LOCK_TIMEOUT_MS = 6 * 60 * 60 * 1000L
        private const val WAKE_LOCK_RENEW_MS = 60 * 60 * 1000L
    }
}
