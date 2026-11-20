package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.PortColours;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.client.gui.common.OperationColumn.Units;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.OperationView.Composition;
import com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind;
import com.wormzjl.icheme.science.plant.column.OperationView.FluidPhase;
import com.wormzjl.icheme.science.plant.column.OperationView.PhaseShare;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import org.jetbrains.annotations.Nullable;

import static com.wormzjl.icheme.client.gui.common.OperationColumn.KEY;
import static com.wormzjl.icheme.client.gui.common.OperationColumn.PAD;
import static com.wormzjl.icheme.client.gui.common.OperationColumn.PITCH;
import static com.wormzjl.icheme.client.gui.common.OperationColumn.TABLE_GAP;

/** Equipment readouts, using the same measured layout in the screen and offline renderer. */
public final class OperationReadouts {
    private OperationReadouts() {
    }

    private static final int STREAM_INSET = 6, STATE_GAP = 8, TAB_GAP = 3, PHASE_INSET = 6;
    private static final int STREAM_FRAME = 0xff506571, STREAM_HEADER = 0x23ffffff, STREAM_GLASS = 0x08ffffff;
    private static final int WHOLE_SELECTED = 0xff34434d, PHASE_GLASS = 0xff111e22, PHASE_FRAME = 0xff355557;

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

