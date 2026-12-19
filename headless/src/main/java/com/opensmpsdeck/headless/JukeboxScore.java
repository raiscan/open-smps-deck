package com.opensmpsdeck.headless;

import com.openggf.audio.smps.SmpsNoteListener;
import com.openggf.audio.smps.SmpsSequencer.Track;
import com.openggf.audio.smps.SmpsSequencer.TrackType;
import com.openggf.game.sonic3k.audio.smps.Sonic3kCoordFlagHandler;
import com.opensmpsdeck.project.CompiledProject;
import com.opensmpsdeck.project.DacSample;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * The note view the jukebox front end scrolls past its playhead. The pinned
 * sequencer plays the song one driver update at a time, so each event's frame
 * is the driver update that starts it.
 *
 * <p>Layout, all big-endian: scroll pixels per driver update (1 to 4), a
 * reserved 0 word, event count, last frame, then 8-byte events sorted by
 * frame: frame.w,
 * length.w, y.b, icon.b, pitch.b, channel.b. {@code y} is the icon's top row in
 * the 168-pixel note area. Bit 7 of {@code icon} marks a sharp.
 */
public final class JukeboxScore {
    public static final int HEADER = 8, EVENT = 8, MAX_EVENTS = 32_000, MAX_FRAMES = 36_000;
    public static final int MIN_SPEED = 1, MAX_SPEED = 4;
    /** Pixels the median gap between onsets should span: an icon is 8 wide. */
    static final double GAP_PIXELS = 12;
    // Channels, in legend order.
    public static final int FM1 = 0, PSG1 = 6, NOISE = 9, DAC = 10;
    // Icons in Jukebox/icons.bin.
    static final int ICON_NOISE = 9, ICON_KICK = 10, ICON_SNARE = 11, ICON_CYMBAL = 12, ICON_TOM = 13, SHARP = 0x80;
    // Staff steps: C4 is 28. The note area shows C2 (14) to A6 (47); others fold by octaves.
    static final int TOP_STEP = 47, BOTTOM_STEP = 14, LANE_HIGH = 144, LANE_MID = 152, LANE_LOW = 160;
    private static final int[] DIATONIC = {0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6};
    private static final boolean[] BLACK = {false, true, false, true, false, false, true, false, true, false, true, false};

    public record Event(int frame, int length, int y, int icon, int pitch, int channel) {}

    /** {@code speed} is the scroll in whole pixels per driver update, so every frame moves the same distance. */
    public record Score(int speed, List<Event> events, int frames) {
        public byte[] bytes() {
            var out = ByteBuffer.allocate(HEADER + EVENT * events.size());
            out.putShort((short) speed).putShort((short) 0)
                    .putShort((short) events.size()).putShort((short) Math.min(frames, 0xFFFF));
            for (var event : events) {
                out.putShort((short) event.frame).putShort((short) Math.min(event.length, 0xFFFF))
                        .put((byte) event.y).put((byte) event.icon).put((byte) event.pitch).put((byte) event.channel);
            }
            return out.array();
        }
    }

    private JukeboxScore() {}

