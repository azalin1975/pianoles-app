package nl.pianoles.nativepreview;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Decode local audio on a worker and extract a monophonic practice track. */
final class NativeAudioImport {
    private static final long BUFFER_WAIT_US = 10000;

    /** Prevent construction of this decoder entry point. */
    private NativeAudioImport() {}

    /**
     * Open the audio track and decode it to PCM using installed Android decoders.
     * @param context context that can read the selected document
     * @param uri local document URI
     * @return synthesized exercise data plus original recording length
     * @throws IOException if the file cannot be decoded or contains no clear notes
     */
    static NativeScoreLibrary.Score read(Context context, Uri uri) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            extractor.setDataSource(context, uri, null);
            MediaFormat input = selectTrack(extractor);
            String mime = input.getString(MediaFormat.KEY_MIME);
            MelodyScanner scanner = new MelodyScanner();
            if ("audio/raw".equals(mime)) {
                readRaw(extractor, input, scanner);
            } else {
                decoder = MediaCodec.createDecoderByType(mime);
                decoder.configure(input, null, null, 0);
                decoder.start();
                decode(extractor, decoder, scanner);
            }
            List<ScoreNote> notes = scanner.result();
            if (notes.isEmpty()) throw new IOException("No melody");
            return new NativeScoreLibrary.Score(notes, Collections.emptyList(), notes, scanner.duration(), Collections.emptyList());
        } finally {
            try {
                if (decoder != null) decoder.release();
            } finally {
                extractor.release();
            }
        }
    }

    /**
     * Select the first audio track from the file.
     * @param extractor extractor opened on the selected file
     * @return input format for the selected track
     * @throws IOException when the file contains no audio track
     */
    private static MediaFormat selectTrack(MediaExtractor extractor) throws IOException {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            MediaFormat format = extractor.getTrackFormat(i);
            String mime = format.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("audio/")) {
                extractor.selectTrack(i);
                return format;
            }
        }
        throw new IOException("Missing audio track");
    }

    /**
     * Analyze WAV PCM directly, since raw tracks need no compressed decoder.
     * @param extractor source with an audio/raw track
     * @param format PCM encoding, channels and rate
     * @param scanner destination melody analyzer
     * @throws IOException if reading is canceled or PCM is unsupported
     */
    private static void readRaw(MediaExtractor extractor, MediaFormat format, MelodyScanner scanner) throws IOException {
        int capacity = 65536;
        if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) capacity = Math.max(capacity, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
        ByteBuffer buffer = ByteBuffer.allocateDirect(capacity);
        while (!Thread.currentThread().isInterrupted()) {
            buffer.clear();
            int size = extractor.readSampleData(buffer, 0);
            if (size < 0) return;
            buffer.position(0);
            buffer.limit(size);
            scanner.consume(buffer, format);
            extractor.advance();
        }
        throw new IOException("Audio analysis canceled");
    }

    /**
     * Feed compressed samples into the codec and scan decoded output incrementally.
     * @param extractor source track
     * @param decoder configured and started codec
     * @param scanner destination melody analyzer
     * @throws IOException if decoding is canceled or stalls
     */
    private static void decode(MediaExtractor extractor, MediaCodec decoder, MelodyScanner scanner) throws IOException {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean inputDone = false;
        int idle = 0;
        while (!Thread.currentThread().isInterrupted()) {
            if (!inputDone) {
                int index = decoder.dequeueInputBuffer(BUFFER_WAIT_US);
                if (index >= 0) {
                    ByteBuffer buffer = decoder.getInputBuffer(index);
                    if (buffer == null) throw new IOException("Missing decoder input");
                    buffer.clear();
                    int size = extractor.readSampleData(buffer, 0);
                    inputDone = size < 0;
                    if (inputDone) {
                        decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    } else {
                        decoder.queueInputBuffer(index, 0, size, extractor.getSampleTime(), 0);
                        extractor.advance();
                    }
                }
            }
            int index = decoder.dequeueOutputBuffer(info, BUFFER_WAIT_US);
            if (index < 0) {
                if (++idle > 500) throw new IOException("Audio decoder stalled");
                continue;
            }
            idle = 0;
            try {
                ByteBuffer buffer = decoder.getOutputBuffer(index);
                if (buffer != null && info.size > 0) {
                    buffer.position(info.offset);
                    buffer.limit(info.offset + info.size);
                    scanner.consume(buffer, decoder.getOutputFormat(index));
                }
            } finally {
                decoder.releaseOutputBuffer(index, false);
            }
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
        }
        throw new IOException("Audio analysis canceled");
    }

    /** Keep a rolling PCM window and debounce the extracted melody. */
    private static final class MelodyScanner {
        private static final int HISTORY = 4096;
        private final List<ScoreNote> notes = new ArrayList<>();
        private final float[] ring = new float[HISTORY];
        private final float[] ordered = new float[HISTORY];
        private int rate;
        private long frames;
        private int lastAnalysis;
        private int active = -1;
        private int candidate = -1;
        private int repeats;
        private double activeSince;
        private double candidateSince;

        /**
         * Scan the first channel of an interleaved PCM block.
         * @param buffer PCM bytes for this codec buffer
         * @param format decoder output format including sample rate and channels
         * @throws IOException if the decoder emits an unsupported format
         */
        void consume(ByteBuffer buffer, MediaFormat format) throws IOException {
            int sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            if (rate != 0 && rate != sampleRate) throw new IOException("Changing sample rate");
            rate = sampleRate;
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int encoding = AudioFormat.ENCODING_PCM_16BIT;
            if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) encoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING);
            int sampleBytes;
            switch (encoding) {
                case AudioFormat.ENCODING_PCM_8BIT: sampleBytes = 1; break;
                case AudioFormat.ENCODING_PCM_16BIT: sampleBytes = 2; break;
                case AudioFormat.ENCODING_PCM_FLOAT: sampleBytes = 4; break;
                case AudioFormat.ENCODING_PCM_24BIT_PACKED: sampleBytes = 3; break;
                case AudioFormat.ENCODING_PCM_32BIT: sampleBytes = 4; break;
                default: throw new IOException("Unsupported PCM encoding");
            }
            buffer.order(ByteOrder.nativeOrder());
            int frameBytes = channels * sampleBytes;
            if (frameBytes <= 0) throw new IOException("Missing audio channels");
            while (buffer.remaining() >= frameBytes) {
                int next = buffer.position() + frameBytes;
                float sample;
                switch (encoding) {
                    case AudioFormat.ENCODING_PCM_8BIT: sample = ((buffer.get() & 255) - 128) / 128f; break;
                    case AudioFormat.ENCODING_PCM_FLOAT: sample = buffer.getFloat(); break;
                    case AudioFormat.ENCODING_PCM_24BIT_PACKED:
                        int low = buffer.get() & 255;
                        int middle = buffer.get() & 255;
                        sample = ((buffer.get() << 16) | (middle << 8) | low) / 8388608f;
                        break;
                    case AudioFormat.ENCODING_PCM_32BIT: sample = buffer.getInt() / 2147483648f; break;
                    default: sample = buffer.getShort() / 32768f; break;
                }
                buffer.position(next);
                ring[(int) (frames++ % HISTORY)] = sample;
                if (++lastAnalysis >= Math.max(1, rate / 40)) {
                    lastAnalysis = 0;
                    analyze();
                }
            }
        }

        /** Emit the active note when a replacement pitch or silence stabilizes. */
        private void analyze() {
            int length = (int) Math.min(frames, HISTORY);
            long first = frames - length;
            for (int i = 0; i < length; i++) ordered[i] = ring[(int) ((first + i) % HISTORY)];
            int pitch = NativePitch.melody(ordered, length, rate);
            if (pitch < 0 || pitch > 127) pitch = -1;
            if (pitch != candidate) {
                candidate = pitch;
                candidateSince = Math.max(0, duration() - .025);
                repeats = 0;
            }
            if (++repeats != 3 || candidate == active) return;
            endNote(candidateSince);
            active = candidate;
            activeSince = candidateSince;
        }

        /**
         * Store the active pitch until the next stabilized onset.
         * @param end closing position in source seconds
         */
        private void endNote(double end) {
            if (active >= 0 && end > activeSince) notes.add(new ScoreNote(activeSince, end - activeSince, active));
        }

        /** Return the extracted notes after flushing the final active pitch. */
        List<ScoreNote> result() {
            endNote(duration());
            return notes;
        }

        /** Return the amount of decoded PCM in seconds. */
        double duration() { return rate == 0 ? 0 : frames / (double) rate; }
    }
}
