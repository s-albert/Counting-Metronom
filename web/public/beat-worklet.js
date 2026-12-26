class BeatProcessor extends AudioWorkletProcessor {
  constructor(options) {
    super()
    this.samples = options.processorOptions.samples
    this.config = options.processorOptions.settings
    this.voices = Array.from({ length: 32 }, () => ({ sample: -1, pos: 0, gain: 0, fade: -1 }))
    this.fadeFrames = Math.max(1, Math.floor(sampleRate / 200))
    this.step = 0
    this.nextFrame = null
    this.port.onmessage = event => {
      if (event.data.type === 'configure') this.config = event.data.settings
    }
  }

  play(sample, gain) {
    if (gain <= 0) return
    for (const voice of this.voices) {
      if (voice.sample < 0) {
        voice.sample = sample
        voice.pos = 0
        voice.gain = gain
        voice.fade = -1
        return
      }
    }
  }

  beat(frame) {
    const config = this.config
    const count = config.beats
    this.step %= count * 2
    const beat = Math.floor(this.step / 2)
    const down = this.step % 2 === 0
    const track = down ? 1 : 2
    const clickGain = 0.8 * config.volumes[track]
    const click = config.trackEnabled[track] && config.pattern[track][beat] && clickGain > 0
    if (down) {
      for (const voice of this.voices) {
        if (voice.sample >= 3 && voice.fade < 0) voice.fade = this.fadeFrames
      }
      if (config.trackEnabled[0] && config.pattern[0][beat]) {
        this.play(3 + beat + 16 * config.clickSounds[0], config.volumes[0])
      }
    }
    if (click) this.play(config.clickSounds[track], clickGain)
    this.port.postMessage({ frame, beat: beat + 1, down: Boolean(click && down), up: Boolean(click && !down) })
    this.step = (this.step + 1) % (count * 2)
    this.nextFrame += sampleRate * 30 / config.bpm
  }

  process(_inputs, outputs) {
    const output = outputs[0][0]
    if (this.nextFrame === null) this.nextFrame = currentFrame
    for (let i = 0; i < output.length; i++) {
      const frame = currentFrame + i
      if (frame >= this.nextFrame) this.beat(frame)
      let mix = 0
      for (const voice of this.voices) {
        if (voice.sample < 0) continue
        const pcm = this.samples[voice.sample]
        if (voice.pos >= pcm.length || voice.fade === 0) {
          voice.sample = -1
          continue
        }
        const envelope = voice.fade < 0 ? 1 : voice.fade / this.fadeFrames
        mix += pcm[voice.pos++] * voice.gain * envelope
        if (voice.fade > 0) voice.fade--
      }
      mix *= 0.5
      const magnitude = Math.abs(mix)
      output[i] = magnitude <= 0.9 ? mix : Math.sign(mix) * (0.9 + 0.1 * (1 - Math.exp(-(magnitude - 0.9) * 10)))
    }
    return true
  }
}
registerProcessor('beat-processor', BeatProcessor)
