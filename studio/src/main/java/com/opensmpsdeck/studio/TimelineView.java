package com.opensmpsdeck.studio;

import com.opensmpsdeck.project.*;
import com.opensmpsdeck.project.Sequence;
import javafx.scene.Cursor;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import java.util.*;
import java.util.function.*;

/** Clip arrangement on positional hardware lanes; right-edge drag repeats source. */
final class TimelineView extends ViewportCanvas {
    static final int GUTTER=104, RULER=40, ROW=52;
    static final List<String> LANES=List.of("FM1","FM2","FM3","FM4","FM5","PSG1","PSG2","PSG3","DAC");
    private static final Font FONT=Font.font("System",12.5);
    private static final Font FONT_BOLD=Font.font("System",FontWeight.BOLD,12.5);
    private static final Font RULER_BAR_FONT=Font.font("System",FontWeight.BOLD,12);
    private static final Font RULER_BEAT_FONT=Font.font("System",11);
    private static final Font HEADER_FONT=Font.font("System",FontWeight.BOLD,10.5);
    private static final Font PILL_FONT=Font.font("System",FontWeight.BOLD,11);
    private static final Color BACKGROUND=Color.web("#101722"), EVEN_ROW=Color.web("#131c29"), ODD_ROW=Color.web("#101824"),
            ALT_BAR=Color.web("#ffffff",0.018), LANE_HIGHLIGHT=Color.web("#61d9b6",0.045),
            ROW_LINE=Color.web("#212f42"), BANK_LINE=Color.web("#31455f"),
            BAR_LINE=Color.web("#33465f"), BEAT_LINE=Color.web("#1d2a3b"), SUB_BEAT_LINE=Color.web("#162131"),
            RULER_BG=Color.web("#152030"), RULER_BORDER=Color.web("#2c3e55"),
            RULER_BAR_TICK=Color.web("#4c6482"), RULER_BEAT_TICK=Color.web("#2e4057"),
            BAR_LABEL=Color.web("#dce7f5"), BEAT_LABEL=Color.web("#6f84a0"),
            GROUP_SHADE=Color.web("#171426",.94), GROUP_EDGE=Color.web("#9476ca"),
            LOOP=Color.web("#ffcb77",.12), LOOP_BAR=Color.web("#ffcb77",.80), PLAYHEAD=Color.web("#ffcb77"),
            PLAYHEAD_EDGE=Color.web("#101722"),
            GUTTER_FILL=Color.web("#15202f"), GUTTER_SELECTED=Color.web("#1c2b3e"), GUTTER_SILENCED=Color.web("#121a27"),
            GUTTER_LABEL=Color.web("#7f94b0"), LANE_ACTIVE=Color.web("#effcf8"),
            LANE_LABEL=Color.web("#a6b8ce"), LANE_MUTED_LABEL=Color.web("#5d7088"),
            PILL_BG=Color.web("#1c293b"), PILL_BORDER=Color.web("#2e4159"), PILL_TEXT=Color.web("#8ea2bc"),
            SOLO_BG=Color.web("#1d5a50"), SOLO=Color.web("#5cddbc"), SOLO_TEXT=Color.web("#ecfffb"),
            MUTE_BG=Color.web("#584220"), MUTE=Color.web("#ffcb77"), MUTE_TEXT=Color.web("#fff6e0"),
            SILENCED_VEIL=Color.web("#0b111b",0.46),
            GROUP_LINE_ACTIVE=Color.web("#e7ddff"), GROUP_LINE=Color.web("#9c80dc"),
            GROUP_CHILD=Color.web("#7d5eb8",.36), GROUP_CHILD_LINE=Color.web("#bda1f5",.72),
            GROUP_HEADER_ACTIVE=Color.web("#664896"), GROUP_HEADER=Color.web("#483668"),
            GROUP_HEADER_RULE=Color.web("#bda1f5",.35), GROUP_REPEAT=Color.web("#bda1f5",.55),
            GROUP_TITLE=Color.web("#f4efff"), AGENT_NOTE=Color.web("#b4a1ff"), HUMAN_NOTE=Color.web("#ffcb77"),
            DAC_FILL=Color.web("#583f2b"), DAC_FILL_ACTIVE=Color.web("#684b34"), DAC_HEADER=Color.web("#6e4f36"),
            FM_FILL=Color.web("#1f534d"), FM_FILL_ACTIVE=Color.web("#26655d"), FM_HEADER=Color.web("#2a6d64"),
            PSG_FILL=Color.web("#23446c"), PSG_FILL_ACTIVE=Color.web("#2a5282"), PSG_HEADER=Color.web("#2e588a"),
            CLIP_HEADER_RULE=Color.web("#ffffff",0.10),
            ACTIVE_EDGE=Color.web("#d8fff3"), GHOST_ORIGIN=Color.web("#90a8c4",0.35),
            DAC_EDGE=Color.web("#e7ab69"), FM_EDGE=Color.web("#48bca1"), PSG_EDGE=Color.web("#6399db"),
            REPEAT_LINE=Color.web("#c7f3ea",0.38), TRIGGER=Color.web("#ffd39b"), TRIGGER_HEAD=Color.web("#fff0d6"),
            FM_NOTE=Color.web("#9cf2d9",0.82), PSG_NOTE=Color.web("#bad9ff",0.82),
            CLIP_TITLE=Color.web("#eefaf7"), HANDLE=Color.web("#d4f3ef",0.58), HANDLE_ACTIVE=Color.web("#f2fffc",0.92),
            FOCUS_ACCENT=Color.web("#61d9b6"), FOCUS_FRAME=Color.web("#61d9b6",0.48);
    StudioProject project;
    String selected;
    String selectedLane="FM1";
    boolean laneSelected;
    double scale=5;
    double playhead=-1;
    Runnable openNotes=()->{};
    Runnable openGroup=()->{};
    final Set<String> selectedIds = new LinkedHashSet<>();
    private String parentId;
    long origin;
    private List<Clip> clips = List.of(), backdrop = List.of();
    private Map<String, GroupBlock> blocks = Map.of();
    private List<GroupBlock> topmostFirst = List.of();
    private GroupArrangement resolver;
    Consumer<String> selection=ignored -> {};
    Consumer<Placement> edit=ignored -> {};
    Predicate<Placement> placement=ignored -> false;
    final ReferenceLane referenceLane = new ReferenceLane();
    ReviewTransport.Lanes monitor = new ReviewTransport.Lanes();
    Runnable maskChanged = () -> {};
    DoubleConsumer seek = ignored -> {};
    Consumer<ReviewTransport.Range> chooseLoop = ignored -> {};
    Consumer<ReviewNote> openReviewNote = ignored -> {};
    private List<ReviewNote> reviewNotes = List.of();
    private ReviewTransport.Range loop, loopDrag;
    private Double rangeStart;
    private AudioReference reference;
    private final boolean readOnly;
    java.util.function.BiConsumer<javafx.scene.input.ContextMenuEvent, Double> onContext = (event, time) -> {};
    private Placement dragging, ghost;
    private double pressX;
    private boolean resizing;
    private Cursor lastCursor = Cursor.DEFAULT;

