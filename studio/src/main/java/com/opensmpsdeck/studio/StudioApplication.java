package com.opensmpsdeck.studio;

import com.opensmpsdeck.project.*;
import javafx.application.Application;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import java.nio.file.*;
import java.util.List;

public final class StudioApplication extends Application {
    private StudioWindow window;
    @Override public void start(Stage stage) {
        var args=getParameters().getRaw();
        try {
            window=open(stage,args);
        } catch(Exception e) {
            try {
                if(args.isEmpty())throw e;
                // Explain the problem on the Start page, where Open and the examples are one click away.
                window=new StudioWindow(stage);
                window.reportStartProblem("Could not open "+args.getFirst()+": "+e.getMessage());
                stage.show();
            } catch(Exception fallback) {
                Alert alert=new Alert(Alert.AlertType.ERROR,"Could not open the project: "+e.getMessage());
                alert.setHeaderText(DeckNames.PRODUCT);
                alert.showAndWait();
                javafx.application.Platform.exit();
            }
        }
    }
    /** Opens the project named by the first argument, or the Start page when there is none. */
    static StudioWindow open(Stage stage,List<String> args) throws java.io.IOException {
        StudioWindow studio;
        if(args.isEmpty()) {
            // Earlier releases opened this demo copy on a bare launch. List it so its edits stay easy to find.
            RecentProjects.user().adoptLegacyDemo(StudioExamples.dataFolder().resolve("studio-demo.smps.json"));
            studio=new StudioWindow(stage);
        } else studio=new StudioWindow(stage,Path.of(args.getFirst()));
        stage.show();
        return studio;
    }
    @Override public void stop(){if(window!=null)window.close();}
}
