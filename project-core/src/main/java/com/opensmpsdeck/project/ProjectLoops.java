package com.opensmpsdeck.project;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Prepares an arrangement for a song loop. Clips are trimmed at the loop end
 * and split at the loop start, so each channel has an event boundary that a
 * jump can return to. A channel with entry mutes is also split where it
 * rejoins, and gets a copy of its loop opening without the muted notes.
 */
final class ProjectLoops {
    private ProjectLoops() {}

    /** Prepared clips, and per lane the entry copy that replaces {@code [startTick, rejoinTick)} after a jump. */
    record Prepared(List<Clip> clips, Map<String, List<Clip>> entries, java.util.Set<String> continuations) {}

    static List<Clip> prepare(LoopPoints loop, List<Clip> clips, Map<String, Sequence> sources, List<Sequence> added) {
        return prepareWithEntries(loop, clips, sources, added).clips();
    }

    static Prepared prepareWithEntries(LoopPoints loop, List<Clip> clips, Map<String, Sequence> sources,
                                       List<Sequence> added) {
        var result = new ArrayList<Clip>();
        var slices = new LinkedHashMap<String, Sequence>();
        var continuations = new java.util.HashSet<String>();
        var muted = new java.util.HashSet<String>();
        for (var mute : loop.entryMutes()) muted.add(mute.lane());
        for (Clip clip : clips.stream().sorted(Comparator.comparingInt(Clip::startTick)).toList()) {
            int end = Math.min(clip.startTick() + clip.lengthTicks(), loop.endTick());
            if (clip.startTick() >= end) continue;
            var cuts = new TreeSet<Integer>();
            cuts.add(loop.startTick());
            cuts.add(loop.rejoinTick(clip.lane()));
            // A channel with an entry copy reaches both cuts by playing through, so
            // they continue without a reset. Elsewhere the loop start is a jump target.
            split(clip, end, cuts, muted.contains(clip.lane()), sources, slices, result, continuations);
        }
        var entries = new LinkedHashMap<String, List<Clip>>();
        var lanes = new TreeSet<String>();
        for (var mute : loop.entryMutes()) lanes.add(mute.lane());
        for (String lane : lanes) {
            int rejoin = loop.rejoinTick(lane);
            var entry = new ArrayList<Clip>();
            for (Clip clip : result) {
                if (!clip.lane().equals(lane) || clip.startTick() < loop.startTick() || clip.startTick() >= rejoin) continue;
                Sequence source = slices.containsKey(clip.sequenceId()) ? slices.get(clip.sequenceId()) : sources.get(clip.sequenceId());
                int cycle = source.lengthTicks();
                // Unroll iterations so each can drop its own muted attacks.
                for (int at = 0; at < clip.lengthTicks(); at += cycle) {
                    int start = clip.startTick() + at, length = Math.min(cycle, clip.lengthTicks() - at);
                    String id = source.id() + "~entry" + start;
                    var kept = muted(source, id, start, lane, loop);
                    slices.put(id, kept);
                    entry.add(new Clip(clip.id() + "~entry" + start, id, lane, start, length));
                }
            }
            entries.put(lane, List.copyOf(entry));
        }
        added.addAll(slices.values());
        return new Prepared(result, entries, continuations);
    }

    /** A piece of a clip that starts at the beginning of an iteration of {@code sequence}. */
    private record Piece(String id, Sequence sequence, int start, int length) {}

