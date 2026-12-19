package com.opensmpsdeck.headless;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.DoubleUnaryOperator;

import static com.opensmpsdeck.headless.RepeatEvidence.Status;
import static org.junit.jupiter.api.Assertions.*;

class RepeatEvidenceTest {
    @TempDir Path directory;
    private int count;

    @Test void quietRepeatSurvivesLouderUnrelatedPartAndGainChanges() throws IOException {
        for (double gain : new double[]{1, .1}) {
            var stem = wave(t -> gain * (tone(t, .2, .4, 440, .4)
                    + tone(t, 1, 1.2, 440, .003) + tone(t, .8, 1.4, 660, .65)));
            var result = inspect(stem);
            assertEquals(Status.supported, result.status(), result::toString);
            assertTrue(result.donorDb() - result.targetDb() > 40);
            assertTrue(result.riseDb() >= 6);
        }
        var together = inspect(wave(t -> tone(t, .2, .4, 440, .4) + tone(t, 1, 1.2, 440, .003)
                + tone(t, 1, 1.2, 660, .65)));
        assertEquals(Status.supported, together.status(), together::toString);
    }

    @Test void loudKeyReleaseDoesNotTurnAnEarlierSustainIntoAFreshAttack() throws IOException {
        for (double onset : new double[]{1, .93, .92, .91, .90}) {
            var stem = wave(t -> tone(t, .2, .4, 440, .4) + tone(t, .75, .95, EvidenceSpectrum.hz(62), .397)
                    + tone(t, .8, 1.25, 165, .504) + tone(t, onset, 1.2, 440, .00245));
            var result = inspect(stem);
            assertEquals(onset == 1 ? Status.supported : Status.inconclusive, result.status(),
                    () -> "onset " + onset + " gave " + result);
        }
    }

    @Test void lowPitchNeedsAFreshAttackEvenWithLongBassWindows() throws IOException {
        double hz = EvidenceSpectrum.hz(40);
        for (double onset : new double[]{1, .93}) {
            Path stem = wave(t -> tone(t, .2, .4, hz, .4) + tone(t, onset, 1.2, hz, .003)
                    + tone(t, .7, 1.4, hz * 1.5, .65));
            var result = RepeatEvidence.inspect(stem, 40, .2, .4, 1, 1.2);
            assertEquals(onset == 1 ? Status.supported : Status.inconclusive, result.status(), result::toString);
        }
    }

    @Test void distinguishesRestFromUnrelatedSoundAndSustain() throws IOException {
        var rest = inspect(wave(t -> tone(t, .2, .4, 440, .4)
                + tone(t, .8, 1, 440, .3) + tone(t, 1.2, 1.4, 440, .3)));
        assertEquals(Status.silent, rest.status(), rest::toString);
        assertNull(rest.targetDb());
        var held = inspect(wave(t -> tone(t, .2, .4, 440, .4) + tone(t, .8, 1.4, 440, .01)));
        assertEquals(Status.inconclusive, held.status(), held::toString);
        assertTrue(held.riseDb() < 5);
        for (double hz : new double[]{415.3, 466.2, 660, 880}) {
            var other = inspect(wave(t -> tone(t, .2, .4, 440, .4) + tone(t, 1, 1.2, hz, .65)));
            assertEquals(Status.inconclusive, other.status(), other::toString);
        }
    }

    @Test void rejectsLowerNoteHarmonicsAndShortTransients() throws IOException {
        for (int harmonic : new int[]{2, 3, 4}) {
            var lower = inspect(wave(t -> tone(t, .2, .4, 440, .4)
                    + tone(t, 1, 1.2, 440.0 / harmonic, .5) + tone(t, 1, 1.2, 440, .05)));
            assertEquals(Status.inconclusive, lower.status(), lower::toString);
            assertTrue(lower.reason().contains("harmonic"), lower::toString);
        }
        var hit = inspect(wave(t -> tone(t, .2, .4, 440, .4) + tone(t, 1, 1.02, 440, .65)));
        assertEquals(Status.inconclusive, hit.status(), hit::toString);
    }

    @Test void loudUnrelatedSoundDoesNotSupplyEvidenceThroughFaintLeakage() throws IOException {
        double hz = EvidenceSpectrum.hz(84);
        Path stem = wave(t -> tone(t, .2, .4, hz, .4) + tone(t, 1, 1.168, hz * 1.613, .65));
        var result = RepeatEvidence.inspect(stem, 84, .2, .4, 1, 1.168);
        assertEquals(Status.inconclusive, result.status(), result::toString);
        var random = new Random(17);
        var noise = inspect(wave(t -> tone(t, .2, .4, 440, .4)
                + (t >= 1 && t < 1.2 ? random.nextDouble() - .5 : 0)));
        assertEquals(Status.inconclusive, noise.status(), noise::toString);
    }

    @Test void requiresTheDonorAndTargetToBeAudibleInTheStem() throws IOException {
        Path stem = wave(t -> tone(t, .2, .4, 660, .5) + tone(t, 1, 1.2, 440, .01));
        assertEquals(Status.inconclusive, inspect(stem).status());
        assertEquals(Status.inconclusive, RepeatEvidence.inspect(stem, 69, 1, 1.2, 2, 2.2).status());
    }

