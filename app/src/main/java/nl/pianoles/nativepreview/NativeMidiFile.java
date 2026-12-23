package nl.pianoles.nativepreview;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Decode Standard MIDI files into the native piano synthesizer's note tracks. */
final class NativeMidiFile {
    static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final int HEADER = 0x4d546864;
    private static final int TRACK = 0x4d54726b;
    private static final int DEFAULT_TEMPO = 500000;

    /** Prevent construction of the stateless parser. */
    private NativeMidiFile() {}

    /**
     * Parse a format 0 or 1 score, including its original tempo and simultaneous notes.
     * @param bytes original file bytes bounded by MAX_BYTES
     * @return full playback and a highest-note practice line
     * @throws IOException if the file is unsupported, malformed or empty
     */
    static NativeScoreLibrary.Score read(byte[] bytes) throws IOException {
        if (bytes.length > MAX_BYTES) throw new IOException("MIDI file is too large");
        Reader input = new Reader(ByteBuffer.wrap(bytes));
        List<Note> notes = new ArrayList<>();
        List<Tempo> tempos = new ArrayList<>();
        if (input.integer() != HEADER) throw new IOException("Missing MIDI header");
        Reader header = input.chunk(input.integer());
        int format = header.word();
        int count = header.word();
        int division = header.word();
        if (format > 1 || count == 0 || division == 0) throw new IOException("Unsupported MIDI format");
        for (int index = 0; index < count; index++) {
            if (input.integer() != TRACK) throw new IOException("Missing MIDI track");
            collect(input.chunk(input.integer()), notes, tempos);
        }
        if (notes.isEmpty()) throw new IOException("No playable MIDI notes");
        return buildScore(notes, new Clock(division, tempos));
    }

    /**
     * Read events within one bounded track and resolve note-on/note-off pairs.
     * @param track bounded input for this track alone
     * @param notes destination for completed notes
     * @param tempos destination for tempo changes
     */
    private static void collect(Reader track, List<Note> notes, List<Tempo> tempos) throws IOException {
        Map<Integer, ArrayDeque<Note>> held = new HashMap<>();
        long tick = 0;
        int running = 0;
        while (track.remaining() > 0) {
            tick += track.variable();
            int status = track.readByte();
            if (status < 128) {
                if (running == 0) throw new IOException("Missing MIDI running status");
                track.rewindByte();
                status = running;
            }
            if (status == 255) {
                running = 0;
                int type = track.readByte();
                Reader payload = track.chunk(track.variable());
                if (type == 47) return;
                if (type == 81 && payload.remaining() == 3) {
                    int tempo = payload.readByte() * 65536 + payload.readByte() * 256 + payload.readByte();
                    if (tempo > 0) tempos.add(new Tempo(tick, tempo, 0));
                }
            } else if (status == 240 || status == 247) {
                running = 0;
                track.skip(track.variable());
            } else {
                if (status >= 240) throw new IOException("Unsupported MIDI status");
                running = status;
                readChannel(track, status, tick, held, notes);
            }
        }
    }

    /**
     * Read a channel message and retain only timed note attacks and releases.
     * @param track current event input
     * @param status status byte containing command and channel
     * @param tick absolute event tick
     * @param held outstanding notes indexed by channel and pitch
     * @param notes completed notes
     */
    private static void readChannel(Reader track, int status, long tick,
            Map<Integer, ArrayDeque<Note>> held, List<Note> notes) throws IOException {
        int command = status >> 4;
        int pitch = track.readByte();
        if (pitch > 127) throw new IOException("Invalid MIDI channel data");
        if (command == 12 || command == 13) return;
        int velocity = track.readByte();
        if (velocity > 127) throw new IOException("Invalid MIDI channel data");
        if (command != 8 && command != 9) return;
        int key = (status & 15) * 128 + pitch;
        if (command == 9 && velocity > 0) {
            if (!held.containsKey(key)) held.put(key, new ArrayDeque<>());
            held.get(key).add(new Note(tick, pitch, velocity));
            return;
        }
        ArrayDeque<Note> pending = held.get(key);
        if (pending == null) return;
        Note note = pending.poll();
        if (note == null || note.tick >= tick) return;
        note.end = tick;
        notes.add(note);
    }

    /**
     * Translate completed MIDI events to timed native notes and choose one pitch per attack.
     * @param notes completed notes in track order
     * @param clock tick conversion including tempo changes
     * @return score with a full piano rendition and a single-note arrangement
     */
    private static NativeScoreLibrary.Score buildScore(List<Note> notes, Clock clock) {
        List<ScoreNote> played = new ArrayList<>();
        List<ScoreNote> melody = new ArrayList<>();
        notes.sort(Comparator.comparingLong(Note::tick).thenComparing(Comparator.comparingInt(Note::pitch).reversed()));
        long previous = -1;
        double end = 0;
        for (Note note : notes) {
            double start = clock.seconds(note.tick);
            double duration = Math.max(.01, clock.seconds(note.end) - start);
            ScoreNote performed = new ScoreNote(start, duration, note.pitch, note.velocity, false);
            played.add(performed);
            if (note.tick != previous) melody.add(performed);
            previous = note.tick;
            end = Math.max(end, start + duration);
        }
        return new NativeScoreLibrary.Score(melody, Collections.emptyList(), played, end, Collections.emptyList());
    }

