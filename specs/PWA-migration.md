# React PWA migration plan

This is a plan, not an implementation. It follows the structure of the Meditation Garden migration plan and maps the current Android implementation described in [product-specification.md](product-specification.md), [architecture.md](architecture.md), and [settings-format.md](settings-format.md). The Android app remains the reference and is not removed by this migration.

## 1. Stack & repository strategy

- **Recommended location:** `web/` in this repository, so the web and Android implementations, shared assets, and specifications can be maintained together without changing the Android build. A separate repository is also possible; decide before scaffolding.
- **Stack:** React + TypeScript + Vite, plain CSS, Vitest for domain/audio tests, and Playwright for browser-level tests. Use `vite-plugin-pwa`/Workbox for the service worker and Web App Manifest. A static SPA needs no server-side application, account, analytics, or runtime network connection after installation and caching.
- **Storage:** a small versioned local settings record in `localStorage` is sufficient for the current model. Keep the storage adapter separate from the Android-compatible JSON file format. Report storage failures and retain in-memory editing; do not silently claim persistence.
- **Assets:** reuse the 35 WAV files in `app/src/main/res/raw/` (3 click sounds and 16 counts for each of 2 voices; 683,402 bytes total). Precache the application shell, worklet module, and all samples. Reuse the artwork and convert existing vector icons where practical; verify redistribution and attribution for all assets before release (see [COUNTING-VOICE.md](../tools/COUNTING-VOICE.md)).
- **Deployment:** static HTTPS hosting; GitHub Pages is one option, not a requirement. Configure Vite base path, manifest `id`, `start_url`/`scope`, worklet and asset URLs, and service-worker scope for the chosen origin and subpath. No changes to native Android packaging are required.

### Proposed folder layout

```text
web/
  public/                # PWA icons and static assets
  src/
    domain/              # settings model, validation, tap tempo, beat rules
    audio/               # AudioWorklet processor, sample loading, engine adapter
    platform/            # local storage, file import/export, wake lock, lifecycle
    components/          # editor, tracks, controls, beat indicators, info
    styles/
  tests/                 # focused unit and browser tests
```

## 2. Android → web component mapping

| Android source / behavior | React / browser equivalent | Important difference |
| --- | --- | --- |
| `MainActivity.kt` editor and state | React controls and typed settings state | Preserve editor/playback visibility, editable settings and accessible labels. |
| `BeatAudio.kt`, JNI and `BeatEngine.cpp` | Web Audio `AudioContext`, predecoded buffers and `AudioWorklet` | Audio render clock owns scheduling and mixing; React, animation frames, and timers never produce beats. |
| Oboe output timestamps and event ring | Render-frame event messages plus best available output timestamp/latency estimate | Visual/audio alignment is best effort; browser and device latency vary. |
| Android activity preferences | Versioned browser-local record | Browser data can be cleared or evicted and is separate per origin/browser; no automatic import from Android preferences. |
| Android document picker | File input + UTF-8 read; Blob download for save | Picker/download behavior differs on iOS; do not assume File System Access API. |
| `FLAG_KEEP_SCREEN_ON` | Feature-detected Screen Wake Lock | Permission/availability varies; handle rejection and release. It cannot guarantee background playback. |
| `onPause` and disconnected output | Page visibility, page lifecycle, AudioContext state/interruption handling | Stop on hidden/interrupted and require explicit restart; browsers do not expose a reliable equivalent for every output disconnection. |
| Artwork, vector drawables, and app version | Web artwork, SVG/CSS controls, build version | Manifest icons and iOS home-screen metadata require dedicated sizes. |

## 3. Behavior & settings compatibility contract

