package com.opensmpsdeck.headless;

import com.opensmpsdeck.headless.bench.BenchCli;
import com.opensmpsdeck.headless.rom.RomCli;
import com.opensmpsdeck.project.DeckNames;
import com.opensmpsdeck.project.DemoProject;
import com.opensmpsdeck.project.ProjectCompiler;
import com.opensmpsdeck.project.ProjectFiles;
import com.opensmpsdeck.project.TargetGame;
import com.opensmpsdeck.project.CompiledProject;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/** Source compilation and pinned S3K playback, independent of JavaFX and audio devices. */
public final class Main {
    private Main() {}

    public static void main(String[] args) { System.exit(run(args, System.out, System.err)); }

    public static int run(String[] args, PrintStream out, PrintStream err) {
        return run(args, out, err, false);
    }

    /** Preserve the bank limit's structured fields for in-process MCP tool calls. */
    public static int runForMcp(String[] args, PrintStream out, PrintStream err) {
        return run(args, out, err, true);
    }

    private static int run(String[] args, PrintStream out, PrintStream err, boolean propagateBankLimit) {
        try {
            if (args.length == 1 && (args[0].equals("--help") || args[0].equals("-h"))) {
                usage(out); return 0;
            }
            if (args.length == 0) throw new IllegalArgumentException("expected a command");
            switch (args[0]) {
                case "mcp" -> {
                    requireArguments(args, 1);
                    com.opensmpsdeck.headless.mcp.McpServer.run(System.in, out);
                }
                case "rom" -> RomCli.run(args, out);
                case "catalog" -> CatalogueCli.run(args, out);
                case "notes", "reference" -> ReviewCli.run(args, out);
                case "group" -> GroupCli.run(args, out);
                case "reconstruct" -> ReconstructionCli.run(args, out, err);
                case "bench" -> {
                    return BenchCli.run(args, out, new BenchCli.Hooks(ReconstructionCli::run,
                            S3kRenderer::timelineSequencer, path -> new com.google.gson.Gson().toJsonTree(MidiScore.read(path))));
                }
                case "copy-arrangement" -> {
                    requireArguments(args, 3);
                    Path input = Path.of(args[1]), output = Path.of(args[2]);
                    requireDifferentFiles(input, output);
                    try {
                        var copy = NativeArrangement.editableCopy(ProjectFiles.load(input).project());
                        ProjectFiles.save(output, copy, null);
                        out.printf("Saved editable copy with %d clips to %s%n", copy.clips().size(), output);
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Arrangement conversion interrupted", stopped);
                    }
                }
                case "stock-table" -> {
                    if (args.length < 4 || !args[1].equals("build"))
                        throw new IllegalArgumentException("Expected stock-table build ROM OUT.json [--driver DRIVER] [--rom REVISION ...]");
                    var options = new PortableOptions.Cli();
                    for (int at = 4; at < args.length;) {
                        if (!List.of("--driver", "--rom").contains(args[at]))
                            throw new IllegalArgumentException("Unknown stock-table option " + args[at]);
                        at = options.read(args, at);
                    }
                    var roms = new java.util.ArrayList<Path>();
                    roms.add(Path.of(args[2]));
                    roms.addAll(options.roms());
                    StockTable.build(roms, Path.of(args[3]), PackageDriver.supported(options.options().driver()));
                }
                case "rom-patch" -> RomPatchCommand.run(args, out, err);
                case "rom-jukebox" -> JukeboxCommand.run(args, out, err);
                case "list-rom-songs" -> {
                    requireArguments(args, 2);
                    for (var song : S3kRomImporter.listSongs(Path.of(args[1]))) {
                        out.printf(Locale.ROOT, "0x%02X\t%s%n", song.id(), song.name());
                    }
                }
                case "import-rom-song" -> {
                    requireArguments(args, 4);
                    Path input = Path.of(args[1]), output = Path.of(args[3]);
                    requireDifferentFiles(input, output);
                    int id = parseMusicId(args[2]);
                    var song = S3kRomImporter.readSong(input, id);
                    ProjectFiles.save(output, song, null);
                    out.printf(Locale.ROOT, "Imported 0x%02X %s to %s%n", id, song.name(), output);
                    if (id == 0x2A) out.println("Extra Life restores prior music. Render with --previous-project and --previous-frames.");
                }
                case "validate-project", "validate" -> {
                    if (args.length < 2) throw new IllegalArgumentException("validate-project expects PROJECT");
                    Path input = Path.of(args[1]);
                    var project = PortablePackages.openProject(input, parseRoms(args, 2), err);
                    var compiled = ProjectCompiler.compileWithAssets(project);
                    byte[] song = S3kBinary.validateAndCopy(compiled);
                    if (compiled.nativeProgram() != null) {
                        out.printf(Locale.ROOT, "Valid native S3K project \"%s\" (%d bank bytes, header %04X)%n",
                                project.name(), song.length,
                                compiled.nativeProgram().bankBase() + compiled.nativeProgram().headerOffset());
                    } else {
                        String groups = project.groupSequences().isEmpty() ? ""
                                : project.groupSequences().size() + " group sequences, ";
                        out.println("Valid S3K project \"" + project.name() + "\": " + project.sequences().size()
                                + " sequences, " + groups + project.clips().size() + " clips, " + song.length
                                + " compiled bytes (" + input + ")");
                    }
                }
                case "describe-notes" -> ArrangementNoteContext.run(java.util.Arrays.copyOfRange(args, 1, args.length), out);
                case "inspect-project" -> {
                    requireArguments(args, 2);
                    var compiled = ProjectCompiler.compileWithAssets(ProjectFiles.load(Path.of(args[1])).project());
                    if (compiled.nativeProgram() == null)
                        throw new IllegalArgumentException("inspect-project requires a native bank project");
                    inspect(compiled, out);
                }
                case "compile-project" -> {
                    boolean linear = args.length == 4 && args[3].equals("--linear");
                    if (!linear) requireArguments(args, 3);
                    Path input = Path.of(args[1]), output = Path.of(args[2]);
                    requireDifferentFiles(input, output);
                    var project = ProjectFiles.load(input).project();
                    var compiled = linear ? ProjectCompiler.compileWithAssets(project, ProjectCompiler.Encoding.LINEAR)
                            : ProjectCompiler.compileWithAssets(project);
                    byte[] song = ProjectExport.rawBytes(compiled);
                    writeNewBinary(output, song);
                    out.println("Compiled S3K project to " + output + " (" + song.length + " bytes)");
                }
                case "compile-package" -> {
                    if (args.length < 3) throw new IllegalArgumentException("compile-package expects PROJECT OUTPUT");
                    Path input = Path.of(args[1]), output = Path.of(args[2]);
                    requireDifferentFiles(input, output);
                    var flags = new PortableOptions.Cli();
                    for (int at = 3; at < args.length;) at = flags.read(args, at);
                    var options = flags.options();
                    if (!options.replacements().isEmpty()) throw new IllegalArgumentException("--replace requires export --format mod");
                    if (!flags.portable() && flags.hasPackageOptions())
                        throw new IllegalArgumentException("Portable package options require --portable");
                    var project = ProjectFiles.loadSource(input);
                    if (flags.portable()) {
                        var payload = PortablePackageWriter.write(project, output, options);
                        PortablePackages.printWriteWarnings(payload, err);
                    } else {
                        var settings = new ProjectExport.PortableSettings(null, true, null, null, null,
                                java.util.List.of(), java.util.List.of(), null, false, false, flags.roms());
                        var export = new ProjectExport.Options(ProjectExport.Format.PACKAGE, null, null, null, null,
                                false, false, settings);
                        ProjectProvenance.printWarnings(ProjectExport.write(project, null, output, export,
                                (done, total, message) -> {}), err);
                    }
                    out.println("Exported " + options.driver().toUpperCase(Locale.ROOT) + " bank and declared resources to " + output);
                }
                case "validate-package", "inspect-package", "render-package" -> {
                    return PortablePackages.cli(args, out, err);
                }
                case "demo-project" -> {
                    requireArguments(args, 2);
                    Path output = Path.of(args[1]);
                    ProjectFiles.save(output, DemoProject.create(), null);
                    out.println("Created demo project " + output
                            + "; use validate-project, compile-project or render-project to work with it");
                }
                case "demo", "render", "render-project" -> render(args, out, err);
                case "export" -> {
                    if (!RomPatchCommand.exportAlias(args, out, err)) ProjectExport.cli(args, out, err);
                }
                case "render-compare" -> RenderComparison.cli(args, out);
                default -> throw new IllegalArgumentException("unknown command: " + args[0]);
            }
            return 0;
        } catch (IllegalArgumentException | IOException failure) {
            var limit = ProjectCompiler.BankLimitException.from(failure);
            if (limit != null) {
                if (propagateBankLimit) throw limit;
                err.println("Error: " + limit.getMessage());
                return 2;
            }
            String message = failure instanceof FileAlreadyExistsException exists
                    ? "output already exists: " + exists.getFile() : failure.getMessage();
            err.println("Error: " + message);
            if (args.length == 0 || !args[0].equals("reconstruct")) usage(err);
            return 2;
        }
    }

