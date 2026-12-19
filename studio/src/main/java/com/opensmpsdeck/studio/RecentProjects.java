package com.opensmpsdeck.studio;

import com.opensmpsdeck.project.ProjectFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** Recently opened project files, newest first, kept in the user's Studio preferences. */
final class RecentProjects {
    static final int LIMIT = 8;
    private static final String LEGACY_DEMO_ADOPTED = "legacy-demo-adopted";

    record Entry(Path path, String name) {}

    private final Preferences preferences;

    RecentProjects(Preferences preferences) {
        this.preferences = preferences;
    }

    static RecentProjects user() {
        return new RecentProjects(Preferences.userNodeForPackage(RecentProjects.class).node("recent-projects"));
    }

    /** Entries whose files still exist, newest first. Missing files are dropped from the list. */
    synchronized List<Entry> entries() {
        var stored = stored();
        var present = stored.stream().filter(entry -> Files.isRegularFile(entry.path())).toList();
        if (present.size() != stored.size()) store(present);
        return present;
    }

    /** Moves the project to the front, recording the name shown on the Start page. */
    synchronized void opened(Path path, String name) {
        Path normal = path.toAbsolutePath().normalize();
        var updated = new ArrayList<Entry>();
        updated.add(new Entry(normal, clean(name, normal)));
        for (var entry : stored()) if (!entry.path().equals(normal)) updated.add(entry);
        store(updated.subList(0, Math.min(LIMIT, updated.size())));
    }

    /** Updates the shown name of a listed project without reordering the list. */
    synchronized void renamed(Path path, String name) {
        Path normal = path.toAbsolutePath().normalize();
        var stored = stored();
        var updated = stored.stream().map(entry -> entry.path().equals(normal)
                ? new Entry(normal, clean(name, normal)) : entry).toList();
        if (!updated.equals(stored)) store(updated);
    }

    /**
     * Lists the demo that earlier releases created on a no-argument launch, once, so work
     * saved there stays one click away now that Studio opens on the Start page instead.
     */
    synchronized void adoptLegacyDemo(Path demo) {
        if (preferences.getBoolean(LEGACY_DEMO_ADOPTED, false)) return;
        preferences.putBoolean(LEGACY_DEMO_ADOPTED, true);
        if (!Files.isRegularFile(demo)) {
            flush();
            return;
        }
        Path normal = demo.toAbsolutePath().normalize();
        var stored = stored();
        if (stored.stream().noneMatch(entry -> entry.path().equals(normal)) && stored.size() < LIMIT) {
            String name;
            try {
                name = ProjectFiles.loadSource(normal).name();
            } catch (IOException | IllegalArgumentException unreadable) {
                name = normal.getFileName().toString();
            }
            var updated = new ArrayList<>(stored);
            updated.add(new Entry(normal, clean(name, normal)));
            store(updated);
        } else {
            flush();
        }
    }

    /** Preferences refuse control characters and very long values. Names are display text only. */
    private static String clean(String name, Path path) {
        String text = name == null ? "" : name.replaceAll("\\p{Cntrl}", " ").strip();
        if (text.isEmpty()) text = path.getFileName().toString();
        return text.length() > 200 ? text.substring(0, 200) : text;
    }

    private List<Entry> stored() {
        var entries = new ArrayList<Entry>();
        for (int i = 0; i < LIMIT; i++) {
            String path = preferences.get("path." + i, null);
            if (path == null) break;
            try {
                entries.add(new Entry(Path.of(path), preferences.get("name." + i, Path.of(path).getFileName().toString())));
            } catch (InvalidPathException ignored) {
                // A path from another platform. Drop it.
            }
        }
        return entries;
    }

    private void store(List<Entry> entries) {
        for (int i = 0; i < LIMIT; i++) {
            if (i < entries.size()) {
                preferences.put("path." + i, entries.get(i).path().toString());
                preferences.put("name." + i, entries.get(i).name());
            } else {
                preferences.remove("path." + i);
                preferences.remove("name." + i);
            }
        }
        flush();
    }

    private void flush() {
        try {
            preferences.flush();
        } catch (BackingStoreException ignored) {
            // The list is a convenience. Studio still works if it cannot be saved.
        }
    }
}
