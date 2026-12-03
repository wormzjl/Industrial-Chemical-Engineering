package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScaledCanvas;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.client.gui.control.WallColumns;
import com.wormzjl.icheme.client.gui.control.WallPainter;
import com.wormzjl.icheme.client.gui.control.WallView;
import com.wormzjl.icheme.client.gui.control.WallViews;
import com.wormzjl.icheme.runtime.control.ColumnCommands;
import com.wormzjl.icheme.runtime.control.WallFacts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A display wall's own page, the console screen's Wall tab (control system brief 20, section 4.5): the draft of the wall's
 * layout, readings, title and sheet view, its edit pending until the engine answers, the glass's picture and its framing
 * drag. The screen forwards its keys, the Apply press, the picker's pick and the pointer on the glass.
 */
final class ControlWallPage {
    /** What the page needs of the screen. */
    interface Host {
        boolean mayBuild();

        long nextSequence();

        /** Sends the wall's edit (ControlNetwork.WallEdit). */
        void send(long sequence, long revision, WallFacts.Layout layout, String title, List<UUID> readings, WallFacts.@Nullable View view);
    }

    /** The least framed part, design px a side: a drag smaller than this is a press. */
    static final int LEAST_FRAME = 16;

    private final Host host;
    private CompoundTag view = new CompoundTag();
    private @Nullable WallFacts facts;
    private long revision;
    // The draft: what the page shows and Apply sends; null fields follow the facts.
    private WallFacts.@Nullable Layout layout;
    private @Nullable List<UUID> readings;
    private @Nullable String title;
    private boolean framedSet;
    private boolean framed;
    private WallFacts.@Nullable View frame;
    /** Rows of readings added from the picker that the view does not carry yet, by instance. */
    private final Map<UUID, CompoundTag> added = new HashMap<>();
    private final Set<Long> submitted = new HashSet<>();
    private String reply = "";
    private int selected = -1;
    // The framing drag, in canvas px of the wall: its start and where the pointer is.
    private double @Nullable [] dragFrom, dragTo;
    private @Nullable Rect picture;
    private double pictureScale = 1;

    ControlWallPage(Host host) {
        this.host = host;
    }

    /** The page's part of a view: the wall's view ({@code wallView}) and the station's revision ({@code wallRevision}). */
    void receive(CompoundTag page) {
        if (!page.contains("wallView", Tag.TAG_COMPOUND)) return;
        view = page.getCompound("wallView");
        revision = page.getLong("wallRevision");
        facts = WallViews.facts(view);
        if (facts != null) for (var id : facts.readings()) added.remove(id);
        if (selected >= readings().size()) selected = -1;
    }

    @Nullable WallFacts facts() {
        return facts;
    }

    boolean pending() {
        return !submitted.isEmpty();
    }

    WallFacts.Layout layout() {
        return layout != null ? layout : facts != null ? facts.layout() : WallFacts.Layout.SHEET_READINGS;
    }

    List<UUID> readings() {
        return readings != null ? readings : facts != null ? facts.readings() : List.of();
    }

    String title() {
        return title != null ? title : facts != null ? facts.title() : "";
    }

    boolean framed() {
        return framedSet ? framed : facts != null && facts.view() != null;
    }

    WallFacts.@Nullable View frame() {
        if (!framed()) return null;
        return frame != null ? frame : facts != null ? facts.view() : null;
    }

    /** Whether the draft differs from the facts: Apply sends it. */
    boolean dirty() {
        return facts != null && (layout() != facts.layout() || !readings().equals(facts.readings()) || !title().equals(facts.title())
                || !java.util.Objects.equals(frame(), facts.view()));
    }

