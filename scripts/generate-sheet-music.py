#!/usr/bin/env python3
"""Build offline practice notation from the catalog and its aligned source clocks."""

import json
from bisect import bisect_left, bisect_right
from collections import defaultdict
from pathlib import Path


SCRIPTS = Path(__file__).resolve().parent
ASSETS = SCRIPTS.parent / "app/src/main/assets/songs"
UNITS = 8
VALUES = (48, 32, 24, 16, 12, 8, 6, 4, 3, 2, 1)
SHARP_ORDER = (3, 0, 4, 1, 5, 2, 6)
FLAT_ORDER = tuple(reversed(SHARP_ORDER))
SHARP_LETTERS = (0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6)
FLAT_LETTERS = (0, 1, 1, 2, 2, 3, 4, 4, 5, 5, 6, 6)
ALTERED = {1, 3, 6, 8, 10}


def packed(values, width):
    """Iterate complete fixed-width rows in a bundled event array."""
    return zip(*(iter(values),) * width)


def arrangements(score):
    """Yield practice pitches and durations for every supported hand or phrase selection."""
    solo_staves = [score.get("soloClef", "treble")]
    melody = [(start, length, pitch, 0) for start, length, pitch in packed(score["targets"], 3)]
    performed = list(packed(score.get("playback", []), 4))
    duration = {(start, pitch): length for start, length, pitch, _ in performed}
    hands = [
        (start, duration.get((start, pitch), 45 if staff else 15), pitch, staff)
        for start, left, right in packed(score.get("handTargets", []), 3)
        for pitch, staff in [(right, 0), (left, 1)]
        if pitch
    ]
    if performed:
        full = [(start, length, pitch, int(pitch < 60)) for start, length, pitch, _ in performed]
    else:
        # Match the synthesized whole-piece track. Web also offers its one-hand
        # melodic track as the full practice track for these legacy scores.
        full = melody
    score_end = max(start + length for start, length, _, _ in full)
    yield "one", melody, solo_staves, 0, score_end, True
    if hands:
        yield "two", hands, ["treble", "bass"], 0, score_end, True
    full_staves = ["treble", "bass"] if performed else solo_staves
    yield "full", full, full_staves, 0, score_end, not performed
    for index, phrase in enumerate(score.get("practicePhrases", [])):
        start, end = phrase["start"], phrase["end"]
        if not hands:
            notes = [(time, min(length, end - time), pitch, 0)
                     for time, length, pitch, _ in melody if start <= time < end]
            yield f"{index}:right", notes, solo_staves, start, end, True
            continue
        selected = [(time, min(length, end - time), pitch, staff)
                    for time, length, pitch, staff in hands if start <= time < end]
        for step, staves in [("right", ["treble"]), ("left", ["bass"]), ("both", ["treble", "bass"])]:
            notes = selected
            if step != "both":
                active = int(step == "left")
                notes = [(time, length, pitch, 0) for time, length, pitch, staff in selected if staff == active]
            if notes:
                yield f"{index}:{step}", notes, staves, start, end, True


def expand_bars(rows):
    """Build one monotonically increasing subdivision clock from compact source bars."""
    starts = [entry[4] for entry in rows]
    clock = []
    bars = []
    for index, (numerator, denominator, key, count, start, end, *interior) in enumerate(rows):
        times = [start, *interior[0], end] if interior else [start + (end - start) * i / count for i in range(count + 1)]
        if index + 1 < len(rows):
            next_start = starts[index + 1]
            # A catalog loop can start before the source's final bar line or
            # leave an extra rest between repeats. Join at the actual restart.
            times = [time for time in times if time < next_start - 0.001] + [next_start]
        if len(times) < 2:
            continue
        first = len(clock)
        clock.extend(times[:-1])
        bars.append((first, len(clock), numerator, denominator, key))
    clock.append(times[-1])
    assert all(left < right for left, right in zip(clock, clock[1:]))
    return bars, clock


