package tech.malibu.assistant

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import java.io.File

/** Sharing + saving generated files (via FileProviderLite / MediaStore). */
object Share {

    fun fileIntent(ctx: Context, f: File, mime: String? = null): Intent {
        val uri = FileProviderLite.uriFor(ctx, f)
        val m = mime ?: guessMime(f.name)
        return Intent(Intent.ACTION_SEND).apply {
            type = m
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun shareFile(ctx: Context, f: File, mime: String? = null) {
        try {
            ctx.startActivity(Intent.createChooser(fileIntent(ctx, f, mime), "اشتراک‌گذاری"))
        } catch (e: Exception) {
            Ui.toast(ctx, "برنامه‌ای برای اشتراک یافت نشد")
        }
    }

    fun openFile(ctx: Context, f: File) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(FileProviderLite.uriFor(ctx, f), guessMime(f.name))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(intent)
        } catch (e: Exception) {
            Ui.toast(ctx, "برنامه‌ای برای باز کردن این فایل نیست")
        }
    }

    fun guessMime(name: String): String {
        val n = name.lowercase(java.util.Locale.US)
        return when {
            n.endsWith(".pdf") -> "application/pdf"
            n.endsWith(".png") -> "image/png"
            n.endsWith(".jpg") || n.endsWith(".jpeg") -> "image/jpeg"
            n.endsWith(".mp4") -> "video/mp4"
            n.endsWith(".mp3") -> "audio/mpeg"
            n.endsWith(".csv") -> "text/csv"
            n.endsWith(".md") -> "text/markdown"
            n.endsWith(".txt") -> "text/plain"
            n.endsWith(".xlsx") -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            n.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            n.endsWith(".zip") -> "application/zip"
            else -> "*/*"
        }
    }

    fun shareFileText(ctx: Context, text: String) {
        try {
            val f = File(ctx.cacheDir, "share_" + System.currentTimeMillis() + ".txt")
            f.writeText(text, Charsets.UTF_8)
            shareFile(ctx, f, "text/plain")
        } catch (e: Exception) {
            Ui.toast(ctx, "اشتراک ناموفق")
        }
    }

    /** Saves into public Downloads (API 29+). */
    fun saveToDownloads(ctx: Context, f: File): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return try {
            val values = ContentValuesCompat(f)
            val uri = ctx.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
            ) ?: return false
            ctx.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(f.readBytes())
            } ?: return false
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun ContentValuesCompat(f: File): android.content.ContentValues {
        val v = android.content.ContentValues()
        v.put(MediaStore.Downloads.DISPLAY_NAME, f.name)
        v.put(MediaStore.Downloads.MIME_TYPE, guessMime(f.name))
        v.put(MediaStore.Downloads.IS_PENDING, 1)
        return v
    }
}

