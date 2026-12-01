package com.phonetrace.app.export

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kullanıcının seçtiği konuma (Storage Access Framework) yazar. Ağ kullanılmaz. */
object FileExporter {

    suspend fun writeText(context: Context, uri: Uri, text: String) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            ?: error("Dosya açılamadı")
    }

    suspend fun writePdf(context: Context, uri: Uri, lines: List<String>) = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        val pageW = 595
        val pageH = 842
        val margin = 40f
        val body = Paint().apply { textSize = 10f; isAntiAlias = true }
        val title = Paint(body).apply { textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
        val lineH = 14f
        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
        var y = margin + 10f
        fun newPage() {
            doc.finishPage(page)
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
            y = margin + 10f
        }
        lines.forEachIndexed { idx, raw ->
            val paint = if (idx == 0) title else body
            val wrapped = wrap(raw, paint, pageW - 2 * margin)
            for (l in wrapped) {
                if (y > pageH - margin) newPage()
                page.canvas.drawText(l, margin, y, paint)
                y += if (idx == 0) 22f else lineH
            }
        }
        doc.finishPage(page)
        try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { doc.writeTo(it) } ?: error("Dosya açılamadı")
        } finally {
            doc.close()
        }
    }

    private fun wrap(text: String, paint: Paint, width: Float): List<String> {
        if (text.isEmpty()) return listOf("")
        val out = ArrayList<String>()
        var line = StringBuilder()
        for (word in text.split(' ')) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) <= width) {
                line = StringBuilder(candidate)
            } else {
                if (line.isNotEmpty()) out += line.toString()
                line = StringBuilder(word)
            }
        }
        if (line.isNotEmpty()) out += line.toString()
        return out
    }
}
