package app.pistelab.android.ui.i18n

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

/**
 * Context-free UI text wrapper ensuring ViewModels and MVI states never hold hardcoded or
 * pre-translated strings.
 */
@Immutable
sealed interface UiText {

    data class DynamicString(val value: String) : UiText

    data class StringResource(
        @param:StringRes val resId: Int,
        val args: List<Any> = emptyList()
    ) : UiText

    data class PluralResource(
        @param:PluralsRes val resId: Int,
        val quantity: Int,
        val args: List<Any> = emptyList()
    ) : UiText

    companion object {
        fun stringResource(@StringRes resId: Int, vararg args: Any): StringResource =
            StringResource(resId = resId, args = args.toList())

        fun pluralResource(
            @PluralsRes resId: Int,
            quantity: Int,
            vararg args: Any
        ): PluralResource = PluralResource(resId = resId, quantity = quantity, args = args.toList())
    }
}

@Composable
fun UiText.asString(): String {
    return when (this) {
        is UiText.DynamicString -> value
        is UiText.StringResource -> {
            if (args.isEmpty()) {
                stringResource(id = resId)
            } else {
                val resolved = resolveArgsComposable(args)
                stringResource(id = resId, *resolved)
            }
        }
        is UiText.PluralResource -> {
            if (args.isEmpty()) {
                pluralStringResource(id = resId, count = quantity)
            } else {
                val resolved = resolveArgsComposable(args)
                pluralStringResource(id = resId, count = quantity, *resolved)
            }
        }
    }
}

fun UiText.asString(context: Context): String {
    return when (this) {
        is UiText.DynamicString -> value
        is UiText.StringResource -> {
            if (args.isEmpty()) {
                context.getString(resId)
            } else {
                val resolved = resolveArgsContext(context, args)
                context.getString(resId, *resolved)
            }
        }
        is UiText.PluralResource -> {
            if (args.isEmpty()) {
                context.resources.getQuantityString(resId, quantity)
            } else {
                val resolved = resolveArgsContext(context, args)
                context.resources.getQuantityString(resId, quantity, *resolved)
            }
        }
    }
}

@Composable
private fun resolveArgsComposable(args: List<Any>): Array<Any> {
    return Array(args.size) { index ->
        when (val arg = args[index]) {
            is UiText -> arg.asString()
            else -> arg
        }
    }
}

private fun resolveArgsContext(context: Context, args: List<Any>): Array<Any> {
    return Array(args.size) { index ->
        when (val arg = args[index]) {
            is UiText -> arg.asString(context)
            else -> arg
        }
    }
}
