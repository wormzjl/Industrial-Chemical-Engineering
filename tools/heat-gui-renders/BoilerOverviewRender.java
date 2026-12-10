import com.wormzjl.icheme.client.gui.common.BoilerColumn;
import com.wormzjl.icheme.client.gui.common.BoilerFigure;
import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.CompositionPhase;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.client.gui.common.OperationColumn;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.VesselComposition;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.screens.inventory.BoilerOverviewData;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A shell boiler's and a steam kettle's Overview as the game builds it (batch 2026-12-09-boiler-revision, D5): the boiler's
 * pane ({@link BoilerColumn}), the figure ({@link BoilerOverviewData}, {@link BoilerFigure}) and the composition glass, at
 * 464 by 254 and at the 320 by 240 window (304 by 224, its figure tab), light and dark, for each heater and the kettle.
 */
final class BoilerOverviewRender {
    private static final String PREFIX = "boiler-overview-built-";
    private static final List<String> COMPONENTS = List.of("Methane", "Propane", "N-butane", "Water", "crude_pc02", "crude_pc04", "crude_pc06", "crude_pc11");
    private static final List<Double> WEIGHTS = List.of(.01604, .04410, .05812, .01802, .112, .189, .288, .52);

    /** What the sheet shows: the drum running, waiting for its first cycle, or relieving through its safety valve. */
    enum State { RUNNING, WAITING, RELIEVING, OFF }

    /** One sheet: the unit (a heater, or null for the steam kettle), its diameter, its state, who reads it, the pane's focus. */
    record Case(String name, BoilerHeater heater, double diameter, State state, boolean held, boolean canEdit, String focus, boolean scroll) {}

    private BoilerOverviewRender() {}

