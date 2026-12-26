import { afterEach, describe, expect, it, vi } from 'vitest'
import { defaultSettings } from '../domain/settings'
import { loadSettings, saveSettings } from './storage'

afterEach(() => vi.unstubAllGlobals())

describe('local settings', () => {
  it('round trips a versioned record', () => {
    let value: string | null = null
    vi.stubGlobal('localStorage', { getItem: () => value, setItem: (_key: string, next: string) => { value = next } })
    const settings = defaultSettings()
    settings.pattern[1][15] = true
    saveSettings(settings)
    expect(loadSettings()).toEqual(settings)
  })
  it('surfaces storage failures', () => {
    vi.stubGlobal('localStorage', { getItem: () => { throw new Error('denied') }, setItem: () => { throw new Error('full') } })
    expect(() => loadSettings()).toThrow('denied')
    expect(() => saveSettings(defaultSettings())).toThrow('full')
  })
})