def nearest(clock, time):
    """Return the nearest written subdivision to an original audio timestamp."""
    right = bisect_left(clock, time)
    if not right:
        return 0
    if right == len(clock) or time - clock[right - 1] <= clock[right] - time:
        return right - 1
    return right


def chunks(length, offset, rests=False):
    """Split a measured duration into conventional note or rest values."""
    while length:
        value = next(value for value in VALUES if value <= length
                     and (not rests or value <= UNITS or offset % UNITS == 0))
        yield offset, value
        offset += value
        length -= value


def staff_notes(source, clock, monophonic):
    """Project attacks onto the note grid while retaining exact playback timestamps."""
    ends = {}
    for at, duration, pitch in source:
        ends[at, pitch] = max(ends.get((at, pitch), 0), at + duration)
    notes = sorted((min(len(clock) - 2, nearest(clock, at)),
                    nearest(clock, end), pitch, at) for (at, pitch), end in ends.items())
    result = []
    for index, (start, end, pitch, attack) in enumerate(notes):
        end = max(start + 1, end)
        if monophonic and index + 1 < len(notes):
            next_start = notes[index + 1][0]
            if next_start > start:
                end = min(end, next_start)
        result.append((start, end, pitch, attack))
    return result


def symbols_for_staff(notes, clef, signature, measure, first, last):
    """Write pitched values, ties, rests and key-appropriate accidentals for one staff."""
    symbols = []
    occupied = [False] * (last - first)
    letters = FLAT_LETTERS if signature < 0 else SHARP_LETTERS
    direction = -1 if signature < 0 else 1
    for start, end, pitch, attack in notes:
        if start >= last:
            break
        lower, upper = max(start, first), min(end, last)
        if lower >= upper:
            continue
        for tick in range(lower, upper):
            occupied[tick - first] = True
        octave, chroma = divmod(pitch, 12)
        step = (octave - 1) * 7 + letters[chroma] - (30 if clef == "treble" else 18)
        actual = direction if chroma in ALTERED else 0
        for offset, value in chunks(upper - lower, lower - measure):
            position = offset + measure
            symbols.append([offset, step, actual, value, pitch,
                            int(position + value < end), attack if position == start else -1])
    index = 0
    while index < len(occupied):
        if occupied[index]:
            index += 1
            continue
        stop = index + 1
        while stop < len(occupied) and not occupied[stop]:
            stop += 1
        for offset, length in chunks(stop - index, first + index - measure, rests=True):
            symbols.append([offset, 4, 0, length, -1, 0, -1])
        index = stop
    altered = (FLAT_ORDER if signature < 0 else SHARP_ORDER)[:abs(signature)]
    accidentals = {}
    symbols.sort(key=lambda symbol: (symbol[0], symbol[1]))
    for symbol in symbols:
        pitch = symbol[4]
        if pitch < 0:
            continue
        step = symbol[1]
        expected = accidentals.get(step, direction if letters[pitch % 12] in altered else 0)
        actual = symbol[2]
        shown = 0
        if symbol[6] >= 0 and actual != expected:
            shown = actual if actual else 2
            accidentals[step] = actual
        symbol[2] = shown
    return symbols


