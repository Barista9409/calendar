package io.github.barista9409.calendar

import android.app.job.JobScheduler
import android.content.Context
import android.os.Parcel
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.test.core.app.ApplicationProvider
import io.github.barista9409.calendar.model.EventInstance
import io.github.barista9409.calendar.widget.DayWidget
import io.github.barista9409.calendar.widget.WidgetClock
import io.github.barista9409.calendar.widget.WidgetData
import io.github.barista9409.calendar.widget.WidgetRefreshJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** 日ウィジェットが古いまま残らないこと（予定が多い・予定が終わった・アプリが閉じているときの変更） */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = CalendarApp::class)
class DayWidgetTest {
    private val app: CalendarApp = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.of("Asia/Tokyo")
    private val today = LocalDate.of(2026, 11, 16)
    private fun at(day: LocalDate, hour: Int, min: Int = 0) = day.atTime(LocalTime.of(hour, min)).atZone(zone).toInstant().toEpochMilli()
    private fun event(id: Long, day: LocalDate, hour: Int) = EventInstance(
        id, id, 1, "会議その$id", at(day, hour), at(day, hour, 30), false, 0xFFAD1457.toInt(), null, null, null, null, null)

    /** 1 日 [perDay] 件が 30 日続く */
    private fun busy(perDay: Int) = (0 until 30).associate { d ->
        val day = today.plusDays(d.toLong())
        day to (0 until perDay).map { event(d * 100L + it, day, 8 + it) }
    }

    private fun bytes(days: List<Pair<LocalDate, List<EventInstance>>>): Int {
        val w = object : GlanceAppWidget() {
            override suspend fun provideGlance(context: Context, id: GlanceId) =
                provideContent { DayWidget().DayContent(days, today, zone, false) }
        }
        val rv = runBlocking { w.compose(app, size = DpSize(300.dp, 400.dp)) }
        val p = Parcel.obtain()
        try { rv.writeToParcel(p, 0); return p.dataSize() } finally { p.recycle() }
    }

    @Test fun busyWidgetFitsInOneTransaction() {
        // 縦向きと横向きの 2 組を送っても、1 回で渡せる大きさ（1MB）の半分に収まる
        val size = bytes(WidgetData.upcomingDays(busy(12), today, at(today, 0)))
        assertTrue("大きさ $size", size > 50_000 && size * 2 < 512_000)
    }

    @Test fun busyCalendarIsCut() {
        val days = WidgetData.upcomingDays(busy(12), today, at(today, 0))
        // 上限を超えず、載せた日の予定は 1 件も抜けない
        assertTrue(days.sumOf { it.second.size } <= WidgetData.MAX_EVENTS)
        assertEquals(List(6) { 12 }, days.map { it.second.size })
        assertEquals(today, days.first().first)
    }

    @Test fun sparseCalendarShowsWholeMonth() {
        assertEquals(30, WidgetData.upcomingDays(busy(1), today, at(today, 0)).size)
    }

    @Test fun finishedEventsDisappear() {
        // 8:00〜8:30 と 9:00〜9:30 が終わった 9:30
        val days = WidgetData.upcomingDays(busy(3), today, at(today, 9, 30))
        assertEquals(listOf(at(today, 10)), days.first().second.map { it.begin })
    }

    @Test fun redrawsWhenNextEventEndsOrDayChanges() {
        val events = busy(3).getValue(today)
        assertEquals(at(today, 9, 30), WidgetClock.nextChange(events, today, at(today, 8, 45), zone))
        assertEquals(at(today.plusDays(1), 0), WidgetClock.nextChange(events, today, at(today, 12), zone))
    }

    @Test fun startingAppDoesNotReplaceRefreshJob() {
        // 変更で動くジョブがアプリを起こしたとき、起動処理が予約し直すと、そのジョブが取り消される
        val js = app.getSystemService(JobScheduler::class.java)
        val before = js.getPendingJob(4242)
        assertTrue("起動時に予約される", before != null)
        WidgetRefreshJob.ensure(app)
        assertSame(before, js.getPendingJob(4242))
    }
}
