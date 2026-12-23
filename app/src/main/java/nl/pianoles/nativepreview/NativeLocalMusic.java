package nl.pianoles.nativepreview;

import nl.pianoles.Translations;

import android.content.Context;
import android.net.Uri;
import android.media.MediaMetadataRetriever;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.text.Collator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Store original imported files and a committed catalog entry in app-private storage. */
final class NativeLocalMusic {
    private static final String PREFIX = "local:";
    private static final String METADATA = "piece.json";
    private static final String ORIGINAL = "original";
    private static final String[] MIME_TYPES = {
        "audio/mpeg", "audio/mp3", "audio/x-mp3",
        "audio/wav", "audio/wave", "audio/x-wav", "audio/vnd.wave",
        "audio/midi", "audio/mid", "audio/x-midi", "audio/sp-midi", "application/x-midi"
    };

    /** Prevent construction of the storage utility. */
    private NativeLocalMusic() {}

    /** @return MIME filters for Android's local document picker */
    static String[] mimeTypes() { return MIME_TYPES.clone(); }

    /**
     * Resolve the display type using the provider's MIME value, without inspecting the filename.
     * @param mime provider media type, possibly null or parameterized
     * @return supported display type, or null when the provider did not supply one
     */
    private static String typeForMime(String mime) {
        if (mime == null) return null;
        switch (mime.split(";", 2)[0].trim().toLowerCase(Locale.ROOT)) {
            case "audio/mpeg":
            case "audio/mp3":
            case "audio/x-mp3": return "MP3";
            case "audio/wav":
            case "audio/wave":
            case "audio/x-wav":
            case "audio/vnd.wave": return "WAV";
            case "audio/midi":
            case "audio/mid":
            case "audio/x-midi":
            case "audio/sp-midi":
            case "application/x-midi": return "MIDI";
            default: return null;
        }
    }

