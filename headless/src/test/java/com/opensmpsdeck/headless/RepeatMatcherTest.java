package com.opensmpsdeck.headless;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static com.opensmpsdeck.headless.ReconstructionStages.Note;
import static com.opensmpsdeck.headless.ReconstructionStructure.Bar;
import static org.junit.jupiter.api.Assertions.*;

class RepeatMatcherTest {
    private static final List<Bar> PAIR = bars(2, 2);

    private static List<RepeatMatcher.Gap> find(List<Bar> bars, List<Note> notes, int part, int length,
                                                String from, String to, int limit) {
        return RepeatMatcher.search(bars, notes, part, length, from, to, limit).gaps();
    }

    @Test void distinguishesAnIntactRepeatFromNoEvidence() {
        var notes = new ArrayList<Note>();
        riff(notes, 0, 64);
        riff(notes, 1, 64);
        var intact = RepeatMatcher.search(PAIR, notes, 0, 1, null, null, 2);
        assertEquals(1, intact.comparedPairs());
        assertEquals(1, intact.strongPairs());
        assertEquals(1, intact.allAttacksMatched());
        assertEquals(5, intact.best().matched());
        assertTrue(intact.gaps().isEmpty());
        var transposed = notes.stream().map(n -> n.start() < 2 ? n : note(n.id(), n.start(), n.pitch() + 12)).toList();
        var different = RepeatMatcher.search(PAIR, transposed, 0, 1, "b1", "b2", 2);
        assertEquals(1, different.comparedPairs());
        assertFalse(different.best().strong());
        assertEquals(0, different.best().matched());
        var empty = RepeatMatcher.search(PAIR, List.of(), 0, 1, null, null, 2);
        assertEquals(0, empty.comparedPairs());
        assertNull(empty.best());
    }

    @Test void twoConnectedPickupNotesCanUseTheDownbeatAsAnAnchor() {
        var notes = new ArrayList<Note>();
        for (var t : new double[]{.05, .55, .90, 2.02, 2.54}) {
            notes.add(note("first-" + t, t, 31));
            notes.add(note("second-" + t, t + 4, 31));
        }
        notes.add(new Note("g", 0, 1.54, 1.78, 55, 88, "midi", 1));
        notes.add(new Note("f", 0, 1.78, 2.02, 53, 84, "midi", 1));
        var result = find(bars(2, 2, 2, 2), notes, 0, 2, "b1", "b3", 10);
        assertEquals(List.of("g", "f"), eligible(result).stream().map(g -> g.donor().id()).toList());
    }

    @Test void twoPassesRecoverInteriorAttacksDespiteDynamicsAndAChangedAnswer() {
        var notes = new ArrayList<Note>();
        int[] pitches = {50, 71, 62, 71, 67, 71, 60, 64};
        for (int i = 0; i < pitches.length; i++) {
            double time = .10 + i * .25;
            notes.add(new Note("loud-" + i, 0, time, time + .15, pitches[i], 125, "midi", 1));
            if (i != 1 && i != 5)
                notes.add(new Note("quiet-" + i, 0, time + 2.02, time + 2.17,
                        i == 7 ? 66 : pitches[i], 4, "midi", 1));
            notes.add(new Note("other-" + i, 1, time + 2, time + 2.15, pitches[i], 100, "midi", 1));
        }
        var result = find(PAIR, notes, 0, 1, null, null, 20);
        assertEquals(List.of("loud-1", "loud-5"), eligible(result).stream().map(g -> g.donor().id()).toList());
        var gap = result.getFirst();
        assertEquals(2.35, gap.start(), 1e-8);
        assertEquals(2.50, gap.end(), 1e-8);
        assertEquals(5, gap.evidence().matched());
        assertEquals(8, gap.evidence().donorNotes());
        assertEquals(6, gap.evidence().targetNotes());
        assertEquals(10.0 / 14, gap.evidence().similarity(), 1e-8);
        assertEquals(20, gap.evidence().timingErrorMs(), 1e-8);
        assertTrue(result.stream().anyMatch(g -> g.donor().id().equals("loud-7")
                && "conflicting-pitch".equals(g.blockedReason())));
        assertEquals(List.of(gap), find(PAIR, notes, 0, 1, null, null, 1));
        assertTrue(find(PAIR, notes, 1, 1, null, null, 20).isEmpty());
    }

