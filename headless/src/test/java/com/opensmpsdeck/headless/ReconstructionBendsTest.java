package com.opensmpsdeck.headless;

import com.opensmpsdeck.project.TargetGame;
import com.opensmpsdeck.project.TargetProfile;

import com.openggf.audio.synth.ChipWriteObserver;
import com.openggf.audio.synth.FastYm2612Chip;
import com.openggf.audio.synth.fast.FastYm2612Dsp;
import com.opensmpsdeck.project.Clip;
import com.opensmpsdeck.project.CommandEvent;
import com.opensmpsdeck.project.NativeCommand;
import com.opensmpsdeck.project.NoteEvent;
import com.opensmpsdeck.project.ProjectCompiler;
import com.opensmpsdeck.project.Sequence;
import com.opensmpsdeck.project.StudioProject;
import com.opensmpsdeck.project.Voice;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

class ReconstructionBendsTest {
    private static final int PITCH = 77;
    private static final int DELAY = 4;
    private static final int FRAMES = 34;
    // Algorithm 7 with one sine carrier and its octave.
    private static final Voice VOICE = new Voice("voice", "Two carriers", List.of(
            7, 1, 2, 1, 1, 31, 31, 31, 31, 0, 0, 0, 0, 0, 0, 0, 0, 15, 15, 15, 15, 0, 18, 127, 127));

    @Test void classifiesChipBendsAndRejectsNegativeContours() throws IOException {
        int detected = 0, encoded = 0;
        double squaredError = 0, acousticError = 0;
        var modes = java.util.EnumSet.noneOf(ReconstructionBendEncoding.Mode.class);
        for (int direction : new int[]{-1, 1}) {
            for (int cents : new int[]{100, 200, 700, 1200}) {
                for (int ticks : new int[]{3, 9, 24}) {
                    var audio = fixture(i -> direction * cents * Math.clamp((i - DELAY) / ticks, 0, 1));
                    var bend = ReconstructionBends.detect(audio, note());
                    if (bend == null) {
                        System.out.printf("Miss %d cents over %d frames%n", direction * cents, ticks);
                        continue;
                    }
                    detected++;
                    var fit = ReconstructionBendEncoding.fit(note().withBend(bend), 0, FRAMES, 0, VOICE);
                    assertNotNull(fit, direction * cents + " cents over " + ticks + " ticks");
                    encoded++;
                    modes.add(fit.mode());
                    squaredError += fit.rmseCents() * fit.rmseCents();
                    acousticError += Math.pow(roundTrip(fit, bend), 2);
                    assertEquals(direction, Integer.signum(bend.points().getLast().cents()));
                    assertEquals(direction * cents, bend.points().getLast().cents(), 55);
                    assertEquals(DELAY / 60.0, bend.delay(), .050);
                }
            }
        }
        var negatives = List.<DoubleUnaryOperator>of(i -> 0, i -> 95 * Math.sin(i * Math.TAU / 10),
                i -> i < 12 ? 0 : 1200, i -> i < 12 ? 0 : 500);
        int falsePositives = 0;
        for (var contour : negatives) {
            if (ReconstructionBends.detect(fixture(contour), note()) != null) falsePositives++;
        }
        var pad = fixture(i -> 0);
        var upper = fixture(i -> 330 + 70 * Math.sin(i * Math.TAU / 16));
        for (int i = 0; i < pad.samples().length; i++) pad.samples()[i] = .45f * (pad.samples()[i] + upper.samples()[i]);
        if (ReconstructionBends.detect(pad, note()) != null) falsePositives++;
        System.out.printf("Bends: %d/24 detected, %d/5 false positives%n", detected, falsePositives);
        System.out.printf("Encoded %d bends, register RMSE %.1f cents, PCM RMSE %.1f cents%n",
                encoded, Math.sqrt(squaredError / encoded), Math.sqrt(acousticError / encoded));
        assertTrue(Math.sqrt(acousticError / encoded) < 65);
        assertEquals(java.util.EnumSet.allOf(ReconstructionBendEncoding.Mode.class), modes);
        assertTrue(detected >= 22);
        assertEquals(0, falsePositives);
    }

