package coffee.tracker

import coffee.tracker.work.delayUntilNext
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class ExportSchedulerTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(berlin)

    @Test fun laterToday() {
        assertEquals(Duration.ofHours(2), delayUntilNext(at("2026-06-10T21:30:00"), LocalTime.of(23, 30)))
    }

    @Test fun exactlyNowGoesToTomorrow() {
        assertEquals(Duration.ofHours(24), delayUntilNext(at("2026-06-10T00:30:00"), LocalTime.of(0, 30)))
    }

    @Test fun passedTimeGoesToTomorrow() {
        assertEquals(Duration.ofHours(23), delayUntilNext(at("2026-06-10T23:30:00"), LocalTime.of(22, 30)))
    }

    @Test fun springForwardDayIsShort() {
        // 2026-03-29: 02:00 -> 03:00 in Berlin; the day has 23 real hours.
        assertEquals(Duration.ofHours(23), delayUntilNext(at("2026-03-29T00:00:00"), LocalTime.of(0, 0)))
        assertEquals(Duration.ofHours(22), delayUntilNext(at("2026-03-29T01:00:00"), LocalTime.of(0, 0)))
    }

    @Test fun targetInSpringGapShiftsForward() {
        // 02:30 does not exist on 2026-03-29; resolves to 03:30 CEST, 2.5 real hours after midnight.
        assertEquals(Duration.ofMinutes(150), delayUntilNext(at("2026-03-29T00:00:00"), LocalTime.of(2, 30)))
    }

    @Test fun fallBackDayIsLong() {
        // 2026-10-25: 03:00 -> 02:00 in Berlin; the day has 25 real hours.
        assertEquals(Duration.ofHours(25), delayUntilNext(at("2026-10-25T00:00:00"), LocalTime.of(0, 0)))
        assertEquals(Duration.ofHours(24), delayUntilNext(at("2026-03-28T00:00:00"), LocalTime.of(0, 0)))
    }
}
