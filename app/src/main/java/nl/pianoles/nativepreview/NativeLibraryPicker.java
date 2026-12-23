package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.Consumer;

/** Present the native catalog and phrase choices in a responsive, scrollable dialog. */
final class NativeLibraryPicker {
    /** Selection value for the bars chosen by the learner, next to phrase indexes and -1 for the whole piece. */
    static final int OWN_PASSAGE = -2;

    private final Context context;
    private final Dialog dialog;
    private final LinearLayout panel;
    private final LinearLayout rows;
    private final LinearLayout actions;
    private final ScrollView scroll;
    private int draftPhrase;
    private boolean draftFingering;
    private Runnable refreshSongs;
    private NativePassagePicker passage;

    /**
     * Build a shared picker panel with a fixed heading and footer.
     * @param context activity context
     * @param title visible dialog heading
     */
    private NativeLibraryPicker(Context context, String title) {
        this.context = context;
        dialog = new Dialog(context);
        panel = new LinearLayout(context);
        rows = new LinearLayout(context);
        actions = new LinearLayout(context);
        scroll = new ScrollView(context);
        int padding = LessonStyle.dp(context, 12);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(padding, padding, padding, padding);
        panel.setFocusableInTouchMode(true);
        panel.setBackground(LessonStyle.surface(context, LessonStyle.OVERLAY_FILL,
                LessonStyle.OVERLAY_BORDER, LessonStyle.OVERLAY_RADIUS_DP));
        panel.addView(LessonStyle.label(context, title, 20, LessonStyle.TEXT, true));
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.setFillViewport(true);
        scroll.addView(rows);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        panel.addView(actions);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(panel);
        dialog.setCanceledOnTouchOutside(false);
    }

