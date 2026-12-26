# Product specification

## Purpose

Counting Metronome is an Android practice tool that provides a configurable tempo, meter, spoken beat counting, and separate downbeat and upbeat sounds. The user can create rhythmic patterns, keep the display awake during playback, and save or restore settings as a JSON document.

## Platform and identity

- Android application ID and namespace: `at.koan.metronome`
- Minimum Android API: 26
- Target and compile API: 36
- App label: Metronome
- The launcher opens the single `MainActivity`.
- The app uses no Android permissions in its manifest and has no declared network feature.

## User controls

### Tempo and meter

- Tempo is adjustable from 20 through 200 beats per minute (BPM), inclusive.
- The tempo display reflects the selected BPM.
- Tap tempo estimates BPM from the interval between the latest two taps when the interval is 200–3000 ms. The result is clamped to 20–200 BPM.
- Meter is represented by a beats-per-bar value from 1 through 16.
- The displayed beat count cycles from 1 through the selected number of beats.

### Tracks and patterns

The editor provides three independently enabled tracks:

| Track | Purpose | Sound choices |
| --- | --- | --- |
| Counting Voice | Speaks the current beat number on downbeats | Female, Male |
| Down-Beat | Click on each selected downbeat | Click, Wood, Mokugyo |
| Up-Beat | Click on each selected upbeat | Click, Wood, Mokugyo |

- Each track has an enable checkbox, volume slider from 0 to 100%, and a 16-step pattern.
- Steps are labeled 1–16. By default, steps 1–4 are enabled and steps 5–16 are disabled for all tracks.
- Track steps beyond the current meter are retained but do not sound until included in the selected meter.
- Disabling a track disables its sound selector, volume control, and step checkboxes, and suppresses that track during playback.
- Voice counting occurs on downbeats only; the selected voice sample corresponds to the current beat number.
- Downbeat and upbeat click patterns are evaluated separately on alternating half-beat events. The selected sound is applied to that track.

### Playback

- Audio samples are loaded asynchronously before Start becomes available.
- If loading fails, playback remains unavailable and the button reports an audio loading failure.
- Start begins audio playback and shows the live beat number and downbeat/upbeat indicators. Stop ends playback and returns to the editor.
- While playing, meter and file actions are hidden; tempo and track settings remain available.
- Starting playback keeps the device screen on. Stopping or pausing clears this behavior.
- Leaving the activity stops audio. The app stops playback when paused; it does not claim background playback.
- A disconnected audio output stops playback and displays a message asking the user to press Start to resume.
- Failure to open/start the audio stream is reported to the user.

## Persistence and files

- On pause, BPM, meter, three track settings, and all 48 pattern steps are saved in private activity preferences.
- Load and Save use Android's document picker; Save creates a JSON file named `metronome_settings.json` by default.
- A loaded settings document may omit fields. Present values update the corresponding settings; absent fields retain their current values.
- BPM and meter values are clamped to supported bounds when loading. The UI clamps volumes to 0–100% and sound indices to available choices.
- Malformed or unreadable files produce an error message. Successful load and save produce a confirmation message.

## Information

The Info dialog shows the app artwork, app name, and installed version.

## Quality requirements

- Beat scheduling and audio mixing run in the native audio callback, independently of UI refresh work.
- UI beat display is refreshed on the main thread at approximately 16 ms intervals while playback runs.
- The interface is vertically scrollable to accommodate the editor controls.
- The launcher and controls have accessible text labels where currently assigned.
