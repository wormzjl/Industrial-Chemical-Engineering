import com.wormzjl.icheme.client.gui.common.BoundaryFigure;
import com.wormzjl.icheme.client.gui.common.BoundaryFigure.Connection;
import com.wormzjl.icheme.client.gui.common.BoundaryFigure.Face;
import com.wormzjl.icheme.client.gui.common.BoundaryFigure.Flow;
import com.wormzjl.icheme.client.gui.common.BoundaryFigure.Kind;
import com.wormzjl.icheme.client.gui.common.BoundaryOverview;
import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.ConverterDoor;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.OperationColumn;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.VesselComposition;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitch;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Illustrative accepted samples on the boundary equipment's shipped Overview builders. */
final class BoundaryOverviewRender {
    private static final String PREFIX = "boundary-overview-built-";
    private static final List<String> COMPONENTS = List.of("Methane", "Nitrogen", "Oxygen", "Argon", "CarbonDioxide", "Water", "N-hexane");
    private static final List<Double> WEIGHTS = List.of(.01604, .02801, .03200, .03995, .04401, .01802, .08618);
    private static final int MIN_WIDTH = FluidGuiLayout.imageWidth(320), MIN_HEIGHT = FluidGuiLayout.imageHeight(240);

    private BoundaryOverviewRender() {}

    static List<GuiPrototypes.Prototype> sheets() {
        var sheets = new ArrayList<GuiPrototypes.Prototype>();
        for (var kind : Kind.values()) {
            String name = kind.name().toLowerCase(Locale.ROOT).replace('_', '-');
            sheets.add(sheet(name, kind, 464, 254, true, false));
            sheets.add(sheet(name + "-minimum", kind, MIN_WIDTH, MIN_HEIGHT, true, false));
        }
        sheets.add(sheet("generator-reader", Kind.GENERATOR, MIN_WIDTH, MIN_HEIGHT, false, true));
        sheets.add(sheet("steel-stack-tall", Kind.STEEL_CHIMNEY, 720, 540, false, false));
        sheets.add(waitingSheet("steel-stack-waiting", 464, 254, false));
        sheets.add(waitingSheet("steel-stack-waiting-minimum", MIN_WIDTH, MIN_HEIGHT, false));
        sheets.add(waitingSheet("steel-stack-waiting-minimum-readings", MIN_WIDTH, MIN_HEIGHT, true));
        return sheets;
    }

    private static GuiPrototypes.Prototype waitingSheet(String name, int width, int height, boolean showReadings) {
        return new GuiPrototypes.Prototype(PREFIX + name, width, height, (d, skin) -> drawWaitingStack(d, showReadings), false);
    }

    private static void drawWaitingStack(GuiPrototypes.Door d, boolean showReadings) {
        var texts = GuiPrototypes.TEXTS;
        var units = OperationPrototypes.UNITS;
        var kind = Kind.STEEL_CHIMNEY;
        var places = BoundaryOverview.layout(d.w, d.h);
        d.title(title(kind));
        d.name("", true);
        tabs(d, texts.get("overview"), texts.get("datasheet"));
        d.status(texts.get("waiting"), Palette.MUTED);
        footer(d, true, units);
        if (places.compact()) {
            EquipmentOverviewPrototypes.tab(d, places.vesselTab(), texts.get("overview.diagram"), !showReadings);
            EquipmentOverviewPrototypes.tab(d, places.readingsTab(), texts.get("device_group.readings"), showReadings);
        }
        if (!places.compact() || showReadings) {
            var rows = BoundaryOverview.waitingRows(kind, units.temperature(), units.pressure(), units.time(), texts);
            drawReadingColumn(d, places.readings(), rows, Map.of(), false);
        }
        if (!showReadings) {
            var figure = new BoundaryFigure.Input(kind, List.of(), List.of(), false, List.of());
            BoundaryFigure.draw(d.c, BoundaryFigure.layout(d.well(places.figure()), figure, d.m), null);
        }
        var glass = d.well(places.composition());
        String title = texts.get("overview.composition");
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        d.c.text(texts.get("overview.waiting"), glass.x() + 6, glass.y() + 24, Palette.MUTED);
    }

    private static GuiPrototypes.Prototype sheet(String name, Kind kind, int width, int height, boolean editor, boolean readings) {
        return new GuiPrototypes.Prototype(PREFIX + name, width, height, (d, skin) -> draw(d, kind, editor, readings), true);
    }