    TimelineView() { this(false); }

    TimelineView(boolean readOnly) {
        this.readOnly=readOnly;
        dimensions(1400,RULER+LANES.size()*ROW+20);
        referenceLane.loaded = () -> setProject(project, selected);
        canvas.focusedProperty().addListener((o, a, b) -> draw());
        canvas.setOnMouseMoved(e -> applyCursor(cursorAt(e.getX(), e.getY())));
        canvas.setOnMouseExited(e -> applyCursor(Cursor.DEFAULT));
        canvas.setOnMousePressed(e -> {
            if (e.getButton() != MouseButton.PRIMARY) return;
            canvas.requestFocus();
            if (e.getX() >= GUTTER) {
                if (e.getY() < RULER && e.isShiftDown()) {
                    rangeStart = secondsAt(e.getX());
                    return;
                }
                var note = markerAt(e.getX(), e.getY());
                if (note != null) {
                    openReviewNote.accept(note);
                    return;
                }
                if (e.getY() < RULER) {
                    laneSelected = false;
                    seek.accept(secondsAt(e.getX()));
                    return;
                }
            }
            laneSelected = e.getY() >= RULER && e.getY() < RULER + LANES.size() * ROW;
            selectedLane=laneAt(e.getY());
            if (e.getY() >= RULER && e.getY() < RULER + LANES.size() * ROW
                    && e.getX() >= 53 && e.getX() < GUTTER) {
                monitor.toggle(selectedLane, e.getX() < 77);
                maskChanged.run();
                draw();
                return;
            }
            Placement item=hit(e.getX(),e.getY());
            String id=item==null?null:item.id();
            boolean toggle = !readOnly && (e.isShortcutDown() || e.isShiftDown());
            if (toggle && id != null) {
                if (!selectedIds.add(id)) selectedIds.remove(id);
                selected = selectedIds.contains(id) ? id : selectedIds.stream().reduce((a,b)->b).orElse(null);
            } else {
                selectOnly(id);
            }
            selection.accept(selected);
            if (readOnly || toggle) {draw();return;}
            resizing=item!=null && e.getX()>=tickX(item.endTick())-10;
            boolean canDrag=item instanceof Clip || item instanceof GroupPlacement group
                    && (resizing || blocks.get(group.id()).headerAt(e.getY()));
            dragging=canDrag ? item : null; ghost=dragging; pressX=e.getX();
            draw();
        });
        canvas.setOnMouseDragged(e -> {
            if (rangeStart != null) {
                double current = secondsAt(e.getX());
                loopDrag = range(current);
                draw();
                return;
            }
            if(dragging==null) return;
            int delta=snap((e.getX()-pressX)/scale);
            int start = resizing ? dragging.startTick() : (int)Math.clamp((long)dragging.startTick()+delta,0,Integer.MAX_VALUE);
            int length = resizing ? (int)Math.clamp((long)dragging.lengthTicks()+delta,1,Integer.MAX_VALUE) : dragging.lengthTicks();
            ghost = switch (dragging) {
                case Clip clip -> new Clip(clip.id(), clip.sequenceId(), resizing ? clip.lane() : laneAt(e.getY()), start, length);
                case GroupPlacement group -> new GroupPlacement(group.id(), group.groupId(), start, length);
            };
            draw();
        });
        canvas.setOnMouseReleased(e -> {
            if (e.getButton() != MouseButton.PRIMARY) return;
            canvas.requestFocus();
            if (rangeStart != null) {
                var range = range(secondsAt(e.getX()));
                rangeStart = null;
                loopDrag = null;
                if (range != null) chooseLoop.accept(range);
                draw();
                return;
            }
            Placement changed=ghost;
            Placement initial=dragging;
            dragging=null; ghost=null;
            if(changed!=null && !changed.equals(initial)) edit.accept(changed);
            draw();
        });
        canvas.setOnMouseClicked(e->{
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount()==2 && e.isStillSincePress() && selected!=null) {
                if (blocks.containsKey(selected)) openGroup.run(); else openNotes.run();
            }
        });
        if(readOnly)return;
        canvas.setOnContextMenuRequested(event -> {
            if (event.isKeyboardTrigger()) return;
            var point = canvas.sceneToLocal(event.getSceneX(), event.getSceneY());
            if (point.getX() < GUTTER) return;
            canvas.requestFocus();
            var item = hit(point.getX(), point.getY());
            String id = item == null ? null : item.id();
            if (!java.util.Objects.equals(selected, id)) {
                if (selectedIds.contains(id)) selected = id;
                else selectOnly(id);
                selection.accept(selected);
            }
            onContext.accept(event, secondsAt(point.getX()));
        });
        canvas.setOnDragOver(e -> {
            if(e.getDragboard().hasString() && validDropPosition(e.getX(), e.getY())) {
                String value=e.getDragboard().getString();
                if (value.startsWith("smps-group:") || value.startsWith("smps-sequence:"))
                    e.acceptTransferModes(TransferMode.COPY);
            }
            e.consume();
        });
        canvas.setOnDragDropped(e -> {
            Placement item=decodeDrop(e.getDragboard().getString(), e.getX(), e.getY());
            e.setDropCompleted(item != null && placement.test(item));
            e.consume();
        });
    }

    private void applyCursor(Cursor next) {
        if (next != lastCursor) {
            lastCursor = next;
            canvas.setCursor(next);
        }
    }

    Cursor cursorAt(double x, double y) {
        if (project == null) return Cursor.DEFAULT;
        if (y >= RULER && y < RULER + LANES.size() * ROW && x >= 53 && x < GUTTER) return Cursor.HAND;
        if (x >= GUTTER && y < RULER) return Cursor.HAND;
        if (x >= GUTTER && markerAt(x, y) != null) return Cursor.HAND;
        Placement item = hit(x, y);
        if (item == null || readOnly) return Cursor.DEFAULT;
        if (x >= tickX(item.endTick()) - 10) return Cursor.E_RESIZE;
        if (item instanceof Clip || item instanceof GroupPlacement group && blocks.get(group.id()).headerAt(y))
            return Cursor.OPEN_HAND;
        return Cursor.DEFAULT;
    }

    boolean laneSilenced(String lane) {
        if (monitor.muted(lane)) return true;
        for (String candidate : LANES) {
            if (monitor.soloed(candidate)) return !monitor.soloed(lane);
        }
        return false;
    }

    static int barLabelStep(double pixelsPerBar) {
        if (pixelsPerBar <= 0) return 1;
        int step = 1;
        while (pixelsPerBar * step < 34) step *= 2;
        return step;
    }

    static double notePreviewY(int pitch, int minPitch, int maxPitch, double top, double bottom) {
        double span = Math.max(12, maxPitch - minPitch);
        double center = (minPitch + maxPitch) / 2.0;
        double low = center - span / 2.0;
        double ratio = Math.clamp((pitch - low) / span, 0, 1);
        return bottom - ratio * (bottom - top);
    }

    private static Color laneAccent(String lane) {
        if (lane.startsWith("PSG")) return PSG_EDGE;
        if (lane.equals("DAC")) return DAC_EDGE;
        return FM_EDGE;
    }

    private boolean validDropPosition(double x, double y) {
        if (project == null || x < GUTTER || y < RULER || y >= RULER + LANES.size()*ROW) return false;
        return parentId == null || x >= tickX(0) && x < tickX(GroupArrangement.source(project,parentId).lengthTicks());
    }

    private Placement decodeDrop(String value, double x, double y) {
        if (value == null || !validDropPosition(x,y)) return null;
        int tick = Math.max(0, snap((x-GUTTER+offset)/scale-origin));
        if (value.startsWith("smps-group:")) {
            String id = value.substring("smps-group:".length());
            return project.groupSequences().stream().filter(group -> group.id().equals(id)).findFirst()
                    .map(group -> new GroupPlacement("group-" + UUID.randomUUID(), id, tick, group.lengthTicks())).orElse(null);
        }
        if (!value.startsWith("smps-sequence:")) return null;
        String id = value.substring("smps-sequence:".length());
        Sequence source = sequence(id);
        return source == null ? null : new Clip("clip-" + UUID.randomUUID(), id, laneAt(y), tick, source.lengthTicks());
    }

    void selectOnly(String id) {
        selected = id;
        selectedIds.clear();
        if (id != null) selectedIds.add(id);
    }

    void setProject(StudioProject value,String selectedId) {
        setArrangement(value, selectedId, parentId, origin);
    }

    void setArrangement(StudioProject value, String selectedId, String parent, long start) {
        if (project!=value || !Objects.equals(parentId, parent) || origin != start) {
            dragging=null; ghost=null; rangeStart=null; loopDrag=null;
            resolver = value == null ? null : new GroupArrangement(value);
            clips = value == null ? List.of() : GroupArrangement.clips(value, parent);
            var next = new LinkedHashMap<String, GroupBlock>();
            if (value != null)
                for (var item : GroupArrangement.placements(value, parent)) next.put(item.id(), block(value, item));
            blocks = next;
            topmostFirst = new ArrayList<>(next.values()).reversed();
            backdrop = parent == null ? List.of() : GroupArrangement.flatten(value);
        }
        double previousOffset=offset;
        project=value; parentId=parent; origin=start;
        if (!Objects.equals(selected, selectedId)) selectOnly(selectedId);
        selectedIds.removeIf(id -> !blocks.containsKey(id) && clips.stream().noneMatch(clip -> clip.id().equals(id)));
        if(project==null){updateViewport();return;}
        long end=GroupArrangement.endTick(project);
        if (parentId != null) end = Math.max(end, origin+GroupArrangement.source(project,parentId).lengthTicks());
        double minimum=project.ticksPerBeat()*(readOnly?8.0:32.0);
        double reviewEnd = reviewNotes.stream().mapToDouble(n -> n.endSeconds() == null ? n.startSeconds() : n.endSeconds())
                .max().orElse(0);
        if (reference != null && referenceLane.wave() != null) {
            reviewEnd = Math.max(reviewEnd, reference.offsetSeconds() + referenceLane.wave().duration());
        }
        double reviewTicks = Math.min(ReviewTransport.tickAt(readOnly ? null : project, reviewEnd), 10_000_000 / scale);
        dimensions(GUTTER+(Math.max(Math.max(minimum,end), reviewTicks)+project.ticksPerBeat()*4.0)*scale,
                RULER+LANES.size()*ROW+20);
        double scrollable=Math.max(0,contentWidth-scroll.getViewportBounds().getWidth());
        scroll.setHvalue(scrollable==0?0:Math.clamp(previousOffset/scrollable,0,1));
        updateViewport();
    }
    void review(java.nio.file.Path file, AudioReference ref, List<ReviewNote> notes) {
        reference = ref;
        reviewNotes = notes.stream().filter(ReviewNote::isOpen).toList();
        referenceLane.source(file, ref);
        setProject(project, selected);
    }

    void setLoop(ReviewTransport.Range range) {
        loop = range;
        draw();
    }

    void reveal(double seconds) {
        double x = ReviewTransport.tickAt(readOnly ? null : project, seconds) * scale;
        double width = canvas.getWidth() - GUTTER;
        double scrollable = Math.max(0, contentWidth - canvas.getWidth());
        if ((x < offset || x > offset + width) && scrollable > 0) {
            scroll.setHvalue(Math.clamp((x - width / 4) / scrollable, 0, 1));
        }
    }

    private double ticksPerSecond() {
        return readOnly ? 60 : ReviewTransport.ticksPerSecond(project);
    }

    private double secondsAt(double x) {
        return ReviewTransport.secondsAt(readOnly ? null : project, Math.max(0, (x - GUTTER + offset) / scale));
    }

    private double reviewX(double seconds) {
        return GUTTER + ReviewTransport.tickAt(readOnly ? null : project, seconds) * scale - offset;
    }

    private ReviewTransport.Range range(double other) {
        return Math.abs(other - rangeStart) < .01 ? null
                : new ReviewTransport.Range(Math.min(other, rangeStart), Math.max(other, rangeStart));
    }

    private ReviewNote markerAt(double x, double y) {
        for (var note : reviewNotes) {
            int row = LANES.indexOf(note.laneId() == null ? "" : note.laneId());
            if ((y < RULER || row >= 0 && y >= RULER + row * ROW && y < RULER + (row + 1) * ROW)
                    && Math.abs(reviewX(note.startSeconds()) - x) <= 6) return note;
        }
        return null;
    }

    private int snapUnit() { return project==null?6:Math.max(1,project.ticksPerBeat()/4); }
    private int snap(double ticks) { return (int)Math.clamp(Math.round(ticks/snapUnit())*snapUnit(),Integer.MIN_VALUE,Integer.MAX_VALUE); }
    private String laneAt(double y) { return LANES.get(Math.clamp((int)((y-RULER)/ROW),0,LANES.size()-1)); }
    private Sequence sequence(String id) { return project==null?null:project.sequences().stream().filter(s->s.id().equals(id)).findFirst().orElse(null); }
    private double tickX(long tick) { return GUTTER+(origin+tick)*scale-offset; }

    private Placement hit(double x,double y) {
        if(project==null || y<RULER || y>=RULER+LANES.size()*ROW || x<GUTTER) return null;
        double tick=(x-GUTTER+offset)/scale-origin;
        int row = LANES.indexOf(laneAt(y));
        for (var block : topmostFirst) {
            if (tick < block.item.startTick() || tick >= block.item.endTick()) continue;
            boolean edge = row >= block.firstRow && row <= block.lastRow && x >= tickX(block.item.endTick())-10;
            if (block.headerAt(y) || edge) return block.item;
        }
        String lane = LANES.get(row);
        for (Clip clip : clips) if (contains(clip,lane,tick)) return clip;
        for (var block : topmostFirst) {
            if (tick < block.item.startTick() || tick >= block.item.endTick()) continue;
            for (Clip clip : block.content) if (contains(clip,lane,tick)) return block.item;
        }
        return null;
    }

    private static boolean contains(Clip clip, String lane, double tick) {
        return clip.lane().equals(lane) && tick>=clip.startTick() && tick<clip.endTick();
    }

    private record GroupBlock(GroupPlacement item, GroupSequence source, List<Clip> content, int firstRow, int lastRow) {
        double top() { return RULER+firstRow*ROW+5; }
        boolean headerAt(double y) { return y>=top() && y<top()+22; }
    }

    private GroupBlock block(StudioProject project, GroupPlacement item) {
        GroupSequence source = GroupArrangement.source(project, item.groupId());
        List<Clip> content = resolver.expand(item);
        int first = content.stream().mapToInt(c -> LANES.indexOf(c.lane())).min().orElse(0);
        int last = content.stream().mapToInt(c -> LANES.indexOf(c.lane())).max().orElse(first);
        return new GroupBlock(item, source, content, first, last);
    }

    private void drawGroup(GraphicsContext g, GroupBlock block) {
        boolean moving = ghost instanceof GroupPlacement changed && changed.id().equals(block.item.id())
                && !changed.equals(block.item);
        if (moving) {
            double ox = tickX(block.item.startTick()), oend = tickX((long)block.item.startTick() + block.item.lengthTicks());
            double top = block.top(), bottom = RULER + (block.lastRow + 1) * ROW - 5;
            g.setStroke(GHOST_ORIGIN);
            g.strokeRoundRect(ox + .5, top + .5, Math.max(1, oend - ox - 1), bottom - top - 1, 6, 6);
        }
        GroupPlacement item = ghost instanceof GroupPlacement changed && changed.id().equals(block.item.id())
                ? changed : block.item;
        double x = tickX(item.startTick()), end = tickX((long)item.startTick()+item.lengthTicks());
        double left = Math.max(GUTTER,x), right = Math.min(canvas.getWidth(),end);
        if (right <= left) return;
        double top = block.top(), bottom = RULER+(block.lastRow+1)*ROW-5;
        double header = 22;
        boolean active = selectedIds.contains(item.id());
        Color line = active ? GROUP_LINE_ACTIVE : GROUP_LINE;
        g.setFill(GROUP_CHILD);
        g.setStroke(GROUP_CHILD_LINE);
        for (Clip child : block.content) {
            double childStartX = tickX((long)child.startTick()+item.startTick()-block.item.startTick());
            double a = Math.max(left + 1, childStartX);
            double b = Math.min(Math.min(end - 1, right), childStartX + child.lengthTicks()*scale);
            if (b <= a) continue;
            double y = RULER+LANES.indexOf(child.lane())*ROW;
            double barTop = y == RULER + block.firstRow * ROW ? top + header + 2 : y + 8;
            double barBottom = y + ROW - 8;
            if (barBottom > barTop) {
                g.setFill(GROUP_CHILD);
                g.fillRoundRect(a, barTop, b - a, barBottom - barTop, 4, 4);
                g.setStroke(GROUP_CHILD_LINE);
                g.strokeLine(a + 2, barBottom - 2.5, b - 2, barBottom - 2.5);
                Sequence childSeq = sequence(child.sequenceId());
                if (childSeq != null && barBottom - barTop >= 12) {
                    drawGroupChildNotes(g, childSeq, child, childStartX, a + 2, b - 2, barTop + 3, barBottom - 5);
                }
            }
        }
        g.setFill(active ? GROUP_HEADER_ACTIVE : GROUP_HEADER);
        g.fillRoundRect(left, top, right - left, header, 6, 6);
        if (bottom - top > header + 4) {
            g.fillRect(left, top + header - 6, right - left, 6);
        }
        g.setStroke(GROUP_HEADER_RULE);
        g.strokeLine(left, Math.floor(top + header) + .5, right, Math.floor(top + header) + .5);
        g.setStroke(line);
        g.setLineWidth(active ? 1.75 : 1);
        g.strokeRoundRect(x + .5, top + .5, Math.max(1, end - x - 1), bottom - top - 1, 6, 6);
        g.setLineWidth(1);
        double period = block.source.lengthTicks()*scale;
        double first = Math.max(1,Math.ceil((left-x)/period));
        g.setStroke(GROUP_REPEAT);
        for (double boundary=x+first*period; boundary<right; boundary+=period) {
            double bx = Math.floor(boundary) + .5;
            g.strokeLine(bx, top + 1, bx, bottom - 1);
        }
        g.setFill(GROUP_TITLE);
        g.setFont(FONT_BOLD);
        double titleReserve = !readOnly && end - 10 < right ? 18 : 10;
        g.fillText(CanvasText.fit(block.source.name(), FONT_BOLD, right - left - titleReserve),
                left + 8, top + CanvasText.centeredBaseline(FONT_BOLD, header));
        if (!readOnly && end - 7 < right && end - 7 >= left) {
            g.setFill(active ? HANDLE_ACTIVE : line);
            g.fillRoundRect(end - 7, top + 5, 2.5, 12, 2, 2);
        }
    }

    @Override void paint() {
        GraphicsContext g=canvas.getGraphicsContext2D();
        double w=canvas.getWidth(), h=canvas.getHeight();
        g.setFill(BACKGROUND); g.fillRect(0,0,w,h);
        var shownLoop = loopDrag == null ? loop : loopDrag;
        referenceLane.viewport(w, offset, scale * ticksPerSecond(), ReviewTransport.secondsAt(readOnly ? null : project, playhead), shownLoop);
        if(project==null) return;

        double lanesBottom = RULER + LANES.size() * ROW;
        for(int row=0;row<LANES.size();row++) {
            double rowTop = RULER + row * ROW;
            g.setFill(row%2==0?EVEN_ROW:ODD_ROW);
            g.fillRect(GUTTER, rowTop, Math.max(0, w - GUTTER), ROW);
            if (laneSelected && LANES.get(row).equals(selectedLane)) {
                g.setFill(LANE_HIGHLIGHT);
                g.fillRect(GUTTER, rowTop, Math.max(0, w - GUTTER), ROW);
            }
        }

        int beat=project.ticksPerBeat();
        double beatWidth = beat * scale;
        double barWidth = readOnly ? beatWidth : beatWidth * 4.0;
        long first=Math.max(0,(long)Math.floor(offset/beatWidth));
        long last=(long)Math.ceil((offset+w)/beatWidth);
        if (!readOnly) {
            long firstBar = Math.max(0, first / 4);
            long lastBar = last / 4 + 1;
            g.setFill(ALT_BAR);
            for (long bar = firstBar; bar <= lastBar; bar++) {
                if ((bar & 1) == 0) continue;
                double x0 = Math.max(GUTTER, GUTTER + bar * barWidth - offset);
                double x1 = Math.min(w, GUTTER + (bar + 1) * barWidth - offset);
                if (x1 > x0) g.fillRect(x0, RULER, x1 - x0, lanesBottom - RULER);
            }
        }

        for(int row=0;row<LANES.size();row++) {
            double lineY = Math.floor(RULER + (row + 1) * ROW) + .5;
            boolean bankBreak = row == 4 || row == 7;
            g.setStroke(bankBreak ? BANK_LINE : ROW_LINE);
            g.strokeLine(GUTTER, lineY, w, lineY);
        }

        boolean showSubBeat = !readOnly && beatWidth >= 64;
        for(long b=first;b<=last;b++) {
            double rawX = GUTTER + (double)b * beatWidth - offset;
            if (showSubBeat) {
                double halfX = Math.floor(rawX + beatWidth * 0.5) + .5;
                if (halfX >= GUTTER && halfX <= w) {
                    g.setStroke(SUB_BEAT_LINE);
                    g.strokeLine(halfX, RULER, halfX, lanesBottom);
                }
            }
            if(rawX < GUTTER) continue;
            double x = Math.floor(rawX) + .5;
            boolean bar=readOnly||b%4==0;
            g.setStroke(bar?BAR_LINE:BEAT_LINE);
            g.strokeLine(x, RULER, x, lanesBottom);
        }

        if (parentId != null) {
            g.save(); g.setGlobalAlpha(.26);
            for (Clip clip : backdrop) drawClip(g,clip,0,false,false);
            g.restore();
            double x = Math.max(GUTTER,tickX(0));
            double end = Math.min(w,tickX(GroupArrangement.source(project,parentId).lengthTicks()));
            if (end > x) {
                g.setFill(GROUP_SHADE); g.fillRect(x,RULER,end-x,lanesBottom-RULER);
                g.setStroke(GROUP_EDGE);
                g.strokeLine(Math.floor(x)+.5,RULER,Math.floor(x)+.5,lanesBottom);
                g.strokeLine(Math.floor(end)+.5,RULER,Math.floor(end)+.5,lanesBottom);
            }
        }
        for (Clip clip : clips) {
            boolean moving = ghost instanceof Clip moved && clip.id().equals(moved.id()) && !moved.equals(clip);
            if (moving) drawClipGhostOrigin(g, clip, origin);
            Clip drawn = ghost instanceof Clip moved && clip.id().equals(moved.id()) ? moved : clip;
            drawClip(g, drawn, origin, true, moving);
        }
        for (var block : blocks.values()) drawGroup(g,block);

        for (int row = 0; row < LANES.size(); row++) {
            if (laneSilenced(LANES.get(row))) {
                g.setFill(SILENCED_VEIL);
                g.fillRect(GUTTER, RULER + row * ROW, Math.max(0, w - GUTTER), ROW);
            }
        }

        // Ruler bar over plot top
        g.setFill(RULER_BG);
        g.fillRect(GUTTER, 0, Math.max(0, w - GUTTER), RULER);
        if (shownLoop != null) {
            double lx0 = Math.max(GUTTER, reviewX(shownLoop.start()));
            double lx1 = Math.min(w, reviewX(shownLoop.end()));
            if (lx1 > lx0) {
                g.setFill(LOOP);
                g.fillRect(lx0, 0, lx1 - lx0, lanesBottom);
                g.setFill(LOOP_BAR);
                g.fillRect(lx0, 0, lx1 - lx0, 3);
            }
        }
        g.setStroke(RULER_BORDER);
        g.strokeLine(GUTTER, RULER - .5, w, RULER - .5);

        int barStep = barLabelStep(barWidth);
        double barBaseline = 17;
        double beatBaseline = 17;
        for (long b = first; b <= last; b++) {
            double rawX = GUTTER + (double)b * beatWidth - offset;
            if (rawX < GUTTER) continue;
            double x = Math.floor(rawX) + .5;
            boolean bar = readOnly || b % 4 == 0;
            if (bar) {
                g.setStroke(RULER_BAR_TICK);
                g.strokeLine(x, RULER - 12, x, RULER);
                long barIndex = readOnly ? b : b / 4;
                if (barIndex % barStep == 0) {
                    g.setFont(RULER_BAR_FONT);
                    g.setFill(BAR_LABEL);
                    g.fillText(readOnly ? b + " s" : String.valueOf(barIndex + 1), x + 5, barBaseline);
                }
            } else if (beatWidth >= 12) {
                g.setStroke(RULER_BEAT_TICK);
                g.strokeLine(x, RULER - 7, x, RULER);
                if (beatWidth >= 34) {
                    g.setFont(RULER_BEAT_FONT);
                    g.setFill(BEAT_LABEL);
                    g.fillText((b / 4 + 1) + "." + (b % 4 + 1), x + 4, beatBaseline);
                }
            }
        }

        for (var note : reviewNotes) drawReviewMarker(g, note);

        // Channel gutter painted over plot (avoids canvas clip)
        g.setFill(GUTTER_FILL);
        g.fillRect(0, 0, GUTTER, h);
        double laneBaseline = CanvasText.centeredBaseline(FONT_BOLD, ROW);
        double pillBaseline = CanvasText.centeredBaseline(PILL_FONT, 22);
        for (int row = 0; row < LANES.size(); row++) {
            String lane = LANES.get(row);
            double rowTop = RULER + row * ROW;
            boolean activeLane = lane.equals(selectedLane);
            boolean silenced = laneSilenced(lane);
            g.setFill(activeLane ? GUTTER_SELECTED : silenced ? GUTTER_SILENCED : GUTTER_FILL);
            g.fillRect(0, rowTop, GUTTER, ROW);

            // Hardware family accent bar on left gutter edge
            Color accent = laneAccent(lane);
            g.setFill(silenced ? accent.deriveColor(0, 0.7, 0.7, 0.35) : activeLane ? accent.brighter() : accent);
            g.fillRect(0, rowTop + 1, activeLane ? 4 : 3, ROW - 2);

            g.setFont(activeLane ? FONT_BOLD : FONT);
            g.setFill(silenced ? LANE_MUTED_LABEL : activeLane ? LANE_ACTIVE : LANE_LABEL);
            g.fillText(lane, 12, rowTop + laneBaseline);

            drawMonitorPill(g, 54, rowTop + 15, 21, 22, "S", monitor.soloed(lane), true, pillBaseline);
            drawMonitorPill(g, 78, rowTop + 15, 21, 22, "M", monitor.muted(lane), false, pillBaseline);

            double lineY = Math.floor(rowTop + ROW) + .5;
            boolean bankBreak = row == 4 || row == 7;
            g.setStroke(bankBreak ? BANK_LINE : ROW_LINE);
            g.strokeLine(0, lineY, GUTTER, lineY);
        }

        // Gutter header cell
        g.setFill(RULER_BG);
        g.fillRect(0, 0, GUTTER, RULER);
        g.setFont(HEADER_FONT);
        g.setFill(GUTTER_LABEL);
        g.fillText("CHANNEL", 12, CanvasText.centeredBaseline(HEADER_FONT, RULER) + 1);
        g.setStroke(RULER_BORDER);
        g.strokeLine(0, RULER - .5, GUTTER, RULER - .5);
        g.strokeLine(GUTTER - .5, 0, GUTTER - .5, h);

        // Playhead drawn after gutter so the ruler cap stays crisp even at tick 0
        if (playhead >= 0) {
            double rawX = GUTTER + playhead * scale - offset;
            if (rawX >= GUTTER && rawX <= w) {
                double px = Math.floor(rawX) + .5;
                g.setStroke(PLAYHEAD);
                g.setLineWidth(1.5);
                g.strokeLine(px, RULER - 2, px, lanesBottom);
                g.setLineWidth(1);
                double capLeft = Math.max(GUTTER + .5, px - 5);
                double capRight = Math.min(w - .5, capLeft + 10);
                double[] xs = {capLeft, capRight, capRight, px, capLeft};
                double[] ys = {RULER - 12, RULER - 12, RULER - 6, RULER - 1, RULER - 6};
                g.setFill(PLAYHEAD);
                g.fillPolygon(xs, ys, 5);
                g.setStroke(PLAYHEAD_EDGE);
                g.strokePolygon(xs, ys, 5);
            }
        }

        if (canvas.isFocused()) {
            g.setFill(FOCUS_ACCENT);
            g.fillRect(0, 0, w, 2);
            g.setStroke(FOCUS_FRAME);
            g.strokeRect(.5, .5, Math.max(0, w - 1), Math.max(0, h - 1));
        }
    }

    private void drawMonitorPill(GraphicsContext g, double x, double y, double w, double h,
                                 String letter, boolean active, boolean isSolo, double baseline) {
        g.setFill(active ? (isSolo ? SOLO_BG : MUTE_BG) : PILL_BG);
        g.fillRoundRect(x, y, w, h, 4, 4);
        g.setStroke(active ? (isSolo ? SOLO : MUTE) : PILL_BORDER);
        g.strokeRoundRect(x + .5, y + .5, w - 1, h - 1, 4, 4);
        g.setFont(PILL_FONT);
        g.setFill(active ? (isSolo ? SOLO_TEXT : MUTE_TEXT) : PILL_TEXT);
        double textW = CanvasText.width(letter, PILL_FONT);
        g.fillText(letter, x + (w - textW) / 2.0, y + baseline);
    }

    private void drawReviewMarker(GraphicsContext g, ReviewNote note) {
        double x = reviewX(note.startSeconds());
        if (x < GUTTER || x > canvas.getWidth()) return;
        Color color = "agent".equalsIgnoreCase(note.author()) ? AGENT_NOTE : HUMAN_NOTE;
        double px = Math.floor(x) + .5;
        int row = LANES.indexOf(note.laneId() == null ? "" : note.laneId());
        double top = row < 0 ? 29 : RULER + row * ROW + 2;
        if (row >= 0) {
            g.setStroke(color);
            g.strokeLine(px, top, px, top + ROW - 4);
        }
        if (note.endSeconds() != null) {
            double endX = reviewX(note.endSeconds());
            g.setFill(color);
            g.fillRect(px, top, Math.max(2, endX - px), 3);
        }
        double[] xs = {px - 5, px + 5, px};
        double[] ys = {27, 27, 38};
        g.setFill(color);
        g.fillPolygon(xs, ys, 3);
        g.setStroke(PLAYHEAD_EDGE);
        g.strokePolygon(xs, ys, 3);
    }

    private void drawClipGhostOrigin(GraphicsContext g, Clip c, long base) {
        double x = GUTTER + (base + c.startTick()) * scale - offset;
        double width = c.lengthTicks() * scale;
        double y = RULER + LANES.indexOf(c.lane()) * ROW + 5;
        if (x + width < GUTTER || x > canvas.getWidth()) return;
        g.setStroke(GHOST_ORIGIN);
        g.strokeRoundRect(x + .5, y + .5, Math.max(1, width - 1), ROW - 11, 6, 6);
    }

    private void drawClip(GraphicsContext g, Clip c, long base, boolean interactive, boolean isMoving) {
        Sequence source=sequence(c.sequenceId()); if(source==null) return;
        double w=canvas.getWidth();
        double x=GUTTER+(base+c.startTick())*scale-offset, width=c.lengthTicks()*scale;
        double y=RULER+LANES.indexOf(c.lane())*ROW+5;
        double height = ROW - 10;
        double headerH = 16;
        if(x+width<GUTTER || x>w) return;
        boolean dac=source.type().equals("DAC");
        boolean fm=source.type().equals("FM");
        boolean active=interactive && (selectedIds.contains(c.id()) || c.id().equals(selected));

        Color bodyFill = dac ? (active ? DAC_FILL_ACTIVE : DAC_FILL)
                : fm ? (active ? FM_FILL_ACTIVE : FM_FILL)
                : (active ? PSG_FILL_ACTIVE : PSG_FILL);
        Color headerFill = dac ? DAC_HEADER : fm ? FM_HEADER : PSG_HEADER;
        g.setFill(bodyFill);
        g.fillRoundRect(x, y, width, height, 6, 6);

        double visLeft = Math.max(GUTTER, x);
        double visRight = Math.min(x + width, w);
        if (visRight > visLeft + 2) {
            double hl = Math.max(visLeft, x + 1);
            double hr = Math.min(visRight, x + width - 1);
            if (hr > hl) {
                g.setFill(headerFill);
                g.fillRoundRect(hl, y + 1, hr - hl, headerH, 5, 5);
                g.fillRect(hl, y + headerH - 4, hr - hl, 5);
                g.setStroke(CLIP_HEADER_RULE);
                g.strokeLine(hl, Math.floor(y + headerH + 1) + .5, hr, Math.floor(y + headerH + 1) + .5);
            }
        }

        // The clip's inner area. Contents are clamped to it rather than clipped.
        double innerLeft=Math.max(GUTTER,x)+3, innerRight=Math.min(x+width,w)-3;
        if (innerRight > innerLeft) {
            long period=Math.max(1,source.lengthTicks());
            int firstRepeat=Math.max(0,(int)((offset-GUTTER-(base+c.startTick())*scale)/(period*scale)));
            int minPitch = 60, maxPitch = 60;
            if (!dac && !source.notes().isEmpty()) {
                minPitch = Integer.MAX_VALUE;
                maxPitch = Integer.MIN_VALUE;
                for (NoteEvent note : source.notes()) {
                    if (note.pitch() < minPitch) minPitch = note.pitch();
                    if (note.pitch() > maxPitch) maxPitch = note.pitch();
                }
            }
            double bodyTop = y + headerH + 4;
            double bodyBottom = y + height - 5;
            for(int repeat=firstRepeat;(long)repeat*period<c.lengthTicks();repeat++) {
                double repeatOrigin=x+(double)repeat*period*scale;
                if(repeatOrigin>innerRight) break;
                if(repeat>0 && repeatOrigin>=innerLeft) {
                    double rx = Math.floor(repeatOrigin) + .5;
                    g.setStroke(REPEAT_LINE);
                    g.strokeLine(rx, y + 2, rx, y + height - 2);
                }
                if(dac){
                    for(SampleTrigger trigger:source.triggers()){
                        double hitX=repeatOrigin+trigger.tick()*scale;
                        if(hitX>=innerLeft && hitX<=innerRight) {
                            g.setFill(TRIGGER);
                            g.fillRect(Math.floor(hitX), bodyTop + 1, 2, Math.max(4, bodyBottom - bodyTop - 1));
                            g.setFill(TRIGGER_HEAD);
                            g.fillRect(Math.floor(hitX), bodyTop, 2, 2);
                        }
                    }
                } else {
                    g.setFill(fm ? FM_NOTE : PSG_NOTE);
                    double repeatEnd=Math.min(innerRight,x+width-3);
                    for(NoteEvent note:source.notes()) {
                        double noteX=repeatOrigin+note.tick()*scale;
                        if(noteX>=x+width || noteX>innerRight) continue;
                        double start=Math.max(noteX,innerLeft), end=Math.min(repeatEnd,noteX+note.duration()*scale-1.5);
                        if(end<start) continue;
                        double noteY = notePreviewY(note.pitch(), minPitch, maxPitch, bodyTop, bodyBottom - 2);
                        g.fillRect(start, Math.floor(noteY), Math.max(2, end - start), 2.2);
                    }
                }
            }
            double titleX = Math.max(x + 7, GUTTER + 7);
            double maxTitleWidth = innerRight - titleX - 2;
            if (maxTitleWidth > 8) {
                g.setFill(CLIP_TITLE);
                g.setFont(active ? FONT_BOLD : FONT);
                g.fillText(CanvasText.fit(source.name(), active ? FONT_BOLD : FONT, maxTitleWidth),
                        titleX, y + CanvasText.centeredBaseline(active ? FONT_BOLD : FONT, headerH) + 1);
            }
        }

        Color edge = isMoving ? PLAYHEAD : active ? ACTIVE_EDGE : dac ? DAC_EDGE : fm ? FM_EDGE : PSG_EDGE;
        g.setStroke(edge);
        g.setLineWidth(active || isMoving ? 2 : 1);
        double inset = active || isMoving ? 1 : .5;
        g.strokeRoundRect(x + inset, y + inset, Math.max(1, width - inset * 2), height - inset * 2, 6, 6);
        g.setLineWidth(1);

        if (interactive && !readOnly && x + width - 6 < w && x + width - 6 >= Math.max(GUTTER, x) + 4) {
            g.setFill(active ? HANDLE_ACTIVE : HANDLE);
            g.fillRoundRect(x + width - 5.5, y + headerH + 5, 2, 14, 2, 2);
        }
    }

    private void drawGroupChildNotes(GraphicsContext g, Sequence source, Clip child, double originX,
                                     double left, double right, double top, double bottom) {
        if (right <= left || bottom <= top) return;
        long period = Math.max(1, source.lengthTicks());
        boolean dac = source.type().equals("DAC");
        int minPitch = 60, maxPitch = 60;
        if (!dac && !source.notes().isEmpty()) {
            minPitch = Integer.MAX_VALUE;
            maxPitch = Integer.MIN_VALUE;
            for (NoteEvent note : source.notes()) {
                if (note.pitch() < minPitch) minPitch = note.pitch();
                if (note.pitch() > maxPitch) maxPitch = note.pitch();
            }
        }
        int firstRepeat = Math.max(0, (int) ((left - originX) / (period * scale)));
        for (int repeat = firstRepeat; (long) repeat * period < child.lengthTicks(); repeat++) {
            double repeatOrigin = originX + (double) repeat * period * scale;
            if (repeatOrigin > right) break;
            if (dac) {
                g.setFill(TRIGGER);
                for (SampleTrigger trigger : source.triggers()) {
                    double hitX = repeatOrigin + trigger.tick() * scale;
                    if (hitX >= left && hitX <= right) g.fillRect(Math.floor(hitX), top, 1.5, bottom - top);
                }
            } else {
                g.setFill(GROUP_CHILD_LINE);
                for (NoteEvent note : source.notes()) {
                    double noteX = repeatOrigin + note.tick() * scale;
                    if (noteX > right) continue;
                    double start = Math.max(noteX, left);
                    double end = Math.min(right, noteX + note.duration() * scale - 1.5);
                    if (end < start) continue;
                    double noteY = notePreviewY(note.pitch(), minPitch, maxPitch, top, bottom - 2);
                    g.fillRect(start, Math.floor(noteY), Math.max(2, end - start), 2);
                }
            }
        }
    }
}
