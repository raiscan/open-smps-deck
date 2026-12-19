package com.opensmpsdeck.studio;

import com.opensmpsdeck.project.Clip;
import com.opensmpsdeck.project.CommandEvent;
import com.opensmpsdeck.project.NativeCommand;
import com.opensmpsdeck.project.NoteEvent;
import com.opensmpsdeck.project.Sequence;
import com.opensmpsdeck.project.StudioProject;
import com.opensmpsdeck.project.Voice;
import javafx.application.Platform;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TableView;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** JavaFX surface checks for CanvasText, TimelineView, PianoRollView and studio.css. */
final class CanvasSurfaceUiTest {
    @BeforeAll static void toolkit() throws Exception {
        Assumptions.assumeTrue(Boolean.getBoolean("studio.ui.test"), "UI test requires an explicitly isolated display");
        var ready = new CountDownLatch(1);
        try {
            Platform.startup(() -> { Platform.setImplicitExit(false); ready.countDown(); });
        } catch (IllegalStateException alreadyStarted) {
            ready.countDown();
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
    }

    @Test void canvasTextMeasuresFitsAndCenters() throws Exception {
        fx(() -> {
            Font font = Font.font("System", 12.5);
            assertEquals(0, CanvasText.width(null, font));
            assertEquals(0, CanvasText.width("", font));
            assertEquals("", CanvasText.fit(null, font, 100));
            assertEquals("", CanvasText.fit("Melody", font, 0));
            assertEquals("Melody", CanvasText.fit("Melody", font, 200));
            String clipped = CanvasText.fit("Very long sequence title for timeline clip", font, 70);
            assertTrue(clipped.endsWith("…"));
            assertTrue(CanvasText.width(clipped, font) <= 70.01);
            double baseline = CanvasText.centeredBaseline(font, 22);
            assertTrue(baseline > 8 && baseline < 20, "Centered baseline should fall inside box height: " + baseline);
            return null;
        });
    }

    @Test void timelineMonitorSilencingCursorsAndFocusIndicator() throws Exception {
        var project = sampleProject();
        var timeline = fx(() -> {
            var view = new TimelineView();
            view.scale = 5;
            view.playhead = 0;
            view.setProject(project, "clip-fm");
            return view;
        });
        var stage = fx(() -> {
            var window = new Stage();
            window.setScene(new Scene(timeline.scroll, 760, 320));
            window.show();
            return window;
        });
        try {
            fx(() -> {
                timeline.flush();
                // Monitor silencing matches ReviewTransport.Lanes semantics
                assertFalse(timeline.laneSilenced("FM1"));
                assertFalse(timeline.laneSilenced("PSG1"));
                timeline.monitor.toggle("FM1", false); // Mute FM1
                assertTrue(timeline.laneSilenced("FM1"));
                assertFalse(timeline.laneSilenced("PSG1"));
                timeline.monitor.clear();
                timeline.monitor.toggle("PSG1", true); // Solo PSG1
                assertTrue(timeline.laneSilenced("FM1"));
                assertFalse(timeline.laneSilenced("PSG1"));
                timeline.monitor.clear();

                // Hover cursor feedback over interactive affordances
                assertEquals(Cursor.HAND, timeline.cursorAt(64, TimelineView.RULER + 20));
                assertEquals(Cursor.HAND, timeline.cursorAt(88, TimelineView.RULER + 20));
                assertEquals(Cursor.HAND, timeline.cursorAt(TimelineView.GUTTER + 40, 20));
                assertEquals(Cursor.OPEN_HAND, timeline.cursorAt(TimelineView.GUTTER + 20, TimelineView.RULER + 20));
                double resizeX = TimelineView.GUTTER + 96 * timeline.scale - 3;
                assertEquals(Cursor.E_RESIZE, timeline.cursorAt(resizeX, TimelineView.RULER + 20));

                // Keyboard focus paints the mint-teal top focus bar
                timeline.canvas.requestFocus();
                timeline.draw();
                timeline.flush();
                WritableImage snapshot = timeline.canvas.snapshot(null, null);
                Color topFocus = snapshot.getPixelReader().getColor(200, 1);
                assertTrue(topFocus.getGreen() > 0.75 && topFocus.getBlue() > 0.60,
                        "Expected focus accent bar on focused timeline canvas, got " + topFocus);
                return null;
            });
        } finally {
            fx(() -> { stage.close(); return null; });
        }
    }

    @Test void pianoRollKeyboardGutterActivePitchCursorsAndFocus() throws Exception {
        var seq = new Sequence("seq-1", "Lead", "FM", 48, "v1", 110,
                List.of(new NoteEvent("n1", 0, 12, 72), new NoteEvent("n2", 12, 12, 73)),
                List.of(new CommandEvent("c1", 6, NativeCommand.PAN, List.of(0xC0))), "RESET");
        var piano = fx(() -> {
            var view = new PianoRollView();
            view.scale = 9;
            view.setSequence(seq, "n2", 12);
            return view;
        });
        var stage = fx(() -> {
            var window = new Stage();
            window.setScene(new Scene(piano.scroll, 760, 320));
            window.show();
            return window;
        });
        try {
            fx(() -> {
                piano.flush();
                assertEquals(73, piano.activePitch());
                // Hover cursors over command marker, note body, and note resize edge
                assertEquals(Cursor.HAND, piano.cursorAt(PianoRollView.KEYBOARD + 6 * piano.scale, PianoRollView.HEADER + 3));
                double n1Y = PianoRollView.HEADER + (piano.topPitch - 72) * PianoRollView.NOTE_ROW + 5;
                assertEquals(Cursor.OPEN_HAND, piano.cursorAt(PianoRollView.KEYBOARD + 20, n1Y));
                assertEquals(Cursor.E_RESIZE, piano.cursorAt(PianoRollView.KEYBOARD + 12 * piano.scale - 3, n1Y));

                // Keyboard focus + visual contrast between white key, black key, and active key in gutter
                piano.canvas.requestFocus();
                piano.draw();
                piano.flush();
                WritableImage snapshot = piano.canvas.snapshot(null, null);
                var reader = snapshot.getPixelReader();
                Color topFocus = reader.getColor(200, 1);
                assertTrue(topFocus.getGreen() > 0.75 && topFocus.getBlue() > 0.60,
                        "Expected focus accent bar on focused piano roll, got " + topFocus);

                int c5Y = PianoRollView.HEADER + (piano.topPitch - 72) * PianoRollView.NOTE_ROW + 6;
                int cs5Y = PianoRollView.HEADER + (piano.topPitch - 73) * PianoRollView.NOTE_ROW + 6;
                int d5Y = PianoRollView.HEADER + (piano.topPitch - 74) * PianoRollView.NOTE_ROW + 6;
                int ds5Y = PianoRollView.HEADER + (piano.topPitch - 75) * PianoRollView.NOTE_ROW + 6;
                Color whiteKey = reader.getColor(12, d5Y);
                Color blackKey = reader.getColor(12, ds5Y);
                Color activeKeyPip = reader.getColor(1, cs5Y);
                Color cKey = reader.getColor(12, c5Y);
                assertTrue(whiteKey.getBrightness() > blackKey.getBrightness() + 0.08,
                        "White key must be clearly brighter than black key: " + whiteKey + " vs " + blackKey);
                assertTrue(cKey.getBrightness() >= whiteKey.getBrightness(),
                        "C key should be at least as prominent as regular white keys");
                assertTrue(activeKeyPip.getGreen() > 0.75,
                        "Active pitch key should show accent indicator: " + activeKeyPip);
                return null;
            });
        } finally {
            fx(() -> { stage.close(); return null; });
        }
    }

    @Test void studioCssStylesControlsWithoutComboBoxGreenPillOrLightTable() throws Exception {
        var stage = fx(() -> {
            var save = new Button("Save");
            var toggle = new ToggleButton("Lasso");
            toggle.setSelected(true);
            var combo = new ComboBox<String>();
            combo.getItems().addAll("FM1", "FM2");
            combo.setValue("FM1");
            var table = new TableView<String>();
            var box = new VBox(8, save, toggle, combo, table);
            var scene = new Scene(box, 420, 300);
            scene.getStylesheets().add(Objects.requireNonNull(StudioWindow.class.getResource("studio.css")).toExternalForm());
            var window = new Stage();
            window.setScene(scene);
            window.show();
            box.applyCss();
            box.layout();

            assertTrue(save.getFont().getSize() >= 14.0, "Standard button font must remain >= 14px");
            var buttonCell = combo.getButtonCell();
            if (buttonCell != null && buttonCell.getBackground() != null) {
                for (BackgroundFill fill : buttonCell.getBackground().getFills()) {
                    assertEquals(Color.TRANSPARENT, fill.getFill(),
                            "ComboBox button cell must stay transparent instead of inheriting selected list-cell fill");
                }
            }
            assertNotNull(table.getBackground());
            Color tableBg = (Color) table.getBackground().getFills().getFirst().getFill();
            assertTrue(tableBg.getBrightness() < 0.20, "Generic TableView background must stay dark: " + tableBg);
            return window;
        });
        fx(() -> { stage.close(); return null; });
    }

    private static StudioProject sampleProject() {
        var voice = new Voice("v1", "Lead", java.util.Collections.nCopies(25, 0));
        var fmSeq = new Sequence("seq-fm", "Melody", "FM", 48, "v1", 110,
                List.of(new NoteEvent("n1", 0, 12, 60), new NoteEvent("n2", 12, 12, 72)));
        var psgSeq = new Sequence("seq-psg", "Sparkle", "PSG", 48, null, 96,
                List.of(new NoteEvent("p1", 0, 12, 79)));
        return new StudioProject(1, "Polish test", "S3K", 12, 192, List.of(voice), List.of(fmSeq, psgSeq),
                List.of(new Clip("clip-fm", "seq-fm", "FM1", 0, 96),
                        new Clip("clip-psg", "seq-psg", "PSG1", 0, 48)),
                com.opensmpsdeck.project.TargetGame.S3K, null);
    }

    private static <T> T fx(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(10, TimeUnit.SECONDS);
    }
}
