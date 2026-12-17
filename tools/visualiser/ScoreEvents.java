import com.google.gson.Gson;
import com.opensmpsdeck.project.CommandEvent;
import com.opensmpsdeck.project.GroupArrangement;
import com.opensmpsdeck.project.NoteEvent;
import com.opensmpsdeck.project.ProjectFormat;
import com.opensmpsdeck.project.Sequence;
import com.opensmpsdeck.project.StudioProject;
import com.opensmpsdeck.project.TargetClock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

/** Export authored note and patch labels using the same linked clips and clock as OpenSMPS-Deck. */
public final class ScoreEvents {
    record Cue(String lane, double start, double end, Integer pitch, String label) {}

    public static void main(String[] args) throws IOException {
        if (args.length != 2) throw new IllegalArgumentException("Expected PROJECT.smps.json and new EVENTS.json");
        var project = ProjectFormat.read(Files.readString(Path.of(args[0])));
        if (project.nativeProgram() != null)
            throw new IllegalArgumentException("This helper needs an editable arrangement. Supply a screen capture for native playback.");
        Files.writeString(Path.of(args[1]), new Gson().toJson(events(project)), StandardOpenOption.CREATE_NEW);
    }

    private static List<Cue> events(StudioProject project) {
        var labels = new HashMap<String, String>();
        project.voices().forEach(v -> labels.put(v.id(), v.name()));
        var samples = new HashMap<String, String>();
        project.samples().forEach(s -> samples.put(s.id(), s.name()));
        var sequences = new HashMap<String, Sequence>();
        project.sequences().forEach(s -> sequences.put(s.id(), s));
        TargetClock clock = project.clock();
        var cues = new ArrayList<Cue>();
        for (var clip : GroupArrangement.flatten(project)) {
            var source = sequences.get(clip.sequenceId());
            var notes = source.notes().stream().sorted(Comparator.comparingInt(NoteEvent::tick)).toList();
            var commands = source.commands().stream().sorted(Comparator.comparingInt(CommandEvent::tick)).toList();
            int stop = clip.startTick() + clip.lengthTicks();
            boolean noise = false;
            int transpose = 0;
            String label = labels.getOrDefault(source.voiceId(), source.name());
            for (int base = clip.startTick(); base < stop; base += source.lengthTicks()) {
                if ("RESET".equals(source.repeatState())) {
                    noise = false;
                    transpose = 0;
                    label = labels.getOrDefault(source.voiceId(), source.name());
                }
                int length = Math.min(stop - base, source.lengthTicks());
                for (var hit : source.triggers()) {
                    if (hit.tick() >= length) continue;
                    double start = clock.secondsAtTick(base + hit.tick());
                    // This is a short indicator pulse, not a claim about sample length.
                    cues.add(new Cue("DAC", start, start + .12, null, samples.get(hit.sampleId())));
                }
                int next = 0;
                for (int i = 0; i <= notes.size(); i++) {
                    // Apply late controls during rests as well for carry-over repeats.
                    var note = i == notes.size() ? null : notes.get(i);
                    int tick = note == null ? length : note.tick();
                    while (next < commands.size() && commands.get(next).tick() <= tick
                            && commands.get(next).tick() < length) {
                        var command = commands.get(next++);
                        switch (command.command()) {
                            case FM_VOICE -> label = labels.get(command.assetId());
                            case PSG_NOISE -> noise = command.arguments().getFirst() != 0;
                            case TRANSPOSE -> transpose = (byte) (command.arguments().getFirst() - 0x40);
                            case TRANSPOSE_ADD -> transpose = (byte) (transpose + command.arguments().getFirst());
                            default -> { }
                        }
                    }
                    if (note == null || tick >= length) break;
                    int end = Math.min(length, tick + note.duration());
                    int pitch = note.pitch() + transpose;
                    cues.add(new Cue(noise ? "Noise" : clip.lane(), clock.secondsAtTick(base + tick),
                            clock.secondsAtTick(base + end), noise || pitch < 0 || pitch > 127 ? null : pitch, label));
                }
            }
        }
        cues.sort(Comparator.comparingDouble(Cue::start));
        return cues;
    }
}
