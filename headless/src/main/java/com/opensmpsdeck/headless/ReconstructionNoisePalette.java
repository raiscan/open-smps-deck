package com.opensmpsdeck.headless;

import com.opensmpsdeck.project.Clip;
import com.opensmpsdeck.project.CommandEvent;
import com.opensmpsdeck.project.Envelope;
import com.opensmpsdeck.project.NativeCommand;
import com.opensmpsdeck.project.NoteEvent;
import com.opensmpsdeck.project.Sequence;
import com.opensmpsdeck.project.StudioProject;
import com.opensmpsdeck.project.TargetProfile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PSG3 noise voicings that retail songs play, read from the catalogue's
 * {@code PSG_NOISE} variants. Each voicing keeps the song's stock volume
 * envelope, tone-3 clock and gate, so a drum voice can borrow it directly.
 */
final class ReconstructionNoisePalette {
    /** One played noise setting. The ID is the most-used member variant. */
    record Voicing(String id, String name, Envelope envelope, int pitch, int detune, int gateFrames, int volume,
                   int uses, List<String> songs, List<String> variants) {
        /** The tone-3 period register, or a negative value outside the known clocks. */
        int period() {
            int base = periodAt(pitch);
            return base < 0 ? -1 : base + detune;
        }
    }

    private record Key(String envelope, int pitch, int detune, int gate) {}
    private record PaletteKey(InstrumentCatalogue catalogue, TargetProfile profile) {}
    private record HitKey(TargetProfile profile, String id) {}

    private static final Map<PaletteKey, List<Voicing>> PALETTES = java.util.Collections.synchronizedMap(
            new java.util.WeakHashMap<>());
    private static final Map<HitKey, float[]> HITS = new ConcurrentHashMap<>();

    /** The white tone-3 latch that reconstruction's PSG3 clips emit. */
    private static final int WHITE_TONE3 = 0xe7;
    // DEF_PSGFREQ_Z80_T2 indices 0x52 and 0x53 hold period 0 past MIDI 117.
    // The Sega PSG clocks linked noise at period 1 for a zero register.
    private static final int LAST_TABLE_PITCH = ReconstructionCymbals.PITCH;
    private static final int MAX_GATE_FRAMES = 32;

    private ReconstructionNoisePalette() {}

    static boolean supported(TargetProfile profile) {
        return profile.game().s3kRules();
    }

    static List<Voicing> of(InstrumentCatalogue catalogue, TargetProfile profile) {
        if (catalogue == null || !supported(profile)) return List.of();
        synchronized (PALETTES) {
            return PALETTES.computeIfAbsent(new PaletteKey(catalogue, profile), key -> build(catalogue, profile));
        }
    }

    static Voicing find(InstrumentCatalogue catalogue, TargetProfile profile, String id) {
        if (id == null) return null;
        for (var voicing : of(catalogue, profile)) if (voicing.variants().contains(id)) return voicing;
        return null;
    }

    private static List<Voicing> build(InstrumentCatalogue catalogue, TargetProfile profile) {
        var groups = new LinkedHashMap<Key, List<Member>>();
        for (var variant : catalogue.variants()) {
            if (variant.target() != profile.game().rulebook()) continue;
            var asset = catalogue.asset(variant.assetId());
            if (asset == null || asset.kind() != InstrumentCatalogue.Kind.PSG_NOISE) continue;
            byte[] latch = asset.bytes();
            if (latch.length != 1 || Byte.toUnsignedInt(latch[0]) != WHITE_TONE3) continue;
            var recipe = variant.recipe();
            int uses = (int) variant.occurrences().stream().filter(InstrumentCatalogue.Occurrence::played).count();
            if (uses == 0 || recipe.notes().size() != 1 || recipe.volumeEnvelope() == null) continue;
            var envelopeAsset = catalogue.asset(recipe.volumeEnvelope());
            if (envelopeAsset == null || envelopeAsset.kind() != InstrumentCatalogue.Kind.PSG_VOLUME
                    || !S3kReconstruction.safePsg(envelopeAsset.bytes(), profile.game())) continue;
            var origin = catalogue.origin(envelopeAsset, profile.game());
            if (origin == null) continue;
            Integer clock = clock(recipe);
            if (clock == null) continue;
            int pitch = Math.min(clock, LAST_TABLE_PITCH);
            int detune = detune(recipe) + (clock > LAST_TABLE_PITCH ? -ReconstructionCymbals.TONE_PERIOD : 0);
            int gate = Math.min(MAX_GATE_FRAMES, recipe.durationTicks());
            var envelope = new Envelope(envelopeAsset.id(), envelopeAsset.name(), Envelope.PSG_VOLUME,
                    StockAssets.unsigned(envelopeAsset.bytes()), origin);
            groups.computeIfAbsent(new Key(envelope.id(), pitch, detune, gate), ignored -> new ArrayList<>())
                    .add(new Member(variant, envelope, uses));
        }
        var result = new ArrayList<Voicing>();
        for (var entry : groups.entrySet()) {
            var members = entry.getValue();
            members.sort(Comparator.comparingInt(Member::uses).reversed().thenComparing(m -> m.variant().id()));
            var lead = members.getFirst();
            var songs = new LinkedHashSet<String>();
            int uses = 0;
            for (var member : members) {
                uses += member.uses();
                member.variant().occurrences().stream().filter(InstrumentCatalogue.Occurrence::played)
                        .map(InstrumentCatalogue.Occurrence::song).forEach(songs::add);
            }
            var key = entry.getKey();
            var ids = members.stream().map(member -> member.variant().id()).toList();
            String name = name(lead.envelope(), key.pitch(), key.detune(), key.gate(), List.copyOf(songs));
            result.add(new Voicing(lead.variant().id(), name, lead.envelope(), key.pitch(), key.detune(), key.gate(),
                    lead.variant().recipe().volume(), uses, List.copyOf(songs), ids));
        }
        result.sort(Comparator.comparingInt(Voicing::uses).reversed().thenComparing(Voicing::id));
        return List.copyOf(result);
    }

