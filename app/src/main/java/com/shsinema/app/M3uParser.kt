package com.shsinema.app

import java.net.HttpURLConnection
import java.net.URL

object M3uParser {
    private const val M3U_URL =
        "https://raw.githubusercontent.com/GitLatte/patr0n/refs/heads/site/lists/power-sinema.m3u"

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    fun fetchMovies(): List<MovieItem> {
        val movies = mutableListOf<MovieItem>()
        val connection = URL(M3U_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", USER_AGENT)

        val lines = connection.inputStream.bufferedReader().use { it.readLines() }
        var currentTitle = ""
        var currentLogo = ""
        var currentCategory = "Genel"

        val logoRegex = Regex("""tvg-logo="([^"]*)"""")
        val groupRegex = Regex("""group-title="([^"]*)"""")

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.startsWith("#EXTINF")) {
                currentLogo = logoRegex.find(line)?.groupValues?.get(1)?.trim().orEmpty()
                val extractedGroup = groupRegex.find(line)?.groupValues?.get(1)?.trim()
                currentCategory = if (!extractedGroup.isNullOrEmpty()) extractedGroup else "Genel"
                currentTitle = line.substringAfterLast(",").trim()
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                if (currentTitle.isNotEmpty()) {
                    movies.add(
                        MovieItem(
                            title = currentTitle,
                            logoUrl = currentLogo,
                            category = currentCategory,
                            streamUrl = line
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
}
