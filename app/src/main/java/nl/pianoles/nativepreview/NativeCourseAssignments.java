package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Rect;
import android.media.MediaPlayer;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;

import nl.pianoles.Translations;

/** Shows the questions and keyboard assignments of a lesson step, alone or as a series. */
final class NativeCourseAssignments {
    private static final int TEXT_SIZE_SP = 16;
    private static final int COUNTER_SIZE_SP = 14;

    private final Context context;
    private final NativeIntroElements elements;
    private final NativeCourseAudio notes = new NativeCourseAudio();
    private MediaPlayer recording;

    /**
     * Bind the assignments to the course window.
     * @param context owner of the views and offline recordings
     * @param elements shared course texts, pictures and actions
     */
    NativeCourseAssignments(Context context, NativeIntroElements elements) {
        this.context = context;
        this.elements = elements;
    }

    /**
     * Show a single question, or the series of questions or keyboard assignments in this step.
     * @param parent lesson body
     * @param step instruction with an interaction
     * @param onComplete enables the next lesson step
     */
    void show(LinearLayout parent, JSONObject step, Runnable onComplete) {
        if (step.has("rounds")) {
            new Rounds(parent, step, onComplete).show();
        } else {
            addQuestion(parent, step, clean -> onComplete.run());
        }
    }

    /** Release the example when changing questions, leaving the course, or starting practice. */
    void stop() {
        notes.stop();
        if (recording != null) recording.release();
        recording = null;
    }

    /**
     * Add a question, optional comparison audio and answer feedback.
     * @param parent target column
     * @param question shared question data
     * @param onCorrect reports the correct answer and whether it was the first choice
     */
    private void addQuestion(LinearLayout parent, JSONObject question, Consumer<Boolean> onCorrect) {
        JSONArray samples = question.optJSONArray("examples");
        JSONArray choices = question.optJSONArray("choices");
        TextView feedback = feedback();
        boolean[] clean = {true};
        boolean[] answered = {false};
        if (samples != null) {
            for (int index = 0; index < samples.length(); index++) {
                Object sample = samples.opt(index);
                elements.addButton(parent, exampleLabel(index, samples.length()), false, () -> playExample(sample));
            }
        }
        for (int option = 0; option < choices.length(); option++) {
            boolean correct = option == question.optInt("correct");
            elements.addButton(parent, choices.optString(option), false, () -> {
                if (answered[0]) return;
                if (question.has("rounds")) answered[0] = correct;
                feedback.setText(Translations.text(
                        correct ? "intro_answer_right" : question.optString("retry", "intro_answer_retry")));
                if (correct) onCorrect.accept(clean[0]);
                else clean[0] = false;
            });
        }
        elements.add(parent, feedback);
    }

    /**
     * Name the listening button after its position in a comparison.
     * @param index zero-based example
     * @param count number of examples in this question
     * @return localized button title key
     */
    private static String exampleLabel(int index, int count) {
        if (count == 1) return "course_listen";
        return index == 0 ? "intro_audio_a" : "intro_audio_b";
    }

    /**
     * Add a keyboard assignment with an optional melody to listen to.
     * @param parent target column
     * @param task shared assignment data
     * @param onSolved reports whether the assignment was solved without a mistake
     */
    private void addKeys(LinearLayout parent, JSONObject task, Consumer<Boolean> onSolved) {
        TextView feedback = feedback();
        JSONArray melody = task.optJSONArray("listen");
        if (melody != null) elements.addButton(parent, "course_listen", false, () -> playExample(melody));
        elements.add(parent, new NativeCourseKeys(context, task, feedback, notes, onSolved).create());
        elements.add(parent, feedback);
    }

    /** @return an empty line that announces each response */
    private TextView feedback() {
        TextView feedback = LessonStyle.label(context, "", TEXT_SIZE_SP, NativeIntroElements.INK, false);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        return feedback;
    }

