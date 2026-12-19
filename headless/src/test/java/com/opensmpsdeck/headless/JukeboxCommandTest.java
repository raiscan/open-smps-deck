package com.opensmpsdeck.headless;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.opensmpsdeck.headless.rom.RomLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JukeboxCommandTest {
    private static final Path EXAMPLE = Path.of("../examples/lantern-walk.smps.json");
    private static final Jukebox.Options DEFAULT = new Jukebox.Options(null, null, false, 0);
    @TempDir Path temp;

    @Test void exportFormatBuildsTheSameCartridgeAsTheSongListCommand() throws Exception {
        var single = temp.resolve("song.gen");
        var list = temp.resolve("list.gen");
        var options = new String[] {"export", EXAMPLE.toString(), single.toString(), "--format", "jukebox"};
        try (var output = new PrintStream(new ByteArrayOutputStream())) {
            ProjectExport.cli(options, output, output);
            JukeboxCommand.run(new String[] {"rom-jukebox", list.toString(), EXAMPLE.toString()}, output, output);
            assertThrows(java.nio.file.FileAlreadyExistsException.class, () -> ProjectExport.cli(options, output, output));
            var conflict = assertThrows(IllegalArgumentException.class, () -> ProjectExport.cli(
                    new String[] {"export", EXAMPLE.toString(), single.toString(), "--format", "jukebox",
                            "--rom", temp.resolve("missing.gen").toString()}, output, output));
            assertTrue(conflict.getMessage().contains("rom-jukebox"), conflict::getMessage);
        }
        assertEquals(-1, Files.mismatch(single, list));
    }

    @Test void plainExportNeedsNoGameSettingsAndAcceptsEveryExample() throws Exception {
        var config = Files.writeString(temp.resolve("roms.json"), "This is deliberately invalid.");
        List<Path> sources;
        try (var files = Files.list(EXAMPLE.getParent())) {
            sources = files.filter(p -> p.toString().endsWith(".smps.json")).sorted().toList();
        }
        var out = temp.resolve("set.gen");
        var report = Jukebox.export(new RomLibrary(config), sources, null, out, DEFAULT, false);
        var image = Files.readAllBytes(out);
        assertEquals("opensmps", report.get("driver").getAsString());
        assertFalse(report.has("inputSha1"));
        assertEquals(sources.size(), report.getAsJsonArray("songs").size());
        assertEquals(sources.size(), ByteBuffer.wrap(image).getShort(0x10006));
        assertEquals(0, ByteBuffer.wrap(image).getShort(0x10008));
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(image)), report.get("outputSha256").getAsString());
    }

    @Test void onlyAnExplicitGameOptionUsesTheLibraryAndNoErrorFallsBack() throws IOException {
        var lib = new RomLibrary(temp.resolve("absent.json"));
        var out = temp.resolve("cart.gen");
        for (var options : List.of(new Jukebox.Options("s3k", null, false, null),
                new Jukebox.Options(null, 37, false, null))) {
            var missing = assertThrows(IllegalArgumentException.class,
                    () -> Jukebox.export(lib, List.of(EXAMPLE), null, out, options, false));
            assertTrue(missing.getMessage().contains("No s3k ROM configured"), missing.getMessage());
        }
        Path bad = Files.writeString(temp.resolve("bad.gen"), "wrong game");
        assertThrows(IllegalArgumentException.class, () -> Jukebox.export(lib, List.of(EXAMPLE), bad, out, DEFAULT, false));
        assertThrows(IllegalArgumentException.class, () -> new Jukebox.Options("opensmps", 37, false, 0).useOpenSmps(null));
        assertThrows(IllegalArgumentException.class, () -> new Jukebox.Options("opensmps", null, false, 0).useOpenSmps(bad));
        assertThrows(IllegalArgumentException.class, () -> new Jukebox.Options("s3", null, false, 0).useOpenSmps(null));
        assertFalse(Files.exists(out));
    }

    @Test void cliHonoursLoopAutoplayAndForceAndNeverPutsFolderNamesInTheMenu() throws Exception {
        Path a = Files.copy(EXAMPLE, Files.createDirectory(temp.resolve("private-one")).resolve("a.smps.json"));
        Path b = Files.copy(EXAMPLE, Files.createDirectory(temp.resolve("private-two")).resolve("b.smps.json"));
        Path out = temp.resolve("music.bin");
        var output = new ByteArrayOutputStream();
        var errors = new ByteArrayOutputStream();
        var args = new String[]{"rom-jukebox", out.toString(), a.toString(), b.toString(), "--driver", "opensmps",
                "--autoplay", "none", "--loop"};
        assertEquals(0, Main.run(args, new PrintStream(output), new PrintStream(errors)), errors::toString);
        var report = JsonParser.parseString(output.toString(StandardCharsets.UTF_8)).getAsJsonObject();
        var songs = report.getAsJsonArray("songs");
        assertEquals(2, songs.size());
        assertTrue(songs.get(1).getAsJsonObject().get("title").getAsString().endsWith("(2)"));
        byte[] bytes = Files.readAllBytes(out);
        assertFalse(new String(bytes, StandardCharsets.ISO_8859_1).contains("private-"));
        assertEquals(-1, ByteBuffer.wrap(bytes).getShort(0x10008));
        assertEquals(36000, songs.get(0).getAsJsonObject().get("scoreFrames").getAsInt());
        assertNotEquals(0, Main.run(args, new PrintStream(output), new PrintStream(errors)));
        assertArrayEquals(bytes, Files.readAllBytes(out));
        assertEquals(0, Main.run(new String[]{"rom-jukebox", out.toString(), a.toString(), "--force"},
                new PrintStream(output), new PrintStream(errors)), errors::toString);
        assertEquals(1, ByteBuffer.wrap(Files.readAllBytes(out)).getShort(0x10006));
    }

    @Test void forceProtectsSourceAndConfiguredGameEvenWhenUsingIndependentPlayback() throws IOException {
        Path source = Files.copy(EXAMPLE, temp.resolve("copy.smps.json"));
        Path game = Files.writeString(temp.resolve("game.bin"), "keep this");
        var config = new JsonObject();
        config.addProperty("s3k", game.toString());
        var library = new RomLibrary(Files.writeString(temp.resolve("roms.json"), config.toString()));
        for (Path out : List.of(source, game)) {
            assertThrows(IllegalArgumentException.class,
                    () -> Jukebox.export(library, List.of(source), null, out, DEFAULT, true));
        }
        assertEquals("keep this", Files.readString(game));
        assertEquals(-1, Files.mismatch(EXAMPLE, source));
        var report = Jukebox.export(library, List.of(source), null, temp.resolve("new.bin"), DEFAULT, false);
        assertEquals("opensmps", report.get("driver").getAsString());
    }
}
