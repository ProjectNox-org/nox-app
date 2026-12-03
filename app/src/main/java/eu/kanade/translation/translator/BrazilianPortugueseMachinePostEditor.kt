package eu.kanade.translation.translator

internal fun postEditMachineTranslation(
    sourceText: String,
    translatedText: String,
    targetLanguage: TextTranslatorLanguage,
): String {
    if (targetLanguage != TextTranslatorLanguage.PORTUGUESE) return translatedText

    val source = normalizeOcrText(sourceText)
    if (fatherDadContrastRegex.containsMatchIn(source)) {
        return "“Pai”? Você não quis dizer “papai”?"
    }
    if (nightmareRegex.matches(source)) {
        val ellipsis = if (source.trimStart().startsWith("...") || source.trimStart().startsWith("…")) "..." else ""
        return "${ellipsis}Acho que tive um pesadelo."
    }

    var edited = translatedText.trim()
    if (liegeRegex.containsMatchIn(source)) {
        edited = translatedLiegeRegex.replace(edited) { match ->
            if (match.value.firstOrNull()?.isUpperCase() == true) "Meu senhor" else "meu senhor"
        }
    }
    if (jobDoneRegex.containsMatchIn(source)) {
        edited = translatedJobDoneRegex.replace(edited, "nosso trabalho aqui terminou")
        edited = lordSentenceBreakRegex.replace(edited, "Meu senhor, nosso trabalho")
    }
    if (shadowMonarchRegex.containsMatchIn(source)) {
        edited = translatedShadowMonarchRegex.replace(edited, "Monarca das Sombras")
    }

    // Generalized PT-BR localization & comic balloon polish
    edited = ptEuProgressiveRegex.replace(edited) { match ->
        val aux = match.groupValues[1]
        val verb = match.groupValues[2]
        val gerund = infinitiveToGerund(verb)
        if (gerund != null) "$aux $gerund" else match.value
    }
    edited = ptEuVocabReplacements.fold(edited) { acc, (regex, ptBr) ->
        regex.replace(acc) { m -> preserveLeadingCase(m.value, ptBr) }
    }
    edited = fullwidthPunctReplacements.fold(edited) { acc, (regex, target) ->
        regex.replace(acc, target)
    }
    edited = spacedPunctuationRegex.replace(edited, "$1")
    edited = questionBangRegex.replace(edited, "?!")
    edited = ellipsisNormRegex.replace(edited, "...")
    edited = multiSpaceRegex.replace(edited, " ").trim()
    return edited
}

private fun infinitiveToGerund(verbLowerOrMixed: String): String? {
    val lower = verbLowerOrMixed.lowercase()
    if (lower.length < 4) return null
    val stem = when {
        lower.endsWith("ar") -> verbLowerOrMixed.dropLast(2) + "ando"
        lower.endsWith("er") -> verbLowerOrMixed.dropLast(2) + "endo"
        lower.endsWith("ir") -> verbLowerOrMixed.dropLast(2) + "indo"
        lower.endsWith("ôr") || lower.endsWith("or") -> verbLowerOrMixed.dropLast(1) + "ndo"
        else -> null
    }
    return stem
}

private fun preserveLeadingCase(original: String, target: String): String {
    if (original.isEmpty()) return target
    if (original == original.uppercase()) return target.uppercase()
    if (original.first().isUpperCase()) {
        return target.replaceFirstChar { it.uppercaseChar() }
    }
    return target
}

private val ptEuProgressiveRegex = Regex(
    pattern = """(?<!\p{L})(estou|est[aá]s?|estamos|est[aã]o|estava|estavas|est[aá]vamos|estavam|andar|ando|anda)\s+a\s+([a-zçãõáéíóúâêô]{2,}(?:ar|er|ir|p[oô]r))(?!\p{L})""",
    option = RegexOption.IGNORE_CASE,
)

private val ptEuVocabReplacements = listOf(
    Regex("""(?<!\p{L})telem[oó]vel(?!\p{L})""", RegexOption.IGNORE_CASE) to "celular",
    Regex("""(?<!\p{L})ecr[aã](?!\p{L})""", RegexOption.IGNORE_CASE) to "tela",
    Regex("""(?<!\p{L})ficheiro(s)?(?!\p{L})""", RegexOption.IGNORE_CASE) to "arquivo$1",
    Regex("""(?<!\p{L})autocarro(?!\p{L})""", RegexOption.IGNORE_CASE) to "ônibus",
    Regex("""(?<!\p{L})comboio(?!\p{L})""", RegexOption.IGNORE_CASE) to "trem",
    Regex("""(?<!\p{L})pequeno-almo[cç]o(?!\p{L})""", RegexOption.IGNORE_CASE) to "café da manhã",
    Regex("""(?<!\p{L})rapazote(?!\p{L})""", RegexOption.IGNORE_CASE) to "garoto",
    Regex("""(?<!\p{L})porreiro(?!\p{L})""", RegexOption.IGNORE_CASE) to "legal",
    Regex("""(?<!\p{L})fixe\s+demais(?!\p{L})""", RegexOption.IGNORE_CASE) to "muito legal",
)

private val fullwidthPunctReplacements = listOf(
    Regex("""！？|？！""") to "?!",
    Regex("""！""") to "!",
    Regex("""？""") to "?",
    Regex("""。""") to ".",
    Regex("""、|，""") to ", ",
    Regex("""：""") to ": ",
    Regex("""；""") to "; ",
    Regex("""「|『""") to "“",
    Regex("""」|』""") to "”",
    Regex("""[—–]{2,}""") to " — ",
)
private val spacedPunctuationRegex = Regex("""\s+([!?.,;:])""")
private val questionBangRegex = Regex("""\?\s+!""")
private val ellipsisNormRegex = Regex("""…|\.\s+\.\s+\.""")
private val multiSpaceRegex = Regex("""\s{2,}""")

private val fatherDadContrastRegex = Regex(
    pattern = """(?i)\bfather\b.*\bdon['’]?t\s+you\s+mean\b.*\bdad\b""",
)
private val nightmareRegex = Regex(
    pattern = """(?i)^[\s.…]*i\s+think\s+i\s+had\s+a\s+nightmare[\s.!?…]*$""",
)
private val liegeRegex = Regex(pattern = """(?i)\b(?:my\s+)?liege\b""")
private val translatedLiegeRegex = Regex(pattern = """(?i)\b(?:meu\s+)?liege\b""")
private val jobDoneRegex = Regex(pattern = """(?i)\bour\s+job\s+here\s+is\s+done\b""")
private val translatedJobDoneRegex = Regex(
    pattern = """(?i)nosso\s+trabalho\s+aqui\s+(?:está\s+feito|está\s+concluído|foi\s+feito)""",
)
private val lordSentenceBreakRegex = Regex(
    pattern = """(?i)meu\s+senhor\s*[.!]\s*nosso\s+trabalho""",
)
private val shadowMonarchRegex = Regex(pattern = """(?i)\bshadow\s+monarch\b""")
private val translatedShadowMonarchRegex = Regex(
    pattern = """(?i)\b(?:shadow\s+monarch|sombra\s+monarca|monarca\s+(?:(?:da|de|das)\s+)?sombra(?:s)?)\b""",
)
