package com.opensmpsdeck.headless.rompatch;

import com.opensmpsdeck.headless.NativeBankAnalysis;
import com.opensmpsdeck.project.CompiledProject;
import com.opensmpsdeck.project.DacSample;
import com.opensmpsdeck.project.Envelope;
import com.opensmpsdeck.project.NativeProgram;
import com.opensmpsdeck.project.Voice;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import static com.opensmpsdeck.headless.rompatch.S3kJukebox.*;
import static com.opensmpsdeck.headless.rompatch.SongLayout.WINDOW;
import static org.junit.jupiter.api.Assertions.*;

class OpenSmpsJukeboxTest {
    private static final String VOICE = "07010101011F1F1F1F00000000000000000000000020202020";
    private static final String SECOND = "04020202021F1F1F1F00000000000000000000000010101010";
    private static final String DRUM = "0000010001000A000000810C800CF2";
    private static final byte[] PCM = hex("8090A0B0C0D0E080");

    private static byte[] hex(String data) { return HexFormat.of().parseHex(data.replace(" ", "")); }
    private static Voice voice(String id, String data) {
        byte[] bytes = hex(data);
        return new Voice(id, id, java.util.stream.IntStream.range(0, bytes.length)
                .map(i -> bytes[i] & 0xFF).boxed().toList());
    }

    private static CompiledProject hit(byte[] data, int rate) {
        return new CompiledProject(hex(DRUM), List.of(), List.of(DacSample.of("test", "Kick", rate, data)));
    }

    private static OpenSmpsJukebox.Song entry(String name, CompiledProject project) {
        return new OpenSmpsJukebox.Song(name, project, List.of());
    }

    private static byte[] config(byte[] image, int index) {
        var buffer = ByteBuffer.wrap(image);
        int entry = MANIFEST + ENTRIES + ENTRY_SIZE * index;
        assertEquals(1, image[entry + 32]);
        int writes = buffer.getInt(entry + 36);
        assertEquals(9, buffer.getShort(entry + 40));
        byte[] config = new byte[9];
        for (int i = 0; i < config.length; i++) {
            assertEquals(0x1FF2 + i, buffer.getShort(writes + i * 4));
            assertEquals(0, image[writes + i * 4 + 2]);
            config[i] = image[writes + i * 4 + 3];
        }
        return config;
    }

    @Test void standaloneCartridgeContainsIndependentProgramsPcmNoticeScoresAndChecksum() throws IOException {
        var inputs = List.of(entry("Démo", hit(PCM, 12)), entry("Demo", hit(PCM, 0)));
        var built = OpenSmpsJukebox.build(inputs, false, 1);
        var report = built.report();
        byte[] rom = built.bytes();
        assertArrayEquals(rom, OpenSmpsJukebox.build(inputs, false, 1).bytes());
        assertEquals("opensmps", report.get("driver").getAsString());
        assertEquals(1, report.get("uniqueSamples").getAsInt());
        assertTrue(report.getAsJsonArray("warnings").isEmpty());
        assertEquals(checksum(rom), Short.toUnsignedInt(ByteBuffer.wrap(rom).getShort(CHECKSUM)));
        assertEquals(rom.length - 1, ByteBuffer.wrap(rom).getInt(ROM_END));
        assertEquals(1, Integer.bitCount(rom.length));
        assertEquals("SEGA", new String(rom, 0x100, 4, StandardCharsets.US_ASCII));
        assertEquals("OpenSMPS Z80", new String(rom, DRIVER_IMAGE + 16, 12, StandardCharsets.US_ASCII));
        assertEquals(report.get("driverSha256").getAsString(),
                RomPatch.hash("SHA-256", Arrays.copyOfRange(rom, DRIVER_IMAGE, IMAGE_END)));
        assertTrue(new String(rom, IMAGE_END, 1500, StandardCharsets.US_ASCII).contains("MIT License"));
        assertArrayEquals(hex("4F53444A000300020001"), Arrays.copyOfRange(rom, MANIFEST, MANIFEST + 10));
        assertEquals("Demo", new String(rom, MANIFEST + ENTRIES, 32, StandardCharsets.US_ASCII).trim());
        assertEquals("Demo (2)", new String(rom, MANIFEST + ENTRIES + ENTRY_SIZE, 32, StandardCharsets.US_ASCII).trim());
        assertArrayEquals(hex("040080000000000F80"), config(rom, 0));
        assertArrayEquals(hex("050080000000000F80"), config(rom, 1));
        for (int i = 0; i < 2; i++) {
            var sizes = report.getAsJsonArray("songs").get(i).getAsJsonObject();
            assertEquals(15, sizes.get("compiledSize").getAsInt());
            assertEquals(21, sizes.get("bankBytes").getAsInt()); // Plus one DAC directory entry.
            assertEquals(WINDOW, sizes.get("bankCapacityBytes").getAsInt());
            assertEquals(WINDOW - 21, sizes.get("bankFreeBytes").getAsInt());
            int at = (4 + i) * WINDOW;
            assertArrayEquals(hex(DRUM + "0600800800" + (i == 0 ? "0C" : "00")),
                    Arrays.copyOfRange(rom, at, at + 21));
            int score = ByteBuffer.wrap(rom).getInt(MANIFEST + ENTRIES + i * ENTRY_SIZE + 44);
            assertTrue(score >= 7 * WINDOW);
            assertEquals(1, ByteBuffer.wrap(rom).getShort(score + 4));
        }
        assertArrayEquals(PCM, Arrays.copyOfRange(rom, 6 * WINDOW, 6 * WINDOW + PCM.length));
        assertEquals((byte) 0xFF, rom[rom.length - 1]);
    }

