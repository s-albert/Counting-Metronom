package at.koan.metronom

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

/** Preloaded PCM recordings; no MIDI or speech synthesis dependency. */
internal class BeatAudio(context: Context, ready: () -> Unit) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .build()
    private val click: Int
    private val counts: IntArray
    private var pending = 17
    private var clickStream = 0
    private var voiceStream = 0
    private var failed = false

    init {
        pool.setOnLoadCompleteListener { _, _, status ->
            failed = failed || status != 0
            pending--
            if (pending == 0 && !failed) ready()
        }
        click = pool.load(context, R.raw.click, 1)
        val resources = intArrayOf(
            R.raw.count_1, R.raw.count_2, R.raw.count_3, R.raw.count_4,
            R.raw.count_5, R.raw.count_6, R.raw.count_7, R.raw.count_8,
            R.raw.count_9, R.raw.count_10, R.raw.count_11, R.raw.count_12,
            R.raw.count_13, R.raw.count_14, R.raw.count_15, R.raw.count_16
        )
        counts = IntArray(resources.size) { pool.load(context, resources[it], 1) }
    }

    fun beat(index: Int, playClick: Boolean, speak: Boolean) {
        // A new beat cuts off the previous count, preventing overlapping words at high BPM.
        stop()
        if (playClick) clickStream = pool.play(click, .8f, .8f, 1, 0, 1f)
        if (speak) voiceStream = pool.play(counts[index], 1f, 1f, 1, 0, 1f)
    }

    fun stop() {
        pool.stop(clickStream)
        pool.stop(voiceStream)
        clickStream = 0
        voiceStream = 0
    }

    fun release() {
        pool.release()
    }
}
