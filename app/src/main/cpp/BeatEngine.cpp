#include <jni.h>
#include <oboe/Oboe.h>
#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <memory>
#include <vector>

namespace {
struct Sample {
    std::vector<float> original, pcm;
    int rate = 48000;
};
struct Voice {
    int sample = -1;
    size_t position = 0;
    float gain = 0;
    int fade = -1;
};
class Engine : public oboe::AudioStreamDataCallback {
public:
    std::array<Sample, 35> samples;
    std::shared_ptr<oboe::AudioStream> stream;
    std::atomic<int> bpm{100}, beats{4};
    std::array<std::atomic<int>, 3> masks{}, sounds{};
    std::array<std::atomic<float>, 3> volumes{};
    // Each slot atomically publishes both the frame and visual state.
    std::array<std::atomic<uint64_t>, 256> events{};
    std::atomic<int64_t> rendered{0};
    std::array<Voice, 32> voices{};
    int step = 0, eventIndex = 0, fadeFrames = 240;
    int64_t frame = 0;
    double nextBeat = 0;

    void stop() {
        if (stream) {
            stream->requestStop();
            stream->close(); // Waits for callbacks before buffers are reset or freed.
            stream.reset();
        }
    }
    ~Engine() { stop(); }

    // Runs once on the sample-loader thread, never on the UI or audio thread.
    void prepare() {
        constexpr int rate = 48000;
        // Resample only before starting the stream. Windowed sinc limits aliasing;
        // the audio callback only reads these buffers.
        constexpr double pi = 3.14159265358979323846;
        for (auto &sample : samples) {
            if (sample.rate == rate) {
                sample.pcm = sample.original;
                continue;
            }
            const double ratio = static_cast<double>(sample.rate) / rate;
            const double cutoff = std::min(1.0, 1.0 / ratio);
            sample.pcm.resize(static_cast<size_t>(std::ceil(sample.original.size() / ratio)));
            for (size_t i = 0; i < sample.pcm.size(); ++i) {
                const double source = i * ratio;
                const int center = static_cast<int>(source);
                double value = 0, weight = 0;
                for (int j = center - 16; j <= center + 16; ++j) {
                    const double distance = source - j;
                    if (std::abs(distance) > 16) continue;
                    const double x = pi * distance * cutoff;
                    const double w = cutoff * (std::abs(x) < 1e-9 ? 1.0 : std::sin(x) / x)
                        * (0.5 + 0.5 * std::cos(pi * distance / 16));
                    if (j >= 0 && static_cast<size_t>(j) < sample.original.size())
                        value += sample.original[j] * w;
                    weight += w;
                }
                sample.pcm[i] = static_cast<float>(weight == 0 ? 0 : value / weight);
            }
        }
    }

    bool start() {
        stop();
        oboe::AudioStreamBuilder builder;
        builder.setDirection(oboe::Direction::Output)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(1)
            ->setSampleRate(48000)
            ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(oboe::SharingMode::Exclusive)
            ->setUsage(oboe::Usage::Game)
            ->setContentType(oboe::ContentType::Music)
            ->setDataCallback(this);
        auto result = builder.openStream(stream);
        if (result != oboe::Result::OK) {
            builder.setSharingMode(oboe::SharingMode::Shared);
            result = builder.openStream(stream);
        }
        if (result != oboe::Result::OK) return false;
        const int rate = stream->getSampleRate();
        fadeFrames = std::max(1, rate / 200); // 5 ms voice release.
        for (auto &voice : voices) voice = Voice{};
        for (auto &event : events) event.store(0);
        frame = 0;
        nextBeat = 0;
        step = eventIndex = 0;
        rendered.store(0);
        stream->setBufferSizeInFrames(stream->getFramesPerBurst() * 2);
        if (stream->requestStart() != oboe::Result::OK) {
            stop();
            return false;
        }
        return true;
    }

