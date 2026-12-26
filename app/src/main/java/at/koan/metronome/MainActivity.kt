package at.koan.metronome

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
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
import org.json.JSONArray
import org.json.JSONObject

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
    private lateinit var beatDisplayRow: LinearLayout
    private lateinit var downBeatIndicator: GradientDrawable
    private lateinit var upBeatIndicator: GradientDrawable
    private lateinit var beatsTitle: TextView
    private lateinit var beatsSlider: SeekBar
    private lateinit var tempo: TextView
    private lateinit var start: Button
    private lateinit var bpmSlider: SeekBar
    private lateinit var actionRow: LinearLayout

    private val trackEnableBoxes = mutableListOf<CheckBox>()
    private val trackSpinners = mutableListOf<Spinner>()
    private val trackVolumeSliders = mutableListOf<SeekBar>()
    private val stepCheckBoxes = Array(3) { mutableListOf<CheckBox>() }

    companion object {
        private const val REQUEST_SAVE_FILE = 1001
        private const val REQUEST_LOAD_FILE = 1002
    }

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
                val isDown = (state and 1) != 0
                val isUp = (state and 2) != 0
                downBeatIndicator.alpha = if (isDown) 255 else 0
                upBeatIndicator.alpha = if (isUp) 255 else 0
                downBeatIndicator.invalidateSelf()
                upBeatIndicator.invalidateSelf()
                beatDisplay.invalidate()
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
            text = "Metronome"
            textSize = 32f
            setTypeface(null, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tempo = TextView(this).apply {
            textSize = 24f
            gravity = Gravity.END
        }
        headerRow.addView(tempo, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val headerLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(0, 0, 0, (32 * resources.displayMetrics.density).toInt())
        }
        root.addView(headerRow, headerLp)
        bpmSlider = SeekBar(this).apply {
            max = 180
            progress = (bpm - 20).coerceIn(0, 180)
        }
        root.addView(bpmSlider)
        bpmSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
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
                if (delta in 200L..3000L) bpmSlider.progress = (60_000L / delta).toInt().coerceIn(20, 200) - 20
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

        actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val padY = (12 * resources.displayMetrics.density).toInt()
            setPadding(0, padY, 0, padY)
        }
        val loadBtn = Button(this).apply {
            text = "Load"
            setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_load, 0, 0, 0)
            compoundDrawablePadding = 8
            setOnClickListener { openLoadFilePicker() }
        }
        val saveBtn = Button(this).apply {
            text = "Save"
            setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_save, 0, 0, 0)
            compoundDrawablePadding = 8
            setOnClickListener { openSaveFilePicker() }
        }
        val infoBtn = Button(this).apply {
            text = "Info"
            setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_info, 0, 0, 0)
            compoundDrawablePadding = 8
            setOnClickListener { showInfoDialog() }
        }
        val buttonLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(4, 0, 4, 0)
        }
        actionRow.addView(loadBtn, buttonLp)
        actionRow.addView(saveBtn, buttonLp)
        actionRow.addView(infoBtn, buttonLp)
        val actionRowLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            val marginTop = (24 * resources.displayMetrics.density).toInt()
            val marginBottom = (12 * resources.displayMetrics.density).toInt()
            setMargins(0, marginTop, 0, marginBottom)
        }
        root.addView(actionRow, actionRowLp)

        val typedArray = obtainStyledAttributes(intArrayOf(android.R.attr.textColorPrimary))
        val indicatorColor = typedArray.getColor(0, Color.BLACK)
        typedArray.recycle()

        beatDisplay = TextView(this).apply {
            textSize = 120f
            setTypeface(null, Typeface.BOLD)
            setTextColor(indicatorColor)
            gravity = Gravity.CENTER
        }
        beatDisplayRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        val indicatorSize = (48 * resources.displayMetrics.density).toInt()
        val strokeWidth = (4 * resources.displayMetrics.density).toInt().coerceAtLeast(2)

        downBeatIndicator = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.GRAY)
            setBounds(0, 0, indicatorSize, indicatorSize)
            alpha = 0
        }
        upBeatIndicator = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke(strokeWidth, Color.GRAY)
            setBounds(0, 0, indicatorSize, indicatorSize)
            alpha = 0
        }
        val indicatorMargin = (20 * resources.displayMetrics.density).toInt()
        beatDisplayRow.addView(View(this).apply {
            background = downBeatIndicator
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(indicatorSize, indicatorSize).apply {
            marginEnd = indicatorMargin
        })
        beatDisplayRow.addView(beatDisplay, LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ))
        beatDisplayRow.addView(View(this).apply {
            background = upBeatIndicator
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(indicatorSize, indicatorSize).apply {
            marginStart = indicatorMargin
        })
        val beatDisplayLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        root.addView(beatDisplayRow, beatDisplayLp)
        beatsSlider.post {
            val totalHeight = beatsTitle.height + beatsSlider.height + actionRow.height
            if (totalHeight > 0) {
                beatDisplayRow.minimumHeight = totalHeight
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
                    updateTrackControls(currentTrack)
                }
            }
            trackEnableBoxes.add(enableBox)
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
                trackSpinners.add(spinner)
                row.addView(spinner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            root.addView(row)
            val volumeSeekBar = SeekBar(this).apply {
                max = 100
                progress = (volumes[track] * 100).toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                        volumes[track] = progress / 100f
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
                })
            }
            trackVolumeSliders.add(volumeSeekBar)
            root.addView(volumeSeekBar)
            for (r in 0 until 2) {
                val line = LinearLayout(this)
                root.addView(line)
                for (col in 0 until 8) {
                    val index = r * 8 + col
                    pattern[track][index] = prefs.getBoolean("audio_v2:$track:$index", index < 4)
                    val box = CheckBox(this).apply {
                        text = (index + 1).toString()
                        isChecked = pattern[track][index]
                        setOnCheckedChangeListener { _, checked -> pattern[track][index] = checked }
                    }
                    stepCheckBoxes[track].add(box)
                    line.addView(box, LinearLayout.LayoutParams(0, 64, 1f))
                }
            }
            updateTrackControls(track)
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
                    beatDisplay.text = "1"
                    downBeatIndicator.alpha = 0
                    upBeatIndicator.alpha = 0
                    downBeatIndicator.invalidateSelf()
                    upBeatIndicator.invalidateSelf()
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    text = "Stop"
                    setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_stop, 0, 0, 0)
                    beatsTitle.visibility = View.GONE
                    beatsSlider.visibility = View.GONE
                    actionRow.visibility = View.GONE
                    beatDisplayRow.visibility = View.VISIBLE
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

    private fun openSaveFilePicker() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "metronome_settings.json")
        }
        startActivityForResult(intent, REQUEST_SAVE_FILE)
    }

    private fun openLoadFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQUEST_LOAD_FILE)
    }

    private fun showInfoDialog() {
        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
        val appName = getString(R.string.app_name)
        val density = resources.displayMetrics.density
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val padding = (24 * density).toInt()
            setPadding(padding, padding, padding, 0)
        }
        content.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.metronome_artwork)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams((160 * density).toInt(), (160 * density).toInt()))
        content.addView(TextView(this).apply {
            text = "Version $versionName"
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, (16 * density).toInt(), 0, 0)
        })
        AlertDialog.Builder(this)
            .setTitle(appName)
            .setView(content)
            .setPositiveButton("OK", null)
            .show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_OK && data?.data != null) {
            val uri = data.data!!
            when (requestCode) {
                REQUEST_SAVE_FILE -> saveSettingsToUri(uri)
                REQUEST_LOAD_FILE -> loadSettingsFromUri(uri)
            }
        }
    }

    private fun saveSettingsToUri(uri: Uri) {
        try {
            val json = JSONObject().apply {
                put("bpm", bpm)
                put("beats", beats)
                val volArray = JSONArray()
                for (v in volumes) volArray.put(v.toDouble())
                put("volumes", volArray)
                val soundArray = JSONArray()
                for (s in clickSounds) soundArray.put(s)
                put("clickSounds", soundArray)
                val enabledArray = JSONArray()
                for (e in trackEnabled) enabledArray.put(e)
                put("trackEnabled", enabledArray)
                val patternArray = JSONArray()
                for (track in pattern) {
                    val rowArray = JSONArray()
                    for (b in track) rowArray.put(b)
                    patternArray.put(rowArray)
                }
                put("pattern", patternArray)
            }
            contentResolver.openOutputStream(uri)?.use { os ->
                os.write(json.toString(2).toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(this, "Settings saved successfully", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to save settings: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadSettingsFromUri(uri: Uri) {
        try {
            val jsonString = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (jsonString.isNullOrEmpty()) {
                Toast.makeText(this, "File is empty", Toast.LENGTH_SHORT).show()
                return
            }
            val json = JSONObject(jsonString)
            if (json.has("bpm")) bpm = json.getInt("bpm").coerceIn(20, 200)
            if (json.has("beats")) beats = json.getInt("beats").coerceIn(1, 16)
            if (json.has("volumes")) {
                val volArray = json.getJSONArray("volumes")
                for (i in 0 until minOf(volArray.length(), volumes.size)) {
                    volumes[i] = volArray.getDouble(i).toFloat()
                }
            }
            if (json.has("clickSounds")) {
                val soundArray = json.getJSONArray("clickSounds")
                for (i in 0 until minOf(soundArray.length(), clickSounds.size)) {
                    clickSounds[i] = soundArray.getInt(i)
                }
            }
            if (json.has("trackEnabled")) {
                val enabledArray = json.getJSONArray("trackEnabled")
                for (i in 0 until minOf(enabledArray.length(), trackEnabled.size)) {
                    trackEnabled[i] = enabledArray.getBoolean(i)
                }
            }
            if (json.has("pattern")) {
                val patternArray = json.getJSONArray("pattern")
                for (t in 0 until minOf(patternArray.length(), pattern.size)) {
                    val rowArray = patternArray.getJSONArray(t)
                    for (b in 0 until minOf(rowArray.length(), pattern[t].size)) {
                        pattern[t][b] = rowArray.getBoolean(b)
                    }
                }
            }
            updateUiFromState()
            Toast.makeText(this, "Settings loaded successfully", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to load settings: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateUiFromState() {
        bpmSlider.progress = (bpm - 20).coerceIn(0, 180)
        beatsSlider.progress = (beats - 1).coerceIn(0, 15)
        for (t in 0 until 3) {
            if (t < trackEnableBoxes.size) trackEnableBoxes[t].isChecked = trackEnabled[t]
            if (t < trackSpinners.size) trackSpinners[t].setSelection(clickSounds[t].coerceIn(0, trackSpinners[t].adapter.count - 1))
            if (t < trackVolumeSliders.size) trackVolumeSliders[t].progress = (volumes[t] * 100).toInt().coerceIn(0, 100)
            for (i in 0 until 16) {
                if (i < stepCheckBoxes[t].size) stepCheckBoxes[t][i].isChecked = pattern[t][i]
            }
        }
        refresh()
        configureAudio()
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
        if (::actionRow.isInitialized) actionRow.visibility = View.VISIBLE
        if (::beatDisplayRow.isInitialized) beatDisplayRow.visibility = View.GONE
    }

    private fun updateTrackControls(track: Int) {
        val enabled = trackEnabled[track]
        trackSpinners.getOrNull(track)?.isEnabled = enabled
        trackVolumeSliders.getOrNull(track)?.isEnabled = enabled
        stepCheckBoxes[track].forEach { it.isEnabled = enabled }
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
