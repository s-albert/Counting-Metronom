import { readFileSync } from 'node:fs'
import { runInNewContext } from 'node:vm'
import { describe, expect, it } from 'vitest'
import { defaultSettings } from '../domain/settings'

function harness(settings, providedSamples) {
  const events = []
  let Processor
  class Base {
    constructor() { this.port = { postMessage: event => events.push(event), onmessage: null } }
  }
  const scope = { AudioWorkletProcessor: Base, sampleRate: 1000, currentFrame: 0, registerProcessor: (_name, type) => { Processor = type } }
  runInNewContext(readFileSync(new URL('../../public/beat-worklet.js', import.meta.url), 'utf8'), scope)
  const samples = providedSamples ?? Array.from({ length: 35 }, () => new Float32Array([1]))
  const processor = new Processor({ processorOptions: { samples, settings } })
  return {
    events, processor,
    render(frames) {
      const output = new Float32Array(frames)
      processor.process([], [[output]])
      scope.currentFrame += frames
      return output
    },
    configure(next) { processor.port.onmessage({ data: { type: 'configure', settings: next } }) },
  }
}

describe('render-clock metronome', () => {
  it.each([20, 120, 200])('schedules accurate half-beats at %i BPM for a minute', bpm => {
    const settings = { ...defaultSettings(), bpm, beats: 16 }
    const h = harness(settings)
    h.render(60_000)
    const interval = 1000 * 30 / bpm
    expect(h.events.length).toBe(Math.ceil(60_000 / interval))
    h.events.forEach((event, index) => {
      expect(Math.abs(event.frame - index * interval)).toBeLessThan(1.01)
      expect(event.beat).toBe(Math.floor(index / 2) % 16 + 1)
    })
  })
  it('uses independent down and upbeat patterns and respects mute', () => {
    const settings = defaultSettings()
    settings.beats = 1
    settings.trackEnabled[0] = false
    settings.pattern[2][0] = false
    const h = harness(settings)
    const output = h.render(500)
    expect(output[0]).toBeCloseTo(0.4)
    expect(h.events[0]).toMatchObject({ beat: 1, down: true, up: false })
    expect(h.events[1]).toMatchObject({ beat: 1, down: false, up: false })
  })
  it('switches voice at the next downbeat and fades the previous count', () => {
    const settings = defaultSettings()
    settings.beats = 1
    settings.trackEnabled[1] = false
    settings.trackEnabled[2] = false
    const samples = Array.from({ length: 35 }, () => new Float32Array(1000))
    samples[3].fill(1)
    samples[19].fill(0.25)
    const h = harness(settings, samples)
    expect(h.render(1)[0]).toBeCloseTo(0.5)
    h.configure({ ...settings, clickSounds: [1, 0, 0] })
    const output = h.render(605)
    expect(output[599]).toBeCloseTo(0.625)
    expect(output[600]).toBeCloseTo(0.525)
    expect(output[604]).toBeCloseTo(0.125)
  })
  it('applies new tempo without resetting the next event and restarts from beat one', () => {
    const settings = defaultSettings()
    const h = harness(settings)
    h.render(301)
    h.configure({ ...settings, bpm: 200 })
    h.render(451)
    expect(h.events.map(event => event.frame)).toEqual([0, 300, 600, 750])
    const restarted = harness(settings)
    restarted.render(1)
    expect(restarted.events[0]).toMatchObject({ frame: 0, beat: 1 })
  })
})
