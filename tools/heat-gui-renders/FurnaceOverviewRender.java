import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.CompositionPhase;
import com.wormzjl.icheme.client.gui.common.DenseLabel;
import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.FurnaceFigure;
import com.wormzjl.icheme.client.gui.common.FurnaceOverview;
import com.wormzjl.icheme.client.gui.common.FurnaceStatus;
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
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The built furnace Overview with illustrative accepted readings for both coil entries. */
final class FurnaceOverviewRender {
    private static final String PREFIX = "furnace-overview-built-";
    private static final int MIN_WIDTH = FluidGuiLayout.imageWidth(320), MIN_HEIGHT = FluidGuiLayout.imageHeight(240);
    private static final double TARGET = 603.15;
    private static final List<String> COMPONENTS = List.of("N-decane", "N-dodecane");
    private static final List<Double> WEIGHTS = List.of(.14229, .17034);
    private static final OperationColumn.Units UNITS = OperationPrototypes.UNITS;

    private enum State {
        STOPPED, FIRING, FUEL_LIMITED;

        String fileName() { return name().toLowerCase(Locale.ROOT).replace('_', '-'); }
        boolean firing() { return this != STOPPED; }
    }

    private FurnaceOverviewRender() {}

    static List<GuiPrototypes.Prototype> sheets() {
        var sheets = new ArrayList<GuiPrototypes.Prototype>();
        for (var state : State.values()) {
            var kind = state == State.FIRING ? Kind.CABIN_HEATER : Kind.VERTICAL_HEATER;
            var other = kind == Kind.CABIN_HEATER ? Kind.VERTICAL_HEATER : Kind.CABIN_HEATER;
            sheets.add(sheet(state.fileName(), kind, state, 464, 254, true, false));
            sheets.add(sheet(state.fileName() + "-minimum", other, state, MIN_WIDTH, MIN_HEIGHT, true, false));
            sheets.add(sheet(state.fileName() + "-tall", other, state, 620, 540, state != State.FUEL_LIMITED, false));
        }
        sheets.add(sheet("firing-minimum-diagram", Kind.CABIN_HEATER, State.FIRING, MIN_WIDTH, MIN_HEIGHT, true, true));
        sheets.add(sheet("fuel-limited-minimum-diagram", Kind.VERTICAL_HEATER, State.FUEL_LIMITED, MIN_WIDTH, MIN_HEIGHT, true, true));
        return List.copyOf(sheets);
    }

    private static GuiPrototypes.Prototype sheet(String name, Kind kind, State state, int width, int height, boolean editor,
                                                   boolean diagram) {
        var shape = EquipmentShape.unit(kind, 5, kind == Kind.CABIN_HEATER ? 14 : 10, Heading.NORTH, 3);
        var view = acceptedView(state, kind == Kind.CABIN_HEATER ? Side.CONVECTION : Side.RADIANT);
        double ratedFiring = FurnaceOverview.ratedFiring(shape);
        return new GuiPrototypes.Prototype(PREFIX + name, width, height,
                (door, skin) -> draw(door, shape, view, state, ratedFiring, editor, diagram), !diagram);
    }

