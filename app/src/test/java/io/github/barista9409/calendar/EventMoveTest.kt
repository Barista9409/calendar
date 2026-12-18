package io.github.barista9409.calendar

import io.github.barista9409.calendar.data.EventMove
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 予定のカレンダーを移したとき、Google に届く形で保存するか */
class EventMoveTest {
    @Test fun movingSyncedEventRecreatesIt() {
        // Google にある予定を別のカレンダーへ：作り直す（カレンダーの欄を書き換えるだけだと、スマホから消えて Google は元のまま）
        assertTrue(EventMove.needsRecreate(recurring = false, currentCalendar = 1, newCalendar = 2, onGoogle = true))
        // 同じカレンダーのまま・まだ Google に無い予定・繰り返し・保存先なしは作り直さない
        assertFalse(EventMove.needsRecreate(recurring = false, currentCalendar = 1, newCalendar = 1, onGoogle = true))
        assertFalse(EventMove.needsRecreate(recurring = false, currentCalendar = 1, newCalendar = 2, onGoogle = false))
        assertFalse(EventMove.needsRecreate(recurring = true, currentCalendar = 1, newCalendar = 2, onGoogle = true))
        assertFalse(EventMove.needsRecreate(recurring = false, currentCalendar = 1, newCalendar = null, onGoogle = true))
    }
}
