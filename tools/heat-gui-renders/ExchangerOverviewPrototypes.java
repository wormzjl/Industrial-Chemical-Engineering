import com.wormzjl.icheme.client.gui.common.CompositionCard;
import com.wormzjl.icheme.client.gui.common.CompositionPhase;
import com.wormzjl.icheme.client.gui.common.ExchangerFigure;
import com.wormzjl.icheme.client.gui.common.ExchangerOverview;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.OperationColumn;
import com.wormzjl.icheme.client.gui.common.OperationReadouts;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.VesselComposition;
import com.wormzjl.icheme.client.gui.common.VesselOverview;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitch;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.fluid.HeatUnit.Mode;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ExchangerPlantPorts;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The shipped Overview with illustrative results, plus the agreed construction design sheets. */
final class ExchangerOverviewPrototypes {
    private static final String DESIGN = "exchanger-overview-design-";
    private static final String BUILT = "exchanger-overview-built-";
    private static final int TUBE = ExchangerFigure.colour(Side.TUBE), SHELL = ExchangerFigure.colour(Side.SHELL);
    private static final int STEEL = 0xff32434d, EDGE = 0xff82959e;
    private static final int MIN_WIDTH = FluidGuiLayout.imageWidth(320), MIN_HEIGHT = FluidGuiLayout.imageHeight(240);
    private static final OperationColumn.Units UNITS = new OperationColumn.Units(TemperatureUnit.CELSIUS,
            PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, true);
    private static final List<String> COMPONENTS = List.of("N-decane", "N-dodecane", "N-tetradecane", "Water");
    private static final List<Double> WEIGHTS = List.of(.14229, .17034, .19839, .018015);
    private static final Map<String, Double> BOILING_POINT = Map.of(
            "N-decane", 447.3, "N-dodecane", 489.5, "N-tetradecane", 526.7, "Water", 373.15);

    private enum State {
        TUBE_AUTO, TUBE_DRY, SHELL_MANUAL, SHELL_DUTY, SHELL_REVERSED, NO_BYPASS;

        boolean paired() { return this != NO_BYPASS; }
    }

    private record Stream(Role role, Side side, boolean inlet, FluidView.Port port) {
        String suffix() { return role.name().toLowerCase(Locale.ROOT); }
        String name(boolean paired) {
            if (!paired) return GuiPrototypes.Door.tr("gui.icheme.vessel.role." + suffix());
            return ExchangerPlantPorts.Id.of(role).name() + " · "
                    + GuiPrototypes.Door.tr("gui.icheme.fluid.overview.exchanger." + suffix());
        }
        ExchangerFigure.Connection connection(boolean paired) {
            String label = paired ? name(true) : GuiPrototypes.Door.tr("gui.icheme.heat.port." + suffix());
            var flow = ExchangerFigure.Flow.at(inlet, port == null ? null : port.massFlow());
            return new ExchangerFigure.Connection(role.name(), side, inlet, flow, label, List.of(name(paired)), paired);
        }
    }

    private ExchangerOverviewPrototypes() {}

    static List<GuiPrototypes.Prototype> sheets() {
        return List.of(
                overview("tube-auto-standard", State.TUBE_AUTO, 464, 254, true, false),
                overview("tube-auto-minimum", State.TUBE_AUTO, MIN_WIDTH, MIN_HEIGHT, true, false),
                overview("tube-auto-minimum-diagram", State.TUBE_AUTO, MIN_WIDTH, MIN_HEIGHT, true, true),
                overview("shell-manual-tall", State.SHELL_MANUAL, 620, 470, true, false),
                // The whole pane in one view: Tube, Shell, the bypass, the side's control, Fouling and Corrosion.
                overview("shell-manual-full", State.SHELL_MANUAL, 620, 1000, true, false),
                // A side a column serves (owner, 2026-12-01: "Automatic for columns"): the column sets its flow.
                overview("shell-manual-column-served", State.SHELL_MANUAL, 620, 1000, true, false, true),
                overview("shell-duty-reader", State.SHELL_DUTY, 620, 470, false, false),
                overview("shell-reversed", State.SHELL_REVERSED, 464, 254, true, false),
                overview("tube-dry", State.TUBE_DRY, 464, 254, true, false),
                overview("no-bypass-waiting-and-idle", State.NO_BYPASS, 464, 254, false, false),
                constructionSheet(true),
                constructionSheet(false));
    }

