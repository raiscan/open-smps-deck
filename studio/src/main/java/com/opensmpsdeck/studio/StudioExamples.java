package com.opensmpsdeck.studio;

import com.opensmpsdeck.project.ProjectFiles;
import com.opensmpsdeck.project.ProjectFormat;
import com.opensmpsdeck.project.StudioProject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * The original example songs bundled in the Studio JAR, and the user's own copies of them.
 *
 * <p>The bundled sources are read-only resources. Opening an example opens a copy in the
 * user's data folder. A copy is created only when none exists, and a fresh copy always takes
 * a new file name, so neither the originals nor the user's edits are ever overwritten.
 */
final class StudioExamples {
    static final String RESOURCE_FOLDER = "/com/opensmpsdeck/studio/examples/";

    enum Icon { NOTES, GROUPS, CONTROLS, ENVELOPE, DRUMS, BANK }

    /** A bundled example. {@code file} is both its resource name and its copy's name. */
    record Example(String file, String name, String kind, String summary, Icon icon, boolean recommended) {
        String stem() { return file.substring(0, file.length() - ".smps.json".length()); }
    }

    /** What the user already has for an example. */
    enum CopyState { NONE, UNCHANGED, EDITED, UNREADABLE }

    static final List<Example> ALL = List.of(
            new Example("lantern-walk.smps.json", "Lantern walk", "Arrangement",
                    "Eight bars of FM lead, bass and PSG answers.", Icon.NOTES, true),
            new Example("signal-garden.smps.json", "Signal garden", "Groups",
                    "Linked Chorus groups with a nested rhythm bed.", Icon.GROUPS, false),
            new Example("native-controls.smps.json", "Native controls", "Commands",
                    "Lantern walk with timed pan, modulation, detune and volume changes.", Icon.CONTROLS, false),
            new Example("voices-and-envelopes.smps.json", "Voices and envelopes", "Assets",
                    "Lantern walk with PSG volume and modulation envelopes.", Icon.ENVELOPE, false),
            new Example("dac-percussion.smps.json", "DAC percussion", "DAC samples",
                    "Lantern walk with a soft kick and brush snare on the DAC lane.", Icon.DRUMS, false),
            new Example("native-evening-clock.smps.json", "Evening clock", "Native bank",
                    "A native S3K bank with its event list and hex bytes. For experienced users.", Icon.BANK, false));

    private final Path folder;

    StudioExamples(Path folder) {
        this.folder = folder.toAbsolutePath().normalize();
    }

    /** Copies live beside the earlier no-argument demo, in the user's OpenSMPS-Deck data folder. */
    static StudioExamples user() {
        return new StudioExamples(dataFolder().resolve("examples"));
    }

    static Path dataFolder() {
        return Path.of(System.getProperty("user.home"), ".local", "share", "opensmpsdeck");
    }

    Path folder() { return folder; }

    static Example recommended() {
        return ALL.stream().filter(Example::recommended).findFirst().orElseThrow();
    }

    /** The bundled source text, exactly as shipped. */
    static String original(Example example) throws IOException {
        try (InputStream input = StudioExamples.class.getResourceAsStream(RESOURCE_FOLDER + example.file())) {
            if (input == null) throw new IOException("This build does not include the " + example.name() + " example");
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static StudioProject originalProject(Example example) throws IOException {
        try {
            return ProjectFormat.read(original(example));
        } catch (IllegalArgumentException invalid) {
            throw new IOException("The bundled " + example.name() + " example is invalid: " + invalid.getMessage(), invalid);
        }
    }

    /** Where the user's own copy of this example lives, whether or not it exists yet. */
    Path copy(Example example) {
        return folder.resolve(example.file());
    }

    boolean isCopy(Path path) {
        if (path == null) return false;
        Path normal = path.toAbsolutePath().normalize();
        return normal.getParent() != null && normal.getParent().equals(folder)
                && normal.getFileName().toString().endsWith(".smps.json");
    }

    CopyState state(Example example) {
        Path copy = copy(example);
        if (!Files.exists(copy)) return CopyState.NONE;
        try {
            var mine = ProjectFiles.loadSource(copy);
            return mine.equals(originalProject(example)) ? CopyState.UNCHANGED : CopyState.EDITED;
        } catch (IOException | IllegalArgumentException unreadable) {
            return CopyState.UNREADABLE;
        }
    }

    /** The user's copy, created from the bundled original only if there is none yet. */
    Path openCopy(Example example) throws IOException {
        Path copy = copy(example);
        if (Files.exists(copy)) return copy;
        try {
            return create(example, copy);
        } catch (FileAlreadyExistsException raced) {
            return copy;
        }
    }

    /** A new copy under the next free name: {@code lantern-walk-2.smps.json}, then -3 and so on. */
    Path freshCopy(Example example) throws IOException {
        for (int number = 2; number < 1000; number++) {
            Path candidate = folder.resolve(String.format(Locale.ROOT, "%s-%d.smps.json", example.stem(), number));
            if (Files.exists(candidate)) continue;
            try {
                return create(example, candidate);
            } catch (FileAlreadyExistsException raced) {
                // Another Studio window took this name first. Try the next one.
            }
        }
        throw new IOException("Too many copies of " + example.name() + " in " + folder);
    }

    private Path create(Example example, Path destination) throws IOException {
        Files.createDirectories(folder);
        // ProjectFiles creates new files with CREATE_NEW, so an existing file is never replaced.
        ProjectFiles.save(destination, originalProject(example), null);
        return destination;
    }

    /** Folder text for display, with the home folder shortened to ~. */
    static String display(Path path) {
        Path home = Path.of(System.getProperty("user.home")).toAbsolutePath().normalize();
        Path normal = path.toAbsolutePath().normalize();
        if (normal.startsWith(home) && !normal.equals(home))
            return "~" + normal.toString().substring(home.toString().length());
        return normal.toString();
    }
}
