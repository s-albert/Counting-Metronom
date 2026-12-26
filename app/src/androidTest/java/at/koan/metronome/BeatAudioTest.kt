package at.koan.metronome

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Exercises the real packaged WAVs, JNI bridge and audio callback on a device. */
class BeatAudioTest {
    @Test
    fun femalePlaybackSurvivesBlockedUiAndRestarts() = checkPlayback(0)

    @Test
    fun malePlaybackSurvivesBlockedUiAndRestarts() = checkPlayback(1)

    private fun checkPlayback(voice: Int) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val loaded = CountDownLatch(1)
        var success = false
        lateinit var audio: BeatAudio
        instrumentation.runOnMainSync {
            audio = BeatAudio(instrumentation.targetContext) {
                success = it
                loaded.countDown()
            }
        }
        assertTrue("Audio loading timed out", loaded.await(30, TimeUnit.SECONDS))
        assertTrue("Packaged PCM recordings failed to load", success)
        try {
            instrumentation.runOnMainSync {
                audio.configure(120, 16, Array(3) { BooleanArray(16) { true } },
                    BooleanArray(3) { true }, FloatArray(3) { 0.05f }, intArrayOf(voice, 0, 0))
                assertTrue("Native stream did not start", audio.start())
                // No handler or UI work can schedule beats during this interval.
                SystemClock.sleep(1800)
                val state = audio.displayState()
                assertTrue("Audio clock stalled while UI was blocked: $state", state >= 0 && state shr 2 >= 1)
                // Switching the voice while running must preserve the audio clock.
                audio.configure(120, 16, Array(3) { BooleanArray(16) { true } },
                    BooleanArray(3) { true }, FloatArray(3) { 0.05f }, intArrayOf(1 - voice, 0, 0))
                SystemClock.sleep(600)
                assertTrue(audio.displayState() shr 2 > state shr 2)
                audio.stop()
                assertEquals(-1, audio.displayState())

                // A new start must reset the count and clear the old visual events.
                audio.configure(20, 1, Array(3) { BooleanArray(16) },
                    BooleanArray(3), FloatArray(3), IntArray(3))
                assertTrue(audio.start())
            }
            SystemClock.sleep(400)
            instrumentation.runOnMainSync {
                assertEquals("Restart did not clear the old beat/muted indicators", 0, audio.displayState())
                audio.stop()
                assertEquals(-1, audio.displayState())
            }
        } finally {
            instrumentation.runOnMainSync { audio.release() }
        }
    }
}
