package com.shiftalarm.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.IOException

/**
 * Reads a shift roster from a picked file: an image (photo, screenshot) or a PDF.
 * The device does all the work, so no upload and no usage fees.
 */
object ShiftRosterReader {

    fun read(context: Context, uri: Uri, year: Int, month: Int): ShiftRosterParser.Roster {
        val name = displayName(context, uri)
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val isPdf = mime == "application/pdf" || name?.lowercase()?.endsWith(".pdf") == true
        if (isPdf) {
            val page = runCatching { ShiftPdfImport.readPage(context, uri) }.getOrNull()
            if (page != null && page.blocks.size >= 8) return ShiftRosterParser.parse(page, year, month)
            // No text layer: a scan or a printed sheet photographed into a PDF.
            val bitmap = ShiftPdfImport.renderFirstPage(context, uri)
                ?: throw IOException("PDF를 열지 못했어요. 다른 파일을 골라 주세요")
            try {
                val parsed = ShiftRosterParser.parse(ShiftImageOcr.readPage(bitmap), year, month)
                return parsed.copy(notes = parsed.notes + "글자가 없는 PDF라 그림으로 바꿔 읽었어요.")
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
        return ShiftRosterParser.parse(ShiftImageOcr.readPage(context, uri), year, month)
    }

    fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
}
