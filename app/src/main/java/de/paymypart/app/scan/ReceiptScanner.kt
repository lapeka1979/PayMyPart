package de.paymypart.app.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import de.paymypart.app.logic.OcrPass
import de.paymypart.app.logic.OcrWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Texterkennung auf dem Handy (ML Kit, kostenlos, ohne Internet).
 *
 * Jedes Bild wird dreimal gelesen: so wie es ist, als kontrastreiches Graubild (hilft bei Schatten und blassem
 * Druck) und als Schwarz-Weiß-Bild mit örtlicher Schwelle (hilft bei verblassten Thermobons und ungleichmäßigem
 * Licht). [de.paymypart.app.logic.ReceiptParser] nimmt den stimmigsten Durchgang.
 *
 * Mehrere Bilder (langer Bon in Teilen) werden untereinander gelegt.
 */
object ReceiptScanner {

    suspend fun read(context: Context, uris: List<Uri>): List<OcrPass> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val variants = listOf("original", "kontrast", "schwelle")
            val words = variants.associateWith { mutableListOf<OcrWord>() }
            val slopes = variants.associateWith { mutableListOf<Pair<Float, Float>>() }
            val starts = mutableListOf<Int>()
            var offsetY = 0
            for (uri in uris) {
                val bitmap = withContext(Dispatchers.IO) { load(context, uri) } ?: continue
                starts += offsetY
                for (v in variants) {
                    val img = when (v) {
                        "kontrast" -> withContext(Dispatchers.Default) { contrast(bitmap) }
                        "schwelle" -> withContext(Dispatchers.Default) { threshold(bitmap) }
                        else -> bitmap
                    }
                    val pass = runCatching { recognize(recognizer, img, offsetY) }.getOrNull()
                    if (img !== bitmap) img.recycle()
                    if (pass != null) { words.getValue(v) += pass.words; slopes.getValue(v) += pass.slopes }
                }
                offsetY += bitmap.height + 200
                bitmap.recycle()
            }
            return variants.map { v ->
                val sl = slopes.getValue(v)
                OcrPass(words.getValue(v), median(sl.map { it.second }), v, sl, starts)
            }
        } finally {
            recognizer.close()
        }
    }

    private suspend fun recognize(recognizer: TextRecognizer, bitmap: Bitmap, offsetY: Int): OcrPass {
        val text = suspendCancellableCoroutine<Text> { cont ->
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        val words = mutableListOf<OcrWord>()
        val slopes = mutableListOf<Pair<Float, Float>>()
        for (block in text.textBlocks) for (line in block.lines) {
            val c = line.cornerPoints
            if (c != null && c.size >= 2) {
                val dx = (c[1].x - c[0].x).toFloat()
                if (dx > 60) slopes += ((c[0].y + c[1].y) / 2f + offsetY) to (c[1].y - c[0].y) / dx
            }
            for (el in line.elements) {
                val b = el.boundingBox ?: continue
                words += OcrWord(el.text, b.left, b.top + offsetY, b.right, b.bottom + offsetY)
            }
        }
        return OcrPass(words, median(slopes.map { it.second }), slopes = slopes)
    }

    /** Bild laden, höchstens 2400 Pixel lang, aufrecht gedreht. */
    private fun load(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val longSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (longSide <= 0) return null
        var sample = 1
        while (longSide / sample > 2400) sample *= 2
        val src = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rotation = runCatching {
            resolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        }.getOrNull() ?: 0f
        if (rotation == 0f) return src
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(rotation) }, true)
        if (rotated !== src) src.recycle()
        return rotated
    }

    /** Graubild mit kräftigem Kontrast. */
    private fun contrast(src: Bitmap): Bitmap {
        val c = 1.8f
        val offset = (1 - c) * 128 + 20
        val m = ColorMatrix().apply { setSaturation(0f) }
        m.postConcat(ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, offset, 0f, c, 0f, 0f, offset, 0f, 0f, c, 0f, offset, 0f, 0f, 0f, 1f, 0f)))
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(m) })
        return out
    }

    /** Schwarz-Weiß mit örtlicher Schwelle: jedes Pixel wird mit dem Mittel seiner Umgebung verglichen. */
    private fun threshold(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val gray = IntArray(w * h) { i -> val p = px[i]; ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000 }
        // Summenbild für schnelle Mittelwerte
        val integral = LongArray((w + 1) * (h + 1))
        for (y in 1..h) {
            var row = 0L
            for (x in 1..w) {
                row += gray[(y - 1) * w + (x - 1)]
                integral[y * (w + 1) + x] = integral[(y - 1) * (w + 1) + x] + row
            }
        }
        val r = (minOf(w, h) / 40).coerceIn(8, 40)
        for (y in 0 until h) for (x in 0 until w) {
            val x0 = maxOf(0, x - r); val y0 = maxOf(0, y - r); val x1 = minOf(w, x + r + 1); val y1 = minOf(h, y + r + 1)
            val sum = integral[y1 * (w + 1) + x1] - integral[y0 * (w + 1) + x1] - integral[y1 * (w + 1) + x0] + integral[y0 * (w + 1) + x0]
            val mean = sum / ((x1 - x0) * (y1 - y0))
            px[y * w + x] = if (gray[y * w + x] < mean - 12) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun median(v: List<Float>): Float {
        if (v.isEmpty()) return 0f
        val s = v.sorted()
        return s[s.size / 2]
    }
}