    public static Score of(CompiledProject compiled) throws InterruptedException {
        var recorder = new Recorder(compiled);
        var sequencer = S3kRenderer.timelineSequencer(compiled, () -> recorder.restored = true, new Sonic3kCoordFlagHandler());
        sequencer.setNoteListener(recorder);
        var tracks = sequencer.getTracks();
        for (Track track : tracks) recorder.lanes.put(track, new Lane());
        while (recorder.frame < MAX_FRAMES && !sequencer.isComplete() && !recorder.restored) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            sequencer.serviceOuterFrame();
            for (Track track : tracks) recorder.afterFrame(track);
            recorder.frame++;
        }
        for (Track track : tracks) recorder.lanes.get(track).finish(recorder.frame, recorder.events);
        var events = new ArrayList<>(recorder.events);
        events.sort(Comparator.comparingInt(Event::frame).thenComparingInt(Event::channel));
        if (events.size() > MAX_EVENTS) events = new ArrayList<>(events.subList(0, MAX_EVENTS));
        return new Score(speed(events), List.copyOf(events), recorder.frame);
    }

    /**
     * Whole pixels per driver update, so the scroll never judders and each note
     * sits at its exact time. The slowest speed that spreads the median gap
     * between onsets across {@link #GAP_PIXELS}. The median ignores flams and
     * near-simultaneous chords, which would push every song to the top speed.
     */
    static int speed(List<Event> events) {
        var onsets = new TreeSet<Integer>();
        for (var event : events) onsets.add(event.frame);
        if (onsets.size() < 2) return 2;
        var gaps = new ArrayList<Integer>();
        Integer previous = null;
        for (int onset : onsets) {
            if (previous != null) gaps.add(onset - previous);
            previous = onset;
        }
        gaps.sort(null);
        int gap = Math.max(1, gaps.get(gaps.size() / 2));
        return Math.clamp((int) Math.ceil(GAP_PIXELS / gap), MIN_SPEED, MAX_SPEED);
    }

    /** Top row of a note icon in the note area. */
    static int staffY(int pitch) {
        int step = (Math.floorDiv(pitch, 12) - 1) * 7 + DIATONIC[Math.floorMod(pitch, 12)];
        while (step > TOP_STEP) step -= 7;
        while (step < BOTTOM_STEP) step += 7;
        return (TOP_STEP - step) * 4;
    }

    static boolean sharp(int pitch) { return BLACK[Math.floorMod(pitch, 12)]; }

    /** Drum lane icon for a DAC sample, from its name or its stock S3K family. */
    static int drumIcon(String name, int note) {
        if (name != null) {
            String text = name.toLowerCase(Locale.ROOT);
            if (text.contains("kick") || text.contains("bass drum")) return ICON_KICK;
            if (text.contains("snare") || text.contains("clap") || text.contains("rim")) return ICON_SNARE;
            for (String word : List.of("hat", "cymbal", "crash", "ride", "shaker", "tamb", "splash"))
                if (text.contains(word)) return ICON_CYMBAL;
            return ICON_TOM;
        }
        return switch (S3kDacFamily.slot(note)) {
            case KICK -> ICON_KICK;
            case SNARE -> ICON_SNARE;
            case OTHER -> ICON_TOM;
        };
    }

    static int drumY(int icon) {
        return switch (icon) {
            case ICON_KICK -> LANE_LOW;
            case ICON_CYMBAL, ICON_NOISE -> LANE_HIGH;
            default -> LANE_MID;
        };
    }

    private static final class Lane {
        int start = -1, pitch, channel, note, frequency;
        boolean attacked;

        void finish(int frame, List<Event> events) {
            if (start >= 0 && frame > start) {
                int icon = channel + (sharp(pitch) ? SHARP : 0);
                events.add(new Event(start, frame - start, staffY(pitch), icon, pitch, channel));
            }
            start = -1;
        }
    }

    private static final class Recorder implements SmpsNoteListener {
        final IdentityHashMap<Track, Lane> lanes = new IdentityHashMap<>();
        final List<Event> events = new ArrayList<>();
        final String[] names = new String[256];
        int frame;
        boolean restored;

        Recorder(CompiledProject compiled) {
            var samples = compiled.samples();
            var program = compiled.nativeProgram();
            if (program == null) {
                for (int index = 0; index < samples.size() && DacSample.FIRST_NOTE + index < 256; index++)
                    names[DacSample.FIRST_NOTE + index] = samples.get(index).name();
            } else {
                for (var slot : program.dacSlots()) {
                    names[slot.note()] = samples.stream().filter(sample -> sample.id().equals(slot.sampleId()))
                            .map(DacSample::name).findFirst().orElse("");
                }
            }
        }

        @Override public void attack(Track track) {
            if (track.type == TrackType.DAC) {
                int icon = drumIcon(names[track.note & 0xFF], track.note & 0xFF);
                events.add(new Event(frame, 0, drumY(icon), icon, 0, DAC));
            } else if (track.type == TrackType.PSG && track.noiseMode) {
                events.add(new Event(frame, 0, LANE_HIGH, ICON_NOISE, 0, NOISE));
            } else {
                lanes.get(track).attacked = true;
            }
        }

        @Override public void release(Track track) {}

        void afterFrame(Track track) {
            if (track.type == TrackType.DAC) return;
            Lane lane = lanes.get(track);
            if (!track.active || track.note < 0x81 || track.resting || (track.type == TrackType.PSG && track.noiseMode)) {
                lane.finish(frame, events);
                lane.attacked = false;
                return;
            }
            int frequency = (track.baseBlock << 16) | track.baseFnum;
            boolean changed = track.note != lane.note || frequency != lane.frequency;
            if (lane.attacked || (lane.start >= 0 && changed)) {
                lane.finish(frame, events);
                int index = track.note - 0x81 + track.keyOffset;
                if (track.type == TrackType.PSG) {
                    lane.pitch = 36 + Math.clamp(index, 0, 83);
                    lane.channel = PSG1 + Math.clamp(track.channelId, 0, 2);
                } else {
                    // The driver masks the FM octave to three bits.
                    lane.pitch = 12 + Math.floorMod(index, 96);
                    lane.channel = FM1 + Math.floorMod(track.channelId, 6);
                }
                lane.start = frame;
            }
            lane.note = track.note;
            lane.frequency = frequency;
            lane.attacked = false;
        }
    }
}
