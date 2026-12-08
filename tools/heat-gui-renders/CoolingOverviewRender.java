import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.CompositionPhase;
import com.wormzjl.icheme.client.gui.common.CoolingFigure;
import com.wormzjl.icheme.client.gui.common.CoolingFigure.Connection;
import com.wormzjl.icheme.client.gui.common.CoolingFigure.Flow;
import com.wormzjl.icheme.client.gui.common.CoolingFigure.Kind;
import com.wormzjl.icheme.client.gui.common.CoolingOverview;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.OperationColumn;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.VesselComposition;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitch;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort;
import com.wormzjl.icheme.science.fluid.network.TowerExchange;
import com.wormzjl.icheme.science.fluid.network.TowerTransfer;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The cooling equipment Overview builders with illustrative accepted readings. */
final class CoolingOverviewRender {
    private static final String PREFIX = "cooling-overview-built-";
    private static final int MIN_WIDTH = FluidGuiLayout.imageWidth(320), MIN_HEIGHT = FluidGuiLayout.imageHeight(240);

    private CoolingOverviewRender() {}

    private record Stream(String key, String label, FluidView.Port port) {
        Connection connection(boolean inlet) {
            return new Connection(key, inlet, inlet ? Flow.IN : Flow.OUT, List.of(label));
        }
    }

    private record Sample(EquipmentShape.Kind equipment, String tag, FluidView view, HeatUnit.Control airControl,
                          List<String> components, List<Double> weights, Stream inlet, Stream outlet,
                          CoolingFigure.Input figure) {
        boolean tower() { return view.tower() != null; }
    }

