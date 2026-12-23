package nl.pianoles.nativepreview;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import nl.pianoles.Translations;

/** Classify and display newly earned badges in the result or retrospective notice. */
final class NativeBadgeNotices {
    private static final String STORAGE = "pianoles-badge-notices";
    private static final String ANNOUNCED = "announced";
    private static final int STICKERS_PER_ROW = 4;
    private static final int STICKER_WIDTH_DP = 87;
    private static final int COMPACT_WIDTH_DP = 65;
    private static final int COMPACT_HEIGHT_DP = 73;
    private static final int COMPACT_IMAGE_DP = 38;
    private static final int RIBBON_ROW_GAP_DP = 5;
    private static final int RIBBON_INSET_DP = 39;
    private static final int SMALL_STICKER_WIDTH_DP = 76;
    private static final int HISTORICAL_WIDTH_DP = 77;
    private static final int STICKER_HEIGHT_DP = 89;
    private static final int IMAGE_WIDTH_DP = 49;
    private static final int STICKER_OVERLAP_DP = 7;
    private static final int COMPACT_OVERLAP_DP = 3;
    private static final int HISTORICAL_GAP_DP = 6;
    private static final int NOTICE_WIDTH_DP = 340;
    private static final int NOTICE_SIDE_INSETS_DP = 64;
    private static final int PAPER = 0xfffff5eb;
    private static final int EDGE = 0xfffffaf4;
    private static final int PLUM = 0xff581742;

    /** Use static helpers for notification ordering, persistence and drawing. */
    private NativeBadgeNotices() {}

    /**
     * Compare historical evidence with and without the finished row.
     * @param context app context that owns scores and bundled rules
     * @param attempts current saved history, including the finished attempt
     * @param records record snapshot captured before the result updated its score
     * @param attemptId completed history identifier
     * @param known awards already eligible before updating course progress
     * @return awards whose conditions were last met in this result
     * @throws IOException if the catalog or badge storage cannot be accessed
     * @throws JSONException if the bundled catalog data is malformed
     */
    static Set<String> resultAwards(Context context, JSONArray attempts, JSONArray records, String attemptId,
            Set<String> known) throws IOException, JSONException {
        JSONArray past = new JSONArray();
        boolean found = false;
        for (int index = 0; index < attempts.length(); index++) {
            JSONObject row = attempts.getJSONObject(index);
            if (attemptId.equals(row.optString("id"))) found = true;
            else past.put(row);
        }
        if (!found) return Collections.emptySet();
        JSONArray catalog = NativeBadges.readCatalog(context);
        JSONArray groups = new JSONArray(NativeScoreLibrary.readAsset(context, NativeScoreLibrary.CATALOG));
        Set<String> earlier = NativePracticeMilestones.evaluate(past, records, groups, catalog);
        Set<String> earned = NativePracticeMilestones.evaluate(attempts, records, groups, catalog);
        try {
            NativeBadges.merge(context, earned);
        } catch (IOException unavailable) {
            // Let the learner see the award even when persistent storage fails.
        }
        earned.removeAll(earlier);
        earned.removeAll(known);
        return earned;
    }

