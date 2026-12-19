package com.opensmpsdeck.studio;

import com.opensmpsdeck.project.NativeCommand;
import com.opensmpsdeck.project.NoteEvent;
import com.opensmpsdeck.project.Sequence;
import com.opensmpsdeck.project.TargetProfile;
import javafx.scene.Cursor;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.*;

/** Notes are linked source data, shown with pitch vertically and time horizontally. */
final class PianoRollView extends ViewportCanvas {
    static final int KEYBOARD=52, HEADER=26, NOTE_ROW=12;
    Sequence sequence;
    String selected;
    private final LinkedHashSet<String> additionalNotes = new LinkedHashSet<>();
    int ticksPerBeat=24, topPitch=76, bottomPitch=48;
    double scale=9;
    Consumer<String> commandSelection=ignored -> {};
    Consumer<String> selection=ignored -> {};
    Consumer<NoteEvent> edit=ignored -> {};
    Consumer<NoteEvent> addition=ignored -> {};
    BiConsumer<ContextMenuEvent, NoteEvent> onContext = (event, note) -> {};
    private final boolean readOnly;
    private NoteEvent dragging, ghost;
    private double pressX,pressY;
    private boolean resizing;
    private boolean revealPhrase;
    private Cursor lastCursor = Cursor.DEFAULT;

    PianoRollView() { this(false); }

    PianoRollView(boolean readOnly) {
        this.readOnly=readOnly;
        dimensions(1000,400);
        canvas.focusedProperty().addListener((o, a, b) -> draw());
        canvas.setOnMouseMoved(e -> applyCursor(cursorAt(e.getX(), e.getY())));
        canvas.setOnMouseExited(e -> applyCursor(Cursor.DEFAULT));
        canvas.setOnMousePressed(e -> {
            if (e.getButton() != MouseButton.PRIMARY) return;
            canvas.requestFocus();
            if(sequence!=null&&e.getY()>=HEADER-4&&e.getY()<=HEADER+9){
                var marker=sequence.commands().stream().filter(c->Math.abs(KEYBOARD+c.tick()*scale-offset-e.getX())<=5).findFirst();
                if(marker.isPresent()){commandSelection.accept(marker.get().id());return;}
            }
            NoteEvent note=hit(e.getX(),e.getY());
            boolean extend = !readOnly && note != null && (e.isShortcutDown() || e.isShiftDown());
            select(note, extend);
            if (readOnly || extend) return;
            dragging=note; ghost=note; pressX=e.getX(); pressY=e.getY();
            resizing=note!=null&&e.getX()>=KEYBOARD+(note.tick()+note.duration())*scale-offset-8;
            if(note==null&&e.getClickCount()==2&&sequence!=null&&e.getX()>KEYBOARD&&e.getY()>HEADER) {
                var noteHere = noteAt(e.getX(), e.getY());
                if (noteHere != null) addition.accept(noteHere);
            }
            draw();
        });
        canvas.setOnMouseDragged(e -> {
            if(dragging==null) return;
            int delta=snap((e.getX()-pressX)/scale);
            ghost=resizing?new NoteEvent(dragging.id(),dragging.tick(),(int)Math.clamp((long)dragging.duration()+delta,1,Integer.MAX_VALUE),dragging.pitch())
                    :new NoteEvent(dragging.id(),(int)Math.clamp((long)dragging.tick()+delta,0,Integer.MAX_VALUE),dragging.duration(),Math.clamp(dragging.pitch()-(int)Math.round((e.getY()-pressY)/NOTE_ROW),minPitch(),maxPitch()));
            draw();
        });
        canvas.setOnMouseReleased(e -> { if (e.getButton() != MouseButton.PRIMARY) return; canvas.requestFocus(); var change=ghost; dragging=null; ghost=null; if(change!=null) edit.accept(change); draw(); });
        if (!readOnly) canvas.setOnContextMenuRequested(event -> {
            if (sequence == null) return;
            if (event.isKeyboardTrigger()) {
                if (selected != null) onContext.accept(event, null);
                return;
            }
            var point = canvas.sceneToLocal(event.getSceneX(), event.getSceneY());
            if (point.getX() < KEYBOARD || point.getY() < HEADER) return;
            canvas.requestFocus();
            var note = hit(point.getX(), point.getY());
            if (note == null || !selected(note.id())) {
                select(note, false);
            } else if (!note.id().equals(selected)) {
                additionalNotes.remove(note.id());
                additionalNotes.add(selected);
                selected = note.id();
                selection.accept(selected);
                draw();
            }
            onContext.accept(event, note == null ? noteAt(point.getX(), point.getY()) : null);
        });
    }