    private static FluidView acceptedView(State state, Side entry) {
        double fired = switch (state) {
            case STOPPED -> 0;
            case FIRING -> 4_500_000;
            case FUEL_LIMITED -> 2_400_000;
        };
        double bufferPressure = switch (state) {
            case STOPPED -> 0;
            case FIRING -> 400_000;
            case FUEL_LIMITED -> 225_000;
        };
        boolean limited = state == State.FUEL_LIMITED;
        double radiantOutlet = limited ? 550.15 : state.firing() ? TARGET : 478.15;
        double convectionOutlet = limited ? 452.15 : state.firing() ? 478.15 : 435.15;
        var radiantWall = new FluidView.Integrity(.14, .025, "sulfidation", 48_000.0, "chrome_steel");
        var convectionWall = new FluidView.Integrity(.05, 0, "", null, "chrome_steel");
        var radiant = new FluidView.Coil(state.firing() ? limited ? 1_350_000 : 2_800_000 : 0,
                .7 * fired, .00032, radiantWall);
        var convection = new FluidView.Coil(state.firing() ? limited ? 510_000 : 900_000 : 0,
                null, .00017, convectionWall);
        var ports = new ArrayList<FluidView.Port>();
        if (state.firing()) {
            ports.add(stream(Role.CONVECTION_INLET, 435.15, 700_000, 0, 0));
            ports.add(stream(Role.CONVECTION_OUTLET, convectionOutlet, 674_000, 0, 0));
            ports.add(stream(Role.RADIANT_INLET, convectionOutlet, 670_000, 0, 0));
            ports.add(stream(Role.RADIANT_OUTLET, radiantOutlet, 625_000, limited ? 16 : 24, limited ? 2 : 4));
        } else {
            // Convection has a published zero flow. The radiant loop is still awaiting a sample.
            ports.add(idle(Role.CONVECTION_INLET));
            ports.add(idle(Role.CONVECTION_OUTLET));
        }
        boolean ownRadiant = entry == Side.RADIANT;
        var own = ownRadiant ? radiant : convection;
        var partner = ownRadiant ? convection : radiant;
        var alarms = limited ? List.of("LOW FUEL") : List.<String>of();
        var fuel = new FluidView.Fuel(fired / 48e6, 48e6, fired, state.firing() ? 4_500_000 : 0,
                state.firing() ? limited ? 16_000 : 30_000 : 0, alarms, bufferPressure);
        double share = fired / 4_500_000;
        var heat = new FluidView.Heat("FIRED_HEATER", entry.name(), true, ownRadiant ? radiantOutlet : convectionOutlet,
                own.heatWatt(), null, null, share, TARGET, own.maximumWatt(), null,
                "burners", share, "NONE", ports, null, fuel)
                .withFouling(own.fouling()).withPartnerCoil(partner);
        String status = limited ? "STEADY / LOW FUEL" : state.firing() ? "STEADY" : "NO FLOW";
        double flow = state.firing() ? ports.getFirst().massFlow() : 0;
        double pressureDrop = state.firing() ? ownRadiant ? 45_000 : 26_000 : 0;
        return new FluidView(1, 0, 0, 0, status, null, flow, List.of(), pressureDrop, 1,
                List.of(), null, null, List.of(), null, heat, null).withIntegrity(own.wall(), null);
    }

    private static FluidView.Port stream(Role role, double temperature, double pressure, double vaporDecane, double vaporDodecane) {
        double decane = 32, dodecane = 23;
        double mass = decane * WEIGHTS.getFirst() + dodecane * WEIGHTS.getLast();
        var moles = new double[][]{{decane - vaporDecane, dodecane - vaporDodecane}, {0, 0}, {vaporDecane, vaporDodecane}};
        double gas = (vaporDecane + vaporDodecane) * 8.314 * temperature / pressure;
        double liquid = (mass - vaporDecane * WEIGHTS.getFirst() - vaporDodecane * WEIGHTS.getLast()) / 675;
        return new FluidView.Port(role.name(), temperature, pressure, mass, moles, new double[]{liquid, 0, gas});
    }

    private static FluidView.Port idle(Role role) {
        return new FluidView.Port(role.name(), null, null, 0, new double[3][COMPONENTS.size()], new double[3]);
    }