    /**
     * Add the awards from an active result to its tilted overlap strip.
     * @param dialog current scored result dialog
     * @param displayed stickers already on that dialog
     * @param candidates awards unlocked by the scored result
     */
    static void addResultStickers(PianoLesDialog dialog, List<JSONObject> displayed, Set<String> candidates) {
        if (!dialog.isShowing() || candidates.isEmpty()) return;
        Context context = dialog.getContext();
        List<JSONObject> next = unseen(context, candidates, false);
        if (next.isEmpty()) return;
        displayed.addAll(next);
        int width = context.getResources().getConfiguration().screenWidthDp;
        boolean compact = displayed.size() >= STICKERS_PER_ROW;
        int tileWidth = width <= 325 ? SMALL_STICKER_WIDTH_DP : STICKER_WIDTH_DP;
        if (compact) tileWidth = COMPACT_WIDTH_DP;
        int tileHeight = compact ? COMPACT_HEIGHT_DP : STICKER_HEIGHT_DP;
        int imageWidth = compact ? COMPACT_IMAGE_DP : IMAGE_WIDTH_DP;
        LinearLayout ribbon = new LinearLayout(context);
        ribbon.setOrientation(LinearLayout.VERTICAL);
        ribbon.setGravity(Gravity.RIGHT);
        ribbon.setClipChildren(false);
        ribbon.setAccessibilityLiveRegion(LinearLayout.ACCESSIBILITY_LIVE_REGION_POLITE);
        int height = 0;
        for (int start = 0; start < displayed.size(); start += STICKERS_PER_ROW) {
            LinearLayout strip = row(context);
            strip.setClipChildren(false);
            LinearLayout.LayoutParams stripSize = new LinearLayout.LayoutParams(-2, -2);
            if (start > 0) {
                stripSize.topMargin = LessonStyle.dp(context, RIBBON_ROW_GAP_DP);
                height += RIBBON_ROW_GAP_DP;
            }
            ribbon.addView(strip, stripSize);
            height += tileHeight;
            int end = Math.min(displayed.size(), start + STICKERS_PER_ROW);
            for (int index = start; index < end; index++) {
                LinearLayout tile = sticker(context, displayed.get(index), imageWidth);
                LinearLayout.LayoutParams dimensions = new LinearLayout.LayoutParams(LessonStyle.dp(context, tileWidth),
                        LessonStyle.dp(context, tileHeight));
                if (index > start) dimensions.leftMargin = -LessonStyle.dp(context, compact ? COMPACT_OVERLAP_DP : STICKER_OVERLAP_DP);
                tile.setElevation(LessonStyle.dp(context, 4));
                tiltSticker(tile, index - start, end - start, compact);
                strip.addView(tile, dimensions);
            }
        }
        dialog.setAwardRibbon(ribbon, height - RIBBON_INSET_DP);
        remember(context, next);
    }

    /**
     * Tilt a sticker within its row while keeping each short title readable.
     * @param tile badge to position
     * @param index zero-based position within its row
     * @param count number of badges in the row
     * @param compact whether the title needs extra clearance in a narrow tile
     */
    private static void tiltSticker(LinearLayout tile, int index, int count, boolean compact) {
        Context context = tile.getContext();
        if (count == 1) {
            tile.setRotation(12);
        } else if (index == 0) {
            tile.setRotation(compact ? -7 : -9);
            tile.setTranslationY(LessonStyle.dp(context, 3));
        } else if (index == count - 1) {
            tile.setRotation(compact ? 7 : 10);
            tile.setTranslationY(LessonStyle.dp(context, 5));
        } else {
            tile.setRotation(3);
            tile.setTranslationY(-LessonStyle.dp(context, 4));
        }
    }

    /**
     * Show all unannounced historical practice awards together.
     * @param context activity that owns the existing practice-data dialog
     * @param awards earned course and practice awards
     * @return displayed notice, or null when there are no new historical awards
     */
    static PianoLesDialog showHistorical(Context context, Set<String> awards) {
        List<JSONObject> badges = unseen(context, awards, true);
        if (badges.isEmpty()) return null;
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        TextView message = LessonStyle.label(context, Translations.text("badges_from_earlier_practice"),
                14, LessonStyle.MUTED, false);
        message.setGravity(Gravity.CENTER);
        content.addView(message);
        int window = context.getResources().getConfiguration().screenWidthDp;
        int inside = Math.min(window, NOTICE_WIDTH_DP + 32) - NOTICE_SIDE_INSETS_DP;
        int columns = Math.max(1, (inside + HISTORICAL_GAP_DP) / (HISTORICAL_WIDTH_DP + HISTORICAL_GAP_DP));
        for (int start = 0; start < badges.size(); start += columns) {
            LinearLayout line = row(context);
            LinearLayout.LayoutParams lineSize = new LinearLayout.LayoutParams(-1, -2);
            lineSize.topMargin = LessonStyle.dp(context, start == 0 ? 14 : HISTORICAL_GAP_DP);
            content.addView(line, lineSize);
            for (int index = start; index < Math.min(start + columns, badges.size()); index++) {
                LinearLayout.LayoutParams tileSize = new LinearLayout.LayoutParams(
                        LessonStyle.dp(context, HISTORICAL_WIDTH_DP), LessonStyle.dp(context, STICKER_HEIGHT_DP));
                if (index > start) tileSize.leftMargin = LessonStyle.dp(context, HISTORICAL_GAP_DP);
                line.addView(sticker(context, badges.get(index), IMAGE_WIDTH_DP), tileSize);
            }
        }
        String title = Translations.text(badges.size() == 1 ? "badge_awarded_single" : "badges_awarded_count", badges.size());
        PianoLesDialog dialog = new PianoLesDialog(context, title, content, true, Gravity.CENTER);
        dialog.useAwardPanel();
        dialog.addAction(Translations.text("close"), false, null);
        dialog.show();
        remember(context, badges);
        return dialog;
    }

