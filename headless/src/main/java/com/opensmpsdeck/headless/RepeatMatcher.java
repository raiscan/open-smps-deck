package com.opensmpsdeck.headless;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

import static com.opensmpsdeck.headless.ReconstructionStages.Note;
import static com.opensmpsdeck.headless.ReconstructionStages.Nullable;
import static com.opensmpsdeck.headless.ReconstructionStructure.Bar;

/** Read-only alignment of two performances of one part. Time is in bars until projection. */
final class RepeatMatcher {
    // Just under half a sixteenth in 4/4. Chord attacks may arrive in a different order.
    static final double TOLERANCE = .03;
    private static final int MAX_WINDOW_NOTES = 1024;

    record Evidence(List<String> fromBars, List<String> toBars, String donorBar, String targetBar,
                    int matched, int donorNotes, int targetNotes, double similarity, double timingErrorMs) {}
    record Gap(Note donor, double start, double end, Evidence evidence, @Nullable String blockedReason) {
        boolean eligible() { return blockedReason == null && donorIssue(donor) == null; }
    }
    record Alignment(List<String> fromBars, List<String> toBars, int fromNotes, int toNotes,
                     int matched, double similarity, boolean strong) {}
    record Search(int comparedPairs, int strongPairs, int allAttacksMatched, @Nullable Alignment best,
                  List<Gap> gaps) {}

    // A clean repeat and a search with no similar material can both have zero gaps.
    // Keep one example, even for an explicitly requested pair that did not match.
    private static final class Counts {
        int compared, strong, whole;
        Alignment best;

        void add(Window from, Window to, int matched, double similarity, boolean repeated, boolean explicit) {
            compared++;
            int n = from.attacks.size(), m = to.attacks.size();
            if (repeated) {
                strong++;
                if (matched == n && matched == m) whole++;
            }
            if ((repeated || explicit) && (best == null || similarity > best.similarity
                    || similarity == best.similarity && matched > best.matched))
                best = new Alignment(from.ids, to.ids, n, m, matched, similarity, repeated);
        }
    }

    private static final Comparator<Gap> BEST = Comparator.comparing((Gap gap) -> !gap.eligible())
            .thenComparingDouble(gap -> -gap.evidence.similarity)
            .thenComparingInt(gap -> -gap.evidence.matched)
            .thenComparingDouble(gap -> gap.evidence.timingErrorMs)
            .thenComparingDouble(Gap::start)
            .thenComparingDouble(gap -> gap.donor.start())
            .thenComparing(gap -> gap.donor.id());

    private record Attack(Note note, int index, double position) {}
    private record Window(int first, List<Bar> bars, List<String> ids, List<Attack> attacks,
                          List<Attack> byPitch, double carriedUntil) {
        double at(double position) {
            int bar = Math.min((int) position, bars.size() - 1);
            return bars.get(bar).at(position - bar);
        }

        double gate(Attack attack) {
            int bar = (int) attack.position;
            while (bar < bars.size() && attack.note.end() > bars.get(bar).end()) bar++;
            return bar == bars.size() ? bar : bar + bars.get(bar).fraction(attack.note.end());
        }
    }

    private RepeatMatcher() {}

    static String donorIssue(Note note) {
        if (note.run() != null || note.bend() != null) return "articulated-donor";
        if ("consensus".equals(note.source()) || ReconstructionRepeatConsensus.SOURCE.equals(note.source())
                || note.id().startsWith("edit-repeat-gap-")) return "inferred-donor";
        return null;
    }

    static Search search(List<Bar> bars, List<Note> notes, int part, int length,
                         String fromBar, String toBar, int limit) {
        if (length < 1 || length > 16) throw new IllegalArgumentException("Repeat length must be 1 to 16 bars");
        if (limit < 1) throw new IllegalArgumentException("Repeat limit must be positive");
        if ((fromBar == null) != (toBar == null))
            throw new IllegalArgumentException("Specify both source and target bar IDs");
        int from = start(bars, fromBar, length), to = start(bars, toBar, length);
        if (fromBar != null && Math.abs(from - to) < length)
            throw new IllegalArgumentException("Repeat windows must not overlap");

        var local = notes.stream().filter(n -> n.part() == part)
                .sorted(ReconstructionStages.NOTE_ORDER.thenComparing(Note::id)).toList();
        var windows = new ArrayList<Window>();
        var gaps = new TreeMap<Double, Gap>();
        var counts = new Counts();
        // Bound both the linear merges and inspection of unmatched attacks as
        // windows are built. Never return a silently truncated search.
        long budget = 100_000_000;
        int cursor = 0;
        double carriedUntil = 0;
        for (int i = 0; i <= bars.size() - length; i++) {
            if (fromBar != null && i != from && i != to) continue;
            var range = bars.subList(i, i + length);
            if (!range.stream().allMatch(Bar::complete)) continue;
            while (cursor < local.size() && local.get(cursor).start() < range.getFirst().start())
                carriedUntil = Math.max(carriedUntil, local.get(cursor++).end());
            var current = window(i, range, local, cursor, carriedUntil);
            if (fromBar == null && current.attacks.size() < 3) continue;
            for (var previous : windows) {
                if (i - previous.first < length) break;
                budget -= i == from ? compare(current, previous, true, gaps, counts)
                        : compare(previous, current, fromBar != null, gaps, counts);
                if (budget < 0)
                    throw new IllegalArgumentException("Repeat search too large. Specify source and target bars");
            }
            windows.add(current);
        }
        return new Search(counts.compared, counts.strong, counts.whole, counts.best, ranked(gaps, limit));
    }