    @Test void fitsAnAuthoredSemitoneTrillOnOneGateWithoutExpandingAutomaticFits() throws IOException {
        var points = new java.util.ArrayList<ReconstructionBends.Point>();
        for (int tick = 0; tick < 48; tick += 3) {
            int cents = tick % 6 == 0 ? 0 : 100;
            points.add(new ReconstructionBends.Point(tick / 60.0, cents));
            points.add(new ReconstructionBends.Point((tick + 2.75) / 60.0, cents));
        }
        var note = fragment("trill", 0, .8, PITCH);
        var detected = new ReconstructionBends.Bend(ReconstructionBends.Kind.UP, 0, 1, points);
        assertNull(ReconstructionBendEncoding.fit(note.withBend(detected), 0, 48, 0, VOICE));
        var written = new ReconstructionBends.Bend(ReconstructionBends.Kind.UP, 0, 1, points, "edit: trill");
        var fit = ReconstructionBendEncoding.fit(note.withBend(written), 0, 48, 0, VOICE);
        assertNotNull(fit);
        assertEquals(ReconstructionBendEncoding.Mode.E7, fit.mode());
        assertEquals(16, fit.notes().size());
        assertTrue(fit.rmseCents() < 5);
        assertEquals(48, fit.notes().stream().mapToInt(NoteEvent::duration).sum());
    }

    @Test void detectsAnAttackThatStartsThreeSemitonesBelowTheLanding() {
        var audio = fixture(frame -> -300 * (1 - Math.clamp(frame / 6, 0, 1)));
        var candidates = ReconstructionBendRecovery.detect(audio, List.of(note()), true);
        assertEquals(1, candidates.size());
        var recovery = candidates.getFirst();
        assertTrue(recovery.automatic());
        var bend = recovery.approach().bend(recovery.start(), recovery.landing().end());
        assertEquals(ReconstructionBends.Kind.SCOOP_IN, bend.kind());
        assertTrue(bend.points().getFirst().cents() < -230);
        assertEquals(0, bend.points().getLast().cents());
    }

    @Test void mergesContinuousRidgeFragmentsIntoAPlayableLanding() throws IOException {
        var fragments = List.of(fragment("first", 0, .034, PITCH - 4),
                fragment("second", .034, .066, PITCH - 3),
                fragment("third", .066, .100, PITCH - 2),
                fragment("last", .100, FRAMES / 60.0, PITCH));
        var audio = fixture(frame -> -480 * (1 - Math.clamp(frame / 7.2, 0, 1)));
        var candidates = ReconstructionBendRecovery.detect(audio, fragments, true);
        assertEquals(1, candidates.size());
        var recovery = candidates.getFirst();
        assertTrue(recovery.automatic());
        assertEquals(fragments, recovery.members());
        assertEquals(ReconstructionEdits.Kind.mergeNotes, recovery.intent().kind());
        var curve = recovery.approach().bend(recovery.start(), recovery.landing().end());
        assertTrue(curve.points().getFirst().cents() < -400);
        var fit = ReconstructionBendEncoding.fit(note().withBend(curve), 0, FRAMES, 0, VOICE);
        assertNotNull(fit);
        assertTrue(roundTrip(fit, curve) < 55);
    }

    @Test void recoversWrittenOctavesWithMatchingMotionAndLeavesASteadyChordVoiceAlone() {
        var notes = List.of(fragment("low", 0, .50, PITCH - 24),
                fragment("middle", 0, .50, PITCH - 12),
                fragment("steady", 0, .50, PITCH - 7),
                fragment("high", .12, .50, PITCH));
        int rate = 24_000;
        float[] samples = new float[rate / 2];
        double phase = 0;
        for (int i = 0; i < samples.length; i++) {
            double t = i / (double) rate;
            double pitch = PITCH - 24 - 3 * (1 - Math.clamp(t / .094, 0, 1));
            phase += Math.TAU * 440 * Math.pow(2, (pitch - 69) / 12) / rate;
            samples[i] = (float) (.24 * Math.sin(phase) + .12 * Math.sin(phase * 2)
                    + .075 * Math.sin(phase * 4) + .075 * Math.sin(Math.TAU * ReconstructionLeadAudio.hz(PITCH - 7) * t));
        }
        var candidates = ReconstructionBendRecovery.detect(new ReferenceAudio(samples, rate), notes, true);
        assertEquals(List.of("high", "low", "middle"),
                candidates.stream().filter(ReconstructionBendRecovery.Candidate::automatic)
                        .map(candidate -> candidate.landing().id()).sorted().toList());
    }

