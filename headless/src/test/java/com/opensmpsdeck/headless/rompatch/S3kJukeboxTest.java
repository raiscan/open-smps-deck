package com.opensmpsdeck.headless.rompatch;

import com.google.gson.JsonParser;
import com.opensmpsdeck.project.CompiledProject;
import com.opensmpsdeck.project.DacSample;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;

import static com.opensmpsdeck.headless.rompatch.S3kJukebox.*;
import static com.opensmpsdeck.headless.rompatch.S3kRevision.*;
import static com.opensmpsdeck.headless.rompatch.SongLayout.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class S3kJukeboxTest {
    // A DAC track that rests for 4 ticks, then stops.
    private static final String PLAIN = "0000010001000a0000008004f2";
    // A one-event note view: 2 pixels per update, C4 on FM1 for 12 frames.
    private static final byte[] SCORE = hex("0002" + "0000" + "0001" + "000C" + "0000000C" + "4C00" + "3C00");

    @Test void frontEndMatchesItsUpstreamPin() throws Exception {
        var lock = JsonParser.parseString(Files.readString(Path.of("../upstream/s3k-jukebox.lock.json"))).getAsJsonObject();
        assertEquals(FRONTEND_SHA256, lock.get("sha256").getAsString());
        var contract = lock.getAsJsonObject("contract");
        assertEquals(MANIFEST, Integer.decode(contract.get("manifest").getAsString()));
        assertEquals(MANIFEST_SIZE, Integer.decode(contract.get("manifestSize").getAsString()));
        assertEquals(DRIVER_IMAGE, Integer.decode(contract.get("driverImage").getAsString()));
        assertEquals(IMAGE_END, Integer.decode(contract.get("imageEnd").getAsString()));
        assertEquals(VERSION, contract.get("manifestVersion").getAsInt());
        byte[] frontend = frontend();
        assertTrue(frontend.length <= MANIFEST);
        // The header leaves the checksum and ROM end for the exporter.
        assertEquals(0, ByteBuffer.wrap(frontend).getShort(CHECKSUM));
        assertEquals("SEGA MEGA DRIVE ", new String(frontend, 0x100, 16, StandardCharsets.US_ASCII));
    }

    @Test void freeSpaceAvoidsFrontEndAndRetailSoundAndStaysInOneBank() {
        var free = free();
        long total = 0;
        for (var span : free) {
            assertTrue(span.size() > 0);
            assertEquals(span.start() / WINDOW, (span.end() - 1) / WINDOW, "span crosses a bank: " + span);
            assertTrue(span.start() >= IMAGE_END && span.end() <= IMAGE_SIZE);
            for (var sound : RETAIL_SOUND)
                assertTrue(span.end() <= sound.start() || span.start() >= sound.end(), "span overlaps retail sound: " + span);
            total += span.size();
        }
        long reserved = IMAGE_END + RETAIL_SOUND.stream().mapToInt(Span::size).sum();
        assertEquals(IMAGE_SIZE - reserved, total);
        assertEquals(0x1A000, free.getFirst().start());
        assertEquals(0x20000, free.getFirst().end());
    }

    @Test void titlesArePrintableAsciiWithinThirtyTwoBytes() {
        assertEquals("SONG 3", title("  ", 2));
        assertEquals("Ouse ? bridge", title("Ouse – bridge", 0));
        assertEquals(32, title("x".repeat(40), 0).length());
    }

    @Test void writeListIsBigEndianAddressAndValueWords() {
        var ram = new LinkedHashMap<Integer, Byte>();
        ram.put(0x0B89, (byte) 0x03);
        ram.put(0x1660, (byte) 0xC5);
        assertArrayEquals(hex("0b8900031660" + "00c5"), writeList(ram));
    }

    @Test void imageCopiesRetailSoundAndInstallsEachSongThroughItsWrites() throws Exception {
        byte[] rom = retailRom();
        var sample = DacSample.of("hit", "Test hit", 5, hex("8080808090a0b0c0"));
        // The same DAC track, playing the song's own sample on note 0x81.
        byte[] drums = hex("0000010001000a0000008104f2");
        var entries = List.of(
                new Entry("Plain", new CompiledProject(hex(PLAIN), List.of()), List.of(), SCORE),
                new Entry("Drums", new CompiledProject(drums, List.of(), List.of(sample)), List.of()));
        var result = build(rom, entries, new Options(0x25, false, 1));
        byte[] image = result.bytes();
        assertEquals(IMAGE_SIZE, image.length);

        // The exporter fills in only the header checksum and ROM end.
        byte[] expected = frontend();
        ByteBuffer.wrap(expected).putShort(CHECKSUM, ByteBuffer.wrap(image).getShort(CHECKSUM)).putInt(ROM_END, IMAGE_SIZE - 1);
        assertArrayEquals(expected, Arrays.copyOf(image, expected.length));
        for (var span : RETAIL_SOUND)
            assertArrayEquals(Arrays.copyOfRange(rom, span.start(), span.end()),
                    Arrays.copyOfRange(image, span.start(), span.end()), "retail sound at " + span);
        byte[] driver = driverRam(rom);
        assertArrayEquals(driver, Arrays.copyOfRange(image, DRIVER_IMAGE, DRIVER_IMAGE + driver.length));

        var code = ByteBuffer.wrap(image);
        assertEquals("OSDJ", new String(image, MANIFEST, 4, StandardCharsets.US_ASCII));
        assertEquals(VERSION, code.getShort(MANIFEST + 4));
        assertEquals(2, code.getShort(MANIFEST + 6));
        assertEquals(1, code.getShort(MANIFEST + 8));
        assertEquals(IMAGE_SIZE - 1, code.getInt(ROM_END));
        assertEquals(checksum(image), code.getShort(CHECKSUM) & 0xFFFF);

        int[] headers = new int[2];
        for (int index = 0; index < 2; index++) {
            int entry = MANIFEST + ENTRIES + index * ENTRY_SIZE;
            assertEquals(entries.get(index).title(), new String(image, entry, 32, StandardCharsets.US_ASCII).replace("\0", ""));
            assertEquals(0x25, image[entry + 32]);
            // Apply the writes as the front end does, then follow the slot to the song.
            byte[] ram = driver.clone();
            int writes = code.getInt(entry + 36), count = code.getShort(entry + 40);
            for (int i = 0; i < count; i++) {
                int at = code.getShort(writes + 4 * i) & 0xFFFF;
                assertTrue(at < 0x2000);
                ram[at] = image[writes + 4 * i + 3];
            }
            int bank = u8(ram, MUSIC_BANKS + 0x24), pointer = word(ram, MUSIC_POINTERS + 2 * 0x24);
            int header = bank * WINDOW + pointer - WINDOW;
            headers[index] = header;
            int track = bank * WINDOW + word(image, header + 6) - WINDOW;
            if (index == 0) assertArrayEquals(hex("8004f2"), Arrays.copyOfRange(image, track, track + 3));
            if (index == 1) {
                // The custom sample moved to a free note whose bank holds its pointer and DPCM data.
                int note = u8(image, track);
                assertTrue(FREE_DAC_NOTES.contains(note));
                int dacBank = u8(ram, DAC_BANKS + note - 0x80);
                assertNotEquals(DAC_BANK, dacBank);
                int descriptor = dacBank * WINDOW + word(image, S3kRevision.dacPointer(dacBank, note)) - WINDOW;
                assertEquals(5, u8(image, descriptor));
                assertEquals(4, word(image, descriptor + 1));
            }
        }
        assertNotEquals(headers[0], headers[1]);

        // Only the first song has a note view. It sits outside the front end and retail sound.
        int score = code.getInt(MANIFEST + ENTRIES + 44);
        assertTrue(score >= IMAGE_END && score % 2 == 0);
        for (var span : RETAIL_SOUND) assertTrue(score + SCORE.length <= span.start() || score >= span.end());
        assertArrayEquals(SCORE, Arrays.copyOfRange(image, score, score + SCORE.length));
        assertEquals(0, code.getInt(MANIFEST + ENTRIES + ENTRY_SIZE + 44));
        var report = result.report();
        assertEquals(2, report.getAsJsonArray("songs").size());
        assertTrue(report.getAsJsonArray("warnings").get(0).getAsString().contains("Personal use only"));
    }

    @Test void refusesEmptyListUnknownAutoplayAndUnverifiedImage() throws Exception {
        var one = List.of(new Entry("Plain", new CompiledProject(hex(PLAIN), List.of()), List.of()));
        assertThrows(IllegalArgumentException.class, () -> build(new byte[ROM_SIZE], one, new Options(0x25, false, 0)));
        byte[] rom = retailRom();
        assertThrows(IllegalArgumentException.class, () -> build(rom, List.of(), new Options(0x25, false, null)));
        assertThrows(IllegalArgumentException.class, () -> build(rom, one, new Options(0x25, false, 1)));
    }

    private static byte[] retailRom() throws Exception {
        String path = System.getenv("OPENSMPSDECK_S3K_ROM");
        assumeTrue(path != null && !path.isBlank(), "Set OPENSMPSDECK_S3K_ROM to a verified retail dump");
        byte[] rom = Files.readAllBytes(Path.of(path));
        assertEquals(SHA1, RomPatch.hash("SHA-1", rom));
        return rom;
    }

    private static byte[] hex(String text) { return HexFormat.of().parseHex(text); }
}
