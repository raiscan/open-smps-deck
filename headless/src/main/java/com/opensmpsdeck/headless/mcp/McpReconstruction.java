package com.opensmpsdeck.headless.mcp;

import com.opensmpsdeck.project.TargetGame;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.opensmpsdeck.headless.ExportLoudness;
import com.opensmpsdeck.headless.ReconstructionAudition;
import com.opensmpsdeck.headless.ReconstructionBranches;
import com.opensmpsdeck.headless.ReconstructionDescribe;
import com.opensmpsdeck.headless.ReconstructionEditCommand;
import com.opensmpsdeck.headless.ReconstructionProposals;
import com.opensmpsdeck.headless.ReconstructionRepeats;
import com.opensmpsdeck.headless.ReconstructionReview;
import com.opensmpsdeck.headless.ReconstructionStages;
import com.opensmpsdeck.headless.ReconstructionSections;
import com.opensmpsdeck.headless.ReconstructionVoicePlan;
import com.opensmpsdeck.headless.ReconstructionTrace;
import com.opensmpsdeck.headless.SunoImport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

import static com.opensmpsdeck.headless.mcp.McpArguments.*;
import static com.opensmpsdeck.headless.mcp.McpJson.object;

final class McpReconstruction {
    static final String[] STAGES = {"transcribe", "structure", "roles", "voices", "allocate", "voice", "assemble"};
    static final String[] ARTIFACTS = {"score", "structure", "roles", "allocation", "voicing", "roleplan"};
    static final JsonObject STEM_ROLES = object(Map.of("type", "object", "additionalProperties", Map.of("type", "string")));
    static final JsonObject INPUTS = schema(
            field("midi", "string", "Absolute MIDI file path, required unless audioOnly is true").optional(),
            field("audioOnly", "boolean", "Synthesize the source score from labelled aligned stems").optional(),
            field("wav", "string", "Absolute aligned mix WAV path"),
            field("catalogue", "string", "Absolute instrument catalogue JSON path"),
            field("stems", object(Map.of("type", "object", "additionalProperties", Map.of("type", "string"))),
                    "Map of MIDI part IDs or audio-only stem labels to absolute aligned WAV paths").optional());
    static final JsonObject OPTIONS = schema(
            choice("target", "Target game (default s3k, or the saved target when resuming). candescence follows the S3K rulebook", "s1", "s2", "s3k", "candescence").optional(),
            field("seconds", "number", "Duration from time zero, in (0, 600] seconds").optional(),
            field("name", "string", "Project title").optional(),
            field("ticksPerBeat", "integer", "Studio ruler ticks per beat").optional(),
            field("keepOctaves", "boolean", "Keep octave doubles").optional(),
            field("fmOnly", "boolean", "Disable PSG spill").optional(),
            field("wholePartVoices", "boolean", "Use one FM patch per part").optional(),
            field("audioRefine", "boolean", "Use audio pitch refinement").optional(),
            field("noStemTemplateNotes", "boolean", "Skip automatic recovered stem notes (still report candidates). Fresh runs only").optional(),
            field("noNoteRecovery", "boolean", "Preserve written rests and attacks by disabling automatic note recovery. Fresh runs only").optional(),
            field("candidates", "string", "Absolute external note candidates JSON path").optional(),
            field("leadPart", "integer", "Prefer this MIDI part as the song-wide lead. Fresh runs only").optional(),
            field("harmonyMaxHz", "number", "Harmony attack cap, 0 to disable").optional(),
            field("policyDecisions", "boolean", "Include per-note lane policy decisions and blockers in the assembly report").optional(),
            choice("drumKit", "DAC kit selection. S1 and S2 default to stock", "stock", "custom").optional(),
            choice("drumSource", "Custom kit source", "catalogue", "sliced", "auto").optional(),
            choice("lanePolicyPreset", "Layering defaults to the target game. Choose off to disable or select a preset to replace saved policies", "s1-layering", "s2-layering", "s3k-layering", "off").optional(),
            field("overwriteDetached", "boolean", "Allow a resumed run or assemble to replace a hand-edited arrangement").optional(),
            field("keepVoicing", "boolean", "Keep compatible voicing in a resumed run").optional(),
            field("refitLevels", "boolean", "Recompute levels for the lanes being refitted").optional(),
            field("refitLanes", object(Map.of("type", "array", "items", Map.of("type", "string"))),
                    "Limit a resumed voice fit to specific lanes").optional(),
            field("estimateTempo", "boolean", "Infer a musical grid").optional(),
            field("tempo", "number", "Override grid BPM").optional(),
            field("barOffset", "number", "Override bar origin in seconds (with tempo)").optional(),
            field("steadyTempo", "string", "Steady output tempo: off, auto, or BPM").optional(),
            field("audioRepeats", "boolean", "Include audio chroma in repeat matching").optional(),
            field("transcriberFor", STEM_ROLES, "Map of stem roles to locally configured transcriber names").optional(),
            field("transcriber", "string", "Name returned by transcribers_list. Fresh runs only").optional(),
            field("transcribeParts", object(Map.of("type", "object", "additionalProperties", Map.of("type", "string"))),
                    "Map of melodic MIDI part IDs to transcriber roles. Each part needs an aligned stem").optional(),
            field("transcribeUnmapped", object(Map.of("type", "object", "additionalProperties", Map.of("type", "string"))),
                    "Map of new aligned stem WAV paths to transcriber roles").optional(),
            field("transcriberDevice", "string", "Device passed to the selected transcriber, default auto").optional(),
            field("drumDetector", "string", "Audio-only drum detector, default spectral").optional(),
            field("stemRoles", STEM_ROLES, "Map of audio-only stem labels to role overrides").optional());

