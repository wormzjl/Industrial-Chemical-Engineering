import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.CompositionPhase;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.client.gui.common.DenseLabel;
import com.wormzjl.icheme.client.gui.common.InformationDetail;
import com.wormzjl.icheme.client.gui.common.OperationColumn;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.VesselComposition;
import com.wormzjl.icheme.client.gui.common.VesselFigure;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.column.OperationView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.wormzjl.icheme.client.gui.common.VesselFigure.Flow.*;
import static com.wormzjl.icheme.client.gui.common.VesselFigure.Part.*;
import static com.wormzjl.icheme.client.gui.common.VesselFigure.Side.*;
import static com.wormzjl.icheme.science.fluid.network.VesselGeometry.Form.*;

/** Illustrative publications drawn through the shipped vessel Overview layout, figure, readings and composition. */
final class VesselOverviewRender {
    private static final String PREFIX = "vessel-overview-built-";
    private static final List<String> COMPONENTS = List.of("Methane", "Propane", "N-butane", "Water", "crude_pc02", "crude_pc04", "crude_pc06", "crude_pc11");
    private static final List<Double> WEIGHTS = List.of(.01604, .04410, .05812, .01802, .112, .189, .288, .52);

    private VesselOverviewRender() {}

    private record Sample(String title, String tag, VesselGeometry geometry, FluidView view, double shellHeight,
                          double bootCenter, double roofHeight, List<VesselFigure.Marker> markers,
                          List<VesselFigure.Band> bands, boolean accessories) {}

