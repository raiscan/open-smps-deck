package com.opensmpsdeck.headless;

import com.google.gson.JsonObject;
import com.opensmpsdeck.headless.rom.RomExport;
import com.opensmpsdeck.headless.rom.RomGame;
import com.opensmpsdeck.headless.rom.RomLibrary;
import com.opensmpsdeck.headless.rompatch.S3kJukebox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Shared jukebox export for the CLI and MCP. */
public final class Jukebox {
    private Jukebox() {}

    /** Songs play in list order. Returns the engine report with the output path. */
    public static JsonObject export(RomLibrary library, List<Path> sources, Path rom, Path out,
                                   S3kJukebox.Options options, boolean force) throws IOException {
        if (sources.isEmpty()) throw new IllegalArgumentException("Add at least one project or package to the jukebox.");
        for (var source : sources) {
            if (out.toAbsolutePath().normalize().equals(source.toAbsolutePath().normalize())
                    || (Files.exists(out) && Files.exists(source) && Files.isSameFile(out, source)))
                throw new IllegalArgumentException("The jukebox output must be a separate file from " + source);
        }
        var entries = new ArrayList<S3kJukebox.Entry>();
        for (var source : sources) {
            var song = RomPatchInput.loadS3k(source);
            entries.add(new S3kJukebox.Entry(song.title(), song.song().compiled(), song.song().relocations()));
        }
        var clean = library.resolve(RomGame.S3K, rom);
        var result = S3kJukebox.build(clean.bytes(), entries, options);
        var written = RomExport.writeImage(result.bytes(), out, clean.path(), force);
        var report = result.report();
        report.addProperty("out", written.toString());
        return report;
    }
}
