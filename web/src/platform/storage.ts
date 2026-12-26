import { defaultSettings, importSettings, type Settings } from '../domain/settings'

const KEY = 'counting-metronome:settings'
const LEGACY_KEY = 'counting-metronom:settings'

export function loadSettings(): Settings {
  let raw = localStorage.getItem(KEY)
  const legacyRaw = raw === null ? localStorage.getItem(LEGACY_KEY) : null
  if (raw === null) raw = legacyRaw
  if (raw === null) return defaultSettings()
  const record: unknown = JSON.parse(raw)
  if (typeof record !== 'object' || record === null || !('version' in record) || record.version !== 1 || !('settings' in record)) {
    throw new Error('Unsupported saved settings format')
  }
  const settings = importSettings(record.settings, defaultSettings())
  if (legacyRaw !== null) {
    localStorage.setItem(KEY, raw)
    localStorage.removeItem(LEGACY_KEY)
  }
  return settings
}

export function saveSettings(settings: Settings): void {
  localStorage.setItem(KEY, JSON.stringify({ version: 1, settings }))
  localStorage.removeItem(LEGACY_KEY)
}

export function downloadSettings(settings: Settings): void {
  const url = URL.createObjectURL(new Blob([JSON.stringify(settings, null, 2)], { type: 'application/json' }))
  const link = document.createElement('a')
  link.href = url
  link.download = 'metronome_settings.json'
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 60_000)
}
