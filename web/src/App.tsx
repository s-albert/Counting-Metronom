import { useCallback, useEffect, useRef, useState, type ChangeEvent } from 'react'
import { useRegisterSW } from 'virtual:pwa-register/react'
import { version } from '../package.json'
import { AudioEngine, type BeatEvent } from './audio/engine'
import { defaultSettings, importSettings, tapTempo, type Settings } from './domain/settings'
import { downloadSettings, loadSettings, saveSettings } from './platform/storage'
import './App.css'

const trackNames = ['Counting Voice', 'Down-Beat', 'Up-Beat']
const soundNames = [['Female', 'Male'], ['Click', 'Wood', 'Mokugyo'], ['Click', 'Wood', 'Mokugyo']]
const errorText = (error: unknown) => error instanceof Error ? error.message : String(error)

function initialState(): { settings: Settings; error: string } {
  try { return { settings: loadSettings(), error: '' } }
  catch (error) { return { settings: defaultSettings(), error: `Could not read saved settings: ${errorText(error)}. Changes will be kept in memory if storage is unavailable.` } }
}

function App() {
  const [initial] = useState(initialState)
  const [settings, setSettings] = useState(initial.settings)
  const [message, setMessage] = useState(initial.error)
  const [ready, setReady] = useState(false)
  const [loadingError, setLoadingError] = useState('')
  const [playing, setPlaying] = useState(false)
  const [starting, setStarting] = useState(false)
  const [beat, setBeat] = useState<BeatEvent | null>(null)
  const [info, setInfo] = useState(false)
  const settingsRef = useRef(settings)
  const engine = useRef<AudioEngine | null>(null)
  const active = useRef(false)
  const generation = useRef(0)
  const wake = useRef<WakeLockSentinel | null>(null)
  const previousTap = useRef<number | null>(null)
  const fileInput = useRef<HTMLInputElement>(null)
  const dialog = useRef<HTMLDialogElement>(null)
  const { needRefresh: [needRefresh], updateServiceWorker } = useRegisterSW()

  const stop = useCallback((reason?: string) => {
    generation.current++
    active.current = false
    engine.current?.stop()
    if (wake.current) {
      void wake.current.release().catch(error => console.error('Could not release screen wake lock:', error))
      wake.current = null
    }
    setPlaying(false)
    setStarting(false)
    setBeat(null)
    if (reason) setMessage(reason)
  }, [])

  useEffect(() => {
    let cancelled = false
    AudioEngine.prepare().then(value => {
      if (cancelled) { void value.close(); return }
      engine.current = value
      setReady(true)
    }).catch(error => { if (!cancelled) setLoadingError(errorText(error)) })
    return () => { cancelled = true; if (engine.current) { void engine.current.close(); engine.current = null } }
  }, [])

  useEffect(() => {
    const hidden = () => { if (document.hidden && active.current) stop('Playback stopped because the app was hidden. Press Start to resume.') }
    const pageHide = () => { if (active.current) stop('Playback stopped. Press Start to resume.') }
    document.addEventListener('visibilitychange', hidden)
    window.addEventListener('pagehide', pageHide)
    return () => { document.removeEventListener('visibilitychange', hidden); window.removeEventListener('pagehide', pageHide) }
  }, [stop])

  useEffect(() => {
    if (!playing) return
    let animation = 0
    let clearPulse = 0
    const tick = () => {
      const event = engine.current?.display()
      if (event) {
        setBeat(event)
        window.clearTimeout(clearPulse)
        clearPulse = window.setTimeout(() => setBeat(current => current ? { ...current, down: false, up: false } : null), 150)
      }
      animation = requestAnimationFrame(tick)
    }
    animation = requestAnimationFrame(tick)
    return () => { cancelAnimationFrame(animation); window.clearTimeout(clearPulse) }
  }, [playing])

  useEffect(() => {
    if (info) dialog.current?.showModal()
  }, [info])

  function update(next: Settings): boolean {
    settingsRef.current = next
    setSettings(next)
    engine.current?.configure(next)
    try { saveSettings(next); return true }
    catch (error) { setMessage(`Settings could not be saved on this device: ${errorText(error)}`); return false }
  }

  async function start() {
    const audio = engine.current
    if (!audio || active.current) return
    const currentGeneration = ++generation.current
    active.current = true
    setStarting(true)
    setMessage('')
    try {
      const started = await audio.start(settings, () => stop('Audio was interrupted. Press Start to resume.'))
      if (!started || currentGeneration !== generation.current) return
      setStarting(false)
      setPlaying(true)
      if ('wakeLock' in navigator) {
        try {
          const lock = await navigator.wakeLock.request('screen')
          if (currentGeneration !== generation.current) await lock.release()
          else {
            wake.current = lock
            lock.addEventListener('release', () => {
              if (active.current && wake.current === lock) {
                wake.current = null
                setMessage('Screen wake lock was released. Keep the screen awake for reliable playback.')
              }
            })
          }
        } catch { if (currentGeneration === generation.current) setMessage('Screen wake lock is unavailable. Keep the screen awake for reliable playback.') }
      } else setMessage('Screen wake lock is unavailable. Keep the screen awake for reliable playback.')
    } catch (error) {
      if (currentGeneration === generation.current) stop(`Unable to start audio: ${errorText(error)}`)
    }
  }

  function changeTrack<T extends 'volumes' | 'clickSounds' | 'trackEnabled'>(field: T, track: number, value: Settings[T][number]) {
    const values = [...settings[field]]
    values[track] = value
    update({ ...settings, [field]: values })
  }

  async function loadFile(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0]
    event.target.value = ''
    if (!file) return
    try {
      const next = importSettings(JSON.parse(await file.text()), settingsRef.current)
      if (update(next)) setMessage('Settings loaded successfully.')
    } catch (error) { setMessage(`Failed to load settings: ${errorText(error)}`) }
  }

  return <div className="app-shell">
    <header><h1>Metronome</h1><strong className="tempo">{settings.bpm} BPM</strong></header>
    <main>
      <label className="slider-label" htmlFor="tempo">Tempo <span>{settings.bpm} BPM</span></label>
      <input id="tempo" aria-label="Tempo" type="range" min="20" max="200" value={settings.bpm} onChange={event => update({ ...settings, bpm: Number(event.target.value) })} />
      <button className="secondary tap" onClick={() => {
        const now = performance.now()
        const bpm = tapTempo(previousTap.current, now)
        previousTap.current = now
        if (bpm !== null) update({ ...settings, bpm })
      }}>Tap tempo</button>
      {!playing && <section className="meter" aria-label="Meter and files">
        <label className="slider-label" htmlFor="beats">Beats per bar <span>{settings.beats}</span></label>
        <input id="beats" aria-label="Beats per bar" type="range" min="1" max="16" value={settings.beats} onChange={event => update({ ...settings, beats: Number(event.target.value) })} />
        <div className="actions">
          <button className="secondary" onClick={() => fileInput.current?.click()}>Load</button>
          <input ref={fileInput} className="visually-hidden" type="file" accept="application/json,.json" onChange={loadFile} aria-label="Load settings file" />
          <button className="secondary" onClick={() => { try { downloadSettings(settings); setMessage('Settings download started.') } catch (error) { setMessage(`Failed to save settings: ${errorText(error)}`) } }}>Save</button>
          <button className="secondary" onClick={() => setInfo(true)}>Info</button>
        </div>
      </section>}
      {playing && <div className="beat-display" aria-label={`Current beat ${beat?.beat ?? 1}`}>
        <span className={`indicator down ${beat?.down ? 'lit' : ''}`} aria-hidden="true" />
        <span aria-hidden="true">{beat?.beat ?? 1}</span>
        <span className={`indicator up ${beat?.up ? 'lit' : ''}`} aria-hidden="true" />
      </div>}
      {trackNames.map((name, track) => <section className="track" key={name} aria-labelledby={`track-${track}`}>
        <div className="track-heading">
          <label className="track-title"><input type="checkbox" checked={settings.trackEnabled[track]} onChange={event => changeTrack('trackEnabled', track, event.target.checked)} /><span id={`track-${track}`}>{name}</span></label>
          <select aria-label={`${name} sound`} value={settings.clickSounds[track]} disabled={!settings.trackEnabled[track]} onChange={event => changeTrack('clickSounds', track, Number(event.target.value))}>
            {soundNames[track].map((sound, index) => <option value={index} key={sound}>{sound}</option>)}
          </select>
        </div>
        <label className="slider-label" htmlFor={`volume-${track}`}>Volume <span>{Math.round(settings.volumes[track] * 100)}%</span></label>
        <input id={`volume-${track}`} aria-label={`${name} volume`} type="range" min="0" max="100" value={Math.round(settings.volumes[track] * 100)} disabled={!settings.trackEnabled[track]} onChange={event => changeTrack('volumes', track, Number(event.target.value) / 100)} />
        <div className="pattern" role="group" aria-label={`${name} pattern`}>
          {settings.pattern[track].map((checked, index) => <label key={index} className={`step ${index >= settings.beats ? 'outside-meter' : ''}`}>
            <input type="checkbox" checked={checked} disabled={!settings.trackEnabled[track]} aria-label={`${name}, beat ${index + 1}${index >= settings.beats ? ', outside current meter' : ''}`} onChange={event => {
              const pattern = settings.pattern.map(row => [...row])
              pattern[track][index] = event.target.checked
              update({ ...settings, pattern })
            }} /><span>{index + 1}</span>
          </label>)}
        </div>
      </section>)}
      {message && <p className="notice" role="status">{message}</p>}
      {loadingError && <p className="notice error" role="alert">Audio loading failed: {loadingError}. Reload to retry.</p>}
      {needRefresh && <div className="notice">An update is available. <button className="secondary" disabled={playing || starting} onClick={() => void updateServiceWorker(true)}>Update and reload</button></div>}
    </main>
    <div className="transport"><button className="start" disabled={!ready || starting} onClick={() => playing ? stop() : void start()}>{loadingError ? 'Audio loading failed' : !ready ? 'Loading audio…' : starting ? 'Starting…' : playing ? 'Stop' : 'Start'}</button></div>
    {info && <dialog ref={dialog} onClose={() => setInfo(false)} aria-labelledby="info-title">
      <h2 id="info-title">Metronome</h2><img src={`${import.meta.env.BASE_URL}artwork.png`} alt="" />
      <p>Web version {version}</p><p>Settings stay on this device. Export a backup before clearing site data. To transfer Android settings, export them there and load the JSON file here.</p>
      <p>Playback requires an awake, visible page. Browser interruptions may stop audio.</p>
      <form method="dialog"><button>Close</button></form>
    </dialog>}
  </div>
}

export default App
