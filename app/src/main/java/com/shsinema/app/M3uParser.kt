package com.shsinema.app

import java.net.HttpURLConnection
import java.net.URL

object M3uParser {
    const val CATALOG_URL =
        "https://raw.githubusercontent.com/GitLatte/patr0n/refs/heads/site/lists/power-sinema.m3u"

    private val attrRegex = Regex("""([\w-]+)="([^"]*)"""")

    fun fetch(url: String = CATALOG_URL): List<Movie> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        try {
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parse(text)
        } finally {
            conn.disconnect()
        }
    }

    fun parse(text: String): List<Movie> {
        val out = mutableListOf<Movie>()
        var title: String? = null
        var logo: String? = null
        var group = "Diğer"
        var ua: String? = null
        var ref: String? = null

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attrs = attrRegex.findAll(line)
                        .associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() }
                    group = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: "Diğer"
                    val afterAttrs = line.substringAfterLast('"', line)
                    title = afterAttrs.substringAfter(',', "").trim()
                        .ifBlank { attrs["tvg-name"] ?: "" }
                    ua = null
                    ref = null
                }
                line.startsWith("#EXTVLCOPT:http-user-agent=", ignoreCase = true) ->
                    ua = line.substringAfter('=').trim()
                line.startsWith("#EXTVLCOPT:http-referrer=", ignoreCase = true) ||
                    line.startsWith("#EXTVLCOPT:http-referer=", ignoreCase = true) ->
                    ref = line.substringAfter('=').trim()
                line.startsWith("#") -> Unit
                else -> {
                    if (title != null) {
                        out += Movie(out.size, title!!.ifBlank { "Adsız" }, line, logo, group, ua, ref)
                    }
                    title = null; logo = null; group = "Diğer"; ua = null; ref = null
                }
            }
        }
        return out
    }
}
