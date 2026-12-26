# Architecture

## Technology stack

- Android app module built with Kotlin and the Android Gradle Plugin.
- Single Activity UI assembled programmatically with Android framework views.
- C++17 native library linked to Google Oboe for low-latency audio output.
- JNI connects Kotlin `BeatAudio` to the native `BeatEngine`.
- Packaged WAV resources supply click, wood, mokugyo, and female/male count samples.

## Main components

### `MainActivity`

Owns the user interface and application state: BPM, beats per bar, the three tracks, their 16-step patterns, volume, and sound selection. It builds the editor, responds to controls, maintains local preferences, handles document picker results, and updates the playback display.

While running, a main-thread `Handler` polls the native display state about every 16 ms. It updates the displayed beat and briefly lights downbeat/upbeat indicators. The audio engine remains responsible for timing; UI polling does not schedule sound events.

### `BeatAudio`

Loads all packaged WAV resources on a single background executor. It validates RIFF/WAVE structure and 16-bit PCM format, converts interleaved audio to mono float samples, and passes samples to native code. Native sample preparation/resampling completes before readiness is reported to the Activity.

`configure` converts each track's active pattern into a 16-bit mask limited to the selected meter and publishes tempo, meter, masks, volume, and sound choices through JNI. `start`, `stop`, `displayState`, and `release` wrap native engine lifecycle functions.

### Native `Engine` (`BeatEngine.cpp`)

- Opens a mono float Oboe output stream at 48 kHz, low-latency mode, exclusive sharing with shared-mode fallback.
- Performs beat scheduling, sample playback, mixing, and display-event publication inside the Oboe callback.
- Uses atomic configuration values so the UI can update settings during playback.
- Uses a fixed voice pool and preloaded PCM buffers to avoid callback-time allocation.
- Resamples samples to 48 kHz before playback when needed.
- Applies a short fade to count voices at the next downbeat, mixes simultaneous events with headroom, and limits peaks.
- Publishes beat index and active click indicator bits in a fixed event ring. `nativeDisplay` relates events to the output timestamp (or estimated buffer position if timestamps are unavailable).
- Returns a disconnected state when Oboe reports that the stream disconnected.

The beat clock advances on alternating half-beat events. At each downbeat it can play the spoken count and downbeat click; at each upbeat it can play the upbeat click. The interval between half-beats is derived from BPM.

## Lifecycle

1. `MainActivity.onCreate` restores preferences and creates the interface.
2. `BeatAudio` loads samples off the UI thread, creates/prepares the native engine, and signals readiness.
3. Start configures current state, opens/starts the Oboe stream, and begins UI polling.
4. Stop/pause requests native stop and closes the stream before returning to editing.
5. `onPause` persists settings; `onDestroy` releases the native engine.

## Build configuration

- Root Gradle project includes the `app` module.
- Android namespace/application ID: `at.koan.metronome`.
- Android compile/target SDK: 36; minimum SDK: 26.
- Java compatibility: 17.
- Native build uses CMake 3.22.1 and the Oboe Prefab package (`com.google.oboe:oboe:1.11.0`).
- Instrumentation coverage is in `BeatAudioTest`, which exercises packaged audio, JNI, callback timing, switching voice, stop, and restart on a device.
