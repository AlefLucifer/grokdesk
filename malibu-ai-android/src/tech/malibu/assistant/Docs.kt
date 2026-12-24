package tech.malibu.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Document engine — built from scratch:
 * extraction: txt/md/code/docx/xlsx (zip+xml), pdf (flate + text operators)
 * generation: image-based PDF (perfect Persian), XLSX, DOCX, CSV, TXT, MD, project ZIP
 */
object Docs {

    // ---------------- detection ----------------

    fun kindOf(name: String): String {
        val n = name.lowercase(Locale.US)
        return when {
            n.endsWith(".pdf") -> "pdf"
            n.endsWith(".docx") -> "docx"
            n.endsWith(".xlsx") || n.endsWith(".xls") -> "xlsx"
            n.endsWith(".csv") -> "csv"
            n.endsWith(".pptx") -> "pptx"
            n.endsWith(".zip") -> "zip"
            n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp") || n.endsWith(".gif") -> "image"
            n.endsWith(".mp4") || n.endsWith(".webm") || n.endsWith(".mkv") || n.endsWith(".mov") -> "video"
            n.endsWith(".mp3") || n.endsWith(".wav") || n.endsWith(".ogg") || n.endsWith(".m4a") -> "audio"
            n.endsWith(".txt") || n.endsWith(".md") || n.endsWith(".log") || n.endsWith(".json") ||
                n.endsWith(".kt") || n.endsWith(".java") || n.endsWith(".py") || n.endsWith(".js") ||
                n.endsWith(".ts") || n.endsWith(".html") || n.endsWith(".css") || n.endsWith(".xml") ||
                n.endsWith(".yml") || n.endsWith(".yaml") || n.endsWith(".sh") || n.endsWith(".sql") ||
                n.endsWith(".kt") || n.endsWith(".c") || n.endsWith(".cpp") || n.endsWith(".h") ||
                n.endsWith(".go") || n.endsWith(".rs") || n.endsWith(".rb") -> "text"
            else -> "bin"
        }
    }

    fun isAnalyzable(name: String): Boolean =
        kindOf(name) in setOf("text", "pdf", "docx", "xlsx", "csv", "json", "xml")

    // ---------------- extraction ----------------

