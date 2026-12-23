package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;

import nl.pianoles.Translations;

/** Store portable earned badge IDs and display the collection in the practice report. */
final class NativeBadges {
    private static final String STORAGE = "pianoles-badges";
    private static final String EARNED = "earned";
    private static final Pattern BADGE_ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,127}");
    private static final int MIN_SLOT_WIDTH_DP = 96;
    private static final int GAP_DP = 8;
    private static final int MIN_SLOT_HEIGHT_DP = 100;
    private static final int SLOT_PADDING_DP = 6;
    private static final int SLOT_RADIUS_DP = 12;
    private static final int DASH = 0xffa38cbf;
    private static final int EMPTY_FILL = 0xff35264d;
    private static final int EARNED_LIGHT = 0xfffff5eb;
    private static final int EARNED_BORDER = 0xfffffaf4;
    private static final int EARNED_TEXT = 0xff581742;

    /** Use static badge operations backed by the local app preferences. */
    private NativeBadges() {}

    /**
     * Read earned IDs without loading attempt history.
     * @param context app context that owns course and practice awards
     * @return derived course awards and stored practice awards
     */
    static Set<String> current(Context context) {
        return earned(context, readCatalog(context));
    }

    /**
     * Resolve awards against a catalog already loaded by the current screen.
     * @param context app context that owns progress and awards
     * @param catalog bundled course badge definitions in milestone order
     * @return the set of badges eligible to display
     */
    private static Set<String> earned(Context context, JSONArray catalog) {
        Set<String> badges = new LinkedHashSet<>(storage(context).getStringSet(EARNED, Collections.emptySet()));
        for (int index = 0; index < catalog.length(); index++) {
            JSONObject badge = catalog.optJSONObject(index);
            if (badge == null || !badge.has("throughLesson")) continue;
            String id = badge.optString("id");
            badges.remove(id);
            if (NativeIntroLessons.completedRange(context, badge.optInt("fromLesson", 1),
                    badge.optInt("throughLesson"))) badges.add(id);
        }
        return badges;
    }

    /**
     * Find the highest earned badge to display as a sticker on the course overview.
     * @param context app context that owns the course and its progress
     * @return the bundled badge definition, or null until the first milestone
     */
    static JSONObject latestCourseBadge(Context context) {
        JSONArray catalog = readCatalog(context);
        Set<String> earned = earned(context, catalog);
        for (int index = catalog.length() - 1; index >= 0; index--) {
            JSONObject badge = catalog.optJSONObject(index);
            if (badge != null && badge.has("throughLesson") && earned.contains(badge.optString("id"))) return badge;
        }
        return null;
    }

    /**
     * Check a portable badge list and preserve valid IDs from newer app versions.
     * @param badges backup array with string IDs
     * @return validated and deduplicated IDs
     * @throws JSONException if any entry is not a valid badge ID
     */
    static Set<String> validate(JSONArray badges) throws JSONException {
        Set<String> ids = new LinkedHashSet<>();
        for (int index = 0; index < badges.length(); index++) {
            Object value = badges.get(index);
            if (!(value instanceof String) || !BADGE_ID.matcher((String) value).matches()) {
                throw new JSONException("Invalid badge ID");
            }
            ids.add((String) value);
        }
        return ids;
    }

    /**
     * Merge restored badges with existing badges so older imports cannot revoke awards.
     * @param context app context that owns awards
     * @param badges validated portable badge IDs
     * @throws IOException if the merged set cannot be written
     */
    static synchronized void merge(Context context, Set<String> badges) throws IOException {
        if (badges.isEmpty()) return;
        Set<String> merged = new LinkedHashSet<>(storage(context).getStringSet(EARNED, Collections.emptySet()));
        if (!merged.addAll(badges)) return;
        if (!storage(context).edit().putStringSet(EARNED, merged).commit()) throw new IOException("Could not save badges");
    }

    /**
     * Reconcile current and historical practice against the shared milestone thresholds.
     * @param context app context that owns storage and bundled catalogs
     * @param attempts local attempt history
     * @param records portable personal records
     * @return all earned badge IDs for collection display or portable export
     */
    static Set<String> reconcile(Context context, JSONArray attempts, JSONArray records) {
        JSONArray catalog = readCatalog(context);
        Set<String> awards = earned(context, catalog);
        try {
            JSONArray groups = new JSONArray(NativeScoreLibrary.readAsset(context, NativeScoreLibrary.CATALOG));
            Set<String> milestones = NativePracticeMilestones.evaluate(attempts, records, groups, catalog);
            awards.addAll(milestones);
            merge(context, milestones);
        } catch (IOException | JSONException unavailable) {
            // Previously earned badges remain visible if evidence cannot be read or saved.
        }
        return awards;
    }

    /**
     * Build the badge collection and reconcile historical awards on the worker.
     * @param context activity that displays the collection
     * @param viewport full-screen dialog body that determines how many slots fit
     * @param historyExecutor worker for reading local practice history
     * @return badge collection that reflows when the viewport changes
     */
    static View collection(Context context, ScrollView viewport, Executor historyExecutor) {
        LinearLayout grid = new LinearLayout(context);
        JSONArray catalog = readCatalog(context);
        Set<String> earned = earned(context, catalog);
        Map<String, String> evidence = new HashMap<>();
        grid.setOrientation(LinearLayout.VERTICAL);
        viewport.setFillViewport(true);
        viewport.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            int height = bottom - top;
            if (width > 0 && height > 0 && (width != oldRight - oldLeft || height != oldBottom - oldTop)) {
                populate(context, grid, width, height, catalog, earned, evidence);
            }
        });
        Context appContext = context.getApplicationContext();
        historyExecutor.execute(() -> {
            try {
                JSONArray attempts = PracticeHistoryTransfer.readAttempts(appContext);
                JSONArray records = new NativePreferences(appContext).exportBestScores(appContext);
                Set<String> awards = reconcile(appContext, attempts, records);
                JSONArray groups = new JSONArray(NativeScoreLibrary.readAsset(appContext, NativeScoreLibrary.CATALOG));
                Map<String, String> titles = NativeBadgeEvidence.find(attempts, records, groups, catalog);
                viewport.post(() -> {
                    earned.addAll(awards);
                    evidence.putAll(titles);
                    if (viewport.getWidth() > 0) {
                        populate(context, grid, viewport.getWidth(), viewport.getHeight(), catalog, earned, evidence);
                    }
                });
            } catch (IOException | JSONException unavailable) {
                // Leave saved badges and the collection available without the retrospective update.
            }
        });
        return grid;
    }

    /**
     * Fill the viewport with whole rows and distribute spare height across those rows.
     * @param context activity that displays the collection
     * @param grid column holding the badge rows
     * @param width available width in pixels
     * @param height available height in pixels
     * @param catalog ordered definitions of visible badges
     * @param earned earned badge identifiers
     * @param evidence known piece titles by badge ID
     */
    private static void populate(Context context, LinearLayout grid, int width, int height, JSONArray catalog,
            Set<String> earned, Map<String, String> evidence) {
        int gap = LessonStyle.dp(context, GAP_DP);
        int minWidth = LessonStyle.dp(context, MIN_SLOT_WIDTH_DP);
        int minHeight = LessonStyle.dp(context, MIN_SLOT_HEIGHT_DP);
        int columns = Math.max(1, (width + gap) / (minWidth + gap));
        int rows = Math.max(Math.max(1, (catalog.length() + columns - 1) / columns), (height + gap) / (minHeight + gap));
        int tileSpace = Math.max(rows * minHeight, height - (rows - 1) * gap);
        int rowHeight = tileSpace / rows;
        int extra = tileSpace % rows;
        grid.removeAllViews();
        for (int rowIndex = 0; rowIndex < rows; rowIndex++) {
            LinearLayout row = new LinearLayout(context);
            LinearLayout.LayoutParams rowSize = new LinearLayout.LayoutParams(-1, rowHeight + (rowIndex < extra ? 1 : 0));
            if (rowIndex > 0) rowSize.topMargin = gap;
            for (int columnIndex = 0; columnIndex < columns; columnIndex++) {
                JSONObject badge = catalog.optJSONObject(rowIndex * columns + columnIndex);
                LinearLayout.LayoutParams tileSize = new LinearLayout.LayoutParams(0, -1, 1);
                if (columnIndex > 0) tileSize.setMarginStart(gap);
                row.addView(tile(context, badge, badge != null && earned.contains(badge.optString("id")), evidence), tileSize);
            }
            grid.addView(row, rowSize);
        }
    }

    /**
     * Render an earned badge or a dashed slot for an unearned badge.
     * @param context activity that owns the tile
     * @param badge definition for this slot, or null for a future award
     * @param earned whether that badge is earned
     * @param evidence known piece titles by badge ID
     * @return accessible tile with an earned badge or a generic empty-slot description
     */
    private static LinearLayout tile(Context context, JSONObject badge, boolean earned, Map<String, String> evidence) {
        LinearLayout tile = new LinearLayout(context);
        int padding = LessonStyle.dp(context, SLOT_PADDING_DP);
        GradientDrawable surface = LessonStyle.surface(context, EMPTY_FILL, 0, SLOT_RADIUS_DP);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setMinimumHeight(LessonStyle.dp(context, MIN_SLOT_HEIGHT_DP));
        tile.setPadding(padding, padding, padding, padding);
        if (earned) {
            surface.setOrientation(GradientDrawable.Orientation.TL_BR);
            surface.setColors(new int[]{EARNED_LIGHT, Color.parseColor(badge.optString("color"))});
            surface.setStroke(LessonStyle.dp(context, 2), EARNED_BORDER);
            ImageView image = NativeIntroElements.createImage(context, badge.optString("image"));
            int iconSize = LessonStyle.dp(context, 48);
            if (image != null) tile.addView(image, new LinearLayout.LayoutParams(iconSize, iconSize));
            tile.addView(label(context, badge.optString("title"), EARNED_TEXT, true));
            tile.setFocusable(true);
            tile.setContentDescription(Translations.text(badge.optString("title")));
            tile.setOnClickListener(view -> showDetail(context, badge, evidence.get(badge.optString("id"))));
        } else {
            surface.setStroke(LessonStyle.dp(context, 2), DASH, LessonStyle.dp(context, 5), LessonStyle.dp(context, 4));
            tile.setContentDescription(Translations.text("badge_future"));
        }
        tile.setBackground(surface);
        return tile;
    }

    /**
     * Show the earned condition and any identifiable piece above the collection.
     * @param context activity that owns the collection
     * @param badge definition of the selected award
     * @param piece localized piece title, or null when the history is inconclusive
     */
    private static void showDetail(Context context, JSONObject badge, String piece) {
        LinearLayout content = new LinearLayout(context);
        String description = "badge_detail_" + badge.optString("id").replace('-', '_');
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(LessonStyle.label(context, Translations.text(description), 16, LessonStyle.TEXT, false));
        if (piece != null) {
            TextView title = LessonStyle.label(context, Translations.text("badge_piece", piece),
                    16, LessonStyle.TEXT, false);
            title.setPadding(0, LessonStyle.dp(context, 12), 0, 0);
            content.addView(title);
        }
        NativeSettings.showInformation(context, Translations.text(badge.optString("title")),
                content, true, Gravity.START, Translations.text("close"));
    }

    /**
     * Read the same badge definitions used by the web collection.
     * @param context app context with access to bundled assets
     * @return ordered badge definitions, or an empty list if the asset cannot be read
     */
    static JSONArray readCatalog(Context context) {
        try {
            return new JSONArray(NativeScoreLibrary.readAsset(context, "intro/badges.json"));
        } catch (IOException | JSONException error) {
            return new JSONArray();
        }
    }

    /**
     * Create a centered label that wraps inside its badge tile.
     * @param context activity that owns the label
     * @param key translation key
     * @param color text color
     * @param bold whether to emphasize the badge name
     * @return styled badge label
     */
    private static TextView label(Context context, String key, int color, boolean bold) {
        TextView label = LessonStyle.label(context, Translations.text(key), 12, color, bold);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, LessonStyle.dp(context, 4), 0, 0);
        return label;
    }

    /**
     * Open the private awards preference store.
     * @param context app context that owns awards
     * @return persistent local badge storage
     */
    private static SharedPreferences storage(Context context) {
        return context.getSharedPreferences(STORAGE, Context.MODE_PRIVATE);
    }
}
