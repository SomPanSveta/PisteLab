package app.pistelab.android.data.remote.strava

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import app.pistelab.android.R
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.ResolvedMeasurementSystem
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.ui.i18n.SnowConditionUiMapper
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves [UiText] instances for a specific target [Locale] so [StravaDescriptionFormatter] never
 * embeds hardcoded strings and can be verified directly against XML resources in local JVM tests.
 */
interface StravaStringResolver {
    fun resolve(uiText: UiText, locale: Locale): String
}

@Singleton
class AndroidStravaStringResolver @Inject constructor(
    @param:ApplicationContext private val appContext: Context
) : StravaStringResolver {

    override fun resolve(uiText: UiText, locale: Locale): String {
        val normalizedLocale = if (
            locale.language.equals("zh", ignoreCase = true) &&
            locale.country.isEmpty() &&
            !locale.script.equals("Hant", ignoreCase = true)
        ) {
            Locale.SIMPLIFIED_CHINESE
        } else {
            locale
        }
        val config = Configuration(appContext.resources.configuration).apply {
            setLocale(normalizedLocale)
        }
        val localizedContext = appContext.createConfigurationContext(config)
        return uiText.asString(localizedContext)
    }
}

/**
 * Formats localized Strava activity titles and telemetry descriptions using the user's active
 * measurement units and either the active app locale or forced English (`Locale.US`) when
 * [UserPreferences.stravaDescriptionAlwaysEnglish] is enabled.
 */
@Singleton
class StravaDescriptionFormatter @Inject constructor(
    private val stringResolver: StravaStringResolver
) {

    fun formatActivityTitle(
        session: SkiSession,
        preferences: UserPreferences,
        activeAppLocale: Locale = resolveActiveAppLocale()
    ): String {
        val targetLocale = selectDescriptionLocale(preferences, activeAppLocale)
        val trimmedTitle = session.title.trim()
        val trimmedResort = session.resortName?.trim()?.takeIf { it.isNotEmpty() }

        if (trimmedTitle.isNotEmpty() && !isGenericDefaultTitle(trimmedTitle, activeAppLocale)) {
            return trimmedTitle
        }
        if (trimmedResort != null) {
            return trimmedResort
        }
        if (trimmedTitle.isNotEmpty()) {
            return trimmedTitle
        }

        return stringResolver.resolve(
            uiText = UiText.StringResource(R.string.tracking_default_session_title),
            locale = targetLocale
        )
    }

    private fun isGenericDefaultTitle(title: String, activeAppLocale: Locale): Boolean {
        val activeDefault = runCatching {
            stringResolver.resolve(
                uiText = UiText.StringResource(R.string.tracking_default_session_title),
                locale = activeAppLocale
            )
        }.getOrNull()
        val englishDefault = runCatching {
            stringResolver.resolve(
                uiText = UiText.StringResource(R.string.tracking_default_session_title),
                locale = Locale.US
            )
        }.getOrNull()
        return (activeDefault != null && title.equals(activeDefault, ignoreCase = true)) ||
            (englishDefault != null && title.equals(englishDefault, ignoreCase = true)) ||
            title.equals("Ski Day", ignoreCase = true) ||
            title.equals("PisteLab Ski Day", ignoreCase = true)
    }

    fun formatDescription(
        session: SkiSession,
        preferences: UserPreferences,
        activeAppLocale: Locale = resolveActiveAppLocale()
    ): String {
        val effectiveUnits = resolveEffectiveMeasurementPreference(
            preference = preferences.measurementSystem,
            activeAppLocale = activeAppLocale
        )
        val targetLocale = selectDescriptionLocale(preferences, activeAppLocale)

        val skiDistanceUi = UnitFormatter.formatDistance(
            meters = session.skiDistanceMeters,
            preference = effectiveUnits,
            locale = targetLocale
        ).toUiText()

        val verticalDropUi = UnitFormatter.formatAltitude(
            meters = session.totalDescentMeters,
            preference = effectiveUnits,
            locale = targetLocale
        ).toUiText()

        val runsCountUi = UiText.pluralResource(
            R.plurals.runs_count,
            session.runCount,
            session.runCount
        )

        val maxSpeedUi = UnitFormatter.formatDetailSpeed(
            speedMps = session.maxSpeedMps,
            preference = effectiveUnits,
            locale = targetLocale
        ).toUiText()

        val avgSpeedUi = UnitFormatter.formatDetailSpeed(
            speedMps = session.avgSkiSpeedMps,
            preference = effectiveUnits,
            locale = targetLocale
        ).toUiText()

        val liftDurationUi = UnitFormatter.formatDuration(session.liftDurationMs)
        val queueDurationUi = UnitFormatter.formatDuration(session.queueDurationMs)

        val lines = buildList {
            add(
                stringResolver.resolve(
                    UiText.StringResource(
                        resId = R.string.strava_desc_line_ski_distance,
                        args = listOf(skiDistanceUi)
                    ),
                    targetLocale
                )
            )
            add(
                stringResolver.resolve(
                    UiText.StringResource(
                        resId = R.string.strava_desc_line_vertical_drop,
                        args = listOf(verticalDropUi)
                    ),
                    targetLocale
                )
            )
            add(
                stringResolver.resolve(
                    UiText.StringResource(
                        resId = R.string.strava_desc_line_runs,
                        args = listOf(runsCountUi)
                    ),
                    targetLocale
                )
            )
            add(
                stringResolver.resolve(
                    UiText.StringResource(
                        resId = R.string.strava_desc_line_speed,
                        args = listOf(maxSpeedUi, avgSpeedUi)
                    ),
                    targetLocale
                )
            )
            add(
                stringResolver.resolve(
                    UiText.StringResource(
                        resId = R.string.strava_desc_line_lifts_queues,
                        args = listOf(liftDurationUi, queueDurationUi)
                    ),
                    targetLocale
                )
            )
            session.snowCondition?.let { snowCondition ->
                val snowLabelUi = SnowConditionUiMapper.labelFor(snowCondition)
                add(
                    stringResolver.resolve(
                        UiText.StringResource(
                            resId = R.string.strava_desc_line_snow,
                            args = listOf(snowLabelUi)
                        ),
                        targetLocale
                    )
                )
            }
            add(
                stringResolver.resolve(
                    UiText.StringResource(R.string.strava_desc_footer),
                    targetLocale
                )
            )
        }

        return lines.joinToString(separator = "\n")
    }

    private fun selectDescriptionLocale(
        preferences: UserPreferences,
        activeAppLocale: Locale
    ): Locale {
        return if (preferences.stravaDescriptionAlwaysEnglish) {
            Locale.US
        } else {
            activeAppLocale
        }
    }

    private fun resolveEffectiveMeasurementPreference(
        preference: MeasurementSystem,
        activeAppLocale: Locale
    ): MeasurementSystem {
        return when (UnitFormatter.resolveMeasurementSystem(preference, activeAppLocale)) {
            ResolvedMeasurementSystem.METRIC -> MeasurementSystem.METRIC
            ResolvedMeasurementSystem.IMPERIAL -> MeasurementSystem.IMPERIAL
        }
    }

    companion object {
        fun resolveActiveAppLocale(): Locale {
            return try {
                val appLocales = AppCompatDelegate.getApplicationLocales()
                if (!appLocales.isEmpty) {
                    appLocales[0] ?: Locale.getDefault()
                } else {
                    Locale.getDefault()
                }
            } catch (_: Throwable) {
                Locale.getDefault()
            }
        }
    }
}