    /** Extracts readable text from a picked file (best effort, size-capped). */
    /** Downscale + compress image bytes to max edge. */
    fun scaleImage(bytes: ByteArray, maxEdge: Int): ByteArray {
        val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return bytes
        val scale = minOf(1f, maxEdge.toFloat() / max(w, h))
        val nw = (w * scale).toInt().coerceAtLeast(1)
        val nh = (h * scale).toInt().coerceAtLeast(1)
        val out = if (scale >= 1f) bmp else android.graphics.Bitmap.createScaledBitmap(bmp, nw, nh, true)
        if (out !== bmp) bmp.recycle()
        val baos = ByteArrayOutputStream()
        out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, baos)
        if (out !== bmp) out.recycle()
        return baos.toByteArray()
    }

    fun extractText(ctx: Context, uri: android.net.Uri, displayName: String): String {
        val kind = kindOf(displayName)
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw Exception("فایل قابل خواندن نیست")
        return when (kind) {
            "text", "csv" -> String(bytes, Charsets.UTF_8).take(80_000)
            "pdf" -> pdfText(bytes).take(80_000)
            "docx" -> zipXmlText(bytes, setOf("word/document.xml")).take(80_000)
            "xlsx" -> zipXmlText(bytes, setOf("xl/sharedStrings.xml", "xl/worksheets/sheet1.xml", "xl/worksheets/sheet2.xml")).take(80_000)
            "pptx" -> zipXmlText(bytes, prefix = "ppt/slides/").take(60_000)
            "zip" -> throw Exception("فایل ZIP را استخراج و فایل متنی داخل آن را بفرستید")
            else -> throw Exception("این نوع فایل ($displayName) برای تحلیل متنی پشتیبانی نمی‌شود")
        }
    }

    fun zipXmlText(bytes: ByteArray, names: Set<String>? = null, prefix: String? = null): String {
        val zis = java.util.zip.ZipInputStream(bytes.inputStream())
        val sb = StringBuilder()
        while (true) {
            val e = zis.nextEntry ?: break
            val match = (names != null && e.name in names) || (prefix != null && e.name.startsWith(prefix) && e.name.endsWith(".xml"))
            if (match && !e.isDirectory) {
                val data = zis.readBytes()
                val xml = String(data, Charsets.UTF_8)
                // extract text nodes
                val texts = Regex("""<(?:w:t|a:t|t)(?:\s[^>]*)?>([\s\S]*?)</(?:w:t|a:t|t)>""").findAll(xml)
                for (t in texts) {
                    val v = Web.unescapeHtml(t.groupValues[1])
                    if (v.isNotBlank()) sb.append(v).append(' ')
                }
                if (sb.isNotEmpty()) sb.append('\n')
            }
            zis.closeEntry()
        }
        zis.close()
        return sb.toString().trim()
    }

    /** Minimal PDF text extraction: inflate streams, collect Tj/TJ strings. */
    fun pdfText(bytes: ByteArray): String {
        val sb = StringBuilder()
        // find stream ... endstream blocks
        val src = String(bytes, Charsets.ISO_8859_1)
        var idx = 0
        while (true) {
            val s = src.indexOf("stream", idx)
            if (s < 0) break
            var dataStart = s + 6
            if (src.getOrNull(dataStart) == '\r') dataStart++
            if (src.getOrNull(dataStart) == '\n') dataStart++
            val e = src.indexOf("endstream", dataStart)
            if (e < 0) break
            val raw = bytes.copyOfRange(dataStart, e)
            idx = e + 9
            val inflated = inflate(raw) ?: continue
            val content = String(inflated, Charsets.ISO_8859_1)
            // text showing operators
            val tj = Regex("""\((?:\\.|[^\\)])*\)\s*Tj|\[(?:[^\]]*)\]\s*TJ""").findAll(content)
            for (m in tj) {
                val parts = Regex("""\((?:\\.|[^\\)])*\)""").findAll(m.value)
                for (p in parts) {
                    var t = p.value.substring(1, p.value.length - 1)
                    t = t.replace("\\(", "(").replace("\\)", ")").replace("\\\\", "\\")
                        .replace("\\n", "\n").replace("\\r", "")
                    // octal escapes
                    t = Regex("""\\([0-7]{1,3})""").replace(t) {
                        try {
                            it.groupValues[1].toInt(8).toChar().toString()
                        } catch (_: Exception) {
                            ""
                        }
                    }
                    sb.append(t)
                }
                sb.append('\n')
            }
        }
        val out = sb.toString()
        // heuristic: if nothing useful, return hint
        val printable = out.count { it.isLetterOrDigit() || it in " ،؛:!؟.-" }
        return if (printable < 20) "«متن این PDF استخراج نشد (احتمالاً اسکن/تصویری است).»" else out.trim()
    }

    private fun inflate(data: ByteArray): ByteArray? = try {
        val inflater = java.util.zip.Inflater()
        inflater.setInput(data)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (!inflater.finished()) {
            val n = inflater.inflate(buf)
            if (n == 0 && inflater.needsInput()) break
            out.write(buf, 0, n)
        }
        inflater.end()
        out.toByteArray()
    } catch (_: Exception) {
        null
    }

    // ---------------- generation ----------------

    /** Persists text content into a workspace file and returns it. */
    fun writeWorkspaceFile(ctx: Context, name: String, content: String): File {
        val dir = File(ctx.filesDir, "workspace").apply { mkdirs() }
        val safe = name.replace(Regex("""[^\w.\-؀-ۿ]"""), "_")
        val f = File(dir, if (safe.contains('.')) safe else "$safe.txt")
        f.writeText(content, Charsets.UTF_8)
        return f
    }

    /**
     * Image-based PDF: renders each page as a JPEG with the device font —
     * perfect for Persian/Arabic/any script (text is page-image, zoomable).
     */
    fun buildPdf(title: String, body: String): ByteArray {
        val pageW = 595 // A4 @72dpi
        val pageH = 842
        val margin = 46f
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 13.5f
            typeface = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), Typeface.NORMAL)
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 58, 69)
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pages = mutableListOf<Bitmap>()
        var current = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        var canvas = Canvas(current)
        canvas.drawColor(Color.WHITE)
        var y = margin + 26f
        canvas.drawText(title, margin, y, titlePaint)
        y += 26f
        canvas.drawLine(margin, y, pageW - margin, y, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(247, 107, 87); strokeWidth = 2f
        })
        y += 22f
        val usableW = (pageW - 2 * margin).toInt()
        for (para in body.split('\n')) {
            val lineH = paint.fontSpacing
            val layout = StaticLayout.Builder.obtain(para, 0, para.length, paint, usableW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.15f)
                .build()
            if (y + layout.height > pageH - margin) {
                pages.add(current)
                current = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
                canvas = Canvas(current)
                canvas.drawColor(Color.WHITE)
                y = margin
            }
            canvas.save()
            canvas.translate(margin, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + 6f
            if (y > pageH - margin) {
                pages.add(current)
                current = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
                canvas = Canvas(current)
                canvas.drawColor(Color.WHITE)
                y = margin
            }
        }
        pages.add(current)
        return pdfFromImages(pages, title)
    }

    /** Assembles a valid PDF with one DCTDecode (JPEG) XObject page each. */
    private fun pdfFromImages(pages: List<Bitmap>, title: String): ByteArray {
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))

        val jpegs = pages.map { bmp ->
            val bo = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, bo)
            bo.toByteArray()
        }
        val objCount = 2 + pages.size * 3 // catalog, pages, then per page: page, contents, image
        val offsets = IntArray(objCount + 1)
        var pos = 0
        fun mark(id: Int) { offsets[id] = pos }

        w("%PDF-1.4\n")
        pos = out.size()
        mark(1)
        w("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        pos = out.size()
        mark(2)
        val kids = (0 until pages.size).joinToString(" ") { "${3 + it * 3} 0 R" }
        w("2 0 obj\n<< /Type /Pages /Count ${pages.size} /Kids [$kids] >>\nendobj\n")
        for ((i, jpg) in jpegs.withIndex()) {
            val pageNum = 3 + i * 3
            val contentNum = pageNum + 1
            val imgNum = pageNum + 2
            pos = out.size(); mark(pageNum)
            w("$pageNum 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
                "/Resources << /XObject << /Im$i $imgNum 0 R >> /ProcSet [/PDF /ImageC] >> " +
                "/Contents $contentNum 0 R >>\nendobj\n")
            pos = out.size(); mark(contentNum)
            val content = "q 595 0 0 842 0 0 cm /Im$i Do Q"
            w("$contentNum 0 obj\n<< /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n")
            pos = out.size(); mark(imgNum)
            w("$imgNum 0 obj\n<< /Type /XObject /Subtype /Image /Width ${pages[i].width} /Height ${pages[i].height} " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpg.size} >>\nstream\n")
            out.write(jpg)
            w("\nendstream\nendobj\n")
        }
        val xrefPos = out.size()
        w("xref\n0 ${objCount + 1}\n")
        w("0000000000 65535 f \n")
        for (id in 1..objCount) {
            w(String.format(Locale.US, "%010d 00000 n \n", offsets[id]))
        }
        w("trailer\n<< /Size ${objCount + 1} /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF")
        return out.toByteArray()
    }

    /** Minimal valid .xlsx (inline strings). rows: list of cell-string lists. */
    fun buildXlsx(rows: List<List<String>>): ByteArray {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;")
        val sheetRows = rows.mapIndexed { ri, row ->
            val cells = row.mapIndexed { ci, v ->
                val ref = colName(ci) + (ri + 1)
                """<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${esc(v)}</t></is></c>"""
            }.joinToString("")
            "<row r=\"${ri + 1}\">$cells</row>"
        }.joinToString("")
        val sheet = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<sheetData>$sheetRows</sheetData></worksheet>"""
        val files = mapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""",
            "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>""",
            "xl/worksheets/sheet1.xml" to sheet
        )
        return zipFiles(files)
    }

    /** Minimal valid .docx — paragraphs split by newline. */
    fun buildDocx(title: String, body: String): ByteArray {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val paras = (listOf(title) + body.split('\n')).joinToString("") {
            "<w:p><w:r><w:t xml:space=\"preserve\">${esc(it)}</w:t></w:r></w:p>"
        }
        val doc = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:body>$paras</w:body></w:document>"""
        val files = mapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""",
            "word/document.xml" to doc
        )
        return zipFiles(files)
    }

    fun buildCsv(rows: List<List<String>>): ByteArray = rows.joinToString("\r\n") { row ->
        row.joinToString(",") { c ->
            val v = c.replace("\"", "\"\"")
            if (v.contains(',') || v.contains('"') || v.contains('\n')) "\"$v\"" else v
        }
    }.toByteArray(Charsets.UTF_8)

    fun zipFiles(files: Map<String, *>): ByteArray {
        val bo = ByteArrayOutputStream()
        val zos = ZipOutputStream(bo)
        for ((name, data) in files) {
            val bytes = when (data) {
                is ByteArray -> data
                else -> data.toString().toByteArray(Charsets.UTF_8)
            }
            zos.putNextEntry(ZipEntry(name))
            zos.write(bytes)
            zos.closeEntry()
        }
        zos.close()
        return bo.toByteArray()
    }

    fun colName(i: Int): String {
        var n = i
        val sb = StringBuilder()
        do {
            sb.insert(0, ('A' + n % 26))
            n = n / 26 - 1
        } while (n >= 0)
        return sb.toString()
    }

    /** Parses CSV text into rows (handles quotes). */
    fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        var cur = StringBuilder()
        var inQ = false
        var i = 0
        val t = text.trim()
        while (i < t.length) {
            val c = t[i]
            when {
                inQ && c == '"' && i + 1 < t.length && t[i + 1] == '"' -> { cur.append('"'); i++ }
                c == '"' -> inQ = !inQ
                c == ',' && !inQ -> { row.add(cur.toString()); cur = StringBuilder() }
                (c == '\n' || c == '\r') && !inQ -> {
                    if (c == '\r' && i + 1 < t.length && t[i + 1] == '\n') i++
                    row.add(cur.toString()); cur = StringBuilder()
                    if (row.any { it.isNotBlank() }) rows.add(row)
                    row = mutableListOf()
                }
                else -> cur.append(c)
            }
            i++
        }
        if (cur.isNotEmpty() || row.isNotEmpty()) {
            row.add(cur.toString())
            if (row.any { it.isNotBlank() }) rows.add(row)
        }
        return rows
    }
}