    private static final List<String> FILES = List.of("score.json", "stem-template-candidates.json", "structure.json", "roles.json", "allocation.json",
            "voicing.json", "roleplan.json", "manifest.json", ReconstructionVoicePlan.FILE, ReconstructionVoicePlan.JOURNAL, ReconstructionSections.FILE, ReconstructionEditCommand.FILE, ReconstructionEditCommand.RESULTS, ReconstructionProposals.RESULTS, "arrangement.smps.json", "arrangement.smps.zip", "render.wav", "report.json", ReconstructionStages.STEADY_REFERENCE);

    private McpReconstruction() {}

    static void requireManaged(Path work) {
        for (String file : FILES) McpPaths.managed(work, file);
    }

    static JsonObject importFolder(JsonObject args, ReconstructionStages.Progress progress) throws IOException {
        Path folder = McpPaths.directory(string(args, "folder"));
        Path work = McpPaths.absolute(string(args, "workDir"));
        Path catalogue = args.has("catalogue") ? McpPaths.input(string(args, "catalogue")) : null;
        var assign = new LinkedHashMap<String, Integer>();
        if (args.has("assign")) {
            for (var entry : args.getAsJsonObject("assign").entrySet()) {
                try {
                    assign.put(entry.getKey(), entry.getValue().getAsBigDecimal().intValueExact());
                } catch (ArithmeticException e) {
                    throw new IllegalArgumentException("Expected a valid MIDI part ID for " + entry.getKey(), e);
                }
            }
        }
        var exclude = new HashSet<String>();
        if (args.has("exclude")) {
            for (var file : args.getAsJsonArray("exclude")) exclude.add(file.getAsString());
        }
        boolean audioOnly = args.has("audioOnly") && args.get("audioOnly").getAsBoolean();
        var roles = new LinkedHashMap<String, String>();
        if (args.has("stemRoles")) args.getAsJsonObject("stemRoles").entrySet()
                .forEach(entry -> roles.put(entry.getKey(), entry.getValue().getAsString()));
        var transcriberFor = new LinkedHashMap<String, String>();
        if (args.has("transcriberFor")) args.getAsJsonObject("transcriberFor").entrySet()
                .forEach(entry -> transcriberFor.put(entry.getKey(), entry.getValue().getAsString()));
        return SunoImport.inspect(folder, work, catalogue, assign, exclude,
                optional(args, "transcribeUnmapped"), audioOnly, optional(args, "transcriber"), roles, transcriberFor,
                optional(args, "drumDetector"), optional(args, "transcriberDevice"), null,
                optional(args, "lanePolicyPreset"), null,
                args.has("target") ? TargetGame.parse(string(args, "target")) : TargetGame.S3K,
                optional(args, "drumKit"), progress).json();
    }


