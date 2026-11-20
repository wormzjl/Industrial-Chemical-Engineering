package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.client.gui.common.OperationColumn.Units;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.OperationView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import org.jetbrains.annotations.Nullable;

import static com.wormzjl.icheme.client.gui.common.OperationColumn.KEY;
import static com.wormzjl.icheme.client.gui.common.OperationColumn.PAD;
import static com.wormzjl.icheme.client.gui.common.OperationColumn.PITCH;
import static com.wormzjl.icheme.client.gui.common.OperationColumn.TABLE_GAP;

/** The placed column's readout tabs, using the same measured layout in the screen and offline renderer. */
public final class OperationReadouts {
    private OperationReadouts() {
    }

    public enum Page {
        BASIC_INFO, COMPOSITIONS, HYDRAULICS, INTEGRITY, SOLVER;

        private String suffix() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Tab(Column.Button button, Rect slot) {
    }

    public enum Group {
        INPUT, OUTPUT, PA, UTILITIES;

        private static Group of(OperationView.CompositionKind kind) {
            return switch (kind) {
                case FEED -> INPUT;
                case OFF_GAS, SOUR_WATER, DISTILLATE, DRAW, BOTTOMS -> OUTPUT;
                case PUMPAROUND_DRAW -> PA;
                case CONDENSER_WATER_IN, CONDENSER_WATER_OUT, STRIPPING_STEAM, EJECTOR_MOTIVE -> UTILITIES;
            };
        }
    }

    public static List<Tab> tabs(OperationColumn.Layout layout, Page selected, boolean settings, Texts t, Measure m) {
        var names = new ArrayList<String>();
        for (var page : Page.values()) names.add(t.get(KEY + "readout." + page.suffix()));
        if (layout.compact()) names.add(t.get(KEY + "readout.settings"));
        Rect nav = layout.navigation();
        var tabs = new ArrayList<Tab>();
        if (layout.compact() && nav.w() < 230) {
            var labels = new ArrayList<>(names);
            labels.set(Page.HYDRAULICS.ordinal(), t.get(KEY + "readout.hydraulics.short"));
            labels.set(Page.INTEGRITY.ordinal(), t.get(KEY + "readout.integrity.short"));
            labels.set(Page.values().length, t.get(KEY + "readout.settings.short"));
            addTabs(tabs, labels, names, new int[]{0, 2, 4}, row(nav, 0), selected, settings, m);
            addTabs(tabs, labels, names, new int[]{1, 3, 5}, row(nav, 1), selected, settings, m);
        } else if (nav.h() > 18) {
            int split = layout.compact() ? 3 : 2;
            addTabs(tabs, names, names, indexes(0, split), row(nav, 0), selected, settings, m);
            addTabs(tabs, names, names, indexes(split, names.size()), row(nav, 1), selected, settings, m);
        } else {
            addTabs(tabs, names, names, indexes(0, names.size()), nav, selected, settings, m);
        }
        return List.copyOf(tabs);
    }

    private static int[] indexes(int from, int to) {
        return java.util.stream.IntStream.range(from, to).toArray();
    }

    private static Rect row(Rect nav, int line) {
        return new Rect(nav.x(), nav.y() + 22 * line, nav.w(), 18);
    }

    /** The four stream groups in a fixed strip, with the selected group's tables scrolling underneath. */
    public static List<Tab> compositionTabs(Rect well, Group selected, Texts t, Measure m) {
        var tabs = new ArrayList<Tab>();
        int width = (well.w() - 12) / Group.values().length;
        for (var group : Group.values()) {
            String suffix = group.name().toLowerCase(Locale.ROOT);
            String name = t.get(KEY + "composition.group." + suffix);
            var at = new Rect(well.x() + group.ordinal() * (width + 4), well.y(), width, 18);
            tabs.add(new Tab(new Column.Button("composition:" + suffix, m.cut(name, width - 6),
                    group != selected, name, group == selected), at));
        }
        return List.copyOf(tabs);
    }

