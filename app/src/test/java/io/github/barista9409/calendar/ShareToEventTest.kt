package io.github.barista9409.calendar

import android.os.Looper
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.barista9409.calendar.ui.CalendarViewModel
import io.github.barista9409.calendar.ui.Sheet
import io.github.barista9409.calendar.ui.ShareChoiceDialog
import io.github.barista9409.calendar.ui.theme.CalendarTheme
import io.github.barista9409.calendar.util.SharedFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** ほかのアプリから共有されたファイルで、新しい予定を作る */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = CalendarApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareToEventTest {
    @get:Rule val rule = createComposeRule()
    private val app: CalendarApp = ApplicationProvider.getApplicationContext()

    /** テスト環境（Robolectric）では FileProvider が前のテストの保存場所を覚えたままになるので、毎回忘れさせる */
    @org.junit.Before fun clearFileProviderCache() {
        runCatching {
            val f = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            f.isAccessible = true
            (f.get(null) as MutableMap<*, *>).clear()
        }
    }

    private fun waitFor(cond: () -> Boolean) {
        repeat(50) { shadowOf(Looper.getMainLooper()).idle(); if (cond()) return; Thread.sleep(50) }
    }

    private fun sharedFile(name: String, body: String): android.net.Uri {
        val f = File(app.cacheDir, name).apply { writeText(body) }
        return android.net.Uri.fromFile(f)
    }

    @Test fun shareCreatesNewEventWithFiles() {
        val vm = CalendarViewModel(app)
        vm.startShare(listOf(sharedFile("プリント.pdf", "a"), sharedFile("地図.png", "b")), subject = "面談の案内", text = "持ち物：上履き")
        waitFor { vm.shared.value != null }
        val s = assertNotNull(vm.shared.value).let { vm.shared.value!! }
        assertEquals(listOf("プリント.pdf", "地図.png"), s.files.map { it.name })
        // 受け取ったファイルはアプリ専用の場所に写してある
        assertTrue(s.files.all { File(File(app.filesDir, SharedFiles.DIR), it.name).exists() })

        vm.shareToNewEvent()
        val edit = vm.sheet.value as Sheet.Edit
        assertEquals("面談の案内", edit.draft.title)
        assertEquals("持ち物：上履き", edit.draft.description)
        assertEquals(2, edit.draft.pendingFiles.size)
        assertNull(vm.shared.value)

        // 保存せずに閉じたら、写したファイルは消える
        vm.discardEdit()
        assertFalse(s.files.any { File(File(app.filesDir, SharedFiles.DIR), it.name).exists() })
    }

    @Test fun cancelDeletesCopies() {
        val vm = CalendarViewModel(app)
        vm.startShare(listOf(sharedFile("メモ.txt", "x")))
        waitFor { vm.shared.value != null }
        val name = vm.shared.value!!.files.single().name
        vm.cancelShare()
        assertNull(vm.shared.value)
        assertFalse(File(File(app.filesDir, SharedFiles.DIR), name).exists())
    }

    @Test fun fileNames() {
        assertEquals("a_b.pdf", SharedFiles.safeName("a/b.pdf", "application/pdf"))
        assertEquals("共有ファイル", SharedFiles.safeName("", null))
        val dir = File(app.filesDir, "t").apply { mkdirs() }
        File(dir, "x.jpg").writeText("1")
        assertEquals("x (2).jpg", SharedFiles.unique(dir, "x.jpg").name)
    }

    @Test fun choiceDialog() {
        var picked = ""
        val s = CalendarViewModel.Shared(listOf(io.github.barista9409.calendar.model.PendingFile("content://x/1", "プリント.pdf")), null, null)
        rule.setContent { CalendarTheme { ShareChoiceDialog(s, onNew = { picked = "new" }, onExisting = { picked = "existing" }, onCancel = { picked = "cancel" }) } }
        rule.onNodeWithText("・プリント.pdf").assertExists()
        rule.onNodeWithText("今ある予定に添付").assertExists()
        rule.onNodeWithText("新しい予定を作る").performClick()
        assertEquals("new", picked)
    }
}
