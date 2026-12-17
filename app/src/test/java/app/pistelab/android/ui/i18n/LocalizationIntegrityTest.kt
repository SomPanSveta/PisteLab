package app.pistelab.android.ui.i18n

import app.pistelab.android.ui.settings.SettingsUiState
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import org.w3c.dom.Node

class LocalizationIntegrityTest {

    private data class TargetLocaleSpec(
        val bcp47Tag: String,
        val resourceDirName: String,
        val autonymKey: String,
        val expectedAutonym: String,
        val requiredPluralQuantities: Set<String>
    )

    private data class FormatSlot(
        val index: Int,
        val conversion: Char
    )

    private data class ParsedStringsBundle(
        val dirName: String,
        val translatableStrings: Map<String, String>,
        val nonTranslatableStrings: Map<String, String>,
        val plurals: Map<String, Map<String, String>>,
        val duplicateKeys: List<String>,
        val unescapedApostropheKeys: List<String>
    )

    private val expectedLocales: List<TargetLocaleSpec> = listOf(
        TargetLocaleSpec(
            bcp47Tag = "en",
            resourceDirName = "values",
            autonymKey = "language_name_en",
            expectedAutonym = "English",
            requiredPluralQuantities = setOf("one", "other")
        ),
        TargetLocaleSpec(
            bcp47Tag = "sk",
            resourceDirName = "values-sk",
            autonymKey = "language_name_sk",
            expectedAutonym = "Slovenčina",
            requiredPluralQuantities = setOf("one", "few", "many", "other")
        ),
        TargetLocaleSpec(
            bcp47Tag = "cs",
            resourceDirName = "values-cs",
            autonymKey = "language_name_cs",
            expectedAutonym = "Čeština",
            requiredPluralQuantities = setOf("one", "few", "many", "other")
        ),
        TargetLocaleSpec(
            bcp47Tag = "pl",
            resourceDirName = "values-pl",
            autonymKey = "language_name_pl",
            expectedAutonym = "Polski",
            requiredPluralQuantities = setOf("one", "few", "many", "other")
        ),
        TargetLocaleSpec(
            bcp47Tag = "sl",
            resourceDirName = "values-sl",
            autonymKey = "language_name_sl",
            expectedAutonym = "Slovenščina",
            requiredPluralQuantities = setOf("one", "two", "few", "other")
        ),
        TargetLocaleSpec(
            bcp47Tag = "hr",
            resourceDirName = "values-hr",
            autonymKey = "language_name_hr",
            expectedAutonym = "Hrvatski",
            requiredPluralQuantities = setOf("one", "few", "other")
        ),
        TargetLocaleSpec(
            bcp47Tag = "de",
            resourceDirName = "values-de",
            autonymKey = "language_name_de",
            expectedAutonym = "Deutsch",
            requiredPluralQuantities = setOf("one", "other")
        ),
        TargetLocaleSpec(
            bcp47Tag = "fr",
            resourceDirName = "values-fr",
            autonymKey = "language_name_fr",
            expectedAutonym = "Français",
            // Modern CLDR (ICU 68+ / Android Lint MissingQuantity) requires one, many (millions), other for Romance locales
            requiredPluralQuantities = setOf("one", "many", "other")
        ),
        TargetLocaleSpec(
            bcp47Tag = "it",
            resourceDirName = "values-it",
            autonymKey = "language_name_it",
            expectedAutonym = "Italiano",
            requiredPluralQuantities = setOf("one", "many", "other")
        ),
        TargetLocaleSpec(
            bcp47Tag = "es",
            resourceDirName = "values-es",
            autonymKey = "language_name_es",
            expectedAutonym = "Español",
            requiredPluralQuantities = setOf("one", "many", "other")
        ),
        TargetLocaleSpec(
            bcp47Tag = "ja",
            resourceDirName = "values-ja",
            autonymKey = "language_name_ja",
            expectedAutonym = "日本語",
            requiredPluralQuantities = setOf("other")
        ),
        TargetLocaleSpec(
            bcp47Tag = "zh-CN",
            resourceDirName = "values-zh-rCN",
            autonymKey = "language_name_zh_cn",
            expectedAutonym = "简体中文",
            requiredPluralQuantities = setOf("other")
        )
    )

    private val resRootDir: File by lazy { locateResRootDirectory() }

