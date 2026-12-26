import { describe, expect, it } from 'vitest'
import { defaultSettings, importSettings, tapTempo } from './settings'

describe('Android settings compatibility', () => {
  it('round trips the full settings and preserves hidden steps', () => {
    const settings = defaultSettings()
    settings.beats = 1
    settings.pattern[2][15] = true
    expect(importSettings(JSON.parse(JSON.stringify(settings)), defaultSettings())).toEqual(settings)
  })
  it('merges partial arrays and clamps the supported fields', () => {
    const result = importSettings({ bpm: 999, beats: -1, volumes: [-1, 2], clickSounds: [5, -1, 7], pattern: [[false]], trackEnabled: [false] }, defaultSettings())
    expect(result.bpm).toBe(200)
    expect(result.beats).toBe(1)
    expect(result.volumes).toEqual([0, 1, 1])
    expect(result.clickSounds).toEqual([1, 0, 2])
    expect(result.trackEnabled).toEqual([false, true, true])
    expect(result.pattern[0].slice(0, 5)).toEqual([false, true, true, true, false])
  })
  it('ignores extra tracks and steps but rejects invalid included values atomically', () => {
    const original = defaultSettings()
    expect(importSettings({ pattern: [Array(16).fill(true).concat('ignored'), [], [], 'ignored'] }, original).pattern[0]).toEqual(Array(16).fill(true))
    expect(() => importSettings({ bpm: 120, pattern: [['bad']] }, original)).toThrow()
    expect(original.bpm).toBe(100)
  })
})

describe('tap tempo', () => {
  it('accepts 200–3000ms, clamps to 20–200 and truncates', () => {
    expect(tapTempo(null, 1000)).toBeNull()
    expect(tapTempo(0, 199)).toBeNull()
    expect(tapTempo(0, 200)).toBe(200)
    expect(tapTempo(0, 501)).toBe(119)
    expect(tapTempo(0, 3000)).toBe(20)
    expect(tapTempo(0, 3001)).toBeNull()
  })
})
