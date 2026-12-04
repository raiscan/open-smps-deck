package com.opensmpsdeck.headless;

import com.opensmpsdeck.headless.InstrumentCatalogue.Kind;
import com.opensmpsdeck.headless.InstrumentCatalogue.Occurrence;
import com.opensmpsdeck.headless.InstrumentCatalogue.Recipe;
import com.opensmpsdeck.project.CommandEvent;
import com.opensmpsdeck.project.NativeCommand;
import com.opensmpsdeck.project.NoteEvent;
import com.opensmpsdeck.project.TargetProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReconstructionNoisePaletteTest {
    private static Occurrence played(String song, int songId, Integer slot, String table, boolean played) {
        return played(song, songId, slot, table, played, 0);
    }

    private static Occurrence played(String song, int songId, Integer slot, String table, boolean played, int tick) {
        return new Occurrence("s3k.gen", "S3K", "sha256:test", song, songId, slot, "PSG3", tick, played, table);
    }

    private static Recipe noise(int volume, int frames, int pitch, Integer transpose, String envelope) {
        var commands = new java.util.ArrayList<CommandEvent>();
        commands.add(new CommandEvent("noise", 0, NativeCommand.PSG_NOISE, List.of(0xE7)));
        if (transpose != null) commands.add(new CommandEvent("transpose-0", 0, NativeCommand.TRANSPOSE, List.of(transpose)));
        return new Recipe(null, null, volume, frames, envelope, null,
                List.of(new NoteEvent("note-0", 0, frames, pitch)), commands);
    }

    private record Fixture(InstrumentCatalogue catalogue, String brightLoud, String brightQuiet, String dark) {}

    private static Fixture fixture() {
        var builder = new InstrumentCatalogue.Builder();
        String hat = builder.asset(Kind.PSG_VOLUME, "PSG 02", new byte[]{0, 2, 4, 6, 8, (byte) 0x83});
        String shortHat = builder.asset(Kind.PSG_VOLUME, "PSG 01", new byte[]{0, 5, (byte) 0x83});
        for (var envelope : List.of(hat, shortHat))
            builder.variant(envelope, "env", Recipe.plain(), played("Song A", 1, null, null, false));
        String latch = builder.asset(Kind.PSG_NOISE, "PSG noise E7", new byte[]{(byte) 0xE7});
        // Two volumes of the same retail hit merge into one voicing.
        String loud = builder.variant(latch, "PSG noise E7", noise(111, 6, 117, 0x41, hat), played("Song A", 1, 231, "psg-noise", true));
        builder.variant(latch, "PSG noise E7", noise(111, 6, 117, 0x41, hat), played("Song A", 1, 231, "psg-noise", true, 12));
        String quiet = builder.variant(latch, "PSG noise E7", noise(95, 6, 117, 0x41, hat), played("Song B", 2, 231, "psg-noise", true));
        String dark = builder.variant(latch, "PSG noise E7", noise(119, 1, 106, null, shortHat), played("Song C", 3, 231, "psg-noise", true));
        // A flag that never sounds and a hit with no envelope are not offered.
        builder.variant(latch, "PSG noise E7", noise(111, 12, 45, 0x37, hat), played("Song D", 4, 231, "psg-noise", false));
        builder.variant(latch, "PSG noise E7", noise(111, 12, 117, null, null), played("Song D", 4, 231, "psg-noise", true));
        return new Fixture(builder.build(), loud, quiet, dark);
    }

    @Test void groupsPlayedRetailNoiseByEnvelopeClockAndGate() {
        var fixture = fixture();
        var palette = ReconstructionNoisePalette.of(fixture.catalogue(), TargetProfile.S3K);
        assertEquals(2, palette.size(), palette::toString);

        var bright = palette.getFirst();
        assertEquals(fixture.brightLoud(), bright.id());
        assertEquals(3, bright.uses());
        assertEquals(List.of("Song A", "Song B"), bright.songs());
        // Note 118 reads a zero period from the S3K table; pitch 117 detuned by −16 is the same register.
        assertEquals(117, bright.pitch());
        assertEquals(-16, bright.detune());
        assertEquals(0, bright.period());
        assertEquals(6, bright.gateFrames());
        assertEquals("Noise PSG 02, brightest, 6 frames, Song A +1", bright.name());

        var low = palette.get(1);
        assertEquals(106, low.pitch());
        assertEquals(0, low.detune());
        assertEquals(0x20, low.period());
        assertTrue(low.name().startsWith("Noise PSG 01, 3.5 kHz, 1 frames"), low.name());

        assertSame(bright, ReconstructionNoisePalette.find(fixture.catalogue(), TargetProfile.S3K, fixture.brightQuiet()));
        assertSame(low, ReconstructionNoisePalette.find(fixture.catalogue(), TargetProfile.S3K, fixture.dark()));
        assertNull(ReconstructionNoisePalette.find(fixture.catalogue(), TargetProfile.S3K, "closed-hat"));
        assertEquals(List.of(), ReconstructionNoisePalette.of(fixture.catalogue(), TargetProfile.of(com.opensmpsdeck.project.TargetGame.S1)));
    }

    @Test void rendersTheSameNoiseAsTheCatalogueAudition() throws Exception {
        var fixture = fixture();
        var bright = ReconstructionNoisePalette.of(fixture.catalogue(), TargetProfile.S3K).getFirst();
        float[] palette = ReconstructionNoisePalette.renderHit(bright, TargetProfile.S3K);

        var audition = CataloguePlayback.audition(fixture.catalogue(), bright.id());
        int frames = bright.gateFrames();
        float[] reference = new float[frames * 800];
        int[] frame = {0};
        TargetPlayback.prepare(audition).render(frames, pcm -> {
            int offset = frame[0]++ * 800;
            for (int i = 0; i < 800; i++) reference[offset + i] = (pcm[2 * i] + pcm[2 * i + 1]) / 65536f;
        });
        double cross = 0, a = 0, b = 0;
        for (int start = 0; start < reference.length; start += 800) {
            double mean = 0;
            for (int i = start; i < start + 800; i++) mean += reference[i];
            mean /= 800;
            for (int i = start; i < start + 800; i++) {
                double x = reference[i] - mean, y = palette[i];
                cross += x * y;
                a += x * x;
                b += y * y;
            }
        }
        assertTrue(a > 0 && b > 0, "silent render");
        assertEquals(1, cross / Math.sqrt(a * b), .02, "palette hit differs from the retail recipe");
        assertEquals(1, Math.sqrt(b / a), .05, "palette hit level differs from the retail recipe");
    }

    @Test void voicePlanAcceptsPaletteVariantsForNoise() {
        var fixture = fixture();
        new ReconstructionVoicePlan.Assignment(ReconstructionLaneType.NOISE, fixture.brightQuiet())
                .validate(fixture.catalogue(), TargetProfile.S3K, "test");
        new ReconstructionVoicePlan.Assignment(ReconstructionLaneType.NOISE, "cymbal")
                .validate(null, TargetProfile.S3K, "test");
        assertThrows(RuntimeException.class, () -> new ReconstructionVoicePlan.Assignment(ReconstructionLaneType.NOISE, "open-wide")
                .validate(fixture.catalogue(), TargetProfile.S3K, "test"));
    }
}