    private void applyCursor(Cursor next) {
        if (next != lastCursor) {
            lastCursor = next;
            canvas.setCursor(next);
        }
    }

    Cursor cursorAt(double x, double y) {
        if (sequence == null) return Cursor.DEFAULT;
        if (y >= HEADER - 4 && y <= HEADER + 9 && x >= KEYBOARD) {
            boolean overMarker = sequence.commands().stream()
                    .anyMatch(c -> Math.abs(KEYBOARD + c.tick() * scale - offset - x) <= 5);
            if (overMarker) return Cursor.HAND;
        }
        if (readOnly) return Cursor.DEFAULT;
        NoteEvent note = hit(x, y);
        if (note == null) return Cursor.DEFAULT;
        if (x >= KEYBOARD + (note.tick() + note.duration()) * scale - offset - 8) return Cursor.E_RESIZE;
        return Cursor.OPEN_HAND;
    }

    static boolean isBlackKey(int midi) {
        return switch (Math.floorMod(midi, 12)) {
            case 1, 3, 6, 8, 10 -> true;
            default -> false;
        };
    }

    static int beatLabelStep(double pixelsPerBeat) {
        if (pixelsPerBeat <= 0) return 1;
        int step = 1;
        while (pixelsPerBeat * step < 28) step *= 2;
        return step;
    }

    Integer activePitch() {
        if (ghost != null) return ghost.pitch();
        if (sequence == null || selected == null) return null;
        for (NoteEvent note : sequence.notes()) {
            if (note.id().equals(selected)) return note.pitch();
        }
        return null;
    }

    private void select(NoteEvent note, boolean extend) {
        String id = note == null ? null : note.id();
        if (!extend) {
            additionalNotes.clear();
            selected = id;
        } else if (id.equals(selected)) {
            selected = additionalNotes.isEmpty() ? null : additionalNotes.removeLast();
        } else if (!additionalNotes.remove(id)) {
            if (selected != null) additionalNotes.add(selected);
            selected = id;
        }
        selection.accept(selected);
        draw();
    }

    private boolean selected(String id) {
        return id.equals(selected) || additionalNotes.contains(id);
    }

    List<NoteEvent> selectedNotes() {
        return sequence == null ? List.of() : sequence.notes().stream().filter(note -> selected(note.id())).toList();
    }

    List<NoteEvent> lassoNotes(javafx.geometry.Rectangle2D box) {
        if (sequence == null || box.getMaxX() <= KEYBOARD) return List.of();
        return sequence.notes().stream().filter(note -> {
            var shape = noteBounds(note);
            double left = Math.max(KEYBOARD, shape.getMinX());
            return shape.getMaxX() > left && box.intersects(left, shape.getMinY(), shape.getMaxX() - left, shape.getHeight());
        }).toList();
    }