    private static void inspect(CompiledProject compiled, PrintStream out) {
        var analysis = NativeBankAnalysis.inspectForEditing(compiled);
        out.printf(Locale.ROOT, "Native S3K bank %04X, header %04X, %d bytes%n",
                compiled.nativeProgram().bankBase(), analysis.headerAddress(), analysis.bank().length);
        if (analysis.requiresPreviousMusic()) {
            out.println("Playback requires --previous-project and --previous-frames.");
        }
        out.println("Address  Bytes              Meaning");
        for (var event : analysis.events()) {
            var bytes = new StringBuilder();
            for (int value : event.bytes()) {
                if (!bytes.isEmpty()) bytes.append(' ');
                bytes.append(String.format(Locale.ROOT, "%02X", value & 0xFF));
            }
            out.printf(Locale.ROOT, "%04X     %-18s %s%n", event.address(), bytes, event.meaning());
        }
    }

    private static void render(String[] args, PrintStream out, PrintStream err) throws IOException {
        boolean demo = args[0].equals("demo");
        boolean projectRender = args[0].equals("render-project");
        int positional = demo ? 2 : 3;
        if (args.length < positional) {
            throw new IllegalArgumentException("wrong number of arguments for " + args[0]);
        }
        int presentations = 120;
        var loudness = ExportLoudness.OFF;
        int previousPresentations = 0;
        Path previousPath = null;
        var roms = new java.util.ArrayList<Path>();
        Double start = null, end = null;
        List<String> solo = List.of(), mute = List.of();
        var options = new HashSet<String>();
        for (int at = positional; at < args.length;) {
            String option = args[at++];
            if (!options.add(option) && !option.equals("--rom")) throw new IllegalArgumentException("duplicate option " + option);
            if (option.equals("--json")) continue;
            if (option.equals("--force") || option.equals("--linear")) {
                if (!projectRender) throw new IllegalArgumentException(option + " requires render-project");
                continue;
            }
            if (at == args.length) throw new IllegalArgumentException("Missing value for " + option);
            String value = args[at++];
            switch (option) {
                case "--loudness" -> loudness = ExportLoudness.parse(value);
                case "--frames" -> presentations = parsePresentations(option, value);
                case "--solo", "--mute", "--start", "--end" -> {
                    if (!projectRender) throw new IllegalArgumentException(option + " requires render-project");
                    switch (option) {
                        case "--solo" -> solo = ReconstructionView.csv(value);
                        case "--mute" -> mute = ReconstructionView.csv(value);
                        case "--start" -> start = Double.parseDouble(value);
                        case "--end" -> end = Double.parseDouble(value);
                        default -> throw new AssertionError(option);
                    }
                }
                case "--rom" -> {
                    if (!projectRender) throw new IllegalArgumentException("--rom requires render-project");
                    roms.add(Path.of(value));
                }
                case "--previous-project" -> {
                    if (!projectRender) throw new IllegalArgumentException(option + " requires render-project");
                    previousPath = Path.of(value);
                }
                case "--previous-frames" -> {
                    if (!projectRender) throw new IllegalArgumentException(option + " requires render-project");
                    previousPresentations = parsePresentations(option, value);
                    S3kRenderer.validatePreviousPresentations(previousPresentations);
                }
                default -> throw new IllegalArgumentException("unknown option " + option);
            }
        }
        if ((previousPath == null) != (previousPresentations == 0)) {
            throw new IllegalArgumentException("--previous-project and --previous-frames must be used together");
        }
        S3kRenderer.validatePresentations(presentations);
        Path output = Path.of(args[demo ? 1 : 2]);
        int projectEnd = presentations;
        CompiledProject song;
        TargetPlayback playback = null;
        if (demo) {
            song = new CompiledProject(S3kDemo.song(), List.of());
        } else {
            Path input = Path.of(args[1]);
            requireDifferentFiles(input, output);
            if (projectRender) {
                var project = PortablePackages.openProject(input, roms, err);
                playback = TargetPlayback.prepare(project, options.contains("--linear")
                        ? ProjectCompiler.Encoding.LINEAR : ProjectCompiler.Encoding.COMPACT);
                song = playback.compiled();
                if (start != null || end != null) projectEnd = ProjectRenderTiming.presentationCount(project);
                if (!options.contains("--frames")) {
                    if (song.nativeProgram() != null) {
                        presentations = ProjectRenderTiming.presentationCount(project);
                    } else if (ProjectCompiler.dacEndTick(project) > 0) {
                        presentations = Math.max(presentations, ProjectRenderTiming.presentationCount(project));
                    }
                }
            } else {
                try (var stream = Files.newInputStream(input)) {
                    song = new CompiledProject(stream.readNBytes(S3kBinary.MAX_BYTES + 1), List.of());
                }
            }
        }
        boolean bounded = start != null || end != null;
        int limit = options.contains("--frames") || !bounded ? presentations : projectEnd;
        var range = bounded ? WaveFile.Range.seconds(start == null ? 0 : start, end == null ? limit / 60.0 : end)
                : new WaveFile.Range(0, presentations);
        if (options.contains("--frames") && range.end() > limit)
            throw new IllegalArgumentException("Range exceeds --frames");
        var mask = ReconstructionView.laneMask(solo, mute);
        ExportLoudness.Report report;
        var warmupPath = previousPath;
        int warmupFrames = previousPresentations;
        int duration = presentations;
        var selectedPlayback = playback;
        try (var target = new ExportTarget(output, options.contains("--force"))) {
            report = loudness.writeWave(target.path(), wav -> {
                if (warmupPath == null) {
                    if (selectedPlayback != null) WaveFile.renderRange(selectedPlayback, wav, range, mask);
                    else if (bounded || !mask.equals(S3kRenderer.ChannelMask.NONE)) WaveFile.renderRange(song, wav, range, mask);
                    else WaveFile.render(song, wav, duration);
                } else {
                    requireDifferentFiles(warmupPath, output);
                    var previous = PortablePackages.openProject(warmupPath, roms, err);
                    if ((selectedPlayback != null && !selectedPlayback.target().s3kRules()) || !previous.target().s3kRules())
                        throw new IllegalArgumentException("Previous-music restoration is available for S3K playback");
                    WaveFile.renderWithPreviousMusic(ProjectCompiler.compileWithAssets(previous), warmupFrames, song, wav, range, mask);
                }
            });
            target.publish();
        }
        if (options.contains("--json")) {
            var result = new com.google.gson.JsonObject();
            result.addProperty("output", output.toString());
            result.addProperty("presentations", range.count());
            if (report != null) result.add("loudness", new com.google.gson.Gson().toJsonTree(report));
            out.println(result);
            return;
        }
        if (report != null) out.println(report.summary());
        out.println("Rendered " + range.count() + " presentations to " + output
                + " (48 kHz stereo, " + DeckNames.DRIVER + " " + (playback == null ? "S3K" : playback.target().name())
                + " driver, pinned OpenGGF accurate core)");
    }