    private static GuiPrototypes.Prototype overview(String name, State state, int width, int height, boolean editor, boolean diagram) {
        return overview(name, state, width, height, editor, diagram, false);
    }

    private static GuiPrototypes.Prototype overview(String name, State state, int width, int height, boolean editor, boolean diagram, boolean served) {
        return new GuiPrototypes.Prototype(BUILT + name, width, height, (d, skin) -> draw(d, state, editor, diagram, served, null), !diagram);
    }

    /**
     * An exchanger side's Overview with its own controller's tabs (control system brief 9, ControlPageSheets' sheet 15): on the
     * fitted shell side (SHELL_MANUAL), Overview | Datasheet | Control | Program, its status naming the controller whose order
     * is in force; on the tube side of an exchanger with no bypass (NO_BYPASS), Control and Program off, their hover saying why.
     */
    static void hosted(GuiPrototypes.Door d, boolean fitted) {
        var texts = GuiPrototypes.TEXTS;
        draw(d, fitted ? State.SHELL_MANUAL : State.NO_BYPASS, true, false, false,
                fitted ? texts.get("held", "TIC-0104", texts.get("status_base.local_steady")) : "");
    }

    private static void draw(GuiPrototypes.Door d, State state, boolean editor, boolean diagram, boolean served, String held) {
        {
            frame(d, state, editor, held);
            var places = ExchangerOverview.layout(d.w, d.h);
            var texts = GuiPrototypes.TEXTS;
            if (places.compact()) {
                EquipmentOverviewPrototypes.tab(d, places.readingsTab(), texts.get("device_group.readings"), !diagram);
                EquipmentOverviewPrototypes.tab(d, places.vesselTab(), texts.get("overview.diagram"), diagram);
            }
            var streams = streams(state);
            boolean inspectShell = state == State.SHELL_DUTY || state == State.SHELL_REVERSED || state == State.NO_BYPASS && d.end;
            var selected = inspectShell ? streams.getLast() : streams.getFirst();
            var trim = trim(state, editor);
            if (!places.compact() || !diagram) {
                // Both sides at their nozzles and the fitted side's whole stream (owner, 2026-12-01: individual sections).
                var input = new ExchangerOverview.Input(readings(streams, Side.TUBE, trim), readings(streams, Side.SHELL, trim),
                        trim == null ? null : stream(streams, trim.side()), trim, UNITS.temperature(), UNITS.pressure(), UNITS.time());
                readings(d, places.readings(), input, state, served);
            }
            if (!places.compact() || diagram) {
                var figure = new ExchangerFigure.Input(streams.stream().map(s -> s.connection(state.paired())).toList(), branch(trim));
                var drawing = ExchangerFigure.layout(d.well(places.figure()), figure, d.m);
                ExchangerFigure.draw(d.c, drawing, selected.role().name());
            }
            composition(d, places, streams, selected, diagram || state == State.SHELL_DUTY, state.paired());
            if (held != null && held.isEmpty()) {
                // The off tabs' hover, over the Control tab, as the game draws it.
                // Tooltip.create wraps at 170 px; the game keeps the hover on the screen.
                var lines = new ArrayList<String>();
                var line = new StringBuilder();
                for (var word : texts.get("control.no_bypass").split(" ")) {
                    if (line.length() > 0 && d.m.width(line + " " + word) > 170) { lines.add(line.toString()); line.setLength(0); }
                    if (line.length() > 0) line.append(' ');
                    line.append(word);
                }
                lines.add(line.toString());
                int wide = 0;
                for (var l : lines) wide = Math.max(wide, d.m.width(l));
                int x = Math.min(FluidGuiLayout.tabs(d.w, 4).get(2).x() + 6, d.w - wide - 8);
                GuiPrototypes.hover(d, String.join("\n", lines), x, 52);
            }
        }
    }

