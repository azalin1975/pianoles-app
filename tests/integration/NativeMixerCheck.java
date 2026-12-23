package nl.pianoles.nativepreview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Exercise the production PCM renderer with no device, speaker or Android framework. */
final class NativeMixerCheck {
    /** Check 30 minutes at 120 BPM and verify a guided hold does not repeat the click. */
    public static void main(String[] args) {
        List<ScoreBeat> beats = new ArrayList<>();
        float[] block = new float[ScoreMixer.BLOCK];
        for (int i = 0; i < 3600; i++) {
            beats.add(new ScoreBeat(i * .5, (i + 1) * .5, i % 4 + 1, 4, i % 4 == 0));
        }
        ScoreMixer mixer = new ScoreMixer(Collections.emptyList(), Collections.emptySet(), beats, 0, 1);
        for (int i = 0; i < 180000; i++) {
            mixer.render(block, mixer.frame(1800), 0, 0, 1);
            boolean audible = false;
            for (float sample : block) audible |= sample != 0;
            if (audible != (i % 50 < 3)) throw new AssertionError("Unexpected click block " + i);
        }
        ScoreNote note = new ScoreNote(.5, .2, 60);
        ScoreMixer guided = new ScoreMixer(Collections.singletonList(note), Collections.emptySet(), beats, 0, 2);
        for (int i = 0; i < 25; i++) guided.render(block, guided.frame(.5), 0, 1, 1);
        for (int i = 0; i < 100; i++) {
            if (guided.render(block, guided.frame(.5), 0, 1, 1) != 0) throw new AssertionError("Gate advanced");
            if (i == 0 && block[1] == 0) throw new AssertionError("Missing target click");
            if (i >= 3) {
                for (float sample : block) if (sample != 0) throw new AssertionError("Sound during hold");
            }
        }
        guided.render(block, guided.frame(1), 0, 1, 0);
        if (block[20] == 0) throw new AssertionError("Missing accompaniment after release");
    }
}
