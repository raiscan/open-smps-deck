package com.opensmpsdeck.studio;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/** Pure-logic checks for canvas grid/contour math and studio.css contracts. */
final class CanvasPolishTest {
    @Test void barLabelStepPreventsCollisionsWhenZoomedOut() {
        assertEquals(1, TimelineView.barLabelStep(120));
        assertEquals(1, TimelineView.barLabelStep(34));
        assertEquals(2, TimelineView.barLabelStep(24));
        assertEquals(4, TimelineView.barLabelStep(12));
        assertEquals(8, TimelineView.barLabelStep(5));
        assertEquals(1, TimelineView.barLabelStep(0));
    }

    @Test void notePreviewMapsMonotonicallyWithoutOctaveWrap() {
        double top = 20, bottom = 38;
        double lowC = TimelineView.notePreviewY(48, 48, 84, top, bottom);
        double midC = TimelineView.notePreviewY(60, 48, 84, top, bottom);
        double highC = TimelineView.notePreviewY(72, 48, 84, top, bottom);
        double topC = TimelineView.notePreviewY(84, 48, 84, top, bottom);
        assertEquals(bottom, lowC, 0.01);
        assertEquals(top, topC, 0.01);
        assertTrue(lowC > midC && midC > highC && highC > topC,
                "Higher pitches must map closer to top without modulo-24 wrap");

        // Single-pitch sequence stays centered vertically rather than pinned to an edge.
        double single = TimelineView.notePreviewY(60, 60, 60, top, bottom);
        assertEquals((top + bottom) / 2.0, single, 0.01);
    }

    @Test void pianoKeyClassificationMatchesChromaticOctave() {
        boolean[] expected = {false, true, false, true, false, false, true, false, true, false, true, false};
        for (int octave = 0; octave < 10; octave++) {
            for (int pc = 0; pc < 12; pc++) {
                assertEquals(expected[pc], PianoRollView.isBlackKey(octave * 12 + pc),
                        "pitch " + (octave * 12 + pc));
            }
        }
        assertTrue(PianoRollView.isBlackKey(-11));
        assertFalse(PianoRollView.isBlackKey(-12));
    }

    @Test void beatLabelStepAvoidsOverlap() {
        assertEquals(1, PianoRollView.beatLabelStep(100));
        assertEquals(1, PianoRollView.beatLabelStep(28));
        assertEquals(2, PianoRollView.beatLabelStep(18));
        assertEquals(4, PianoRollView.beatLabelStep(10));
        assertEquals(1, PianoRollView.beatLabelStep(0));
    }

    @Test void studioCssPreservesCoreContractsAndFixesUnstyledControls() throws IOException {
        try (var stream = Objects.requireNonNull(StudioWindow.class.getResourceAsStream("studio.css"))) {
            String css = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(css.contains("-fx-font-size: 14px;"), "Base 14px readable font size preserved");
            assertTrue(css.contains(".compact .topbar"), "Compact mode selectors preserved");
            assertTrue(css.contains(".table-view"), "Generic TableView styling covers Native bank and import tables");
            assertTrue(css.contains(".combo-box > .list-cell"), "ComboBox button cell clears selected pill fill");
            assertTrue(css.contains(".toggle-button:selected"), "ToggleButton selected state styled");
            assertTrue(css.contains(".text-field:focused"), "TextField keyboard focus ring styled");
            assertTrue(css.contains(".dialog-pane"), "Dialog chrome styled coherently");
        }
    }
}
