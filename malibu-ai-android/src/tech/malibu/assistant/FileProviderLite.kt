package tech.malibu.assistant

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.Locale

/** Minimal ContentProvider so generated files can be shared/opened (content:// URIs). */
class FileProviderLite : ContentProvider() {

    override fun onCreate(): Boolean = true

    private fun fileFor(uri: Uri): File? {
        val ctx = context ?: return null
        val path = uri.path ?: return null
        // uri.path = /<subdir>/<name...>  rooted at filesDir
        val f = File(ctx.filesDir, path.trimStart('/'))
        val root = ctx.filesDir.canonicalFile
        val canon = try { f.canonicalFile } catch (_: Exception) { return null }
        if (!canon.path.startsWith(root.path)) return null
        return canon
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val f = fileFor(uri) ?: throw java.io.FileNotFoundException("not found")
        if (!f.exists()) throw java.io.FileNotFoundException(f.name)
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String {
        val n = uri.path?.lowercase(Locale.US) ?: ""
        return when {
            n.endsWith(".pdf") -> "application/pdf"
            n.endsWith(".png") -> "image/png"
            n.endsWith(".jpg") || n.endsWith(".jpeg") -> "image/jpeg"
            n.endsWith(".webp") -> "image/webp"
            n.endsWith(".mp4") -> "video/mp4"
            n.endsWith(".mp3") -> "audio/mpeg"
            n.endsWith(".wav") -> "audio/wav"
            n.endsWith(".csv") -> "text/csv"
            n.endsWith(".md") -> "text/markdown"
            n.endsWith(".txt") || n.endsWith(".log") -> "text/plain"
            n.endsWith(".xlsx") -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            n.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            n.endsWith(".zip") -> "application/zip"
            n.endsWith(".json") -> "application/json"
            else -> "application/octet-stream"
        }
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri, values: ContentValues?, selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        fun uriFor(ctx: android.content.Context, f: File): Uri {
            val root = ctx.filesDir.canonicalFile
            val canon = f.canonicalFile
            val rel = canon.path.removePrefix(root.path).trimStart('/')
            return Uri.parse("content://${ctx.packageName}.files/$rel")
        }
    }
}