    com.opensmpsdeck.headless.NoteHandoff.ViewRange lassoRange(javafx.geometry.Rectangle2D box) {
        Integer low = null, high = null;
        if (box.getMaxY() > HEADER) {
            low = pitchAt(Math.nextDown(box.getMaxY()));
            high = pitchAt(Math.max(HEADER, box.getMinY()));
        }
        return new com.opensmpsdeck.headless.NoteHandoff.ViewRange(tickAt(box.getMinX()), tickAt(box.getMaxX()),
                low, high, java.util.Map.of("ruler", "sequence", "pixelsPerTick", scale, "topPitch", topPitch, "bottomPitch", bottomPitch));
    }

    private double tickAt(double x) {
        return Math.clamp((Math.max(KEYBOARD, x) - KEYBOARD + offset) / scale, 0, sequence.lengthTicks());
    }

    private javafx.geometry.Rectangle2D noteBounds(NoteEvent note) {
        return new javafx.geometry.Rectangle2D(KEYBOARD + note.tick() * scale - offset,
                HEADER + (topPitch - note.pitch()) * NOTE_ROW + 1, Math.max(3, note.duration() * scale - 2), NOTE_ROW - 2);
    }

    void transpose(int semitones, TargetProfile profile, Consumer<String> status) {
        if (readOnly || sequence == null || selected == null) return;
        var note = sequence.notes().stream().filter(candidate -> candidate.id().equals(selected)).findFirst().orElse(null);
        if (note == null) return;
        boolean psg = sequence.type().equals("PSG");
        if (psg && usesNoise(sequence, note)) {
            status.accept("Transpose skipped · PSG noise note");
            return;
        }
        var range = psg ? profile.psg() : profile.fm();
        int pitch = note.pitch() + semitones;
        if (!range.contains(pitch)) {
            status.accept("Transpose refused · " + sequence.type() + " MIDI pitch must stay in "
                    + range.low() + "–" + range.high());
            return;
        }
        edit.accept(new NoteEvent(note.id(), note.tick(), note.duration(), pitch));
        var current = sequence.notes().stream()
                .anyMatch(candidate -> candidate.id().equals(note.id()) && candidate.pitch() == pitch);
        if (!current) return;
        double viewport = scroll.getViewportBounds().getHeight();
        double scrollable = contentHeight - viewport;
        if (scrollable > 0) {
            double y = HEADER + (topPitch - pitch) * NOTE_ROW;
            double top = scroll.getVvalue() * scrollable;
            if (y < top || y + NOTE_ROW > top + viewport)
                scroll.setVvalue(Math.clamp((y - viewport / 2) / scrollable, 0, 1));
        }
        status.accept("Transposed to " + noteName(pitch));
    }

    static boolean usesNoise(Sequence source, NoteEvent note) {
        var changes = source.commands().stream().filter(event -> event.command() == NativeCommand.PSG_NOISE)
                .sorted(java.util.Comparator.comparingInt(event -> event.tick())).toList();
        boolean noise = source.repeatState().equals("CARRY") && !changes.isEmpty()
                && changes.getLast().arguments().getFirst() != 0;
        for (var change : changes) {
            if (change.tick() >= note.tick() + note.duration()) break;
            if (change.tick() > note.tick() && noise) return true;
            noise = change.arguments().getFirst() != 0;
        }
        return noise;
    }

    void setSequence(Sequence source,String noteId,int beat) {
        if(sequence!=source){dragging=null;ghost=null;}
        boolean changed = source == null || sequence == null || !source.id().equals(sequence.id());
        if (changed || !Objects.equals(noteId, selected)) additionalNotes.clear();
        double previousOffset=changed ? 0 : offset;
        sequence=source; selected=noteId; ticksPerBeat=beat;
        topPitch=source==null?76:Math.min(117,Math.max(72,source.notes().stream().mapToInt(NoteEvent::pitch).max().orElse(72)+4));
        bottomPitch=source==null?48:Math.max(12,Math.min(48,source.notes().stream().mapToInt(NoteEvent::pitch).min().orElse(48)-4));
        dimensions(KEYBOARD+(source==null?beat*8.0:source.lengthTicks())*scale+24,HEADER+(topPitch-bottomPitch+1)*NOTE_ROW);
        double scrollable=Math.max(0,contentWidth-scroll.getViewportBounds().getWidth());
        scroll.setHvalue(scrollable==0?0:Math.clamp(previousOffset/scrollable,0,1));
        if (changed && !readOnly) revealPhrase = true;
        updateViewport();
    }

