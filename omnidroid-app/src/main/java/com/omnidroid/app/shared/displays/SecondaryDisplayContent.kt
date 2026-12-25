package com.omnidroid.app.shared.displays

import android.app.Presentation
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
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
import android.widget.FrameLayout
import android.widget.ImageButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.omnidroid.R
import com.omnidroid.lib.android.AppLanguage
import kotlin.math.roundToInt

internal enum class SecondaryDisplayMode {
    /** The logo and a hint that the app is on the other screen. */
    LOOK_UP,

    /** The library's selected game. */
    DETAILS,

    /** The running game's metrics and quick settings. */
    DASHBOARD,

    /** The touch screen of a DS, 3DS or Wii U game. */
    CONSOLE,
}

internal data class SecondaryDisplayState(
    val mode: SecondaryDisplayMode = SecondaryDisplayMode.LOOK_UP,
    val consoleAspect: Float = 0f,
    val gameTitle: String? = null,
    val game: GameDashboardState? = null,
)

/** What a window on an extra display asks of the coordinator. */
internal interface SecondaryDisplayActions {
    /** Switches a dual-screen game between its touch screen and the dashboard. */
    fun toggleDashboard()

    fun showSurface(surface: Surface?)

    fun touch(
        action: Int,
        x: Float,
        y: Float,
    )

    fun command(command: GameCommand)
}

internal class SecondaryDisplayContent(
    context: Context,
    private val actions: SecondaryDisplayActions,
) : FrameLayout(context) {
    private var state by mutableStateOf(SecondaryDisplayState())
    private var consoleAspect = 0f
    private var console: SurfaceView? = null
    private var pointerId = MotionEvent.INVALID_POINTER_ID
    private var surface: Surface? = null
    private var owner: ComposeOwner? = null

    init {
        showPage()
    }

    fun render(next: SecondaryDisplayState) {
        val showConsole = next.mode == SecondaryDisplayMode.CONSOLE
        val changed = showConsole != (console != null) || (showConsole && next.consoleAspect != consoleAspect)
        state = next
        consoleAspect = next.consoleAspect
        if (!changed) return
        cancelTouch()
        removeAllViews()
        console = null
        if (showConsole) showConsole() else showPage()
    }

    private fun showPage() {
        setBackgroundColor(context.getColor(R.color.secondary_display_background))
        addView(
            ComposeView(context).apply { setContent { SecondaryDisplayPage(state, actions) } },
            LayoutParams(-1, -1),
        )
    }

    // Compose needs these owners, and neither a Presentation nor a plain Activity has them. The
    // window's own ones also keep the page alive while the activity behind it is stopped.
    override fun onAttachedToWindow() {
        val attached = ComposeOwner().also { owner = it }
        setViewTreeLifecycleOwner(attached)
        setViewTreeSavedStateRegistryOwner(attached)
        setViewTreeViewModelStoreOwner(attached)
        attached.start()
        super.onAttachedToWindow()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        owner?.stop()
        owner = null
    }

    private fun showConsole() {
        setBackgroundColor(Color.BLACK)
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
                            actions.showSurface(surface)
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            if (surface !== holder.surface) return
                            cancelTouch()
                            surface = null
                            actions.showSurface(null)
                        }
                    },
                )
                view.setOnTouchListener { _, event -> dispatchConsoleTouch(view, event) }
                addView(view, LayoutParams(1, 1, Gravity.CENTER))
            }
        addDashboardButton()
    }

    private fun addDashboardButton() {
        val button =
            ImageButton(context).apply {
                setImageResource(R.drawable.ic_menu_settings)
                imageTintList = ColorStateList.valueOf(Color.WHITE)
                contentDescription = context.getString(R.string.displays_metrics)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) tooltipText = contentDescription
                background = context.chromeButton()
                setOnClickListener { actions.toggleDashboard() }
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
        actions.touch(forwardedAction, x, y)
        if (forwardedAction == MotionEvent.ACTION_UP) pointerId = MotionEvent.INVALID_POINTER_ID
        return true
    }

    private fun cancelTouch() {
        if (pointerId == MotionEvent.INVALID_POINTER_ID) return
        pointerId = MotionEvent.INVALID_POINTER_ID
        actions.touch(MotionEvent.ACTION_CANCEL, 0f, 0f)
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        console?.layoutParams?.apply {
            this.width = minOf(width, (height * consoleAspect).roundToInt()).coerceAtLeast(1)
            this.height = (this.width / consoleAspect).roundToInt().coerceAtLeast(1)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

private class ComposeOwner :
    SavedStateRegistryOwner,
    ViewModelStoreOwner {
    private val savedState = SavedStateRegistryController.create(this)
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    fun start() {
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}

private fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

/** The app's dark icon button, for a view outside Compose. */
private fun Context.chromeButton() =
    RippleDrawable(
        ColorStateList.valueOf(0x24ffffff),
        GradientDrawable().apply {
            setColor(0xf22a2a2a.toInt())
            setStroke(dp(1), 0xff3a3a3a.toInt())
            cornerRadius = dp(12).toFloat()
        },
        null,
    )

internal class SecondaryDisplayPresentation(
    context: Context,
    display: Display,
    actions: SecondaryDisplayActions,
) : Presentation(context, display) {
    val content = SecondaryDisplayContent(AppLanguage.wrap(this.context), actions)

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
