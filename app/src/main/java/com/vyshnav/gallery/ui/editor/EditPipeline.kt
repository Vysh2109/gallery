package com.vyshnav.gallery.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class Rect01(val l: Float = 0f, val t: Float = 0f, val r: Float = 1f, val b: Float = 1f) {
    val w get() = r - l
    val h get() = b - t
    val isFull get() = l <= 0.001f && t <= 0.001f && r >= 0.999f && b >= 0.999f
}

data class Geometry(
    val rotation: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val straighten: Float = 0f,
    val crop: Rect01 = Rect01(),
)

data class Adjust(
    val exposure: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    val vignette: Float = 0f,
)

enum class AdjustKind(val label: String) {
    EXPOSURE("Exposure"), BRIGHTNESS("Brightness"), CONTRAST("Contrast"), HIGHLIGHTS("Highlights"),
    SHADOWS("Shadows"), SATURATION("Saturation"), WARMTH("Warmth"), TINT("Tint"), VIGNETTE("Vignette");

    fun get(a: Adjust): Float = when (this) {
        EXPOSURE -> a.exposure; BRIGHTNESS -> a.brightness; CONTRAST -> a.contrast
        HIGHLIGHTS -> a.highlights; SHADOWS -> a.shadows; SATURATION -> a.saturation
        WARMTH -> a.warmth; TINT -> a.tint; VIGNETTE -> a.vignette
    }

    fun set(a: Adjust, v: Float): Adjust = when (this) {
        EXPOSURE -> a.copy(exposure = v); BRIGHTNESS -> a.copy(brightness = v); CONTRAST -> a.copy(contrast = v)
        HIGHLIGHTS -> a.copy(highlights = v); SHADOWS -> a.copy(shadows = v); SATURATION -> a.copy(saturation = v)
        WARMTH -> a.copy(warmth = v); TINT -> a.copy(tint = v); VIGNETTE -> a.copy(vignette = v)
    }

    val min: Float get() = if (this == VIGNETTE) 0f else -1f
}

sealed interface Mark {
    data class Stroke(val points: List<Pair<Float, Float>>, val color: Int, val widthFrac: Float, val highlighter: Boolean) : Mark
    data class TextMark(val text: String, val x: Float, val y: Float, val color: Int, val sizeFrac: Float) : Mark
}

/** Color filters, all expressed as 4x5 color matrices on 0..255 values. */
enum class Filter(val label: String) {
    ORIGINAL("Original"), VIVID("Vivid"), WARM("Warm"), COOL("Cool"), FILM("Film"), TEAL_ORANGE("Cinema"),
    PASTEL("Pastel"), FADE("Fade"), MATTE("Matte"), VINTAGE("Vintage"), SEPIA("Sepia"), MONO("Mono"), NOIR("Noir");

    fun matrix(): FloatArray = when (this) {
        ORIGINAL -> identity()
        VIVID -> concat(contrastM(1.12f), saturationM(1.4f))
        WARM -> floatArrayOf(1.08f, 0f, 0f, 0f, 10f, 0f, 1.02f, 0f, 0f, 4f, 0f, 0f, 0.88f, 0f, -6f, 0f, 0f, 0f, 1f, 0f)
        COOL -> floatArrayOf(0.9f, 0f, 0f, 0f, -6f, 0f, 1.0f, 0f, 0f, 2f, 0f, 0f, 1.1f, 0f, 12f, 0f, 0f, 0f, 1f, 0f)
        FILM -> concat(
            floatArrayOf(1.04f, 0f, 0f, 0f, 12f, 0f, 1.0f, 0f, 0f, 8f, 0f, 0f, 0.92f, 0f, 14f, 0f, 0f, 0f, 1f, 0f),
            concat(contrastM(0.92f), saturationM(0.85f)),
        )
        TEAL_ORANGE -> concat(
            floatArrayOf(1.12f, -0.06f, 0f, 0f, 4f, 0f, 1.0f, 0.02f, 0f, 0f, -0.12f, 0.04f, 1.1f, 0f, 14f, 0f, 0f, 0f, 1f, 0f),
            contrastM(1.08f),
        )
        PASTEL -> concat(liftM(28f), concat(contrastM(0.88f), saturationM(0.7f)))
        FADE -> concat(liftM(22f), concat(contrastM(0.85f), saturationM(0.8f)))
        MATTE -> concat(liftM(18f), concat(contrastM(0.92f), saturationM(0.92f)))
        VINTAGE -> concat(liftM(16f), concat(mix(sepiaM(), 0.45f), contrastM(0.9f)))
        SEPIA -> sepiaM()
        MONO -> saturationM(0f)
        NOIR -> concat(contrastM(1.4f), saturationM(0f))
    }