def make_layout(notes, staves, start, end, monophonic, bars, clock, synthesized):
    """Engrave one reachable arrangement and verify that every exact attack survives."""
    start_tick = nearest(clock, start)
    end_tick = nearest(clock, end)
    tracks = defaultdict(list)
    for attack, duration, pitch, staff in notes:
        tracks[staff].append((attack, duration, pitch))
    tracks = {staff: staff_notes(tracks[staff], clock, monophonic) for staff in range(len(staves))}
    end_tick = max(end_tick, max(note[1] for track in tracks.values() for note in track))
    measures = []
    for index, (measure, stop, numerator, denominator, signature) in enumerate(bars, 1):
        first = max(start_tick, measure)
        last = min(end_tick, stop)
        if last <= first:
            continue
        symbols = []
        for staff, clef in enumerate(staves):
            for symbol in symbols_for_staff(tracks[staff], clef, signature, measure, first, last):
                symbols.append([staff, *symbol])
        spread_attacks(symbols, stop - measure)
        at, until = round(clock[measure] - start), round(clock[stop] - start)
        grid = [round(time - start, 2) for time in clock[measure:stop + 1]]
        units = stop - measure
        clock_data = []
        # Synthesized songs have no recorded tempo map to mask rounding of
        # fractional bar lengths. Keep their precise subdivisions, aligning an
        # excerpt's first attack to zero when its timestamp rounded up or down.
        if synthesized and (grid[0] != at or grid[-1] != until):
            clock_data = [0 if abs(time) <= .5 else time for time in grid]
        elif any(abs(t - (at + (until - at) * i / units)) > 1 for i, t in enumerate(grid)):
            clock_data = grid
        row = [index, at, until, symbols, numerator, denominator, signature, units, clock_data]
        # An empty sliver between movements (e.g. BWV 850) is a real pause
        # but not a new downbeat. Keep its written rest and measure number.
        # Only mark a clipped internal bar, never a pickup or a timed attack.
        if (index > 1 and index < len(bars) and units * denominator < 16
                and symbols and all(symbol[5] < 0 for symbol in symbols)):
            row.append({"silentTransition": True})
        measures.append(row)
    displayed = {(symbol[7], symbol[5]) for measure in measures for symbol in measure[3] if symbol[7] >= 0}
    expected = {(attack, pitch) for attack, _, pitch, _ in notes}
    assert displayed == expected, (sorted(expected - displayed)[:8], sorted(displayed - expected)[:8])
    return {"staves": staves, "measures": measures}


def spread_attacks(symbols, units):
    """Keep separately played attacks legible when they quantize to the same slot."""
    by_offset = defaultdict(set)
    for symbol in symbols:
        if symbol[7] >= 0:
            by_offset[symbol[1]].add(symbol[7])
    positions = {}
    for offset, attacks in by_offset.items():
        if len(attacks) < 2:
            continue
        ordered = sorted(attacks)
        first = max(0, offset - 0.4)
        last = min(units - 0.1, offset + 0.4)
        for index, attack in enumerate(ordered):
            positions[offset, attack] = round(first + (last - first) * index / (len(ordered) - 1), 3)
    for symbol in symbols:
        position = positions.get((symbol[1], symbol[7]))
        if position is not None:
            symbol.append(position)


def main():
    """Refresh the notation field and leave the authored score and source data intact."""
    timing = json.loads((SCRIPTS / "catalog-notation-timing.json").read_text())
    for song, rows in timing.items():
        path = ASSETS / f"{song}.json"
        text = path.read_text().rstrip()
        if '\n  "sheetMusic":' in text:
            text = text.split(',\n  "sheetMusic":', 1)[0] + "\n}"
        score = json.loads(text)
        bars, clock = expand_bars(rows)
        layouts = {}
        for key, notes, staves, start, end, mono in arrangements(score):
            try:
                layouts[key] = make_layout(notes, staves, start, end, mono, bars, clock, not score.get("playback"))
            except AssertionError as error:
                raise ValueError(f"{song}, {key}: notation must retain every practice attack") from error
        numerator, denominator, signature = rows[0][:3]
        header = f'"meter":{numerator},"denominator":{denominator},"sharps":{signature},"units":{rows[0][3]}'
        lines = []
        for key, layout in layouts.items():
            measures = ",\n".join("        " + json.dumps(row, separators=(",", ":")) for row in layout["measures"])
            staves = json.dumps(layout["staves"], separators=(",", ":"))
            lines.append(f'      "{key}":{{"staves":{staves},"measures":[\n{measures}\n      ]}}')
        path.write_text(text[:-1].rstrip() + ',\n  "sheetMusic": {' + header + ',\n    "layouts": {\n'
                        + ",\n".join(lines) + "\n    }\n  }\n}\n")


if __name__ == "__main__":
    main()
