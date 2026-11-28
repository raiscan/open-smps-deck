package com.opensmpsdeck.headless.mcp;

import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import com.opensmpsdeck.headless.RenderComparison;
import com.opensmpsdeck.headless.ExportLoudness;
import com.opensmpsdeck.headless.ReconstructionView;
import com.opensmpsdeck.headless.ReconstructionStages;
import com.opensmpsdeck.headless.ReconstructionSections;
import com.opensmpsdeck.headless.WaveFile;
import com.opensmpsdeck.headless.TargetPlayback;
import com.opensmpsdeck.project.ProjectFiles;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static com.opensmpsdeck.headless.S3kRenderer.*;
import static com.opensmpsdeck.headless.mcp.McpArguments.string;
import static com.opensmpsdeck.headless.mcp.McpJson.object;

final class McpAudio {
    static final String[] LANES = {"FM1", "FM2", "FM3", "FM4", "FM5", "DAC", "PSG1", "PSG2", "PSG3"};
    private McpAudio() {}

    static ExportLoudness loudness(JsonObject args) {
        return loudness(args, ExportLoudness.STREAMING);
    }

    static ExportLoudness loudness(JsonObject args, ExportLoudness defaultMode) {
        return args.has("loudness") ? ExportLoudness.parse(string(args, "loudness")) : defaultMode;
    }

    static void report(JsonObject result, ExportLoudness.Report report) {
        if (report != null) result.add("loudness", McpJson.JSON.toJsonTree(report));
    }

    static JsonObject clip(JsonObject args) throws IOException {
        var range = range(args);
        var project = McpPaths.project(string(args, "project"));
        var output = McpPaths.output(project.getParent(), string(args, "output"));
        var solo = lanes(args, "solo");
        var mute = args.has("solo") && solo.isEmpty() ? List.of(LANES) : lanes(args, "mute");
        var mask = ReconstructionView.laneMask(solo, mute);
        var playback = TargetPlayback.prepare(ProjectFiles.load(project).project());
        var report = loudness(args).writeWave(output, wav -> WaveFile.renderRange(playback, wav, range, mask));
        var result = object(Map.of("output", output.toString(), "startFrame", range.start(), "endFrame", range.end(),
                "presentations", range.count(), "sampleRate", SAMPLE_RATE));
        report(result, report);
        return result;
    }

    static JsonObject compare(JsonObject args) throws IOException {
        var render = McpPaths.input(string(args, "render"));
        var reference = McpPaths.input(string(args, "reference"));
        var work = McpPaths.directory(string(args, "workDir"));
        var output = McpPaths.output(work, string(args, "output"));
        for (String file : List.of("score.json", "report.json", "structure.json", ReconstructionSections.FILE, ReconstructionStages.STEADY_REFERENCE))
            McpPaths.managed(work, file);
        String time = args.has("time") ? string(args, "time") : "source";
        var bounds = ReconstructionSections.bounds(work, args.has("section") ? string(args, "section") : null,
                args.has("start") ? args.get("start").getAsDouble() : null,
                args.has("end") ? args.get("end").getAsDouble() : null, time);
        return object(RenderComparison.run(work, render, reference, output, bounds[0], bounds[1], time,
                args.has("referenceOffset") ? args.get("referenceOffset").getAsDouble() : null));
    }

    private static WaveFile.Range range(JsonObject args) {
        return WaveFile.Range.seconds(args.get("start").getAsDouble(), args.get("end").getAsDouble());
    }

    private static List<String> lanes(JsonObject args, String key) {
        return args.has(key) ? args.getAsJsonArray(key).asList().stream().map(JsonElement::getAsString).toList()
                : List.of();
    }
}