    /**
     * Render an illustrated badge that uses its already localized short title.
     * @param context activity that owns the sticker
     * @param definition bundled badge with image, title and gradient color
     * @param imageWidth width of the image in density-independent pixels
     * @return styled portrait badge tile
     */
    private static LinearLayout sticker(Context context, JSONObject definition, int imageWidth) {
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        int color = Color.parseColor(definition.optString("color"));
        GradientDrawable surface = LessonStyle.surface(context, PAPER, 0, 12);
        surface.setColors(new int[]{PAPER, color});
        surface.setOrientation(GradientDrawable.Orientation.TL_BR);
        surface.setStroke(LessonStyle.dp(context, 2), EDGE);
        tile.setBackground(surface);
        ImageView image = NativeIntroElements.createImage(context, definition.optString("image"));
        int imageSize = LessonStyle.dp(context, imageWidth);
        if (image != null) {
            image.setBackground(LessonStyle.surface(context, PAPER, 0, 7));
            image.setClipToOutline(true);
            tile.addView(image, new LinearLayout.LayoutParams(imageSize, imageSize));
        }
        TextView name = LessonStyle.label(context, Translations.text(definition.optString("title")), imageWidth == COMPACT_IMAGE_DP ? 9 : 10, PLUM, true);
        name.setGravity(Gravity.CENTER);
        name.setPadding(LessonStyle.dp(context, 3), LessonStyle.dp(context, 3), LessonStyle.dp(context, 3), 0);
        tile.addView(name, new LinearLayout.LayoutParams(-1, -2));
        return tile;
    }

    /**
     * Create a centered row shared by the badge result strip and historical notice.
     * @param context activity that displays the badges
     * @return empty horizontal badge container
     */
    private static LinearLayout row(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER);
        return layout;
    }

    /**
     * Resolve candidate IDs in catalog order while hiding awards already shown on this installation.
     * @param context activity that owns the notice store
     * @param ids eligible award IDs
     * @param historical whether to include only retrospectively evaluated practice awards
     * @return matching badge definitions
     */
    private static List<JSONObject> unseen(Context context, Set<String> ids, boolean historical) {
        Set<String> announced = storage(context).getStringSet(ANNOUNCED, Collections.emptySet());
        JSONArray catalog = NativeBadges.readCatalog(context);
        List<JSONObject> list = new ArrayList<>();
        for (int index = 0; index < catalog.length(); index++) {
            JSONObject badge = catalog.optJSONObject(index);
            if (badge == null || (historical && badge.has("throughLesson"))) continue;
            String id = badge.optString("id");
            if (ids.contains(id) && !announced.contains(id)) list.add(badge);
        }
        return list;
    }

    /**
     * Record the badge IDs after displaying their notice.
     * @param context activity that owns the notice store
     * @param badges badge definitions that are currently visible
     */
    private static void remember(Context context, List<JSONObject> badges) {
        SharedPreferences store = storage(context);
        Set<String> announced = new LinkedHashSet<>(store.getStringSet(ANNOUNCED, Collections.emptySet()));
        for (JSONObject badge : badges) announced.add(badge.optString("id"));
        store.edit().putStringSet(ANNOUNCED, announced).apply();
    }

    /**
     * Open the app-private announcement state, independent of awarded badge storage.
     * @param context owner of the current installation's local preferences
     * @return persistent notice state
     */
    private static SharedPreferences storage(Context context) {
        return context.getSharedPreferences(STORAGE, Context.MODE_PRIVATE);
    }
}
