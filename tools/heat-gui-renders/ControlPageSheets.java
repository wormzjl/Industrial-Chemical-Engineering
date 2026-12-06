import com.wormzjl.icheme.client.gui.common.ControlColumns;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.MachineColumn;
import com.wormzjl.icheme.client.gui.common.MachineColumnSamples;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.control.BlockKinds;
import com.wormzjl.icheme.client.gui.control.ProgramDiagram;
import com.wormzjl.icheme.client.gui.control.ProgramDraft;
import com.wormzjl.icheme.client.gui.control.ProgramEditor;
import com.wormzjl.icheme.client.gui.control.ProgramPage;
import com.wormzjl.icheme.client.gui.control.ProgramPanel;
import com.wormzjl.icheme.client.gui.control.ProgramPickers;
import com.wormzjl.icheme.client.gui.control.ProgramReadings;
import com.wormzjl.icheme.client.gui.control.ProgramTemplates;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.client.gui.control.ProgramView;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.display.DisplayUnit;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The control box's Program page as shipped (batch 2026-12-01-control-system, brief 5 step 6): sheets 01 to 07 drawn through the
 * shipped classes ({@code ProgramPage}'s layout, keys and painting, {@code ProgramDiagram}, {@code ProgramPanel},
 * {@code ProgramPickers}, {@code ProgramTemplates}, {@code ControlColumns}), each page at 944 by 524, 624 by 344, 464 by 254 and
 * 320 by 240, light and dark. The widgets the screen makes of the keys and rows are drawn as the kit's skin draws them. The
 * scan's values and the names are illustrative. Run through {@code ControlPrototypes} (its {@code main} calls {@link #render}).
 */
final class ControlPageSheets {
    private ControlPageSheets() {}

    static final int[][] SIZES = {{944, 524}, {624, 344}, {464, 254}, {320, 240}};
    static final HeatControlColumn.Texts TEXTS = (key, a) -> HeatDiagramRender.tr("gui.icheme." + key, a);
    static final ProgramUnits UNITS = new ProgramUnits(DisplayUnit.TemperatureUnit.CELSIUS, DisplayUnit.PressureUnit.BAR, DisplayUnit.FlowRateUnit.PER_SECOND);

    static final UUID LEVEL = new UUID(1, 7), TEMP = new UUID(1, 3), P1 = new UUID(1, 21), P2 = new UUID(1, 22), FLOW = new UUID(1, 9);
    static final Map<UUID, String> READINGS = Map.of(LEVEL, "L-0007 Hot tank level", TEMP, "T-0003 Mix temperature", P1, "P-0021 Filter A in",
            P2, "P-0022 Filter A out", FLOW, "F-0009 Hot feed");
    static final Map<Long, String> HOSTS = Map.of(12L, "CV-0012", 31L, "XV-0031", 32L, "XV-0032", 40L, "CV-0040", 131L, "M-0031", 132L, "M-0032");

    static final ProgramDiagram.Names NAMES = new ProgramDiagram.Names() {
        public String reading(UUID tag) {
            return ProgramReadings.id(READINGS.getOrDefault(tag, "?"));
        }

        public String handle(ControlOutput output) {
            return HOSTS.getOrDefault(output.host(), "#" + output.host()) + " " + TEXTS.get(ProgramReadings.kindKey(output.kind()));
        }

        public String text(String key) {
            return TEXTS.get(key);
        }
    };

    /** What a page shows: the screen's state, as {@code ControlProgramPage} keeps it. */
    record Scene(String name, ProgramDraft draft, ProgramDraft running, Map<String, List<ProgramDiagram.Value>> values, boolean editor, String selected,
                 String picker, ProgramPage.Page sub, int family, int template, boolean dirty, String status, int tone, boolean fit) {}

    static void render(Path out) throws Exception {
        for (var size : SIZES) {
            int w = size[0], h = size[1];
            String px = w + "x" + h;
            boolean wide = w >= 640;
            SimulatorPrototypes.both(out, "01-program-" + px, w, h, (d, s) -> page(d, mix(true, wide ? "main" : null, null, 3)),
                    "Sheet 01, shipped: the Program page at " + px + ", a draft with one change (amber), the hold selected", notes01());
            SimulatorPrototypes.both(out, "02-program-logic-" + px, w, h, (d, s) -> page(d, logic()),
                    "Sheet 02, shipped: logic, the filter changeover at " + px + ", Reset selected", List.of(
                            "A state's wire is dashed, teal while on and grey while off. Reset is a Push block: Press sends one press, on for one scan."));
            SimulatorPrototypes.both(out, "03-reader-" + px, w, h, (d, s) -> page(d, reader()),
                    "Sheet 03, shipped: the reader's view at " + px, List.of(
                            "A player who may not build here reads the program: the panel shows its entries as lines, the palette and Apply are gone, every key that edits is off."));
            var simple = ControlColumns.layout(w + 8, h + 8, false);
            SimulatorPrototypes.both(out, "04-simple-" + px, simple.width(), simple.height(), (d, s) -> simple(d),
                    "Sheet 04, shipped: the Simple page at " + px + " with its page keys", List.of(
                            "The simple form keeps its column; its first row is the page keys. Program opens this loop as a draft (ProgramTemplates.loop) until the first Apply."));
            SimulatorPrototypes.both(out, "05-blocks-" + px, w, 30 + BlockKinds.Family.values().length * (paletteHeight(w, h) + 8), (d, s) -> blocks(d, w, h),
                    "Sheet 05, shipped: the palette's families at " + px, List.of(
                            "The palette at this window's size, each family in its own strip. Below 640 wide the tiles lose their names; below 512 the family key steps. A tile whose sign is its name shows it once."));
            SimulatorPrototypes.both(out, "05-table-" + px, w, h, (d, s) -> page(d, table()),
                    "Sheet 05, shipped: a Table block selected at " + px, List.of(
                            "A table's points are typed and shown in the client's units, each column by its dimension: x by what is wired to its input, y by its output; kept in SI."));
            SimulatorPrototypes.both(out, "07-full-" + px, w, h, (d, s) -> page(d, full()),
                    "Sheet 07, shipped: a full program of " + Program.LIMIT + " blocks, fitted, at " + px, List.of(
                            "Eight loops of sixteen blocks: a reading through lines and sums to a handle, each sum taking the loop above. Fit shows it whole, below the wheel's least zoom where it must: an overview with no text, a block at least 4 px wide."));
            SimulatorPrototypes.both(out, "06-pickers-" + px, w, h, (d, s) -> page(d, mix(false, "level", "reading", 0)),
                    "Sheet 06, shipped: the reading picker at " + px, List.of(
                            "The panel lists the readings this box's data cables reach, filtered by what they read. A handle another box holds is listed with its holder and cannot be chosen."));
            SimulatorPrototypes.both(out, "06-pickers-handle-" + px, w, h, (d, s) -> page(d, mix(false, "out", "handle", 3)),
                    "Sheet 06, shipped: the output picker at " + px, List.of());
            SimulatorPrototypes.both(out, "07-templates-" + px, w, h, (d, s) -> page(d, templates()),
                    "Sheet 07, shipped: the Templates page at " + px, List.of(
                            "Use replaces the draft with the template, one undo step. The yellow parts are still to pick; Apply refuses until each is picked."));
        }
        valveSheets(out);
        driveSheets(out);
        heatMoverSheets(out);
        templateSheets(out);
    }

