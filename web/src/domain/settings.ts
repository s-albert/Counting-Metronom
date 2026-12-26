export type Settings = {
  bpm: number
  beats: number
  volumes: number[]
  clickSounds: number[]
  trackEnabled: boolean[]
  pattern: boolean[][]
}

export function defaultSettings(): Settings {
  return {
    bpm: 100, beats: 4,
    volumes: [1, 1, 1], clickSounds: [0, 0, 0], trackEnabled: [true, true, true],
    pattern: Array.from({ length: 3 }, () => Array.from({ length: 16 }, (_, i) => i < 4)),
  }
}

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value))

function number(value: unknown, name: string, integer = false): number {
  if (typeof value !== 'number' || !Number.isFinite(value) || (integer && !Number.isInteger(value))) {
    throw new Error(`${name} must be ${integer ? 'an integer' : 'a number'}`)
  }
  return value
}

function array(value: unknown, name: string): unknown[] {
  if (!Array.isArray(value)) throw new Error(`${name} must be an array`)
  return value
}

/** Validate the complete import before returning a new state. */
export function importSettings(value: unknown, current: Settings): Settings {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) throw new Error('Settings must be a JSON object')
  const source = value as Record<string, unknown>
  const result: Settings = {
    ...current, volumes: [...current.volumes], clickSounds: [...current.clickSounds],
    trackEnabled: [...current.trackEnabled], pattern: current.pattern.map(row => [...row]),
  }
  if ('bpm' in source) result.bpm = clamp(number(source.bpm, 'bpm', true), 20, 200)
  if ('beats' in source) result.beats = clamp(number(source.beats, 'beats', true), 1, 16)
  if ('volumes' in source) array(source.volumes, 'volumes').slice(0, 3).forEach((v, i) => { result.volumes[i] = clamp(number(v, `volumes[${i}]`), 0, 1) })
  if ('clickSounds' in source) array(source.clickSounds, 'clickSounds').slice(0, 3).forEach((v, i) => { result.clickSounds[i] = clamp(number(v, `clickSounds[${i}]`, true), 0, i === 0 ? 1 : 2) })
  if ('trackEnabled' in source) array(source.trackEnabled, 'trackEnabled').slice(0, 3).forEach((v, i) => {
    if (typeof v !== 'boolean') throw new Error(`trackEnabled[${i}] must be a boolean`)
    result.trackEnabled[i] = v
  })
  if ('pattern' in source) array(source.pattern, 'pattern').slice(0, 3).forEach((row, i) => {
    array(row, `pattern[${i}]`).slice(0, 16).forEach((v, j) => {
      if (typeof v !== 'boolean') throw new Error(`pattern[${i}][${j}] must be a boolean`)
      result.pattern[i][j] = v
    })
  })
  return result
}

export function tapTempo(previous: number | null, now: number): number | null {
  if (previous === null) return null
  const delta = now - previous
  return delta >= 200 && delta <= 3000 ? clamp(Math.floor(60000 / delta), 20, 200) : null
}
