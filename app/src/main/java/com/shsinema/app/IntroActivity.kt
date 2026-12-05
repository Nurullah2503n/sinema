package com.shsinema.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class IntroActivity : ComponentActivity() {

    private lateinit var videoView: VideoView
    private var navigated = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        videoView = VideoView(this).apply {
            setOnCompletionListener { goToMain() }
            setOnErrorListener { _, _, _ ->
                goToMain()
                true
            }
            setOnClickListener { goToMain() }
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            addView(
                videoView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    android.view.Gravity.CENTER
                )
            )
            setOnClickListener { goToMain() }
        }
        setContentView(root)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, root).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        val videoUri = Uri.parse("android.resource://$packageName/${R.raw.sh_intro}")
        videoView.setVideoURI(videoUri)
        videoView.start()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_SPACE,
                KeyEvent.KEYCODE_BACK -> {
                    goToMain()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun goToMain() {
        if (navigated) return
        navigated = true
        try {
            videoView.stopPlayback()
        } catch (_: Exception) {
        }
        startActivity(Intent(this, MainActivity::class.java))
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    override fun onDestroy() {
        try {
            videoView.stopPlayback()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
