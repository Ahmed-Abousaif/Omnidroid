package org.yuzu.yuzu_emu.applets.keyboard

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.annotation.Keep
import androidx.core.content.getSystemService
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.DialogWidth
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogAction
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogHandle
import com.omnidroid.app.mobile.shared.compose.dialog.showOmnidroidDialog
import com.omnidroid.app.shared.game.view.GameTextInputField
import org.yuzu.yuzu_emu.NativeLibrary
import timber.log.Timber
import java.io.Serializable
import java.util.concurrent.CompletableFuture

@Keep
object SoftwareKeyboard {
    private const val OK = 0
    private const val CANCEL = 1
    private const val NUMBER_PAD = 1
    private const val PASSWORD = 1

    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var host: Host? = null

    private class Host(
        val activity: Activity,
    ) {
        var request: Request? = null
        var inlineTextLength = 0
    }

    private class Request(
        val config: KeyboardConfig,
        val inline: Boolean,
    ) {
        val result = CompletableFuture<KeyboardData>()
        var dismiss: (() -> Unit)? = null
    }

    internal fun attach(activity: Activity) {
        synchronized(lock) {
            host?.let(::cancelRequest)
            host = Host(activity)
        }
    }

    internal fun detach(activity: Activity) {
        synchronized(lock) {
            val current = host?.takeIf { it.activity === activity } ?: return
            host = null
            cancelRequest(current)
        }
    }

    private fun cancelRequest(current: Host) {
        val request = current.request ?: return
        current.request = null
        request.result.complete(KeyboardData(CANCEL, ""))
        main.post { request.dismiss?.invoke() }
    }

    @Keep
    data class KeyboardConfig(
        var ok_text: String? = null,
        var header_text: String? = null,
        var sub_text: String? = null,
        var guide_text: String? = null,
        var initial_text: String? = null,
        var left_optional_symbol_key: Short = 0,
        var right_optional_symbol_key: Short = 0,
        var max_text_length: Int = 0,
        var min_text_length: Int = 0,
        var initial_cursor_position: Int = 0,
        var type: Int = 0,
        var password_mode: Int = 0,
        var text_draw_type: Int = 0,
        var key_disable_flags: Int = 0,
        var use_blur_background: Boolean = false,
        var enable_backspace_button: Boolean = false,
        var enable_return_button: Boolean = false,
        var disable_cancel_button: Boolean = false,
    ) : Serializable

    @Keep
    data class KeyboardData(
        var result: Int = 0,
        var text: String = "",
    )

    @JvmStatic
    fun executeNormal(config: KeyboardConfig): KeyboardData {
        // Eden waits on a native worker for this result. The UI thread must remain free.
        if (Looper.myLooper() == Looper.getMainLooper()) return KeyboardData(CANCEL, "")
        val request = enqueue(config, inline = false) ?: return KeyboardData(CANCEL, "")
        return try {
            request.result.get()
        } catch (_: InterruptedException) {
            synchronized(lock) {
                host?.takeIf { it.request === request }?.let(::cancelRequest)
            }
            Thread.currentThread().interrupt()
            KeyboardData(CANCEL, "")
        }
    }

    @JvmStatic
    fun executeInline(config: KeyboardConfig) {
        enqueue(config, inline = true)
    }

    private fun enqueue(
        config: KeyboardConfig,
        inline: Boolean,
    ): Request? =
        synchronized(lock) {
            val current = host ?: return null
            cancelRequest(current)
            Request(config, inline).also { request ->
                current.request = request
                main.post {
                    if (!request.result.isDone) {
                        runCatching { show(current, request) }.onFailure {
                            Timber.w(it, "Could not display the Switch keyboard")
                            complete(current, request, KeyboardData(CANCEL, ""))
                        }
                    }
                }
            }
        }

    private fun complete(
        current: Host,
        request: Request,
        data: KeyboardData,
    ) {
        synchronized(lock) {
            if (host !== current || current.request !== request) return
            current.request = null
            request.result.complete(data)
        }
        request.dismiss?.invoke()
        if (request.inline) {
            // Eden exposes append, erase and submit rather than a replace-text callback.
            val text = if (data.result == OK) data.text else request.config.initial_text.orEmpty()
            runCatching {
                repeat(current.inlineTextLength) { NativeLibrary.submitInlineKeyboardInput(KeyEvent.KEYCODE_DEL) }
                if (text.isNotEmpty()) NativeLibrary.submitInlineKeyboardText(text)
                current.inlineTextLength = text.length
                NativeLibrary.submitInlineKeyboardInput(KeyEvent.KEYCODE_ENTER)
            }.onFailure {
                Timber.w(it, "Could not submit Switch inline keyboard input")
            }
        }
    }

    private fun show(
        current: Host,
        request: Request,
    ) {
        val activity = current.activity
        val config = request.config
        val field =
            EditText(activity).apply {
                setSingleLine(true)
                inputType =
                    when {
                        config.type == NUMBER_PAD && config.password_mode == PASSWORD ->
                            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                        config.type == NUMBER_PAD -> InputType.TYPE_CLASS_NUMBER
                        config.password_mode == PASSWORD ->
                            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                        else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                    }
                imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                if (config.max_text_length > 0) filters = arrayOf(InputFilter.LengthFilter(config.max_text_length))
                hint = config.guide_text
                setText(config.initial_text.orEmpty())
                setSelection(config.initial_cursor_position.coerceIn(0, text.length))
            }

        fun submit() {
            val input = field.text.toString()
            if (input.length >= config.min_text_length) complete(current, request, KeyboardData(OK, input))
        }

        fun cancel() = complete(current, request, KeyboardData(CANCEL, ""))

        field.setOnEditorActionListener { _, action, event ->
            if (action == EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_UP)
            ) {
                submit()
                true
            } else {
                false
            }
        }
        val title = config.header_text?.takeIf(String::isNotBlank) ?: activity.getString(R.string.game_keyboard_title)
        val done = config.ok_text?.takeIf { it.isNotBlank() } ?: activity.getString(R.string.game_keyboard_done)
        val cancelLabel = activity.getString(android.R.string.cancel)
        val actions =
            buildList {
                if (!config.disable_cancel_button) {
                    add(OmnidroidDialogAction(cancelLabel, DialogActionRole.Cancel) { cancel() })
                }
                add(OmnidroidDialogAction(done, dismissOnClick = false) { submit() })
            }
        val popup: OmnidroidDialogHandle? =
            showOmnidroidDialog(
                activity = activity,
                title = title,
                message = config.sub_text?.takeIf { it.isNotBlank() },
                width = DialogWidth.Input,
                forceDark = true,
                cancelable = !config.disable_cancel_button,
                actions = actions,
                onCancel = ::cancel,
                onDismiss = ::cancel,
                content = { GameTextInputField(field) { !request.result.isDone } },
            )
        if (popup == null) {
            cancel()
        } else {
            request.dismiss = {
                field.windowToken?.let { token ->
                    activity.getSystemService<InputMethodManager>()?.hideSoftInputFromWindow(token, 0)
                }
                popup.dismiss()
            }
        }
    }
}

