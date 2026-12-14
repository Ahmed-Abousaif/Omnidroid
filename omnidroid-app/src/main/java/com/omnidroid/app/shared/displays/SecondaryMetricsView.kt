package com.omnidroid.app.shared.displays

import android.app.ActivityManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.omnidroid.R
import kotlin.math.roundToInt

internal class SecondaryMetricsView(
    context: Context,
) : ScrollView(context) {
    private val memory = context.getSystemService(ActivityManager::class.java)
    private val battery = context.getSystemService(BatteryManager::class.java)
    private val memoryInfo = ActivityManager.MemoryInfo()
    private val defaultValue = context.getString(R.string.displays_metrics_unavailable)
    private val subtitle = text(14f, MUTED)
    private val fps = text(34f, ACCENT, true)
    private val frameTime = text(22f, Color.WHITE, true)
    private val batteryValue = text(22f, Color.WHITE, true)
    private val memoryValue = text(22f, Color.WHITE, true)
    private val chart = FrameRateChart(context)
    private val panel = LinearLayout(context)
    private var lastTitle: String? = null
    private var lastSample: DoubleArray? = null

    init {
        isFillViewport = true
        overScrollMode = OVER_SCROLL_NEVER
        panel.apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(20), context.dp(16), context.dp(20), context.dp(16))
            addView(text(27f, Color.WHITE, true).apply { setText(R.string.displays_metrics) })
            addView(subtitle, LinearLayout.LayoutParams(-1, -2).apply { marginEnd = context.dp(48) })
            addView(
                tile(R.string.displays_metrics_fps, fps).apply {
                    addView(chart, LinearLayout.LayoutParams(-1, context.dp(44)))
                },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(14) },
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    listOf(
                        tile(R.string.displays_metrics_frame_time, frameTime),
                        tile(R.string.displays_metrics_battery, batteryValue),
                        tile(R.string.displays_metrics_memory, memoryValue),
                    ).forEachIndexed { index, tile ->
                        addView(
                            tile,
                            LinearLayout.LayoutParams(0, -1, 1f).apply {
                                if (index > 0) marginStart = context.dp(8)
                            },
                        )
                    }
                },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(8) },
            )
        }
        addView(
            FrameLayout(context).apply { addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)) },
            FrameLayout.LayoutParams(-1, -2),
        )
    }

    private val refreshDevice =
        object : Runnable {
            override fun run() {
                if (!isAttachedToWindow) return
                val charge = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                batteryValue.text = if (charge in 0..100) percent(charge) else defaultValue
                memory.getMemoryInfo(memoryInfo)
                memoryValue.text =
                    if (memoryInfo.totalMem > 0) {
                        percent((100.0 - 100.0 * memoryInfo.availMem / memoryInfo.totalMem).roundToInt())
                    } else {
                        defaultValue
                    }
                postDelayed(this, 2000)
            }
        }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshDevice.run()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(refreshDevice)
        super.onDetachedFromWindow()
    }

    fun update(
        title: String?,
        sample: DoubleArray?,
    ) {
        subtitle.text = title ?: context.getString(R.string.displays_metrics_idle)
        val rate = sample?.getOrNull(4)?.takeIf { it.isFinite() && it > 0 }
        val interval = sample?.getOrNull(3)?.takeIf { it.isFinite() && it > 0 }
        fps.text = rate?.let { context.getString(R.string.displays_metrics_fps_value, it) } ?: defaultValue
        frameTime.text =
            interval?.let { context.getString(R.string.displays_metrics_frame_time_value, it) } ?: defaultValue
        if (title != lastTitle || sample == null) chart.clear()
        if (rate != null && sample !== lastSample) chart.add(rate.toFloat())
        lastTitle = title
        lastSample = sample
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        panel.layoutParams.width = minOf(MeasureSpec.getSize(widthMeasureSpec), context.dp(660))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun text(
        size: Float,
        color: Int,
        bold: Boolean = false,
    ) = TextView(context).apply {
        textSize = size
        setTextColor(color)
        includeFontPadding = false
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun tile(
        label: Int,
        value: TextView,
    ) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background =
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xff1a292b.toInt(), 0xff19202b.toInt()),
            ).apply {
                cornerRadius = context.dp(14).toFloat()
                setStroke(context.dp(1), 0xff35434b.toInt())
            }
        val padding = context.dp(11)
        setPadding(padding, padding, padding, padding)
        addView(text(12f, MUTED).apply { setText(label) })
        addView(value, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(5) })
    }

    private fun percent(value: Int) = context.getString(R.string.displays_metrics_percent, value)
}

private class FrameRateChart(
    context: Context,
) : View(context) {
    private val samples = ArrayDeque<Float>()
    private val line = Path()
    private val fill = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun add(value: Float) {
        if (samples.size == 30) samples.removeFirst()
        samples.addLast(value)
        invalidate()
    }

    fun clear() {
        samples.clear()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val bottom = height.toFloat() - 2f
        val step = width.toFloat() / 29
        paint.color = 0xff35434b.toInt()
        paint.strokeWidth = context.dp(1).toFloat()
        for (row in 1..3) {
            val y = bottom * row / 3
            canvas.drawLine(0f, y, width.toFloat(), y, paint)
        }
        if (samples.isEmpty()) return
        val ceiling = maxOf(60f, samples.max())
        val start = step * (30 - samples.size)
        line.rewind()
        samples.forEachIndexed { index, sample ->
            val x = start + index * step
            val y = bottom - (bottom - 2f) * sample / ceiling
            if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        fill.set(line)
        fill.lineTo(width.toFloat(), bottom)
        fill.lineTo(start, bottom)
        fill.close()
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 0x55c2f970, 0x08c2f970, Shader.TileMode.CLAMP)
        canvas.drawPath(fill, paint)
        paint.shader = null
        paint.color = ACCENT
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = context.dp(2).toFloat()
        paint.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(line, paint)
        paint.style = Paint.Style.FILL
    }
}
