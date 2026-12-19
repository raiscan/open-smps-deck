package com.opensmpsdeck.headless.rompatch;

import com.opensmpsdeck.headless.NativeBankAnalysis;
import com.opensmpsdeck.project.CompiledProject;
import com.opensmpsdeck.project.Envelope;
import com.opensmpsdeck.project.NativeProgram;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;

import static com.opensmpsdeck.headless.rompatch.SongLayout.word;

/**
 * Make one self-contained OpenSMPS song. Track pointers are offsets from the
 * start of the song. Only the asset directories use bank-window addresses.
 */
final class OpenSmpsBank {
    private static final int VOICE_BYTES = 25;

    private OpenSmpsBank() {}

    static CompiledProject prepare(CompiledProject project, boolean loop) {
        var input = asNative(project);
        var analysis = NativeBankAnalysis.inspectForOpenSmps(input);
        var song = relocate(input, analysis);
        var packed = NativeBankAnalysis.inspectForOpenSmps(song);
        if (!packed.relocationsComplete()) throw new IllegalArgumentException("Unmapped data after song relocation");
        if (!loop) return song;

        var bank = song.song();
        int voices = song.nativeProgram().localVoiceCount();
        var layout = SongLayout.music(bank, 0, 0, voices, false);
        var rewrite = SongLoop.rewriteActive(bank, layout, packed.relocations());
        var result = new CompiledProject(rewrite.bytes(), song.envelopes(), song.samples(),
                song.nativeProgram().withBank(rewrite.bytes()), List.of());
        NativeBankAnalysis.inspectForOpenSmps(result);
        return result;
    }

    /** Give editable exports the same typed bindings and validation as native banks. */
    private static CompiledProject asNative(CompiledProject project) {
        if (project.nativeProgram() != null) return project;
        byte[] bank = project.song();
        if (bank.length < 10) throw new IllegalArgumentException("Truncated music bank");
        var input = SongInput.of(project, bank, List.of());
        var envelopes = new ArrayList<NativeProgram.EnvelopeSlot>();
        int psg = 0, mod = 0;
        for (var asset : project.envelopes()) {
            int slot = Envelope.PSG_VOLUME.equals(asset.type()) ? ++psg : ++mod;
            envelopes.add(new NativeProgram.EnvelopeSlot(asset.id(), slot));
        }
        var samples = new ArrayList<NativeProgram.DacSlot>();
        input.dac().forEach((note, sample) -> samples.add(new NativeProgram.DacSlot(note, sample.id(), sample.rate())));
        var program = NativeProgram.of(0, 0, input.voiceCount(), 1, bank, envelopes, samples);
        return new CompiledProject(bank, project.envelopes(), project.samples(), program, List.of());
    }

    private static CompiledProject relocate(CompiledProject project, NativeBankAnalysis.Analysis analysis) {
        var input = project.nativeProgram();
        byte[] source = analysis.bank();
        byte[] header = analysis.header();
        int[] offset = new int[source.length];
        Arrays.fill(offset, -1);
        for (int i = 0; i < header.length; i++) offset[input.headerOffset() + i] = i;

        // The walk gives us every reachable instruction, in address order.
        // Keep fall-through and shared phrases intact. An imported 32 KiB
        // bank may contain other songs in the gaps, even before the header.
        int end = header.length;
        var voices = new TreeMap<Integer, Integer>();
        for (var event : analysis.events()) {
            int at = event.address() - input.bankBase();
            for (int i = 0; i < event.bytes().size(); i++) offset[at + i] = end++;
            // In the OpenSMPS profile EF always selects a local FM voice.
            if (event.bytes().getFirst() == 0xEF) voices.put(event.bytes().get(1), 0);
        }
        int size = end + VOICE_BYTES * voices.size();
        if (size > 0x8000) throw new IllegalArgumentException("Music and FM voices exceed one 32 KiB bank");
        byte[] bank = new byte[size];
        for (int at = 0; at < source.length; at++) {
            if (offset[at] >= 0) bank[offset[at]] = source[at];
        }
        for (int operand : analysis.relocations()) {
            if (operand == input.headerOffset()) continue; // voice table is rebuilt below
            int target = word(source, operand) - input.bankBase();
            if (offset[target] < 0) throw new IllegalArgumentException("Unmapped music pointer at " + operand);
            word(bank, offset[operand], offset[target]);
        }

        // The standalone player has no global Z80 voice table. Copy only the
        // selected voices, including the bias of a 17D8h + 25*k table pointer.
        word(bank, 0, voices.isEmpty() ? 0 : end);
        int id = 0;
        for (var voice : voices.entrySet()) {
            int index = voice.getKey();
            voice.setValue(id++);
            if (analysis.globalVoiceOffset() >= 0) {
                var bytes = project.globalVoices().get(analysis.globalVoiceOffset() + index).bytes();
                for (int b : bytes) bank[end++] = (byte) b;
            } else {
                System.arraycopy(source, analysis.voiceOffset() + VOICE_BYTES * index, bank, end, VOICE_BYTES);
                end += VOICE_BYTES;
            }
        }
        for (var event : analysis.events()) {
            if (event.bytes().getFirst() == 0xEF)
                bank[offset[event.address() - input.bankBase()] + 1] = voices.get(event.bytes().get(1)).byteValue();
        }
        var program = NativeProgram.of(0, 0, voices.size(), input.previewFrames(), bank,
                input.envelopeSlots(), input.dacSlots());
        return new CompiledProject(bank, project.envelopes(), project.samples(), program, List.of());
    }
}
