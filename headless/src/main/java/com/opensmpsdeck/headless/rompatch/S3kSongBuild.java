package com.opensmpsdeck.headless.rompatch;

import com.opensmpsdeck.project.CompiledProject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.ToIntFunction;

import static com.opensmpsdeck.headless.rompatch.S3kRevision.*;
import static com.opensmpsdeck.headless.rompatch.SongLayout.*;

/**
 * Places one compiled S3K song and its assets, and collects the Z80 RAM writes
 * that install it in a music ID slot. Shared by the in-game patch and the jukebox.
 */
final class S3kSongBuild {
    record Built(Placement.Song song, int header, Map<Integer, Byte> ram, int dacBank,
                 List<PatchAssets.DacMapping> dac, List<PatchAssets.EnvelopeMapping> envelopes) {
        List<String> approximations() {
            var result = new ArrayList<String>();
            for (var entry : dac) {
                if (!entry.exact()) result.add("DAC note 0x%02X → 0x%02X (4-bit DPCM at rate %d)"
                        .formatted(entry.note(), entry.mappedNote(), entry.rate()));
            }
            for (var entry : envelopes) {
                if (!entry.exact()) result.add("PSG envelope %d → stock envelope %d"
                        .formatted(entry.index(), entry.mappedIndex()));
            }
            return List.copyOf(result);
        }
    }

    private S3kSongBuild() {}

    /**
     * The RAM map keeps insertion order: DAC banks, PSG envelopes, then the slot's
     * bank and pointer. Song pieces are written to {@code edits}.
     */
    static Built build(byte[] driver, CompiledProject compiled, List<Integer> relocations, boolean loop, int slot,
                       Placement placement, RomEdits edits, ToIntFunction<SongInput> dacBank) throws IOException {
        byte[] source = compiled.song();
        if (source.length > WINDOW) throw Placement.oversized(source.length, placement.capacity());
        var input = SongInput.of(compiled, source, relocations);
        int header = input.header(), base = input.base();
        var layout = SongLayout.music(source, base, header, input.voiceCount(), true);
        var operands = new TreeSet<>(layout.pointers());
        for (int relocation : input.relocations()) {
            if (!operands.contains(relocation))
                throw invalid(relocation, "package relocation is not a recognized bank pointer");
        }
        if (loop) {
            var rewrite = SongLoop.rewrite(source, base, header, layout, operands);
            source = rewrite.bytes();
            header = rewrite.header();
            operands.clear();
            rewrite.relocations().forEach(operands::add);
            if (source.length > WINDOW) throw Placement.oversized(source.length, placement.capacity());
            layout = SongLayout.music(source, base, header, input.voiceCount(), true);
        }
        checkGlobalVoices(input, source, header, driver);

        var ram = new LinkedHashMap<Integer, Byte>();
        // Allocate the bounded DAC space before the song so the track cannot
        // take a required note pointer or fragment in that bank.
        int bank = dacBank.applyAsInt(input);
        var dac = PatchAssets.dac(input, layout, source, driver, placement, edits, ram, bank);
        var envelopes = PatchAssets.envelopes(input, layout, source, driver, ram);
        var song = placement.song(layout.pieces(), source.length);
        int slotOffset = slot - 1;
        ram.put(MUSIC_BANKS + slotOffset, (byte) song.bank());
        PatchAssets.putWord(ram, MUSIC_POINTERS + 2 * slotOffset, song.pointer(header));
        var relocated = song.relocate(source, base, operands);
        for (var piece : song.pieces()) {
            edits.write(piece.romOffset(), Arrays.copyOfRange(relocated,
                    piece.source().start(), piece.source().end()), "song");
        }
        return new Built(song, header, ram, bank, dac, envelopes);
    }

    private static void checkGlobalVoices(SongInput input, byte[] song, int header, byte[] ram) {
        int pointer = word(song, header);
        if (pointer != 0 && (input.base() != WINDOW || pointer >= WINDOW)) return;
        int at = pointer == 0 ? word(ram, 0x1302) : pointer;
        if (at < word(ram, 0x1302) || at >= PSG_FREE_START)
            throw invalid(header, "global voice pointer is outside the retail table");
        for (var voice : input.project().globalVoices())
            for (int value : voice.bytes())
                if (at >= PSG_FREE_START || u8(ram, at++) != value)
                    throw invalid(header, "project global voices differ from the retail sound driver");
    }
}
