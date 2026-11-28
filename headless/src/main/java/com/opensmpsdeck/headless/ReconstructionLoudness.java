package com.opensmpsdeck.headless;

import com.google.gson.JsonObject;
import com.openggf.audio.synth.ChipWriteObserver;
import com.opensmpsdeck.project.AssetOrigin;
import com.opensmpsdeck.project.CommandEvent;
import com.opensmpsdeck.project.DacSample;
import com.opensmpsdeck.project.NativeCommand;
import com.opensmpsdeck.project.ProjectCompiler;
import com.opensmpsdeck.project.SampleTrigger;
import com.opensmpsdeck.project.Sequence;
import com.opensmpsdeck.project.StudioProject;
import com.opensmpsdeck.project.TargetProfile;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Pattern;

import static com.opensmpsdeck.headless.S3kRenderer.ChannelMask.NONE;
import static com.opensmpsdeck.headless.S3kRenderer.STEREO_FRAMES_PER_PRESENTATION;

/** Fits a common native gain after balance, edits and layout have been resolved. */
final class ReconstructionLoudness {
    static final String ENABLED = "opensmpsdeck.reconstruction.loudness";
    private static final double TARGET_LUFS = -23;
    private static final double CEILING_DBTP = -1;
    private static final double CEILING = Math.pow(10, CEILING_DBTP / 20);
    private static final double DAC_GAIN_LIMIT = 4;
    private static final double MAX_GAIN_DB = 20 * Math.log10(DAC_GAIN_LIMIT);
    private static final double MIN_IMPROVEMENT_DB = .25;
    private static final double MAX_WINDOW_GAIN_DRIFT = Math.pow(10, 1.5 / 20);
    private static final Pattern DAC_GAIN = Pattern.compile("-gain-(0x[01]\\.[0-9a-f]+p-?[0-9]+)$");

    record Measurement(Double lufs, Double truePeakDbtp, Double samplePeakDbfs) {
        double peak() { return truePeakDbtp == null ? 0 : Math.pow(10, truePeakDbtp / 20); }
    }
    record Report(double targetLufs, double ceilingDbtp, double gainDb, Measurement before, Measurement after,
                  Double shortfallDb, String status, String limitedBy) {}
    record Fit(StudioProject project, TargetPlayback playback, Report report) {}

    private ReconstructionLoudness() {}

    static double savedGain(JsonObject report) {
        return report.has("loudness") ? report.getAsJsonObject("loudness").get("gainDb").getAsDouble() : 0;
    }

    static Fit fit(StudioProject project, TargetPlayback baseline, int frames) throws IOException {
        if (!Boolean.parseBoolean(System.getProperty(ENABLED, "true")) || project.nativeProgram() != null)
            return new Fit(project, baseline, null);
        var before = measure(baseline, frames);
        if (before.lufs() == null)
            return retained(project, baseline, before, "no-measurable-audio");

        double wanted = TARGET_LUFS - before.lufs();
        double peakHeadroom = CEILING_DBTP - before.truePeakDbtp();
        double step = project.sequences().stream().anyMatch(s -> s.type().equals("PSG")) ? 2 : .75;
        // For a pre-existing peak above the ceiling, try enough attenuation even
        // if integrated loudness is already low.
        double requested = Math.min(wanted, peakHeadroom);
        if (Math.abs(requested) < MIN_IMPROVEMENT_DB && peakHeadroom >= 0)
            return retained(project, baseline, before, "within-tolerance");
        int direction = requested < 0 ? -1 : 1;
        double initial = Math.min(MAX_GAIN_DB, Math.abs(requested));
        int count = (int) Math.round(initial / step);
        if (peakHeadroom < 0)
            count = Math.max(count, (int) Math.ceil(-peakHeadroom / step) + 1);
        String reason = initial < Math.abs(requested) ? "search-gain-limit"
                : requested < wanted ? "true-peak-limit" : "native-quantization";
        for (int i = count; i > 0; i--) {
            cancelled();
            double db = direction * i * step;
            var changed = adjust(project, db);
            if (changed == null) {
                reason = "native-level-or-dac-limit";
                continue;
            }
            TargetPlayback candidate;
            try {
                candidate = TargetPlayback.prepare(changed);
            } catch (ProjectCompiler.BankLimitException limit) {
                reason = "bank-limit";
                continue;
            }
            var meter = new Meter();
            if (!compare(baseline, candidate, frames, db, meter)) {
                reason = "render-shape";
                continue;
            }
            var after = meter.finish();
            if (after.peak() > CEILING) {
                reason = "true-peak-limit";
                continue;
            }
            if (after.lufs() == null || (peakHeadroom >= 0
                    && Math.abs(TARGET_LUFS - after.lufs()) > Math.abs(wanted) - MIN_IMPROVEMENT_DB)) {
                reason = "native-quantization";
                continue;
            }
            String limit = Math.abs(TARGET_LUFS - after.lufs()) > MIN_IMPROVEMENT_DB ? reason : null;
            return new Fit(changed, candidate, report(db, before, after, "applied", limit));
        }
        return retained(project, baseline, before, reason);
    }

