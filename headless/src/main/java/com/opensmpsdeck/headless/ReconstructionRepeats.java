package com.opensmpsdeck.headless;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import static com.opensmpsdeck.headless.ReconstructionArtifacts.require;
import static com.opensmpsdeck.headless.ReconstructionStages.Note;

/** A second opinion on one line. Never changes the score or enables automatic filling. */
public final class ReconstructionRepeats {
    public static final int DEFAULT_BARS = 2;
    public static final int DEFAULT_LIMIT = 24;
    private static final Gson JSON = new Gson();

    private ReconstructionRepeats() {}

    private record Finding(RepeatMatcher.Gap gap, double sourceStart, double sourceEnd, double donorStart,
                           double donorEnd, RepeatEvidence audio, String blockedReason, JsonObject proposal) {
        int priority() {
            if (blockedReason != null) return 2;
            return audio != null && audio.status() == RepeatEvidence.Status.supported ? 0 : 1;
        }
    }

    public static JsonObject review(Path work, int part, int bars, String fromBar, String toBar, int limit,
                                    boolean propose) throws IOException {
        require(part >= 0, "part", "expected a non-negative part ID");
        require(limit >= 1 && limit <= 200, "limit", "expected 1 to 200");
        var revision = ReconstructionReview.revision(work);
        Path manifest = work.resolve(ReconstructionManifest.FILE);
        var artifacts = ReconstructionLiveEvidence.unchanged(work.resolve("score.json"), work.resolve("structure.json"),
                work.resolve(ReconstructionEdits.RESULTS), work.resolve("voicing.json"), manifest);
        var score = ReconstructionStages.readScore(work.resolve("score.json"));
        var line = score.source().parts().stream().filter(p -> p.id() == part).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown part " + part));
        require(!line.drums(), "part", "choose a pitched part");
        var structure = ReconstructionStages.readStructure(work.resolve("structure.json"), score);
        var clock = ReconstructionTimeMap.of(score);
        var edits = ReconstructionEdits.read(work);
        var built = ReconstructionEdits.Journal.read(work);
        require(Objects.equals(edits.accepted().scoreRecipe(work), built.scoreRecipe()), "edits.json",
                "score edits have changed, rebuild from transcribe before reviewing repeats");
        var transcribed = built.stages().getOrDefault("transcribe", List.of());
        var policies = edits.accepted().intents().stream().filter(e -> e.kind() == ReconstructionEdits.Kind.repeatPolicy)
                .map(ReconstructionEdits.Intent::id).toList();
        var applied = built.stages().getOrDefault("structure", List.of()).stream()
                .filter(e -> e.op() == ReconstructionEdits.Kind.repeatPolicy).map(ReconstructionEdits.Outcome::id).toList();
        require(policies.equals(applied), "edits.json",
                "repeat settings have changed, rebuild from structure before reviewing repeats");
        // The journal stores identifiers, not the settings applied for each ID.
        // A policy can be removed and re-added under its old identifier.
        if (!policies.isEmpty()) {
            var current = ReconstructionStages.structure(score, transcribed, edits.accepted(), new ArrayList<>());
            require(current.notes().equals(structure.notes()) && Objects.equals(current.repeatNotes(), structure.repeatNotes()),
                    "structure.json", "repeat settings have changed, rebuild from structure before reviewing repeats");
        }
        if (structure.scoreNoteHashes() != null) {
            var projected = score.notes().stream().map(clock::projectNote).toList();
            require(structure.scoreNoteHashes().equals(ReconstructionArtifacts.noteHashes(projected)),
                    "structure.json", "score has changed, rebuild from structure before reviewing repeats");
        }

        var suppressed = new ArrayList<Note>();
        for (var outcome : transcribed) {
            if (!outcome.authorsGate()) continue;
            if (outcome.original() != null) suppressed.add(outcome.original());
            if (outcome.removedNotes() != null) suppressed.addAll(outcome.removedNotes());
        }
        String input = score.inputs().stems().get(part);
        Path stem = input == null ? null : Path.of(input);
        boolean available = stem != null && stem.isAbsolute() && Files.isRegularFile(stem) && Files.isReadable(stem);
        var recording = available ? ReconstructionLiveEvidence.unchanged(stem) : null;
        boolean changed = available && changedStem(manifest, part, stem);
        var evidence = available && !changed ? RepeatEvidence.forPart(work, score, part, stem.toRealPath()) : null;
        double duration = evidence == null ? 0 : ReferenceAudio.durationMicros(evidence.stem()) / 1e6;
        var barLengths = new java.util.HashMap<String, Double>();
        for (var bar : structure.bars()) barLengths.put(bar.id(), bar.end() - bar.start());
        // Bound audio probes for long or very repetitive tracks. Look beyond the
        // display limit so one blocked cadence cannot crowd out a supported gap.
        int budget = Math.max(32, 2 * limit);
        // Paging with --limit 1 must still reach new attacks after earlier
        // decisions. Skip reviewed rows without spending another audio probe.
        int scan = budget + Math.min(400, edits.intents().size() + suppressed.size());
        var search = RepeatMatcher.search(structure.bars(), structure.notes(), part, bars, fromBar, toBar, scan + 1);
        var matches = search.gaps();
        var findings = new ArrayList<Finding>();
        int probes = 0;
        for (var gap : matches.stream().limit(scan).toList()) {
            var donor = gap.donor();
            double start = clock.source(gap.start());
            double end = clock.source(gap.end());
            double a = clock.source(donor.start());
            double b = clock.source(donor.end());
            double tolerance = barLengths.get(gap.evidence().targetBar()) * RepeatMatcher.TOLERANCE;
            String reason = exclusion(gap, start, tolerance, clock, edits, suppressed);
            if (reason == null && input != null && !available) reason = "missing-stem";
            if (reason == null && changed) reason = "changed-stem";
            if (reason == null && evidence != null && Math.max(b, end) > duration + 1e-6) reason = "incomplete-stem";
            RepeatEvidence audio = null;
            if (reason == null && evidence != null) {
                if (probes++ == budget) break;
                audio = evidence.inspect(donor.pitch(), a, b, start, end);
                if (audio.status() == RepeatEvidence.Status.silent) reason = "silent-stem";
            }
            var proposal = reason == null ? insert(gap, start, end, audio) : null;
            findings.add(new Finding(gap, start, end, a, b, audio, reason, proposal));
        }
        findings.sort(Comparator.comparingInt(Finding::priority));
        var batch = new JsonArray();
        var rows = new JsonArray();
        for (var item : findings.stream().limit(limit).toList()) {
            rows.add(describe(item));
            if (item.proposal() != null) batch.add(item.proposal());
        }
        ReconstructionReview.Check current = () -> {
            ReconstructionReview.requireRevision(work, revision);
            artifacts.run();
            if (recording != null) recording.run();
        };
        var result = new JsonObject();
        if (propose && !batch.isEmpty()) {
            var previews = ReconstructionEditCommand.proposeChecked(work, batch, current);
            var outcomes = new java.util.HashMap<String, JsonArray>();
            for (var item : previews) {
                var preview = item.getAsJsonObject();
                outcomes.put(preview.getAsJsonObject("edit").get("id").getAsString(), preview.getAsJsonArray("outcomes"));
            }
            for (var element : rows) {
                var row = element.getAsJsonObject();
                if (row.has("proposal"))
                    row.add("outcomes", outcomes.get(row.getAsJsonObject("proposal").get("id").getAsString()));
            }
        } else current.run();
        result.addProperty("schemaVersion", 1);
        result.addProperty("part", part);
        result.addProperty("partName", line.name());
        result.addProperty("bars", bars);
        result.addProperty("stem", input == null ? "unmapped" : changed ? "changed" : available ? "available" : "missing");
        result.addProperty("comparedPairs", search.comparedPairs());
        result.addProperty("strongPairs", search.strongPairs());
        result.addProperty("allAttacksMatched", search.allAttacksMatched());
        if (search.best() != null) result.add("bestMatch", JSON.toJsonTree(search.best()));
        result.addProperty("truncated", matches.size() > limit);
        result.addProperty("eligible", batch.size());
        result.addProperty("proposed", propose ? batch.size() : 0);
        result.add("gaps", rows);
        return result;
    }

