package app.pistelab.android.data.remote.strava

import app.pistelab.android.R
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.ui.i18n.UiText
import java.io.File
import java.lang.reflect.Modifier
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.w3c.dom.Element

class StravaDescriptionFormatterTest {

    private val xmlStringResolver = ProjectXmlStravaStringResolver()
    private val formatter = StravaDescriptionFormatter(xmlStringResolver)

    private val sampleSession = SkiSession(
        id = "chopok-day-1",
        title = "Lyžiarsky deň",
        resortName = "Jasná – Chopok",
        startTimeEpochMs = 1_765_353_600_000L,
        endTimeEpochMs = 1_765_375_200_000L,
        isRecording = false,
        skiDistanceMeters = 24_500.0,
        totalDescentMeters = 4_820.0,
        runCount = 12,
        maxSpeedMps = 20.0f,     // 72.0 km/h | 44.7 mph
        avgSkiSpeedMps = 11.5f,  // 41.4 km/h | 25.7 mph
        liftDurationMs = (1 * 3_600 + 42 * 60) * 1_000L, // 1h 42m
        queueDurationMs = (24 * 60 + 15) * 1_000L,       // 24m 15s
        snowCondition = SnowCondition.CORDUROY
    )

    @Test
    fun `formats Slovak metric summary when active locale is sk-SK and alwaysEnglish is off`() {
        val prefs = UserPreferences(
            measurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
            stravaAlwaysEnglish = false
        )
        val skLocale = Locale.forLanguageTag("sk-SK")

        val title = formatter.formatActivityTitle(sampleSession, prefs, skLocale)
        val description = formatter.formatDescription(sampleSession, prefs, skLocale)

        assertEquals("Jasná – Chopok", title)
        assertTrue(description.contains("Čisté lyžovanie: 24,50 km"), description)
        assertTrue(description.contains("Platné zjazdy: 12 zjazdov"), description)
        assertTrue(description.contains("72,0 km/h"), description)
        assertTrue(description.contains("41,4 km/h"), description)
        assertTrue(description.contains("Lanovky: 1 h 42 min"), description)
        assertTrue(description.contains("Rady: 24 min 15 s"), description)
        assertTrue(description.contains("Podmienky snehu: Menčester"), description)
        assertTrue(description.contains("Zaznamenané cez PisteLab"), description)
    }

    @Test
    fun `forces English text while preserving user metric units when stravaAlwaysEnglish is enabled`() {
        val prefs = UserPreferences(
            measurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
            stravaAlwaysEnglish = true
        )
        val skLocale = Locale.forLanguageTag("sk-SK")

        assertTrue(prefs.stravaDescriptionAlwaysEnglish)

        val description = formatter.formatDescription(sampleSession, prefs, skLocale)

        assertTrue(description.contains("Ski distance: 24.50 km"), description)
        assertTrue(description.contains("Vertical drop: 4,820 m"), description)
        assertTrue(description.contains("Valid runs: 12 runs"), description)
        assertTrue(description.contains("Ski speed: max 72.0 km/h • avg 41.4 km/h"), description)
        assertTrue(description.contains("Lifts: 1h 42m • Lift queues: 24m 15s"), description)
        assertTrue(description.contains("Snow conditions: Corduroy / Groomed"), description)
        assertTrue(description.contains("Recorded with PisteLab"), description)
    }

    @Test
    fun `formats imperial summary in miles feet and mph and omits snow line when untagged`() {
        val imperialSession = sampleSession.copy(
            skiDistanceMeters = 16_093.44, // 10.00 mi
            totalDescentMeters = 1_000.0,  // 3,281 ft
            runCount = 1,
            maxSpeedMps = 20.0f,           // 44.7 mph
            avgSkiSpeedMps = 10.0f,        // 22.4 mph
            snowCondition = null
        )
        val prefs = UserPreferences(
            measurementSystem = MeasurementSystem.IMPERIAL,
            stravaAlwaysEnglish = false
        )

        val description = formatter.formatDescription(imperialSession, prefs, Locale.US)

        assertTrue(description.contains("Ski distance: 10.00 mi"), description)
        assertTrue(description.contains("Vertical drop: 3,281 ft"), description)
        assertTrue(description.contains("Valid runs: 1 run"), description)
        assertTrue(description.contains("Ski speed: max 44.7 mph • avg 22.4 mph"), description)
        assertFalse(description.contains("Snow conditions:"), description)
    }
}