    @Test void searchesEveryBarOffsetAndMapsBothEndsThroughTheLocalTempo() {
        var bars = bars(1, 2, 1, 1, 1.5, 3.5);
        var notes = List.of(
                note("a", 1.25, 60), note("b", 1.75, 62), note("c", 2.25, 64),
                new Note("gap", 0, 2.875, 3.25, 71, 80, "midi", 1),
                note("d", 3.375, 65), note("e", 3.75, 66),
                note("u", 5.1875, 60), note("v", 5.5625, 62), note("w", 5.9375, 64),
                note("x", 7.8125, 65), note("y", 9.125, 66));
        var result = find(bars, notes, 0, 2, null, null, 20);
        assertEquals(1, eligible(result).size(), result::toString);
        var gap = result.getFirst();
        assertEquals("gap", gap.donor().id());
        assertEquals(6.40625, gap.start(), 1e-8);
        assertEquals(7.375, gap.end(), 1e-8);
        assertEquals(List.of("b2", "b3"), gap.evidence().fromBars());
        assertEquals(List.of("b5", "b6"), gap.evidence().toBars());
        assertEquals("b2", gap.evidence().donorBar());
        assertEquals("b5", gap.evidence().targetBar());
        assertEquals(0, gap.evidence().timingErrorMs(), 1e-8);
    }

    @Test void knownSpansAreDirectionalAndMayReportWeakMatches() {
        var notes = new ArrayList<Note>();
        riff(notes, 0, -1);
        riff(notes, 1, 65);
        assertTrue(find(PAIR, notes, 0, 1, "b1", "b2", 20).isEmpty());
        var backward = find(PAIR, notes, 0, 1, "b2", "b1", 20);
        assertEquals(1, eligible(backward).size());
        assertEquals(.875, backward.getFirst().start(), 1e-8);
        notes.removeIf(n -> n.start() < 2);
        assertTrue(find(PAIR, notes, 0, 1, null, null, 20).isEmpty());
        var silent = find(PAIR, notes, 0, 1, "b2", "b1", 20);
        assertEquals(5, silent.size());
        assertTrue(silent.stream().allMatch(g -> "weak-match".equals(g.blockedReason())
                && g.evidence().matched() == 0 && g.evidence().similarity() == 0));
    }

    @Test void chordOrderDoesNotMatterAndOnlyASupportedSubsetCanReceiveANote() {
        var notes = new ArrayList<Note>();
        for (int i = 0; i < 4; i++) {
            double time = .125 + .5 * i;
            notes.add(note("root-" + i, time, 48));
            notes.add(note("upper-" + i, time + .01, 71));
            notes.add(note("repeat-root-" + i, time + 2.01, 48));
            if (i != 2) notes.add(note("repeat-upper-" + i, time + 2, 71));
        }
        var result = find(PAIR, notes, 0, 1, "b1", "b2", 20);
        assertEquals(1, eligible(result).size());
        assertEquals("upper-2", result.getFirst().donor().id());
        assertEquals(7, result.getFirst().evidence().matched());
        notes.removeIf(n -> n.id().equals("upper-2"));
        notes.add(note("new-upper", 1.135, 73));
        assertEquals("uncorroborated-chord", find(PAIR, notes, 0, 1, "b1", "b2", 20)
                .getFirst().blockedReason());
        notes.add(note("replacement", 3.125, 72));
        assertEquals("conflicting-pitch", find(PAIR, notes, 0, 1, "b1", "b2", 20)
                .getFirst().blockedReason());
        notes.removeIf(n -> n.id().equals("replacement") || n.id().equals("repeat-root-2"));
        assertEquals("ambiguous-chord", find(PAIR, notes, 0, 1, "b1", "b2", 20)
                .getFirst().blockedReason());
    }