    private static boolean changedStem(Path file, int part, Path stem) throws IOException {
        if (!Files.isRegularFile(file)) return false;
        var manifest = ReconstructionArtifacts.read(file, ReconstructionManifest.Manifest.class);
        var key = manifest.partToStem().get(part);
        var saved = key == null ? null : manifest.inputs().get(key);
        if (saved == null || saved.sha256() == null) return false;
        return saved.bytes() != null && Files.size(stem) != saved.bytes()
                || !saved.sha256().equals(ReconstructionCli.audioHash(stem));
    }

    private static String exclusion(RepeatMatcher.Gap gap, double start, double tolerance, ReconstructionTimeMap clock,
                                    ReconstructionEdits edits, List<Note> suppressed) {
        if (gap.blockedReason() != null) return gap.blockedReason();
        var note = gap.donor();
        String issue = RepeatMatcher.donorIssue(note);
        if (issue != null) return issue;
        for (var removed : suppressed) {
            if (removed.part() == note.part() && removed.pitch() == note.pitch()
                    && Math.abs(clock.project(removed.start()) - gap.start()) <= tolerance) return "edited-out";
        }
        for (var intent : edits.intents()) {
            if (intent.id().equals(id(note, start))) return "already-reviewed";
            if (intent.kind() != ReconstructionEdits.Kind.insertNote || intent.part() != note.part()) continue;
            double attack = clock.project(intent.toSource(intent.start(), clock));
            if (Math.abs(attack - gap.start()) <= tolerance
                    && (intent.pitch() == note.pitch() || intent.proposed())) return "existing-insert";
        }
        return null;
    }