    private static void draw(GuiPrototypes.Door d, Kind kind, boolean editor, boolean showReadings) {
        var texts = GuiPrototypes.TEXTS;
        boolean stack = kind == Kind.FLARE || kind == Kind.STEEL_CHIMNEY || kind == Kind.BRICK_CHIMNEY;
        boolean generator = kind == Kind.GENERATOR, settings = editor && (generator || kind == Kind.VOID || stack);
        boolean idle = kind == Kind.BRICK_CHIMNEY;
        boolean pending = generator && settings;
        Face face = switch (kind) {
            case GENERATOR, GAS_INTAKE -> Face.EAST;
            case VOID, FLARE, WATER_INTAKE -> Face.WEST;
            case LIQUID_HOPPER, BRICK_CHIMNEY -> Face.NORTH;
            case WASTE_OUTFALL, STEEL_CHIMNEY -> Face.SOUTH;
        };
        Flow flow = switch (kind) {
            case GENERATOR, GAS_INTAKE, WATER_INTAKE, LIQUID_HOPPER -> Flow.OUT;
            case BRICK_CHIMNEY -> Flow.IDLE;
            default -> Flow.IN;
        };
        var connections = new ArrayList<>(List.of(connection(face, flow)));
        if (generator) {
            connections.add(connection(Face.NORTH, Flow.IDLE));
            connections.add(connection(Face.WEST, Flow.UNAVAILABLE));
        }
        var instruments = kind == Kind.LIQUID_HOPPER
                ? List.of(new BoundaryFigure.Instrument("FT", List.of("FT-102", "Flowmeter"))) : List.<BoundaryFigure.Instrument>of();
        String status = switch (kind) {
            case FLARE -> "Flaring";
            case BRICK_CHIMNEY -> "No draft";
            default -> texts.get("flowing");
        };
        var figure = new BoundaryFigure.Input(kind, connections, instruments, !idle, List.of(status));
        d.title(title(kind));
        d.name(stack ? "FL-101" : "B-101", settings);
        if (stack) tabs(d, texts.get("overview"), texts.get("datasheet"));
        else if (generator && editor) tabs(d, texts.get("overview"), texts.get("overview.recipe"), texts.get("solids"));
        else tabs(d, texts.get("overview"));
        d.status(status, idle ? Palette.WARN : Palette.MUTED);

        var units = new OperationColumn.Units(OperationPrototypes.UNITS.temperature(), OperationPrototypes.UNITS.pressure(),
                OperationPrototypes.UNITS.time(), stack);
        footer(d, settings, units);
        var places = BoundaryOverview.layout(d.w, d.h);
        if (places.compact()) {
            EquipmentOverviewPrototypes.tab(d, places.vesselTab(), texts.get("overview.diagram"), !showReadings);
            EquipmentOverviewPrototypes.tab(d, places.readingsTab(), texts.get("device_group.readings"), showReadings);
        }
        var amounts = rates(kind);
        double t = temperature(kind), p = generator ? 228_000 : 101_325;
        var sample = VesselComposition.stream(amounts, idle ? null : t, idle || stack ? null : p, COMPONENTS, WEIGHTS);
        if (!places.compact() || showReadings)
            drawReadings(d, kind, places.readings(), settings, pending, sample, amounts, t, p, units);
        if (!showReadings) {
            var layout = BoundaryFigure.layout(d.well(places.figure()), figure, d.m);
            String selected = (d.end ? connections.getLast() : connections.getFirst()).key();
            BoundaryFigure.draw(d.c, layout, selected);
        }
        drawComposition(d, places, connections, sample, units, flow == Flow.OUT);
    }