- Preserve tempo **20–200 BPM**, meter **1–16**, and tap tempo based on the latest two taps: accept intervals **200–3000 ms**, use `floor(60000 / interval)`, and clamp to 20–200. Use a monotonic clock.
- Preserve the three independently enabled tracks in order: Counting Voice (Female/Male), Down-Beat and Up-Beat (Click/Wood/Mokugyo). Each has volume 0–100% and 16 retained pattern steps. Defaults are BPM 100, meter 4, enabled tracks, full volume, first sound, and only steps 1–4 enabled. Disabling a track disables its controls and sound; steps outside the meter remain stored.
- Half-beat events alternate down/up every `30 / BPM` seconds. On downbeats, play the matching count sample and enabled downbeat click; on upbeats, play the enabled upbeat click. Keep the count-voice release at the next downbeat, simultaneous mixing/headroom, and peak limiting consistent with the native engine, subject to measured browser output differences.
- Preserve live tempo, track, pattern, volume, and sound changes while running. Hide meter and Load/Save/Info during playback; display the beat and indicators; restore the editor on stop. Indicators represent enabled, audible click events, not voice-only events.
- Import and export the **existing unversioned UTF-8 JSON**: `bpm`, `beats`, `volumes`, `clickSounds`, `trackEnabled`, and `pattern`; maintain the exact track order and index meanings in [settings-format.md](settings-format.md). Export all fields as `metronome_settings.json`, without requiring a new envelope or version. Missing fields and short arrays retain current values; ignore extra tracks/steps; clamp BPM, meter, volume and sound indices as described there.
- Validate imports before applying them and report malformed/invalid files without changing current settings. This is a deliberate safety improvement: the Android loader can partially change state before encountering a later invalid value. Test compatibility against actual Android exports and import web exports back into Android. Do not promise identical handling of invalid or loosely typed JSON without testing Android's `JSONObject` coercions.
- Automatically persist valid edits locally, including all 48 steps; support reload and explicit JSON backup. Make clear that users must export from Android and import in the PWA to transfer settings, and export a backup before clearing site data.

## 4. Phased implementation plan

### Phase 1 — Scaffold & PWA baseline

- Create `web/` without modifying the native app; initialize the chosen React/TypeScript tooling and static build.
- Create manifest, Android-sized 192/512 icons including a maskable variant, Apple touch icon and appropriate iOS metadata. Design for touch, safe-area insets, orientation changes, keyboard and screen readers.
- Configure cache versioning and updates to cover the shell, worklet and all 35 WAV files, including on a non-root deployment path. An update must not interrupt playback; offer reload when idle and keep old cached assets until a coherent new version can activate.
- **Exit check:** after an initial successful online visit and service-worker activation, launch and reload offline on Android Chrome and iOS Safari, both in browser and from the home screen. Do not claim offline first-visit support.

### Phase 2 — Domain, settings & interoperability

- Implement the typed settings model, defaults, clamping, tap tempo and beat selection as pure functions. Add versioned local storage with explicit parse/write failure handling.
- Implement the existing import/export contract, including partial arrays, retained out-of-meter steps, useful error/success feedback, and mobile file picker/download fallback.
- Add focused unit tests for boundaries, tap intervals, patterns, enabled tracks, partial imports, short/extra arrays, invalid input, persistence failures and Android-compatible round trips.
- **Exit check:** Android-exported full and partial files load correctly in the web app; a web export imports into Android with all supported values intact. Confirm on actual apps, not just synthetic fixtures.

### Phase 3 — Audio engine & lifecycle

- Preload/decode all assets before enabling Start; surface loading/decoding failures. Create or resume the `AudioContext` directly from the Start gesture to comply with mobile autoplay restrictions; report resume/start failures.
- Implement an `AudioWorklet` render-clock scheduler with fractional-frame accumulation, alternating half-beats, sample mixing, voice fade, gain/headroom and limiting. Use the actual context sample rate and predecoded/resampled sample data. Send configuration changes to the worklet safely; define and test when changes take effect, without resetting or duplicating beats. Keep the audio render path free of blocking and recurring allocations.
- Derive display events from the audio timeline, using output timestamps where supported and a documented latency estimate otherwise. UI refresh may lag or skip frames but must never schedule sound. Reset beat, pending events, active voices and indicators on stop/restart.
- Feature-detect wake lock; request during playback, release on stop and handle failure. On hidden page, screen lock, interrupted/suspended context or page exit, stop/clear playback when observable; never auto-resume on return. Show a clear message where feasible and require Start again. If a browser freezes the page before it can process the event, document this as a platform limitation rather than claiming guaranteed immediate stop.
- Prove AudioWorklet and sample loading early on the supported physical devices. If unsupported or unreliable, surface a clear unsupported/error state; do not silently substitute main-thread beat scheduling or promise native-grade precision. Decide separately whether a native wrapper is needed.
- **Exit check:** deterministic render tests cover 20/200 BPM, meter 1/16, down/up patterns, voices, tempo/config changes and reset. Capture real output on Android and iOS: over at least 60 seconds at 20, 120 and 200 BPM, measure beat interval error, jitter, missed/extra events, voice cutoff and audible clipping against agreed thresholds; test a deliberate 2-second main-thread stall. Record device/browser versions, measurement method and results before claiming timing parity. Establish numerical release thresholds with the product owner before signing off; if unmet, treat timing as a release blocker.

