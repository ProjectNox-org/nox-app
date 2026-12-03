/*
 * Ported and adapted from Tadami (https://github.com/andarcanum/Tadami-Aniyomi-fork),
 * commit b62d33a47f9a3865450bf44dc52c58aeeba78791, licensed under the Apache License, Version 2.0.
 */
package eu.kanade.tachiyomi.extension.novel.translation

import kotlinx.serialization.Serializable
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor
import java.nio.ByteBuffer
import java.security.MessageDigest

@Serializable
data class NovelTranslationFragment(
    val id: Int,
    val sourceIndex: Int,
    val partIndex: Int,
    val partCount: Int,
    val sourceText: String,
    val separatorAfter: String = "",
    val translatedText: String? = null,
    val attempts: Int = 0,
    val firstFailureAt: Long? = null,
    val nextAttemptAt: Long = 0L,
    val failure: NovelTranslationFailure? = null,
) {
    val isComplete: Boolean get() = !translatedText.isNullOrBlank()
}

data class ProtectedStructuralText(
    val preparedText: String,
    val tokens: List<Pair<String, String>>,
)

data class HtmlNovelTranslationPlan(
    val document: Document,
    val textNodes: List<TextNode>,
    val segments: List<String>,
) {
    fun render(translatedByIndex: Map<Int, String>): String {
        textNodes.forEachIndexed { idx, node ->
            val translated = translatedByIndex[idx] ?: return@forEachIndexed
            val original = node.wholeText
            val leadingWs = original.takeWhile(Char::isWhitespace)
            val trailingWs = original.drop(leadingWs.length).takeLastWhile(Char::isWhitespace)
            node.text("$leadingWs${translated.trim()}$trailingWs")
        }
        return document.body().html()
    }
}

object NovelTranslationFragmentPlanner {

    private val HTML_TAG_REGEX = Regex(
        "(?i)<\\s*/?\\s*(p|div|br|span|img|a|b|strong|i|em|u|s|hr|h[1-6]|ul|ol|li|blockquote|" +
            "table|thead|tbody|tr|td|th|section|article|main|figure|figcaption|ruby|rt|rp|sup|sub|pre)\\b[^>]*>",
    )
    private val IMAGE_TOKEN_REGEX = Regex("""\[\[IMG:[^\]]+\]\]""")
    private val NON_TRANSLATABLE_PARENTS = setOf("script", "style", "noscript", "svg", "pre", "code", "rt", "rp")

    fun containsHtmlMarkup(text: String): Boolean = HTML_TAG_REGEX.containsMatchIn(text)

    /** Protects structural `[[IMG:...]]` markers verbatim from machine/LLM mutation. */
    fun protectStructuralTokens(text: String): ProtectedStructuralText {
        val tokens = mutableListOf<Pair<String, String>>()
        var counter = 0
        val replaced = IMAGE_TOKEN_REGEX.replace(text) { match ->
            val placeholder = "NOXIMG${counter.toString().padStart(4, '0')}END"
            counter++
            tokens += placeholder to match.value
            placeholder
        }
        return ProtectedStructuralText(preparedText = replaced, tokens = tokens)
    }

    fun restoreStructuralTokens(text: String, tokens: List<Pair<String, String>>): String {
        var out = text
        for ((placeholder, original) in tokens) {
            val idxSuffix = placeholder.removePrefix("NOXIMG").removeSuffix("END")
            val pattern = Regex("""NOXIMG\s*${Regex.escape(idxSuffix)}\s*END""", RegexOption.IGNORE_CASE)
            out = pattern.replace(out) { original }
        }
        return out
    }

    /**
     * Parses HTML safely and collects translatable [TextNode] segments while preserving every
     * DOM element, attribute, link, emphasis, and image in place.
     */
    fun extractHtmlPlan(html: String): HtmlNovelTranslationPlan {
        val doc = Jsoup.parseBodyFragment(html)
        doc.outputSettings().prettyPrint(false)
        val nodes = mutableListOf<TextNode>()
        val segments = mutableListOf<String>()

        NodeTraversor.traverse(
            object : NodeVisitor {
                override fun head(node: Node, depth: Int) {
                    if (node is TextNode) {
                        val trimmed = node.wholeText.trim()
                        if (trimmed.isNotEmpty() && !hasIgnoredAncestor(node)) {
                            nodes += node
                            segments += trimmed
                        }
                    }
                }

                override fun tail(node: Node, depth: Int) = Unit
            },
            doc.body(),
        )
        return HtmlNovelTranslationPlan(document = doc, textNodes = nodes, segments = segments)
    }

