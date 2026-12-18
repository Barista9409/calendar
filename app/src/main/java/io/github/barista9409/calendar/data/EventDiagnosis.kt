package io.github.barista9409.calendar.data

import android.content.Context
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 「Google カレンダーには出るのに、このアプリに出ない」ときの調べもの。
 * スマホのカレンダーのデータ（予定そのもの・カレンダーの一覧）を、このアプリの表示条件をかけずにそのまま読む。
 */
object EventDiagnosis {
    /** スマホのデータにあるカレンダー（そのまま） */
    data class RawCalendar(
        val id: Long, val name: String, val account: String, val accountType: String,
        val syncEvents: Boolean, val visible: Boolean,
    )

    /** スマホのデータにある予定（そのまま） */
    data class RawEvent(
        val id: Long, val title: String, val calendarId: Long, val start: Long, val allDay: Boolean,
        val rrule: String?, val canceled: Boolean, val deleted: Boolean,
    )

    /** このアプリに出ない理由（出るはずなら null） */
    fun reason(e: RawEvent, cal: RawCalendar?, hiddenAccounts: Set<String>, hiddenCalendars: Set<Long>): String? = when {
        e.deleted -> "削除済み（Google への反映待ち）"
        e.canceled -> "取り消された予定"
        cal == null -> "カレンダーがスマホのデータに見つかりません"
        !cal.syncEvents -> "スマホに同期していないカレンダー（設定 →「アカウントとカレンダー」の「＋ ほかのカレンダーを追加」で追加できます）"
        cal.account in hiddenAccounts -> "このアプリで使わないアカウント（設定 →「アカウントとカレンダー」でオンにできます）"
        cal.id in hiddenCalendars -> "メニューでチェックを外したカレンダー"
        else -> null
    }

    fun calendars(context: Context): List<RawCalendar> = runCatching {
        val out = mutableListOf<RawCalendar>()
        context.contentResolver.query(Calendars.CONTENT_URI,
            arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE,
                Calendars.SYNC_EVENTS, Calendars.VISIBLE), null, null, Calendars.ACCOUNT_NAME)?.use { c ->
            while (c.moveToNext()) out += RawCalendar(c.getLong(0), c.getString(1) ?: "(名前なし)", c.getString(2).orEmpty(),
                c.getString(3).orEmpty(), c.getInt(4) == 1, c.getInt(5) == 1)
        }
        out
    }.getOrDefault(emptyList())

    /** 予定名で探す（削除済み・取り消しも含めて、最大 50 件） */
    fun search(context: Context, query: String): List<RawEvent> = runCatching {
        val out = mutableListOf<RawEvent>()
        context.contentResolver.query(Events.CONTENT_URI,
            arrayOf(Events._ID, Events.TITLE, Events.CALENDAR_ID, Events.DTSTART, Events.ALL_DAY, Events.RRULE, Events.STATUS, Events.DELETED),
            "${Events.TITLE} LIKE ?", arrayOf("%${query.trim()}%"), "${Events.DTSTART} DESC")?.use { c ->
            while (c.moveToNext() && out.size < 50) out += RawEvent(
                c.getLong(0), c.getString(1).orEmpty(), c.getLong(2), c.getLong(3), c.getInt(4) == 1, c.getString(5),
                !c.isNull(6) && c.getInt(6) == Events.STATUS_CANCELED, c.getInt(7) == 1)
        }
        out
    }.getOrDefault(emptyList())

    /** 予定の日時の表示 */
    fun whenText(e: RawEvent, zone: ZoneId = ZoneId.systemDefault()): String {
        val z = if (e.allDay) java.time.ZoneOffset.UTC else zone
        val t = Instant.ofEpochMilli(e.start).atZone(z)
        return t.format(DateTimeFormatter.ofPattern(if (e.allDay) "yyyy/M/d（終日）" else "yyyy/M/d H:mm")) +
            if (!e.rrule.isNullOrBlank()) "・繰り返し" else ""
    }
}
