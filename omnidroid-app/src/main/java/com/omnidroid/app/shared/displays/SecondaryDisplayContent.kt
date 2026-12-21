package com.omnidroid.app.shared.displays

import android.app.Presentation
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.omnidroid.R
import com.omnidroid.lib.android.AppLanguage
import kotlin.math.roundToInt

internal enum class SecondaryDisplayMode { CHOOSER, METRICS, CONSOLE }

internal data class SecondaryDisplayState(
    val mode: SecondaryDisplayMode = SecondaryDisplayMode.CHOOSER,
    val consoleAspect: Float = 0f,
    val gameTitle: String? = null,
    val metrics: DoubleArray? = null,
)

internal class SecondaryDisplayContent(
    context: Context,
    private val onToggle: () -> Unit,
    private val onSurface: (Surface?) -> Unit,
    private val onTouch: (Int, Float, Float) -> Unit,
) : FrameLayout(context) {
    private var mode: SecondaryDisplayMode? = null
    private var consoleAspect = 0f
    private var console: SurfaceView? = null
    private var metrics: SecondaryMetricsView? = null
    private var chooserPanel: View? = null
    private var pointerId = MotionEvent.INVALID_POINTER_ID
    private var surface: Surface? = null

    fun render(state: SecondaryDisplayState) {
        if (mode != state.mode || consoleAspect != state.consoleAspect) {
            cancelTouch()
            mode = state.mode
            consoleAspect = state.consoleAspect
            removeAllViews()
            chooserPanel = null
            console = null
            metrics = null
            setBackgroundColor(
                if (state.mode == SecondaryDisplayMode.CONSOLE) {
                    Color.BLACK
                } else {
                    context.getColor(R.color.secondary_display_background)
                },
            )
            when (state.mode) {
                SecondaryDisplayMode.CHOOSER -> showChooser()
                SecondaryDisplayMode.METRICS -> {
                    val dashboard = SecondaryMetricsView(context)
                    metrics = dashboard
                    addView(dashboard, LayoutParams(-1, -1))
                    val returnLabel =
                        if (consoleAspect > 0f) {
                            R.string.displays_return_to_console
                        } else {
                            R.string.displays_return_to_modes
                        }
                    addToggle(
                        if (consoleAspect > 0f) R.drawable.ic_secondary_console else R.drawable.ic_secondary_back,
                        returnLabel,
                    )
                }
                SecondaryDisplayMode.CONSOLE -> showConsole()
            }
        }
        metrics?.update(state.gameTitle, state.metrics)
    }

    private fun showChooser() {
        val gap = context.dp(12)
        val buttons =
            LinearLayout(context).apply {
                gravity = Gravity.CENTER
                orientation = LinearLayout.HORIZONTAL
                val height = context.dp(88)
                addView(
                    modeButton(R.string.displays_metrics, R.drawable.ic_menu_settings, true),
                    LinearLayout.LayoutParams(0, height, 1f).apply { marginEnd = gap },
                )
                addView(
                    modeButton(R.string.displays_gamepad, R.drawable.ic_secondary_gamepad, false),
                    LinearLayout.LayoutParams(0, height, 1f),
                )
            }
        val panel =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(gap, context.dp(20), gap, context.dp(20))
                addView(chooserLogo(), LinearLayout.LayoutParams(context.dp(88), context.dp(78)))
                addView(
                    TextView(context).apply {
                        setText(R.string.displays_brand)
                        setTextColor(0xfff1f6f2.toInt())
                        textSize = 30f
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                    },
                    LinearLayout.LayoutParams(-1, -2),
                )
                addView(
                    TextView(context).apply {
                        setText(R.string.displays_welcome)
                        setTextColor(0xffb6c4ba.toInt())
                        textSize = 16f
                        gravity = Gravity.CENTER
                    },
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(4) },
                )
                addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(24) })
            }
        val center =
            FrameLayout(context).apply {
                addView(panel, LayoutParams(-1, -2, Gravity.CENTER))
            }
        chooserPanel = panel
        addView(
            ScrollView(context).apply {
                isFillViewport = true
                addView(center, LayoutParams(-1, -2))
            },
            LayoutParams(-1, -1),
        )
    }

    private fun chooserLogo() =
        FrameLayout(context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.omnidroid_launcher_foreground)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LayoutParams(context.dp(144), context.dp(144), Gravity.CENTER),
            )
        }

    private fun modeButton(
        label: Int,
        icon: Int,
        enabled: Boolean,
    ) = Button(context, null, android.R.attr.borderlessButtonStyle).apply {
        isAllCaps = false
        setText(label)
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        textSize = 15f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        includeFontPadding = false
        val padding = context.dp(12)
        setPadding(padding, padding, padding, padding)
        val tint = if (enabled) 0xff8ce3ae.toInt() else 0xffa6b3ab.toInt()
        setTextColor(if (enabled) 0xffe3f7e9.toInt() else tint)
        val drawable =
            checkNotNull(context.getDrawable(icon)).mutate().apply {
                setTint(tint)
                setBounds(0, 0, context.dp(24), context.dp(24))
            }
        setCompoundDrawables(null, drawable, null, null)
        compoundDrawablePadding = context.dp(8)
        background = context.displayTile(if (enabled) 0xff203b2e.toInt() else 0xff222b26.toInt(), tint)
        if (!enabled) {
            contentDescription = context.getString(R.string.displays_mode_unavailable, context.getString(label))
        }
        if (enabled) setOnClickListener { onToggle() }
        isEnabled = enabled
        isFocusable = enabled
    }

    private fun showConsole() {
        console =
            SurfaceView(context).also { view ->
                view.holder.addCallback(
                    object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = Unit

                        override fun surfaceChanged(
                            holder: SurfaceHolder,
                            format: Int,
                            width: Int,
                            height: Int,
                        ) {
                            if (view !== console) return
                            surface = holder.surface
                            onSurface(surface)
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            if (surface !== holder.surface) return
                            cancelTouch()
                            surface = null
                            onSurface(null)
                        }
                    },
                )
                view.setOnTouchListener { _, event -> dispatchConsoleTouch(view, event) }
                addView(view, LayoutParams(1, 1, Gravity.CENTER))
            }
        addToggle(R.drawable.ic_menu_settings, R.string.displays_metrics)
    }

    private fun addToggle(
        icon: Int,
        label: Int,
    ) {
        val button =
            ImageButton(context).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(ACCENT)
                contentDescription = context.getString(label)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) tooltipText = contentDescription
                background = context.displayTile(0xf21a2829.toInt(), ACCENT)
                setOnClickListener { onToggle() }
            }
        addView(
            button,
            LayoutParams(context.dp(48), context.dp(48), Gravity.TOP or Gravity.END).apply {
                setMargins(context.dp(10), context.dp(10), context.dp(10), 0)
            },
        )
    }

    private fun dispatchConsoleTouch(
        view: View,
        event: MotionEvent,
    ): Boolean {
        val action = event.actionMasked
        val index =
            when (action) {
                MotionEvent.ACTION_DOWN -> {
                    pointerId = event.getPointerId(0)
                    0
                }
                MotionEvent.ACTION_CANCEL -> {
                    cancelTouch()
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (event.getPointerId(event.actionIndex) != pointerId) return true
                    event.actionIndex
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> event.findPointerIndex(pointerId)
                else -> return true
            }
        if (index < 0) return true
        val x = (event.getX(index) / view.width.coerceAtLeast(1)).coerceIn(0f, 1f)
        val y = (event.getY(index) / view.height.coerceAtLeast(1)).coerceIn(0f, 1f)
        val forwardedAction = if (action == MotionEvent.ACTION_POINTER_UP) MotionEvent.ACTION_UP else action
        onTouch(forwardedAction, x, y)
        if (forwardedAction == MotionEvent.ACTION_UP) pointerId = MotionEvent.INVALID_POINTER_ID
        return true
    }

    private fun cancelTouch() {
        if (pointerId == MotionEvent.INVALID_POINTER_ID) return
        pointerId = MotionEvent.INVALID_POINTER_ID
        onTouch(MotionEvent.ACTION_CANCEL, 0f, 0f)
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        chooserPanel?.layoutParams?.width = minOf(width, context.dp(440))
        console?.layoutParams?.apply {
            this.width = minOf(width, (height * consoleAspect).roundToInt()).coerceAtLeast(1)
            this.height = (this.width / consoleAspect).roundToInt().coerceAtLeast(1)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

internal const val ACCENT = 0xffc2f970.toInt()
internal const val MUTED = 0xffaebaca.toInt()

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

internal fun Context.displayTile(
    fill: Int,
    tint: Int,
) = RippleDrawable(
    ColorStateList.valueOf((tint and 0x00ffffff) or 0x40000000),
    GradientDrawable().apply {
        setColor(fill)
        setStroke(dp(1), (tint and 0x00ffffff) or 0x46000000)
        cornerRadius = dp(16).toFloat()
    },
    null,
)

internal class SecondaryDisplayPresentation(
    context: Context,
    display: Display,
    onToggle: () -> Unit,
    onSurface: (Surface?) -> Unit,
    onTouch: (Int, Float, Float) -> Unit,
) : Presentation(context, display) {
    val content = SecondaryDisplayContent(AppLanguage.wrap(this.context), onToggle, onSurface, onTouch)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.configureSecondaryDisplayWindow()
        setContentView(content)
    }
}

@Suppress("DEPRECATION")
internal fun Window.configureSecondaryDisplayWindow() {
    // Touch works on the extra screen without taking key/controller focus from the game.
    addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    setBackgroundDrawableResource(R.color.secondary_display_background)
    decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
        View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
    setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
}
