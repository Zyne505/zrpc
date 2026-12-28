package io.github.zrpc.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * "Start from" for Custom RPC. A time that already passed makes the timer count
 * from it (pick 1 PM at 3 PM -> 2 hours elapsed). A time still ahead makes the
 * presence wait and appear at that time.
 */
object StartTime {
    fun at(
        hour: Int,
        minute: Int,
        yesterday: Boolean = false,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = day(now, zone).minusDays(if (yesterday) 1 else 0)
        .atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    fun isToday(ms: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Boolean =
        day(ms, zone) == day(now, zone)

    /** Puts the picked start and the optional countdown into the config that gets saved and sent. */
    fun apply(cfg: RpcConfig, startAt: Long?, countdownMinutes: Long?, now: Long = System.currentTimeMillis()): RpcConfig {
        if (!cfg.timestamps) return cfg.copy(startMs = null, endMs = null)
        val minutes = countdownMinutes?.takeIf { it > 0 } ?: return cfg.copy(startMs = startAt, endMs = null)
        val start = startAt ?: now
        // A countdown runs from when the presence appears, not from a start in the past.
        return cfg.copy(startMs = start, endMs = maxOf(start, now) + minutes * 60_000)
    }

    /** The time to wait for, or null when the presence should show right away. */
    fun scheduled(cfg: RpcConfig, now: Long = System.currentTimeMillis()): Long? =
        cfg.startMs?.takeIf { cfg.timestamps && it > now }

    private fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
}
