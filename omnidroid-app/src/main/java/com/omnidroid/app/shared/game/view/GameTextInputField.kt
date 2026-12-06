package com.omnidroid.app.shared.game.view

import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.getSystemService
import com.omnidroid.app.mobile.shared.compose.ui.chromeColors

@Composable
internal fun GameTextInputField(
    field: EditText,
    isOpen: () -> Boolean,
) {
    val colors = chromeColors
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = {
            field.apply {
                setTextColor(colors.content.toArgb())
                setHintTextColor(colors.muted.toArgb())
                requestFocus()
                post {
                    if (isOpen()) {
                        val ime = context.getSystemService<InputMethodManager>()
                        ime?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                    }
                }
            }
        },
    )
}
