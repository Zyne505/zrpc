package io.github.zrpc.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class StartTimeTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun ms(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant().toEpochMilli()
    private val threePm = ms(28, 15)
    private val hour = 3_600_000L
    private val cfg = RpcConfig(name = "x", timestamps = true)

    @Test fun `picking 1pm at 3pm shows two hours elapsed right away`() {
        val start = StartTime.at(13, 0, now = threePm, zone = zone)
        val c = StartTime.apply(cfg, start, null, threePm)
        assertNull(StartTime.scheduled(c, threePm))
        val sent = ActivityBuilder.build(c, ResolvedImages(), null, threePm).timestamps!!
        assertEquals(2 * hour, threePm - sent.start!!)
    }

    @Test fun `picking 4_13pm at 3pm waits until then`() {
        val start = StartTime.at(16, 13, now = threePm, zone = zone)
        assertEquals(ms(28, 16, 13), start)
        val c = StartTime.apply(cfg, start, null, threePm)
        assertEquals(start, StartTime.scheduled(c, threePm))
        assertNull(StartTime.scheduled(c, start))
    }

    @Test fun `yesterday picks the day before`() {
        val oneAm = ms(28, 1)
        val start = StartTime.at(23, 0, yesterday = true, now = oneAm, zone = zone)
        assertEquals(2 * hour, oneAm - start)
        assertFalse(StartTime.isToday(start, oneAm, zone))
        assertTrue(StartTime.isToday(ms(28, 23), oneAm, zone))
    }

    @Test fun `countdown runs from when the presence appears`() {
        assertEquals(threePm + 600_000, StartTime.apply(cfg, ms(28, 13), 10, threePm).endMs)
        assertEquals(ms(28, 17) + 600_000, StartTime.apply(cfg, ms(28, 17), 10, threePm).endMs)
        assertEquals(threePm, StartTime.apply(cfg, null, 10, threePm).startMs)
    }

    @Test fun `timer switched off clears the start time`() {
        val c = StartTime.apply(cfg.copy(timestamps = false), ms(28, 17), 10, threePm)
        assertNull(c.startMs); assertNull(c.endMs); assertNull(StartTime.scheduled(c, threePm))
    }
}