    /**
     * Sheet 07 per template (brief 22 step 5): each template as Use leaves it, its parts picked and a value on every output, at
     * 464 by 254 and 320 by 240 at zoom 1 (the view's own), light and dark: every output wire shows its value
     * ({@code ProgramDiagramTest.everyTemplatesOutputWiresShowTheirValuesAt464}).
     */
    static void templateSheets(Path out) throws Exception {
        for (var t : ProgramTemplates.Template.values())
            for (int[] size : new int[][]{{464, 254}, {320, 240}}) {
                int w = size[0], h = size[1];
                String px = w + "x" + h;
                SimulatorPrototypes.both(out, "07-template-" + t.name().toLowerCase(java.util.Locale.ROOT) + "-" + px, w, h,
                        (d, s) -> page(d, template(t)), "Sheet 07, shipped: the " + TEXTS.get(t.key()) + " template at " + px + ", zoom 1", List.of());
            }
    }

    /** Template {@code t} picked (readings and handles from this sheet's lists), a value on every output, at zoom 1. */
    static Scene template(ProgramTemplates.Template t) {
        var e = new ProgramEditor(ProgramTemplates.of(t));
        boolean states = t == ProgramTemplates.Template.FILTER || t == ProgramTemplates.Template.CUTOFF;
        UUID[] tags = {TEMP, FLOW, LEVEL, P1, P2};
        long[] hosts = {12, 40, 31, 32};
        int ti = 0, hi = 0;
        for (var id : e.draft().unpicked()) {
            if (e.draft().node(id).block() instanceof Block.Tag tag) e.pickTag(id, tags[ti++ % tags.length], tag.dimension());
            else e.pickHandle(id, ControlOutput.of(hosts[hi++ % hosts.length], states ? ControlOutput.Kind.VALVE_SWITCH : ControlOutput.Kind.VALVE_MASS_FLOW));
        }
        var d = e.draft();
        var v = new HashMap<String, List<ProgramDiagram.Value>>();
        for (var node : d.nodes()) {
            var b = node.block();
            var list = new ArrayList<ProgramDiagram.Value>();
            for (int i = 0; i < b.outputs(); i++) {
                Dimension dim = b instanceof Block.Tag g ? g.dimension() : b instanceof Block.Constant c ? c.dimension()
                        : b instanceof Block.Entry n ? n.dimension() : b instanceof Block.Hold o ? o.out()
                        : b instanceof Block.Compare || b instanceof Block.Latch || b instanceof Block.Not || b instanceof Block.Push ? Dimension.STATE : Dimension.MASS_FLOW;
                double x = b instanceof Block.Constant c ? c.value() : b instanceof Block.Entry n ? n.value() : switch (dim) {
                    case TEMPERATURE -> 351.65; case PRESSURE -> 2.85e5; case LEVEL_SHARE -> 46.2; case FRACTION -> .62; case STATE -> 1;
                    default -> 4.12;
                };
                list.add(new ProgramDiagram.Value(x, true, dim));
            }
            v.put(node.id(), list);
        }
        return new Scene(TEXTS.get(t.key()), d, d, v, true, null, null, ProgramPage.Page.PROGRAM, 0, 0, false,
                "CONTROLLING. " + TEXTS.get(ProgramPage.KEY + "count", d.nodes().size(), Program.LIMIT), Palette.ACCENT, false);
    }

    /**
     * Sheet 15 (brief 9 step 6): a heat side's and an in-line pump's three tabs, Overview | Control | Program, at 464 by 254 and
     * 320 by 240. The heat side's Overview is the exchanger page (ExchangerOverviewPrototypes.hosted) on its fitted shell side,
     * and the tube side of an exchanger with no bypass, its tabs off; the pump's is FluidDeviceScreen's door column (DeviceColumn).
     * Control and Program are the control panel screen on the host's own controller, titled by its kind.
     */
    static void heatMoverSheets(Path out) throws Exception {
        for (var size : new int[][] {{464, 254}, {320, 240}}) {
            int w = size[0], h = size[1];
            String px = w + "x" + h;
            SimulatorPrototypes.both(out, "15-heat-overview-" + px, w, h, (d, s) -> ExchangerOverviewPrototypes.hosted(d, true),
                    "Sheet 15, shipped: an exchanger's fitted shell side at " + px + ", its own controller holding the bypass", List.of(
                            "An exchanger side with its bypass fitted, an air cooler and a kettle's tubes gain Control and Program. The trim's own fields are the HAND values: they act again when the order goes."));
            SimulatorPrototypes.both(out, "15-heat-no-bypass-" + px, w, h, (d, s) -> ExchangerOverviewPrototypes.hosted(d, false),
                    "Sheet 15, shipped: the tube side of an exchanger with no bypass at " + px + ", its tabs off", List.of(
                            "No actuator on this side: Control and Program are off, their hover saying why. A side a running column works shows the reserved hover the same way."));
            var simple = ControlColumns.layout(w + 8, h + 8, false);
            SimulatorPrototypes.both(out, "15-heat-control-" + px, simple.width(), simple.height(), (d, s) -> driveControl(d, "control.built_in.heat",
                            new ControlColumns.View(true, "°C", "", false, "E-104 Shell outlet temperature", "45.2", "E-104 " + TEXTS.get(ProgramReadings.kindKey(ControlOutput.Kind.HEAT_OUTLET)),
                                    TEXTS.get("control.mode." + ProgramPage.mode(List.of("AUTO"))) + ". CONTROLLING", false, ControlColumns.Variable.TEMPERATURE), "TIC-0104", "45.0"),
                    "Sheet 15, shipped: the heat side's Control tab at " + px, List.of(
                            "The side's own outlet temperature held through its bypass valves: the order is the trim's target, its low limit and manual share kept."));
            SimulatorPrototypes.both(out, "15-heat-program-" + px, w, h, (d, s) -> page(d, heatProgram(), TEXTS.get("control.built_in.heat"), true),
                    "Sheet 15, shipped: the heat side's Program tab at " + px, List.of(
                            "Its handles: outlet temperature, duty and effort (0 to 1, the trim's share through the exchanger)."));
            SimulatorPrototypes.both(out, "15-pump-overview-" + px, w, h, (d, s) -> pumpOverview(d),
                    "Sheet 15, shipped: an in-line pump's Overview at " + px + ", its own controller holding its set flow", List.of(
                            "An in-line pump or compressor that is no shaft unit's casing gains Control and Program; off, with a hover, while a running column works it. Its set flow here is the HAND value."));
            SimulatorPrototypes.both(out, "15-pump-control-" + px, simple.width(), simple.height(), (d, s) -> driveControl(d, "control.built_in.pump",
                            new ControlColumns.View(true, "%", "m", false, "L-0007 Hot tank level", "49.6", "P-0030 " + TEXTS.get(ProgramReadings.kindKey(ControlOutput.Kind.MOVER_FLOW)),
                                    TEXTS.get("control.mode." + ProgramPage.mode(List.of("AUTO"))) + ". CONTROLLING", true, ControlColumns.Variable.LEVEL), "LIC-0030", "50.0"),
                    "Sheet 15, shipped: the pump's Control tab at " + px, List.of(
                            "A level held through the pump's set flow, by the valve's own balance with the pump's pipe as the actuator."));
            SimulatorPrototypes.both(out, "15-pump-program-" + px, w, h, (d, s) -> page(d, pumpProgram(), TEXTS.get("control.built_in.pump"), true),
                    "Sheet 15, shipped: the pump's Program tab at " + px, List.of(
                            "Its handles: run and set flow."));
        }
    }

