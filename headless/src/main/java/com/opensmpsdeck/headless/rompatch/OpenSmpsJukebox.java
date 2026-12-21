package com.opensmpsdeck.headless.rompatch;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.opensmpsdeck.headless.JukeboxScore;
import com.opensmpsdeck.headless.ProjectProvenance;
import com.opensmpsdeck.project.CompiledProject;
import com.opensmpsdeck.project.Envelope;
import com.opensmpsdeck.project.EnvelopeProgram;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static com.opensmpsdeck.headless.rompatch.S3kJukebox.*;
import static com.opensmpsdeck.headless.rompatch.SongLayout.WINDOW;

/** Standalone v3 jukebox. The front end and sound program are independent builds. */
public final class OpenSmpsJukebox {
    private static final int FIRST_BANK = 4;
    private static final int CONFIG_ADDRESS = 0x1FF2;
    private static final int CONFIG_BYTES = 9;
    private static final String ASSETS = "/com/opensmpsdeck/headless/jukebox/";

    public record Song(String title, CompiledProject compiled, List<String> warnings) {
        public Song { warnings = List.copyOf(warnings); }
    }

    /** The report labels each warning with its song. Studio needs the original codes for review. */
    public record Result(byte[] bytes, JsonObject report, List<String> warningCodes) {}

    private OpenSmpsJukebox() {}

    public static Result build(List<Song> songs, boolean loop, Integer autoplay) throws IOException {
        if (songs.isEmpty() || songs.size() > MAX_SONGS)
            throw new IllegalArgumentException("The jukebox holds 1 to " + MAX_SONGS + " songs.");
        if (autoplay != null && (autoplay < 0 || autoplay >= songs.size()))
            throw new IllegalArgumentException("Autoplay must name one of the " + songs.size() + " songs.");

        var lock = JsonParser.parseString(new String(resource("/opensmps-jukebox.lock.json"),
                StandardCharsets.UTF_8)).getAsJsonObject();
        if (lock.get("manifestVersion").getAsInt() != VERSION) throw new IOException("Unsupported jukebox manifest");
        var hashes = lock.getAsJsonObject("sha256");
        byte[] front = verified(hashes, "opensmps-frontend.bin");
        byte[] driver = verified(hashes, "opensmps-z80.bin");
        byte[] licence = verified(hashes, "opensmps-LICENSE.txt");
        if (front.length > MANIFEST || driver.length != IMAGE_END - DRIVER_IMAGE)
            throw new IOException("Invalid OpenSMPS runtime size");

        var inputs = new ArrayList<SongInput>();
        var warnings = new LinkedHashSet<String>();
        var warningCodes = new LinkedHashSet<String>();
        var titles = new LinkedHashSet<String>();
        var names = new ArrayList<String>();
        boolean derived = false;
        for (var song : songs) {
            String title = menuTitle(song.title(), names.size(), titles);
            names.add(title);
            try {
                var project = OpenSmpsBank.prepare(song.compiled(), loop);
                inputs.add(SongInput.of(project, project.song(), List.of()));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(title + ": " + e.getMessage(), e);
            }
            for (String code : song.warnings()) {
                warningCodes.add(code);
                if (code.equals("ROM_DERIVED_DATA") || code.equals("RETAIL_SONG_DATA")) derived = true;
                warnings.add(title + ": " + ProjectProvenance.warningMessage(code));
            }
        }

        var rom = ByteBuffer.allocate(IMAGE_SIZE);
        rom.put(0, front).put(DRIVER_IMAGE, driver);
        rom.position(IMAGE_END);
        rom.put("OpenSMPS Z80 player and jukebox code\nCopyright (c) 2026 OpenSMPS contributors\n".getBytes(StandardCharsets.US_ASCII));
        rom.put(licence);
        if (derived) rom.put("\nPrivate build. Package declares ROM-derived material.\n".getBytes(StandardCharsets.US_ASCII));
        rom.put("Music and instruments retain their respective rights.\n".getBytes(StandardCharsets.US_ASCII));

        rom.position(MANIFEST);
        rom.putInt(0x4F53444A).putShort((short) VERSION).putShort((short) songs.size())
                .putShort((short) (autoplay == null ? NO_AUTOPLAY : autoplay));
        int writes = MANIFEST + ENTRIES + ENTRY_SIZE * songs.size();
        var samples = SamplePages.place(rom, inputs);
        int next = samples.end();
        var entries = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < inputs.size(); i++) {
            var input = inputs.get(i);
            String name = names.get(i);
            int bank = FIRST_BANK + i;
            var page = rom.slice(bank * WINDOW, WINDOW).order(ByteOrder.LITTLE_ENDIAN);
            byte[] config;
            try {
                config = musicPage(page, bank, input, samples.locations());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(name + ": " + e.getMessage(), e);
            }
            // The 68000 manifest uses big-endian words. The nine individual
            // Z80 mailbox bytes contain the bank and four little-endian words.
            int entry = MANIFEST + ENTRIES + i * ENTRY_SIZE;
            rom.put(entry, name.getBytes(StandardCharsets.US_ASCII)).put(entry + 32, (byte) 1);
            rom.putInt(entry + 36, writes).putShort(entry + 40, (short) config.length);
            for (int j = 0; j < config.length; j++, writes += 4) {
                rom.putShort(writes, (short) (CONFIG_ADDRESS + j)).putShort(writes + 2, (short) (config[j] & 255));
            }
            JukeboxScore.Score score;
            try {
                score = JukeboxScore.of(input.project());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while building the note view for " + name, e);
            }
            byte[] bytes = score.bytes();
            if (next + bytes.length > IMAGE_SIZE)
                throw new IllegalArgumentException(name + ": the note view exceeds the 4 MiB cartridge. Try fewer songs.");
            rom.putInt(entry + 44, next).put(next, bytes);
            next += bytes.length;
            var detail = new LinkedHashMap<String, Object>();
            detail.put("title", name);
            detail.put("bank", bank);
            detail.put("compiledSize", input.project().song().length);
            detail.put("bankBytes", page.position());
            detail.put("bankCapacityBytes", page.capacity());
            detail.put("bankFreeBytes", page.remaining());
            detail.put("dacSamples", input.dac().size());
            detail.put("scoreBytes", bytes.length);
            detail.put("scoreFrames", score.frames());
            detail.put("scoreEvents", score.events().size());
            if (score.frames() == JukeboxScore.MAX_FRAMES || score.events().size() == JukeboxScore.MAX_EVENTS) {
                warningCodes.add("JUKEBOX_SCORE_LIMIT");
                warnings.add(name + ": " + ProjectProvenance.warningMessage("JUKEBOX_SCORE_LIMIT"));
            }
            entries.add(detail);
        }

