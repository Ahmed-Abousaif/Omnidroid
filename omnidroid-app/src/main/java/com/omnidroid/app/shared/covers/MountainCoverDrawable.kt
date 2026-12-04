package com.omnidroid.app.shared.covers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import kotlin.math.min

/**
 * Local artwork for an absent cover. Each landscape is rasterized once and shared between games.
 * Titles are laid out on first draw so successful requests never prepare fallback artwork.
 */
internal class MountainCoverDrawable(
    private val title: String,
    private val seed: Int,
) : Drawable() {
    private var scene: Bitmap? = null
    private var titleLayout: StaticLayout? = null
    private var layerPaint: Paint? = null

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val artwork = scene ?: scenes[seed.mod(scenes.size)].value.also { scene = it }
        val label = titleLayout ?: checkNotNull(titleLayouts.get(title)).also { titleLayout = it }
        val width = bounds.width().toFloat()
        val height = bounds.height().toFloat()
        val uniformScale = min(width / ART_WIDTH, height / ART_HEIGHT)
        val save = canvas.save()
        layerPaint?.let { paint ->
            if (paint.alpha != 255 || paint.colorFilter != null) {
                canvas.saveLayer(
                    bounds.left.toFloat(),
                    bounds.top.toFloat(),
                    bounds.right.toFloat(),
                    bounds.bottom.toFloat(),
                    paint,
                )
            }
        }

        canvas.drawBitmap(artwork, null, bounds, bitmapPaint)
        canvas.translate(bounds.left + (width - TITLE_WIDTH * uniformScale) / 2f, bounds.top + height * 0.085f)
        canvas.scale(uniformScale, uniformScale)
        label.draw(canvas)
        canvas.restoreToCount(save)
    }

    override fun getAlpha(): Int = layerPaint?.alpha ?: 255

    override fun setAlpha(alpha: Int) {
        if (alpha == getAlpha()) return
        val paint = layerPaint ?: Paint().also { layerPaint = it }
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun getColorFilter(): ColorFilter? = layerPaint?.colorFilter

    override fun setColorFilter(colorFilter: ColorFilter?) {
        if (colorFilter == getColorFilter()) return
        val paint = layerPaint ?: Paint().also { layerPaint = it }
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Drawable")
    override fun getOpacity(): Int = if (getAlpha() == 255 && getColorFilter() == null) PixelFormat.OPAQUE else PixelFormat.TRANSLUCENT
}

private const val ART_WIDTH = 320f
private const val ART_HEIGHT = 480f
private const val TITLE_WIDTH = 272
private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

private val titleLayouts by lazy(LazyThreadSafetyMode.NONE) {
    object : LruCache<String, StaticLayout>(128) {
        private val paint =
            TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = 0xfff5f1e9.toInt()
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                textSize = 25f
            }

        override fun create(key: String): StaticLayout =
            StaticLayout.Builder
                .obtain(key, 0, key.length, paint, TITLE_WIDTH)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setMaxLines(2)
                .build()
    }
}

private fun mountainScene(
    @ColorInt sky: Int,
    @ColorInt ground: Int,
    @ColorInt light: Int,
    sunX: Float,
    peakOffset: Float,
): Lazy<Bitmap> =
    lazy(LazyThreadSafetyMode.NONE) {
        val bitmap = Bitmap.createBitmap(256, 384, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(bitmap.width / ART_WIDTH, bitmap.height / ART_HEIGHT)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, ART_HEIGHT, sky, ground, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, ART_WIDTH, ART_HEIGHT, paint)
        paint.shader = null
        paint.color = light
        canvas.drawCircle(sunX, 286f, 53f, paint)
        val ridge = Path()
        repeat(3) { layer ->
            ridge.rewind()
            val y = 351f + layer * 34f
            ridge.moveTo(0f, y)
            ridge.lineTo(65f, y - 56f + layer * 8f)
            ridge.lineTo(119f, y - 25f)
            ridge.lineTo(186f, y - 72f + peakOffset)
            ridge.lineTo(251f, y - 38f)
            ridge.lineTo(ART_WIDTH, y - 63f + layer * 4f)
            if (layer == 0) {
                paint.color = ColorUtils.blendARGB(light, ground, 0.28f)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.8f
                canvas.drawPath(ridge, paint)
                paint.style = Paint.Style.FILL
            }
            ridge.lineTo(ART_WIDTH, ART_HEIGHT)
            ridge.lineTo(0f, ART_HEIGHT)
            ridge.close()
            paint.color = ColorUtils.blendARGB(ground, 0xff000000.toInt(), layer * 0.17f)
            canvas.drawPath(ridge, paint)
        }
        bitmap.setHasAlpha(false)
        bitmap
    }

private val scenes by lazy(LazyThreadSafetyMode.NONE) {
    listOf(
        mountainScene(0xff63482c.toInt(), 0xff352437.toInt(), 0xffffd689.toInt(), 137f, -22f),
        mountainScene(0xff3a2264.toInt(), 0xff191331.toInt(), 0xfffdad65.toInt(), 198f, -15f),
        mountainScene(0xff3c2340.toInt(), 0xff2a1b1b.toInt(), 0xffff9669.toInt(), 111f, -8f),
        mountainScene(0xff175b6f.toInt(), 0xff142a4b.toInt(), 0xff94eee0.toInt(), 213f, 0f),
        mountainScene(0xff353e72.toInt(), 0xff1d2845.toInt(), 0xff9ad7f1.toInt(), 152f, 7f),
        mountainScene(0xff814041.toInt(), 0xff461937.toInt(), 0xfffed085.toInt(), 175f, 14f),
        mountainScene(0xff2b4f39.toInt(), 0xff243232.toInt(), 0xffc3ec7d.toInt(), 160f, 21f),
    )
}
