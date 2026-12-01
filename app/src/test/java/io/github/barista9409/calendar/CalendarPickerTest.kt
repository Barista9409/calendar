package io.github.barista9409.calendar

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.barista9409.calendar.model.CalendarInfo
import io.github.barista9409.calendar.model.EventDraft
import io.github.barista9409.calendar.model.pickableCalendars
import io.github.barista9409.calendar.ui.edit.EventEditScreen
import io.github.barista9409.calendar.ui.theme.CalendarTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 予定の入力画面で選べるカレンダー（メニューで非表示にしたものは出さない） */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = CalendarApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CalendarPickerTest {
    @get:Rule val rule = createComposeRule()

    /** テスト環境（Robolectric）では FileProvider が前のテストの保存場所を覚えたままになるので、毎回忘れさせる */
    @org.junit.Before fun clearFileProviderCache() {
        runCatching {
            val f = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            f.isAccessible = true
            (f.get(null) as MutableMap<*, *>).clear()
        }
    }

    private fun cal(id: Long, name: String) = CalendarInfo(id, name, "me@example.com", "com.google", 0xFF3157D5.toInt(),
        android.provider.CalendarContract.Calendars.CAL_ACCESS_OWNER, id == 1L, "me@example.com", "c$id")

    private val all = listOf(cal(1, "わが家"), cal(2, "習い事"), cal(3, "会議"))

    @Test fun hiddenCalendarsAreNotPickable() {
        assertEquals(listOf("わが家", "会議"), pickableCalendars(all, hidden = setOf(2L), currentId = 1L).map { it.name })
        // いまの予定が入っているカレンダーは、非表示でも残す
        assertEquals(listOf("わが家", "習い事", "会議"), pickableCalendars(all, hidden = setOf(2L), currentId = 2L).map { it.name })
    }

    @Test fun pickerListShowsOnlyVisible() {
        val draft = EventDraft(calendarId = 1L, start = java.time.LocalDateTime.of(2026, 11, 20, 10, 0), end = java.time.LocalDateTime.of(2026, 11, 20, 11, 0))
        rule.setContent {
            CalendarTheme {
                EventEditScreen(draft, pickableCalendars(all, setOf(2L), draft.calendarId), loadColors = { emptyList() },
                    onChange = {}, onSave = {}, onClose = {})
            }
        }
        rule.onNodeWithText("わが家").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("会議").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodesWithText("習い事").fetchSemanticsNodes().isEmpty())
    }

    @Test fun editorHasTakePhoto() {
        val draft = EventDraft(calendarId = 1L, start = java.time.LocalDateTime.of(2026, 11, 20, 10, 0), end = java.time.LocalDateTime.of(2026, 11, 20, 11, 0))
        rule.setContent {
            CalendarTheme { EventEditScreen(draft, all, loadColors = { emptyList() }, onChange = {}, onSave = {}, onClose = {}) }
        }
        rule.onNodeWithText("ファイルを添付").assertExists()
        rule.onNodeWithText("写真を撮って添付").assertExists()
    }

    @Test fun photoFileName() {
        assertEquals("写真_20261127_153012.jpg",
            io.github.barista9409.calendar.util.CameraCapture.fileName(java.time.LocalDateTime.of(2026, 11, 27, 15, 30, 12)))
        // ドライブでは「予定の日付_予定名_写真_…」になる
        assertEquals("2026-12-24_面談_写真_20261127_153012.jpg", io.github.barista9409.calendar.google.AttachmentService.fileName(
            java.time.LocalDate.of(2026, 12, 24), "面談", "写真_20261127_153012.jpg"))
    }

    @Test fun photoUriIsOursAndDeletable() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<CalendarApp>()
        val uri = io.github.barista9409.calendar.util.CameraCapture.newPhotoUri(ctx)
        assertTrue(io.github.barista9409.calendar.util.CameraCapture.isOurs(ctx, uri))
        val f = java.io.File(java.io.File(ctx.filesDir, "attachments/camera"), uri.lastPathSegment!!)
        f.writeText("x"); assertTrue(f.exists())
        io.github.barista9409.calendar.util.CameraCapture.delete(ctx, uri)
        org.junit.Assert.assertFalse(f.exists())
    }

    @Test fun eventDetailHasTakePhoto() {
        var camera = 0
        rule.setContent {
            CalendarTheme {
                io.github.barista9409.calendar.ui.sheet.AttachmentsSection(
                    io.github.barista9409.calendar.ui.AttachState.Ready(emptyList(), true, true, "me@example.com"),
                    uploading = null, isRecurring = false, onPick = {}, onCamera = { camera++ },
                    onOpen = {}, onRemove = {}, onLink = {})
            }
        }
        rule.onNodeWithText("ファイルを添付").assertExists()
        rule.onNodeWithText("写真を撮る").performClick()
        assertEquals(1, camera)
    }
}
