package com.opensmpsdeck.project;

import com.opensmpsdeck.project.TrackCompactor.Event;
import com.opensmpsdeck.project.TrackCompactor.Phrase;
import com.opensmpsdeck.project.TrackCompactor.Plan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;

import static com.opensmpsdeck.project.TrackCompactor.CALL_BYTES;
import static com.opensmpsdeck.project.TrackCompactor.TWO_CALLS_AND_RETURN;

/**
 * A small loop or a long match at two sites can hide a much more valuable
 * riff with many different endings. Compare loops and calls on the fraction
 * of the original bytes they save, then the absolute saving and source order.
 */
final class PhrasePlanner {
    // Limit this second search to short phrases. The original search still
    // considers longer repeats within the 8,192-event window.
    private static final int MAX_LENGTH = 16;

    private PhrasePlanner() {}

    private record Candidate(ArrayList<Integer> starts, int length, int count, long bytes) {
        long saving() {
            if (count > 1) return TrackCompactor.savingsFromLoop(bytes, count);
            return (bytes - CALL_BYTES) * starts.size() - bytes - 1;
        }
        // Two calls and returns for one byte can delay a DAC retrigger
        // on the original Z80. Save at least one note and its duration.
        boolean worthSharing() { return saving() >= 2; }

        double fraction() { return (double) saving() / (bytes * count * starts.size()); }
    }

    private static final Comparator<Candidate> ORDER = Comparator.comparingDouble(Candidate::fraction)
            .thenComparingLong(Candidate::saving).reversed()
            .thenComparingInt(c -> c.starts.getFirst()).thenComparingInt(Candidate::length);

    static Plan plan(List<Event> events, long[] offsets, Plan original, boolean followingHold) {
        var plan = new Plan(events.size());
        var queue = new PriorityQueue<>(ORDER);
        var starts = new ArrayList<Integer>();
        for (int i = 0; i < events.size(); i++) {
            var loop = original.at[i];
            if (loop != null && loop.count() > 1) {
                long bytes = offsets[i + loop.length()] - offsets[i];
                // Keep loops that already halve the space or better. A
                // string of F8/F9 pairs costs more Z80 time per repetition.
                if (TrackCompactor.savingsFromLoop(bytes, loop.count()) * 2 >= bytes * loop.count()) {
                    plan.mark(i, loop, bytes);
                    i += loop.span() - 1;
                    continue;
                }
                queue.add(new Candidate(new ArrayList<>(List.of(i)), loop.length(), loop.count(), bytes));
            }
            if (boundary(events.get(i))) starts.add(i);
        }
        var keys = events.stream().map(Event::callKey).toList();
        collect(keys, offsets, plan.used, followingHold, starts, 1, queue);
        while (!queue.isEmpty()) {
            var candidate = queue.remove();
            // Reprice after an earlier choice takes some of the sites.
            int span = candidate.length * candidate.count;
            if (candidate.starts.removeIf(i -> occupied(plan.used, i, span))) {
                if (!candidate.starts.isEmpty() && candidate.worthSharing()) queue.add(candidate);
                continue;
            }
            var body = new Phrase(candidate.starts.getFirst(), candidate.length, candidate.count);
            for (int start : candidate.starts) plan.mark(start, body, candidate.bytes);
        }
        return plan;
    }

    private static boolean occupied(boolean[] used, int start, int length) {
        for (int i = start; i < start + length; i++) if (used[i]) return true;
        return false;
    }

    // Each group shares the full prefix. Split by the next event, keeping
    // source order so even self-overlapping runs have deterministic sites.
    private static void collect(List<Event> events, long[] offsets, boolean[] used, boolean followingHold,
                                List<Integer> starts, int length, PriorityQueue<Candidate> queue) {
        if (starts.size() < 2) return;
        var groups = new HashMap<Event, List<Integer>>();
        for (int start : starts) {
            int i = start + length - 1;
            if (i >= events.size() || used[i] || events.get(i).relative()) continue;
            groups.computeIfAbsent(events.get(i), k -> new ArrayList<>()).add(start);
        }
        for (var group : groups.values()) {
            if (group.size() < 2) continue;
            int first = group.getFirst();
            long bytes = offsets[first + length] - offsets[first];
            // Retain the original price threshold for single events. A
            // return and a fresh call at every percussion hit can steal
            // enough Z80 cycles to cut short a DAC sample on PAL.
            if (bytes > (length == 1 ? TWO_CALLS_AND_RETURN : CALL_BYTES)) {
                var sites = new ArrayList<Integer>();
                int available = first;
                for (int start : group) {
                    int end = start + length;
                    if (start < available) continue;
                    if (end == events.size() ? followingHold : !boundary(events.get(end))) continue;
                    sites.add(start);
                    available = end;
                }
                var candidate = new Candidate(sites, length, 1, bytes);
                if (candidate.worthSharing()) queue.add(candidate);
            }
            if (length < MAX_LENGTH)
                collect(events, offsets, used, followingHold, group, length + 1, queue);
        }
    }

    private static boolean boundary(Event event) {
        // F8/F9 preserve the sounding note. A complete mid-note change
        // (controls and E7, optional pitch, explicit duration) executes
        // in the caller's context. Leave bare E7 + duration (two bytes)
        // and E7 + pitch + duration (three bytes) attached to the note.
        // Leave room for a return and a call within OpenSMPS's 48-command
        // budget. Each event includes at least one duration byte.
        int length = event.bytes().length;
        return (!event.hold() || length > 3) && length <= 47;
    }
}