    private fun hasIgnoredAncestor(node: Node): Boolean {
        var cur: Node? = node.parent()
        while (cur != null) {
            if (cur is Element && cur.tagName().lowercase() in NON_TRANSLATABLE_PARENTS) {
                return true
            }
            cur = cur.parent()
        }
        return false
    }

    fun plan(segments: List<String>, maxFragmentChars: Int = 2_000): List<NovelTranslationFragment> {
        require(maxFragmentChars in 32..16_384)
        val result = mutableListOf<NovelTranslationFragment>()
        segments.forEachIndexed { sourceIndex, text ->
            require(text.isNotBlank()) { "Source block is empty" }
            val parts = split(text, maxFragmentChars)
            parts.forEachIndexed { partIndex, part ->
                result += NovelTranslationFragment(
                    id = result.size,
                    sourceIndex = sourceIndex,
                    partIndex = partIndex,
                    partCount = parts.size,
                    sourceText = part,
                    separatorAfter = if (partIndex < parts.lastIndex) part.takeLastWhile(Char::isWhitespace) else "",
                )
            }
        }
        return result
    }

    fun batches(
        fragments: List<NovelTranslationFragment>,
        now: Long,
        maxFragments: Int,
        maxRequestChars: Int,
    ): List<List<NovelTranslationFragment>> {
        require(maxFragments > 0 && maxRequestChars > 0)
        val result = mutableListOf<List<NovelTranslationFragment>>()
        var current = mutableListOf<NovelTranslationFragment>()
        var chars = 0
        fun flush() {
            if (current.isNotEmpty()) result += current
            current = mutableListOf()
            chars = 0
        }
        fragments.asSequence()
            .filter { !it.isComplete && it.nextAttemptAt <= now }
            .sortedBy { it.id }
            .forEach { fragment ->
                val granular = fragment.failure?.kind == NovelTranslationFailureKind.TRUNCATED ||
                    fragment.failure?.kind == NovelTranslationFailureKind.INVALID_RESPONSE
                if (granular) flush()
                if (current.size >= maxFragments ||
                    (current.isNotEmpty() && chars + fragment.sourceText.length > maxRequestChars)
                ) {
                    flush()
                }
                current += fragment
                chars += fragment.sourceText.length
                if (granular) flush()
            }
        flush()
        return result
    }

    /** Only whole, validated source blocks can be assembled; partial blocks remain untranslated. */
    fun assemble(fragments: List<NovelTranslationFragment>): Map<Int, String> =
        fragments.groupBy { it.sourceIndex }.mapNotNull { (index, parts) ->
            val ordered = parts.sortedBy { it.partIndex }
            val count = ordered.first().partCount
            if (ordered.size != count ||
                ordered.map { it.partIndex } != (0 until count).toList() ||
                ordered.any { !it.isComplete || it.partCount != count }
            ) {
                null
            } else {
                index to ordered.joinToString("") { it.translatedText!!.trim() + it.separatorAfter }
            }
        }.toMap()

    fun progress(fragments: List<NovelTranslationFragment>): Int {
        val total = fragments.sumOf { it.sourceText.length.toLong() }
        if (total <= 0L) return 0
        val complete = fragments.filter { it.isComplete }.sumOf { it.sourceText.length.toLong() }
        return ((complete * 100L) / total).toInt().coerceIn(0, 99)
    }

    fun sourceFingerprint(segments: List<String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(ByteBuffer.allocate(4).putInt(segments.size).array())
        segments.forEach { text ->
            val bytes = text.toByteArray(Charsets.UTF_8)
            digest.update(ByteBuffer.allocate(4).putInt(bytes.size).array())
            digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun sourceSegments(fragments: List<NovelTranslationFragment>): List<String> =
        fragments.groupBy { it.sourceIndex }.toSortedMap().map { (_, parts) ->
            parts.sortedBy { it.partIndex }.joinToString("") { it.sourceText }
        }

    private fun split(text: String, limit: Int): List<String> {
        val parts = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + limit, text.length)
            if (end < text.length) {
                if (Character.isHighSurrogate(text[end - 1]) && Character.isLowSurrogate(text[end])) end--
                var boundary = end
                while (boundary > start + limit / 2 && !text[boundary - 1].isWhitespace()) boundary--
                if (boundary > start + limit / 2) end = boundary
            }
            parts += text.substring(start, end)
            start = end
        }
        return parts
    }
}
