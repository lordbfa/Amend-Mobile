package app.amend.messenger.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream

/**
 * Text written on a story photo. It becomes part of the picture itself, so everyone sees it the
 * same way, in any version of amend.
 */
object StoryText {
    enum class Place { TOP, MIDDLE, BOTTOM }

    /** Text colour, and the soft band behind it so it stays readable on any photo. */
    enum class Look(val text: Int, val band: Int) {
        LIGHT(0xFFFFFFFF.toInt(), 0x66000000),
        DARK(0xFF111111.toInt(), 0xB3FFFFFF.toInt()),
        LEAF(0xFFFFFFFF.toInt(), 0xCC1C7A4E.toInt()),
        SUN(0xFF1B1B1B.toInt(), 0xE6FFD54F.toInt()),
    }

    const val MAX_CHARS = 200

    /** Returns [jpeg] with [text] drawn on it (or [jpeg] itself if there's nothing to draw). */
    fun burn(jpeg: ByteArray, text: String, place: Place, look: Look): ByteArray {
        val words = text.trim().take(MAX_CHARS)
        if (words.isEmpty()) return jpeg
        val src = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return jpeg
        val bmp = src.copy(Bitmap.Config.ARGB_8888, true)
        if (bmp !== src) src.recycle()
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = look.text
            textSize = (minOf(w, h) * 0.075f).coerceAtLeast(18f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val maxWidth = (w * 0.84f).toInt()
        val layout = StaticLayout.Builder.obtain(words, 0, words.length, paint, maxWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.1f)
            .setMaxLines(6)
            .build()
        val pad = paint.textSize * 0.45f
        val boxW = (0 until layout.lineCount).maxOf { layout.getLineWidth(it) } + pad * 2
        val boxH = layout.height + pad * 2
        val top = when (place) {
            Place.TOP -> h * 0.08f
            Place.MIDDLE -> (h - boxH) / 2f
            Place.BOTTOM -> h * 0.92f - boxH
        }
        val canvas = Canvas(bmp)
        val band = RectF((w - boxW) / 2f, top, (w + boxW) / 2f, top + boxH)
        canvas.drawRoundRect(band, pad, pad, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.band })
        canvas.save()
        canvas.translate((w - maxWidth) / 2f, top + pad)
        layout.draw(canvas)
        canvas.restore()
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
        bmp.recycle()
        return out.toByteArray()
    }
}