    /** An in-line pump's Overview as FluidDeviceScreen draws it: title, the three tabs, the held status, the door column. */
    static void pumpOverview(GuiPrototypes.Door d) {
        d.title("Pump");
        d.name("P-0030", true);
        String[] tabs = {"fluid.overview", "fluid.control", "fluid.program"};
        var slots = FluidGuiLayout.tabs(d.w, tabs.length);
        for (int i = 0; i < tabs.length; i++)
            d.skin.button(d.c, new Rect(slots.get(i).x(), 29, slots.get(i).width(), 18), TEXTS.get(tabs[i]), i == 0 ? Skin.Press.CURRENT : Skin.Press.REST, false);
        d.status(TEXTS.get("fluid.held", "LIC-0030", "Running"), Palette.MUTED);
        var in = new DeviceColumn.Input(TopologyCompiler.Kind.PUMP, true, true, true, "bar", "°C", "/s", DeviceColumn.Valve.NONE, null, false, null, null, List.of(),
                GuiPrototypes.phases("volume", 0, 1, 0, 0), List.of(GuiPrototypes.meter("temperature", "25.0", "°C"), GuiPrototypes.meter("throughput", "4.80", "kg/s"),
                GuiPrototypes.meter("pressure_rise", "1.86", "bar")), null, null);
        GuiPrototypes.device(d, in, DeviceColumn.rows(in, GuiPrototypes.TEXTS), Map.of("volumeFlow", "0.0060", "maximumAddedPressure", "5.00"));
        SimulatorPrototypes.unitFooter(d, "Apply");
    }

    /** The heat side's Program tab: the temperature loop on the side's own outlet handle, its hold selected. */
    static Scene heatProgram() {
        var d = ProgramTemplates.loop(TEMP, Dimension.TEMPERATURE, 318.15, ControlOutput.of(104, ControlOutput.Kind.HEAT_OUTLET), false);
        var v = values(ProgramTemplates.PV, 318.35, Dimension.TEMPERATURE, ProgramTemplates.SP, 318.15, Dimension.TEMPERATURE, ProgramTemplates.HOLD, 318.15, Dimension.TEMPERATURE);
        return new Scene("TIC-0104", d, d, v, true, ProgramTemplates.HOLD, null, ProgramPage.Page.PROGRAM, 0, 0, false,
                TEXTS.get("control.mode.AUTO") + ". CONTROLLING. " + TEXTS.get(ProgramPage.KEY + "count", d.nodes().size(), Program.BUILT_IN_LIMIT), Palette.ACCENT, true);
    }

    /** The pump's Program tab: the level loop on the pump's set flow, its hold selected. */
    static Scene pumpProgram() {
        var d = ProgramTemplates.loop(LEVEL, Dimension.LEVEL_SHARE, 50, ControlOutput.of(30, ControlOutput.Kind.MOVER_FLOW), false);
        var v = values(ProgramTemplates.PV, 49.6, Dimension.LEVEL_SHARE, ProgramTemplates.SP, 50, Dimension.LEVEL_SHARE, ProgramTemplates.HOLD, .0061, Dimension.VOLUME_FLOW);
        return new Scene("LIC-0030", d, d, v, true, ProgramTemplates.HOLD, null, ProgramPage.Page.PROGRAM, 0, 0, false,
                TEXTS.get("control.mode.AUTO") + ". CONTROLLING. " + TEXTS.get(ProgramPage.KEY + "count", d.nodes().size(), Program.BUILT_IN_LIMIT), Palette.ACCENT, true);
    }