    companion object {
        fun identity() = floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)

        /** Returns a∘b: applies b first, then a. */
        fun concat(a: FloatArray, b: FloatArray): FloatArray {
            val out = FloatArray(20)
            for (row in 0 until 4) {
                for (col in 0 until 5) {
                    var v = if (col == 4) a[row * 5 + 4] else 0f
                    for (k in 0 until 4) v += a[row * 5 + k] * b[k * 5 + col]
                    out[row * 5 + col] = v
                }
            }
            return out
        }

        fun saturationM(s: Float): FloatArray {
            val lr = 0.2126f; val lg = 0.7152f; val lb = 0.0722f
            val i = 1 - s
            return floatArrayOf(
                lr * i + s, lg * i, lb * i, 0f, 0f,
                lr * i, lg * i + s, lb * i, 0f, 0f,
                lr * i, lg * i, lb * i + s, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            )
        }

        fun contrastM(c: Float): FloatArray {
            val t = 128f * (1 - c)
            return floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f)
        }

        fun liftM(v: Float) = floatArrayOf(1f, 0f, 0f, 0f, v, 0f, 1f, 0f, 0f, v, 0f, 0f, 1f, 0f, v, 0f, 0f, 0f, 1f, 0f)

        fun sepiaM() = floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )

        fun mix(m: FloatArray, amount: Float): FloatArray {
            val id = identity()
            return FloatArray(20) { id[it] + (m[it] - id[it]) * amount }
        }
    }
}

object EditPipeline {

