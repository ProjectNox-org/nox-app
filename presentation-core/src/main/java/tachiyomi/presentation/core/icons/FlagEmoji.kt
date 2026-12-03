/*
 * Attribution: FlagEmoji helper adapted from Komikku (:presentation-core),
 * licensed under Apache License 2.0 / Mozilla Public License 2.0.
 */
package tachiyomi.presentation.core.icons

class FlagEmoji {
    companion object {
        /**
         * The regional indicators go from 0x1F1E6 (A) to 0x1F1FF (Z).
         * This is the A regional indicator value minus 65 decimal so
         * that we can just add this to the A-Z char.
         */
        private const val REGIONAL_INDICATOR_OFFSET: Int = 0x1F1A5

        private fun getRegionalIndicatorSymbol(character: Char): String {
            require(character in 'A'..'Z') { "Invalid character: you must use A-Z" }
            return String(Character.toChars(REGIONAL_INDICATOR_OFFSET + character.code))
        }

        fun getEmojiCountryFlag(countryCode: String): String {
            val code = countryCode.uppercase()
            return getRegionalIndicatorSymbol(code[0]) + getRegionalIndicatorSymbol(code[1])
        }

        fun getEmojiLangFlag(lang: String): String {
            return lang2Country(lang)?.let { getEmojiCountryFlag(it) } ?: "\uD83C\uDF0E"
        }

        private fun lang2Country(lang: String): String? {
            val trimmed = lang.trim().removePrefix("\u200e").removePrefix("\u200f")
            return langCodeToCountry(trimmed) ?: langCodeToCountry(normalizeNovelOrTag(trimmed))
        }

        private fun normalizeNovelOrTag(raw: String): String {
            val lower = raw.lowercase()
            return when {
                lower == "pt-br" || lower == "pt_br" || lower.contains("brasil") || lower.contains("brazil") -> "pt-BR"
                lower == "pt-pt" || lower == "pt_pt" -> "pt-PT"
                lower.contains("portugu") -> "pt-BR"
                lower == "es-419" || lower == "es_419" || lower.contains("latino") -> "es-419"
                lower == "zh-hans" || lower == "zh_hans" || lower == "zh-cn" || lower == "zh_cn" -> "zh-Hans"
                lower == "zh-hant" || lower == "zh_hant" || lower == "zh-tw" || lower == "zh_tw" -> "zh-Hant"
                lower == "nb-no" || lower == "nb_no" || lower == "nb" || lower.contains("norsk") || lower.contains("norwegian") -> "no"
                lower == "ka-ge" || lower == "ka_ge" -> "ka"
                lower.contains("english") -> "en"
                lower.contains("español") || lower.contains("espanol") || lower.contains("spanish") -> "es"
                lower.contains("franç") || lower.contains("franc") || lower.contains("french") -> "fr"
                lower.contains("deutsch") || lower.contains("german") -> "de"
                lower.contains("italian") -> "it"
                lower.contains("indonesia") -> "id"
                lower.contains("polski") || lower.contains("polish") -> "pl"
                lower.contains("việt") || lower.contains("viet") -> "vi"
                lower.contains("türk") || lower.contains("turk") -> "tr"
                lower.contains("русский") || lower.contains("russian") -> "ru"
                lower.contains("укра") || lower.contains("ukrainian") -> "uk"
                lower.contains("ไทย") || lower.contains("thai") -> "th"
                lower.contains("عرب") || lower.contains("arabic") -> "ar"
                lower.contains("中文") || lower.contains("chinese") -> "zh-Hans"
                lower.contains("日本") || lower.contains("japanese") -> "ja"
                lower.contains("한국") || lower.contains("조선") || lower.contains("korean") -> "ko"
                lower.contains("multi") -> "all"
                else -> lower
            }
        }

        private fun langCodeToCountry(lang: String): String? {
            return when (lang) {
                "all" -> "un"
                "af" -> "za"
                "am" -> "et"
                "ar" -> "eg"
                "az" -> "az"
                "be" -> "by"
                "bg" -> "bg"
                "bn" -> "bd"
                "br" -> "fr"
                "bs" -> "ba"
                "ca" -> "es"
                "ceb" -> "ph"
                "cn" -> "cn"
                "co" -> "es"
                "cs" -> "cz"
                "da" -> "dk"
                "de" -> "de"
                "el" -> "gr"
                "en" -> "us"
                "es-419" -> "mx"
                "es" -> "es"
                "et" -> "ee"
                "eu" -> "es"
                "fa" -> "ir"
                "fi" -> "fi"
                "fil" -> "ph"
                "fo" -> "fo"
                "fr" -> "fr"
                "ga" -> "ie"
                "gn" -> "py"
                "gu" -> "in"
                "ha" -> "ng"
                "he" -> "il"
                "hi" -> "in"
                "hr" -> "hr"
                "ht" -> "ht"
                "hu" -> "hu"
                "hy" -> "am"
                "id" -> "id"
                "ig" -> "ng"
                "is" -> "is"
                "it" -> "it"
                "ja" -> "jp"
                "jv" -> "id"
                "ka" -> "ge"
                "kk" -> "kz"
                "km" -> "kh"
                "kn" -> "in"
                "ko" -> "kr"
                "kr" -> "ng"
                "ku" -> "iq"
                "ky" -> "kg"
                "lb" -> "lu"
                "lmo" -> "it"
                "lo" -> "la"
                "lt" -> "lt"
                "lv" -> "lv"
                "mg" -> "mg"
                "mi" -> "nz"
                "mk" -> "mk"
                "ml" -> "in"
                "mn" -> "mn"
                "mo" -> "md"
                "mr" -> "in"
                "ms" -> "my"
                "mt" -> "mt"
                "my" -> "mm"
                "ne" -> "np"
                "nl" -> "nl"
                "no" -> "no"
                "ny" -> "mw"
                "pl" -> "pl"
                "ps" -> "af"
                "pt-BR" -> "br"
                "pt-PT" -> "pt"
                "pt" -> "pt"
                "rm" -> "ch"
                "ro" -> "ro"
                "ru" -> "ru"
                "sd" -> "pk"
                "sh" -> "hr"
                "si" -> "lk"
                "sk" -> "sk"
                "sl" -> "si"
                "sm" -> "ws"
                "sn" -> "zw"
                "so" -> "so"
                "sq" -> "al"
                "sr" -> "hr"
                "st" -> "ls"
                "sv" -> "se"
                "sw" -> "tz"
                "ta" -> "in"
                "te" -> "in"
                "tg" -> "tj"
                "th" -> "th"
                "ti" -> "er"
                "tk" -> "tm"
                "tl" -> "ph"
                "to" -> "to"
                "tr" -> "tr"
                "uk" -> "ua"
                "ur" -> "pk"
                "uz" -> "uz"
                "vec" -> "it"
                "vi" -> "vn"
                "yo" -> "ng"
                "zh-Hans" -> "cn"
                "zh-Hant" -> "tw"
                "zh" -> "cn"
                "zu" -> "za"
                "gl" -> "es"
                "in" -> "id"
                "nb-NO" -> "no"
                "nn" -> "no"
                "sc" -> "it"
                "sdh" -> "ir"
                "sah" -> "ru"
                "cv" -> "ru"
                "sa" -> "in"
                "ka-GE" -> "ge"
                "zh-CN" -> "cn"
                "zh-TW" -> "tw"
                else -> null
            }
        }
    }
}