    /** Shared with the light and dark panel skins' well insets. */
    public static Rect compositionWell(Rect glass) {
        return new Rect(glass.x() + 6, glass.y() + 6, glass.w() - 12, glass.h() - 13);
    }

    public static Rect compositionScroll(Rect well) {
        return new Rect(well.x(), well.y() + 22, well.w(), well.h() - 22);
    }

    private static void addTabs(List<Tab> tabs, List<String> labels, List<String> names, int[] indices,
                                Rect nav, Page selected, boolean settings, Measure m) {
        int gap = 4;
        int available = nav.w() - gap * (indices.length - 1);
        int[] widths = Arrays.stream(indices).map(i -> Math.max(40, m.width(labels.get(i)) + 8)).toArray();
        fit(widths, available);
        int x = nav.x();
        for (int j = 0; j < indices.length; j++) {
            int i = indices[j];
            boolean isSettings = i == Page.values().length;
            String key = isSettings ? "settings" : "readout:" + Page.values()[i].suffix();
            boolean latched = isSettings ? settings : !settings && selected.ordinal() == i;
            String name = names.get(i);
            int width = widths[j];
            tabs.add(new Tab(new Column.Button(key, m.cut(labels.get(i), width - 6), !latched, name, latched), new Rect(x, nav.y(), width, nav.h())));
            x += width + gap;
        }
    }

    private record Table(List<String[]> rows, int[] colours, boolean portDetails) {
        Table(List<String[]> rows) {
            this(rows, new int[0], false);
        }
    }

    private record Line(List<List<String>> cells, int height, int colour, List<String> detail) {
    }

    private record PlacedTable(int y, int[] widths, List<Line> lines, int height) {
    }

    public static final class Reading {
        private final List<PlacedTable> tables;
        private final int height;
        private final int cleanY;
        private final String hint;

        private Reading(List<PlacedTable> tables, int height, int cleanY, String hint) {
            this.tables = List.copyOf(tables);
            this.height = height;
            this.cleanY = cleanY;
            this.hint = hint;
        }

        public int height() {
            return height;
        }

        public @Nullable Rect cleanSlot(Rect box, int offset, int buttonWidth) {
            if (cleanY < 0) return null;
            return new Rect(box.x() + 4, box.y() + cleanY - offset, buttonWidth, 18);
        }

        public String hint() {
            return hint;
        }

        public void draw(Canvas c, Rect box, int offset, Measure m) {
            for (var table : tables) {
                int y = box.y() + table.y() - offset;
                for (int row = 0; row < table.lines().size(); row++) {
                    var line = table.lines().get(row);
                    if (y + line.height() < box.y()) {
                        y += line.height();
                        continue;
                    }
                    if (y >= box.bottom()) break;
                    boolean header = row == 0;
                    if (row > 0 && row % 2 == 0) c.fill(box.x(), y - 2, box.right(), y + line.height() - 2, DialogColumns.BAND);
                    int x = box.x() + 3;
                    for (int i = 0; i < line.cells().size(); i++) {
                        int dy = 0;
                        int colour = header ? Palette.MUTED : i == 0 ? line.colour() : Palette.ACCENT;
                        for (var cell : line.cells().get(i)) {
                            c.text(cell, i == 0 ? x : x + table.widths()[i] - PAD - m.width(cell), y + dy, colour);
                            dy += PITCH;
                        }
                        x += table.widths()[i];
                    }
                    if (!line.detail().isEmpty()) {
                        int detailY = y + line.height() - PITCH * line.detail().size();
                        for (var part : line.detail()) {
                            c.text(part, box.x() + 6, detailY, Palette.MUTED);
                            detailY += PITCH;
                        }
                    }
                    if (header) c.hLine(box.x() + 2, box.right() - 2, y + line.height() - 2, Palette.LINE);
                    y += line.height();
                }
            }
        }
    }