        int size = Integer.highestOneBit(next - 1) << 1;
        byte[] bytes = Arrays.copyOf(rom.array(), size);
        Arrays.fill(bytes, next, size, (byte) 0xFF);
        ByteBuffer.wrap(bytes).putInt(ROM_END, size - 1).putShort(CHECKSUM, (short) checksum(bytes));

        var report = new LinkedHashMap<String, Object>();
        report.put("driver", "opensmps");
        report.put("revision", lock.get("revision").getAsString());
        report.put("driverSha256", hashes.get("opensmps-z80.bin").getAsString());
        report.put("frontendSha256", hashes.get("opensmps-frontend.bin").getAsString());
        report.put("outputSha1", RomPatch.hash("SHA-1", bytes));
        report.put("outputSha256", RomPatch.hash("SHA-256", bytes));
        report.put("size", size);
        report.put("autoplay", autoplay);
        report.put("uniqueSamples", samples.locations().size());
        report.put("songs", entries);
        report.put("warnings", warnings);
        return new Result(bytes, new Gson().toJsonTree(report).getAsJsonObject(), List.copyOf(warningCodes));
    }

    private record Location(int bank, int address) {}

    /** First fit, largest first. Identical PCM at different playback rates shares a single copy. */
    private record SamplePages(Map<byte[], Location> locations, int end) {
        static SamplePages place(ByteBuffer rom, List<SongInput> inputs) {
            var locations = new TreeMap<byte[], Location>((a, b) -> {
                int comparison = Integer.compare(b.length, a.length);
                return comparison != 0 ? comparison : Arrays.compareUnsigned(a, b);
            });
            for (var input : inputs) for (var sample : input.dac().values()) {
                if (sample.pcm().length == 0 || sample.pcm().length > WINDOW)
                    throw new IllegalArgumentException("DAC sample " + sample.id() + " must fit in one 32 KiB bank");
                locations.put(sample.pcm(), null);
            }
            int first = FIRST_BANK + inputs.size();
            int[] used = new int[IMAGE_SIZE / WINDOW];
            int end = first;
            for (var entry : locations.entrySet()) {
                int bank = first;
                byte[] pcm = entry.getKey();
                while (bank < used.length && used[bank] + pcm.length > WINDOW) bank++;
                if (bank == used.length) throw new IllegalArgumentException("Music and PCM exceed the 4 MiB cartridge");
                rom.put(bank * WINDOW + used[bank], pcm);
                entry.setValue(new Location(bank, WINDOW + used[bank]));
                used[bank] += pcm.length;
                end = Math.max(end, bank + 1);
            }
            return new SamplePages(locations, end * WINDOW);
        }
    }

    private static byte[] musicPage(ByteBuffer page, int bank, SongInput input, Map<byte[], Location> samples) {
        page.put(input.project().song());
        int psg = envelopes(page, input.psg(), Envelope.PSG_VOLUME);
        int mod = envelopes(page, input.modulation(), Envelope.MODULATION);
        int dac = 0;
        if (!input.dac().isEmpty()) {
            int at = reserve(page, 6 * (java.util.Collections.max(input.dac().keySet()) - 0x80));
            dac = WINDOW + at;
            input.dac().forEach((note, sample) -> {
                int pos = at + (note - 0x81) * 6;
                Location hit = samples.get(sample.pcm());
                page.put(pos, (byte) hit.bank()).putShort(pos + 1, (short) hit.address())
                        .putShort(pos + 3, (short) sample.pcm().length).put(pos + 5, (byte) sample.rate());
            });
        }
        return ByteBuffer.allocate(CONFIG_BYTES).order(ByteOrder.LITTLE_ENDIAN).put((byte) bank)
                .putShort((short) WINDOW).putShort((short) psg).putShort((short) mod).putShort((short) dac).array();
    }

    private static int envelopes(ByteBuffer page, Map<Integer, List<Integer>> programs, String type) {
        if (programs.isEmpty()) return 0;
        int table = reserve(page, 2 * java.util.Collections.max(programs.keySet()));
        for (var entry : new TreeMap<>(programs).entrySet()) {
            var bytes = entry.getValue();
            checkEnvelope(type, bytes);
            int start = reserve(page, bytes.size());
            page.putShort(table + 2 * (entry.getKey() - 1), (short) (WINDOW + start));
            for (int i = 0; i < bytes.size(); i++) page.put(start + i, bytes.get(i).byteValue());
        }
        return WINDOW + table;
    }

    private static void checkEnvelope(String type, List<Integer> bytes) {
        EnvelopeProgram.validateNativePlayback(type, bytes);
        if (Envelope.PSG_VOLUME.equals(type)) {
            // An attenuation outside the four-bit range can latch another
            // register on the chip. A retained cursor may enter at any byte.
            for (int value : bytes) {
                if (value > 15 && value < 0x80)
                    throw new IllegalArgumentException("OpenSMPS PSG attenuation must be 0..15");
            }
            return;
        }
        // The common validator has checked the targets and zero-time cycles.
        // Match the standalone packer's limit on work per modulation step.
        boolean[] seen = new boolean[bytes.size()];
        int pc = 0;
        while (pc < bytes.size() && !seen[pc]) {
            seen[pc] = true;
            for (int steps = 0; ; steps++) {
                if (steps == 8) throw new IllegalArgumentException(
                        "OpenSMPS modulation envelope exceeds eight operations in one step");
                if (pc >= bytes.size()) break;
                int op = bytes.get(pc++);
                if (op == 0x81 || op == 0x83) return;
                if (op == 0x80) pc = 0;
                else if (op == 0x82) pc = bytes.get(pc);
                else if (op == 0x84) pc++;
                else break;
            }
        }
        if (pc >= bytes.size()) throw new IllegalArgumentException("OpenSMPS modulation envelope needs a terminator");
    }

    private static int reserve(ByteBuffer page, int size) {
        if (size > page.remaining()) {
            // Other assets may still follow the one that did not fit.
            throw new IllegalArgumentException("Music and asset directories exceed 32 KiB. "
                    + "This entry needs " + size + " bytes with " + page.remaining()
                    + " left in the " + page.capacity() + "-byte music bank.");
        }
        int at = page.position();
        page.position(at + size);
        return at;
    }

    private static String menuTitle(String name, int index, LinkedHashSet<String> used) {
        // Never expose source folders to disambiguate songs on a shareable cartridge.
        String text = title(Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", ""), index);
        String candidate = text;
        for (int n = 2; !used.add(candidate.toUpperCase(java.util.Locale.ROOT)); n++) {
            String suffix = " (" + n + ")";
            candidate = text.substring(0, Math.min(TITLE_BYTES - suffix.length(), text.length())) + suffix;
        }
        return candidate;
    }

    private static byte[] verified(JsonObject hashes, String name) throws IOException {
        byte[] data = resource(ASSETS + name);
        if (!RomPatch.hash("SHA-256", data).equals(hashes.get(name).getAsString()))
            throw new IOException("Bundled " + name + " differs from the OpenSMPS-Jukebox pin");
        return data;
    }

    private static byte[] resource(String name) throws IOException {
        try (var input = OpenSmpsJukebox.class.getResourceAsStream(name)) {
            if (input == null) throw new IOException("Missing jukebox resource " + name);
            return input.readAllBytes();
        }
    }
}