    /**
     * Sheet 12 (brief 8 step 6): a motor's three tabs, Overview | Control | Program, and a generator's Control tab, at 464 by 254
     * and 320 by 240. The Overview is MachineScreen's page (MachineColumn's rows, the tabs and the held status); Control and
     * Program are the control panel screen on the part's own controller, titled by its kind.
     */
    static void driveSheets(Path out) throws Exception {
        for (var size : new int[][] {{464, 254}, {320, 240}}) {
            int w = size[0], h = size[1];
            String px = w + "x" + h;
            SimulatorPrototypes.both(out, "12-motor-overview-" + px, w, h, (d, s) -> motorOverview(d),
                    "Sheet 12, shipped: a pump motor's Overview at " + px + ", its own controller holding its order", List.of(
                            "A motor, a creative motor, a turbine, an engine and a generator gain Control and Program; off, with a hover, while the part is held or a running column works its train. The Mode, Speed and Run here are the HAND values: they act again when the order goes."));
            var simple = ControlColumns.layout(w + 8, h + 8, false);
            SimulatorPrototypes.both(out, "12-motor-control-" + px, simple.width(), simple.height(), (d, s) -> driveControl(d, "control.built_in.motor",
                            new ControlColumns.View(true, "%", "m", false, "L-0007 Hot tank level", "49.6", "M-0031 " + TEXTS.get(ProgramReadings.kindKey(ControlOutput.Kind.DRIVE_FLOW)),
                                    TEXTS.get("control.mode." + ProgramPage.mode(List.of("AUTO"))) + ". CONTROLLING", true, ControlColumns.Variable.LEVEL), "LIC-0031", "50.0"),
                    "Sheet 12, shipped: the motor's Control tab at " + px, List.of(
                            "A level held through the pump: the order is the casing's flow (REGULATE_FLOW), by the valve's own balance with the pump as the actuator."));
            SimulatorPrototypes.both(out, "12-motor-program-" + px, w, h, (d, s) -> page(d, motorProgram(), TEXTS.get("control.built_in.motor"), true),
                    "Sheet 12, shipped: the motor's Program tab at " + px, List.of(
                            "The same editor, " + Program.BUILT_IN_LIMIT + " blocks at most; its handles are the motor's run, speed, and the flow and discharge pressure of the machine it drives."));
            SimulatorPrototypes.both(out, "12-motor-handles-" + px, w, h, (d, s) -> page(d, withPicker(motorProgram(), ProgramTemplates.OUT, "drive"), TEXTS.get("control.built_in.motor"), true),
                    "Sheet 12, shipped: the motor's handle picker at " + px, List.of(
                            "A drive's handles: run, speed, the flow and the discharge pressure of the machine it drives (a pump or a compressor). Another box holds M-0032."));
            SimulatorPrototypes.both(out, "12-motor-glass-" + px, w, h, (d, s) -> page(d, withPicker(motorProgram(), null, null), TEXTS.get("control.built_in.motor"), true),
                    "Sheet 12, shipped: the motor's program with nothing selected at " + px, List.of(
                            "The handle block on the glass names its handle in full."));
            SimulatorPrototypes.both(out, "12-generator-control-" + px, simple.width(), simple.height(), (d, s) -> driveControl(d, "control.built_in.generator",
                            new ControlColumns.View(true, "kW", "", false, "G-0040 Electric power", "296", "G-0040 " + TEXTS.get(ProgramReadings.kindKey(ControlOutput.Kind.GENERATOR_POWER)),
                                    TEXTS.get("control.mode." + ProgramPage.mode(List.of("AUTO"))) + ". CONTROLLING", false, ControlColumns.Variable.POWER), "", "300"),
                    "Sheet 12, shipped: a generator's Control tab at " + px, List.of(
                            "A generator holds a power on its own electric power reading only; its turbine's governor follows through the shaft's demand. Unnamed, it shows its host's label."));
        }
    }

    /** A pump motor's Overview as MachineScreen draws it, its own controller holding a flow order. */
    static void motorOverview(GuiPrototypes.Door d) {
        var in = MachineColumnSamples.sample(MachineColumn.Kind.MOTOR, true, true, MachineColumn.Mode.FLOW, false, GuiPrototypes.DIALOG);
        var rows = MachineColumn.rows(in, GuiPrototypes.DIALOG);
        d.title(GuiPrototypes.mt("kind.motor"));
        d.name("M-0031", true);
        String[] tabs = {"fluid.overview", "fluid.control", "fluid.program"};
        var slots = FluidGuiLayout.tabs(d.w, tabs.length);
        for (int i = 0; i < tabs.length; i++)
            d.skin.button(d.c, new Rect(slots.get(i).x(), 29, slots.get(i).width(), 18), TEXTS.get(tabs[i]), i == 0 ? Skin.Press.CURRENT : Skin.Press.REST, false);
        d.status(TEXTS.get("machine.held", "LIC-0031", "RUNNING"), Palette.MUTED);
        var box = GuiPrototypes.deviceDoor(d, rows, Map.of("flow", "6.0"), "12-motor-overview");
        GuiPrototypes.nameplate(d, box, List.of(new String[]{GuiPrototypes.mt("rating"), "30.0 kW"}, new String[]{GuiPrototypes.mt("poles"), "2"},
                new String[]{GuiPrototypes.mt("drive"), GuiPrototypes.mt("drive.variable")}, new String[]{GuiPrototypes.mt("rated_speed"), "2950 rpm"}));
        GuiPrototypes.pushFooter(d, 2, TEXTS.get("fluid.close"), TEXTS.get("fluid.datasheet"), TEXTS.get("fluid.apply"));
    }

    /** A drive's Control tab: the Simple page of its own controller titled {@code title}, on {@code view}, named {@code name}. */
    static void driveControl(GuiPrototypes.Door d, String title, ControlColumns.View view, String name, String target) {
        var layout = ControlColumns.layout(d.w + 8, d.h + 8, false);
        d.skin.title(d.c, 10, 10, TEXTS.get(title));
        var rows = new ArrayList<Column.Row>(ProgramPage.simpleKeys(true, false, null, false, TEXTS));
        rows.addAll(ControlColumns.loop(view, null, true, (k, a) -> TEXTS.get(k, a)));
        column(d, rows, layout.areas().getFirst(), Map.of("name", name, "target", target));
        var footer = DialogColumns.footer(d.w, d.h, 2);
        d.skin.button(d.c, footer.get(0), TEXTS.get("control.close"), Skin.Press.REST, false);
        d.skin.button(d.c, footer.get(1), TEXTS.get("control.apply"), Skin.Press.PRIMARY, false);
    }

    /** The motor's Program tab: the level loop on the motor's pump flow, its hold selected. */
    static Scene motorProgram() {
        var d = ProgramTemplates.loop(LEVEL, Dimension.LEVEL_SHARE, 50, ControlOutput.of(131, ControlOutput.Kind.DRIVE_FLOW), false);
        var v = values(ProgramTemplates.PV, 49.6, Dimension.LEVEL_SHARE, ProgramTemplates.SP, 50, Dimension.LEVEL_SHARE, ProgramTemplates.HOLD, .0061, Dimension.VOLUME_FLOW);
        return new Scene("LIC-0031", d, d, v, true, ProgramTemplates.HOLD, null, ProgramPage.Page.PROGRAM, 0, 0, false,
                TEXTS.get("control.mode.AUTO") + ". CONTROLLING. " + TEXTS.get(ProgramPage.KEY + "count", d.nodes().size(), Program.BUILT_IN_LIMIT), Palette.ACCENT, true);
    }