    private static void split(Clip clip, int end, TreeSet<Integer> cuts, boolean continuous, Map<String, Sequence> sources,
                              Map<String, Sequence> slices, List<Clip> result, java.util.Set<String> continuations) {
        var pieces = new ArrayList<Piece>();
        pieces.add(new Piece(clip.id(), sources.get(clip.sequenceId()), clip.startTick(), end - clip.startTick()));
        for (int cut : cuts) {
            var next = new ArrayList<Piece>();
            for (Piece piece : pieces) {
                int pieceEnd = piece.start() + piece.length();
                if (cut <= piece.start() || cut >= pieceEnd) { next.add(piece); continue; }
                next.add(new Piece(piece.id(), piece.sequence(), piece.start(), cut - piece.start()));
                int cycle = piece.sequence().lengthTicks();
                int offset = (cut - piece.start()) % cycle;
                int at = cut;
                String id = clip.id() + "~loop" + cut;
                if (offset != 0) {
                    String sliceId = piece.sequence().id() + (continuous ? "~cont" : "~loop") + offset;
                    Sequence slice = slices.computeIfAbsent(sliceId, ignored -> slice(piece.sequence(), sliceId, offset, !continuous));
                    if (continuous) continuations.add(id);
                    int length = Math.min(cycle - offset, pieceEnd - at);
                    next.add(new Piece(id, slice, at, length));
                    at += length;
                    id += "-rest";
                }
                if (at < pieceEnd) next.add(new Piece(id, piece.sequence(), at, pieceEnd - at));
            }
            pieces = next;
        }
        for (Piece piece : pieces) {
            boolean same = piece.start() == clip.startTick() && piece.length() == clip.lengthTicks()
                    && piece.sequence().id().equals(clip.sequenceId());
            result.add(same ? clip : new Clip(piece.id(), piece.sequence().id(), clip.lane(), piece.start(), piece.length()));
        }
    }

    /** A copy of one iteration without the notes that attack inside a mute on this lane. */
    private static Sequence muted(Sequence source, String id, int start, String lane, LoopPoints loop) {
        var notes = new ArrayList<NoteEvent>();
        for (NoteEvent note : source.notes()) {
            int at = start + note.tick();
            boolean mute = loop.entryMutes().stream().anyMatch(m -> m.lane().equals(lane) && at >= m.startTick() && at < m.endTick());
            if (!mute) notes.add(note);
        }
        return new Sequence(id, source.name(), source.type(), source.lengthTicks(), source.voiceId(), source.volume(),
                notes, source.commands(), source.repeatState(), source.psgEnvelopeId(), source.modulationEnvelopeId(),
                source.triggers());
    }

    /**
     * The rest of one iteration from {@code offset}. Earlier state commands are
     * replayed at its start, and a note sounding across the cut attacks again.
     */
    private static Sequence slice(Sequence source, String id, int offset, boolean replay) {
        var notes = new ArrayList<NoteEvent>();
        for (NoteEvent note : source.notes()) {
            if (note.tick() >= offset) notes.add(new NoteEvent(note.id(), note.tick() - offset, note.duration(), note.pitch()));
            else if (note.tick() + note.duration() > offset)
                notes.add(new NoteEvent(note.id() + "~loop", 0, note.tick() + note.duration() - offset, note.pitch()));
        }
        var commands = new ArrayList<CommandEvent>();
        var ordered = source.commands().stream().sorted(Comparator.comparingInt(CommandEvent::tick)).toList();
        for (CommandEvent command : ordered) {
            if (command.tick() >= offset) commands.add(moved(command, command.tick() - offset));
            else if (replay && command.command() != NativeCommand.HOLD) commands.add(moved(command, 0));
        }
        var triggers = new ArrayList<SampleTrigger>();
        for (SampleTrigger trigger : source.triggers())
            if (trigger.tick() >= offset) triggers.add(new SampleTrigger(trigger.id(), trigger.tick() - offset, trigger.sampleId()));
        return new Sequence(id, source.name(), source.type(), source.lengthTicks() - offset, source.voiceId(),
                source.volume(), notes, commands, source.repeatState(), source.psgEnvelopeId(),
                source.modulationEnvelopeId(), triggers);
    }

    private static CommandEvent moved(CommandEvent command, int tick) {
        return tick == command.tick() ? command
                : new CommandEvent(command.id(), tick, command.command(), command.arguments(), command.assetId());
    }
}
