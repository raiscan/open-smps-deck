package com.opensmpsdeck.studio;

import com.opensmpsdeck.headless.CataloguePlayback;
import com.opensmpsdeck.headless.InstrumentCatalogue;
import com.opensmpsdeck.project.DemoProject;
import com.opensmpsdeck.project.ProjectFiles;
import com.opensmpsdeck.project.ProjectFormat;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ProjectCatalogueTest {
    @TempDir Path folder;

    @Test void scanSelectedProjectsOnlyAndReuseTheirInstruments() throws Exception {
        Path one = folder.resolve("lead.smps.json");
        Path two = folder.resolve("drums.smps.json");
        Path three = folder.resolve("reprise.smps.json");
        Path out = folder.resolve("Instruments.json");
        ProjectFiles.save(one, DemoProject.create(), null);
        var example = StudioExamples.ALL.stream().filter(e -> e.file().equals("dac-percussion.smps.json"))
                .findFirst().orElseThrow();
        var drums = ProjectFormat.read(StudioExamples.original(example));
        ProjectFiles.save(two, drums, null);
        ProjectFiles.save(three, drums.withSettings("Reprise", drums.ticksPerBeat(), drums.tempo()), null);
        Files.writeString(folder.resolve("unrelated.smps.json"), "Never read this");
        var built = ProjectCatalogue.build(List.of(one, two, three), out);
        var reopened = InstrumentCatalogue.open(out);
        assertEquals(3, reopened.indexedSongs());
        assertEquals(built.variants(), reopened.variants());
        assertTrue(reopened.issues().isEmpty());
        assertFalse(Files.readString(out).contains(folder.toString()));
        assertEquals(4, reopened.assets().stream()
                .filter(a -> a.kind() == InstrumentCatalogue.Kind.FM_VOICE).count(),
                "The two Glass keys patches have different track-volume flags. Only byte matches merge.");
        var search = new InstrumentCatalogue.Query("Glass keys", InstrumentCatalogue.Kind.FM_VOICE,
                null, null, null, null, 0, 30);
        var matches = reopened.search(search).items();
        assertEquals(2, matches.size());
        assertEquals(2, matches.stream().map(InstrumentCataloguePane::sourceLabel).distinct().count());
        var first = drums.samples().getFirst();
        var hit = reopened.variants().stream().filter(v -> v.name().equals(first.name())).findFirst().orElseThrow();
        assertEquals(2, hit.occurrences().stream().map(InstrumentCatalogue.Occurrence::source).distinct().count());
        var copy = CataloguePlayback.apply(reopened, hit.id(), DemoProject.create());
        assertEquals(first.rate(), copy.samples().getFirst().rate());
        assertArrayEquals(first.pcm(), copy.samples().getFirst().pcm());
    }

    @Test void noOverwriteOrPartialIndexOnFailure() throws Exception {
        Path song = folder.resolve("Existing.smps.json");
        Path bad = folder.resolve("Invalid.smps.json");
        Path out = folder.resolve("My instruments.json");
        ProjectFiles.save(song, DemoProject.create(), null);
        byte[] before = Files.readAllBytes(song);
        Files.writeString(bad, "broken");
        assertThrows(IOException.class, () -> ProjectCatalogue.build(List.of(song, bad), out));
        assertFalse(Files.exists(out));
        assertThrows(IOException.class, () -> ProjectCatalogue.build(List.of(song), song));
        assertArrayEquals(before, Files.readAllBytes(song));
        assertThrows(IOException.class, () -> ProjectCatalogue.build(List.of(), out));
        assertFalse(Files.exists(out));
    }
}