    public static Reading layout(Page page, OperationView v, Units u, Texts t, int width, Measure m) {
        return layout(page, v, u, t, width, m, InformationDetail.NORMAL);
    }

    public static Reading layout(Page page, OperationView v, Units u, Texts t, int width, Measure m, InformationDetail detail) {
        return layout(page, v, u, t, width, m, detail, Group.INPUT);
    }

    public static Reading layout(Page page, OperationView v, Units u, Texts t, int width, Measure m, InformationDetail detail, Group group) {
        return layout(page, v, u, t, width, m, detail, group, Function.identity());
    }

    public static Reading layout(Page page, OperationView v, Units u, Texts t, int width, Measure m,
                                 InformationDetail detail, Group group, Function<String, String> componentName) {
        var tables = new ArrayList<Table>();
        String hint = "";
        switch (page) {
            case BASIC_INFO -> {
                var ports = OperationColumn.ports(v, u, t);
                hint = t.get(KEY + "readout.basic_info.hint");
                tables.add(new Table(List.<String[]>of(new String[]{t.get(KEY + "column.port_rates", u.flow())})));
                boolean compact = Arrays.stream(OperationColumn.widths(ports, width, m)).sum() > width;
                tables.add(new Table(ports, new int[0], compact));
                if (!v.duties().isEmpty() || v.airCondenser() != null) tables.add(new Table(OperationColumn.duties(v, t)));
                if (v.ejector() != null) tables.add(new Table(OperationColumn.ejector(v.ejector(), u, t)));
                addConditions(tables, v, t, page, detail);
            }
            case COMPOSITIONS -> {
                hint = t.get(KEY + "readout.compositions.hint");
                for (var stream : v.compositions()) {
                    if (Group.of(stream.kind()) == group) tables.add(new Table(composition(stream, u, t, componentName)));
                }
                if (tables.isEmpty()) tables.add(new Table(List.<String[]>of(new String[]{t.get(KEY + "composition.no_streams")})));
            }
            case HYDRAULICS -> {
                hint = t.get(KEY + "readout.hydraulics.hint");
                tables.add(new Table(OperationColumn.hydraulics(v, u, t)));
                addConditions(tables, v, t, page, detail);
            }
            case INTEGRITY -> {
                hint = t.get(KEY + "readout.integrity.hint");
                tables.add(new Table(OperationColumn.fouling(v, t)));
                addConditionTable(tables, v.conditions().stream().filter(a -> a.condition() == Condition.TRAYS_FOULED).toList(), t);
                tables.add(new Table(OperationColumn.corrosion(v, t)));
                addConditionTable(tables, v.conditions().stream()
                        .filter(a -> a.condition() != Condition.TRAYS_FOULED && page(a.condition()) == page).toList(), t);
            }
            case SOLVER -> {
                hint = t.get(KEY + "readout.solver.hint");
                tables.add(new Table(OperationColumn.solve(v, t)));
                addConditions(tables, v, t, page, detail);
                var differences = OperationColumn.differences(v, u, t);
                if (!differences.isEmpty()) tables.add(new Table(differences));
            }
        }
        var placed = new ArrayList<PlacedTable>();
        int y = 3;
        int cleanY = -1;
        for (int i = 0; i < tables.size(); i++) {
            var table = place(tables.get(i), y, width, m);
            placed.add(table);
            y += table.height() + TABLE_GAP;
            if (page == Page.INTEGRITY && i == 0 && v.wear() != null) {
                cleanY = y - 4;
                y += 19;
            }
        }
        return new Reading(placed, y - TABLE_GAP + 2, cleanY, hint);
    }

