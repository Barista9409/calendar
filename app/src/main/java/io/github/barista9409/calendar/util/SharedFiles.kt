package io.github.barista9409.calendar.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import io.github.barista9409.calendar.model.PendingFile
import java.io.File

/**
 * ほかのアプリから共有されたファイルを、アプリ専用の場所に写しておく。
 * 共有で受け取った読み取りの許可は一時的なので、予定を保存してアップロードするまでの間に切れないようにする。
 * 添付が終わったら（CameraCapture.delete と同じく）消す。
 */
object SharedFiles {
    const val DIR = "attachments/shared"

    /** ファイル名に使えない文字を「_」に。拡張子が無ければ、種類から足す */
    fun safeName(raw: String?, mime: String?): String {
        var n = (raw ?: "").replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), "_").trim().take(100)
        if (n.isBlank()) n = "共有ファイル"
        if (!n.contains('.') && mime != null) {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { n += ".$it" }
        }
        return n
    }

    /** 同じ名前があれば「名前 (2).拡張子」にする */
    fun unique(dir: File, name: String): File {
        var f = File(dir, name)
        var i = 2
        while (f.exists()) {
            val dot = name.lastIndexOf('.')
            val base = if (dot > 0) name.substring(0, dot) else name
            val ext = if (dot > 0) name.substring(dot) else ""
            f = File(dir, "$base ($i)$ext"); i++
        }
        return f
    }

    /**
     * 共有の本文がリンク 1 つだけなら、そのリンク（ほかの文字がほとんど無いとき）。
     * 学校や会社のアプリには、ファイルそのものではなく、ファイル名（件名）とダウンロード用のリンク（本文）を共有するものがある。
     */
    fun linkOnly(text: String?): String? {
        val t = text?.trim().orEmpty()
        val m = Regex("https?://\\S+").find(t) ?: return null
        val rest = t.removeRange(m.range).trim()
        return if (rest.length <= 20) m.value else null
    }

    /** ファイル名らしい件名（拡張子つき）か */
    fun looksLikeFileName(s: String?): Boolean =
        s != null && Regex("(?i)\\.(pdf|jpe?g|png|gif|heic|webp|docx?|xlsx?|pptx?|txt|csv|zip)$").containsMatchIn(s.trim())

    /** 予定名：ファイル名なら拡張子を外す（「音楽集会延期通知.pdf」→「音楽集会延期通知」） */
    fun titleFrom(subject: String?): String {
        val s = subject?.trim().orEmpty()
        return if (looksLikeFileName(s)) s.substringBeforeLast('.') else s
    }

    /** ダウンロードの結果：file（ファイルだった）／webPage（ウェブページだった）／error（受け取れなかった理由） */
    data class Download(val file: PendingFile? = null, val webPage: Boolean = false, val error: String? = null)

    /**
     * 期限つきのリンク（Amazon S3 の署名つき URL：X-Amz-Date と X-Amz-Expires）が切れているか。
     * 学校の連絡アプリなどはこの形のリンクを共有し、15 分ほどで切れる。
     */
    fun expired(url: String, now: java.time.Instant = java.time.Instant.now()): Boolean {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        val q = u.rawQuery.orEmpty().split('&').mapNotNull { p ->
            val i = p.indexOf('='); if (i <= 0) null else p.substring(0, i).lowercase() to p.substring(i + 1)
        }.toMap()
        val date = q["x-amz-date"] ?: return false
        val secs = q["x-amz-expires"]?.toLongOrNull() ?: return false
        val issued = runCatching {
            java.time.LocalDateTime.parse(date, java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'"))
                .toInstant(java.time.ZoneOffset.UTC)
        }.getOrNull() ?: return false
        return now.isAfter(issued.plusSeconds(secs))
    }

    /**
     * リンク先がファイルならダウンロードして写す。
     * こうしたリンクは数分で切れることが多いので、共有を受け取ったらすぐに呼ぶ。
     */
    fun download(context: Context, url: String, nameHint: String?, maxBytes: Long = 50L * 1024 * 1024): Download {
        if (expired(url)) return Download(error = "リンクの有効期限が切れています")
        val conn = runCatching {
            (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
            }
        }.getOrElse { return Download(error = "リンクを開けませんでした") }
        return try {
            val code = conn.responseCode
            if (code == 403 || code == 410) return Download(error = "リンクの有効期限が切れているか、見る権限がありません（$code）")
            if (code !in 200..299) return Download(error = "ダウンロードできませんでした（$code）")
            val mime = conn.contentType?.substringBefore(';')?.trim()
            // ウェブページはファイルとして扱わない（説明にリンクを残す）
            if (mime != null && mime.startsWith("text/html")) return Download(webPage = true)
            val fromHeader = conn.getHeaderField("Content-Disposition")?.let {
                Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)").find(it)?.groupValues?.get(1)?.let { n -> runCatching { java.net.URLDecoder.decode(n, "UTF-8") }.getOrDefault(n) }
            }
            val fromPath = android.net.Uri.parse(url).lastPathSegment
            val name = nameHint?.takeIf { looksLikeFileName(it) } ?: fromHeader ?: fromPath
            val dir = File(context.filesDir, DIR).apply { mkdirs() }
            val out = unique(dir, safeName(name, mime))
            var total = 0L
            conn.inputStream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        total += n
                        if (total > maxBytes) { o.close(); out.delete(); return Download(error = "ファイルが大きすぎます（50MB まで）") }
                        o.write(buf, 0, n)
                    }
                }
            }
            val local = FileProvider.getUriForFile(context, context.packageName + ".files", out)
            Download(file = PendingFile(local.toString(), out.name))
        } catch (e: Exception) {
            Download(error = "ダウンロードできませんでした（通信を確認してください）")
        } finally { conn.disconnect() }
    }

    /** 1 つ写す。読めなければ null */
    fun copy(context: Context, uri: Uri): PendingFile? = runCatching {
        val cr = context.contentResolver
        val mime = cr.getType(uri)
        val display = runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val out = unique(dir, safeName(display, mime))
        requireNotNull(cr.openInputStream(uri)).use { input -> out.outputStream().use { input.copyTo(it) } }
        val local = FileProvider.getUriForFile(context, context.packageName + ".files", out)
        PendingFile(local.toString(), out.name)
    }.getOrNull()
}