    private static Window window(int first, List<Bar> bars, List<Note> notes, int cursor, double carriedUntil) {
        var attacks = new ArrayList<Attack>();
        int bar = 0;
        for (int n = cursor; n < notes.size() && notes.get(n).start() < bars.getLast().end(); n++) {
            if (attacks.size() == MAX_WINDOW_NOTES)
                throw new IllegalArgumentException("Repeat window exceeds " + MAX_WINDOW_NOTES + " notes. Try a shorter span");
            Note note = notes.get(n);
            while (note.start() >= bars.get(bar).end()) bar++;
            attacks.add(new Attack(note, attacks.size(), bar + bars.get(bar).fraction(note.start())));
        }
        var byPitch = attacks.stream().sorted(Comparator.comparingInt(a -> a.note.pitch())).toList();
        return new Window(first, bars, bars.stream().map(Bar::id).toList(), attacks, byPitch, carriedUntil);
    }

    private static int start(List<Bar> bars, String id, int length) {
        if (id == null) return -1;
        for (int i = 0; i < bars.size(); i++) {
            if (!bars.get(i).id().equals(id)) continue;
            if (i + length > bars.size() || !bars.subList(i, i + length).stream().allMatch(Bar::complete))
                throw new IllegalArgumentException("Expected " + length + " complete bars starting at " + id);
            return i;
        }
        throw new IllegalArgumentException("Unknown bar ID: " + id);
    }

    private static long compare(Window left, Window right, boolean directed, TreeMap<Double, Gap> gaps, Counts counts) {
        int n = left.attacks.size(), m = right.attacks.size();
        var forward = new Attack[n];
        var reverse = new Attack[m];
        // Merge each exact MIDI pitch in onset order. Consuming each endpoint once
        // prevents a single target attack from voting for several repeated notes.
        int i = 0, j = 0, matched = 0;
        while (i < n && j < m) {
            var a = left.byPitch.get(i);
            var b = right.byPitch.get(j);
            int pitch = a.note.pitch() - b.note.pitch();
            if (pitch < 0 || pitch == 0 && a.position < b.position - TOLERANCE) i++;
            else if (pitch > 0 || b.position < a.position - TOLERANCE) j++;
            else {
                forward[a.index] = b;
                reverse[b.index] = a;
                i++;
                j++;
                matched++;
            }
        }
        // Dice similarity penalizes changes in either direction, including extra
        // attacks in the target, without treating a level change as a substitution.
        double similarity = matched == 0 ? 0 : 2.0 * matched / (n + m);
        boolean strong = matched >= 3 && similarity >= (matched >= 5 ? .70 : .75)
                && supported(left, forward) && supported(right, reverse);
        counts.add(left, right, matched, similarity, strong, directed);
        if (matched == n && matched == m) return n + m;
        if (!directed && !strong) return n + m;
        if (matched < n) inspect(left, right, forward, reverse, matched, similarity, strong, gaps);
        if (!directed && matched < m) inspect(right, left, reverse, forward, matched, similarity, strong, gaps);
        return (long) (n + m) * (1 + n + m - 2 * matched);
    }

    // Multiple notes of a single chord do not establish a repeated phrase.
    private static boolean supported(Window window, Attack[] links) {
        double first = Double.NaN, last = -1;
        int onsets = 0;
        for (var attack : window.attacks) {
            if (links[attack.index] != null && attack.position - last > TOLERANCE) {
                if (onsets == 0) first = attack.position;
                onsets++;
                last = attack.position;
            }
        }
        return onsets >= 3 && last - first >= .20;
    }