    @Test void duplicateAttacksAreConsumedOnceAndNeverReinserted() {
        var notes = new ArrayList<Note>();
        riff(notes, 0, 65);
        riff(notes, 1, 65);
        notes.add(note("duplicate", .875, 65));
        var result = find(PAIR, notes, 0, 1, null, null, 20);
        assertEquals(1, result.size());
        assertEquals(5, result.getFirst().evidence().matched());
        assertEquals("occupied-onset", result.getFirst().blockedReason());
        Collections.shuffle(notes, new Random(42));
        assertEquals(result, find(PAIR, notes, 0, 1, null, null, 20));
    }

    @Test void sustainedNotesInsideOrAcrossTheWindowBlockTheGap() {
        var notes = new ArrayList<Note>();
        riff(notes, 0, 65);
        riff(notes, 2, -1);
        for (double time : new double[]{3.8, 4.72}) {
            var held = new Note("held", 0, time, 5.1, 65, 75, "midi", 1);
            notes.add(held);
            var result = find(bars(2, 2, 2), notes, 0, 1, "b1", "b3", 20);
            assertEquals(1, result.size());
            assertEquals("overlapping-sustain", result.getFirst().blockedReason());
            notes.remove(held);
        }
    }

    @Test void transpositionDensityAndAnUnanchoredAnswerDoNotJustifyAFill() {
        var notes = new ArrayList<Note>();
        riff(notes, 0, 65);
        for (var n : List.copyOf(notes)) notes.add(note("shift-" + n.id(), n.start() + 2, n.pitch() + 12));
        assertTrue(find(PAIR, notes, 0, 1, null, null, 20).isEmpty());
        notes.clear();
        for (int i = 0; i < 12; i++) {
            notes.add(note("a" + i, .25, 58 + i));
            if (i != 5) notes.add(note("b" + i, 2.25, 58 + i));
        }
        assertTrue(eligible(find(PAIR, notes, 0, 1, null, null, 20)).isEmpty());
        notes.clear();
        riff(notes, 0, 65);
        riff(notes, 1, 65);
        notes.removeIf(n -> n.start() > 3.5);
        var rest = find(PAIR, notes, 0, 1, null, null, 20);
        assertEquals(1, rest.size());
        assertEquals("unanchored-gap", rest.getFirst().blockedReason());
    }

    @Test void aFollowingBarDoesNotTurnARestingAnswerIntoAMissingNote() {
        var notes = new ArrayList<Note>();
        for (int i = 0; i < 4; i++) riff(notes, i, 65);
        notes.removeIf(n -> n.id().equals("2-4"));
        var result = find(bars(2, 2, 2, 2), notes, 0, 2, null, null, 20);
        assertEquals(1, result.size());
        assertEquals("unanchored-gap", result.getFirst().blockedReason());
    }

    @Test void slidingWindowsChooseOneDeterministicDonorAndKeepPitchDisagreementsBlocked() {
        var notes = new ArrayList<Note>();
        for (int i = 0; i < 6; i++) riff(notes, i, i == 4 ? -1 : 65);
        var bars = bars(2, 2, 2, 2, 2, 2);
        var result = find(bars, notes, 0, 2, null, null, 20);
        assertEquals(1, result.size());
        assertNull(result.getFirst().blockedReason());
        assertEquals(.875, result.getFirst().donor().start(), 1e-8);
        Collections.reverse(notes);
        assertEquals(result, find(bars, notes, 0, 2, null, null, 20));
        notes.removeIf(n -> n.start() == 2.875);
        notes.add(note("other-donor", 2.875, 66));
        var disputed = find(bars, notes, 0, 1, null, null, 20);
        assertTrue(eligible(disputed).isEmpty(), disputed::toString);
        assertTrue(disputed.stream().anyMatch(g -> g.start() == 8.875 && "ambiguous-donor".equals(g.blockedReason())));
    }

    @Test void aPriorInferenceCannotOutrankAnOriginalOrCastAConflictingVote() {
        var notes = new ArrayList<Note>();
        riff(notes, 0, -1);
        riff(notes, 1, 65);
        riff(notes, 2, -1);
        var synthetic = new Note("consensus-a", 0, .875, .975, 66, 90, "consensus", 1);
        notes.add(synthetic);
        var result = find(bars(2, 2, 2), notes, 0, 1, null, null, 1);
        assertEquals("inferred-donor", RepeatMatcher.donorIssue(synthetic));
        assertTrue(result.getFirst().eligible());
        assertEquals(65, result.getFirst().donor().pitch());
        assertEquals(4.875, result.getFirst().start(), 1e-8);
    }

