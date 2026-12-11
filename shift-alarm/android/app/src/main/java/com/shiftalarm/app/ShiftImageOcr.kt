package com.shiftalarm.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

/**
 * Reads the words of a shift timetable photo or screenshot on the device.
 *
 * The Korean model of Google ML Kit runs offline inside the app, so a roster never leaves the
 * phone and nothing is billed. Recognized words keep their pixel positions; the roster parser
 * only needs those positions to rebuild the calendar or table.
 */
object ShiftImageOcr {

    /** Largest side sent to the recognizer. Bigger photos gain nothing and cost memory. */
    private const val MAX_SIDE = 2400

    fun readPage(context: Context, uri: Uri): ShiftRosterParser.Page {
        val bitmap = loadBitmap(context, uri) ?: throw IOException("사진을 열 수 없습니다. 다른 사진을 골라 주세요")
        try {
            return readPage(bitmap)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    fun readPage(bitmap: Bitmap): ShiftRosterParser.Page {
        val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        try {
            val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)), 90, TimeUnit.SECONDS)
            val blocks = mutableListOf<TextBlock>()
            for (textBlock in result.textBlocks) {
                for (line in textBlock.lines) {
                    val elements = line.elements
                    if (elements.size <= 1) {
                        val box = line.boundingBox ?: continue
                        blocks.add(
                            TextBlock(
                                line.text,
                                box.left.toFloat(),
                                box.top.toFloat(),
                                box.width().coerceAtLeast(1).toFloat(),
                                box.height().coerceAtLeast(1).toFloat()
                            )
                        )
                    } else {
                        for (element in elements) {
                            val box = element.boundingBox ?: continue
                            blocks.add(
                                TextBlock(
                                    element.text,
                                    box.left.toFloat(),
                                    box.top.toFloat(),
                                    box.width().coerceAtLeast(1).toFloat(),
                                    box.height().coerceAtLeast(1).toFloat()
                                )
                            )
                        }
                    }
                }
            }
            val merged = ShiftTextLayout.joinCharacterFragments(blocks)
            return ShiftRosterParser.Page(merged, bitmap.width.toFloat(), bitmap.height.toFloat())
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("사진에서 글자를 읽지 못했어요. 사진이 흐리면 밝은 곳에서 다시 찍어 주세요", e)
        } finally {
            recognizer.close()
        }
    }

    /**
     * Decodes the picked photo at a size the recognizer handles well, applying its EXIF rotation.
     * Small screenshots are enlarged because the duty words are usually only 10~14 px tall.
     */
    private fun loadBitmap(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rotation = exifRotation(context, uri)
        val upright = if (rotation == 0f) decoded else Bitmap.createBitmap(
            decoded, 0, 0, decoded.width, decoded.height,
            Matrix().apply { postRotate(rotation) }, true
        ).also { if (it !== decoded) decoded.recycle() }
        val shortSide = min(upright.width, upright.height)
        val scale = if (shortSide in 1 until 900) min(3f, 900f / shortSide) else 1f
        if (scale <= 1.05f) return upright
        val scaled = Bitmap.createScaledBitmap(
            upright,
            (upright.width * scale).toInt().coerceAtLeast(1),
            (upright.height * scale).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== upright) upright.recycle()
        return scaled
    }

    private fun exifRotation(context: Context, uri: Uri): Float = try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
    } catch (_: Exception) {
        0f
    }
}
