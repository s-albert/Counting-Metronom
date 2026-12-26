package at.koan.metronome

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors

/** PCM is decoded once off the UI thread; the native callback owns all beat timing. */
internal class BeatAudio(context: Context, ready: (Boolean) -> Unit) {
    private var handle = 0L
    private var released = false
    private val main = Handler(Looper.getMainLooper())

    init {
        val resources = context.resources
        val loader = Executors.newSingleThreadExecutor()
        loader.execute {
            var engine = 0L
            try {
                engine = nativeCreate()
                val ids = intArrayOf(
                    R.raw.click, R.raw.wood, R.raw.mokugyo,
                    R.raw.count_1, R.raw.count_2, R.raw.count_3, R.raw.count_4,
                    R.raw.count_5, R.raw.count_6, R.raw.count_7, R.raw.count_8,
                    R.raw.count_9, R.raw.count_10, R.raw.count_11, R.raw.count_12,
                    R.raw.count_13, R.raw.count_14, R.raw.count_15, R.raw.count_16,
                    R.raw.male_count_1, R.raw.male_count_2, R.raw.male_count_3, R.raw.male_count_4,
                    R.raw.male_count_5, R.raw.male_count_6, R.raw.male_count_7, R.raw.male_count_8,
                    R.raw.male_count_9, R.raw.male_count_10, R.raw.male_count_11, R.raw.male_count_12,
                    R.raw.male_count_13, R.raw.male_count_14, R.raw.male_count_15, R.raw.male_count_16
                )
                ids.forEachIndexed { index, id ->
                    val bytes = resources.openRawResource(id).use { it.readBytes() }
                    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                    require(bytes.size >= 12 && buffer.getInt(0) == 0x46464952 &&
                        buffer.getInt(8) == 0x45564157) { "Invalid WAV" }
                    var offset = 12
                    var channels = 0
                    var rate = 0
                    var dataOffset = 0
                    var dataSize = 0
                    while (offset + 8 <= bytes.size) {
                        val tag = buffer.getInt(offset)
                        val size = buffer.getInt(offset + 4)
                        require(size >= 0 && size <= bytes.size - offset - 8)
                        if (tag == 0x20746d66) {
                            require(size >= 16 && buffer.getShort(offset + 8).toInt() == 1 &&
                                buffer.getShort(offset + 22).toInt() == 16) { "Expected 16-bit PCM" }
                            channels = buffer.getShort(offset + 10).toInt()
                            rate = buffer.getInt(offset + 12)
                        } else if (tag == 0x61746164) {
                            dataOffset = offset + 8
                            dataSize = size
                        }
                        offset += 8 + size + (size and 1)
                    }
                    require(channels in 1..2 && rate > 0 && dataSize > 0)
                    val samples = FloatArray(dataSize / (2 * channels)) { frame ->
                        var sum = 0f
                        for (channel in 0 until channels) {
                            sum += buffer.getShort(dataOffset + (frame * channels + channel) * 2) / 32768f
                        }
                        sum / channels
                    }
                    nativeLoad(engine, index, samples, rate)
                }
                nativePrepare(engine)
            } catch (_: Exception) {
                if (engine != 0L) nativeDestroy(engine)
                engine = 0L
            }
            val loaded = engine
            main.post {
                if (released) {
                    if (loaded != 0L) nativeDestroy(loaded)
                } else {
                    handle = loaded
                    ready(handle != 0L)
                }
            }
            loader.shutdown()
        }
    }

    fun configure(bpm: Int, beats: Int, pattern: Array<BooleanArray>,
                  enabled: BooleanArray, volumes: FloatArray, sounds: IntArray) {
        if (handle == 0L) return
        val masks = IntArray(3) { track ->
            if (!enabled[track]) 0 else (0 until beats).fold(0) { mask, beat ->
                if (pattern[track][beat]) mask or (1 shl beat) else mask
            }
        }
        nativeConfigure(handle, bpm, beats, masks, volumes, sounds)
    }

    fun start(): Boolean = handle != 0L && nativeStart(handle)
    // Packed state: beat index in bits 2+, downbeat in bit 0, upbeat in bit 1.
    fun displayState(): Int = if (handle == 0L) -1 else nativeDisplay(handle)
    fun stop() { if (handle != 0L) nativeStop(handle) }
    fun release() {
        released = true
        if (handle != 0L) nativeDestroy(handle)
        handle = 0L
    }

    private external fun nativeCreate(): Long
    private external fun nativePrepare(handle: Long)
    private external fun nativeLoad(handle: Long, index: Int, samples: FloatArray, rate: Int)
    private external fun nativeConfigure(handle: Long, bpm: Int, beats: Int, masks: IntArray,
                                         volumes: FloatArray, sounds: IntArray)
    private external fun nativeStart(handle: Long): Boolean
    private external fun nativeStop(handle: Long)
    private external fun nativeDisplay(handle: Long): Int
    private external fun nativeDestroy(handle: Long)

    companion object {
        init { System.loadLibrary("metronome") }
    }
}
