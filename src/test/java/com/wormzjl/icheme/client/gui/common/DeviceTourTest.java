package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.tutorial.guide.TourFile;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The fluid device screen's help tours (batch 2026-11-12-tutorial-system, P6, {@link DeviceTour}): every tab the screen
 * shows has a tour, and the Overview one for each door layout; every stop of every tour stands on its page, at every width
 * the screen takes (300 to 790 in steps of 7) and at the smallest and a tall window, on at least one device that shows the
 * page (as an editor or a reader, with each optional row present and absent), and its first stop, which says what the page
 * is for, on every such device: a frame place ({@link DeviceTour#frame}), the title plate, or a door row's widget or group
 * ({@link TourAnchors#find}) as the screen places the column.
 */
public class DeviceTourTest {
    private static final Measure M = Measure.fixed(6);
    private static final HeatControlColumnTest.Recording T = new HeatControlColumnTest.Recording();
    /** Image heights: the smallest window's (240 GUI px) and a tall one's. */
    private static final int[] HEIGHTS = {FluidGuiLayout.imageHeight(240), FluidGuiLayout.imageHeight(480)};

    /** A device as one page shows it: the tab, the tabs shown, whether Apply and Copy stand in the footer, and its door columns at an image width. */
    public record Sample(String name, String tab, DeviceTour.Layout layout, List<String> tabs, boolean apply, boolean copy, IntFunction<List<Column>> door) {
        public String page() {
            return DeviceTour.page(tab, layout);
        }
    }

    private static List<Column> device(List<Column.Row> rows, int width) {
        return List.of(Column.place(rows, 10, FluidGuiLayout.DOOR_TOP, FluidGuiLayout.side(width) - 10, M, Column.Metrics.COMPACT));
    }

    private static List<DeviceColumn.Meter> meters(String... keys) {
        var out = new ArrayList<DeviceColumn.Meter>();
        for (var key : keys) out.add(new DeviceColumn.Meter(key, "1.0", "bar", null));
        return out;
    }

    private static DeviceColumn.Phases phases() {
        return new DeviceColumn.Phases("volume", new double[]{0.4, 0.3, 0.3, 0}, false, "phases");
    }

    /** A device's input: its kind, editor or reader, switch, valve, opening, solids, level, junction, lead, phases, meters, drive, suction. */
    private static DeviceColumn.Input input(Kind kind, boolean edit, boolean switchable, DeviceColumn.Valve valve, DeviceColumn.Opening opening, boolean recoverable,
                                            DeviceColumn.Level level, String junction, List<Column.Row> lead, DeviceColumn.Phases phases, List<DeviceColumn.Meter> meters,
                                            DeviceColumn.Drive drive, DeviceColumn.Suction suction) {
        return new DeviceColumn.Input(kind, edit, switchable, true, "bar", "°C", "/h", valve, opening, recoverable, level, junction, lead, phases, meters, drive, null, suction);
    }

    private static DeviceColumn.Input plain(Kind kind, boolean edit, boolean switchable) {
        return input(kind, edit, switchable, DeviceColumn.Valve.NONE, null, false, null, null, List.of(), phases(), meters("temperature", "pressure", "throughput"), null, null);
    }

    private static Sample overview(String name, DeviceTour.Layout layout, List<String> tabs, boolean edit, boolean copy, DeviceColumn.Input in) {
        return overview(name, layout, tabs, edit, copy, in, null);
    }

    /** As above, with a heat side's controls ({@code heat}, null for none) under its readings, as its Overview places them. */
    private static Sample overview(String name, DeviceTour.Layout layout, List<String> tabs, boolean edit, boolean copy, DeviceColumn.Input in,
                                   HeatControlColumn.Input heat) {
        return overview(name, layout, tabs, edit, copy, in, heat, List.of());
    }

    /** As above, with {@code lead} rows before the device's (a driver's own groups, DriverDoor), as its Overview places them. */
    private static Sample overview(String name, DeviceTour.Layout layout, List<String> tabs, boolean edit, boolean copy, DeviceColumn.Input in,
                                   HeatControlColumn.Input heat, List<Column.Row> lead) {
        return new Sample(name, "overview", layout, tabs, edit, copy, w -> {
            var places = overview(layout, w, 254);
            List<Column.Row> rows = switch (layout) {
                case MOVER, PUMP_CURVE, PRIME_MOVER -> RotatingOverview.rows(in,
                        new FluidView(1, 0, 0, 0, "", null, 0, List.of()), PressureUnit.BAR, 3000, places.compact(), T);
                default -> DeviceColumn.rows(in, T);
            };
            if (!lead.isEmpty()) {
                var all = new ArrayList<Column.Row>(lead);
                all.addAll(rows);
                rows = all;
            }
            if (heat != null) rows = HeatControlColumn.overview(rows, heat, T);
            return places == null ? device(rows, w) : List.of(Column.place(VesselOverview.alignedUnits(rows),
                    places.readings().x(), places.readings().y(), places.readings().w(), M, Column.Metrics.COMPACT));
        });
    }

    private static ConverterDoor.Input converter(boolean edit, ConverterDoor.Mode mode, boolean rule) {
        var tank = new ConverterDoor.Tank(0.5, "50", "500 L");
        return new ConverterDoor.Input(edit, mode, "L/h", "1000", "500", "10", List.of("—", "—", "—", "—"), tank, rule ? "Water" : null, tank, rule ? "icheme:water" : null, false,
                List.of(), "0", "none");
    }

    /** Every page the screen shows, on the devices that show it. */
    public static List<Sample> samples() {
        var out = new ArrayList<Sample>();
        var overview = List.of("overview");
        for (boolean edit : new boolean[]{true, false}) {
            String who = edit ? "" : " reader";
            for (var mode : ConverterDoor.Mode.values()) {
                var rows = ConverterDoor.overview(converter(edit, mode, mode != ConverterDoor.Mode.OFF), meters("temperature"), T);
                out.add(new Sample("converter " + mode + who, "overview", DeviceTour.Layout.CONVERTER, overview,
                        edit, false, w -> device(rows, w)));
            }
            var tankMeters = new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR, new FluidView(1, 0, 0, 0,
                    "", null, 0, List.of()), List.of(), List.of(), false, null, true, List.of()), null,
                    DeviceMeters.PhaseRatioBasis.VOLUME, TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, true, T);
            var coolingTabs = List.of("overview", "datasheet");
            var exchangerTrim = new ExchangerOverview.Trim(Side.TUBE, edit, true,
                    .9, .18, null, null, null);
            var exchangerReadings = new ExchangerOverview.Readings(375.15, 419.95, 4.2, 630_000.0, 22_000.0, null, null);
            var exchangerRows = ExchangerOverview.rows(new ExchangerOverview.Input(exchangerReadings, exchangerReadings,
                    new ExchangerOverview.Stream(5.1, 410.15), exchangerTrim, TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE), T);
            var exchangerSide = new HeatControlColumn.Input(HeatControlColumnTest.heat("EXCHANGER", "TUBE", true, "bypass", 0.2, null, List.of()),
                    new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 330, 0, 0), edit, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS);
            var exchangerPane = HeatControlColumn.overview(exchangerRows, exchangerSide, T);
            out.add(new Sample("exchanger" + who, "overview", DeviceTour.Layout.EXCHANGER, List.of("overview", "datasheet"),
                    edit, false, w -> device(exchangerPane, w)));
            var natural = CoolingOverview.rows(EquipmentShape.Kind.NATURAL_DRAFT_COOLING_TOWER, tankMeters, null, null, null, T);
            out.add(new Sample("natural tower" + who, "overview", DeviceTour.Layout.NATURAL_TOWER, coolingTabs, false, false,
                    w -> device(natural, w)));
            var fanControls = new DeviceColumn.TowerControl(edit, "25.0", "°C");
            var fanRows = CoolingOverview.rows(EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER, tankMeters, null, fanControls, null, T);
            out.add(new Sample("induced tower" + who, "overview", DeviceTour.Layout.TOWER, coolingTabs, edit, false, w -> device(fanRows, w)));
            for (var c : HeatControlColumnTest.cases()) {
                if (c.in().canEdit() != edit) continue;
                if (c.in().heat().unit().equals("FIRED_HEATER")) {
                    var view = new FluidView(1, 0, 0, 0, "", null, 0, List.of()).withHeat(c.in().heat());
                    var furnace = new FurnaceOverview.Controls(edit, c.in().powerOn(), TemperatureUnit.CELSIUS);
                    var rows = FurnaceOverview.rows(view, furnace, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, 0, T);
                    out.add(new Sample(c.name() + who, "overview", DeviceTour.Layout.FURNACE, coolingTabs, edit, false,
                            w -> device(rows, w)));
                    continue;
                }
                if (c.in().heat().unit().equals("AIR_COOLER")) {
                    var view = new FluidView(1, 0, 0, 0, "", null, 0, List.of()).withHeat(c.in().heat());
                    var airMeters = new DeviceMeters(new DeviceMeters.Data(Kind.HEAT_SIDE, view, List.of(), List.of(), false,
                            c.in().applied(), false, List.of()), null, DeviceMeters.PhaseRatioBasis.VOLUME,
                            TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, true, T);
                    var air = new CoolingOverview.AirControls(edit, c.in().powerOn(), "°C");
                    var rows = CoolingOverview.rows(EquipmentShape.Kind.AIR_COOLER, airMeters, air, null, null, T);
                    out.add(new Sample(c.name() + who, "overview", DeviceTour.Layout.COOLER, coolingTabs, edit, false,
                            w -> device(rows, w)));
                    continue;
                }
                out.add(overview("heat " + c.name(), DeviceTour.Layout.HEAT, List.of("overview"), edit, false, input(Kind.HEAT_SIDE, edit, false, DeviceColumn.Valve.NONE, null, false,
                        null, null, HeatControlColumn.sideSelector(c.in(), T), phases(), meters("inlet_temperature", "inlet_pressure", "throughput"), null, null), c.in()));
            }
            // An exchanger side with its lines checked: Check lines stands under what acts, on the Overview.
            var lined = new HeatControlColumn.Input(HeatControlColumnTest.heat("EXCHANGER", "TUBE", true, "bypass", 0.2, new FluidView.Lines("CHECKED", 1, List.of()), List.of()),
                    new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 330, 0, 0), edit, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS);
            out.add(overview("lines" + who, DeviceTour.Layout.HEAT, List.of("overview"), edit, false, input(Kind.HEAT_SIDE, edit, false, DeviceColumn.Valve.NONE, null, false,
                    null, null, HeatControlColumn.sideSelector(lined, T), phases(), meters("inlet_temperature", "inlet_pressure", "throughput"), null, null), lined));
            var drive = new DeviceColumn.Drive("MOTOR 30 kW", "RUNNING · 2950 rpm", true, false);
            var suction = new DeviceColumn.Suction("6.0", "2.0", "0", "100", "—");
            var pumpTabs = List.of("overview", "performance", "datasheet");
            out.add(overview("pump curve" + who, DeviceTour.Layout.PUMP_CURVE, pumpTabs, edit, false, input(Kind.PUMP, edit, true, DeviceColumn.Valve.NONE, null, false,
                    null, null, List.of(), phases(), meters("suction_pressure", "throughput", "head"), drive, suction)));
            out.add(new Sample("performance" + who, "performance", DeviceTour.Layout.PUMP_CURVE, pumpTabs, false, false,
                    w -> List.of()));
            // A drum with a composition sensor (control system brief 12): its Analyser page, Apply for an editor.
            out.add(new Sample("analyser" + who, "analyser", DeviceTour.Layout.VESSEL, List.of("overview", "datasheet", "analyser"), edit, false,
                    w -> List.of()));
            out.add(overview("pump no driver" + who, DeviceTour.Layout.MOVER, List.of("overview", "datasheet"), edit, false, input(Kind.PUMP, edit, true, DeviceColumn.Valve.NONE, null, false,
                    null, null, List.of(), phases(), meters("suction_pressure", "throughput"), new DeviceColumn.Drive("NO DRIVER", null, false, false), suction)));
            // A steam turbine's and a gas turbine's own groups lead their Overview (DriverDoor, owner 2026-12-12 and 2026-12-21).
            var machineTexts = new HeatControlColumnTest.Recording("gui.icheme.");
            out.add(overview("prime mover" + who, DeviceTour.Layout.PRIME_MOVER, List.of("overview", "datasheet"), edit, false,
                    plain(Kind.TURBINE, edit, false), null, DriverDoor.rows(new DriverDoor.Input(DriverDoor.Kind.PRIME_MOVER, edit, true,
                            com.wormzjl.icheme.science.machine.ShaftTrain.Mode.SPEED, "30.0", "28.4", "bar", "28.4"), machineTexts)));
            out.add(overview("steam turbine" + who, DeviceTour.Layout.PRIME_MOVER, List.of("overview", "datasheet"), edit, false,
                    plain(Kind.TURBINE, edit, false), null, DriverDoor.rows(new DriverDoor.Input(DriverDoor.Kind.STEAM_TURBINE, edit, true,
                            com.wormzjl.icheme.science.machine.ShaftTrain.Mode.REGULATE_FLOW, null, null, null, null), machineTexts)));
            var kettle = new HeatControlColumn.Input(HeatControlColumnTest.heat("KETTLE", "TUBE", true, "bypass", 0.2, null, List.of()),
                    new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 393.15, 0, .25), edit, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS);
            out.add(overview("kettle" + who, DeviceTour.Layout.KETTLE, List.of("overview", "datasheet"), edit, false, input(Kind.HEAT_SIDE, edit, false, DeviceColumn.Valve.NONE, null, false,
                    null, null, HeatControlColumn.sideSelector(kettle, T), null, meters("temperature", "pressure", "throughput"), null, null), kettle));
            var condenser = new HeatControlColumn.Input(HeatControlColumnTest.heat("STILL", "WATER", true, "bypass", 0.2, null, List.of()),
                    new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 330, 0, .25), edit, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS);
            out.add(overview("still condenser" + who, DeviceTour.Layout.STILL_CONDENSER, List.of("overview", "datasheet"), edit, false, input(Kind.HEAT_SIDE, edit, false, DeviceColumn.Valve.NONE, null, false,
                    null, null, HeatControlColumn.sideSelector(condenser, T), null, meters("temperature", "pressure", "throughput"), null, null), condenser));
            out.add(overview("ejector" + who, DeviceTour.Layout.EJECTOR, List.of("overview", "datasheet"), edit, false,
                    plain(Kind.EJECTOR, edit, false)));
            out.add(overview("diverter" + who, DeviceTour.Layout.DIVERTER, overview, edit, false, plain(Kind.PIPE, edit, false)));
            for (var kind : List.of(Kind.PUMP, Kind.COMPRESSOR))
                for (boolean switchable : new boolean[]{true, false}) {
                    out.add(overview(kind + (switchable ? " built" : " in-line") + who, DeviceTour.Layout.MOVER, overview, edit, false, plain(kind, edit, switchable)));
                    out.add(overview(kind + " fixed" + who, DeviceTour.Layout.MOVER, overview, edit, false, plain(kind, edit, false).withFixedDuty("10 m³/h")));
                }
            for (var valve : List.of(DeviceColumn.Valve.MASS_FLOW, DeviceColumn.Valve.VOLUME_FLOW, DeviceColumn.Valve.PRESSURE, DeviceColumn.Valve.UNCONFIGURED))
                out.add(overview("valve " + valve + who, DeviceTour.Layout.VALVE, overview, edit, false, input(Kind.VALVE, edit, false, valve, new DeviceColumn.Opening(0.4, "Holding flow"),
                        false, null, null, List.of(), phases(), meters("temperature", "inlet_pressure", "throughput", "pressure_drop"), null, null)));
            for (boolean junction : new boolean[]{true, false}) {
                var tabs = junction ? List.of("overview", "connections") : overview;
                var pipe = input(Kind.PIPE, edit, false, DeviceColumn.Valve.NONE, null, false, null, junction ? "Junction · 3 connections" : null, List.of(), phases(),
                        meters("temperature", "pressure", "throughput", "velocity", "gradient"), null, null);
                out.add(overview("pipe" + (junction ? " junction" : "") + who, DeviceTour.Layout.PIPE, tabs, edit, false, pipe));
                if (junction) out.add(new Sample("pipe connections" + who, "connections", DeviceTour.Layout.PIPE, tabs, edit, false, w -> device(DeviceColumn.rows(pipe, T), w)));
            }
            var level = new DeviceColumn.Level(0.6, "300", "500");
            var tank = input(Kind.RESERVOIR, edit, false, DeviceColumn.Valve.NONE, null, false, level, null, List.of(), phases(), meters("temperature", "top_pressure", "mass"), null, null);
            var tankTabs = List.of("overview", "outlets", "datasheet");
            out.add(overview("tank" + who, DeviceTour.Layout.VESSEL, tankTabs, edit, true, tank));
            var desalterControls = DeviceColumn.desalterControls(new DeviceColumn.DesalterControls("1400", "0.45", "167", "5"), edit, "kPa", T);
            var desalter = VesselOverview.desalter(tankMeters, desalterControls, "0.45", List.of(), null, null, T);
            out.add(new Sample("desalter" + who, "overview", DeviceTour.Layout.DESALTER, overview, edit, false,
                    w -> device(desalter, w)));
            // A boiler unit's pane (steam generation batch, WP8), a fired drum and a kettle.
            for (var heater : List.of("FUEL", "PROCESS")) {
                var boiler = VesselOverview.alignedUnits(BoilerColumn.rows(BoilerColumnTest.page(heater, true, null), edit, BoilerColumnTest.UNITS, T));
                out.add(new Sample("boiler " + heater + who, "overview", DeviceTour.Layout.BOILER, overview, edit, false, w -> device(boiler, w)));
            }
            // An adsorber set (batch 2026-12-25-pressure-swing-adsorption, W3): its Overview and its Controls page, before and after its first cycle.
            var setTabs = List.of("overview", "purifier_controls", "datasheet");
            for (boolean reading : new boolean[]{true, false}) {
                var page = PurifierColumnTest.page(reading);
                var purifier = VesselOverview.alignedUnits(PurifierColumn.overview(PurifierColumnTest.input(page), edit, BoilerColumnTest.UNITS, T));
                String name = "purifier" + (reading ? "" : " waiting") + who;
                out.add(new Sample(name, "overview", DeviceTour.Layout.PURIFIER, setTabs, edit, false, w -> device(purifier, w)));
                var controls = PurifierColumn.controls(page, PurifierColumnTest.ASKED, edit, BoilerColumnTest.UNITS, T);
                out.add(new Sample(name + " controls", "purifier_controls", DeviceTour.Layout.PURIFIER, setTabs, edit, false, w -> {
                    var door = ReactorColumn.pages(w, 254).door();
                    return List.of(Column.place(controls, door.x(), door.y(), door.w() - ScrollView.BAR - 4, M, Column.Metrics.COMPACT));
                }));
            }
            // A trickle-bed reactor (batch 2026-12-11-catalyst-trickle-bed, W4.6): its Overview, Controls and Catalyst pages, for each
            // layout of distributors, before and after its first cycle.
            var reactorTabs = List.of("overview", "reactor_controls", "catalyst", "datasheet");
            for (var injects : ReactorColumnTest.LAYOUTS)
                for (boolean reading : new boolean[]{true, false}) {
                    var in = ReactorColumnTest.input(injects, ReactorColumnTest.page(injects, reading, 6, List.of()), null);
                    String name = "reactor " + injects.length + (reading ? "" : " waiting") + who;
                    var pane = VesselOverview.alignedUnits(ReactorColumn.overview(in, ReactorColumnTest.UNITS, T));
                    out.add(new Sample(name, "overview", DeviceTour.Layout.REACTOR, reactorTabs, edit, false, w -> {
                        var places = ReactorColumn.layout(w, 254);
                        return List.of(Column.place(pane, places.readings().x(), places.readings().y(), places.readings().w(), M, Column.Metrics.COMPACT));
                    }));
                    var controls = ReactorColumn.controls(in, edit, ReactorColumnTest.UNITS, T);
                    var catalyst = ReactorColumn.catalyst(in, edit, ReactorColumnTest.UNITS, T);
                    for (var page : List.of(Map.entry("reactor_controls", controls), Map.entry("catalyst", catalyst)))
                        out.add(new Sample(name + " " + page.getKey(), page.getKey(), DeviceTour.Layout.REACTOR, reactorTabs, edit, false, w -> {
                            var door = ReactorColumn.pages(w, 254).door();
                            return List.of(Column.place(page.getValue(), door.x(), door.y(), door.w() - ScrollView.BAR - 4, M, Column.Metrics.COMPACT));
                        }));
                }
            for (var tab : List.of("outlets", "datasheet"))
                out.add(new Sample("tank " + tab + who, tab, DeviceTour.Layout.VESSEL, tankTabs, edit, true, w -> List.of()));
            var generator = plain(Kind.GENERATOR, edit, true);
            var feedTabs = edit ? List.of("overview", "composition", "solids") : overview;
            out.add(new Sample("feed" + who, "overview", DeviceTour.Layout.GENERATOR, feedTabs, edit, false,
                    w -> device(BoundaryOverview.rows(generator, null, T), w)));
            if (edit) for (var tab : List.of("composition", "solids"))
                out.add(new Sample("feed " + tab, tab, DeviceTour.Layout.GENERATOR, feedTabs, true, false, w -> List.of()));
            out.add(overview("filter" + who, DeviceTour.Layout.FILTER, overview, edit, false, input(Kind.FILTER, edit, false, DeviceColumn.Valve.NONE, null, true, null, null, List.of(), phases(),
                    meters("throughput", "filter_load", "captured"), null, null)));
            var boundary = plain(Kind.VOID, edit, false);
            out.add(new Sample("void" + who, "overview", DeviceTour.Layout.BOUNDARY, overview, edit, false,
                    w -> device(BoundaryOverview.rows(boundary, null, T), w)));
            // A tank's valves (DeviceColumn.accessories) on its Overview, under its readings: either or both; a pipe's safety valve, the screen's one tab.
            var blanket = DeviceColumn.blanketValve(edit, "bar", "1.1", "1.0", T);
            for (var both : List.of(List.of(true, false), List.of(false, true), List.of(true, true))) {
                var relief = both.get(1) ? DeviceColumn.reliefValve(edit, "bar", "5.0", both.get(0) ? null : "1.0", "0", "kg/h", true, T) : List.<Column.Row>of();
                var rows = DeviceColumn.accessories(both.get(0) ? blanket : List.of(), relief);
                var pane = DeviceColumn.beforeWall(DeviceColumn.rows(tank, T), rows, T);
                out.add(new Sample("tank valves " + both + who, "overview", DeviceTour.Layout.VESSEL, tankTabs, edit, true, w -> device(pane, w)));
            }
            var psv = DeviceColumn.accessories(List.of(), DeviceColumn.reliefValve(edit, "bar", "5.0", "1.0", "0", "kg/h", false, T));
            out.add(new Sample("pipe safety valve" + who, "safety_valve", DeviceTour.Layout.PIPE, List.of("safety_valve"), edit, false, w -> device(psv, w)));
        }
        // The still's two layouts have their own gate (HelpCoverageTest): here only their names.
        return out;
    }

    /** Where {@code anchor} stands on {@code s}'s page at image width {@code w} and height {@code h}, or null. */
    public static Rect at(Sample s, String anchor, int w, int h) {
        var overview = panes(s, w, h).get(anchor);
        if (overview != null) return overview;
        var frame = DeviceTour.frame(w, h, s.tabs(), s.tab(), s.apply(), s.copy(), false);
        if (frame.containsKey(anchor)) return frame.get(anchor);
        if (anchor.equals("title")) return new Rect(6, 6, 40, 16);
        return TourAnchors.find(anchor, s.door().apply(w), k -> T.get(k));
    }

    public static Map<String, Rect> panes(Sample sample, int width, int height) {
        if (!List.of("overview", "safety_valve").contains(sample.tab())) return Map.of();
        var layout = overview(sample.layout(), width, height);
        return layout == null ? Map.of() : DeviceTour.overviewFrame(layout);
    }

    private static VesselOverview.Layout overview(DeviceTour.Layout layout, int width, int height) {
        return switch (layout) {
            case BOUNDARY, GENERATOR -> BoundaryOverview.layout(width, height);
            case COOLER, TOWER, NATURAL_TOWER -> CoolingOverview.layout(width, height);
            case FURNACE -> FurnaceOverview.layout(width, height);
            case EXCHANGER -> ExchangerOverview.layout(width, height);
            case MOVER, PUMP_CURVE, PRIME_MOVER -> RotatingOverview.layout(width, height);
            case REACTOR -> ReactorColumn.layout(width, height);
            case HEAT -> null;
            default -> VesselOverview.layout(width, height);
        };
    }

    @Test
    void everyTabAndEveryOverviewLayoutHasItsTour() throws Exception {
        var tours = TourFile.load();
        for (var tab : DeviceTour.TABS)
            for (var layout : DeviceTour.Layout.values()) assertNotNull(tours.get(DeviceTour.page(tab, layout)), tab + " on " + layout);
        // Every tab the screen builds is one DeviceTour knows.
        var source = Files.readString(Path.of("src/main/java/com/wormzjl/icheme/client/gui/screens/inventory/FluidDeviceScreen.java"));
        var matcher = Pattern.compile("tabs\\.add\\(\"([a-z_]+)\"\\)").matcher(source);
        int found = 0;
        while (matcher.find()) {
            found++;
            assertTrue(DeviceTour.TABS.contains(matcher.group(1)), matcher.group(1) + " is in DeviceTour.TABS");
        }
        assertTrue(found >= DeviceTour.TABS.size(), "the screen's tabs are read: " + found);
        // The tabs that open another screen are added from DeviceTour.DOORS, apart from the pages.
        assertTrue(source.contains("DeviceTour.DOORS"), "the screen adds its door tabs from DeviceTour.DOORS");
        for (var door : DeviceTour.DOORS) assertFalse(DeviceTour.TABS.contains(door), door + " is a door, not a page");
    }

    @Test
    void everyStopStandsOnItsPageAndTheFirstOnEveryDevice() {
        var tours = TourFile.load();
        var byPage = new HashMap<String, List<Sample>>();
        for (var s : samples()) byPage.computeIfAbsent(s.page(), k -> new ArrayList<>()).add(s);
        for (var tab : DeviceTour.TABS)
            for (var layout : DeviceTour.Layout.values()) {
                String page = DeviceTour.page(tab, layout);
                if (layout == DeviceTour.Layout.STILL || layout == DeviceTour.Layout.STILL_COLUMN) continue;
                assertTrue(byPage.containsKey(page), page + ": a device shows it");
            }
        for (var e : byPage.entrySet()) {
            var tour = tours.get(e.getKey());
            assertNotNull(tour, e.getKey());
            for (int w = 300; w <= 790; w += 7)
                for (int h : HEIGHTS) {
                    var found = new boolean[tour.stops().size()];
                    for (var s : e.getValue())
                        for (int i = 0; i < found.length; i++) {
                            var r = at(s, tour.stops().get(i).anchor(), w, h);
                            if (r != null) {
                                found[i] = true;
                                assertTrue(r.x() >= 0 && r.y() >= 0 && r.right() <= w && r.w() > 0 && r.h() > 0, w + " by " + h + ", " + s.name() + ": " + tour.stops().get(i).anchor() + " inside the screen: " + r);
                            } else if (i == 0) fail(w + " by " + h + ", " + s.name() + ": the first stop " + tour.stops().get(0).anchor() + " stands on every device");
                        }
                    for (int i = 0; i < found.length; i++) {
                        String anchor = tour.stops().get(i).anchor();
                        // the Readings key stands only where the page's own Overview is compact
                        var own = overview(e.getValue().getFirst().layout(), w, h);
                        if (anchor.equals("overview:readings") && own != null && !own.compact()) continue;
                        assertTrue(found[i], w + " by " + h + ", " + e.getKey() + ": " + anchor + " on some device");
                    }
                }
        }
    }

    @Test
    void aTallGroupStartsAtItsHeadingInCompactReadings() {
        var pane = VesselOverview.layout(304, 224).readings();
        var view = new ScrollView();
        view.layout(pane, pane.right() - ScrollView.BAR, pane.h() * 4);
        view.scrollTo(view.max());
        var group = new Rect(pane.x() + 2, pane.y() + 14, pane.w() - ScrollView.BAR - 4, pane.h() + 30);
        var lit = TourAnchors.reveal(view, group, true);
        assertEquals(14, view.offset());
        assertEquals(pane.y(), lit.y());
        assertEquals(pane.bottom(), lit.bottom());
    }

    @Test
    void copyAndApplyKeepSeparateHitAreasAtEveryDoorWidth() {
        for(int width=300;width<=790;width++){
            var frame=DeviceTour.frame(width,224,List.of("overview"),"overview",true,true,false);
            for(String neighbour:List.of("close","apply","units","glass")){
                assertFalse(frame.get("copy").overlaps(frame.get(neighbour)),width+": Copy overlaps "+neighbour);
            }
        }
    }

    @Test
    void boundaryReadingsKeepTheirUnitsBesideTheMeter() {
        var flow = new DeviceColumn.Meter("throughput", "23.7", "kmol/min", null);
        var settings = input(Kind.GENERATOR, true, true, DeviceColumn.Valve.NONE, null, false,
                null, null, List.of(), null, List.of(flow), null, null);
        var rows = BoundaryOverview.rows(settings, null, T);
        for (int width = 300; width <= 790; width += 7) {
            var pane = BoundaryOverview.layout(width, 224).readings();
            var column = Column.place(rows, pane.x(), pane.y(), pane.w() - ScrollView.BAR - 4, M, Column.Metrics.COMPACT);
            var meter = column.rows().stream().filter(row -> row.slots().containsKey("reading:throughput")).findFirst().orElseThrow();
            assertEquals("kmol/min", meter.texts().getLast(), "meter suffix at " + width);
        }
    }

    @Test
    void boundarySetpointsDoNotAlsoAppearAsReadingsForAnEditor() {
        var editor = BoundaryOverview.rows(plain(Kind.GENERATOR, true, true), null, T);
        var reader = BoundaryOverview.rows(plain(Kind.GENERATOR, false, true), null, T);
        var editColumn = device(editor, 464).getFirst();
        var readColumn = device(reader, 464).getFirst();
        for (String key : List.of("pressure", "temperature")) {
            assertTrue(editColumn.slots().containsKey(key));
            assertFalse(editColumn.slots().containsKey("reading:" + key));
            assertTrue(readColumn.slots().containsKey("reading:" + key));
        }
        assertTrue(editColumn.slots().containsKey("reading:throughput"));
    }

    /** A stop whose row the device lacks is skipped: a natural-draft tower has no target, a reader no entries. */
    @Test
    void aStopWhoseRowIsAbsentIsSkipped() {
        var natural = samples().stream().filter(s -> s.name().equals("natural tower reader")).findFirst().orElseThrow();
        assertNull(at(natural, "group:heat_group.control", 464, 238));
        assertNull(at(natural, "towerTemperature", 464, 238));
        assertNull(at(natural, "reading:tower_target", 464, 238));
        assertNotNull(at(natural, "status", 464, 238));
        Map<String, Rect> frame = DeviceTour.frame(464, 238, List.of("overview"), "overview", false, false, false);
        assertFalse(frame.containsKey("apply"), "a reader's footer has no Apply");
    }

    /**
     * The Recipe page at every width the screen takes: Load, New and the search inside the glass and apart, the search box
     * at least {@link DeviceTour#SEARCH_BOX} wide (its hint whole), the column heads above the first row, and a row's
     * name, amount entry, share and remove key apart, the share wide enough for "100.000".
     */
    @Test
    void theRecipePageKeepsItsSearchHintAndItsColumnsApart() {
        for (int width = 300; width <= 790; width += 7) {
            var r = DeviceTour.recipe(width);
            var glass = DeviceTour.pageWell(width, 224);
            int x = DeviceTour.tableX(width);
            for (var box : List.of(r.load(), r.create(), r.search())) assertTrue(box.inside(glass), "inside the glass at " + width + ": " + box);
            assertTrue(r.load().x() + r.load().w() < r.create().x(), "Load and New apart at " + width);
            assertTrue(r.search().y() > r.create().y() || r.search().x() > r.create().x() + r.create().w(), "the search after New at " + width);
            assertTrue(r.search().w() >= DeviceTour.SEARCH_BOX, "the search hint whole at " + width + ": " + r.search().w());
            assertTrue(r.header() >= r.search().y() + r.search().h() && r.top() >= r.header() + 12, "the heads under the keys at " + width);
            assertTrue(r.names(x) >= 60, "the names' column at " + width + ": " + r.names(x));
            assertTrue(r.amount() + 64 < r.share() && r.shareWidth() >= M.width("100.000"), "the share apart at " + width);
            assertTrue(r.remove() + 22 <= x + DeviceTour.tableWidth(width), "the remove key inside at " + width);
        }
        assertEquals(80, DeviceTour.recipe(464).search().y(), "beside the keys at the design width");
    }
}
