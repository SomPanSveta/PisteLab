package app.pistelab.android.domain.slovakia

import java.io.ByteArrayInputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Pure-Kotlin EAWS CAAML v5 XML parser for the official Slovak Mountain Rescue Service (HZS)
 * daily avalanche bulletin (`https://static.laviny.sk/bulletins/latest/sk.xml` and `en.xml`).
 *
 * Uses JDK DOM XML parser with XXE protections enabled and zero `android.*` dependencies.
 */
object HzsAvalancheParser {

    private val ELEVATION_METERS_HI_REGEX = Regex("""elevationrange_(\d{3,4})hi""", RegexOption.IGNORE_CASE)
    private val ELEVATION_METERS_LW_REGEX = Regex("""elevationrange_(\d{3,4})lw""", RegexOption.IGNORE_CASE)

    fun parseCaamlXml(
        rawXml: String,
        fallbackLanguage: String = "en",
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<HzsAvalancheSnapshot> {
        val trimmed = rawXml.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty HZS CAAML XML payload"))
        }

        val doc = runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { isXIncludeAware = false }
                runCatching { isExpandEntityReferences = false }
            }
            factory.newDocumentBuilder().parse(ByteArrayInputStream(trimmed.toByteArray(Charsets.UTF_8)))
        }.getOrElse { return Result.failure(it) }

        val root = doc.documentElement
            ?: return Result.failure(IllegalArgumentException("Missing XML root element"))
        val rootLang = root.getAttribute("xml:lang")
            .ifBlank { root.getAttributeNS("http://www.w3.org/XML/1998/namespace", "lang") }
            .ifBlank { fallbackLanguage }
            .lowercase(Locale.ROOT)
        val rootReportMs = parseIsoTimestamp(firstDescendantText(root, "dateTimeReport"))

        val bulletinElements = elementsByLocalName(root, "Bulletin")
        val byRegion = LinkedHashMap<String, RegionalAvalancheBulletin>()

        for (bulletinEl in bulletinElements) {
            val bulletinLang = bulletinEl.getAttribute("xml:lang")
                .ifBlank { bulletinEl.getAttributeNS("http://www.w3.org/XML/1998/namespace", "lang") }
                .ifBlank { rootLang }
                .lowercase(Locale.ROOT)

            val reportedAtMs = parseIsoTimestamp(firstDescendantText(bulletinEl, "dateTimeReport"))
                ?: rootReportMs

            val validTimeEl = firstDescendantElement(bulletinEl, "validTime")
            val validFromMs = validTimeEl?.let { parseIsoTimestamp(firstDescendantText(it, "beginPosition")) }
            val validUntilMs = validTimeEl?.let { parseIsoTimestamp(firstDescendantText(it, "endPosition")) }

            val regionCodes = directOrDescendantLocRefs(bulletinEl)
            if (regionCodes.isEmpty()) continue

            val measurementsEl = firstDescendantElement(bulletinEl, "BulletinMeasurements") ?: bulletinEl

            val ratings = parseDangerRatings(measurementsEl)
            val maxDanger = ratings.maxOfOrNull { it.dangerLevel }?.coerceIn(0, 5) ?: 0
            val problems = parseProblems(measurementsEl)

            val tendencyEl = firstDescendantElement(measurementsEl, "tendency")
            val tendency = parseTendency(tendencyEl?.let { firstDescendantText(it, "type") })

            val highlights = firstDescendantText(measurementsEl, "avActivityHighlights")?.cleanText()
            val activityComment = firstDescendantText(measurementsEl, "avActivityComment")?.cleanText()
            val snowpackComment = firstDescendantText(measurementsEl, "snowpackStructureComment")?.cleanText()
            val tendencyComment = firstDescendantText(measurementsEl, "tendencyComment")?.cleanText()

            for (code in regionCodes) {
                byRegion[code] = RegionalAvalancheBulletin(
                    regionCode = code,
                    maxDangerLevel = maxDanger,
                    ratings = ratings,
                    problems = problems,
                    tendency = tendency,
                    tendencyComment = tendencyComment,
                    highlights = highlights,
                    activityComment = activityComment,
                    snowpackComment = snowpackComment,
                    validFromEpochMs = validFromMs,
                    validUntilEpochMs = validUntilMs,
                    reportedAtEpochMs = reportedAtMs,
                    language = bulletinLang
                )
            }
        }

        if (byRegion.isEmpty()) {
            return Result.failure(IllegalArgumentException("No regional bulletins found in HZS CAAML XML"))
        }

        return Result.success(
            HzsAvalancheSnapshot(
                fetchedAtEpochMs = fetchedAtEpochMs,
                language = rootLang,
                bulletinsByRegion = byRegion,
                isStale = false
            )
        )
    }

    private fun directOrDescendantLocRefs(bulletinEl: Element): List<String> {
        return elementsByLocalName(bulletinEl, "locRef")
            .mapNotNull { el ->
                val href = readXlinkHref(el)?.trim()?.uppercase(Locale.ROOT)
                href?.takeIf { it.isNotEmpty() }
            }
            .distinct()
    }

    private fun parseDangerRatings(measurementsEl: Element): List<AvalancheElevationRating> {
        val ratingEls = elementsByLocalName(measurementsEl, "DangerRating")
        val parsed = ArrayList<AvalancheElevationRating>(ratingEls.size)
        for (ratingEl in ratingEls) {
            val rawLevel = firstDescendantText(ratingEl, "mainValue")?.trim() ?: continue
            val level = parseDangerLevel(rawLevel) ?: continue
            val (bandKind, thresholdM) = parseElevationBand(firstDescendantElement(ratingEl, "validElevation"))
            parsed.add(
                AvalancheElevationRating(
                    dangerLevel = level,
                    bandKind = bandKind,
                    thresholdMeters = thresholdM
                )
            )
        }
        val deduplicated = LinkedHashMap<Pair<ElevationBandKind, Int?>, AvalancheElevationRating>()
        for (rating in parsed) {
            val key = rating.bandKind to rating.thresholdMeters
            val existing = deduplicated[key]
            if (existing == null || rating.dangerLevel > existing.dangerLevel) {
                deduplicated[key] = rating
            }
        }
        return deduplicated.values.sortedWith(
            compareBy<AvalancheElevationRating> {
                when (it.bandKind) {
                    ElevationBandKind.ABOVE_METERS, ElevationBandKind.ABOVE_TREELINE -> 0
                    ElevationBandKind.ALL -> 1
                    ElevationBandKind.BELOW_METERS, ElevationBandKind.BELOW_TREELINE -> 2
                }
            }.thenByDescending { it.dangerLevel }
        )
    }

    private fun parseProblems(measurementsEl: Element): List<AvalancheProblem> {
        val problemEls = elementsByLocalName(measurementsEl, "AvProblem")
        val out = ArrayList<AvalancheProblem>(problemEls.size)
        for (probEl in problemEls) {
            val rawType = firstDescendantText(probEl, "type") ?: continue
            val type = mapProblemType(rawType) ?: continue
            val aspects = elementsByLocalName(probEl, "validAspect")
                .mapNotNull { el -> mapAspect(readXlinkHref(el)) }
                .toCollection(LinkedHashSet())
            val (bandKind, thresholdM) = parseElevationBand(firstDescendantElement(probEl, "validElevation"))
            out.add(
                AvalancheProblem(
                    type = type,
                    aspects = aspects,
                    bandKind = bandKind,
                    thresholdMeters = thresholdM
                )
            )
        }
        return out
    }

    private fun parseElevationBand(validElevationEl: Element?): Pair<ElevationBandKind, Int?> {
        if (validElevationEl == null) return ElevationBandKind.ALL to null
        val href = readXlinkHref(validElevationEl)?.trim().orEmpty()
        if (href.isNotEmpty()) {
            val lower = href.lowercase(Locale.ROOT)
            if (lower.contains("treelinehi") || lower.contains("forestlinehi")) {
                return ElevationBandKind.ABOVE_TREELINE to null
            }
            if (lower.contains("treelinelw") || lower.contains("forestlinelw")) {
                return ElevationBandKind.BELOW_TREELINE to null
            }
            ELEVATION_METERS_HI_REGEX.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { meters ->
                return ElevationBandKind.ABOVE_METERS to meters
            }
            ELEVATION_METERS_LW_REGEX.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { meters ->
                return ElevationBandKind.BELOW_METERS to meters
            }
        }

        // Fallback: numeric <beginPosition> / <endPosition> inside <ElevationRange>
        val beginM = firstDescendantText(validElevationEl, "beginPosition")?.trim()?.toIntOrNull()
        val endM = firstDescendantText(validElevationEl, "endPosition")?.trim()?.toIntOrNull()
        return when {
            beginM != null && endM == null -> ElevationBandKind.ABOVE_METERS to beginM
            endM != null && beginM == null -> ElevationBandKind.BELOW_METERS to endM
            beginM == 0 && endM != null && endM > 0 -> ElevationBandKind.BELOW_METERS to endM
            beginM != null && beginM > 0 && endM != null && endM >= 2500 -> ElevationBandKind.ABOVE_METERS to beginM
            else -> ElevationBandKind.ALL to null
        }
    }

    private fun parseDangerLevel(raw: String): Int? {
        raw.toIntOrNull()?.let { return it.coerceIn(0, 5) }
        return when (raw.lowercase(Locale.ROOT)) {
            "low" -> 1
            "moderate" -> 2
            "considerable" -> 3
            "high" -> 4
            "very_high", "very high" -> 5
            else -> null
        }
    }

    private fun mapProblemType(raw: String): AvalancheProblemType? {
        val norm = raw.trim().lowercase(Locale.ROOT).replace('_', ' ')
        return when {
            norm.contains("new snow") -> AvalancheProblemType.NEW_SNOW
            norm.contains("drifting") || norm.contains("wind") -> AvalancheProblemType.WIND_SLAB
            norm.contains("old snow") || norm.contains("persistent") -> AvalancheProblemType.PERSISTENT_WEAK_LAYERS
            norm.contains("wet snow") -> AvalancheProblemType.WET_SNOW
            norm.contains("gliding") -> AvalancheProblemType.GLIDING_SNOW
            norm.contains("cornice") -> AvalancheProblemType.CORNICE
            norm.contains("favourable") || norm.contains("favorable") -> AvalancheProblemType.FAVOURABLE_SITUATION
            else -> null
        }
    }

    private fun mapAspect(href: String?): CompassAspect? {
        val norm = href?.trim()?.lowercase(Locale.ROOT) ?: return null
        val suffix = norm.substringAfter("aspectrange_", "").ifEmpty { norm }
        return when (suffix) {
            "n" -> CompassAspect.N
            "ne" -> CompassAspect.NE
            "e" -> CompassAspect.E
            "se" -> CompassAspect.SE
            "s" -> CompassAspect.S
            "sw" -> CompassAspect.SW
            "w" -> CompassAspect.W
            "nw" -> CompassAspect.NW
            else -> null
        }
    }

    private fun parseTendency(raw: String?): AvalancheTendency {
        val norm = raw?.trim()?.lowercase(Locale.ROOT) ?: return AvalancheTendency.UNKNOWN
        return when {
            norm.contains("decreas") -> AvalancheTendency.DECREASING
            norm.contains("increas") -> AvalancheTendency.INCREASING
            norm.contains("steady") || norm.contains("stable") -> AvalancheTendency.STEADY
            else -> AvalancheTendency.UNKNOWN
        }
    }

    private fun readXlinkHref(el: Element): String? {
        return el.getAttributeNS("http://www.w3.org/1999/xlink", "href")
            .ifBlank { el.getAttribute("xlink:href") }
            .ifBlank { el.getAttribute("href") }
            .takeIf { it.isNotBlank() }
    }

    private fun elementsByLocalName(parent: Element, localName: String): List<Element> {
        val list = ArrayList<Element>()
        fun walk(node: Node) {
            val children = node.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType == Node.ELEMENT_NODE) {
                    val el = child as Element
                    val name = el.localName ?: el.tagName.substringAfter(':')
                    if (name == localName) {
                        list.add(el)
                    }
                    walk(el)
                }
            }
        }
        walk(parent)
        return list
    }

    private fun firstDescendantElement(parent: Element, localName: String): Element? {
        fun find(node: Node): Element? {
            val children = node.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType == Node.ELEMENT_NODE) {
                    val el = child as Element
                    val name = el.localName ?: el.tagName.substringAfter(':')
                    if (name == localName) return el
                    find(el)?.let { return it }
                }
            }
            return null
        }
        return find(parent)
    }

    private fun firstDescendantText(parent: Element, localName: String): String? =
        firstDescendantElement(parent, localName)?.textContent

    private fun parseIsoTimestamp(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
    }

    private fun String.cleanText(): String? =
        trim().replace(Regex("""\s+"""), " ").takeIf { it.isNotEmpty() }
}
