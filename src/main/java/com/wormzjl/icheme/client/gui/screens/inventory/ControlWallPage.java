package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.runtime.control.ColumnCommands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

/** The DCS terminal's list of display walls reached by its data bus. */
final class ControlWallPage {
    interface Host {
        boolean mayBuild();

        long nextSequence();

        void link(long sequence, UUID wall, long revision, boolean linked);

        void page(int index);
    }

    private record Display(UUID id, BlockPos position, long revision, boolean linked) {}

    private final Host host;
    private final HashMap<Long, UUID> pending = new HashMap<>();
    private List<Display> walls = List.of();
    private int page, pages = 1;
    private boolean rejected;

    ControlWallPage(Host host) {
        this.host = host;
    }

    void receive(CompoundTag view) {
        if (!view.contains("wallLinks", Tag.TAG_LIST)) return;
        var displays = new ArrayList<Display>();
        for (var entry : view.getList("wallLinks", Tag.TAG_COMPOUND)) {
            var wall = (CompoundTag) entry;
            displays.add(new Display(wall.getUUID("id"), BlockPos.of(wall.getLong("position")), wall.getLong("revision"),
                    wall.getBoolean("linked")));
        }
        walls = List.copyOf(displays);
        page = view.getInt("displayPage");
        pages = Math.max(1, view.getInt("displayPages"));
    }

    List<Column.Row> rows(int width, Measure m, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        if (rejected) rows.add(new Column.Paragraph(t.get("control.wall.rejected"), Palette.WARN));
        if (walls.isEmpty()) rows.add(new Column.Paragraph(t.get("control.wall.no_displays"), Palette.MUTED));
        for (var wall : walls) {
            boolean applying = pending.containsValue(wall.id());
            var state = wall.linked() ? List.<Column.Row>of(new Column.Line(t.get("control.wall.linked"), Palette.MUTED))
                    : List.<Column.Row>of();
            var actions = new ArrayList<>(state);
            var action = applying ? "control.pending" : wall.linked() ? "control.wall.unlink" : "control.wall.link";
            if (host.mayBuild() || applying)
                actions.add(new Column.Buttons(List.of(new Column.Button("wall:link:" + wall.id(), t.get(action),
                        host.mayBuild() && !applying, null))));
            rows.add(new Column.Group(wall.position().toShortString(), null, actions));
        }
        if (pages > 1) rows.addAll(DcsColumns.keyRows(List.of(
                new Column.Button("wall:previous", t.get("control.previous"), page > 0, null),
                new Column.Button("wall:next", t.get("control.next"), page + 1 < pages, null)), width - 2 * Column.INSET, m));
        return rows;
    }

    boolean act(String key) {
        if (key.equals("wall:previous") || key.equals("wall:next")) {
            host.page(Math.clamp(page + (key.endsWith("next") ? 1 : -1), 0, pages - 1));
            return true;
        }
        if (!key.startsWith("wall:link:") || !host.mayBuild()) return false;
        for (var wall : walls) {
            if (!key.equals("wall:link:" + wall.id()) || pending.containsValue(wall.id())) continue;
            long r = host.nextSequence();
            pending.put(r, wall.id());
            rejected = false;
            host.link(r, wall.id(), wall.revision(), !wall.linked());
            break;
        }
        return true;
    }

    boolean answer(long sequence, String result) {
        if (pending.remove(sequence) == null) return false;
        rejected = !ColumnCommands.APPLIED.equals(result);
        return true;
    }

    String signature() {
        return walls + ":" + page + ":" + pages + ":" + pending.keySet() + ":" + rejected;
    }
}