    static Fit retained(StudioProject project, TargetPlayback playback, Measurement before, String reason) {
        return new Fit(project, playback, report(0, before, before, reason, null));
    }

    private static Report report(double db, Measurement before, Measurement after, String status, String limit) {
        return new Report(TARGET_LUFS, CEILING_DBTP, db, before, after,
                after.lufs() == null ? null : Math.max(0, TARGET_LUFS - after.lufs()), status, limit);
    }

    /** Returns null when even one level cannot accept the proposed common gain. */
    static StudioProject adjust(StudioProject project, double db) {
        if (db == 0) return project;
        if (project.nativeProgram() != null) return null;
        double gain = Math.pow(10, db / 20);
        var profile = TargetProfile.of(project.target());
        var floors = new HashMap<String, Integer>();
        for (var voice : project.voices())
            floors.put(voice.id(), ReconstructionEcho.fmVolumeFloor(voice.bytes()::get, profile));

        var samples = new ArrayList<DacSample>();
        var sampleIds = new HashMap<String, String>();
        for (var sample : project.samples()) {
            // The classic driver's resident kit is fixed and cannot track this gain.
            if (!project.target().s3kRules() && ReconstructionDrums.isTargetStock(sample, project.target()))
                return null;
            var prior = DAC_GAIN.matcher(sample.id());
            double previousGain = prior.find() ? Double.parseDouble(prior.group(1)) : 1;
            if (previousGain * gain > DAC_GAIN_LIMIT) return null;
            var pcm = sample.pcm();
            for (byte value : pcm) {
                long scaled = Math.round((Byte.toUnsignedInt(value) - 128) * gain);
                if (scaled < -128 || scaled > 127) return null;
            }
            var origin = sample.origin();
            if (origin != null && origin.ref() != null) {
                var transforms = new ArrayList<AssetOrigin.Transform>();
                if (origin.transforms() != null) transforms.addAll(origin.transforms());
                transforms.add(new AssetOrigin.Transform("gain", Double.toHexString(gain), null, null, null));
                origin = new AssetOrigin(origin.type(), origin.ref(), transforms, null, null);
            }
            String id = sample.id() + "-master-" + Double.toHexString(gain);
            sampleIds.put(sample.id(), id);
            samples.add(DacSample.of(id, sample.name(), sample.rate(), DacSample.applyGain(pcm, gain)).withOrigin(origin));
        }

        var sequences = new ArrayList<Sequence>();
        for (var sequence : project.sequences()) {
            if (sequence.type().equals("DAC")) {
                var triggers = sequence.triggers().stream().map(trigger ->
                        new SampleTrigger(trigger.id(), trigger.tick(), sampleIds.get(trigger.sampleId()))).toList();
                sequences.add(new Sequence(sequence.id(), sequence.name(), sequence.type(), sequence.lengthTicks(),
                        null, sequence.volume(), sequence.notes(), sequence.commands(), sequence.repeatState(),
                        null, null, triggers));
                continue;
            }
            boolean psg = sequence.type().equals("PSG");
            int levelShift = (int) Math.round(db / (psg ? 2 : .75));
            int floor = psg ? 0 : floors.getOrDefault(sequence.voiceId(), 0);
            for (var event : sequence.commands()) {
                if (event.command() == NativeCommand.FM_VOICE)
                    floor = Math.max(floor, floors.getOrDefault(event.assetId(), 0));
            }
            int volume = volume(sequence.volume(), psg, levelShift);
            if (volume < floor || volume > 127) return null;
            var commands = new ArrayList<CommandEvent>();
            for (var command : sequence.commands()) {
                switch (command.command()) {
                    case FM_VOLUME, PSG_VOLUME, FM_VOLUME_ENVELOPE -> { return null; }
                    case VOLUME -> {
                        int level = volume(command.arguments().getFirst() & 127, psg, levelShift);
                        if (level < floor || level > 127) return null;
                        commands.add(new CommandEvent(command.id(), command.tick(), command.command(), List.of(level)));
                    }
                    default -> commands.add(command);
                }
            }
            sequences.add(new Sequence(sequence.id(), sequence.name(), sequence.type(), sequence.lengthTicks(),
                    sequence.voiceId(), volume, sequence.notes(), commands, sequence.repeatState(),
                    sequence.psgEnvelopeId(), sequence.modulationEnvelopeId(), sequence.triggers()));
        }
        return new StudioProject(project.formatVersion(), project.name(), project.mode(), project.ticksPerBeat(),
                project.tempo(), project.voices(), sequences, project.clips(), project.envelopes(), samples,
                project.nativeProgram(), project.references(), project.notes(), project.arrangementVersion(),
                project.groupSequences(), project.groupPlacements(), project.detachedFromReconstruction(),
                project.derivedFrom(), project.target(), project.nativeTempo());
    }