    /**
     * Copy a document into private storage without making it visible in the catalog yet.
     * @param context context owning app storage and provider access
     * @param source original document URI
     * @param title display name derived from the document filename
     * @return staged entry whose original can now be decoded
     */
    static Piece stage(Context context, Uri source, String title) throws IOException {
        String type = typeForMime(context.getContentResolver().getType(source));
        if (type == null) throw new IOException("Unsupported MIME type");
        String id = UUID.randomUUID().toString();
        File directory = new File(root(context), id);
        if (!directory.mkdirs()) throw new IOException("Cannot create music storage");
        Piece piece = new Piece(directory, title, type, Double.NaN);
        try (InputStream input = context.getContentResolver().openInputStream(source);
                OutputStream output = Files.newOutputStream(piece.original().toPath())) {
            if (input == null) throw new IOException("Cannot read the selected document");
            byte[] buffer = new byte[64 * 1024];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Import canceled");
                if (piece.isMidi() && total > NativeMidiFile.MAX_BYTES - count) throw new IOException("MIDI is too large");
                if (piece.isMidi()) total += count;
                output.write(buffer, 0, count);
            }
        } catch (IOException | RuntimeException error) {
            piece.discard();
            throw error;
        }
        return piece;
    }

    /**
     * Publish one validated backup original with a new installation-local identifier.
     * @param context app-private music owner
     * @param title display title
     * @param type supported music format
     * @param data exact original bytes
     * @param seconds duration in seconds, or NaN when the source did not store it
     * @return the committed library entry
     */
    static Piece restore(Context context, String title, String type, byte[] data, double seconds)
            throws IOException, JSONException {
        File directory = new File(root(context), UUID.randomUUID().toString());
        if (!directory.mkdirs()) throw new IOException("Cannot create music storage");
        Piece piece = new Piece(directory, title, type, seconds);
        try {
            Files.write(piece.original().toPath(), data);
            piece.save(seconds);
            return piece;
        } catch (IOException | JSONException | RuntimeException error) {
            piece.discard();
            throw error;
        }
    }

    /**
     * List committed pieces without loading the original audio into memory.
     * @param context context owning app storage
     * @return imported pieces in title order; incomplete entries are ignored
     */
    static List<Piece> list(Context context) {
        List<Piece> pieces = new ArrayList<>();
        File[] directories = root(context).listFiles();
        if (directories == null) return pieces;
        for (File directory : directories) {
            File metadata = new File(directory, METADATA);
            if (!metadata.isFile()) continue;
            try {
                String json = new String(Files.readAllBytes(metadata.toPath()), StandardCharsets.UTF_8);
                JSONObject entry = new JSONObject(json);
                Piece piece = new Piece(directory, entry.getString("title"), entry.getString("type"), entry.optDouble("seconds"));
                if (piece.original().isFile()) pieces.add(piece);
            } catch (IOException | JSONException error) {
                // Skip this entry while leaving the rest of the local library usable.
            }
        }
        Collator titleOrder = Collator.getInstance(Translations.locale());
        titleOrder.setStrength(Collator.PRIMARY);
        pieces.sort((first, second) -> titleOrder.compare(first.title, second.title));
        return pieces;
    }

    /**
     * Resolve the app-private music folder without requiring shared storage permissions.
     * @param context app context
     * @return catalog directory
     */
    private static File root(Context context) { return new File(context.getFilesDir(), "local-music"); }

    /** Metadata and paths for a single original file. */
    static final class Piece {
        final String title;
        final String type;
        private double seconds;
        private boolean durationResolved;
        private String recordId;
        private final File directory;

        /**
         * Bind the original file's location to its user-facing metadata.
         * @param directory unique entry directory
         * @param title title derived from the filename
         * @param type recognized media type label
         * @param seconds stored duration, or NaN for an older import
         */
        Piece(File directory, String title, String type, double seconds) {
            this.directory = directory;
            this.title = title;
            this.type = type;
            this.seconds = seconds;
            durationResolved = Double.isFinite(seconds);
        }

        /** @return stable selection key distinct from bundled scores */
        String id() { return PREFIX + directory.getName(); }

        /**
         * Identify the original file by content so records can follow it across installations.
         * Call on the storage worker before publishing this piece to the lesson view.
         * @return content-derived key in the shared local-file namespace
         * @throws IOException if the app-private original is unreadable
         */
        String resolveRecordId() throws IOException {
            if (recordId != null) return recordId;
            MessageDigest digest;
            try {
                digest = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException error) {
                throw new IOException("Local music digest is unavailable", error);
            }
            try (InputStream input = Files.newInputStream(original().toPath())) {
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("Local music read canceled");
                    digest.update(buffer, 0, count);
                }
            }
            StringBuilder hex = new StringBuilder("local:sha256-");
            for (byte value : digest.digest()) {
                hex.append(Character.forDigit((value & 0xf0) >>> 4, 16));
                hex.append(Character.forDigit(value & 0x0f, 16));
            }
            recordId = hex.toString();
            return recordId;
        }

        /** @return resolved key for use by the lesson after the worker opens the music */
        String recordId() { return recordId; }

        /** @return whether the file requires MIDI parsing */
        boolean isMidi() { return "MIDI".equals(type); }

        /** @return app-private copy of the original document */
        File original() { return new File(directory, ORIGINAL); }

        /**
         * Publish metadata after validation using a same-directory atomic rename.
         * @param duration decoded length at the original tempo, in seconds
         * @throws IOException if metadata cannot be written or committed
         */
        void save(double duration) throws IOException, JSONException {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Import canceled");
            JSONObject metadata = new JSONObject();
            metadata.put("title", title);
            metadata.put("type", type);
            metadata.put("seconds", Double.isFinite(duration) ? duration : JSONObject.NULL);
            File pending = new File(directory, "pending");
            Files.write(pending.toPath(), metadata.toString().getBytes(StandardCharsets.UTF_8));
            if (!pending.renameTo(new File(directory, METADATA))) throw new IOException("Cannot save music metadata");
            seconds = duration;
            durationResolved = Double.isFinite(duration);
        }

        /**
         * Resolve the duration of older entries from their app-private copy.
         * @return elapsed seconds or NaN when unavailable
         */
        double duration() {
            if (durationResolved) return seconds;
            durationResolved = true;
            try {
                if (isMidi()) {
                    if (original().length() <= NativeMidiFile.MAX_BYTES) {
                        seconds = NativeMidiFile.read(Files.readAllBytes(original().toPath())).seconds;
                    }
                } else {
                    MediaMetadataRetriever metadata = new MediaMetadataRetriever();
                    try {
                        metadata.setDataSource(original().getAbsolutePath());
                        String duration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                        if (duration != null) seconds = Long.parseLong(duration) / 1000.0;
                    } finally {
                        metadata.release();
                    }
                }
            } catch (IOException | RuntimeException ignored) {
                // Leave the entry available for deletion when its duration cannot be read.
            }
            return seconds;
        }

        /**
         * Delete the saved private copy. The user's source document is independent.
         * @throws IOException when the original cannot be removed
         */
        void delete() throws IOException {
            Files.deleteIfExists(original().toPath());
            new File(directory, METADATA).delete();
            discard();
        }

        /** Remove files belonging to an unsuccessful, unpublished import. */
        void discard() {
            new File(directory, "pending").delete();
            original().delete();
            directory.delete();
        }
    }
}