    /** Hold one MIDI note while waiting for its corresponding release. */
    private static final class Note {
        final long tick;
        final int pitch;
        final int velocity;
        long end;

        /** Create the pending note from its attack tick, MIDI pitch and velocity. */
        Note(long tick, int pitch, int velocity) {
            this.tick = tick;
            this.pitch = pitch;
            this.velocity = velocity;
        }

        /** @return attack tick for ordering notes */
        long tick() { return tick; }

        /** @return pitch for choosing the highest simultaneous note */
        int pitch() { return pitch; }
    }

    /** Store a tempo event or a precomputed conversion segment. */
    private static final class Tempo {
        final long tick;
        final int microsPerBeat;
        final double elapsed;

        /** Store a tick position, beat length in microseconds and elapsed seconds. */
        Tempo(long tick, int microsPerBeat, double elapsed) {
            this.tick = tick;
            this.microsPerBeat = microsPerBeat;
            this.elapsed = elapsed;
        }

        /** @return tick used to order tempo events */
        long tick() { return tick; }
    }

    /** Convert Standard MIDI timing to seconds without accumulating per-note rounding error. */
    private static final class Clock {
        private final List<Tempo> segments = new ArrayList<>();
        private final double ticksPerSecond;
        private final int division;

        /**
         * Precalculate segment origins for PPQ timing or select a constant SMPTE clock.
         * @param division encoded MIDI timing division
         * @param changes tempo events, ignored for SMPTE division
         */
        Clock(int division, List<Tempo> changes) throws IOException {
            this.division = division;
            if ((division & 32768) != 0) {
                int fps = 256 - (division >> 8);
                double frames = fps == 29 ? 30000.0 / 1001 : fps;
                ticksPerSecond = frames * (division & 255);
                if (ticksPerSecond == 0) throw new IOException("Invalid MIDI time division");
                return;
            }
            ticksPerSecond = 0;
            Tempo previous = new Tempo(0, DEFAULT_TEMPO, 0);
            segments.add(previous);
            changes.sort(Comparator.comparingLong(Tempo::tick));
            for (Tempo change : changes) {
                previous = new Tempo(change.tick, change.microsPerBeat, elapsed(previous, change.tick));
                segments.add(previous);
            }
        }

        /**
         * Convert one timestamp by finding the latest applicable tempo segment.
         * @param tick absolute MIDI position
         * @return elapsed seconds
         */
        double seconds(long tick) {
            if (ticksPerSecond > 0) return tick / ticksPerSecond;
            int low = 0;
            int high = segments.size();
            while (low + 1 < high) {
                int middle = (low + high) / 2;
                if (segments.get(middle).tick <= tick) low = middle;
                else high = middle;
            }
            return elapsed(segments.get(low), tick);
        }

        /**
         * Measure a tick using a segment's start time and constant tempo.
         * @param segment active tempo segment
         * @param tick absolute MIDI position
         * @return elapsed seconds
         */
        private double elapsed(Tempo segment, long tick) {
            return segment.elapsed + (tick - segment.tick) * (double) segment.microsPerBeat / division / 1000000;
        }
    }

    /** Read big-endian and variable-length values inside a bounded MIDI chunk. */
    private static final class Reader {
        private final ByteBuffer buffer;

        /** @param buffer view of the bytes belonging to this chunk */
        Reader(ByteBuffer buffer) { this.buffer = buffer; }

        /** @return unread bytes within this chunk */
        int remaining() { return buffer.remaining(); }

        /** Check the next byte count before advancing or reading. */
        void require(int length) throws IOException {
            if (length < 0 || length > remaining()) throw new IOException("Truncated MIDI file");
        }

        /** @return unsigned next byte */
        int readByte() throws IOException {
            require(1);
            return buffer.get() & 255;
        }

        /** Return the unsigned 16-bit header value. */
        int word() throws IOException {
            require(2);
            return buffer.getShort() & 65535;
        }

        /** Read a 32-bit identifier or chunk length. */
        int integer() throws IOException {
            require(4);
            return buffer.getInt();
        }

        /** Reuse a data byte consumed while testing for an explicit running-status byte. */
        void rewindByte() { buffer.position(buffer.position() - 1); }

        /** Advance past the requested number of data bytes. */
        void skip(int length) throws IOException {
            require(length);
            buffer.position(buffer.position() + length);
        }

        /** Return a bounded child reader and advance the enclosing chunk. */
        Reader chunk(int length) throws IOException {
            require(length);
            ByteBuffer contents = buffer.slice();
            contents.limit(length);
            skip(length);
            return new Reader(contents);
        }

        /** Decode a MIDI integer of at most four variable-length bytes. */
        int variable() throws IOException {
            int value = 0;
            for (int index = 0; index < 4; index++) {
                int next = readByte();
                value = value * 128 + (next & 127);
                if (next < 128) return value;
            }
            throw new IOException("Invalid MIDI variable-length integer");
        }
    }
}
