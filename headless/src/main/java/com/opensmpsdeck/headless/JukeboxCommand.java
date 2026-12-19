package com.opensmpsdeck.headless;

import com.google.gson.GsonBuilder;
import com.opensmpsdeck.headless.rom.RomLibrary;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;

/** Build a single cartridge with a selectable music driver and song list. */
final class JukeboxCommand {
    static final String USAGE = "rom-jukebox OUT.gen PROJECT... [--driver opensmps|s3k] [--rom PATH] [--slot ID] [--autoplay N|none] [--loop] [--force]";

    private JukeboxCommand() {}

    static void run(String[] args, PrintStream out, PrintStream err) throws IOException {
        if (args.length < 3 || args[1].startsWith("--")) throw new IllegalArgumentException("Expected " + USAGE);
        Path output = Path.of(args[1]), rom = null;
        Integer slot = null;
        String driver = null;
        Integer autoplay = 0;
        var flags = new HashSet<String>();
        var sources = new ArrayList<Path>();
        for (int i = 2; i < args.length; i++) {
            String arg = args[i];
            if (!arg.startsWith("--")) {
                sources.add(Path.of(arg));
                continue;
            }
            if (!flags.add(arg)) throw new IllegalArgumentException("Duplicate option " + arg);
            switch (arg) {
                case "--driver" -> driver = value(args, ++i, arg);
                case "--rom" -> rom = Path.of(value(args, ++i, arg));
                case "--slot" -> slot = RomPatchCommand.slot(value(args, ++i, arg));
                case "--autoplay" -> autoplay = autoplay(value(args, ++i, arg));
                case "--loop", "--force" -> {}
                default -> throw new IllegalArgumentException("Unknown option " + arg);
            }
        }
        if (sources.isEmpty()) throw new IllegalArgumentException("Expected at least one project or package. " + USAGE);
        var report = Jukebox.export(RomLibrary.userLibrary(), sources, rom, output,
                new Jukebox.Options(driver, slot, flags.contains("--loop"), autoplay), flags.contains("--force"));
        report.getAsJsonArray("warnings").forEach(warning -> err.println(warning.getAsString()));
        out.println(new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(report));
    }

    private static Integer autoplay(String value) {
        if (value.equalsIgnoreCase("none")) return null;
        try {
            int song = Integer.parseInt(value);
            if (song < 1) throw new NumberFormatException();
            return song - 1;
        } catch (NumberFormatException malformed) {
            throw new IllegalArgumentException("Invalid --autoplay '" + value + "'. Use a song number from 1, or none.");
        }
    }

    private static String value(String[] args, int index, String flag) {
        if (index >= args.length || args[index].startsWith("--"))
            throw new IllegalArgumentException("Missing " + flag + " value");
        return args[index];
    }
}