    @Test void offersContinuousRidgeWithANewPickForReview() {
        var fragments = List.of(fragment("first", 0, .034, PITCH - 4),
                fragment("second", .034, .066, PITCH - 3),
                fragment("third", .066, .100, PITCH - 2),
                fragment("last", .100, FRAMES / 60.0, PITCH));
        var audio = fixture(frame -> -480 * (1 - Math.clamp(frame / 7.2, 0, 1)));
        for (int i = 0; i < audio.samples().length; i++) {
            if (Math.abs(i / (double) audio.sampleRate() - .066) < .007) audio.samples()[i] *= .40f;
        }
        var candidates = ReconstructionBendRecovery.detect(audio, fragments, true);
        assertEquals(1, candidates.size());
        assertFalse(candidates.getFirst().automatic());
        assertEquals(fragments, candidates.getFirst().members());
    }

    @Test void retainsTheScoopWhenAnUpperVoiceUsesPsgAndGetsAnOctaveLayer() throws IOException {
        var curve = new ReconstructionBends.Bend(ReconstructionBends.Kind.SCOOP_IN, 0, 1, List.of(
                new ReconstructionBends.Point(0, -240), new ReconstructionBends.Point(.09, 0),
                new ReconstructionBends.Point(.50, 0)));
        var dry = ReconstructionLayerPitch.fitPsg(note().withBend(curve), 0, 30, 0, TargetProfile.S3K);
        assertNotNull(dry);
        var octave = ReconstructionLayerPitch.copy(dry, null, false, 30, PITCH, PITCH + 12, 0);
        assertTrue(octave.curve().withinTolerance());
        for (var fit : List.of(dry, octave.fit())) {
            assertTrue(fit.notes().size() >= 4);
            assertEquals(fit.notes().size() - 1,
                    fit.commands().stream().filter(command -> command.command() == NativeCommand.HOLD).count());
            var last = fit.notes().getLast();
            assertEquals(30, last.tick() + last.duration());
        }
    }

    @Test void keepsDiscreteAscendingPitchesEvenWhenTheirGatesTouch() {
        var notes = List.of(fragment("first", 0, .040, PITCH - 3),
                fragment("second", .040, .080, PITCH - 2),
                fragment("third", .080, .120, PITCH - 1),
                fragment("last", .120, FRAMES / 60.0, PITCH));
        var audio = fixture(frame -> -300 + 100 * Math.min(3, (int) (frame / 2.4)));
        assertTrue(ReconstructionBendRecovery.detect(audio, notes, true).isEmpty());
    }

    @Test void offersTheSameCurveForReviewOnAnUnselectedPart() {
        var audio = fixture(frame -> -300 * (1 - Math.clamp(frame / 6, 0, 1)));
        var candidates = ReconstructionBendRecovery.detect(audio, List.of(note()), false);
        assertEquals(1, candidates.size());
        assertFalse(candidates.getFirst().automatic());
        assertTrue(candidates.getFirst().intent().proposed());
        assertEquals(ReconstructionEdits.Kind.bend, candidates.getFirst().intent().kind());
    }

    @Test void holdsTheWrittenPickupOnChipBeforeGlidingWithoutAnotherAttack() throws IOException {
        var pickup = fragment("pickup", .06, .15, PITCH - 2);
        var landing = fragment("landing", .15, .40, PITCH);
        var audio = fixture(frame -> -200 * (1 - Math.clamp((frame / 60 - .14) / .042, 0, 1)));
        Arrays.fill(audio.samples(), 0, (int) (.06 * audio.sampleRate()), 0);

        var candidate = ReconstructionBendRecovery.detect(audio, List.of(pickup, landing), true).getFirst();
        assertEquals(List.of(pickup, landing), candidate.members());
        var bend = candidate.approach().bend(candidate.start(), landing.end());
        assertEquals(-200, bend.cents(.12), 12);
        assertEquals(bend.points().getFirst().cents(), bend.points().get(1).cents());
        assertTrue(bend.points().get(1).time() > .12);
        int start = (int) Math.round(candidate.start() * 60);
        var fit = ReconstructionBendEncoding.fit(
                fragment("merged", candidate.start(), landing.end(), PITCH).withBend(bend), start, 24 - start, 0, VOICE);
        assertNotNull(fit);
        var packed = ReconstructionBendEncoding.frequencies(fit, VOICE, 24 - start);
        double pickupFrequency = Math.scalb(packed[0] & 0x7ff, packed[0] >> 11 & 7);
        double landingFrequency = Math.scalb(packed[packed.length - 1] & 0x7ff, packed[packed.length - 1] >> 11 & 7);
        assertEquals(-200, 1200 * Math.log(pickupFrequency / landingFrequency) / Math.log(2), 12);
        for (int i = 1; i < 8 - start; i++) assertEquals(packed[0], packed[i]);
        assertNotEquals(packed[0], packed[packed.length - 1]);
        assertEquals(fit.notes().size() - 1,
                fit.commands().stream().filter(command -> command.command() == NativeCommand.HOLD).count());
    }

