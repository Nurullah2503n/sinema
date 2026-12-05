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
    private var streamUrl: String = ""
    private var sniffedAndSwitchedToExo = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)
        hideSystemUI()

        playerView = findViewById(R.id.playerView)
        webViewPlayer = findViewById(R.id.webViewPlayer)

        val title = intent.getStringExtra("MOVIE_TITLE") ?: "SH Sinema"
        streamUrl = intent.getStringExtra("STREAM_URL")?.trim().orEmpty()
        findViewById<TextView>(R.id.tvPlayingTitle).text = title

        if (streamUrl.isEmpty()) {
            Toast.makeText(this, "Yayın adresi boş", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        // 1. Öncelik: Her zaman önce ExoPlayer ile dene
        startExoPlayer(streamUrl, refererOverride = null)
    }

    private fun startExoPlayer(url: String, refererOverride: String?) {
        releasePlayer()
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
                    override fun onPlayerError(error: PlaybackException) {
                        // ExoPlayer açamazsa (örneğin ha.vixolity.com/vs/... HTML sayfasıysa)
                        // WebView ile sayfayı yükle ve içinden gerçek .m3u8 / .mp4 akışını yakala
                        if (!sniffedAndSwitchedToExo) {
                            startWebFallbackAndSniffer(streamUrl)
                        } else {
                            // Yakalanan akış da token/koruma nedeniyle ExoPlayer'da açılmazsa WebView'da oynat
                            showWebPlayerOnly(streamUrl)
                        }
                    }
                })
                exo.prepare()
                exo.playWhenReady = true
            }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun startWebFallbackAndSniffer(pageUrl: String) {
        releasePlayer()
        playerView.visibility = View.GONE
        webViewPlayer.visibility = View.VISIBLE

        webViewPlayer.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        }

        webViewPlayer.webChromeClient = WebChromeClient()
        webViewPlayer.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString().orEmpty()
                val lower = reqUrl.lowercase()

                // Sayfa arka planda gerçek .m3u8 veya .mp4 akışı çağırdığında yakala ve ExoPlayer'a ver
                if (!sniffedAndSwitchedToExo &&
                    (lower.contains(".m3u8") || lower.contains(".mp4")) &&
                    !lower.contains("favicon")
                ) {
                    sniffedAndSwitchedToExo = true
                    runOnUiThread {
                        webViewPlayer.stopLoading()
                        startExoPlayer(reqUrl, refererOverride = pageUrl)
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }
        }

        webViewPlayer.loadUrl(pageUrl)
    }

    private fun showWebPlayerOnly(pageUrl: String) {
        releasePlayer()
        playerView.visibility = View.GONE
        webViewPlayer.visibility = View.VISIBLE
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
