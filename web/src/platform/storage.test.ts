import { afterEach, describe, expect, it, vi } from 'vitest'
import { defaultSettings } from '../domain/settings'
import { loadSettings, saveSettings } from './storage'

afterEach(() => vi.unstubAllGlobals())

describe('local settings', () => {
  it('round trips a versioned record', () => {
    let value: string | null = null
    vi.stubGlobal('localStorage', { getItem: () => value, setItem: (_key: string, next: string) => { value = next }, removeItem: () => {} })
    const settings = defaultSettings()
    settings.pattern[1][15] = true
    saveSettings(settings)
    expect(loadSettings()).toEqual(settings)
  })
  it('migrates settings saved under the previous key', () => {
    const settings = defaultSettings()
    const oldValue = JSON.stringify({ version: 1, settings })
    const values = new Map([['counting-metronom:settings', oldValue]])
    vi.stubGlobal('localStorage', {
      getItem: (key: string) => values.get(key) ?? null,
      setItem: (key: string, value: string) => { values.set(key, value) },
      removeItem: (key: string) => { values.delete(key) },
    })

    expect(loadSettings()).toEqual(settings)
    expect(values.get('counting-metronome:settings')).toBe(oldValue)
    expect(values.has('counting-metronom:settings')).toBe(false)
  })

  it('surfaces storage failures', () => {
    vi.stubGlobal('localStorage', { getItem: () => { throw new Error('denied') }, setItem: () => { throw new Error('full') }, removeItem: () => {} })
    expect(() => loadSettings()).toThrow('denied')
    expect(() => saveSettings(defaultSettings())).toThrow('full')
  })
})