    @Test void holdsAnUnsplitPickupOnAnAutomaticScoop() {
        var gate = fragment("landing", .06, .50, PITCH);
        var audio = fixture(frame -> -200 * (1 - Math.clamp((frame / 60 - .12) / .048, 0, 1)));
        Arrays.fill(audio.samples(), 0, (int) (.06 * audio.sampleRate()), 0);

        var candidate = ReconstructionBendRecovery.detect(audio, List.of(gate), true).getFirst();
        assertTrue(candidate.automatic());
        assertEquals(List.of(gate), candidate.members());
        assertEquals(.06, candidate.start(), .012);
        assertEquals(-200, candidate.approach().bend(candidate.start(), gate.end()).cents(.10), 12);
    }

    @Test void keepsHeldPickupAndNewAttackSeparateWhenThereIsAGap() {
        var pickup = fragment("pickup", .06, .15, PITCH - 2);
        var landing = fragment("landing", .15, .40, PITCH);
        var audio = fixture(frame -> -200 * (1 - Math.clamp((frame / 60 - .158) / .042, 0, 1)));
        int rate = audio.sampleRate();
        Arrays.fill(audio.samples(), 0, (int) (.06 * rate), 0);
        Arrays.fill(audio.samples(), (int) (.139 * rate), (int) (.155 * rate), 0);

        var candidates = ReconstructionBendRecovery.detect(audio, List.of(pickup, landing), true);
        assertTrue(candidates.stream().noneMatch(candidate -> candidate.members().contains(pickup)
                || candidate.start() < landing.start() - .008));
    }

    @Test void offersAnAttackScoopForReviewWhenTheLandingRidgeEndsEarly() {
        var pickup = fragment("pickup", .04, .20, PITCH - 2);
        var landing = fragment("landing", .20, .38, PITCH);
        var notes = List.of(pickup, landing);
        var audio = fixture(frame -> -200 * (1 - Math.clamp((frame / 60 - .191) / .042, 0, 1)));
        Arrays.fill(audio.samples(), (int) (.29 * audio.sampleRate()), audio.samples().length, 0);

        var candidates = ReconstructionBendRecovery.detect(audio, notes, true);
        assertEquals(1, candidates.size());
        var candidate = candidates.getFirst();
        assertEquals(List.of(landing), candidate.members());
        assertEquals(landing.start(), candidate.start());
        assertTrue(candidate.intent().proposed());
        assertFalse(candidate.automatic());

        var step = fixture(frame -> frame / 60 < .20 ? -200 : 0);
        Arrays.fill(step.samples(), (int) (.29 * step.sampleRate()), step.samples().length, 0);
        assertTrue(ReconstructionBendRecovery.detect(step, notes, true).isEmpty());
    }

    private static ReconstructionStages.Note fragment(String id, double start, double end, int pitch) {
        return new ReconstructionStages.Note(id, 0, start, end, pitch, 96, "midi", 1);
    }

    @Test void keepsVibratoAroundATiedSlideDeeperThanFourteenSemitones() throws IOException {
        var bend = new ReconstructionBends.Bend(ReconstructionBends.Kind.DOWN, 6 / 60.0, 1, List.of(
                new ReconstructionBends.Point(0, 0), new ReconstructionBends.Point(6 / 60.0, 0),
                new ReconstructionBends.Point(27 / 60.0, -2300),
                new ReconstructionBends.Point(FRAMES / 60.0, -2300)));
        var vibrato = new ReconstructionVoicing.Vibrato(1, 1, 5, 4);
        var fit = ReconstructionBendEncoding.fit(note().withBend(bend), 0, FRAMES, 0, VOICE, vibrato);
        assertNotNull(fit);
        assertEquals(ReconstructionBendEncoding.Mode.E7, fit.mode());
        assertEquals(PITCH - 23, fit.notes().getLast().pitch());
        var modulation = fit.commands().stream().filter(c -> c.command() == NativeCommand.MODULATION
                || c.command() == NativeCommand.MODULATION_OFF).toList();
        assertEquals(List.of(NativeCommand.MODULATION, NativeCommand.MODULATION_OFF, NativeCommand.MODULATION),
                modulation.stream().map(CommandEvent::command).toList());
        assertEquals(0, modulation.getFirst().tick());
        assertTrue(modulation.get(1).tick() >= 6 && modulation.get(1).tick() <= 8);
        assertTrue(modulation.getLast().tick() >= 26);
        assertEquals(vibrato, fit.endingVibrato());
        assertTrue(roundTrip(fit, bend) < 90);
    }