    private static int volume(int raw, boolean psg, int steps) {
        return raw + steps * (psg ? 8 : 1);
    }

    private static Measurement measure(TargetPlayback playback, int frames) throws IOException {
        var meter = new Meter();
        playback.render(frames, pcm -> {
            cancelled();
            meter.add(pcm);
        });
        return meter.finish();
    }

    // A per-window check against the requested gain rejects changes such as FM
    // saturation and PSG envelope truncation even when the peak looks safe.
    // Compare the level-matched waveform, but also bound the fitted gain in
    // each window. Exclude DC here and measure peak on the actual PCM.
    private static boolean compare(TargetPlayback before, TargetPlayback after, int frames, double db, Meter meter)
            throws IOException {
        double gain = Math.pow(10, db / 20);
        var first = new short[2 * STEREO_FRAMES_PER_PRESENTATION];
        var second = new short[first.length];
        double totalEnergy = 0, totalError = 0;
        var shape = new ShapeWindow();
        int window = 0;
        try (var a = before.open(NONE, ChipWriteObserver.NONE); var b = after.open(NONE, ChipWriteObserver.NONE)) {
            for (int frame = 0; frame < frames; frame++) {
                cancelled();
                S3kRenderer.advance(a, first);
                S3kRenderer.advance(b, second);
                meter.add(second);
                for (int i = 0; i < first.length; i += 2) {
                    double left = first[i] * gain, right = first[i + 1] * gain;
                    shape.add(left, right, second[i], second[i + 1]);
                }
                if (++window == 6 || frame == frames - 1) {
                    var fit = shape.finish();
                    int samples = window * first.length;
                    if (fit.expected() > samples * 1024.0 && (fit.gain() < 1 / MAX_WINDOW_GAIN_DRIFT
                            || fit.gain() > MAX_WINDOW_GAIN_DRIFT)) return false;
                    // Ignore residuals below an RMS of eight signed PCM counts.
                    if (fit.error() > .0144 * fit.observed() + samples * 64.0) return false;
                    totalEnergy += fit.observed();
                    totalError += fit.error();
                    window = 0;
                }
            }
        }
        return totalError <= .0036 * totalEnergy + frames * first.length * 64.0;
    }

    private record WindowFit(double expected, double observed, double gain, double error) {}