    /**
     * Sheet 08 (brief 7 step 6): a level valve's three tabs, Overview | Control | Program, at 464 by 254 and 320 by 240. The Overview
     * is FluidDeviceScreen's page (DeviceColumn's rows, FluidGuiLayout's tabs); Control and Program are the control panel screen on
     * the valve's own controller (ProgramPage.simpleKeys and keys with the hosted tabs, ControlColumns.loop, ProgramPage's page).
     */
    static void valveSheets(Path out) throws Exception {
        for (var size : new int[][] {{464, 254}, {320, 240}}) {
            int w = size[0], h = size[1];
            String px = w + "x" + h;
            SimulatorPrototypes.both(out, "08-valve-overview-" + px, w, h, (d, s) -> valveOverview(d),
                    "Sheet 08, shipped: a level valve's Overview at " + px + ", with its Control and Program tabs", List.of(
                            "A control valve no equipment works, or an automated shutoff valve, gains Control and Program. Each opens the control panel screen on the valve's own controller (control_host); Overview there comes back here."));
            var simple = ControlColumns.layout(w + 8, h + 8, false);
            SimulatorPrototypes.both(out, "08-valve-hand-" + px, simple.width(), simple.height(), (d, s) -> valveHand(d),
                    "Sheet 08, brief 15: the valve's own controller in Hand at " + px + ", its output held at 3.42 kg/s",
                    List.of("ControlColumns.loop with a Manual: the switch reads Hand and Auto, Output takes the held value, Release under it."));
            if (px.startsWith("464")) SimulatorPrototypes.both(out, "08-valve-hand-tall", 464, 640, (d, s) -> valveHand(d),
                    "Sheet 08, brief 15: the Hand page whole (464 by 640, a window taller than any shipped one)", List.of("The same rows as 08-valve-hand, unscrolled."));
            SimulatorPrototypes.both(out, "08-valve-control-" + px, simple.width(), simple.height(), (d, s) -> valveControl(d),
                    "Sheet 08, shipped: the valve's Control tab at " + px, List.of(
                            "The Simple page of the valve's own controller: its first row is Overview | Control | Program, its state leads with the mode (Hand, Auto, Remote). One column: sheet 09 drew two."));
            SimulatorPrototypes.both(out, "08-valve-program-" + px, w, h, (d, s) -> page(d, valveProgram(), TEXTS.get("control.built_in"), true),
                    "Sheet 08, shipped: the valve's Program tab at " + px, List.of(
                            "The same editor as a control box's, with Overview before its tabs and " + Program.BUILT_IN_LIMIT + " blocks at most."));
        }
    }

    /** The valve's Overview as FluidDeviceScreen draws it: title, the three tabs, the status, the door column (Sensor, Valve, Readings). */
    static void valveOverview(GuiPrototypes.Door d) {
        d.title("Control valve");
        d.name("LV-0020", true);
        String[] tabs = {"fluid.overview", "fluid.control", "fluid.program"};
        var slots = FluidGuiLayout.tabs(d.w, tabs.length);
        for (int i = 0; i < tabs.length; i++)
            d.skin.button(d.c, new Rect(slots.get(i).x(), 29, slots.get(i).width(), 18), TEXTS.get(tabs[i]), i == 0 ? Skin.Press.CURRENT : Skin.Press.REST, false);
        d.status("Regulating", Palette.MUTED);
        // The valve's own Sensor group lists what ValveSignal.choices sends: its pressure probes and flowmeters, "<label> / <KIND>".
        // None is selected: the valve's own law stands open and its own controller (Auto) holds the level through its plan.
        var lead = DeviceColumn.sensors(List.of(new DeviceColumn.SensorChoice("FT-0021 / FLOW", null, false, DeviceColumn.SENSOR_KEY + FLOW)), null, true, GuiPrototypes.TEXTS);
        var in = new DeviceColumn.Input(TopologyCompiler.Kind.VALVE, true, false, true, "bar", "°C", "/s", DeviceColumn.Valve.UNCONFIGURED,
                new DeviceColumn.Opening(0.43, "CONTROLLING"), false, null, null, lead, null,
                List.of(GuiPrototypes.meter("temperature", "64.6", "°C"), GuiPrototypes.meter("throughput", "3.42", "kg/s")), null, null);
        GuiPrototypes.device(d, in, DeviceColumn.rows(in, GuiPrototypes.TEXTS), Map.of());
        SimulatorPrototypes.unitFooter(d, "Apply");
    }

    /** The Control tab: the control panel screen's Simple page on the valve's own controller, in Auto. */
    static void valveControl(GuiPrototypes.Door d) {
        var layout = ControlColumns.layout(d.w + 8, d.h + 8, false);
        d.skin.title(d.c, 10, 10, TEXTS.get("control.built_in"));
        var rows = new ArrayList<Column.Row>(ProgramPage.simpleKeys(true, false, null, false, TEXTS));
        rows.addAll(ControlColumns.loop(new ControlColumns.View(true, "%", "m", false, "L-0007 Hot tank level", "49.6",
                "LV-0020 " + TEXTS.get(ProgramReadings.kindKey(ControlOutput.Kind.VALVE_MASS_FLOW)),
                TEXTS.get("control.mode." + ProgramPage.mode(List.of("AUTO"))) + ". CONTROLLING", true, ControlColumns.Variable.LEVEL), null, true,
                (k, a) -> TEXTS.get(k, a)));
        column(d, rows, layout.areas().getFirst(), Map.of("name", "LIC-0020", "target", "50.0"));
        var footer = DialogColumns.footer(d.w, d.h, 2);
        d.skin.button(d.c, footer.get(0), TEXTS.get("control.close"), Skin.Press.REST, false);
        d.skin.button(d.c, footer.get(1), TEXTS.get("control.apply"), Skin.Press.PRIMARY, false);
    }

    /** Brief 15: the valve's own controller in Hand, its output held at 3.42 kg/s (ControlColumns.loop with a Manual). */
    static void valveHand(GuiPrototypes.Door d) {
        var layout = ControlColumns.layout(d.w + 8, d.h + 8, false);
        d.skin.title(d.c, 10, 10, TEXTS.get("control.built_in"));
        var rows = new ArrayList<Column.Row>(ProgramPage.simpleKeys(true, false, null, false, TEXTS));
        rows.addAll(ControlColumns.loop(new ControlColumns.View(false, "%", "m", false, "L-0007 Hot tank level", "49.6",
                "LV-0020 " + TEXTS.get(ProgramReadings.kindKey(ControlOutput.Kind.VALVE_MASS_FLOW)), "HAND", true, ControlColumns.Variable.LEVEL), null, true,
                "lic", new ControlColumns.Manual("kg/s", null, 1, true), (k, a) -> TEXTS.get(k, a)));
        column(d, rows, layout.areas().getFirst(), Map.of("name", "LIC-0020", "target", "50.0", "out:lic", "3.42"));
        var footer = DialogColumns.footer(d.w, d.h, 2);
        d.skin.button(d.c, footer.get(0), TEXTS.get("control.close"), Skin.Press.REST, false);
        d.skin.button(d.c, footer.get(1), TEXTS.get("control.apply"), Skin.Press.PRIMARY, false);
    }