    void play(int sample, float gain) {
        if (gain <= 0) return;
        for (auto &voice : voices) {
            if (voice.sample < 0) {
                voice = Voice{sample, 0, gain, -1};
                return;
            }
        }
        // Fixed voice pool: never allocate or block in the real-time callback.
    }

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream *audio, void *data, int32_t frames) override {
        auto *out = static_cast<float *>(data);
        for (int i = 0; i < frames; ++i, ++frame) {
            if (static_cast<double>(frame) >= nextBeat) {
                const int count = std::clamp(beats.load(), 1, 16);
                step %= count * 2;
                const int beat = step / 2;
                const bool down = (step % 2) == 0;
                const int track = down ? 1 : 2;
                const float clickGain = 0.8f * volumes[track].load();
                const bool click = (masks[track].load() & (1 << beat)) != 0 && clickGain > 0;
                if (down) {
                    for (auto &voice : voices)
                        if (voice.sample >= 3 && voice.fade < 0) voice.fade = fadeFrames;
                    if (masks[0].load() & (1 << beat))
                        play(beat + 3 + 16 * std::clamp(sounds[0].load(), 0, 1), volumes[0].load());
                }
                if (click)
                    play(std::clamp(sounds[track].load(), 0, 2), clickGain);
                const int state = (beat << 2) | (click ? (down ? 1 : 2) : 0);
                // +1 reserves zero for an empty slot.
                events[eventIndex++ % events.size()].store(
                    ((static_cast<uint64_t>(frame) + 1) << 8) | state,
                    std::memory_order_release);
                step = (step + 1) % (count * 2);
                nextBeat += audio->getSampleRate() * 30.0 / std::clamp(bpm.load(), 20, 200);
            }
            float mix = 0;
            for (auto &voice : voices) {
                if (voice.sample < 0) continue;
                const auto &pcm = samples[voice.sample].pcm;
                if (voice.position >= pcm.size() || voice.fade == 0) {
                    voice.sample = -1;
                    continue;
                }
                const float envelope = voice.fade < 0 ? 1.f : static_cast<float>(voice.fade) / fadeFrames;
                mix += pcm[voice.position++] * voice.gain * envelope;
                if (voice.fade > 0) --voice.fade;
            }
            // Fixed headroom for simultaneous voice and clicks; soft limit rare peaks.
            mix *= 0.5f;
            const float magnitude = std::abs(mix);
            out[i] = magnitude <= 0.9f ? mix :
                std::copysign(0.9f + 0.1f * (1.f - std::exp(-(magnitude - 0.9f) * 10.f)), mix);
        }
        rendered.store(frame, std::memory_order_release);
        return oboe::DataCallbackResult::Continue;
    }

    int display() {
        if (!stream) return -1;
        if (stream->getState() == oboe::StreamState::Disconnected) return -2;
        int64_t position = 0, time = 0;
        const auto result = stream->getTimestamp(CLOCK_MONOTONIC, &position, &time);
        if (result != oboe::Result::OK) {
            // Older backends may not expose timestamps. Use a buffer-depth estimate.
            position = std::max<int64_t>(0, rendered.load() - stream->getBufferSizeInFrames());
        }
        uint64_t newest = 0;
        int64_t newestFrame = 0;
        for (auto &event : events) {
            const auto packed = event.load(std::memory_order_acquire);
            if (packed) {
                const int64_t eventFrame = static_cast<int64_t>((packed >> 8) - 1);
                if (eventFrame <= position && packed > newest) {
                    newest = packed;
                    newestFrame = eventFrame;
                }
            }
        }
        if (!newest) return -1;
        int state = static_cast<int>(newest & 255);
        const int64_t pulseFrames = static_cast<int64_t>(stream->getSampleRate() * 0.15);
        if (position - newestFrame > pulseFrames) {
            state &= ~3;
        }
        return state;
    }
};
Engine *engine(jlong handle) { return reinterpret_cast<Engine *>(handle); }
}
extern "C" {
JNIEXPORT jlong JNICALL Java_at_koan_metronome_BeatAudio_nativeCreate(JNIEnv *, jobject) {
    return reinterpret_cast<jlong>(new Engine());
}
JNIEXPORT void JNICALL Java_at_koan_metronome_BeatAudio_nativeLoad(
    JNIEnv *env, jobject, jlong handle, jint index, jfloatArray pcm, jint rate) {
    if (index < 0 || index >= 35 || rate <= 0) return;
    auto &sample = engine(handle)->samples[index];
    sample.rate = rate;
    sample.original.resize(env->GetArrayLength(pcm));
    env->GetFloatArrayRegion(pcm, 0, static_cast<jsize>(sample.original.size()), sample.original.data());

}
JNIEXPORT void JNICALL Java_at_koan_metronome_BeatAudio_nativePrepare(JNIEnv *, jobject, jlong handle) {
    engine(handle)->prepare();
}
JNIEXPORT void JNICALL Java_at_koan_metronome_BeatAudio_nativeConfigure(
    JNIEnv *env, jobject, jlong handle, jint bpm, jint beats,
    jintArray masks, jfloatArray volumes, jintArray sounds) {
    auto *e = engine(handle);
    jint m[3], s[3];
    jfloat v[3];
    env->GetIntArrayRegion(masks, 0, 3, m);
    env->GetIntArrayRegion(sounds, 0, 3, s);
    env->GetFloatArrayRegion(volumes, 0, 3, v);
    e->bpm.store(bpm);
    e->beats.store(beats);
    for (int i = 0; i < 3; ++i) {
        e->masks[i].store(m[i]);
        e->sounds[i].store(s[i]);
        e->volumes[i].store(v[i]);
    }
}
JNIEXPORT jboolean JNICALL Java_at_koan_metronome_BeatAudio_nativeStart(JNIEnv *, jobject, jlong handle) {
    return engine(handle)->start();
}
JNIEXPORT void JNICALL Java_at_koan_metronome_BeatAudio_nativeStop(JNIEnv *, jobject, jlong handle) {
    engine(handle)->stop();
}
JNIEXPORT jint JNICALL Java_at_koan_metronome_BeatAudio_nativeDisplay(JNIEnv *, jobject, jlong handle) {
    return engine(handle)->display();
}
JNIEXPORT void JNICALL Java_at_koan_metronome_BeatAudio_nativeDestroy(JNIEnv *, jobject, jlong handle) {
    delete engine(handle);
}
}
