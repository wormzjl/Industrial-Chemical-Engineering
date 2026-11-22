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
    private static final List<String> COMPONENTS = List.of("Methane", "Propane", "N-butane", "Water", "crude_pc02", "crude_pc04", "crude_pc06");
    private static final List<Double> WEIGHTS = List.of(.01604, .04410, .05812, .01802, .112, .189, .288);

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
        out.add(sheet("drum-contents-hover", false, (d, s) -> drawContents(d, "crude_pc06")));
        out.add(sheet("drum-contents-hover-light-cut", false, (d, s) -> drawContents(d, "crude_pc02")));
        out.add(sheet("drum-contents-hover-minimum", true, (d, s) -> drawContents(d, "Water")));
        out.add(new GuiPrototypes.Prototype(PREFIX + "drum-contents-tall", 720, 720, (d, s) -> drawContents(d, null), true));
        out.add(sheet("drum-unsettled", false, (d, s) -> draw(d, drum(true, true), false, false, false)));
        out.add(sheet("drum-accessories-minimum", true, (d, s) -> draw(d, drum(false, false), false, true, false)));
        return out;
    }

    private static GuiPrototypes.Prototype sheet(String name, boolean compact,
                                                 java.util.function.BiConsumer<GuiPrototypes.Door, Skin> draw) {
        return new GuiPrototypes.Prototype(PREFIX + name, compact ? 304 : 464, compact ? 224 : 254, draw, true);
    }

    private static Sample drum(boolean upright, boolean mixed) {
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
        double[][] moles = {{0, 660, 91, 112, 5758, 16800, 5920}, {0, 0, 0, 4382, 0, 0, 0},
                {1320, 2380, 50, 0, 0, 0, 0}};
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
        double[][] moles = {{0, 0, 0, 0, 0, 800_000 * oilShare, 560_000 * oilShare}, {0, 0, 0, 1_045_000, 0, 0, 0},
                {0, 0, 0, 0, 0, 0, 0}};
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
        double[][] moles = {{0, 328_000, 177_000, 0, 0, 0, 0}, {0, 0, 0, 0, 0, 0, 0},
                {0, 15_200, 2_700, 0, 0, 0, 0}};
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
        var s = drum(false, false);
        draw(d, s, false, false, false, false);
        drawComposition(d, s, VesselOverview.layout(d.w, d.h), false, false, CRUDE_CONTENTS, hover);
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
        drawComposition(d, s, places, feed, mass, null, null);
    }

    /**
     * The drum's inventory of the medium crude (CONTENTS_DISPLAY_REVIEW.md). Each cut's own tags: the sulfur of the corrosion
     * form r3 (crude_pc02 0.0320, crude_pc04 0.226, crude_pc06 0.924 wt%), the metals and the asphaltenes on the heavy cut, and
     * the salt (75.8 mg/kg) and hydrolysable chloride (15.2 mg/kg, as Cl) spread evenly over every cut; the water its ammonium
     * and salt. The whole stream's rows follow from the cuts' 645, 3175 and 1705 kg: sulfur 0.42 wt%, nickel 13.9 and vanadium
     * 37.0 mg/kg, asphaltenes 3.39 wt%; 91 mg/kg of chloride at about 870 kg/m³ is 45.7 PTB; the water's pH 6.20.
     */
    static final FluidView.Contents CRUDE_CONTENTS = new FluidView.Contents(.42, 13.9, 37.0, 3.39, null, null, 15.2, null, null, 45.7, 6.2, true).withCarriers(List.of(
            new FluidView.Contents.Carrier("Water", List.of(new FluidView.Contents.Tag("ammonium", 2e-5), new FluidView.Contents.Tag("salt", 8e-5)), null, true),
            new FluidView.Contents.Carrier("crude_pc02", List.of(new FluidView.Contents.Tag("sulfur", .00032), new FluidView.Contents.Tag("salt", 75.8e-6),
                    new FluidView.Contents.Tag("hydrolysable_chloride", 15.2e-6)), 745.0, false),
            new FluidView.Contents.Carrier("crude_pc04", List.of(new FluidView.Contents.Tag("sulfur", .00226), new FluidView.Contents.Tag("salt", 75.8e-6),
                    new FluidView.Contents.Tag("hydrolysable_chloride", 15.2e-6)), 820.0, false),
            new FluidView.Contents.Carrier("crude_pc06", List.of(new FluidView.Contents.Tag("sulfur", .00924), new FluidView.Contents.Tag("nickel", 4.5e-5),
                    new FluidView.Contents.Tag("vanadium", 1.2e-4), new FluidView.Contents.Tag("asphaltenes", .11), new FluidView.Contents.Tag("salt", 75.8e-6),
                    new FluidView.Contents.Tag("hydrolysable_chloride", 15.2e-6)), 905.0, false)));

    /**
     * The composition glass, the inventory card with {@code contents} under its composition (null: none); where {@code hover}
     * names a component, its row's hover drawn as the game draws it.
     */
    private static void drawComposition(GuiPrototypes.Door d, Sample s, VesselOverview.Layout places, boolean feed, boolean mass,
                                        FluidView.Contents contents, String hover) {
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
                id -> com.wormzjl.icheme.client.gui.common.ContentsTable.carrierHint(contents, id, names.apply(id), tr)));
        for (var marker : s.markers()) {
            if (marker.part() != NOZZLE) continue;
            String label = marker.tooltip().getFirst();
            if (marker.flow() == IN) label = t.get("overview.direction_in", label);
            else if (marker.flow() == OUT) label = t.get("overview.direction_out", label);
            var selected = feed && marker.key().equals("feed") ? CompositionPhase.ORGANIC : null;
            cards.add(OperationReadouts.vesselCard(marker.key(), label, false, stream(s, marker), selected,
                    units, words, names, order, compact));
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
            case "feed" -> amounts = new double[][]{{0, .014, 0, 0, .108, 0, 0},
                    {0, 0, 0, .035, 0, 0, 0}, {.026, 0, 0, 0, 0, 0, 0}};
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
