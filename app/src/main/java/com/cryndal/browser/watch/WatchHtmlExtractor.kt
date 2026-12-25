/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.watch

import java.util.Locale

data class WatchHtmlExtraction(
    val text: String,
    val title: String = "",
    val selectorMatched: Boolean = true,
    val disallowAiSummary: Boolean = false
)

/**
 * Lightweight, dependency-free HTML parser and CSS selector extractor designed for
 * battery-efficient background checks inside WorkManager without spinning up a WebView.
 */
object WatchHtmlExtractor {

    private val VOID_TAGS = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "source", "track", "wbr"
    )
    private val SKIP_CONTENT_TAGS = setOf("script", "style", "noscript", "template", "svg")
    private val BLOCK_TAGS = setOf(
        "address", "article", "aside", "blockquote", "br", "dd", "div", "dl", "dt",
        "fieldset", "figcaption", "figure", "footer", "form", "h1", "h2", "h3",
        "h4", "h5", "h6", "header", "hr", "li", "main", "nav", "ol", "p", "pre",
        "section", "table", "td", "th", "tr", "ul"
    )

    private class Node(
        val tag: String,
        val attrs: Map<String, String>,
        val parent: Node?
    ) {
        val id: String = attrs["id"].orEmpty()
        val classes: Set<String> = attrs["class"].orEmpty()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .toSet()
        val children: MutableList<Node> = mutableListOf()
        val textParts: MutableList<String> = mutableListOf()
    }

    fun extract(html: String, cssSelector: String = ""): WatchHtmlExtraction {
        if (html.isBlank()) {
            return WatchHtmlExtraction(text = "", title = "", selectorMatched = cssSelector.isBlank())
        }
        val root = Node("root", emptyMap(), null)
        var current: Node = root
        var pageTitle = ""
        var disallowAi = false
        val len = html.length
        var i = 0

        while (i < len) {
            val lt = html.indexOf('<', i)
            if (lt < 0) {
                appendText(current, html.substring(i))
                break
            }
            if (lt > i) {
                appendText(current, html.substring(i, lt))
            }

            // Comment <!-- ... -->
            if (html.startsWith("<!--", lt)) {
                val endComment = html.indexOf("-->", lt + 4)
                i = if (endComment >= 0) endComment + 3 else len
                continue
            }
            // Doctype or processing instruction <! ... > / <? ... >
            if (lt + 1 < len && (html[lt + 1] == '!' || html[lt + 1] == '?')) {
                val endBang = html.indexOf('>', lt + 2)
                i = if (endBang >= 0) endBang + 1 else len
                continue
            }

            val gt = findTagEnd(html, lt + 1)
            if (gt < 0) {
                appendText(current, html.substring(lt))
                break
            }

            val rawInside = html.substring(lt + 1, gt).trim()
            i = gt + 1
            if (rawInside.isEmpty()) continue

            if (rawInside.startsWith("/")) {
                val closeTag = rawInside.substring(1).trim().lowercase(Locale.ROOT)
                var walk: Node? = current
                while (walk != null && walk !== root) {
                    if (walk.tag == closeTag) {
                        current = walk.parent ?: root
                        break
                    }
                    walk = walk.parent
                }
                continue
            }

            val selfClosing = rawInside.endsWith("/")
            val tagBody = if (selfClosing) rawInside.dropLast(1).trim() else rawInside
            val (tagName, attrs) = parseTagAndAttrs(tagBody)
            if (tagName.isEmpty()) continue

            if (tagName == "meta") {
                val metaName = attrs["name"].orEmpty().lowercase(Locale.ROOT)
                val metaContent = attrs["content"].orEmpty().lowercase(Locale.ROOT)
                if (metaName == "robots" || metaName.contains("ai") || metaName == "googlebot") {
                    if (metaContent.contains("noai") || metaContent.contains("noimageai")) {
                        disallowAi = true
                    }
                }
            }

            if (tagName == "title" && !selfClosing) {
                val closeTitle = indexOfClosingTag(html, i, "title")
                if (closeTitle >= 0) {
                    pageTitle = decodeEntities(html.substring(i, closeTitle))
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    i = skipPastTagEnd(html, closeTitle)
                }
                continue
            }

            if (tagName in SKIP_CONTENT_TAGS) {
                if (!selfClosing) {
                    val closeSkip = indexOfClosingTag(html, i, tagName)
                    i = if (closeSkip >= 0) skipPastTagEnd(html, closeSkip) else len
                }
                continue
            }

            if (tagName == "br" || tagName == "hr") {
                current.textParts.add("\n")
                continue
            }

            val node = Node(tagName, attrs, current)
            current.children.add(node)
            if (!selfClosing && tagName !in VOID_TAGS) {
                current = node
            }
        }

        val cleanSelector = WatchUrlGuard.sanitizeSelector(cssSelector)
        if (cleanSelector.isNotEmpty()) {
            val matched = selectNodes(root, cleanSelector)
            if (matched.isEmpty()) {
                return WatchHtmlExtraction(
                    text = "",
                    title = pageTitle,
                    selectorMatched = false,
                    disallowAiSummary = disallowAi
                )
            }
            val combined = matched
                .map { normalizeExtractedText(collectText(it)) }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString("\n\n")
                .take(WatchUrlGuard.MAX_SNAPSHOT_CHARS)
            return WatchHtmlExtraction(
                text = combined,
                title = pageTitle,
                selectorMatched = true,
                disallowAiSummary = disallowAi
            )
        }

        // Full-page mode: prefer <main> or <article> when meaningful, otherwise <body>/root
        val bodyNode = findFirstByTag(root, "main")
            ?: findFirstByTag(root, "article")
            ?: findFirstByTag(root, "body")
            ?: root
        val extracted = normalizeExtractedText(collectText(bodyNode))
            .take(WatchUrlGuard.MAX_SNAPSHOT_CHARS)
        return WatchHtmlExtraction(
            text = extracted,
            title = pageTitle,
            selectorMatched = true,
            disallowAiSummary = disallowAi
        )
    }

    private fun appendText(node: Node, raw: String) {
        if (raw.isEmpty()) return
        node.textParts.add(decodeEntities(raw))
    }

    private fun findTagEnd(html: String, start: Int): Int {
        var quote: Char? = null
        var i = start
        while (i < html.length) {
            val ch = html[i]
            if (quote != null) {
                if (ch == quote) quote = null
            } else {
                if (ch == '"' || ch == '\'') {
                    quote = ch
                } else if (ch == '>') {
                    return i
                }
            }
            i++
        }
        return -1
    }

    private fun indexOfClosingTag(html: String, start: Int, tag: String): Int {
        val target = "</$tag"
        var idx = start
        while (idx < html.length) {
            val hit = html.indexOf(target, idx, ignoreCase = true)
            if (hit < 0) return -1
            val afterPos = hit + target.length
            if (afterPos >= html.length) return hit
            val next = html[afterPos]
            if (next == '>' || next.isWhitespace() || next == '/') return hit
            idx = afterPos
        }
        return -1
    }

    private fun skipPastTagEnd(html: String, closeTagStart: Int): Int {
        val end = html.indexOf('>', closeTagStart)
        return if (end >= 0) end + 1 else html.length
    }

    private fun parseTagAndAttrs(tagBody: String): Pair<String, Map<String, String>> {
        var i = 0
        val n = tagBody.length
        while (i < n && !tagBody[i].isWhitespace()) i++
        val tagName = tagBody.substring(0, i).lowercase(Locale.ROOT)
        if (tagName.isEmpty()) return "" to emptyMap()
        if (i >= n) return tagName to emptyMap()

        val attrs = HashMap<String, String>()
        while (i < n) {
            while (i < n && tagBody[i].isWhitespace()) i++
            if (i >= n) break
            val nameStart = i
            while (i < n && !tagBody[i].isWhitespace() && tagBody[i] != '=') i++
            val attrName = tagBody.substring(nameStart, i).lowercase(Locale.ROOT)
            while (i < n && tagBody[i].isWhitespace()) i++
            var attrVal = ""
            if (i < n && tagBody[i] == '=') {
                i++
                while (i < n && tagBody[i].isWhitespace()) i++
                if (i < n && (tagBody[i] == '"' || tagBody[i] == '\'')) {
                    val q = tagBody[i++]
                    val valStart = i
                    while (i < n && tagBody[i] != q) i++
                    attrVal = decodeEntities(tagBody.substring(valStart, i))
                    if (i < n && tagBody[i] == q) i++
                } else {
                    val valStart = i
                    while (i < n && !tagBody[i].isWhitespace()) i++
                    attrVal = decodeEntities(tagBody.substring(valStart, i))
                }
            }
            if (attrName.isNotEmpty() && !attrs.containsKey(attrName)) {
                attrs[attrName] = attrVal
            }
        }
        return tagName to attrs
    }

    private fun findFirstByTag(node: Node, tag: String): Node? {
        for (child in node.children) {
            if (child.tag == tag) return child
            findFirstByTag(child, tag)?.let { return it }
        }
        return null
    }

    private fun collectText(node: Node): String {
        val sb = StringBuilder()
        fun walk(cur: Node) {
            if (cur.tag in BLOCK_TAGS) sb.append('\n')
            for (t in cur.textParts) {
                sb.append(t)
            }
            for (child in cur.children) {
                walk(child)
            }
            if (cur.tag in BLOCK_TAGS) sb.append('\n')
        }
        walk(node)
        return sb.toString()
    }

    internal fun normalizeExtractedText(raw: String): String {
        return raw
            .replace('\u00A0', ' ')
            .lines()
            .map { line -> line.replace(Regex("[ \\t\\f]+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    // ---- Lightweight CSS Selector Matching ----

    private data class SimpleSelector(
        val tag: String?,
        val id: String?,
        val classes: List<String>,
        val attrPairs: List<Pair<String, String?>>,
        val nthOfType: Int?
    )

    private sealed interface SelectorSegment {
        data class Simple(val selector: SimpleSelector) : SelectorSegment
        data object Descendant : SelectorSegment
        data object Child : SelectorSegment
    }

    private fun selectNodes(root: Node, selectorList: String): List<Node> {
        val allNodes = ArrayList<Node>()
        fun collectAll(n: Node) {
            for (c in n.children) {
                allNodes.add(c)
                collectAll(c)
            }
        }
        collectAll(root)

        val candidates = selectorList.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val result = ArrayList<Node>()
        val seen = HashSet<Node>()

        for (rawSel in candidates) {
            val chain = parseSelectorChain(rawSel) ?: continue
            for (node in allNodes) {
                if (matchesChain(node, chain, chain.lastIndex)) {
                    if (seen.add(node)) result.add(node)
                }
            }
        }
        return result
    }

    private fun parseSelectorChain(raw: String): List<SelectorSegment>? {
        val normalized = raw
            .replace(Regex("\\s*>\\s*"), " > ")
            .trim()
        if (normalized.isEmpty()) return null
        val tokens = normalized.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val segments = ArrayList<SelectorSegment>()
        for (tok in tokens) {
            if (tok == ">") {
                if (segments.isEmpty() || segments.last() !is SelectorSegment.Simple) return null
                segments.add(SelectorSegment.Child)
            } else {
                if (segments.isNotEmpty() && segments.last() is SelectorSegment.Simple) {
                    segments.add(SelectorSegment.Descendant)
                }
                val parsed = parseSimpleSelector(tok) ?: return null
                segments.add(SelectorSegment.Simple(parsed))
            }
        }
        if (segments.isEmpty() || segments.last() !is SelectorSegment.Simple) return null
        return segments
    }

    private fun parseSimpleSelector(token: String): SimpleSelector? {
        var idx = 0
        val n = token.length
        var tag: String? = null
        var id: String? = null
        val classes = mutableListOf<String>()
        val attrs = mutableListOf<Pair<String, String?>>()
        var nthOfType: Int? = null

        if (idx < n && token[idx] !in setOf('#', '.', '[', ':')) {
            val start = idx
            while (idx < n && token[idx] !in setOf('#', '.', '[', ':')) idx++
            val t = token.substring(start, idx).lowercase(Locale.ROOT)
            if (t != "*") tag = t
        }

        while (idx < n) {
            when (token[idx]) {
                '#' -> {
                    idx++
                    val start = idx
                    while (idx < n && token[idx] !in setOf('#', '.', '[', ':')) idx++
                    val valId = token.substring(start, idx)
                    if (valId.isEmpty()) return null
                    id = valId
                }
                '.' -> {
                    idx++
                    val start = idx
                    while (idx < n && token[idx] !in setOf('#', '.', '[', ':')) idx++
                    val cls = token.substring(start, idx)
                    if (cls.isEmpty()) return null
                    classes.add(cls)
                }
                '[' -> {
                    val close = token.indexOf(']', idx + 1)
                    if (close < 0) return null
                    val body = token.substring(idx + 1, close).trim()
                    val eq = body.indexOf('=')
                    if (eq > 0) {
                        val k = body.substring(0, eq).trim().removeSuffix("*").removeSuffix("^").removeSuffix("$").lowercase(Locale.ROOT)
                        val v = body.substring(eq + 1).trim().trim('"', '\'')
                        attrs.add(k to v)
                    } else if (body.isNotEmpty()) {
                        attrs.add(body.lowercase(Locale.ROOT) to null)
                    }
                    idx = close + 1
                }
                ':' -> {
                    val start = idx + 1
                    var end = start
                    while (end < n && token[end] !in setOf('#', '.', '[', ':')) end++
                    val pseudo = token.substring(start, end).lowercase(Locale.ROOT)
                    if (pseudo.startsWith("nth-of-type(") && pseudo.endsWith(")")) {
                        nthOfType = pseudo.removePrefix("nth-of-type(").removeSuffix(")").trim().toIntOrNull()
                    } else if (pseudo == "first-of-type") {
                        nthOfType = 1
                    }
                    idx = end
                }
                else -> idx++
            }
        }
        return SimpleSelector(tag, id, classes, attrs, nthOfType)
    }

    private fun matchesChain(node: Node, chain: List<SelectorSegment>, index: Int): Boolean {
        if (index < 0 || node.tag == "root") return false
        val seg = chain[index] as? SelectorSegment.Simple ?: return false
        if (!matchesSimple(node, seg.selector)) return false
        if (index == 0) return true

        val comb = chain[index - 1]
        val prevIndex = index - 2
        if (prevIndex < 0) return false
        return when (comb) {
            SelectorSegment.Child -> {
                val p = node.parent ?: return false
                matchesChain(p, chain, prevIndex)
            }
            SelectorSegment.Descendant -> {
                var p = node.parent
                while (p != null && p.tag != "root") {
                    if (matchesChain(p, chain, prevIndex)) return true
                    p = p.parent
                }
                false
            }
            is SelectorSegment.Simple -> false
        }
    }

    private fun matchesSimple(node: Node, sel: SimpleSelector): Boolean {
        if (sel.tag != null && node.tag != sel.tag) return false
        if (sel.id != null && node.id != sel.id) return false
        for (c in sel.classes) {
            if (c !in node.classes) return false
        }
        for ((k, expectedVal) in sel.attrPairs) {
            val actual = node.attrs[k] ?: return false
            if (expectedVal != null && actual != expectedVal) return false
        }
        if (sel.nthOfType != null) {
            val siblings = node.parent?.children?.filter { it.tag == node.tag } ?: return false
            val pos = siblings.indexOfFirst { it === node } + 1
            if (pos != sel.nthOfType) return false
        }
        return true
    }

    private fun decodeEntities(text: String): String {
        if (!text.contains('&')) return text
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '&') {
                val semi = text.indexOf(';', i + 1)
                if (semi > i && semi - i <= 10) {
                    val entity = text.substring(i + 1, semi)
                    val decoded = decodeEntity(entity)
                    if (decoded != null) {
                        sb.append(decoded)
                        i = semi + 1
                        continue
                    }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    private fun decodeEntity(name: String): String? {
        return when (name) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos", "#39" -> "'"
            "nbsp" -> " "
            "ndash" -> "–"
            "mdash" -> "—"
            "hellip" -> "…"
            "copy" -> "©"
            "reg" -> "®"
            "trade" -> "™"
            else -> {
                if (name.startsWith("#x", ignoreCase = true)) {
                    name.substring(2).toIntOrNull(16)?.let { code ->
                        if (code in 1..0x10FFFF) String(Character.toChars(code)) else null
                    }
                } else if (name.startsWith("#")) {
                    name.substring(1).toIntOrNull(10)?.let { code ->
                        if (code in 1..0x10FFFF) String(Character.toChars(code)) else null
                    }
                } else {
                    null
                }
            }
        }
    }
}