    @Test void reportsWhenTheMusicFitsButTheLastDirectoryDoesNot() {
        byte[] song = Arrays.copyOf(hex(DRUM), WINDOW - 5);
        for (int i = hex(DRUM).length - 1; i < song.length - 1; i += 2) {
            song[i] = (byte) 0x80;
            song[i + 1] = 1;
        }
        song[song.length - 1] = (byte) 0xF2;
        var project = new CompiledProject(song, List.of(), hit(PCM, 12).samples());
        var error = assertThrows(IllegalArgumentException.class, () ->
                OpenSmpsJukebox.build(List.of(entry("Drum", project)), false, null));
        assertTrue(error.getMessage().contains("needs 6 bytes with 5 left in the 32768-byte music bank"),
                error::getMessage);
    }

    @Test void compactsFullPageRewritesCallAndJumpsAndMaterialisesGlobalVoice() throws IOException {
        // The phrase is before the header. The byte at 03 and the rest of
        // this imported page belong to a different song.
        byte[] fragment = hex("A10CF9CC 000002010100 18800000 1F800000 278000000000 "
                + "81068006F61880 EF00F80080F62180 F501C50CF62980");
        byte[] bank = Arrays.copyOf(fragment, WINDOW);
        Arrays.fill(bank, fragment.length, WINDOW, (byte) 0xCE);
        var program = NativeProgram.of(0x8000, 4, 0, 180, bank,
                List.of(new NativeProgram.EnvelopeSlot("shape", 1)),
                List.of(new NativeProgram.DacSlot(129, "test", 12)));
        var project = new CompiledProject(bank,
                List.of(new Envelope("shape", "Shape", Envelope.PSG_VOLUME, List.of(0, 2, 4, 0x81))),
                hit(PCM, 12).samples(), program, List.of(voice("v", VOICE)));
        var built = OpenSmpsJukebox.build(List.of(entry("Miniature", project)), false, null);
        byte[] expected = hex("2D0002010100 17000000 1E000000 260000000000 A10CF9 "
                + "81068006F61700 EF00F81400F62000 F501C50CF62800" + VOICE + "4880 00020481 05008008000C");
        assertArrayEquals(expected, Arrays.copyOfRange(built.bytes(), 4 * WINDOW, 4 * WINDOW + expected.length));
        var sizes = built.report().getAsJsonArray("songs").get(0).getAsJsonObject();
        assertEquals(expected.length, sizes.get("bankBytes").getAsInt());
        assertEquals(WINDOW - expected.length, sizes.get("bankFreeBytes").getAsInt());
        assertArrayEquals(hex("040080468000004C80"), config(built.bytes(), 0));
        assertEquals(0, built.bytes()[5 * WINDOW - 1]);
        assertEquals(-1, ByteBuffer.wrap(built.bytes()).getShort(MANIFEST + 8));
        assertArrayEquals(bank, project.song());
    }

    @Test void biasedGlobalVoiceAndSparseLocalVoiceBothBecomeVoiceZero() {
        var global = hex("F11702000100 0E800000 0F800000 F2 EF00A10CF2");
        var input = new CompiledProject(global, List.of(), List.of(),
                NativeProgram.of(0x8000, 0, 0, 24, global, List.of(), List.of()),
                List.of(voice("v", VOICE), voice("w", SECOND)));
        byte[] expected = hex("140002000100 0E000000 0F000000 F2 EF00A10CF2" + SECOND);
        assertArrayEquals(expected, OpenSmpsBank.prepare(input, false).song());
        var local = new CompiledProject(hex("140002000100 0E000000 0F000000 F2 EF01A10CF2" + VOICE + SECOND), List.of());
        assertArrayEquals(expected, OpenSmpsBank.prepare(local, false).song());
    }

