package com.opensmpsdeck.headless;

import com.opensmpsdeck.project.Clip;
import com.opensmpsdeck.project.CommandEvent;
import com.opensmpsdeck.project.DacSample;
import com.opensmpsdeck.project.NativeCommand;
import com.opensmpsdeck.project.NoteEvent;
import com.opensmpsdeck.project.SampleTrigger;
import com.opensmpsdeck.project.Sequence;
import com.opensmpsdeck.project.StudioProject;
import com.opensmpsdeck.project.TargetGame;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReconstructionLoudnessTest {
    @Test
    void appliesOneGainToNativePsgAndDacLevels() {
        var psg = new Sequence("psg", "PSG", "PSG", 60, null, 80, List.of());
        var sample = DacSample.of("sample", "Drum", 10, new byte[]{68, (byte) 188});
        var project = project(psg, sample);
        var gained = ReconstructionLoudness.adjust(project, 2);
        assertEquals(88, gained.sequences().getFirst().volume());
        assertArrayEquals(new byte[]{52, (byte) 204}, gained.samples().getFirst().pcm());
        assertEquals(project.voices(), gained.voices());
        assertEquals(gained.samples().getFirst().id(), gained.sequences().getLast().triggers().getFirst().sampleId());
    }

    @Test
    void rejectsWholeGainWhenAnySampleWouldClip() {
        var psg = new Sequence("psg", "PSG", "PSG", 60, null, 80, List.of());
        var sample = DacSample.of("sample", "Drum", 10, new byte[]{0, (byte) 255});
        assertNull(ReconstructionLoudness.adjust(project(psg, sample), 2));
    }

    @Test
    void rejectsAWholeGainThatWouldChangeAScopedDacGainRatio() {
        var psg = new Sequence("psg", "PSG", "PSG", 60, null, 80, List.of());
        var sample = DacSample.of("sample-gain-0x1.0p2", "Drum", 10, new byte[]{68, (byte) 188});
        assertNull(ReconstructionLoudness.adjust(project(psg, sample), 2));
    }

    @Test
    void fitsAQuietToneAndKeepsItsScopedVolumeDifference() throws Exception {
        var automation = new CommandEvent("level", 30, NativeCommand.VOLUME, List.of(48));
        var psg = new Sequence("psg", "PSG", "PSG", 90, null, 56,
                List.of(new NoteEvent("a", 0, 30, 69), new NoteEvent("b", 30, 55, 72)),
                List.of(automation), "RESET");
        var project = new StudioProject(4, "Probe", "S3K", 30, 0, List.of(), List.of(psg),
                List.of(new Clip("clip", psg.id(), "PSG1", 0, 90)), List.of(), TargetGame.S3K, null);
        var fit = ReconstructionLoudness.fit(project, TargetPlayback.prepare(project), 90);
        assertTrue(fit.report().gainDb() > 0, () -> fit.report().toString());
        assertTrue(fit.report().after().lufs() > fit.report().before().lufs());
        assertTrue(fit.report().after().truePeakDbtp() < -1);
        var adjusted = fit.project().sequences().getFirst();
        assertEquals(8, adjusted.volume() - adjusted.commands().getFirst().arguments().getFirst());
        assertEquals(psg.notes(), adjusted.notes());
        assertEquals(project.clips(), fit.project().clips());
    }

    @Test
    void truePeakMeterDetectsIntersampleOvershoot() {
        var peak = new ReconstructionLoudness.TruePeak();
        for (int i = 0; i < 256; i++) {
            double sample = i % 4 < 2 ? .8 : -.8;
            peak.add(sample, sample);
        }
        assertTrue(peak.finish() > 1);
    }

    private static StudioProject project(Sequence sequence, DacSample sample) {
        var dac = new Sequence("dac", "DAC", "DAC", 60, null, 127, List.of(), List.of(),
                "RESET", null, null, List.of(new SampleTrigger("hit", 0, sample.id())));
        return new StudioProject(4, "test", "S3K", 24, 0, List.of(),
                List.of(sequence, dac), List.of(), List.of(), List.of(sample), TargetGame.S3K, null);
    }
}
