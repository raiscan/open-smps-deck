package com.opensmpsdeck.studio;

import com.opensmpsdeck.studio.StudioExamples.CopyState;
import com.opensmpsdeck.studio.StudioExamples.Example;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * The Start page: bundled examples, the user's recent projects, and New and Open.
 * Studio shows it on a launch without a project and from the Start button in any session.
 */
final class StartPage extends ScrollPane {
    static final int RECENT_SHOWN = 5;
    private static final double TWO_COLUMNS = 840;

    interface Actions {
        void preview(Example example);
        void openExample(Example example, boolean freshCopy);
        void openRecent(Path project);
        void newProject();
        void openProject();
        void back();
    }

    private final Actions actions;
    private final Label message = new Label();
    private final Button back = new Button();
    private final VBox exampleRows = new VBox(6);
    private final VBox recentRows = new VBox(6);
    private final Label copies = new Label();
    private final VBox examplesPanel, projectsPanel;
    private final HBox wide = new HBox(16);
    private final VBox narrow = new VBox(16);
    private final Pane body = new StackPane();
    private final List<ButtonBase> exampleButtons = new ArrayList<>();
    private final Map<Example, Button> previews = new LinkedHashMap<>();
    private final List<ButtonBase> recentButtons = new ArrayList<>();

    StartPage(Actions actions) {
        this.actions = actions;
        getStyleClass().addAll("start-page", "editor-scroll");
        getStylesheets().add(Objects.requireNonNull(StartPage.class.getResource("start-page.css")).toExternalForm());
        setId("start-page");
        setFitToWidth(true);
        setFitToHeight(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);

        var title = label("Start", "project-title", "start-title");
        title.setId("start-title");
        var intro = label("Play an example, carry on with a recent project or start a new one. "
                + "You don't need a ROM for any of this.", "help", "start-intro");
        intro.setWrapText(true);
        intro.setMinHeight(Region.USE_PREF_SIZE);
        var heading = new VBox(4, title, intro);
        HBox.setHgrow(heading, Priority.ALWAYS);
        back.setId("start-back");
        back.getStyleClass().add("start-back");
        back.setGraphic(icon(Glyph.BACK));
        back.setTooltip(new Tooltip("Return to the open project (Esc)"));
        back.setOnAction(event -> actions.back());
        back.setMinWidth(Region.USE_PREF_SIZE);
        back.managedProperty().bind(back.visibleProperty());
        var header = new HBox(16, heading, back);
        header.setAlignment(Pos.TOP_LEFT);
        header.getStyleClass().add("start-header");

        message.setId("start-message");
        message.getStyleClass().addAll("help", "start-message");
        message.setWrapText(true);
        message.setMinHeight(Region.USE_PREF_SIZE);
        message.managedProperty().bind(message.visibleProperty());
        message.setVisible(false);

        var examplesHint = label("Press ▶ to hear the original. Choose a title to open your own copy.", "muted");
        examplesHint.setWrapText(true);
        examplesHint.setMinHeight(Region.USE_PREF_SIZE);
        exampleRows.setId("start-examples");
        copies.getStyleClass().addAll("muted", "start-footnote");
        copies.setWrapText(true);
        copies.setMinHeight(Region.USE_PREF_SIZE);
        examplesPanel = panel("start-examples-panel", label("EXAMPLES", "section"), examplesHint, exampleRows, copies);
        HBox.setHgrow(examplesPanel, Priority.ALWAYS);

        var create = action("New project…", Glyph.PLUS, actions::newProject);
        create.setId("start-new");
        create.setTooltip(new Tooltip("Create an empty song file and open it"));
        var open = action("Open project…", Glyph.FOLDER, actions::openProject);
        open.setId("start-open");
        open.setTooltip(new Tooltip("Open a .smps.json project from disk"));
        recentRows.setId("start-recent");
        var recentLabel = label("RECENT", "section");
        recentLabel.getStyleClass().add("start-subsection");
        projectsPanel = panel("start-projects-panel", label("YOUR PROJECTS", "section"), create, open, recentLabel, recentRows);
        projectsPanel.setMinWidth(260);
        projectsPanel.setPrefWidth(320);
        projectsPanel.setMaxWidth(360);

        var column = new VBox(18, header, message, body);
        column.getStyleClass().add("start-column");
        column.setMaxWidth(1100);
        column.setFillWidth(true);
        var centre = new StackPane(column);
        centre.setAlignment(Pos.TOP_CENTER);
        centre.getStyleClass().add("start-centre");
        setContent(centre);
        column.widthProperty().addListener((o, a, b) -> arrange(b.doubleValue()));
        arrange(TWO_COLUMNS + 1);

        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            // Buttons fire on Space by default. Enter opens the focused row too.
            if (event.getCode() == KeyCode.ENTER && getScene() != null
                    && getScene().getFocusOwner() instanceof ButtonBase button && isInside(button)) {
                button.fire();
                event.consume();
            }
        });
    }

    /** Rebuilds the rows. {@code openPath} and {@code openName} describe the project open in this window, if any. */
    void refresh(StudioExamples examples, List<RecentProjects.Entry> recent, Path openPath, String openName) {
        back.setVisible(openPath != null);
        back.setText(openName == null ? "Back" : "Back to " + openName);
        back.setAccessibleText(back.getText());

        exampleButtons.clear();
        previews.clear();
        var rows = new ArrayList<Node>();
        for (var example : StudioExamples.ALL) rows.add(exampleRow(examples, example, openPath));
        exampleRows.getChildren().setAll(rows);
        copies.setText("Your copies are kept in " + StudioExamples.display(examples.folder())
                + ". The bundled originals stay as they are.");

        recentButtons.clear();
        var recentNodes = new ArrayList<Node>();
        for (var entry : recent.subList(0, Math.min(RECENT_SHOWN, recent.size()))) recentNodes.add(recentRow(entry, openPath));
        if (recentNodes.isEmpty()) {
            var empty = label("Projects you open will appear here.", "muted");
            empty.setId("start-recent-empty");
            empty.setWrapText(true);
            empty.setMinHeight(Region.USE_PREF_SIZE);
            recentNodes.add(empty);
            var heading = label("TRY THIS IN LANTERN WALK", "section", "start-subsection");
            var hint = label("Play the first few bars. Double-click the first clip on FM1 and "
                    + "select the third note in the piano roll. Press = twice to raise it from G to A.", "help");
            var listen = label("Listen again at bar 5. Both clips use the same six notes.", "help");
            for (Label text : List.of(heading, hint, listen)) {
                text.setWrapText(true);
                text.setMinWidth(0);
                text.setMinHeight(Region.USE_PREF_SIZE);
            }
            recentNodes.add(new VBox(8, heading, hint, listen));
        }
        recentRows.getChildren().setAll(recentNodes);
    }

    void showMessage(String text) {
        message.setText(text == null ? "" : text);
        message.setVisible(text != null && !text.isBlank());
    }

    String message() { return message.isVisible() ? message.getText() : null; }

    void previewing(Example playing) {
        previews.forEach((example, button) -> {
            boolean active = example.equals(playing);
            String action = active ? "Stop preview of " : "Play original ";
            button.setAccessibleText(action + example.name());
            button.getTooltip().setText(action + example.name());
            var glyph = active ? new Rectangle(11, 11) : new Polygon(0, 0, 11, 6.5, 0, 13);
            glyph.getStyleClass().add("start-icon-shape");
            button.setGraphic(glyph);
            button.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"), active);
        });
    }

    /** Focus the likeliest next step: the newest recent project, otherwise the recommended example. */
    void focusDefault() {
        var target = !recentButtons.isEmpty() ? recentButtons.getFirst()
                : exampleButtons.stream().filter(button -> StudioExamples.recommended().equals(button.getProperties().get(Example.class)))
                .findFirst().orElse(exampleButtons.isEmpty() ? null : exampleButtons.getFirst());
        if (target != null) target.requestFocus();
        setVvalue(0);
    }

    List<ButtonBase> exampleButtons() { return List.copyOf(exampleButtons); }
    List<ButtonBase> recentButtons() { return List.copyOf(recentButtons); }

    private Node exampleRow(StudioExamples examples, Example example, Path openPath) {
        var state = examples.state(example);
        boolean open = openPath != null && openPath.toAbsolutePath().normalize().equals(examples.copy(example));
        var name = label(example.name(), "sequence-name", "start-row-title");
        var titleLine = new HBox(8, name);
        titleLine.setAlignment(Pos.CENTER_LEFT);
        if (example.recommended()) {
            var tag = label("START HERE", "tag", "start-tag");
            tag.setMinWidth(Region.USE_PREF_SIZE);
            titleLine.getChildren().add(tag);
        }
        var summary = label(example.summary(), "muted", "start-row-detail");
        var text = new VBox(2, titleLine, summary);
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);
        var kind = label(example.kind().toUpperCase(Locale.ROOT), "muted", "start-kind");
        var status = label(open ? "Open now" : switch (state) {
            case NONE -> "";
            case UNCHANGED -> "Your copy";
            case EDITED -> "Your copy · edited";
            case UNREADABLE -> "Your copy can't be read";
        }, "muted", "start-copy-state");
        if (state == CopyState.UNREADABLE) status.getStyleClass().add("start-warning");
        status.setVisible(!status.getText().isEmpty());
        status.managedProperty().bind(status.visibleProperty());
        var side = new VBox(2, kind, status);
        side.setAlignment(Pos.CENTER_RIGHT);
        side.setMinWidth(Region.USE_PREF_SIZE);
        var content = new HBox(12, badge(example.icon()), text, side);
        content.setAlignment(Pos.CENTER_LEFT);

        var row = rowButton(content, "start-example-" + example.stem());
        row.setText(example.name());
        row.getProperties().put(Example.class, example);
        row.setAccessibleText((open ? "Return to " : state == CopyState.NONE ? "Open a copy of " : "Open your copy of ")
                + example.name() + ". " + example.summary());
        row.setOnAction(event -> {
            if (open) actions.back();
            else actions.openExample(example, state == CopyState.UNREADABLE);
        });
        exampleButtons.add(row);

        var preview = new Button();
        preview.setId("start-preview-" + example.stem());
        preview.getStyleClass().add("start-preview");
        preview.setMinWidth(Region.USE_PREF_SIZE);
        preview.setMaxHeight(Double.MAX_VALUE);
        preview.setTooltip(new Tooltip());
        preview.setOnAction(event -> actions.preview(example));
        previews.put(example, preview);
        var line = new HBox(6, row, preview);
        line.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(row, Priority.ALWAYS);
        if (state == CopyState.EDITED) {
            var fresh = new Button("New copy");
            fresh.setId("start-fresh-" + example.stem());
            fresh.getStyleClass().add("start-fresh");
            fresh.setMinWidth(Region.USE_PREF_SIZE);
            fresh.setMaxHeight(Double.MAX_VALUE);
            fresh.setTooltip(new Tooltip("Open another copy of the original " + example.name()
                    + ". Your edited copy stays as it is."));
            fresh.setOnAction(event -> actions.openExample(example, true));
            line.getChildren().add(fresh);
        }
        return line;
    }

    private Node recentRow(RecentProjects.Entry entry, Path openPath) {
        boolean open = openPath != null && openPath.toAbsolutePath().normalize().equals(entry.path());
        var name = label(entry.name(), "sequence-name", "start-row-title");
        var where = label(StudioExamples.display(entry.path()), "muted", "start-row-detail");
        where.setTextOverrun(OverrunStyle.LEADING_ELLIPSIS);
        var text = new VBox(2, name, where);
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);
        var content = new HBox(8, text);
        content.setAlignment(Pos.CENTER_LEFT);
        if (open) {
            var now = label("Open now", "muted", "start-copy-state");
            now.setMinWidth(Region.USE_PREF_SIZE);
            content.getChildren().add(now);
        }
        var row = rowButton(content, null);
        row.setText(entry.name());
        row.setAccessibleText((open ? "Return to " : "Open ") + entry.name() + ", " + entry.path());
        row.setTooltip(new Tooltip(entry.path().toString()));
        row.setOnAction(event -> {
            if (open) actions.back();
            else actions.openRecent(entry.path());
        });
        recentButtons.add(row);
        return row;
    }

    private Button rowButton(Node content, String id) {
        var row = new Button();
        if (id != null) row.setId(id);
        row.getStyleClass().add("start-row");
        row.setGraphic(content);
        row.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        row.setMaxWidth(Double.MAX_VALUE);
        row.setMinWidth(0);
        row.setAlignment(Pos.CENTER_LEFT);
        // Let the graphic shrink with the row so long names ellipsize instead of widening the page.
        if (content instanceof Region region) {
            region.setMinWidth(0);
            region.prefWidthProperty().bind(Bindings.createDoubleBinding(
                    () -> Math.max(0, row.getWidth() - row.getInsets().getLeft() - row.getInsets().getRight()),
                    row.widthProperty(), row.insetsProperty()));
        }
        return row;
    }

    private Button action(String text, Glyph glyph, Runnable run) {
        var button = new Button(text, icon(glyph));
        button.getStyleClass().add("start-action");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setAlignment(Pos.CENTER_LEFT);
        button.setGraphicTextGap(10);
        button.setOnAction(event -> run.run());
        return button;
    }

    private static VBox panel(String id, Node... children) {
        var panel = new VBox(10, children);
        panel.setId(id);
        panel.getStyleClass().add("start-panel");
        panel.setFillWidth(true);
        return panel;
    }

    private void arrange(double width) {
        boolean twoColumns = width >= TWO_COLUMNS;
        var target = twoColumns ? wide : narrow;
        if (body.getChildren().size() == 1 && body.getChildren().getFirst() == target) return;
        wide.getChildren().clear();
        narrow.getChildren().clear();
        projectsPanel.setMaxWidth(twoColumns ? 360 : Double.MAX_VALUE);
        target.getChildren().setAll(examplesPanel, projectsPanel);
        body.getChildren().setAll(target);
    }

    boolean twoColumns() { return body.getChildren().getFirst() == wide; }

    private boolean isInside(Node node) {
        for (Node current = node; current != null; current = current.getParent()) if (current == this) return true;
        return false;
    }

    private static Label label(String text, String... styles) {
        var label = new Label(text);
        label.getStyleClass().addAll(styles);
        return label;
    }

    // Small vector icons, drawn on a 16-unit grid so they stay sharp at any desktop scale.

    enum Glyph { PLUS, FOLDER, BACK }

    private static Node badge(StudioExamples.Icon kind) {
        var badge = new StackPane(switch (kind) {
            case NOTES -> notes();
            case GROUPS -> groups();
            case CONTROLS -> controls();
            case ENVELOPE -> envelope();
            case DRUMS -> drums();
            case BANK -> bank();
        });
        badge.getStyleClass().add("start-icon");
        badge.setMinSize(30, 30);
        badge.setPrefSize(30, 30);
        badge.setMaxSize(30, 30);
        return badge;
    }

    static Node icon(Glyph glyph) {
        var shape = switch (glyph) {
            case PLUS -> group(rect(7, 2, 2, 12), rect(2, 7, 12, 2));
            case FOLDER -> group(new Polygon(1, 3, 6, 3, 7.5, 5, 15, 5, 15, 14, 1, 14));
            case BACK -> group(new Polygon(10.5, 2, 12, 3.5, 7.5, 8, 12, 12.5, 10.5, 14, 4.5, 8));
        };
        shape.getStyleClass().add("start-glyph");
        return shape;
    }

    private static Group notes() {
        var first = new Ellipse(4.3, 12.6, 2.6, 1.9);
        var second = new Ellipse(11.8, 11.1, 2.6, 1.9);
        first.setRotate(-20);
        second.setRotate(-20);
        return group(first, second, rect(6.0, 3.6, 1.5, 9.2), rect(13.5, 2.1, 1.5, 9.2),
                new Polygon(6.0, 3.6, 15.0, 2.1, 15.0, 4.6, 6.0, 6.1));
    }

    private static Group groups() {
        var frame = new Rectangle(1, 1.5, 14, 13);
        frame.setArcWidth(3);
        frame.setArcHeight(3);
        frame.getStyleClass().add("start-icon-outline");
        return group(frame, rect(3.5, 4.5, 6, 2.5), rect(6, 8.5, 7, 2.5));
    }

    private static Group controls() {
        return group(rect(3, 2, 1.4, 12), rect(7.3, 2, 1.4, 12), rect(11.6, 2, 1.4, 12),
                rect(1.7, 9, 4, 2.6), rect(6, 4, 4, 2.6), rect(10.3, 7.5, 4, 2.6));
    }

    private static Group envelope() {
        var line = new Polyline(1, 14, 4, 2.5, 7.5, 7, 12, 7, 15, 14);
        line.getStyleClass().add("start-icon-line");
        return group(line);
    }

    private static Group drums() {
        return group(rect(1.5, 2, 2, 12), rect(4.8, 5, 2, 9), rect(8.1, 8, 2, 6), rect(11.4, 10.5, 2, 3.5),
                rect(14, 12, 1.5, 2));
    }

    private static Group bank() {
        var cells = new ArrayList<Shape>();
        for (int row = 0; row < 3; row++)
            for (int column = 0; column < 3; column++) cells.add(rect(1.5 + column * 5, 1.5 + row * 5, 3.5, 3.5));
        return group(cells.toArray(Shape[]::new));
    }

    private static Rectangle rect(double x, double y, double width, double height) {
        return new Rectangle(x, y, width, height);
    }

    private static Group group(Shape... shapes) {
        for (var shape : shapes) if (shape.getStyleClass().isEmpty()) shape.getStyleClass().add("start-icon-shape");
        var group = new Group(shapes);
        // A fixed 16 × 16 frame keeps every icon the same size, whatever it draws.
        var frame = new Rectangle(0, 0, 16, 16);
        frame.setFill(null);
        frame.setStroke(null);
        frame.setMouseTransparent(true);
        group.getChildren().addFirst(frame);
        group.setMouseTransparent(true);
        return group;
    }
}
