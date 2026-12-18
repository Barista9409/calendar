package io.github.barista9409.calendar

import io.github.barista9409.calendar.data.EventDiagnosis
import io.github.barista9409.calendar.data.EventDiagnosis.RawCalendar
import io.github.barista9409.calendar.data.EventDiagnosis.RawEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 予定が出ない理由の判定 */
class EventDiagnosisTest {
    private val cal = RawCalendar(7, "わが家", "me@example.com", "com.google", syncEvents = true, visible = true)
    private val ev = RawEvent(1, "習い事", 7, 0L, false, null, canceled = false, deleted = false)

    @Test fun reasons() {
        assertNull(EventDiagnosis.reason(ev, cal, emptySet(), emptySet()))
        assertTrue(EventDiagnosis.reason(ev.copy(deleted = true), cal, emptySet(), emptySet())!!.contains("削除"))
        assertTrue(EventDiagnosis.reason(ev.copy(canceled = true), cal, emptySet(), emptySet())!!.contains("取り消"))
        assertTrue(EventDiagnosis.reason(ev, null, emptySet(), emptySet())!!.contains("見つかりません"))
        assertTrue(EventDiagnosis.reason(ev, cal.copy(syncEvents = false), emptySet(), emptySet())!!.contains("同期していない"))
        assertTrue(EventDiagnosis.reason(ev, cal, setOf("me@example.com"), emptySet())!!.contains("使わないアカウント"))
        assertTrue(EventDiagnosis.reason(ev, cal, emptySet(), setOf(7L))!!.contains("チェックを外した"))
    }

    @Test fun whenText() {
        val utc = java.time.ZoneOffset.UTC
        val t = java.time.ZonedDateTime.of(2026, 12, 18, 18, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals("2026/12/18 18:00", EventDiagnosis.whenText(ev.copy(start = t), utc))
        assertEquals("2026/12/18（終日）・繰り返し", EventDiagnosis.whenText(ev.copy(start = java.time.LocalDate.of(2026, 12, 18)
            .atStartOfDay(utc).toInstant().toEpochMilli(), allDay = true, rrule = "FREQ=WEEKLY"), utc))
    }
}