    static JsonObject branch(JsonObject args, ReconstructionStages.Progress progress) throws IOException {
        Path work = McpPaths.directory(string(args, "workDir"));
        requireManaged(work);
        String action = string(args, "action");
        String name = action.equals("list") || action.equals("merge") ? null : string(args, "name");
        String author = args.has("author") ? string(args, "author") : "human";
        return switch (action) {
            case "create" -> object(ReconstructionBranches.create(work, name, author));
            case "import" -> {
                Path copy = McpPaths.directory(string(args, "copy"));
                McpPaths.managed(copy, ReconstructionEditCommand.FILE);
                yield object(ReconstructionBranches.importJournal(work, name, author, copy));
            }
            case "list" -> object(Map.of("branches", ReconstructionBranches.list(work)));
            case "show" -> object(ReconstructionBranches.show(work, name));
            case "diff" -> ReconstructionBranches.diff(work, name, progress);
            case "rebase" -> ReconstructionBranches.rebase(work, name, progress);
            case "delete" -> {
                ReconstructionBranches.delete(work, name);
                yield object(Map.of("deleted", name));
            }
            case "edit" -> {
                var groups = new ArrayList<ReconstructionBranches.Group>();
                if (args.has("groupMetadata")) for (var element : args.getAsJsonArray("groupMetadata")) {
                    var group = element.getAsJsonObject();
                    groups.add(new ReconstructionBranches.Group(string(group, "id"), string(group, "label"),
                            string(group, "rationale")));
                }
                yield object(ReconstructionBranches.edit(work, name,
                        args.has("entries") ? args.getAsJsonArray("entries") : new JsonArray(),
                        groups, Set.copyOf(strings(args, "remove"))));
            }
            case "merge" -> {
                var parts = new HashSet<Integer>();
                if (args.has("parts")) for (var element : args.getAsJsonArray("parts"))
                    parts.add(element.getAsBigDecimal().intValueExact());
                var selection = new ReconstructionBranches.Selection(parts,
                        args.has("start") ? args.get("start").getAsDouble() : null,
                        args.has("end") ? args.get("end").getAsDouble() : null,
                        Set.copyOf(strings(args, "groups")), Set.copyOf(strings(args, "editIds")));
                yield ReconstructionBranches.merge(work, strings(args, "sources"), string(args, "into"), selection,
                        enabled(args, "dryRun"), enabled(args, "allowIndirect"), progress);
            }
            case "render" -> {
                Path output = McpPaths.output(work, string(args, "output"));
                ReconstructionBranches.requireExport(work, output);
                var raw = ReconstructionBranches.build(work, name, progress).resolve("render.wav");
                var mastering = McpAudio.loudness(args).writeWave(output, wav -> Files.copy(raw, wav));
                var result = object(Map.of("path", output.toString()));
                McpAudio.report(result, mastering);
                yield result;
            }
            default -> throw new IllegalArgumentException("Unknown branch action: " + action);
        };
    }

    private static List<String> strings(JsonObject args, String key) {
        return args.has(key) ? args.getAsJsonArray(key).asList().stream().map(JsonElement::getAsString).toList() : List.of();
    }

    private static boolean enabled(JsonObject args, String key) {
        return args.has(key) && args.get(key).getAsBoolean();
    }

