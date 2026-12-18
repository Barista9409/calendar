package io.github.barista9409.calendar

import io.github.barista9409.calendar.data.CalendarAutoSync
import org.junit.Assert.assertEquals
import org.junit.Test

/** Google にあるのにスマホに同期されていないカレンダーを、自動で同期するか */
class CalendarAutoSyncTest {
    private val my = Triple(1L, "マイカレンダー", "me@example.com")
    private val other = Triple(2L, "わが家", "other@example.com")

    @Test fun unsyncedCalendarsAreSyncedOnce() {
        // 使うアカウントの同期されていないカレンダーは自動で同期する
        assertEquals(listOf(my, other), CalendarAutoSync.pick(listOf(my, other), emptySet(), emptySet()))
        // 「このアプリで使わない」アカウントのものは触らない
        assertEquals(listOf(my), CalendarAutoSync.pick(listOf(my, other), setOf("other@example.com"), emptySet()))
        // 一度オンにしたものは、ほかでオフにされても、もう一度はオンにしない
        assertEquals(listOf(other), CalendarAutoSync.pick(listOf(my, other), emptySet(), setOf(1L)))
    }
}
