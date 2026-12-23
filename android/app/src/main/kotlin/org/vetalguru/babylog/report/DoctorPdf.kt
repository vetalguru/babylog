package org.vetalguru.babylog.report

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import org.vetalguru.babylog.photos.PhotoShare

/** The doctor's report as an A4 PDF: a title, then each section's heading and lines, wrapped and paged. */
object DoctorPdf {
    /** A4 in PDF points (1/72 inch). */
    const val PAGE_WIDTH = 595
    const val PAGE_HEIGHT = 842
    const val MARGIN = 48f
    const val TITLE_SIZE = 16f
    const val HEADING_SIZE = 12f
    const val TEXT_SIZE = 10f
    const val LINE = 1.45f

    enum class Kind(val size: Float) { TITLE(TITLE_SIZE), HEADING(HEADING_SIZE), TEXT(TEXT_SIZE) }

    /** One line on a page, its baseline [y]. */
    data class Row(val kind: Kind, val text: String, val y: Float)

    /** Splits [text] into lines no wider than [width], at spaces where it can, mid-word where it must. */
    fun wrap(text: String, width: Float, measure: (String) -> Float): List<String> {
        val out = mutableListOf<String>()
        var line = ""
        for (word in text.split(' ')) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (measure(next) <= width) {
                line = next
                continue
            }
            if (line.isNotEmpty()) out += line
            var w = word
            while (measure(w) > width && w.length > 1) {
                var cut = w.length - 1
                while (cut > 1 && measure(w.substring(0, cut)) > width) cut--
                out += w.substring(0, cut)
                w = w.substring(cut)
            }
            line = w
        }
        if (line.isNotEmpty() || out.isEmpty()) out += line
        return out
    }

    /**
     * The pages: rows with their baselines. A heading never ends a page:
     * it moves to the next one with its first line.
     */
    fun layout(title: String, sections: List<Section>, measure: (Kind, String) -> Float): List<List<Row>> {
        val width = PAGE_WIDTH - 2 * MARGIN
        val bottom = PAGE_HEIGHT - MARGIN
        val pages = mutableListOf<MutableList<Row>>(mutableListOf())
        var y = MARGIN
        fun add(kind: Kind, text: String, keepWith: Float = 0f) {
            val step = kind.size * LINE
            if (y + step + keepWith > bottom && pages.last().isNotEmpty()) {
                pages += mutableListOf<Row>()
                y = MARGIN
            }
            y += step
            pages.last() += Row(kind, text, y)
        }
        for (l in wrap(title, width) { measure(Kind.TITLE, it) }) add(Kind.TITLE, l)
        for (s in sections) {
            y += Kind.TEXT.size
            val first = s.lines.firstOrNull()?.let { Kind.TEXT.size * LINE } ?: 0f
            add(Kind.HEADING, s.title, first)
            for (line in s.lines) for (l in wrap(line, width) { measure(Kind.TEXT, it) }) add(Kind.TEXT, l)
        }
        return pages
    }

    /** The fonts of the report: bold for the title and headings. */
    fun paints(): Map<Kind, Paint> = Kind.entries.associateWith { k ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = k.size
            typeface = if (k == Kind.TEXT) Typeface.DEFAULT else Typeface.DEFAULT_BOLD
        }
    }

    /** The pages of the report, measured with [paints]. */
    fun pages(title: String, sections: List<Section>, paints: Map<Kind, Paint> = paints()): List<List<Row>> =
        layout(title, sections) { k, s -> paints.getValue(k).measureText(s) }

    /** Draws one page's rows on [canvas]. */
    fun draw(canvas: Canvas, rows: List<Row>, paints: Map<Kind, Paint>) {
        for (r in rows) canvas.drawText(r.text, MARGIN, r.y, paints.getValue(r.kind))
    }

    /** Writes the report to [file]; returns the number of pages. */
    fun write(file: File, title: String, sections: List<Section>): Int {
        val paints = paints()
        val pages = pages(title, sections, paints)
        val doc = PdfDocument()
        try {
            pages.forEachIndexed { i, rows ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, i + 1).create())
                draw(page.canvas, rows, paints)
                doc.finishPage(page)
            }
            file.parentFile?.mkdirs()
            file.outputStream().use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        return pages.size
    }

    /** The report's file in the shared cache folder: babylog-<name>-<date>.pdf, safe for any name. */
    fun file(context: Context, childName: String, day: String): File {
        val safe = childName.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").trim('_').ifEmpty { "child" }
        return File(File(context.cacheDir, "reports"), "babylog-$safe-$day.pdf")
    }

    /** A share sheet for the PDF, through the app's FileProvider. */
    fun shareIntent(context: Context, file: File): Intent {
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, PhotoShare.uriFor(context, file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