    static List<GuiPrototypes.Prototype> sheets() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        var cases = List.of(
                new Case("solid", BoilerHeater.SOLID, 2.4, State.RUNNING, false, true, "still_group.fuel", true),
                new Case("fuel", BoilerHeater.FUEL, 2.4, State.RUNNING, false, true, "device_group.boiler_flows", true),
                new Case("electric", BoilerHeater.ELECTRIC, 2.4, State.RUNNING, false, true, "device_group.boiler_flows", true),
                new Case("kettle", null, 1.0, State.RUNNING, false, true, "device_group.boiler_controls", false),
                new Case("held", BoilerHeater.FUEL, 2.4, State.RUNNING, true, true, "device_group.boiler_controls", false),
                new Case("reader", BoilerHeater.ELECTRIC, 2.4, State.RUNNING, false, false, "device_group.boiler_controls", false),
                new Case("scale", BoilerHeater.FUEL, 2.4, State.RUNNING, false, true, "device_group.boiler_scale", true),
                new Case("waiting", BoilerHeater.SOLID, 2.4, State.WAITING, false, true, "device_group.boiler_controls", false),
                new Case("smallest", BoilerHeater.FUEL, 1.2, State.RUNNING, false, true, "device_group.boiler_controls", false),
                new Case("largest", BoilerHeater.SOLID, 3.8, State.RUNNING, false, true, "device_group.boiler_controls", false),
                new Case("kettle-smallest", null, .75, State.RUNNING, false, true, "device_group.boiler_controls", false),
                new Case("kettle-largest", null, 2.0, State.RUNNING, false, true, "device_group.boiler_controls", false),
                // The safety valve lifting at 11.3 bar, 0.42 kg/s to its discharge; the burners switched off.
                new Case("relieving", BoilerHeater.FUEL, 2.4, State.RELIEVING, false, true, "device_group.boiler_controls", false),
                new Case("off", BoilerHeater.SOLID, 2.4, State.OFF, false, true, "device_group.boiler_controls", false),
                new Case("off-electric", BoilerHeater.ELECTRIC, 2.4, State.OFF, false, true, "device_group.boiler_controls", false));
        for (var c : cases) {
            out.add(new GuiPrototypes.Prototype(PREFIX + c.name(), 464, 254, (d, s) -> draw(d, c, false), true));
            out.add(new GuiPrototypes.Prototype(PREFIX + c.name() + "-minimum", 304, 224, (d, s) -> draw(d, c, true), false));
        }
        for (var c : List.of(cases.get(0), cases.get(1), cases.get(3)))
            out.add(new GuiPrototypes.Prototype(PREFIX + c.name() + "-tall", 720, 900, (d, s) -> draw(d, c, false), true));
        return out;
    }

    static EquipmentShape shape(Case c) {
        if (c.heater() == null) {
            var design = UnitDesign.of(Kind.KETTLE);
            int length = design.defaultLength(c.diameter(), EquipmentShape.Service.STEAM_GENERATOR);
            return EquipmentShape.unit(Kind.KETTLE, c.diameter(), length, Heading.NORTH, design.defaultSupport(c.diameter(), length))
                    .withService(EquipmentShape.Service.STEAM_GENERATOR);
        }
        var design = UnitDesign.of(Kind.SHELL_BOILER);
        return EquipmentShape.unit(Kind.SHELL_BOILER, c.diameter(), design.defaultLength(c.diameter()), Heading.NORTH, 0).withBoilerHeater(c.heater());
    }

    static final BoilerColumn.Units UNITS = new BoilerColumn.Units() {
        public String pressure(double pascals) { return PressureUnit.BAR.number(pascals); }
        public String pressureSymbol() { return "bar"; }
        public String temperature(double kelvin) { return DeviceMeters.value(kelvin - 273.15); }
        public String temperatureSymbol() { return "°C"; }
        public String number(double value) { return DeviceMeters.value(value); }
        public String flow(double kgPerSecond) { return DeviceMeters.value(3600 * kgPerSecond); }
        public String flowSymbol() { return "kg/h"; }
        public String itemName(String id) { return id.equals("minecraft:coal") ? "Coal" : id; }
    };

    /**
     * The published page of a 5 t/h shell boiler at its rated steam (1.389 kg/s, feed 1.442, blowdown 0.053), delivery 10 bar,
     * drum set 10.2 bar, its water at 2980 mg/kg; a kettle's at a fifth of it. {@code held}: a controller holds the drum set at
     * 10.1 bar and the target at 2500 mg/kg.
     */
    static FluidView.Boiler page(Case c, EquipmentShape shape) {
        var g = shape.fluidGeometry();
        double water = BoilerLaws.level(g), vapour = g.capacity() - water, levelSet = g.heightAt(water);
        double[] liquid = {0, 0, 0, 887 * water / .018, 0, 0, 0, 0}, steam = {0, 0, 0, 5.15 * vapour / .018, 0, 0, 0, 0};
        String heater = c.heater() == null ? "PROCESS" : c.heater().name();
        double share = c.heater() == null ? .2 : 1;
        boolean on = c.state() != State.OFF, relieving = c.state() == State.RELIEVING;
        return new FluidView.Boiler(heater, 1_000_000, 1_020_000, 1_122_000, 3000e-6, on, g.height(), levelSet,
                relieving ? 1_130_000.0 : 1_017_000.0, 453.4, levelSet, 1.389 * share, 1.442 * share, .053 * share,
                c.heater() == null ? null : on ? 3.26e6 : 0.0, 2980e-6, 12e-6,
                c.heater() != null ? 553.0 : null, 4.2, 4.2 / 60, BoilerLaws.resistance(4.2, 60), List.of(),
                c.held() ? new FluidView.BoilerHeld(1_010_000.0, 2500e-6) : null, new FluidView.BoilerInventory(liquid, steam),
                c.heater() == null ? null : switch (c.heater()) {
                    // 24 coal at 24 MJ, 12 MJ left in the burning one, the ash pit 35 % full; methane at 50 MJ/kg over the
                    // burner's 0.85, its buffer 60 % full; a 1.8 GJ store.
                    case SOLID -> new FluidView.BoilerSupply("minecraft:coal", 24, 24 * 24e6, 12e6, null, null, null, .35);
                    case FUEL -> new FluidView.BoilerSupply("", 0, 0, 0, 3.26e6 / .85 / 50e6, null, .6);
                    case ELECTRIC -> new FluidView.BoilerSupply("", 0, 0, 0, null, 1.8e9);
                }, relieving ? .42 : null);
    }

    /** The drum's view as the game publishes it: the page, its nozzles' samples by cell and face, its tank. */
    static FluidView view(Case c, EquipmentShape shape, FluidView.Boiler page) {
        var g = shape.fluidGeometry();
        var nozzles = new ArrayList<FluidView.VesselNozzle>();
        var all = shape.nozzles();
        for (var port : com.wormzjl.icheme.science.equipment.ShapeRasterizer.ports(shape)) {
            var role = all.get(port.nozzle()).role();
            var cell = port.cell();
            var face = direction(port.dx(), port.dy(), port.dz());
            var at = new com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position("minecraft:overworld", cell.x(), cell.y(), cell.z());
            double rate = switch (role) {
                case FEEDWATER, FEED -> page.feed();
                case VAPOUR_OUTLET -> page.steam();
                case DRAIN, LIQUID_OUTLET -> page.blowdown();
                case FUEL -> page.supply() == null || page.supply().fuelFlow() == null ? 0 : page.supply().fuelFlow();
                default -> 0;
            };
            boolean in = role == EquipmentShape.Role.FEEDWATER || role == EquipmentShape.Role.FEED || role == EquipmentShape.Role.FUEL;
            int phase = role == EquipmentShape.Role.VAPOUR_OUTLET ? 2 : 1;
            double[][] moles = {new double[8], new double[8], new double[8]};
            moles[phase][3] = rate / .018;
            var sample = new FluidView.Port(role.name(), in ? 378.15 : 453.4, 1_017_000.0, rate, moles, new double[3], null, null);
            boolean tube = role == EquipmentShape.Role.TUBE_INLET || role == EquipmentShape.Role.TUBE_OUTLET;
            if (tube) continue;
            nozzles.add(new FluidView.VesselNozzle(at, face, true, true, in ? sample : null, in ? null : sample));
        }
        var tank = new FluidView.Tank(g.height(), false, 0, 0, g.capacity(), page.pressure(), page.pressure(), g, null, List.copyOf(nozzles), null);
        return new FluidView(1, 0, 0, 0, "RUNNING", null, 0, List.of()).withTank(tank).withBoiler(page);
    }

    private static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction direction(int dx, int dy, int dz) {
        for (var d : com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.values())
            if (d.name().equals(dy < 0 ? "DOWN" : dy > 0 ? "UP" : dz < 0 ? "NORTH" : dz > 0 ? "SOUTH" : dx < 0 ? "WEST" : "EAST")) return d;
        throw new IllegalArgumentException();
    }

    static void draw(GuiPrototypes.Door d, Case c, boolean compact) {
        var t = GuiPrototypes.TEXTS;
        var shape = shape(c);
        var page = page(c, shape);
        var view = c.state() == State.WAITING ? null : view(c, shape, page);
        d.title(c.heater() == null ? "Kettle" : "Shell boiler");
        d.name("B-101", false);
        d.tabs(0, "Overview", "Datasheet");
        // The status line as the game words it: the engine's line, or an off drum's words (BoilerColumn.status).
        String engine = c.state() == State.WAITING ? "WAITING: the unit's first cycle" : "Running";
        String off = BoilerColumn.status(page, engine, t);
        d.status(off != null ? off : engine, c.state() == State.WAITING || off != null ? Palette.MUTED : Palette.ACCENT);
        if (c.canEdit()) d.footer(2, "Close", "Apply", "Mole", "°C", "bar", "/h");
        else d.footer(1, "Close", "Mole", "°C", "bar", "/h");
        var places = VesselOverview.boiler(d.w, d.h);
        if (places.compact()) {
            EquipmentOverviewPrototypes.tab(d, places.vesselTab(), t.get("overview.vessel"), true);
            EquipmentOverviewPrototypes.tab(d, places.readingsTab(), t.get("device_group.readings"), false);
        } else {
            var rows = new ArrayList<Column.Row>(BoilerColumn.rows(page, c.canEdit(), UNITS, t));
            rows.addAll(VesselOverview.accessories(c.canEdit(), null, 1_150_000.0, new FluidView.Relief(0, false),
                    PressureUnit.BAR, FlowRateUnit.PER_SECOND, t));
            rows.add(DeviceColumn.integrity(new DeviceColumn.Wall("98.0", "0.05", "620.0", "Uniform corrosion", "Carbon steel"), t));
            VesselOverviewRender.drawColumn(d, BoilerColumn.aligned(rows), places.readings(), Map.of("boiler_delivery", "10.00", "boiler_set", "10.20",
                    "boiler_tds", "3000", "relief", "11.50"), c.focus(), c.scroll());
        }
        // The game's path: BoilerOverviewData builds the figure from the shape and the view; the glass is the figure's well.
        var data = new BoilerOverviewData(shape, 0, 0, 0);
        var overview = data.view(view, 1_150_000, UNITS, t, GuiPrototypes.DIALOG);
        var glass = d.well(places.figure());
        BoilerFigure.draw(d.c, BoilerFigure.layout(glass, overview.figure(), d.m), null);
        drawComposition(d, page.drumState(shape.fluidGeometry(), WEIGHTS), page, places.composition(), places.compact(), c.heater() == null, c.state() == State.WAITING);
    }

    /** The composition glass: the drum's inventory, then the steam, the feed water and the blowdown streams. */
    private static void drawComposition(GuiPrototypes.Door d, FluidView.State drum, FluidView.Boiler page, Rect outer, boolean compact,
                                        boolean kettle, boolean waiting) {
        var t = GuiPrototypes.TEXTS;
        var glass = d.well(outer);
        String title = t.get("overview.composition");
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        var bounds = new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 21);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var units = new OperationColumn.Units(com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit.CELSIUS,
                PressureUnit.BAR, FlowRateUnit.PER_HOUR, false);
        var catalog = MaterialCatalog.bundled();
        var order = OperationReadouts.componentOrder(catalog);
        java.util.function.Function<String, String> names = id -> catalog.name(id).english().replace(" (estimated)", "");
        var cards = new ArrayList<CompositionCard<String, CompositionPhase>>();
        if (!waiting) {
            cards.add(OperationReadouts.vesselCard("inventory", t.get("overview.inventory"), true,
                    VesselComposition.inventory(drum, COMPONENTS, WEIGHTS), null, units, GuiPrototypes.DIALOG, names, order, compact));
            record Stream(String key, String name, int phase, double kgPerSecond, double temperature) {}
            for (var stream : List.of(new Stream("steam", "Steam", 2, page.steam(), 453.4), new Stream("feed", kettle ? "Feedwater" : "Feed water", 1, page.feed(), 378.15),
                    new Stream("blowdown", "Blowdown", 1, page.blowdown(), 453.4))) {
                double[][] rows = {new double[8], new double[8], new double[8]};
                rows[stream.phase()][3] = stream.kgPerSecond() / .018;
                cards.add(OperationReadouts.vesselCard(stream.key(), stream.name(), false,
                        VesselComposition.stream(rows, stream.temperature(), 1_017_000.0, COMPONENTS, WEIGHTS), null, units, GuiPrototypes.DIALOG, names, order, compact));
            }
        }
        var reading = CompositionCard.layout(cards, table.w(), d.m, compact || CompositionCard.compactFor(table.w()));
        var scroll = VesselOverviewRender.scroll(d, bounds, reading.height());
        d.c.clip(bounds);
        reading.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
        int y = outer.y() + 6, left = outer.x() + 7, right = outer.right() - 7;
        EquipmentOverviewPrototypes.tab(d, new Rect(left, y, 18, 16), "‹", false);
        EquipmentOverviewPrototypes.tab(d, new Rect(right - 18, y, 18, 16), "›", false);
    }

    static String name(Case c) {
        return c.name().toLowerCase(Locale.ROOT);
    }
}
