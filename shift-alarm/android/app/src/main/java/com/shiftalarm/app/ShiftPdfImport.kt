package com.shiftalarm.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.IOException
import kotlin.math.min

/**
 * Reads the words of a shift timetable PDF, entirely on the device.
 *
 * Text-based PDFs (the kind a hospital or a roster app exports) give exact word positions, which
 * the roster parser can use directly. A scanned PDF has no text layer; for those the first page is
 * rendered to an image and handed to the on-device OCR reader.
 */
object ShiftPdfImport {

    fun readPage(context: Context, uri: Uri): ShiftRosterParser.Page {
        PDFBoxResourceLoader.init(context.applicationContext)
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("PDF 파일을 열 수 없습니다")
        input.use { stream ->
            PDDocument.load(stream).use { document ->
                if (document.numberOfPages <= 0) throw IOException("PDF에 페이지가 없습니다")
                val page = document.getPage(0)
                val width = page.mediaBox.width
                val height = page.mediaBox.height
                if (width <= 0f || height <= 0f) throw IOException("PDF 페이지 크기를 읽지 못했습니다")
                val glyphs = mutableListOf<TextBlock>()
                val stripper = object : PDFTextStripper() {
                    override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                        textPositions?.forEach { position ->
                            val glyph = position.unicode
                            if (glyph.isNullOrBlank()) return@forEach
                            glyphs.add(
                                TextBlock(
                                    glyph,
                                    position.xDirAdj,
                                    position.yDirAdj,
                                    position.widthDirAdj,
                                    position.heightDir
                                )
                            )
                        }
                    }
                }
                stripper.sortByPosition = true
                stripper.startPage = 1
                stripper.endPage = 1
                stripper.getText(document)
                // Some PDFs draw every glyph twice at the same spot; keep one of each.
                val unique = glyphs.distinctBy { glyph ->
                    "${glyph.text}:${(glyph.left * 2).toInt()}:${(glyph.top * 2).toInt()}"
                }
                val words = ShiftTextLayout.words(unique, width, height)
                return ShiftRosterParser.Page(words, width, height)
            }
        }
    }

    /**
     * Renders page 1 to a bitmap for PDFs without a text layer.
     * The file is copied to the cache first because [PdfRenderer] needs a seekable file.
     */
    fun renderFirstPage(context: Context, uri: Uri, maxWidth: Int = 2400): Bitmap? {
        val cache = File(context.cacheDir, "shift-roster-page.pdf")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                cache.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            val descriptor = ParcelFileDescriptor.open(cache, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                val renderer = PdfRenderer(descriptor)
                try {
                    if (renderer.pageCount <= 0) return null
                    val page = renderer.openPage(0)
                    try {
                        val scale = min(3f, maxWidth.toFloat() / page.width.toFloat())
                        val width = (page.width * scale).toInt().coerceAtLeast(1)
                        val height = (page.height * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        return bitmap
                    } finally {
                        page.close()
                    }
                } finally {
                    renderer.close()
                }
            } finally {
                descriptor.close()
            }
        } catch (_: Exception) {
            return null
        } finally {
            cache.delete()
        }
    }
}
