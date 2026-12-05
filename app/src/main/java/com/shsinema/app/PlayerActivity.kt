package com.shsinema.app

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var webViewPlayer: WebView
    private lateinit var playerLoading: ProgressBar
    private var streamUrl: String = ""
    private var sniffedStreamTried = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)
        hideSystemUI()

        playerView = findViewById(R.id.playerView)
        webViewPlayer = findViewById(R.id.webViewPlayer)
        playerLoading = findViewById(R.id.playerLoading)

        val title = intent.getStringExtra("MOVIE_TITLE") ?: "SH Sinema"
        streamUrl = intent.getStringExtra("STREAM_URL")?.trim().orEmpty()
        findViewById<TextView>(R.id.tvPlayingTitle).text = title

        if (streamUrl.isEmpty()) {
            Toast.makeText(this, "Yayın adresi boş", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        if (isDirectMediaStream(streamUrl)) {
            // Doğrudan .m3u8 / .mp4 / .mkv / .ts akışı -> İlk olarak ExoPlayer
            startExoPlayer(streamUrl, refererOverride = null)
        } else {
            // Web embed sayfası (ör: ha.vixolity.com/vs/...) -> WebView'da aç ve akışı yakala
            openWebPlayerAndSniff(streamUrl)
        }
    }

    private fun isDirectMediaStream(url: String): Boolean {
        val path = Uri.parse(url).path?.lowercase().orEmpty()
        return path.endsWith(".m3u8") ||
            path.endsWith(".mp4") ||
            path.endsWith(".mkv") ||
            path.endsWith(".ts") ||
            path.endsWith(".mpd") ||
            path.endsWith(".webm")
    }

    private fun startExoPlayer(url: String, refererOverride: String?) {
        releasePlayer()
        playerLoading.visibility = View.VISIBLE
        webViewPlayer.visibility = View.GONE
        playerView.visibility = View.VISIBLE

        val uri = Uri.parse(url)
        val referer = refererOverride ?: if (!uri.host.isNullOrEmpty()) {
            "${uri.scheme ?: "https"}://${uri.host}/"
        } else {
            "https://ha.vixolity.com/"
        }

        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            )
            .setDefaultRequestProperties(
                mapOf(
                    "Referer" to referer,
                    "Origin" to referer.trimEnd('/'),
                    "Accept" to "*/*"
                )
            )
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20000)
            .setReadTimeoutMs(25000)

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(dataSourceFactory)

        val itemBuilder = MediaItem.Builder().setUri(uri)
        if (url.lowercase().contains(".m3u8")) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .also { exo ->
                playerView.player = exo
                exo.setMediaItem(itemBuilder.build())
                exo.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY) {
                            playerLoading.visibility = View.GONE
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        playerLoading.visibility = View.GONE
                        // ExoPlayer açamazsa sessizce WebView oynatıcıya geç (hata kutusu gösterme)
                        openWebPlayerOnly(streamUrl)
                    }
                })
                exo.prepare()
                exo.playWhenReady = true
            }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webViewPlayer.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        }
        webViewPlayer.webChromeClient = WebChromeClient()
    }

    private fun openWebPlayerAndSniff(pageUrl: String) {
        releasePlayer()
        playerLoading.visibility = View.VISIBLE
        playerView.visibility = View.GONE
        webViewPlayer.visibility = View.VISIBLE
        setupWebView()

        webViewPlayer.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                playerLoading.visibility = View.GONE
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString().orEmpty()
                val lower = reqUrl.lowercase()

                if (!sniffedStreamTried &&
                    (lower.contains(".m3u8") || lower.contains(".mp4")) &&
                    !lower.contains("favicon")
                ) {
                    sniffedStreamTried = true
                    runOnUiThread {
                        startExoPlayer(reqUrl, refererOverride = pageUrl)
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }
        }

        webViewPlayer.loadUrl(pageUrl)
    }

    private fun openWebPlayerOnly(pageUrl: String) {
        releasePlayer()
        playerLoading.visibility = View.GONE
        playerView.visibility = View.GONE
        webViewPlayer.visibility = View.VISIBLE
        setupWebView()
        webViewPlayer.webViewClient = WebViewClient()
        webViewPlayer.loadUrl(pageUrl)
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
        webViewPlayer.destroy()
    }
}
