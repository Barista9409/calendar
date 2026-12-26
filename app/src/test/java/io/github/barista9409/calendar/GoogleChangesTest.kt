package io.github.barista9409.calendar

import android.content.ContentResolver
import android.os.Looper
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import io.github.barista9409.calendar.data.SyncProgress
import io.github.barista9409.calendar.model.EventInstance
import io.github.barista9409.calendar.ui.CalendarViewModel
import io.github.barista9409.calendar.ui.OpenEvent
import io.github.barista9409.calendar.ui.calendars.CalendarsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/** Google カレンダーで直した予定が、このアプリに届いて表示されるか */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = CalendarApp::class)
class GoogleChangesTest {
    private val app: CalendarApp = ApplicationProvider.getApplicationContext()

    private fun event(begin: Long = 1_000L, title: String = "会議", rrule: String? = null, eventId: Long = 7L, instanceId: Long = 1L) =
        EventInstance(instanceId, eventId, 1L, title, begin, begin + 100, false, 0, null, null, rrule, null, null)

    /** 頼んだ同期が「送るだけ」になっていないこと */
    private fun assertPulls(request: () -> Unit) {
        ShadowContentResolver.reset()
        request()
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idle()
            if (ShadowContentResolver.getStatus(null, CalendarContract.AUTHORITY) == null) Thread.sleep(100)
        }
        val st = ShadowContentResolver.getStatus(null, CalendarContract.AUTHORITY)
        assertNotNull("同期を頼んでいない", st)
        assertFalse("送るだけの依頼になっている", st.syncExtras.getBoolean(ContentResolver.SYNC_EXTRAS_UPLOAD))
        assertTrue(st.syncExtras.getBoolean(ContentResolver.SYNC_EXTRAS_MANUAL))
    }

    @Test fun syncNowReceivesGoogleChanges() {
        val vm = CalendarViewModel(app)
        assertPulls { vm.syncNow() }
        val screen = CalendarsViewModel(app)
        assertPulls { screen.syncNow() }
    }

    @Test fun openingTheAppPullsUnlessJustRequested() {
        val now = 10_000_000L
        assertTrue(SyncProgress.needsPull(listOf(0L), now))
        // Google カレンダーで直して 1 分で戻ってきたときも取りに行く（前は 5 分間は頼まなかった）
        assertTrue(SyncProgress.needsPull(listOf(now - 60_000), now))
        assertFalse(SyncProgress.needsPull(listOf(now - 5_000), now))
        // 1 つでも頼んでいないアカウントがあれば取りに行く。時計が戻っても止まらない
        assertTrue(SyncProgress.needsPull(listOf(now - 5_000, now - 60_000), now))
        assertTrue(SyncProgress.needsPull(listOf(now + 60_000), now))
        assertFalse(SyncProgress.needsPull(emptyList(), now))
    }

    @Test fun openEventShowsNewContent() {
        val shown = event()
        // 名前が変わった・日時が変わった（回の番号は同期で振り直される）
        assertEquals("打ち合わせ", OpenEvent.fresh(shown, listOf(event(title = "打ち合わせ", instanceId = 9L)))?.title)
        assertEquals(5_000L, OpenEvent.fresh(shown, listOf(event(begin = 5_000L)))?.begin)
        // 変わっていない・見つからない
        assertNull(OpenEvent.fresh(shown, listOf(shown)))
        assertNull(OpenEvent.fresh(shown, listOf(event(eventId = 8L))))
        // 繰り返しは別の回に入れ替えない
        val rule = "FREQ=WEEKLY"
        assertNull(OpenEvent.fresh(event(rrule = rule), listOf(event(begin = 9_000L, rrule = rule))))
    }
}
