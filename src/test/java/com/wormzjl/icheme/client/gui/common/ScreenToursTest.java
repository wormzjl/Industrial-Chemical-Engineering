package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.ConstructorColumn.Category;
import com.wormzjl.icheme.client.gui.common.ConstructorColumn.Equipment;
import com.wormzjl.icheme.client.gui.control.ProgramPage;
import com.wormzjl.icheme.client.gui.control.WallColumns;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.display.DisplayUnit;
import com.wormzjl.icheme.science.equipment.VesselPlacement.Form;
import com.wormzjl.icheme.science.machine.ShaftNetwork.Kind;
import com.wormzjl.icheme.science.tutorial.guide.PageFile;
import com.wormzjl.icheme.science.tutorial.guide.TourFile;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The help tours of the dialogs and the machine, control and constructor screens (batch 2026-11-12-tutorial-system, P6,
 * {@link ScreenTours}): every page of each screen has its tour, and every stop of every tour stands on its page at every
 * size the screen takes, on at least one variant of the page (an editor and a reader, each optional row present and
 * absent), and its first stop, which says what the page is for, on every variant: a frame place or a door row's widget or
 * group ({@link TourAnchors#find}) as the screen places its door. A fixed-width door is tested at its width and that width
 * less the view's bar. The variants are public: the tour render ({@code tools/tutorial-renders/CoverageRender}) draws them.
 */
public class ScreenToursTest {
    private static final Measure M = Measure.fixed(6);
    public static final HeatControlColumnTest.Recording T = new HeatControlColumnTest.Recording("gui.icheme.");
    private static final BiFunction<String, Object[], String> TEXT = T::get;

    /** One variant of a page at one size: its frame places, its door's columns and the foot of the door's view. */
    public record Variant(String name, int width, int height, Map<String, Rect> frame, List<Column> door, int viewBottom) {
        public Rect at(String anchor) {
            if (anchor.equals("page")) return ScreenTours.page(door);
            return frame.containsKey(anchor) ? frame.get(anchor) : TourAnchors.find(anchor, door, k -> T.get(k));
        }
    }

    /** Checks {@code page}'s tour against its variants, grouped by size: every stop on one variant of each size, the first on all. */
    private static void stands(String page, List<List<Variant>> sizes) {
        var tour = TourFile.load().get(page);
        assertNotNull(tour, page + " has its tour");
        assertFalse(sizes.isEmpty());
        for (var variants : sizes) {
            assertFalse(variants.isEmpty(), page);
            for (int i = 0; i < tour.stops().size(); i++) {
                String anchor = tour.stops().get(i).anchor();
                boolean found = false;
                for (var v : variants) {
                    var r = v.at(anchor);
                    if (r == null) {
                        assertTrue(i > 0, page + ", " + v.name() + " at " + v.width() + ": the first stop " + anchor + " stands on every variant");
                        continue;
                    }
                    found = true;
                    assertTrue(r.x() >= 0 && r.y() >= 0 && r.right() <= v.width() && r.w() > 0 && r.h() > 0, page + ", " + v.name() + ": " + anchor + " inside the screen: " + r);
                }
                assertTrue(found, page + " at " + variants.getFirst().width() + ": " + anchor + " on some variant");
            }
        }
    }

    /** A dialog's door at {@code width}, and less its bar. */
    private static List<Integer> doors(int width) {
        return List.of(width - 20, width - 20 - ScrollView.BAR - 4);
    }

    /** A dialog's variant: its rows on a door {@code door} wide, the panel as tall as the column (as GaugeScreen sizes it). */
    private static Variant dialog(String name, int width, int door, List<Column.Row> rows, String title, List<String> footer, Measure m) {
        var column = Column.place(rows, 10, DialogColumns.TOP, door, m, Column.Metrics.COMPACT);
        int height = DialogColumns.TOP + column.bounds().h() + DialogColumns.FOOTER;
        return new Variant(name, width, height, ScreenTours.dialog(width, height, title, m, footer), List.of(column), height - DialogColumns.FOOTER);
    }

    /** The gauge's variants: pressure and temperature, the drafts forming a range or not. */
    public static List<Variant> gauge(int door, Measure m) {
        var out = new ArrayList<Variant>();
        for (boolean pressure : new boolean[]{true, false})
            for (boolean valid : new boolean[]{true, false})
                out.add(dialog((pressure ? "pressure" : "temperature") + (valid ? "" : " invalid"), 246, door,
                        DialogColumns.gauge(new DialogColumns.Gauge(pressure, pressure ? List.of("bar", "kPa", "Pa") : List.of("°C", "K"), 0, true, valid), T),
                        pressure ? "Pressure gauge" : "Thermometer", List.of("cancel", "save"), m));
        return out;
    }

    /** All five Piping Multitool modes, laying a fluid pipe first. */
    public static List<Variant> pipelineTool(int door, Measure m) {
        var out = new ArrayList<Variant>();
        for (var mode : PipelineToolMode.values()) {
            var tool = new DialogColumns.PipelineTool(mode, 0, false, true);
            out.add(dialog(mode.name(), 230, door, DialogColumns.pipelineTool(tool, T), "Piping Multitool", List.of("cancel", "save"), m));
        }
        return out;
    }

    /** The datasheet's variants on a panel {@code w} by {@code h}: a unit with moving parts and a vessel, named and not. */
    public static List<Variant> vessel(int w, int h, Measure m) {
        var sheet = List.of(new DialogColumns.Size("diameter", "2.0", "m", true), new DialogColumns.Size("length", "6.0", "m", true), new DialogColumns.Size("volume", "20.9", "m³", false));
        var out = new ArrayList<Variant>();
        for (boolean moving : new boolean[]{true, false})
            for (boolean names : new boolean[]{true, false})
                for (int door : List.of(150, 150 - ScrollView.BAR - 4)) {
                    var frame = new LinkedHashMap<>(ScreenTours.vessel(w, h, 150, "Vertical drum", m, names));
                    frame.put("title", TitleStrip.placeKeys(w, 1, "Vertical drum", m).plate());
                    out.add(new Variant((moving ? "unit" : "vessel") + (names ? " named" : ""), w, h, frame,
                            List.of(Column.place(DialogColumns.vessel(sheet, moving, true, T), 10, DialogColumns.TOP, door, m, Column.Metrics.COMPACT)), h - DialogColumns.FOOTER));
                }
        return out;
    }

    /** The machine page's variants on an image {@code w} by {@code h}: every kind, editor and reader (MachineColumnSamples). */
    public static List<Variant> machine(int w, int h, Measure m) {
        var out = new ArrayList<Variant>();
        for (var c : MachineColumnSamples.cases(T)) {
            var frame = new LinkedHashMap<>(ScreenTours.machine(w, h, true, c.in().canEdit() && c.in().kind().settable()));
            frame.put("title", TitleStrip.placeKeys(w, 2, "Motor", m).plate());
            out.add(new Variant(c.name(), w, h, frame, List.of(Column.place(MachineColumn.rows(c.in(), T), 10, FluidGuiLayout.DOOR_TOP, FluidGuiLayout.side(w) - 10, m, Column.Metrics.COMPACT)),
                    h - FluidGuiLayout.DOOR_FOOT));
        }
        return out;
    }

    /** The substation page's variants on an image {@code w} by {@code h}: before the first view and with one (SubstationColumnTest). */
    public static List<Variant> substation(int w, int h, Measure m) {
        var out = new ArrayList<Variant>();
        for (var c : SubstationColumnTest.cases()) {
            var frame = new LinkedHashMap<>(ScreenTours.machine(w, h, true, false));
            frame.put("title", TitleStrip.placeKeys(w, 2, "Electrical substation", m).plate());
            out.add(new Variant(c.name(), w, h, frame, List.of(Column.place(SubstationColumn.rows(c.in(), T), 10, FluidGuiLayout.DOOR_TOP, FluidGuiLayout.side(w) - 10, m, Column.Metrics.COMPACT)),
                    h - FluidGuiLayout.DOOR_FOOT));
        }
        return out;
    }

    private static ControlColumns.Choice choice(String key, String label, boolean selected) {
        return new ControlColumns.Choice(key, label, selected);
    }

    /** A control page's own column, as ControlPanelScreen.right builds it. */
    private static List<Column.Row> right(String page, boolean level, int pages, Measure m) {
        return switch (page) {
            case "input", "output" -> {
                var rows = new ArrayList<>(ControlColumns.choices(T.get("control." + page), List.of(choice("sensor:a", "LT-101", true), choice("sensor:b", "PT-102", false)), TEXT));
                rows.addAll(ControlColumns.navigation(0, pages, "devices", TEXT));
                yield rows;
            }
            case "column" -> {
                var units = new OperationColumn.Units(DisplayUnit.TemperatureUnit.CELSIUS, DisplayUnit.PressureUnit.BAR, DisplayUnit.FlowRateUnit.PER_HOUR);
                var view = OperationColumnTest.running(OperationColumnTest.setpoints(1, 1, 1, false), OperationView.Phase.RUNNING);
                var status = OperationColumn.status(view, T);
                var rows = new ArrayList<Column.Row>(List.of(new Column.Group("C-101", status.hint(),
                        List.of(new Column.Paragraph(m.cut(status.text(), 100), status.palette(), status.hint())))));
                rows.add(OperationColumn.controlGroup(T));
                rows.addAll(OperationColumn.rows(new OperationColumn.Input(view, false, units), T));
                yield rows;
            }
            case "converter" -> {
                var tank = new ConverterDoor.Tank(0.5, "50", "500 L");
                var rows = new ArrayList<Column.Row>(List.of(new Column.Group("X-101", null, List.of(new Column.Paragraph("RUNNING", 0xFFFFFFFF)))));
                rows.addAll(ConverterDoor.rows(new ConverterDoor.Input(true, ConverterDoor.Mode.BALANCE, "L/h", "1000", "500", "10", List.of("—", "—", "—", "—"), tank, "Water", tank,
                        "icheme:water", false, List.of(), "0", "none"), (k, a) -> T.get("fluid." + k, a)));
                yield rows;
            }
            default -> ControlColumns.loop(new ControlColumns.View(true, "%", level ? "m" : "", false, "LT-101", "50", "CV-101", "OK", false,
                    level ? ControlColumns.Variable.LEVEL : ControlColumns.Variable.FLOW), "hint", TEXT);
        };
    }

    /** The controller list column: controllers, alarms. */
    private static List<Column.Row> list(int pages) {
        var rows = new ArrayList<>(ControlColumns.controllers(List.of(choice("controller:a", "FIC-101", true)), TEXT));
        rows.addAll(ControlColumns.navigation(0, pages, "controllers", TEXT));
        rows.addAll(ControlColumns.alarms(List.of(), TEXT));
        return rows;
    }

    /** The control panel's page {@code page} in a window {@code w} by {@code h}: a DCS and a controller box where each shows it, a level and a flow loop, one and three list pages. */
    public static List<Variant> control(String page, int w, int h, Measure m) {
        if (page.equals("program")) return program(w, h);
        var out = new ArrayList<Variant>();
        for (boolean dcs : new boolean[]{true, false}) {
            var layout = ControlColumns.layout(w, h, dcs);
            if (page.equals("controllers") && (!dcs || layout.split())) continue;
            if ((page.equals("column") || page.equals("converter")) && !dcs) continue;
            for (boolean level : new boolean[]{true, false})
                for (int pages : new int[]{1, 3}) {
                    var r = right(page, level, pages, m);
                    List<List<Column.Row>> rows;
                    if (!dcs) {
                        var all = new ArrayList<>(r);
                        if (page.equals("loop")) all.addAll(ControlColumns.alarms(List.of(), TEXT));
                        rows = List.of(all);
                    } else rows = layout.split() ? List.of(list(pages), r) : List.of(page.equals("controllers") ? list(pages) : r);
                    var columns = new ArrayList<Column>();
                    for (int i = 0; i < rows.size(); i++) {
                        var a = layout.areas().get(i);
                        columns.add(Column.place(rows.get(i), a.x(), a.y(), a.w(), m, Column.Metrics.COMPACT));
                    }
                    var area = layout.areas().getFirst();
                    var frame = ScreenTours.controlFrame(layout, dcs ? "Control station" : "Controller box", m);
                    if (page.equals("column")) {
                        var selector = OperationColumn.dcsSelectorSlot(columns);
                        assertNotNull(selector);
                        assertTrue(selector.inside(layout.areas().getLast()), "the rotary is visible before the first scroll");
                        frame.put("start", selector);
                    }
                    out.add(new Variant((dcs ? "dcs" : "box") + (level ? " level" : " flow") + " " + pages,
                            layout.width(), layout.height(), frame, columns, area.bottom()));
                }
        }
        return out;
    }

    /** Both program subpages, with a device or box controller and editable or reader controls. */
    private static List<Variant> program(int w, int h) {
        if (w < 320) return List.of();
        var layout = ProgramPage.layout(w, h);
        var out = new ArrayList<Variant>();
        for (var sub : ProgramPage.Page.values())
            for (boolean hosted : new boolean[]{false, true})
                for (boolean editor : new boolean[]{true, false}) {
                    var state = new ProgramPage.State(sub, editor, 0, 0, false, false, true, false,
                            true, "K", "kPa", "/s", hosted);
                    out.add(new Variant(sub + (hosted ? " device" : " box") + (editor ? " editor" : " reader"),
                            layout.w(), layout.h(), ScreenTours.program(layout, state, T), List.of(), layout.h()));
                }
        return out;
    }

    /**
     * A DCS console's pages in a window {@code w} by {@code h} (brief 16): the Flowsheet page with and without its panel, the Tags
     * page, the Trends page for an editor and a reader; the frame's places as the screen gives them.
     */
    public static List<Variant> console(int w, int h, Measure m) {
        var out = new ArrayList<Variant>();
        var f = DcsColumns.frame(w, h, m, T);
        var sheet = com.wormzjl.icheme.client.gui.control.PlantGlass.sheet(f);
        for (boolean panel : new boolean[]{false, true})
            out.add(new Variant("flowsheet" + (panel ? " with its panel" : ""), f.width(), f.height(),
                    ScreenTours.console(f.tabs(), sheet, panel ? com.wormzjl.icheme.client.gui.control.PlantGlass.panelArea(sheet) : null), List.of(), f.top() + f.view()));
        var area = f.wide();
        var tags = new ArrayList<DcsColumns.Tag>();
        for (int i = 0; i < 12; i++) tags.add(new DcsColumns.Tag(String.format(java.util.Locale.ROOT, "PT-%04d", i + 1), "Pressure", "101.3 kPa", "Good", true, "V-0002", "—", false));
        var page = new DcsColumns.Tags(tags, 0, 0, 0, 1, tags.size(), tags.size(), 0);
        var table = DcsColumns.table(page, DcsColumns.tableWidth(area.w()), m, T);
        out.add(new Variant("tags", f.width(), f.height(), ScreenTours.console(f.tabs(), null, null),
                List.of(Column.place(DcsColumns.tags(page, table, area.w(), m, T), area.x(), area.y(), area.w(), m, Column.Metrics.COMPACT)), area.bottom()));
        var empty = DcsColumns.trendTable(List.of(), -1, "empty", DcsColumns.tableWidth(area.w()), m, T);
        for (boolean editor : new boolean[]{true, false}) {
            var rows = DcsColumns.trends(DcsColumns.trendStatus(0, 1, T), Palette.MUTED, 1, 0, false, editor, empty, DcsColumns.plotHeight(f.height()), area.w(), m, T);
            var column = Column.place(rows, area.x(), area.y(), area.w(), m, Column.Metrics.COMPACT);
            var anchors = ScreenTours.console(f.tabs(), null, null);
            var plot = ScreenTours.trendPlot(column);
            assertNotNull(plot);
            anchors.put("trend_plot", plot);
            out.add(new Variant("trends" + (editor ? "" : " reader"), f.width(), f.height(), anchors, List.of(column), area.bottom()));
        }
        return out;
    }

    /** The wall settings for an editor or a reader, with or without a reachable terminal. */
    public static List<Variant> wall(int w, int h, Measure m) {
        var out = new ArrayList<Variant>();
        var f = DcsColumns.wallSettings(w, h);
        var area = f.wide();
        var viewport = new Rect(area.x() - 2, area.y(), area.w() + 4, area.h());
        var reachable = new WallColumns.Source(new UUID(0, 1), "Crude unit DCS", "20, 64, -20", false, true);
        for (boolean editor : new boolean[]{true, false}) {
            for (boolean reached : new boolean[]{true, false}) {
                var rows = WallColumns.sources(new WallColumns.Sources(editor, false, reached ? List.of(reachable) : List.of(),
                        0, 1, Set.of(), false, false), area.w(), m, T);
                var column = Column.place(rows, area.x(), area.y(), area.w(), m, Column.Metrics.COMPACT);
                var anchors = new LinkedHashMap<>(ScreenTours.wall(f.width(), T.get("control.wall.screen"), m, viewport));
                var link = ScreenTours.wallLink(column);
                if (link != null) anchors.put("wall:link", link);
                assertEquals(reached && editor, link != null);
                out.add(new Variant("wall settings " + (editor ? "editor" : "reader") + (reached ? " source available" : " no source"),
                        f.width(), f.height(), anchors, List.of(column), area.bottom()));
            }
        }
        return out;
    }

    /** The constructor's page {@code page} on a window {@code height} high (464 wide), for each form and state that page shows. */
    public static List<Variant> constructor(ScreenTours.Constructor page, int height, Measure m) {
        var out = new ArrayList<Variant>();
        for (var shown : pages(page)) {
            var area = shown.area(height);
            for (int door : List.of(area.w(), area.w() - ScrollView.BAR - 4))
                out.add(new Variant(page + " " + out.size(), 464, height, ScreenTours.constructor(464, height, page, "Vertical drum", m, shown),
                        List.of(Column.place(shown.rows(), area.x(), area.y(), door, m, Column.Metrics.COMPACT)), area.bottom()));
        }
        return out;
    }

    /** The constructor's page as the screen builds it, for each form and state that page shows. */
    public static List<ConstructorColumn.Page> pages(ScreenTours.Constructor page) {
        var out = new ArrayList<ConstructorColumn.Page>();
        switch (page) {
            case CHOOSE -> {
                for (var category : Category.values()) out.add(ConstructorColumn.choose(category, Equipment.VERTICAL_DRUM, 16, T));
            }
            case DESIGN, DESIGN_COLUMN -> {
                for (var d : ConstructorColumnTest.designs()) {
                    if (d.form().column() != (page == ScreenTours.Constructor.DESIGN_COLUMN)) continue;
                    var connections = !d.form().designed() && !d.form().column() ? ConstructorColumnTest.connectionCases() : java.util.Collections.<ConstructorColumn.Connections>singletonList(null);
                    for (var c : connections)
                        out.add(ConstructorColumn.design(d, c, d.form().column() ? ConstructorColumnTest.nozzles("feed", true, false, 14) : null, T));
                }
            }
            case PAINT -> {
                out.add(ConstructorColumn.paint(0, T));
                out.add(ConstructorColumn.paint(1, T));
            }
            case TEMPLATES -> {
                out.add(ConstructorColumn.templates(ConstructorColumnTest.TEMPLATES, 0, T));
                out.add(ConstructorColumn.templates(List.of(), 2, T));
            }
            case IMPORTS -> {
                out.add(ConstructorColumn.imports(ConstructorColumnTest.imports(T), T));
                out.add(ConstructorColumn.imports(List.of(), T));
            }
        }
        assertFalse(out.isEmpty(), page.name());
        return out;
    }

    /** The alarm beacon's variants (batch 2026-11-15-fluid-interfaces, W9): each mode of {@link AlarmColumnsTest#views}. */
    public static List<Variant> alarmBeacon(int door, Measure m) {
        var out = new ArrayList<Variant>();
        AlarmColumnsTest.views().forEach((name, view) -> out.add(dialog(name, 246, door, AlarmColumns.rows(view, TEXT), "Alarm beacon AL-0A1B2C3D", List.of("apply"), m)));
        return out;
    }

    @Test
    void theAlarmBeaconsTourStands() {
        stands(ScreenTours.ALARM_BEACON, doors(246).stream().map(door -> alarmBeacon(door, M)).toList());
    }

    @Test
    void theGaugesTourStands() {
        stands(ScreenTours.GAUGE, doors(246).stream().map(door -> gauge(door, M)).toList());
    }

    @Test
    void thePipelineToolsTourStands() {
        for (var mode : PipelineToolMode.values())
            stands(ScreenTours.pipelineTool(mode), doors(230).stream()
                    .map(door -> pipelineTool(door, M).stream().filter(variant -> variant.name().equals(mode.name())).toList())
                    .toList());
    }

    @Test
    void theDatasheetsTourStands() {
        var sizes = new ArrayList<List<Variant>>();
        for (int window = 320; window <= 480; window += 7)
            for (int tall : new int[]{240, 480}) sizes.add(vessel(Math.min(400, window - 8), Math.min(250, tall - 8), M));
        stands(ScreenTours.VESSEL, sizes);
    }

    @Test
    void theMachinesTourStands() {
        var sizes = new ArrayList<List<Variant>>();
        for (int w = 300; w <= 790; w += 7)
            for (int h : new int[]{FluidGuiLayout.imageHeight(240), FluidGuiLayout.imageHeight(480)}) sizes.add(machine(w, h, M));
        stands(ScreenTours.MACHINE, sizes);
    }

    @Test
    void builtMachinesLinkToTheirOwnEquipmentReference() {
        var pages = PageFile.load();
        for (var kind : List.of(Kind.MOTOR, Kind.GENERATOR, Kind.GEARBOX, Kind.STEAM_TURBINE, Kind.COMBUSTION_ENGINE, Kind.GAS_TURBINE)) {
            String id = ScreenTours.machineReference(kind);
            assertEquals("equipment_" + kind.name().toLowerCase(Locale.ROOT), id);
            assertNotNull(pages.page(id), id);
        }
        assertNull(ScreenTours.machineReference(Kind.CREATIVE_MOTOR));
        assertNull(ScreenTours.machineReference(Kind.CREATE_COUPLING));
    }

    /** The feeder's fixed door, before the first view and with one: the title, the slot groups, the inventory, the Fire group. */
    public static List<Variant> feeder(Measure m) {
        var out = new ArrayList<Variant>();
        var views = new LinkedHashMap<String, FeederLayout.Input>();
        views.put("waiting", FeederLayout.Input.WAITING);
        views.put("burning", FeederLayout.input(new com.wormzjl.icheme.runtime.fluid.FeederView(7, .62, 22000., .10, .074, "minecraft:coal", 0)));
        for (var e : views.entrySet()) {
            var frame = new LinkedHashMap<>(FeederLayout.tourFrame());
            frame.put("title", TitleStrip.placeKeys(FeederLayout.WIDTH, 2, "Feeder", m).plate());
            out.add(new Variant(e.getKey(), FeederLayout.WIDTH, FeederLayout.HEIGHT, frame, List.of(FeederLayout.place(e.getValue(), T, 0, 0, m)), FeederLayout.INVENTORY));
        }
        return out;
    }

    /** The reactor catalyst screen's fixed door, empty and holding catalyst, at one zone and at four: the title and the door's frame. */
    public static List<Variant> reactorCatalyst(Measure m) {
        var out = new ArrayList<Variant>();
        for (var in : List.of(new ReactorCatalystLayout.Input(0, 1, null, 0, 0, ReactorCatalystLayout.Message.READY), new ReactorCatalystLayout.Input(3, 4, "Nickel molybdenum, 1994", 31, 42, ReactorCatalystLayout.Message.FULL))) {
            var frame = new LinkedHashMap<>(ReactorCatalystLayout.tourFrame());
            frame.put("title", TitleStrip.placeKeys(ReactorCatalystLayout.WIDTH, 2, "Reactor Catalyst", m).plate());
            out.add(new Variant(in.zones() + " zones", ReactorCatalystLayout.WIDTH, ReactorCatalystLayout.HEIGHT, frame,
                    List.of(ReactorCatalystLayout.place(in, T, 0, 0, m), ReactorCatalystLayout.placeZones(in, T, 0, 0, m)), ReactorCatalystLayout.INVENTORY));
        }
        return out;
    }

    @Test
    void theReactorCatalystTourStands() {
        stands(ScreenTours.REACTOR_CATALYST, List.of(reactorCatalyst(M)));
    }

    /** The adsorber set's adsorbent screen, uncharged and charged: the title and the door's frame. */
    public static List<Variant> adsorberCharge(Measure m) {
        var out = new ArrayList<Variant>();
        for (var in : List.of(new AdsorberChargeLayout.Input(null, List.of(), 0, 0, AdsorberChargeLayout.Message.READY),
                new AdsorberChargeLayout.Input("Carbon molecular sieve", List.of("Nitrogen from air"), 310, 1190, AdsorberChargeLayout.Message.RUNNING))) {
            var frame = new LinkedHashMap<>(AdsorberChargeLayout.tourFrame());
            frame.put("title", TitleStrip.placeKeys(ReactorCatalystLayout.WIDTH, 2, "Adsorbent", m).plate());
            out.add(new Variant(in.items() + " items", ReactorCatalystLayout.WIDTH, ReactorCatalystLayout.HEIGHT, frame,
                    List.of(AdsorberChargeLayout.place(in, T, 0, 0, m), AdsorberChargeLayout.placeProcesses(in, T, 0, 0, m)), ReactorCatalystLayout.INVENTORY));
        }
        return out;
    }

    @Test
    void theAdsorberChargeTourStands() {
        stands(ScreenTours.ADSORBER_CHARGE, List.of(adsorberCharge(M)));
    }

    /** The catalyst shop's page: its door's rows, whichever side a compact screen shows, in each state of {@link CatalystShopColumnTest#states}. */
    public static List<Variant> catalystShop(CatalystShopColumn.Product product, CatalystShopColumn.Page page, int width, int height, Measure m) {
        var out = new ArrayList<Variant>();
        var area = CatalystShopColumn.area(page, width, height);
        for (var shown : CatalystShopColumnTest.states(product, page, T)) {
            var plate = TitleStrip.placeKeys(width, 2, "Catalyst Shop", m).plate();
            out.add(new Variant(page + " " + shown.rows().size() + " rows", width, height,
                    ScreenTours.catalystShop(product, page, width, height, plate, CatalystShopColumn.productKeys(width, plate, T, m), shown, m),
                    List.of(Column.place(shown.rows(), area.x(), area.y(), CatalystShopColumn.width(area), m, Column.Metrics.COMPACT)), area.bottom()));
        }
        return out;
    }

    @Test
    void everyCatalystShopPageHasItsTourAndItStands() {
        for (var product : CatalystShopColumn.Product.values()) for (var page : product.pages()) {
            var sizes = new ArrayList<List<Variant>>();
            for (int[] size : CatalystShopColumnTest.sizes()) if (size[0] % 7 == 3 || size[0] == CatalystShopColumn.WIDTH) sizes.add(catalystShop(product, page, size[0], size[1], M));
            stands(ScreenTours.catalystShop(product, page), sizes);
            if (product == CatalystShopColumn.Product.CATALYST) assertEquals("hydrotreating/" + (page == CatalystShopColumn.Page.DESIGN ? "shop" : page.key()), TourFile.load().get(ScreenTours.catalystShop(page)).show());
        }
    }

    @Test
    void theFeedersTourStands() {
        stands(ScreenTours.FEEDER, List.of(feeder(M)));
        for (var v : feeder(M))
            for (var key : List.of("fuel", "ash", "inventory"))
                for (var other : List.of("fuel", "ash", "inventory"))
                    if (!key.equals(other)) {
                        Rect a = v.at(key), b = v.at(other);
                        assertFalse(a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom(), key + " and " + other + " apart");
                    }
    }

    @Test
    void theSubstationsTourStands() {
        var sizes = new ArrayList<List<Variant>>();
        for (int w = 300; w <= 790; w += 7)
            for (int h : new int[]{FluidGuiLayout.imageHeight(240), FluidGuiLayout.imageHeight(480)}) sizes.add(substation(w, h, M));
        stands(ScreenTours.SUBSTATION, sizes);
    }

    @Test
    void everyControlPanelPageHasItsTourAndItStands() {
        for (var page : ScreenTours.CONTROL_PAGES) {
            var sizes = new ArrayList<List<Variant>>();
            for (int w = 254; w <= 620; w += 7)
                for (int h : new int[]{240, 400}) {
                    var variants = control(page, w, h, M);
                    if (!variants.isEmpty()) sizes.add(variants);
                }
            stands(ScreenTours.control(page), sizes);
        }
    }

    /** Brief 16: the console's tour stands at the least windows and the reference size; each stop on the tab that shows it. */
    @Test
    void theConsolesTourStands() {
        var sizes = new ArrayList<List<Variant>>();
        for (int[] s : new int[][]{{464, 254}, {320, 240}, {952, 532}}) sizes.add(console(s[0], s[1], M));
        stands(ScreenTours.CONSOLE, sizes);
        for (var v : console(320, 240, M))
            assertNotNull(v.at("tabs"), v.name() + ": the tabs stand on every page");
    }

    /** The wall settings tour stands at the smallest window and the reference size. */
    @Test
    void theWallPagesTourStands() {
        var sizes = new ArrayList<List<Variant>>();
        for (int[] s : new int[][]{{464, 254}, {320, 240}, {952, 532}}) sizes.add(wall(s[0], s[1], M));
        stands(ScreenTours.WALL, sizes);
    }

    @Test
    void everyConstructorPageHasItsTourAndItStands() {
        for (var page : ScreenTours.Constructor.values()) {
            var sizes = new ArrayList<List<Variant>>();
            for (int h : new int[]{240, 254, 360, 480}) sizes.add(constructor(page, h, M));
            stands(page.page(), sizes);
        }
        assertTrue(ScreenTours.CONSTRUCTOR_HELP.right() < ConstructorColumn.TITLE_KEY.x(), "the ? key stands left of Change");
        assertTrue(6 + ConstructorColumn.TITLE + 8 <= ScreenTours.CONSTRUCTOR_HELP.x(), "the title plate ends before the ? key");
    }

    /** The column's design page builds a column from a form whose kind is a column; another form, the plain design page. */
    @Test
    void aColumnsDesignPageHasItsOwnTour() {
        assertTrue(Form.values().length > 2);
        assertNotEquals(ScreenTours.Constructor.DESIGN.page(), ScreenTours.Constructor.DESIGN_COLUMN.page());
    }
}