    static List<GuiPrototypes.Prototype> sheets() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (var kind : Kind.values()) {
            String name = kind.name().toLowerCase(Locale.ROOT).replace('_', '-');
            out.add(sheet(name, kind, 464, 254, true, false));
            out.add(sheet(name + "-minimum", kind, MIN_WIDTH, MIN_HEIGHT, true, false));
            out.add(sheet(name + "-minimum-readings", kind, MIN_WIDTH, MIN_HEIGHT, true, true));
        }
        out.add(sheet("air-cooler-tall", Kind.AIR_COOLER, 620, 540, true, false));
        out.add(sheet("induced-tower-tall", Kind.INDUCED_TOWER, 620, 540, true, false));
        out.add(sheet("natural-tower-reader", Kind.NATURAL_TOWER, 720, 540, false, false));
        return List.copyOf(out);
    }

    private static GuiPrototypes.Prototype sheet(String name, Kind kind, int width, int height, boolean editor, boolean readings) {
        return new GuiPrototypes.Prototype(PREFIX + name, width, height,
                (d, skin) -> draw(d, kind == Kind.AIR_COOLER ? airCooler() : tower(kind), editor, readings), height <= 254);
    }

    private static Stream stream(String key, String role, String label, double temp, double pressure, double flow,
                                 double[][] amounts, double[] volumes) {
        return new Stream(key, GuiPrototypes.Door.tr("gui.icheme.vessel.role." + label),
                new FluidView.Port(role, temp, pressure, flow, amounts, volumes));
    }

    private static Sample airCooler() {
        double[][] amounts = {{45, 15}, {0, 0}, {0, 0}};
        double mass = 45 * .08618 + 15 * .1002;
        var inlet = stream("process_inlet", "PROCESS_INLET", "process_inlet", 338.15, 280_000, mass, amounts, new double[]{.0083, 0, 0});
        var outlet = stream("process_outlet", "PROCESS_OUTLET", "process_outlet", 317.15, 273_300, mass, amounts, new double[]{.0081, 0, 0});
        var control = new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 313.15, 0, 1);
        var heat = new FluidView.Heat("AIR_COOLER", "PROCESS", false, outlet.port().temperature(), -247_000,
                .84, 3270.0, null, null, null, null, "fans", .84, "NONE", List.of(inlet.port(), outlet.port()), null)
                .withFouling(.00021).withConductance(14_200.0, 18_000.0);
        var view = new FluidView(1, 0, 0, 0, "STEADY", null, mass, List.of(), 6700.0, 1.0,
                List.of(), null, null, List.of(), null, heat, null).withPower(new FluidView.Power(3270, 164, .64, "POWERED"));
        var figure = new CoolingFigure.Input(Kind.AIR_COOLER, List.of(inlet.connection(true), outlet.connection(false)),
                Double.NaN, List.of(), null, true);
        return new Sample(EquipmentShape.Kind.AIR_COOLER, "AC-101", view, control,
                List.of("N-hexane", "N-heptane"), List.of(.08618, .1002), inlet, outlet, figure);
    }

    private static Sample tower(Kind kind) {
        boolean induced = kind == Kind.INDUCED_TOWER;
        var equipment = induced ? EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER : EquipmentShape.Kind.NATURAL_DRAFT_COOLING_TOWER;
        var spec = induced ? CoolingTower.induced(8, 2, 1, 1).withControl(CoolingTower.Mode.TARGET_TEMPERATURE, .7, 303.15)
                : CoolingTower.natural(40);
        double flow = induced ? 120 : 560;
        double loss = induced ? .6 : 5.6;
        double waterWeight = .018015;
        double basinShare = induced ? .62 : .71;
        double basinVolume = spec.basinVolume() * basinShare;
        double basinMass = 995 * basinVolume;
        double feedTemp = induced ? 312.15 : 313.15;
        double basinTemp = induced ? 304.65 : 304.05;
        double pressure = CoolingTower.PRESSURE;
        double basinLevel = CoolingTower.BASIN_DEPTH * basinShare;
        double outletPressure = pressure + basinLevel * 9.81 * 995;
        var inlet = stream("water_inlet", "SPRAY", "hot_water_inlet", feedTemp, 112_000.0, flow,
                new double[][]{{0}, {flow / waterWeight}, {0}}, new double[]{0, flow / 995, 0});
        double outletFlow = flow - loss;
        var outlet = stream("water_outlet", "LIQUID", "cold_water_outlet", basinTemp, outletPressure, outletFlow,
                new double[][]{{0}, {outletFlow / waterWeight}, {0}}, new double[]{0, outletFlow / 995, 0});
        var state = new FluidView.State(pressure, basinTemp, basinVolume, basinMass, new double[]{0, basinVolume, 0},
                new double[][]{{0}, {basinMass / waterWeight}, {0}}, SolidInventory.EMPTY, spec.basinVolume());
        var nozzles = List.of(
                new FluidView.VesselNozzle(new Position("minecraft:overworld", 0, 7, 0), Direction.WEST, true, true, inlet.port(), null),
                new FluidView.VesselNozzle(new Position("minecraft:overworld", 8, 0, 0), Direction.EAST, true, true, null, outlet.port()));
        var geometry = VesselGeometry.prism(spec.basinVolume(), CoolingTower.BASIN_DEPTH);
        var tank = new FluidView.Tank(CoolingTower.BASIN_DEPTH, true, 0, 0, spec.basinVolume(), pressure, outletPressure,
                geometry, null, nozzles);
        double speed = induced ? .79 : 0;
        double fan = spec.fanPower(speed);
        double fillOutletTemp = basinTemp + .2;
        double duty = flow * 4180 * (feedTemp - fillOutletTemp);
        var transfer = new TowerTransfer.Result(fillOutletTemp, new double[]{loss}, duty, duty + loss * 127_000,
                induced ? 80 : 750, fan, speed, basinTemp + 1, .025);
        var rates = new TowerExchange.Rates(transfer, flow * 4180 * .2, feedTemp, flow, "RUNNING");
        var connections = List.of(
                new FluidView.Outlet(2, Direction.WEST, PhasePort.SPRAY, -flow, -flow / waterWeight, FluidView.Outlet.NONE, 0),
                new FluidView.Outlet(3, Direction.EAST, PhasePort.LIQUID, outletFlow, outletFlow / waterWeight, 1, 0));
        var view = new FluidView(1, 0, 0, 0, "STEADY", state, flow, List.of(), null, 1.0,
                List.of(), null, null, connections, tank, null, new FluidView.Tower(spec, rates,
                // WP8: the water treatment of the tower's last cycle; the fan tower's target held by a controller, with an alarm.
                new FluidView.TowerWater(550e-6, induced ? 1200e-6 : null, induced ? 1190e-6 : 548e-6, loss * 1.4, loss * .4,
                        induced ? List.of("HIGH_TDS") : List.of())));
        if (induced) view = view.withPower(new FluidView.Power(fan, fan / 20, .81, "POWERED"));
        var texts = GuiPrototypes.TEXTS;
        var level = new CoolingFigure.Instrument("LT", List.of(texts.get("body_level") + " LT-101", DeviceMeters.quantity(basinLevel, "m")));
        var figure = new CoolingFigure.Input(kind, List.of(inlet.connection(true), outlet.connection(false)),
                basinLevel / CoolingTower.BASIN_HEIGHT,
                List.of(texts.get("overview.basin_inventory")), level, true);
        return new Sample(equipment, induced ? "CT-101" : "CT-102", view, null,
                List.of("Water"), List.of(waterWeight), inlet, outlet, figure);
    }

    private static void draw(GuiPrototypes.Door d, Sample sample, boolean editor, boolean showReadings) {
        var texts = GuiPrototypes.TEXTS;
        var units = new OperationColumn.Units(OperationPrototypes.UNITS.temperature(), OperationPrototypes.UNITS.pressure(),
                OperationPrototypes.UNITS.time(), sample.tower());
        frame(d, sample, editor, units);
        var places = CoolingOverview.layout(d.w, d.h);
        if (places.compact()) {
            EquipmentOverviewPrototypes.tab(d, places.vesselTab(), texts.get("overview.diagram"), !showReadings);
            EquipmentOverviewPrototypes.tab(d, places.readingsTab(), texts.get("device_group.readings"), showReadings);
        }
        String selected = d.end ? sample.outlet().key() : sample.tower() ? CoolingFigure.BASIN : sample.inlet().key();
        if (!places.compact() || showReadings) drawReadings(d, sample, places.readings(), editor, units);
        if (!places.compact() || !showReadings) {
            var drawing = CoolingFigure.layout(d.well(places.figure()), sample.figure(), d.m);
            CoolingFigure.draw(d.c, drawing, selected);
        }
        drawComposition(d, sample, places, units);
    }

    private static void frame(GuiPrototypes.Door d, Sample sample, boolean editor, OperationColumn.Units units) {
        var texts = GuiPrototypes.TEXTS;
        String suffix = sample.equipment().name().toLowerCase(Locale.ROOT);
        String title = GuiPrototypes.Door.tr("gui.icheme.vessel.title." + suffix);
        d.strip = TitleStrip.placeKeys(d.w, 2, title, d.m);
        d.skin.title(d.c, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, d.strip.kind());
        var keys = FluidGuiLayout.titleKeys(d.w, true);
        d.skin.iconKey(d.c, keys.getFirst(), Skin.Icon.THEME, false);
        d.skin.iconKey(d.c, keys.getLast(), Skin.Icon.HELP, false);
        d.name(sample.tag(), editor);
        d.status(texts.get("status_base.local_steady"), Palette.MUTED);
        var tabs = FluidGuiLayout.tabs(d.w, 2);
        EquipmentOverviewPrototypes.tab(d, new Rect(tabs.getFirst().x(), 29, tabs.getFirst().width(), 18), texts.get("overview"), true);
        EquipmentOverviewPrototypes.tab(d, new Rect(tabs.getLast().x(), 29, tabs.getLast().width(), 18), texts.get("datasheet"), false);
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - 49);
        d.skin.softKeys(d.c, FluidGuiLayout.softKeys(d.w, d.h));
        String[] labels = {texts.get("close"), texts.get("apply"), texts.get(units.mass() ? "mass_basis_short" : "mole_basis_short"),
                units.temperature().symbol(), units.pressure().symbol(), units.time().suffix()};
        var slots = FluidGuiLayout.footer(d.w);
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.get(i);
            var rect = new Rect(slot.x(), d.h - 27, slot.width(), 18);
            if (i >= 2) d.skin.softKey(d.c, rect, labels[i], false);
            else if (i == 0 || editor) d.skin.button(d.c, rect, labels[i], i == 1 ? Skin.Press.PRIMARY : Skin.Press.REST, false);
        }
    }

    private static void drawReadings(GuiPrototypes.Door d, Sample sample, Rect area, boolean editor, OperationColumn.Units units) {
        var subtype = sample.tower() ? TopologyCompiler.Kind.RESERVOIR : TopologyCompiler.Kind.HEAT_SIDE;
        var data = new DeviceMeters.Data(subtype, sample.view(), sample.components(), sample.weights(), true,
                sample.airControl(), sample.tower(), List.of());
        var meters = new DeviceMeters(data, null, DeviceMeters.PhaseRatioBasis.VOLUME, units.temperature(), units.pressure(),
                units.time(), units.mass(), GuiPrototypes.TEXTS);
        CoolingOverview.AirControls air = null;
        DeviceColumn.TowerControl tower = null;
        Map<String, String> drafts = Map.of();
        String unit = units.temperature().symbol();
        if (sample.airControl() != null) {
            air = new CoolingOverview.AirControls(editor, true, unit);
            drafts = Map.of("heatTemperature", temperature(sample.airControl().target(), units));
        } else if (sample.view().tower().specification().draft() == CoolingTower.Draft.INDUCED) {
            var spec = sample.view().tower().specification();
            var setPoint = temperature(spec.setPoint(), units);
            tower = new DeviceColumn.TowerControl(editor, setPoint, unit);
            drafts = Map.of("towerTemperature", setPoint);
        }
        var treatment = sample.view().tower() == null ? null : sample.view().tower().water();
        CoolingOverview.WaterControls water = null;
        if (treatment != null) {
            water = new CoolingOverview.WaterControls(editor, treatment.alarms().stream()
                    .map(a -> HeatDiagramRender.tr("gui.icheme.control.alarm." + a.toLowerCase(java.util.Locale.ROOT))).toList());
            drafts = new java.util.HashMap<>(drafts);
            drafts.put(CoolingOverview.TOWER_TDS, DeviceMeters.value(1e6 * treatment.target()));
        }
        var rows = CoolingOverview.rows(sample.equipment(), meters, air, tower, null, water, GuiPrototypes.TEXTS);
        int height = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT).bounds().h();
        int width = height > area.h() ? area.w() - ScrollView.BAR - 4 : area.w();
        var column = Column.place(rows, area.x(), area.y(), width, d.m, Column.Metrics.COMPACT);
        var scroll = scroll(d, area, column.bounds().h());
        d.c.clip(area);
        column.draw(d.c, -scroll.offset(), d.skin);
        for (var placed : column.rows()) {
            if (placed.row() instanceof Column.Field field) {
                var slot = placed.slots().get(field.key());
                if (scroll.visible(slot)) d.skin.field(d.c, scroll.onScreen(slot), drafts.getOrDefault(field.key(), ""), "", false);
            } else if (placed.row() instanceof Column.Selector selector) {
                var slot = placed.slots().get(selector.key());
                if (scroll.visible(slot)) RotarySwitch.draw(d.c, d.skin, scroll.onScreen(slot), selector.state(false),
                        selector.off().text(), selector.on().text(), false);
            } else if (placed.row() instanceof Column.Buttons buttons) {
                for (var button : buttons.buttons()) {
                    var slot = placed.slots().get(button.key());
                    var press = button.latched() ? Skin.Press.CURRENT : button.active() ? Skin.Press.REST : Skin.Press.OFF;
                    if (scroll.visible(slot)) d.skin.button(d.c, scroll.onScreen(slot), button.text(), press, false);
                }
            }
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static String temperature(double kelvin, OperationColumn.Units units) {
        return DeviceMeters.value(units.temperature().display(kelvin));
    }

    private static void drawComposition(GuiPrototypes.Door d, Sample sample, VesselOverview.Layout places, OperationColumn.Units units) {
        var outer = places.composition();
        var glass = d.well(outer);
        var texts = GuiPrototypes.TEXTS;
        String title = texts.get("overview.composition");
        d.c.text(title, glass.x() + (glass.w() - d.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        var bounds = new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 21);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var catalog = MaterialCatalog.bundled();
        var cards = new ArrayList<CompositionCard<String, CompositionPhase>>();
        if (sample.tower()) cards.add(card(CoolingFigure.BASIN, texts.get("overview.basin_inventory"), true,
                VesselComposition.inventory(sample.view().state(), sample.components(), sample.weights()), units, catalog, places.compact())
                .withoutPressure());
        cards.add(streamCard(sample, sample.inlet(), true, units, catalog, places.compact()));
        cards.add(streamCard(sample, sample.outlet(), false, units, catalog, places.compact()));
        var reading = CompositionCard.layout(cards, table.w(), d.m, places.compact() || CompositionCard.compactFor(table.w()));
        var scroll = scroll(d, bounds, reading.height());
        d.c.clip(bounds);
        reading.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
        EquipmentOverviewPrototypes.tab(d, new Rect(outer.x() + 7, outer.y() + 6, 18, 16), "‹", false);
        EquipmentOverviewPrototypes.tab(d, new Rect(outer.right() - 25, outer.y() + 6, 18, 16), "›", false);
    }

    private static CompositionCard<String, CompositionPhase> streamCard(Sample sample, Stream stream, boolean inlet,
            OperationColumn.Units units, MaterialCatalog catalog, boolean compact) {
        var composition = VesselComposition.stream(stream.port(), sample.components(), sample.weights(), null);
        String key = stream.key();
        String label = stream.label();
        if (sample.tower()) {
            key += inlet ? "/in" : "/out";
            label = GuiPrototypes.TEXTS.get(inlet ? "overview.direction_in" : "overview.direction_out", label);
        }
        return card(key, label, false, composition, units, catalog, compact);
    }

    private static CompositionCard<String, CompositionPhase> card(String key, String title,
            boolean inventory, VesselComposition value, OperationColumn.Units units, MaterialCatalog catalog, boolean compact) {
        return OperationReadouts.vesselCard(key, title, inventory, value, null, units, GuiPrototypes.DIALOG, id -> {
            var name = catalog.name(id);
            return HeatDiagramRender.lang.getOrDefault(name.translationKey(), name.fallback());
        }, OperationReadouts.componentOrder(catalog), compact);
    }

    private static ScrollView scroll(GuiPrototypes.Door d, Rect area, int height) {
        var view = new ScrollView();
        view.layout(area, area.right() - ScrollView.BAR, height);
        if (d.end) view.scrollTo(view.max());
        return view;
    }
}
