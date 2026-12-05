package com.shsinema.app

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import java.net.HttpURLConnection
import java.net.URL
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

@UnstableApi
class PlayerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"
        const val EXTRA_UA = "ua"
        const val EXTRA_REFERER = "referer"
        private const val KEY_POS = "pos"
        private const val KEY_PLAY = "play"
        private const val SEEK_MS = 10_000L // ileri/geri sarma süresi
        private const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    }

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var seekLabel: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val hideLabel = Runnable { seekLabel.visibility = TextView.GONE }
    private var position = 0L
    private var playWhenReady = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        savedInstanceState?.let {
            position = it.getLong(KEY_POS, 0L)
            playWhenReady = it.getBoolean(KEY_PLAY, true)
        }

        playerView = PlayerView(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            controllerShowTimeoutMs = 4000
            // Kontrol çubuğunda geri / ileri sarma butonları
            setShowRewindButton(true)
            setShowFastForwardButton(true)
            requestFocus()
        }

        seekLabel = TextView(this).apply {
            setTextColor(android.graphics.Color.WHITE)
            textSize = 28f
            setBackgroundColor(0x99000000.toInt())
            setPadding(40, 20, 40, 20)
            visibility = TextView.GONE
        }

        setContentView(FrameLayout(this).apply {
            addView(playerView, FrameLayout.LayoutParams(-1, -1))
            addView(seekLabel, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        })

        // Çift dokunma: ekranın solu geri, sağı ileri sarar
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (e.x < playerView.width / 2f) seek(forward = false) else seek(forward = true)
                return true
            }
        })
        playerView.setOnTouchListener { _, ev -> detector.onTouchEvent(ev); false }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, playerView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun seek(forward: Boolean) {
        val p = player ?: return
        if (forward) p.seekForward() else p.seekBack()
        seekLabel.text = if (forward) "10 sn ⏩" else "⏪ 10 sn"
        seekLabel.visibility = TextView.VISIBLE
        handler.removeCallbacks(hideLabel)
        handler.postDelayed(hideLabel, 700)
    }

    // Kumanda (TV): kontroller gizliyken sol/sağ tuşu 10 sn geri/ileri sarar
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && !playerView.isControllerFullyVisible) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { seek(forward = false); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { seek(forward = true); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        initPlayer()
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        player?.let {
            position = it.currentPosition
            playWhenReady = it.playWhenReady
        }
        outState.putLong(KEY_POS, position)
        outState.putBoolean(KEY_PLAY, playWhenReady)
    }

    private data class Sniff(val mime: String?, val isHtml: Boolean)

    private var sniffed = false
    private var sniffedMime: String? = null

    private fun initPlayer() {
        val url = intent.getStringExtra(EXTRA_URL) ?: return finish()
        val ua = intent.getStringExtra(EXTRA_UA)?.takeIf { it.isNotBlank() } ?: DEFAULT_UA
        val referer = intent.getStringExtra(EXTRA_REFERER)?.takeIf { it.isNotBlank() }

        if (sniffed) {
            startPlayback(url, ua, referer)
            return
        }
        // Uzantısız bağlantılar için içerik türünü önce kontrol et (HLS / DASH / MP4 / HTML)
        Thread {
            val r = sniff(url, ua, referer)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                sniffed = true
                sniffedMime = r.mime
                if (r.isHtml) {
                    Toast.makeText(
                        this,
                        "Bağlantı video değil, web sayfası döndürüyor (korumalı/embed bağlantı olabilir).",
                        Toast.LENGTH_LONG,
                    ).show()
                    finish()
                } else if (player == null && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    startPlayback(url, ua, referer)
                }
            }
        }.start()
    }

    private fun sniff(url: String, ua: String, referer: String?): Sniff = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 15_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", ua)
        c.setRequestProperty("Range", "bytes=0-2047")
        if (referer != null) c.setRequestProperty("Referer", referer)
        val type = (c.contentType ?: "").lowercase()
        val head = c.inputStream.use { s ->
            val buf = ByteArray(2048)
            val n = s.read(buf)
            if (n > 0) String(buf, 0, n, Charsets.ISO_8859_1) else ""
        }
        c.disconnect()
        val h = head.trimStart('\uFEFF', ' ', '\n', '\r', '\t').lowercase()
        when {
            type.contains("mpegurl") || h.startsWith("#extm3u") -> Sniff(MimeTypes.APPLICATION_M3U8, false)
            type.contains("dash+xml") || h.contains("<mpd") -> Sniff(MimeTypes.APPLICATION_MPD, false)
            type.contains("text/html") || h.startsWith("<!doctype html") || h.startsWith("<html") ->
                Sniff(null, true)
            else -> Sniff(null, false)
        }
    } catch (e: Exception) {
        Sniff(null, false)
    }

    private fun startPlayback(url: String, ua: String, referer: String?) {
        if (player != null) return

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
            .apply { if (referer != null) setDefaultRequestProperties(mapOf("Referer" to referer)) }

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(httpFactory))
            .setSeekBackIncrementMs(SEEK_MS)
            .setSeekForwardIncrementMs(SEEK_MS)
            .build()

        val mime = sniffedMime
            ?: if (url.contains(".m3u8", ignoreCase = true)) MimeTypes.APPLICATION_M3U8 else null
        val item = MediaItem.Builder()
            .setUri(url)
            .apply { if (mime != null) setMimeType(mime) }
            .build()

        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(
                    this@PlayerActivity,
                    "Oynatma hatası: ${error.errorCodeName}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        })

        exo.setMediaItem(item)
        exo.seekTo(position)
        exo.playWhenReady = playWhenReady
        exo.prepare()

        playerView.player = exo
        player = exo
    }

    private fun releasePlayer() {
        player?.let {
            position = it.currentPosition
            playWhenReady = it.playWhenReady
            it.release()
        }
        player = null
        playerView.player = null
    }

    override fun onDestroy() {
        handler.removeCallbacks(hideLabel)
        super.onDestroy()
    }
}
