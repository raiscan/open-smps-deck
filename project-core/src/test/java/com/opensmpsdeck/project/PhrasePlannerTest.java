package com.opensmpsdeck.project;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static com.opensmpsdeck.project.ProjectCompiler.Encoding.LINEAR;
import static com.opensmpsdeck.project.ProjectCompilerTest.*;
import static org.junit.jupiter.api.Assertions.*;

class PhrasePlannerTest {
    /** Use a distinct pickup to keep clip setup out of the repeating part. */
    private static StudioProject riff(int[] motif, int... endings) {
        var notes = new ArrayList<NoteEvent>();
        notes.add(new NoteEvent("pickup", 0, 1, 48));
        for (int ending : endings) {
            for (int pitch : motif) notes.add(new NoteEvent("n" + notes.size(), notes.size(), 1, pitch));
            notes.add(new NoteEvent("n" + notes.size(), notes.size(), 1, ending));
        }
        var phrase = sequence("riff", "FM", notes.size(), notes);
        return project(List.of(phrase), List.of(new Clip("c", "riff", "FM1", 0, notes.size())));
    }

    @Test void threeSitesCanPayForASixByteBodyWhereTwoCannot() {
        int[] motif = {60, 67, 65};
        var twice = riff(motif, 72, 73);
        assertArrayEquals(ProjectCompiler.compile(twice, LINEAR), ProjectCompiler.compile(twice));
        var song = riff(motif, 72, 73, 74);
        var layout = ProjectCompiler.compileArrangementLayout(song);
        byte[] bank = layout.bytes();
        assertEquals(ProjectCompiler.compile(song, LINEAR).length - 2, bank.length);
        int main = word(bank, 10) + 10; // Reset and pickup.
        int body = main + 3 * 5 + 1; // Three calls with different endings, then stop.
        for (int at = main; at < body - 1; at += 5) {
            assertEquals(0xF8, bank[at] & 255);
            assertEquals(body, word(bank, at + 1));
            assertTrue(layout.relocations().contains(at + 1));
        }
        assertArrayEquals(bytes(0xF2, 0xB1, 1, 0xB8, 1, 0xB6, 1, 0xF9),
                Arrays.copyOfRange(bank, body - 1, word(bank, 0)));
        assertArrayEquals(bank, ProjectCompiler.compile(song));
    }

    @Test void skipAnExtraPairOfCallsThatWouldSaveJustOneByte() {
        // A five-site riff makes the short search win. One four-note
        // pair costs two round trips for a byte. Another becomes just
        // as poor a deal once the riff takes one of its three sites.
        int[] melody = {48,
                60, 62, 64, 76, 81,
                60, 62, 64, 75, 82,
                60, 62, 64, 77, 83,
                60, 62, 64, 78, 84,
                60, 62, 64, 79, 85,
                55, 56, 57, 58, 86,
                55, 56, 57, 58, 87,
                76, 81, 60, 62, 91,
                76, 81, 60, 62, 92};
        var notes = new ArrayList<NoteEvent>();
        for (int pitch : melody) notes.add(new NoteEvent("n" + notes.size(), notes.size(), 1, pitch));
        var phrase = sequence("s", "FM", notes.size(), notes);
        var song = project(List.of(phrase), List.of(new Clip("c", "s", "FM1", 0, notes.size())));
        var layout = ProjectCompiler.compileArrangementLayout(song);
        // 5 x 6 bytes become 5 x 3 bytes plus 7 bytes for the routine.
        assertEquals(ProjectCompiler.compile(song, LINEAR).length - 8, layout.bytes().length);
        assertEquals(5, layout.relocations().stream().filter(at -> at >= 14).count());
    }

    @Test void aSharedFigureCanBeatSeveralLocalLoops() {
        // Each run of four notes would save only one byte with F7.
        var song = riff(new int[]{60, 60, 60, 60, 67, 65}, 72, 73, 74, 75, 76);
        byte[] bank = ProjectCompiler.compile(song);
        assertEquals(ProjectCompiler.compile(song, LINEAR).length - (5 * (12 - 3) - 13), bank.length);
        assertEquals(0xF8, bank[word(bank, 10) + 10] & 255);
    }

