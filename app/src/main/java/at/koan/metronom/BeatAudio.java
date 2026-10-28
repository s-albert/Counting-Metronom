package at.koan.metronom;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

/** Preloaded PCM recordings; no MIDI or speech synthesis dependency. */
final class BeatAudio {
    private final SoundPool pool;
    private final int click;
    private final int[] counts = new int[16];
    private int pending = 17, clickStream, voiceStream;
    private boolean failed;
    BeatAudio(Context context, Runnable ready) {
        pool = new SoundPool.Builder().setMaxStreams(2).setAudioAttributes(
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).build();
        pool.setOnLoadCompleteListener((p, id, status) -> {
            failed |= status != 0;
            if (--pending == 0 && !failed) ready.run();
        });
        click = pool.load(context, R.raw.click, 1);
        int[] resources = {R.raw.count_1,R.raw.count_2,R.raw.count_3,R.raw.count_4,
            R.raw.count_5,R.raw.count_6,R.raw.count_7,R.raw.count_8,R.raw.count_9,
            R.raw.count_10,R.raw.count_11,R.raw.count_12,R.raw.count_13,
            R.raw.count_14,R.raw.count_15,R.raw.count_16};
        for (int i=0;i<16;i++) counts[i]=pool.load(context,resources[i],1);
    }
    void beat(int index, boolean playClick, boolean speak) {
        // A new beat cuts off the previous count, preventing overlapping words at high BPM.
        stop();
        if (playClick) clickStream=pool.play(click,.8f,.8f,1,0,1);
        if (speak) voiceStream=pool.play(counts[index],1,1,1,0,1);
    }
    void stop() { pool.stop(clickStream); pool.stop(voiceStream); clickStream=voiceStream=0; }
    void release() { pool.release(); }
}
