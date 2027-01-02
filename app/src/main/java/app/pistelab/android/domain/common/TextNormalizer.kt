package app.pistelab.android.domain.common

import java.text.Normalizer
import java.util.Locale

/**
 * Shared pure-Kotlin diacritic stripping, European special-letter transliteration
 * (`ß -> ss`, `ł -> l`, `đ -> d`, `ø -> o`, `æ -> ae`, `œ -> oe`), and token-boundary phrase
 * matching across resort catalogs, OSM matchers, and weather/status feeds.
 */
object TextNormalizer {

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALPHANUM_REGEX = Regex("""[^\p{L}\p{N}]+""")

    /**
     * Transliterates European Latin letters that Unicode NFD does not decompose (`ß`, `ł`, `đ`,
     * `ø`, `æ`, `œ`) and strips all combining diacritical marks while preserving original case
     * or lowercasing when [lowercase] is `true`.
     */
    fun stripDiacritics(raw: String, lowercase: Boolean = true): String {
        if (raw.isEmpty()) return ""
        val prepared = transliterateNonDecomposableLatin(
            if (lowercase) raw.lowercase(Locale.ROOT) else raw
        )
        val decomposed = Normalizer.normalize(prepared, Normalizer.Form.NFD)
        val withoutLatinDiacritics = DIACRITICS_REGEX.replace(decomposed, "")
        return Normalizer.normalize(withoutLatinDiacritics, Normalizer.Form.NFC)
    }

    /**
     * Normalizes [raw] into lowercase space-separated ASCII `[a-z0-9]` tokens.
     */
    fun normalizeAlphanumeric(raw: String): String {
        if (raw.isBlank()) return ""
        val stripped = stripDiacritics(raw, lowercase = true)
        return NON_ALPHANUM_REGEX.replace(stripped, " ").trim()
    }

    /**
     * Returns `true` when [haystackNorm] equals [needleNorm] or contains [needleNorm] bounded by
     * space token boundaries. Both arguments should be pre-normalized via [normalizeAlphanumeric].
     */
    fun containsWholePhrase(haystackNorm: String, needleNorm: String): Boolean {
        if (needleNorm.isEmpty() || haystackNorm.isEmpty()) return false
        if (haystackNorm == needleNorm) return true
        return " $haystackNorm ".contains(" $needleNorm ")
    }

    private fun transliterateNonDecomposableLatin(input: String): String {
        var needsBuilder = false
        for (i in input.indices) {
            when (input[i]) {
                'ß', 'ẞ', 'ł', 'Ł', 'đ', 'Đ', 'ø', 'Ø', 'æ', 'Æ', 'œ', 'Œ' -> {
                    needsBuilder = true
                    break
                }
            }
        }
        if (!needsBuilder) return input

        val sb = StringBuilder(input.length + 4)
        for (i in input.indices) {
            when (val ch = input[i]) {
                'ß' -> sb.append("ss")
                'ẞ' -> sb.append("SS")
                'ł' -> sb.append('l')
                'Ł' -> sb.append('L')
                'đ' -> sb.append('d')
                'Đ' -> sb.append('D')
                'ø' -> sb.append('o')
                'Ø' -> sb.append('O')
                'æ' -> sb.append("ae")
                'Æ' -> sb.append("AE")
                'œ' -> sb.append("oe")
                'Œ' -> sb.append("OE")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