    @Test void stagedVibratoRendersOneAttackAndTwoDepths() throws IOException {
        var fit = ReconstructionBendEncoding.envelope(PITCH, 0, 90, List.of(
                new ReconstructionEditing.VibratoSegment(0, 0, 0),
                new ReconstructionEditing.VibratoSegment(24, 5, 18),
                new ReconstructionEditing.VibratoSegment(50, 5, 60)));
        var keyOns = new java.util.ArrayList<Integer>();
        var sequence = new Sequence("probe", "Vibrato", "FM", 90, VOICE.id(), 100,
                fit.notes(), fit.commands(), "RESET");
        var project = new StudioProject(4, "Vibrato", "S3K", 30, 0, List.of(VOICE),
                List.of(sequence), List.of(new Clip("probe", sequence.id(), "FM1", 0, 90)), TargetGame.S3K, null);
        int[] frame = {0};
        TargetPlayback.prepare(project).render(90, S3kRenderer.ChannelMask.NONE, pcm -> frame[0]++,
                new ChipWriteObserver() {
                    @Override public void onYm2612Write(int port, int register, int value) {
                        if (port == 0 && register == 0x28 && value == 0xF0) keyOns.add(frame[0]);
                    }
                    @Override public void onPsgWrite(int value) {}
                });
        assertEquals(List.of(0), keyOns);
        int[] frequency = ReconstructionBendEncoding.frequencies(fit, VOICE, 90);
        assertEquals(1, Arrays.stream(frequency, 0, 24).distinct().count());
        assertNotEquals(frequency[23], frequency[24]);
        assertTrue(spread(frequency, 24, 50) > 10);
        assertTrue(spread(frequency, 50, 90) > 2 * spread(frequency, 24, 50));
    }

    private static int spread(int[] frequencies, int start, int end) {
        var stats = Arrays.stream(frequencies, start, end).summaryStatistics();
        return stats.getMax() - stats.getMin();
    }

    @Test void modulationTraceUsesTheClassicDriversNativeTiming() throws IOException {
        var fit = new ReconstructionBendEncoding.Fit(ReconstructionBendEncoding.Mode.F0,
                List.of(new NoteEvent("note", 0, FRAMES, PITCH)),
                List.of(new CommandEvent("vibrato", 0, NativeCommand.MODULATION, List.of(1, 2, 7, 8))), 0);
        var sonic1 = ReconstructionBendEncoding.frequencies(fit, VOICE, FRAMES, TargetProfile.of(TargetGame.S1));
        var sonic2 = ReconstructionBendEncoding.frequencies(fit, VOICE, FRAMES, TargetProfile.of(TargetGame.S2));
        var sonic3 = ReconstructionBendEncoding.frequencies(fit, VOICE, FRAMES, TargetProfile.of(TargetGame.S3K));
        assertTrue(Arrays.stream(sonic1).distinct().count() > 1);
        assertTrue(Arrays.stream(sonic2).distinct().count() > 1);
        assertFalse(Arrays.equals(sonic1, sonic2));
        assertFalse(Arrays.equals(sonic1, sonic3));
        assertFalse(Arrays.equals(sonic2, sonic3));
    }

