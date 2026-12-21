package com.omnidroid.app.mobile.shared.compose.ui

import android.view.View
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import java.text.NumberFormat

/** Lays [content] out left to right in every language: game pads, pictures and other physical positions. */
@Composable
fun LeftToRight(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}

/** Restores the language's own direction for menus and messages shown inside [LeftToRight]. */
@Composable
fun LanguageDirection(content: @Composable () -> Unit) {
    val direction =
        if (LocalConfiguration.current.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            LayoutDirection.Rtl
        } else {
            LayoutDirection.Ltr
        }
    CompositionLocalProvider(LocalLayoutDirection provides direction, content = content)
}

/**
 * [text] in its own direction, for names that may not be in the app's language. Without this, the
 * final mark of "Yoshi's Island!" jumps to the other end of the title in a right-to-left layout.
 */
@Composable
@ReadOnlyComposable
fun isolatedText(text: String): String =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) "$FIRST_STRONG_ISOLATE$text$POP_ISOLATE" else text

/** [value] in the digits of the app's language, matching numbers inside translated text. */
fun localizedNumber(value: Int): String =
    NumberFormat.getIntegerInstance().apply { isGroupingUsed = false }.format(value)

/**
 * +1 when a left or right key moves towards the end of a row or the maximum of a slider, -1 when it
 * moves back, and 0 for other keys. Rows and sliders are mirrored in right-to-left layouts.
 */
internal fun Key.horizontalStep(layoutDirection: LayoutDirection): Int {
    val forward = if (layoutDirection == LayoutDirection.Rtl) -1 else 1
    return when (this) {
        Key.DirectionRight -> forward
        Key.DirectionLeft -> -forward
        else -> 0
    }
}

/** Letter spacing pulls the joined letters of Arabic script apart, so right-to-left text goes without. */
internal fun Typography.withoutLetterSpacing(): Typography {
    fun TextStyle.joined() = copy(letterSpacing = 0.sp)
    return copy(
        displayLarge = displayLarge.joined(),
        displayMedium = displayMedium.joined(),
        displaySmall = displaySmall.joined(),
        headlineLarge = headlineLarge.joined(),
        headlineMedium = headlineMedium.joined(),
        headlineSmall = headlineSmall.joined(),
        titleLarge = titleLarge.joined(),
        titleMedium = titleMedium.joined(),
        titleSmall = titleSmall.joined(),
        bodyLarge = bodyLarge.joined(),
        bodyMedium = bodyMedium.joined(),
        bodySmall = bodySmall.joined(),
        labelLarge = labelLarge.joined(),
        labelMedium = labelMedium.joined(),
        labelSmall = labelSmall.joined(),
    )
}

private const val FIRST_STRONG_ISOLATE = '\u2068'
private const val POP_ISOLATE = '\u2069'
