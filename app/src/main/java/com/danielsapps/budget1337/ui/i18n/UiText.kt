package com.danielsapps.budget1337.ui.i18n

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

/**
 * Pure-Kotlin representation of user-facing text that can be emitted from ViewModels,
 * domain models, or data/export layers without holding an Android [Context].
 */
sealed interface UiText {
    data class StringResource(
        @param:StringRes val resId: Int,
        val args: List<Any> = emptyList()
    ) : UiText {
        constructor(@StringRes resId: Int, vararg args: Any) : this(resId, args.toList())
    }

    data class DynamicString(val value: String) : UiText

    data class Joined(
        val parts: List<UiText>,
        val separator: String = " • "
    ) : UiText

    fun asString(context: Context): String = when (this) {
        is DynamicString -> value
        is Joined -> parts.joinToString(separator) { it.asString(context) }
        is StringResource -> {
            if (args.isEmpty()) {
                context.getString(resId)
            } else {
                val resolvedArgs = Array<Any>(args.size) { idx ->
                    val arg = args[idx]
                    if (arg is UiText) arg.asString(context) else arg
                }
                context.getString(resId, *resolvedArgs)
            }
        }
    }
}

@Composable
fun UiText.asString(): String = asString(LocalContext.current)

/**
 * Helper to select singular (`count == 1`) vs other (`count != 1`) formatted string resources
 * without relying on CLDR plural quantity rules that vary across 59 locales.
 */
fun pluralUiText(
    count: Int,
    @StringRes oneRes: Int,
    @StringRes otherRes: Int
): UiText = UiText.StringResource(
    resId = if (count == 1) oneRes else otherRes,
    args = listOf(count)
)

fun pluralString(
    context: Context,
    count: Int,
    @StringRes oneRes: Int,
    @StringRes otherRes: Int
): String = context.getString(if (count == 1) oneRes else otherRes, count)

@Composable
fun pluralString(
    count: Int,
    @StringRes oneRes: Int,
    @StringRes otherRes: Int
): String = stringResource(if (count == 1) oneRes else otherRes, count)

/**
 * Exception carrying a localizable [UiText] alongside a diagnostic English fallback message
 * for pure-JVM unit tests and logs.
 */
class LocalizedException(
    val uiText: UiText,
    fallbackMessage: String
) : IllegalStateException(fallbackMessage)
