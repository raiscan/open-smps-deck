package com.opensmpsdeck.headless.rompatch;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.opensmpsdeck.project.CompiledProject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.opensmpsdeck.headless.rompatch.S3kRevision.*;
import static com.opensmpsdeck.headless.rompatch.SongLayout.*;

/**
 * Builds a standalone S3K jukebox image: the pinned front end, the retail sound
 * banks at their retail addresses, and one bank per song. Each song installs
 * itself in a music ID slot through Z80 RAM writes that the front end applies
 * after it reloads the retail driver image.
 */
public final class S3kJukebox {
    public static final String FRONTEND_RESOURCE = "/com/opensmpsdeck/headless/jukebox/frontend.bin";
    public static final String FRONTEND_SHA256 = "4c1bf2a3d854fb41da907924391f33c68635516a40d438210858996541a93a4f";
    public static final int MAX_SONGS = 99, TITLE_BYTES = 32;
    public static final String WARNING = "The jukebox ROM contains the sound driver and sound banks from your retail ROM. "
            + "Personal use only. Do not redistribute.";

    // Exporter contract (Jukebox/jukebox.asm in the pinned OpenSMPS-Jukebox revision).
    static final int MANIFEST = 0x10000, MANIFEST_SIZE = 0x8000, DRIVER_IMAGE = 0x18000, IMAGE_END = 0x1A000;
    static final int CHECKSUM = 0x18E, ROM_END = 0x1A4, ENTRIES = 0x10, ENTRY_SIZE = 48, VERSION = 3;
    static final int IMAGE_SIZE = 0x400000, NO_AUTOPLAY = 0xFFFF;
    // Banks the retail driver reads: SK music 1–2, DAC 1 and SFX; S3 music 3–5; S3 DAC 2–3.
    static final List<Span> RETAIL_SOUND = List.of(
            new Span(0x0E0000, 0x100000), new Span(0x2C8000, 0x2E0000), new Span(0x2E8000, 0x2F8000));

    /** {@code score} is the front end's note view (JukeboxScore layout), or null for none. */
    public record Entry(String title, CompiledProject compiled, List<Integer> relocations, byte[] score) {
        public Entry {
            relocations = List.copyOf(relocations);
            score = score == null ? null : score.clone();
        }

        public Entry(String title, CompiledProject compiled, List<Integer> relocations) {
            this(title, compiled, relocations, null);
        }
    }

    public record Options(int slot, boolean loop, Integer autoplay) {
        public Options {
            if (slot < 1 || slot > MUSIC_COUNT) throw new IllegalArgumentException("Music ID must be in 0x01–0x33");
        }
    }

    public record Result(byte[] bytes, JsonObject report) {}

    private S3kJukebox() {}