        private static Group of(CompositionKind kind) {
            return switch (kind) {
                case FEED -> INPUT;
                case OFF_GAS, SOUR_WATER, DISTILLATE, DRAW, BOTTOMS -> OUTPUT;
                case PUMPAROUND_DRAW, PUMPAROUND_RETURN -> PA;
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

    /** A composition stream is identified by its direction-specific role and its zero-based ordinal. */
    public record StreamKey(CompositionKind kind, int index) {
        public String name(Texts t) {
            return t.get(KEY + "composition.stream." + kind.name().toLowerCase(Locale.ROOT), index + 1);
        }

        public @Nullable Composition sample(OperationView view) {
            for (var stream : view.compositions())
                if (stream.kind() == kind && stream.index() == index) return stream;
            return null;
        }

        /** Whether this snapshot has component fractions for the requested phase. */
        public boolean phaseAvailable(OperationView view, FluidPhase phase) {
            var stream = sample(view);
            return stream != null && phaseDetail(stream, phase) != null;
        }
    }

    /** A slot in readout content coordinates. A non-Copy action with no phase selects the whole sample. */
    public record StreamAction(@Nullable StreamKey stream, @Nullable FluidPhase phase, boolean copy, boolean active, Rect slot, String hint) {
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

    private record PlacedTable(int y, int[] widths, List<Line> lines, int height, @Nullable StreamBand band,
                               boolean stacked) {
    }

    private record PhaseReading(@Nullable FluidPhase phase, String name, String percentage, String hint, boolean available) {
        String inlineLabel() {
            return percentage.isEmpty() ? name : name + "  " + percentage;
        }
    }

    private record StreamInfo(@Nullable StreamKey key, String name, String flow, String temperature, String pressure, String reference, int rgb,
                              List<PhaseReading> tabs, @Nullable FluidPhase selected, String hint, boolean copyable,
                              String copyLabel, String copyHint, String unavailablePhases) {
    }

    private record TextAt(String text, int x, int y, int colour) {
    }

    private record PhaseTab(StreamAction action, boolean selected, List<String> labels, String percentage, boolean inline) {
        void draw(Canvas c, Rect rect, Measure m, boolean hovered) {
            boolean phase = action.phase() != null;
            int fill = selected ? (phase ? Palette.TEAL_FILL : WHOLE_SELECTED) : Palette.BG;
            int edge = selected && phase ? Palette.TEAL : selected || hovered && action.active() ? Palette.MUTED : Palette.LINE;
            c.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), fill);
            c.outline(rect.x(), rect.y(), rect.w(), rect.h(), edge);
            int labelTone = selected ? Palette.TEXT : Palette.MUTED;
            int valueTone = action.active() || selected ? Palette.ACCENT : Palette.MUTED;
            if (inline) {
                String label = labels.getFirst() + "  ";
                int width = m.width(label) + m.width(percentage);
                int x = rect.x() + (rect.w() - width) / 2, y = rect.y() + (rect.h() - m.height()) / 2 + 1;
                c.text(labels.getFirst(), x, y, labelTone);
                c.text(percentage, x + m.width(label), y, valueTone);
                return;
            }
            int lineCount = labels.size() + (percentage.isEmpty() ? 0 : 1);
            int y = rect.y() + (rect.h() - lineCount * m.height()) / 2 + 1;
            for (String label : labels) {
                c.text(label, rect.x() + (rect.w() - m.width(label)) / 2, y, labelTone);
                y += m.height();
            }
            if (!percentage.isEmpty())
                c.text(percentage, rect.x() + (rect.w() - m.width(percentage)) / 2, y, valueTone);
        }
    }

    private record StreamBand(int titleHeight, int height, int rgb, List<TextAt> captions, StreamAction copy,
                              String copyLabel, List<PhaseTab> tabs, boolean phaseInset, String hint) {
        int tableInset() {
            return STREAM_INSET + (phaseInset ? PHASE_INSET : 0);
        }

        @Nullable StreamAction actionAt(double x, double y) {
            if (copy.slot().contains(x, y)) return copy;
            for (var tab : tabs)
                if (tab.action().slot().contains(x, y)) return tab.action();
            return null;
        }

        void draw(Canvas c, Skin skin, Rect box, int y, int frameHeight, int offset, Measure m,
                  @Nullable StreamAction hovered) {
            int x = box.x(), originY = box.y() - offset;
            c.fill(x + 1, y + 1, box.right() - 1, y + frameHeight - 1, STREAM_GLASS);
            c.fill(x + 1, y + 1, box.right() - 1, y + titleHeight, STREAM_HEADER);
            c.outline(x, y, box.w(), frameHeight, STREAM_FRAME);
            c.hLine(x + 1, box.right() - 2, y + titleHeight, STREAM_FRAME);
            if (rgb >= 0) {
                int markY = y + captions.getFirst().y() + 2;
                c.fill(x + STREAM_INSET, markY, x + STREAM_INSET + 5, markY + 5, 0xff000000 | rgb);
            }
            if (phaseInset) {
                int left = x + STREAM_INSET, right = box.right() - STREAM_INSET;
                int top = y + height - 3, bottom = y + frameHeight - 3;
                c.fill(left, top, right, bottom, PHASE_GLASS);
                c.outline(left, top, right - left, bottom - top, PHASE_FRAME);
                c.fill(left, top, left + 2, bottom, Palette.TEAL);
            }
            for (var caption : captions) {
                int top = y + caption.y();
                if (top + m.height() > box.y() && top < box.bottom())
                    c.text(caption.text(), x + caption.x(), top, caption.colour());
            }
            var copyRect = copy.slot().moved(x, originY);
            if (copyRect.overlaps(box))
                skin.button(c, copyRect, copyLabel, copy.active() ? Skin.Press.REST : Skin.Press.OFF, copy.equals(hovered));
            for (var tab : tabs) {
                var rect = tab.action().slot().moved(x, originY);
                if (rect.overlaps(box)) tab.draw(c, rect, m, tab.action().equals(hovered));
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

        /** The control at a pointer on the glass, including disabled controls with contextual hints. */
        public @Nullable StreamAction actionAt(Rect viewport, int offset, double x, double y) {
            if (!viewport.contains(x, y)) return null;
            double contentY = y - viewport.y() + offset;
            for (var table : tables) {
                if (contentY < table.y()) break;
                if (contentY < table.y() + table.height() && table.band() != null)
                    return table.band().actionAt(x - viewport.x(), contentY);
            }
            return null;
        }

        /** The smallest available scroll change that shows the selected table heading and first component. */
        public int revealOffset(@Nullable StreamKey stream, int offset, int viewportHeight) {
            int max = Math.max(0, height - viewportHeight);
            int current = Math.clamp(offset, 0, max);
            for (var table : tables) {
                var band = table.band();
                if (band == null || !Objects.equals(band.copy().stream(), stream)) continue;
                int top = table.y() + band.height();
                int headingHeight = table.lines().getFirst().height();
                int firstHeight = table.lines().size() > 1 ? table.lines().get(1).height() : 0;
                int room = headingHeight + firstHeight;
                if (room > viewportHeight && firstHeight > 0) room = headingHeight + PITCH;
                int target = Math.max(current, top + room - viewportHeight);
                return Math.clamp(Math.min(top, target), 0, max);
            }
            return current;
        }

        /** Reveal the heading and first component of the selected vessel sample. */
        public int revealOffset(int offset, int viewportHeight) {
            return revealOffset(null, offset, viewportHeight);
        }

        public void draw(Canvas c, Rect viewport, int offset, Measure m) {
            draw(c, viewport, offset, m, Skin.PLAIN);
        }

        public void draw(Canvas c, Rect viewport, int offset, Measure m, Skin skin) {
            draw(c, viewport, offset, m, skin, null);
        }

        public void draw(Canvas c, Rect viewport, int offset, Measure m, Skin skin, @Nullable StreamAction hovered) {
            for (var table : tables) {
                int y = viewport.y() + table.y() - offset;
                if (y >= viewport.bottom()) break;
                if (y + table.height() <= viewport.y()) continue;
                Rect box = viewport;
                var band = table.band();
                if (band != null) {
                    band.draw(c, skin, viewport, y, table.height(), offset, m, hovered);
                    int inset = band.tableInset();
                    box = new Rect(viewport.x() + inset, viewport.y(), viewport.w() - 2 * inset, viewport.h());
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
                    boolean stackedRow = !header && table.stacked();
                    for (int i = 0; i < line.cells().size(); i++) {
                        int dy = stackedRow && i > 0 ? line.cells().getFirst().size() * PITCH : 0;
                        int colour = header ? (i == 0 && band != null && band.phaseInset() ? Palette.ACCENT : Palette.MUTED)
                                : i == 0 ? line.colour() : Palette.ACCENT;
                        int right = x + table.widths()[i];
                        for (var cell : line.cells().get(i)) {
                            c.text(cell, i == 0 ? x : right - PAD - m.width(cell), y + dy, colour);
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
        return layout(page, v, u, t, width, m, detail, group, componentName, diagram, Map.of());
    }

    public static Reading layout(Page page, OperationView v, Units u, Texts t, int width, Measure m,
                                 InformationDetail detail, Group group, Function<String, String> componentName,
                                 @Nullable AssemblyDiagram diagram, Map<StreamKey, FluidPhase> selections) {
        return layout(page, v, u, t, width, m, detail, group, componentName, diagram, selections, false);
    }

    /** Place a readout from a published snapshot and the player's local phase selections. */
    public static Reading layout(Page page, OperationView v, Units u, Texts t, int width, Measure m,
                                 InformationDetail detail, Group group, Function<String, String> componentName,
                                 @Nullable AssemblyDiagram diagram, Map<StreamKey, FluidPhase> selections, boolean compact) {
        var tables = new ArrayList<Table>();
        String hint = "";
        switch (page) {
            case BASIC_INFO -> {
                var ports = OperationColumn.ports(v, u, t);
                hint = t.get(KEY + "readout.basic_info.hint");
                tables.add(new Table(List.<String[]>of(new String[]{t.get(KEY + "column.port_rates", u.flow())})));
                boolean compactPorts = Arrays.stream(OperationColumn.widths(ports, width, m)).sum() > width;
                tables.add(new Table(ports, new int[0], compactPorts));
                if (!v.duties().isEmpty() || v.airCondenser() != null) tables.add(new Table(OperationColumn.duties(v, t)));
                if (v.ejector() != null) tables.add(new Table(OperationColumn.ejector(v.ejector(), u, t)));
                addConditions(tables, v, t, page, detail);
            }
            case COMPOSITIONS -> {
                hint = t.get(KEY + "readout.compositions.hint");
                var componentOrder = componentOrder(MaterialRuntime.active());
                var streams = v.compositions().stream().filter(stream -> Group.of(stream.kind()) == group);
                if (group == Group.PA) streams = streams.sorted(Comparator.comparingInt(Composition::index)
                        .thenComparing(stream -> stream.kind() == CompositionKind.PUMPAROUND_RETURN));
                streams.forEach(stream -> tables.add(composition(stream, u, t, componentName, componentOrder, diagram, selections)));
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
        return placeTables(tables, hint, width, m, compact, page == Page.COMPOSITIONS ? 1 : 3,
                page == Page.INTEGRITY && v.wear() != null);
    }

    private static Reading placeTables(List<Table> tables, String hint, int width, Measure m, boolean compact,
                                       int y, boolean clean) {
        var placed = new ArrayList<PlacedTable>();
        int cleanY = -1;
        var headers = StreamHeader.measure(tables, width, m);
        for (int i = 0; i < tables.size(); i++) {
            var table = tables.get(i);
            var band = table.stream() == null ? null : streamBand(table.stream(), y, width, headers, m, compact);
            var placedTable = place(table, y, width, m, band);
            placed.add(placedTable);
            y += placedTable.height() + TABLE_GAP;
            if (clean && i == 0) {
                cleanY = y - 4;
                y += 19;
            }
        }
        return new Reading(placed, y - TABLE_GAP + 2, cleanY, hint);
    }

    /** The vessel Overview's one selected source, with a quantity for inventory or a rate for nozzle transport. */
    public static Reading vesselComposition(String name, boolean inventory, @Nullable VesselComposition sample,
                                            @Nullable FluidPhase selected, Units u, Texts t, int width, Measure m,
                                            Function<String, String> componentName, boolean compact) {
        return vesselComposition(name, inventory, sample, selected, u, t, width, m, componentName, compact, true);
    }

    /** The screen can provide its own phase selector where the full strip needs too much height. */
    public static Reading vesselComposition(String name, boolean inventory, @Nullable VesselComposition sample,
                                            @Nullable FluidPhase selected, Units u, Texts t, int width, Measure m,
                                            Function<String, String> componentName, boolean compact, boolean showPhaseTabs) {
        boolean narrowInventory = inventory && !showPhaseTabs;
        boolean mass = u.mass() || sample != null && sample.whole().components().isEmpty() && !sample.solids().isEmpty();
        String unit = mass ? "kg" : "kmol";
        if (!inventory) unit = u.time().unit(unit);
        String unavailable = t.get(KEY + (inventory ? "composition.inventory.unavailable" : "composition.unavailable"));
        var tabs = new ArrayList<PhaseReading>();
        if (showPhaseTabs) {
            String whole = t.get(KEY + (inventory ? "composition.inventory.whole" : "composition.whole"));
            tabs.add(new PhaseReading(null, whole, "", whole, sample != null));
        }
        String quantity = "—", temperature = "—", pressure = "—";
        List<String[]> rows = List.<String[]>of(new String[]{unavailable});
        List<String[]> solids = List.of();
        if (sample == null || sample.phase(selected) == null) selected = null;
        if (sample != null) {
            var order = componentOrder(MaterialRuntime.active());
            double total = mass ? sample.mass() : sample.whole().moles();
            quantity = OperationColumn.quantity(vesselAmount(total, u, inventory, mass, narrowInventory), unit);
            temperature = OperationColumn.quantity(OperationColumn.fixed(u.temperature().display(sample.temperature()), 1), u.temperature().symbol());
            pressure = OperationColumn.quantity(OperationColumn.pressure(sample.pressure(), u.pressure()), u.pressure().symbol());
            if (showPhaseTabs) {
                for (var phase : sample.availablePhases()) {
                    var parts = Objects.requireNonNull(sample.phase(phase));
                    double share = (u.mass() ? parts.mass() : parts.moles()) / total;
                    tabs.add(phaseTab(phase, share, u, t, true, inventory));
                }
            }
            var parts = Objects.requireNonNull(sample.phase(selected));
            double phaseTotal = selected == null ? total : u.mass() ? parts.mass() : parts.moles();
            var components = parts.components().stream().map(part -> {
                double amount = u.mass() ? part.mass() : part.moles();
                return new ComponentReading(part.id(), amount / phaseTotal,
                        vesselAmount(amount, u, inventory, u.mass(), narrowInventory));
            }).toList();
            String heading = showPhaseTabs ? phaseHeading(selected, t) : t.get(KEY + "composition.component.short");
            rows = components.isEmpty() ? List.<String[]>of(new String[]{t.get(KEY + "composition.empty")})
                    : compositionRows(heading, basis(u.mass(), t), unit, components, componentName, order);
            if (selected == null && !sample.solids().isEmpty()) {
                double wholeMass = sample.mass();
                var solidParts = sample.solids().stream()
                        .map(part -> new ComponentReading(part.id(), part.mass() / wholeMass,
                                vesselAmount(part.mass(), u, inventory, true, narrowInventory)))
                        .toList();
                solids = compositionRows(t.get(KEY + "composition.phase.heading.solid"), basis(true, t),
                        inventory ? "kg" : u.time().unit("kg"), solidParts, componentName, order);
                if (components.isEmpty()) {
                    rows = solids;
                    solids = List.of();
                }
            }
        }
        String copyHint = sample == null ? unavailable
                : t.get(KEY + (inventory ? "composition.inventory.copy" : "composition.copy.hint"));
        String hint = inventory || sample == null ? "" : t.get(KEY + "composition.source.nozzle");
        if (narrowInventory) {
            if (!temperature.equals("—") || !pressure.equals("—"))
                hint = t.get(KEY + "composition.inventory.conditions", temperature, pressure);
            temperature = "";
            pressure = "";
        }
        var info = new StreamInfo(null, name, quantity, temperature, pressure, "", -1, List.copyOf(tabs), selected, hint,
                sample != null, t.get(KEY + "composition.copy.label"), copyHint, "");
        var card = new Table(rows, new int[0], false, info);
        return placeTables(solids.isEmpty() ? List.of(card) : List.of(card, new Table(solids)), "", width, m, compact, 1, false);
    }

    private static String vesselAmount(double amount, Units u, boolean inventory, boolean mass, boolean narrowInventory) {
        double quantity = mass ? amount : amount / 1000;
        if (!inventory) return flowNumber(u.time().display(quantity));
        if (!narrowInventory || !Double.isFinite(quantity)) return flowNumber(quantity);
        if (quantity >= 100_000_000) return String.format(Locale.ROOT, "%.3g", quantity);
        if (quantity >= 1000) return OperationColumn.fixed(quantity, 0);
        if (quantity >= 100) return OperationColumn.fixed(quantity, 1);
        return flowNumber(quantity);
    }

    /** Normal boiling point on the network material basis. Unrecognized IDs follow the known components. */
    public static Comparator<String> componentOrder(MaterialCatalog catalog) {
        var network = catalog.requirePackage(FluidMaterialCatalog.networkPackage(catalog));
        var boilingPoints = new HashMap<String, Double>();
        for (var property : network.properties())
            boilingPoints.put(property.component(), property.normalBoilingPoint());
        boilingPoints.putIfAbsent("Water", network.water().boilingTemperature());
        return Comparator.<String>comparingDouble(id -> boilingPoints.getOrDefault(network.canonicalId(id), Double.POSITIVE_INFINITY))
                .thenComparing(Comparator.naturalOrder());
    }

    private static Table composition(Composition stream, Units u, Texts t, Function<String, String> componentName,
                                     Comparator<String> componentOrder, @Nullable AssemblyDiagram diagram,
                                     Map<StreamKey, FluidPhase> selections) {
        var key = new StreamKey(stream.kind(), stream.index());
        var selected = phaseDetail(stream, selections.get(key));
        var state = stream.state();
        double totalRate = state == null ? Double.NaN : u.mass() ? state.massFlow() : state.molarFlow() / 1000;
        boolean hasSample = !stream.fractions().isEmpty();
        boolean returnUnavailable = stream.kind() == CompositionKind.PUMPAROUND_RETURN && !hasSample;
        String unavailable = t.get(KEY + (returnUnavailable ? "composition.return_unavailable" : "composition.unavailable"));
        List<String[]> rows;
        if (!hasSample) {
            rows = List.<String[]>of(new String[]{unavailable});
        } else {
            ToDoubleFunction<OperationView.Fraction> amount = u.mass()
                    ? OperationView.Fraction::massFraction : OperationView.Fraction::moleFraction;
            var fractions = selected == null ? stream.fractions() : selected.fractions();
            double phaseRate = selected == null ? totalRate : totalRate * (u.mass() ? selected.massFraction() : selected.moleFraction());
            var parts = fractions.stream().map(fraction -> {
                double share = amount.applyAsDouble(fraction);
                return new ComponentReading(fraction.component(), share, flowNumber(u.time().display(phaseRate * share)));
            }).toList();
            rows = compositionRows(phaseHeading(selected == null ? null : selected.phase(), t), basis(u.mass(), t),
                    u.flow(), parts, componentName, componentOrder);
        }
        int rgb = diagram == null ? -1 : PortColours.composition(diagram, stream.kind(), stream.index());
        String flow = OperationColumn.quantity(flowNumber(u.time().display(totalRate)), u.flow());
        String temperature = "—", pressure = "—", reference = "", hint = "";
        var tabs = new ArrayList<PhaseReading>();
        if (!returnUnavailable) {
            String whole = t.get(KEY + "composition.whole");
            tabs.add(new PhaseReading(null, whole, "", whole, hasSample));
        }
        if (state != null) {
            temperature = OperationColumn.quantity(OperationColumn.fixed(u.temperature().display(state.temperature()), 1), u.temperature().symbol());
            pressure = OperationColumn.quantity(OperationColumn.pressure(state.pressure(), u.pressure()), u.pressure().symbol());
            if (state.source() != OperationView.ReadingSource.NOZZLE && !(flow.equals("—") && temperature.equals("—") && pressure.equals("—")))
                reference = t.get(KEY + "composition.reference");
            hint = t.get(KEY + "composition.source." + state.source().name().toLowerCase(Locale.ROOT));
            if (hasSample) {
                state.phases().stream().filter(OperationReadouts::present).sorted(Comparator.comparing(PhaseShare::phase))
                        .forEach(phase -> tabs.add(phaseTab(phase.phase(), u.mass() ? phase.massFraction() : phase.moleFraction(),
                                u, t, !phase.fractions().isEmpty(), false)));
            }
        }
        String unavailablePhases = tabs.size() == 1 && hasSample ? t.get(KEY + "composition.phase.unavailable") : "";
        var info = new StreamInfo(key, key.name(t), flow, temperature, pressure, reference, rgb, List.copyOf(tabs),
                selected == null ? null : selected.phase(), hint, hasSample, t.get(KEY + "composition.copy.label"),
                hasSample ? t.get(KEY + "composition.copy.hint") : unavailable, unavailablePhases);
        return new Table(rows, new int[0], false, info);
    }

    private record ComponentReading(String id, double fraction, String amount) {
    }

    private static List<String[]> compositionRows(String heading, String basis, String unit, List<ComponentReading> components,
                                                  Function<String, String> componentName, Comparator<String> order) {
        var rows = new ArrayList<String[]>();
        rows.add(new String[]{heading, basis, unit});
        components.stream().sorted(Comparator.comparing(ComponentReading::id, order)).forEach(part ->
                rows.add(new String[]{componentName.apply(part.id()), OperationColumn.fixed(part.fraction() * 100, 3), part.amount()}));
        return rows;
    }

    private static String phaseHeading(@Nullable FluidPhase phase, Texts t) {
        return t.get(KEY + (phase == null ? "composition.component" : "composition.phase.heading." + phase.name().toLowerCase(Locale.ROOT)));
    }

    private static String basis(boolean mass, Texts t) {
        return t.get(KEY + (mass ? "composition.mass" : "composition.mole"));
    }

    private static String flowNumber(double rate) {
        return rate > 0 && rate < .0005 ? "<0.001" : OperationColumn.fixed(rate, 3);
    }

    private static boolean present(PhaseShare phase) {
        return phase.moleFraction() > 0 || phase.massFraction() > 0;
    }

    private static @Nullable PhaseShare phaseDetail(Composition stream, @Nullable FluidPhase phase) {
        if (phase == null || stream.state() == null || stream.fractions().isEmpty()) return null;
        for (var share : stream.state().phases())
            if (share.phase() == phase && present(share) && !share.fractions().isEmpty()) return share;
        return null;
    }

    private static PhaseReading phaseTab(FluidPhase phase, double fraction, Units u, Texts t, boolean available, boolean inventory) {
        double pct = 100 * fraction;
        String number = pct > 0 && pct < .05 ? "<0.1" : OperationColumn.fixed(pct, pct == Math.rint(pct) ? 0 : 1);
        String label = t.get(KEY + "composition.phase." + phase.name().toLowerCase(Locale.ROOT));
        if (!Double.isFinite(fraction)) return new PhaseReading(phase, label, "", label, available);
        String share = t.get(KEY + (u.mass() ? "composition.phase.mass" : "composition.phase.mole"), number);
        String hint = t.get(KEY + (inventory ? "composition.inventory.phase.share" : "composition.phase.share"), label, share);
        if (!available) hint += "\n" + t.get(KEY + "composition.phase.details_unavailable");
        return new PhaseReading(phase, label, number + "%", hint, available);
    }

    private record StreamHeader(int referenceWidth, int flowWidth, int temperatureWidth, int pressureWidth, int copyWidth, boolean stacked) {
        static StreamHeader measure(List<Table> tables, int width, Measure m) {
            int reference = 0, flow = 0, temperature = 0, pressure = 0, copy = 42, name = 0;
            for (var table : tables) {
                var stream = table.stream();
                if (stream == null) continue;
                reference = Math.max(reference, m.width(stream.reference()));
                flow = Math.max(flow, m.width(stream.flow()));
                temperature = Math.max(temperature, m.width(stream.temperature()));
                pressure = Math.max(pressure, m.width(stream.pressure()));
                copy = Math.max(copy, m.width(stream.copyLabel()) + 12);
                name = Math.max(name, m.width(stream.name()) + (stream.rgb() < 0 ? 0 : 9));
            }
            int quantities = flow + temperature + pressure
                    + (temperature > 0 ? STATE_GAP : 0) + (pressure > 0 ? STATE_GAP : 0)
                    + (reference > 0 ? reference + STATE_GAP : 0);
            boolean stacked = name + quantities + copy + 2 * (STATE_GAP + STREAM_INSET) > width;
            return new StreamHeader(reference, flow, temperature, pressure, copy, stacked);
        }
    }

    private static StreamBand streamBand(StreamInfo stream, int y, int width, StreamHeader header, Measure m, boolean compact) {
        var captions = new ArrayList<TextAt>();
        int end = width - STREAM_INSET;
        int nameX = STREAM_INSET + (stream.rgb() < 0 ? 0 : 9);
        int titleY = compact ? 3 : 5, pitch = m.height() + 2;
        int copyX = end - header.copyWidth();
        int stateRight = header.stacked() ? end : copyX - STATE_GAP;
        int temperatureRight = stateRight - header.pressureWidth() - (header.pressureWidth() > 0 ? STATE_GAP : 0);
        int flowRight = temperatureRight - header.temperatureWidth() - (header.temperatureWidth() > 0 ? STATE_GAP : 0);
        int referenceRight = flowRight - header.flowWidth() - STATE_GAP;
        int stateLeft = header.referenceWidth() > 0 ? referenceRight - header.referenceWidth()
                : flowRight - header.flowWidth();
        int nameRight = (header.stacked() ? copyX : stateLeft) - STATE_GAP;
        var names = m.wrap(stream.name(), nameRight - nameX);
        for (int row = 0; row < names.size(); row++)
            captions.add(new TextAt(names.get(row), nameX, titleY + row * pitch, Palette.TEXT));
        int flowY = header.stacked() ? titleY + pitch * names.size() : titleY;
        int temperatureY = flowY;
        if (stateLeft < STREAM_INSET) {
            flowRight = end;
            referenceRight = flowRight - header.flowWidth() - STATE_GAP;
            temperatureY += pitch;
        }
        captions.add(new TextAt(stream.flow(), flowRight - m.width(stream.flow()), flowY,
                stream.flow().equals("—") ? Palette.MUTED : Palette.ACCENT));
        if (!stream.temperature().isEmpty())
            captions.add(new TextAt(stream.temperature(), temperatureRight - m.width(stream.temperature()), temperatureY,
                    stream.temperature().equals("—") ? Palette.MUTED : Palette.ACCENT));
        if (!stream.pressure().isEmpty())
            captions.add(new TextAt(stream.pressure(), stateRight - m.width(stream.pressure()), temperatureY,
                    stream.pressure().equals("—") ? Palette.MUTED : Palette.ACCENT));
        if (!stream.reference().isEmpty())
            captions.add(new TextAt(stream.reference(), referenceRight - m.width(stream.reference()), flowY, Palette.MUTED));
        int titleHeight = Math.max(compact ? 15 : 19, temperatureY + m.height() + 2);
        var copy = new StreamAction(stream.key(), null, true, stream.copyable(),
                new Rect(copyX, y + 1, header.copyWidth(), compact ? 13 : 16), stream.copyHint());
        int next = y + titleHeight + (compact ? 1 : 3);
        var tabs = streamTabs(stream, y, next, end, m, compact, captions);
        // Leave the same breathing room above both the full-width table and the phase inset.
        int tableTop = tabs.isEmpty() ? next : tabs.getLast().action().slot().bottom() + 1;
        for (var caption : captions) tableTop = Math.max(tableTop, y + caption.y() + m.height());
        return new StreamBand(titleHeight, tableTop - y + 3, stream.rgb(), List.copyOf(captions), copy,
                stream.copyLabel(), tabs, stream.selected() != null, stream.hint());
    }

    private static List<PhaseTab> streamTabs(StreamInfo stream, int y, int top, int end, Measure m, boolean compact,
                                             List<TextAt> captions) {
        var phases = stream.tabs();
        if (phases.isEmpty()) return List.of();
        int available = end - STREAM_INSET;
        int[] widths = phases.stream().mapToInt(phase -> Math.min(available, Math.max(40, 8 + (compact
                ? m.width(phase.inlineLabel()) : Math.max(m.width(phase.name()), m.width(phase.percentage())))))).toArray();
        String unavailable = stream.unavailablePhases();
        int noteWidth = unavailable.isEmpty() ? 0 : m.width(unavailable) + STATE_GAP;
        var tabs = new ArrayList<PhaseTab>(phases.size());
        for (int from = 0; from < phases.size();) {
            int to = from + 1, used = widths[from];
            while (to < phases.size() && used + TAB_GAP + widths[to] <= available) used += TAB_GAP + widths[to++];
            boolean inlineNote = noteWidth > 0 && used + noteWidth <= available;
            int spare = available - used - (inlineNote ? noteWidth : 0);
            // Whole stream remains a compact tab if it is the only position available.
            if (phases.size() == 1) spare = 0;
            int rowHeight = compact ? 14 : 20;
            var labels = new ArrayList<List<String>>(to - from);
            for (int i = from; i < to; i++) {
                widths[i] += spare / (to - i);
                spare -= spare / (to - i);
                var phase = phases.get(i);
                var lines = m.wrap(phase.name(), widths[i] - 8);
                labels.add(lines);
                int lineCount = lines.size() + (!phase.percentage().isEmpty() && !inline(phase, widths[i], m, compact) ? 1 : 0);
                rowHeight = Math.max(rowHeight, lineCount * m.height() + 2);
            }
            int x = STREAM_INSET;
            for (int i = from; i < to; i++) {
                var phase = phases.get(i);
                boolean selected = phase.phase() == stream.selected();
                var action = new StreamAction(stream.key(), phase.phase(), false, phase.available() && !selected,
                        new Rect(x, top, widths[i], rowHeight), phase.hint());
                tabs.add(new PhaseTab(action, selected, labels.get(i - from), phase.percentage(), inline(phase, widths[i], m, compact)));
                x += widths[i] + TAB_GAP;
            }
            if (inlineNote) {
                captions.add(new TextAt(unavailable, x + STATE_GAP - TAB_GAP,
                        top - y + (rowHeight - m.height()) / 2 + 1, Palette.MUTED));
            } else if (noteWidth > 0) {
                int lineY = top - y + rowHeight + 2;
                for (var line : m.wrap(unavailable, available)) {
                    captions.add(new TextAt(line, STREAM_INSET, lineY, Palette.MUTED));
                    lineY += m.height();
                }
            }
            top += rowHeight + TAB_GAP;
            from = to;
        }
        return List.copyOf(tabs);
    }

    private static boolean inline(PhaseReading phase, int width, Measure m, boolean compact) {
        return compact && !phase.percentage().isEmpty() && m.width(phase.inlineLabel()) <= width - 8;
    }

    private static PlacedTable place(Table table, int y, int width, Measure m, @Nullable StreamBand band) {
        var rows = table.rows();
        var primary = table.portDetails() ? rows.stream().map(row -> Arrays.copyOf(row, 3)).toList() : rows;
        int tableWidth = band == null ? width : width - 2 * band.tableInset();
        int[] widths = OperationColumn.widths(primary, tableWidth, m);
        int tailWidth = Arrays.stream(widths).skip(1).sum();
        if (band != null && widths.length > 1 && widths[0] + tailWidth > tableWidth && tailWidth + PAD < tableWidth)
            widths[0] = tableWidth - tailWidth;
        else
            fit(widths, tableWidth);
        boolean stacked = band != null && widths.length > 1 && rows.stream().skip(1)
                .anyMatch(row -> Arrays.stream(row[0].split(" ")).anyMatch(word -> m.width(word) > widths[0] - PAD));
        var lines = new ArrayList<Line>();
        int height = 0;
        for (int row = 0; row < rows.size(); row++) {
            var cells = new ArrayList<List<String>>();
            boolean stackedRow = row > 0 && stacked;
            for (int col = 0; col < widths.length; col++) {
                int room = stackedRow && col == 0 ? tableWidth : widths[col];
                cells.add(m.wrap(primary.get(row)[col], room - PAD));
            }
            int pitch = (stackedRow ? cells.getFirst().size() + cells.stream().skip(1).mapToInt(List::size).max().orElse(0)
                    : cells.stream().mapToInt(List::size).max().orElse(1)) * PITCH;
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
        return new PlacedTable(y, widths, lines, height + (band == null ? 0 : band.height() + 4), band, stacked);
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
