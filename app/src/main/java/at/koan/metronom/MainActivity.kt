package at.koan.metronom

import android.app.Activity
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var bpm = 120
    private var beats = 4
    private var position = 0
    private var next = 0L
    private var tap = 0L
    private var running = false
    private val pattern = Array(2) { BooleanArray(16) }
    private var audio: BeatAudio? = null
    private lateinit var display: TextView
    private lateinit var tempo: TextView
    private lateinit var start: Button

    private val pulse = object : Runnable {
        override fun run() {
            if (!running) return
            display.text = (position + 1).toString()
            audio?.beat(position, pattern[0][position], pattern[1][position])
            position = (position + 1) % beats
            next += 60_000L / bpm
            handler.postAtTime(this, maxOf(next, SystemClock.uptimeMillis() + 1))
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val prefs = getPreferences(MODE_PRIVATE)
        bpm = prefs.getInt("bpm", 120)
        beats = prefs.getInt("beats", 4)
        volumeControlStream = AudioManager.STREAM_MUSIC

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 48, 24, 24)
            setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(24, insets.systemWindowInsetTop + 24, 24, insets.systemWindowInsetBottom + 24)
                insets
            }
        }
        setContentView(ScrollView(this).apply { addView(root) })
        root.addView(TextView(this).apply {
            text = "Metronom"
            textSize = 32f
        })
        tempo = TextView(this).apply { textSize = 24f }
        root.addView(tempo)
        val slider = SeekBar(this).apply {
            max = 280
            progress = bpm - 20
        }
        root.addView(slider)
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                bpm = progress + 20
                refresh()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })
        root.addView(Button(this).apply {
            text = "Tap tempo"
            setOnClickListener {
                val now = SystemClock.elapsedRealtime()
                val delta = now - tap
                if (delta in 200L..3000L) slider.progress = (60_000L / delta).toInt() - 20
                tap = now
            }
        })
        root.addView(TextView(this).apply { text = "Beats per bar" })
        root.addView(NumberPicker(this).apply {
            minValue = 1
            maxValue = 16
            value = beats
            setOnValueChangedListener { _, _, value ->
                beats = value
                position = 0
            }
        })
        for (track in pattern.indices) {
            root.addView(TextView(this).apply {
                text = (if (track == 0) "Click WAV" else "English counting") + " — enabled beats"
            })
            for (row in 0 until 2) {
                val line = LinearLayout(this)
                root.addView(line)
                for (col in 0 until 8) {
                    val index = row * 8 + col
                    pattern[track][index] = prefs.getBoolean("audio_v2:$track:$index", true)
                    val box = CheckBox(this).apply {
                        text = (index + 1).toString()
                        isChecked = pattern[track][index]
                        setOnCheckedChangeListener { _, checked -> pattern[track][index] = checked }
                    }
                    line.addView(box, LinearLayout.LayoutParams(0, 64, 1f))
                }
            }
        }
        display = TextView(this).apply {
            textSize = 64f
            gravity = Gravity.CENTER
        }
        root.addView(display)
        start = Button(this).apply {
            text = "Loading audio…"
            isEnabled = false
            setOnClickListener {
                if (running) {
                    stop()
                } else {
                    running = true
                    position = 0
                    next = SystemClock.uptimeMillis()
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    text = "Stop"
                    pulse.run()
                }
            }
        }
        root.addView(start)
        audio = BeatAudio(this) {
            start.isEnabled = true
            start.text = "Start"
        }
        refresh()
    }

    private fun refresh() {
        tempo.text = "$bpm BPM"
    }

    private fun stop() {
        running = false
        handler.removeCallbacks(pulse)
        audio?.stop()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (::start.isInitialized) start.text = "Start"
    }

    override fun onPause() {
        super.onPause()
        stop()
        val edit = getPreferences(MODE_PRIVATE).edit().putInt("bpm", bpm).putInt("beats", beats)
        for (track in pattern.indices) {
            for (index in pattern[track].indices) {
                edit.putBoolean("audio_v2:$track:$index", pattern[track][index])
            }
        }
        edit.apply()
    }

    override fun onDestroy() {
        stop()
        audio?.release()
        super.onDestroy()
    }
}