    static JsonObject run(JsonObject args, boolean single, ReconstructionStages.Progress progress) throws IOException {
        String command = single ? string(args, "stage") : "run";
        if (args.has("branch")) {
            if ((!command.equals("run") && !command.equals("assemble"))
                    || args.keySet().stream().anyMatch(key -> !Set.of("workDir", "branch", "stage").contains(key)))
                throw new IllegalArgumentException("Branch build takes only workDir and branch");
            var build = branchWork(args, McpPaths.directory(string(args, "workDir")), progress);
            return object(Map.of("workDir", build.toString(), "branch", string(args, "branch")));
        }
        boolean initial = args.has("inputs");
        boolean resume = args.has("from");
        if (args.has("withProposals") && args.get("withProposals").getAsBoolean()) {
            if (single || initial || resume || args.has("options"))
                throw new IllegalArgumentException("Proposal preview only takes workDir and an optional proposalId or group");
            Path work = McpPaths.directory(string(args, "workDir"));
            for (String file : FILES) McpPaths.managed(work, file);
            var preview = ReconstructionReview.preview(work, optional(args, "proposalId"), optional(args, "group"), progress);
            return object(Map.of("workDir", preview.workDir().toString(), "ids", preview.ids(),
                    "comparisons", preview.comparisons()));
        }
        if (args.has("proposalId") || args.has("group"))
            throw new IllegalArgumentException("Proposal selection requires withProposals");
        if (!single && initial == resume)
            throw new IllegalArgumentException("Supply inputs for a fresh run or from to resume a work directory");
        if (single && initial != command.equals("transcribe"))
            throw new IllegalArgumentException("Only transcribe takes inputs, and it requires them");

        Path work = initial ? McpPaths.newDirectory(string(args, "workDir"))
                : McpPaths.directory(string(args, "workDir"));
        var cli = new ArrayList<String>();
        boolean audioOnly = false;
        if (initial) {
            var inputs = args.getAsJsonObject("inputs");
            audioOnly = inputs.has("audioOnly") && inputs.get("audioOnly").getAsBoolean();
            if (audioOnly && inputs.has("midi")) throw new IllegalArgumentException("Audio-only inputs cannot include MIDI");
            cli.add(audioOnly ? "--audio-only" : McpPaths.input(string(inputs, "midi")).toString());
            for (String key : List.of("wav", "catalogue")) {
                cli.add(McpPaths.input(string(inputs, key)).toString());
            }
        } else {
            requireManaged(work);
            if (resume) {
                cli.add("--from");
                cli.add(string(args, "from"));
            }
        }
        cli.add(work.toString());
        if (initial && args.getAsJsonObject("inputs").has("stems")) {
            for (var stem : args.getAsJsonObject("inputs").getAsJsonObject("stems").entrySet()) {
                cli.add("--stem");
                String label = audioOnly ? stem.getKey() : Integer.toString(Integer.parseInt(stem.getKey()));
                if (label.contains("=")) throw new IllegalArgumentException("Invalid stem label " + label);
                cli.add(label + "=" + McpPaths.input(stem.getValue().getAsString()));
            }
        }
        if (args.has("options")) {
            var options = args.getAsJsonObject("options");
            options(cli, options, "target", "drumKit", "drumSource", "seconds", "name", "ticksPerBeat", "keepOctaves", "fmOnly", "wholePartVoices",
                    "audioRefine", "noStemTemplateNotes", "noNoteRecovery", "leadPart", "harmonyMaxHz", "estimateTempo", "tempo",
                    "barOffset", "steadyTempo", "audioRepeats", "transcriber", "transcriberDevice", "drumDetector",
                    "refitLevels", "keepVoicing", "overwriteDetached", "lanePolicyPreset", "policyDecisions");
            if (options.has("transcriberFor")) for (var entry : options.getAsJsonObject("transcriberFor").entrySet()) {
                if (entry.getKey().contains("=")) throw new IllegalArgumentException("Invalid transcriber role " + entry.getKey());
                cli.add("--transcriber-for");
                cli.add(entry.getKey() + "=" + entry.getValue().getAsString());
            }
            if (options.has("stemRoles")) for (var stem : options.getAsJsonObject("stemRoles").entrySet()) {
                if (stem.getKey().contains("=")) throw new IllegalArgumentException("Invalid stem label " + stem.getKey());
                cli.add("--stem-role");
                cli.add(stem.getKey() + "=" + stem.getValue().getAsString());
            }
            if (options.has("refitLanes")) for (var lane : options.getAsJsonArray("refitLanes")) {
                cli.add("--lane");
                cli.add(lane.getAsString());
            }
            if (options.has("transcribeParts")) {
                for (var part : options.getAsJsonObject("transcribeParts").entrySet()) {
                    cli.add("--transcribe-part");
                    cli.add(Integer.parseInt(part.getKey()) + "=" + part.getValue().getAsString());
                }
            }
            if (options.has("transcribeUnmapped")) {
                for (var stem : options.getAsJsonObject("transcribeUnmapped").entrySet()) {
                    cli.add("--transcribe-unmapped");
                    cli.add(stem.getValue().getAsString() + "=" + McpPaths.input(stem.getKey()));
                }
            }
            if (options.has("candidates")) {
                cli.add("--candidates");
                cli.add(McpPaths.input(string(options, "candidates")).toString());
            }
        }
        var changed = ReconstructionStages.runForReview(command, cli.toArray(String[]::new), progress);
        var files = new LinkedHashMap<String, String>();
        for (String file : FILES) {
            Path path = work.resolve(file);
            if (Files.isRegularFile(path)) files.put(file, path.toString());
        }
        var result = object(Map.of("workDir", work.toString(), "files", files, "refitChanges", changed));
        if (!single || command.equals("assemble"))
            result.add("warnings", McpJson.JSON.toJsonTree(ReconstructionStages.packageWarnings(work)));
        var issues = ReconstructionSections.anchorIssues(work);
        if (!issues.isEmpty()) result.add("sectionIssues", McpJson.JSON.toJsonTree(issues));
        var voicesFile = work.resolve(ReconstructionVoicePlan.FILE);
        if (Files.isRegularFile(voicesFile)) {
            var voiceIssues = read(voicesFile).getAsJsonObject().getAsJsonArray("issues");
            if (!voiceIssues.isEmpty()) result.add("voiceEditIssues", voiceIssues);
        }
        Path edits = work.resolve(ReconstructionEditCommand.RESULTS);
        if (Files.isRegularFile(edits)) result.add("editResults", read(edits).getAsJsonObject().get("stages"));
        if (command.equals("roles") || !single && (!resume || List.of("transcribe", "structure", "roles").contains(string(args, "from")))) {
            var times = ReconstructionStages.rolePlanTimes(work);
            if (!times.isEmpty()) result.add("rolePlanTimes", McpJson.JSON.toJsonTree(times));
        }
        return result;
    }

