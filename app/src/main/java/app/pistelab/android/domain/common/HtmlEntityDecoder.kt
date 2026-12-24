package app.pistelab.android.domain.common

/**
 * Pure-Kotlin HTML entity decoder covering decimal (`&#123;`), case-insensitive hexadecimal
 * (`&#xE9;` / `&#X00E9;`), standard XML/typography entities, and European named entities
 * (Slovak, Czech, Polish, German, French/Valais, Italian, Slovenian, Croatian).
 */
object HtmlEntityDecoder {

    private val ENTITY_TOKEN_REGEX = Regex("""&(#[xX][0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-zA-Z][a-zA-Z0-9]{1,12});""")

    private val NAMED_ENTITIES: Map<String, String> = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "shy" to "",
        "ndash" to "–",
        "mdash" to "—",
        "minus" to "−",
        "deg" to "°",
        "hellip" to "…",
        "bull" to "•",
        "middot" to "·",
        "rsquo" to "’",
        "lsquo" to "‘",
        "rdquo" to "”",
        "ldquo" to "“",
        "raquo" to "»",
        "laquo" to "«",
        // German & Alpine
        "auml" to "ä",
        "Auml" to "Ä",
        "ouml" to "ö",
        "Ouml" to "Ö",
        "uuml" to "ü",
        "Uuml" to "Ü",
        "szlig" to "ß",
        // French / Swiss Valais & Italian
        "agrave" to "à",
        "Agrave" to "À",
        "aacute" to "á",
        "Aacute" to "Á",
        "acirc" to "â",
        "Acirc" to "Â",
        "aelig" to "æ",
        "AElig" to "Æ",
        "ccedil" to "ç",
        "Ccedil" to "Ç",
        "egrave" to "è",
        "Egrave" to "È",
        "eacute" to "é",
        "Eacute" to "É",
        "ecirc" to "ê",
        "Ecirc" to "Ê",
        "euml" to "ë",
        "Euml" to "Ë",
        "igrave" to "ì",
        "Igrave" to "Ì",
        "iacute" to "í",
        "Iacute" to "Í",
        "icirc" to "î",
        "Icirc" to "Î",
        "iuml" to "ï",
        "Iuml" to "Ï",
        "ograve" to "ò",
        "Ograve" to "Ò",
        "oacute" to "ó",
        "Oacute" to "Ó",
        "ocirc" to "ô",
        "Ocirc" to "Ô",
        "oelig" to "œ",
        "OElig" to "Œ",
        "ugrave" to "ù",
        "Ugrave" to "Ù",
        "uacute" to "ú",
        "Uacute" to "Ú",
        "ucirc" to "û",
        "Ucirc" to "Û",
        "yacute" to "ý",
        "Yacute" to "Ý",
        "yuml" to "ÿ",
        // Central European / Slavic (SK, CZ, PL, SI, HR)
        "ccaron" to "č",
        "Ccaron" to "Č",
        "cacute" to "ć",
        "Cacute" to "Ć",
        "dcaron" to "ď",
        "Dcaron" to "Ď",
        "dstrok" to "đ",
        "Dstrok" to "Đ",
        "ecaron" to "ě",
        "Ecaron" to "Ě",
        "eogon" to "ę",
        "Eogon" to "Ę",
        "aogon" to "ą",
        "Aogon" to "Ą",
        "lacute" to "ĺ",
        "Lacute" to "Ĺ",
        "lcaron" to "ľ",
        "Lcaron" to "Ľ",
        "lstrok" to "ł",
        "Lstrok" to "Ł",
        "nacute" to "ń",
        "Nacute" to "Ń",
        "ncaron" to "ň",
        "Ncaron" to "Ň",
        "racute" to "ŕ",
        "Racute" to "Ŕ",
        "rcaron" to "ř",
        "Rcaron" to "Ř",
        "sacute" to "ś",
        "Sacute" to "Ś",
        "scaron" to "š",
        "Scaron" to "Š",
        "tcaron" to "ť",
        "Tcaron" to "Ť",
        "uring" to "ů",
        "Uring" to "Ů",
        "zacute" to "ź",
        "Zacute" to "Ź",
        "zdot" to "ż",
        "Zdot" to "Ż",
        "zcaron" to "ž",
        "Zcaron" to "Ž"
    )

    fun decode(raw: String): String {
        val cleaned = if (raw.contains('\u00AD')) raw.replace("\u00AD", "") else raw
        if (!cleaned.contains('&')) return cleaned
        return ENTITY_TOKEN_REGEX.replace(cleaned) { match ->
            val token = match.groupValues[1]
            when {
                token.startsWith("#x", ignoreCase = true) -> {
                    val codePoint = token.substring(2).toIntOrNull(16)
                    codePoint?.takeIf { Character.isValidCodePoint(it) && it > 0 }
                        ?.let { String(Character.toChars(it)) }
                        ?: match.value
                }
                token.startsWith("#") -> {
                    val codePoint = token.substring(1).toIntOrNull()
                    codePoint?.takeIf { Character.isValidCodePoint(it) && it > 0 }
                        ?.let { String(Character.toChars(it)) }
                        ?: match.value
                }
                else -> NAMED_ENTITIES[token] ?: NAMED_ENTITIES[token.lowercase()] ?: match.value
            }
        }
    }
}
