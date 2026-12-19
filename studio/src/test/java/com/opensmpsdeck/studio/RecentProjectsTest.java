package com.opensmpsdeck.studio;

import com.opensmpsdeck.project.DemoProject;
import com.opensmpsdeck.project.ProjectFiles;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.prefs.Preferences;
import static org.junit.jupiter.api.Assertions.*;

class RecentProjectsTest {
    @TempDir Path folder;
    private Preferences node;
    private RecentProjects recent;

    @BeforeEach void preferences() {
        // Maven points the preference root at target/test-preferences. Use a fresh node as well.
        node = Preferences.userRoot().node("opensmpsdeck-tests/recent-" + UUID.randomUUID());
        recent = new RecentProjects(node);
    }

    @AfterEach void removePreferences() throws Exception {
        node.removeNode();
    }

    private Path project(String name) throws Exception {
        return Files.writeString(folder.resolve(name), "{}");
    }

    @Test void newestFirstWithoutDuplicates() throws Exception {
        Path a = project("a.smps.json"), b = project("b.smps.json");
        recent.opened(a, "Alpha");
        recent.opened(b, "Beta");
        recent.opened(a, "Alpha again");
        assertEquals(List.of(new RecentProjects.Entry(a, "Alpha again"), new RecentProjects.Entry(b, "Beta")),
                recent.entries());
        assertEquals(recent.entries(), new RecentProjects(node).entries(), "the list survives a restart");
    }

    @Test void keepsTheNewestEightAndDropsMissingFiles() throws Exception {
        for (int i = 0; i < 10; i++) recent.opened(project("song-" + i + ".smps.json"), "Song " + i);
        var entries = recent.entries();
        assertEquals(RecentProjects.LIMIT, entries.size());
        assertEquals("Song 9", entries.getFirst().name());
        assertEquals("Song 2", entries.getLast().name());

        Files.delete(folder.resolve("song-9.smps.json"));
        assertEquals("Song 8", recent.entries().getFirst().name());
        assertEquals(RecentProjects.LIMIT - 1, new RecentProjects(node).entries().size());
    }

    @Test void renamingKeepsTheOrderAndNamesAreDisplaySafe() throws Exception {
        Path a = project("a.smps.json"), b = project("b.smps.json");
        recent.opened(a, "Alpha");
        recent.opened(b, "Beta");
        recent.renamed(a, "Renamed\u0000 alpha\n");
        assertEquals(List.of("Beta", "Renamed  alpha"), recent.entries().stream().map(RecentProjects.Entry::name).toList());
        recent.opened(b, "  ");
        assertEquals("b.smps.json", recent.entries().getFirst().name());
        recent.opened(a, "x".repeat(500));
        assertEquals(200, recent.entries().getFirst().name().length());
    }

    @Test void theEarlierDemoIsListedOnceIfItExists() throws Exception {
        Path missing = folder.resolve("missing-demo.smps.json");
        recent.adoptLegacyDemo(missing);
        assertTrue(recent.entries().isEmpty());

        Path demo = folder.resolve("studio-demo.smps.json");
        ProjectFiles.save(demo, DemoProject.create(), null);
        recent.adoptLegacyDemo(demo);
        assertTrue(recent.entries().isEmpty(), "adoption is checked once, on the first bare launch");

        var other = Preferences.userRoot().node("opensmpsdeck-tests/recent-" + UUID.randomUUID());
        var fresh = new RecentProjects(other);
        try {
            Path mine = project("mine.smps.json");
            fresh.opened(mine, "Mine");
            fresh.adoptLegacyDemo(demo);
            fresh.adoptLegacyDemo(demo);
            assertEquals(List.of(new RecentProjects.Entry(mine, "Mine"), new RecentProjects.Entry(demo, "Lantern walk")),
                    fresh.entries());
        } finally {
            other.removeNode();
        }
    }
}