    static JsonObject audition(JsonObject args) throws IOException {
        Path work = McpPaths.directory(string(args, "workDir"));
        for (String file : List.of("score.json", "report.json", "arrangement.smps.json", ReconstructionStages.STEADY_REFERENCE))
            McpPaths.managed(work, file);
        if (args.has("note")) for (String file : ReconstructionTrace.FILES) McpPaths.managed(work, file);
        var variants = new ArrayList<String>();
        for (var variant : args.getAsJsonArray("variants")) variants.add(variant.getAsString());
        Path requested = Path.of(string(args, "output"));
        Path output = work.resolve(requested);
        for (int i = 0; i < variants.size(); i++) {
            var file = McpPaths.output(work, ReconstructionAudition.outputPath(requested, i, variants.size()).toString());
            output = file.resolveSibling(requested.getFileName());
        }
        Path rmsJson = args.has("rmsJson") ? McpPaths.output(work, string(args, "rmsJson")) : null;
        var result = ReconstructionAudition.run(work, optional(args, "lane"),
                args.has("start") ? args.get("start").getAsDouble() : null,
                args.has("end") ? args.get("end").getAsDouble() : null,
                args.has("time") ? string(args, "time") : "source", optional(args, "note"), variants, args.has("gain") ? args.get("gain").getAsDouble() : null,
                args.has("solo") && args.get("solo").getAsBoolean(),
                args.has("reference") ? McpPaths.input(string(args, "reference")) : null, output, rmsJson,
                McpAudio.loudness(args, args.has("reference") ? ExportLoudness.OFF : ExportLoudness.STREAMING));
        var response = object(result);
        if (rmsJson != null) response.addProperty("rmsJson", rmsJson.toString());
        return response;
    }

