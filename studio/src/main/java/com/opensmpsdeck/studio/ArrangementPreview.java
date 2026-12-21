package com.opensmpsdeck.studio;

import com.opensmpsdeck.project.Clip;
import com.opensmpsdeck.project.GroupArrangement;
import com.opensmpsdeck.project.NativeCommand;
import com.opensmpsdeck.project.NoteEvent;
import com.opensmpsdeck.project.Sequence;
import com.opensmpsdeck.project.StudioProject;

import java.util.HashSet;
import java.util.Objects;

/** Resolve an edit in a reusable source to a single audible occurrence on the song clock. */
final class ArrangementPreview {
    private ArrangementPreview() {}

    static boolean sameTimeline(StudioProject before, StudioProject after) {
        return before.nativeProgram() == null && after.nativeProgram() == null
                && before.target() == after.target() && before.tempo() == after.tempo()
                && Objects.equals(before.nativeTempo(), after.nativeTempo())
                && before.clips().equals(after.clips()) && before.groupSequences().equals(after.groupSequences())
                && before.groupPlacements().equals(after.groupPlacements())
                && before.references().equals(after.references()) && before.samples().equals(after.samples())
                // DAC hits can extend playback beyond the end of the last clip.
                && before.sequences().stream().filter(s -> s.type().equals("DAC")).toList()
                .equals(after.sequences().stream().filter(s -> s.type().equals("DAC")).toList());
    }

    static int changedTick(Sequence before, Sequence after) {
        if (before == null || after == null || before.equals(after)) return -1;
        if (!before.notes().equals(after.notes())) {
            var old = new HashSet<>(before.notes());
            for (var note : after.notes()) if (!old.contains(note)) return note.tick();
            var remaining = new HashSet<>(after.notes());
            for (var note : before.notes()) if (!remaining.contains(note)) return note.tick();
        }
        if (!before.commands().equals(after.commands())) {
            var old = new HashSet<>(before.commands());
            for (var command : after.commands())
                if (!old.contains(command) && command.command() != NativeCommand.FM_VOICE) return affectedAttack(after, command.tick());
            var remaining = new HashSet<>(after.commands());
            for (var command : before.commands())
                if (!remaining.contains(command) && command.command() != NativeCommand.FM_VOICE) return affectedAttack(after, command.tick());
        }
        return -1;
    }

    private static int affectedAttack(Sequence sequence, int tick) {
        return sequence.notes().stream().filter(n -> n.tick() + n.duration() > tick)
                .mapToInt(NoteEvent::tick).min().orElse(tick);
    }

    static double replayAt(StudioProject project, Sequence source, int tick, Clip selected,
                           long origin, ReviewTransport transport) {
        if (tick < 0 || transport.referenceAudible()) return Double.NaN;
        var loop = transport.loop;
        double cursor = ReviewTransport.tickAt(project, transport.seconds);
        double start = loop == null ? 0 : ReviewTransport.tickAt(project, loop.start());
        double end = loop == null ? Double.POSITIVE_INFINITY : ReviewTransport.tickAt(project, loop.end());
        double bestDistance = Double.POSITIVE_INFINITY;
        double onset = Double.NaN;
        for (var clip : GroupArrangement.flatten(project)) {
            if (!clip.sequenceId().equals(source.id())) continue;
            if (selected != null && (clip.startTick() != origin + selected.startTick()
                    || !clip.lane().equals(selected.lane()))) continue;
            long first = (long) clip.startTick() + tick;
            int length = source.lengthTicks();
            // Bound the repetition index directly, even for long clips with a short source.
            long low = Math.max(0, (long) Math.ceil((start - first) / length));
            long high = (long) Math.ceil((Math.min(end, clip.endTick()) - first) / length) - 1;
            if (low > high) continue;
            long occurrence = first + length * Math.clamp(Math.round((cursor - first) / length), low, high);
            double distance = Math.abs(occurrence - cursor);
            if (distance < bestDistance) {
                bestDistance = distance;
                onset = ReviewTransport.secondsAt(project, occurrence);
            }
        }
        return ReviewTransport.replayFrom(onset, loop);
    }
}
