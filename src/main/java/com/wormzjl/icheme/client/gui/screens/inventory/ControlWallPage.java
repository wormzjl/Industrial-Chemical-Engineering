package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.control.WallColumns;
import com.wormzjl.icheme.runtime.control.ColumnCommands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** The wall's choice of a DCS terminal to mirror. */
final class ControlWallPage {
    interface Host {
        boolean mayBuild();

        long nextSequence();

        UUID wall();

        void link(long sequence, UUID target, long revision, boolean linked);

        void page(int index);
    }

    private final Host host;
    private final HashMap<Long, UUID> pending = new HashMap<>();
    private List<WallColumns.Source> sources = List.of();
    private long revision = -1, lastRequest;
    private int page, pages = 1;
    private boolean linked, rejected;

    ControlWallPage(Host host) {
        this.host = host;
    }

    void receive(CompoundTag view) {
        if (!view.contains("wallRevision", Tag.TAG_LONG)) return;
        sources = view.getList("wallLinks", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .map(row -> new WallColumns.Source(row.getUUID("id"), row.getString("name"),
                        BlockPos.of(row.getLong("position")).toShortString(), row.getBoolean("linked"), row.getBoolean("reachable"))).toList();
        revision = view.getLong("wallRevision");
        linked = view.getBoolean("wallLinked");
        page = view.getInt("displayPage");
        pages = Math.max(1, view.getInt("displayPages"));
    }

    List<Column.Row> rows(int width, Measure m, HeatControlColumn.Texts t) {
        if (revision < 0) return List.of(new Column.Paragraph(t.get("control.waiting"), Palette.MUTED));
        return WallColumns.sources(new WallColumns.Sources(host.mayBuild(), linked, sources, page, pages,
                new HashSet<>(pending.values()), pending.containsValue(host.wall()), rejected), width, m, t);
    }

    boolean act(String key) {
        if (key.equals("wall:previous") || key.equals("wall:next")) {
            host.page(Math.clamp(page + (key.endsWith("next") ? 1 : -1), 0, pages - 1));
            return true;
        }
        if (!host.mayBuild() || revision < 0) return false;
        if (key.equals("wall:unlink")) {
            if (linked) edit(host.wall(), false);
            return true;
        }
        if (!key.startsWith("wall:link:")) return false;
        for (var source : sources)
            if (source.reachable() && !source.selected() && key.equals("wall:link:" + source.id())) {
                edit(source.id(), true);
                break;
            }
        return true;
    }

    private void edit(UUID target, boolean select) {
        if (pending.containsValue(target)) return;
        lastRequest = host.nextSequence();
        pending.put(lastRequest, target);
        rejected = false;
        host.link(lastRequest, target, revision, select);
    }

    boolean answer(long sequence, String result) {
        if (pending.remove(sequence) == null) return false;
        if (sequence == lastRequest) rejected = !ColumnCommands.APPLIED.equals(result);
        return true;
    }

    String signature() {
        return sources + ":" + revision + ":" + linked + ":" + page + ":" + pages + ":" + pending.keySet() + ":" + rejected;
    }
}