    // A bass line can sit several octaves below the top of the keyboard. Show the
    // phrase when switching sources, then leave the musician's own scroll position alone.
    @Override void settle() {
        if (!revealPhrase) return;
        double height = scroll.getViewportBounds().getHeight();
        if (height < NOTE_ROW) return;
        revealPhrase = false;
        if (sequence == null || sequence.notes().isEmpty() || contentHeight <= height) {
            scroll.setVvalue(0);
            return;
        }
        var range = sequence.notes().stream().mapToInt(NoteEvent::pitch).summaryStatistics();
        double top = HEADER + (topPitch - range.getMax()) * NOTE_ROW;
        double bottom = HEADER + (topPitch - range.getMin() + 1) * NOTE_ROW;
        double centre = bottom - top <= height ? (top + bottom) / 2
                : noteBounds(sequence.notes().getFirst()).getMinY() + NOTE_ROW / 2.0;
        scroll.setVvalue(bottom <= height ? 0 : Math.clamp((centre - height / 2) / (contentHeight - height), 0, 1));
    }
    private NoteEvent noteAt(double x, double y) {
        int tick = Math.max(0, snap((x - KEYBOARD + offset) / scale));
        return tick >= sequence.lengthTicks() ? null : new NoteEvent("note-" + UUID.randomUUID(), tick,
                Math.min(unit(), sequence.lengthTicks() - tick), pitchAt(y));
    }

    private int unit(){return Math.max(1,ticksPerBeat/4);}
    private int snap(double tick){return (int)Math.clamp(Math.round(tick/unit())*unit(),Integer.MIN_VALUE,Integer.MAX_VALUE);}
    private int pitchAt(double y){return Math.clamp(topPitch-(int)((y-HEADER)/NOTE_ROW),minPitch(),maxPitch());}
    private int minPitch(){return sequence!=null&&sequence.type().equals("PSG")?45:12;}
    private int maxPitch(){return sequence!=null&&sequence.type().equals("PSG")?117:106;}
    private NoteEvent hit(double x,double y) {
        if(sequence==null||x<KEYBOARD||y<HEADER) return null;
        double tick=(x-KEYBOARD+offset)/scale; int pitch=pitchAt(y);
        return sequence.notes().stream().filter(n->n.pitch()==pitch&&tick>=n.tick()&&tick<n.tick()+n.duration()).findFirst().orElse(null);
    }

