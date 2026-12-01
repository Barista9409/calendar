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