    /** The page's rows as the builder lays them out. */
    WallColumns.Page page(ProgramUnits u, HeatControlColumn.Texts t) {
        var rows = rowsByInstance();
        var list = new ArrayList<WallColumns.Reading>();
        for (var id : readings()) {
            var row = rows.get(id);
            if (row == null) row = added.get(id);
            if (row == null || !row.contains("id")) {
                list.add(new WallColumns.Reading("—", t.get("control.wall.reading.gone"), ""));
                continue;
            }
            var v = row.contains("value", Tag.TAG_DOUBLE) ? WallViews.value(row, u) : new String[]{"—", ""};
            list.add(new WallColumns.Reading(row.getString("id"), row.getString("name"), (v[0] + " " + v[1]).strip()));
        }
        int cols = facts == null ? 2 : facts.cols(), rowsN = facts == null ? 1 : facts.rows();
        return new WallColumns.Page(host.mayBuild(), layout(), list, selected, title(), framed(),
                WallColumns.status(pending(), reply, cols, rowsN, t), WallColumns.tone(pending(), reply), cols, rowsN);
    }

    private Map<UUID, CompoundTag> rowsByInstance() {
        var out = new HashMap<UUID, CompoundTag>();
        for (var r : view.getList("readings", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) r;
            if (row.hasUUID("instance")) out.put(row.getUUID("instance"), row);
        }
        return out;
    }

    /** What decides the page's rows and widgets. */
    String signature(ProgramUnits u, HeatControlColumn.Texts t) {
        var p = page(u, t);
        return p.layout() + ":" + p.readings().size() + ":" + p.readings().stream().map(r -> r.id() + r.name()).toList() + ":" + p.selected()
                + ":" + p.framed() + ":" + p.status() + ":" + p.cols() + "x" + p.rows() + ":" + p.editor();
    }

    /** A key of the page; false for another's. */
    boolean act(String key) {
        if (!key.startsWith("wall:")) return false;
        if (key.startsWith("wall:reading:")) {
            selected = Integer.parseInt(key.substring(13));
            return true;
        }
        if (!host.mayBuild()) return true;
        var list = new ArrayList<>(readings());
        switch (key) {
            case "wall:remove" -> {
                if (selected >= 0 && selected < list.size()) {
                    list.remove(selected);
                    readings = List.copyOf(list);
                    selected = -1;
                }
            }
            case "wall:up", "wall:down" -> {
                int to = selected + (key.endsWith("up") ? -1 : 1);
                if (selected >= 0 && selected < list.size() && to >= 0 && to < list.size()) {
                    java.util.Collections.swap(list, selected, to);
                    readings = List.copyOf(list);
                    selected = to;
                }
            }
            case "wall:view:fit" -> {
                framedSet = true;
                framed = false;
            }
            case "wall:view:framed" -> {
                framedSet = true;
                framed = true;
            }
            default -> {
                if (key.startsWith("wall:layout:")) layout = WallFacts.Layout.values()[Math.clamp(Integer.parseInt(key.substring(12)), 0, 2)];
            }
        }
        return true;
    }

    /** The picker's pick: reading {@code id} (its Tags row {@code row}) joins the draft's readings where there is room. */
    void add(UUID id, CompoundTag row) {
        var list = new ArrayList<>(readings());
        if (list.contains(id) || list.size() >= WallFacts.READINGS) return;
        list.add(id);
        readings = List.copyOf(list);
        added.put(id, row.copy());
    }

    void typed(String text) {
        title = text.length() > WallFacts.TITLE ? text.substring(0, WallFacts.TITLE) : text;
    }

    /** Apply: the draft as the wall's edit, pending until answered; the page keeps taking input meanwhile. */
    void apply() {
        if (!host.mayBuild() || facts == null) return;
        long sequence = host.nextSequence();
        submitted.add(sequence);
        reply = "";
        host.send(sequence, revision, layout(), title(), readings(), frame());
    }

    /** An answer to a command; true where it was the page's. */
    boolean answer(long sequence, String text) {
        if (!submitted.remove(sequence)) return false;
        if (!ColumnCommands.APPLIED.equals(text)) reply = text;
        if (submitted.isEmpty() && ColumnCommands.APPLIED.equals(text)) {
            // The facts that come with the next view are the truth; the draft lets go of what they now hold.
            layout = null;
            readings = null;
            title = null;
            framedSet = false;
            frame = null;
        }
        return true;
    }

    // ---- The glass ----