    private static final Font RULER_BAR_FONT=Font.font("System",FontWeight.BOLD,11.5);
    private static final Font RULER_BEAT_FONT=Font.font("System",11);
    private static final Font HEADER_FONT=Font.font("System",FontWeight.BOLD,10);
    private static final Font KEY_FONT=Font.font("System",FontWeight.BOLD,10);
    private static final Color BACKGROUND=Color.web("#101722"),
            BLACK_KEY=Color.web("#111926"), WHITE_KEY=Color.web("#192434"), C_ROW=Color.web("#1d2a3d"),
            OCTAVE_LINE=Color.web("#384c66"), ROW_LINE=Color.web("#1f2c3c"),
            BAR_LINE=Color.web("#3a4e6a"), BEAT_LINE=Color.web("#253447"), SUB_LINE=Color.web("#162131"),
            RULER_BG=Color.web("#152030"), RULER_BORDER=Color.web("#2c3e55"),
            RULER_BAR_TICK=Color.web("#4c6482"), RULER_BEAT_TICK=Color.web("#2e4057"),
            BAR_LABEL=Color.web("#dce7f5"), BEAT_LABEL=Color.web("#7d93ad"),
            OUT_OF_BOUNDS=Color.web("#0a1019",0.60), END_BOUNDARY=Color.web("#465d7b"),
            FM_ROW_HIGHLIGHT=Color.web("#61d9b6",0.065), PSG_ROW_HIGHLIGHT=Color.web("#6399db",0.08),
            FM_NOTE=Color.web("#38a58e"), FM_NOTE_EDGE=Color.web("#6ae2c8"),
            FM_SELECTED=Color.web("#92f3dd"), FM_SELECTED_EDGE=Color.web("#f2fffb"),
            PSG_NOTE=Color.web("#3f7cc2"), PSG_NOTE_EDGE=Color.web("#76b2f2"),
            PSG_SELECTED=Color.web("#a2d2ff"), PSG_SELECTED_EDGE=Color.web("#f2f9ff"),
            NOTE_HIGHLIGHT=Color.web("#ffffff",0.20), NOTE_GRIP=Color.web("#0f1a24",0.45),
            GHOST_ORIGIN=Color.web("#9bb3ce",0.42), DRAG_EDGE=Color.web("#ffcb77"),
            COMMAND_LINE=Color.web("#ffcb77",.30), COMMAND=Color.web("#ffcb77"),
            COMMAND_HALO=Color.web("#101722"), COMMAND_CORE=Color.web("#fff7e0"),
            KEYBOARD_FILL=Color.web("#162130"), KEY_WHITE=Color.web("#263549"), KEY_WHITE_C=Color.web("#2e4059"),
            KEY_BLACK=Color.web("#0e1520"), KEY_BLACK_BEVEL=Color.web("#1e2b3e"),
            KEY_SEAM=Color.web("#101824"), KEY_HAIRLINE=Color.web("#1d293b"),
            KEY_ACTIVE_FM=Color.web("#215850"), KEY_ACTIVE_PSG=Color.web("#254c7a"),
            KEY_ACTIVE_FM_PIP=Color.web("#61d9b6"), KEY_ACTIVE_PSG_PIP=Color.web("#76b2f2"),
            OCTAVE_LABEL=Color.web("#d8e6f7"), ACTIVE_KEY_LABEL=Color.web("#f2fffc"),
            PITCH_LABEL=Color.web("#7f94b0"),
            FOCUS_ACCENT=Color.web("#61d9b6"), FOCUS_FRAME=Color.web("#61d9b6",0.48);
    private static final String[] NAMES={"C","C♯","D","D♯","E","F","F♯","G","G♯","A","A♯","B"};