    private static void draw(GuiPrototypes.Door door, EquipmentShape shape, FluidView view, State state,
                             double ratedFiring, boolean editor, boolean diagram) {
        frame(door, shape.kind(), view, state, editor);
        var places = FurnaceOverview.layout(door.w, door.h);
        var texts = GuiPrototypes.TEXTS;
        if (places.compact()) {
            EquipmentOverviewPrototypes.tab(door, places.vesselTab(), texts.get("overview.diagram"), diagram);
            EquipmentOverviewPrototypes.tab(door, places.readingsTab(), texts.get("device_group.readings"), !diagram);
        }
        var roles = FurnaceFigure.roles(shape);
        var selected = diagram || door.end ? Role.RADIANT_OUTLET : roles.getFirst();
        if (!places.compact() || !diagram) drawReadings(door, places.readings(), view, state, ratedFiring, editor);
        if (!places.compact() || diagram) {
            var connections = roles.stream().map(role -> connection(view, role)).toList();
            var input = FurnaceOverview.figure(shape.kind(), connections, view, texts);
            var figure = FurnaceFigure.layout(door.well(places.figure()), input, door.c.measure());
            FurnaceFigure.draw(door.c, figure, selected.name());
        }
        drawComposition(door, places, view, roles, selected, diagram);
    }

    private static FurnaceFigure.Connection connection(FluidView view, Role role) {
        var port = FurnaceOverview.port(view, role);
        var flow = port == null ? FurnaceFigure.Flow.UNAVAILABLE : FurnaceFigure.Flow.at(role, port.massFlow());
        return new FurnaceFigure.Connection(role, flow, List.of(label(role)));
    }

    private static String label(Role role) {
        return GuiPrototypes.Door.tr("gui.icheme.vessel.role." + role.name().toLowerCase(Locale.ROOT));
    }