    private static void inspect(Window from, Window to, Attack[] links, Attack[] reverse,
                                int matched, double similarity, boolean strong, TreeMap<Double, Gap> gaps) {
        double error = 0;
        for (var attack : from.attacks) {
            var partner = links[attack.index];
            if (partner != null) error += Math.abs(to.at(attack.position) - partner.note.start());
        }
        double timingErrorMs = matched == 0 ? 0 : error * 1000 / matched;
        for (var attack : from.attacks) {
            if (links[attack.index] != null) continue;
            int bar = (int) attack.position;
            var evidence = new Evidence(from.ids, to.ids, from.ids.get(bar), to.ids.get(bar),
                    matched, links.length, reverse.length, similarity, timingErrorMs);
            double start = to.at(attack.position), end = to.at(from.gate(attack));
            String reason = blocked(from, to, links, reverse, attack, start, end, strong);
            keep(gaps, to.first + attack.position, new Gap(attack.note, start, end, evidence, reason));
        }
    }

    private static String blocked(Window from, Window to, Attack[] links, Attack[] reverse,
                                  Attack missing, double start, double end, boolean strong) {
        boolean chord = false;
        for (var other : to.attacks) {
            if (Math.abs(other.position - missing.position) <= TOLERANCE) {
                if (other.note.pitch() == missing.note.pitch()) return "occupied-onset";
                var original = reverse[other.index];
                if (original == null || Math.abs(original.position - missing.position) > TOLERANCE)
                    return "conflicting-pitch";
                chord = true;
            } else if (other.note.start() < end - 1e-6 && other.note.end() > start + 1e-6)
                return "overlapping-sustain";
        }
        if (to.carriedUntil > start + 1e-6) return "overlapping-sustain";
        if (!strong) return "weak-match";

        double before = -1, after = Double.POSITIVE_INFINITY;
        int unanswered = 1;
        boolean pitchRepeated = false;
        int bar = (int) missing.position;
        double boundary = from.bars.get(bar).end();
        boolean connected = false;
        for (var attack : from.attacks) {
            if (attack == missing) continue;
            double delta = attack.position - missing.position;
            if (links[attack.index] == null) {
                if (Math.abs(delta) <= TOLERANCE) return "ambiguous-chord";
                // A linked two-note pickup may lose both attacks. If the second
                // crosses the downbeat, the first can share its next anchor.
                if (delta > 0 && attack.note.start() < boundary && attack.note.end() > boundary
                        && Math.abs(attack.position - from.gate(missing)) <= TOLERANCE) connected = true;
                if (after == Double.POSITIVE_INFINITY) unanswered++;
                continue;
            }
            if (attack.note.pitch() == missing.note.pitch()) pitchRepeated = true;
            if (delta < -TOLERANCE) {
                before = attack.position;
                unanswered = 1;
            }
            if (delta > TOLERANCE) after = Math.min(after, attack.position);
        }
        // A later bar must not turn a changed ending into a dropout. A gate
        // that continues across the bar line can use the next bar's anchor.
        boolean ending = missing.position - bar >= .75 && (int) after != bar
                && missing.note.end() <= boundary && !connected;
        if (ending || missing.position - before > .5 || after - missing.position > .5)
            return "unanchored-gap";
        if (unanswered > 2) return "ambiguous-run";
        if (chord && !pitchRepeated) return "uncorroborated-chord";
        for (var other : to.attacks)
            if (reverse[other.index] == null && other.position > before && other.position < after)
                return "different-variation";
        return null;
    }

    private static void keep(TreeMap<Double, Gap> gaps, double position, Gap gap) {
        var existing = gaps.ceilingEntry(position - TOLERANCE);
        if (existing == null || existing.getKey() > position + TOLERANCE) {
            gaps.put(position, gap);
            return;
        }
        var old = existing.getValue();
        if ("ambiguous-donor".equals(old.blockedReason)) return;
        var best = BEST.compare(gap, old) < 0 ? gap : old;
        if (old.donor.pitch() != gap.donor.pitch() && old.eligible() && gap.eligible())
            best = new Gap(best.donor, best.start, best.end, best.evidence, "ambiguous-donor");
        gaps.put(existing.getKey(), best);
    }

    private static List<Gap> ranked(TreeMap<Double, Gap> gaps, int limit) {
        // Individually valid alternatives from different windows may overlap.
        // Retain the stronger gap and explain why the other is withheld.
        var retained = new TreeMap<Double, Double>();
        var result = new ArrayList<Gap>();
        var blocked = new ArrayList<Gap>();
        for (var gap : gaps.values().stream().sorted(BEST).toList()) {
            if (!gap.eligible()) {
                blocked.add(gap);
                continue;
            }
            var other = retained.lowerEntry(gap.end - 1e-6);
            if (other != null && other.getValue() > gap.start + 1e-6) {
                blocked.add(new Gap(gap.donor, gap.start, gap.end, gap.evidence, "overlapping-gaps"));
                continue;
            }
            retained.put(gap.start, gap.end);
            result.add(gap);
            if (result.size() == limit) break;
        }
        result.addAll(blocked);
        return result.stream().limit(limit).toList();
    }
}
