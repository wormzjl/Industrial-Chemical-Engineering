package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.CompositionTable;
import com.wormzjl.icheme.client.gui.common.DcsStreamDetails;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.ProcessUi;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.control.FlowsheetPanel;
import com.wormzjl.icheme.client.gui.control.DcsRouteHistory;
import com.wormzjl.icheme.client.gui.control.PlantGestures;
import com.wormzjl.icheme.client.gui.control.PlantGlass;
import com.wormzjl.icheme.client.gui.control.PlantOverlay;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.client.gui.control.TrendPlot;
import com.wormzjl.icheme.client.gui.control.TrendReadings;
import com.wormzjl.icheme.client.gui.flowsheet.SheetLayout;
import com.wormzjl.icheme.client.gui.flowsheet.SheetGestures;
import com.wormzjl.icheme.client.gui.flowsheet.SheetState;
import com.wormzjl.icheme.client.gui.flowsheet.PortHover;
import com.wormzjl.icheme.client.gui.flowsheet.SheetView;
import com.wormzjl.icheme.client.gui.flowsheet.StreamRoutes;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.WallFacts;
import com.wormzjl.icheme.client.gui.flowsheet.SimulatorFrame;
import com.wormzjl.icheme.runtime.control.PlantBubbles;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * The DCS's Flowsheet page (batch 2026-12-01-control-system, brief 13 sections 5.4 and 7a): the plant sheet the view carries, its
 * bubbles and their values, the pick, the find, the view (pan and zoom, kept while the screen is open) and the moves waiting for
 * the server's answer. The screen forwards its input here, draws the glass with {@link #drawGlass}, places the panel's rows
 * ({@link #rows}) in its door and the picked reading's trend with {@link #drawTrend}.
 */
final class ControlFlowsheetPage {
    interface Host {
        int menu();

        boolean mayBuild();

        long nextSequence();

        /** The console's revision, the base of a place's edit. */
        long revision();

        /** Rebuilds the screen's widgets: the panel's rows changed. */
        void rebuild();

        /** Tells the server the picked reading (its trend rides the view). */
        void browse();

        /** The readings the console records. */
        List<UUID> recorded();

        /** Sends the readings the console records. */
        void record(List<UUID> readings);

        /** Sends a tile's place (control_place). */
        void place(long sequence, String key, int x, int y);

        void routeStream(long sequence, PlantSheet.Stream stream, List<Flowsheet.Point> route, @Nullable List<Flowsheet.Point> expectedRoute);

        void renameStream(long sequence, String key, String name);

        /** A live value row's value and unit in the client's units; the value "—" with no signal. */
        String[] reading(CompoundTag live);

        ProgramUnits units();

        String text(String key, Object... args);

        /** Open page (brief 14, 6.2): tile {@code tile}'s own page, or its part {@code part}'s; a refusal answers {@code sequence}. */
        void consoleOpen(long sequence, String tile, String part, int unit);

        /** Add controller (brief 14, 6.4): host {@code host}'s own controller; a refusal answers {@code sequence}. */
        void consoleController(long sequence, long host);

        /** Acknowledge (brief 15): alarm {@code alarm}, null for every alarm the console lists; answered on {@code sequence}. */
        void acknowledge(long sequence, @Nullable UUID alarm);
    }

    /** What the panel shows besides the sheet, from the screen's last view. */
    record Data(List<DcsColumns.Face> faces, List<CompoundTag> alarms, List<CompoundTag> recorded, List<CompoundTag> columns,
                List<CompoundTag> converters) {}

    /** The find entry's width. */
    static final int FIND_W = 120;
    /** The window width from which the panel always shows (5.4). */
    static final int WIDE = 600;

    private static final PlantSheet EMPTY = new PlantSheet(List.of(), List.of(), 0);

    private final Host host;
    private final SheetView view = new SheetView();
    private final PlantGestures gestures = new PlantGestures(view);
    private @Nullable CompoundTag plantTag;
    private @Nullable ListTag wordsTag;
    private PlantSheet plant = EMPTY;
    private @Nullable SheetLayout layout;
    private @Nullable SheetState state;
    private PlantOverlay.Overlay overlay = new PlantOverlay.Overlay(List.of(), List.of());
    private Map<String, CompoundTag> live = Map.of();
    /** Whether a network of the plant drawn is held: its readings stand since its last interval. */
    private boolean held;
    private ToIntFunction<String> flowDirections = id -> 0;
    private @Nullable CompoundTag streamTag;
    private String sampledStream = "";
    private DcsStreamDetails.Sample sample = DcsStreamDetails.Sample.UNAVAILABLE;
    private @Nullable DetailsLayout detailsLayout;
    private boolean streamDetailsOpen;

    private record DetailsLayout(DcsStreamDetails.Sample sample, ProgramUnits units,
                                 Measure measure, DcsStreamDetails.View view) {}
    /** The bubbles' values as last drawn, kept while the view, its alarms, the plant and the units stand. */
    private @Nullable BubbleValues bubbleValues;

    private record BubbleValues(Map<String, CompoundTag> live, List<CompoundTag> alarms, PlantSheet plant, ProgramUnits units,
                                Map<String, PlantOverlay.Shown> shown) {}

    private @Nullable CompoundTag pickTrend;
    /** The picked reading's line as last drawn, kept while its trend, the units and the language stand. */
    private @Nullable PickLine pickLine;

    private record PickLine(CompoundTag trend, ProgramUnits units, Language language, TrendPlot.Line line) {}

    /** The view's {@code pickReadings}: the picked equipment's own channels and instruments (5.4), null where none came. */
    private @Nullable CompoundTag pickReadings;
    /** The view's {@code pickOutputs} and {@code pickAdd} (brief 14, 6.4): who holds the picked equipment's values; its hosts that may get a controller. */
    private @Nullable ListTag pickOutputs;
    private long[] pickAdd = new long[0];
    /** Open page's and Add controller's sequences waiting for their answer (a refusal is a line on the status line). */
    private final java.util.Set<Long> asked = new java.util.HashSet<>();
    /** The view kept from the console's last opening (brief 14, 6.3), put back once the plant is there. */
    private com.wormzjl.icheme.client.gui.control.ConsoleViews.@Nullable Kept kept;
    /** Places sent and not yet in the plant, by tile key; the sequences waiting for their answer. */
    private final Map<String, int[]> local = new HashMap<>();
    private final Map<Long, String> submitted = new HashMap<>();
    private final Map<Long, StreamEdit> streamEdits = new java.util.LinkedHashMap<>();
    private final DcsRouteHistory routeHistory = new DcsRouteHistory();
    private List<PlantSheet.Stream> shownStreams = List.of();
    private @Nullable StreamDrag streamDrag;
    private @Nullable String renameKey, lastStreamClick;
    private String draftName = "";
    private long lastStreamClickAt;

    private record StreamDrag(PlantSheet.Stream stream, SheetLayout.Line line, SheetLayout.Hit hit) {}

    private record StreamEdit(String key, @Nullable String name, @Nullable List<Flowsheet.Point> route, boolean reversed) {
        PlantSheet.Stream show(PlantSheet.Stream stream) {
            if (!key.equals(stream.key())) return stream;
            var points = route == null ? stream.route() : reversed == stream.routeReversed() ? route : route.reversed();
            String label = name == null ? stream.name() : name.isEmpty() ? stream.defaultName() : name;
            return stream.withPresentation(label, points);
        }
    }
    /** Acknowledge keys pressed and not yet answered (brief 15), by sequence: each reads Pending and stays live. */
    private final Map<Long, String> acknowledging = new HashMap<>();
    private PlantOverlay.@Nullable Pick picked;
    private @Nullable String wanted;
    private int unit;
    private boolean opened, wide;
    /** Whether the console's values showed at the last drawing (brief B), and their slots there, for a press. */
    private boolean values;
    private List<com.wormzjl.icheme.client.gui.control.ValueStrip.Slot> valueSlots = List.of();
    private String find = "", reply = "";
    private int findTicks = DcsColumns.FIND_SETTLE + 1;

    ControlFlowsheetPage(Host host) {
        this.host = host;
    }

    /** The picked equipment's tile key for the browse (a tile's, or a member's column's), "" for none. */
    String pickedTile() {
        var p = picked;
        if (p == null || !(p.kind().equals("tile") || p.kind().equals("member"))) return "";
        var t = tile(p.key());
        return t == null ? "" : t.key();
    }

    /** The picked member's slot for the browse, "" for none. */
    String pickedSlot() {
        var p = picked;
        return p != null && p.kind().equals("member") && !pickedTile().isEmpty() ? p.slot() : "";
    }

    String pickedStream() {
        var p = picked;
        return p != null && p.kind().equals("stream") ? p.slot() : "";
    }

    PlantOverlay.@Nullable Pick picked() {
        return picked;
    }

    PlantSheet plant() {
        return plant;
    }

    String find() {
        return find;
    }

    /**
     * The view's {@code plant} with its {@code tileWords} (the state words and names the cached sheet does not hold), {@code bubbles}
     * and {@code pickTrend}; the sheet built again only when the plant or its words moved.
     */
    void receive(CompoundTag view, Measure m) {
        var values = new HashMap<String, CompoundTag>();
        for (var t : view.getList("bubbles", Tag.TAG_COMPOUND)) values.put(((CompoundTag) t).getString("key"), (CompoundTag) t);
        live = values;
        held = view.getBoolean("held");
        flowDirections = view.getCompound("flowDirections")::getByte;
        var sampled = view.contains("pickStream", Tag.TAG_COMPOUND) ? view.getCompound("pickStream") : null;
        if (!java.util.Objects.equals(streamTag, sampled)) {
            streamTag = sampled;
            sampledStream = sampled == null ? "" : sampled.getString("key");
            sample = sampled == null ? DcsStreamDetails.Sample.UNAVAILABLE : decodeStream(sampled);
        }
        pickTrend = view.contains("pickTrend", Tag.TAG_COMPOUND) ? view.getCompound("pickTrend") : null;
        pickReadings = view.contains("pickReadings", Tag.TAG_COMPOUND) ? view.getCompound("pickReadings") : null;
        pickOutputs = view.contains("pickOutputs", Tag.TAG_LIST) ? view.getList("pickOutputs", Tag.TAG_COMPOUND) : null;
        pickAdd = view.getLongArray("pickAdd");
        // The recorded list may have changed: the values' strip and the room it leaves.
        if (this.view.box().w() > 0) cover();
        if (!view.contains("plant", Tag.TAG_COMPOUND)) return;
        var tag = view.getCompound("plant");
        var words = view.getList("tileWords", Tag.TAG_COMPOUND);
        if (tag.equals(plantTag) && words.equals(wordsTag) && layout != null) return;
        plantTag = tag;
        wordsTag = words;
        plant = PlantSheet.load(tag).withWords(words);
        // A sent place the plant now holds is no longer waiting.
        for (var t : plant.tiles()) {
            var l = local.get(t.key());
            if (l != null && t.placed() && t.x() == l[0] && t.y() == l[1] && !submitted.containsValue(t.key())) local.remove(t.key());
        }
        build(m);
        if (picked != null && picked.kind().equals("stream")) {
            var stream = stream(picked.slot());
            picked = stream == null ? null : PlantOverlay.pick(stream);
        } else if (picked != null && !stands(picked)) picked = null;
        if (renameKey != null && stream(renameKey) == null) renameKey = null;
        if (wanted != null) want(wanted);
        // The kept pick, once the plant is there: a pick that names a tile no longer drawn falls back to nothing picked.
        if (kept != null && kept.pick() != null && picked == null && stands(kept.pick())) pick(kept.pick(), false);
        open();
    }

    private static DcsStreamDetails.Sample decodeStream(CompoundTag tag) {
        var quality = switch (tag.getString("quality")) {
            case "AVAILABLE" -> DcsStreamDetails.Quality.AVAILABLE;
            case "NO_FLOW" -> DcsStreamDetails.Quality.NO_FLOW;
            default -> DcsStreamDetails.Quality.UNAVAILABLE;
        };
        if (quality == DcsStreamDetails.Quality.UNAVAILABLE) return DcsStreamDetails.Sample.UNAVAILABLE;
        var parts = new ArrayList<DcsStreamDetails.Component>();
        for (var element : tag.getList("composition", Tag.TAG_COMPOUND)) {
            var part = (CompoundTag) element;
            String id = part.getString("component");
            double fraction = number(part, "moleFraction");
            if (!id.isEmpty() && fraction > 0 && fraction <= 1) parts.add(new DcsStreamDetails.Component(id, fraction));
        }
        return new DcsStreamDetails.Sample(quality, number(tag, "massFlow"), number(tag, "molarFlow"),
                number(tag, "temperature"), number(tag, "pressure"), parts);
    }

    private static double number(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_ANY_NUMERIC)) return Double.NaN;
        double number = tag.getDouble(key);
        return Double.isFinite(number) ? number : Double.NaN;
    }

    /** Picks reading {@code key} (a Tags or Trends row pressed), now where the plant holds it, else once the next plant arrives. */
    void want(String key) {
        wanted = key;
        if (bubble(key) == null) return;
        wanted = null;
        pick(new PlantOverlay.Pick("instrument", key, ""), true);
    }

    private void build(Measure m) {
        var tiles = new ArrayList<PlantSheet.Tile>();
        for (var t : plant.tiles()) {
            var l = local.get(t.key());
            tiles.add(l == null ? t : new PlantSheet.Tile(t.id(), t.key(), t.name(), t.type(), t.variant(), t.params(), t.hosts(), t.state(), l[0], l[1], true, t.parts()));
        }
        var streams = new ArrayList<PlantSheet.Stream>(plant.streams().size());
        for (var stream : plant.streams()) {
            for (var edit : streamEdits.values()) stream = edit.show(stream);
            streams.add(stream);
        }
        shownStreams = List.copyOf(streams);
        routeHistory.reconcile(this::canonicalRoute);
        layout = PlantOverlay.layout(new PlantSheet(tiles, shownStreams, plant.hidden()), m);
        state = new SheetState(layout.sheet(), null, null, 0, null);
        overlay = PlantOverlay.place(layout, plant.bubbles(), b -> Math.max(m.width(b.id()), 40));
    }

    private boolean stands(PlantOverlay.Pick p) {
        return switch (p.kind()) {
            case "instrument", "controller" -> bubble(p.key()) != null;
            case "member" -> part(p) != null;
            case "stream" -> stream(p.slot()) != null;
            default -> tile(p.key()) != null;
        };
    }

    /** Whether the panel shows: always at {@link #WIDE} px and more, else while something is picked. */
    boolean panel(int width) {
        return width >= WIDE || picked != null && (!picked.kind().equals("stream") || streamDetailsOpen);
    }

    static @Nullable Rect detailsBox(Rect box, @Nullable Rect find) {
        var zoom = SimulatorFrame.zoomTray(box);
        int left = zoom.right() + 6;
        int right = find == null ? box.right() - 5 : find.x() - 5;
        return right - left < 40 ? null : new Rect(left, box.y() + 5, Math.min(58, right - left), 15);
    }

    /** The view laid out over the canvas {@code box} of a window {@code wide} or not; opened once the plant is there. */
    void layout(Rect box, boolean wide) {
        view.layout(box);
        this.wide = wide;
        cover();
        open();
    }

    /** What the panel covers of the canvas now: fit, the zoom keys and a find work in the rest. */
    private void cover() {
        boolean panel = wide || picked != null;
        gestures.cover(panel ? PlantGlass.cover(view.box()) : 0);
        // The console's values from the recorded list, as drawGlass draws them, so the opening fit already leaves their room.
        values = valuesShow(panel(wide ? WIDE : 0));
        gestures.inset(values ? com.wormzjl.icheme.client.gui.control.ValueStrip.inset() : 0);
        gestures.entry(PlantGlass.findBox(view.box(), panel, FIND_W));
    }

    private @Nullable WallFacts.View restoredFrame;

    void restoreDisplay(@Nullable WallFacts.View frame, PlantOverlay.@Nullable Pick pick) {
        restoredFrame = frame;
        restore(new com.wormzjl.icheme.client.gui.control.ConsoleViews.Kept("FLOWSHEET", Double.NaN, 0, 0, pick));
    }

    @Nullable WallFacts.View displayFrame() {
        if (!opened || view.box().w() == 0) return null;
        // What the operator sees clear of the panel and the values.
        var room = gestures.room();
        int limit = ControlFacts.Panel.REACH;
        return new WallFacts.View(
                (int) Math.clamp(Math.round(view.designX(room.x())), -limit, limit),
                (int) Math.clamp(Math.round(view.designY(room.y())), -limit, limit),
                (int) Math.clamp(Math.round(room.w() / view.zoom()), 1, limit),
                (int) Math.clamp(Math.round(room.h() / view.zoom()), 1, limit));
    }

    /** The first view, once a canvas and a plant are both there: fitted in a wide window, else at zoom 1 on the plant's first tile. */
    private void open() {
        if (opened || layout == null || plant.tiles().isEmpty() || view.box().w() == 0) return;
        opened = true;
        if (restoredFrame != null) {
            var frame = restoredFrame;
            restoredFrame = null;
            kept = null;
            var box = view.box();
            var room = gestures.room();
            double zoom = Math.clamp(Math.min((double) room.w() / frame.width(), (double) box.h() / frame.height()),
                    SheetView.LEAST, SheetView.MOST);
            view.restore(zoom, room.x() - box.x() + (room.w() - frame.width() * zoom) / 2 - frame.x() * zoom,
                    (box.h() - frame.height() * zoom) / 2 - frame.y() * zoom);
            return;
        }
        // As the console was left (brief 14, 6.3).
        if (kept != null) {
            var k = kept;
            kept = null;
            if (!Double.isNaN(k.zoom())) {
                view.restore(k.zoom(), k.x(), k.y());
                return;
            }
            // No zoom kept (a display wall's right-click, brief 20): the opening view, then the pick centred.
            first();
            var at = picked == null ? null : point(picked);
            if (at != null) gestures.centre(at[0], at[1]);
            return;
        }
        first();
    }

    /** The view a console opens on with nothing kept: the whole sheet where the page is wide, else its first tile centred. */
    private void first() {
        if (wide) gestures.fit(PlantOverlay.bounds(layout.bounds(), overlay));
        else {
            var first = layout.box(plant.tiles().getFirst().id());
            if (first != null) gestures.centre(first.rect().x() + first.rect().w() / 2.0, first.rect().y() + first.rect().h() / 2.0);
        }
    }

    Rect box() {
        return view.box();
    }

    // ---- Input ----

    /** A press on equipment, a stream pill or a line can start a layout edit. */
    boolean press(double x, double y) {
        if (layout == null || !view.box().contains(x, y)) return false;
        // A press on a value picks its instrument and brings its bubble to the middle; one off the sheet, or the "and n more" line, does nothing.
        var slot = com.wormzjl.icheme.client.gui.control.ValueStrip.at(valueSlots, x, y);
        if (slot != null) {
            if (!slot.key().isEmpty() && bubble(slot.key()) != null) pick(new PlantOverlay.Pick("instrument", slot.key(), ""), true);
            return true;
        }
        String tile = null;
        int tx = 0, ty = 0;
        streamDrag = null;
        if (host.mayBuild()) {
            var p = pickAt(x, y);
            var b = p != null && p.kind().equals("tile") ? layout.box(p.key()) : null;
            if (b != null) {
                tile = p.key();
                tx = b.unit().x();
                ty = b.unit().y();
            }
            if (p != null && p.kind().equals("stream")) {
                var hit = layout.at(view.designX(x), view.designY(y), view.zoom());
                var line = layout.line(p.key());
                var stream = stream(p.slot());
                if (stream != null && line != null && hit != null && hit.kind() == SheetLayout.Kind.PILL) {
                    var pill = hit.start() ? line.start() : line.end();
                    if (pill != null && !pill.lost()) {
                        streamDrag = new StreamDrag(stream, line, hit);
                        tile = stream.key();
                        tx = pill.x();
                        ty = pill.y();
                    }
                } else if (stream != null && line != null && hit != null && hit.kind() == SheetLayout.Kind.LINE) {
                    streamDrag = new StreamDrag(stream, line, hit);
                    tile = stream.key();
                }
            }
        }
        gestures.press(x, y, tile, tx, ty);
        return true;
    }

    boolean drag(double x, double y) {
        if (gestures.mode() == PlantGestures.Mode.NONE) return false;
        gestures.drag(x, y);
        return true;
    }

    /** The press ends with a selection or an optimistic layout edit. */
    boolean release(double x, double y, long now, Measure m) {
        var r = gestures.release(x, y);
        var drag = streamDrag;
        streamDrag = null;
        if (r == null) return false;
        if (r.click()) {
            var picked = pickAt(x, y);
            String key = picked != null && picked.kind().equals("stream") ? picked.slot() : null;
            boolean twice = key != null && key.equals(lastStreamClick) && now - lastStreamClickAt <= SheetGestures.DOUBLE_CLICK_MS;
            lastStreamClick = twice ? null : key;
            lastStreamClickAt = now;
            pick(picked, false);
            if (twice && host.mayBuild()) beginRename();
            return true;
        }
        lastStreamClick = null;
        if (drag != null) {
            var route = movedRoute(drag, r.px(), r.py());
            if (route != null && route.size() <= ControlFacts.StreamStyle.MAX_ROUTE) {
                var stream = stream(drag.stream().key());
                if (stream != null && canonical(stream).equals(canonical(drag.stream()))) {
                    var canonical = drag.stream().routeReversed() ? route.reversed() : route;
                    moveRoute(stream, canonical, false, m);
                }
            }
            return true;
        }
        var t = tile(r.tile());
        if (t == null) return false;
        local.put(t.key(), new int[]{r.px(), r.py()});
        long sequence = host.nextSequence();
        submitted.put(sequence, t.key());
        host.place(sequence, t.key(), r.px(), r.py());
        reply = "";
        build(m);
        return true;
    }

    private static @Nullable List<Flowsheet.Point> movedRoute(StreamDrag drag, int x, int y) {
        if (drag.hit().kind() == SheetLayout.Kind.PILL)
            return StreamRoutes.movePill(drag.line(), drag.hit().start(), x, y);
        int i = drag.hit().segment() * 2;
        var points = drag.line().points();
        boolean horizontal = points[i + 1] == points[i + 3];
        int dx = horizontal ? 0 : x, dy = horizontal ? y : 0;
        if (dx == 0 && dy == 0) return null;
        return StreamRoutes.moveSegment(drag.line(), drag.hit().segment(), dx, dy, points);
    }

    private static List<Flowsheet.Point> canonical(PlantSheet.Stream stream) {
        return stream.routeReversed() ? stream.route().reversed() : stream.route();
    }

    private @Nullable List<Flowsheet.Point> canonicalRoute(String key) {
        var stream = stream(key);
        return stream == null ? null : canonical(stream);
    }

    private void moveRoute(PlantSheet.Stream stream, List<Flowsheet.Point> route, boolean guard, Measure m) {
        if (!host.mayBuild()) return;
        var before = canonical(stream);
        if (before.equals(route)) return;
        long sequence = host.nextSequence();
        routeHistory.move(sequence, new DcsRouteHistory.Edit(stream.key(), before, route));
        submitRoute(sequence, stream, route, guard ? before : null, m);
    }

    private void submitRoute(long sequence, PlantSheet.Stream stream, List<Flowsheet.Point> canonical,
                             @Nullable List<Flowsheet.Point> expected, Measure m) {
        var drawn = stream.routeReversed() ? canonical.reversed() : canonical;
        streamEdits.put(sequence, new StreamEdit(stream.key(), null, drawn, stream.routeReversed()));
        host.routeStream(sequence, stream, drawn, expected);
        reply = "";
        build(m);
    }

    boolean routeHistory(boolean redo, Measure m) {
        if (!host.mayBuild() || (redo ? !routeHistory.canRedo() : !routeHistory.canUndo())) return false;
        long sequence = host.nextSequence();
        var edit = redo ? routeHistory.redo(sequence) : routeHistory.undo(sequence);
        if (edit == null) return false;
        var stream = stream(edit.stream());
        if (stream == null) {
            routeHistory.answer(sequence, false);
            return false;
        }
        submitRoute(sequence, stream, edit.after(), edit.before(), m);
        return true;
    }

    List<Column.Row> routeActions(PlantSheet.Stream stream, HeatControlColumn.Texts t) {
        return host.mayBuild()
                ? FlowsheetPanel.routeActions(routeHistory.canUndo(), routeHistory.canRedo(), !stream.route().isEmpty(), t)
                : List.of();
    }

    private @Nullable PlantGlass.StreamMove streamMove() {
        var drag = streamDrag;
        var moved = gestures.moving();
        if (drag == null || moved == null) return null;
        if (drag.hit().kind() == SheetLayout.Kind.PILL) {
            var pill = drag.hit().start() ? drag.line().start() : drag.line().end();
            if (pill == null) return null;
            var r = pill.rect();
            return new PlantGlass.StreamMove(r.moved(moved.x() - pill.x(), moved.y() - pill.y()), new int[0]);
        }
        int i = drag.hit().segment() * 2;
        var p = drag.line().points();
        boolean horizontal = p[i + 1] == p[i + 3];
        int dx = horizontal ? 0 : moved.x(), dy = horizontal ? moved.y() : 0;
        return new PlantGlass.StreamMove(null, new int[]{p[i] + dx, p[i + 1] + dy, p[i + 2] + dx, p[i + 3] + dy});
    }

    private void beginRename() {
        if (!host.mayBuild() || picked == null || !picked.kind().equals("stream")) return;
        var stream = stream(picked.slot());
        if (stream == null) return;
        renameKey = stream.key();
        draftName = stream.name();
        host.rebuild();
    }

    @Nullable Rect nameBox() {
        var stream = renameKey == null ? null : stream(renameKey);
        var line = stream == null || layout == null ? null : layout.line(stream.id());
        if (line == null) return null;
        var pill = line.start() != null ? line.start() : line.end();
        var r = pill == null ? layout.name(line) : pill.rect();
        var room = gestures.room();
        int w = Math.min(110, room.w()), h = 15;
        int x = Math.clamp((int) view.canvasX(r.x()), room.x(), Math.max(room.x(), room.right() - w));
        int y = Math.clamp((int) view.canvasY(r.y()) - 2, room.y(), Math.max(room.y(), room.bottom() - h));
        return new Rect(x, y, w, h);
    }

    String draftName() {
        return draftName;
    }

    void draftName(String text) {
        draftName = text;
    }

    boolean finishName(boolean save, Measure m) {
        if (renameKey == null) return false;
        var stream = stream(renameKey);
        renameKey = null;
        String name = draftName.strip();
        if (save && host.mayBuild() && stream != null && !name.equals(stream.name())) {
            long sequence = host.nextSequence();
            streamEdits.put(sequence, new StreamEdit(stream.key(), name, null, false));
            host.renameStream(sequence, stream.key(), name);
            reply = "";
            build(m);
        }
        host.rebuild();
        return true;
    }

    boolean wheel(double delta, double x, double y) {
        if (!view.box().contains(x, y)) return false;
        gestures.wheel(delta, x, y);
        return true;
    }

    /** The view kept from this console's last opening: put back once the plant is there (brief 14, 6.3). */
    void restore(com.wormzjl.icheme.client.gui.control.ConsoleViews.Kept kept) {
        this.kept = kept;
    }

    /** What the console keeps of this page: its zoom, offsets and pick (the tab is the screen's). */
    com.wormzjl.icheme.client.gui.control.ConsoleViews.Kept keep(String tab) {
        if (kept != null) return new com.wormzjl.icheme.client.gui.control.ConsoleViews.Kept(tab, kept.zoom(), kept.x(), kept.y(), kept.pick());
        double[] s = view.state();
        return new com.wormzjl.icheme.client.gui.control.ConsoleViews.Kept(tab, s[0], s[1], s[2], picked);
    }

    /** A place's answer: a refusal takes the tile back and says why on the status line. True where the sequence was a place's. */
    boolean answer(long sequence, String text, boolean applied, Measure m) {
        if (streamEdits.remove(sequence) != null) {
            routeHistory.answer(sequence, applied);
            if (!applied) reply = text.startsWith("control.") ? host.text(text) : text;
            build(m);
            return true;
        }
        // Open page's or Add controller's refusal (brief 14): its line, translated where it is one of the console's.
        // An Acknowledge's answer (brief 15): its key reads as before; the next view shows the alarms' state.
        if (acknowledging.remove(sequence) != null) {
            host.rebuild();
            return true;
        }
        if (asked.remove(sequence)) {
            if (!applied) {
                reply = text.startsWith("control.") ? host.text(text) : text;
                build(m);
            }
            return true;
        }
        var key = submitted.remove(sequence);
        if (key == null) return false;
        if (!applied) {
            local.remove(key);
            reply = text;
            build(m);
        }
        return true;
    }

    private PlantOverlay.@Nullable Pick pickAt(double x, double y) {
        if (layout == null) return null;
        return PlantOverlay.pick(layout, overlay, plant, view.designX(x), view.designY(y), view.zoom());
    }

    private void pick(PlantOverlay.@Nullable Pick p, boolean show) {
        // The server follows the pick: a reading's trend, an equipment's readings.
        boolean tell = !java.util.Objects.equals(picked, p);
        if (tell) streamDetailsOpen = false;
        picked = p;
        unit = 0;
        reply = "";
        cover();
        if (show && p != null) {
            var at = point(p);
            if (at != null) gestures.centre(at[0], at[1]);
        }
        if (tell) host.browse();
        host.rebuild();
    }

    /** The design point a pick stands at: a bubble's centre, a part's, a tile's box's middle. */
    private double @Nullable [] point(PlantOverlay.Pick p) {
        if (layout == null) return null;
        switch (p.kind()) {
            case "stream" -> {
                var line = layout.line(p.key());
                if (line == null) return null;
                var pill = line.start() != null ? line.start() : line.end();
                return pill == null ? new double[]{line.midX(), line.midY()} : new double[]{pill.x(), pill.y()};
            }
            case "instrument", "controller" -> {
                for (var b : overlay.bubbles()) if (b.bubble().key().equals(p.key())) return new double[]{b.x(), b.y()};
                return null;
            }
            case "member" -> {
                var box = layout.box(p.key());
                var part = box == null ? null : PlantOverlay.part(box, p.slot());
                if (part != null) return new double[]{part.x(), part.y()};
            }
            default -> {
            }
        }
        var box = layout.box(p.key());
        return box == null ? null : new double[]{box.rect().x() + box.rect().w() / 2.0, box.rect().y() + box.rect().h() / 2.0};
    }

    /** The find text typed: it settles {@link DcsColumns#FIND_SETTLE} ticks, then picks (no server call: the client holds the plant). */
    void typed(String text) {
        if (text.equals(find)) return;
        find = text;
        findTicks = 0;
    }

    void tick() {
        if (++findTicks != DcsColumns.FIND_SETTLE) return;
        String text = find.strip().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) {
            reply = "";
            return;
        }
        var found = found(text);
        if (found == null) {
            reply = host.text("control.flowsheet.find.none", find.strip());
            host.rebuild();
            return;
        }
        pick(found, true);
    }

    /** The first tile, member, instrument or controller whose ID or name holds {@code text} (lower case). */
    private PlantOverlay.@Nullable Pick found(String text) {
        for (var t : plant.tiles()) {
            if (!t.key().startsWith(PlantSheet.TEE) && (holds(t.id(), text) || holds(t.name(), text))) return new PlantOverlay.Pick("tile", t.id(), "");
            for (var part : t.parts())
                if (!part.part().equals("column"))
                    for (var label : part.labels()) if (holds(label, text)) return new PlantOverlay.Pick("member", t.id(), part.part() + ":" + part.index());
        }
        for (var b : plant.bubbles())
            if (holds(b.id(), text) || holds(b.name(), text)) return new PlantOverlay.Pick(b.controller() ? "controller" : "instrument", b.key(), "");
        for (var stream : shownStreams) if (holds(stream.name(), text)) return PlantOverlay.pick(stream);
        return null;
    }

    private static boolean holds(String s, String text) {
        return s.toLowerCase(Locale.ROOT).contains(text);
    }

    /**
     * The panel's keys and the zoom keys: {@code zoom:out|in|fit}, {@code pick:<kind>:<key>} (a controller by its key or its ID),
     * {@code previous}, {@code next}, {@code column}, {@code back}, {@code record}, {@code page}. False for any other key.
     */
    boolean act(String key, Data d, Measure m) {
        if (key.equals("route:undo") || key.equals("route:redo")) {
            routeHistory(key.equals("route:redo"), m);
            return true;
        }
        if (key.equals("route:reset")) {
            var stream = picked != null && picked.kind().equals("stream") ? stream(picked.slot()) : null;
            if (stream != null) moveRoute(stream, List.of(), true, m);
            return true;
        }
        if (key.equals("stream:details") && !pickedStream().isEmpty()) {
            streamDetailsOpen = true;
            cover();
            host.rebuild();
            return true;
        }
        if (key.equals("stream:rename")) {
            beginRename();
            return true;
        }
        if (key.startsWith("zoom:")) {
            gestures.key(key.substring(5), layout == null ? null : PlantOverlay.bounds(layout.bounds(), overlay));
            return true;
        }
        if (key.startsWith("pick:")) {
            int colon = key.indexOf(':', 5);
            if (colon < 0) return true;
            String kind = key.substring(5, colon), what = key.substring(colon + 1);
            if (!kind.equals("tile")) {
                var b = bubble(what);
                if (b == null) for (var x : plant.bubbles()) if (x.id().equals(what) && x.controller() == kind.equals("controller")) b = x;
                if (b == null && kind.equals("instrument")) {
                    // An alarm with no bubble: its host's tile.
                    for (var a : d.alarms())
                        if (a.hasUUID("instance") && a.getUUID("instance").toString().equals(what)) {
                            var t = hostTile(a.getLong("host"));
                            if (t != null) pick(new PlantOverlay.Pick("tile", t.id(), ""), true);
                            return true;
                        }
                    return true;
                }
                if (b != null) pick(new PlantOverlay.Pick(b.controller() ? "controller" : "instrument", b.key(), ""), true);
                return true;
            }
            if (tile(what) != null) pick(new PlantOverlay.Pick("tile", what, ""), true);
            return true;
        }
        if (key.startsWith("ack:")) {
            // Acknowledge (brief 15): sent at once, pending until answered; the other keys stay live.
            if (!host.mayBuild()) return true;
            UUID alarm = null;
            if (!key.equals("ack:all"))
                try {
                    alarm = UUID.fromString(key.substring(4));
                } catch (IllegalArgumentException notAnAlarm) {
                    return true;
                }
            long sequence = host.nextSequence();
            acknowledging.put(sequence, key);
            host.acknowledge(sequence, alarm);
            host.rebuild();
            return true;
        }
        if (picked == null) return false;
        switch (key) {
            case "previous", "next" -> {
                var part = part(picked);
                if (part != null) unit = Math.clamp(unit + (key.equals("next") ? 1 : -1), 0, part.devices().size() - 1);
                host.rebuild();
                return true;
            }
            case "column" -> {
                pick(new PlantOverlay.Pick("tile", picked.key(), ""), false);
                return true;
            }
            case "back" -> {
                if (streamDetailsOpen && !pickedStream().isEmpty()) {
                    streamDetailsOpen = false;
                    cover();
                    host.rebuild();
                    return true;
                }
                pick(null, false);
                return true;
            }
            // The picked equipment's own page (brief 14, 6.2): the server checks it against the sheet it last published.
            case "open_page" -> {
                var t = tile(picked.key());
                if (t == null) return true;
                long sequence = host.nextSequence();
                asked.add(sequence);
                boolean member = picked.kind().equals("member");
                var part = member ? part(picked) : null;
                int shown = part == null || part.devices().isEmpty() ? 0 : Math.clamp(unit, 0, part.devices().size() - 1);
                host.consoleOpen(sequence, t.key(), member ? picked.slot() : "", shown);
                return true;
            }
            // Its own controller (brief 14, 6.4): made on the server, its faceplate in the next view.
            case "add_controller" -> {
                long add = addHost();
                if (add <= 0 || !host.mayBuild()) return true;
                long sequence = host.nextSequence();
                asked.add(sequence);
                host.consoleController(sequence, add);
                return true;
            }
            case "record" -> {
                if (!picked.kind().equals("instrument") || !host.mayBuild()) return true;
                UUID id;
                try {
                    id = UUID.fromString(picked.key());
                } catch (IllegalArgumentException notAReading) {
                    return true;
                }
                var list = new ArrayList<>(host.recorded());
                if (!list.remove(id)) {
                    if (list.size() >= DcsColumns.TRENDS) return true;
                    list.add(id);
                }
                host.record(list);
                host.rebuild();
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** The column or converter the picked tile is, as the screen's key that opens its page ({@code column:<id>}, {@code converter:<id>}), else null. */
    @Nullable String pageKey(Data d) {
        if (picked == null || !picked.kind().equals("tile")) return null;
        var t = tile(picked.key());
        if (t == null) return null;
        for (var c : d.columns()) if (t.hosts().contains(c.getLong("id"))) return "column:" + c.getLong("id");
        for (var c : d.converters()) if (t.hosts().contains(c.getLong("id"))) return "converter:" + c.getLong("id");
        return null;
    }

    // ---- The panel ----

    /** The panel's rows for what is picked, the narrow window's Back key first. */
    List<Column.Row> rows(Data d, boolean narrow, Measure m, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        if (narrow && picked != null) rows.add(FlowsheetPanel.back(t));
        rows.addAll(panelRows(d, m, t));
        return rows;
    }

    private List<Column.Row> panelRows(Data d, Measure m, HeatControlColumn.Texts t) {
        var p = picked;
        boolean editor = host.mayBuild();
        var pending = new java.util.HashSet<>(acknowledging.values());
        if (p == null) {
            var alarms = new ArrayList<FlowsheetPanel.Alarm>();
            for (var a : d.alarms()) alarms.add(alarm(a, t));
            var listed = new ArrayList<FlowsheetPanel.Listed>();
            for (var f : d.faces())
                listed.add(new FlowsheetPanel.Listed(f.id(), f.tag(), switch (f) {
                    case DcsColumns.Loop l -> t.get(l.enabled() ? "control.dcs.auto" : "control.dcs.hand") + " " + (l.reads() + " " + l.unit()).strip();
                    case DcsColumns.Program pr -> pr.status();
                }));
            var recorded = new ArrayList<String>();
            for (var r : d.recorded()) recorded.add(r.contains("id") ? r.getString("id") : "—");
            return FlowsheetPanel.nothing(alarms, listed, recorded, editor, pending, t);
        }
        switch (p.kind()) {
            case "stream" -> {
                var stream = stream(p.slot());
                if (stream == null) return List.of();
                var details = details(m, t);
                var rows = new ArrayList<Column.Row>();
                rows.add(details.readings());
                rows.addAll(FlowsheetPanel.stream(stream.name(), editor, t));
                rows.addAll(routeActions(stream, t));
                rows.add(details.contents());
                return rows;
            }
            case "controller" -> {
                var face = face(d, p.key());
                var b = bubble(p.key());
                if (face == null || b == null) return List.of(new Column.Paragraph(t.get("control.waiting"), Palette.MUTED));
                String output = b.outputs().isEmpty() || b.outputs().getFirst().tile().isEmpty() ? null : b.outputs().getFirst().tile();
                var rows = new ArrayList<>(FlowsheetPanel.controller(face, editor, output, m, t));
                rows.addAll(FlowsheetPanel.raised(alarms(d, a -> a.hasUUID("panel") && a.getUUID("panel").toString().equals(p.key()), t), editor, pending, t));
                return rows;
            }
            case "instrument" -> {
                var b = bubble(p.key());
                if (b == null) return List.of();
                var row = live.get(b.key());
                var value = row == null ? new String[]{"—", ""} : host.reading(row);
                String q = row == null ? "" : row.getString("quality");
                boolean reads = !q.isEmpty() && !value[0].equals("—"), stands = reads && row.getBoolean("stale");
                String quality = t.get("control.dcs.quality." + (!reads ? "unavailable" : stands ? "held" : q.toLowerCase(Locale.ROOT)));
                var readers = new ArrayList<String>();
                for (var c : plant.bubbles()) if (c.controller() && c.reads().contains(b.key())) readers.add(c.id());
                String where = b.at().tile().isEmpty() ? null : t.get("control.flowsheet.where", b.at().tile());
                boolean recorded = recorded(b.key());
                var rows = new ArrayList<>(FlowsheetPanel.instrument((b.id() + " " + b.name()).strip(), value[0], value[1], quality, null, where,
                        recorded, host.recorded().size() >= DcsColumns.TRENDS, editor, readers, stands, m, t));
                rows.addAll(FlowsheetPanel.raised(alarms(d, a -> a.hasUUID("instance") && a.getUUID("instance").toString().equals(b.key()), t), editor, pending, t));
                return rows;
            }
            case "member" -> {
                var tile = tile(p.key());
                var part = part(p);
                if (tile == null || part == null) return List.of();
                int i = Math.clamp(unit, 0, Math.max(0, part.labels().size() - 1));
                String label = part.labels().isEmpty() ? part.part() : part.labels().get(i);
                var rows = new ArrayList<>(FlowsheetPanel.equipment(label, tile.id(), i + 1, part.devices().size(), readings(tile, p.slot()),
                        state(part.state(), t), hosted(d, label), editor, false, own(d), m, t));
                rows.addAll(equipmentAlarms(d, editor, pending, t));
                return rows;
            }
            default -> {
                var tile = tile(p.key());
                if (tile == null) return List.of();
                var rows = new ArrayList<>(FlowsheetPanel.equipment((tile.id() + " " + tile.name()).strip(), null, 1, 1, readings(tile, null),
                        state(tile.state(), t), hosted(d, tile.id()), editor, pageKey(d) != null, own(d), m, t));
                rows.addAll(equipmentAlarms(d, editor, pending, t));
                return rows;
            }
        }
    }

    private DcsStreamDetails.View details(Measure measure, HeatControlColumn.Texts t) {
        var matched = sampledStream.equals(pickedStream()) ? sample : DcsStreamDetails.Sample.UNAVAILABLE;
        var units = host.units();
        var last = detailsLayout;
        if (last != null && last.sample().equals(matched) && last.units().equals(units) && last.measure() == measure) return last.view();
        var catalog = MaterialRuntime.active();
        var details = DcsStreamDetails.of(matched, units, PlantGlass.panelArea(view.box()).w(), measure, t,
                id -> ProcessUi.materialName(catalog.name(id)), CompositionTable.componentOrder(catalog));
        detailsLayout = new DetailsLayout(matched, units, measure, details);
        return details;
    }

    void drawComposition(Canvas canvas, Rect box, Measure measure, HeatControlColumn.Texts t) {
        var composition = details(measure, t).composition();
        if (composition != null) composition.draw(canvas, box);
    }

    @Nullable String portHover(double x, double y, HeatControlColumn.Texts t) {
        if (layout == null || renameKey != null || gestures.mode() != PlantGestures.Mode.NONE
                || !gestures.room().contains(x, y)) return null;
        var hit = layout.at(view.designX(x), view.designY(y), view.zoom());
        return hit == null || hit.kind() != SheetLayout.Kind.PORT ? null : PortHover.plant(layout, hit.place(), t);
    }

    /**
     * A view's alarm row as the panel lists it (brief 15): a channel's instrument key, label and alarm word, picking its bubble; a
     * program alarm's controller key, label and text, picking its controller.
     */
    private static FlowsheetPanel.Alarm alarm(CompoundTag a, HeatControlColumn.Texts t) {
        boolean program = a.hasUUID("panel");
        String key = program ? a.getUUID("panel").toString() : a.hasUUID("instance") ? a.getUUID("instance").toString() : "";
        String words = program ? a.getString("text") : t.get("control.alarm." + a.getString("alarm").toLowerCase(Locale.ROOT));
        return new FlowsheetPanel.Alarm(key, a.getString("label"), words, a.hasUUID("id") ? a.getUUID("id").toString() : "", a.getBoolean("acknowledged"),
                (program ? "pick:controller:" : "pick:instrument:") + key);
    }

    /** The view's alarm rows {@code which} accepts, as the panel lists them. */
    private static List<FlowsheetPanel.Alarm> alarms(Data d, java.util.function.Predicate<CompoundTag> which, HeatControlColumn.Texts t) {
        var out = new ArrayList<FlowsheetPanel.Alarm>();
        for (var a : d.alarms()) if (which.test(a)) out.add(alarm(a, t));
        return out;
    }

    /** The picked equipment's raised alarm channels, each with its Acknowledge (brief 15). */
    private List<Column.Row> equipmentAlarms(Data d, boolean editor, java.util.Set<String> pending, HeatControlColumn.Texts t) {
        var devices = pickedDevices();
        return FlowsheetPanel.raised(alarms(d, a -> a.hasUUID("instance") && devices.contains(a.getLong("host")), t), editor, pending, t);
    }

    /** The picked equipment's devices: a tile's hosts, or the member unit's shown (Previous and Next move it). */
    private List<Long> pickedDevices() {
        var p = picked;
        if (p == null) return List.of();
        var t = tile(p.key());
        if (t == null) return List.of();
        if (!p.kind().equals("member")) return t.hosts();
        var part = part(p);
        if (part == null || part.devices().isEmpty()) return List.of();
        return List.of(part.devices().get(Math.clamp(unit, 0, part.devices().size() - 1)));
    }

    /** The picked device that may get its own controller and has none (the view's {@code pickAdd}), 0 for none. */
    private long addHost() {
        var devices = pickedDevices();
        for (long h : pickAdd) if (devices.contains(h)) return h;
        return 0;
    }

    /** Brief 14's rows of the picked equipment: Open page (not a column's or a converter's tile), its Outputs, Add controller. */
    private com.wormzjl.icheme.client.gui.control.FlowsheetPanel.Own own(Data d) {
        var devices = pickedDevices();
        var p = picked;
        boolean member = p != null && p.kind().equals("member");
        var t = p == null ? null : tile(p.key());
        boolean openPage = !devices.isEmpty() && t != null && !t.key().startsWith(PlantSheet.TEE) && (member || pageKey(d) == null);
        var outputs = new ArrayList<com.wormzjl.icheme.client.gui.control.FlowsheetPanel.Output>();
        if (pickOutputs != null)
            for (var r : pickOutputs) {
                var c = (CompoundTag) r;
                if (devices.contains(c.getLong("host")))
                    outputs.add(new com.wormzjl.icheme.client.gui.control.FlowsheetPanel.Output(c.getString("kind"), c.getString("word"), c.getString("holder"), c.getString("holderId"), c.getInt("index")));
            }
        return new com.wormzjl.icheme.client.gui.control.FlowsheetPanel.Own(openPage, outputs, addHost() != 0);
    }

    private static @Nullable String state(String state, HeatControlColumn.Texts t) {
        return state.isEmpty() ? null : t.get("control.flowsheet.state." + state);
    }

    /**
     * Tile {@code tile}'s readings (at {@code slot}, where given): the instruments anchored on it (either of a run's two slots),
     * then its own channels and the instruments on it the server sends for the pick ({@code pickReadings}, the Tags page's rows),
     * each once; a member with none says its column carries none ({@link FlowsheetPanel#COLUMN_NONE}).
     */
    private List<FlowsheetPanel.Reading> readings(PlantSheet.Tile tile, @Nullable String slot) {
        var out = new ArrayList<FlowsheetPanel.Reading>();
        var seen = new java.util.HashSet<String>();
        for (var b : plant.bubbles()) {
            if (b.controller() || !b.at().tile().equals(tile.id())) continue;
            if (slot != null && !slot.equals(b.at().slot()) && !slot.equals(b.at().slot2())) continue;
            var row = live.get(b.key());
            var value = row == null ? new String[]{"—", ""} : host.reading(row);
            out.add(new FlowsheetPanel.Reading(b.id(), value[0], value[1], row != null && row.getBoolean("stale")));
            seen.add(b.key());
        }
        var sent = pickReadings;
        if (sent != null && sent.getString("tile").equals(tile.key()) && sent.getString("slot").equals(slot == null ? "" : slot)) {
            for (var e : sent.getList("rows", Tag.TAG_COMPOUND)) {
                var row = (CompoundTag) e;
                if (row.hasUUID("instance") && seen.contains(row.getUUID("instance").toString())) continue;
                var value = row.contains("value", Tag.TAG_DOUBLE) ? host.reading(row) : new String[]{"—", ""};
                out.add(new FlowsheetPanel.Reading((row.getString("id") + " " + row.getString("name")).strip(), value[0], value[1], row.getBoolean("stale")));
            }
            // Rows past the ones sent still count toward "and n more".
            for (int i = sent.getList("rows", Tag.TAG_COMPOUND).size(); i < sent.getInt("count"); i++) out.add(FlowsheetPanel.Reading.MORE);
            if (out.isEmpty() && sent.getBoolean("member")) out.add(FlowsheetPanel.COLUMN_NONE);
        }
        return out;
    }

    /** A faceplate of the controller {@code key}. */
    private static DcsColumns.@Nullable Face face(Data d, String key) {
        for (var f : d.faces()) if (f.id().equals(key)) return f;
        return null;
    }

    /** The faceplate of the controller an equipment hosts (its ID is the equipment's label). */
    private static DcsColumns.@Nullable Face hosted(Data d, String label) {
        for (var f : d.faces()) if (f.tag().equals(label)) return f;
        return null;
    }

    private boolean recorded(String key) {
        for (var id : host.recorded()) if (id.toString().equals(key)) return true;
        return false;
    }

    private PlantBubbles.@Nullable Bubble bubble(String key) {
        for (var b : plant.bubbles()) if (b.key().equals(key)) return b;
        return null;
    }

    private PlantSheet.@Nullable Tile tile(@Nullable String id) {
        if (id == null) return null;
        for (var t : plant.tiles()) if (t.id().equals(id)) return t;
        return null;
    }

    private PlantSheet.@Nullable Stream stream(String key) {
        for (var stream : shownStreams) if (stream.key().equals(key)) return stream;
        return null;
    }

    private PlantSheet.@Nullable Tile hostTile(long host) {
        for (var t : plant.tiles()) if (t.hosts().contains(host)) return t;
        return null;
    }

    private PlantSheet.@Nullable Part part(PlantOverlay.Pick p) {
        var t = tile(p.key());
        if (t == null) return null;
        for (var part : t.parts()) if ((part.part() + ":" + part.index()).equals(p.slot())) return part;
        return null;
    }

    /** What decides the panel's rows and widgets: the pick, the unit, the rows' kinds and keys (no value, no cursor, no drag). */
    String signature(Data d, boolean narrow, Measure m, HeatControlColumn.Texts t) {
        var sb = new StringBuilder().append(picked).append(':').append(unit).append(':').append(narrow).append(':').append(renameKey).append(':');
        shape(rows(d, narrow, m, t), sb);
        return sb.toString();
    }

    private static void shape(List<Column.Row> rows, StringBuilder sb) {
        for (var r : rows) {
            sb.append(r.getClass().getSimpleName()).append(',');
            if (r instanceof Column.Buttons b) for (var k : b.buttons()) sb.append(k.key()).append(k.text()).append(k.active()).append(k.latched()).append(';');
            if (r instanceof Column.Field f) sb.append(f.key()).append(f.unit());
            if (r instanceof Column.Gap gap) sb.append(gap.height());
            if (r instanceof Column.Choice c) sb.append(c.action()).append(c.colour());
            // A Hand position's selector (brief 15): its keys and which position is latched.
            if (r instanceof Column.Selector s)
                for (var k : List.of(s.off(), s.on())) sb.append(k.key()).append(k.active()).append(k.latched()).append(';');
            if (r instanceof Column.Group g) {
                sb.append('[');
                shape(g.rows(), sb);
                sb.append(']');
            }
        }
    }

    // ---- The status line ----

    /** The status line: the reply of a find or a place; the picked thing; else what is on the network and the newest alarm. */
    String status(Data d) {
        if (!reply.isEmpty()) return reply;
        var p = picked;
        if (p != null) {
            switch (p.kind()) {
                case "stream" -> {
                    var stream = stream(p.slot());
                    if (stream != null) return stream.name().isEmpty() ? host.text("control.flowsheet.stream") : stream.name();
                }
                case "instrument" -> {
                    var b = bubble(p.key());
                    var row = b == null ? null : live.get(b.key());
                    var value = row == null ? new String[]{"—", ""} : host.reading(row);
                    if (b != null) return host.text("control.flowsheet.status.instrument", b.id(), (value[0] + " " + value[1]).strip());
                }
                case "controller" -> {
                    var b = bubble(p.key());
                    if (b != null) return host.text("control.flowsheet.status.controller", b.id(), b.name().isEmpty() ? b.letters() : b.name());
                }
                case "member" -> {
                    var part = part(p);
                    if (part != null && !part.labels().isEmpty())
                        return host.text("control.flowsheet.status.member", part.labels().get(Math.clamp(unit, 0, part.labels().size() - 1)), p.key());
                }
                default -> {
                    var t = tile(p.key());
                    if (t != null) return host.text("control.flowsheet.status.tile", (t.id() + " " + t.name()).strip());
                }
            }
        }
        int instruments = 0, controllers = 0;
        for (var b : plant.bubbles()) if (b.controller()) controllers++;
        else instruments++;
        var sb = new StringBuilder(host.text("control.flowsheet.status.network", plant.tiles().size(), instruments, controllers));
        if (plant.hidden() > 0) sb.append(' ').append(host.text("control.flowsheet.status.hidden", plant.hidden()));
        // A held network's readings stand: said ahead of the count, after an alarm not acknowledged.
        if (held) sb.insert(0, host.text("control.flowsheet.status.held") + " ");
        if (!d.alarms().isEmpty()) {
            // The list holds the alarms not acknowledged first (brief 15): the first stands for the others; with one not
            // acknowledged, the count of those.
            var first = d.alarms().getFirst();
            String words = first.getString("label") + " " + (first.hasUUID("panel") ? first.getString("text")
                    : host.text("control.alarm." + first.getString("alarm").toLowerCase(Locale.ROOT)));
            long open = unacknowledged(d);
            // Not acknowledged: that sentence leads, so a narrow line cuts the network's count and not the alarm.
            if (open > 0) sb.insert(0, (open == 1 ? host.text("control.flowsheet.status.unacknowledged", words)
                    : host.text("control.flowsheet.status.unacknowledged.many", open, words)) + " ");
            else sb.append(' ').append(d.alarms().size() == 1 ? host.text("control.flowsheet.status.alarm", words)
                    : host.text("control.flowsheet.status.alarms", d.alarms().size(), words));
        }
        return sb.toString();
    }

    /** How many of the view's alarms are not acknowledged (brief 15). */
    private static long unacknowledged(Data d) {
        return d.alarms().stream().filter(a -> !a.getBoolean("acknowledged")).count();
    }

    /** The status line's tone: red with an alarm not acknowledged (brief 15), amber with an acknowledged one, a held network or a reply, else muted. */
    int statusTone(Data d) {
        if (reply.isEmpty() && picked == null && unacknowledged(d) > 0) return Palette.RED;
        return !reply.isEmpty() || picked == null && (held || !d.alarms().isEmpty()) ? Palette.WARN : Palette.MUTED;
    }

    // ---- Drawing ----

    /** The status line and the glass (PlantGlass): the sheet, the bubbles with their values, the pick, a moving tile, the panel's page, the console's values. */
    void drawGlass(Canvas c, Skin skin, Rect statusLine, Rect glass, boolean panel, Data d, HeatControlColumn.Texts t) {
        PlantGlass.Sheet sheet = null;
        if (layout != null && state != null) {
            sheet = new PlantGlass.Sheet(layout, state, overlay, bubbleValues(d.alarms()), streamMove(), flowDirections);
        }
        var box = PlantGlass.draw(c, skin, statusLine, status(d), statusTone(d), glass, view, sheet, picked, gestures.moving(), panel, t);
        // The console's values (brief B): the readings it records, in a strip at the glass's left while the sheet keeps its room.
        if (valuesShow(panel) != values) cover();
        var readouts = values ? com.wormzjl.icheme.client.gui.control.WallViews.readouts(d.recorded(), d.alarms(), host.units(), t)
                : List.<com.wormzjl.icheme.client.gui.control.ValueStrip.Readout>of();
        valueSlots = readouts.isEmpty() ? List.of()
                : com.wormzjl.icheme.client.gui.control.ValueStrip.drawConsole(c, com.wormzjl.icheme.client.gui.control.ValueStrip.console(box), readouts, t);
    }

    /** Each instrument bubble's value and tone by its key. */
    private Map<String, PlantOverlay.Shown> bubbleValues(List<CompoundTag> alarms) {
        var units = host.units();
        var last = bubbleValues;
        if (last != null && last.live() == live && last.alarms() == alarms && last.plant() == plant && last.units().equals(units)) return last.shown();
        // In alarm: 2 not acknowledged (the red fill), 3 acknowledged (the red ring and letters, no fill; brief 15).
        var tones = new HashMap<String, Integer>();
        for (var a : alarms) if (a.hasUUID("instance")) tones.put(a.getUUID("instance").toString(), a.getBoolean("acknowledged") ? 3 : 2);
        var shown = new HashMap<String, PlantOverlay.Shown>();
        for (var b : plant.bubbles()) {
            if (b.controller()) continue;
            var row = live.get(b.key());
            var value = row == null ? new String[]{"—", ""} : host.reading(row);
            shown.put(b.key(), new PlantOverlay.Shown((value[0] + " " + value[1]).strip(), tones.getOrDefault(b.key(), value[0].equals("—") || row.getBoolean("stale") ? 1 : 0)));
        }
        bubbleValues = new BubbleValues(live, alarms, plant, units, shown);
        return shown;
    }

    /** Whether the console's values show on the canvas with the panel shown or not: a reading recorded and the sheet's room kept. */
    private boolean valuesShow(boolean panel) {
        var box = view.box();
        return box.w() > 0 && com.wormzjl.icheme.client.gui.control.ValueStrip.shows(box, panel ? PlantGlass.cover(box) : 0, host.recorded().size());
    }

    /** The picked recorded reading's last 30 minutes in {@code well}, the panel's trend gap. */
    void drawTrend(Canvas c, Rect well, Rect viewport, int mx, int my, ProgramUnits units, Measure m, HeatControlColumn.Texts t) {
        var trend = pickTrend;
        if (trend == null || picked == null || !trend.hasUUID("pick") || !trend.getUUID("pick").toString().equals(picked.key())) return;
        var readings = trend.getList("readings", Tag.TAG_COMPOUND);
        if (readings.isEmpty()) return;
        var language = Language.getInstance();
        var last = pickLine;
        if (last == null || last.trend() != trend || !last.units().equals(units) || last.language() != language)
            pickLine = last = new PickLine(trend, units, language, TrendReadings.line(readings.getCompound(0), DcsColumns.TREND_COLOURS.getFirst(), units, t));
        var line = last.line();
        var plot = TrendPlot.layout(well, List.of(line), m);
        var hover = viewport.contains(mx, my) ? plot.hover(mx, my, 0) : null;
        int seconds = trend.getInt("seconds");
        if (seconds <= 0) seconds = DcsColumns.SPAN_SECONDS.get(1);
        String age = hover == null ? "" : TrendPlot.compactAgo(TrendPlot.age(hover.sample(), line.points().length, seconds), t);
        plot.draw(c, TrendPlot.marks(seconds, t), 0, hover, age, viewport);
    }

    /** The zoom keys' places in their tray over the canvas {@code box}: out, in, fit. */
    static List<Rect> zoomKeys(Rect box) {
        return SimulatorFrame.zoomKeys(box);
    }

    /** The zoom keys as display keys. */
    static List<Column.Button> zoomButtons(HeatControlColumn.Texts t) {
        var out = new ArrayList<Column.Button>();
        for (var k : List.of("out", "in", "fit"))
            out.add(new Column.Button("zoom:" + k, t.get("control.flowsheet.zoom_" + k), true, t.get("control.flowsheet.zoom_" + k + ".hint"), false, true));
        return out;
    }
}