    @Test void resolvesTheSavedVocalRegisterOnceAndOverridesOnlyTheSelectedLead() throws IOException {
        Path stem = wave(t -> tone(t, .2, .4, 440, .4) + tone(t, 1, 1.2, 440, .003));
        var legacy = RepeatEvidence.forPart(directory, score(stem, "vocals", Map.of(), 1), 1, stem);
        assertEquals(Status.supported, legacy.inspect(69, .2, .4, 1, 1.2).status());
        var metadata = Map.of("vocalRegisterShift", "12");
        var score = score(stem, "vocals", metadata, 1);
        var original = RepeatEvidence.forPart(directory, score, 1, stem);
        var override = new ReconstructionArrangement.Configuration(null, null, null, null, null, null, 24);
        ReconstructionArtifacts.write(directory.resolve("voicing.json"),
                new ReconstructionVoicing.Result(ReconstructionStages.VERSION, Map.of(), null).withArrangement(override));
        var changed = RepeatEvidence.forPart(directory, score, 1, stem);
        assertEquals(Status.supported, original.inspect(81, .2, .4, 1, 1.2).status());
        assertEquals(Status.supported, changed.inspect(93, .2, .4, 1, 1.2).status());
        assertEquals(Status.inconclusive, changed.inspect(81, .2, .4, 1, 1.2).status());
        var other = RepeatEvidence.forPart(directory, score(stem, "vocals", metadata, null), 1, stem);
        assertEquals(Status.supported, other.inspect(81, .2, .4, 1, 1.2).status());
    }

    @Test void monophonicRegisterUsesTheHalfOpenSourceSpan() throws IOException {
        Path stem = wave(t -> tone(t, .2, .4, 440, .4) + tone(t, .7, .9, 440, .003)
                + tone(t, 1, 1.2, 880, .4) + tone(t, 1.4, 1.6, 880, .003));
        var rule = new ReconstructionMonophonicStem("synthetic", List.of(.2, 1.0), 12);
        var imported = rule.snapshot(null, transcription("vocals", Map.of("f0Cents10ms", "AAA=")));
        var score = score(stem, "guitar", imported.provenance().metadata(), 1);
        var part = RepeatEvidence.forPart(directory, score, 1, stem);
        assertEquals(Status.supported, part.inspect(81, .2, .4, .7, .9).status());
        assertEquals(Status.supported, part.inspect(81, 1, 1.2, 1.4, 1.6).status());
        assertEquals(Status.inconclusive, part.inspect(81, .2, .4, 1, 1.2).status());
        assertEquals(Status.silent, part.inspect(81, .2, .4, 1.7, 1.9).status());
    }

    private static ReconstructionStages.Score score(Path stem, String role, Map<String, String> metadata, Integer lead) {
        var label = new ReconstructionAudioOnly.Stem("part", "lead", role);
        var audio = new ReconstructionAudioOnly.Provenance("audio-only", null,
                new ReconstructionAudioOnly.Detector("synthetic", "1", List.of(), null),
                Map.of(1, label), List.of(), null);
        var inputs = new ReconstructionStages.Inputs(null, "mix.wav", "catalogue.json", "Test", 30,
                false, false, false, false, Map.of(1, stem.toString()), null, 0, null, false,
                Map.of(1, transcription(role, metadata)), lead, null, null, null, audio);
        var source = new MidiScore(List.of(ReconstructionAudioOnly.part(1, label)), List.of(), List.of());
        return new ReconstructionStages.Score(ReconstructionStages.VERSION, 2_000_000, 120, 60, inputs,
                List.of(), source, Map.of(), List.of(), List.of(), List.of(), null, null);
    }

    private static ExternalTranscribers.PartNotes transcription(String role, Map<String, String> metadata) {
        return new ExternalTranscribers.PartNotes(new ExternalTranscribers.Evidence("synthetic", role, null,
                null, "0".repeat(64), null, metadata, 0, false, true), List.of());
    }

    private static RepeatEvidence inspect(Path stem) throws IOException {
        return RepeatEvidence.inspect(stem, 69, .2, .4, 1, 1.2);
    }

    private static double tone(double t, double start, double end, double hz, double gain) {
        return t >= start && t < end ? gain * Math.sin(Math.TAU * hz * (t - start)) : 0;
    }

    private Path wave(DoubleUnaryOperator signal) throws IOException {
        Path stem = directory.resolve("stem-" + count++ + ".wav");
        WaveFile.write(stem, 120, sink -> {
            var samples = new short[S3kRenderer.STEREO_FRAMES_PER_PRESENTATION * 2];
            int sample = 0;
            for (int frame = 0; frame < 120; frame++) {
                for (int i = 0; i < samples.length; i += 2) {
                    double time = sample++ / (double) S3kRenderer.SAMPLE_RATE;
                    samples[i] = samples[i + 1] = (short) Math.round(32767 * signal.applyAsDouble(time));
                }
                sink.accept(samples);
            }
        });
        return stem;
    }
}
