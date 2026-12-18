package com.myscript.auto

import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object Vision {

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    private fun gray(b: Bitmap): IntArray {
        val w = b.width; val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val g = IntArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            g[i] = (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000
        }
        return g
    }

    private fun shrink(b: Bitmap, f: Int): Bitmap {
        val w = max(1, b.width / f); val h = max(1, b.height / f)
        return Bitmap.createScaledBitmap(b, w, h, true)
    }

    fun find(screen: Bitmap, tpl: Bitmap, thresholdPct: Int): Point? {
        if (tpl.width > screen.width || tpl.height > screen.height) return null
        val need = thresholdPct.coerceIn(1, 100) / 100.0

        val f = 4
        val ss = shrink(screen, f); val ts = shrink(tpl, f)
        if (ts.width < 2 || ts.height < 2) {
            return findFine(screen, tpl, need, 0, 0, screen.width, screen.height)
        }
        val sg = gray(ss); val tg = gray(ts)
        val sw = ss.width; val sh = ss.height; val tw = ts.width; val th = ts.height
        val n = tw * th
        val budget = ((1.0 - need) * 255.0 * n).toLong() + 1
        var bestSad = Long.MAX_VALUE; var bx = -1; var by = -1
        var y = 0
        while (y <= sh - th) {
            var x = 0
            while (x <= sw - tw) {
                var sad = 0L
                var j = 0
                while (j < th) {
                    val sRow = (y + j) * sw + x
                    val tRow = j * tw
                    var i2 = 0
                    while (i2 < tw) {
                        sad += abs(sg[sRow + i2] - tg[tRow + i2])
                        i2++
                    }
                    if (sad > budget && sad > bestSad) break
                    j++
                }
                if (sad < bestSad) { bestSad = sad; bx = x; by = y }
                x++
            }
            y++
        }
        if (bx < 0) return null
        val coarseScore = 1.0 - bestSad.toDouble() / (255.0 * n)
        if (coarseScore < need - 0.12) return null

        val cx = bx * f; val cy = by * f
        return findFine(screen, tpl, need, cx - f * 2, cy - f * 2, cx + f * 2, cy + f * 2)
    }

    private fun findFine(
        screen: Bitmap, tpl: Bitmap, need: Double,
        x0: Int, y0: Int, x1: Int, y1: Int
    ): Point? {
        val sg = gray(screen); val tg = gray(tpl)
        val sw = screen.width; val sh = screen.height
        val tw = tpl.width; val th = tpl.height
        val n = tw * th
        val budget = ((1.0 - need) * 255.0 * n).toLong()
        var best = Long.MAX_VALUE; var bx = -1; var by = -1
        val sx = max(0, x0); val sy = max(0, y0)
        val ex = min(sw - tw, x1); val ey = min(sh - th, y1)
        var y = sy
        while (y <= ey) {
            var x = sx
            while (x <= ex) {
                var sad = 0L
                var j = 0
                while (j < th) {
                    val sRow = (y + j) * sw + x
                    val tRow = j * tw
                    var i2 = 0
                    while (i2 < tw) {
                        sad += abs(sg[sRow + i2] - tg[tRow + i2])
                        i2++
                    }
                    if (sad > budget && sad > best) break
                    j++
                }
                if (sad < best) { best = sad; bx = x; by = y }
                x++
            }
            y++
        }
        if (bx < 0) return null
        val score = 1.0 - best.toDouble() / (255.0 * n)
        return if (score >= need) Point(bx + tw / 2, by + th / 2) else null
    }

    data class OcrItem(val text: String, val box: Rect)

    fun ocr(bmp: Bitmap, cb: (List<OcrItem>) -> Unit) {
        recognizer.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { res ->
                val out = mutableListOf<OcrItem>()
                for (block in res.textBlocks) {
                    for (line in block.lines) {
                        val r = line.boundingBox
                        if (r != null) out.add(OcrItem(line.text, r))
                    }
                }
                cb(out)
            }
            .addOnFailureListener { cb(emptyList()) }
    }
}