    static List<GuiPrototypes.Prototype> sheets() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (boolean compact : new boolean[]{false, true}) {
            String suffix = compact ? "-minimum" : "";
            out.add(sheet("drum-boot" + suffix, compact, (d, s) -> draw(d, drum(false, false), !compact, false, false)));
            out.add(sheet("drum-upright" + suffix, compact, (d, s) -> draw(d, drum(true, false), false, false, false)));
            out.add(sheet("floating-roof" + suffix, compact, (d, s) -> draw(d, floating(compact), false, false, false)));
            out.add(sheet("sphere" + suffix, compact, (d, s) -> draw(d, sphere(), false, false, true)));
        }
        out.add(new GuiPrototypes.Prototype(PREFIX + "drum-wide", 720, 320,
                (d, s) -> draw(d, drum(false, false), false, false, true), true));
        out.add(new GuiPrototypes.Prototype(PREFIX + "drum-upright-tall", 720, 540,
                (d, s) -> draw(d, drum(true, false), false, false, true), true));
        out.add(new GuiPrototypes.Prototype(PREFIX + "drum-streams", 720, 720,
                (d, s) -> draw(d, drum(false, false), false, false, true), true));
        out.add(new GuiPrototypes.Prototype(PREFIX + "dense-composition", 620, 160,
                (d, s) -> drawDenseComposition(d)));
        // The whole stream's Contents under the inventory's composition, and the heavy cut's row hovered (CONTENTS_DISPLAY_REVIEW.md).
        for (boolean compact : new boolean[]{false, true})
            out.add(sheet("drum-contents" + (compact ? "-minimum" : ""), compact, (d, s) -> drawContents(d, null)));
        out.add(sheet("drum-contents-hover", false, (d, s) -> drawContents(d, "crude_pc11")));
        out.add(sheet("drum-contents-hover-light-cut", false, (d, s) -> drawContents(d, "crude_pc02")));
        out.add(sheet("drum-contents-hover-minimum", true, (d, s) -> drawContents(d, "Water")));
        out.add(new GuiPrototypes.Prototype(PREFIX + "drum-contents-tall", 720, 720, (d, s) -> drawContents(d, null), true));
        out.add(sheet("drum-unsettled", false, (d, s) -> draw(d, drum(true, true), false, false, false)));
        // The desalter on the drum's Overview (owner, 2026-12-01): its set points apart from its readings, its streams named,
        // their Contents folded and opened.
        for (boolean compact : new boolean[]{false, true}) {
            String suffix = compact ? "-minimum" : "";
            out.add(sheet("desalter" + suffix, compact, (d, s) -> drawDesalter(d, "Running", false, java.util.Set.of(), false)));
            out.add(sheet("desalter-readings" + suffix, compact, (d, s) -> drawDesalter(d, "Running", false, java.util.Set.of(), true)));
            out.add(sheet("desalter-salt" + suffix, compact, (d, s) -> drawDesalter(d, "Running", false, java.util.Set.of("crude_in", "crude_out"), false)));
            // The Contents in two groups (batch 2026-12-07-contents-readings): the vessel's both, the sour wash water's and the brine's.
            out.add(sheet("desalter-water" + suffix, compact, (d, s) -> drawDesalter(d, "Running", false, java.util.Set.of("brine_out"), false)));
            out.add(sheet("desalter-sour" + suffix, compact, (d, s) -> drawDesalter(d, "Running", false, java.util.Set.of("wash_in"), false)));
            out.add(sheet("desalter-held" + suffix, compact, (d, s) -> drawDesalter(d, "Running", false, java.util.Set.of("inventory"), false)));
        }
        // A boiler unit's pane (steam generation batch, WP8): a fuel fired drum for an editor, the same with a controller's
        // holds, a reader's, and a kettle in steam service (no firing limit, firing or metal temperature).
        for (boolean compact : new boolean[]{false, true}) {
            String suffix = compact ? "-minimum" : "";
            out.add(sheet("boiler-fired" + suffix, compact, (d, s) -> drawBoiler(d, "FUEL", false, true, "device_group.boiler_controls", false)));
            out.add(sheet("boiler-fired-scale" + suffix, compact, (d, s) -> drawBoiler(d, "FUEL", false, true, "device_group.boiler_scale", true)));
            out.add(sheet("boiler-held" + suffix, compact, (d, s) -> drawBoiler(d, "FUEL", true, true, "device_group.boiler_controls", false)));
            out.add(sheet("boiler-reader" + suffix, compact, (d, s) -> drawBoiler(d, "ELECTRIC", false, false, "device_group.boiler_controls", false)));
            out.add(sheet("boiler-kettle" + suffix, compact, (d, s) -> drawBoiler(d, "PROCESS", false, true, "device_group.boiler_controls", false)));
            // A shell boiler for each heater (after WP4): the solid's Fuel group (24 coal, 24 MJ each), the fuel's flow and the
            // electric store, each scrolled to its group.
            out.add(sheet("boiler-solid" + suffix, compact, (d, s) -> drawBoiler(d, "SOLID", false, true, "still_group.fuel", true)));
            out.add(sheet("boiler-fuel" + suffix, compact, (d, s) -> drawBoiler(d, "FUEL", false, true, "device_group.boiler_flows", true)));
            out.add(sheet("boiler-electric" + suffix, compact, (d, s) -> drawBoiler(d, "ELECTRIC", false, true, "device_group.boiler_flows", true)));
        }
        out.add(new GuiPrototypes.Prototype(PREFIX + "boiler-fired-tall", 720, 900,
                (d, s) -> drawBoiler(d, "FUEL", true, true, "device_group.boiler_controls", false), true));
        out.add(new GuiPrototypes.Prototype(PREFIX + "boiler-solid-tall", 720, 900,
                (d, s) -> drawBoiler(d, "SOLID", false, true, "device_group.boiler_controls", false), true));
        out.add(new GuiPrototypes.Prototype(PREFIX + "boiler-electric-tall", 720, 900,
                (d, s) -> drawBoiler(d, "ELECTRIC", false, true, "device_group.boiler_controls", false), true));
        out.add(new GuiPrototypes.Prototype(PREFIX + "desalter-water-tall", 720, 900,
                (d, s) -> drawDesalter(d, "Running", false, java.util.Set.of("inventory", "wash_in", "brine_out"), false), true));
        out.add(new GuiPrototypes.Prototype(PREFIX + "desalter-tall", 720, 720,
                (d, s) -> drawDesalter(d, "Running", false, java.util.Set.of("crude_in", "crude_out"), false), true));
        out.add(sheet("drum-accessories-minimum", true, (d, s) -> draw(d, drum(false, false), false, true, false)));
        return out;
    }

    private static GuiPrototypes.Prototype sheet(String name, boolean compact,
                                                 java.util.function.BiConsumer<GuiPrototypes.Door, Skin> draw) {
        return new GuiPrototypes.Prototype(PREFIX + name, compact ? 304 : 464, compact ? 224 : 254, draw, true);
    }

    private static Sample drum(boolean upright, boolean mixed) {
        return drum(upright, mixed, false);
    }

    /** The drum; with {@code residue} its oil holds a residue cut too (crude_pc11, above 650 °C), the Contents sheets' heavy cut. */
    private static Sample drum(boolean upright, boolean mixed, boolean residue) {
        var g = upright ? VesselGeometry.round(VERTICAL_DRUM, 2.4, 4.8, 0, 0)
                : VesselGeometry.round(HORIZONTAL_DRUM, 2.4, 5.6, .84, .58).withDemister(true);
        double mixFrom = upright ? g.volumeAt(.72) : 0;
        double water = mixed ? mixFrom + 1.43 : upright ? mixFrom : g.volumeAt(-.18);
        double liquid = g.volumeAt(upright ? 2.8 : 1.05);
        var markers = new ArrayList<VesselFigure.Marker>();
        markers.add(marker("vapour", NOZZLE, upright ? .5 : .79, 1, TOP, OUT, "Vapor out"));
        markers.add(marker("feed", NOZZLE, upright ? .02 : .07, .58, LEFT, IN, "Feed"));
        markers.add(marker("product", NOZZLE, .91, upright ? .23 : 0, upright ? RIGHT : BOTTOM, OUT, "Liquid out"));
        if (!upright) markers.add(marker("water", NOZZLE, .62, -g.bootDepth() / g.height(), BOTTOM, OUT, "Aqueous drain"));
        markers.add(marker("pressure", INSTRUMENT, upright ? .12 : .2, .88, LEFT, IDLE, "PT"));
        markers.add(marker("body_level", INSTRUMENT, upright ? .91 : .27, .12, LEFT, IDLE, "LT"));
        if (!upright) markers.add(marker("level_boot", INSTRUMENT, .57, -.19, LEFT, IDLE, "LT-B"));
        markers.add(marker("blanket", ACCESSORY, upright ? .26 : .34, .94, TOP, IDLE, "GB"));
        markers.add(marker("relief", ACCESSORY, upright ? .71 : .60, .99, TOP, IDLE, "PSV"));
        var bands = mixed ? List.of(new VesselFigure.Band("settling", mixFrom, 2.10, 1.43,
                List.of("Unsettled liquids", "3.53 m³", "Organic 2.10 m³", "Aqueous 1.43 m³"))) : List.<VesselFigure.Band>of();
        double[][] moles = {{0, 660, 91, 112, 5758, 16800, 5920, residue ? 1400 : 0}, {0, 0, 0, 4382, 0, 0, 0, 0},
                {1320, 2380, 50, 0, 0, 0, 0, 0}};
        return new Sample("Drum", upright ? "V-102" : "V-101", g,
                view(g, liquid - water, water, g.capacity() - liquid, moles, 321.15, 250_000, 258_700, .12, false),
                g.height(), .62, Double.NaN, markers, bands, true);
    }

    private static Sample floating(boolean landed) {
        var g = VesselGeometry.round(CYLINDER, 10, 6, 0, 0);
        double level = landed ? .90 : 4.20;
        double water = g.volumeAt(.24);
        var markers = List.of(
                marker("front", NOZZLE, .5, .07, FRONT, IN, "Front"),
                marker("rear", NOZZLE, .5, .07, REAR, OUT, "Rear"),
                marker("overflow", NOZZLE, .5, 1, FRONT, UNATTACHED, "Overflow"),
                marker("lt", INSTRUMENT, .2, .18, LEFT, IDLE, "LT"),
                new VesselFigure.Marker("level_gauge", INSTRUMENT, new VesselFigure.Position(.63, .05), RIGHT, IDLE,
                        "LG", List.of("Sight gauge"), new VesselFigure.Position(.63, 1.05)));
        double oilShare = (level - .24) / (4.20 - .24);
        double[][] moles = {{0, 0, 0, 0, 0, 800_000 * oilShare, 560_000 * oilShare, 0}, {0, 0, 0, 1_045_000, 0, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0, 0}};
        return new Sample("Floating-roof tank", "TK-101", g,
                view(g, g.volumeAt(level) - water, water, 0, moles, 294.15, 101_325, landed ? 109_200 : 135_000, .09, true),
                7, .5, Math.max(level, 1.8), markers, List.of(), false);
    }

    private static Sample sphere() {
        var g = VesselGeometry.round(SPHERE, 6, 0, 0, 0);
        double liquid = g.volumeAt(2.75);
        var markers = List.of(
                marker("vapour", NOZZLE, .50, 1, TOP, IDLE, "Vapor out"),
                marker("liquid", NOZZLE, .50, -.06, FRONT, OUT, "Liquid out"),
                marker("pressure", INSTRUMENT, .13, .98, TOP, IDLE, "PT"),
                marker("level", INSTRUMENT, .87, .98, TOP, IDLE, "LT"));
        double[][] moles = {{0, 328_000, 177_000, 0, 0, 0, 0, 0}, {0, 0, 0, 0, 0, 0, 0, 0},
                {0, 15_200, 2_700, 0, 0, 0, 0, 0}};
        return new Sample("Storage sphere", "TK-102", g,
                view(g, liquid, 0, g.capacity() - liquid, moles, 297.15, 620_000, 634_200, .07, false),
                6, .5, Double.NaN, markers, List.of(), false);
    }

    private static VesselFigure.Marker marker(String key, VesselFigure.Part part, double u, double v,
                                               VesselFigure.Side side, VesselFigure.Flow flow, String title) {
        return new VesselFigure.Marker(key, part, new VesselFigure.Position(u, v), side, flow, title, List.of(title));
    }

    private static FluidView view(VesselGeometry g, double oil, double water, double gas, double[][] moles,
                                  double temperature, double pressure, double basePressure, double used, boolean open) {
        double mass = 0;
        for (var phase : moles) for (int i = 0; i < phase.length; i++) mass += phase[i] * WEIGHTS.get(i);
        var state = new FluidView.State(pressure, temperature, oil + water + gas, mass,
                new double[]{oil, water, gas}, moles, SolidInventory.EMPTY, g.capacity());
        var carried = switch (g.form()) {
            case HORIZONTAL_DRUM, VERTICAL_DRUM -> new FluidView.CarryOver(.012, 0.0, .006);
            default -> null;
        };
        return new FluidView(1, 0, 0, 0, "Operating", state, 0, List.of())
                .withTank(new FluidView.Tank(g.height(), open, 0, 0, g.capacity(), pressure, basePressure, g, carried))
                .withIntegrity(new FluidView.Integrity(used, .08, "uniform", 10_800.0, "carbon_steel"), null);
    }

    /** The boot drum of the medium crude with its Contents, as {@link #draw} lays it out; {@code hover} a hovered row's component. */
    private static void drawContents(GuiPrototypes.Door d, String hover) {
        var engine = ENGINE;
        draw(d, engine.sample(), false, false, false, false);
        drawComposition(d, engine.sample(), VesselOverview.layout(d.w, d.h), false, false, engine.inventory(), hover, engine.nozzles(), engine.rows());
    }

    private static void draw(GuiPrototypes.Door d, Sample s, boolean feed, boolean showReadings, boolean mass) {
        draw(d, s, feed, showReadings, mass, true);
    }

    private static void draw(GuiPrototypes.Door d, Sample s, boolean feed, boolean showReadings, boolean mass, boolean composition) {
        d.title(s.title());
        d.name(s.tag(), false);
        d.tabs(0, "Overview", "Datasheet");
        d.status("Operating", Palette.MUTED);
        String basis = mass ? "Mass" : "Mole";
        if (s.accessories()) d.footer(2, "Close", "Apply", basis, "°C", "kPa", "/min");
        else d.footer(1, "Close", basis, "°C", "kPa", "/min");
        var places = VesselOverview.layout(d.w, d.h);
        if (places.compact()) {
            EquipmentOverviewPrototypes.tab(d, places.vesselTab(), GuiPrototypes.TEXTS.get("overview.vessel"), !showReadings);
            EquipmentOverviewPrototypes.tab(d, places.readingsTab(), GuiPrototypes.TEXTS.get("device_group.readings"), showReadings);
        }
        if (!places.compact() || showReadings) drawReadings(d, s, places.readings(), mass, showReadings);
        if (!showReadings) {
            var g = s.geometry();
            var v = s.view().state().phaseVolumes();
            var t = GuiPrototypes.TEXTS;
            var contents = new VesselFigure.Contents(true, v[2] > 0, false, v[0], v[1], 0, s.bands(), s.roofHeight());
            String level = t.get("overview.fill_height", metres(g.heightAt(v[0] + v[1])));
            String split = v[0] > 0 && v[1] > 0 && s.bands().isEmpty()
                    ? t.get("overview.interface_height", metres(g.heightAt(v[1]))) : "";
            var words = new VesselFigure.Texts(t.get("overview.inventory"), t.get("overview.vapour"), t.get("overview.organic"),
                    t.get("overview.aqueous"), t.get("phase.dense"), t.get("overview.unsettled"), t.get("overview.empty"),
                    t.get("overview.waiting"), level, split, t.get("overview.bottom_datum"));
            var figure = new VesselFigure.Input(g, contents, s.markers(), words, s.shellHeight(), s.bootCenter());
            VesselFigure.draw(d.c, VesselFigure.layout(d.well(places.figure()), figure, d.m),
                    feed ? new VesselFigure.Target(NOZZLE, "feed") : null);
        }
        if (composition) drawComposition(d, s, places, feed, mass);
    }

    /**
     * The desalter (3.5 m by 16 m, its crude 120 °C at 14.2 bar) on the drum's Overview, the running state of DesalterPrototypes:
     * 167 kg/s of the medium crude with 5 % wash water, 150.0 mg/kg of salt in and 14.9 out (90.1 % removed), the brine's
     * 2700 mg/kg; its four streams by their names, those in {@code open} with their Contents open.
     */
    static void drawDesalter(GuiPrototypes.Door d, String status, boolean warn, java.util.Set<String> open, boolean showReadings) {
        var t = GuiPrototypes.TEXTS;
        var g = VesselGeometry.round(HORIZONTAL_DRUM, 3.5, 16, 0, 0);
        double water = g.volumeAt(.455), oil = g.capacity() - water;
        double oilKg = 850 * oil;
        double[][] moles = {{0, 0, 0, 0, 0, .4 * oilKg / .189, .4 * oilKg / .288, .2 * oilKg / .52}, {0, 0, 0, 998 * water / .018, 0, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0, 0}};
        var markers = List.of(
                marker("crude_in", NOZZLE, .98, .40, RIGHT, IN, t.get("overview.desalter.crude_in.short")),
                marker("wash_in", NOZZLE, .90, .40, FRONT, IN, t.get("overview.desalter.wash_in.short")),
                marker("crude_out", NOZZLE, .50, 1, TOP, OUT, t.get("overview.desalter.crude_out.short")),
                marker("brine_out", NOZZLE, .02, .06, LEFT, OUT, t.get("overview.desalter.brine_out.short")),
                marker("pressure", INSTRUMENT, .30, .95, TOP, IDLE, "PT"),
                marker("level", INSTRUMENT, .70, .13, RIGHT, IDLE, "LT"),
                marker("relief", ACCESSORY, .64, 1, TOP, IDLE, "PSV"));
        var desalterView = view(g, oil, water, 0, moles, 393.15, 1_420_000, 1_440_000, .05, false);
        desalterView = desalterView.withTank(new FluidView.Tank(g.height(), false, 0, 0, g.capacity(), 1_420_000.0, 1_440_000.0, g,
                new FluidView.CarryOver(.002, .0001, null)));
        var s = new Sample("Desalter", "D-101", g, desalterView,
                g.height(), .5, Double.NaN, markers, List.of(), true);
        d.title(s.title());
        d.name(s.tag(), false);
        d.tabs(0, "Overview", "Datasheet");
        d.status(status, warn ? Palette.WARN : Palette.ACCENT);
        d.footer(2, "Close", "Apply", "Mole", "°C", "bar", "/s");
        var places = VesselOverview.layout(d.w, d.h);
        if (places.compact()) {
            EquipmentOverviewPrototypes.tab(d, places.vesselTab(), t.get("overview.vessel"), !showReadings);
            EquipmentOverviewPrototypes.tab(d, places.readingsTab(), t.get("device_group.readings"), showReadings);
        }
        if (!places.compact() || showReadings) {
            var data = new DeviceMeters.Data(TopologyCompiler.Kind.RESERVOIR, s.view(), COMPONENTS, WEIGHTS, false, null, false, List.of());
            var meters = new DeviceMeters(data, null, DeviceMeters.PhaseRatioBasis.VOLUME, com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit.CELSIUS,
                    com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit.BAR, com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit.PER_SECOND, false, t);
            // -Dheld=true (control system brief 17): a controller holds the pressure at the saved 14.21 bar and the wash ratio at 4.5 %.
            var controls = DeviceColumn.desalterControls(Boolean.getBoolean("held") ? new DeviceColumn.DesalterControls("14.21", "0.455", "167", "5", "14.21", null, null, "4.5")
                    : new DeviceColumn.DesalterControls("14.21", "0.455", "167", "5"), true, "bar", t);
            var relief = VesselOverview.accessories(true, null, 1_600_000.0, new FluidView.Relief(0, false),
                    com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit.BAR, com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit.PER_SECOND, t);
            var rows = VesselOverview.desalter(meters, controls, "0.452", relief, new DeviceColumn.Power("22.9", "1145"),
                    new DeviceColumn.Wall("95.0", "0.08", "620.0", "Uniform corrosion", "Carbon steel"), t);
            drawColumn(d, rows, places.readings(), Map.of("desalter_pressure", "14.21", "interface_height", "0.455", "feed_rate", "167",
                    "wash_ratio", "5", "relief", "16.00"), "device_group.readings", showReadings);
        }
        if (!showReadings) drawFigure(d, s, places.figure(), null);
        // The composition: the inventory, then each stream by its name, its Contents folded unless opened.
        var outer = places.composition();
        var glass = d.well(outer);
        boolean compact = places.compact();
        String title = t.get("overview.composition");
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        var bounds = new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 21);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var units = new OperationColumn.Units(com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit.CELSIUS,
                com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit.BAR, com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit.PER_SECOND, false);
        var catalog = MaterialCatalog.bundled();
        var order = OperationReadouts.componentOrder(catalog);
        java.util.function.Function<String, String> names = id -> catalog.name(id).english().replace(" (estimated)", "");
        java.util.function.BiFunction<String, Object[], String> tr = (key, args) -> t.get(key, args);
        var cards = new ArrayList<CompositionCard<String, CompositionPhase>>();
        // The contents in both groups (batch 2026-12-07-contents-readings): the oil's, and the free water's washed salt with a
        // little caustic.
        var held = new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 6.0, null, 2.4, null, null, 14.9, 7.6, 2700.0, 0.0, 0.0, 5.0, true);
        cards.add(OperationReadouts.vesselCard("inventory", t.get("overview.inventory"), true,
                VesselComposition.inventory(s.view().state(), COMPONENTS, WEIGHTS), null, units, GuiPrototypes.DIALOG, names, order, compact)
                .withContents(com.wormzjl.icheme.client.gui.common.ContentsTable.table(held, tr), id -> null, open.contains("inventory")));
        record Stream(String key, double[][] rows, FluidView.Contents contents) {}
        double crude = 167, wash = .05 * 167;
        double[] cut = {0, 0, 0, 0, 0, .4 * crude / .189, .4 * crude / .288, .2 * crude / .52};
        var streams = List.of(
                new Stream("crude_in", new double[][]{cut, {0, 0, 0, .002 * crude / .018, 0, 0, 0, 0}, new double[8]},
                        new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 6.0, null, 25.0, null, null, 150.0, null, null, null, null, null, true)),
                // The wash water is the column's sour water, as refiners reuse it: hydrogen chloride 973 mg/kg, pH 1.57.
                new Stream("wash_in", new double[][]{new double[8], {0, 0, 0, wash / .018, 0, 0, 0, 0}, new double[8]},
                        new FluidView.Contents(null, null, null, null, null, null, null, null, null, null, 1.57, 0.0, 973.0, 12.0, 0.0, true)),
                new Stream("crude_out", new double[][]{cut, {0, 0, 0, .002 * crude / .018, 0, 0, 0, 0}, new double[8]},
                        new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 6.0, null, 2.4, null, null, 14.9, null, null, null, null, null, true)),
                // The brine with a little oil: the oil's rows from the oil it carries, the free water's washed salt.
                new Stream("brine_out", new double[][]{new double[8], {0, 0, 0, wash / .018, 0, 0, 0, 0}, new double[8]},
                        new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 6.0, null, 2.4, null, null, 14.9, 6.9, 2700.0, 0.0, 0.0, 0.0, true)));
        for (var stream : streams) {
            var sample = VesselComposition.stream(stream.rows(), 393.15, 1_420_000.0, COMPONENTS, WEIGHTS);
            cards.add(OperationReadouts.vesselCard(stream.key(), t.get("overview.desalter." + stream.key()), false, sample, null,
                    units, GuiPrototypes.DIALOG, names, order, compact)
                    .withContents(com.wormzjl.icheme.client.gui.common.ContentsTable.table(stream.contents(), tr), id -> null, open.contains(stream.key())));
        }
        var reading = CompositionCard.layout(cards, table.w(), d.m, compact || CompositionCard.compactFor(table.w()));
        var scroll = scroll(d, bounds, reading.height());
        if (!open.isEmpty() && !d.end) scroll.scrollTo(reading.headerOffset(open.stream().sorted().findFirst().orElseThrow(), table.h()));
        // Scrolled to its end, one open card shows its Contents' last rows: the glass stops where the next card begins.
        var cardOrder = List.of("inventory", "crude_in", "wash_in", "crude_out", "brine_out");
        if (d.end && open.size() == 1) {
            int next = cardOrder.indexOf(open.iterator().next()) + 1;
            if (next > 0 && next < cardOrder.size()) scroll.scrollTo(Math.max(0, reading.headerOffset(cardOrder.get(next), 0) - table.h()));
        }
        d.c.clip(bounds);
        reading.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
        int y = outer.y() + 6, left = outer.x() + 7, right = outer.right() - 7;
        EquipmentOverviewPrototypes.tab(d, new Rect(left, y, 18, 16), "‹", false);
        EquipmentOverviewPrototypes.tab(d, new Rect(right - 18, y, 18, 16), "›", false);
    }

    /** The vessel's drawing in {@code area}, {@code target} selected. */
    private static void drawFigure(GuiPrototypes.Door d, Sample s, Rect area, VesselFigure.Target target) {
        var g = s.geometry();
        var v = s.view().state().phaseVolumes();
        var t = GuiPrototypes.TEXTS;
        var contents = new VesselFigure.Contents(true, v[2] > 0, false, v[0], v[1], 0, s.bands(), s.roofHeight());
        String level = t.get("overview.fill_height", metres(g.heightAt(v[0] + v[1])));
        String split = v[0] > 0 && v[1] > 0 && s.bands().isEmpty()
                ? t.get("overview.interface_height", metres(g.heightAt(v[1]))) : "";
        var words = new VesselFigure.Texts(t.get("overview.inventory"), t.get("overview.vapour"), t.get("overview.organic"),
                t.get("overview.aqueous"), t.get("phase.dense"), t.get("overview.unsettled"), t.get("overview.empty"),
                t.get("overview.waiting"), level, split, t.get("overview.bottom_datum"));
        var figure = new VesselFigure.Input(g, contents, s.markers(), words, s.shellHeight(), s.bootCenter());
        VesselFigure.draw(d.c, VesselFigure.layout(d.well(area), figure, d.m), target);
    }

    /**
     * A boiler unit's Overview (WP8): a 5 t/h drum, 2.4 m by 6 m (its shell boiler's flat cylinder with its internals, batch
     * 2026-12-09-boiler-revision D3: the level 0.83 D over the tubes' band), delivery 10 bar, drum set 10.2 bar, at its rated steam
     * (1.389 kg/s, feed 1.442, blowdown 0.053), its water at 2980 mg/kg against a 3000 mg/kg target, 4.2 kg of scale on
     * 60 m². {@code heater} by name; {@code held}: a controller holds the drum set at 10.1 bar and the target at 2500 mg/kg;
     * {@code canEdit}: entries, else meters; the column scrolled to {@code focus} where {@code scroll}.
     */
    static void drawBoiler(GuiPrototypes.Door d, String heater, boolean held, boolean canEdit, String focus, boolean scroll) {
        var t = GuiPrototypes.TEXTS;
        var g = com.wormzjl.icheme.science.equipment.EquipmentShape.shellBoilerDrum(2.4, 6);
        double water = com.wormzjl.icheme.science.fluid.network.BoilerLaws.level(g), vapour = g.capacity() - water, levelSet = g.heightAt(water);
        double[][] moles = {new double[8], {0, 0, 0, 887 * water / .018, 0, 0, 0, 0}, {0, 0, 0, 5.15 * vapour / .018, 0, 0, 0, 0}};
        var markers = List.of(
                marker("steam", NOZZLE, .50, 1, TOP, OUT, "Steam"),
                marker("feed", NOZZLE, .05, .45, LEFT, IN, "Feed water"),
                marker("blowdown", NOZZLE, .90, 0, BOTTOM, OUT, "Blowdown"),
                marker("pressure", INSTRUMENT, .30, .95, TOP, IDLE, "PT"),
                marker("level", INSTRUMENT, .70, .45, RIGHT, IDLE, "LT"));
        var drumView = view(g, 0, water, vapour, moles, 453.4, 1_017_000, 1_030_000, .02, false);
        var s = new Sample("Boiler", "B-101", g, drumView, g.height(), .5, Double.NaN, markers, List.of(), true);
        boolean fired = !heater.equals("PROCESS") && !heater.equals("COLUMN");
        var page = new FluidView.Boiler(heater, 1_000_000, 1_020_000, 1_122_000, 3000e-6, 1, g.height(), levelSet,
                1_017_000.0, 453.4, levelSet, 1.389, 1.442, .053, fired ? 3.26e6 : null, 2980e-6, 12e-6, fired ? 553.0 : null,
                4.2, 4.2 / 60, com.wormzjl.icheme.science.fluid.network.BoilerLaws.resistance(4.2, 60), List.of(),
                held ? new FluidView.BoilerHeld(1_010_000.0, 2500e-6, null) : null, new FluidView.BoilerInventory(moles[1], moles[2]),
                switch (heater) {
                    // 24 coal at 24 MJ, 12 MJ left in the burning one; methane at 50 MJ/kg over the burner's 0.85; a 1.8 GJ store.
                    case "SOLID" -> new FluidView.BoilerSupply("minecraft:coal", 24, 24 * 24e6, 12e6, null, null);
                    case "FUEL" -> new FluidView.BoilerSupply("", 0, 0, 0, 3.26e6 / .85 / 50e6, null);
                    case "ELECTRIC" -> new FluidView.BoilerSupply("", 0, 0, 0, null, 1.8e9);
                    default -> null;
                });
        d.title(s.title());
        d.name(s.tag(), false);
        d.tabs(0, "Overview", "Datasheet");
        d.status("Running", Palette.ACCENT);
        if (canEdit) d.footer(2, "Close", "Apply", "Mole", "°C", "bar", "/h");
        else d.footer(1, "Close", "Mole", "°C", "bar", "/h");
        var places = VesselOverview.layout(d.w, d.h);
        boolean showReadings = places.compact();
        if (places.compact()) {
            EquipmentOverviewPrototypes.tab(d, places.vesselTab(), t.get("overview.vessel"), false);
            EquipmentOverviewPrototypes.tab(d, places.readingsTab(), t.get("device_group.readings"), true);
        }
        var units = new com.wormzjl.icheme.client.gui.common.BoilerColumn.Units() {
            public String pressure(double pascals) { return com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit.BAR.number(pascals); }
            public String pressureSymbol() { return "bar"; }
            public String temperature(double kelvin) { return DeviceMeters.value(kelvin - 273.15); }
            public String temperatureSymbol() { return "°C"; }
            public String number(double value) { return DeviceMeters.value(value); }
            public String flow(double kgPerSecond) { return DeviceMeters.value(3600 * kgPerSecond); }
            public String flowSymbol() { return "kg/h"; }
            public String itemName(String id) { return id.equals("minecraft:coal") ? "Coal" : id; }
        };
        var rows = new ArrayList<Column.Row>(com.wormzjl.icheme.client.gui.common.BoilerColumn.rows(page, canEdit, units, t));
        rows.addAll(VesselOverview.accessories(canEdit, null, 1_150_000.0, new FluidView.Relief(0, false),
                com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit.BAR, com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit.PER_SECOND, t));
        rows.add(DeviceColumn.integrity(new DeviceColumn.Wall("98.0", "0.05", "620.0", "Uniform corrosion", "Carbon steel"), t));
        drawColumn(d, com.wormzjl.icheme.client.gui.common.BoilerColumn.aligned(rows), places.readings(), Map.of("boiler_delivery", "10.00", "boiler_set", "10.20", "boiler_tds", "3000",
                "boiler_limit", "100", "relief", "11.50"), focus, scroll);
        // The game's path: the figure and the inventory card read the page's drum contents (FluidView.Boiler.drumState).
        var drum = page.drumState(g, WEIGHTS);
        // The sample's state holds the same phase volumes as the page's drumState (the water at the level, the steam above).
        // A kettle in steam service (heater PROCESS) keeps its kettle drawing (ProcessOverviewData: the pool's heat record),
        // its shell nozzles named for a boiler, its pool filled from the drum's contents.
        boolean kettle = heater.equals("PROCESS");
        if (!showReadings && kettle) drawKettle(d, page, drum, g, places.figure());
        else if (!showReadings) drawFigure(d, s, places.figure(), null);
        drawBoilerComposition(d, drum, page, places.composition(), places.compact(), kettle);
    }

    /**
     * The composition glass every vessel Overview draws (the game's ‹ › keys step through its sources): the drum's
     * inventory (from the page's drum contents, as the game reads it), the steam out (1.389 kg/s), the feed water in (1.442 kg/s, 105 °C) and the blowdown out (0.053 kg/s).
     */
    /**
     * A steam kettle's shell drawing as {@code ProcessOverviewData} builds it: the shell's feed water in, steam and blowdown out
     * (captions Water, Steam, Drain), the tubes on their own page; the pool's fill the level over the level height.
     */
    private static void drawKettle(GuiPrototypes.Door d, FluidView.Boiler page, FluidView.State drum, VesselGeometry g, Rect area) {
        var t = GuiPrototypes.TEXTS;
        var ports = List.of(
                new com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure.Port("feed", t.get("overview.process.water"), "Feedwater", true, true, t.get("flowing")),
                new com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure.Port("steam", t.get("overview.process.steam"), "Steam", false, true, t.get("flowing")),
                new com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure.Port("blowdown", t.get("overview.process.drain"), "Blowdown", false, true, t.get("flowing")));
        double share = page.level() / g.height();
        String label = t.get("overview.kettle_pool"), fill = DeviceMeters.value(100 * share) + "%";
        var v = drum.phaseVolumes();
        var pool = new com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure.Tank(label, share, fill, List.of(label, t.get("overview.fill_height", fill)), v[0], v[1]);
        var figure = new com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure.Input(com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure.Kind.KETTLE, ports, null, pool, 0, null);
        com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure.draw(d.c, com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure.layout(d.well(area), figure), null);
    }

    private static void drawBoilerComposition(GuiPrototypes.Door d, FluidView.State drum, FluidView.Boiler page, Rect outer, boolean compact, boolean kettle) {
        var t = GuiPrototypes.TEXTS;
        var glass = d.well(outer);
        String title = t.get("overview.composition");
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        var bounds = new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 21);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var units = new OperationColumn.Units(com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit.CELSIUS,
                com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit.BAR, com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit.PER_HOUR, false);
        var catalog = MaterialCatalog.bundled();
        var order = OperationReadouts.componentOrder(catalog);
        java.util.function.Function<String, String> names = id -> catalog.name(id).english().replace(" (estimated)", "");
        var cards = new ArrayList<CompositionCard<String, CompositionPhase>>();
        // The drum's contents from the page (no island state), its Contents the drum water's readings, mg/kg, as ViewBuilder.boilerContents.
        java.util.function.BiFunction<String, Object[], String> tr = (key, args) -> t.get(key, args);
        double tds = page.tds() * 1e6;
        var water = new FluidView.Contents(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, true, List.of(),
                page.hardness() * 1e6, null, tds, tds * com.wormzjl.icheme.science.solute.TagUnits.CONDUCTIVITY_PER_TDS);
        cards.add(OperationReadouts.vesselCard("inventory", t.get("overview.inventory"), true,
                VesselComposition.inventory(drum, COMPONENTS, WEIGHTS), null, units, GuiPrototypes.DIALOG, names, order, compact)
                .withContents(com.wormzjl.icheme.client.gui.common.ContentsTable.table(water, tr), id -> null, false));
        record Stream(String key, String name, int phase, double kgPerSecond, double temperature) {}
        // The drum's nozzle names on a vessel; a kettle's role names (vessel.role.*).
        for (var stream : List.of(new Stream("steam", "Steam", 2, 1.389, 453.4), new Stream("feed", kettle ? "Feedwater" : "Feed water", 1, 1.442, 378.15),
                new Stream("blowdown", "Blowdown", 1, .053, 453.4))) {
            double[][] rows = {new double[8], new double[8], new double[8]};
            rows[stream.phase()][3] = stream.kgPerSecond() / .018;
            cards.add(OperationReadouts.vesselCard(stream.key(), stream.name(), false,
                    VesselComposition.stream(rows, stream.temperature(), 1_017_000.0, COMPONENTS, WEIGHTS), null, units, GuiPrototypes.DIALOG, names, order, compact));
        }
        var reading = CompositionCard.layout(cards, table.w(), d.m, compact || CompositionCard.compactFor(table.w()));
        var scroll = scroll(d, bounds, reading.height());
        d.c.clip(bounds);
        reading.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
        int y = outer.y() + 6, left = outer.x() + 7, right = outer.right() - 7;
        EquipmentOverviewPrototypes.tab(d, new Rect(left, y, 18, 16), "‹", false);
        EquipmentOverviewPrototypes.tab(d, new Rect(right - 18, y, 18, 16), "›", false);
    }

    /** A pane's rows in {@code area}, scrolled to {@code focus}'s group when asked, its entries filled from {@code values}. */
    private static void drawColumn(GuiPrototypes.Door d, List<Column.Row> rows, Rect area, Map<String, String> values, String focus, boolean scrollToFocus) {
        var column = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT);
        if (column.bounds().h() > area.h())
            column = Column.place(rows, area.x(), area.y(), area.w() - ScrollView.BAR - 4, d.m, Column.Metrics.COMPACT);
        var scroll = scroll(d, area, column.bounds().h());
        if (scrollToFocus && !d.end) {
            String title = GuiPrototypes.TEXTS.get(focus);
            for (var placed : column.rows())
                if (placed.row() instanceof Column.Group group && group.title().equals(title)) {
                    scroll.scrollTo(placed.rect().y() - area.y());
                    break;
                }
        }
        d.c.clip(area);
        column.draw(d.c, -scroll.offset(), d.skin);
        for (var placed : column.rows())
            if (placed.row() instanceof Column.Field field) {
                var slot = placed.slots().get(field.key());
                if (scroll.visible(slot)) d.skin.field(d.c, scroll.onScreen(slot), values.getOrDefault(field.key(), ""), "", false);
            }
            // Push buttons (a solid boiler's Load and Take out), as the game's widgets draw them.
            else if (placed.row() instanceof Column.Buttons buttons)
                for (var spec : buttons.buttons()) {
                    var slot = placed.slots().get(spec.key());
                    if (scroll.visible(slot)) d.skin.button(d.c, scroll.onScreen(slot), spec.text(), !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
                }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static String metres(double value) {
        return String.format(Locale.ROOT, "%.2f\u00a0m", value);
    }

    private static void drawReadings(GuiPrototypes.Door d, Sample s, Rect area, boolean mass, boolean focusAccessory) {
        var u = OperationPrototypes.UNITS;
        var data = new DeviceMeters.Data(TopologyCompiler.Kind.RESERVOIR, s.view(), COMPONENTS, WEIGHTS, false, null, false, List.of());
        var meters = new DeviceMeters(data, null, DeviceMeters.PhaseRatioBasis.VOLUME,
                u.temperature(), u.pressure(), u.time(), mass, GuiPrototypes.TEXTS);
        var accessories = s.accessories() ? VesselOverview.accessories(true, 250_000.0, 400_000.0,
                new FluidView.Relief(0, false), u.pressure(), u.time(), GuiPrototypes.TEXTS) : List.<Column.Row>of();
        var wall = new DeviceColumn.Wall("88.0", "0.08", "180.0", "Uniform corrosion", "Carbon steel");
        var rows = VesselOverview.rows(meters, accessories, wall, GuiPrototypes.TEXTS);
        var column = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT);
        if (column.bounds().h() > area.h())
            column = Column.place(rows, area.x(), area.y(), area.w() - ScrollView.BAR - 4, d.m, Column.Metrics.COMPACT);
        var scroll = scroll(d, area, column.bounds().h());
        if (focusAccessory && !d.end) {
            String title = GuiPrototypes.TEXTS.get("accessory.blanket.group");
            for (var placed : column.rows()) {
                if (placed.row() instanceof Column.Group group && group.title().equals(title)) {
                    scroll.scrollTo(placed.rect().y() - area.y());
                    break;
                }
            }
        }
        var values = Map.of("blanket", "250.0", "relief", "400.0");
        d.c.clip(area);
        column.draw(d.c, -scroll.offset(), d.skin);
        for (var placed : column.rows()) {
            if (placed.row() instanceof Column.Field field) {
                var slot = placed.slots().get(field.key());
                if (scroll.visible(slot)) d.skin.field(d.c, scroll.onScreen(slot), values.getOrDefault(field.key(), ""), "", false);
            }
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static void drawComposition(GuiPrototypes.Door d, Sample s, VesselOverview.Layout places, boolean feed, boolean mass) {
        drawComposition(d, s, places, feed, mass, null, null, Map.of(), Map.of());
    }

    /** The Contents sheets' drum as the engine holds it: its sample, its inventory's contents and each outlet's contents and rows (mol/s). */
    private record Engine(Sample sample, FluidView.Contents inventory, Map<String, FluidView.Contents> nozzles, Map<String, double[][]> rows) {}

    private static final Engine ENGINE = engine();

    /**
     * The drum with a residue cut (crude_pc11) as the engine holds it (CONTENTS_DISPLAY_REVIEW.md): its moles flashed by the
     * network's model at the drum's 48 °C and 250 kPa (a generator's node, its own phases), the cuts' tags the default profile's
     * ({@code SheetTags.crude} with no factor) with the medium crude's chloride as its assay targets (91 mg/kg as Cl, 0.1667 of
     * it hydrolysable, spread evenly over the cuts), the free water's salt 80 mg/kg (a desalter's brine). The inventory's
     * contents are {@code TankOutlets.contents}; each outlet draws one of the drum's phases (the vapour out its gas, the liquid
     * out its oil, the aqueous drain its free water, 0.1 % of each per second) and carries {@code TankOutlets.leaving}, the
     * tag transport's donor rule. Nickel, vanadium and asphaltenes stand on the residue cut alone, as the profile has them.
     */
    private static Engine engine() {
        var hand = drum(false, false, true);
        var catalog = MaterialCatalog.bundled();
        var model = com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(catalog, catalog.presets().network().packageId());
        var axis = com.wormzjl.icheme.science.fluid.thermo.StockAxes.contents(catalog, model);
        var tags = axis.tags();
        var names = model.components();
        var phases = hand.view().state().phaseMoles();
        var x = new double[names.size()];
        double handTotal = 0;
        for (int i = 0; i < COMPONENTS.size(); i++) {
            int c = names.indexOf(COMPONENTS.get(i));
            for (var phase : phases) {x[c] += phase[i];handTotal += phase[i];}
        }
        for (int c = 0; c < x.length; c++) x[c] /= handTotal;
        var state = hand.view().state();
        var device = com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device.builder(1,
                new com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position("minecraft:overworld", 0, 64, 0), TopologyCompiler.Kind.GENERATOR,
                com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST,
                new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(1, .05, com.wormzjl.icheme.science.fluid.network.PipeResistance.DEFAULT_ROUGHNESS_METRES, 0),
                new com.wormzjl.icheme.science.fluid.network.FlowControl.Passive()).build();
        var node = new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec(1, state.temperature(), state.pressure(), x).initialize(device, model, () -> {});
        var moles = node.inventory().moles();
        var crude = new com.wormzjl.icheme.science.flowsheet.Flowsheet.Crude("medium_crude", Map.of(), new com.google.gson.JsonObject(),
                Map.of("salt", 91e-6 * (1 - .1667), "hydrolysable_chloride", 91e-6 * .1667));
        var kg = com.wormzjl.icheme.science.flowsheet.SheetTags.crude(tags, names, crude, moles).kg();
        int water = tags.water();
        var flashed = node.state();
        var oil = flashed.liquidAmountsView().clone();var aq = flashed.aqueousAmountsView().clone();var gas = flashed.vaporAmountsView().clone();
        kg[tags.indexOf("salt")][water] = 80e-6 * aq[water] * tags.molarMassAt(water);
        node = new com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Reservoir(node.id(), node.elevation(), node.state(), node.kind(), node.inventory().withTags(tags.set(kg)));
        var inventory = com.wormzjl.icheme.runtime.fluid.TankOutlets.contents(axis, node, names);
        // The drawn drum holds the flashed phases at the hand drum's moles.
        double total = 0;for (double n : moles) total += n;
        double scale = handTotal / total;
        var drawn = new double[3][COMPONENTS.size()];
        for (int i = 0; i < COMPONENTS.size(); i++) {
            int c = names.indexOf(COMPONENTS.get(i));
            drawn[0][i] = scale * oil[c];drawn[1][i] = scale * aq[c];drawn[2][i] = scale * gas[c];
        }
        var volumes = state.phaseVolumes();
        var sample = new Sample(hand.title(), hand.tag(), hand.geometry(),
                view(hand.geometry(), volumes[0], volumes[1], volumes[2], drawn, state.temperature(), state.pressure(), 258_700, .12, false),
                hand.shellHeight(), hand.bootCenter(), hand.roofHeight(), hand.markers(), hand.bands(), hand.accessories());
        var nozzles = new java.util.LinkedHashMap<String, FluidView.Contents>();
        var rows = new java.util.LinkedHashMap<String, double[][]>();
        String[] keys = {"vapour", "product", "water"};
        double[][] phase = {gas, oil, aq};
        int[] row = {2, 0, 1};
        for (int k = 0; k < 3; k++) {
            var sent = new double[3][names.size()];
            for (int c = 0; c < names.size(); c++) sent[row[k]][c] = 1e-3 * phase[k][c];
            var port = new FluidView.Port(keys[k], state.temperature(), state.pressure(), 1, sent, new double[]{row[k] == 0 ? 1e-6 : 0, row[k] == 1 ? 1e-6 : 0, row[k] == 2 ? 1e-5 : 0});
            var contents = com.wormzjl.icheme.runtime.fluid.TankOutlets.leaving(axis, node, port, names);
            if (contents != null) nozzles.put(keys[k], contents);
            var onList = new double[3][COMPONENTS.size()];
            for (int i = 0; i < COMPONENTS.size(); i++) onList[row[k]][i] = scale * sent[row[k]][names.indexOf(COMPONENTS.get(i))];
            rows.put(keys[k], onList);
            System.out.println("VESSEL_NOZZLE " + keys[k] + " " + (contents == null ? "none" : com.wormzjl.icheme.client.gui.common.ContentsTable.rows(contents)
                    + " carriers " + contents.carriers().stream().map(cc -> cc.component() + cc.tags().stream().map(tg -> String.format(Locale.ROOT, " %s=%.4g", tg.id(), tg.kgPerKg())).toList()).toList()));
        }
        System.out.println("VESSEL_INVENTORY " + com.wormzjl.icheme.client.gui.common.ContentsTable.rows(inventory) + " carriers "
                + inventory.carriers().stream().map(cc -> cc.component() + cc.tags().stream().map(tg -> String.format(Locale.ROOT, " %s=%.4g", tg.id(), tg.kgPerKg())).toList()).toList());
        return new Engine(sample, inventory, nozzles, rows);
    }

    /**
     * The composition glass, the inventory card with {@code contents} under its composition (null: none); where {@code hover}
     * names a component, its row's hover drawn as the game draws it.
     */
    private static void drawComposition(GuiPrototypes.Door d, Sample s, VesselOverview.Layout places, boolean feed, boolean mass,
                                        FluidView.Contents contents, String hover, Map<String, FluidView.Contents> nozzles, Map<String, double[][]> rows) {
        var outer = places.composition();
        var glass = d.well(outer);
        boolean compact = places.compact();
        var t = GuiPrototypes.TEXTS;
        String title = t.get("overview.composition");
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        var bounds = new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 21);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var u = OperationPrototypes.UNITS;
        var units = new OperationColumn.Units(u.temperature(), u.pressure(), u.time(), mass);
        var catalog = MaterialCatalog.bundled();
        var order = OperationReadouts.componentOrder(catalog);
        java.util.function.Function<String, String> names = id -> catalog.name(id).english().replace(" (estimated)", "");
        var words = GuiPrototypes.DIALOG;
        var cards = new ArrayList<CompositionCard<String, CompositionPhase>>();
        var inventory = VesselComposition.inventory(s.view().state(), COMPONENTS, WEIGHTS);
        java.util.function.BiFunction<String, Object[], String> tr = (key, args) -> t.get(key, args);
        cards.add(OperationReadouts.vesselCard("inventory", t.get("overview.inventory"), true, inventory, null,
                units, words, names, order, compact).withContents(com.wormzjl.icheme.client.gui.common.ContentsTable.table(contents, tr),
                id -> com.wormzjl.icheme.client.gui.common.ContentsTable.carrierHint(contents, id, names.apply(id), tr), true));
        for (var marker : s.markers()) {
            if (marker.part() != NOZZLE) continue;
            // A nozzle whose role fixes its way reads its name alone (VesselOverviewData.addSources).
            String label = marker.tooltip().getFirst();
            var selected = feed && marker.key().equals("feed") ? CompositionPhase.ORGANIC : null;
            var drawnRows = rows.get(marker.key());
            var sampled = drawnRows == null ? stream(s, marker)
                    : VesselComposition.stream(drawnRows, s.view().state().temperature(), s.view().state().pressure(), COMPONENTS, WEIGHTS);
            var leaving = nozzles.get(marker.key());
            cards.add(OperationReadouts.vesselCard(marker.key(), label, false, sampled, selected,
                    units, words, names, order, compact).withContents(com.wormzjl.icheme.client.gui.common.ContentsTable.table(leaving, tr),
                    id -> com.wormzjl.icheme.client.gui.common.ContentsTable.carrierHint(leaving, id, names.apply(id), tr)));
        }
        var reading = CompositionCard.layout(cards, table.w(), d.m, compact || CompositionCard.compactFor(table.w()));
        var scroll = scroll(d, bounds, reading.height());
        if (feed && !d.end) scroll.scrollTo(reading.headerOffset("feed", table.h()));
        // A Contents sheet opens on the Contents heading, or on the hovered row.
        if (contents != null && !d.end) {
            String target = hover != null ? com.wormzjl.icheme.client.gui.common.ContentsTable.carrierHint(contents, hover, names.apply(hover), tr) : t.get("contents.hint");
            var full = new Rect(table.x(), 0, table.w(), reading.height());
            for (int y = 0; y < reading.height(); y++)
                if (target.equals(reading.rowHint(full, 0, table.x() + 20, y))) {
                    scroll.scrollTo(Math.max(0, y - (hover != null ? 12 : 4)));
                    break;
                }
        }
        d.c.clip(bounds);
        reading.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
        if (hover != null) {
            String wanted = com.wormzjl.icheme.client.gui.common.ContentsTable.carrierHint(contents, hover, names.apply(hover), tr);
            for (int y = table.y(); y < table.bottom() && wanted != null; y++)
                if (wanted.equals(reading.rowHint(table, scroll.offset(), table.x() + 20, y))) {
                    d.c.outline(table.x() + 6, y - 1, table.w() - 12, 12, Palette.ACCENT);
                    // As the game's tooltip, kept inside the window: moved left where it would pass the right edge.
                    int widest = 0;
                    for (var line : wanted.split("\n")) widest = Math.max(widest, d.m.width(line));
                    GuiPrototypes.hover(d, wanted, Math.max(4, Math.min(table.x() + 40, d.w - widest - 7)), y + 14);
                    break;
                }
        }
        int y = outer.y() + 6, left = outer.x() + 7, right = outer.right() - 7;
        EquipmentOverviewPrototypes.tab(d, new Rect(left, y, 18, 16), "‹", false);
        EquipmentOverviewPrototypes.tab(d, new Rect(right - 18, y, 18, 16), "›", false);
    }

    private static VesselComposition stream(Sample sample, VesselFigure.Marker marker) {
        if (marker.flow() == UNATTACHED) return null;
        if (marker.flow() == IDLE)
            return VesselComposition.stream(new double[3][COMPONENTS.size()], null, null, COMPONENTS, WEIGHTS);
        double[][] amounts = new double[3][COMPONENTS.size()];
        switch (marker.key()) {
            case "feed" -> amounts = new double[][]{{0, .014, 0, 0, .108, 0, 0, 0},
                    {0, 0, 0, .035, 0, 0, 0, 0}, {.026, 0, 0, 0, 0, 0, 0, 0}};
            case "vapour" -> { amounts[2][0] = .026; amounts[2][1] = .012; amounts[0][4] = .0002; }
            case "water" -> amounts[1][3] = .035;
            default -> { amounts[0][4] = .108; amounts[0][5] = .017; }
        }
        var state = sample.view().state();
        return VesselComposition.stream(amounts, state.temperature(), state.pressure(), COMPONENTS, WEIGHTS);
    }

    /** Two accepted samples held in different storage rows use the same dense tab. */
    private static void drawDenseComposition(GuiPrototypes.Door d) {
        var catalog = MaterialCatalog.bundled();
        var model = DenseLabel.model(catalog);
        var axis = List.of("CarbonDioxide");
        double weight = model.molecularWeight(model.components().indexOf(axis.getFirst()));
        var inventory = new FluidView.State(8_000_000, 310, 1, 14_000 * weight, new double[]{0, 0, 1},
                new double[][]{{0}, {0}, {14_000}}, SolidInventory.EMPTY, 1);
        var stock = VesselComposition.inventory(inventory, axis, List.of(weight), model);
        var fractions = List.of(new OperationView.Fraction(axis.getFirst(), 1, 1));
        var accepted = new OperationView.StreamState(310, 9_000_000, OperationView.ReadingSource.NOZZLE,
                List.of(new OperationView.PhaseShare(OperationView.FluidPhase.ORGANIC, 1, 1, fractions)), 100, 100 * weight);
        var feed = new OperationView.Composition(OperationView.CompositionKind.FEED, 0, fractions, accepted);
        var column = OperationPrototypes.crude(0, 0, 0).withReadings(List.of(feed), null, null);
        var key = new OperationReadouts.StreamKey(feed.kind(), feed.index());
        var t = GuiPrototypes.DIALOG;
        var units = OperationPrototypes.UNITS;
        java.util.function.Function<String, String> names = id -> catalog.name(id).english();
        d.title("Dense fluid at 310 K");
        var left = d.well(new Rect(8, 42, 296, 108));
        var right = d.well(new Rect(316, 42, 296, 108));
        var stockReading = OperationReadouts.vesselComposition("Vessel inventory", true, stock, CompositionPhase.DENSE,
                units, t, left.w(), d.m, names, false);
        var feedReading = OperationReadouts.layout(OperationReadouts.Page.COMPOSITIONS, column, units, t, right.w(), d.m,
                InformationDetail.NORMAL, OperationReadouts.Group.INPUT, names, null, Map.of(key, CompositionPhase.DENSE), false);
        stockReading.draw(d.c, left, 0, d.m, d.skin);
        feedReading.draw(d.c, right, 0, d.m, d.skin);
    }

    private static ScrollView scroll(GuiPrototypes.Door d, Rect area, int contentHeight) {
        var view = new ScrollView();
        view.layout(area, area.right() - ScrollView.BAR, contentHeight);
        if (d.end) view.scrollTo(view.max());
        return view;
    }
}
