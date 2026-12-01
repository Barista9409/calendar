package io.github.barista9409.calendar.util

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * カメラで撮って添付する。
 * スマホのカメラアプリを呼び出して撮ってもらう（このアプリはカメラの権限を持たないので、許可の確認はいらない）。
 * 写真はアプリ専用の場所に保存し、添付が終わったら消す。
 */
object CameraCapture {
    private const val DIR = "attachments/camera"

    /** 撮った写真のファイル名：「写真_20261127_153012.jpg」 */
    fun fileName(now: LocalDateTime = LocalDateTime.now()): String =
        "写真_" + now.format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".jpg"

    /** カメラアプリに渡す保存先（アプリ専用の場所のファイルを、FileProvider で一時的に書けるようにする） */
    fun newPhotoUri(context: Context): Uri {
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val file = File(dir, fileName())
        return FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }

    /** このアプリが撮った写真・写しておいた共有ファイルか */
    fun isOurs(context: Context, uri: Uri): Boolean =
        uri.authority == context.packageName + ".files" && (uri.pathSegments.contains("camera") || uri.pathSegments.contains("shared"))

    /** 添付が終わった・やめた写真（共有ファイルの写し）を消す */
    fun delete(context: Context, uri: Uri) {
        if (!isOurs(context, uri)) return
        val dir = if (uri.pathSegments.contains("shared")) SharedFiles.DIR else DIR
        uri.lastPathSegment?.let { runCatching { File(File(context.filesDir, dir), it).delete() } }
    }
}

/**
 * 「写真を撮る」を始める関数を返す。撮れたら onTaken(写真の Uri)、
 * カメラアプリが無いときは onNoCamera()。
 */
@Composable
fun rememberTakePhoto(onTaken: (Uri) -> Unit, onNoCamera: () -> Unit = {}): () -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    // 画面が作り直されても、撮影中の保存先を覚えておく
    val pending = rememberSaveable { arrayOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pending[0]?.let(Uri::parse)
        pending[0] = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (ok) onTaken(uri) else CameraCapture.delete(context, uri)
    }
    return remember(launcher) {
        {
            val uri = CameraCapture.newPhotoUri(context)
            pending[0] = uri.toString()
            try {
                launcher.launch(uri)
            } catch (e: android.content.ActivityNotFoundException) {
                pending[0] = null
                CameraCapture.delete(context, uri)
                onNoCamera()
            }
        }
    }
}
