package com.opensmpsdeck.headless;

import com.opensmpsdeck.project.TargetGame;
import com.opensmpsdeck.project.TargetProfile;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

import static com.opensmpsdeck.headless.S3kRenderer.SAMPLE_RATE;
import static com.opensmpsdeck.headless.S3kRenderer.PRESENTATIONS_PER_SECOND;

/** Compare raw FM patches at the pitches and gate lengths of several isolated reference notes. */
final class CataloguePhraseMatcher {
    private static final int FFT = 16384;
    private static final int HARMONICS = 12;

    record Note(int midi, double start, double duration) {
        int samples() { return (int) Math.round(duration * SAMPLE_RATE); }
    }
    record Sound(double rmsDb, double attackDb, double endDb, double harmonicShare, List<Double> harmonicsDb) {}
    record Candidate(String variantId, String assetId, String name, boolean stock, double distance, List<Sound> sounds) {}
    record Assignment(String variantId, String assetId, String name, boolean stock, double distance, double otherDistance) {}
    record TwoVoices(double distance, double improvement, List<Assignment> assignments) {}
    record Report(int formatVersion, String target, int volume, List<Note> notes, List<Sound> reference,
                  int compared, List<Candidate> matches, TwoVoices twoVoices) {}

    private final LeadEffectMatcher.Spectrum fft = new LeadEffectMatcher.Spectrum(FFT);

    private CataloguePhraseMatcher() {}

    static List<Note> parse(String input, TargetGame target) {
        var notes = new ArrayList<Note>();
        var range = TargetProfile.of(target).fm();
        for (var item : (input == null ? "" : input).split(",", -1)) {
            var parts = item.strip().split("[@+]", -1);
            Note note;
            try {
                if (parts.length != 3 || item.indexOf('@') <= 0 || item.indexOf('+') < item.indexOf('@'))
                    throw new NumberFormatException();
                note = new Note(Integer.parseInt(parts[0]), Double.parseDouble(parts[1]), Double.parseDouble(parts[2]));
            } catch (NumberFormatException invalid) {
                throw new IllegalArgumentException("Expected --notes MIDI@START+DURATION,... in seconds");
            }
            if (!range.contains(note.midi()) || !Double.isFinite(note.start()) || note.start() < 0
                    || !(note.duration() >= .05 && note.duration() <= 1.5))
                throw new IllegalArgumentException("Expected MIDI " + range.low() + "–" + range.high()
                        + ", nonnegative start and 0.05–1.5 seconds per note");
            if (notes.size() == 8) throw new IllegalArgumentException("Choose up to 8 isolated notes");
            notes.add(note);
        }
        return List.copyOf(notes);
    }

