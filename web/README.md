# Counting Metronome PWA

React/TypeScript browser version of the Android metronome. The Android app remains available separately.

## Run and build

Requires Node.js 20.19+ or 22.12+ and npm. From this directory:

```sh
npm ci
npm run dev
npm run build
npm run preview
npm test
npm run lint
npm run test:e2e
```

Browser tests require `npx playwright install chromium` once and a production build. To use an already installed Microsoft Edge, set `BROWSER_CHANNEL=msedge`. Playwright starts and stops its own preview server on port 4173. `npm run test:e2e` tests the most recent build.

For HTTPS deployment under a subpath, set `BASE_PATH` before building to the path with leading and trailing slashes, e.g. `/Counting-Metronome/`. Serve the entire `dist/` directory, including the service worker and audio files, from that path. The default is `/`. For example, in PowerShell:

```powershell
$env:BASE_PATH='/Counting-Metronome/'
npm run build
npm run preview
```

For a subpath browser test, use the same `BASE_PATH` for both build and `npm run test:e2e`. Production must use HTTPS. No backend or account is required.

## GitHub Pages

The [Pages workflow](../.github/workflows/pages.yml) builds and tests changes to `web/` on pushes and pull requests targeting `develop`. Successful pushes deploy to [s-albert.github.io/Counting-Metronome/](https://s-albert.github.io/Counting-Metronome/) using the `/Counting-Metronome/` base path. Set the repository's Pages source to **GitHub Actions**. The workflow also declares `workflow_dispatch`; GitHub exposes manual runs only when the workflow exists on the default branch.

## Install, offline use and data

Visit once online and allow the page and audio files to finish loading. After the service worker is active, the app can be reopened offline. In Android Chrome use the browser's install/add-to-home-screen command. In iOS Safari use Share → Add to Home Screen; available wording and browser support vary by OS version. Updates can be installed from the in-app prompt when playback is stopped.

Settings are stored locally in the current browser and can be lost when site data is cleared, storage is unavailable or the browser evicts it. Use Save to download `metronome_settings.json` as a backup. To transfer Android settings, export the JSON in the Android app and use Load here; the web export can also be loaded by Android. Private Android preferences are not transferred automatically.

## Audio limitations and release status

Audio starts only after a user gesture and runs on the browser audio-rendering thread. Keep the app visible and the screen awake. Playback stops on observable page hiding or audio interruption and must be started again; browsers may suspend or freeze pages without timely notification. Screen wake lock is best effort. Wireless devices and browser latency can delay audio and visual indicators.

Real Android Chrome and iOS Safari tab/home-screen testing, bidirectional Android file testing, and physical audio timing measurements against agreed thresholds remain necessary before considering the migration complete. Desktop browser tests and render-clock simulations are not a substitute. See [the migration plan](../specs/PWA-migration.md) for the complete release checks. Audio samples and provenance are described in [COUNTING-VOICE.md](../tools/COUNTING-VOICE.md).