    private static void frame(GuiPrototypes.Door door, Kind kind, FluidView view, State state, boolean editor) {
        var texts = GuiPrototypes.TEXTS;
        String suffix = kind.name().toLowerCase(Locale.ROOT);
        String title = GuiPrototypes.Door.tr("gui.icheme.vessel.title." + suffix);
        door.strip = TitleStrip.placeKeys(door.w, 2, title, door.m);
        door.skin.title(door.c, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, door.strip.kind());
        var keys = FluidGuiLayout.titleKeys(door.w, true);
        door.skin.iconKey(door.c, keys.getFirst(), Skin.Icon.THEME, false);
        door.skin.iconKey(door.c, keys.getLast(), Skin.Icon.HELP, false);
        door.name(kind == Kind.CABIN_HEATER ? "H-102" : "H-101", editor);
        var tabs = FluidGuiLayout.tabs(door.w, 2);
        var overview = tabs.getFirst();
        var datasheet = tabs.getLast();
        EquipmentOverviewPrototypes.tab(door, new Rect(overview.x(), 29, overview.width(), 18), texts.get("overview"), true);
        EquipmentOverviewPrototypes.tab(door, new Rect(datasheet.x(), 29, datasheet.width(), 18), texts.get("datasheet"), false);
        var status = FurnaceStatus.read(view, state.firing(), UNITS.temperature(), texts);
        if (status != null) door.status(status.text(), status.warning() ? Palette.WARN : Palette.MUTED);
        door.skin.hDivider(door.c, 8, door.w - 8, door.h - 49);
        door.skin.softKeys(door.c, FluidGuiLayout.softKeys(door.w, door.h));
        String[] labels = {texts.get("close"), texts.get("apply"), texts.get("mole_basis_short"),
                UNITS.temperature().symbol(), UNITS.pressure().symbol(), UNITS.time().suffix()};
        var slots = FluidGuiLayout.footer(door.w);
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.get(i);
            var rect = new Rect(slot.x(), door.h - 27, slot.width(), 18);
            if (i >= 2) door.skin.softKey(door.c, rect, labels[i], false);
            else if (i == 0 || editor) door.skin.button(door.c, rect, labels[i], i == 1 ? Skin.Press.PRIMARY : Skin.Press.REST, false);
        }
    }

    private static void drawReadings(GuiPrototypes.Door door, Rect area, FluidView view, State state,
                                     double ratedFiring, boolean editor) {
        var controls = new FurnaceOverview.Controls(editor, state.firing(), UNITS.temperature());
        var rows = FurnaceOverview.rows(view, controls, UNITS.pressure(), UNITS.time(), ratedFiring, GuiPrototypes.TEXTS);
        var column = Column.place(rows, area.x(), area.y(), area.w(), door.m, Column.Metrics.COMPACT);
        int width = area.w();
        if (column.bounds().h() > area.h()) {
            width -= ScrollView.BAR + 4;
            column = Column.place(rows, area.x(), area.y(), width, door.m, Column.Metrics.COMPACT);
        }
        var clip = new Rect(area.x() - 2, area.y(), width + 4, area.h());
        var scroll = new ScrollView();
        scroll.layout(clip, area.x() + width + 3, column.bounds().h());
        if (door.end) scroll.scrollTo(scroll.max());
        door.c.clip(clip);
        column.draw(door.c, -scroll.offset(), door.skin);
        for (var placed : column.rows()) {
            if (placed.row() instanceof Column.Selector selector) {
                var slot = placed.slots().get(selector.key());
                if (scroll.visible(slot)) RotarySwitch.draw(door.c, door.skin, scroll.onScreen(slot), selector.state(false),
                        selector.off().text(), selector.on().text(), false);
            } else if (placed.row() instanceof Column.Field field) {
                var slot = placed.slots().get(field.key());
                String target = DeviceMeters.value(UNITS.temperature().display(view.heat().setPoint()));
                if (scroll.visible(slot)) door.skin.field(door.c, scroll.onScreen(slot), target, "", false);
            }
        }
        door.c.unclip();
        scroll.drawBar(door.c, door.skin);
    }

    private static void drawComposition(GuiPrototypes.Door door, VesselOverview.Layout places, FluidView view, List<Role> roles,
                                        Role selected, boolean phaseView) {
        var outer = places.composition();
        var glass = door.well(outer);
        String title = GuiPrototypes.TEXTS.get("overview.composition");
        door.c.text(title, glass.x() + (glass.w() - door.m.width(title)) / 2, glass.y() + 5, Palette.MUTED);
        var bounds = new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 21);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var catalog = MaterialCatalog.bundled();
        var model = DenseLabel.model(catalog);
        var order = OperationReadouts.componentOrder(catalog);
        var cards = new ArrayList<CompositionCard<String, CompositionPhase>>();
        for (var role : roles) {
            var port = FurnaceOverview.port(view, role);
            if (port == null && (role == Role.FUEL || role == Role.FLUE_GAS)) continue;
            var value = port == null ? null : VesselComposition.stream(port, COMPONENTS, WEIGHTS, model);
            var phase = phaseView && role == selected ? CompositionPhase.VAPOR : null;
            cards.add(OperationReadouts.vesselCard(role.name(), label(role), false, value, phase, UNITS, GuiPrototypes.DIALOG,
                    id -> {
                        var name = catalog.name(id);
                        return HeatDiagramRender.lang.getOrDefault(name.translationKey(), name.fallback());
                    }, order, places.compact()));
        }
        var layout = CompositionCard.layout(cards, table.w(), door.m, places.compact() || CompositionCard.compactFor(table.w()));
        var scroll = new ScrollView();
        scroll.layout(bounds, bounds.right() - ScrollView.BAR, layout.height());
        if (door.end) scroll.scrollTo(scroll.max());
        else if (phaseView) {
            int header = layout.headerOffset(selected.name(), table.h());
            scroll.scrollTo(layout.revealOffset(selected.name(), header, table.h()));
        }
        door.c.clip(bounds);
        layout.draw(door.c, table, scroll.offset(), door.m, door.skin, null);
        door.c.unclip();
        scroll.drawBar(door.c, door.skin);
        EquipmentOverviewPrototypes.tab(door, new Rect(outer.x() + 7, outer.y() + 6, 18, 16), "‹", false);
        EquipmentOverviewPrototypes.tab(door, new Rect(outer.right() - 25, outer.y() + 6, 18, 16), "›", false);
    }
}