    private val parsedBundles: Map<String, ParsedStringsBundle> by lazy {
        expectedLocales.associate { spec ->
            val stringsFile = File(resRootDir, "${spec.resourceDirName}/strings.xml")
            assertTrue(
                stringsFile.isFile,
                "Expected localization file is missing: ${stringsFile.path}"
            )
            spec.bcp47Tag to parseStringsXml(spec.resourceDirName, stringsFile)
        }
    }

    @Test
    fun `locales_config xml and Settings language options match all 12 resource directories`() {
        val localesConfigFile = File(resRootDir, "xml/locales_config.xml")
        assertTrue(localesConfigFile.isFile, "Missing res/xml/locales_config.xml")

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(localesConfigFile)
        val localeNodes = doc.getElementsByTagName("locale")
        val configuredTags = (0 until localeNodes.length).map { idx ->
            val el = localeNodes.item(idx) as Element
            el.getAttribute("android:name").ifBlank { el.getAttribute("name") }
        }

        val expectedTags = expectedLocales.map { it.bcp47Tag }
        assertEquals(expectedTags, configuredTags, "locales_config.xml BCP-47 list mismatch")

        val actualStringDirs = resRootDir.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("values") && File(it, "strings.xml").isFile }
            ?.map { it.name }
            ?.toSet()
            .orEmpty()
        val expectedDirs = expectedLocales.map { it.resourceDirName }.toSet()
        assertEquals(
            expectedDirs,
            actualStringDirs,
            "Unexpected or missing res/values*/strings.xml directories"
        )

        val settingsTags = SettingsUiState.SUPPORTED_LANGUAGE_OPTIONS.map { it.languageTag }
        assertEquals(
            listOf<String?>(null) + expectedTags,
            settingsTags,
            "SettingsUiState.SUPPORTED_LANGUAGE_OPTIONS must contain System default + all 12 BCP-47 tags"
        )