    static JsonObject voices(JsonObject args) throws IOException {
        var work = McpPaths.directory(string(args, "workDir"));
        for (String file : List.of("score.json", "roles.json", ReconstructionVoicePlan.JOURNAL, ReconstructionVoicePlan.LOCK))
            McpPaths.managed(work, file);
        return object(ReconstructionVoicePlan.run(work, args.has("action") ? string(args, "action") : "list",
                args.get("entries")));
    }

    static JsonObject sections(JsonObject args) throws IOException {
        var work = McpPaths.directory(string(args, "workDir"));
        for (String file : List.of("score.json", "stem-template-candidates.json", "structure.json", ReconstructionSections.FILE, ReconstructionSections.LOCK))
            McpPaths.managed(work, file);
        return object(ReconstructionSections.run(work, args.has("action") ? string(args, "action") : "list",
                args.get("entries")));
    }

    private static Path editWork(JsonObject args) throws IOException {
        Path work = McpPaths.directory(string(args, "workDir"));
        requireManaged(work);
        McpPaths.managed(work, ReconstructionEditCommand.LOCK);
        return work;
    }

    static JsonObject edit(JsonObject args, ReconstructionStages.Progress progress) throws IOException {
        Path work = editWork(args);
        if (args.has("edit") && args.has("edits")) throw new IllegalArgumentException("Choose edit or edits");
        boolean propose = args.has("propose") && args.get("propose").getAsBoolean();
        String action = args.has("action") ? string(args, "action") : propose ? "add" : "list";
        var edit = args.get(args.has("edits") ? "edits" : "edit");
        var id = optional(args, "id");
        var group = optional(args, "group");
        boolean rerun = args.has("rerun") && args.get("rerun").getAsBoolean();
        boolean dryRun = args.has("dryRun") && args.get("dryRun").getAsBoolean();
        boolean verbose = args.has("verbose") && args.get("verbose").getAsBoolean();
        if (action.equals("revise")) {
            if (propose || rerun || dryRun || edit == null || !edit.isJsonObject() || id == null)
                throw new IllegalArgumentException("Revise requires id and an intent object in edit");
            return ReconstructionEditCommand.revise(work, id, edit.getAsJsonObject(), null);
        }
        if (List.of("accept", "reject", "proposals").contains(action)) {
            if (propose || rerun || dryRun || edit != null)
                throw new IllegalArgumentException("Proposal review takes IDs, a file, or selectors");
            var ids = new ArrayList<String>();
            if (id != null) ids.add(id);
            if (args.has("ids")) args.getAsJsonArray("ids").forEach(value -> ids.add(value.getAsString()));
            if (args.has("file")) ids.addAll(ReconstructionProposals.idsFile(McpPaths.input(string(args, "file"))));
            return ReconstructionEditCommand.proposalBatch(work, action.equals("proposals") ? "list" : action,
                    ids, group, optional(args, "op"), args.has("showDecided") && args.get("showDecided").getAsBoolean(), verbose);
        }
        if (group != null || propose && !action.equals("add"))
            throw new IllegalArgumentException("Use propose with add and include the group on each intent");
        JsonObject result;
        try {
            result = ReconstructionEditCommand.run(work, propose ? "propose" : action, edit, id, rerun, dryRun, progress);
        } catch (ReconstructionEditCommand.BatchValidation failure) {
            result = failure.response();
        }
        return !verbose && !rerun && result.has("results") && (dryRun || edit != null && edit.isJsonArray()) ? ReconstructionEditCommand.compact(result) : result;
    }

    static JsonObject repeats(JsonObject args) throws IOException {
        var report = ReconstructionRepeats.review(editWork(args), args.get("part").getAsBigDecimal().intValueExact(),
                args.has("bars") ? args.get("bars").getAsBigDecimal().intValueExact() : ReconstructionRepeats.DEFAULT_BARS,
                optional(args, "fromBar"), optional(args, "toBar"),
                args.has("limit") ? args.get("limit").getAsBigDecimal().intValueExact() : ReconstructionRepeats.DEFAULT_LIMIT,
                flag(args, "propose"));
        return !args.has("json") || flag(args, "json") ? report : object(Map.of("text", ReconstructionRepeats.text(report)));
    }