    fun load(context: Context, uri: Uri, maxSide: Int): Bitmap? = try {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val longest = max(w, h)
            if (longest > maxSide) {
                val s = maxSide.toFloat() / longest
                decoder.setTargetSize((w * s).roundToInt().coerceAtLeast(1), (h * s).roundToInt().coerceAtLeast(1))
            }
        }
    } catch (e: Exception) {
        null
    }

    fun scaled(src: Bitmap, maxSide: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxSide) return src
        val s = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(src, (src.width * s).roundToInt(), (src.height * s).roundToInt(), true)
    }

    /** Rotation, flips and straighten (zoomed to fill so no empty corners). Crop is separate. */
    fun geometry(src: Bitmap, g: Geometry): Bitmap {
        var bmp = src
        if (g.rotation % 360 != 0 || g.flipH || g.flipV) {
            val m = Matrix()
            m.postScale(if (g.flipH) -1f else 1f, if (g.flipV) -1f else 1f)
            m.postRotate(g.rotation.toFloat())
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        if (abs(g.straighten) > 0.05f) {
            val w = bmp.width.toFloat()
            val h = bmp.height.toFloat()
            val rad = Math.toRadians(abs(g.straighten).toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            val scale = max(c + (h / w) * s, c + (w / h) * s)
            val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.translate(w / 2, h / 2)
            canvas.rotate(g.straighten)
            canvas.scale(scale, scale)
            canvas.translate(-w / 2, -h / 2)
            canvas.drawBitmap(bmp, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            bmp = out
        }
        return bmp
    }

    fun crop(src: Bitmap, r: Rect01): Bitmap {
        if (r.isFull) return src
        val x = (r.l * src.width).roundToInt().coerceIn(0, src.width - 1)
        val y = (r.t * src.height).roundToInt().coerceIn(0, src.height - 1)
        val w = (r.w * src.width).roundToInt().coerceIn(1, src.width - x)
        val h = (r.h * src.height).roundToInt().coerceIn(1, src.height - y)
        return Bitmap.createBitmap(src, x, y, w, h)
    }

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    /** Applies tone (LUT), color matrix and vignette. Returns a new bitmap. */
    fun color(src: Bitmap, a: Adjust, filter: Filter): Bitmap {
        val noTone = a.exposure == 0f && a.brightness == 0f && a.contrast == 0f && a.highlights == 0f && a.shadows == 0f
        val noColor = a.saturation == 0f && a.warmth == 0f && a.tint == 0f && filter == Filter.ORIGINAL
        if (noTone && noColor && a.vignette == 0f) return src

        val lut = IntArray(256) { v ->
            var x = v / 255f
            x *= 2f.pow(a.exposure * 1.5f)
            x += a.brightness * 0.2f
            x = (x - 0.5f) * (1f + a.contrast * 0.6f) + 0.5f
            x += a.highlights * 0.25f * smoothstep(0.45f, 1f, x)
            x += a.shadows * 0.25f * (1f - smoothstep(0f, 0.55f, x))
            (x.coerceIn(0f, 1f) * 255f).roundToInt()
        }

        val warm = a.warmth * 22f
        val tint = a.tint * 18f
        val adjustM = floatArrayOf(
            1f, 0f, 0f, 0f, warm + tint * 0.5f,
            0f, 1f, 0f, 0f, -tint,
            0f, 0f, 1f, 0f, -warm + tint * 0.5f,
            0f, 0f, 0f, 1f, 0f,
        )
        val m = Filter.concat(filter.matrix(), Filter.concat(adjustM, Filter.saturationM(1f + a.saturation)))

        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val cx = w / 2f
        val cy = h / 2f
        val maxD = sqrt(cx * cx + cy * cy)
        val vig = a.vignette
        for (y in 0 until h) {
            val dy = y - cy
            for (x in 0 until w) {
                val i = y * w + x
                val c = px[i]
                val alpha = c ushr 24
                var r = lut[(c shr 16) and 0xff].toFloat()
                var g = lut[(c shr 8) and 0xff].toFloat()
                var b = lut[c and 0xff].toFloat()
                if (!noColor) {
                    val nr = m[0] * r + m[1] * g + m[2] * b + m[4]
                    val ng = m[5] * r + m[6] * g + m[7] * b + m[9]
                    val nb = m[10] * r + m[11] * g + m[12] * b + m[14]
                    r = nr; g = ng; b = nb
                }
                if (vig > 0f) {
                    val dx = x - cx
                    val d = sqrt(dx * dx + dy * dy) / maxD
                    val f = 1f - vig * 0.75f * smoothstep(0.35f, 1.05f, d)
                    r *= f; g *= f; b *= f
                }
                val ri = r.roundToInt().coerceIn(0, 255)
                val gi = g.roundToInt().coerceIn(0, 255)
                val bi = b.roundToInt().coerceIn(0, 255)
                px[i] = (alpha shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    fun drawMarks(src: Bitmap, marks: List<Mark>): Bitmap {
        if (marks.isEmpty()) return src
        val out = if (src.isMutable) src else src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        for (mark in marks) {
            when (mark) {
                is Mark.Stroke -> {
                    if (mark.points.isEmpty()) continue
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                        strokeWidth = mark.widthFrac * w
                        color = mark.color
                        if (mark.highlighter) alpha = 110
                    }
                    val path = Path()
                    mark.points.forEachIndexed { i, (x, y) ->
                        if (i == 0) path.moveTo(x * w, y * h) else path.lineTo(x * w, y * h)
                    }
                    if (mark.points.size == 1) path.lineTo(mark.points[0].first * w + 0.1f, mark.points[0].second * h)
                    canvas.drawPath(path, paint)
                }
                is Mark.TextMark -> {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = mark.color
                        textSize = mark.sizeFrac * w
                        textAlign = Paint.Align.CENTER
                        isFakeBoldText = true
                        setShadowLayer(textSize * 0.06f, 0f, textSize * 0.03f, 0x66000000)
                    }
                    val fm = paint.fontMetrics
                    canvas.drawText(mark.text, mark.x * w, mark.y * h - (fm.ascent + fm.descent) / 2, paint)
                }
            }
        }
        return out
    }

    fun full(src: Bitmap, g: Geometry, a: Adjust, f: Filter, marks: List<Mark>): Bitmap =
        drawMarks(color(crop(geometry(src, g.copy(crop = Rect01())), g.crop), a, f), marks)

}
