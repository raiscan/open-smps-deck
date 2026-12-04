package com.opensmpsdeck.project;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ProjectLoopsTest {
    @Test void splitsAtTheLoopStartAndTrimsAtTheLoopEnd() {
        var lead = new Sequence("lead", "Lead", "FM", 24, "voice", 110,
                List.of(new NoteEvent("a", 0, 10, 69), new NoteEvent("b", 12, 10, 72)),
                List.of(new CommandEvent("detune", 4, NativeCommand.DETUNE, List.of(3)),
                        new CommandEvent("tie", 2, NativeCommand.HOLD, List.of()),
                        new CommandEvent("late", 20, NativeCommand.DETUNE, List.of(5))), "RESET");
        var added = new ArrayList<Sequence>();
        // Loop from tick 30 (6 ticks into the second iteration) to tick 80.
        var clips = ProjectLoops.prepare(new LoopPoints(30, 80),
                List.of(new Clip("c", "lead", "FM1", 0, 120)), Map.of("lead", lead), added);
        assertEquals(List.of(new Clip("c", "lead", "FM1", 0, 30),
                new Clip("c~loop30", "lead~loop6", "FM1", 30, 18),
                new Clip("c~loop30-rest", "lead", "FM1", 48, 32)), clips);
        var slice = added.getFirst();
        assertEquals(18, slice.lengthTicks());
        // The note sounding across the cut attacks again; later notes shift.
        assertEquals(List.of(new NoteEvent("a~loop", 0, 4, 69), new NoteEvent("b", 6, 10, 72)), slice.notes());
        // Earlier state replays at the start; a hold that applied before the cut does not.
        assertEquals(List.of("detune@0", "late@14"), slice.commands().stream().map(c -> c.id() + "@" + c.tick()).toList());
    }

    @Test void clipsOutsideTheLoopStartAreOnlyTrimmed() {
        var added = new ArrayList<Sequence>();
        var tone = new Sequence("tone", "Tone", "PSG", 8, null, 100, List.of(), List.of(), "RESET");
        var clips = ProjectLoops.prepare(new LoopPoints(16, 40), List.of(
                new Clip("before", "tone", "PSG1", 0, 16), new Clip("across", "tone", "PSG2", 16, 40),
                new Clip("after", "tone", "PSG3", 48, 8)), Map.of("tone", tone), added);
        assertEquals(List.of(new Clip("before", "tone", "PSG1", 0, 16), new Clip("across", "tone", "PSG2", 16, 24)), clips);
        assertTrue(added.isEmpty());
    }

    @Test void entryCopyDropsMutedAttacksAndRejoinsWhereTheMuteEnds() {
        var run = new Sequence("run", "Run", "FM", 32, "voice", 110,
                List.of(new NoteEvent("r1", 0, 4, 74), new NoteEvent("r2", 4, 4, 79), new NoteEvent("low", 12, 8, 50)),
                List.of(), "RESET");
        var added = new ArrayList<Sequence>();
        var loop = new LoopPoints(0, 64, List.of(new LoopPoints.Mute("FM1", 0, 8)));
        var prepared = ProjectLoops.prepareWithEntries(loop, List.of(new Clip("c", "run", "FM1", 0, 64)),
                Map.of("run", run), added);
        // The main stream splits where the channel rejoins.
        assertEquals(List.of(new Clip("c", "run", "FM1", 0, 8), new Clip("c~loop8", "run~cont8", "FM1", 8, 24),
                new Clip("c~loop8-rest", "run", "FM1", 32, 32)), prepared.clips());
        var entry = prepared.entries().get("FM1");
        assertEquals(1, entry.size());
        assertEquals(new Clip("c~entry0", "run~entry0", "FM1", 0, 8), entry.getFirst());
        var copy = added.stream().filter(s -> s.id().equals("run~entry0")).findFirst().orElseThrow();
        assertEquals(List.of("low"), copy.notes().stream().map(NoteEvent::id).toList());
        assertNull(prepared.entries().get("FM2"));
    }
}
