package app.pistelab.android.domain.slovakia

import app.pistelab.android.domain.common.SecureXmlDomSupport
import app.pistelab.android.domain.common.TextNormalizer
import java.util.Locale
import org.w3c.dom.Element

/**
 * Pure-Kotlin Atom + CAP XML parser for official SHMÚ Slovakia district weather warnings
 * published via Meteoalarm (`https://feeds.meteoalarm.org/feeds/meteoalarm-legacy-atom-slovakia`).
 *
 * Uses JDK DOM XML parser with XXE protections enabled and zero `android.*` dependencies.
 */
object ShmuAlertsParser {

    fun parseAtomXml(
        rawXml: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Result<ShmuAlertsSnapshot> {
        val trimmed = rawXml.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty Meteoalarm Atom XML payload"))
        }

        val doc = runCatching {
            SecureXmlDomSupport.parseXmlDocument(trimmed, namespaceAware = true)
        }.getOrElse { return Result.failure(it) }

        val root = doc.documentElement
            ?: return Result.failure(IllegalArgumentException("Missing XML root element"))
        val rootLocalName = (root.localName ?: root.tagName.substringAfter(':')).lowercase(Locale.ROOT)
        if (rootLocalName != "feed") {
            return Result.failure(IllegalArgumentException("Unexpected XML root element: $rootLocalName"))
        }

        val entryElements = elementsByLocalName(root, "entry")
        val rawAlerts = ArrayList<ShmuWeatherAlert>(entryElements.size)

        for (entryEl in entryElements) {
            val msgType = firstDescendantText(entryEl, "msgType")?.trim()
            if (msgType.equals("Cancel", ignoreCase = true)) continue

            val emmaIds = extractEmmaIds(entryEl)
            if (emmaIds.isEmpty()) continue

            val rawSeverity = firstDescendantText(entryEl, "severity")
            val rawTitle = firstDescendantText(entryEl, "title")?.cleanText().orEmpty()
            val rawEvent = firstDescendantText(entryEl, "event")?.cleanText().orEmpty()
            val severity = mapSeverity(rawSeverity, rawTitle) ?: continue

            val onsetMs = parseIsoTimestamp(firstDescendantText(entryEl, "onset"))
            val expiresMs = parseIsoTimestamp(firstDescendantText(entryEl, "expires"))
            if (expiresMs != null && expiresMs < nowEpochMs) continue

            val districtName = firstDescendantText(entryEl, "areaDesc")?.cleanText().orEmpty()
            val baseId = firstDescendantText(entryEl, "identifier")?.cleanText()
                ?: firstDescendantText(entryEl, "id")?.cleanText()
                ?: "${emmaIds.first()}_${rawEvent.ifEmpty { rawTitle }}_${onsetMs ?: 0L}"
            val eventTitle = rawEvent.ifEmpty { rawTitle }.ifEmpty { severity.name }
            val category = mapCategory(rawEvent, rawTitle)
            val detailUrl = extractHtmlLink(entryEl) ?: ShmuAlertDistrictMapper.SHMU_ALERTS_PORTAL_URL

            for (emmaId in emmaIds) {
                val alertId = if (emmaIds.size == 1) baseId else "$baseId:$emmaId"
                rawAlerts.add(
                    ShmuWeatherAlert(
                        id = alertId,
                        emmaId = emmaId,
                        districtName = districtName.ifEmpty { emmaId },
                        severity = severity,
                        category = category,
                        eventTitle = eventTitle,
                        onsetEpochMs = onsetMs,
                        expiresEpochMs = expiresMs,
                        detailUrl = detailUrl
                    )
                )
            }
        }

        // Deduplicate by (emmaId, category) keeping highest severity and latest expiry
        val deduplicated = LinkedHashMap<Pair<String, ShmuAlertCategory>, ShmuWeatherAlert>()
        for (alert in rawAlerts) {
            val key = alert.emmaId to alert.category
            val existing = deduplicated[key]
            if (existing == null || shouldReplace(existing, alert)) {
                deduplicated[key] = alert
            }
        }

        val sorted = deduplicated.values.sortedWith(
            compareByDescending<ShmuWeatherAlert> { it.severity.degree }
                .thenBy { it.onsetEpochMs ?: Long.MAX_VALUE }
                .thenBy { it.emmaId }
        )

        return Result.success(
            ShmuAlertsSnapshot(
                fetchedAtEpochMs = nowEpochMs,
                alerts = sorted,
                isStale = false
            )
        )
    }

    private fun shouldReplace(existing: ShmuWeatherAlert, candidate: ShmuWeatherAlert): Boolean {
        if (candidate.severity.degree != existing.severity.degree) {
            return candidate.severity.degree > existing.severity.degree
        }
        val existingExp = existing.expiresEpochMs ?: Long.MIN_VALUE
        val candidateExp = candidate.expiresEpochMs ?: Long.MIN_VALUE
        if (candidateExp != existingExp) {
            return candidateExp > existingExp
        }
        val existingOnset = existing.onsetEpochMs ?: Long.MAX_VALUE
        val candidateOnset = candidate.onsetEpochMs ?: Long.MAX_VALUE
        return candidateOnset < existingOnset
    }

