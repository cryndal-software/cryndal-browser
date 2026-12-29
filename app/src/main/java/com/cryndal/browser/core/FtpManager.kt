/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.cryndal.browser.media.Downloader
import com.cryndal.browser.security.WebSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import java.util.regex.Pattern

data class FtpItem(
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val dateText: String,
    val targetUrl: String
)

sealed class FtpBrowseResult {
    data class Directory(
        val currentUrl: String,
        val host: String,
        val path: String,
        val items: List<FtpItem>,
        val canGoUp: Boolean,
        val parentUrl: String?
    ) : FtpBrowseResult()

    data class FileTarget(
        val url: String,
        val fileName: String,
        val size: Long
    ) : FtpBrowseResult()

    data class AuthRequired(
        val url: String,
        val host: String,
        val message: String
    ) : FtpBrowseResult()

    data class Error(
        val url: String,
        val message: String
    ) : FtpBrowseResult()
}

object FtpManager {
    private val PASV_PATTERN = Pattern.compile(".*?(\\d{1,3}),(\\d{1,3}),(\\d{1,3}),(\\d{1,3}),(\\d{1,3}),(\\d{1,3}).*")
    private val DOS_DIR_PATTERN = Pattern.compile("^\\s*(\\d{2}-\\d{2}-\\d{2,4}\\s+\\d{2}:\\d{2}(?:[AP]M)?)\\s+(<DIR>|\\d+)\\s+(.+)$", Pattern.CASE_INSENSITIVE)

