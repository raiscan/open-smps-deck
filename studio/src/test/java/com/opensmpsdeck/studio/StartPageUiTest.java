package com.opensmpsdeck.studio;

import com.opensmpsdeck.headless.S3kRomImporter;
import com.opensmpsdeck.project.*;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import javax.imageio.ImageIO;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.prefs.Preferences;
import static org.junit.jupiter.api.Assertions.*;

/** The Start page in a real scene. Run under an isolated display with -Dstudio.ui.test=true. */
class StartPageUiTest {
    @TempDir Path folder;
    private Preferences preferences;
    private StudioExamples examples;
    private RecentProjects recent;
    private final List<Stage> stages = new ArrayList<>();
    private final List<StudioWindow> windows = new ArrayList<>();

    @BeforeAll static void toolkit() throws Exception {
        Assumptions.assumeTrue(Boolean.getBoolean("studio.ui.test"), "UI tests require an explicitly isolated display");
        var ready = new CountDownLatch(1);
        Runnable initialized = () -> {
            Platform.setImplicitExit(false);
            ready.countDown();
        };
        try {
            Platform.startup(initialized);
        } catch (IllegalStateException alreadyStarted) {
            Platform.runLater(initialized);
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
    }

    @BeforeEach void isolated() {
        examples = new StudioExamples(folder.resolve("data/examples"));
        preferences = Preferences.userRoot().node("opensmpsdeck-tests/start-" + UUID.randomUUID());
        recent = new RecentProjects(preferences);
    }

    @AfterEach void close() throws Exception {
        fx(() -> {
            for (var window : windows) window.close();
            for (var stage : stages) stage.close();
            for (var window : List.copyOf(Window.getWindows()))
                if (window.getScene() != null && window.getScene().getRoot() instanceof DialogPane) ((Stage) window).close();
            return null;
        });
        preferences.removeNode();
    }

    private StudioWindow open(Path project) throws Exception {
        return fx(() -> {
            var stage = new Stage();
            stages.add(stage);
            var window = new StudioWindow(stage, project, StudioTestAudio::line, examples, recent);
            windows.add(window);
            stage.show();
            layout(window);
            return window;
        });
    }

    @Test void aBareLaunchOpensOnTheStartPageWithoutWritingAnything() throws Exception {
        var window = open(null);
        fx(() -> {
            assertTrue(window.startShowing());
            assertNull(window.document());
            assertEquals(DeckNames.PRODUCT, ((Stage) window.scene().getWindow()).getTitle());
            assertEquals("Start", ((Label) window.scene().lookup("#start-title")).getText());
            assertTrue(selected(window.scene().lookup("#show-start")), "the Start button shows where you are");
            assertFalse(visible(window.scene().lookup("#start-back")));
            assertFalse(visible(window.scene().lookup("#export-project")), "project actions wait for a project");
            assertFalse(visible(window.scene().lookup("#save-project")));
            for (String global : List.of("import-s3k", "import-suno", "open-reconstruction", "rom-settings"))
                assertTrue(visible(window.scene().lookup("#" + global)), global);
            var page = window.startPage();
            assertEquals(StudioExamples.ALL.size(), page.exampleButtons().size());
            assertTrue(page.recentButtons().isEmpty());
            assertTrue(visible(window.scene().lookup("#start-recent-empty")));
            assertSame(button(window, "start-example-lantern-walk"), window.scene().getFocusOwner(),
                    "a first launch focuses Lantern walk");
            return null;
        });
        assertFalse(Files.exists(examples.folder()), "looking at the Start page creates no files");
    }

    @Test void previewSwitchesSongsAndStopsWithoutCreatingCopiesOrAddingRecentFiles() throws Exception {
        var window = open(null);
        for (var example : StudioExamples.ALL) {
            fx(() -> {
                var preview = button(window, "start-preview-" + example.stem());
                assertEquals("Play original " + example.name(), preview.getAccessibleText());
                preview.fire();
                assertEquals("Stop preview of " + example.name(), preview.getAccessibleText());
                assertNull(window.document());
                return null;
            });
            await(() -> ((Label) window.scene().lookup(".status")).getText()
                    .equals("Playing " + example.name() + " · bundled original"));
        }
        fx(() -> {
            var preview = button(window, "start-preview-" + StudioExamples.ALL.getLast().stem());
            preview.fire();
            assertFalse(window.playing());
            assertTrue(preview.getAccessibleText().startsWith("Play original "));
            assertTrue(window.startShowing());
            return null;
        });
        assertFalse(Files.exists(examples.folder()));
        assertTrue(recent.entries().isEmpty());
    }

    @Test void leavingAPreviewRestoresTheUnsavedProjectWithoutMovingItsPlayhead() throws Exception {
        var window = open(examples.openCopy(StudioExamples.recommended()));
        fx(() -> {
            window.document().edit(ProjectEdits.moveClip(window.document().project(), "clip-a1", "FM2", 0));
            var edited = window.document().project();
            window.transport().seconds = 5;
            button(window, "show-start").fire();
            button(window, "start-preview-lantern-walk").fire();
            assertTrue(window.playing());
            button(window, "start-back").fire();
            assertFalse(window.playing());
            assertFalse(window.startShowing());
            assertTrue(window.document().dirty());
            assertEquals(edited, window.document().project());
            assertEquals(5, window.transport().seconds);
            return null;
        });
    }

    @Test void anExampleOpensAsACopyAndTheOriginalStaysAsItIs() throws Exception {
        var window = open(null);
        var lantern = StudioExamples.recommended();
        String bundled = StudioExamples.original(lantern);
        fx(() -> {
            button(window, "start-example-lantern-walk").fire();
            assertFalse(window.startShowing());
            assertEquals(examples.copy(lantern), window.document().path());
            assertEquals("Lantern walk — " + DeckNames.PRODUCT, ((Stage) window.scene().getWindow()).getTitle());
            assertTrue(statusText(window).contains("bundled example stays as it is"), statusText(window));
            assertTrue(visible(window.scene().lookup("#export-project")));
            assertFalse(selected(window.scene().lookup("#show-start")));
            snapshot(window, "project-lantern-walk");
            return null;
        });
        assertEquals(bundled, StudioExamples.original(lantern));
        assertEquals(StudioExamples.originalProject(lantern), ProjectFiles.load(examples.copy(lantern)).project());
        assertEquals(examples.copy(lantern), recent.entries().getFirst().path());

        // Edit and save the copy, then come back: the copy is marked and a fresh one is offered.
        fx(() -> {
            window.document().edit(ProjectEdits.moveClip(window.document().project(), "clip-a1", "FM2", 0));
            ((Button) window.scene().lookup("#save-project")).fire();
            assertFalse(window.document().dirty());
            button(window, "show-start").fire();
            layout(window);
            assertTrue(window.startShowing());
            assertTrue(visible(window.scene().lookup("#start-back")));
            assertEquals("Back to Lantern walk", ((Button) window.scene().lookup("#start-back")).getText());
            assertTrue(texts(button(window, "start-example-lantern-walk")).contains("Open now"));
            button(window, "start-fresh-lantern-walk").fire();
            assertEquals(examples.folder().resolve("lantern-walk-2.smps.json"), window.document().path());
            assertEquals("clip-a1", window.document().project().clips().getFirst().id());
            assertEquals("FM1", window.document().project().clips().getFirst().lane());
            return null;
        });
        assertEquals("FM2", ProjectFiles.load(examples.copy(lantern)).project().clips().getFirst().lane(),
                "the edited copy is kept");
        fx(() -> {
            button(window, "show-start").fire();
            layout(window);
            assertTrue(texts(button(window, "start-example-lantern-walk")).contains("Your copy · edited"));
            return null;
        });
    }

    @Test void openingANewSongOnAShortScreenReturnsToTheFirstBar() throws Exception {
        var window = open(examples.openCopy(StudioExamples.recommended()));
        fx(() -> { window.scene().getWindow().setHeight(720); return null; });
        await(() -> window.scene().lookup("#compact-editor-tabs") != null);
        fx(() -> {
            window.timeline.scroll.setHvalue(1);
            window.timeline.scroll.setVvalue(1);
            window.showAssets();
            var editors = (TabPane) window.scene().lookup("#compact-editor-tabs");
            assertEquals("Editor", editors.getSelectionModel().getSelectedItem().getText());
            button(window, "show-start").fire();
            button(window, "start-back").fire();
            assertEquals("Editor", editors.getSelectionModel().getSelectedItem().getText(),
                    "returning to the same song keeps the current tab");
            button(window, "show-start").fire();
            button(window, "start-example-signal-garden").fire();
            layout(window);
            assertEquals("Arrangement", editors.getSelectionModel().getSelectedItem().getText());
            var source = (TabPane) window.scene().lookup("#source-editor-modes");
            assertEquals("Notes", source.getSelectionModel().getSelectedItem().getText());
            assertEquals(0, window.timeline.scroll.getHvalue());
            assertEquals(0, window.timeline.scroll.getVvalue());
            return null;
        });
    }

    @Test void startAndBackKeepTheSessionExactlyAsItWas() throws Exception {
        Path file = folder.resolve("song.smps.json");
        ProjectFiles.save(file, DemoProject.create(), null);
        var window = open(file);
        fx(() -> {
            window.timeline.selection.accept("clip-b1");
            window.document().edit(ProjectEdits.moveClip(window.document().project(), "clip-a1", "FM2", 0));
            window.timeline.canvas.requestFocus();
            button(window, "show-start").fire();
            layout(window);
            assertTrue(window.startShowing());
            assertFalse(visible(window.scene().lookup("#export-project")));
            var page = window.startPage();
            assertEquals(1, page.recentButtons().size());
            assertSame(page.recentButtons().getFirst(), window.scene().getFocusOwner());
            assertTrue(texts(page.recentButtons().getFirst()).contains("Open now"));

            // Space presses the focused row (here, the open song) instead of starting playback.
            key(window.scene().getFocusOwner(), KeyCode.SPACE, false);
            assertFalse(window.playing());
            assertFalse(window.startShowing());
            button(window, "show-start").fire();
            // Undo waits until the Start page closes; Save still works.
            key(window.scene().getFocusOwner(), KeyCode.Z, true);
            assertTrue(window.startShowing());
            assertTrue(window.document().dirty());
            assertEquals("FM2", window.document().project().clips().getFirst().lane());

            key(window.scene().getFocusOwner(), KeyCode.ESCAPE, false);
            assertFalse(window.startShowing());
            assertTrue(window.document().dirty());
            assertEquals("FM2", window.document().project().clips().getFirst().lane());
            assertEquals("clip-b1", window.selectedClip());
            assertSame(window.timeline.canvas, window.scene().getFocusOwner());

            button(window, "show-start").fire();
            ((Button) window.scene().lookup("#start-back")).fire();
            assertFalse(window.startShowing());
            return null;
        });
        assertEquals("FM1", ProjectFiles.load(file).project().clips().getFirst().lane(), "nothing was saved behind the user's back");
    }

    @Test void choosingTheOpenExampleReturnsWithoutReloading() throws Exception {
        var window = open(null);
        fx(() -> {
            button(window, "start-example-lantern-walk").fire();
            window.document().edit(ProjectEdits.moveClip(window.document().project(), "clip-a1", "FM2", 0));
            button(window, "show-start").fire();
            button(window, "start-example-lantern-walk").fire();
            assertFalse(window.startShowing());
            assertTrue(window.document().dirty());
            assertEquals("FM2", window.document().project().clips().getFirst().lane());
            return null;
        });
    }

    @Test void unsavedEditsAreConfirmedBeforeAnotherExampleOpens() throws Exception {
        var window = open(null);
        fx(() -> {
            button(window, "start-example-lantern-walk").fire();
            window.document().edit(ProjectEdits.moveClip(window.document().project(), "clip-a1", "FM2", 0));
            button(window, "show-start").fire();
            return null;
        });
        Platform.runLater(() -> button(window, "start-example-signal-garden").fire());
        await(() -> keepChanges() != null);
        fx(() -> {
            ((Button) keepChanges().lookupButton(ButtonType.CANCEL)).fire();
            return null;
        });
        await(() -> keepChanges() == null);
        fx(() -> {
            assertTrue(window.startShowing());
            assertEquals(examples.copy(StudioExamples.recommended()), window.document().path());
            assertTrue(window.document().dirty());
            return null;
        });
        assertFalse(Files.exists(examples.copy(StudioExamples.ALL.get(1))), "a cancelled open writes no copy");

        Platform.runLater(() -> button(window, "start-example-signal-garden").fire());
        await(() -> keepChanges() != null);
        fx(() -> {
            var pane = keepChanges();
            var discard = pane.getButtonTypes().stream().filter(type -> type.getText().equals("Discard local edits"))
                    .findFirst().orElseThrow();
            ((Button) pane.lookupButton(discard)).fire();
            return null;
        });
        await(() -> !window.startShowing());
        fx(() -> {
            assertEquals("Signal garden", window.document().project().name());
            return null;
        });
        assertEquals("FM1", ProjectFiles.load(examples.copy(StudioExamples.recommended())).project().clips().getFirst().lane(),
                "discarded edits never reached the copy");
    }

    @Test void theKeyboardMovesBetweenRowsAndOpensOne() throws Exception {
        var window = open(null);
        fx(() -> {
            var scene = window.scene();
            assertSame(button(window, "start-example-lantern-walk"), scene.getFocusOwner());
            key(scene.getFocusOwner(), KeyCode.DOWN, false);
            assertSame(button(window, "start-example-signal-garden"), scene.getFocusOwner());
            key(scene.getFocusOwner(), KeyCode.DOWN, false);
            assertSame(button(window, "start-example-native-controls"), scene.getFocusOwner());
            key(scene.getFocusOwner(), KeyCode.UP, false);
            assertSame(button(window, "start-example-signal-garden"), scene.getFocusOwner());
            key(scene.getFocusOwner(), KeyCode.ENTER, false);
            assertFalse(window.startShowing());
            assertEquals("Signal garden", window.document().project().name());
            return null;
        });
    }

    @Test void theNativeBankExampleKeepsItsViewAcrossStart() throws Exception {
        var window = open(null);
        fx(() -> {
            button(window, "start-example-native-evening-clock").fire();
            layout(window);
            assertNotNull(window.document().project().nativeProgram());
            assertTrue(visible(window.scene().lookup("#native-program-tabs")));
            assertFalse(visible(window.scene().lookup("#sequence-browser")));
            button(window, "show-start").fire();
            assertFalse(visible(window.scene().lookup("#native-program-tabs")));
            key(window.scene().getFocusOwner(), KeyCode.ESCAPE, false);
            layout(window);
            assertTrue(visible(window.scene().lookup("#native-program-tabs")));
            snapshot(window, "project-evening-clock");
            return null;
        });
    }

    @Test void recentProjectsReopenFromALaterBareLaunch() throws Exception {
        Path file = folder.resolve("my song.smps.json");
        ProjectFiles.save(file, DemoProject.create().withSettings("My song", 12, 192), null);
        var first = open(file);
        fx(() -> { first.close(); first.scene().getWindow().hide(); return null; });

        var window = open(null);
        fx(() -> {
            var rows = window.startPage().recentButtons();
            assertEquals(1, rows.size());
            assertSame(rows.getFirst(), window.scene().getFocusOwner(), "a returning user lands on their last project");
            assertTrue(texts(rows.getFirst()).contains("My song"));
            rows.getFirst().fire();
            assertEquals(file.toAbsolutePath().normalize(), window.document().path());
            return null;
        });
    }

    @Test void problemsAreExplainedOnTheStartPage() throws Exception {
        var window = open(null);
        Path broken = Files.writeString(folder.resolve("gone.smps.json"), "{ broken");
        recent.opened(broken, "Gone");
        fx(() -> {
            window.reportStartProblem("Could not open gone.smps.json: Invalid project");
            assertEquals("Could not open gone.smps.json: Invalid project", window.startPage().message());
            assertTrue(visible(window.scene().lookup("#start-message")));
            window.startPage().recentButtons().getFirst().fire();
            assertTrue(window.startShowing());
            assertNull(window.document());
            assertTrue(window.startPage().message().startsWith("Could not open gone.smps.json"), window.startPage().message());
            return null;
        });
    }

    @Test void anImportFromABareLaunchOpensInTheSameWindow() throws Exception {
        Path imported = folder.resolve("s3k-81.smps.json");
        byte[] bank = {0, 0, 1, 0, 1, 64, 10, (byte) 128, 0, 0, (byte) 0xf2};
        var program = NativeProgram.of(0x8000, 0, 0, 120, bank, List.of(), List.of());
        ProjectFiles.save(imported, new StudioProject(5, "Imported fixture", "S3K", 12, 64, List.of(), List.of(),
                List.of(), List.of(), List.of(), program, TargetGame.S3K, null), null);
        var window = open(null);
        int before = fx(() -> Window.getWindows().size());
        fx(() -> {
            window.openImportedProject(window.document(), new S3kRomImporter.Song(0x81, "Synthetic song"), imported);
            assertFalse(window.startShowing());
            assertEquals(imported.toAbsolutePath().normalize(), window.document().path());
            return null;
        });
        assertEquals(before, fx(() -> Window.getWindows().size()));
    }

    @Test void recoveryAppearsOnlyWhenDiskAndWindowDisagree() throws Exception {
        Path file = folder.resolve("song.smps.json");
        ProjectFiles.save(file, DemoProject.create(), null);
        var window = open(file);
        fx(() -> {
            assertFalse(visible(window.scene().lookup("#reload-file")));
            window.document().edit(ProjectEdits.moveClip(window.document().project(), "clip-a1", "FM2", 0));
            window.timeline.selection.accept(null); // refreshes the window's file line
            assertFalse(visible(window.scene().lookup("#reload-file")), "unsaved edits alone need no recovery");
            return null;
        });
        var external = DemoProject.create().withSettings("External version", 12, 192);
        Path staged = Files.writeString(folder.resolve("incoming.json"), ProjectFormat.write(external));
        Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        await(() -> window.document().conflicted() && visible(window.scene().lookup("#reload-file")));
        fx(() -> {
            var reload = (Button) window.scene().lookup("#reload-file");
            assertEquals("Reload with recovery", reload.getText());
            snapshot(window, "project-conflict");
            reload.fire();
            assertEquals("External version", window.document().project().name());
            assertFalse(visible(window.scene().lookup("#reload-file")));
            return null;
        });
    }

    @Test void layoutFitsWideLaptopAndShortWindows() throws Exception {
        var window = open(null);
        record Size(String name, double width, double height, boolean twoColumns) {}
        for (var size : List.of(new Size("1920x1080", 1440, 900, true), new Size("1366x768", 1284, 690, true),
                new Size("compact", 1050, 600, true), new Size("narrow", 760, 600, false))) {
            fx(() -> {
                var stage = (Stage) window.scene().getWindow();
                stage.setMinWidth(0);
                stage.setMinHeight(0);
                stage.setWidth(size.width());
                stage.setHeight(size.height());
                return null;
            });
            await(() -> Math.abs(window.scene().getWidth() - size.width()) < 40);
            fx(() -> {
                layout(window);
                var page = window.startPage();
                assertEquals(size.twoColumns(), page.twoColumns(), size.name());
                var port = page.lookup(".viewport");
                Bounds viewport = port.localToScene(port.getBoundsInLocal());
                for (var row : page.exampleButtons()) {
                    var bounds = row.localToScene(row.getBoundsInLocal());
                    assertTrue(bounds.getMinX() >= viewport.getMinX() - 1 && bounds.getMaxX() <= viewport.getMaxX() + 1,
                            size.name() + ": " + row.getText() + " leaves the page " + bounds + " vs " + viewport);
                    var name = (Label) row.lookup(".start-row-title");
                    if (size.twoColumns())
                        assertTrue(name.getWidth() + 0.5 >= name.prefWidth(-1), size.name() + ": " + name.getText() + " is cut short");
                }
                var header = window.scene().lookup(".topbar");
                assertTrue(header.getLayoutBounds().getWidth() <= window.scene().getWidth() + 1);
                snapshot(window, "start-" + size.name());
                return null;
            });
        }
    }

    private static DialogPane keepChanges() {
        return Window.getWindows().stream().filter(Window::isShowing).map(window -> window.getScene().getRoot())
                .filter(root -> root instanceof DialogPane pane && "Keep your changes?".equals(pane.getHeaderText()))
                .map(DialogPane.class::cast).findFirst().orElse(null);
    }

    private static boolean selected(Node node) {
        return node.getPseudoClassStates().contains(javafx.css.PseudoClass.getPseudoClass("selected"));
    }

    private static ButtonBase button(StudioWindow window, String id) {
        var node = window.scene().lookup("#" + id);
        assertNotNull(node, id);
        return (ButtonBase) node;
    }

    private static String statusText(StudioWindow window) {
        return window.scene().getRoot().lookupAll(".status").stream().filter(Label.class::isInstance)
                .map(node -> ((Label) node).getText()).findFirst().orElse("");
    }

    private static List<String> texts(Node node) {
        var texts = new ArrayList<String>();
        if (node instanceof Labeled labeled && labeled.getText() != null) texts.add(labeled.getText());
        if (node instanceof Labeled labeled && labeled.getGraphic() != null) texts.addAll(texts(labeled.getGraphic()));
        if (node instanceof Parent parent) for (var child : parent.getChildrenUnmodifiable()) texts.addAll(texts(child));
        return texts;
    }

    private static boolean visible(Node node) {
        for (Node current = node; current != null; current = current.getParent()) if (!current.isVisible()) return false;
        return node != null && node.getScene() != null;
    }

    private static void layout(StudioWindow window) {
        window.scene().getRoot().applyCss();
        window.scene().getRoot().layout();
    }

    private static void key(Node node, KeyCode code, boolean shortcut) {
        Event.fireEvent(node, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, shortcut, false, false));
        Event.fireEvent(node, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, false, shortcut, false, false));
    }

    private static void snapshot(StudioWindow window, String name) throws Exception {
        String target = System.getProperty("studio.snapshot.dir");
        if (target == null) return;
        Files.createDirectories(Path.of(target));
        ImageIO.write(SwingFXUtils.fromFXImage(window.scene().snapshot(null), null), "png",
                Path.of(target, name + ".png").toFile());
    }

    private static <T> T fx(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        Platform.runLater(task);
        return task.get(10, TimeUnit.SECONDS);
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < end) {
            if (fx(condition::getAsBoolean)) return;
            Thread.sleep(25);
        }
        fail("UI condition did not become true within five seconds");
    }
}