    /**
     * Show the grouped catalog with local search and a shortcut to the system audio picker.
     * @param context activity context
     * @param songs ordered catalog
     * @param selected supplies the current catalog index, or -1 for an imported recording
     * @param twoHands whether unavailable two-hand arrangements should be marked
     * @param choose receives the selected catalog index
     * @param localPieces saved original files
     * @param selectedLocal supplies the selected imported ID, or null
     * @param chooseLocal opens an existing saved file
     * @param removeLocal removes a confirmed local entry and reports success
     * @param importAudio starts local audio import after the dialog closes
     */
    static void showSongs(Context context, List<NativeScoreLibrary.Song> songs, IntSupplier selected,
            boolean twoHands, IntConsumer choose, List<NativeLocalMusic.Piece> localPieces,
            Supplier<String> selectedLocal, Consumer<NativeLocalMusic.Piece> chooseLocal,
            Predicate<NativeLocalMusic.Piece> removeLocal, Runnable importAudio) {
        NativeLibraryPicker picker = new NativeLibraryPicker(context, Translations.text("choose_a_piece"));
        EditText search = new EditText(context);
        search.setSingleLine(true);
        search.setHint(Translations.text("title_or_composer"));
        search.setContentDescription(Translations.text("search"));
        picker.panel.addView(search, 1, new LinearLayout.LayoutParams(-1, -2));
        picker.addAction(Translations.text("import_audio"), false, importAudio);
        picker.addAction(Translations.text("close"), false, null);
        picker.refreshSongs = () -> picker.renderSongs(songs, selected.getAsInt(), twoHands,
                search.getText().toString(), choose, localPieces, selectedLocal.get(), chooseLocal, removeLocal);
        picker.refreshSongs.run();
        search.addTextChangedListener(new TextWatcher() {
            /** The original query does not need to be retained. */
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

            /** Filtering runs after the editable value has been updated. */
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}

            /**
             * Refresh results with the completed local search query.
             * @param text current search input
             */
            @Override public void afterTextChanged(Editable text) {
                picker.refreshSongs.run();
                picker.scroll.scrollTo(0, 0);
            }
        });
        picker.show();
    }

    /**
     * Filter catalog rows by title or attribution and insert a heading per matching level.
     * @param songs ordered catalog entries
     * @param selected currently selected song index
     * @param twoHands whether the current whole-piece mode uses two hands
     * @param query user-entered filter
     * @param choose callback for a selected index
     * @param localPieces saved original files
     * @param selectedLocal selected local ID, or null
     * @param chooseLocal callback for a selected local file
     * @param removeLocal callback for removing a confirmed local file
     */
    private void renderSongs(List<NativeScoreLibrary.Song> songs, int selected, boolean twoHands,
            String query, IntConsumer choose, List<NativeLocalMusic.Piece> localPieces,
            String selectedLocal, Consumer<NativeLocalMusic.Piece> chooseLocal,
            Predicate<NativeLocalMusic.Piece> removeLocal) {
        String filter = normalize(query.trim());
        String level = "";
        rows.removeAllViews();
        for (int index = 0; index < songs.size(); index++) {
            NativeScoreLibrary.Song song = songs.get(index);
            if (song.introExercise()) continue;
            if (!normalize(song.label + " " + song.author).contains(filter)) continue;
            if (!level.equals(song.level)) {
                level = song.level;
                rows.addView(LessonStyle.label(context, level, 14, LessonStyle.ACCENT, true));
            }
            String detail = song.author;
            if (song.hasPhrases) detail += " · " + Translations.text("practice_phrases");
            if (twoHands && !song.twoHands) detail += " · " + Translations.text("one_hand_only");
            int songIndex = index;
            addSongRow(song.label, detail, durationLabel(song.seconds), songIndex == selected, () -> {
                dialog.dismiss();
                if (songIndex != selected) choose.accept(songIndex);
            }, null);
        }
        renderLocalMusic(localPieces, filter, selectedLocal, chooseLocal, removeLocal);
        if (rows.getChildCount() == 0) {
            rows.addView(LessonStyle.label(context, Translations.text("no_pieces_found"), 14, LessonStyle.MUTED, false));
        }
    }

    /**
     * Add an Eigen muziek section for saved files matching the current search.
     * @param pieces stored local entries
     * @param filter normalized search query
     * @param selected selected local identifier, or null
     * @param choose callback for opening a saved file
     * @param remove callback for deleting a confirmed local entry
     */
    private void renderLocalMusic(List<NativeLocalMusic.Piece> pieces, String filter,
            String selected, Consumer<NativeLocalMusic.Piece> choose, Predicate<NativeLocalMusic.Piece> remove) {
        boolean heading = false;
        for (NativeLocalMusic.Piece piece : pieces) {
            if (!normalize(piece.title + " " + piece.type).contains(filter)) continue;
            if (!heading) {
                rows.addView(LessonStyle.label(context, Translations.text("my_music"), 14, LessonStyle.ACCENT, true));
                heading = true;
            }
            boolean current = piece.id().equals(selected);
            addSongRow(piece.title + " · " + piece.type, "", durationLabel(piece.duration()), current, () -> {
                dialog.dismiss();
                if (!current) choose.accept(piece);
            }, () -> {
                PianoLesDialog confirmation = PianoLesDialog.message(context, Translations.text("remove_from_my_music"),
                        Translations.text("remove_piece", piece.title));
                confirmation.addAction(Translations.text("cancel"), false, null);
                confirmation.addAction(Translations.text("remove"), true, () -> {
                    if (remove.test(piece)) {
                        pieces.remove(piece);
                        refreshSongs.run();
                    }
                });
                confirmation.show();
            });
        }
    }

    /**
     * Format the original playback duration for the right-hand catalog column.
     * @param seconds duration in seconds, or NaN if unavailable
     * @return minutes and seconds or an unavailable marker
     */
    private static String durationLabel(double seconds) {
        if (!Double.isFinite(seconds)) return "—";
        long rounded = Math.round(seconds);
        return String.format(Locale.ROOT, "%d:%02d", rounded / 60, rounded % 60);
    }

    /**
     * Build a song row with aligned duration and selection columns. The
     * optional remove action sits to the left so it cannot shift those columns.
     * @param title piece name, including type for imported files
     * @param detail optional composer and arrangement information
     * @param duration formatted length
     * @param selected whether this is the current piece
     * @param choose action to open the piece
     * @param remove confirmation action, or null for bundled pieces
     */
    private void addSongRow(String title, String detail, String duration, boolean selected,
            Runnable choose, Runnable remove) {
        LinearLayout line = new LinearLayout(context);
        line.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout body = new FrameLayout(context);
        int inset = LessonStyle.dp(context, 11);
        int checkWidth = LessonStyle.dp(context, 16);
        int gap = LessonStyle.dp(context, 7);
        String label = detail.isEmpty() ? title : title + "\n" + detail;
        Button button = LessonStyle.button(context, label, false);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setSelected(selected);
        button.setContentDescription(label + " · " + duration);
        button.setOnClickListener(view -> choose.run());
        LessonStyle.setButtonState(button, false, selected);
        TextView time = LessonStyle.label(context, duration, 12, LessonStyle.MUTED, false);
        time.setSingleLine(true);
        time.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        time.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int timeWidth = Math.max(LessonStyle.dp(context, 44),
                (int) Math.ceil(time.getPaint().measureText(duration)));
        button.setPaddingRelative(inset, LessonStyle.dp(context, 6),
                inset + checkWidth + 2 * gap + timeWidth, LessonStyle.dp(context, 6));
        body.addView(button, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams timeParams = new FrameLayout.LayoutParams(timeWidth, -1, Gravity.END);
        timeParams.setMarginEnd(inset + gap + checkWidth);
        body.addView(time, timeParams);
        ImageView check = new ImageView(context);
        check.setImageResource(nl.pianoles.R.drawable.native_icon_check);
        check.setColorFilter(LessonStyle.ACCENT);
        check.setVisibility(selected ? android.view.View.VISIBLE : android.view.View.INVISIBLE);
        check.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams checkParams = new FrameLayout.LayoutParams(checkWidth, checkWidth,
                Gravity.END | Gravity.CENTER_VERTICAL);
        checkParams.setMarginEnd(inset);
        body.addView(check, checkParams);
        if (remove != null) {
            android.widget.ImageButton delete = LessonStyle.transportButton(context, nl.pianoles.R.drawable.native_icon_trash,
                    Translations.text("remove_named_piece", title));
            delete.setImageTintList(android.content.res.ColorStateList.valueOf(0xffff737d));
            delete.setOnClickListener(view -> remove.run());
            LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(
                    LessonStyle.dp(context, 44), LessonStyle.dp(context, 48));
            deleteParams.setMarginEnd(LessonStyle.dp(context, 5));
            line.addView(delete, deleteParams);
        }
        line.addView(body, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = LessonStyle.dp(context, 5);
        rows.addView(line, rowParams);
    }

    /**
     * Present a draft phrase and hand step together, applying them only on confirmation.
     * @param context activity context
     * @param phrases authored excerpts of the current piece
     * @param selected current phrase index, -1 for the whole piece or OWN_PASSAGE
     * @param part current hand step
     * @param hasHands whether separate hand steps are available
     * @param apply receives the confirmed phrase index and hand step
     * @param fingering whether the assistance switch starts checked
     * @param setFingering optional handler for the confirmed assistance switch
     * @param passage bar controls, or null when this piece has no selectable bars
     * @param applyPassage opens the confirmed bars and reports whether they contain notes
     */
    static void showPhrases(Context context, List<PracticePhrase> phrases, int selected,
            PracticePhrase.Part part, boolean hasHands,
            java.util.function.BiConsumer<Integer, PracticePhrase.Part> apply,
            boolean fingering, Consumer<Boolean> setFingering,
            NativePassagePicker passage, Predicate<NativePassage> applyPassage) {
        NativeLibraryPicker picker = new NativeLibraryPicker(context, Translations.text("choose_a_practice_phrase"));
        Spinner hands = new Spinner(context);
        PracticePhrase.Part[] parts = PracticePhrase.Part.values();
        picker.draftPhrase = selected;
        picker.passage = passage;
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item,
                new String[]{Translations.text("right_hand_melody"), Translations.text("left_hand_bass"), Translations.text("both_hands")});
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        hands.setAdapter(adapter);
        hands.setContentDescription(Translations.text("practice_with"));
        hands.setSelection(part.ordinal());
        hands.setMinimumHeight(LessonStyle.dp(context, 44));
        picker.panel.addView(hands, 2);
        if (passage != null) picker.panel.addView(passage.view, 3);
        picker.draftFingering = fingering;
        if (setFingering != null) {
            LinearLayout control = NativeSettings.createSwitch(context, Translations.text("fingering_practice"),
                    fingering, enabled -> picker.draftFingering = enabled);
            picker.panel.addView(control, passage == null ? 3 : 4);
        }
        picker.renderPhrases(phrases, hands, hasHands);
        picker.addAction(Translations.text("cancel"), false, null);
        picker.addConfirmation(Translations.text("apply"), true, () -> {
            boolean ownPassage = picker.draftPhrase == OWN_PASSAGE;
            if (ownPassage && !applyPassage.test(passage.selected())) {
                passage.showEmptySelection();
                return false;
            }
            if (setFingering != null) setFingering.accept(picker.draftFingering);
            if (!ownPassage) apply.accept(picker.draftPhrase, parts[hands.getSelectedItemPosition()]);
            return true;
        });
        picker.show();
    }

    /**
     * Rebuild phrase rows and show the hand or bar controls when the draft supports it.
     * @param phrases authored excerpts
     * @param hands hand-step selector
     * @param hasHands whether the piece includes a two-hand arrangement
     */
    private void renderPhrases(List<PracticePhrase> phrases, Spinner hands, boolean hasHands) {
        rows.removeAllViews();
        hands.setVisibility(hasHands && draftPhrase >= 0 ? Spinner.VISIBLE : Spinner.GONE);
        if (passage != null) passage.view.setVisibility(draftPhrase == OWN_PASSAGE ? View.VISIBLE : View.GONE);
        addRow(Translations.text("whole_piece"), "", draftPhrase == -1, () -> selectPhrase(-1, phrases, hands, hasHands));
        for (int index = 0; index < phrases.size(); index++) {
            PracticePhrase phrase = phrases.get(index);
            int phraseIndex = index;
            addRow(phrase.title, phrase.goal, draftPhrase == index,
                    () -> selectPhrase(phraseIndex, phrases, hands, hasHands));
        }
        if (passage != null) {
            addRow(Translations.text("passage_title"), Translations.text("passage_goal"), draftPhrase == OWN_PASSAGE,
                    () -> selectPhrase(OWN_PASSAGE, phrases, hands, hasHands));
        }
    }

    /**
     * Update the draft selection and reset the hand step for a different phrase.
     * @param index phrase index, -1 for the whole piece or OWN_PASSAGE
     * @param phrases authored excerpts
     * @param hands hand-step selector
     * @param hasHands whether a two-hand arrangement is present
     */
    private void selectPhrase(int index, List<PracticePhrase> phrases, Spinner hands, boolean hasHands) {
        if (draftPhrase != index) hands.setSelection(PracticePhrase.Part.RIGHT.ordinal());
        draftPhrase = index;
        renderPhrases(phrases, hands, hasHands);
        // The learner's own passage is listed after all authored phrases.
        int row = index == OWN_PASSAGE ? phrases.size() + 1 : index + 1;
        rows.getChildAt(row).requestFocus();
    }

    /**
     * Add an accessible selection button with its full title and supporting details.
     * @param title primary row text
     * @param detail secondary text, when present
     * @param selected current choice
     * @param choose selection action
     */
    private void addRow(String title, String detail, boolean selected, Runnable choose) {
        String label = title;
        if (!detail.isEmpty()) label += "\n" + detail;
        Button row = LessonStyle.button(context, label, false);
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.setSelected(selected);
        LessonStyle.setButtonState(row, false, selected);
        if (selected) LessonStyle.icon(row, nl.pianoles.R.drawable.native_icon_check, LessonStyle.ACCENT);
        row.setOnClickListener(view -> choose.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = LessonStyle.dp(context, 5);
        rows.addView(row, params);
    }

    /**
     * Add a footer control that closes the picker before its optional action runs.
     * @param label visible button text
     * @param primary whether to use the accent style
     * @param action optional callback after dismissal
     */
    private void addAction(String label, boolean primary, Runnable action) {
        addFooterButton(label, primary, () -> {
            dialog.dismiss();
            if (action != null) action.run();
        });
    }

    /**
     * Add a footer control that keeps the picker open when its choice cannot be applied.
     * @param label visible button text
     * @param primary whether to use the accent style
     * @param action applies the choice and returns whether the picker can close
     */
    private void addConfirmation(String label, boolean primary, BooleanSupplier action) {
        addFooterButton(label, primary, () -> {
            if (action.getAsBoolean()) dialog.dismiss();
        });
    }

    /**
     * Place a button in the footer row.
     * @param label visible button text
     * @param primary whether to use the accent style
     * @param action complete click behavior, including any dismissal
     */
    private void addFooterButton(String label, boolean primary, Runnable action) {
        Button button = LessonStyle.button(context, label, primary);
        if (label.equals(Translations.text("import_audio"))) {
            LessonStyle.icon(button, nl.pianoles.R.drawable.native_icon_file_arrow_up, LessonStyle.TEXT);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMarginStart(LessonStyle.dp(context, 4));
        button.setOnClickListener(view -> action.run());
        actions.addView(button, params);
    }

    /** Show a bounded picker that resizes when the search keyboard opens. */
    @SuppressWarnings("deprecation")
    private void show() {
        dialog.show();
        panel.requestFocus();
        Window window = dialog.getWindow();
        if (window == null) return;
        int margin = LessonStyle.dp(context, 16);
        int width = window.getDecorView().getResources().getDisplayMetrics().widthPixels;
        int height = window.getDecorView().getResources().getDisplayMetrics().heightPixels;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(.7f);
        int softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN;
        if (Build.VERSION.SDK_INT >= 30) {
            // Fit the floating window itself so its scroll area and footer both stay above the keyboard.
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.setFitInsetsTypes(attributes.getFitInsetsTypes() | WindowInsets.Type.ime());
            window.setAttributes(attributes);
            softInputMode |= WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        } else {
            softInputMode |= WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        }
        window.setSoftInputMode(softInputMode);
        window.setLayout(Math.min(LessonStyle.dp(context, 620), width - margin),
                Math.min(LessonStyle.dp(context, 680), height - margin));
    }

    /**
     * Normalize accents and letter case for offline catalog search.
     * @param value input or catalog text
     * @return normalized filter text
     */
    private static String normalize(String value) {
        return Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }
}
