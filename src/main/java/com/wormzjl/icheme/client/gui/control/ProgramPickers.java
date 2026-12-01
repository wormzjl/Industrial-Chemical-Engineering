package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.ControlColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.science.control.Dimension;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The Program page's pickers (batch 2026-12-01-control-system, brief 5; sheet 05) and its Templates list (sheet 06), as the
 * panel's rows: a filter by what is read, one choice a reading or a handle, paged, and Back. A handle another box holds shows
 * who holds it and is not choosable. No Minecraft class.
 */
public final class ProgramPickers {
    private ProgramPickers() {}

    static final String KEY = ProgramPage.KEY;

    /** The filter keys, three a row: what a reading or a handle carries. */
    public enum Filter {
        ALL(Set.of()), P(Set.of(Dimension.PRESSURE)), T(Set.of(Dimension.TEMPERATURE)), F(Set.of(Dimension.MASS_FLOW, Dimension.VOLUME_FLOW)),
        L(Set.of(Dimension.LEVEL, Dimension.LEVEL_SHARE)), N(Set.of(Dimension.SPEED)), A(Set.of(Dimension.FRACTION)), W(Set.of(Dimension.POWER)),
        X(Set.of(Dimension.STATE, Dimension.NUMBER));

        final Set<Dimension> dimensions;

        Filter(Set<Dimension> dimensions) {
            this.dimensions = dimensions;
        }

        public boolean admits(List<Dimension> offered) {
            return this == ALL || offered.stream().anyMatch(dimensions::contains);
        }

        public String key() {
            return KEY + "filter." + name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * One choice: its action key ({@code pick:<uuid>} or {@code pick:<host>:<kind>}), its label, its hover, what it carries, and
     * the box that holds it (null: free). {@code chosen}: the block holds it now.
     */
    public record Candidate(String key, String label, String hint, List<Dimension> offered, @Nullable String holder, boolean chosen) {}

    /** Choices a page. */
    public static final int PAGE = 8;

    /** The candidates {@code filter} admits. */
    public static List<Candidate> filtered(List<Candidate> all, Filter filter) {
        return all.stream().filter(c -> filter.admits(c.offered())).toList();
    }

    public static int pages(List<Candidate> all, Filter filter) {
        return Math.max(1, (filtered(all, filter).size() + PAGE - 1) / PAGE);
    }

    /** The picker's rows: {@code handles} picks a handle, else a reading. */
    public static List<Column.Row> rows(boolean handles, List<Candidate> all, Filter filter, int page, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        var filters = Filter.values();
        for (int i = 0; i < filters.length; i += 3) {
            var keys = new ArrayList<Column.Button>();
            for (int j = i; j < i + 3; j++)
                keys.add(new Column.Button("filter:" + filters[j].name(), t.get(filters[j].key()), true, t.get(KEY + "filter.hint"), filters[j] == filter, true));
            rows.add(new Column.Buttons(keys));
        }
        var shown = filtered(all, filter);
        int pages = Math.max(1, (shown.size() + PAGE - 1) / PAGE);
        int p = Math.clamp(page, 0, pages - 1);
        var choices = new ArrayList<Column.Row>();
        for (var c : shown.subList(Math.min(shown.size(), p * PAGE), Math.min(shown.size(), (p + 1) * PAGE))) {
            if (c.holder() == null) choices.add(new Column.Choice(c.label(), c.hint(), c.chosen(), c.key()));
            else choices.add(new Column.Choice(t.get(KEY + "held_by", c.label(), c.holder()), c.hint(), c.chosen(), c.chosen() ? c.key() : null));
        }
        if (choices.isEmpty()) choices.add(new Column.Paragraph(t.get(handles ? KEY + "no_handles" : KEY + "no_readings"), Palette.TEXT));
        rows.add(new Column.Group(t.get(handles ? KEY + "pick_handle" : KEY + "pick_reading"), t.get(handles ? KEY + "pick_handle.hint" : KEY + "pick_reading.hint"), choices));
        rows.addAll(ControlColumns.navigation(p, pages, "browse", (k, a) -> t.get(k, a)));
        rows.add(new Column.Buttons(List.of(new Column.Button("back", t.get("control.back"), true, null))));
        return rows;
    }

    /** The Templates list: one choice a template, the chosen one's hint under it. */
    public static List<Column.Row> templates(int chosen, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        var all = ProgramTemplates.Template.values();
        for (int i = 0; i < all.length; i++)
            rows.add(new Column.Choice(t.get(all[i].key()), t.get(all[i].key() + ".hint"), i == chosen, "template:" + i));
        return List.of(new Column.Group(t.get(KEY + "templates"), t.get(KEY + "templates.hint"), rows));
    }

}