    /** The wall as it would show with the draft, in the client's units and language. */
    WallView preview(ProgramUnits u, HeatControlColumn.Texts t) {
        var copy = view.copy();
        var rows = rowsByInstance();
        var list = new ListTag();
        for (var id : readings()) {
            var row = rows.get(id);
            if (row == null) row = added.get(id);
            if (row == null) {
                row = new CompoundTag();
                row.putUUID("instance", id);
            }
            list.add(row);
        }
        copy.put("readings", list);
        var draft = facts == null ? null : facts.set(layout(), title(), readings(), frame());
        return WallViews.of(copy, draft, u, t);
    }

    /** Draws the wall's picture in {@code well}, the glass's inside, scaled to fit, and the framing drag's rectangle. */
    void draw(Canvas c, Rect well, ProgramUnits u, HeatControlColumn.Texts t) {
        picture = null;
        if (facts == null) {
            c.text(t.get("control.waiting"), well.x() + 4, well.y() + 4, Palette.MUTED);
            return;
        }
        double s = WallColumns.scale(facts.cols(), facts.rows(), well.w(), well.h());
        int w = (int) Math.floor(facts.cols() * WallPainter.CELL * s), h = (int) Math.floor(facts.rows() * WallPainter.CELL * s);
        int x = well.x() + (well.w() - w) / 2, y = well.y() + (well.h() - h) / 2;
        picture = new Rect(x, y, w, h);
        pictureScale = s;
        c.clip(picture);
        WallPainter.paint(new ScaledCanvas(c, x, y, s), PanelSkin.DARK, preview(u, t), facts.cols(), facts.rows(), t);
        c.unclip();
        c.outline(x - 1, y - 1, w + 2, h + 2, Palette.LINE);
        if (dragFrom != null && dragTo != null) {
            int x0 = (int) Math.round(x + Math.min(dragFrom[0], dragTo[0]) * s), y0 = (int) Math.round(y + Math.min(dragFrom[1], dragTo[1]) * s);
            int x1 = (int) Math.round(x + Math.max(dragFrom[0], dragTo[0]) * s), y1 = (int) Math.round(y + Math.max(dragFrom[1], dragTo[1]) * s);
            c.outline(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0), Palette.ACCENT);
        }
    }

    /** A press on the glass at screen-relative ({@code x}, {@code y}): an editor's framing drag starts where Framed part is chosen. */
    boolean press(double x, double y) {
        if (picture == null || !picture.contains(x, y) || !host.mayBuild() || !framed()) return false;
        dragFrom = new double[]{(x - picture.x()) / pictureScale, (y - picture.y()) / pictureScale};
        dragTo = dragFrom.clone();
        return true;
    }

    boolean drag(double x, double y) {
        if (dragFrom == null || picture == null) return false;
        dragTo = new double[]{Math.clamp((x - picture.x()) / pictureScale, 0, facts.cols() * WallPainter.CELL),
                Math.clamp((y - picture.y()) / pictureScale, 0, facts.rows() * WallPainter.CELL)};
        return true;
    }

    /** The drag's end: its rectangle, in the sheet's design px through the picture's placement, becomes the framed part. */
    boolean release(Measure m, ProgramUnits u, HeatControlColumn.Texts t) {
        if (dragFrom == null) return false;
        var from = dragFrom;
        var to = dragTo;
        dragFrom = dragTo = null;
        if (facts == null || to == null) return true;
        var placement = WallPainter.placement(preview(u, t), facts.cols(), facts.rows(), m);
        if (placement == null) return true;
        var v = placement.view();
        double x0 = v.designX(Math.min(from[0], to[0])), y0 = v.designY(Math.min(from[1], to[1]));
        double x1 = v.designX(Math.max(from[0], to[0])), y1 = v.designY(Math.max(from[1], to[1]));
        if (x1 - x0 < LEAST_FRAME || y1 - y0 < LEAST_FRAME) return true;
        try {
            frame = new WallFacts.View((int) Math.floor(x0), (int) Math.floor(y0), (int) Math.ceil(x1 - x0), (int) Math.ceil(y1 - y0));
            framedSet = true;
            framed = true;
        } catch (IllegalArgumentException outOfReach) {
            reply = t.get("control.wall.frame.invalid");
        }
        return true;
    }

    /** Whether a framing drag is under way. */
    boolean dragging() {
        return dragFrom != null;
    }

}