    @Test void shiftedVariationsAndLongRestsStayBlockedAndTwoProposalsCannotOverlap() {
        var notes = new ArrayList<Note>();
        riff(notes, 0, 65);
        riff(notes, 1, -1);
        notes.add(note("answer", 3.09, 63));
        var shifted = find(PAIR, notes, 0, 1, "b1", "b2", 20);
        assertEquals("different-variation", shifted.getFirst().blockedReason());
        notes.clear();
        for (int i = 0; i < 8; i++) {
            double time = .125 + i * .20;
            notes.add(note("src" + i, time, 60 + i));
            if (i < 2 || i > 4) notes.add(note("dest" + i, time + 2, 60 + i));
        }
        var rest = find(PAIR, notes, 0, 1, null, null, 20);
        assertEquals(3, rest.size());
        assertTrue(rest.stream().allMatch(g -> "ambiguous-run".equals(g.blockedReason())));
        notes.add(note("dest4", 2.925, 64));
        assertEquals(2, eligible(find(PAIR, notes, 0, 1, null, null, 20)).size());
        notes.removeIf(n -> n.id().equals("src2"));
        notes.add(new Note("src2", 0, .525, .8, 62, 90, "midi", 1));
        var overlap = find(PAIR, notes, 0, 1, null, null, 20);
        assertEquals(1, eligible(overlap).size());
        assertEquals("overlapping-gaps", overlap.getLast().blockedReason());
    }

    @Test void denseWindowsFailBeforePairwiseInspection() {
        var dense = new ArrayList<Note>();
        for (int i = 0; i < 1025; i++) dense.add(note("dense" + i, .25, 60));
        var failure = assertThrows(IllegalArgumentException.class,
                () -> find(PAIR, dense, 0, 1, "b1", "b2", 20));
        assertTrue(failure.getMessage().contains("1024"));
    }

    @Test void invalidSpansFailClearlyAndIncompleteBarsNeverParticipate() {
        var bars = List.of(new Bar("pickup", 0, 1, false), new Bar("a", 1, 2, true),
                new Bar("b", 2, 3, true), new Bar("c", 3, 4, true));
        var notes = new ArrayList<Note>();
        riff(notes, 0, 65);
        riff(notes, 1, -1);
        assertTrue(find(bars, notes, 0, 2, null, null, 20).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> find(bars, notes, 0, 1, "a", null, 20));
        assertThrows(IllegalArgumentException.class, () -> find(bars, notes, 0, 1, "a", "unknown", 20));
        assertThrows(IllegalArgumentException.class, () -> find(bars, notes, 0, 1, "pickup", "c", 20));
        assertThrows(IllegalArgumentException.class, () -> find(bars, notes, 0, 2, "a", "b", 20));
        assertThrows(IllegalArgumentException.class, () -> find(bars, notes, 0, 2, "a", "c", 20));
        assertThrows(IllegalArgumentException.class, () -> find(bars, notes, 0, 0, null, null, 20));
        assertThrows(IllegalArgumentException.class, () -> find(bars, notes, 0, 17, null, null, 20));
    }

    private static List<RepeatMatcher.Gap> eligible(List<RepeatMatcher.Gap> result) {
        return result.stream().filter(RepeatMatcher.Gap::eligible).toList();
    }

    private static void riff(List<Note> notes, int bar, int middle) {
        int[] pitches = {60, 62, middle, 67, 69};
        for (int i = 0; i < pitches.length; i++)
            if (pitches[i] >= 0) notes.add(note(bar + "-" + i, bar * 2 + .125 + .375 * i, pitches[i]));
    }

    private static Note note(String id, double start, int pitch) {
        return new Note(id, 0, start, start + .1, pitch, 90, "midi", 1);
    }

    private static List<Bar> bars(double... lengths) {
        var bars = new ArrayList<Bar>();
        double time = 0;
        for (double length : lengths) {
            bars.add(new Bar("b" + (bars.size() + 1), time, time + length, true));
            time += length;
        }
        return bars;
    }
}
