package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.PortColours;
import com.wormzjl.icheme.client.gui.common.CompositionCard.Phase;
import com.wormzjl.icheme.client.gui.common.CompositionTable.Component;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.client.gui.common.OperationColumn.Units;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.KeyStrip;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.OperationView.Composition;
import com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import org.jetbrains.annotations.Nullable;

import static com.wormzjl.icheme.client.gui.common.OperationColumn.KEY;
import static com.wormzjl.icheme.client.gui.common.OperationColumn.TABLE_GAP;

/** Equipment readouts, using the same measured layout in the screen and offline renderer. */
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

        private static Group of(CompositionKind kind) {
            return switch (kind) {
                case FEED, SOLVENT -> INPUT;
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
        var strip = new Rect(well.x(), well.y(), well.w(), 18);
        var names = Arrays.stream(Group.values()).map(group -> t.get(KEY + "composition.group." + group.name().toLowerCase(Locale.ROOT))).toList();
        int[] widths = names.stream().mapToInt(m::width).toArray();
        var slots = KeyStrip.equal(strip, 4, widths);
        if (slots == null) slots = KeyStrip.byText(strip, 3, widths);
        if (slots == null) {
            // Wider than the strip together: the longest gives way.
            CompositionTable.fit(widths, strip.w() - 3 * (widths.length - 1) - 6 * widths.length);
            slots = KeyStrip.byText(strip, 3, widths);
        }
        var tabs = new ArrayList<Tab>();
        for (var group : Group.values()) {
            String name = names.get(group.ordinal());
            var at = slots.get(group.ordinal());
            tabs.add(new Tab(new Column.Button("composition:" + group.name().toLowerCase(Locale.ROOT), m.cut(name, at.w() - 6),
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
        CompositionTable.fit(widths, available);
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
        public boolean phaseAvailable(OperationView view, CompositionPhase phase) {
            var stream = sample(view);
            return stream != null && ColumnComposition.of(stream).detail(phase) != null;
        }
    }

    /**
     * A slot in readout content coordinates. A non-Copy action with no phase selects the whole sample; {@code fold} opens or
     * closes the stream's Contents.
     */
    public record StreamAction(@Nullable StreamKey stream, @Nullable CompositionPhase phase, boolean copy, boolean active, Rect slot, String hint,
                               boolean fold) {
        private static @Nullable StreamAction from(@Nullable CompositionCard.Action<StreamKey, CompositionPhase> action) {
            return action == null ? null : new StreamAction(action.key(), action.phase(), action.copy(),
                    action.active(), action.slot(), action.hint(), action.fold());
        }

        private CompositionCard.Action<StreamKey, CompositionPhase> cardAction() {
            return new CompositionCard.Action<>(stream, phase, copy, active, slot, hint, fold);
        }
    }

    private record Table(List<String[]> rows, int[] colours, boolean portDetails) {
        Table(List<String[]> rows) {
            this(rows, new int[0], false);
        }
    }

    private record PlacedTable(int y, CompositionTable.Placed table) {
    }

    public static final class Reading {
        private final List<PlacedTable> tables;
        private final @Nullable CompositionCard.Layout<StreamKey, CompositionPhase> composition;
        private final int height;
        private final String hint;

        private Reading(List<PlacedTable> tables, int height, String hint) {
            this.tables = List.copyOf(tables);
            this.composition = null;
            this.height = height;
            this.hint = hint;
        }

        private Reading(CompositionCard.Layout<StreamKey, CompositionPhase> composition, String hint) {
            this.tables = List.of();
            this.composition = composition;
            this.height = composition.height();
            this.hint = hint;
        }

        public int height() {
            return height;
        }

        public String hint() {
            return hint;
        }

        public @Nullable String streamHint(int contentY) {
            return composition == null ? null : composition.headerHint(contentY);
        }

        /** The hover of a composition or Contents row at a pointer on the glass: a carrier's own tags, a Contents row's meaning. */
        public @Nullable String rowHint(Rect viewport, int offset, double x, double y) {
            return composition == null ? null : composition.rowHint(viewport, offset, x, y);
        }

        /** The control at a pointer on the glass, including disabled controls with contextual hints. */
        public @Nullable StreamAction actionAt(Rect viewport, int offset, double x, double y) {
            return composition == null ? null : StreamAction.from(composition.actionAt(viewport, offset, x, y));
        }

        /** The smallest available scroll change that shows the selected table heading and first component. */
        public int revealOffset(@Nullable StreamKey stream, int offset, int viewportHeight) {
            return composition == null ? Math.clamp(offset, 0, Math.max(0, height - viewportHeight))
                    : composition.revealOffset(stream, offset, viewportHeight);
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
            if (composition != null) {
                composition.draw(c, viewport, offset, m, skin, hovered == null ? null : hovered.cardAction());
                return;
            }
            for (var placed : tables) {
                int y = viewport.y() + placed.y() - offset;
                if (y >= viewport.bottom()) break;
                if (y + placed.table().height() <= viewport.y()) continue;
                placed.table().draw(c, viewport, y, m, false);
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
                                 @Nullable AssemblyDiagram diagram, Map<StreamKey, CompositionPhase> selections) {
        return layout(page, v, u, t, width, m, detail, group, componentName, diagram, selections, false);
    }

    /** Place a readout from a published snapshot and the player's local phase selections. */
    public static Reading layout(Page page, OperationView v, Units u, Texts t, int width, Measure m,
                                 InformationDetail detail, Group group, Function<String, String> componentName,
                                 @Nullable AssemblyDiagram diagram, Map<StreamKey, CompositionPhase> selections, boolean compact) {
        return layout(page, v, u, t, width, m, detail, group, componentName, diagram, selections, compact, ColumnComposition::of);
    }

    public static Reading layout(Page page, OperationView v, Units u, Texts t, int width, Measure m,
                                 InformationDetail detail, Group group, Function<String, String> componentName,
                                 @Nullable AssemblyDiagram diagram, Map<StreamKey, CompositionPhase> selections,
                                 boolean compact, Function<Composition, ColumnComposition> samples) {
        return layout(page, v, u, t, width, m, detail, group, componentName, diagram, selections, java.util.Set.of(), compact, samples);
    }

    /** {@code open}: the streams whose Contents the player opened; every other stream's stand folded. */
    public static Reading layout(Page page, OperationView v, Units u, Texts t, int width, Measure m,
                                 InformationDetail detail, Group group, Function<String, String> componentName,
                                 @Nullable AssemblyDiagram diagram, Map<StreamKey, CompositionPhase> selections,
                                 java.util.Set<StreamKey> open, boolean compact, Function<Composition, ColumnComposition> samples) {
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
                var solvent = OperationColumn.solvent(v, t);
                if (!solvent.isEmpty()) tables.add(new Table(solvent));
                if (v.ejector() != null) tables.add(new Table(OperationColumn.ejector(v.ejector(), u, t)));
                addConditions(tables, v, t, page, detail);
            }
            case COMPOSITIONS -> {
                hint = t.get(KEY + "readout.compositions.hint");
                var componentOrder = componentOrder(MaterialRuntime.active());
                var streams = v.compositions().stream().filter(stream -> Group.of(stream.kind()) == group);
                if (group == Group.PA) streams = streams.sorted(Comparator.comparingInt(Composition::index)
                        .thenComparing(stream -> stream.kind() == CompositionKind.PUMPAROUND_RETURN));
                java.util.function.BiFunction<String, Object[], String> tr = (key, args) -> t.get("fluid." + key, args);
                // The whole stream's Contents under each stream's composition, a carrier's own tags on its row's hover (the owner, 2026-11-22).
                var cards = streams.map(samples).map(sample -> {
                    var contents = ContentsTable.of(v.contents(sample.stream().kind(), sample.stream().index()));
                    var card = composition(sample, u, t, componentName, componentOrder, diagram, selections);
                    return card.withContents(ContentsTable.table(contents, tr), id -> ContentsTable.carrierHint(contents, id, componentName.apply(id), tr),
                            open.contains(card.key()));
                }).toList();
                if (!cards.isEmpty()) return new Reading(CompositionCard.layout(cards, width, m, compact), hint);
                tables.add(new Table(List.<String[]>of(new String[]{t.get(KEY + "composition.no_streams")})));
            }
            case HYDRAULICS -> {
                hint = t.get(KEY + "readout.hydraulics.hint");
                tables.add(new Table(OperationColumn.hydraulics(v, u, t)));
                addConditions(tables, v, t, page, detail);
            }
            case INTEGRITY -> {
                hint = t.get(KEY + "readout.integrity.hint");
                tables.add(new Table(OperationColumn.fouling(v, t)));
                addConditionTable(tables, v.conditions().stream().filter(a -> a.condition() == Condition.TRAYS_FOULED).toList(), v, t);
                // The column's reactions (WP9 P3 of batch 2026-11-16-solute-reaction-system): the sour water's pH, the bottom's site.
                var reactions = OperationColumn.reactions(v, t);
                if (!reactions.isEmpty()) tables.add(new Table(reactions));
                // The wall closes the page, as Corrosion closes every pane (owner, 2026-12-01).
                tables.add(new Table(OperationColumn.corrosion(v, t)));
                addConditionTable(tables, v.conditions().stream()
                        .filter(a -> a.condition() != Condition.TRAYS_FOULED && page(a.condition()) == page).toList(), v, t);
            }
            case SOLVER -> {
                hint = t.get(KEY + "readout.solver.hint");
                tables.add(new Table(OperationColumn.solve(v, t)));
                addConditions(tables, v, t, page, detail);
                var differences = OperationColumn.differences(v, u, t);
                if (!differences.isEmpty()) tables.add(new Table(differences));
            }
        }
        return placeTables(tables, hint, width, m, page == Page.COMPOSITIONS ? 1 : 3);
    }

    private static Reading placeTables(List<Table> tables, String hint, int width, Measure m, int y) {
        var placed = new ArrayList<PlacedTable>();
        for (int i = 0; i < tables.size(); i++) {
            var table = tables.get(i);
            var rows = table.rows();
            List<String> notes = List.of();
            if (table.portDetails()) {
                var header = rows.getFirst();
                notes = rows.stream().skip(1).map(row -> OperationColumn.quantity(row[3], header[3]) + "   ·   "
                        + OperationColumn.quantity(row[4], header[4]) + "   ·   " + OperationColumn.quantity(row[5], "%")).toList();
                rows = rows.stream().map(row -> Arrays.copyOf(row, 3)).toList();
            }
            var placedTable = CompositionTable.place(rows, width, m, false, table.colours(), notes);
            placed.add(new PlacedTable(y, placedTable));
            y += placedTable.height() + TABLE_GAP;
        }
        return new Reading(placed, y - TABLE_GAP + 2, hint);
    }

    /** The vessel Overview's one selected source, with a quantity for inventory or a rate for nozzle transport. */
    public static Reading vesselComposition(String name, boolean inventory, @Nullable VesselComposition sample,
                                            @Nullable CompositionPhase selected, Units u, Texts t, int width, Measure m,
                                            Function<String, String> componentName, boolean compact) {
        return vesselComposition(name, inventory, sample, selected, u, t, width, m, componentName, compact, true);
    }

    /** The screen can provide its own phase selector where the full strip needs too much height. */
    public static Reading vesselComposition(String name, boolean inventory, @Nullable VesselComposition sample,
                                            @Nullable CompositionPhase selected, Units u, Texts t, int width, Measure m,
                                            Function<String, String> componentName, boolean compact, boolean showPhaseTabs) {
        var order = componentOrder(MaterialRuntime.active());
        CompositionCard<StreamKey, CompositionPhase> card = vesselCard(null, name, inventory, sample, selected,
                u, t, componentName, order, showPhaseTabs, !showPhaseTabs);
        return new Reading(CompositionCard.layout(List.of(card), width, m, compact), "");
    }

    /** One keyed card in the vessel's inventory and nozzle list. */
    public static <K> CompositionCard<K, CompositionPhase> vesselCard(K key, String name, boolean inventory,
            @Nullable VesselComposition sample, @Nullable CompositionPhase selected, Units u, Texts t,
            Function<String, String> componentName, Comparator<String> order, boolean compactInventory) {
        return vesselCard(key, name, inventory, sample, selected, u, t, componentName, order, true, compactInventory);
    }

    private static <K> CompositionCard<K, CompositionPhase> vesselCard(@Nullable K key, String name, boolean inventory,
            @Nullable VesselComposition sample, @Nullable CompositionPhase selected, Units u, Texts t,
            Function<String, String> componentName, Comparator<String> order, boolean showPhaseTabs, boolean compactInventory) {
        boolean narrowInventory = inventory && compactInventory;
        boolean mass = u.mass() || sample != null && sample.whole().components().isEmpty() && !sample.solids().isEmpty();
        String unit = mass ? "kg" : "kmol";
        if (!inventory) unit = u.time().unit(unit);
        String unavailable = t.get(KEY + (inventory ? "composition.inventory.unavailable" : "composition.unavailable"));
        var tabs = new ArrayList<Phase<CompositionPhase>>();
        if (showPhaseTabs && (sample != null || key == null)) {
            String whole = t.get(KEY + (inventory ? "composition.inventory.whole" : "composition.whole"));
            tabs.add(new Phase<>(null, whole, "", whole, sample != null));
        }
        String quantity = "—", temperature = "—", pressure = "—";
        var rows = CompositionTable.message(unavailable);
        List<CompositionTable> extraTables = List.of();
        if (sample == null || sample.phase(selected) == null) selected = null;
        if (sample != null) {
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
                return new Component(part.id(), amount / phaseTotal,
                        vesselAmount(amount, u, inventory, u.mass(), narrowInventory));
            }).toList();
            String heading = showPhaseTabs ? phaseHeading(selected, t) : t.get(KEY + "composition.component.short");
            rows = components.isEmpty() ? CompositionTable.message(t.get(KEY + "composition.empty"))
                    : CompositionTable.components(heading, basis(u.mass(), t), unit, components, componentName, order);
            if (selected == null && !sample.solids().isEmpty()) {
                double wholeMass = sample.mass();
                var solidParts = sample.solids().stream()
                        .map(part -> new Component(part.id(), part.mass() / wholeMass,
                                vesselAmount(part.mass(), u, inventory, true, narrowInventory)))
                        .toList();
                var solids = CompositionTable.components(t.get(KEY + "composition.phase.heading.solid"), basis(true, t),
                        inventory ? "kg" : u.time().unit("kg"), solidParts, componentName, order);
                if (components.isEmpty()) rows = solids;
                else extraTables = List.of(solids);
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
        var header = new CompositionCard.Header(name, quantity, temperature, pressure, "", -1, hint);
        var copy = new CompositionCard.Copy(t.get(KEY + "composition.copy.label"), copyHint, sample != null);
        return new CompositionCard<>(key, header, tabs, selected, "", copy, rows, extraTables);
    }

    private static String vesselAmount(double amount, Units u, boolean inventory, boolean mass, boolean narrowInventory) {
        double quantity = mass ? amount : amount / 1000;
        if (!inventory) return CompositionTable.amount(u.time().display(quantity));
        if (!narrowInventory || !Double.isFinite(quantity)) return CompositionTable.amount(quantity);
        if (quantity >= 100_000_000) return String.format(Locale.ROOT, "%.3g", quantity);
        if (quantity >= 1000) return OperationColumn.fixed(quantity, 0);
        if (quantity >= 100) return OperationColumn.fixed(quantity, 1);
        return CompositionTable.amount(quantity);
    }

    /** Normal boiling point on the network material basis. */
    public static Comparator<String> componentOrder(MaterialCatalog catalog) {
        return CompositionTable.componentOrder(catalog);
    }

    private static CompositionCard<StreamKey, CompositionPhase> composition(ColumnComposition sample, Units u, Texts t,
                                                                      Function<String, String> componentName,
                                                                      Comparator<String> componentOrder,
                                                                      @Nullable AssemblyDiagram diagram,
                                                                      Map<StreamKey, CompositionPhase> selections) {
        var stream = sample.stream();
        var key = new StreamKey(stream.kind(), stream.index());
        var chosenPhase = selections.get(key);
        var selected = sample.detail(chosenPhase);
        var state = stream.state();
        double totalRate = state == null ? Double.NaN : u.mass() ? state.massFlow() : state.molarFlow() / 1000;
        boolean hasSample = !stream.fractions().isEmpty();
        boolean returnUnavailable = stream.kind() == CompositionKind.PUMPAROUND_RETURN && !hasSample;
        String unavailable = t.get(KEY + (returnUnavailable ? "composition.return_unavailable" : "composition.unavailable"));
        CompositionTable rows;
        if (!hasSample) {
            rows = CompositionTable.message(unavailable);
        } else {
            ToDoubleFunction<OperationView.Fraction> amount = u.mass()
                    ? OperationView.Fraction::massFraction : OperationView.Fraction::moleFraction;
            var fractions = selected == null ? stream.fractions() : selected.fractions();
            double phaseRate = selected == null ? totalRate : totalRate * (u.mass() ? selected.massFraction() : selected.moleFraction());
            var parts = fractions.stream().map(fraction -> {
                double share = amount.applyAsDouble(fraction);
                return new Component(fraction.component(), share, CompositionTable.amount(u.time().display(phaseRate * share)));
            }).toList();
            rows = CompositionTable.components(phaseHeading(selected == null ? null : chosenPhase, t), basis(u.mass(), t),
                    u.flow(), parts, componentName, componentOrder);
        }
        int rgb = diagram == null ? -1 : PortColours.composition(diagram, stream.kind(), stream.index());
        String flow = OperationColumn.quantity(CompositionTable.amount(u.time().display(totalRate)), u.flow());
        String temperature = "—", pressure = "—", reference = "", hint = "";
        var tabs = new ArrayList<Phase<CompositionPhase>>();
        if (!returnUnavailable) {
            String whole = t.get(KEY + "composition.whole");
            tabs.add(new Phase<>(null, whole, "", whole, hasSample));
        }
        if (state != null) {
            temperature = OperationColumn.quantity(OperationColumn.fixed(u.temperature().display(state.temperature()), 1), u.temperature().symbol());
            pressure = OperationColumn.quantity(OperationColumn.pressure(state.pressure(), u.pressure()), u.pressure().symbol());
            if (state.source() != OperationView.ReadingSource.NOZZLE && !(flow.equals("—") && temperature.equals("—") && pressure.equals("—")))
                reference = t.get(KEY + "composition.reference");
            hint = t.get(KEY + "composition.source." + state.source().name().toLowerCase(Locale.ROOT));
            if (hasSample) {
                for (var phase : sample.phases()) {
                    var share = phase.share();
                    tabs.add(phaseTab(phase.kind(), u.mass() ? share.massFraction() : share.moleFraction(),
                            u, t, !share.fractions().isEmpty(), false));
                }
            }
        }
        String unavailablePhases = tabs.size() == 1 && hasSample ? t.get(KEY + "composition.phase.unavailable") : "";
        var header = new CompositionCard.Header(key.name(t), flow, temperature, pressure, reference, rgb, hint);
        var copy = new CompositionCard.Copy(t.get(KEY + "composition.copy.label"),
                hasSample ? t.get(KEY + "composition.copy.hint") : unavailable, hasSample);
        return new CompositionCard<>(key, header, tabs, selected == null ? null : chosenPhase, unavailablePhases,
                copy, rows, List.of());
    }

    private static String phaseHeading(@Nullable CompositionPhase phase, Texts t) {
        return t.get(KEY + (phase == null ? "composition.component" : "composition.phase.heading." + phase.suffix()));
    }

    private static String basis(boolean mass, Texts t) {
        return t.get(KEY + (mass ? "composition.mass" : "composition.mole"));
    }

    private static Phase<CompositionPhase> phaseTab(CompositionPhase phase, double fraction, Units u, Texts t, boolean available, boolean inventory) {
        String number = CompositionCard.phasePercentage(fraction);
        String label = t.get(phase.nameKey());
        if (number.isEmpty()) return new Phase<>(phase, label, "", label, available);
        String share = t.get(KEY + (u.mass() ? "composition.phase.mass" : "composition.phase.mole"), number);
        String hint = t.get(KEY + (inventory ? "composition.inventory.phase.share" : "composition.phase.share"), label, share);
        if (!available) hint += "\n" + t.get(KEY + "composition.phase.details_unavailable");
        return new Phase<>(phase, label, number + "%", hint, available);
    }

    private static void addConditions(List<Table> tables, OperationView view, Texts t, Page page, InformationDetail detail) {
        var conditions = view.conditions().stream()
                .filter(a -> page(a.condition()) == page && OperationColumn.showsCondition(a, detail)).toList();
        addConditionTable(tables, conditions, view, t);
        if (page == Page.SOLVER) {
            for (var condition : conditions) {
                if (!condition.text().isBlank()) {
                    tables.add(new Table(List.of(new String[]{t.get(KEY + "condition." + condition.condition().name().toLowerCase(Locale.ROOT))},
                            new String[]{condition.text()})));
                }
            }
        }
    }

    private static void addConditionTable(List<Table> tables, List<Condition.Active> conditions, OperationView v, Texts t) {
        if (conditions.isEmpty()) return;
        var colours = new int[conditions.size() + 1];
        for (int i = 0; i < conditions.size(); i++) colours[i + 1] = OperationColumn.colour(conditions.get(i).condition().rank);
        tables.add(new Table(OperationColumn.conditions(conditions, v.setpoints().absorber(), t), colours, false));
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
