package com.polylingy.android

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.polylingy.app.SoundPlayer
import com.polylingy.app.SoundState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Plays the sounds of courses with Android's MediaPlayer; the bytes go to a file in the cache first (MediaPlayer reads files). Call it from the main thread. */
class AndroidSound(private val context: Context) : SoundPlayer {
    private val mutable = MutableStateFlow(SoundState())
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var key: String? = null

    override val state: StateFlow<SoundState> get() = mutable

    private val ticker = object : Runnable {
        override fun run() {
            publish()
            if (player?.isPlaying == true) handler.postDelayed(this, 250)
        }
    }

    override fun play(bytes: ByteArray) = play("", bytes)

    override fun play(key: String, bytes: ByteArray) {
        stop()
        val file = File(context.cacheDir, "sound-${bytes.contentHashCode()}")
        if (!file.exists()) file.writeBytes(bytes)
        this.key = key
        val p = MediaPlayer()
        player = p
        p.setDataSource(file.absolutePath)
        p.setOnCompletionListener { publish(); handler.removeCallbacks(ticker) }
        p.prepare()
        p.start()
        handler.post(ticker)
        publish()
    }

    override fun pause() {
        player?.takeIf { it.isPlaying }?.pause()
        handler.removeCallbacks(ticker)
        publish()
    }

    override fun resume() {
        player?.takeIf { !it.isPlaying }?.start()
        handler.post(ticker)
        publish()
    }

    override fun seekTo(seconds: Float) {
        player?.seekTo((seconds * 1000).toInt())
        publish()
    }

    override fun stop() {
        handler.removeCallbacks(ticker)
        player?.release()
        player = null
        key = null
        publish()
    }

    private fun publish() {
        val p = player
        mutable.value = if (p == null) SoundState()
        else SoundState(key, p.isPlaying, p.currentPosition / 1000f, p.duration / 1000f)
    }
}