    fun hasExternalFtpApp(context: Context, ftpUrl: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(ftpUrl))
            val pm = context.packageManager
            val flags = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                PackageManager.MATCH_DEFAULT_ONLY
            } else {
                0
            }
            val resolveInfo = pm.resolveActivity(intent, flags)
            resolveInfo != null && resolveInfo.activityInfo.packageName != context.packageName
        } catch (_: Exception) {
            false
        }
    }

    suspend fun browse(rawUrl: String): FtpBrowseResult = withContext(Dispatchers.IO) {
        val parsedUri = try {
            URI(rawUrl)
        } catch (e: Exception) {
            return@withContext FtpBrowseResult.Error(rawUrl, "Invalid FTP URL: ${e.message}")
        }

        val host = parsedUri.host ?: return@withContext FtpBrowseResult.Error(rawUrl, "FTP host is missing")
        val port = if (parsedUri.port > 0) parsedUri.port else 21
        val userInfo = parsedUri.userInfo.orEmpty()
        val user = if (userInfo.contains(':')) userInfo.substringBefore(':') else userInfo.ifEmpty { "anonymous" }
        val pass = if (userInfo.contains(':')) userInfo.substringAfter(':') else "anonymous@"
        val path = URLDecoder.decode(parsedUri.path.orEmpty(), "UTF-8").let {
            if (it.isEmpty() || !it.startsWith("/")) "/$it" else it
        }

        var cmdSocket: Socket? = null
        try {
            cmdSocket = Socket()
            cmdSocket.connect(InetSocketAddress(host, port), 15000)
            cmdSocket.soTimeout = 15000

            val reader = BufferedReader(InputStreamReader(cmdSocket.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(cmdSocket.getOutputStream(), Charsets.UTF_8))

            fun readResponse(): Pair<Int, String> {
                var line = reader.readLine() ?: return 0 to ""
                while (line.length >= 4 && line[3] == '-') {
                    line = reader.readLine() ?: break
                }
                val code = line.take(3).toIntOrNull() ?: 0
                return code to line
            }

            fun sendCmd(cmd: String): Pair<Int, String> {
                writer.write("$cmd\r\n")
                writer.flush()
                return readResponse()
            }

            // 1. Initial greeting
            val (greetCode, greetMsg) = readResponse()
            if (greetCode !in 200..299) {
                return@withContext FtpBrowseResult.Error(rawUrl, greetMsg.ifEmpty { "Connection rejected by FTP server ($greetCode)" })
            }

            // 2. Authentication
            val (userCode, userMsg) = sendCmd("USER $user")
            val authPassed = when (userCode) {
                230 -> true
                331 -> {
                    val (passCode, passMsg) = sendCmd("PASS $pass")
                    if (passCode == 230) true else {
                        if (passCode == 530) return@withContext FtpBrowseResult.AuthRequired(rawUrl, host, passMsg)
                        false
                    }
                }
                530 -> return@withContext FtpBrowseResult.AuthRequired(rawUrl, host, userMsg)
                else -> false
            }

            if (!authPassed) {
                return@withContext FtpBrowseResult.Error(rawUrl, "FTP Login failed for user '$user'")
            }

            sendCmd("TYPE I")

            // 3. Check if path is a file or directory
            // Try CWD first
            val cleanDir = if (path.endsWith("/")) path.dropLast(1).ifEmpty { "/" } else path
            var isDirectory = cleanDir == "/"
            if (!isDirectory) {
                val (cwdCode, _) = sendCmd("CWD $cleanDir")
                if (cwdCode in 200..299) {
                    isDirectory = true
                } else {
                    // Try parent directory
                    val parent = cleanDir.substringBeforeLast('/').ifEmpty { "/" }
                    val (parentCwd, _) = sendCmd("CWD $parent")
                    if (parentCwd in 200..299) {
                        val fileName = cleanDir.substringAfterLast('/')
                        val (sizeCode, sizeMsg) = sendCmd("SIZE $fileName")
                        val sizeBytes = if (sizeCode == 213) sizeMsg.substringAfter(' ').trim().toLongOrNull() ?: -1L else -1L
                        return@withContext FtpBrowseResult.FileTarget(
                            url = rawUrl,
                            fileName = fileName,
                            size = sizeBytes
                        )
                    }
                }
            } else {
                sendCmd("CWD /")
            }

            // 4. PASV mode for directory listing
            val (pasvCode, pasvMsg) = sendCmd("PASV")
            if (pasvCode != 227) {
                return@withContext FtpBrowseResult.Error(rawUrl, "Failed to enter passive mode: $pasvMsg")
            }

            val matcher = PASV_PATTERN.matcher(pasvMsg)
            if (!matcher.matches()) {
                return@withContext FtpBrowseResult.Error(rawUrl, "Invalid PASV response: $pasvMsg")
            }

            val p1 = matcher.group(5)?.toIntOrNull() ?: 0
            val p2 = matcher.group(6)?.toIntOrNull() ?: 0
            val dataPort = (p1 * 256) + p2
            // Use control socket remote address for NAT tolerance
            val dataHost = cmdSocket.inetAddress.hostAddress ?: host

            val dataSocket = Socket()
            dataSocket.connect(InetSocketAddress(dataHost, dataPort), 15000)
            dataSocket.soTimeout = 15000

            val (listCode, listMsg) = sendCmd("LIST")
            if (listCode !in 100..199 && listCode !in 200..299) {
                dataSocket.close()
                return@withContext FtpBrowseResult.Error(rawUrl, "LIST command failed: $listMsg")
            }

            val rawLines = mutableListOf<String>()
            dataSocket.getInputStream().bufferedReader(Charsets.UTF_8).use { dataReader ->
                var l = dataReader.readLine()
                while (l != null) {
                    rawLines.add(l)
                    l = dataReader.readLine()
                }
            }
            dataSocket.close()
            readResponse() // 226 transfer complete

            sendCmd("QUIT")

            // 5. Parse entries
            val items = parseListing(rawLines, rawUrl)
            val baseWithoutQuery = rawUrl.substringBefore('?').substringBefore('#')
            val parentUrl = if (cleanDir != "/") {
                val up = cleanDir.substringBeforeLast('/').ifEmpty { "/" }
                val rootNoPath = "${parsedUri.scheme}://${if (userInfo.isNotEmpty()) "$userInfo@" else ""}$host${if (port != 21) ":$port" else ""}"
                "$rootNoPath$up"
            } else {
                null
            }

            FtpBrowseResult.Directory(
                currentUrl = baseWithoutQuery,
                host = host,
                path = if (cleanDir.isEmpty()) "/" else cleanDir,
                items = items,
                canGoUp = parentUrl != null,
                parentUrl = parentUrl
            )
        } catch (e: Exception) {
            FtpBrowseResult.Error(rawUrl, "FTP error: ${e.message ?: "Failed to connect to FTP server"}")
        } finally {
            try { cmdSocket?.close() } catch (_: Exception) {}
        }
    }

    private fun parseListing(lines: List<String>, baseFtpUrl: String): List<FtpItem> {
        val out = mutableListOf<FtpItem>()
        val baseClean = baseFtpUrl.trimEnd('/')

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("total ")) continue

            // 1. Try DOS format: "05-23-22  02:30PM <DIR> folder_name"
            val dosMatcher = DOS_DIR_PATTERN.matcher(line)
            if (dosMatcher.matches()) {
                val date = dosMatcher.group(1).orEmpty()
                val dirFlag = dosMatcher.group(2).orEmpty()
                val name = dosMatcher.group(3).orEmpty().trim()
                if (name == "." || name == "..") continue
                val isDir = dirFlag.equals("<DIR>", ignoreCase = true)
                val size = if (!isDir) dirFlag.toLongOrNull() ?: 0L else 0L
                out.add(
                    FtpItem(
                        name = name,
                        isDir = isDir,
                        size = size,
                        dateText = date,
                        targetUrl = "$baseClean/$name"
                    )
                )
                continue
            }

            // 2. Try UNIX format: "drwxr-xr-x 2 ftp ftp 4096 May 10 12:00 my_folder"
            if (line.length > 20 && (line[0] == '-' || line[0] == 'd' || line[0] == 'l')) {
                val isDir = line[0] == 'd'
                val parts = line.split(Regex("\\s+"), limit = 9)
                if (parts.size >= 9) {
                    val size = parts[4].toLongOrNull() ?: 0L
                    val date = "${parts[5]} ${parts[6]} ${parts[7]}"
                    var name = parts[8].trim()
                    if (name.contains(" -> ")) {
                        name = name.substringBefore(" -> ")
                    }
                    if (name == "." || name == "..") continue
                    out.add(
                        FtpItem(
                            name = name,
                            isDir = isDir,
                            size = size,
                            dateText = date,
                            targetUrl = "$baseClean/$name"
                        )
                    )
                    continue
                }
            }

            // 3. Fallback name only
            if (line != "." && line != "..") {
                out.add(
                    FtpItem(
                        name = line,
                        isDir = false,
                        size = 0L,
                        dateText = "",
                        targetUrl = "$baseClean/$line"
                    )
                )
            }
        }

        // Folders first, then files alphabetically
        return out.sortedWith(
            compareByDescending<FtpItem> { it.isDir }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }

    fun renderHtmlPage(
        res: FtpBrowseResult,
        isDark: Boolean,
        hasExternalApp: Boolean
    ): String {
        val bg = if (isDark) "#0E1513" else "#F3F7F5"
        val surface = if (isDark) "#17221F" else "#FFFFFF"
        val text = if (isDark) "#E4EBE7" else "#0D1412"
        val muted = if (isDark) "#8B9A96" else "#667471"
        val accent = "#007A5A"
        val onAccent = "#FFFFFF"
        val border = if (isDark) "#263531" else "#E4EBE7"

        return when (res) {
            is FtpBrowseResult.Directory -> {
                val host = WebSecurity.escapeHtml(res.host)
                val path = WebSecurity.escapeHtml(res.path)
                val extBtn = if (hasExternalApp) {
                    "<a href='${WebSecurity.escapeHtml(res.currentUrl)}' class='btn ext-btn'>🚀 বাহ্যিক FTP অ্যাপে খুলুন</a>"
                } else {
                    ""
                }
                val upRow = if (res.canGoUp && res.parentUrl != null) {
                    """
                    <div class='item up'>
                      <a href='${WebSecurity.escapeHtml(res.parentUrl)}' class='item-link'>
                        <span class='icon'>📁</span>
                        <span class='name'>.. (Parent Directory)</span>
                      </a>
                    </div>
                    """.trimIndent()
                } else {
                    ""
                }

                val itemsHtml = StringBuilder()
                if (res.items.isEmpty()) {
                    itemsHtml.append("<div class='empty'>এই ফোল্ডারটি খালি (Empty folder)</div>")
                } else {
                    for (item in res.items) {
                        val icon = if (item.isDir) "📁" else "📄"
                        val sizeStr = if (item.isDir) "Folder" else Downloader.sizeText(item.size)
                        val safeUrl = WebSecurity.escapeHtml(item.targetUrl)
                        val safeName = WebSecurity.escapeHtml(item.name)
                        val safeDate = WebSecurity.escapeHtml(item.dateText)
                        val action = if (item.isDir) "" else "<span class='dl-tag'>Download</span>"

                        itemsHtml.append(
                            """
                            <div class='item'>
                              <a href='$safeUrl' class='item-link'>
                                <span class='icon'>$icon</span>
                                <div class='info'>
                                  <span class='name'>$safeName</span>
                                  <span class='meta'>$sizeStr ${if (safeDate.isNotEmpty()) "• $safeDate" else ""}</span>
                                </div>
                                $action
                              </a>
                            </div>
                            """.trimIndent()
                        )
                    }
                }

                """
                <!doctype html>
                <html>
                <head>
                  <meta charset='utf-8'>
                  <meta name='viewport' content='width=device-width,initial-scale=1'>
                  <title>FTP: $host$path</title>
                  <style>
                    body{background:$bg;color:$text;font-family:-apple-system,BlinkMacSystemFont,Roboto,sans-serif;margin:0;padding:16px}
                    .header{background:$surface;border:1px solid $border;border-radius:18px;padding:16px;margin-bottom:14px;box-shadow:0 2px 8px rgba(0,0,0,0.04)}
                    .title{font-size:18px;font-weight:700;margin:0 0 4px;word-break:break-all}
                    .path{font-size:13px;color:$muted;margin:0;word-break:break-all}
                    .actions{margin-top:12px;display:flex;gap:8px;flex-wrap:wrap}
                    .btn{display:inline-flex;align-items:center;padding:8px 14px;border-radius:999px;font-size:12.5px;font-weight:600;text-decoration:none;background:$accent;color:$onAccent}
                    .ext-btn{background:transparent;border:1px solid $border;color:$text}
                    .list{background:$surface;border:1px solid $border;border-radius:18px;overflow:hidden;box-shadow:0 2px 8px rgba(0,0,0,0.04)}
                    .item{border-bottom:1px solid $border}
                    .item:last-child{border-bottom:none}
                    .item-link{display:flex;align-items:center;padding:12px 14px;text-decoration:none;color:$text;gap:12px}
                    .item-link:active{background:rgba(0,122,90,0.12)}
                    .icon{font-size:22px;flex:none}
                    .info{flex:1;min-width:0;display:flex;flex-direction:column}
                    .name{font-size:14px;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
                    .meta{font-size:12px;color:$muted;margin-top:2px}
                    .dl-tag{font-size:11px;font-weight:700;color:$accent;background:rgba(0,122,90,0.12);padding:4px 8px;border-radius:6px;flex:none}
                    .empty{padding:32px;text-align:center;color:$muted;font-size:14px}
                  </style>
                </head>
                <body>
                  <div class='header'>
                    <h1 class='title'>📡 FTP Server: $host</h1>
                    <p class='path'>$path</p>
                    <div class='actions'>
                      $extBtn
                    </div>
                  </div>
                  <div class='list'>
                    $upRow
                    $itemsHtml
                  </div>
                </body>
                </html>
                """.trimIndent()
            }

            is FtpBrowseResult.AuthRequired -> {
                val host = WebSecurity.escapeHtml(res.host)
                val msg = WebSecurity.escapeHtml(res.message)
                """
                <!doctype html>
                <html>
                <head>
                  <meta charset='utf-8'>
                  <meta name='viewport' content='width=device-width,initial-scale=1'>
                  <title>FTP Login Required</title>
                  <style>
                    body{background:$bg;color:$text;font-family:sans-serif;padding:32px 16px;text-align:center}
                    .card{max-width:400px;margin:20px auto;background:$surface;border:1px solid $border;border-radius:20px;padding:24px;box-shadow:0 4px 12px rgba(0,0,0,0.06)}
                    h2{margin:0 0 8px;font-size:18px}
                    p{color:$muted;font-size:13px;margin:0 0 16px}
                    input{width:100%;box-sizing:border-box;padding:12px;margin-bottom:12px;border:1px solid $border;border-radius:12px;background:$bg;color:$text;font-size:14px}
                    button{width:100%;padding:12px;border:0;border-radius:999px;background:$accent;color:$onAccent;font-size:14px;font-weight:700;cursor:pointer}
                  </style>
                </head>
                <body>
                  <div class='card'>
                    <div style='font-size:40px;margin-bottom:12px'>🔒</div>
                    <h2>FTP লগইন প্রয়োজন ($host)</h2>
                    <p>$msg</p>
                    <form onsubmit='event.preventDefault();var u=document.getElementById("user").value;var p=document.getElementById("pass").value;location.href="cryndal://ftp-login?url="+encodeURIComponent("${res.url}")+"&user="+encodeURIComponent(u)+"&pass="+encodeURIComponent(p)'>
                      <input id='user' placeholder='ইউজারনেম (Username)' required>
                      <input id='pass' type='password' placeholder='পাসওয়ার্ড (Password)'>
                      <button type='submit'>লগইন করুন</button>
                    </form>
                  </div>
                </body>
                </html>
                """.trimIndent()
            }

            is FtpBrowseResult.FileTarget -> {
                val fileName = WebSecurity.escapeHtml(res.fileName)
                val sizeText = if (res.size > 0) Downloader.sizeText(res.size) else ""
                """
                <!doctype html>
                <html>
                <head>
                  <meta charset='utf-8'>
                  <meta name='viewport' content='width=device-width,initial-scale=1'>
                  <title>FTP File</title>
                  <style>
                    body{background:$bg;color:$text;font-family:sans-serif;padding:48px 16px;text-align:center}
                    .card{max-width:380px;margin:0 auto;background:$surface;border:1px solid $border;border-radius:20px;padding:24px}
                    .btn{display:inline-block;padding:12px 24px;border-radius:999px;background:$accent;color:$onAccent;text-decoration:none;font-weight:700;margin-top:16px}
                  </style>
                </head>
                <body>
                  <div class='card'>
                    <div style='font-size:48px'>📄</div>
                    <h3>$fileName</h3>
                    <p style='color:$muted'>$sizeText</p>
                    <a href='${WebSecurity.escapeHtml(res.url)}' class='btn'>📥 ডাউনলোড করুন</a>
                  </div>
                </body>
                </html>
                """.trimIndent()
            }

            is FtpBrowseResult.Error -> {
                val err = WebSecurity.escapeHtml(res.message)
                """
                <!doctype html>
                <html>
                <head>
                  <meta charset='utf-8'>
                  <meta name='viewport' content='width=device-width,initial-scale=1'>
                  <title>FTP Error</title>
                  <style>
                    body{background:$bg;color:$text;font-family:sans-serif;padding:48px 16px;text-align:center}
                    .card{max-width:380px;margin:0 auto;background:$surface;border:1px solid $border;border-radius:20px;padding:24px}
                    .btn{display:inline-block;padding:10px 20px;border-radius:999px;background:$accent;color:$onAccent;text-decoration:none;font-weight:600;margin-top:16px}
                  </style>
                </head>
                <body>
                  <div class='card'>
                    <div style='font-size:48px'>📡</div>
                    <h3>FTP সার্ভারের সাথে সংযোগ করা যায়নি</h3>
                    <p style='color:$muted;font-size:13px'>$err</p>
                    <a href='cryndal://reload' class='btn'>আবার চেষ্টা করুন</a>
                  </div>
                </body>
                </html>
                """.trimIndent()
            }
        }
    }
}
