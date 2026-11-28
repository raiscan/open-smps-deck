package com.opensmpsdeck.headless;

import com.opensmpsdeck.project.ProjectFiles;
import com.opensmpsdeck.project.ProjectCompiler;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ProjectExportTest {
    @TempDir Path scratch;

    @Test void pcmMatchesDirectRenderAndVgmParsesWithDac() throws Exception {
        var project = ProjectFiles.load(Path.of("../examples/dac-percussion.smps.json")).project();
        int frames = ProjectRenderTiming.presentationCount(project);
        var wav = scratch.resolve("direct.wav");
        var exported = scratch.resolve("export.wav");
        WaveFile.render(ProjectCompiler.compileWithAssets(project), wav, frames);
        ProjectExport.write(project, null, exported, new ProjectExport.Options(ProjectExport.Format.WAV,
                null, null, null, null, false, false), (done, total, message) -> {});
        assertEquals(-1, Files.mismatch(wav, exported));
        var vgm = scratch.resolve("export.vgm");
        ProjectExport.write(project, null, vgm, new ProjectExport.Options(ProjectExport.Format.VGM,
                null, null, null, null, false, false), (done, total, message) -> {});
        int[] dacWrites = {0};
        var parsed = VgmFile.read(vgm, (at, command, register, value) -> {
            if (command == 0x52 && register == 0x2a) dacWrites[0]++;
        });
        assertTrue(dacWrites[0] > 100);
        assertEquals(project.name(), parsed.title());
    }

    @Test void cliAudioExportMastersByDefaultAndOffMatchesRawRender() throws Exception {
        var source = Path.of("../examples/lantern-walk.smps.json");
        var master = scratch.resolve("default.wav");
        var raw = scratch.resolve("off.wav");
        var direct = scratch.resolve("render.wav");
        var output = new java.io.ByteArrayOutputStream();
        try (var out = new java.io.PrintStream(output)) {
            assertEquals(0, Main.run(new String[]{"export", source.toString(), master.toString(),
                    "--format", "wav", "--end", "1", "--json"}, out, out), output.toString());
            var report = com.google.gson.JsonParser.parseString(output.toString()).getAsJsonObject()
                    .getAsJsonObject("loudness").getAsJsonObject("mix");
            assertTrue(report.get("gainDb").getAsDouble() > 0);
            assertTrue(report.get("outputDbtp").getAsDouble() <= -1);
            assertEquals(0, Main.run(new String[]{"export", source.toString(), raw.toString(),
                    "--format", "wav", "--end", "1", "--loudness", "off"}, out, out), output.toString());
            assertEquals(0, Main.run(new String[]{"render-project", source.toString(), direct.toString(),
                    "--frames", "60"}, out, out), output.toString());
        }
        assertEquals(-1, Files.mismatch(direct, raw));
        assertNotEquals(-1, Files.mismatch(direct, master));
    }

    @Test void masteringRemovesRestingBiasAndLimitsTransientWithoutChangingLength() throws Exception {
        var mastered = scratch.resolve("mastered.wav");
        int presentations = 120;
        var report = ExportLoudness.STREAMING.writeWave(mastered, raw -> WaveFile.write(raw, presentations, sink -> {
            var pcm = new short[S3kRenderer.STEREO_FRAMES_PER_PRESENTATION * 2];
            int frame = 0;
            for (int presentation = 0; presentation < presentations; presentation++) {
                for (int at = 0; at < pcm.length; at += 2, frame++) {
                    int signal = frame == 48000 ? 23000 : frame < 24000 || frame >= 72000 ? 0
                            : (int) (250 * Math.sin(2 * Math.PI * 440 * frame / 48000));
                    pcm[at] = (short) (signal + 1000);
                    pcm[at + 1] = (short) (signal - 2000);
                }
                sink.accept(pcm);
            }
        }));
        assertTrue(report.gainDb() > 10);
        assertTrue(report.maxLimiterReductionDb() > 3);
        assertTrue(report.outputDbtp() <= -1);
        try (var audio = javax.sound.sampled.AudioSystem.getAudioInputStream(mastered.toFile())) {
            assertEquals(96000, audio.getFrameLength());
            audio.skipNBytes(9600 * 4);
            var resting = audio.readNBytes(400);
            for (byte sample : resting) assertEquals(0, sample);
        }
    }

    @Test void detachedWorkSurvivesRunRerunAndReviewWithoutPermission() throws Exception {
        var source = ProjectFiles.load(Path.of("../examples/lantern-walk.smps.json")).project();
        var file = scratch.resolve(ReconstructionReview.ARRANGEMENT);
        var edited = source.withDetachedFromReconstruction(true).withSettings("Hand edit", source.ticksPerBeat(), source.tempo());
        var saved = ProjectFiles.save(file, edited, null);
        var revision = ReconstructionReview.revision(scratch);
        var args = new String[]{"--from", "assemble", scratch.toString()};
        assertThrows(java.io.IOException.class,
                () -> ReconstructionStages.run("run", args, System.out, System.err));
        assertThrows(java.io.IOException.class,
                () -> ReconstructionStages.rerun(scratch, scratch, java.util.List.of(), false, false, System.out, System.err));
        assertThrows(java.io.IOException.class,
                () -> ReconstructionReview.apply(scratch, revision, revision.entries(), (done, total, message) -> {}));
        assertThrows(ReconstructionReview.Changed.class,
                () -> ReconstructionReview.apply(scratch, revision, revision.entries(), "different-revision",
                        (done, total, message) -> {}));
        assertEquals(saved, ProjectFiles.load(file));
    }

    @Test void stemsZipHasIndependentNoiseAndDacOutputs() throws Exception {
        var source = Path.of("../examples/dac-percussion.smps.json");
        var zip = scratch.resolve("stems.zip");
        ProjectExport.write(ProjectFiles.load(source).project(), null, zip,
                new ProjectExport.Options(ProjectExport.Format.WAV, 0.0, 0.1, 0.05, null, true, true),
                (done, total, message) -> {});
        try (var data = new ZipFile(zip.toFile())) {
            assertEquals(10, data.size());
            assertNotNull(data.getEntry("Noise.wav"));
            assertNotNull(data.getEntry("DAC.wav"));
            assertEquals(44 + 4800 * 4, data.getEntry("DAC.wav").getSize());
        }
    }
}