    @Test void repriceOverlapsAndMoveTheRoutineToItsFirstRemainingUse() {
        // The first two sites are better as one long phrase. Three sites
        // remain for the short one, whose first occurrence has now moved.
        var notes = new ArrayList<NoteEvent>();
        notes.add(new NoteEvent("pickup", 0, 1, 48));
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < (i < 2 ? 8 : 3); j++)
                notes.add(new NoteEvent("n" + notes.size(), notes.size(), 1, 60 + j));
            notes.add(new NoteEvent("n" + notes.size(), notes.size(), 1, 72 + i));
        }
        var phrase = sequence("s", "FM", notes.size(), notes);
        var song = project(List.of(phrase), List.of(new Clip("clip", "s", "FM1", 0, notes.size())));
        byte[] bank = ProjectCompiler.compile(song);
        assertEquals(ProjectCompiler.compile(song, LINEAR).length - 9 - 2, bank.length);
        int main = word(bank, 10) + 10;
        int first = main + 5 * 5 + 1;
        for (int i = 0; i < 5; i++) {
            int call = main + 5 * i;
            assertEquals(0xF8, bank[call] & 255);
            assertEquals(i < 2 ? first : first + 17, word(bank, call + 1));
        }
    }

    @Test void keepEfficientLoopsEvenWhenMoreCallsWouldCostFewerBytes() {
        // Three repeats of ten bytes save exactly half with F7. Calling
        // a single shared body at all twelve sites would save even more.
        int[] line = new int[15];
        Arrays.setAll(line, i -> 60 + i % 5);
        var song = riff(line, 72, 73, 74, 75);
        byte[] bank = ProjectCompiler.compile(song);
        assertEquals(ProjectCompiler.compile(song, LINEAR).length - 4 * 15, bank.length);
        int main = word(bank, 10) + 10;
        for (int i = 0; i < 4; i++) {
            int start = main + 17 * i;
            assertEquals(0xF7, bank[start + 10] & 255);
            assertEquals(3, bank[start + 12] & 255);
            assertEquals(start, word(bank, start + 13));
        }
    }

    @Test void threeNotePhrasesWithUniqueEndingsFitAcrossMultipleWindows() {
        var notes = new ArrayList<NoteEvent>();
        int tick = 0;
        for (int i = 0; i < 4500; i++) {
            for (int pitch : new int[]{60, 67, 65})
                notes.add(new NoteEvent("n" + notes.size(), tick++, 1, pitch));
            int duration = 2 + i / 50;
            notes.add(new NoteEvent("n" + notes.size(), tick, duration, 40 + i % 50));
            tick += duration;
        }
        var song = project(List.of(sequence("s", "FM", tick, notes)),
                List.of(new Clip("c", "s", "FM1", 0, tick)));
        assertThrows(ProjectCompiler.BankLimitException.class, () -> ProjectCompiler.compile(song, LINEAR));
        var layout = ProjectCompiler.compileArrangementLayout(song);
        assertTrue(layout.bytes().length < 23_000);
        // One shared body per window. The first note carries the clip reset.
        assertEquals(4499, layout.relocations().stream().filter(at -> at >= 14).count());
        assertArrayEquals(layout.bytes(), ProjectCompiler.compile(song));
    }

    @Test void shortSingleHitsStayInlineEvenWhenASeparateCallWouldSaveSpace() {
        // One repeating hit (two controls, note, duration) between unique
        // hits would save space but add a return at each different accent.
        var notes = new ArrayList<NoteEvent>();
        var controls = new ArrayList<CommandEvent>();
        for (int tick = 0; tick < 16; tick++) {
            boolean repeated = tick % 2 == 1;
            notes.add(new NoteEvent("n" + tick, tick, 1, repeated ? 72 : 45 + tick));
            if (repeated) {
                controls.add(new CommandEvent("v" + tick, tick, NativeCommand.VOLUME, List.of(80)));
                controls.add(new CommandEvent("d" + tick, tick, NativeCommand.DETUNE, List.of(4)));
            }
        }
        var line = new Sequence("s", "Hits", "PSG", 16, null, 96, notes, controls, "CARRY");
        var song = new StudioProject(2, "Hits", "S3K", 24, 0, List.of(), List.of(line),
                List.of(new Clip("clip", "s", "PSG3", 0, 16)), TargetGame.S3K, null);
        assertArrayEquals(ProjectCompiler.compile(song, LINEAR), ProjectCompiler.compile(song));
    }

    @Test void theLongerPairSearchStillWinsOnLongMelodies() {
        int[] line = new int[40];
        Arrays.setAll(line, i -> 51 + i);
        var song = riff(line, 95, 96);
        // One 80-byte shared body beats any collection of shorter calls.
        assertEquals(ProjectCompiler.compile(song, LINEAR).length - 73, ProjectCompiler.compile(song).length);
    }
}