/**
 * Parses actual `res/values/strings.xml` (EN) and `res/values-sk/strings.xml` (SK) directly from
 * the repository so JUnit 5 verifies real localization templates and plurals without Robolectric.
 */
internal class ProjectXmlStravaStringResolver : StravaStringResolver {

    private val stringIdToName: Map<Int, String> = R.string::class.java.declaredFields
        .filter { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
        .associate { it.getInt(null) to it.name }

    private val pluralIdToName: Map<Int, String> = R.plurals::class.java.declaredFields
        .filter { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
        .associate { it.getInt(null) to it.name }

    private val enBundle = parseResourcesXml(locateResFile("values/strings.xml"))
    private val skBundle = parseResourcesXml(locateResFile("values-sk/strings.xml"))

    override fun resolve(uiText: UiText, locale: Locale): String {
        val isSlovak = locale.language.equals("sk", ignoreCase = true)
        val primary = if (isSlovak) skBundle else enBundle

        return when (uiText) {
            is UiText.DynamicString -> uiText.value

            is UiText.StringResource -> {
                val key = stringIdToName[uiText.resId]
                    ?: error("Unknown R.string id ${uiText.resId}")
                val template = primary.strings[key]
                    ?: enBundle.strings[key]
                    ?: error("Missing string resource '$key'")
                val resolvedArgs = uiText.args.map { arg ->
                    if (arg is UiText) resolve(arg, locale) else arg
                }.toTypedArray()
                if (resolvedArgs.isEmpty()) template else String.format(locale, template, *resolvedArgs)
            }

            is UiText.PluralResource -> {
                val key = pluralIdToName[uiText.resId]
                    ?: error("Unknown R.plurals id ${uiText.resId}")
                val quantities = primary.plurals[key]
                    ?: enBundle.plurals[key]
                    ?: error("Missing plurals resource '$key'")
                val category = selectPluralCategory(locale, uiText.quantity)
                val template = quantities[category]
                    ?: quantities["other"]
                    ?: error("Missing plural quantity '$category' for '$key'")
                val resolvedArgs = uiText.args.map { arg ->
                    if (arg is UiText) resolve(arg, locale) else arg
                }.toTypedArray()
                if (resolvedArgs.isEmpty()) template else String.format(locale, template, *resolvedArgs)
            }
        }
    }

    private fun selectPluralCategory(locale: Locale, quantity: Int): String {
        return if (locale.language.equals("sk", ignoreCase = true)) {
            when {
                quantity == 1 -> "one"
                quantity in 2..4 -> "few"
                else -> "other"
            }
        } else {
            if (quantity == 1) "one" else "other"
        }
    }

    private data class ParsedResourceBundle(
        val strings: Map<String, String>,
        val plurals: Map<String, Map<String, String>>
    )

    private fun locateResFile(relativeUnderRes: String): File {
        val candidates = listOf(
            File("src/main/res/$relativeUnderRes"),
            File("app/src/main/res/$relativeUnderRes")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Unable to locate resource file $relativeUnderRes from ${File(".").absolutePath}")
    }

    private fun parseResourcesXml(file: File): ParsedResourceBundle {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val strings = mutableMapOf<String, String>()
        val plurals = mutableMapOf<String, Map<String, String>>()

        val stringNodes = doc.getElementsByTagName("string")
        for (i in 0 until stringNodes.length) {
            val el = stringNodes.item(i) as Element
            val name = el.getAttribute("name")
            strings[name] = unescapeAndroidXmlString(el.textContent)
        }

        val pluralNodes = doc.getElementsByTagName("plurals")
        for (i in 0 until pluralNodes.length) {
            val el = pluralNodes.item(i) as Element
            val name = el.getAttribute("name")
            val itemNodes = el.getElementsByTagName("item")
            val map = mutableMapOf<String, String>()
            for (j in 0 until itemNodes.length) {
                val itemEl = itemNodes.item(j) as Element
                map[itemEl.getAttribute("quantity")] = unescapeAndroidXmlString(itemEl.textContent)
            }
            plurals[name] = map
        }

        return ParsedResourceBundle(strings = strings, plurals = plurals)
    }

    private fun unescapeAndroidXmlString(raw: String): String =
        raw.replace("\\\"", "\"").replace("\\'", "'")
}
