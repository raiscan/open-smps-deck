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
        var songs = new ArrayList<RomPatchInput.S3kSong>();
        for (var source : sources) songs.add(RomPatchInput.loadS3k(source));
        var titles = titles(sources, songs.stream().map(RomPatchInput.S3kSong::title).toList());
        var entries = new ArrayList<S3kJukebox.Entry>();
        for (int index = 0; index < sources.size(); index++) {
            var source = sources.get(index);
            var song = songs.get(index);
            var compiled = song.song().compiled();
            byte[] score;
            try {
                score = JukeboxScore.of(compiled).bytes();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while building the note view for " + source, interrupted);
            }
            entries.add(new S3kJukebox.Entry(titles.get(index), compiled, song.song().relocations(), score));
        }
        var clean = library.resolve(RomGame.S3K, rom);
        var result = S3kJukebox.build(clean.bytes(), entries, options);
        var written = RomExport.writeImage(result.bytes(), out, clean.path(), force);
        var report = result.report();
        report.addProperty("out", written.toString());
        return report;
    }

    /**
     * Project names, with the nearest folder that tells them apart added to
     * any name that several songs share, as in "ouse - neon".
     */
    static List<String> titles(List<Path> sources, List<String> names) {
        var result = new ArrayList<String>(names);
        for (int index = 0; index < names.size(); index++) {
            String name = names.get(index) == null ? "" : names.get(index).strip();
            var twins = new ArrayList<Integer>();
            for (int other = 0; other < names.size(); other++)
                if (other != index && name.equalsIgnoreCase(names.get(other) == null ? "" : names.get(other).strip()))
                    twins.add(other);
            if (twins.isEmpty()) continue;
            Path own = sources.get(index).toAbsolutePath().normalize().getParent();
            String label = null;
            for (Path folder = own; folder != null && folder.getFileName() != null && label == null; folder = folder.getParent()) {
                int depth = own.getNameCount() - folder.getNameCount();
                String part = folder.getFileName().toString();
                boolean distinct = true;
                for (int twin : twins) {
                    Path theirs = sources.get(twin).toAbsolutePath().normalize().getParent();
                    for (int up = 0; up < depth && theirs != null; up++) theirs = theirs.getParent();
                    if (theirs != null && theirs.getFileName() != null && theirs.getFileName().toString().equals(part))
                        distinct = false;
                }
                if (distinct) label = part;
            }
            if (label != null) result.set(index, name.isEmpty() ? label : name + " - " + label);
        }
        return result;
    }
}