    private static void tabs(GuiPrototypes.Door d, String... texts) {
        var slots = FluidGuiLayout.tabs(d.w, texts.length);
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.get(i);
            d.skin.button(d.c, new Rect(slot.x(), 29, slot.width(), 18), texts[i], i == 0 ? Skin.Press.CURRENT : Skin.Press.REST, false);
        }
    }

    private static void footer(GuiPrototypes.Door d, boolean apply, OperationColumn.Units units) {
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - 49);
        d.skin.softKeys(d.c, FluidGuiLayout.softKeys(d.w, d.h));
        var texts = GuiPrototypes.TEXTS;
        String[] labels = {texts.get("close"), texts.get("apply"), texts.get(units.mass() ? "mass_basis_short" : "mole_basis_short"),
                units.temperature().symbol(), units.pressure().symbol(), units.time().suffix()};
        var slots = FluidGuiLayout.footer(d.w);
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.get(i);
            var rect = new Rect(slot.x(), d.h - 27, slot.width(), 18);
            if (i >= 2) d.skin.softKey(d.c, rect, labels[i], false);
            else if (i == 0 || apply) d.skin.button(d.c, rect, labels[i], i == 1 ? Skin.Press.PRIMARY : Skin.Press.REST, false);
        }
    }

    private static String title(Kind kind) {
        String base = "block.icheme.", equipment = "gui.icheme.vessel.title.";
        return GuiPrototypes.Door.tr(switch (kind) {
            case GENERATOR -> base + "fluid_generator";
            case VOID -> base + "fluid_void";
            case GAS_INTAKE -> base + "gas_intake";
            case WATER_INTAKE -> base + "water_intake";
            case LIQUID_HOPPER -> base + "liquid_hopper";
            case WASTE_OUTFALL -> base + "waste_outfall";
            case FLARE -> equipment + "flare_stack";
            case STEEL_CHIMNEY -> equipment + "steel_stack";
            case BRICK_CHIMNEY -> equipment + "brick_chimney";
        });
    }

    private static Connection connection(Face face, Flow flow) {
        String key = face.name().toLowerCase(Locale.ROOT);
        String label = face.name().substring(0, 1);
        return new Connection(key, face, flow, label, List.of(key));
    }

    private static double[][] rates(Kind kind) {
        double[][] rates = new double[3][COMPONENTS.size()];
        switch (kind) {
            case GENERATOR, VOID -> { rates[2][0] = 9.2; rates[2][1] = .8; }
            case GAS_INTAKE -> { rates[2][1] = 7.81; rates[2][2] = 2.10; rates[2][3] = .09; }
            case WATER_INTAKE, WASTE_OUTFALL -> rates[1][5] = 24;
            case LIQUID_HOPPER -> rates[0][6] = 6.4;
            case FLARE -> { rates[2][0] = 80; rates[2][1] = 10; rates[2][4] = 3; }
            case STEEL_CHIMNEY -> { rates[2][1] = 140; rates[2][2] = 11; rates[2][4] = 18; rates[2][5] = 8; }
            case BRICK_CHIMNEY -> { }
        }
        return rates;
    }

    private static double temperature(Kind kind) {
        return switch (kind) {
            case STEEL_CHIMNEY -> 438.15;
            case WATER_INTAKE -> 286.15;
            default -> 298.15;
        };
    }

    private static void drawReadings(GuiPrototypes.Door d, Kind kind, Rect area, boolean edit, boolean pending,
                                     VesselComposition sample, double[][] amounts, double temp, double pressure, OperationColumn.Units units) {
        double mass = sample.mass();
        boolean source = kind == Kind.GENERATOR || kind == Kind.GAS_INTAKE || kind == Kind.WATER_INTAKE || kind == Kind.LIQUID_HOPPER;
        var subtype = source ? TopologyCompiler.Kind.GENERATOR : TopologyCompiler.Kind.VOID;
        var state = new FluidView.State(pressure, temp, 1, mass, new double[3], amounts, SolidInventory.EMPTY, 1);
        var view = new FluidView(1, 0, 0, 0, "Steady", state, source ? mass : -mass, List.of());
        var lead = List.<Column.Row>of();
        switch (kind) {
            case FLARE -> view = view.withFlare(new FluidView.Flare(mass, 64.19e6, 30.12e6, 2160, 2.4, 90.8e6, .3, "FLARING"));
            case STEEL_CHIMNEY -> view = view.withChimney(new FluidView.Chimney(mass, 0, temp, 14.2, 0, 105, 1.1, "FLOWING"));
            case BRICK_CHIMNEY -> view = view.withChimney(new FluidView.Chimney(0, 0, temp, 0, 0, 0, 2, "NO DRAFT"));
            case LIQUID_HOPPER -> {
                var input = new ConverterDoor.Input(false, ConverterDoor.Mode.TO_ICHEME, "L/min", "60", "60", "—", List.of(),
                        new ConverterDoor.Tank(.45, "45", "450 L"), "N-hexane", null, "icheme:hexane", false, List.of(), "50.4", "to_icheme");
                lead = ConverterDoor.plant(input, GuiPrototypes.TEXTS, false);
            }
            default -> { }
        }
        var data = new DeviceMeters.Data(subtype, view, COMPONENTS, WEIGHTS, true, null, false, List.of());
        var meters = new DeviceMeters(data, null, DeviceMeters.PhaseRatioBasis.VOLUME,
                units.temperature(), units.pressure(), units.time(), units.mass(), GuiPrototypes.TEXTS);
        var input = new DeviceColumn.Input(subtype, edit, kind == Kind.GENERATOR, !pending, units.pressure().symbol(),
                units.temperature().symbol(), units.time().suffix(), DeviceColumn.Valve.NONE, null, false, null,
                null, lead, null, meters.meters());
        var rows = BoundaryOverview.rows(input, null, GuiPrototypes.TEXTS);
        var values = Map.of("pressure", units.pressure().number(pressure),
                "temperature", DeviceMeters.value(units.temperature().display(temp)));
        drawReadingColumn(d, area, rows, values, pending);
    }

    private static void drawReadingColumn(GuiPrototypes.Door d, Rect area, List<Column.Row> rows,
                                          Map<String, String> values, boolean pending) {
        var column = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT);
        if (column.bounds().h() > area.h())
            column = Column.place(rows, area.x(), area.y(), area.w() - ScrollView.BAR - 4, d.m, Column.Metrics.COMPACT);
        var scroll = scroll(d, area, column.bounds().h());
        d.c.clip(area);
        column.draw(d.c, -scroll.offset(), d.skin);
        for (var placed : column.rows()) {
            if (placed.row() instanceof Column.Field field) {
                var slot = placed.slots().get(field.key());
                if (scroll.visible(slot)) d.skin.field(d.c, scroll.onScreen(slot), values.getOrDefault(field.key(), ""), "", false);
            } else if (placed.row() instanceof Column.Selector selector) {
                var slot = placed.slots().get(selector.key());
                if (scroll.visible(slot)) RotarySwitch.draw(d.c, d.skin, scroll.onScreen(slot), selector.state(pending),
                        selector.off().text(), selector.on().text(), false);
            }
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static void drawComposition(GuiPrototypes.Door d, VesselOverview.Layout places, List<Connection> connections,
                                        VesselComposition flowing, OperationColumn.Units units, boolean source) {
        var outer = places.composition();
        var glass = d.well(outer);
        var texts = GuiPrototypes.TEXTS;
        String title = texts.get("overview.composition");
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        var bounds = new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 21);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var catalog = MaterialCatalog.bundled();
        var order = OperationReadouts.componentOrder(catalog);
        var idle = VesselComposition.stream(new double[3][COMPONENTS.size()], null, null, COMPONENTS, WEIGHTS);
        var cards = connections.stream().map(connection -> {
            String key = connection.key();
            String face = texts.get("overview.face." + key);
            var sample = switch (connection.flow()) {
                case IN, OUT, BOTH -> flowing;
                case IDLE -> idle;
                case UNAVAILABLE -> null;
            };
            String label = texts.get(source ? "overview.boundary_outlet" : "overview.boundary_inlet", face);
            return OperationReadouts.vesselCard(key, label, false, sample, null, units, GuiPrototypes.DIALOG,
                    id -> {
                        var name = catalog.name(id);
                        return HeatDiagramRender.lang.getOrDefault(name.translationKey(), name.fallback());
                    }, order, places.compact());
        }).toList();
        var reading = CompositionCard.layout(cards, table.w(), d.m, places.compact() || CompositionCard.compactFor(table.w()));
        var scroll = scroll(d, bounds, reading.height());
        d.c.clip(bounds);
        reading.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
        if (connections.size() > 1) {
            int y = outer.y() + 6;
            EquipmentOverviewPrototypes.tab(d, new Rect(outer.x() + 7, y, 18, 16), "‹", false);
            EquipmentOverviewPrototypes.tab(d, new Rect(outer.right() - 25, y, 18, 16), "›", false);
        }
    }

    private static ScrollView scroll(GuiPrototypes.Door d, Rect area, int height) {
        var view = new ScrollView();
        view.layout(area, area.right() - ScrollView.BAR, height);
        if (d.end) view.scrollTo(view.max());
        return view;
    }
}