    static JsonObject vibratoReview(JsonObject args) throws IOException {
        return com.opensmpsdeck.headless.ReconstructionVibratoEnvelope.review(reviewWork(args),
                args.has("part") ? args.get("part").getAsInt() : null, args.has("propose") && args.get("propose").getAsBoolean());
    }

    static JsonObject vocalReview(JsonObject args) throws IOException {
        Path work = reviewWork(args);
        return com.opensmpsdeck.headless.ReconstructionVocalReview.review(work, optional(args, "phrase"),
                args.has("propose") && args.get("propose").getAsBoolean(),
                args.has("showDecided") && args.get("showDecided").getAsBoolean());
    }

    static JsonObject vocalRender(JsonObject args) throws IOException {
        Path work = reviewWork(args);
        McpPaths.managed(work, "arrangement.smps.json");
        return com.opensmpsdeck.headless.VocalPhraseRender.render(work, string(args, "phrase"),
                McpPaths.output(work, string(args, "output")), McpAudio.loudness(args));
    }

    static JsonObject partRender(JsonObject args) throws IOException {
        Path work = reviewWork(args);
        for (String file : List.of("arrangement.smps.json", "report.json", "voicing.json"))
            McpPaths.managed(work, file);
        return ReconstructionStages.renderPart(work, args.get("part").getAsInt(),
                McpPaths.output(work, string(args, "output")), McpAudio.loudness(args));
    }

    private static Path reviewWork(JsonObject args) throws IOException {
        Path work = McpPaths.directory(string(args, "workDir"));
        for (String file : List.of("score.json", "structure.json", "allocation.json", ReconstructionSections.FILE,
                ReconstructionEditCommand.FILE, ReconstructionEditCommand.LOCK))
            McpPaths.managed(work, file);
        return work;
    }

    private static Path branchWork(JsonObject args, Path work, ReconstructionStages.Progress progress) throws IOException {
        if (!args.has("branch")) return work;
        requireManaged(work);
        return ReconstructionBranches.build(work, string(args, "branch"), progress);
    }

    static JsonObject trace(JsonObject args, ReconstructionStages.Progress progress) throws IOException {
        var cli = new ArrayList<String>();
        options(cli, args, "start", "end", "part", "pitch", "pitchMin", "pitchMax", "lane", "status", "time");
        if (args.has("byOnset") && args.get("byOnset").getAsBoolean()) cli.add("--by-onset");
        return ReconstructionTrace.trace(branchWork(args, traceDirectory(args, "workDir"), progress), cli.toArray(String[]::new));
    }

    static JsonObject traceDiff(JsonObject args) throws IOException {
        return ReconstructionTrace.diff(traceDirectory(args, "oldWorkDir"), traceDirectory(args, "newWorkDir"),
                optional(args, "span"));
    }

    private static Path traceDirectory(JsonObject args, String key) throws IOException {
        Path work = McpPaths.directory(string(args, key));
        for (String file : ReconstructionTrace.FILES) McpPaths.managed(work, file);
        return work;
    }