    static Report match(InstrumentCatalogue catalogue, Path wav, TargetGame target, String input,
                        String role, String source, int volume, int limit) throws IOException {
        if (volume < 0 || volume > 127) throw new IllegalArgumentException("Expected --volume 0–127");
        var query = new InstrumentCatalogue.Query(null, InstrumentCatalogue.Kind.FM_VOICE,
                target.rulebook().id(), role, source, null, 0, limit);
        var notes = parse(input, target);
        var matcher = new CataloguePhraseMatcher();
        var reference = new ArrayList<Sound>();
        var lengths = new HashMap<Integer, Integer>();
        for (Note note : notes) {
            // Validate the range at the original sample rate before resampling.
            var clip = ReferenceAudio.read(wav, note.start(), note.duration());
            var pcm = new float[note.samples()];
            for (int i = 0; i < pcm.length; i++) {
                double pos = (double) i * clip.sampleRate() / SAMPLE_RATE;
                int lo = Math.min((int) pos, clip.samples().length - 1);
                int hi = Math.min(lo + 1, clip.samples().length - 1);
                pcm[i] = (float) (clip.samples()[lo] + (pos - lo) * (clip.samples()[hi] - clip.samples()[lo]));
            }
            Sound sound = matcher.measure(pcm, note);
            if (sound.rmsDb() <= -90) throw new IllegalArgumentException("Silent reference note at " + note.start());
            reference.add(sound);
            lengths.merge(note.midi(), (int) Math.ceil(note.duration() * PRESENTATIONS_PER_SECOND), Math::max);
        }
        var seen = new HashSet<String>();
        if (target.s3kRules()) seen.addAll(CatalogueMatcher.inferredAzureLakeSlots(catalogue));
        var candidates = new ArrayList<Candidate>();
        for (var row : catalogue.matching(query)) {
            if (!seen.add(row.asset().id())) continue;
            var probes = new HashMap<Integer, float[]>();
            for (var entry : lengths.entrySet()) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("FM matching cancelled");
                int frames = entry.getValue();
                var project = CataloguePlayback.leveledProbe(catalogue, row.variant().id(), entry.getKey(),
                        frames + 1, target, volume);
                var pcm = new float[frames * S3kRenderer.STEREO_FRAMES_PER_PRESENTATION];
                int[] cursor = {0};
                TargetPlayback.prepare(project).render(frames, samples -> {
                    for (int i = 0; i < samples.length; i += 2)
                        pcm[cursor[0]++] = (samples[i] + samples[i + 1]) / 65536f;
                });
                probes.put(entry.getKey(), pcm);
            }
            var sounds = notes.stream().map(note -> matcher.measure(probes.get(note.midi()), note)).toList();
            double loss = 0;
            for (int i = 0; i < notes.size(); i++) loss += distance(reference.get(i), sounds.get(i));
            candidates.add(new Candidate(row.variant().id(), row.asset().id(), row.variant().name(),
                    catalogue.origin(row.asset(), target) != null, loss / notes.size(), sounds));
        }
        candidates.sort(Comparator.comparingDouble(Candidate::distance).thenComparing(Candidate::variantId));
        return new Report(1, target.id(), volume, notes, reference, candidates.size(),
                candidates.stream().limit(limit).toList(), comparePair(reference, candidates));
    }

    // A good compromise across the whole phrase can hide both sides of a call and response.
    // Keep the best patch for each subset of the notes, then test complementary subsets.
    // At most eight notes means only 255 nonempty subsets, regardless of catalogue size.
    private static TwoVoices comparePair(List<Sound> reference, List<Candidate> candidates) {
        int count = reference.size();
        if (count < 2 || candidates.size() < 2) return null;
        int all = (1 << count) - 1;
        var winner = new Candidate[all + 1];
        var best = new double[all + 1];
        var costs = new double[count];
        var sums = new double[all + 1];
        for (var candidate : candidates) {
            for (int i = 0; i < count; i++) costs[i] = distance(reference.get(i), candidate.sounds().get(i));
            for (int mask = 1; mask <= all; mask++) {
                sums[mask] = sums[mask & (mask - 1)] + costs[Integer.numberOfTrailingZeros(mask)];
                if (winner[mask] == null || sums[mask] < best[mask]) {
                    winner[mask] = candidate;
                    best[mask] = sums[mask];
                }
            }
        }
        int split = 0;
        double minimum = best[all];
        // Keep the first note in the first group so each partition is visited once.
        for (int mask = 1; mask < all; mask += 2) {
            double loss = best[mask] + best[all ^ mask];
            if (loss < minimum - 1e-9) {
                minimum = loss;
                split = mask;
            }
        }
        if (split == 0) return null;
        var result = new ArrayList<Assignment>();
        for (int i = 0; i < count; i++) {
            int group = (split & (1 << i)) != 0 ? split : all ^ split;
            var selected = winner[group];
            var other = winner[all ^ group];
            result.add(new Assignment(selected.variantId(), selected.assetId(), selected.name(), selected.stock(),
                    distance(reference.get(i), selected.sounds().get(i)),
                    distance(reference.get(i), other.sounds().get(i))));
        }
        return new TwoVoices(minimum / count, (best[all] - minimum) / count, List.copyOf(result));
    }

    // Average harmonic power across overlapping windows. Bound each band by its
    // neighbours and tolerate small tuning and vibrato differences.
    private Sound measure(float[] pcm, Note note) {
        int count = note.samples(), size = Math.min(count, SAMPLE_RATE / 5);
        // Remove DC before windowing. A shared chip probe may also be used
        // for a different gate at the same pitch, so never alter its samples.
        double sum = 0;
        for (int i = 0; i < count; i++) sum += pcm[i];
        var centered = new float[count];
        for (int i = 0; i < count; i++) centered[i] = (float) (pcm[i] - sum / count);
        double fundamental = ReconstructionLeadAudio.hz(note.midi());
        int bands = Math.min(HARMONICS, (int) (12000 / fundamental));
        double width = Math.min(.4 * fundamental, 1.5 * SAMPLE_RATE / size);
        double[] window = new double[size];
        for (int i = 0; i < size; i++) window[i] = .5 - .5 * Math.cos(Math.TAU * i / (size - 1));
        double[] powers = new double[bands];
        double total = 0;
        int steps = (int) Math.ceil((count - size) * 2.0 / size);
        for (int w = 0; w <= steps; w++) {
            int start = w * (count - size) / Math.max(1, steps);
            fft.transform(centered, start, window);
            for (int bin = 1; bin <= FFT / 4; bin++) {
                double hz = (double) bin * SAMPLE_RATE / FFT;
                if (hz < fundamental * .5) continue;
                double power = fft.power(bin);
                total += power;
                int h = (int) Math.round(hz / fundamental);
                if (h >= 1 && h <= bands && Math.abs(hz - h * fundamental)
                        <= Math.min(.4 * fundamental, Math.max(width, .02 * h * fundamental)))
                    powers[h - 1] += power;
            }
        }
        double harmonic = java.util.Arrays.stream(powers).sum();
        var levels = new ArrayList<Double>();
        for (double power : powers) levels.add(db(power / Math.max(1e-12, harmonic)));
        int edge = Math.min(count / 3, SAMPLE_RATE / 20);
        double level = level(pcm, 0, count);
        return new Sound(level, level(pcm, 0, edge) - level, level(pcm, count - edge, count) - level,
                harmonic / Math.max(1e-12, total), levels);
    }

    private static double level(float[] pcm, int from, int to) {
        double sum = 0, squares = 0;
        for (int i = from; i < to; i++) {
            sum += pcm[i];
            squares += (double) pcm[i] * pcm[i];
        }
        double mean = sum / (to - from);
        return db(squares / (to - from) - mean * mean);
    }

    private static double db(double power) { return 10 * Math.log10(Math.max(1e-12, power)); }

    private static double distance(Sound a, Sound b) {
        if (b.rmsDb() <= -90) return 100;
        double loss = 0;
        for (int h = 0; h < a.harmonicsDb().size(); h++) {
            // Suppress differences below the separation noise floor.
            double diff = Math.max(-36, a.harmonicsDb().get(h)) - Math.max(-36, b.harmonicsDb().get(h));
            loss += diff * diff;
        }
        return Math.sqrt(loss / a.harmonicsDb().size()) + 10 * Math.abs(a.harmonicShare() - b.harmonicShare())
                + .4 * Math.min(40, Math.abs(a.attackDb() - b.attackDb()))
                + .5 * Math.min(40, Math.abs(a.endDb() - b.endDb()));
    }
}