    public static Result build(byte[] rom, List<Entry> entries, Options options) throws IOException {
        if (rom.length != ROM_SIZE || !SHA1.equals(RomPatch.hash("SHA-1", rom)))
            throw new IllegalArgumentException("Unsupported cartridge image. The jukebox requires the verified 4 MiB locked-on S3&K ROM (SHA-1 " + SHA1 + ")");
        if (entries.isEmpty()) throw new IllegalArgumentException("Add at least one song to the jukebox.");
        if (entries.size() > MAX_SONGS)
            throw new IllegalArgumentException("The jukebox holds at most %d songs.".formatted(MAX_SONGS));
        Integer autoplay = options.autoplay();
        if (autoplay != null && (autoplay < 0 || autoplay >= entries.size()))
            throw new IllegalArgumentException("Autoplay must name one of the %d songs.".formatted(entries.size()));

        byte[] image = new byte[IMAGE_SIZE];
        Arrays.fill(image, (byte) 0xFF);
        byte[] frontend = frontend();
        System.arraycopy(frontend, 0, image, 0, frontend.length);
        for (var span : RETAIL_SOUND) System.arraycopy(rom, span.start(), image, span.start(), span.size());
        byte[] driver = driverRam(rom);
        System.arraycopy(driver, 0, image, DRIVER_IMAGE, driver.length);

        var placement = new Placement(free());
        var edits = new RomEdits(image);
        var manifest = ByteBuffer.allocate(MANIFEST_SIZE);
        Arrays.fill(manifest.array(), (byte) 0);
        manifest.put("OSDJ".getBytes(StandardCharsets.US_ASCII)).putShort((short) VERSION)
                .putShort((short) entries.size()).putShort((short) (autoplay == null ? NO_AUTOPLAY : autoplay));

        var songs = new ArrayList<Map<String, Object>>();
        var warnings = new ArrayList<String>(List.of(WARNING));
        for (int index = 0; index < entries.size(); index++) {
            var entry = entries.get(index);
            String title = title(entry.title(), index);
            S3kSongBuild.Built built;
            try {
                built = S3kSongBuild.build(driver, entry.compiled(), entry.relocations(), options.loop(), options.slot(),
                        placement, edits, song -> song.dac().isEmpty() ? DAC_BANK : placement.emptyBank());
            } catch (IllegalArgumentException failure) {
                throw new IllegalArgumentException("Song %d (%s): %s".formatted(index + 1, title, failure.getMessage()), failure);
            }
            byte[] writes = writeList(built.ram());
            int at = placement.findAligned(writes.length);
            if (at < 0) throw new IllegalArgumentException("No space is left for song %d's driver writes.".formatted(index + 1));
            placement.reserve(at, writes.length);
            edits.write(at, writes, "Z80 RAM writes");

            int offset = ENTRIES + index * ENTRY_SIZE;
            byte[] name = title.getBytes(StandardCharsets.US_ASCII);
            manifest.put(offset, name, 0, name.length);
            manifest.put(offset + 32, (byte) options.slot());
            manifest.putInt(offset + 36, at);
            manifest.putShort(offset + 40, (short) built.ram().size());

            var song = new LinkedHashMap<String, Object>();
            song.put("title", title);
            song.put("bank", built.song().bank());
            song.put("headerPointer", built.song().pointer(built.header()));
            song.put("compiledSize", entry.compiled().song().length);
            song.put("dacBank", built.dac().isEmpty() ? null : built.dacBank());
            song.put("dacNoteMap", built.dac());
            song.put("envelopeMap", built.envelopes());
            song.put("ramWrites", built.ram().size());
            song.put("approximations", built.approximations());
            song.put("scoreBytes", entry.score() == null ? 0 : entry.score().length);
            built.approximations().forEach(text -> warnings.add(title + ": " + text));
            songs.add(song);
        }
        // Scores go last so they never take a bank a song or its DAC samples need.
        for (int index = 0; index < entries.size(); index++) {
            byte[] score = entries.get(index).score();
            if (score == null) continue;
            int at = placement.findContiguous(score.length);
            if (at < 0) {
                warnings.add("Song %d: no space is left for its note view.".formatted(index + 1));
                songs.get(index).put("scoreBytes", 0);
                continue;
            }
            placement.reserveRange(at, score.length);
            edits.write(at, score, "note view");
            manifest.putInt(ENTRIES + index * ENTRY_SIZE + 44, at);
        }
        edits.write(MANIFEST, manifest.array(), "jukebox manifest");
        byte[] bytes = edits.bytes();
        ByteBuffer.wrap(bytes).putInt(ROM_END, IMAGE_SIZE - 1);
        ByteBuffer.wrap(bytes).putShort(CHECKSUM, (short) checksum(bytes));

        var report = new LinkedHashMap<String, Object>();
        report.put("inputSha1", RomPatch.hash("SHA-1", rom));
        report.put("outputSha1", RomPatch.hash("SHA-1", bytes));
        report.put("outputSha256", RomPatch.hash("SHA-256", bytes));
        report.put("frontendSha256", FRONTEND_SHA256);
        report.put("slot", options.slot());
        report.put("autoplay", autoplay);
        report.put("songs", songs);
        report.put("warnings", warnings);
        return new Result(bytes, new Gson().toJsonTree(report).getAsJsonObject());
    }

    /** Printable ASCII, at most 32 bytes. Falls back to "SONG n". */
    static String title(String title, int index) {
        var text = new StringBuilder();
        if (title != null) {
            for (char c : title.strip().toCharArray()) {
                if (text.length() == TITLE_BYTES) break;
                text.append(c >= 0x20 && c < 0x7F ? c : '?');
            }
        }
        return text.toString().isBlank() ? "SONG " + (index + 1) : text.toString();
    }

    static byte[] writeList(Map<Integer, Byte> ram) {
        var list = ByteBuffer.allocate(ram.size() * 4);
        ram.forEach((at, value) -> list.putShort((short) (int) at).putShort((short) Byte.toUnsignedInt(value)));
        return list.array();
    }

    /** Free song space, split at bank windows: everything but the front end and the retail sound banks. */
    static List<Span> free() {
        var used = new ArrayList<Span>();
        used.add(new Span(0, IMAGE_END));
        used.addAll(RETAIL_SOUND);
        var free = new ArrayList<Span>();
        int cursor = 0;
        for (var span : used) {
            for (int start = cursor; start < span.start(); start = (start / WINDOW + 1) * WINDOW)
                free.add(new Span(start, Math.min(span.start(), (start / WINDOW + 1) * WINDOW)));
            cursor = span.end();
        }
        for (int start = cursor; start < IMAGE_SIZE; start += WINDOW) free.add(new Span(start, start + WINDOW));
        return free;
    }

    static int checksum(byte[] bytes) {
        int sum = 0;
        for (int at = 0x200; at + 1 < bytes.length; at += 2) sum += ((bytes[at] & 255) << 8) | (bytes[at + 1] & 255);
        return sum & 0xFFFF;
    }

    static byte[] frontend() throws IOException {
        byte[] bytes;
        try (InputStream input = S3kJukebox.class.getResourceAsStream(FRONTEND_RESOURCE)) {
            if (input == null) throw new IOException("Missing jukebox front end resource " + FRONTEND_RESOURCE);
            bytes = input.readAllBytes();
        }
        if (!FRONTEND_SHA256.equals(RomPatch.hash("SHA-256", bytes)))
            throw new IOException("The jukebox front end does not match its pinned SHA-256");
        if (bytes.length > MANIFEST) throw new IOException("The jukebox front end overlaps the manifest");
        return bytes;
    }
}
