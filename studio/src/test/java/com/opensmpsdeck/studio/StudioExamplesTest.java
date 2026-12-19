package com.opensmpsdeck.studio;

import com.opensmpsdeck.project.ProjectFiles;
import com.opensmpsdeck.studio.StudioExamples.CopyState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import static org.junit.jupiter.api.Assertions.*;

class StudioExamplesTest {
    private static final Path REPOSITORY_EXAMPLES = Path.of("..", "examples");

    @TempDir Path folder;

    @Test void everyStartPageExampleIsBundledUnchangedAndListedOnce() throws Exception {
        var listed = StudioExamples.ALL.stream().map(StudioExamples.Example::file).collect(Collectors.toSet());
        assertEquals(StudioExamples.ALL.size(), listed.size(), "duplicate example files");
        var resources = StudioExamples.class.getResource(StudioExamples.RESOURCE_FOLDER);
        assertNotNull(resources);
        try (var files = Files.list(Path.of(resources.toURI()))) {
            var shipped = files.map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".smps.json")).collect(Collectors.toSet());
            assertEquals(listed, shipped, "only Start page examples should be bundled");
        }
        for (var example : StudioExamples.ALL)
            assertEquals(Files.readString(REPOSITORY_EXAMPLES.resolve(example.file())), StudioExamples.original(example),
                    example.file() + " must be bundled exactly as committed");
        assertEquals(1, StudioExamples.ALL.stream().filter(StudioExamples.Example::recommended).count());
        assertEquals("Lantern walk", StudioExamples.recommended().name());
    }

    @Test void everyExampleCopyOpensAndCompiles() throws Exception {
        var examples = new StudioExamples(folder);
        for (var example : StudioExamples.ALL) {
            assertEquals(CopyState.NONE, examples.state(example));
            Path copy = examples.openCopy(example);
            assertEquals(folder.resolve(example.file()), copy);
            var loaded = ProjectFiles.load(copy).project();
            assertEquals(StudioExamples.originalProject(example), loaded, example.file());
            assertEquals(CopyState.UNCHANGED, examples.state(example));
            assertTrue(examples.isCopy(copy));
        }
        assertFalse(examples.isCopy(REPOSITORY_EXAMPLES.resolve("lantern-walk.smps.json")));
    }

    @Test void openingAgainKeepsTheUsersEdits() throws Exception {
        var examples = new StudioExamples(folder);
        var lantern = StudioExamples.recommended();
        Path copy = examples.openCopy(lantern);
        var loaded = ProjectFiles.load(copy);
        var edited = loaded.project().withSettings("My lantern", loaded.project().ticksPerBeat(), loaded.project().tempo());
        ProjectFiles.save(copy, edited, loaded.revision());
        assertEquals(CopyState.EDITED, examples.state(lantern));

        assertEquals(copy, examples.openCopy(lantern));
        assertEquals("My lantern", ProjectFiles.load(copy).project().name());
        assertEquals(Files.readString(REPOSITORY_EXAMPLES.resolve(lantern.file())), StudioExamples.original(lantern));
    }

    @Test void freshCopiesTakeTheNextFreeNameAndNeverOverwrite() throws Exception {
        var examples = new StudioExamples(folder);
        var lantern = StudioExamples.recommended();
        Path first = examples.openCopy(lantern);
        Path taken = Files.writeString(folder.resolve("lantern-walk-2.smps.json"), "someone else's file");

        Path fresh = examples.freshCopy(lantern);
        assertEquals(folder.resolve("lantern-walk-3.smps.json"), fresh);
        assertEquals("someone else's file", Files.readString(taken));
        assertEquals(StudioExamples.originalProject(lantern), ProjectFiles.load(fresh).project());
        assertEquals(StudioExamples.originalProject(lantern), ProjectFiles.load(first).project());
        assertEquals(folder.resolve("lantern-walk-4.smps.json"), examples.freshCopy(lantern));
    }

    @Test void anUnreadableCopyIsReportedAndLeftAlone() throws Exception {
        var examples = new StudioExamples(folder);
        var garden = StudioExamples.ALL.get(1);
        Path copy = Files.writeString(folder.resolve(garden.file()), "{ not a project");
        assertEquals(CopyState.UNREADABLE, examples.state(garden));
        assertEquals(copy, examples.openCopy(garden));
        assertEquals("{ not a project", Files.readString(copy));
        Path fresh = examples.freshCopy(garden);
        assertEquals("signal-garden-2.smps.json", fresh.getFileName().toString());
        assertEquals("{ not a project", Files.readString(copy));
    }

    @Test void displayShortensTheHomeFolderOnly() {
        Path home = Path.of(System.getProperty("user.home")).toAbsolutePath().normalize();
        assertEquals("~" + home.getFileSystem().getSeparator() + "songs",
                StudioExamples.display(home.resolve("songs")));
        Path elsewhere = home.getRoot().resolve("srv").resolve("songs");
        assertEquals(elsewhere.toString(), StudioExamples.display(elsewhere));
    }
}
