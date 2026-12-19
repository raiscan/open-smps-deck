package com.opensmpsdeck.studio;

import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;

/** Keep each editor usable when native DPI leaves a short logical work area. */
final class ResponsiveEditors extends StackPane {
    private static final double ARRANGEMENT_SHARE = .53;
    private final Node arrangement,notes;
    private final SplitPane split=new SplitPane();
    private final Tab arrangementTab=new Tab("Arrangement"),notesTab=new Tab("Editor");
    private final TabPane tabs=new TabPane(arrangementTab,notesTab);
    private boolean compact;
    ResponsiveEditors(Node arrangement,Node notes) {
        this.arrangement=arrangement;this.notes=notes;
        tabs.setId("compact-editor-tabs");
        arrangementTab.setClosable(false);notesTab.setClosable(false);
        split.setOrientation(Orientation.VERTICAL);split.getItems().setAll(arrangement,notes);split.setDividerPositions(ARRANGEMENT_SHARE);
        getChildren().setAll(split);
    }
    void setCompact(boolean value) {
        if(value==compact)return;
        compact=value;
        if(value){split.getItems().clear();arrangementTab.setContent(arrangement);notesTab.setContent(notes);getChildren().setAll(tabs);}
        else{arrangementTab.setContent(null);notesTab.setContent(null);split.getItems().setAll(arrangement,notes);getChildren().setAll(split);split.setDividerPositions(ARRANGEMENT_SHARE);}
    }
    void showArrangement() {
        if (compact) tabs.getSelectionModel().select(arrangementTab);
        else split.setDividerPositions(ARRANGEMENT_SHARE);
    }
    void showNotes() {if(compact)tabs.getSelectionModel().select(notesTab);else split.setDividerPositions(.30);}
}