    /**
     * Play an example that is written as notes or stored as an offline WAV recording.
     * @param sample note rows, or the basename of the bundled audio file
     */
    private void playExample(Object sample) {
        stop();
        if (sample instanceof JSONArray) {
            notes.play((JSONArray) sample);
            return;
        }
        try (AssetFileDescriptor asset = context.getAssets().openFd("intro/" + sample + ".wav")) {
            recording = new MediaPlayer();
            recording.setDataSource(asset.getFileDescriptor(), asset.getStartOffset(), asset.getLength());
            recording.setOnPreparedListener(MediaPlayer::start);
            recording.prepareAsync();
        } catch (IOException | IllegalStateException error) {
            stop();
        }
    }

    /**
     * Guides the learner through a series. The first pass follows the authored order unless
     * the step asks for a shuffle. Later passes are always shuffled.
     */
    private final class Rounds {
        private final LinearLayout area = elements.column();
        private final JSONObject step;
        private final Runnable onComplete;
        private final List<JSONObject> order = new ArrayList<>();
        private int position;
        private int firstTime;

        /**
         * Prepare the assignments of one lesson step.
         * @param parent lesson body
         * @param step instruction with its rounds and shared settings
         * @param onComplete enables the next lesson step after every assignment
         */
        Rounds(LinearLayout parent, JSONObject step, Runnable onComplete) {
            JSONArray rounds = step.optJSONArray("rounds");
            this.step = step;
            this.onComplete = onComplete;
            for (int index = 0; index < rounds.length(); index++) order.add(rounds.optJSONObject(index));
            if (step.optBoolean("shuffle")) Collections.shuffle(order);
            elements.add(parent, area);
        }

        /** Replace the previous assignment with the current one. */
        void show() {
            JSONObject round = order.get(position);
            JSONObject task = combine(round);
            String counter = Translations.text("course_round", position + 1, order.size());
            stop();
            area.removeAllViews();
            elements.add(area, LessonStyle.label(context, counter, COUNTER_SIZE_SP, NativeIntroElements.PLUM, true));
            if (round.has("prompt")) {
                String prompt = Translations.text(round.optString("prompt"));
                elements.add(area, LessonStyle.label(context, prompt, TEXT_SIZE_SP, NativeIntroElements.INK, true));
            }
            if (task.has("picture")) elements.addPicture(area, task.optString("picture"), task.optString("alt"));
            if ("keys".equals(task.optString("interaction"))) addKeys(area, task, this::solved);
            else addQuestion(area, task, this::solved);
        }

        /**
         * Complete one assignment with the settings shared by the whole step.
         * @param round authored assignment
         * @return the shared settings, overridden by the assignment
         */
        private JSONObject combine(JSONObject round) {
            JSONObject task = new JSONObject();
            for (JSONObject source : new JSONObject[]{step, round}) {
                for (Iterator<String> keys = source.keys(); keys.hasNext();) {
                    String key = keys.next();
                    try {
                        task.put(key, source.opt(key));
                    } catch (JSONException impossible) {
                        throw new IllegalStateException(impossible);
                    }
                }
            }
            return task;
        }

        /**
         * Offer the next assignment, or summarize the pass and offer another one.
         * @param clean whether the learner made no mistake in this assignment
         */
        private void solved(boolean clean) {
            if (clean) firstTime++;
            if (position < order.size() - 1) {
                addAction("course_next_round", () -> {
                    position++;
                    show();
                    bringIntoView(area);
                });
                return;
            }
            TextView summary = feedback();
            summary.setText(Translations.text("course_rounds_result", firstTime, order.size()));
            elements.add(area, summary);
            addAction("course_rounds_again", () -> {
                Collections.shuffle(order);
                position = 0;
                firstTime = 0;
                show();
            });
            onComplete.run();
        }

        /**
         * Append an action below the feedback and bring it into view.
         * @param key localized button title
         * @param run action to execute on a click
         */
        private void addAction(String key, Runnable run) {
            Button button = elements.action(Translations.text(key), false, run);
            elements.add(area, button);
            bringIntoView(button);
        }

        /**
         * Scroll no further than needed once the new layout is known.
         * @param view element the learner needs next
         */
        private void bringIntoView(View view) {
            view.post(() -> view.requestRectangleOnScreen(new Rect(0, 0, view.getWidth(), view.getHeight())));
        }
    }
}