    @Test void automaticLoopLeavesUnusedTracksStoppedAndMovesTheVoicePointer() {
        var song = new CompiledProject(hex("140002000100 0E000000 0F000000 F2 EF00A10CF2" + VOICE), List.of());
        assertArrayEquals(hex("160002000100 0E000000 0F000000 F2 EF00A10CF60F00" + VOICE),
                OpenSmpsBank.prepare(song, true).song());
        var unequal = new CompiledProject(hex("160002000100 0E000000 11000000 8006F2 EF00A10CF2" + VOICE), List.of());
        assertThrows(IllegalArgumentException.class, () -> OpenSmpsBank.prepare(unequal, true));
    }

    @Test void preflightRejectsUnsafeInstructionsWithoutNarrowingNativePreview() {
        var flags = hex("0000010001000A000000 E200800CF2");
        var song = new CompiledProject(flags, List.of(), List.of(),
                NativeProgram.of(0, 0, 0, 24, flags, List.of(), List.of()), List.of());
        assertDoesNotThrow(() -> NativeBankAnalysis.inspect(song));
        assertThrows(IllegalArgumentException.class, () -> OpenSmpsBank.prepare(song, false));
        for (String bad : List.of("1200020001000E0000000F000000 F2 A10CF2" + VOICE,
                "1600020001000E0000000F000000 F2 EF00ED00810CF2" + VOICE,
                "0000010001000A000000 F60B00", "0000010001000A000000 810CF2",
                "0000010001000A000000 " + "E0C0".repeat(49) + "8001F2")) {
            var input = new CompiledProject(hex(bad), List.of());
            assertThrows(IllegalArgumentException.class, () -> OpenSmpsBank.prepare(input, false), bad);
        }
    }

    @Test void automaticLoopKeepsASharedStopSilent() {
        var shared = new CompiledProject(hex("130002000100 12000000 0E000000 EF00A10CF2" + VOICE), List.of());
        var result = OpenSmpsBank.prepare(shared, true);
        // FM1 now jumps to 000E. The DAC points at a private F2 after the voice.
        assertArrayEquals(hex("150002000100 2E000000 0E000000 EF00A10CF60E00" + VOICE + "F2"), result.song());
        assertTrue(NativeBankAnalysis.inspectForOpenSmps(result).relocationsComplete());
    }

    @Test void preflightCountsFlagsAcrossTheJumpBackIntoALoop() {
        String header = "0000010001000A000000 8001";
        String phrase = "E0C0".repeat(24) + "8001" + "E0C0".repeat(24) + "F60C00";
        var input = new CompiledProject(hex(header + phrase), List.of());
        var error = assertThrows(IllegalArgumentException.class, () -> OpenSmpsBank.prepare(input, false));
        assertTrue(error.getMessage().contains("48 commands"), error::getMessage);
    }

    @Test void rejectsOutOfRangeAttenuationAndLongChainsOfModulationCommands() {
        var badLevel = new Envelope("env", "Attenuation", Envelope.PSG_VOLUME, List.of(16, 0x81));
        var steps = new java.util.ArrayList<Integer>();
        for (int i = 0; i < 8; i++) steps.addAll(List.of(0x84, 0));
        steps.addAll(List.of(1, 0x81));
        var longChain = new Envelope("mod", "Modulation", Envelope.MODULATION, steps);
        for (var envelope : List.of(badLevel, longChain)) {
            var project = new CompiledProject(hex(DRUM), List.of(envelope), hit(PCM, 1).samples());
            var songs = List.of(entry("Unsafe envelope", project));
            var error = assertThrows(IllegalArgumentException.class,
                    () -> OpenSmpsJukebox.build(songs, false, null));
            assertTrue(error.getMessage().contains("OpenSMPS"), error::getMessage);
        }
    }

    @Test void recordsProvenanceAndProtectsTheCartridgeLimits() throws IOException {
        var sample = hit(new byte[WINDOW], 1);
        var song = new OpenSmpsJukebox.Song("A", sample, List.of("ROM_DERIVED_DATA"));
        var result = OpenSmpsJukebox.build(List.of(song), false, 0);
        assertTrue(new String(result.bytes(), IMAGE_END, 1600, StandardCharsets.UTF_8).contains("Private build"));
        assertEquals(1, result.report().getAsJsonArray("warnings").size());
        assertThrows(IllegalArgumentException.class, () -> OpenSmpsJukebox.build(List.of(song), false, 1));
        assertThrows(IllegalArgumentException.class,
                () -> OpenSmpsJukebox.build(java.util.Collections.nCopies(100, song), false, null));
        assertThrows(IllegalArgumentException.class,
                () -> OpenSmpsJukebox.build(List.of(entry("Huge", hit(new byte[WINDOW + 1], 1))), false, null));
    }
}