    static JsonObject describe(JsonObject args, ReconstructionStages.Progress progress) throws IOException {
        if (args.has("fromPng")) {
            if (args.keySet().stream().anyMatch(key -> !key.equals("fromPng") && !key.equals("json")))
                throw new IllegalArgumentException("Use only fromPng and optional json to decode a lasso");
            boolean json = args.has("json") && args.get("json").getAsBoolean();
            String description = com.opensmpsdeck.headless.NoteScreenshot.describe(McpPaths.input(string(args, "fromPng")), json);
            return json ? McpJson.parse(new java.io.StringReader(description)).getAsJsonObject() : object(Map.of("text", description));
        }
        Path work = McpPaths.directory(string(args, "workDir"));
        for (String file : List.of("score.json", "stem-template-candidates.json", "structure.json", "roles.json", "allocation.json", "voicing.json",
                ReconstructionSections.FILE, "edit-results.json", "edits.json", "voice-edits.json")) McpPaths.managed(work, file);
        if (args.has("notes")) for (String file : ReconstructionDescribe.NOTE_FILES) McpPaths.managed(work, file);
        boolean json = args.has("json") && args.get("json").getAsBoolean();
        String description = ReconstructionDescribe.describe(branchWork(args, work, progress), json, optional(args, "section"),
                optional(args, "parts"), optional(args, "bars"),
                args.has("roles") && args.get("roles").getAsBoolean(),
                optional(args, "notes"), optional(args, "context"), optional(args, "revision"));
        if (args.has("output")) {
            Path output = McpPaths.output(work, string(args, "output"));
            if (args.has("branch")) ReconstructionBranches.requireExport(work, output);
            Files.writeString(output, description, java.nio.file.StandardOpenOption.CREATE_NEW);
            return object(Map.of("path", output.toString()));
        }
        if (json) return McpJson.parse(new java.io.StringReader(description)).getAsJsonObject();
        return object(Map.of("text", description));
    }

    static JsonObject planTemplate(JsonObject args) throws IOException {
        Path work = McpPaths.directory(string(args, "workDir"));
        for (String file : List.of("score.json", "stem-template-candidates.json", "structure.json", "roleplan.json")) McpPaths.managed(work, file);
        return object(Map.of("path", ReconstructionStages.planTemplate(work).toString()));
    }

    private static String optional(JsonObject args, String key) {
        return args.has(key) ? string(args, key) : null;
    }

    static JsonObject artifact(JsonObject args, boolean write) throws IOException {
        Path work = McpPaths.directory(string(args, "workDir"));
        Path path = McpPaths.managed(work, string(args, "artifact") + ".json");
        JsonArray selection = args.has("selection") ? args.getAsJsonArray("selection") : new JsonArray();
        if (write) {
            McpPaths.managed(work, "score.json");
            if (path.getFileName().toString().equals("voicing.json")) McpPaths.managed(work, "allocation.json");
            if (path.getFileName().toString().equals("roleplan.json")) {
                McpPaths.managed(work, "structure.json");
                McpPaths.managed(work, ReconstructionSections.FILE);
            }
            JsonElement value = args.get("value");
            if (!selection.isEmpty()) {
                var tree = read(path);
                var parent = select(tree, selection, selection.size() - 1);
                String member = selection.get(selection.size() - 1).getAsString();
                member(parent, member); // Refuse a typo instead of creating an unintended member.
                if (parent.isJsonObject()) parent.getAsJsonObject().add(member, value);
                else parent.getAsJsonArray().set(index(member), value);
                value = tree;
            }
            ReconstructionStages.writeArtifact(path, value);
            return object(Map.of("path", path.toString(), "valid", true));
        }
        JsonElement value = select(read(path), selection, selection.size());
        return object(Map.of("path", path.toString(), "value", value));
    }

    private static JsonElement read(Path path) throws IOException {
        if (!Files.isRegularFile(path)) throw new IllegalArgumentException("Artifact does not exist: " + path);
        if (Files.size(path) > 32L * 1024 * 1024) throw new IllegalArgumentException("Artifact exceeds 32 MiB: " + path);
        try (var reader = Files.newBufferedReader(path)) {
            return McpJson.parse(reader);
        }
    }

    private static JsonElement select(JsonElement value, JsonArray selection, int count) {
        for (int i = 0; i < count; i++) value = member(value, selection.get(i).getAsString());
        return value;
    }

    private static JsonElement member(JsonElement parent, String key) {
        if (parent.isJsonObject() && parent.getAsJsonObject().has(key)) return parent.getAsJsonObject().get(key);
        if (parent.isJsonArray()) {
            int index = index(key);
            if (index >= 0 && index < parent.getAsJsonArray().size()) return parent.getAsJsonArray().get(index);
        }
        throw new IllegalArgumentException("Artifact selection has no member: " + key);
    }

    private static int index(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Artifact selection expects a zero-based array index: " + value, invalid);
        }
    }

}