    /** The Program tab: the level loop ProgramTemplates.loop builds on the valve's own handle, its hold selected. */
    static Scene valveProgram() {
        var d = ProgramTemplates.loop(LEVEL, Dimension.LEVEL_SHARE, 50, ControlOutput.of(20, ControlOutput.Kind.VALVE_MASS_FLOW), false);
        var v = values(ProgramTemplates.PV, 49.6, Dimension.LEVEL_SHARE, ProgramTemplates.SP, 50, Dimension.LEVEL_SHARE, ProgramTemplates.HOLD, 3.42, Dimension.MASS_FLOW);
        return new Scene("LIC-0020", d, d, v, true, ProgramTemplates.HOLD, null, ProgramPage.Page.PROGRAM, 0, 0, false,
                TEXTS.get("control.mode.AUTO") + ". CONTROLLING. " + TEXTS.get(ProgramPage.KEY + "count", d.nodes().size(), Program.BUILT_IN_LIMIT), Palette.ACCENT, true);
    }

    static List<String> notes01() {
        return List.of("Status, glass, palette, panel and footer are ProgramPage's layout and painting; the glass is ProgramDiagram; the panel is ProgramPanel's rows.",
                "The palette has no Power family and the tabs no Alarms page: neither is in this batch.");
    }

    // ---- scenes -----------------------------------------------------------------------------------------------------------

    static Map<String, List<ProgramDiagram.Value>> values(Object... pairs) {
        var out = new HashMap<String, List<ProgramDiagram.Value>>();
        for (int i = 0; i < pairs.length; i += 3)
            out.put((String) pairs[i], List.of(new ProgramDiagram.Value(((Number) pairs[i + 1]).doubleValue(), true, (Dimension) pairs[i + 2])));
        return out;
    }

    /** The override: a tank's low level guards the hot flow a mix temperature asks for. */
    static ProgramDraft override() {
        var e = new ProgramEditor(ProgramTemplates.of(ProgramTemplates.Template.OVERRIDE));
        e.pickTag("level", LEVEL, Dimension.LEVEL_SHARE);
        e.pickTag("temp", TEMP, Dimension.TEMPERATURE);
        e.pickHandle("out", ControlOutput.of(12, ControlOutput.Kind.VALVE_MASS_FLOW));
        return e.draft();
    }

    static Scene mix(boolean dirty, String selected, String picker, int family) {
        var running = override();
        var draft = running;
        if (dirty) {
            var e = new ProgramEditor(running);
            e.set("set", new Block.Constant("set", Dimension.TEMPERATURE, 345.15), null);
            draft = e.draft();
        }
        var v = values("level", 46.2, Dimension.LEVEL_SHARE, "low", 20, Dimension.LEVEL_SHARE, "temp", 337.75, Dimension.TEMPERATURE,
                "set", 340, Dimension.TEMPERATURE, "guard", 3.42, Dimension.MASS_FLOW, "main", 2.08, Dimension.MASS_FLOW, "min", 2.08, Dimension.MASS_FLOW);
        String status = dirty ? TEXTS.get(ProgramPage.KEY + "draft", TEXTS.get(ProgramPage.KEY + "count", draft.nodes().size(), Program.LIMIT))
                : "CONTROLLING. " + TEXTS.get(ProgramPage.KEY + "count", draft.nodes().size(), Program.LIMIT);
        return new Scene("TIC-0003", draft, running, v, true, selected, picker, ProgramPage.Page.PROGRAM, family, 0, dirty, status,
                dirty ? Palette.WARN : Palette.ACCENT, true);
    }

    static Scene logic() {
        var e = new ProgramEditor(ProgramTemplates.of(ProgramTemplates.Template.FILTER));
        e.pickTag("p1", P1, Dimension.PRESSURE);
        e.pickTag("p2", P2, Dimension.PRESSURE);
        e.pickHandle("vb", ControlOutput.of(32, ControlOutput.Kind.VALVE_SWITCH));
        e.pickHandle("va", ControlOutput.of(31, ControlOutput.Kind.VALVE_SWITCH));
        var d = e.draft();
        var v = values("p1", 2.85e5, Dimension.PRESSURE, "p2", 2.18e5, Dimension.PRESSURE, "dp", 6.7e4, Dimension.PRESSURE, "lim", 5e4, Dimension.PRESSURE,
                "cmp", 1, Dimension.STATE, "rst", 0, Dimension.STATE, "lat", 1, Dimension.STATE, "inv", 0, Dimension.STATE);
        return new Scene("XC-0005", d, d, v, true, "rst", null, ProgramPage.Page.PROGRAM, 2, 0, false,
                "CONTROLLING. " + TEXTS.get(ProgramPage.KEY + "count", d.nodes().size(), Program.LIMIT), Palette.ACCENT, true);
    }

    /** A temperature read through a table into a mass flow: the table selected, its points in °C and the flow basis. */
    static Scene table() {
        var e = new ProgramEditor(ProgramDraft.EMPTY);
        var tag = e.add(BlockKinds.Kind.TAG, 0, 40);
        e.pickTag(tag, TEMP, Dimension.TEMPERATURE);
        var tab = e.add(BlockKinds.Kind.TABLE, 120, 40);
        e.set(tab, new Block.Table(tab, new double[] {293.15, 333.15, 373.15}, new double[] {0.5, 1.5, 4}, Dimension.MASS_FLOW), null);
        var out = e.add(BlockKinds.Kind.HANDLE, 240, 40);
        e.pickHandle(out, ControlOutput.of(12, ControlOutput.Kind.VALVE_MASS_FLOW));
        e.wire(tag, 0, tab, 0);
        e.wire(tab, 0, out, 0);
        var d = e.draft();
        var v = values(tag, 337.75, Dimension.TEMPERATURE, tab, 1.62, Dimension.MASS_FLOW);
        return new Scene("FC-0007", d, d, v, true, tab, null, ProgramPage.Page.PROGRAM, 1, 0, false,
                "CONTROLLING. " + TEXTS.get(ProgramPage.KEY + "count", d.nodes().size(), Program.LIMIT), Palette.ACCENT, true);
    }