    @Override void paint() {
        GraphicsContext g=canvas.getGraphicsContext2D();
        double w=canvas.getWidth(), h=canvas.getHeight();
        g.setFill(BACKGROUND); g.fillRect(0,0,w,h);
        boolean psg = sequence != null && sequence.type().equals("PSG");
        Integer activePitch = activePitch();
        double gridBottom = HEADER + (topPitch - bottomPitch + 1) * NOTE_ROW;

        // Horizontal pitch rows
        for(int pitch=topPitch;pitch>=bottomPitch;pitch--) {
            double y=HEADER+(topPitch-pitch)*NOTE_ROW;
            boolean black = isBlackKey(pitch);
            boolean isC = Math.floorMod(pitch, 12) == 0;
            g.setFill(black ? BLACK_KEY : isC ? C_ROW : WHITE_KEY);
            g.fillRect(KEYBOARD, y, Math.max(0, w - KEYBOARD), NOTE_ROW);
            if (activePitch != null && activePitch == pitch) {
                g.setFill(psg ? PSG_ROW_HIGHLIGHT : FM_ROW_HIGHLIGHT);
                g.fillRect(KEYBOARD, y, Math.max(0, w - KEYBOARD), NOTE_ROW);
            }
            double bottomY = Math.floor(y + NOTE_ROW) + .5;
            g.setStroke(isC ? OCTAVE_LINE : ROW_LINE);
            g.strokeLine(KEYBOARD, bottomY, w, bottomY);
        }

        if(sequence!=null) {
            double beatWidth = ticksPerBeat * scale;
            int stepUnit = unit();
            double subWidth = stepUnit * scale;
            long first=Math.max(0,(long)(offset/beatWidth));
            long last=Math.min((long)sequence.lengthTicks()/ticksPerBeat,(long)Math.ceil((offset+w)/beatWidth));

            if (!readOnly && subWidth >= 10) {
                long firstSub = Math.max(0, (long) Math.floor(offset / subWidth));
                long lastSub = Math.min((long) sequence.lengthTicks() / stepUnit,
                        (long) Math.ceil((offset + w) / subWidth));
                g.setStroke(SUB_LINE);
                for (long s = firstSub; s <= lastSub; s++) {
                    if ((s * stepUnit) % ticksPerBeat == 0) continue;
                    double rawX = KEYBOARD + s * subWidth - offset;
                    if (rawX < KEYBOARD || rawX > w) continue;
                    double sx = Math.floor(rawX) + .5;
                    g.strokeLine(sx, HEADER, sx, gridBottom);
                }
            }

            for(long b=first;b<=last;b++) {
                double rawX=KEYBOARD+(double)b*beatWidth-offset;
                if(rawX>w) break;
                if(rawX<KEYBOARD) continue;
                double x = Math.floor(rawX) + .5;
                g.setStroke(b%4==0?BAR_LINE:BEAT_LINE);
                g.strokeLine(x, HEADER, x, gridBottom);
            }

            // Shade beyond sequence end so loop length is unmistakable
            double endX = KEYBOARD + sequence.lengthTicks() * scale - offset;
            if (endX < w) {
                double shadeLeft = Math.max(KEYBOARD, endX);
                g.setFill(OUT_OF_BOUNDS);
                g.fillRect(shadeLeft, HEADER, w - shadeLeft, Math.max(0, gridBottom - HEADER));
                if (endX >= KEYBOARD) {
                    double ex = Math.floor(endX) + .5;
                    g.setStroke(END_BOUNDARY);
                    g.setLineWidth(1.5);
                    g.strokeLine(ex, HEADER, ex, gridBottom);
                    g.setLineWidth(1);
                }
            }

            // Notes
            Color fillNormal = psg ? PSG_NOTE : FM_NOTE;
            Color edgeNormal = psg ? PSG_NOTE_EDGE : FM_NOTE_EDGE;
            Color fillSelected = psg ? PSG_SELECTED : FM_SELECTED;
            Color edgeSelected = psg ? PSG_SELECTED_EDGE : FM_SELECTED_EDGE;
            for(NoteEvent n:sequence.notes()) {
                boolean moving = ghost != null && ghost.id().equals(n.id()) && !ghost.equals(n);
                if (moving) {
                    var orig = noteBounds(n);
                    if (orig.getMaxX() >= KEYBOARD && orig.getMinX() <= w) {
                        g.setStroke(GHOST_ORIGIN);
                        g.strokeRoundRect(orig.getMinX() + .5, orig.getMinY() + .5,
                                Math.max(1, orig.getWidth() - 1), Math.max(1, orig.getHeight() - 1), 3, 3);
                    }
                }
                NoteEvent note = ghost != null && ghost.id().equals(n.id()) ? ghost : n;
                var shape = noteBounds(note);
                if (shape.getMaxX() < KEYBOARD || shape.getMinX() > w) continue;
                boolean isSel = selected(note.id());
                g.setFill(isSel ? fillSelected : fillNormal);
                g.fillRoundRect(shape.getMinX(), shape.getMinY(), shape.getWidth(), shape.getHeight(), 3, 3);
                if (shape.getWidth() >= 6) {
                    g.setFill(NOTE_HIGHLIGHT);
                    g.fillRect(shape.getMinX() + 1.5, shape.getMinY() + 1, shape.getWidth() - 3, 1);
                }
                g.setStroke(moving ? DRAG_EDGE : isSel ? edgeSelected : edgeNormal);
                g.setLineWidth(isSel || moving ? 1.5 : 1);
                double inset = isSel || moving ? .75 : .5;
                g.strokeRoundRect(shape.getMinX() + inset, shape.getMinY() + inset,
                        Math.max(1, shape.getWidth() - inset * 2), Math.max(1, shape.getHeight() - inset * 2), 3, 3);
                g.setLineWidth(1);
                if (!readOnly && (isSel || shape.getWidth() >= 18) && shape.getWidth() >= 10) {
                    g.setFill(NOTE_GRIP);
                    g.fillRect(shape.getMaxX() - 3.5, shape.getMinY() + 2, 1.5, Math.max(2, shape.getHeight() - 4));
                }
            }
        }

        // Ruler bar over plot top
        g.setFill(RULER_BG);
        g.fillRect(KEYBOARD, 0, Math.max(0, w - KEYBOARD), HEADER);
        g.setStroke(RULER_BORDER);
        g.strokeLine(KEYBOARD, HEADER - .5, w, HEADER - .5);

        if (sequence != null) {
            double beatWidth = ticksPerBeat * scale;
            long first=Math.max(0,(long)(offset/beatWidth));
            long last=Math.min((long)sequence.lengthTicks()/ticksPerBeat,(long)Math.ceil((offset+w)/beatWidth));
            int step = beatLabelStep(beatWidth);
            double barBase = CanvasText.centeredBaseline(RULER_BAR_FONT, HEADER - 4) + 1;
            double beatBase = CanvasText.centeredBaseline(RULER_BEAT_FONT, HEADER - 4) + 1;
            for (long b = first; b <= last; b++) {
                double rawX = KEYBOARD + (double)b * beatWidth - offset;
                if (rawX > w) break;
                if (rawX < KEYBOARD) continue;
                double x = Math.floor(rawX) + .5;
                boolean bar = readOnly || b % 4 == 0;
                g.setStroke(bar ? RULER_BAR_TICK : RULER_BEAT_TICK);
                g.strokeLine(x, bar ? HEADER - 9 : HEADER - 5, x, HEADER);
                if (bar || b % step == 0) {
                    g.setFont(bar ? RULER_BAR_FONT : RULER_BEAT_FONT);
                    g.setFill(bar ? BAR_LABEL : BEAT_LABEL);
                    g.fillText(readOnly ? b + " s" : String.valueOf(b + 1), x + 4, bar ? barBase : beatBase);
                }
            }
        }

        // Stylized piano keyboard gutter painted over plot (avoids canvas clip)
        g.setFill(KEYBOARD_FILL);
        g.fillRect(0, 0, KEYBOARD, h);
        double keyBaseline = CanvasText.centeredBaseline(KEY_FONT, NOTE_ROW);
        for (int pitch = topPitch; pitch >= bottomPitch; pitch--) {
            double y = HEADER + (topPitch - pitch) * NOTE_ROW;
            boolean black = isBlackKey(pitch);
            int pc = Math.floorMod(pitch, 12);
            boolean isC = pc == 0;
            boolean isActive = activePitch != null && activePitch == pitch;

            if (isActive) {
                g.setFill(psg ? KEY_ACTIVE_PSG : KEY_ACTIVE_FM);
                g.fillRect(0, y, KEYBOARD - 1, NOTE_ROW);
                g.setFill(psg ? KEY_ACTIVE_PSG_PIP : KEY_ACTIVE_FM_PIP);
                g.fillRect(0, y, 3, NOTE_ROW);
                String name = noteName(pitch);
                g.setFont(KEY_FONT);
                g.setFill(ACTIVE_KEY_LABEL);
                double tw = CanvasText.width(name, KEY_FONT);
                g.fillText(name, Math.max(5, KEYBOARD - 5 - tw), y + keyBaseline);
            } else if (black) {
                g.setFill(KEY_WHITE);
                g.fillRect(30, y, KEYBOARD - 31, NOTE_ROW);
                g.setFill(KEY_BLACK);
                g.fillRect(0, y + 1, 30, NOTE_ROW - 2);
                g.setStroke(KEY_BLACK_BEVEL);
                g.strokeLine(29.5, y + 1, 29.5, y + NOTE_ROW - 1);
                g.strokeLine(0, Math.floor(y + NOTE_ROW - 1) + .5, 29.5, Math.floor(y + NOTE_ROW - 1) + .5);
            } else {
                g.setFill(isC ? KEY_WHITE_C : KEY_WHITE);
                g.fillRect(0, y, KEYBOARD - 1, NOTE_ROW);
                double bottomY = Math.floor(y + NOTE_ROW) + .5;
                g.setStroke(isC || pc == 5 ? KEY_SEAM : KEY_HAIRLINE);
                g.strokeLine(0, bottomY, KEYBOARD - 1, bottomY);
                if (isC) {
                    String name = noteName(pitch);
                    g.setFont(KEY_FONT);
                    g.setFill(OCTAVE_LABEL);
                    double tw = CanvasText.width(name, KEY_FONT);
                    g.fillText(name, Math.max(4, KEYBOARD - 5 - tw), y + keyBaseline);
                }
            }
        }

        // Top-left PITCH header cell
        g.setFill(RULER_BG);
        g.fillRect(0, 0, KEYBOARD, HEADER);
        g.setFont(HEADER_FONT);
        g.setFill(PITCH_LABEL);
        g.fillText("PITCH", 8, CanvasText.centeredBaseline(HEADER_FONT, HEADER) + 1);
        g.setStroke(RULER_BORDER);
        g.strokeLine(0, HEADER - .5, KEYBOARD, HEADER - .5);
        g.strokeLine(KEYBOARD - .5, 0, KEYBOARD - .5, h);

        // Timed command markers drawn after gutter so tick-0 diamonds stay unclipped
        if (sequence != null && !sequence.commands().isEmpty()) {
            var counts = new HashMap<Integer, Integer>();
            for (var command : sequence.commands()) counts.merge(command.tick(), 1, Integer::sum);
            for (var entry : counts.entrySet()) {
                double rawX = KEYBOARD + entry.getKey() * scale - offset;
                if (rawX < KEYBOARD || rawX > w) continue;
                double px = Math.floor(rawX) + .5;
                g.setStroke(COMMAND_LINE);
                g.strokeLine(px, HEADER, px, gridBottom);
                double cy = HEADER + 3.5;
                double leftTip = Math.max(KEYBOARD + .5, px - 4.5);
                double rightTip = Math.min(w - .5, px + 4.5);
                double center = Math.max(KEYBOARD + 3.5, px);
                double[] xs = {center, Math.max(rightTip, center + 3.5), center, leftTip};
                double[] ys = {cy - 4.5, cy, cy + 4.5, cy};
                g.setFill(COMMAND);
                g.fillPolygon(xs, ys, 4);
                g.setStroke(COMMAND_HALO);
                g.strokePolygon(xs, ys, 4);
                if (entry.getValue() > 1) {
                    g.setFill(COMMAND_CORE);
                    g.fillOval(center - 1.5, cy - 1.5, 3, 3);
                }
            }
        }

        if (canvas.isFocused()) {
            g.setFill(FOCUS_ACCENT);
            g.fillRect(0, 0, w, 2);
            g.setStroke(FOCUS_FRAME);
            g.strokeRect(.5, .5, Math.max(0, w - 1), Math.max(0, h - 1));
        }
    }
    static String noteName(int midi) {return NAMES[midi%12]+(midi/12-1);}
}
