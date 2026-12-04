package com.opensmpsdeck.headless;

import com.opensmpsdeck.project.CompiledProject;
import com.opensmpsdeck.project.DacSample;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.IntStream;

import static com.opensmpsdeck.headless.JukeboxScore.*;
import static org.junit.jupiter.api.Assertions.*;

class JukeboxScoreTest {
    @Test void staffPlacesLinesEightPixelsApartAndFoldsOutOfRangeNotes() {
        // E4 sits on the treble staff's bottom line, which the front end draws at row 72.
        assertEquals(72 - 4, staffY(64));
        assertEquals(76, staffY(60));      // middle C, one step below
        assertEquals(staffY(60), staffY(61));
        assertTrue(sharp(61));
        assertFalse(sharp(60));
        assertEquals(staffY(96 - 12), staffY(96));   // C7 folds down an octave
        assertEquals(staffY(24 + 12), staffY(24));   // C1 folds up an octave
        for (int pitch = 0; pitch < 128; pitch++) {
            int y = staffY(pitch);
            assertTrue(y >= 0 && y + 8 <= LANE_HIGH, "pitch " + pitch + " at " + y);
        }
    }

    @Test void speedIsAWholeNumberThatSpreadsTheShortGaps() {
        assertEquals(2, speed(onsets(6.84)));     // 16ths at about 131 BPM: 13.7 px apart
        assertEquals(3, speed(onsets(5)));
        assertEquals(4, speed(onsets(2)));         // capped
        assertEquals(1, speed(onsets(24)));
        assertEquals(2, speed(List.of()));
        // A few fast flams don't speed up a song whose common gap is wide.
        var flams = new java.util.ArrayList<>(onsets(12));
        flams.addAll(List.of(new Event(1, 0, 0, 0, 0, DAC), new Event(25, 0, 0, 0, 0, DAC)));
        assertEquals(1, speed(flams));
    }

    private static List<Event> onsets(double gap) {
        return IntStream.range(0, 40).mapToObj(i -> new Event((int) Math.round(i * gap), 0, 0, 0, 0, DAC)).toList();
    }

    @Test void drumsUseNamesThenStockFamilies() {
        assertEquals(ICON_KICK, drumIcon("Big Kick", 0x81));
        assertEquals(ICON_SNARE, drumIcon("clap 2", 0x81));
        assertEquals(ICON_CYMBAL, drumIcon("Open Hat", 0x81));
        assertEquals(ICON_TOM, drumIcon("Test hit", 0x86));
        assertEquals(ICON_KICK, drumIcon(null, 0x86));
        assertEquals(ICON_SNARE, drumIcon(null, 0x81));
        assertEquals(LANE_LOW, drumY(ICON_KICK));
        assertEquals(LANE_HIGH, drumY(ICON_NOISE));
    }

    @Test void recordsADacHitAndWritesTheFrontEndLayout() throws Exception {
        var sample = DacSample.of("hit", "Test hit", 5, HexFormat.of().parseHex("8080808090a0b0c0"));
        // A DAC track that plays the song's own sample on note 0x81 for 4 ticks.
        byte[] song = HexFormat.of().parseHex("0000010001000a0000008104f2");
        var score = of(new CompiledProject(song, List.of(), List.of(sample)));
        var hits = score.events().stream().filter(event -> event.channel() == DAC).toList();
        assertEquals(1, hits.size());
        assertEquals(new Event(hits.getFirst().frame(), 0, LANE_MID, ICON_TOM, 0, DAC), hits.getFirst());

        byte[] bytes = score.bytes();
        var buffer = ByteBuffer.wrap(bytes);
        assertEquals(HEADER + EVENT * score.events().size(), bytes.length);
        assertEquals(score.speed(), buffer.getShort(0));
        assertTrue(score.speed() >= MIN_SPEED && score.speed() <= MAX_SPEED);
        assertEquals(0, buffer.getShort(2));
        assertEquals(score.events().size(), buffer.getShort(4));
        assertEquals(score.frames(), buffer.getShort(6));
        assertEquals(LANE_MID, bytes[HEADER + 4] & 0xFF);
        assertEquals(ICON_TOM, bytes[HEADER + 5]);
        assertEquals(DAC, bytes[HEADER + 7]);
    }

    @Test void duplicateTitlesGainTheirNearestDistinctFolder() {
        var sources = List.of(Path.of("/data/ouse/agents/neon/work/a.smps.json"),
                Path.of("/data/ouse/agents/opus/work/a.smps.json"), Path.of("/data/sky/a.smps.json"));
        assertEquals(List.of("ouse - neon", "ouse - opus", "sky"),
                Jukebox.titles(sources, List.of("ouse", "ouse", "sky")));
    }
}
