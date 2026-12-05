package com.shsinema.app

import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)
        hideSystemUI()

        playerView = findViewById(R.id.playerView)
        val tvPlayingTitle = findViewById<TextView>(R.id.tvPlayingTitle)

        val title = intent.getStringExtra("MOVIE_TITLE") ?: "SH Sinema"
        val streamUrl = intent.getStringExtra("STREAM_URL")?.trim() ?: ""
        tvPlayingTitle.text = title

        if (streamUrl.isEmpty()) {
            Toast.makeText(this, "Geçersiz yayın bağlantısı", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        initializePlayer(streamUrl)
    }

    private fun buildMediaItem(url: String): MediaItem {
        val uri = Uri.parse(url)
        val lowerPath = (uri.path ?: url).lowercase()
        val builder = MediaItem.Builder().setUri(uri)

        if (lowerPath.contains(".m3u8")) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        } else if (lowerPath.endsWith(".mpd")) {
            builder.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        return builder.build()
    }

    private fun initializePlayer(url: String) {
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            )
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000)

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(httpDataSourceFactory)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .also { exoPlayer ->
                playerView.player = exoPlayer
                exoPlayer.setMediaItem(buildMediaItem(url))
                exoPlayer.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        val message = when (error.errorCode) {
                            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
                                "Bu yayın formatı/kapsayıcısı ExoPlayer tarafından desteklenmiyor."
                            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                                "Yayın sunucusuna bağlanılamadı veya link süresi dolmuş."
                            else ->
                                "Oynatma hatası (${error.errorCodeName})"
                        }
                        Toast.makeText(this@PlayerActivity, message, Toast.LENGTH_LONG).show()
                    }
                })
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
            }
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
        player?.release()
        player = null
    }
}
