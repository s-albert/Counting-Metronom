package at.koan.metronom

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var bpm = 100
    private var beats = 4
    private var tap = 0L
    private var running = false
    private val pattern = Array(3) { BooleanArray(16) }
    private val volumes = FloatArray(3) { 1.0f }
    private val clickSounds = IntArray(3) { 0 }
    private val trackEnabled = BooleanArray(3) { true }
    private var audio: BeatAudio? = null
    private lateinit var beatDisplay: TextView
    private lateinit var downBeatIndicator: GradientDrawable
    private lateinit var upBeatIndicator: GradientDrawable
    private lateinit var beatsTitle: TextView
    private lateinit var beatsSlider: SeekBar
    private lateinit var tempo: TextView
    private lateinit var start: Button

    private val pulse = object : Runnable {
        override fun run() {
            if (!running) return
            configureAudio()
            val state = audio?.displayState() ?: -1
            if (state == -2) {
                stop()
                Toast.makeText(this@MainActivity, "Audio output disconnected. Press Start to resume.", Toast.LENGTH_LONG).show()
                return
            }
            if (state >= 0) {
                beatDisplay.text = ((state shr 2) + 1).toString()
                downBeatIndicator.alpha = if (state and 1 != 0) 255 else 0
                upBeatIndicator.alpha = if (state and 2 != 0) 255 else 0
            }
            handler.postDelayed(this, 16)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val prefs = getPreferences(MODE_PRIVATE)
        bpm = prefs.getInt("bpm", 100).coerceIn(20, 200)
        beats = prefs.getInt("beats", 4).coerceIn(1, 16)
        volumeControlStream = AudioManager.STREAM_MUSIC

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scrollView = ScrollView(this).apply {
            addView(root)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 48, 24, 24)
            setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(24, insets.systemWindowInsetTop + 24, 24, insets.systemWindowInsetBottom + 24)
                insets
            }
        }
        container.addView(scrollView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(container)
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(TextView(this).apply {
            text = "Metronom"
            textSize = 32f
            setTypeface(null, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tempo = TextView(this).apply {
            textSize = 24f
            gravity = Gravity.END
        }
        headerRow.addView(tempo, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(headerRow)
        val slider = SeekBar(this).apply {
            max = 180
            progress = (bpm - 20).coerceIn(0, 180)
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
            setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_tap, 0, 0, 0)
            compoundDrawablePadding = 16
            setOnClickListener {
                val now = SystemClock.elapsedRealtime()
                val delta = now - tap
                if (delta in 200L..3000L) slider.progress = (60_000L / delta).toInt().coerceIn(20, 200) - 20
                tap = now
            }
        })
        beatsTitle = TextView(this).apply {
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 24, 0, 8)
        }
        root.addView(beatsTitle)
        beatsSlider = SeekBar(this).apply {
            max = 15
            progress = (beats - 1).coerceIn(0, 15)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    beats = progress + 1
                    refresh()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
            })
        }
        root.addView(beatsSlider)
        beatDisplay = TextView(this).apply {
            textSize = 120f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        val indicatorSize = (40 * resources.displayMetrics.density).toInt()
        downBeatIndicator = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(beatDisplay.currentTextColor)
            setBounds(0, 0, indicatorSize, indicatorSize)
            alpha = 0
        }
        upBeatIndicator = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke((2 * resources.displayMetrics.density).toInt().coerceAtLeast(1), beatDisplay.currentTextColor)
            setBounds(0, 0, indicatorSize, indicatorSize)
            alpha = 0
        }
        beatDisplay.compoundDrawablePadding = (16 * resources.displayMetrics.density).toInt()
        beatDisplay.setCompoundDrawables(downBeatIndicator, null, upBeatIndicator, null)
        root.addView(beatDisplay)
        beatsSlider.post {
            val totalHeight = beatsTitle.height + beatsSlider.height
            if (totalHeight > 0) {
                beatDisplay.minHeight = totalHeight
            }
        }
        val voiceNames = arrayOf("Female", "Male")
        val voiceAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, voiceNames).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        val soundNames = arrayOf("Click", "Wood", "Mokugyo")
        val soundAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, soundNames).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

        for (track in pattern.indices) {
            volumes[track] = prefs.getFloat("volume:$track", 1.0f)
            clickSounds[track] = prefs.getInt("sound:$track", 0)
            trackEnabled[track] = prefs.getBoolean("track_enabled:$track", true)

            val currentTrack = track
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 56, 0, 0)
            }
            val enableBox = CheckBox(this).apply {
                isChecked = trackEnabled[currentTrack]
                setOnCheckedChangeListener { _, checked ->
                    trackEnabled[currentTrack] = checked
                }
            }
            row.addView(enableBox)
            row.addView(TextView(this).apply {
                text = when (currentTrack) {
                    0 -> "Counting Voice"
                    1 -> "Down-Beat"
                    else -> "Up-Beat"
                }
                textSize = 20f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 24, 0, 8)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            run {
                val spinner = Spinner(this).apply {
                    contentDescription = if (currentTrack == 0) "Counting voice" else "Click sound"
                    adapter = if (currentTrack == 0) voiceAdapter else soundAdapter
                    val optionCount = if (currentTrack == 0) voiceNames.size else soundNames.size
                    setSelection(clickSounds[currentTrack].coerceIn(0, optionCount - 1))
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                            clickSounds[currentTrack] = pos
                            configureAudio()
                        }
                        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                    }
                }
                row.addView(spinner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            root.addView(row)
            root.addView(SeekBar(this).apply {
                max = 100
                progress = (volumes[track] * 100).toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                        volumes[track] = progress / 100f
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
                })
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
        start = Button(this).apply {
            text = "Loading audio…"
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
            setPadding(32, 40, 32, 40)
            isEnabled = false
            setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_play, 0, 0, 0)
            compoundDrawablePadding = 24
            setOnClickListener {
                if (running) {
                    stop()
                } else {
                    configureAudio()
                    if (audio?.start() != true) {
                        Toast.makeText(this@MainActivity, "Unable to start audio output.", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                    running = true
                    beatDisplay.text = ""
                    downBeatIndicator.alpha = 0
                    upBeatIndicator.alpha = 0
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    text = "Stop"
                    setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_stop, 0, 0, 0)
                    beatsTitle.visibility = View.GONE
                    beatsSlider.visibility = View.GONE
                    beatDisplay.visibility = View.VISIBLE
                    pulse.run()
                }
            }
        }
        container.addView(start)
        audio = BeatAudio(this) { loaded ->
            start.isEnabled = loaded
            start.text = if (loaded) "Start" else "Audio loading failed"
            start.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_play, 0, 0, 0)
        }
        refresh()
    }

    private fun configureAudio() {
        audio?.configure(bpm, beats, pattern, trackEnabled, volumes, clickSounds)
    }

    private fun refresh() {
        tempo.text = "$bpm BPM"
        if (::beatsTitle.isInitialized) {
            beatsTitle.text = "$beats Beats per Bar"
        }
    }

    private fun stop() {
        running = false
        handler.removeCallbacks(pulse)
        audio?.stop()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (::start.isInitialized) {
            start.text = "Start"
            start.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_play, 0, 0, 0)
        }
        if (::beatsTitle.isInitialized) beatsTitle.visibility = View.VISIBLE
        if (::beatsSlider.isInitialized) beatsSlider.visibility = View.VISIBLE
        if (::beatDisplay.isInitialized) beatDisplay.visibility = View.GONE
    }

    override fun onPause() {
        super.onPause()
        stop()
        val edit = getPreferences(MODE_PRIVATE).edit().putInt("bpm", bpm).putInt("beats", beats)
        for (track in pattern.indices) {
            edit.putFloat("volume:$track", volumes[track])
            edit.putInt("sound:$track", clickSounds[track])
            edit.putBoolean("track_enabled:$track", trackEnabled[track])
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