    /** A full program (owner decision D8): eight rows of sixteen blocks, a tag through lines and sums to a handle; each sum takes the row above. */
    static Scene full() {
        var e = new ProgramEditor(ProgramDraft.EMPTY);
        int rows = 8, cols = Program.LIMIT / rows;
        var ids = new String[rows][cols];
        var v = new HashMap<String, List<ProgramDiagram.Value>>();
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) {
                var kind = c == 0 ? BlockKinds.Kind.TAG : c == cols - 1 ? BlockKinds.Kind.HANDLE : r > 0 && c % 4 == 2 ? BlockKinds.Kind.ADD : BlockKinds.Kind.LINEAR;
                var id = e.add(kind, c * 110, r * 70);
                ids[r][c] = id;
                if (c == 0) e.pickTag(id, new UUID(7, r), Dimension.NUMBER);
                if (c == cols - 1) e.pickHandle(id, ControlOutput.of(100 + r, ControlOutput.Kind.VALVE_MASS_FLOW));
                if (c > 0) e.wire(ids[r][c - 1], 0, id, 0);
                if (kind == BlockKinds.Kind.ADD) e.wire(ids[r - 1][c], 0, id, 1);
                if (c < cols - 1) v.put(id, List.of(new ProgramDiagram.Value(r + c * .25, true, Dimension.NUMBER)));
            }
        var d = e.draft();
        return new Scene("FC-0128", d, d, v, true, null, null, ProgramPage.Page.PROGRAM, 1, 0, false,
                "CONTROLLING. " + TEXTS.get(ProgramPage.KEY + "count", d.nodes().size(), Program.LIMIT), Palette.ACCENT, true);
    }

    static Scene reader() {
        var s = mix(false, "main", null, 0);
        return new Scene(s.name(), s.draft(), s.running(), s.values(), false, "main", null, ProgramPage.Page.PROGRAM, 0, 0, false, s.status(), s.tone(), true);
    }

    static Scene templates() {
        var s = mix(false, null, null, 0);
        return new Scene(s.name(), s.draft(), s.running(), s.values(), true, null, null, ProgramPage.Page.TEMPLATES, 0, 3, false, s.status(), s.tone(), true);
    }

    // ---- the page ---------------------------------------------------------------------------------------------------------

    static int paletteHeight(int w, int h) {
        return switch (ProgramPage.layout(w + 8, h + 8).arrangement()) {
            case TINY -> 40;
            case COMPACT -> 58;
            case WIDE -> 80;
        };
    }

    static ProgramCompiler.Catalog catalog(ProgramDraft d) {
        var tags = new HashMap<UUID, List<Dimension>>();
        for (var n : d.nodes()) if (n.block() instanceof Block.Tag t) tags.put(t.tag(), List.of(t.dimension()));
        var handles = new HashMap<UUID, Dimension>();
        for (var n : d.nodes()) if (n.handle() != null) handles.put(n.handle().id(), n.handle().dimension());
        return ProgramDraft.catalog(tags, handles);
    }

    /** The Program page or the Templates page of {@code s}, as ControlProgramPage.draw and its widgets draw it. */
    static void page(GuiPrototypes.Door d, Scene s) {
        page(d, s, "Control Box", false);
    }

    /** As {@link #page(GuiPrototypes.Door, Scene)} titled {@code title}; {@code hosted}: a device's own controller, its Overview key first. */
    static void page(GuiPrototypes.Door d, Scene s, String title, boolean hosted) {
        var c = d.c;
        var m = d.m;
        var l = ProgramPage.layout(d.w + 8, d.h + 8);
        d.skin.title(c, 10, 10, title);
        var state = new ProgramPage.State(s.sub(), s.editor(), s.family(), 0, s.dirty(), false, s.dirty(), false, true, UNITS.temperature().symbol(),
                UNITS.pressure().symbol(), UNITS.time().unit(""), hosted);
        ProgramPage.paintFrame(c, d.skin, m, l, s.status(), s.tone());
        if (s.sub() == ProgramPage.Page.TEMPLATES) {
            column(d, ProgramPickers.templates(s.template(), TEXTS), l.list(), Map.of());
            var shown = ProgramTemplates.Template.values()[s.template()];
            var t = ProgramTemplates.of(shown);
            ProgramPage.paintTemplate(c, d.skin, m, l, new ProgramDiagram(new ProgramDiagram.Input(t, t, Map.of(), NAMES, UNITS, Set.of(), null, null), m),
                    new ProgramView(), TEXTS.get(shown.key() + ".hint"));
            ProgramPage.paintKeys(c, d.skin, ProgramPage.keys(l, state, TEXTS));
            return;
        }
        var selected = s.selected() == null ? Set.<String>of() : Set.of(s.selected());
        var diagram = new ProgramDiagram(new ProgramDiagram.Input(s.draft(), s.running(), s.values(), NAMES, UNITS, selected, null, null), m);
        // Fitted as the screen fits at its first frame, over the well's inside; a scene not fitted shows zoom 1 (the template sheets).
        var view = new ProgramView();
        ProgramPage.paintGlass(c, d.skin, m, l, diagram, view, TEXTS.get(ProgramPage.KEY + (s.editor() ? "empty" : "empty_reader")), s.fit());
        ProgramPage.paintPalette(c, d.skin, m, l, s.editor(), s.family(), 0, null, TEXTS.get(ProgramPage.KEY + "reader"), TEXTS);
        if (s.selected() != null) {
            var node = s.draft().node(s.selected());
            ProgramPage.paintPanel(c, d.skin, l);
            var in = ProgramReadings.in(s.draft(), node.id(), catalog(s.draft()));
            List<Column.Row> rows;
            if (s.picker() != null) rows = picker(s, node);
            else {
                var shown = new ArrayList<String>();
                for (int i = 0; i < node.block().outputs(); i++) {
                    var v = diagram.value(node.id(), i);
                    shown.add(v == null ? "—" : diagram.valueText(v));
                }
                String reading = node.block() instanceof Block.Tag t ? READINGS.getOrDefault(t.tag(), "?") : node.handle() != null ? NAMES.handle(node.handle()) : "";
                List<Dimension> offered = node.block() instanceof Block.Tag ? List.of(Dimension.LEVEL_SHARE, Dimension.LEVEL, Dimension.NUMBER) : List.of();
                rows = ProgramPanel.rows(new ProgramPanel.Input(node, s.editor(), UNITS, in, reading, offered, shown, node.block() instanceof Block.Push), TEXTS);
            }
            column(d, rows, ProgramPage.panelArea(l), ProgramPanel.fields(node, UNITS, in));
        }
        ProgramPage.paintKeys(c, d.skin, ProgramPage.keys(l, state, TEXTS));
    }

    /** {@code rows} in {@code area} as a KitDoor shows them: a column taller than its area leaves the bar's room, clipped, its bar drawn. */
    static void column(GuiPrototypes.Door d, List<Column.Row> rows, Rect area, Map<String, String> values) {
        int tall = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT).bounds().h();
        int width = tall > area.h() ? area.w() - ScrollView.BAR - 4 : area.w();
        d.c.clip(area);
        d.column(rows, area.x(), area.y(), width, values);
        d.c.unclip();
        if (tall > area.h()) {
            var bar = new ScrollView();
            bar.layout(new Rect(area.x() - 2, area.y(), width + 4, area.h()), area.x() + width + 3, tall);
            bar.drawBar(d.c, d.skin);
        }
    }

    /** {@code s} with block {@code selected} selected and its picker {@code picker} open. */
    static Scene withPicker(Scene s, String selected, String picker) {
        return new Scene(s.name(), s.draft(), s.running(), s.values(), s.editor(), selected, picker, s.sub(), s.family(), s.template(), s.dirty(), s.status(), s.tone(), s.fit());
    }

    static List<Column.Row> picker(Scene s, ProgramDraft.Node node) {
        var all = new ArrayList<ProgramPickers.Candidate>();
        if (s.picker().equals("drive")) {
            for (var kind : List.of(ControlOutput.Kind.DRIVE_RUN, ControlOutput.Kind.DRIVE_SPEED, ControlOutput.Kind.DRIVE_FLOW, ControlOutput.Kind.DRIVE_PRESSURE)) {
                var o = ControlOutput.of(131, kind);
                all.add(new ProgramPickers.Candidate("pick:131:" + kind + ":0", "M-0031 " + TEXTS.get(ProgramReadings.kindKey(kind)), "", List.of(o.dimension()), null, o.equals(node.handle())));
            }
            var held = ControlOutput.of(132, ControlOutput.Kind.DRIVE_PRESSURE);
            all.add(new ProgramPickers.Candidate("pick:132:DRIVE_PRESSURE:0", "M-0032 " + TEXTS.get(ProgramReadings.kindKey(held.kind())), "", List.of(held.dimension()), "PIC-0032", false));
            return ProgramPickers.rows(true, all, ProgramPickers.Filter.ALL, 0, 0, 2, TEXTS);
        }
        if (s.picker().equals("reading")) {
            for (var e : List.of(LEVEL, TEMP, FLOW, P1, P2)) {
                var dims = e.equals(LEVEL) ? List.of(Dimension.LEVEL_SHARE, Dimension.LEVEL, Dimension.NUMBER) : e.equals(TEMP) ? List.of(Dimension.TEMPERATURE, Dimension.NUMBER)
                        : e.equals(FLOW) ? List.of(Dimension.MASS_FLOW, Dimension.NUMBER) : List.of(Dimension.PRESSURE, Dimension.NUMBER);
                all.add(new ProgramPickers.Candidate("pick:" + e, READINGS.get(e), "", dims, null, node.block() instanceof Block.Tag t && t.tag().equals(e)));
            }
            return ProgramPickers.rows(false, all, ProgramPickers.Filter.ALL, 0, 0, 1, TEXTS);
        }
        for (var kind : List.of(ControlOutput.Kind.VALVE_MASS_FLOW, ControlOutput.Kind.VALVE_VOLUME_FLOW, ControlOutput.Kind.VALVE_PRESSURE)) {
            var o = ControlOutput.of(12, kind);
            all.add(new ProgramPickers.Candidate("pick:12:" + kind, "CV-0012 " + TEXTS.get(ProgramReadings.kindKey(kind)), "", List.of(o.dimension()), null, o.equals(node.handle())));
        }
        var held = ControlOutput.of(40, ControlOutput.Kind.VALVE_MASS_FLOW);
        all.add(new ProgramPickers.Candidate("pick:40:VALVE_MASS_FLOW", "CV-0040 " + TEXTS.get(ProgramReadings.kindKey(held.kind())), "", List.of(held.dimension()), "LIC-0020", false));
        return ProgramPickers.rows(true, all, ProgramPickers.Filter.ALL, 0, 0, 2, TEXTS);
    }

    // ---- the Simple page and the palette's families ------------------------------------------------------------------------

    static void simple(GuiPrototypes.Door d) {
        var layout = ControlColumns.layout(d.w + 8, d.h + 8, false);
        d.skin.title(d.c, 10, 10, "Control Box");
        var rows = new ArrayList<Column.Row>(ProgramPage.simpleKeys(false, null, false, TEXTS));
        rows.addAll(ControlColumns.loop(new ControlColumns.View(true, "%", "m", false, "L-0007 Hot tank level", "46.2", "CV-0012", "CONTROLLING", true,
                ControlColumns.Variable.LEVEL), null, true, (k, a) -> TEXTS.get(k, a)));
        column(d, rows, layout.areas().getFirst(), Map.of("name", "LIC-0002", "target", "50.0"));
        var footer = DialogColumns.footer(d.w, d.h, 2);
        d.skin.button(d.c, footer.get(0), TEXTS.get("control.close"), Skin.Press.REST, false);
        d.skin.button(d.c, footer.get(1), TEXTS.get("control.apply"), Skin.Press.PRIMARY, false);
    }

    static void blocks(GuiPrototypes.Door d, int w, int h) {
        var l = ProgramPage.layout(w + 8, h + 8);
        int ph = paletteHeight(w, h), y = 26;
        d.skin.title(d.c, 10, 8, "Blocks");
        for (var family : BlockKinds.Family.values()) {
            String name = TEXTS.get(ProgramPage.KEY + "family." + family.name().toLowerCase(java.util.Locale.ROOT));
            d.skin.button(d.c, new Rect(10, y + (ph - 18) / 2, 56, 18), name, Skin.Press.CURRENT, false);
            var well = d.well(new Rect(70, y, d.w - 75, l.tiny() ? ph : ph - 20));
            var shifted = new ProgramPage.Layout(l.w(), l.h(), l.arrangement(), l.status(), l.glass(), new Rect(70, y, d.w - 75, ph), l.panel(), l.list(),
                    l.preview(), l.footer());
            ProgramPage.drawTiles(d.c, d.m, ProgramPage.tiles(shifted, well, family.ordinal(), 0), ProgramPage.captions(l), null, TEXTS);
            y += ph + 8;
        }
    }
}