    // Donor selection can change with the search window. Decisions follow the
    // destination attack so a rejected note cannot return with a new donor.
    private static String id(Note note, double start) {
        return "repeat-gap-" + note.part() + "-" + note.pitch() + "-" + Math.round(start * 1_000_000);
    }

    private static JsonObject insert(RepeatMatcher.Gap gap, double start, double end, RepeatEvidence audio) {
        var note = gap.donor();
        var match = gap.evidence();
        var edit = new JsonObject();
        edit.addProperty("id", id(note, start));
        edit.addProperty("group", "repeat-part-" + note.part() + "-" + match.targetBar());
        edit.addProperty("op", "insertNote");
        edit.addProperty("part", note.part());
        edit.addProperty("pitch", note.pitch());
        edit.addProperty("velocity", note.velocity());
        edit.addProperty("timeBase", "source");
        edit.addProperty("start", start);
        edit.addProperty("end", end);
        edit.addProperty("reason", "Check the missing attack from " + match.donorBar() + " in " + match.targetBar());
        var evidence = new JsonObject();
        evidence.addProperty("path", "structure.json");
        evidence.addProperty("text", match.matched() + " aligned notes, donor " + note.id() +
                (audio == null ? ", score only" : ", stem " + audio.status() + " (" + audio.reason() + ")"));
        edit.add("evidence", evidence);
        return ReconstructionProposals.proposed(edit);
    }

    private static JsonObject describe(Finding item) {
        var row = JSON.toJsonTree(item.gap().evidence()).getAsJsonObject();
        var note = item.gap().donor();
        row.addProperty("donorId", note.id());
        row.addProperty("pitch", note.pitch());
        row.addProperty("donorSourceStart", item.donorStart());
        row.addProperty("donorSourceEnd", item.donorEnd());
        row.addProperty("sourceStart", item.sourceStart());
        row.addProperty("sourceEnd", item.sourceEnd());
        row.addProperty("projectStart", item.gap().start());
        row.addProperty("projectEnd", item.gap().end());
        if (item.audio() != null) row.add("audio", JSON.toJsonTree(item.audio()));
        if (item.blockedReason() != null) row.addProperty("blockedReason", item.blockedReason());
        if (item.proposal() != null) row.add("proposal", item.proposal());
        return row;
    }

    public static String text(JsonObject report) {
        var s = new StringBuilder();
        s.append(String.format(Locale.ROOT, "Part %d (%s), %d-bar repeats, stem %s%n",
                report.get("part").getAsInt(), report.get("partName").getAsString(),
                report.get("bars").getAsInt(), report.get("stem").getAsString()));
        s.append(String.format(Locale.ROOT, "%d strong matches in %d pairs compared, %d with all attacks aligned%n",
                report.get("strongPairs").getAsInt(), report.get("comparedPairs").getAsInt(),
                report.get("allAttacksMatched").getAsInt()));
        if (report.has("bestMatch")) {
            var best = report.getAsJsonObject("bestMatch");
            s.append(String.format(Locale.ROOT, "Best pair %s -> %s, %d aligned attacks out of %d and %d (%.0f%%)%n",
                    best.getAsJsonArray("fromBars").get(0).getAsString(), best.getAsJsonArray("toBars").get(0).getAsString(),
                    best.get("matched").getAsInt(), best.get("fromNotes").getAsInt(), best.get("toNotes").getAsInt(),
                    100 * best.get("similarity").getAsDouble()));
        }
        for (var element : report.getAsJsonArray("gaps")) {
            var row = element.getAsJsonObject();
            String verdict = row.has("blockedReason") ? row.get("blockedReason").getAsString()
                    : row.has("audio") ? row.getAsJsonObject("audio").get("status").getAsString() : "score only";
            s.append(String.format(Locale.ROOT, "%s -> %s  MIDI %d  source %.3f-%.3f s  %d matched (%.0f%%)  %s%n",
                    row.get("donorBar").getAsString(), row.get("targetBar").getAsString(), row.get("pitch").getAsInt(),
                    row.get("sourceStart").getAsDouble(), row.get("sourceEnd").getAsDouble(),
                    row.get("matched").getAsInt(), 100 * row.get("similarity").getAsDouble(), verdict));
            if (row.has("outcomes")) {
                s.append("  Saved ").append(row.getAsJsonObject("proposal").get("id").getAsString()).append('\n');
                for (var outcome : row.getAsJsonArray("outcomes")) {
                    var result = outcome.getAsJsonObject();
                    if (!result.get("status").getAsString().equals("applied"))
                        s.append("  Proposal preview ").append(JSON.toJson(result)).append('\n');
                }
            }
        }
        s.append(String.format(Locale.ROOT, "%d eligible, %d proposals saved%s%n", report.get("eligible").getAsInt(),
                report.get("proposed").getAsInt(), report.get("truncated").getAsBoolean() ? " (results limited)" : ""));
        return s.toString();
    }
}
