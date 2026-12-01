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

    /** テスト用の小さなウェブサーバー（/file/… は PDF、/page はウェブページを返す） */
    private class TinyServer : AutoCloseable {
        private val socket = java.net.ServerSocket(0, 10, java.net.InetAddress.getByName("127.0.0.1"))
        val port get() = socket.localPort
        private val thread = Thread {
            while (!socket.isClosed) {
                val c = runCatching { socket.accept() }.getOrNull() ?: break
                c.use { conn ->
                    val line = conn.getInputStream().bufferedReader().readLine().orEmpty()
                    val path = line.split(" ").getOrNull(1).orEmpty()
                    val (type, body) = if (path.startsWith("/file/")) "application/pdf" to "%PDF-1.4 test" else "text/html; charset=utf-8" to "<html>news</html>"
                    val status = if (path.startsWith("/denied")) "403 Forbidden" else "200 OK"
                    val bytes = body.toByteArray()
                    conn.getOutputStream().apply {
                        write("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(bytes); flush()
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        override fun close() { socket.close() }
    }

    @Test fun linkToFileIsDownloadedAndAttached() {
        // 学校のアプリのように、件名＝ファイル名、本文＝期限つきのダウンロード用リンク、で共有されたとき
        TinyServer().use { srv ->
            val url = "http://127.0.0.1:${srv.port}/file/abc123.pdf?X-Amz-Expires=900&X-Amz-Signature=xyz"
            val vm = CalendarViewModel(app)
            vm.startShare(emptyList(), subject = "音楽集会延期通知.pdf", text = url)
            waitFor { vm.shared.value != null }
            val s = vm.shared.value!!
            assertEquals(listOf("音楽集会延期通知.pdf"), s.files.map { it.name })
            assertEquals("%PDF-1.4 test", File(File(app.filesDir, SharedFiles.DIR), "音楽集会延期通知.pdf").readText())
            vm.shareToNewEvent()
            val d = (vm.sheet.value as Sheet.Edit).draft
            assertEquals("音楽集会延期通知", d.title)       // 拡張子は外す
            assertEquals("", d.description)                // 使い捨てのリンクは説明に残さない
            assertEquals(1, d.pendingFiles.size)
            vm.discardEdit()
        }
    }

    @Test fun linkToWebPageStaysAsText() {
        TinyServer().use { srv ->
            val url = "http://127.0.0.1:${srv.port}/page"
            val vm = CalendarViewModel(app)
            vm.startShare(emptyList(), subject = "お知らせ", text = url)
            waitFor { vm.shared.value != null }
            val s = vm.shared.value!!
            assertTrue(s.files.isEmpty())
            assertEquals(url, s.text)
        }
    }

    @Test fun linkHelpers() {
        assertEquals("https://a.example/x.pdf?y=1", SharedFiles.linkOnly("  https://a.example/x.pdf?y=1 "))
        assertEquals("https://a.example/x", SharedFiles.linkOnly("見てね https://a.example/x"))
        assertNull(SharedFiles.linkOnly("明日の持ち物は上履きと体操服、それから水筒です。詳しくは https://a.example/x を見てください"))
        assertNull(SharedFiles.linkOnly("リンクなし"))
        assertEquals("音楽集会延期通知", SharedFiles.titleFrom("音楽集会延期通知.pdf"))
        assertEquals("ver.2 のお知らせ", SharedFiles.titleFrom("ver.2 のお知らせ"))
    }

    @Test fun expiredLinkIsExplained() {
        // 期限切れのリンク（発行 2026-12-01 08:42:48 UTC、15 分）は、ダウンロードせずに理由を出す
        val url = "https://x.example/a.pdf?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Date=20261201T084248Z&X-Amz-Expires=900&X-Amz-Signature=z"
        assertTrue(SharedFiles.expired(url, java.time.Instant.parse("2026-12-01T09:23:00Z")))
        assertFalse(SharedFiles.expired(url, java.time.Instant.parse("2026-12-01T08:50:00Z")))
        assertFalse(SharedFiles.expired("https://x.example/a.pdf", java.time.Instant.now()))
        val vm = CalendarViewModel(app)
        vm.startShare(emptyList(), subject = "音楽集会延期通知.pdf", text = url)
        waitFor { vm.shared.value != null }
        val s = vm.shared.value!!
        assertTrue(s.files.isEmpty())
        assertTrue(s.problem!!.contains("有効期限"))
        assertNull(s.text)   // 開けないリンクは説明に残さない
    }

    @Test fun deniedLinkIsExplained() {
        TinyServer().use { srv ->
            val vm = CalendarViewModel(app)
            vm.startShare(emptyList(), subject = "プリント.pdf", text = "http://127.0.0.1:${srv.port}/denied/a.pdf")
            waitFor { vm.shared.value != null }
            assertTrue(vm.shared.value!!.problem!!.contains("403"))
        }
    }

    @Test fun choiceDialogShowsProblem() {
        val s = CalendarViewModel.Shared(emptyList(), "音楽集会延期通知", null, problem = "リンクの有効期限が切れています")
        rule.setContent { CalendarTheme { ShareChoiceDialog(s, onNew = {}, onExisting = {}, onCancel = {}) } }
        rule.onNodeWithText("ファイルを受け取れませんでした：リンクの有効期限が切れています").assertExists()
    }
}
