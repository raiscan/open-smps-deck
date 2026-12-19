package com.opensmpsdeck.headless;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.opensmpsdeck.headless.ReconstructionStages.Nullable;

/**
 * Read-only evidence in source WAV seconds. Levels are early pitch peaks in dBFS.
 * Rise is the change from the target's own pre-attack level, floored at -100 dBFS.
 */
record RepeatEvidence(Status status, String reason, @Nullable Double donorDb,
                      @Nullable Double targetDb, @Nullable Double riseDb) {
    enum Status { supported, inconclusive, silent }

    private static final double BEFORE = .045;
    private static final double EARLIER = .110;

    private record Probe(Status status, String reason, Double level, Double rise) {}

    /** Resolve the saved register once, before checking this part's gaps. */
    static Part forPart(Path work, ReconstructionStages.Score score, int part, Path stem) throws IOException {
        var inputs = score.inputs();
        if (inputs == null || inputs.audioOnly() == null) return new Part(stem, 0, null);
        var imported = inputs.externalNotes() == null ? null : inputs.externalNotes().get(part);
        var metadata = imported == null ? Map.<String, String>of() : imported.provenance().metadata();
        if (ReconstructionVocalLead.isVocal(inputs, part)) {
            var arrangement = Objects.equals(inputs.leadPart(), part)
                    ? ReconstructionStages.arrangement(work.resolve("voicing.json")) : null;
            int shift = arrangement != null && arrangement.vocalRegisterShift() != null
                    ? arrangement.vocalRegisterShift() : Integer.parseInt(metadata.getOrDefault("vocalRegisterShift", "0"));
            return new Part(stem, shift, null);
        }
        String saved = metadata.get(ReconstructionMonophonicStem.KEY);
        if (saved != null) {
            var snapshot = ReconstructionMonophonicStem.JSON.fromJson(saved, ReconstructionMonophonicStem.Snapshot.class);
            ReconstructionArtifacts.require(snapshot != null && snapshot.rule() != null,
                    ReconstructionMonophonicStem.KEY, "missing saved register rule");
            var rule = snapshot.rule();
            return new Part(stem, rule.registerShift() == null ? 0 : rule.registerShift(), rule.span());
        }
        return new Part(stem, 0, null);
    }

    record Part(Path stem, int shift, @Nullable List<Double> span) {
        Part {
            ReconstructionArrangement.span(span);
            ReconstructionArtifacts.require(Math.abs((long) shift) <= 48, "registerShift", "expected -48 to 48 semitones");
        }

        RepeatEvidence inspect(int pitch, double donorStart, double donorEnd, double start, double end) throws IOException {
            int donorPitch = ReconstructionArrangement.covers(span, donorStart) ? pitch - shift : pitch;
            int targetPitch = ReconstructionArrangement.covers(span, start) ? pitch - shift : pitch;
            var donor = probe(stem, donorPitch, donorStart, donorEnd);
            var target = probe(stem, targetPitch, start, end);
            if (target.status == Status.supported && donorPitch != targetPitch)
                return new RepeatEvidence(Status.inconclusive, "different source registers",
                        donor.level, target.level, target.rise);
            if (target.status == Status.supported && donor.status != Status.supported)
                return new RepeatEvidence(Status.inconclusive, "unclear donor pitch attack",
                        donor.level, target.level, target.rise);
            return new RepeatEvidence(target.status, target.reason, donor.level, target.level, target.rise);
        }
    }

    static RepeatEvidence inspect(Path stem, int pitch, double donorStart, double donorEnd,
                                  double start, double end) throws IOException {
        return new Part(stem, 0, null).inspect(pitch, donorStart, donorEnd, start, end);
    }

    private static Probe probe(Path stem, int pitch, double start, double end) throws IOException {
        // Inspect at most the first 240 ms and the context needed by the centered Hann windows.
        double span = Math.min(end - start, .240);
        var audio = ReferenceAudio.evidenceRange(stem, start - EARLIER - EvidenceSpectrum.CONTEXT,
                start + span + EvidenceSpectrum.CONTEXT);
        if (start < 0 || start + span > audio.duration() + 1.0 / audio.rate() || span * audio.rate() < 1)
            return new Probe(Status.inconclusive, "insufficient stem coverage", null, null);
        // Neighboring notes can leak into centered windows even during a real rest.
        int from = (int) Math.round((start - audio.offset()) * audio.rate());
        int to = Math.min(audio.samples().length, from + (int) Math.round(span * audio.rate()));
        double peak = 0;
        for (int i = from; i < to; i++) peak = Math.max(peak, Math.abs(audio.samples()[i]));
        if (peak < 1e-5) return new Probe(Status.silent, "silent at the expected attack", null, null);
        if (pitch < 0 || pitch > 127 || span < .050 || EvidenceSpectrum.hz(pitch + 2) >= audio.rate() / 2.0)
            return new Probe(Status.inconclusive, "insufficient pitch resolution", null, null);

        // Center the expected pitch in the top analysis octave and include lower
        // fundamentals down to a sixth of its frequency.
        double[] times = {start - BEFORE, start + span * .38, start + span * .68, start - EARLIER, start - .015};
        int low = Math.max(0, pitch - 33), high = pitch + 7;
        var spectrum = EvidenceSpectrum.measure(audio, times, low, high, (high - low + 1) * 8, span, false);
        var early = spectrum.near(1, pitch, .45);
        var late = spectrum.near(2, pitch, .45);
        // Ignore leakage more than 60 dB below the local peak, even if it happens
        // to land at the right frequency. Brief hits and unstable noise also fail.
        if (early == null || late == null || Math.abs(early.pitch() - late.pitch()) > .35
                || early.strength() < 20 * Math.log10(peak) - 60 || late.strength() < early.strength() - 12
                || !distinct(spectrum, 1, early) || !distinct(spectrum, 2, late))
            return new Probe(Status.inconclusive, "no sustained peak at the expected pitch", null, null);

        // Compare this pitch with its own background. The donor can be much louder
        // and the local mix can be dominated by an unrelated instrument.
        double background = level(spectrum, 0, early.pitch());
        // A neighbouring key release can flood the first window with broadband
        // energy. Check a second baseline only if the first lacks a pitched
        // peak. A tone already present just before the beat is still a sustain.
        if (start >= EARLIER && spectrum.near(0, early.pitch(), .6) == null) {
            var prior = spectrum.near(4, early.pitch(), .45);
            boolean alreadySounding = prior != null && distinct(spectrum, 4, prior)
                    && prior.strength() >= early.strength() - 3;
            if (!alreadySounding) background = Math.min(background, level(spectrum, 3, early.pitch()));
        }
        double rise = early.strength() - background;
        double db = round(early.strength());
        if (rise < 6)
            return new Probe(Status.inconclusive, "no fresh attack at this pitch", db, round(rise));
        if (lowerAttack(spectrum, early, late))
            return new Probe(Status.inconclusive, "possible harmonic of a lower attack", db, round(rise));
        return new Probe(Status.supported, "pitch rises and persists at the expected attack", db, round(rise));
    }

    private static boolean distinct(EvidenceSpectrum.Spectrum spectrum, int column, EvidenceSpectrum.Peak peak) {
        // A narrow peak has shoulders below it on both sides, unlike broadband transients.
        return peak.strength() >= 6 + Math.max(level(spectrum, column, peak.pitch() - 1.5),
                level(spectrum, column, peak.pitch() + 1.5));
    }

    private static boolean lowerAttack(EvidenceSpectrum.Spectrum spectrum, EvidenceSpectrum.Peak early,
                                       EvidenceSpectrum.Peak late) {
        for (int harmonic = 2; harmonic <= 6; harmonic++) {
            double interval = EvidenceSpectrum.harmonicPitch(0, harmonic);
            double lower = early.pitch() - interval;
            double onset = level(spectrum, 1, lower);
            if (onset > early.strength() && onset >= level(spectrum, 0, lower) + 3
                    && level(spectrum, 2, late.pitch() - interval) > late.strength()) return true;
        }
        return false;
    }

    private static double level(EvidenceSpectrum.Spectrum spectrum, int column, double pitch) {
        var point = spectrum.at(column, pitch);
        return point == null ? -100 : Math.max(-100, point.strength());
    }

    private static double round(double db) { return Math.round(db * 10) / 10.0; }
}
