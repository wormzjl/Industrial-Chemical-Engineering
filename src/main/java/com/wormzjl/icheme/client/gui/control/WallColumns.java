package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Rows for selecting the DCS terminal that a display wall mirrors. */
public final class WallColumns {
    private WallColumns() {}

    /** One terminal from the wall's data network, including its selected terminal when it can be identified. */
    public record Source(UUID id, String name, String position, boolean selected, boolean reachable) {}

    public record Sources(boolean editor, boolean linked, List<Source> terminals, int page, int pages,
                          Set<UUID> pending, boolean unlinking, boolean rejected) {
        public Sources {
            terminals = List.copyOf(terminals);
            pending = Set.copyOf(pending);
        }
    }

    /** A wall can remove its binding even when the original terminal is disconnected or gone. */
    public static List<Column.Row> sources(Sources p, int width, Measure m, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        var current = p.terminals().stream().filter(Source::selected).findFirst().orElse(null);
        var source = new ArrayList<Column.Row>();
        if (current == null) {
            source.add(new Column.Paragraph(t.get(p.linked() ? "control.wall.source_unavailable" : "control.wall.source_none"), Palette.MUTED));
        } else {
            if (!current.name().isBlank()) source.add(new Column.Paragraph(current.name(), Palette.TEXT));
            source.add(new Column.Line(current.position(), Palette.MUTED));
            if (!current.reachable()) source.add(new Column.Paragraph(t.get("control.wall.source_disconnected"), Palette.WARN));
        }
        if (p.editor() && p.linked()) source.add(new Column.Buttons(List.of(new Column.Button("wall:unlink",
                t.get(p.unlinking() ? "control.pending" : "control.wall.unlink"), !p.unlinking(), null))));
        rows.add(new Column.Group(t.get("control.wall.source_current"), null, source));

        var candidates = p.terminals().stream().filter(terminal -> !terminal.selected() && terminal.reachable()).toList();
        if (candidates.isEmpty()) rows.add(new Column.Paragraph(t.get(p.linked() ? "control.wall.no_other_sources" : "control.wall.no_sources"), Palette.MUTED));
        for (var terminal : candidates) {
            var actions = new ArrayList<Column.Row>();
            if (!terminal.name().isBlank()) actions.add(new Column.Paragraph(terminal.name(), Palette.TEXT));
            if (p.editor()) {
                boolean applying = p.pending().contains(terminal.id());
                actions.add(new Column.Buttons(List.of(new Column.Button("wall:link:" + terminal.id(),
                        t.get(applying ? "control.pending" : "control.wall.link"), !applying, null))));
            }
            rows.add(new Column.Group(terminal.position(), null, actions));
        }
        if (p.pages() > 1) rows.addAll(DcsColumns.keyRows(List.of(
                new Column.Button("wall:previous", t.get("control.previous"), p.page() > 0, null),
                new Column.Button("wall:next", t.get("control.next"), p.page() + 1 < p.pages(), null)), width - 2 * Column.INSET, m));
        if (p.rejected()) rows.add(new Column.Paragraph(t.get("control.wall.rejected"), Palette.WARN));
        return List.copyOf(rows);
    }

}
