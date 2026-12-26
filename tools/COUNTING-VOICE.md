# Counting voice

The bundled count_1.wav through count_16.wav were synthesized offline with
Piper 2023.11.14-2 and the en_US-ljspeech-high voice (US English, female).

Voice model and model card:
https://huggingface.co/rhasspy/piper-voices/tree/main/en/en_US/ljspeech/high

Male recordings male_count_1.wav through male_count_16.wav use the
en_US-john-medium voice (US English, male).
https://huggingface.co/rhasspy/piper-voices/tree/main/en/en_US/john/medium

The male model card lists LibriVox recordings as its public-domain dataset.
https://librivox.org

Generate each voice separately using the same synthesis settings below.
For male recordings, run tools/Prepare-CountingVoice.ps1 -OutputPrefix male_count;
the default prefix count produces the female recordings.

Female training dataset: LJ Speech, public domain.
https://keithito.com/LJ-Speech-Dataset/

Generator:
https://github.com/rhasspy/piper/releases/tag/2023.11.14-2

Input text: One. Two. Three. Four. Five. Six. Seven. Eight. Nine. Ten.
Eleven. Twelve. Thirteen. Fourteen. Fifteen. Sixteen.
Each word is synthesized separately into its own WAV.

Synthesis settings: length_scale 0.7, noise_scale 0.4, noise_w 0.5,
sentence_silence 0. Use --json-input with one object per line containing
text and output_file fields. Save the unprocessed recordings as
metronome-count-1.wav through metronome-count-16.wav in the system temp folder.

Run tools/Prepare-CountingVoice.ps1 to validate all 16 inputs, remove leading
and trailing silence, match levels and apply a 2 ms boundary fade.
Output: mono 16-bit PCM WAV at the model's sample rate, compatible with BeatAudio.

Only the generated recordings ship in the app. No synthesis model, generator,
network connection or speech service is required at runtime.
