/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.watch

/**
 * Computes clean before/after line diffs and filters trivial formatting/noise changes.
 */
object WatchDiffEngine {

    private val RELATIVE_TIME_NOISE = Regex(
        "^(?:updated\\s+|last\\s+updated\\s+)?(?:just now|\\d+\\s+(?:sec|secs|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours|day|days)\\s+ago)$",
        RegexOption.IGNORE_CASE
    )

    fun normalizeForComparison(text: String, ignoreNumbersNoise: Boolean = false): String {
        val lines = text.lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                if (RELATIVE_TIME_NOISE.matches(line)) return@mapNotNull null
                if (ignoreNumbersNoise) {
                    val masked = line.replace(Regex("\\b\\d{1,3}(?:,\\d{3})*(?:\\.\\d+)?\\b"), "#")
                    if (masked == "#") null else masked
                } else {
                    line
                }
            }
        return lines.joinToString("\n")
    }

    fun diff(
        beforeText: String,
        afterText: String,
        ignoreNumbersNoise: Boolean = false
    ): WatchDiffResult {
        val normBefore = normalizeForComparison(beforeText, ignoreNumbersNoise)
        val normAfter = normalizeForComparison(afterText, ignoreNumbersNoise)
        if (normBefore == normAfter) {
            val baseLines = splitCleanLines(afterText)
            return WatchDiffResult(
                hasMeaningfulChange = false,
                addedLines = 0,
                removedLines = 0,
                summaryLabel = "No changes",
                lines = baseLines.mapIndexed { idx, txt ->
                    WatchDiffLine(WatchDiffLineType.UNCHANGED, idx + 1, idx + 1, txt)
                }
            )
        }

        val a = splitCleanLines(beforeText)
        val b = splitCleanLines(afterText)
        val lines = computeLineDiff(a, b)
        val added = lines.count { it.type == WatchDiffLineType.ADDED }
        val removed = lines.count { it.type == WatchDiffLineType.REMOVED }

        val changedTokenChars = lines
            .filter { it.type != WatchDiffLineType.UNCHANGED }
            .sumOf { it.text.replace(Regex("\\s+"), "").length }
        val meaningful = (added > 0 || removed > 0) && changedTokenChars >= 1

        val summary = when {
            added > 0 && removed > 0 -> "+$added / -$removed lines"
            added > 0 -> "+$added line${if (added == 1) "" else "s"}"
            removed > 0 -> "-$removed line${if (removed == 1) "" else "s"}"
            else -> "Updated"
        }

        return WatchDiffResult(
            hasMeaningfulChange = meaningful,
            addedLines = added,
            removedLines = removed,
            summaryLabel = summary,
            lines = lines
        )
    }

    private fun splitCleanLines(raw: String): List<String> {
        return raw.lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .take(400)
    }

    private fun computeLineDiff(a: List<String>, b: List<String>): List<WatchDiffLine> {
        val n = a.size
        val m = b.size
        // Guard memory on large pages by trimming identical prefix/suffix first
        var prefix = 0
        while (prefix < n && prefix < m && a[prefix] == b[prefix]) {
            prefix++
        }
        var suffix = 0
        while (suffix < (n - prefix) && suffix < (m - prefix) &&
            a[n - 1 - suffix] == b[m - 1 - suffix]
        ) {
            suffix++
        }

        val midA = a.subList(prefix, n - suffix)
        val midB = b.subList(prefix, m - suffix)
        val out = ArrayList<WatchDiffLine>(n + m)

        for (i in 0 until prefix) {
            out.add(WatchDiffLine(WatchDiffLineType.UNCHANGED, i + 1, i + 1, a[i]))
        }

        if (midA.size * midB.size <= 160_000) {
            val lcs = Array(midA.size + 1) { IntArray(midB.size + 1) }
            for (i in midA.size - 1 downTo 0) {
                for (j in midB.size - 1 downTo 0) {
                    lcs[i][j] = if (midA[i] == midB[j]) {
                        lcs[i + 1][j + 1] + 1
                    } else {
                        maxOf(lcs[i + 1][j], lcs[i][j + 1])
                    }
                }
            }
            var i = 0
            var j = 0
            while (i < midA.size && j < midB.size) {
                when {
                    midA[i] == midB[j] -> {
                        out.add(WatchDiffLine(WatchDiffLineType.UNCHANGED, prefix + i + 1, prefix + j + 1, midA[i]))
                        i++
                        j++
                    }
                    lcs[i + 1][j] >= lcs[i][j + 1] -> {
                        out.add(WatchDiffLine(WatchDiffLineType.REMOVED, prefix + i + 1, null, midA[i]))
                        i++
                    }
                    else -> {
                        out.add(WatchDiffLine(WatchDiffLineType.ADDED, null, prefix + j + 1, midB[j]))
                        j++
                    }
                }
            }
            while (i < midA.size) {
                out.add(WatchDiffLine(WatchDiffLineType.REMOVED, prefix + i + 1, null, midA[i]))
                i++
            }
            while (j < midB.size) {
                out.add(WatchDiffLine(WatchDiffLineType.ADDED, null, prefix + j + 1, midB[j]))
                j++
            }
        } else {
            midA.forEachIndexed { idx, line ->
                out.add(WatchDiffLine(WatchDiffLineType.REMOVED, prefix + idx + 1, null, line))
            }
            midB.forEachIndexed { idx, line ->
                out.add(WatchDiffLine(WatchDiffLineType.ADDED, null, prefix + idx + 1, line))
            }
        }

        val sufStartA = n - suffix
        val sufStartB = m - suffix
        for (k in 0 until suffix) {
            out.add(
                WatchDiffLine(
                    WatchDiffLineType.UNCHANGED,
                    sufStartA + k + 1,
                    sufStartB + k + 1,
                    a[sufStartA + k]
                )
            )
        }
        return out
    }
}