        val defaultBundle = parsedBundles.getValue("en")
        expectedLocales.forEach { spec ->
            assertEquals(
                spec.expectedAutonym,
                defaultBundle.nonTranslatableStrings[spec.autonymKey],
                "Autonym mismatch or missing translatable=false for ${spec.autonymKey}"
            )
        }
    }

    @Test
    fun `SettingsUiState matches canonical and regional BCP-47 tags including zh-Hans-CN`() {
        assertNull(SettingsUiState.matchSupportedLanguageTag(null))
        assertNull(SettingsUiState.matchSupportedLanguageTag(""))
        assertEquals("en", SettingsUiState.matchSupportedLanguageTag("en-US"))
        assertEquals("sk", SettingsUiState.matchSupportedLanguageTag("sk-SK"))
        assertEquals("cs", SettingsUiState.matchSupportedLanguageTag("cs-CZ"))
        assertEquals("pl", SettingsUiState.matchSupportedLanguageTag("pl-PL"))
        assertEquals("sl", SettingsUiState.matchSupportedLanguageTag("sl-SI"))
        assertEquals("hr", SettingsUiState.matchSupportedLanguageTag("hr-HR"))
        assertEquals("de", SettingsUiState.matchSupportedLanguageTag("de-AT"))
        assertEquals("fr", SettingsUiState.matchSupportedLanguageTag("fr-CH"))
        assertEquals("it", SettingsUiState.matchSupportedLanguageTag("it-IT"))
        assertEquals("es", SettingsUiState.matchSupportedLanguageTag("es-AR"))
        assertEquals("ja", SettingsUiState.matchSupportedLanguageTag("ja-JP"))
        assertEquals("zh-CN", SettingsUiState.matchSupportedLanguageTag("zh-CN"))
        assertEquals("zh-CN", SettingsUiState.matchSupportedLanguageTag("zh-Hans-CN"))
        assertEquals("zh-CN", SettingsUiState.matchSupportedLanguageTag("zh-Hans"))
        assertNull(SettingsUiState.matchSupportedLanguageTag("zh-Hant-TW"))
        assertNull(SettingsUiState.matchSupportedLanguageTag("zh-HK"))
    }

    @Test
    fun `every translation has exact string and plural key parity with default English resources`() {
        val enBundle = parsedBundles.getValue("en")
        assertTrue(enBundle.translatableStrings.isNotEmpty(), "Default strings.xml has no translatable keys")
        assertTrue(enBundle.plurals.isNotEmpty(), "Default strings.xml has no plurals")
        assertTrue(
            enBundle.duplicateKeys.isEmpty(),
            "Duplicate keys in values/strings.xml: ${enBundle.duplicateKeys}"
        )

        expectedLocales.drop(1).forEach { spec ->
            val bundle = parsedBundles.getValue(spec.bcp47Tag)

            assertTrue(
                bundle.duplicateKeys.isEmpty(),
                "[${spec.resourceDirName}] Duplicate keys: ${bundle.duplicateKeys}"
            )
            assertTrue(
                bundle.nonTranslatableStrings.isEmpty(),
                "[${spec.resourceDirName}] Should not mark keys translatable=false in localized file: ${bundle.nonTranslatableStrings.keys}"
            )

            val leakedNonTranslatable = bundle.translatableStrings.keys.intersect(enBundle.nonTranslatableStrings.keys)
            assertTrue(
                leakedNonTranslatable.isEmpty(),
                "[${spec.resourceDirName}] Translates keys marked translatable=false in default values: $leakedNonTranslatable"
            )

            val missingStrings = enBundle.translatableStrings.keys - bundle.translatableStrings.keys
            val extraStrings = bundle.translatableStrings.keys - enBundle.translatableStrings.keys
            assertTrue(
                missingStrings.isEmpty(),
                "[${spec.resourceDirName}] Missing <string> keys: $missingStrings"
            )
            assertTrue(
                extraStrings.isEmpty(),
                "[${spec.resourceDirName}] Extra <string> keys: $extraStrings"
            )

            val missingPlurals = enBundle.plurals.keys - bundle.plurals.keys
            val extraPlurals = bundle.plurals.keys - enBundle.plurals.keys
            assertTrue(
                missingPlurals.isEmpty(),
                "[${spec.resourceDirName}] Missing <plurals> keys: $missingPlurals"
            )
            assertTrue(
                extraPlurals.isEmpty(),
                "[${spec.resourceDirName}] Extra <plurals> keys: $extraPlurals"
            )
        }
    }

    @Test
    fun `no string or plural item is blank and all ASCII apostrophes are escaped for AAPT2`() {
        expectedLocales.forEach { spec ->
            val bundle = parsedBundles.getValue(spec.bcp47Tag)

            assertTrue(
                bundle.unescapedApostropheKeys.isEmpty(),
                "[${spec.resourceDirName}] Unescaped ASCII apostrophe found in: ${bundle.unescapedApostropheKeys}"
            )

            val blankStrings = (bundle.translatableStrings + bundle.nonTranslatableStrings)
                .filterValues { it.trim().isEmpty() }
                .keys
            assertTrue(
                blankStrings.isEmpty(),
                "[${spec.resourceDirName}] Blank <string> values in: $blankStrings"
            )

            bundle.plurals.forEach { (pluralName, items) ->
                val blankQuantities = items.filterValues { it.trim().isEmpty() }.keys
                assertTrue(
                    blankQuantities.isEmpty(),
                    "[${spec.resourceDirName}] Blank <plurals name=\"$pluralName\"> quantities: $blankQuantities"
                )
            }
        }
    }

    @Test
    fun `every locale defines exact CLDR plural quantity categories without missing or unused quantities`() {
        expectedLocales.forEach { spec ->
            val bundle = parsedBundles.getValue(spec.bcp47Tag)
            bundle.plurals.forEach { (pluralName, quantityMap) ->
                assertEquals(
                    spec.requiredPluralQuantities,
                    quantityMap.keys,
                    "[${spec.resourceDirName}] CLDR plural quantity mismatch on '$pluralName'"
                )
            }
        }
    }

    @Test
    fun `format placeholders match English types and execute String format cleanly across all 12 locales`() {
        val enBundle = parsedBundles.getValue("en")

        enBundle.translatableStrings.forEach { (key, enRawValue) ->
            val enUnescaped = unescapeAndroidXmlString(enRawValue)
            val enSlots = extractFormatSlots(resourceLocation = "values:$key", text = enUnescaped)

            expectedLocales.forEach { spec ->
                val localizedRaw = parsedBundles.getValue(spec.bcp47Tag).translatableStrings.getValue(key)
                val localizedUnescaped = unescapeAndroidXmlString(localizedRaw)
                val localizedSlots = extractFormatSlots(
                    resourceLocation = "${spec.resourceDirName}:$key",
                    text = localizedUnescaped
                )

                assertEquals(
                    enSlots,
                    localizedSlots,
                    "[${spec.resourceDirName}] Placeholder mismatch for <string name=\"$key\">: EN='$enUnescaped' vs '${localizedUnescaped}'"
                )

                if (localizedSlots.isNotEmpty()) {
                    val sampleArgs = buildSampleFormatArgs(localizedSlots)
                    val formatted = String.format(
                        Locale.forLanguageTag(spec.bcp47Tag),
                        localizedUnescaped,
                        *sampleArgs
                    )
                    assertTrue(
                        formatted.isNotBlank(),
                        "[${spec.resourceDirName}] Formatted output was blank for '$key'"
                    )
                }
            }
        }

        enBundle.plurals.forEach { (pluralName, enQuantities) ->
            val enReferenceText = unescapeAndroidXmlString(enQuantities.getValue("other"))
            val enSlots = extractFormatSlots(
                resourceLocation = "values:plurals/$pluralName",
                text = enReferenceText
            )

            expectedLocales.forEach { spec ->
                val localizedQuantities = parsedBundles.getValue(spec.bcp47Tag).plurals.getValue(pluralName)
                localizedQuantities.forEach { (quantity, rawItem) ->
                    val unescapedItem = unescapeAndroidXmlString(rawItem)
                    val itemSlots = extractFormatSlots(
                        resourceLocation = "${spec.resourceDirName}:plurals/$pluralName[$quantity]",
                        text = unescapedItem
                    )
                    assertEquals(
                        enSlots,
                        itemSlots,
                        "[${spec.resourceDirName}] Placeholder mismatch in plurals '$pluralName' [$quantity]"
                    )

                    if (itemSlots.isNotEmpty()) {
                        val sampleArgs = buildSampleFormatArgs(itemSlots)
                        val formatted = String.format(
                            Locale.forLanguageTag(spec.bcp47Tag),
                            unescapedItem,
                            *sampleArgs
                        )
                        assertTrue(formatted.isNotBlank())
                    }
                }
            }
        }
    }

    @Test
    fun `spoken TTS templates avoid abbreviated units and brand names remain preserved`() {
        val forbiddenTtsAbbreviations = listOf(
            Regex("""(?i)\bkm/h\b"""),
            Regex("""(?i)\bmph\b"""),
            Regex("""(?i)\bft\b""")
        )

        expectedLocales.forEach { spec ->
            val strings = parsedBundles.getValue(spec.bcp47Tag).translatableStrings
            val ttsMetric = unescapeAndroidXmlString(strings.getValue("tts_run_summary_metric"))
            val ttsImperial = unescapeAndroidXmlString(strings.getValue("tts_run_summary_imperial"))

            forbiddenTtsAbbreviations.forEach { pattern ->
                assertFalse(
                    pattern.containsMatchIn(ttsMetric),
                    "[${spec.resourceDirName}] tts_run_summary_metric contains abbreviated unit matching ${pattern.pattern}: '$ttsMetric'"
                )
                assertFalse(
                    pattern.containsMatchIn(ttsImperial),
                    "[${spec.resourceDirName}] tts_run_summary_imperial contains abbreviated unit matching ${pattern.pattern}: '$ttsImperial'"
                )
            }

            assertTrue(
                strings.getValue("tracking_permission_required_body").contains("PisteLab"),
                "[${spec.resourceDirName}] Brand 'PisteLab' must stay untranslated in tracking_permission_required_body"
            )
            assertEquals(
                "Strava",
                strings.getValue("settings_section_strava"),
                "[${spec.resourceDirName}] Brand 'Strava' must stay untranslated in settings_section_strava"
            )
            assertEquals(
                "SOS",
                strings.getValue("tracking_sos_label"),
                "[${spec.resourceDirName}] Code 'SOS' must stay untranslated in tracking_sos_label"
            )
            assertTrue(
                strings.getValue("export_gpx_card_title").contains("GPX"),
                "[${spec.resourceDirName}] Acronym 'GPX' must stay untranslated in export_gpx_card_title"
            )
            assertTrue(
                strings.getValue("detail_osm_match_action").contains("OSM"),
                "[${spec.resourceDirName}] Acronym 'OSM' must stay untranslated in detail_osm_match_action"
            )
        }
    }

    private fun locateResRootDirectory(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Unable to locate res directory from ${File(".").absolutePath}")
    }

    private fun parseStringsXml(dirName: String, file: File): ParsedStringsBundle {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val root = doc.documentElement

        val translatable = linkedMapOf<String, String>()
        val nonTranslatable = linkedMapOf<String, String>()
        val plurals = linkedMapOf<String, Map<String, String>>()
        val seenKeys = mutableSetOf<String>()
        val duplicates = mutableListOf<String>()
        val unescapedApostrophes = mutableListOf<String>()

        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            when (el.tagName) {
                "string" -> {
                    val name = el.getAttribute("name")
                    if (!seenKeys.add("string:$name")) {
                        duplicates.add("string:$name")
                    }
                    val rawText = el.textContent
                    if (hasUnescapedAsciiApostrophe(rawText)) {
                        unescapedApostrophes.add(name)
                    }
                    if (el.getAttribute("translatable") == "false") {
                        nonTranslatable[name] = rawText
                    } else {
                        translatable[name] = rawText
                    }
                }

                "plurals" -> {
                    val name = el.getAttribute("name")
                    if (!seenKeys.add("plurals:$name")) {
                        duplicates.add("plurals:$name")
                    }
                    val quantityMap = linkedMapOf<String, String>()
                    val itemNodes = el.getElementsByTagName("item")
                    for (j in 0 until itemNodes.length) {
                        val itemEl = itemNodes.item(j) as Element
                        val quantity = itemEl.getAttribute("quantity")
                        if (!seenKeys.add("plurals:$name:$quantity")) {
                            duplicates.add("plurals:$name:$quantity")
                        }
                        val rawItem = itemEl.textContent
                        if (hasUnescapedAsciiApostrophe(rawItem)) {
                            unescapedApostrophes.add("$name[$quantity]")
                        }
                        quantityMap[quantity] = rawItem
                    }
                    plurals[name] = quantityMap
                }
            }
        }

        return ParsedStringsBundle(
            dirName = dirName,
            translatableStrings = translatable,
            nonTranslatableStrings = nonTranslatable,
            plurals = plurals,
            duplicateKeys = duplicates,
            unescapedApostropheKeys = unescapedApostrophes
        )
    }

    private fun hasUnescapedAsciiApostrophe(raw: String): Boolean {
        if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length >= 2) {
            return false
        }
        for (idx in raw.indices) {
            if (raw[idx] == '\'' && (idx == 0 || raw[idx - 1] != '\\')) {
                return true
            }
        }
        return false
    }

    private fun unescapeAndroidXmlString(raw: String): String =
        raw.replace("\\\"", "\"").replace("\\'", "'")

    private fun extractFormatSlots(resourceLocation: String, text: String): Set<FormatSlot> {
        val specifierRegex = Regex("""%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([a-zA-Z%])""")
        val matches = specifierRegex.findAll(text).toList()

        val hasRealPlaceholders = matches.any { it.groupValues[2] != "%" }
        if (!hasRealPlaceholders) {
            return emptySet()
        }

        val consumedIndices = BooleanArray(text.length)
        val slots = mutableSetOf<FormatSlot>()
        var implicitCounter = 0

        for (match in matches) {
            for (pos in match.range) {
                consumedIndices[pos] = true
            }
            val conversionStr = match.groupValues[2]
            if (conversionStr == "%") continue

            val explicitIdx = match.groupValues[1].takeIf { it.isNotEmpty() }?.toInt()
            val argIndex = if (explicitIdx != null) {
                explicitIdx
            } else {
                implicitCounter += 1
                implicitCounter
            }
            slots.add(FormatSlot(index = argIndex, conversion = conversionStr[0].lowercaseChar()))
        }

        for (pos in text.indices) {
            if (text[pos] == '%' && !consumedIndices[pos]) {
                error("Unescaped stray '%' in formatted resource [$resourceLocation]: '$text'")
            }
        }

        return slots.sortedBy { it.index }.toSet()
    }

    private fun buildSampleFormatArgs(slots: Set<FormatSlot>): Array<Any> {
        val maxIndex = slots.maxOf { it.index }
        val byIndex = slots.associateBy { it.index }
        return Array(maxIndex) { zeroBased ->
            when (byIndex[zeroBased + 1]?.conversion) {
                'd', 'o', 'x' -> 42
                'f', 'e', 'g', 'a' -> 12.4
                'c' -> 'A'
                'b' -> true
                else -> "sample"
            }
        }
    }
}
