/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.vault

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.cryndal.browser.core.ApkProvider
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.media.Downloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

data class VaultExportResult(
    val file: File,
    val fileName: String,
    val mimeType: String,
    val publishedUri: Uri?
)

object KnowledgeVaultExporter {

    private const val PDF_WIDTH = 595 // A4 pt @ 72dpi
    private const val PDF_HEIGHT = 842
    private const val PDF_MARGIN = 40f
    private const val PDF_MAX_PAGES = 40

    suspend fun exportMarkdown(
        context: Context,
        entries: List<VaultEntry>,
        documentTitle: String = "Cryndal Knowledge Vault"
    ): VaultExportResult? = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext null
        val fileName = KnowledgeVaultEngine.safeExportFileName(documentTitle, "md")
        val content = KnowledgeVaultEngine.buildMarkdownExport(entries, documentTitle)
        val outFile = confinedCacheFile(context, fileName) ?: return@withContext null
        try {
            FileOutputStream(outFile).use { it.write(content.toByteArray(StandardCharsets.UTF_8)) }
            val uri = Downloader.publishFile(context, outFile, fileName, "text/markdown")
            PrefsStore.addDownloadRecord(context, fileName, uri?.toString().orEmpty(), "text/markdown", outFile.length())
            VaultExportResult(outFile, fileName, "text/markdown", uri)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun exportPdf(
        context: Context,
        entries: List<VaultEntry>,
        documentTitle: String = "Cryndal Knowledge Vault"
    ): VaultExportResult? = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext null
        val fileName = KnowledgeVaultEngine.safeExportFileName(documentTitle, "pdf")
        val outFile = confinedCacheFile(context, fileName) ?: return@withContext null
        val doc = PdfDocument()
        try {
            val contentWidth = (PDF_WIDTH - PDF_MARGIN * 2).toInt()
            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(PDF_WIDTH, PDF_HEIGHT, pageNum).create())
            var canvas = page.canvas
            var y = PDF_MARGIN

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF111827.toInt()
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val h2Paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF0F172A.toInt()
                textSize = 13.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val h3Paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF334155.toInt()
                textSize = 10.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF1F2937.toInt()
                textSize = 9.8f
            }
            val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF475569.toInt()
                textSize = 8.6f
            }
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFE2E8F0.toInt()
                strokeWidth = 1f
            }

            fun startNextPage(): Boolean {
                doc.finishPage(page)
                if (pageNum >= PDF_MAX_PAGES) return false
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(PDF_WIDTH, PDF_HEIGHT, pageNum).create())
                canvas = page.canvas
                y = PDF_MARGIN
                return true
            }

            fun drawWrapped(
                text: String,
                paint: TextPaint,
                leftIndent: Float = 0f,
                accentBarColor: Int? = null,
                bottomGap: Float = 6f
            ): Boolean {
                if (text.isBlank()) return true
                val width = (contentWidth - leftIndent).toInt().coerceAtLeast(120)
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(2f, 1.15f)
                    .setIncludePad(false)
                    .build()

                val needed = layout.height.toFloat()
                if (y + needed > PDF_HEIGHT - PDF_MARGIN && y > PDF_MARGIN + 20f) {
                    if (!startNextPage()) return false
                }
                if (y + needed > PDF_HEIGHT - PDF_MARGIN) {
                    // Draw oversized block chunk-by-chunk line by line
                    for (line in 0 until layout.lineCount) {
                        val lineStart = layout.getLineStart(line)
                        val lineEnd = layout.getLineEnd(line)
                        val lineText = text.substring(lineStart, lineEnd).trimEnd('\n')
                        val lh = (layout.getLineBottom(line) - layout.getLineTop(line)).toFloat().coerceAtLeast(12f)
                        if (y + lh > PDF_HEIGHT - PDF_MARGIN) {
                            if (!startNextPage()) return false
                        }
                        if (accentBarColor != null) {
                            barPaint.color = accentBarColor
                            canvas.drawRect(PDF_MARGIN, y, PDF_MARGIN + 3f, y + lh, barPaint)
                        }
                        canvas.drawText(lineText, PDF_MARGIN + leftIndent, y + lh - 3f, paint)
                        y += lh
                    }
                    y += bottomGap
                    return true
                }

                if (accentBarColor != null) {
                    barPaint.color = accentBarColor
                    canvas.drawRect(PDF_MARGIN, y, PDF_MARGIN + 3f, y + needed, barPaint)
                }
                drawStaticLayout(canvas, layout, PDF_MARGIN + leftIndent, y)
                y += needed + bottomGap
                return true
            }

            drawWrapped(documentTitle, titlePaint, bottomGap = 4f)
            drawWrapped(
                "Cryndal Knowledge Vault · ${entries.size} saved ${if (entries.size == 1) "page" else "pages"}",
                metaPaint,
                bottomGap = 12f
            )
            canvas.drawLine(PDF_MARGIN, y, PDF_WIDTH - PDF_MARGIN, y, dividerPaint)
            y += 14f

            for ((idx, entry) in entries.withIndex()) {
                if (pageNum > PDF_MAX_PAGES) break
                if (idx > 0) {
                    y += 4f
                    if (y > PDF_HEIGHT - PDF_MARGIN - 40f && !startNextPage()) break
                    canvas.drawLine(PDF_MARGIN, y, PDF_WIDTH - PDF_MARGIN, y, dividerPaint)
                    y += 12f
                }

                if (!drawWrapped(entry.title.ifBlank { entry.domain }, h2Paint, bottomGap = 3f)) break
                val safeUrl = KnowledgeVaultEngine.sanitizeUrl(entry.url)
                val metaLines = buildList {
                    if (safeUrl != null) add(safeUrl)
                    if (entry.folder.isNotBlank()) add("Folder: ${entry.folder}")
                    if (entry.tags.isNotEmpty()) add("Tags: ${entry.tags.joinToString(", ") { "#$it" }}")
                }.joinToString("  ·  ")
                if (metaLines.isNotEmpty() && !drawWrapped(metaLines, metaPaint, bottomGap = 8f)) break

                if (entry.personalNote.isNotBlank()) {
                    if (!drawWrapped("Personal Notes", h3Paint, bottomGap = 3f)) break
                    if (!drawWrapped(entry.personalNote.trim(), bodyPaint, bottomGap = 8f)) break
                }

                if (entry.highlights.isNotEmpty()) {
                    if (!drawWrapped("Highlights (${entry.highlights.size})", h3Paint, bottomGap = 4f)) break
                    for (hl in entry.highlights) {
                        if (!drawWrapped(
                                "\"${hl.quote.trim()}\"",
                                bodyPaint,
                                leftIndent = 10f,
                                accentBarColor = hl.color.pdfBorderArgb,
                                bottomGap = if (hl.note.isNotBlank()) 2f else 6f
                            )
                        ) break
                        if (hl.note.isNotBlank()) {
                            if (!drawWrapped("Note: ${hl.note.trim()}", metaPaint, leftIndent = 10f, bottomGap = 6f)) break
                        }
                    }
                }

                if (entry.extractedText.isNotBlank()) {
                    if (!drawWrapped("Saved Content Excerpt", h3Paint, bottomGap = 3f)) break
                    val snippet = entry.extractedText.take(3_200)
                    if (!drawWrapped(snippet, bodyPaint, bottomGap = 8f)) break
                }
            }

            doc.finishPage(page)
            FileOutputStream(outFile).use { doc.writeTo(it) }
            val uri = Downloader.publishFile(context, outFile, fileName, "application/pdf")
            PrefsStore.addDownloadRecord(context, fileName, uri?.toString().orEmpty(), "application/pdf", outFile.length())
            VaultExportResult(outFile, fileName, "application/pdf", uri)
        } catch (_: Exception) {
            null
        } finally {
            doc.close()
        }
    }

    fun shareExport(context: Context, result: VaultExportResult) {
        try {
            ApkProvider.shared = result.file
            val uri = Uri.parse("content://${ApkProvider.AUTHORITY}/${result.fileName}")
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = result.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, Lang.t("শেয়ার করুন")))
        } catch (_: Exception) {
        }
    }

    private fun drawStaticLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun confinedCacheFile(context: Context, fileName: String): File? {
        val dir = File(context.cacheDir, "vault_exports").apply { mkdirs() }
        val safeName = File(fileName).name
        if (safeName.isEmpty() || safeName == "." || safeName == "..") return null
        val target = File(dir, safeName)
        return if (target.canonicalPath.startsWith(dir.canonicalPath + File.separator)) target else null
    }
}
