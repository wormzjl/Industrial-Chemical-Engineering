import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.CompositionPhase;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.client.gui.common.OperationColumn;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.ReactorColumn;
import com.wormzjl.icheme.client.gui.common.ReactorFigure;
import com.wormzjl.icheme.client.gui.common.VesselComposition;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.screens.inventory.ReactorOverviewData;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A built trickle-bed reactor's pages as the game builds them (batch 2026-12-11-catalyst-trickle-bed, W4.5 and W4.6; the owner's
 * option B): the Overview (the door's Readings, Zones, Quench valves and Corrosion from {@link ReactorColumn}; the vessel's strip
 * with the live thermowell profile from {@link ReactorOverviewData} and {@link ReactorFigure}; the right glass's Bed page, or a
 * stream's Composition card), the Controls page and the Catalyst page, at 464 by 254 and at the 320 by 240 window (304 by 224),
 * light and dark. {@code -Donly=reactor-overview-built}.
 *
 * <p>The page is illustrative (CATALYST_SCREENS_PLAN.md section 1's diesel hydrotreater): a sheet shows a layout, not a result.
 * In the {@code held} sheets a controller holds the lower quench valve; in {@code idle} the last cycle took no intake.
 */
final class ReactorOverviewRender {
    private static final String PREFIX = "reactor-overview-built-";
    private static final List<String> COMPONENTS = List.of("Methane", "Propane", "N-butane", "Water", "crude_pc02", "crude_pc04", "crude_pc06", "crude_pc11");
    private static final List<Double> WEIGHTS = List.of(.01604, .04410, .05812, .01802, .112, .189, .288, .52);

    /** What the sheet shows of the reactor: running, before its first cycle, short of hydrogen and quench, its valve held by a controller, or stopped with no intake. */
    enum State { RUNNING, WAITING, SHORT, HELD, IDLE }

    /** The page drawn. */
    enum Page { OVERVIEW, CONTROLS, CATALYST }

    /**
     * One sheet: the reactor (its diameter, its zones' stated heights or none, its quench mask, its stated thermowells or none), its
     * state, who reads it, the page, whether the right glass shows a stream's card.
     */
    record Case(String name, double diameter, int beds, List<Double> zones, int mask, List<Double> wells, State state, boolean canEdit, Page page,
                boolean streams) {}

    private ReactorOverviewRender() {}

    static List<GuiPrototypes.Prototype> sheets() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        // R-201: three zones of 2, 6 and 7 m in a 2.5 m shell, the upper distributor redistributing, the lower quenching; three
        // thermowells a zone. A one-zone pilot; four zones with twelve thermowells, every distributor quenching.
        List<Double> r201 = List.of(2.0, 6.0, 7.0), none = List.of();
        var twelve = new ArrayList<Double>();
        for (int i = 0; i < 12; i++) twelve.add(1.0 + 1.6 * i);
        var cases = new ArrayList<Case>();
        for (var page : Page.values()) {
            String p = page.name().toLowerCase(Locale.ROOT);
            cases.add(new Case(p, 2.5, 3, r201, 0b110, none, State.RUNNING, true, page, false));
            cases.add(new Case(p + "-waiting", 2.5, 3, r201, 0b110, none, State.WAITING, true, page, false));
            cases.add(new Case(p + "-reader", 2.5, 3, r201, 0b110, none, State.RUNNING, false, page, false));
            cases.add(new Case(p + "-one-zone", 1.5, 1, none, EquipmentShape.ALL_QUENCH, none, State.RUNNING, true, page, false));
            cases.add(new Case(p + "-four-zones", 2.5, 4, none, EquipmentShape.ALL_QUENCH, twelve, State.RUNNING, true, page, false));
        }
        for (var page : Page.values())
            for (var state : List.of(State.HELD, State.IDLE))
                cases.add(new Case(page.name().toLowerCase(Locale.ROOT) + "-" + state.name().toLowerCase(Locale.ROOT), 2.5, 3, r201, 0b110, none, state, true, page, false));
        cases.add(new Case("overview-short", 2.5, 3, r201, 0b110, none, State.SHORT, true, Page.OVERVIEW, false));
        cases.add(new Case("overview-streams", 2.5, 3, r201, 0b110, none, State.RUNNING, true, Page.OVERVIEW, true));
        for (var c : cases) {
            out.add(new GuiPrototypes.Prototype(PREFIX + c.name(), 464, 254, (d, s) -> draw(d, c), true));
            out.add(new GuiPrototypes.Prototype(PREFIX + c.name() + "-minimum", 304, 224, (d, s) -> draw(d, c), true));
        }
        out.add(new GuiPrototypes.Prototype(PREFIX + "overview-tall", 720, 900, (d, s) -> draw(d, cases.getFirst()), true));
        return out;
    }

    static EquipmentShape shape(Case c) {
        int support = UnitDesign.of(Kind.TRICKLE_BED_REACTOR).defaultSupport(c.diameter(), c.beds());
        var shape = EquipmentShape.unit(Kind.TRICKLE_BED_REACTOR, c.diameter(), c.beds(), Heading.NORTH, support);
        if (!c.zones().isEmpty()) shape = shape.withZones(c.zones());
        if (c.mask() != EquipmentShape.ALL_QUENCH) shape = shape.withQuench(c.mask());
        if (!c.wells().isEmpty()) shape = shape.withThermowells(c.wells());
        return shape;
    }

    static final ReactorColumn.Units UNITS = new ReactorColumn.Units() {
        public String pressure(double pascals) { return PressureUnit.BAR.number(pascals); }
        public String pressureSymbol() { return "bar"; }
        public String temperature(double kelvin) { return DeviceMeters.value(kelvin - 273.15); }
        public String temperatureSymbol() { return "°C"; }
        public String number(double value) { return DeviceMeters.value(value); }
        public String flow(double kgPerSecond) { return DeviceMeters.value(3600 * kgPerSecond); }
        public String flowSymbol() { return "kg/h"; }
        public double temperatureValue(double kelvin) { return kelvin - 273.15; }
    };

    /**
     * The bed's temperature at {@code depth} m from its top, K (illustrative, the plan's sample): 345 °C at the top, a first-order
     * rise in each zone, steep at its top and flat at its end, of 1.6 K a metre's share of the first zone's 2 m, 13.2 K over the
     * second; each quench distributor steps the stream down 7.8 K; the zones under it rise 14.4 K.
     */
    static double kelvin(ReactorOverviewData data, double depth) {
        var spec = data.spec();
        double t = 345;
        double[] rises = {1.6, 13.2, 14.4, 12.0};
        for (int z = 0; z < spec.zones().length; z++) {
            double top = spec.top(z), h = spec.zones()[z];
            double into = Math.max(0, Math.min(h, depth - top));
            double rise = rises[Math.min(z, rises.length - 1)];
            t += rise * (1 - Math.exp(-3 * into / h)) / (1 - Math.exp(-3));
            if (depth <= top + h) break;
            if (z < spec.quench().length && spec.quench()[z]) t -= 7.8;
        }
        return t + 273.15;
    }

    /** The published page of the case's reactor: 18.6 t of catalyst a 6 m zone, its readings on the plan's sample. */
    static FluidView.Reactor page(Case c, ReactorOverviewData data) {
        var spec = data.spec();
        int zones = spec.zones().length, wells = spec.wells().length;
        double[] sets = new double[zones - 1], takes = new double[zones - 1], kg = new double[zones], rise = new double[zones], mean = new double[zones];
        for (int k = 0; k < sets.length; k++) {
            sets[k] = spec.quench()[k] ? 1.30 : 0;
            takes[k] = spec.quench()[k] ? (c.state() == State.SHORT ? .92 : 1.30) : 0;
        }
        double area = Math.PI / 4 * spec.diameter() * spec.diameter();
        for (int z = 0; z < zones; z++) {
            kg[z] = Math.floor(spec.zones()[z] * area * 690 / 100) * 100;
            double top = spec.top(z), bottom = spec.top(z + 1);
            rise[z] = kelvin(data, bottom) - kelvin(data, top + 1e-9);
            mean[z] = kelvin(data, (top + bottom) / 2);
        }
        if (c.state() == State.WAITING) {
            double[] none = new double[0];
            return new FluidView.Reactor(60e5, sets, kg, null, null, none, none, none, null, null, none, null, null, List.of(), List.of(), List.of(), none, none, none, none, none, none, none,
                    none, null, null, null, null, false, none);
        }
        double[] well = new double[wells];
        for (int j = 0; j < wells; j++) well[data.reading(j)] = kelvin(data, spec.wells()[j]);
        double average = 0;
        for (int z = 0; z < zones; z++) average += mean[z] * spec.zones()[z] / spec.bed();
        var conditions = c.state() == State.SHORT ? List.of("HYDROGEN_SHORT", "QUENCH_SHORT") : List.<String>of();
        // The zones' designs and states, each valve's opening, the temperatures at each zone's inlet and what a controller holds.
        var designs = new ArrayList<String>();
        double[] activity = new double[zones], sulfided = new double[zones], fill = new double[zones], sintered = new double[zones], coke = new double[zones],
                capacity = new double[zones], openings = new double[zones - 1], inlets = new double[zones], held = new double[zones - 1];
        for (int z = 0; z < zones; z++) {
            designs.add(z == 0 ? "Nickel-molybdenum guard ring" : "NiMo trilobe");
            activity[z] = .71 + .08 * z;
            sulfided[z] = .98;
            fill[z] = .34 / (z + 1);
            sintered[z] = .02;
            coke[z] = .06 - .01 * z;
            capacity[z] = kg[z] + (z == 0 ? 600 : 0);
            inlets[z] = kelvin(data, spec.top(z) + 1e-9);
        }
        for (int k = 0; k < openings.length; k++) {
            openings[k] = takes[k] / 2.8;
            held[k] = c.state() == State.HELD && k == openings.length - 1 ? 1.75 : -1;
        }
        if (c.state() == State.IDLE)
            return new FluidView.Reactor(60e5, sets, kg, 0.0, 0.0, new double[0], new double[0], new double[0], null, null, new double[zones - 1], null, null, List.of(),
                    List.of(), designs, activity, sulfided, fill, sintered, coke, capacity, new double[zones - 1], new double[0], null, null, 6e5, null, false, held);
        return new FluidView.Reactor(60e5, sets, kg, 49.1, 1.21, well, rise, mean, average, 1.9e5, takes, .99, .78, conditions, List.of(),
                designs, activity, sulfided, fill, sintered, coke, capacity, openings, inlets, inlets[0], inlets[zones - 1] + rise[zones - 1], 6e5, 3.7, true, held);
    }

    static void draw(GuiPrototypes.Door d, Case c) {
        var t = GuiPrototypes.TEXTS;
        var shape = shape(c);
        var data = new ReactorOverviewData(shape, 0, 0, 0);
        var page = page(c, data);
        // Before the first cycle the game publishes the reactor's page with its masses and sets and no reading.
        var view = new FluidView(1, 0, 0, 0, c.state() == State.WAITING ? "WAITING" : "RUNNING", null, 0, List.of()).withReactor(page);
        var read = data.view(view, UNITS, t, GuiPrototypes.DIALOG, port -> null);
        // The sheet's view has no nozzle sampled: the oil's volume as an 850 kg/m³ diesel's.
        var column = new ReactorColumn.Input(page, read.column().injects(), read.column().zones(), 1 / 850.0);
        var overview = new ReactorOverviewData.Overview(read.figure(), read.bed(), column, read.sources());
        d.title("Trickle-bed reactor");
        d.name("R-201", false);
        d.tabs(c.page().ordinal(), "Overview", "Controls", "Catalyst", "Datasheet");
        // The status line as the game words it: the engine's line, or the reactor's conditions (ReactorColumn.status).
        String engine = c.state() == State.WAITING ? "WAITING: the unit's first cycle" : "Running";
        String words = ReactorColumn.status(page, engine, t);
        d.status(words != null ? words : engine, words != null ? Palette.WARN : c.state() == State.WAITING ? Palette.MUTED : Palette.ACCENT);
        if (c.canEdit()) d.footer(2, "Close", "Apply", "Mole", "°C", "bar", "/h");
        else d.footer(1, "Close", "Mole", "°C", "bar", "/h");
        if (c.page() != Page.OVERVIEW) {
            var places = ReactorColumn.pages(d.w, d.h);
            var in = overview.column();
            var rows = c.page() == Page.CONTROLS ? ReactorColumn.controls(in, c.canEdit(), UNITS, t) : ReactorColumn.catalyst(in, c.canEdit(), UNITS, t);
            var drafts = new java.util.HashMap<>(Map.of(ReactorColumn.OUTLET_SET, UNITS.pressure(page.outletSet())));
            for (int k = 0; k < page.quenchSets().length; k++) drafts.put(ReactorColumn.VALVE_SET + (k + 1), UNITS.flow(page.quenchSets()[k]));
            VesselOverviewRender.drawColumn(d, rows, places.door(), drafts, "", false);
            var glass = d.well(places.glass());
            ReactorFigure.draw(d.c, ReactorFigure.layout(glass, overview.figure(), d.m));
            return;
        }
        var places = ReactorColumn.layout(d.w, d.h);
        if (places.compact()) {
            EquipmentOverviewPrototypes.tab(d, places.vesselTab(), t.get("overview.diagram"), true);
            EquipmentOverviewPrototypes.tab(d, places.readingsTab(), t.get("device_group.readings"), false);
        } else {
            var rows = new ArrayList<Column.Row>(ReactorColumn.overview(overview.column(), UNITS, t));
            if (view != null) rows.add(DeviceColumn.integrity(new DeviceColumn.Wall("98.0", "0.05", "620.0", "High-temperature sulfidation", "Chromium-molybdenum steel"), t));
            VesselOverviewRender.drawColumn(d, VesselOverview.alignedUnits(rows), places.readings(), Map.of(), "device_group.reactor_quench", true);
        }
        var glass = d.well(places.figure());
        ReactorFigure.draw(d.c, ReactorFigure.layout(glass, overview.figure(), d.m));
        if (c.streams()) drawStreams(d, page, places.composition(), places.compact());
        else drawBed(d, overview.bed(), places.composition(), t.get("reactor_figure.bed"));
    }

    /** The right glass's Bed page, as the screen draws it: its title between ‹ and ›, the zones scrolled in the glass. */
    private static void drawBed(GuiPrototypes.Door d, ReactorFigure.Bed bed, Rect outer, String title) {
        var bounds = stepper(d, outer, title);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var scroll = VesselOverviewRender.scroll(d, bounds, ReactorFigure.bedHeight(bed, table.w(), d.m));
        d.c.clip(bounds);
        ReactorFigure.drawBed(d.c, table, bed, scroll.offset());
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    /** The right glass stepped to the streams: the feed's and the effluent's Composition cards (illustrative compositions). */
    private static void drawStreams(GuiPrototypes.Door d, FluidView.Reactor page, Rect outer, boolean compact) {
        var t = GuiPrototypes.TEXTS;
        var bounds = stepper(d, outer, t.get("overview.composition"));
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var units = new OperationColumn.Units(com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit.CELSIUS,
                PressureUnit.BAR, FlowRateUnit.PER_HOUR, false);
        var catalog = MaterialCatalog.bundled();
        var order = OperationReadouts.componentOrder(catalog);
        java.util.function.Function<String, String> names = id -> catalog.name(id).english().replace(" (estimated)", "");
        var cards = new ArrayList<CompositionCard<String, CompositionPhase>>();
        double feed = page.feed() == null ? 0 : page.feed();
        double[][] oil = {new double[8], new double[8], new double[8]};
        oil[1][6] = .7 * feed / .288;
        oil[1][7] = .3 * feed / .52;
        cards.add(OperationReadouts.vesselCard("feed", GuiPrototypes.DIALOG.get("vessel.role.feed"), false,
                VesselComposition.stream(oil, 618.15, 61.9e5, COMPONENTS, WEIGHTS), null, units, GuiPrototypes.DIALOG, names, order, compact));
        double[][] out = {new double[8], new double[8], new double[8]};
        out[2][0] = .02 * feed / .016;
        out[1][6] = .72 * feed / .288;
        out[1][7] = .28 * feed / .52;
        cards.add(OperationReadouts.vesselCard("effluent", GuiPrototypes.DIALOG.get("vessel.role.effluent"), false,
                VesselComposition.stream(out, 639.95, 60e5, COMPONENTS, WEIGHTS), null, units, GuiPrototypes.DIALOG, names, order, compact));
        var reading = CompositionCard.layout(cards, table.w(), d.m, compact || CompositionCard.compactFor(table.w()));
        var scroll = VesselOverviewRender.scroll(d, bounds, reading.height());
        d.c.clip(bounds);
        reading.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    /** The right glass with its title between the ‹ and › keys; returns the box under them. */
    private static Rect stepper(GuiPrototypes.Door d, Rect outer, String title) {
        var glass = d.well(outer);
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        int y = outer.y() + 6, left = outer.x() + 7, right = outer.right() - 7;
        EquipmentOverviewPrototypes.tab(d, new Rect(left, y, 18, 16), "‹", false);
        EquipmentOverviewPrototypes.tab(d, new Rect(right - 18, y, 18, 16), "›", false);
        return new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, Math.max(0, glass.h() - 21));
    }
}