    private static List<Path> parseRoms(String[] args, int at) {
        var roms = new java.util.ArrayList<Path>();
        while (at < args.length) {
            if (!args[at++].equals("--rom") || at == args.length)
                throw new IllegalArgumentException("Expected --rom PATH");
            roms.add(Path.of(args[at++]));
        }
        return roms;
    }

    private static int parsePresentations(String option, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException failure) {
            throw new IllegalArgumentException(option + " must be an integer from 1 to 36000");
        }
    }

    private static int parseMusicId(String value) {
        try {
            return value.regionMatches(true, 0, "0x", 0, 2)
                    ? Integer.parseInt(value.substring(2), 16) : Integer.parseInt(value);
        } catch (NumberFormatException failure) {
            throw new IllegalArgumentException("Music ID must be decimal or hexadecimal with a 0x prefix");
        }
    }

    static void requireArguments(String[] args, int count) {
        if (args.length != count) throw new IllegalArgumentException("wrong number of arguments for " + args[0]);
    }

    static void requireDifferentFiles(Path input, Path output) throws IOException {
        if (input.toAbsolutePath().normalize().equals(output.toAbsolutePath().normalize())
                || (Files.exists(output) && Files.isSameFile(input, output))) {
            throw new IllegalArgumentException("input and output must be different files");
        }
    }

    static void writeNewBinary(Path output, byte[] song) throws IOException {
        // The compiler finishes before CREATE_NEW; malformed sources never leave an output.
        var created = Files.newOutputStream(output, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        boolean complete = false;
        try {
            try (var stream = created) { stream.write(song); }
            complete = true;
        } finally {
            if (!complete) Files.deleteIfExists(output);
        }
    }

    private static void usage(PrintStream out) {
        out.println(DeckNames.PRODUCT + " — Mega Drive / Genesis music tools");
        out.println("Usage: java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar demo OUTPUT.wav [--frames N]");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar render INPUT.bin OUTPUT.wav [--frames N]");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar demo-project OUTPUT.json");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar list-rom-songs ROM");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar " + RomPatchCommand.USAGE);
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar " + JukeboxCommand.USAGE);
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar import-rom-song ROM MUSIC_ID OUTPUT.json");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar copy-arrangement PROJECT.json OUTPUT.json");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar validate-project PROJECT.json");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar group create PROJECT.json GROUP_ID NAME PLACEMENT_ID... [--in GROUP_ID]");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar group place PROJECT.json GROUP_ID PLACEMENT_ID START LENGTH [--in GROUP_ID]");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar group ungroup PROJECT.json PLACEMENT_ID [--in GROUP_ID]");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar describe-notes PROJECT.json --sequence ID --notes IDS [--clip JSON] [--context 1bar] [--revision HASH]");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar inspect-project PROJECT.json");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar compile-project PROJECT.json OUTPUT.bin [--linear]");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar compile-package PROJECT.json OUTPUT.smps.zip [--rom PATH] [--portable [--driver s1|s2|s3k|candescence] [--speed-up-tempo S3K_BYTE] [--strict-tempo] [--retail-patch]]");
        out.println("       validate-package PKG [--rom PATH ...] [--render OUT.wav --frames N]");
        out.println("       inspect-package PKG");
        out.println("       render-package PKG OUT.wav [--rom PATH ...] [--frames N]");
        out.println("       stock-table build ROM OUT.json [--driver DRIVER] [--rom REVISION ...]");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar render-project PROJECT.json OUTPUT.wav [--frames N] [--linear] [--force] [--loudness off|-14] [--json]");
        out.println("           [--solo LANES] [--mute LANES] [--start S] [--end S]");
        out.println("           [--previous-project PROJECT.json --previous-frames N]");
        out.println("       render-compare WORK_DIR (--start S --end S | --section NAME) [--time source|project] [--reference WAV] [--render WAV] [--force] OUT.wav|OUT.mp3");
        out.println("       java -jar opensmpsdeck-headless-0.1.0-SNAPSHOT.jar catalog --help");
        RomCli.usage(out);
        ReconstructionCli.usage(out);
        out.println("       mcp  (stdio Model Context Protocol server)");
        ReviewCli.usage(out);
        BenchCli.usage(out);
        out.println("Previous-project warm-up sets the state restored by a cue. WAV starts at the cue.");
        out.println("N: 1..36000 NTSC presentations, default 120; native projects use previewFrames and arranged DAC projects include their sample tail.");
        out.println("Outputs must not already exist. Projects: strict JSON versions 1–5 with explicit native-bank dependencies.");
        out.println("       export PROJECT.json|WORK_DIR|PACKAGE.smps.zip OUTPUT --format wav|mp3|vgm|smps|package|portable|mod|disasm|jukebox");
        out.println("              Portable/mod: [--driver s1|s2|s3k|candescence] [--speed-up-tempo S3K_BYTE] [--strict-tempo] [--retail-patch]");
        out.println("       export PROJECT OUTPUT --format rom|bps [ROM patch options]");
        out.println("              [--start SEC] [--end SEC] [--fade SEC] [--loops N] [--stems [--zip]]");
        out.println("WAV/MP3 export masters to -14 LUFS by default. Use --loudness off for raw chip audio.");
        out.println("render-project, render and demo default to raw PCM. Use --loudness -14 for a mastered copy.");
        out.println("Binary input: finite standalone S3K data, local FM voices; envelope/DAC dependencies require render-project.");
    }
}
