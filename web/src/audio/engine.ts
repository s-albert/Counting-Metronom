import type { Settings } from '../domain/settings'

export type BeatEvent = { frame: number; beat: number; down: boolean; up: boolean }
const samples = [
  'click', 'wood', 'mokugyo',
  ...Array.from({ length: 16 }, (_, i) => `count_${i + 1}`),
  ...Array.from({ length: 16 }, (_, i) => `male_count_${i + 1}`),
]

export class AudioEngine {
  private node: AudioWorkletNode | null = null
  private events: BeatEvent[] = []
  private generation = 0
  private onInterrupt: () => void = () => {}

  private context: AudioContext
  private pcm: Float32Array[]

  private constructor(context: AudioContext, pcm: Float32Array[]) {
    this.context = context
    this.pcm = pcm
    context.addEventListener('statechange', () => {
      if (this.node && context.state !== 'running') {
        this.stop()
        this.onInterrupt()
      }
    })
  }

  static async prepare(): Promise<AudioEngine> {
    const AudioContextClass = window.AudioContext
    if (!AudioContextClass) throw new Error('Web Audio is not supported by this browser')
    const context = new AudioContextClass()
    try {
      if (!context.audioWorklet) throw new Error('AudioWorklet requires a supported browser and HTTPS')
      const base = import.meta.env.BASE_URL
      const [, ...buffers] = await Promise.all([
        context.audioWorklet.addModule(`${base}beat-worklet.js`),
        ...samples.map(async name => {
          const response = await fetch(`${base}audio/${name}.wav`)
          if (!response.ok) throw new Error(`Could not load ${name}.wav`)
          return context.decodeAudioData(await response.arrayBuffer())
        }),
      ])
      const pcm = buffers.map(buffer => {
        const data = new Float32Array(buffer.length)
        for (let channel = 0; channel < buffer.numberOfChannels; channel++) {
          const source = buffer.getChannelData(channel)
          for (let i = 0; i < data.length; i++) data[i] += source[i] / buffer.numberOfChannels
        }
        return data
      })
      return new AudioEngine(context, pcm)
    } catch (error) {
      await context.close()
      throw error
    }
  }

  async start(settings: Settings, onInterrupt: () => void): Promise<boolean> {
    const generation = ++this.generation
    this.onInterrupt = onInterrupt
    // resume() must be invoked synchronously in the user gesture.
    const resumed = this.context.resume()
    await resumed
    if (generation !== this.generation) return false
    if (this.context.state !== 'running') throw new Error('Audio output could not start')
    const node = new AudioWorkletNode(this.context, 'beat-processor', {
      numberOfInputs: 0, numberOfOutputs: 1, outputChannelCount: [1],
      processorOptions: { samples: this.pcm, settings },
    })
    this.events = []
    node.port.onmessage = (event: MessageEvent<BeatEvent>) => this.events.push(event.data)
    node.onprocessorerror = () => { this.stop(); onInterrupt() }
    this.node = node
    node.connect(this.context.destination)
    return true
  }

  configure(settings: Settings): void {
    this.node?.port.postMessage({ type: 'configure', settings })
  }

  display(): BeatEvent | null {
    let position = this.context.currentTime - this.context.baseLatency
    if (typeof this.context.getOutputTimestamp === 'function') {
      const timestamp = this.context.getOutputTimestamp()
      if (timestamp.contextTime !== undefined && timestamp.performanceTime !== undefined && timestamp.contextTime > 0) {
        position = timestamp.contextTime + (performance.now() - timestamp.performanceTime) / 1000
      }
    }
    let last: BeatEvent | null = null
    while (this.events.length && this.events[0].frame / this.context.sampleRate <= position) last = this.events.shift()!
    return last
  }

  stop(suspend = true): void {
    this.generation++
    if (this.node) {
      this.node.port.onmessage = null
      this.node.onprocessorerror = null
      this.node.disconnect()
      this.node = null
    }
    this.events = []
    if (suspend && this.context.state === 'running') {
      void this.context.suspend().catch(error => console.error('Could not suspend audio:', error))
    }
  }

  async close(): Promise<void> {
    this.stop(false)
    if (this.context.state !== 'closed') await this.context.close()
  }
}
