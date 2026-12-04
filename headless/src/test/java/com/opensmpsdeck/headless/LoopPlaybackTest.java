package com.opensmpsdeck.headless;

import com.opensmpsdeck.project.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LoopPlaybackTest {
    private static final int START = 48, END = 144;
    @TempDir Path folder;

    private static Sequence lead(Voice voice) {
        return new Sequence("lead", "Lead", "FM", 24, voice.id(), 110,
                List.of(new NoteEvent("a", 0, 10, 69), new NoteEvent("b", 12, 10, 72)),
                List.of(new CommandEvent("detune", 4, NativeCommand.DETUNE, List.of(3))), "RESET");
    }

    private static Sequence hat() {
        return new Sequence("hat", "Hat", "PSG", 8, null, 100,
                List.of(new NoteEvent("hit", 0, 2, 117)),
                List.of(new CommandEvent("noise", 0, NativeCommand.PSG_NOISE, List.of(0xE7))), "RESET");
    }

    private static Sequence drum() {
        return new Sequence("drum", "Drum", "DAC", 16, null, 127, List.of(), List.of(), "RESET", null, null,
                List.of(new SampleTrigger("kick", 0, "kick")));
    }

    private static StudioProject project(List<Clip> clips) {
        var voice = DemoProject.create().voices().getFirst();
        var sample = DacSample.of("kick", "Kick", 12, new byte[]{(byte) 128, (byte) 230, (byte) 180, 85, 118, (byte) 128});
        return new StudioProject(4, "Loop", "S3K", 8, 48, List.of(voice), List.of(lead(voice), hat(), drum()),
                clips, List.of(), List.of(sample), TargetGame.S3K, null);
    }

    private static List<Clip> song(int offset, int length, String suffix) {
        return List.of(new Clip("lead" + suffix, "lead", "FM1", offset, length),
                new Clip("hat" + suffix, "hat", "PSG3", offset, length),
                new Clip("drum" + suffix, "drum", "DAC", offset, length));
    }

    @Test void loopPlaysLikeTheLoopedSectionWrittenOutAgain() throws Exception {
        // Everything after END is cut; the jump returns to START.
        var looped = project(song(0, 200, "")).withLoop(new LoopPoints(START, END));
        var unrolled = new ArrayList<Clip>(song(0, END, ""));
        unrolled.addAll(song(END, END - START, "-again"));
        var reference = project(unrolled);
        // Frames well into the second pass, short of the reference's end.
        int frames = (int) Math.ceil((2 * END - START - 8) * 256.0 / (256 - 48));
        Path a = folder.resolve("looped.wav"), b = folder.resolve("unrolled.wav");
        WaveFile.render(ProjectCompiler.compileWithAssets(looped), a, frames);
        WaveFile.render(ProjectCompiler.compileWithAssets(reference), b, frames);
        assertArrayEquals(Files.readAllBytes(b), Files.readAllBytes(a));
    }

    @Test void everyTrackEndsWithAJumpIntoItself() {
        var looped = project(song(0, 200, "")).withLoop(new LoopPoints(START + 6, END));
        byte[] bank = ProjectCompiler.compile(looped, ProjectCompiler.Encoding.LINEAR);
        int fm = bank[2], psg = bank[3];
        var starts = new ArrayList<Integer>();
        starts.add(word(bank, 6));
        for (int i = 1; i < fm; i++) starts.add(word(bank, 6 + 4 * i));
        for (int i = 0; i < psg; i++) starts.add(word(bank, 6 + 4 * fm + 6 * i));
        for (int track = 0; track < starts.size(); track++) {
            int start = starts.get(track);
            int end = track + 1 < starts.size() ? starts.get(track + 1) : word(bank, 0);
            assertEquals(SmpsCoordFlags.JUMP, bank[end - 3] & 0xFF, "track " + track + " should end with F6");
            int target = word(bank, end - 2);
            assertTrue(target >= start && target < end - 3, "track " + track + " jumps outside itself");
        }
    }

    @Test void loopRoundTripsThroughTheProjectFormat() {
        var looped = project(song(0, 200, "")).withLoop(new LoopPoints(START, END));
        var read = ProjectFormat.read(ProjectFormat.write(looped));
        assertEquals(new LoopPoints(START, END), read.loop());
        assertNull(ProjectFormat.read(ProjectFormat.write(project(song(0, 200, "")))).loop());
        assertThrows(IllegalArgumentException.class, () -> ProjectFormat.read(ProjectFormat.write(looped)
                .replace("\"endTick\": 144", "\"endTick\": 10")));
    }

    @Test void renderTimingStopsAtTheLoopEnd() {
        var plain = project(song(0, 200, ""));
        assertTrue(ProjectRenderTiming.presentationCount(plain.withLoop(new LoopPoints(START, END)))
                < ProjectRenderTiming.presentationCount(plain));
    }

    private static int word(byte[] bank, int at) {
        // S3K stores Z80 pointers little-endian.
        return (bank[at] & 0xFF) | (bank[at + 1] & 0xFF) << 8;
    }

    @Test void firstPassOnlyNotesPlayOnceThenTheLoopReturnsWithoutThem() throws Exception {
        // Loop the whole song; the lead's opening attack plays on the first pass only.
        var mute = new LoopPoints(0, END, List.of(new LoopPoints.Mute("FM1", 0, 10)));
        var looped = project(song(0, END, "")).withLoop(mute);
        // Reference: the song, then the song again without that attack.
        var voice = DemoProject.create().voices().getFirst();
        var quiet = new Sequence("lead-quiet", "Lead", "FM", 24, voice.id(), 110,
                List.of(new NoteEvent("b", 12, 10, 72)),
                List.of(new CommandEvent("detune", 4, NativeCommand.DETUNE, List.of(3))), "RESET");
        var base = project(List.of());
        var sequences = new ArrayList<>(base.sequences()); sequences.add(quiet);
        var clips = new ArrayList<Clip>(song(0, END, ""));
        clips.add(new Clip("lead-quiet", "lead-quiet", "FM1", END, 24));
        clips.add(new Clip("lead-again", "lead", "FM1", END + 24, END - 24));
        clips.add(new Clip("hat-again", "hat", "PSG3", END, END));
        clips.add(new Clip("drum-again", "drum", "DAC", END, END));
        var reference = new StudioProject(4, "Loop", "S3K", 8, 48, base.voices(), sequences, clips, List.of(),
                base.samples(), TargetGame.S3K, null);
        int frames = (int) Math.ceil((2 * END - 8) * 256.0 / (256 - 48));
        Path a = folder.resolve("entry.wav"), b = folder.resolve("entry-unrolled.wav");
        WaveFile.render(ProjectCompiler.compileWithAssets(looped), a, frames);
        WaveFile.render(ProjectCompiler.compileWithAssets(reference), b, frames);
        assertArrayEquals(Files.readAllBytes(b), Files.readAllBytes(a));
        var read = ProjectFormat.read(ProjectFormat.write(looped));
        assertEquals(mute, read.loop());
    }
}