    private static double roundTrip(ReconstructionBendEncoding.Fit fit, ReconstructionBends.Bend bend)
            throws IOException {
        var audio = render(fit.notes(), fit.commands());
        int frameSize = S3kRenderer.STEREO_FRAMES_PER_PRESENTATION;
        var fft = new LeadEffectMatcher.Spectrum();
        var window = new double[frameSize * 3 / 4];
        for (int i = 0; i < window.length; i++) window[i] = .5 - .5 * Math.cos(Math.TAU * i / (window.length - 1));
        double squared = 0;
        for (int frame = 0; frame < FRAMES; frame++) {
            fft.transform(audio.samples(), frame * frameSize + (frameSize - window.length) / 2, window);
            double binHz = audio.sampleRate() / (double) fft.real.length;
            double expected = bend.cents((frame + .5) / 60.0);
            double targetHz = ReconstructionLeadAudio.hz(PITCH) * Math.pow(2, expected / 1200);
            int lowest = (int) Math.floor(.77 * targetHz / binHz);
            int highest = (int) Math.ceil(1.30 * targetHz / binHz);
            int best = lowest;
            for (int bin = lowest + 1; bin <= highest; bin++)
                if (fft.power(bin) > fft.power(best)) best = bin;
            assertTrue(best > lowest && best < highest, "No resolved fundamental in " + fit.mode());
            double a = Math.log(fft.power(best - 1)), b = Math.log(fft.power(best)), c = Math.log(fft.power(best + 1));
            double hz = (best + .5 * (a - c) / (a - 2 * b + c)) * binHz;
            squared += Math.pow(1200 * Math.log(hz / targetHz) / Math.log(2), 2);
        }
        return Math.sqrt(squared / FRAMES);
    }

    private static ReconstructionStages.Note note() {
        return new ReconstructionStages.Note("n", 0, 0, FRAMES / 60.0, PITCH, 96, "midi", 1);
    }

    private static ReferenceAudio fixture(DoubleUnaryOperator cents) {
        int rate = 24_000, samplesPerUpdate = 40;
        var chip = new FastYm2612Chip(new FastYm2612Dsp());
        chip.setOutputSampleRate(rate);
        chip.reset();
        chip.write(0, 0xb0, 7);
        chip.write(0, 0xb4, 0xc0);
        for (int slot = 0; slot < 4; slot++) {
            int offset = slot * 4;
            chip.write(0, 0x30 + offset, slot == 1 ? 2 : 1);
            chip.write(0, 0x40 + offset, slot == 0 ? 8 : slot == 1 ? 20 : 127);
            chip.write(0, 0x50 + offset, 31);
            chip.write(0, 0x80 + offset, 15);
        }
        int[] left = new int[samplesPerUpdate], right = new int[samplesPerUpdate];
        float[] mono = new float[FRAMES * rate / 60];
        for (int sample = 0; sample < mono.length; sample += samplesPerUpdate) {
            double pitch = PITCH + cents.applyAsDouble(sample * 60.0 / rate) / 100;
            int block = (int) (pitch / 12) - 1;
            double hz = 440 * Math.pow(2, (pitch - 69) / 12);
            int fnum = (int) Math.round(hz * 144 * Math.scalb(1, 21 - block) / 7_670_454);
            chip.write(0, 0xa4, (block << 3) | (fnum >> 8));
            chip.write(0, 0xa0, fnum & 255);
            if (sample == 0) chip.write(0, 0x28, 0xf0);
            Arrays.fill(left, 0);
            Arrays.fill(right, 0);
            chip.renderStereo(left, right);
            for (int i = 0; i < left.length; i++) mono[sample + i] = left[i] / 32768f;
        }
        return new ReferenceAudio(mono, rate);
    }

    private static ReferenceAudio render(List<NoteEvent> notes, List<CommandEvent> commands) throws IOException {
        var sequence = new Sequence("clip", "Chip fixture", "FM", FRAMES, VOICE.id(), 118, notes, commands, "RESET");
        var project = new StudioProject(4, "Bend fixture", "S3K", 30, 0, List.of(VOICE), List.of(sequence),
                List.of(new Clip("clip", sequence.id(), "FM1", 0, FRAMES)), TargetGame.S3K, null);
        var mono = new float[FRAMES * S3kRenderer.STEREO_FRAMES_PER_PRESENTATION];
        var position = new int[1];
        var attacks = new int[1];
        var trace = new ChipWriteObserver() {
            @Override public void onYm2612Write(int port, int register, int value) {
                if (port == 0 && register == 0x28 && (value & 0xf0) != 0) attacks[0]++;
            }

            @Override public void onPsgWrite(int value) {}
        };
        S3kRenderer.render(ProjectCompiler.compileWithAssets(project), FRAMES, pcm -> {
            for (int i = 0; i < pcm.length; i += 2) mono[position[0]++] = (pcm[i] + pcm[i + 1]) / 65536f;
        }, trace);
        assertEquals(1, attacks[0], "A bend must not retrigger the note");
        return new ReferenceAudio(mono, S3kRenderer.SAMPLE_RATE);
    }
}
