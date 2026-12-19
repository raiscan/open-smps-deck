package com.opensmpsdeck.headless;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.sound.midi.MidiEvent;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.Sequence;
import javax.sound.midi.ShortMessage;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ReconstructionRepeatsTest {
    @TempDir Path directory;

    private static void cli(String... args) throws Exception {
        var log = new ByteArrayOutputStream();
        try (var out = new PrintStream(log)) {
            assertEquals(0, Main.run(args, out, out), log::toString);
        }
    }

    // The quieter performance lost its A4 in transcription. The bass is loud
    // throughout that attack. The second missing note really is a rest.
    private Path phrase(boolean complete) throws Exception {
        var work = directory.resolve("work");
        var midi = directory.resolve("part.mid");
        var catalogue = directory.resolve("index.json");
        var wave = directory.resolve("part.wav");
        ReconstructionEditsTest.writeAudio(catalogue, directory.resolve("unused.wav"), true);
        var sequence = new Sequence(Sequence.PPQ, 480);
        var track = sequence.createTrack();
        int[] notes = {60, 62, 69, 65, 67, 64, 62, 60};
        for (int i = 0; i < 16; i++) {
            if (!complete && (i == 10 || i == 13)) continue;
            int pitch = notes[i % 8];
            track.add(new MidiEvent(new ShortMessage(ShortMessage.NOTE_ON, 0, pitch, i < 8 ? 100 : 58), i * 240L));
            track.add(new MidiEvent(new ShortMessage(ShortMessage.NOTE_OFF, 0, pitch, 0), i * 240L + 192));
        }
        MidiSystem.write(sequence, 0, midi.toFile());
        WaveFile.write(wave, 240, sink -> {
            var samples = new short[S3kRenderer.STEREO_FRAMES_PER_PRESENTATION * 2];
            int sample = 0;
            for (int frame = 0; frame < 240; frame++) {
                for (int j = 0; j < samples.length; j += 2) {
                    double t = sample++ / (double) S3kRenderer.SAMPLE_RATE;
                    int i = (int) (t * 4);
                    double gain = i == 10 ? 80 : i == 13 ? 0 : 13000;
                    double value = t - i * .25 < .20
                            ? gain * Math.sin(Math.TAU * EvidenceSpectrum.hz(notes[i % 8]) * t) : 0;
                    if (t >= 2.30 && t < 2.75) value += 16500 * Math.sin(Math.TAU * 165 * t);
                    samples[j] = samples[j + 1] = (short) value;
                }
                sink.accept(samples);
            }
        });
        cli("reconstruct", "run", midi.toString(), wave.toString(), catalogue.toString(), work.toString(),
                "--tempo", "120", "--steady-tempo", "80", "--no-note-recovery", "--stem", "0=" + wave);
        return work;
    }

    private static JsonObject review(Path work, boolean save) throws Exception {
        return ReconstructionRepeats.review(work, 0, 1, "b1", "b2", 12, save);
    }

    private static JsonObject gap(JsonObject result, int index) {
        return result.getAsJsonArray("gaps").get(index).getAsJsonObject();
    }

    @Test void distinguishesQuietNoteFromRestAndReplaysAnAcceptedSourceTimeProposal() throws Exception {
        var work = phrase(false);
        var before = Files.readAllBytes(work.resolve("score.json"));
        var render = Files.readAllBytes(work.resolve("render.wav"));
        var report = review(work, false);
        assertEquals(1, report.get("eligible").getAsInt(), report::toString);
        assertEquals(0, report.get("proposed").getAsInt());
        var row = gap(report, 0);
        assertEquals(2.5, row.get("sourceStart").getAsDouble(), 1e-6);
        assertEquals(3.75, row.get("projectStart").getAsDouble(), 1e-6);
        var audio = row.getAsJsonObject("audio");
        assertEquals("supported", audio.get("status").getAsString(), report::toString);
        assertTrue(audio.get("donorDb").getAsDouble() - audio.get("targetDb").getAsDouble() > 40);
        assertEquals("silent-stem", gap(report, 1).get("blockedReason").getAsString());
        assertFalse(gap(report, 1).has("proposal"));
        assertFalse(Files.exists(work.resolve("edits.json")));
        var saved = review(work, true);
        assertEquals(1, saved.get("proposed").getAsInt());
        assertEquals(1, saved.get("comparedPairs").getAsInt());
        assertEquals(1, saved.get("strongPairs").getAsInt());
        assertEquals(0, saved.get("allAttacksMatched").getAsInt());
        assertEquals(6, saved.getAsJsonObject("bestMatch").get("matched").getAsInt());
        assertEquals("applied", gap(saved, 0).getAsJsonArray("outcomes").get(0).getAsJsonObject()
                .get("status").getAsString());
        assertArrayEquals(before, Files.readAllBytes(work.resolve("score.json")));
        assertArrayEquals(render, Files.readAllBytes(work.resolve("render.wav")));
        var proposal = ReconstructionProposals.results(work).getFirst();
        assertEquals(row.getAsJsonObject("proposal"), proposal.edit());
        assertEquals("applied", proposal.outcomes().getFirst().status());
        assertEquals(0, review(work, true).get("proposed").getAsInt());
        ReconstructionEditCommand.proposals(work, "accept", proposal.id(), null);
        assertThrows(IllegalArgumentException.class, () -> review(work, true));
        cli("reconstruct", "run", "--from", "transcribe", work.toString());
        var score = ReconstructionStages.readScore(work.resolve("score.json"));
        var note = score.notes().stream().filter(n -> n.id().equals("edit-" + proposal.id())).findFirst().orElseThrow();
        assertEquals(69, note.pitch());
        assertEquals(2.5, note.start(), 1e-6);
        assertEquals(2.7, note.end(), 1e-6);
        assertEquals(0, review(work, true).get("proposed").getAsInt());
    }

    @Test void deletedAttacksStayOutEvenIfTheyAreAudible() throws Exception {
        var work = phrase(true);
        var delete = JsonParser.parseString("""
                {"id":"space","reason":"Leave space","op":"deleteNote","noteId":"n-0-2500000-69"}
                """);
        ReconstructionEditCommand.run(work, "add", delete, null, false, null);
        cli("reconstruct", "run", "--from", "transcribe", work.toString());
        var result = review(work, true);
        assertEquals(0, result.get("proposed").getAsInt(), result::toString);
        assertEquals("edited-out", gap(result, 0).get("blockedReason").getAsString());
    }

    @Test void decisionTracksTheDestinationWhenTheProposalHasBeenRejected() throws Exception {
        var work = phrase(false);
        String id = gap(review(work, true), 0).getAsJsonObject("proposal").get("id").getAsString();
        ReconstructionEditCommand.proposals(work, "reject", id, null);
        var after = ReconstructionRepeats.review(work, 0, 1, null, null, 12, true);
        assertEquals(0, after.get("proposed").getAsInt(), after::toString);
        assertEquals("already-reviewed", gap(after, 0).get("blockedReason").getAsString());
        assertEquals(1, ReconstructionEdits.read(work).intents().size());
    }

    @Test void replacementStemsAreCheckedAgainstTheManifestAndTheExpectedCoverage() throws Exception {
        var work = phrase(false);
        var stem = directory.resolve("part.wav");
        byte[] bytes = Files.readAllBytes(stem);
        bytes[bytes.length - 1] ^= 1;
        Files.write(stem, bytes);
        var changed = review(work, true);
        assertEquals("changed-stem", gap(changed, 0).get("blockedReason").getAsString());
        assertEquals(0, changed.get("proposed").getAsInt());
        Files.delete(work.resolve(ReconstructionManifest.FILE));
        Files.delete(stem);
        WaveFile.write(stem, 120, sink -> {
            for (int i = 0; i < 120; i++) sink.accept(new short[S3kRenderer.STEREO_FRAMES_PER_PRESENTATION * 2]);
        });
        var shortFile = review(work, true);
        assertEquals("incomplete-stem", gap(shortFile, 0).get("blockedReason").getAsString());
        assertEquals(0, shortFile.get("proposed").getAsInt());
        assertFalse(Files.exists(work.resolve("edits.json")));
    }

    @Test void anUnresolvedPreviewIsVisibleIfTheSourceMidiMoved() throws Exception {
        var work = phrase(false);
        Files.move(directory.resolve("part.mid"), directory.resolve("moved.mid"));
        var result = review(work, true);
        assertEquals(1, result.get("proposed").getAsInt());
        assertEquals("unresolved", gap(result, 0).getAsJsonArray("outcomes").get(0).getAsJsonObject()
                .get("status").getAsString());
        assertTrue(ReconstructionRepeats.text(result).contains("unresolved"));
    }

    @Test void staleOrMissingInputsCannotPublishProposals() throws Exception {
        var work = phrase(false);
        var stem = directory.resolve("part.wav");
        var guard = ReconstructionLiveEvidence.unchanged(stem, work.resolve("structure.json"));
        var batch = new JsonArray();
        batch.add(gap(review(work, false), 0).get("proposal"));
        Files.move(stem, directory.resolve("moved.wav"));
        assertThrows(ReconstructionReview.Changed.class, () -> ReconstructionEditCommand.proposeChecked(work, batch, guard));
        var after = review(work, true);
        assertEquals("missing", after.get("stem").getAsString());
        assertEquals("missing-stem", gap(after, 0).get("blockedReason").getAsString());
        assertEquals(0, after.get("proposed").getAsInt());
        assertFalse(Files.exists(work.resolve("edits.json")));
    }
}