    private record Member(InstrumentCatalogue.Variant variant, Envelope envelope, int uses) {}

    /** The effective MIDI note after the recipe's transpose, or null for a pitch program. */
    private static Integer clock(InstrumentCatalogue.Recipe recipe) {
        int pitch = recipe.notes().getFirst().pitch();
        for (var command : recipe.commands()) {
            switch (command.command()) {
                case TRANSPOSE -> {
                    if (command.tick() != 0) return null;
                    pitch += command.arguments().getFirst() - 0x40;
                }
                case PSG_NOISE, DETUNE -> {}
                default -> { return null; }
            }
        }
        // Past the table's last two period-zero entries the driver reads unrelated bytes.
        return pitch > LAST_TABLE_PITCH + 2 ? null : pitch;
    }

    private static int detune(InstrumentCatalogue.Recipe recipe) {
        for (var command : recipe.commands())
            if (command.command() == NativeCommand.DETUNE) return (byte) (int) command.arguments().getFirst();
        return 0;
    }

    /** The tone-3 period register at a reconstruction pitch, for the few S3K noise clocks in use. */
    static int periodAt(int pitch) {
        // DEF_PSGFREQ_Z80_T2, index pitch - 36.
        return switch (pitch) {
            case 117 -> 0x10;
            case 116 -> 0x11;
            case 115 -> 0x13;
            case 114 -> 0x15;
            case 113 -> 0x16;
            case 112 -> 0x17;
            case 111 -> 0x18;
            case 110 -> 0x1a;
            case 109 -> 0x1b;
            case 108 -> 0x1d;
            case 107 -> 0x1f;
            case 106 -> 0x20;
            default -> -1;
        };
    }

    private static String name(Envelope envelope, int pitch, int detune, int gate, List<String> songs) {
        int base = periodAt(pitch);
        String clock;
        if (base < 0) clock = "note " + pitch;
        else {
            int period = base + detune;
            clock = period <= 1 ? "brightest" : "%.1f kHz".formatted(
                    com.openggf.audio.synth.PsgChip.TICK_RATE_HZ / 2.0 / period / 1000);
        }
        String where = songs.isEmpty() ? "" : songs.size() == 1 ? ", " + songs.getFirst()
                : ", " + songs.getFirst() + " +" + (songs.size() - 1);
        return "Noise %s, %s, %d frames%s".formatted(envelope.name(), clock, gate, where);
    }

    /** Gate in project ticks from {@code start}, at least one tick. */
    static int gateTicks(Voicing voicing, int start, TargetProfile profile) {
        var clock = profile.clock();
        long end = clock.nearestTick(clock.frameAtTick(start) + voicing.gateFrames());
        return (int) Math.max(1, end - start);
    }

    /**
     * One hit of the voicing as mono 48 kHz audio through its gate, with each
     * frame's mean removed like {@link ReconstructionCymbals#renderHit}.
     */
    static float[] renderHit(Voicing voicing, TargetProfile profile) {
        return HITS.computeIfAbsent(new HitKey(profile, voicing.id()), ignored -> {
            int ticks = Math.max(1, voicing.gateFrames());
            var commands = new ArrayList<CommandEvent>();
            commands.add(new CommandEvent("noise", 0, NativeCommand.PSG_NOISE, List.of(WHITE_TONE3)));
            if (voicing.detune() != 0)
                commands.add(new CommandEvent("detune", 0, NativeCommand.DETUNE, List.of(voicing.detune() & 255)));
            int length = ticks + 12;
            var sequence = new Sequence("hit", "hit", "PSG", length, null, voicing.volume(),
                    List.of(new NoteEvent("hit", 0, ticks, voicing.pitch())), commands,
                    "RESET", voicing.envelope().id(), null);
            var project = new StudioProject(4, "PSG noise palette probe", "S3K", 30, 0, List.of(), List.of(sequence),
                    List.of(new Clip("hit", "hit", "PSG3", 0, length)),
                    List.of(ReconstructionPsgEnvelopes.forProbe(voicing.envelope(), profile.game(), ticks)), List.of(),
                    profile.game(), null);
            var clock = profile.clock().game() == profile.game() ? profile.clock()
                    : TargetProfile.of(profile.game()).clock();
            int frames = Math.toIntExact(clock.frameAtTick(ticks + 1));
            float[] audio = new float[frames * 800];
            int[] frame = {0};
            try {
                TargetPlayback.prepare(project).render(frames, pcm -> {
                    int offset = frame[0]++ * 800;
                    for (int i = 0; i < 800; i++) audio[offset + i] = (pcm[2 * i] + pcm[2 * i + 1]) / 65536f;
                });
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            for (int start = 0; start < audio.length; start += 800) {
                double mean = 0;
                for (int i = start; i < start + 800; i++) mean += audio[i];
                mean /= 800;
                for (int i = start; i < start + 800; i++) audio[i] -= (float) mean;
            }
            return audio;
        });
    }
}
