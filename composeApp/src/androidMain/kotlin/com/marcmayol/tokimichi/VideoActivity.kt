package com.marcmayol.tokimichi

import android.net.Uri
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.ComponentActivity
import android.view.Gravity
import android.graphics.Color
import java.io.File

/** Reproductor mínimo y sin dependencias para los clips de la experiencia. */
class VideoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = intent.getStringExtra(EXTRA_PATH)?.let { File(it).name } ?: return finish()
        val file = Graph.media(this).file(name)
        val video = VideoView(this)
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        frame.addView(
            video,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )
        setContentView(frame)
        video.setMediaController(MediaController(this).apply { setAnchorView(video) })
        video.setVideoURI(Uri.fromFile(file))
        video.setOnPreparedListener { it.start() }
        video.setOnCompletionListener { finish() }
        video.setOnErrorListener { _, _, _ -> finish(); true }
    }

    companion object {
        const val EXTRA_PATH = "path"
    }
}
