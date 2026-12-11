package app.pistelab.android.ui.i18n

import androidx.compose.runtime.Immutable
import app.pistelab.android.R
import app.pistelab.android.domain.model.SnowCondition

@Immutable
data class SnowConditionChoiceUi(
    val condition: SnowCondition,
    val label: UiText
)

object SnowConditionUiMapper {

    val allChoices: List<SnowConditionChoiceUi> = SnowCondition.entries.map { condition ->
        SnowConditionChoiceUi(
            condition = condition,
            label = labelFor(condition)
        )
    }

    fun labelFor(condition: SnowCondition): UiText {
        val resId = when (condition) {
            SnowCondition.CORDUROY -> R.string.snow_condition_corduroy
            SnowCondition.ICE -> R.string.snow_condition_ice
            SnowCondition.POWDER -> R.string.snow_condition_powder
            SnowCondition.CHOPPY -> R.string.snow_condition_choppy
            SnowCondition.SLUSH -> R.string.snow_condition_slush
        }
        return UiText.StringResource(resId)
    }
}
