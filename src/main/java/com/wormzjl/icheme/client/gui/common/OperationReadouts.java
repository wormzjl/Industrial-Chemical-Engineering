package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.PortColours;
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
import java.util.Objects;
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

    private static final int STREAM_INSET = 6, STATE_GAP = 9;
    private static final int STREAM_FRAME = 0xff506571, STREAM_HEADER = 0x23ffffff, STREAM_GLASS = 0x08ffffff;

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
        return new Rect(well.x(), well.y() + 20, well.w(), well.h() - 16);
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

    private record Table(List<String[]> rows, int[] colours, boolean portDetails, @Nullable StreamInfo stream) {
        Table(List<String[]> rows) {
            this(rows, new int[0], false, null);
        }

        Table(List<String[]> rows, int[] colours, boolean portDetails) {
            this(rows, colours, portDetails, null);
        }
    }

    private record Line(List<List<String>> cells, int height, int colour, List<String> detail) {
    }

    private record PlacedTable(int y, int[] widths, List<Line> lines, int height, @Nullable StreamBand band) {
    }

    private record PhaseReading(String name, String percentage) {
    }

    private record StreamInfo(String name, String temperature, String pressure, String reference, int rgb,
                              List<PhaseReading> phases, String hint) {
    }

    private record TextAt(String text, int x, int y, int colour) {
    }

    private record StreamBand(int titleHeight, int height, int rgb, List<TextAt> captions,
                              List<Integer> phaseRules, String hint) {
        void draw(Canvas c, Rect box, int y, int frameHeight, Measure m) {
            int x = box.x();
            c.fill(x + 1, y + 1, box.right() - 1, y + frameHeight - 1, STREAM_GLASS);
            c.fill(x + 1, y + 1, box.right() - 1, y + titleHeight, STREAM_HEADER);
            c.outline(x, y, box.w(), frameHeight, STREAM_FRAME);
            c.hLine(x + 1, box.right() - 2, y + titleHeight, STREAM_FRAME);
            if (rgb >= 0) c.fill(x + STREAM_INSET, y + 4, x + STREAM_INSET + 5, y + 9, 0xff000000 | rgb);
            for (int rule : phaseRules)
                c.vLine(x + rule, y + titleHeight + 1, y + height - 2, STREAM_FRAME);
            for (var caption : captions) {
                int top = y + caption.y();
                if (top + m.height() > box.y() && top < box.bottom())
                    c.text(caption.text(), x + caption.x(), top, caption.colour());
            }
        }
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

        public @Nullable String streamHint(int contentY) {
            for (var table : tables) {
                var band = table.band();
                if (band != null && contentY >= table.y() && contentY <= table.y() + band.titleHeight())
                    return band.hint().isEmpty() ? null : band.hint();
            }
            return null;
        }

        public void draw(Canvas c, Rect viewport, int offset, Measure m) {
            for (var table : tables) {
                int y = viewport.y() + table.y() - offset;
                if (y >= viewport.bottom()) break;
                if (y + table.height() <= viewport.y()) continue;
                Rect box = viewport;
                var band = table.band();
                if (band != null) {
                    band.draw(c, viewport, y, table.height(), m);
                    box = new Rect(viewport.x() + STREAM_INSET, viewport.y(),
                            viewport.w() - 2 * STREAM_INSET, viewport.h());
                    y += band.height();
                }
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
        return layout(page, v, u, t, width, m, detail, group, componentName, null);
    }

    public static Reading layout(Page page, OperationView v, Units u, Texts t, int width, Measure m,
                                 InformationDetail detail, Group group, Function<String, String> componentName,
                                 @Nullable AssemblyDiagram diagram) {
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
                    if (Group.of(stream.kind()) == group) tables.add(composition(stream, u, t, componentName, diagram));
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
        int y = page == Page.COMPOSITIONS ? 1 : 3;
        int cleanY = -1;
        int pressureWidth = tables.stream().map(Table::stream).filter(Objects::nonNull)
                .mapToInt(stream -> m.width(stream.pressure())).max().orElse(0);
        int stateWidth = tables.stream().map(Table::stream).filter(Objects::nonNull)
                .mapToInt(stream -> m.width(stream.temperature()) + (stream.reference().isEmpty() ? 0 : m.width(stream.reference()) + STATE_GAP))
                .max().orElse(0) + (pressureWidth == 0 ? 0 : pressureWidth + STATE_GAP);
        for (int i = 0; i < tables.size(); i++) {
            var table = tables.get(i);
            var band = table.stream() == null ? null : streamBand(table.stream(), width, stateWidth, pressureWidth, m);
            var placedTable = place(table, y, width, m, band);
            placed.add(placedTable);
            y += placedTable.height() + TABLE_GAP;
            if (page == Page.INTEGRITY && i == 0 && v.wear() != null) {
                cleanY = y - 4;
                y += 19;
            }
        }
        return new Reading(placed, y - TABLE_GAP + 2, cleanY, hint);
    }

    private static Table composition(OperationView.Composition stream, Units u, Texts t,
                                     Function<String, String> componentName, @Nullable AssemblyDiagram diagram) {
        var rows = new ArrayList<String[]>();
        String name = t.get(KEY + "composition.stream." + stream.kind().name().toLowerCase(Locale.ROOT), stream.index() + 1);
        String basis = t.get(KEY + (u.mass() ? "composition.mass" : "composition.mole"));
        if (stream.fractions().isEmpty()) {
            rows.add(new String[]{t.get(KEY + "composition.unavailable")});
        } else {
            rows.add(new String[]{t.get(KEY + "composition.component"), basis});
            ToDoubleFunction<OperationView.Fraction> amount = u.mass()
                    ? OperationView.Fraction::massFraction : OperationView.Fraction::moleFraction;
            stream.fractions().stream().sorted(Comparator.comparingDouble(amount).reversed().thenComparing(OperationView.Fraction::component))
                    .forEach(fraction -> rows.add(new String[]{componentName.apply(fraction.component()),
                            OperationColumn.fixed(amount.applyAsDouble(fraction) * 100, 3)}));
        }
        int rgb = diagram == null ? -1 : PortColours.composition(diagram, stream.kind(), stream.index());
        var state = stream.state();
        String temperature = "—", pressure = "—", reference = "", hint = "";
        var phases = new ArrayList<PhaseReading>();
        if (state != null) {
            temperature = OperationColumn.quantity(OperationColumn.fixed(u.temperature().display(state.temperature()), 1), u.temperature().symbol());
            pressure = OperationColumn.quantity(OperationColumn.pressure(state.pressure(), u.pressure()), u.pressure().symbol());
            if (state.source() != OperationView.ReadingSource.NOZZLE && !(temperature.equals("—") && pressure.equals("—")))
                reference = t.get(KEY + "composition.reference");
            hint = t.get(KEY + "composition.source." + state.source().name().toLowerCase(Locale.ROOT));
            ToDoubleFunction<OperationView.PhaseShare> fraction = u.mass()
                    ? OperationView.PhaseShare::massFraction : OperationView.PhaseShare::moleFraction;
            var present = state.phases().stream().filter(phase -> fraction.applyAsDouble(phase) > 0)
                    .sorted(Comparator.comparing(OperationView.PhaseShare::phase)).toList();
            for (var phase : present) {
                double pct = 100 * fraction.applyAsDouble(phase);
                String number = pct < .05 ? "<0.1" : OperationColumn.fixed(pct, pct == Math.rint(pct) ? 0 : 1);
                String label = t.get(KEY + "composition.phase." + phase.phase().name().toLowerCase(Locale.ROOT));
                String value = present.size() == 1
                        ? t.get(KEY + (u.mass() ? "composition.phase.mass" : "composition.phase.mole"), number) : number + "%";
                phases.add(new PhaseReading(label, value));
            }
        }
        if (phases.isEmpty()) phases.add(new PhaseReading(t.get(KEY + "composition.phase.unavailable"), ""));
        return new Table(rows, new int[0], false, new StreamInfo(name, temperature, pressure, reference, rgb, phases, hint));
    }

    private static StreamBand streamBand(StreamInfo stream, int width, int stateWidth, int pressureWidth, Measure m) {
        var captions = new ArrayList<TextAt>();
        var rules = new ArrayList<Integer>();
        int end = width - STREAM_INSET;
        int nameX = STREAM_INSET + (stream.rgb() < 0 ? 0 : 9);
        int nameRoom = end - stateWidth - STATE_GAP - nameX;
        boolean stacked = nameRoom < 46;
        var names = m.wrap(stream.name(), stacked ? end - nameX : nameRoom);
        int pitch = m.height();
        for (int row = 0; row < names.size(); row++)
            captions.add(new TextAt(names.get(row), nameX, 2 + row * pitch, Palette.TEXT));
        int stateY = stacked ? 2 + pitch * names.size() : 2;
        int temperatureRight = end - pressureWidth - STATE_GAP;
        captions.add(new TextAt(stream.pressure(), end - m.width(stream.pressure()), stateY, Palette.ACCENT));
        captions.add(new TextAt(stream.temperature(), temperatureRight - m.width(stream.temperature()), stateY, Palette.ACCENT));
        if (!stream.reference().isEmpty()) captions.add(new TextAt(stream.reference(),
                temperatureRight - m.width(stream.temperature()) - STATE_GAP - m.width(stream.reference()), stateY, Palette.MUTED));
        int titleHeight = 2 + pitch * (names.size() + (stacked ? 1 : 0));
        int phaseY = titleHeight + 2;
        int height;
        if (stream.phases().size() == 1) {
            var phase = stream.phases().getFirst();
            int amountWidth = m.width(phase.percentage());
            var label = m.wrap(phase.name(), end - STREAM_INSET - amountWidth - STATE_GAP);
            for (int row = 0; row < label.size(); row++)
                captions.add(new TextAt(label.get(row), STREAM_INSET, phaseY + row * pitch, Palette.MUTED));
            captions.add(new TextAt(phase.percentage(), end - amountWidth, phaseY, Palette.ACCENT));
            height = phaseY + label.size() * pitch + 2;
        } else {
            int n = stream.phases().size();
            int available = end - STREAM_INSET;
            int[] widths = stream.phases().stream()
                    .mapToInt(phase -> Math.max(m.width(phase.name()), m.width(phase.percentage())) + 4).toArray();
            fit(widths, available);
            int spare = Math.max(0, available - Arrays.stream(widths).sum());
            var labels = new ArrayList<List<String>>(n);
            for (int i = 0; i < n; i++) {
                widths[i] += spare / n;
                labels.add(m.wrap(stream.phases().get(i).name(), widths[i] - 4));
            }
            int rows = labels.stream().mapToInt(List::size).max().orElse(1);
            int x = STREAM_INSET;
            for (int i = 0; i < n; i++) {
                int center = x + widths[i] / 2;
                for (int j = 0; j < labels.get(i).size(); j++) {
                    var label = labels.get(i).get(j);
                    captions.add(new TextAt(label, center - m.width(label) / 2, phaseY + j * pitch, Palette.MUTED));
                }
                String amount = stream.phases().get(i).percentage();
                captions.add(new TextAt(amount, center - m.width(amount) / 2, phaseY + rows * pitch, Palette.ACCENT));
                x += widths[i];
                if (i < n - 1) rules.add(x);
            }
            height = phaseY + (rows + 1) * pitch + 2;
        }
        return new StreamBand(titleHeight, height, stream.rgb(), List.copyOf(captions), List.copyOf(rules), stream.hint());
    }

    private static PlacedTable place(Table table, int y, int width, Measure m, @Nullable StreamBand band) {
        var rows = table.rows();
        var primary = table.portDetails() ? rows.stream().map(row -> Arrays.copyOf(row, 3)).toList() : rows;
        int tableWidth = band == null ? width : width - 2 * STREAM_INSET;
        int[] widths = OperationColumn.widths(primary, tableWidth, m);
        fit(widths, tableWidth);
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
        return new PlacedTable(y, widths, lines, height + (band == null ? 0 : band.height() + 4), band);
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
