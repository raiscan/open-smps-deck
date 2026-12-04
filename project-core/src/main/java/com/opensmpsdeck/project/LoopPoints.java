package com.opensmpsdeck.project;

import java.util.List;

/**
 * A song loop for an arrangement. Every channel plays to {@code endTick},
 * then jumps back to its position at {@code startTick} and repeats from there.
 * Notes that attack inside an entry mute play on the first pass only: their
 * channel returns through a copy of the loop's opening without them.
 */
public record LoopPoints(int startTick, int endTick, List<Mute> entryMutes) {
    /** Notes on {@code lane} that attack in {@code [startTick, endTick)} are left out after a jump. */
    public record Mute(String lane, int startTick, int endTick) {
        public Mute {
            if (lane == null || !lane.matches("FM[1-6]|PSG[1-3]"))
                throw new IllegalArgumentException("loop.entryMutes: expected an FM or PSG lane");
            if (startTick < 0 || endTick <= startTick)
                throw new IllegalArgumentException("loop.entryMutes: expected 0 <= startTick < endTick");
        }
    }

    public LoopPoints {
        if (startTick < 0 || endTick <= startTick)
            throw new IllegalArgumentException("loop: expected 0 <= startTick < endTick");
        entryMutes = entryMutes == null ? List.of() : List.copyOf(entryMutes);
        for (var mute : entryMutes)
            if (mute.startTick() < startTick || mute.endTick() > endTick)
                throw new IllegalArgumentException("loop.entryMutes: each mute must lie inside the loop");
    }

    public LoopPoints(int startTick, int endTick) {
        this(startTick, endTick, List.of());
    }

    /** The tick where a muted channel rejoins the main stream, or {@code startTick} without mutes. */
    int rejoinTick(String lane) {
        int rejoin = startTick;
        for (var mute : entryMutes) if (mute.lane().equals(lane)) rejoin = Math.max(rejoin, mute.endTick());
        return rejoin;
    }
}
