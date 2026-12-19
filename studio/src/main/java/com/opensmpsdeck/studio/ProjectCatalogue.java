package com.opensmpsdeck.studio;

import com.opensmpsdeck.headless.CatalogueSources;
import com.opensmpsdeck.headless.InstrumentCatalogue;
import com.opensmpsdeck.project.ProjectFiles;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.util.List;

/** Scan only the saved projects the musician selected. Never search their parent folders. */
final class ProjectCatalogue {
    private ProjectCatalogue() {}

    static InstrumentCatalogue build(List<Path> projects, Path output) throws IOException, InterruptedException {
        var builder = new InstrumentCatalogue.Builder();
        for (Path file : projects) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            var loaded = ProjectFiles.load(file);
            CatalogueSources.scanProject(loaded.project(), file.getFileName().toString(), loaded.revision(), builder);
        }
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        var result = builder.build();
        if (result.variants().isEmpty())
            throw new IOException("No playable instruments found. Choose a project with voices, envelopes or samples.");
        try {
            result.save(output);
        } catch (FileAlreadyExistsException exists) {
            throw new IOException(output.getFileName() + " already exists. Give the new catalogue a different name.", exists);
        }
        return result;
    }
}