    private fun extractEmmaIds(entryEl: Element): List<String> {
        val geocodes = elementsByLocalName(entryEl, "geocode")
        val ids = LinkedHashSet<String>()
        for (geoEl in geocodes) {
            val valueName = firstDescendantText(geoEl, "valueName")?.trim()
            if (!valueName.equals("EMMA_ID", ignoreCase = true)) continue
            val value = firstDescendantText(geoEl, "value")?.trim()?.uppercase(Locale.ROOT)
            if (!value.isNullOrEmpty() && value.startsWith("SK")) {
                ids.add(value)
            }
        }
        return ids.toList()
    }

    private fun extractHtmlLink(entryEl: Element): String? {
        val links = elementsByLocalName(entryEl, "link")
        for (linkEl in links) {
            val type = linkEl.getAttribute("type").trim()
            val href = linkEl.getAttribute("href").trim()
            if (href.isNotEmpty() && type.equals("text/html", ignoreCase = true)) {
                return href
            }
        }
        return null
    }

    internal fun mapSeverity(rawSeverity: String?, rawTitle: String? = null): ShmuAlertSeverity? {
        val sev = rawSeverity?.trim()?.lowercase(Locale.ROOT).orEmpty()
        when {
            sev == "extreme" || sev == "red" -> return ShmuAlertSeverity.RED_3
            sev == "severe" || sev == "orange" -> return ShmuAlertSeverity.ORANGE_2
            sev == "moderate" || sev == "minor" || sev == "yellow" -> return ShmuAlertSeverity.YELLOW_1
        }
        val title = rawTitle?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            title.contains("red ") || title.startsWith("red") || title.contains("extreme") -> ShmuAlertSeverity.RED_3
            title.contains("orange ") || title.startsWith("orange") || title.contains("severe") -> ShmuAlertSeverity.ORANGE_2
            title.contains("yellow ") || title.startsWith("yellow") || title.contains("moderate") -> ShmuAlertSeverity.YELLOW_1
            else -> null
        }
    }

    internal fun mapCategory(rawEvent: String?, rawTitle: String?): ShmuAlertCategory {
        val combinedRaw = "${rawEvent.orEmpty()} ${rawTitle.orEmpty()}".lowercase(Locale.ROOT)
        val norm = stripDiacritics(combinedRaw)

        val hasWind = norm.contains("wind") || norm.contains("vietor") || norm.contains("vetr")
        val hasMountain = norm.contains("mountain") || norm.contains("horach") || norm.contains("hory")
        if (hasWind && hasMountain) return ShmuAlertCategory.WIND_MOUNTAINS
        if (hasWind) return ShmuAlertCategory.WIND

        if (norm.contains("drift") || norm.contains("jazyk") || norm.contains("zavej") || norm.contains("blizzard")) {
            return ShmuAlertCategory.SNOW_DRIFTS
        }
        if (norm.contains("snow") || norm.contains("ice") || norm.contains("icing") ||
            norm.contains("poladovic") || norm.contains("sneh") || norm.contains("snezen")
        ) {
            return ShmuAlertCategory.SNOW_ICE
        }
        if (norm.contains("low temp") || norm.contains("low-temp") || norm.contains("frost") ||
            norm.contains("mraz") || norm.contains("nizke teplot")
        ) {
            return ShmuAlertCategory.LOW_TEMP
        }
        if (norm.contains("fog") || norm.contains("hmla") || norm.contains("hml")) {
            return ShmuAlertCategory.FOG
        }
        if (norm.contains("thunder") || norm.contains("burk")) {
            return ShmuAlertCategory.THUNDERSTORM
        }
        if (norm.contains("rain") || norm.contains("dazd")) {
            return ShmuAlertCategory.RAIN
        }
        return ShmuAlertCategory.OTHER
    }

    private fun stripDiacritics(input: String): String =
        TextNormalizer.stripDiacritics(input, lowercase = true)

    private fun elementsByLocalName(parent: Element, localName: String): List<Element> =
        SecureXmlDomSupport.elementsByLocalName(parent, localName)

    private fun firstDescendantElement(parent: Element, localName: String): Element? =
        SecureXmlDomSupport.firstDescendantElement(parent, localName)

    private fun firstDescendantText(parent: Element, localName: String): String? =
        SecureXmlDomSupport.firstDescendantText(parent, localName)

    private fun parseIsoTimestamp(raw: String?): Long? =
        SecureXmlDomSupport.parseFlexibleIsoTimestamp(raw)

    private fun String.cleanText(): String? =
        SecureXmlDomSupport.cleanCollapsedWhitespace(this)
}