### Phase 4 — Editor & playback UI

- Port tempo, tap, meter, three track editors, selectors, 16-step grids, volume, Start/Stop, live count/indicators, Load/Save and Info (artwork plus web build version).
- Keep controls usable on narrow screens with scrolling, sufficient touch targets and safe-area padding; provide names and state for all controls, visible keyboard focus and clear disabled/loading/error states. Avoid high-frequency screen-reader announcements for each beat.
- Exercise edits during playback, mute/unmute, meter-hidden steps, import/export, reload, orientation/resizing and audio errors. Check interactions with touch, keyboard and mobile screen readers.
- **Exit check:** feature behavior matches the native foreground editor on Android and iOS, except for the explicitly documented platform differences.

### Phase 5 — Device QA, deployment & release

- Run unit and browser tests plus physical-device checks on current supported Android Chrome and iOS Safari, in both tab and installed home-screen modes. Record OS/browser versions and choose the minimum supported versions based on actual AudioWorklet, service-worker and storage results. Test interruptions, screen lock, tab switching, output changes, wake-lock denial, private/cleared storage, offline reload and sample-loading failure.
- Verify HTTPS deployment, cache updates/rollback, correct subpath URLs, offline launch after activation, no runtime third-party calls, and backup import/export in both directions. Document install instructions, first-visit network requirement, backup/data-loss caveats, foreground playback limits, and supported browsers.
- Preserve Android as a fallback until release checks pass. Consider a native wrapper only as a separate follow-up if real device measurements show the browser cannot meet agreed audio or lifecycle requirements.

## 5. Key risks & mitigations

| Risk | Mitigation |
| --- | --- |
| Browser audio timing, render load or output latency differs from Oboe | Prototype AudioWorklet first; measure captured output on physical devices; use explicit release thresholds and block release if unmet. |
| iOS/browser autoplay or interrupted AudioContext | Start/resume from the user's gesture, report failures and require explicit restart after interruptions. |
| Hidden/locked pages may freeze without timely lifecycle callbacks | Stop on observable transitions, communicate foreground-only use, and never promise uninterrupted or immediate-stop behavior that the browser cannot guarantee. |
| Visuals trail audible output or timers are throttled | Audio timeline is authoritative; estimate output time where supported; treat visual synchronization as best effort. |
| Wake lock unavailable or revoked | Feature-detect, handle errors/release and advise keeping the screen awake; never treat it as a background-play guarantee. |
| Browser storage eviction or private browsing | Explain local-only storage and encourage JSON backups; report storage errors. |
| Offline cache or update misses the worklet/samples | Precache all required build artifacts; test clean install, offline reload, upgrades and rollback on the deployed subpath. |
| Android and PWA file behavior diverges | Use real bidirectional fixture/device tests; document partial-invalid import behavior and avoid changing valid unversioned files. |

## 6. Definition of done

- Installable React PWA works in Android Chrome and iOS Safari, both as a browser tab and home-screen app; all required UI, worklet and 35 samples are available offline after activation.
- Foreground editor, patterns, sound selection, voice counting, playback controls, persistence and documented Android-compatible JSON interchange satisfy the behavior contract.
- Audio timing passes agreed numerical thresholds in documented physical-device recordings, including a main-thread stall; no claim is made for uninterrupted background/locked-screen playback.
- Focused automated tests pass, actual Android ↔ PWA settings round trips succeed, and physical-device lifecycle, accessibility, offline, update and file-handling checks are recorded.
- Static HTTPS deployment and user documentation are complete, with browser limitations and data backup instructions visible; Android remains available as fallback.