    /** The exchanger page's frame; {@code held} null for the page without its own controller's tabs (see {@link #hosted}). */
    private static void frame(GuiPrototypes.Door d, State state, boolean editor, String held) {
        var texts = GuiPrototypes.TEXTS;
        String title = GuiPrototypes.Door.tr("gui.icheme.vessel.title.exchanger");
        d.strip = TitleStrip.placeKeys(d.w, 2, title, d.m);
        d.skin.title(d.c, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, d.strip.kind());
        var keys = FluidGuiLayout.titleKeys(d.w, true);
        d.skin.iconKey(d.c, keys.getFirst(), Skin.Icon.THEME, false);
        d.skin.iconKey(d.c, keys.getLast(), Skin.Icon.HELP, false);
        d.name("E-104", editor);
        if (held == null) d.tabs(0, texts.get("overview"), texts.get("datasheet"));
        else {
            String[] names = {texts.get("overview"), texts.get("datasheet"), texts.get("control"), texts.get("program")};
            // FluidDeviceScreen's slots: FluidGuiLayout.tabs over the page's width.
            var slots = FluidGuiLayout.tabs(d.w, names.length);
            for (int i = 0; i < names.length; i++)
                d.skin.button(d.c, new Rect(slots.get(i).x(), 29, slots.get(i).width(), 18), names[i],
                        i == 0 ? Skin.Press.CURRENT : i >= 2 && held.isEmpty() ? Skin.Press.OFF : Skin.Press.REST, false);
        }
        d.status(held != null && !held.isEmpty() ? held : texts.get(state == State.NO_BYPASS ? "overview.no_flow" : "status_base.local_steady"), Palette.MUTED);
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - 49);
        d.skin.softKeys(d.c, FluidGuiLayout.softKeys(d.w, d.h));
        String[] labels = {texts.get("close"), texts.get("apply"), texts.get("mass_basis_short"),
                UNITS.temperature().symbol(), UNITS.pressure().symbol(), UNITS.time().suffix()};
        var slots = FluidGuiLayout.footer(d.w);
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.get(i);
            var box = new Rect(slot.x(), d.h - 27, slot.width(), 18);
            if (i >= 2) d.skin.softKey(d.c, box, labels[i], false);
            else if (i == 0 || editor) d.skin.button(d.c, box, labels[i], i == 1 ? Skin.Press.PRIMARY : Skin.Press.REST, false);
        }
    }

    private static List<Stream> streams(State state) {
        boolean idle = state == State.NO_BYPASS, reverse = state == State.SHELL_REVERSED;
        return List.of(stream(Role.TUBE_OUTLET, Side.TUBE, false, idle ? null : 6.0, 146.8, 428_000),
                stream(Role.TUBE_INLET, Side.TUBE, true, idle ? null : 6.0, 102.0, 450_000),
                stream(Role.SHELL_INLET, Side.SHELL, true, idle ? 0 : reverse ? -11.5 : 11.5,
                        reverse ? 151.1 : 164.0, reverse ? 1_078_000 : 1_100_000),
                stream(Role.SHELL_OUTLET, Side.SHELL, false, idle ? 0 : reverse ? -11.5 : 11.5,
                        reverse ? 164.0 : 151.1, reverse ? 1_100_000 : 1_078_000));
    }

    private static Stream stream(Role role, Side side, boolean inlet, Double flow, double celsius, double pressure) {
        if (flow == null) return new Stream(role, side, inlet, null);
        var moles = new double[3][COMPONENTS.size()];
        double mass = Math.abs(flow);
        var volumes = new double[3];
        if (side == Side.TUBE) {
            moles[0][0] = .32 * mass / WEIGHTS.get(0);
            moles[0][1] = .43 * mass / WEIGHTS.get(1);
            moles[0][2] = .25 * mass / WEIGHTS.get(2);
            volumes[0] = mass / 720;
        } else {
            moles[1][3] = mass / WEIGHTS.get(3);
            volumes[1] = mass / 920;
        }
        var port = new FluidView.Port(role.name(), flow == 0 ? null : celsius + 273.15,
                flow == 0 ? null : pressure, flow, moles, volumes);
        return new Stream(role, side, inlet, port);
    }

    private static ExchangerOverview.Trim trim(State state, boolean editor) {
        var texts = GuiPrototypes.TEXTS;
        return switch (state) {
            case TUBE_AUTO -> new ExchangerOverview.Trim(Side.TUBE, editor, true, Mode.OUTLET_TEMPERATURE,
                    1.08, .18, .57, null, .79);
            case TUBE_DRY -> new ExchangerOverview.Trim(Side.TUBE, editor, false, Mode.OFF, 0.0, 0.0, .21,
                    texts.get("overview.exchanger.status.dry"), .84);
            case SHELL_MANUAL -> new ExchangerOverview.Trim(Side.SHELL, editor, false, Mode.OFF, 2.3, .2, .71, null, .66);
            case SHELL_DUTY -> new ExchangerOverview.Trim(Side.SHELL, editor, true, Mode.DUTY, 2.3, .2, 1.0,
                    texts.get("overview.exchanger.status.fully_open"), .42);
            case SHELL_REVERSED -> new ExchangerOverview.Trim(Side.SHELL, editor, false, Mode.OFF, -1.08, null, .57,
                    texts.get("overview.exchanger.status.reversed"), .82);
            case NO_BYPASS -> null;
        };
    }

    /** The whole stream of the fitted side: its flow at the inlet tee, its mixed product's temperature. */
    private static ExchangerOverview.Stream stream(List<Stream> streams, Side side) {
        var inlet = streams.stream().filter(s -> s.side() == side && s.inlet()).findFirst().orElseThrow().port();
        var outlet = streams.stream().filter(s -> s.side() == side && !s.inlet()).findFirst().orElseThrow().port();
        return new ExchangerOverview.Stream(inlet == null ? null : Math.abs(inlet.massFlow()),
                outlet == null || outlet.massFlow() == 0 ? null : outlet.temperature());
    }

    /**
     * A side at its nozzles. On the fitted side the sheet's samples are the tees': the passage takes the feed less the branch,
     * and leaves at the temperature that mixes with the branch to the product's ({@code (F T2 - B T1) / (F - B)}).
     */
    private static ExchangerOverview.Readings readings(List<Stream> streams, Side side, ExchangerOverview.Trim trim) {
        var inlet = streams.stream().filter(s -> s.side() == side && s.inlet()).findFirst().orElseThrow().port();
        var outlet = streams.stream().filter(s -> s.side() == side && !s.inlet()).findFirst().orElseThrow().port();
        boolean sampled = inlet != null && outlet != null;
        boolean flowing = sampled && inlet.massFlow() != 0;
        Double pressureDrop = null;
        if (flowing) pressureDrop = inlet.massFlow() > 0 ? inlet.pressure() - outlet.pressure() : outlet.pressure() - inlet.pressure();
        var wall = new FluidView.Integrity(.012, .05, "sulfidation", null, "carbon_steel");
        Double flow = inlet == null ? null : Math.abs(inlet.massFlow());
        Double out = outlet == null ? null : outlet.temperature();
        if (trim != null && trim.side() == side && flow != null && trim.bypassFlow() != null && flow > trim.bypassFlow() && out != null && inlet.temperature() != null) {
            double branch = trim.bypassFlow(), passage = flow - branch;
            out = (flow * out - branch * inlet.temperature()) / passage;
            flow = passage;
        }
        return new ExchangerOverview.Readings(inlet == null ? null : inlet.temperature(), out, flow,
                sampled ? (flowing ? side == Side.TUBE ? 630_000.0 : -630_000.0 : 0.0) : null,
                pressureDrop, sampled ? .00018 : null, sampled ? wall : null);
    }

    /**
     * The tube side's controls as the game builds an exchanger's (feed only: its bypass is the fitted trim's): on a feed ratio,
     * or, {@code served}, the water of a column's condenser, whose flow the column sets.
     */
    private static HeatControlColumn.Input tubeSide(boolean served) {
        var ports = List.of(new FluidView.Port("TUBE_INLET", 375.15, 428_000., 6.0, new double[3][0], new double[3]),
                new FluidView.Port("TUBE_OUTLET", 419.95, 406_000., 6.0, new double[3][0], new double[3]),
                new FluidView.Port("SHELL_INLET", 437.15, 1_100_000., 11.5, new double[3][0], new double[3]),
                new FluidView.Port("SHELL_OUTLET", 424.25, 1_078_000., 11.5, new double[3][0], new double[3]));
        var heat = new FluidView.Heat("EXCHANGER", "TUBE", true, 419.95, 630_000, null, null, null, null, null, null)
                .with(served ? "column_valve" : "feed_valve", null, "NONE", ports, new FluidView.Lines("COMPLETE", 0, List.of()));
        var mode = served ? HeatUnit.Mode.OFF : HeatUnit.Mode.RATIO;
        return new HeatControlColumn.Input(heat, new HeatUnit.Control(mode, .52, 0, 0), true, true, mode, true, UNITS.temperature(),
                UNITS.pressure(), UNITS.time(), null, true);
    }

    private static ExchangerFigure.Branch branch(ExchangerOverview.Trim trim) {
        if (trim == null) return null;
        return new ExchangerFigure.Branch(trim.side(), ExchangerFigure.Flow.at(true, trim.bypassFlow()),
                List.of("Exchanger inlet nozzle"), List.of("Exchanger outlet nozzle"),
                List.of("Inlet tee"), List.of("Outlet tee"), List.of("Bypass control valve"), List.of("Bypass flowmeter"),
                List.of("CV1 · Exchanger inlet valve"));
    }

    private static void readings(GuiPrototypes.Door d, Rect area, ExchangerOverview.Input input, State state, boolean served) {
        // The side's controls under its readings and trim (batch 2026-11-28-old-gui-removal, Control A), as the game builds them.
        var rows = com.wormzjl.icheme.client.gui.common.HeatControlColumn.overview(ExchangerOverview.rows(input, GuiPrototypes.TEXTS),
                tubeSide(served), GuiPrototypes.TEXTS);
        var column = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT);
        int width = area.w();
        if (column.bounds().h() > area.h()) {
            width -= ScrollView.BAR + 4;
            column = Column.place(rows, area.x(), area.y(), width, d.m, Column.Metrics.COMPACT);
        }
        var clip = new Rect(area.x() - 2, area.y(), width + 4, area.h());
        var scroll = new ScrollView();
        scroll.layout(clip, area.x() + width + 3, column.bounds().h());
        if (d.end) scroll.scrollTo(scroll.max());
        d.c.clip(clip);
        column.draw(d.c, -scroll.offset(), d.skin);
        for (var placed : column.rows()) {
            if (placed.row() instanceof Column.Selector selector) {
                var slot = placed.slots().get(selector.key());
                boolean pending = state == State.TUBE_AUTO && d.w == MIN_WIDTH;
                if (scroll.visible(slot)) RotarySwitch.draw(d.c, d.skin, scroll.onScreen(slot), selector.state(pending),
                        selector.off().text(), selector.on().text(), false);
            } else if (placed.row() instanceof Column.Field field) {
                var slot = placed.slots().get(field.key());
                String target = switch (field.key()) {
                    case "trimTemperature" -> "148.0";
                    case "trimDuty" -> "630.0";
                    case "heatTemperature" -> "45.0";
                    case "heatDuty" -> "500.0";
                    case "lowLimit" -> "";
                    default -> "20.0";
                };
                if (scroll.visible(slot)) d.skin.field(d.c, scroll.onScreen(slot), target, "", false);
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

    private static void composition(GuiPrototypes.Door d, VesselOverview.Layout places, List<Stream> streams, Stream selected,
                                    boolean phaseView, boolean paired) {
        var outer = places.composition();
        var glass = d.well(outer);
        center(d, GuiPrototypes.TEXTS.get("overview.composition"), glass.x() + glass.w() / 2, glass.y() + 5, Palette.MUTED);
        var bounds = new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, glass.h() - 21);
        var table = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        var cards = streams.stream().map(stream -> {
            var sample = stream.port() == null ? null : VesselComposition.stream(stream.port(), COMPONENTS, WEIGHTS, null);
            CompositionPhase phase = phaseView && stream == selected
                    ? stream.side() == Side.TUBE ? CompositionPhase.ORGANIC : CompositionPhase.AQUEOUS : null;
            return OperationReadouts.vesselCard(stream.role().name(), stream.name(paired), false, sample, phase, UNITS,
                    GuiPrototypes.DIALOG, id -> id, Comparator.comparingDouble(BOILING_POINT::get), places.compact())
                    .withHeaderColour(ExchangerFigure.colour(stream.side()));
        }).toList();
        var layout = CompositionCard.layout(cards, table.w(), d.m, places.compact() || CompositionCard.compactFor(table.w()));
        var scroll = new ScrollView();
        scroll.layout(bounds, bounds.right() - ScrollView.BAR, layout.height());
        if (d.end) scroll.scrollTo(scroll.max());
        else {
            int header = layout.headerOffset(selected.role().name(), table.h());
            scroll.scrollTo(phaseView ? layout.revealOffset(selected.role().name(), header, table.h()) : header);
        }
        d.c.clip(bounds);
        layout.draw(d.c, table, scroll.offset(), d.m, d.skin, null);
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
        EquipmentOverviewPrototypes.tab(d, new Rect(outer.x() + 7, outer.y() + 6, 18, 16), "‹", false);
        EquipmentOverviewPrototypes.tab(d, new Rect(outer.right() - 25, outer.y() + 6, 18, 16), "›", false);
    }

    private static GuiPrototypes.Prototype constructionSheet(boolean tube) {
        String side = tube ? "tube" : "shell";
        return new GuiPrototypes.Prototype(DESIGN + "construction-" + side, 464, 254, (d, skin) -> construction(d, tube));
    }

    private static void construction(GuiPrototypes.Door d, boolean tube) {
        d.title("Shell-and-tube exchanger");
        d.name(tube ? "E-104" : "E-105", true);
        d.column(List.of(GuiPrototypes.Door.group("Bypass piping", null,
                        new Column.Choice("None", null, false, "none"),
                        new Column.Choice("Tube side", null, tube, "tube"),
                        new Column.Choice("Shell side", null, !tube, "shell")),
                GuiPrototypes.Door.group("Exchanger", null,
                        new Column.Setting("shell", "Shell ID", "1.50", "m", null, true),
                        new Column.Setting("length", "Tube length", "6.00", "m", null, true),
                        new Column.Setting("support", "Support", "2.00", "m", null, true))),
                10, 38, 148, java.util.Map.of());
        d.footer(2, "Back", "Build");
        var glass = d.well(new Rect(166, 37, 290, d.h - 80));
        elevation(d, glass, glass.y() + 50, tube);
        footprint(d, glass, glass.y() + 127, tube);
    }

    private static void elevation(GuiPrototypes.Door d, Rect area, int y, boolean tube) {
        int left = area.x() + 58, right = area.right() - 32;
        int colour = tube ? TUBE : SHELL;
        int bottom = left + (tube ? 18 : 55), top = tube ? bottom : right - 19;
        int lowerReturn = bottom + 21, upperReturn = tube ? left + 94 : right - 47;
        body(d, left, right, y, 22);
        line(d, colour, top, y - 28, top, y - 11);
        line(d, colour, bottom, y + 11, bottom, y + 27);
        line(d, colour, top, y - 22, upperReturn, y - 22, upperReturn, y + 4,
                lowerReturn, y + 4, lowerReturn, y + 22, bottom, y + 22);
        d.c.fill(top - 1, y - 23, top + 2, y - 20, colour);
        d.c.fill(bottom - 1, y + 21, bottom + 2, y + 24, colour);
        int valve = (lowerReturn + upperReturn) / 2 - 8;
        valve(d, valve, y + 4, true, colour);
        d.c.outline(valve + 12, y, 8, 9, colour);
        arrow(d, top, y - 25, tube, colour);
        arrow(d, bottom, y + 25, tube, colour);
        d.c.text(tube ? "Tube side elevation" : "Shell side elevation", area.x() + 9, y - 46, colour);
        d.c.text(tube ? "In" : "Out", bottom + 5, y + 23, colour);
        d.c.text(tube ? "Out" : "In", top + 5, y - 34, colour);
        d.c.text("Valve + meter", valve - 12, y + 12, Palette.TEXT);
    }

    private static void footprint(GuiPrototypes.Door d, Rect area, int y, boolean tube) {
        int left = area.x() + 58, right = area.right() - 32;
        int colour = tube ? TUBE : SHELL;
        d.c.hLine(area.x() + 8, area.right() - 9, y - 36, Palette.LINE);
        d.c.text("Plan view", area.x() + 9, y - 29, Palette.MUTED);
        d.c.fill(left, y - 9, right, y + 10, STEEL);
        d.c.outline(left, y - 9, right - left, 19, EDGE);
        d.c.vLine(left + 23, y - 9, y + 10, EDGE);
        d.c.vLine(right - 7, y - 9, y + 10, EDGE);
        center(d, "Channel", left - 23, y - 4, Palette.MUTED);
        center(d, "Rear", right + 15, y - 4, Palette.MUTED);
        int rail = y + (tube ? -19 : 19);
        int edge = y + (tube ? -9 : 9);
        int start = left + (tube ? 18 : 55), end = tube ? left + 94 : right - 19;
        line(d, colour, start, edge, start, rail, end, rail);
        if (tube) {
            d.c.text("Inlet and outlet align in plan", left + 4, y + 19, Palette.MUTED);
        } else {
            line(d, colour, end, rail, end, edge);
        }
    }

    private static void arrow(GuiPrototypes.Door d, int x, int y, boolean up, int colour) {
        int tail = y + (up ? 3 : -3);
        line(d, colour, x - 2, tail, x, y, x + 2, tail);
    }

    private static void body(GuiPrototypes.Door d, int left, int right, int y, int height) {
        int half = height / 2;
        d.c.fill(left, y - half, right, y + half, STEEL);
        d.c.outline(left, y - half, right - left, height, EDGE);
        d.c.vLine(left + 23, y - half, y + half, EDGE);
        d.c.vLine(right - 7, y - half, y + half, EDGE);
        d.c.fill(left + 25, y + half, left + 30, y + half + 5, EDGE);
        d.c.fill(right - 22, y + half, right - 17, y + half + 5, EDGE);
    }

    private static void valve(GuiPrototypes.Door d, int x, int y, boolean horizontal, int colour) {
        d.c.fill(x - 4, y - 4, x + 5, y + 5, 0xff131a1e);
        if (horizontal) {
            line(d, colour, x - 4, y - 3, x + 4, y + 3, x + 4, y - 3, x - 4, y + 3, x - 4, y - 3);
        } else {
            line(d, colour, x - 3, y - 4, x + 3, y + 4, x - 3, y + 4, x + 3, y - 4, x - 3, y - 4);
        }
    }

    private static void line(GuiPrototypes.Door d, int colour, int... points) {
        var painter = new FlowsheetPainter(d.c, 0, 0, 1, 1);
        for (int i = 2; i < points.length; i += 2)
            painter.line(points[i - 2], points[i - 1], points[i], points[i + 1], colour);
    }

    private static void center(GuiPrototypes.Door d, String text, int x, int y, int colour) {
        d.c.text(text, x - d.m.width(text) / 2, y, colour);
    }
}
