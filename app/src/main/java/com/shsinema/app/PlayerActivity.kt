package com.shsinema.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var layoutErrorBox: LinearLayout
    private lateinit var tvErrorDetail: TextView
    private var streamUrl: String = ""
    private var recoveryAttempted: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)
        hideSystemUI()

        playerView = findViewById(R.id.playerView)
        layoutErrorBox = findViewById(R.id.layoutErrorBox)
        tvErrorDetail = findViewById(R.id.tvErrorDetail)

        val title = intent.getStringExtra("MOVIE_TITLE") ?: "SH Sinema"
        streamUrl = intent.getStringExtra("STREAM_URL")?.trim().orEmpty()

        findViewById<TextView>(R.id.tvPlayingTitle).text = title
        findViewById<Button>(R.id.btnRetry).setOnClickListener {
            recoveryAttempted = false
            startExoPlayer(streamUrl, forceMime = null)
        }
        findViewById<Button>(R.id.btnExternal).setOnClickListener {
            openExternalPlayer(streamUrl)
        }

        if (streamUrl.isEmpty()) {
            showError("Yayın URL'si boş", "")
            return
        }

        // 1. Öncelik: Doğrudan ExoPlayer ile aç
        recoveryAttempted = false
        startExoPlayer(streamUrl, forceMime = null)
    }

    private fun startExoPlayer(url: String, forceMime: String?) {
        releasePlayer()
        layoutErrorBox.visibility = View.GONE

        val cleanUrl = url.trim().replace(" ", "%20")
        val uri = Uri.parse(cleanUrl)
        val referer = if (!uri.host.isNullOrEmpty()) {
            "${uri.scheme ?: "https"}://${uri.host}/"
        } else {
            "https://raw.githubusercontent.com/"
        }

        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            )
            .setDefaultRequestProperties(
                mapOf(
                    "Referer" to referer,
                    "Accept" to "*/*"
                )
            )
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20000)
            .setReadTimeoutMs(25000)

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(dataSourceFactory)

        val itemBuilder = MediaItem.Builder().setUri(uri)
        if (!forceMime.isNullOrEmpty()) {
            itemBuilder.setMimeType(forceMime)
        }

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .also { exo ->
                playerView.player = exo
                exo.setMediaItem(itemBuilder.build())
                exo.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        if (!recoveryAttempted &&
                            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                        ) {
                            recoveryAttempted = true
                            inspectAndRecover(cleanUrl, error)
                            return
                        }

                        val causeMsg = error.cause?.message.orEmpty()
                        showError(
                            "ExoPlayer: ${error.errorCodeName} (${error.errorCode})\n$causeMsg",
                            cleanUrl
                        )
                    }
                })
                exo.prepare()
                exo.playWhenReady = true
            }
    }

    private fun inspectAndRecover(url: String, originalError: PlaybackException) {
        lifecycleScope.launch {
            val probe = withContext(Dispatchers.IO) { probeStream(url) }
            if (!probe.extractedStreamUrl.isNullOrEmpty() && probe.extractedStreamUrl != url) {
                val lower = probe.extractedStreamUrl.lowercase()
                val mime = if (lower.contains(".m3u8")) MimeTypes.APPLICATION_M3U8 else null
                startExoPlayer(probe.extractedStreamUrl, forceMime = mime)
                return@launch
            }

            val info = buildString {
                append("${originalError.errorCodeName} (${originalError.errorCode})")
                if (probe.httpCode > 0) append("\nHTTP: ${probe.httpCode}")
                if (probe.contentType.isNotEmpty()) append("\nContent-Type: ${probe.contentType}")
                if (probe.snippet.isNotEmpty()) append("\nYanıt: ${probe.snippet}")
            }
            showError(info, url)
        }
    }

    private data class ProbeResult(
        val httpCode: Int,
        val contentType: String,
        val snippet: String,
        val extractedStreamUrl: String?
    )

    private fun probeStream(targetUrl: String): ProbeResult {
        return try {
            val conn = URL(targetUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 12000
            conn.readTimeout = 12000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
            )
            val code = conn.responseCode
            val contentType = conn.contentType.orEmpty()
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { reader ->
                val chars = CharArray(4096)
                val read = reader.read(chars)
                if (read > 0) String(chars, 0, read) else ""
            }.orEmpty()

            // Sayfa veya playlist içinde doğrudan .m3u8 veya .mp4 linki var mı ara
            val match = Regex("""https?://[^\s"'<>\\)]+\.(?:m3u8|mp4)(?:\?[^\s"'<>\\)]*)?""", RegexOption.IGNORE_CASE)
                .find(body)
                ?.value

            val cleanSnippet = body.replace(Regex("""\s+"""), " ").take(140)
            ProbeResult(code, contentType, cleanSnippet, match)
        } catch (e: Exception) {
            ProbeResult(-1, "", e.message.orEmpty(), null)
        }
    }

    private fun openExternalPlayer(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(url), "video/*")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Harici video oynatıcı bulunamadı", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showError(detail: String, url: String) {
        layoutErrorBox.visibility = View.VISIBLE
        tvErrorDetail.text = if (url.isNotEmpty()) {
            "$detail\n\nURL: $url"
        } else {
            detail
        }
    }

    private fun releasePlayer() {
        player?.release()
        player = null
    }

    private fun hideSystemUI() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }
}
