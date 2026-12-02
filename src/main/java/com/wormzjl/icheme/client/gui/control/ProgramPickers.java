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

    /** The filter keys, two a row: what a reading or a handle carries. */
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

    /** The candidates {@code filter} admits. */
    public static List<Candidate> filtered(List<Candidate> all, Filter filter) {
        return all.stream().filter(c -> filter.admits(c.offered())).toList();
    }

    /**
     * The picker's rows: {@code handles} picks a handle, else a reading; {@code all} the server's page {@code page} of
     * {@code pages} (its paging keys {@code devices:prev} and {@code devices:next}, as the simple form's lists page),
     * {@code requested} the page asked for.
     */
    public static List<Column.Row> rows(boolean handles, List<Candidate> all, Filter filter, int page, int requested, int pages, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        var choices = new ArrayList<Column.Row>();
        for (var c : filtered(all, filter)) {
            if (c.holder() == null) choices.add(new Column.Choice(c.label(), c.hint(), c.chosen(), c.key()));
            else choices.add(new Column.Choice(t.get(KEY + "held_by", c.label(), c.holder()), c.hint(), c.chosen(), c.chosen() ? c.key() : null));
        }
        if (choices.isEmpty()) choices.add(new Column.Paragraph(t.get(handles ? KEY + "no_handles" : KEY + "no_readings"), Palette.TEXT));
        rows.add(new Column.Group(t.get(handles ? KEY + "pick_handle" : KEY + "pick_reading"), t.get(handles ? KEY + "pick_handle.hint" : KEY + "pick_reading.hint"), choices));
        // The filter keys under the list: in a small panel the choices come first. Two a row (brief 16: the words written out),
        // a row stacking where one does not fit.
        var filters = Filter.values();
        for (int i = 0; i < filters.length; i += 2) {
            var keys = new ArrayList<Column.Button>();
            for (int j = i; j < Math.min(filters.length, i + 2); j++)
                keys.add(new Column.Button("filter:" + filters[j].name(), t.get(filters[j].key()), true, t.get(KEY + "filter.hint"), filters[j] == filter, true));
            rows.add(new Column.Buttons(keys));
        }
        rows.addAll(ControlColumns.navigation(page, requested, pages, "devices", (k, a) -> t.get(k, a)));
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