    private static List<String[]> composition(OperationView.Composition stream, Units u, Texts t,
                                              Function<String, String> componentName) {
        var rows = new ArrayList<String[]>();
        String name = t.get(KEY + "composition.stream." + stream.kind().name().toLowerCase(Locale.ROOT), stream.index() + 1);
        if (stream.fractions().isEmpty()) {
            rows.add(new String[]{name});
            rows.add(new String[]{t.get(KEY + "composition.unavailable")});
            return rows;
        }
        ToDoubleFunction<OperationView.Fraction> amount = u.mass()
                ? OperationView.Fraction::massFraction : OperationView.Fraction::moleFraction;
        rows.add(new String[]{name, t.get(KEY + (u.mass() ? "composition.mass" : "composition.mole"))});
        stream.fractions().stream().sorted(Comparator.comparingDouble(amount).reversed().thenComparing(OperationView.Fraction::component))
                .forEach(fraction -> rows.add(new String[]{componentName.apply(fraction.component()), OperationColumn.fixed(amount.applyAsDouble(fraction) * 100, 3)}));
        return rows;
    }

    private static PlacedTable place(Table table, int y, int width, Measure m) {
        var rows = table.rows();
        var primary = table.portDetails() ? rows.stream().map(row -> Arrays.copyOf(row, 3)).toList() : rows;
        int[] widths = OperationColumn.widths(primary, width, m);
        fit(widths, width);
        var lines = new ArrayList<Line>();
        int height = 0;
        for (int row = 0; row < rows.size(); row++) {
            var cells = new ArrayList<List<String>>();
            for (int col = 0; col < widths.length; col++) cells.add(m.wrap(primary.get(row)[col], widths[col] - PAD));
            int pitch = cells.stream().mapToInt(List::size).max().orElse(1) * PITCH;
            List<String> detail = List.of();
            if (row > 0 && table.portDetails()) {
                String[] header = rows.getFirst();
                String[] data = rows.get(row);
                String summary = OperationColumn.quantity(data[3], header[3]) + "   ·   "
                        + OperationColumn.quantity(data[4], header[4]) + "   ·   " + OperationColumn.quantity(data[5], "%");
                detail = m.wrap(summary, width - 10);
                pitch += detail.size() * PITCH;
            }
            lines.add(new Line(cells, pitch, row < table.colours().length ? table.colours()[row] : Palette.TEXT, detail));
            height += pitch;
        }
        return new PlacedTable(y, widths, lines, height);
    }

    private static void fit(int[] widths, int available) {
        for (int excess = Arrays.stream(widths).sum() - available; excess > 0; excess--) {
            int largest = 0;
            for (int i = 1; i < widths.length; i++) if (widths[i] > widths[largest]) largest = i;
            widths[largest]--;
        }
    }

    private static void addConditions(List<Table> tables, OperationView view, Texts t, Page page, InformationDetail detail) {
        var conditions = view.conditions().stream()
                .filter(a -> page(a.condition()) == page && OperationColumn.showsCondition(a, detail)).toList();
        addConditionTable(tables, conditions, t);
        if (page == Page.SOLVER) {
            for (var condition : conditions) {
                if (!condition.text().isBlank()) {
                    tables.add(new Table(List.of(new String[]{t.get(KEY + "condition." + condition.condition().name().toLowerCase(Locale.ROOT))},
                            new String[]{condition.text()})));
                }
            }
        }
    }

    private static void addConditionTable(List<Table> tables, List<Condition.Active> conditions, Texts t) {
        if (conditions.isEmpty()) return;
        var colours = new int[conditions.size() + 1];
        for (int i = 0; i < conditions.size(); i++) colours[i + 1] = OperationColumn.colour(conditions.get(i).condition().rank);
        tables.add(new Table(OperationColumn.conditions(conditions, t), colours, false));
    }

    private static Page page(Condition condition) {
        return switch (condition) {
            case FLOODING, HIGH_LOAD -> Page.HYDRAULICS;
            case TRAYS_FOULED, THIN_WALL, WEEPING, LEAKING -> Page.INTEGRITY;
            case OFF_TABLE, SOLVE_REFUSED, SETPOINT_REFUSED, ADVISORY, CLOSURE, PASSING, FEED_WATER_ROUTED, FROZEN -> Page.SOLVER;
            default -> Page.BASIC_INFO;
        };
    }
}
