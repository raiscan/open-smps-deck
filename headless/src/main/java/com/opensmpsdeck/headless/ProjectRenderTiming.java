package com.opensmpsdeck.headless;

import com.opensmpsdeck.project.ProjectCompiler;
import com.opensmpsdeck.project.GroupArrangement;
import com.opensmpsdeck.project.StudioProject;

/** Presentation limit shared by project preview and source WAV export. */
public final class ProjectRenderTiming {
    private ProjectRenderTiming() {}

    public static int presentationCount(StudioProject project) {
        if (project.nativeProgram() != null) return project.nativeProgram().previewFrames();
        var classic = TargetPlayback.classic(project.target());
        if (classic != null)
            return classic.previewFrames(project, classic.projectTempo(project).targetByte());
        long end = GroupArrangement.flatten(project).stream().mapToInt(clip -> clip.endTick()).max().orElse(0);
        end = Math.max(end, ProjectCompiler.dacEndTick(project));
        // A looping song plays its first pass; the tail below runs on into the jump.
        if (project.loop() != null) end = project.loop().endTick();
        // Header-tempo phase/load allowance plus one second of chip/mixer tail.
        long presentations = (long) Math.ceil((end + 2L) * 256.0 / (256 - project.tempo())) + 60;
        if (presentations > S3kRenderer.MAX_PRESENTATIONS)
            throw new IllegalArgumentException("Song exceeds the current ten-minute preview limit; shorten it or reduce the native tempo delay");
        return (int) Math.max(1, presentations);
    }
}