    /** Fit one scalar to the stereo window after removing each side's resting pin level. */
    private static final class ShapeWindow {
        private double expectedSquares, observedSquares, dot;
        private double expectedLeft, expectedRight, observedLeft, observedRight;
        private int frames;

        void add(double left, double right, double actualLeft, double actualRight) {
            expectedSquares += left * left + right * right;
            observedSquares += actualLeft * actualLeft + actualRight * actualRight;
            dot += left * actualLeft + right * actualRight;
            expectedLeft += left;
            expectedRight += right;
            observedLeft += actualLeft;
            observedRight += actualRight;
            frames++;
        }

        WindowFit finish() {
            double expected = centered(expectedSquares, expectedLeft, expectedRight);
            double observed = centered(observedSquares, observedLeft, observedRight);
            double covariance = dot - (expectedLeft * observedLeft + expectedRight * observedRight) / frames;
            double gain = expected == 0 ? 0 : Math.max(0, covariance / expected);
            var fit = new WindowFit(expected, observed, gain, Math.max(0, observed - gain * gain * expected));
            expectedSquares = observedSquares = dot = 0;
            expectedLeft = expectedRight = observedLeft = observedRight = 0;
            frames = 0;
            return fit;
        }

        private double centered(double squares, double left, double right) {
            return Math.max(0, squares - (left * left + right * right) / frames);
        }
    }

    private static void cancelled() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Loudness fit cancelled");
    }

    private static Double db(double value, int scale) {
        return value > 0 ? scale * Math.log10(value) : null;
    }

    private static final class Meter {
        private final KWeightedLevel loudness = new KWeightedLevel();
        private final TruePeak peak = new TruePeak();
        private double samplePeak;

        void add(short[] pcm) {
            for (int i = 0; i < pcm.length; i += 2) {
                double left = pcm[i] / 32768.0, right = pcm[i + 1] / 32768.0;
                loudness.add(left, right);
                peak.add(left, right);
                samplePeak = Math.max(samplePeak, Math.max(Math.abs(left), Math.abs(right)));
            }
        }

        Measurement finish() {
            Double loudnessDb = db(loudness.power(), 10);
            return new Measurement(loudnessDb == null ? null : loudnessDb - .691,
                    db(peak.finish(), 20), db(samplePeak, 20));
        }
    }

    /** Four-times windowed-sinc peak estimate for the 48 kHz stereo render. */
    static final class TruePeak {
        private static final int TAPS = 16;
        private static final double[][] PHASES = phases();
        private final double[] left = new double[2 * TAPS];
        private final double[] right = new double[2 * TAPS];
        private int oldest;
        private double peak;

        void add(double l, double r) {
            left[oldest] = left[oldest + TAPS] = l;
            right[oldest] = right[oldest + TAPS] = r;
            oldest = (oldest + 1) % TAPS;
            peak = Math.max(peak, Math.max(Math.abs(l), Math.abs(r)));
            for (double[] phase : PHASES) {
                double a = 0, b = 0;
                for (int tap = 0; tap < TAPS; tap++) {
                    a += phase[tap] * left[oldest + tap];
                    b += phase[tap] * right[oldest + tap];
                }
                peak = Math.max(peak, Math.max(Math.abs(a), Math.abs(b)));
            }
        }

        double finish() {
            for (int i = 0; i < TAPS / 2; i++) add(0, 0);
            return peak;
        }

        private static double[][] phases() {
            var phases = new double[3][TAPS];
            for (int phase = 0; phase < phases.length; phase++) {
                double sum = 0;
                for (int tap = 0; tap < TAPS; tap++) {
                    double x = tap - (TAPS / 2 - 1) - (phase + 1) / 4.0;
                    double angle = Math.PI * x;
                    phases[phase][tap] = Math.sin(angle) / angle * (.5 + .5 * Math.cos(angle / (TAPS / 2)));
                    sum += phases[phase][tap];
                }
                for (int tap = 0; tap < TAPS; tap++) phases[phase][tap] /= sum;
            }
            return phases;
        }
    }
}
