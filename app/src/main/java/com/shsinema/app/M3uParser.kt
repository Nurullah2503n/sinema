package com.shsinema.app

import java.net.HttpURLConnection
import java.net.URL

object M3uParser {
    private const val M3U_URL =
        "https://raw.githubusercontent.com/GitLatte/patr0n/refs/heads/site/lists/power-sinema.m3u"

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    fun fetchMovies(): List<MovieItem> {
        val movies = mutableListOf<MovieItem>()
        val lines = readLinesFromUrl(M3U_URL)

        var currentTitle = ""
        var currentLogo = ""
        var currentCategory = "Genel"

        val logoRegex = Regex("""tvg-logo="([^"]*)"""")
        val groupRegex = Regex("""group-title="([^"]*)"""")

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.startsWith("#EXTINF")) {
                currentLogo = logoRegex.find(line)?.groupValues?.get(1)?.trim() ?: ""
                val extractedGroup = groupRegex.find(line)?.groupValues?.get(1)?.trim()
                currentCategory = if (!extractedGroup.isNullOrEmpty()) extractedGroup else "Genel"
                currentTitle = line.substringAfterLast(",").trim()
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                if (currentTitle.isNotEmpty()) {
                    val resolvedUrl = resolveNestedPlaylistIfNeeded(line)
                    movies.add(
                        MovieItem(
                            title = currentTitle,
                            logoUrl = currentLogo,
                            category = currentCategory,
                            streamUrl = resolvedUrl
                        )
                    )
                }
                currentTitle = ""
                currentLogo = ""
                currentCategory = "Genel"
            }
        }
        return movies
    }

    private fun resolveNestedPlaylistIfNeeded(url: String): String {
        val cleanPath = url.substringBefore("?").lowercase()
        if (!cleanPath.endsWith(".m3u")) {
            return url
        }
        return try {
            val nestedLines = readLinesFromUrl(url)
            nestedLines.firstOrNull { l ->
                val t = l.trim()
                t.isNotEmpty() && !t.startsWith("#")
            }?.trim() ?: url
        } catch (_: Exception) {
            url
        }
    }

    private fun readLinesFromUrl(targetUrl: String): List<String> {
        val connection = URL(targetUrl).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", USER_AGENT)
        return connection.inputStream.bufferedReader().use { it.readLines() }
    }
}
