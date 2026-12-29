import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.client.gui.common.ConstructorColumn;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.InformationDetail;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.flowsheet.BasisPage;
import com.wormzjl.icheme.client.gui.flowsheet.ColumnBlock;
import com.wormzjl.icheme.client.gui.flowsheet.ColumnDoors;
import com.wormzjl.icheme.client.gui.flowsheet.Door;
import com.wormzjl.icheme.client.gui.flowsheet.DoorFrame;
import com.wormzjl.icheme.client.gui.flowsheet.FileColumns;
import com.wormzjl.icheme.client.gui.flowsheet.FlowsheetExamples;
import com.wormzjl.icheme.client.gui.flowsheet.ResultsPage;
import com.wormzjl.icheme.client.gui.flowsheet.SelectionColumn;
import com.wormzjl.icheme.client.gui.flowsheet.SheetClipboard;
import com.wormzjl.icheme.client.gui.flowsheet.SheetContext;
import com.wormzjl.icheme.client.gui.flowsheet.SheetEditor;
import com.wormzjl.icheme.client.gui.flowsheet.SheetGestures;
import com.wormzjl.icheme.client.gui.flowsheet.SheetLayout;
import com.wormzjl.icheme.client.gui.flowsheet.SheetPainter;
import com.wormzjl.icheme.client.gui.flowsheet.SheetState;
import com.wormzjl.icheme.client.gui.flowsheet.SheetUnits;
import com.wormzjl.icheme.client.gui.flowsheet.SheetView;
import com.wormzjl.icheme.client.gui.flowsheet.SimulatorFrame;
import com.wormzjl.icheme.client.gui.flowsheet.SimulatorHost;
import com.wormzjl.icheme.client.gui.flowsheet.SimulatorPage;
import com.wormzjl.icheme.client.gui.flowsheet.SimulatorRunner;
import com.wormzjl.icheme.client.gui.flowsheet.SizingPage;
import com.wormzjl.icheme.client.gui.flowsheet.StreamDoors;
import com.wormzjl.icheme.client.gui.flowsheet.StreamProps;
import com.wormzjl.icheme.client.gui.flowsheet.Tiles;
import com.wormzjl.icheme.client.gui.flowsheet.UnitDoors;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.VesselPlacement;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetEngine;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.UnitTypes;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Proposal;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The simulator's sheets from shipped code (batch 2026-11-02-process-simulator, W6_SCREEN_PLAN.md section 8): the screen's own builders, layout, painter and gesture machine, in the game font,
 * both doors, on the owner's sample with a real {@code FlowsheetEngine} run. Nothing here draws a screen of its own: it places what {@code client.gui.flowsheet} says, and presses what a player would press.
 * Run from the worktree root, after compileJava (JDK 22+ compiles the folder's files together):
 * <pre>java -Dfile.encoding=UTF-8 -Duser.language=en -Djava.awt.headless=true -cp build/classes/java/main;build/resources/main;gson.jar tools/heat-gui-renders/SimulatorRender.java
 *     src/main/resources/assets/icheme/lang/en_us.json tmp/w6/sheets [minecraft resources jar]</pre>
 */
public final class SimulatorRender {
    static final int W = SimulatorPrototypes.W, H = SimulatorPrototypes.H, DW = SimulatorPrototypes.DW, DH = SimulatorPrototypes.DH;
    static final List<Skin> SKINS = List.of(PanelSkin.LIGHT, PanelSkin.DARK);
    static final HeatControlColumn.Texts T = (key, a) -> HeatDiagramRender.tr("gui.icheme." + key, a).replace("%%", "%");
    static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    static final String NETWORK = CATALOG.presets().network().packageId();
    static final V3ColumnInput BASE = com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(CATALOG.presets().column(CATALOG.presets().network().defaultColumnPreset()), CATALOG);
    static StreamProps.Fluids FLUIDS;
    static StreamProps.Fluids DETAILED_FLUIDS;
    /** The display units the sheets show: the default's, with the flow's basis from {@code -Dbasis=MOLE|MASS|VOLUME}. */
    // -Dpressure=KILOPASCAL, -Dtime=PER_MINUTE and -Dbasis=MASS draw every sheet on those display keys. -Dconditions=true latches the P, T key.
    static final SheetUnits UNITS = new SheetUnits(SheetUnits.DEFAULT.temperature(), com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit.valueOf(System.getProperty("pressure", SheetUnits.DEFAULT.pressure().name())),
            com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit.valueOf(System.getProperty("time", SheetUnits.DEFAULT.time().name())), SheetUnits.Basis.valueOf(System.getProperty("basis", "MOLE")), Boolean.getBoolean("conditions"));
    /** The font the sheets are drawn in: the game's once {@link HeatDiagramRender} has loaded it, which is after this class. */
    static final Measure FONT = new Measure() {
        private HeatDiagramRender.GameFont of;
        private Measure measure;

        @Override public int width(String text) {
            if (measure == null || of != HeatDiagramRender.font) {
                of = HeatDiagramRender.font;
                measure = new HeatDiagramRender.Java2dCanvas(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics()).measure();
            }
            return measure.width(text);
        }
    };

    private static StreamProps.Fluids fluids(InformationDetail detail) {
        var model = MaterialRuntime.with(CATALOG, NETWORK, () -> FluidThermodynamics.forNetwork(CATALOG, NETWORK));
        var pack = CATALOG.requirePackage(NETWORK);
        String key = "gui.icheme.flowsheet.basis.pack." + pack.id().replace(':', '.');
        String label = HeatDiagramRender.lang.getOrDefault(key, pack.id());
        return new StreamProps.Fluids(model, pack, id -> {
            // As the game shows it: the texts file first, then the record's own name.
            String name = HeatDiagramRender.lang.getOrDefault(CATALOG.name(id).kind().equals("petroleum_fraction") ? "" : CATALOG.name(id).translationKey(), CATALOG.name(id).english());
            String estimate = " (estimated)";
            return !detail.detailed() && name.endsWith(estimate)
                    ? name.substring(0, name.length() - estimate.length())
                    : name;
        }, label);
    }

    // ---- The sample: the owner's crude unit, as FlowsheetColumnTest solves it, placed as the approved sheet places it ----

    private static final class Sheet {
        final List<Flowsheet.Unit> units = new ArrayList<>();
        final List<Flowsheet.Stream> streams = new ArrayList<>();

        Sheet unit(String id, String type, int x, int y, Params params) {
            units.add(new Flowsheet.Unit(id, type, id, x, y, params));
            return this;
        }

        Sheet unit(String id, String type, int x, int y, String settings) {
            return unit(id, type, x, y, new Params(JsonParser.parseString(settings).getAsJsonObject()));
        }

        Sheet feed(String id, String unit, String port, Flowsheet.Feed feed, int x, int y) {
            streams.add(new Flowsheet.Stream(id, id, null, new Flowsheet.End(unit, port), feed, List.of(new Flowsheet.Point(x, y)), new JsonObject()));
            return this;
        }

        Sheet line(String id, String from, String fromPort, String to, String toPort, Flowsheet.Point... route) {
            streams.add(new Flowsheet.Stream(id, id, new Flowsheet.End(from, fromPort), new Flowsheet.End(to, toPort), null, List.of(route), new JsonObject()));
            return this;
        }

        Sheet product(String id, String from, String port, int x, int y) {
            streams.add(new Flowsheet.Stream(id, id, new Flowsheet.End(from, port), null, null, List.of(new Flowsheet.Point(x, y)), new JsonObject()));
            return this;
        }

        Flowsheet build() {
            var pack = CATALOG.requirePackage(NETWORK);
            return new Flowsheet(new Flowsheet.Basis(NETWORK, pack.revision(), FLUIDS.axis()), units, streams, FlowsheetSolver.Settings.DEFAULT);
        }
    }

    static Flowsheet.Feed crude(double temperature, double pressure) {
        var ids = BASE.componentBasis().componentIds();
        var amounts = new LinkedHashMap<String, Double>();
        double[] flows = BASE.feedComponentMolarFlowsMolPerSecond();
        for (int i = 0; i < flows.length; i++) if (flows[i] > 0) amounts.put(ids.get(i), flows[i]);
        return new Flowsheet.Feed(temperature, pressure, amounts, List.of());
    }

    static Params columnDoor() {
        var door = ColumnDoor.from(BASE, ColumnComponents.Condenser.EXCHANGER);
        door.json().addProperty("condenser_drop", .3e5);
        for (var row : door.rows("pumparounds")) row.json().addProperty("drop", .3e5);
        return door;
    }

    /** The bundled crude unit example (FlowsheetExamples), as a player opens it from Open. */
    static Flowsheet sample() {
        var example = FlowsheetExamples.read(ClassLoader::getSystemResourceAsStream).stream().filter(e -> e.stem().equals("crude_unit")).findFirst().orElseThrow();
        if (example.sheet() == null) throw new IllegalStateException("crude_unit does not read: " + example.refused());
        return example.sheet();
    }

    /** The bundled examples, for Open's rows. */
    static List<FlowsheetExamples.Example> examples() {
        return FlowsheetExamples.read(ClassLoader::getSystemResourceAsStream);
    }

    /** The doors the crude unit does not hold: the same crude through a drum, its oil split three ways. */
    static Flowsheet vessels() {
        return new Sheet().unit("D-101", "drum", 200, 60, SheetEditor.defaults("drum", () -> null)).unit("TEE-1", "splitter", 340, 140, "{\"mode\":\"shares\",\"outlets\":[{\"id\":\"1\",\"share\":0.4},{\"id\":\"2\",\"share\":0.35},{\"id\":\"3\"}]}")
                .feed("S-6", "D-101", "in", crude(638.15, 5e5), 100, 90).product("S-14", "D-101", "gas", 320, 30).line("DIESEL", "D-101", "oil", "TEE-1", "in").product("S-11", "TEE-1", "out/1", 460, 130).product("S-12", "TEE-1", "out/2", 460, 153).product("S-13", "TEE-1", "out/3", 460, 176).build();
    }

    // ---- A state of the screen ----

    /** A host on a block: a run in hand or not, the player editing or reading, what the block said last. */
    private record Host(boolean reads, SheetState.Running now, SimulatorHost.Said spoken) implements SimulatorHost {
        Host(boolean reads, SheetState.Running now) {
            this(reads, now, null);
        }

        @Override public SimulatorHost.Said said() {
            return spoken;
        }

        @Override public String holder() {
            return reads ? "Alex" : null;
        }

        @Override public boolean canRun() {
            return true;
        }

        @Override public boolean stores() {
            return true;
        }

        @Override public boolean reader() {
            return reads;
        }

        @Override public SheetState.Running running() {
            return now;
        }
    }

    /** A screen's state: what a player has done to it so far. */
    private static final class Scene {
        final SheetEditor editor;
        final SheetView view = new SheetView();
        final List<SheetGestures.Selection> doors = new ArrayList<>();
        final SheetGestures gestures;
        final SimulatorHost host;
        Flowsheet ran;
        FlowsheetRun run;
        double seconds;
        SimulatorFrame.Tab tab = SimulatorFrame.Tab.FLOWSHEET;
        InformationDetail informationDetail = InformationDetail.NORMAL;
        ResultsPage.State results = new ResultsPage.State();
        SizingPage.State sizing = new SizingPage.State();
        com.wormzjl.icheme.client.gui.flowsheet.MaterialsPage.State materials = new com.wormzjl.icheme.client.gui.flowsheet.MaterialsPage.State();
        int category = 2;
        SheetLayout.Place hover;
        /** A runner's result, which stands instead of the scene's run; a client's data that differ from the server's. */
        SimulatorHost.Finished finished;
        List<String> differing = List.of();

        Scene(Flowsheet sheet, FlowsheetRun run, double seconds, SimulatorHost host) {
            editor = new SheetEditor(sheet, FONT, SimulatorRender::columnDoor);
            host.lock(editor);
            this.ran = run == null ? null : sheet;
            this.run = run;
            this.seconds = seconds;
            this.host = host;
            gestures = new SheetGestures(editor, view, doors::add);
        }

        SheetContext context() {
            var state = finished != null ? SheetState.of(editor.sheet(), finished).running(host.running()) : new SheetState(editor.sheet(), ran, run, seconds, host.running());
            var fluids = informationDetail.detailed() ? DETAILED_FLUIDS : FLUIDS;
            return new SheetContext(editor, state, UNITS, T, FONT, fluids, host, differing, informationDetail);
        }
    }

    private static void keys(GuiPrototypes.Door d, List<SimulatorPage.Slot> slots) {
        for (var slot : slots) {
            var b = slot.button();
            if (b.soft()) d.skin.softKey(d.c, slot.rect(), b.text(), false);
            else if (b.key().equals("run")) d.skin.signButton(d.c, slot.rect(), Skin.Icon.RUN, b.text(), !b.active() ? Skin.Press.OFF : RUN_DUE ? Skin.Press.DUE : Skin.Press.PRIMARY, false);
            else d.skin.button(d.c, slot.rect(), b.text(), b.key().equals("size_all") && b.active() ? Skin.Press.PRIMARY : SimulatorPage.press(b), false);
        }
    }

    /** Rows with their widgets, a wide entry's too. */
    private static Column rows(GuiPrototypes.Door d, List<? extends Column.Row> rows, int x, int y, int w, Map<String, String> values) {
        var column = d.column(rows, x, y, w, values);
        for (var p : column.rows()) if (p.row() instanceof Column.Wide wide) d.skin.field(d.c, p.slots().get(wide.key()), values.getOrDefault(wide.key(), ""), "", false);
        return column;
    }

    /** The hover as the game draws it, left of the mouse where the canvas ends. */
    private static void tooltip(GuiPrototypes.Door d, String text, int x, int y) {
        var lines = text.split("\n");
        int w = 0;
        for (var line : lines) w = Math.max(w, d.m.width(line));
        int left = x - w - 18, top = y - 6, h = lines.length * 11 + 6;
        d.c.fill(left, top, left + w + 10, top + h, 0xF0100010);
        d.c.outline(left, top, w + 10, h, 0xFF5000FF);
        for (int i = 0; i < lines.length; i++) d.c.text(lines[i], left + 5, top + 4 + i * 11, i == 0 ? 0xFFFFFFFF : 0xFFAAAAAA);
    }

    private static void screen(GuiPrototypes.Door d, Scene s) {
        var x = s.context();
        var frame = new SimulatorFrame(d.w, d.h, d.m.width(HeatDiagramRender.tr("block.icheme.process_simulator")));
        boolean narrow = frame.size() != SimulatorFrame.Size.WIDE;
        var status = SimulatorPage.status(x, s.tab, s.results, s.gestures, s.editor, narrow, s.host.holder());
        SimulatorPage.back(d.c, d.skin, status, HeatDiagramRender.tr("block.icheme.process_simulator"), frame, s.tab, d.w, d.h);
        RUN_DUE = SimulatorPage.runDue(x, s.host);
        keys(d, SimulatorPage.frameKeys(x, s.tab, frame, s.host, s.editor));
        d.skin.iconKey(d.c, frame.theme(), Skin.Icon.THEME, false);
        switch (s.tab) {
            case FLOWSHEET -> {
                var box = SimulatorPage.flowsheet(d.c, d.skin, x, frame, s.view, s.gestures, s.editor, s.category);
                keys(d, SimulatorPage.canvasKeys(x, frame, box, s.category));
                if (MARK_GRAB) markGrab(d, s, box);
                var selected = s.gestures.selected();
                if (selected != null) {
                    SimulatorPage.panel(d.c, d.skin, box);
                    var r = SimulatorFrame.panel(box);
                    var panel = SelectionColumn.of(x, selected);
                    rows(d, panel.rows(), r.x() + 7, r.y() + 5, r.w() - 18, panel.values());
                }
                var naming = s.gestures.naming();
                if (naming != null) {
                    int nx = (int) s.view.canvasX(naming.x()), ny = (int) s.view.canvasY(naming.y()) - 2;
                    d.skin.field(d.c, new Rect(nx, ny, 66, 15), naming.text() + "_", "", false);
                }
                if (s.hover != null) tooltip(d, SimulatorPage.portHover(x, s.hover), (int) s.view.canvasX(s.hover.x()), (int) s.view.canvasY(s.hover.y()));
            }
            case RESULTS -> {
                SimulatorPage.results(d.c, d.skin, x, s.results, frame, d.w);
                rows(d, ResultsPage.rows(x, s.results), 10, SimulatorFrame.DOOR_TOP, SimulatorFrame.RESULT_DOOR - 10, Map.of());
            }
            case SIZING -> {
                SimulatorPage.sizing(d.c, d.skin, x, s.sizing, frame, d.w);
                GuiPrototypes.doorColumn(d, SizingPage.rows(x, s.sizing), new Rect(10, SimulatorFrame.DOOR_TOP, SimulatorFrame.SIZING_DOOR - 10, frame.bottom() - SimulatorFrame.DOOR_TOP), SizingPage.values(x, s.sizing), "Sizing");
            }
            case METALLURGY -> {
                SimulatorPage.materials(d.c, d.skin, x, s.materials, frame, d.w);
                GuiPrototypes.doorColumn(d, com.wormzjl.icheme.client.gui.flowsheet.MaterialsPage.rows(x, s.materials), new Rect(10, SimulatorFrame.DOOR_TOP, SimulatorFrame.MATERIALS_DOOR - 10, frame.bottom() - SimulatorFrame.DOOR_TOP), Map.of(), "Materials");
            }
            case BASIS -> {
                SimulatorPage.basis(d.c, d.skin, x, frame, d.w);
                GuiPrototypes.doorColumn(d, BasisPage.rows(x), new Rect(10, SimulatorFrame.DOOR_TOP,
                        SimulatorFrame.BASIS_DOOR - 10, frame.bottom() - SimulatorFrame.DOOR_TOP), BasisPage.values(x), "Basis");
            }
            default -> {
            }
        }
    }

    // ---- The help tours (batch 2026-11-12-tutorial-system, P4b) ----

    /** Each tab's tour stop by stop on the small crude unit after its run: the page, its ? key, and the stop over it. */
    private static void tours(Path out) throws Exception {
        var example = examples().stream().filter(e -> e.stem().equals(com.wormzjl.icheme.client.gui.flowsheet.SimulatorTour.EXAMPLE)).findFirst().orElseThrow();
        var sheet = example.sheet();
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        System.out.printf("small unit: %s%n", run.status());
        tourSheet = sheet;
        tourRun = run;
        var host = new Host(false, null);
        var tours = com.wormzjl.icheme.science.tutorial.guide.TourFile.load();
        var words = new com.wormzjl.icheme.client.gui.tutorial.TourLayout.Words(HeatDiagramRender.tr("tutorial.icheme.tour.back"), HeatDiagramRender.tr("tutorial.icheme.tour.next"),
                HeatDiagramRender.tr("tutorial.icheme.tour.done"), HeatDiagramRender.tr("tutorial.icheme.tour.close"), HeatDiagramRender.tr("tutorial.icheme.tour.show_me"));
        for (var tab : SimulatorFrame.Tab.values()) {
            String name = com.wormzjl.icheme.client.gui.flowsheet.SimulatorTour.page(tab);
            var tour = tours.get(name);
            var titles = new ArrayList<String>();
            var bodies = new ArrayList<BiConsumer<GuiPrototypes.Door, Skin>>();
            for (int i = -1; i < tour.stops().size(); i++) {
                int stop = i;
                titles.add(stop < 0 ? name + ": the page with its ? key" : "Stop " + (stop + 1) + ": " + tour.stops().get(stop).anchor());
                bodies.add(scene(sheet, run, 0, host, sc -> sc.tab = tab).andThen((d, skin) -> tourStop(d, tab, tour, stop, words)));
            }
            grid(out, "tour-" + name.replace('.', '-'), W, H, titles, bodies);
        }
    }

    /** The ? key, and stop {@code stop} of {@code tour} over the page (none where {@code stop} < 0), its anchor resolved as the screen resolves it. */
    private static void tourStop(GuiPrototypes.Door d, SimulatorFrame.Tab tab, com.wormzjl.icheme.science.tutorial.guide.Tour tour, int stop, com.wormzjl.icheme.client.gui.tutorial.TourLayout.Words words) {
        var frame = new SimulatorFrame(d.w, d.h, d.m.width(HeatDiagramRender.tr("block.icheme.process_simulator")));
        d.skin.iconKey(d.c, frame.help(), Skin.Icon.HELP, false);
        if (stop < 0) return;
        // The anchors: the frame's (keys, status, canvas and palette or glass), then the door's widgets placed as the page places them.
        var probe = new Scene(tourSheet, tourRun, 0, new Host(false, null));
        probe.tab = tab;
        var x = probe.context();
        var anchors = new java.util.LinkedHashMap<>(com.wormzjl.icheme.client.gui.flowsheet.SimulatorTour.frame(frame, tab, d.w, SimulatorPage.frameKeys(x, tab, frame, probe.host, probe.editor)));
        List<? extends Column.Row> rows = switch (tab) {
            case RESULTS -> ResultsPage.rows(x, probe.results);
            case SIZING -> SizingPage.rows(x, probe.sizing);
            case METALLURGY -> com.wormzjl.icheme.client.gui.flowsheet.MaterialsPage.rows(x, probe.materials);
            case BASIS -> BasisPage.rows(x);
            default -> List.of();
        };
        int doorW = switch (tab) {
            case RESULTS -> SimulatorFrame.RESULT_DOOR;
            case SIZING -> SimulatorFrame.SIZING_DOOR;
            case METALLURGY -> SimulatorFrame.MATERIALS_DOOR;
            case BASIS -> SimulatorFrame.BASIS_DOOR;
            default -> 10;
        };
        if (!rows.isEmpty()) for (var e : com.wormzjl.icheme.client.gui.flowsheet.SimulatorTour.door(Column.place(rows, 10, SimulatorFrame.DOOR_TOP, doorW - 10, d.m, Column.Metrics.COMPACT)).entrySet())
            anchors.putIfAbsent(e.getKey(), e.getValue());
        String anchor = tour.stops().get(stop).anchor();
        var lit = anchors.get(anchor);
        if (lit == null) {
            System.out.println("SIMULATOR TOUR " + tour.page() + ": no anchor for stop " + (stop + 1) + " (" + anchor + ")");
            return;
        }
        boolean last = stop == tour.stops().size() - 1;
        com.wormzjl.icheme.client.gui.tutorial.TourLayout.of(d.w, d.h, lit, HeatDiagramRender.tr(tour.key(stop)), stop == 0, last, last && tour.shows(), words, d.m).draw(d.c, d.skin, null);
    }

    /** The tour sheets' sheet and run, for {@link #tourStop}'s anchors. */
    private static Flowsheet tourSheet;
    private static FlowsheetRun tourRun;

    private static void door(GuiPrototypes.Door d, Door door) {
        door(d, door, false);
    }

    /** {@link #door(GuiPrototypes.Door, Door)}; with {@code scrolls} its columns scroll in their view as the screen's do ({@code GuiPrototypes.doorColumn}), at the end where the page asks. */
    private static void door(GuiPrototypes.Door d, Door door, boolean scrolls) {
        var box = DoorFrame.back(d.c, d.skin, door, d.w, d.h);
        d.skin.iconKey(d.c, com.wormzjl.icheme.client.gui.common.CalculatorColumn.theme(d.w), Skin.Icon.THEME, false);
        var tabs = DoorFrame.tabs(door, d.w);
        for (int i = 0; i < door.tabs().size(); i++) d.skin.button(d.c, tabs.get(i), door.tabs().get(i).text(), SimulatorPage.press(door.tabs().get(i)), false);
        var areas = DoorFrame.areas(door, d.w, d.h);
        for (int i = 0; i < areas.size(); i++) {
            if (scrolls) {
                GuiPrototypes.doorColumn(d, DoorFrame.columns(door, d.w).get(i), areas.get(i), door.values(), "door " + d.w + " by " + d.h);
                continue;
            }
            d.c.clip(areas.get(i));
            rows(d, DoorFrame.columns(door, d.w).get(i), areas.get(i).x(), areas.get(i).y(), areas.get(i).w(), door.values());
            d.c.unclip();
        }
        var footer = DoorFrame.footer(door, d.w, d.h, d.m);
        d.skin.button(d.c, footer.getFirst(), T.get("fluid.close"), Skin.Press.REST, false);
        for (int i = 0; i < door.footer().size(); i++) {
            var key = door.footer().get(i);
            if (key.soft()) d.skin.softKey(d.c, footer.get(i + 1), key.text(), false);
            else d.skin.button(d.c, footer.get(i + 1), key.text(), SimulatorPage.press(key), false);
        }
        if (!door.calculator()) {
            var soft = SimulatorPage.softKeys(UNITS, T);
            for (int i = 0; i < 4; i++) d.skin.softKey(d.c, footer.get(footer.size() - 4 + i), soft.get(i).text(), false);
        }
        for (var slot : door.glass().slots(box)) {
            if (slot.button()) d.skin.button(d.c, slot.rect(), slot.text(), slot.latched() ? Skin.Press.CURRENT : Skin.Press.REST, false);
            else d.skin.field(d.c, slot.rect(), slot.text(), slot.hint() == null ? "" : slot.hint(), false);
        }
    }

    // ---- The Run key and the column frame (-Donly=run-key; the owner, 2026-11-04: option C, "Empty inside pans") ----

    /** Run lit as the screen lights it, {@link SimulatorPage#runDue}, set by {@link #screen} before it draws the keys. */
    static boolean RUN_DUE;
    /** Mark what grabs the column inside its frame, on the canvas sheet. */
    static boolean MARK_GRAB;

    /** The footer in option C: results current, after a feed edit, while running; and the canvas with what grabs T-101 inside its frame marked. */
    private static void runKey(Path out, Flowsheet sheet, FlowsheetRun run, double seconds) throws Exception {
        var host = new Host(false, null);
        var running = new Host(false, new SheetState.Running(3.1, 2, 30, "T-101", com.wormzjl.icheme.science.flowsheet.Report.Start.LAST, SheetState.Task.RUN));
        Consumer<Scene> edited = s -> StreamDoors.door(s.context(), "CRUDE", new Door.View()).actions().entry("temperature", "30");
        sheet(out, "28-run-key", W, H, List.of("Run with the results current: blue", "After a feed edit: Run lit amber, its hover says why", "While running: Run off, Stop on", "No run yet"), List.of(
                scene(sheet, run, seconds, host, nothing()), scene(sheet, run, seconds, host, edited), scene(sheet, run, seconds, running, nothing()), (d, skin) -> screen(d, new Scene(sheet, null, 0, host))));
        sheet(out, "29-column-grab", W, H, List.of("What grabs T-101 (orange): its band, tag, members, ports and internals; the empty inside pans"), List.of((d, skin) -> {
            MARK_GRAB = true;
            scene(sheet, run, seconds, host, nothing()).accept(d, skin);
            MARK_GRAB = false;
        }));
    }

    /** Over the canvas, every point where a press would grab T-101, in translucent orange. */
    private static void markGrab(GuiPrototypes.Door d, Scene s, Rect box) {
        var layout = s.editor.layout();
        var frame = layout.box("T-101").rect();
        int x0 = (int) Math.max(box.x(), s.view.canvasX(frame.x()) - 4), x1 = (int) Math.min(box.right(), s.view.canvasX(frame.right()) + 4);
        int y0 = (int) Math.max(box.y(), s.view.canvasY(frame.y()) - 8), y1 = (int) Math.min(box.bottom(), s.view.canvasY(frame.bottom()) + 4);
        d.c.batch(() -> {
            for (int y = y0; y < y1; y++)
                for (int x = x0; x < x1; x++) {
                    var hit = layout.at(s.view.designX(x + .5), s.view.designY(y + .5), s.view.zoom());
                    if (hit != null && "T-101".equals(hit.unit())) d.c.fill(x, y, x + 1, y + 1, 0x80FF8C00);
                }
        });
    }

    /**
     * The owner's picks of 2026-11-04 as shipped: one head at each line's end, its tip on the port's edge or the pill's ("Add
     * directional arrow to all lines", C), and the tab's keys centred on the title row ("These buttons should be moved to top
     * center", option 2): the Flowsheet tab fitted and near 1:1, the Sizing tab, and both on a wide window.
     */
    private static void arrowsKeys(Path out, Flowsheet sheet, FlowsheetRun run, double seconds) throws Exception {
        var host = new Host(false, null);
        Consumer<Scene> sizing = s -> s.tab = SimulatorFrame.Tab.SIZING;
        Consumer<Scene> near = s -> {
            var box = s.view.box();
            s.view.zoom(1 / s.view.zoom(), box.x() + box.w() * .5, box.y() + box.h() * .5);
        };
        var titles = List.of("Flowsheet tab, fitted", "Flowsheet tab, near 1:1", "Sizing tab: Size all and Send to block in Run's and Stop's place");
        var bodies = List.of(scene(sheet, run, seconds, host, nothing()), scene(sheet, run, seconds, host, near), scene(sheet, run, seconds, host, sizing));
        sheet(out, "30-arrows-keys", W, H, titles, bodies);
        sheet(out, "31-arrows-keys-wide", 960, 540, titles, bodies);
    }

    // ---- The sheets ----

    private static BufferedImage page(int w, int h, Skin skin, BiConsumer<GuiPrototypes.Door, Skin> body) {
        return page("page", w, h, skin, body);
    }

    /** A page named {@code name} in the draw-call count ({@code -Dcount}), in one batch as the screen draws its frame (P5). */
    private static BufferedImage page(String name, int w, int h, Skin skin, BiConsumer<GuiPrototypes.Door, Skin> body) {
        return GuiPrototypes.render(new GuiPrototypes.Prototype(name, w, h, (d, s) -> d.c.batch(() -> body.accept(d, s))), skin, false);
    }

    /** The pages one under another, a file for each door. */
    private static void sheet(Path out, String file, int w, int h, List<String> titles, List<BiConsumer<GuiPrototypes.Door, Skin>> bodies) throws Exception {
        for (var skin : SKINS) {
            var pages = new ArrayList<BufferedImage>();
            var names = new ArrayList<String>();
            for (int i = 0; i < bodies.size(); i++) {
                pages.add(page(file + " | " + titles.get(i), w, h, skin, bodies.get(i)));
                names.add(titles.get(i) + (skin == PanelSkin.LIGHT ? " (light door)" : " (dark door)"));
            }
            SimulatorPrototypes.stack(out.resolve(file + (skin == PanelSkin.LIGHT ? "" : "-dark") + ".png"), names, pages, List.of());
        }
    }

    private static void grid(Path out, String file, int w, int h, List<String> titles, List<BiConsumer<GuiPrototypes.Door, Skin>> bodies) throws Exception {
        for (var skin : SKINS) {
            var pages = new ArrayList<BufferedImage>();
            for (int i = 0; i < bodies.size(); i++) pages.add(page(file + " | " + (i < titles.size() ? titles.get(i) : "#" + i), w, h, skin, bodies.get(i)));
            SimulatorPrototypes.grid(out, file + (skin == PanelSkin.LIGHT ? "" : "-dark"), titles, pages);
        }
    }

    private static Consumer<Scene> nothing() {
        return s -> {
        };
    }

    /** A page of a fresh screen on {@code sheet}, after what {@code player} does. */
    private static BiConsumer<GuiPrototypes.Door, Skin> scene(Flowsheet sheet, FlowsheetRun run, double seconds, SimulatorHost host, Consumer<Scene> player) {
        return (d, skin) -> {
            var s = new Scene(sheet, run, seconds, host);
            var frame = new SimulatorFrame(d.w, d.h, d.m.width(HeatDiagramRender.tr("block.icheme.process_simulator")));
            s.view.layout(SimulatorFrame.inner(frame.well()));
            s.view.fit(s.editor.layout().bounds());
            player.accept(s);
            screen(d, s);
        };
    }

    private static double cx(Scene s, double x) {
        return s.view.canvasX(x);
    }

    private static double cy(Scene s, double y) {
        return s.view.canvasY(y);
    }

    private static Door unitDoor(Scene s, String id, int tab) {
        var view = new Door.View();
        view.tab = tab;
        var unit = s.editor.unit(id);
        if (unit.type().equals("column") && tab == 0) {
            // A click on the drawing's D1 opens its row.
            view.connection = com.wormzjl.icheme.client.gui.common.CalculatorColumn.Connection.DRAW;
            view.index = 0;
            view.tray = 11;
        }
        return unit.type().equals("column") ? ColumnDoors.door(s.context(), id, view) : UnitDoors.door(s.context(), id, view);
    }

    private static BiConsumer<GuiPrototypes.Door, Skin> unit(Flowsheet sheet, FlowsheetRun run, String id, int tab) {
        return (d, skin) -> door(d, unitDoor(new Scene(sheet, run, 3.6, new Host(false, null)), id, tab));
    }

    private static BiConsumer<GuiPrototypes.Door, Skin> stream(Flowsheet sheet, FlowsheetRun run, String id, int tab) {
        return (d, skin) -> {
            var view = new Door.View();
            view.tab = tab;
            door(d, StreamDoors.door(new Scene(sheet, run, 3.6, new Host(false, null)).context(), id, view));
        };
    }

    /** A feed's Composition tab after Paste with T and P from what the clipboard holds: the door says what it placed and what it could not. */
    private static BiConsumer<GuiPrototypes.Door, Skin> pasted(Flowsheet sheet, FlowsheetRun run, String id, SheetClipboard.Held held, boolean paste) {
        return (d, skin) -> {
            SheetClipboard.copy(held);
            var view = new Door.View();
            view.tab = 1;
            var x = new Scene(sheet, run, 3.6, new Host(false, null)).context();
            if (paste) StreamDoors.door(x, id, view).actions().button("paste_state");
            door(d, StreamDoors.door(x, id, view));
            SheetClipboard.copy(null);
        };
    }

    /** A dialog that asks for a name, with the keys the screen gives it. */
    private static void naming(GuiPrototypes.Door d, String title, String typed, String... keys) {
        d.skin.title(d.c, 10, 10, title);
        d.skin.field(d.c, new Rect(12, 40, d.w - 24, 18), typed, T.get("flowsheet.file.name"), false);
        var slots = com.wormzjl.icheme.client.gui.common.DialogColumns.footer(d.w, d.h, keys.length);
        for (int i = 0; i < keys.length; i++) d.skin.button(d.c, slots.get(i), keys[i], i == keys.length - 1 ? Skin.Press.PRIMARY : Skin.Press.REST, false);
    }

    private static void unsavedPrompt(GuiPrototypes.Door d) {
        FileColumns.drawChanges(d.c, d.skin, T.get("flowsheet.file.unsaved_title"), FileColumns.unsaved(T), T.get("flowsheet.file.unsaved_foot"), d.w, d.h);
        var slots = com.wormzjl.icheme.client.gui.common.DialogColumns.footer(d.w, d.h, 3);
        d.skin.button(d.c, slots.get(0), T.get("flowsheet.file.cancel"), Skin.Press.REST, false);
        d.skin.button(d.c, slots.get(1), T.get("flowsheet.file.discard"), Skin.Press.REST, false);
        d.skin.button(d.c, slots.get(2), T.get("flowsheet.file.save"), Skin.Press.PRIMARY, false);
    }

    private static BiConsumer<GuiPrototypes.Door, Skin> columnResults(Flowsheet sheet, FlowsheetRun run) {
        return (d, skin) -> {
            var view = new Door.View();
            view.tab = 2;
            door(d, ColumnDoors.door(new Scene(sheet, run, 3.6, new Host(false, null)).context(), "T-101", view));
        };
    }

    /** A sheet of the column alone, with no feed. */
    private static Flowsheet columnOnly(Flowsheet sheet) {
        return new Flowsheet(sheet.basis(), sheet.units().stream().filter(u -> u.id().equals("T-101")).toList(), List.of(), sheet.settings());
    }

    /** A column's door with its hover where a key is off, as the game draws it. */
    private static BiConsumer<GuiPrototypes.Door, Skin> doorKeys(Flowsheet sheet, FlowsheetRun run, SimulatorHost host, String id, boolean hover) {
        return (d, skin) -> {
            var built = ColumnDoors.door(new Scene(sheet, run, 3.6, host).context(), id, new Door.View());
            door(d, built);
            var solve = built.footer().getFirst();
            var at = DoorFrame.footer(built, d.w, d.h, d.m).get(1);
            if (hover && !solve.active() && solve.hint() != null) tooltip(d, solve.hint(), at.x() + 280, at.y() - 24);
        };
    }

    private static void list(GuiPrototypes.Door d, FileColumns.Listing l) {
        FileColumns.draw(d.c, d.skin, l, d.w, d.h);
        var slots = com.wormzjl.icheme.client.gui.common.DialogColumns.footer(d.w, d.h, l.keys().length);
        for (int i = 0; i < slots.size(); i++) d.skin.button(d.c, slots.get(i), l.keys()[i], l.off()[i] != null ? Skin.Press.OFF : i == l.primary() ? Skin.Press.PRIMARY : Skin.Press.REST, false);
    }

    /** One block as dropped on the canvas, its ports named at the end of a stub. */
    private static void block(GuiPrototypes.Door d, Rect box, String title, List<String> notes, String tag, String type, Params params, int x, int y) {
        var c = d.c;
        c.text(title, box.x() + 5, box.y() + 5, Palette.TEXT);
        for (int i = 0; i < notes.size(); i++) c.text(notes.get(i), box.x() + 5, box.y() + 18 + i * 10, Palette.MUTED);
        var sheet = new Sheet().unit(tag, type, x, y, params).build();
        var layout = SheetLayout.of(sheet, FONT);
        var state = new SheetState(sheet, null, null, 0, null);
        var view = new SheetView();
        view.layout(box);
        c.clip(box);
        SheetPainter.draw(c, layout, state, view, null, null, T);
        var p = new FlowsheetPainter(c, box.x(), box.y(), 1, 1);
        var scene = new Scene(sheet, null, 0, SimulatorHost.NONE);
        for (var b : layout.boxes())
            for (var place : b.places()) {
                int dx = place.side().dx * 12, dy = place.side().dy * (place.side().dy < 0 ? 24 : 12);
                p.wire(new int[]{place.x(), place.y(), place.x() + dx, place.y() + dy}, false, false, Palette.MUTED);
                p.square(place.x(), place.y(), SheetLayout.PORT, place.rgb());
                // An end of a reversible passage by the role it plays, as the game names it.
                var passage = com.wormzjl.icheme.science.flowsheet.Wiring.of(sheet).passage(place.unit(), place.port());
                String name = StreamDoors.portName(scene.context(), passage == null ? place.port() : place.port().equals(passage.a()) ? passage.in() : passage.out());
                if (dy == 0) p.label(name, place.x() + dx + (dx < 0 ? -3 : 3), place.y(), dx < 0 ? 1f : 0f, Palette.MUTED);
                else p.label(name, place.x(), place.y() + dy + (dy < 0 ? -6 : 7), place.x() < b.rect().x() + b.rect().w() / 2 - 4 ? 1f : place.x() > b.rect().x() + b.rect().w() / 2 + 4 ? 0f : .5f, Palette.MUTED);
            }
        c.unclip();
    }

    private static Params edited(Params params, Consumer<JsonObject> change) {
        var json = params.json().deepCopy();
        change.accept(json);
        return new Params(json);
    }

    private static void blockPorts(GuiPrototypes.Door d) {
        int gap = 4, n = 4, w = (d.w - 10 - (n - 1) * gap) / n;
        var full = columnDoor();
        var plain = edited(ColumnDoor.from(BASE, ColumnComponents.Condenser.AIR_COOLER), j -> {
            j.add("draws", new com.google.gson.JsonArray());
            j.add("steam", new com.google.gson.JsonArray());
            j.add("pumparounds", new com.google.gson.JsonArray());
        });
        var kettle = edited(plain, j -> {
            j.addProperty("condenser", ColumnComponents.Condenser.EXCHANGER.name());
            j.addProperty("reboiler_duty", 18e6);
        });
        var vacuum = edited(full, j -> {
            j.getAsJsonArray("pumparounds").remove(2);
            j.getAsJsonArray("draws").remove(2);
        });
        int x = (w - ColumnBlock.WIDTH) / 2, y = 76;
        block(d, d.well(new Rect(5, 5, w, d.h - 10)), "Air cooler, no reboiler", List.of("Condenser: Air cooler", "Rows: none"), "T-101", "column", plain, x, y);
        block(d, d.well(new Rect(5 + w + gap, 5, w, d.h - 10)), "Exchanger and kettle", List.of("Condenser: Exchanger", "Reboiler duty: 18.00 MW"), "T-101", "column", kettle, x, y);
        block(d, d.well(new Rect(5 + 2 * (w + gap), 5, w, d.h - 10)), "The sample's T-101", List.of("Pumparounds 3, steam 1, draws 3"), "T-101", "column", full, x, y);
        block(d, d.well(new Rect(5 + 3 * (w + gap), 5, w, d.h - 10)), "Two rows fewer", List.of("Pumparounds 2, steam 1, draws 2"), "T-101", "column", vacuum, x, y);
    }

    private static com.google.gson.JsonArray pumparounds(int... trays) {
        var rows = new com.google.gson.JsonArray();
        for (int i = 0; i + 1 < trays.length; i += 2) {
            var row = new JsonObject();
            row.addProperty("id", Integer.toString(i / 2 + 1));
            row.addProperty("return_tray", trays[i]);
            row.addProperty("draw_tray", trays[i + 1]);
            row.addProperty("duty", 1e7);
            rows.add(row);
        }
        return rows;
    }

    /** What the sample does not show: the door's other settings, each on the block's own drawing. No stream is on any of them, so every pair here is free. */
    private static void blockVariants(GuiPrototypes.Door d) {
        int gap = 4, n = 4, w = (d.w - 10 - (n - 1) * gap) / n, h = (d.h - 10 - gap) / 2, x = (w - ColumnBlock.WIDTH) / 2, y = 76;
        var full = columnDoor();
        var air = edited(full, j -> j.addProperty("condenser", ColumnComponents.Condenser.AIR_COOLER.name()));
        var kettle = edited(full, j -> j.addProperty("reboiler_duty", 18e6));
        var vacuum = edited(kettle, j -> j.addProperty("top_pressure", .3e5));
        var inline = edited(full, j -> {
            j.addProperty("reflux_pump", ColumnComponents.Pump.IN_LINE.name());
            for (var row : j.getAsJsonArray("pumparounds")) row.getAsJsonObject().addProperty("pump", ColumnComponents.Pump.IN_LINE.name());
        });
        var near = edited(full, j -> j.add("pumparounds", pumparounds(8, 10, 9, 11, 10, 12)));
        var nested = edited(full, j -> j.add("pumparounds", pumparounds(4, 24, 8, 12, 15, 20, 26, 28)));
        var rows = edited(vacuum, j -> {
            j.addProperty("condenser", ColumnComponents.Condenser.AIR_COOLER.name());
            j.add("pumparounds", pumparounds(3, 5, 4, 6, 5, 7, 6, 8));
            var steam = j.getAsJsonArray("steam").get(0).getAsJsonObject().deepCopy();
            steam.addProperty("id", "2");
            steam.addProperty("stage", 39);
            j.getAsJsonArray("steam").add(steam);
            var draw = j.getAsJsonArray("draws").get(0).getAsJsonObject().deepCopy();
            draw.addProperty("id", "4");
            draw.addProperty("tray", 9);
            j.getAsJsonArray("draws").add(draw);
        });
        block(d, d.well(new Rect(5, 5, w, h)), "Air-cooled condenser", List.of("No ports, a part all the same"), "T-101", "column", air, x, y);
        block(d, d.well(new Rect(5 + w + gap, 5, w, h)), "Kettle", List.of("Bottom left, its pair left"), "T-101", "column", kettle, x, y);
        block(d, d.well(new Rect(5 + 2 * (w + gap), 5, w, h)), "Vacuum: the ejector", List.of("Top 0.3 bar, ahead of the condenser"), "T-101", "column", vacuum, x, y);
        block(d, d.well(new Rect(5 + 3 * (w + gap), 5, w, h)), "In-line pumps", List.of("Smaller, no motor"), "T-101", "column", inline, x, y);
        block(d, d.well(new Rect(5, 5 + h + gap, w, h)), "Free pairs", List.of("No stream: a utility takes the heat, the cooler stays"), "T-101", "column", full, x, y);
        block(d, d.well(new Rect(5 + w + gap, 5 + h + gap, w, h)), "PAs on near trays", List.of("Returns 8, 9, 10; draws 10, 11, 12"), "T-101", "column", near, x, y);
        block(d, d.well(new Rect(5 + 2 * (w + gap), 5 + h + gap, w, h)), "One PA round two others", List.of("Elbows keep each loop whole"), "T-101", "column", nested, x, y);
        block(d, d.well(new Rect(5 + 3 * (w + gap), 5 + h + gap, w, h)), "Every row", List.of("4 PAs, 2 steam, 4 draws, kettle, ejector, air"), "T-101", "column", rows, x, y);
    }

    private static Flowsheet withDoor(Flowsheet sheet, Consumer<JsonObject> change) {
        var units = new ArrayList<Flowsheet.Unit>();
        for (var unit : sheet.units()) units.add(unit.id().equals("T-101") ? new Flowsheet.Unit(unit.id(), unit.type(), unit.name(), unit.x(), unit.y(), edited(unit.params(), change), unit.unknown()) : unit);
        return new Flowsheet(sheet.basis(), units, sheet.streams(), sheet.settings(), sheet.sizing(), sheet.unknown());
    }

    private static void otherBlocks(GuiPrototypes.Door d) {
        int gap = 4, w = (d.w - 10 - gap) / 2, h = (d.h - 10 - gap) / 2;
        var defaults = (java.util.function.Function<String, Params>) type -> SheetEditor.defaults(type, () -> null);
        block(d, d.well(new Rect(5, 5, w, h)), "Heat exchanger", List.of("Bypass and ratio lines stay inside the block."), "E-101", "exchanger", defaults.apply("exchanger"), w / 2 - 32, 90);
        block(d, d.well(new Rect(5 + w + gap, 5, w, h)), "Kettle", List.of("Gas and liquid outlets, a tube side for the heat."), "E-102", "kettle", defaults.apply("kettle"), w / 2 - 35, 90);
        var heater = defaults.apply("fired_heater");
        block(d, d.well(new Rect(5, 5 + h + gap, w, h)), "Legacy fired heater", List.of("A saved series passage."), "H-101", "fired_heater",
                edited(heater, j -> j.addProperty("coils", "series")), w / 2 - 29, 56);
        block(d, d.well(new Rect(5 + w + gap, 5 + h + gap, w, h)), "Fired heater", List.of("Separate convection and radiant ports."), "H-102", "fired_heater",
                heater, w / 2 - 29, 56);
    }

    private static void opened(Path out) throws Exception {
        var folder = Path.of("tmp/w6/flowsheets");
        Files.createDirectories(folder);
        try (var old = Files.list(folder)) {
            for (var file : old.toList()) Files.delete(file);
        }
        var sheet = sample();
        FlowsheetFile.save(folder.resolve("CDU train.json"), sheet);
        var removed = withType(sheet, "H-101", "old_heater");
        FlowsheetFile.save(folder.resolve("Gas plant inlet.json"), removed);
        var updated = afterAnUpdate(removed);
        Files.writeString(folder.resolve("Broken.json"), "{ not a flowsheet");
        FlowsheetFile.save(FileColumns.autosave(folder, "CDU train", "unused"), sheet);
        FlowsheetFile.save(FileColumns.autosave(folder, null, "3f2a1c9e-7b10-4e55-9c1a-0d2f6e8b4a77"), sheet);
        var entries = FileColumns.entries(folder, examples(), T);
        var pages = new ArrayList<BufferedImage>();
        for (var skin : SKINS) {
            int ready = 0;
            while (!entries.get(ready).name().equals("CDU train")) ready++;
            int chosen = ready;
            pages.add(page(FileColumns.W, FileColumns.H, skin, (d, s) -> list(d, FileColumns.open(entries, chosen, T))));
            pages.add(page(FileColumns.W, FileColumns.H, skin, (d, s) -> {
                FileColumns.drawChanges(d.c, d.skin, T.get("flowsheet.file.changes_title", "Gas plant inlet"), FileColumns.changes(updated, FLUIDS, CATALOG, SimulatorRender::columnDoor, T), T.get("flowsheet.file.changes_foot"), d.w, d.h);
                var slots = com.wormzjl.icheme.client.gui.common.DialogColumns.footer(d.w, d.h, 2);
                d.skin.button(d.c, slots.get(0), T.get("flowsheet.file.cancel"), Skin.Press.REST, false);
                d.skin.button(d.c, slots.get(1), T.get("flowsheet.file.open"), Skin.Press.PRIMARY, false);
            }));
        }
        SimulatorPrototypes.grid(out, "17-file-and-repair", List.of("Open: the bundled example first, then the player's own files, an autosave beside its file (light door)", "After an update: what changed (light door)", "Open (dark door)", "After an update (dark door)"), pages);
        // Delete (owner 2026-11-04): on a file row, off on an example with its hover, and the prompt that confirms it.
        var deleting = new ArrayList<BufferedImage>();
        for (var skin : SKINS) {
            int file = 0;
            while (!entries.get(file).name().equals("CDU train")) file++;
            int mine = file;
            deleting.add(page(FileColumns.W, FileColumns.H, skin, (d, s) -> list(d, FileColumns.open(entries, mine, T))));
            deleting.add(page(FileColumns.W, FileColumns.H, skin, (d, s) -> {
                var l = FileColumns.open(entries, 0, T);
                list(d, l);
                var key = com.wormzjl.icheme.client.gui.common.DialogColumns.footer(d.w, d.h, l.keys().length).get(FileColumns.OPEN_DELETE);
                tooltip(d, l.off()[FileColumns.OPEN_DELETE], key.x() + key.w() / 2, key.y() + 6);
            }));
            deleting.add(page(FileColumns.W, FileColumns.H, skin, (d, s) -> {
                FileColumns.drawChanges(d.c, d.skin, T.get("flowsheet.file.delete_title", "CDU train"), FileColumns.deleting(T), "", d.w, d.h);
                var slots = com.wormzjl.icheme.client.gui.common.DialogColumns.footer(d.w, d.h, 2);
                d.skin.button(d.c, slots.get(0), T.get("flowsheet.file.cancel"), Skin.Press.REST, false);
                d.skin.button(d.c, slots.get(1), T.get("flowsheet.file.delete"), Skin.Press.PRIMARY, false);
            }));
        }
        SimulatorPrototypes.grid(out, "17b-open-delete", List.of("Open: a file of yours chosen, Delete on (light door)", "An example chosen: Delete off, its hover (light door)", "Delete confirms first (light door)",
                "A file chosen (dark door)", "An example chosen (dark door)", "Delete confirms (dark door)"), deleting);
        var prompts = new ArrayList<BufferedImage>();
        for (var skin : SKINS) {
            prompts.add(page(FileColumns.W, FileColumns.H, skin, (d, s) -> unsavedPrompt(d)));
            prompts.add(page(FileColumns.W, FileColumns.H, skin, (d, s) -> naming(d, T.get("flowsheet.file.save_title"), "CDU train", T.get("flowsheet.file.cancel"), T.get("flowsheet.file.to_clipboard"), T.get("flowsheet.file.save"))));
        }
        SimulatorPrototypes.grid(out, "25-unsaved-and-save-as", List.of("Open or Close with changes the block has not taken (light door)", "Save as: a file, or the clipboard as text (light door)", "Unsaved changes (dark door)", "Save as (dark door)"), prompts);
    }

    /** A file older than this version: an older revision, a component the package has lost, and a setting P-101 does not hold. */
    private static Flowsheet afterAnUpdate(Flowsheet sheet) {
        var basis = new Flowsheet.Basis(sheet.basis().packageId(), "r1", sheet.basis().components());
        var units = new ArrayList<Flowsheet.Unit>();
        for (var unit : sheet.units()) units.add(unit.id().equals("P-101") ? new Flowsheet.Unit(unit.id(), unit.type(), unit.name(), unit.x(), unit.y(), edited(unit.params(), j -> j.remove("rise")), unit.unknown()) : unit);
        var streams = new ArrayList<Flowsheet.Stream>();
        for (var stream : sheet.streams()) {
            if (!stream.name().equals("CRUDE")) {
                streams.add(stream);
                continue;
            }
            var amounts = new LinkedHashMap<>(stream.feed().amounts());
            amounts.put("Bitumen", amounts.values().stream().mapToDouble(Double::doubleValue).sum() * .0082);
            var feed = new Flowsheet.Feed(stream.feed().temperature(), stream.feed().pressure(), amounts, stream.feed().solids());
            streams.add(new Flowsheet.Stream(stream.id(), stream.name(), stream.from(), stream.to(), feed, stream.route(), stream.unknown()));
        }
        return new Flowsheet(basis, units, streams, sheet.settings(), sheet.sizing(), sheet.unknown());
    }

    /** {@code sheet} with unit {@code id}'s door changed by {@code change}, and without the streams {@code dropped}. */
    private static Flowsheet withDoor(Flowsheet sheet, String id, Consumer<JsonObject> change, String... dropped) {
        var units = new ArrayList<Flowsheet.Unit>();
        for (var unit : sheet.units()) {
            if (!unit.id().equals(id)) {
                units.add(unit);
                continue;
            }
            var json = unit.params().json().deepCopy();
            change.accept(json);
            units.add(new Flowsheet.Unit(unit.id(), unit.type(), unit.name(), unit.x(), unit.y(), new com.wormzjl.icheme.science.flowsheet.Params(json), unit.unknown()));
        }
        var streams = sheet.streams().stream().filter(stream -> !List.of(dropped).contains(stream.id())).toList();
        return new Flowsheet(sheet.basis(), units, streams, sheet.settings(), sheet.sizing(), sheet.unknown());
    }

    /**
     * S3b's sheets (batch 2026-11-02-process-simulator): members in parallel on T-101's Equipment page and on its block. Five
     * condenser shells, as Size all leaves the sample, and two PA 1 cooler shells; an air-cooled condenser of two banks; a
     * reboiled column with two kettles. A count changes no stream, so the counted sample keeps the sample's run.
     */
    private static void memberCounts(Path out, Flowsheet sheet, FlowsheetRun run, double seconds) throws Exception {
        var host = new Host(false, null);
        var counted = withDoor(sheet, "T-101", json -> {
            json.addProperty(com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.CONDENSER_UNITS, 5);
            json.getAsJsonArray("pumparounds").get(0).getAsJsonObject().addProperty(com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.UNITS, 2);
        });
        var air = withDoor(counted, "T-101", json -> {
            json.addProperty("condenser", ColumnComponents.Condenser.AIR_COOLER.name());
            json.addProperty(com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.CONDENSER_UNITS, 2);
            json.addProperty("reboiler_duty", 5e6);
            json.addProperty(com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.KETTLE_UNITS, 2);
        }, "CWS", "CWR");
        grid(out, "28-member-counts-door", DW, DH, List.of("The Equipment page: five condenser shells, two PA 1 cooler shells", "An air-cooled condenser of two banks, and two kettles"),
                List.of(unit(counted, run, "T-101", 3), unit(air, null, "T-101", 3)));
        sheet(out, "29-member-counts-block", W, H, List.of("The block: five condenser shells (×5 over the line into it), two PA 1 cooler shells (×2 by its cooler)", "Two air cooler banks and two kettles, not solved"),
                List.of(scene(counted, run, seconds, host, nothing()), scene(air, null, 0, host, nothing())));
    }

    /** A host whose last run and rating stand as a sizing left them, with a Size all in hand or not. */
    private record Sized(SimulatorHost.Finished finished, SimulatorRunner.Rated rated, SheetState.Running now) implements SimulatorHost {
        @Override public SimulatorHost.Finished last() {
            return finished;
        }

        @Override public SimulatorRunner.Rated rated() {
            return rated;
        }

        @Override public SheetState.Running running() {
            return now;
        }

        @Override public boolean canRun() {
            return true;
        }

        @Override public boolean stores() {
            return true;
        }
    }

    /** The Sizing tab of a screen on the rating's sheet, after what {@code player} does. */
    private static BiConsumer<GuiPrototypes.Door, Skin> sized(Sized host, Consumer<Scene> player) {
        return scene(host.rated().sheet(), host.finished().run(), host.finished().seconds(), host, s -> {
            s.finished = host.finished();
            s.tab = SimulatorFrame.Tab.SIZING;
            player.accept(s);
        });
    }

    /**
     * WP6's sheets (batch 2026-11-16-fouling-corrosion): the Materials tab on a real Size all of the sample, every unit rated for the four
     * materials: the heater picked, the column, a valve's trim, an exchanger kept Manual; and the Sizing door's requirements naming the material.
     */
    private static void materials(Path out, Flowsheet sheet, FlowsheetRun run, double seconds) throws Exception {
        var thermo = new FlowThermo(FluidThermodynamics.forNetwork(CATALOG, NETWORK), CATALOG, NETWORK, () -> {
        });
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        var rows = MaterialRuntime.with(CATALOG, NETWORK, () -> com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.rate(all.sheet(), all.run(), thermo, all.sized()));
        for (var row : rows.rows().values())
            System.out.printf("materials %s %s %.0f K auto %s %s%n", row.unit(), row.type(), row.temperature(), row.wall() ? row.auto() : "-",
                    row.wall() ? row.ratings().stream().map(r -> r.material() + "=" + String.format("%.3g", r.rate()) + "/" + r.mechanism()).toList() : "trim " + String.format("%.3g h", row.trim().life()));
        var finished = new SimulatorHost.Finished(all.sheet(), all.run(), seconds);
        var host = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true, rows), null);
        java.util.function.Function<Consumer<Scene>, BiConsumer<GuiPrototypes.Door, Skin>> tab = player -> scene(host.rated().sheet(), host.finished().run(), host.finished().seconds(), host, s -> {
            s.finished = host.finished();
            s.tab = SimulatorFrame.Tab.METALLURGY;
            player.accept(s);
        });
        String valve = rows.rows().values().stream().filter(r -> !r.wall()).map(r -> r.unit()).findFirst().orElse("V-101");
        sheet(out, "30-materials", W, H, List.of("H-101 picked: its four materials side by side", "T-101 picked", "A control valve: its trim", "E-101 kept Manual on stainless steel"),
                List.of(tab.apply(s -> s.materials.unit = "H-101"), tab.apply(s -> s.materials.unit = "T-101"), tab.apply(s -> s.materials.unit = valve), tab.apply(s -> {
                    s.materials.unit = "E-101";
                    com.wormzjl.icheme.client.gui.flowsheet.MaterialsPage.press(s.context(), s.materials, "materials/material/STAINLESS_STEEL");
                })));
        sheet(out, "31-materials-sizing", W, H, List.of("The Sizing door names H-101's material"), List.of(sized(host, s -> s.sizing.unit = "H-101")));
        sheet(out, "32-materials-least", SimulatorFrame.LEAST_W, SimulatorFrame.LEAST_H, List.of("The Materials tab at the least window, 464 by 254"),
                List.of(tab.apply(s -> s.materials.unit = "H-101")));
    }

    private static Flowsheet withSizing(Flowsheet sheet, SizingFacts facts) {
        return new Flowsheet(sheet.basis(), sheet.units(), sheet.streams(), sheet.settings(), facts, sheet.unknown());
    }

    /**
     * S4b's sheets (batch 2026-11-02-process-simulator): the Sizing tab's four views on a real Size all of the sample, a Fixed size
     * rated red, a run that is not steady, the type keys, the exchanger's door before and after sizing, and Size all mid-run.
     */
    private static void sizing(Path out, Flowsheet sheet, FlowsheetRun run, double seconds) throws Exception {
        var thermo = new FlowThermo(FluidThermodynamics.forNetwork(CATALOG, NETWORK), CATALOG, NETWORK, () -> {
        });
        long start = System.nanoTime();
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        double took = (System.nanoTime() - start) / 1e9;
        System.out.printf("sized: run %s, %d units, %d lines, %d paths, %.1f s%n", all.run().status(), all.sized().units().size(), all.sized().lines().size(), all.sized().paths().size(), took);
        var finished = new SimulatorHost.Finished(all.sheet(), all.run(), seconds + took);
        var host = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true), null);
        if ("sizing-controls".equals(System.getProperty("only"))) {
            Consumer<Scene> condenser = s -> s.sizing.unit = "T-101/condenser";
            Consumer<Scene> manual = s -> {
                condenser.accept(s);
                SizingPage.press(s.context(), s.sizing, "sizing/fixed");
            };
            var manualBody = sized(host, manual);
            sheet(out, "08-sizing-controls", W, H, List.of("Condenser: Auto", "Condenser: Manual, constructor size controls", "Manual, scrolled to the end", "Air cooler: Manual bay selector"),
                    List.of(sized(host, condenser), manualBody, (d, skin) -> manualBody.accept(new GuiPrototypes.Door(d.c, skin, d.w, d.h, true), skin), sized(host, s -> {
                        s.sizing.unit = "E-102";
                        SizingPage.press(s.context(), s.sizing, "sizing/fixed");
                    })));
            sheet(out, "09-build-requirements", W, H, List.of("Equipment counts and dimensions per physical unit"), List.of(sized(host, s -> s.sizing.view = SizingPage.View.BUILD)));
            return;
        }
        // E-101 kept at a 0.75 m shell: Fixed, rated red, and greyed until the next run.
        var held = all.sheet().sizing().unit("E-101");
        var kept = held.size() instanceof ExchangerSizing.Size e ? new ExchangerSizing.Size(false, e.shells(), .75, e.tubes()) : new ExchangerSizing.Size(false, 1, .75, 6);
        var fixed = withSizing(all.sheet(), all.sheet().sizing().with("E-101", held.with(SizingFacts.Mode.FIXED).with(kept)));
        var fixedHost = new Sized(finished, new SimulatorRunner.Rated(fixed, finished, MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.rate(fixed, all.run(), thermo)), false), null);
        var unsteady = new SimulatorHost.Finished(all.sheet(), FlowsheetRun.none(), 0);
        var unsteadyHost = new Sized(unsteady, new SimulatorRunner.Rated(all.sheet(), unsteady, MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.rate(all.sheet(), FlowsheetRun.none(), thermo)), false), null);
        sheet(out, "01-sizing-units", W, H, List.of("Units after Size all, E-101 selected", "T-101 selected: its block's members are rows under it", "E-101 kept Fixed at a 0.75 m shell: red, and greyed until the next run",
                "A run that is not steady: every item red"), List.of(sized(host, s -> s.sizing.unit = "E-101"), sized(host, s -> s.sizing.unit = "T-101"), sized(fixedHost, s -> s.sizing.unit = "E-101"), sized(unsteadyHost, nothing())));
        sheet(out, "02-sizing-lines", W, H, List.of("Lines: S-5 selected", "T-101's overhead selected"), List.of(sized(host, s -> {
            s.sizing.view = SizingPage.View.LINES;
            s.sizing.line = "S-5";
        }), sized(host, s -> {
            s.sizing.view = SizingPage.View.LINES;
            s.sizing.line = SheetSizing.member("T-101", "overhead");
        })));
        int pump = 0;
        for (int i = 0; i < all.sized().paths().size(); i++) if (all.sized().paths().get(i).start().equals("P-101")) pump = i;
        int p101 = pump;
        sheet(out, "03-sizing-pressure", W, H, List.of("Pressure: P-101's path", "The next path"), List.of(sized(host, s -> {
            s.sizing.view = SizingPage.View.PRESSURE;
            s.sizing.path = p101;
        }), sized(host, s -> {
            s.sizing.view = SizingPage.View.PRESSURE;
            s.sizing.path = p101 + 1;
        })));
        sheet(out, "04-sizing-build", W, H, List.of("Build: what the constructor builds, and the lines"), List.of(sized(host, s -> s.sizing.view = SizingPage.View.BUILD)));
        var heater = all.sheet().sizing().unit("H-101").with(SizingFacts.Mode.FIXED).with(
                new com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, 12));
        var vertical = withSizing(all.sheet(), all.sheet().sizing().with("H-101", heater));
        var verticalHost = new Sized(finished, new SimulatorRunner.Rated(vertical, finished, MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.rate(vertical, all.run(), thermo)), false), null);
        sheet(out, "05-sizing-types", W, H, List.of("H-101 as Auto proposes it", "Manual vertical heater: diameter selector", "The sheet draws H-101 as the type its size holds"),
                List.of(sized(host, s -> s.sizing.unit = "H-101"), sized(verticalHost, s -> s.sizing.unit = "H-101"), sized(host, s -> s.tab = SimulatorFrame.Tab.FLOWSHEET)));
        grid(out, "06-exchanger-door-sized", DW, DH, List.of("E-101 before sizing: the drops are the player's estimates", "E-101 sized: its drops are its law's at the run's flow"),
                List.of(unit(sheet, run, "E-101", 0), unit(all.sheet(), all.run(), "E-101", 0)));
        var plain = new SimulatorHost.Finished(sheet, run, seconds);
        var proposed = MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.rate(sheet, run, thermo));
        var rated = new SimulatorRunner.Rated(sheet, plain, proposed, false);
        sheet(out, "07-size-all-running", W, H, List.of("A run's end rates Auto's proposal", "Size all in hand: Stop in its place, the sheet locked", "Size all running the sheet again"),
                List.of(sized(new Sized(plain, rated, null), nothing()), sized(new Sized(plain, rated, new SheetState.Running(0.4, 0, 0, null, null, SheetState.Task.SIZE)), nothing()),
                        sized(new Sized(plain, rated, new SheetState.Running(14.2, 2, 30, "T-101", com.wormzjl.icheme.science.flowsheet.Report.Start.LAST, SheetState.Task.SIZE)), nothing())));
    }

    /**
     * A pump on carbon dioxide at 310 K, reduced density 0.8 and 1.2 (batch 2026-11-15-supercritical-fluids, S5): the feed's door
     * ("Dense" in the phase shares), the pump's door (its status line) and the Sizing tab with the pump selected (the Suction
     * density row, yellow below 0.86).
     */
    private static void dense(Path out) throws Exception {
        var model = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
        var thermo = new FlowThermo(model, CATALOG, NETWORK, () -> {
        });
        double[] co2 = new double[model.componentCount()];
        co2[model.components().indexOf("CarbonDioxide")] = 1;
        for (double delta : new double[]{.8, 1.2}) {
            double lo = 1e5, hi = 8e7;
            for (int i = 0; i < 200 && hi - lo > 1e-13 * hi; i++) {
                double mid = (lo + hi) / 2;
                if (MaterialRuntime.with(CATALOG, NETWORK, () -> model.flashTP(310, mid, co2, () -> {
                })).reducedDensity() < delta) lo = mid;
                else hi = mid;
            }
            double p = (lo + hi) / 2;
            var sheet = new Sheet().unit("P-1", "pump", 220, 90, SheetEditor.defaults("pump", () -> null))
                    .feed("CO2", "P-1", "in", new Flowsheet.Feed(310, p, new LinkedHashMap<>(java.util.Map.of("CarbonDioxide", 100.)), List.of()), 100, 100).product("OUT", "P-1", "out", 360, 100).build();
            var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
            }, null, FlowsheetSolver.Progress.NONE);
            var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
            var pump = all.sized().units().get("P-1");
            System.out.printf("dense %.1f: %.6g Pa, run %s, pump %s%n", delta, p, run.status(), pump == null ? "unsized" : pump.rating().readings());
            var finished = new SimulatorHost.Finished(all.sheet(), all.run(), 1);
            var host = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true), null);
            String tag = String.format(java.util.Locale.ROOT, "%.1f", delta).replace('.', '_');
            grid(out, "dense-" + tag + "-doors", DW, DH, List.of("CO2 at 310 K, reduced density " + delta + ": the feed", "The pump"),
                    List.of(stream(sheet, run, "CO2", 0), unit(sheet, run, "P-1", 0)));
            sheet(out, "dense-" + tag + "-sizing", W, H, List.of("Sizing: the pump on reduced density " + delta), List.of(sized(host, s -> s.sizing.unit = "P-1")));
        }
    }

    /**
     * The Pump tile's plunger pump (batch 2026-11-15-supercritical-fluids, S8; -Donly=plunger): a pump on carbon dioxide at 310 K,
     * reduced density 0.7, sized by Size all (Auto proposes a plunger pump: its suction is lighter than the centrifugal pump's
     * density row), and the same pump kept a centrifugal pump (its Suction density row yellow); the pump's door.
     */
    /** The electric desalter (WP6 P5a): the medium crude with 5 % wash water at 120 °C and 10 bar, its door's tabs and its Sizing tab after Size all. */
    private static void desalter(Path out) throws Exception {
        var model = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
        var thermo = new FlowThermo(model, CATALOG, NETWORK, () -> {
        });
        var feed = crude(393.15, 10e5);
        double oil = 0;
        for (var e : feed.amounts().entrySet()) oil += e.getValue() * thermo.molarMass(model.components().indexOf(e.getKey()));
        var amounts = new LinkedHashMap<>(feed.amounts());
        amounts.merge("Water", .05 * oil / thermo.waterMass(), Double::sum);
        var sheet = new Sheet().unit("V-101", "desalter", 220, 90, SheetEditor.defaults("desalter", () -> null))
                .feed("CRUDE", "V-101", "in", new Flowsheet.Feed(393.15, 10e5, amounts, List.of(), new com.google.gson.JsonObject(),
                        // WP6 P5b: the medium crude's assay, 91 mg/kg of chloride, 0.1667 of it hydrolysable, so the door's Removed reads.
                        new Flowsheet.Crude("medium_crude", Map.of(), new com.google.gson.JsonObject(), Map.of("salt", 91e-6 * (1 - .1667), "hydrolysable_chloride", 91e-6 * .1667))), 100, 100).product("OIL", "V-101", "oil", 360, 60).product("BRINE", "V-101", "brine", 360, 140).build();
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        var unit = all.sized().units().get("V-101");
        System.out.printf("desalter: run %s, readings %s, size %s, %s%n", run.status(), run.reports().get("V-101").readings(), unit == null ? "unsized" : unit.size(), unit == null ? "" : unit.rating().readings());
        var finished = new SimulatorHost.Finished(all.sheet(), all.run(), 1);
        var host = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true), null);
        // The least window, 464 by 254: the door column scrolls in its view, opened and at its end (references/fit-and-scale.md).
        for (var skin : SKINS) {
            var pages = new ArrayList<BufferedImage>();
            var names = new ArrayList<String>();
            for (int tab = 0; tab < 2; tab++)
                for (boolean end : new boolean[]{false, true}) {
                    var door = unitDoor(new Scene(sheet, run, 3.6, new Host(false, null)), "V-101", tab);
                    pages.add(GuiPrototypes.render(new GuiPrototypes.Prototype("desalter-door", SimulatorFrame.LEAST_W, SimulatorFrame.LEAST_H, (d, s) -> d.c.batch(() -> door(d, door, true)), true), skin, end));
                    names.add((tab == 0 ? "The desalter's Design tab" : "Its Streams tab") + (end ? ", scrolled to its end" : ", opened") + (skin == PanelSkin.LIGHT ? " (light door)" : " (dark door)"));
                }
            SimulatorPrototypes.stack(out.resolve("desalter-door" + (skin == PanelSkin.LIGHT ? "" : "-dark") + ".png"), names, pages, List.of());
        }
        sheet(out, "desalter-sizing", W, H, List.of("Size all: Auto proposes the desalter"), List.of(sized(host, s -> s.sizing.unit = "V-101")));
    }

    /** The adsorber set (batch 2026-12-25-pressure-swing-adsorption, S1): a hydrogen feed over four beds of activated carbon, its door before and after the run, on feed steps and a set pressure, refused for want of an adsorbent, and its Sizing tab. */
    private static void adsorber(Path out) throws Exception {
        var model = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
        var thermo = new FlowThermo(model, CATALOG, NETWORK, () -> {
        });
        String set = "{\"adsorbent\":\"activated_carbon\",\"beds\":4,\"diameter\":2.6,\"pressure_mode\":\"inlet\",\"pressure\":2100000%s}";
        var feed = new Flowsheet.Feed(310, 22e5, Map.of("Hydrogen", 170.63, "CarbonDioxide", 39.55, "Methane", 9.04, "CarbonMonoxide", 5.65, "Nitrogen", 1.13), List.of(), new com.google.gson.JsonObject());
        java.util.function.Function<String, Flowsheet> with = settings -> new Sheet().unit("X-101", "swing_adsorber", 220, 90, settings).feed("SYNGAS", "X-101", "in", feed, 100, 100)
                .product("HYDROGEN", "X-101", "product", 360, 140).product("TAIL GAS", "X-101", "off_gas", 360, 60).build();
        var sheet = with.apply(set.formatted(""));
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        System.out.printf("adsorber: run %s, readings %s%n", run.status(), run.reports().get("X-101").readings());
        var fed = with.apply(set.formatted(",\"step_mode\":\"feed\"").replace("\"inlet\"", "\"set\""));
        var bare = with.apply("{\"pressure_mode\":\"inlet\"}");
        var refused = FlowsheetEngine.run(bare, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        record Page(String name, Flowsheet sheet, FlowsheetRun run, int tab) {
        }
        for (var skin : SKINS) {
            var pages = new ArrayList<BufferedImage>();
            var names = new ArrayList<String>();
            for (var page : List.of(new Page("The adsorber set's Design tab after a run", sheet, run, 0), new Page("Steps on feed, a set pressure", fed, run, 0), new Page("No adsorbent chosen", bare, refused, 0), new Page("Its Streams tab", sheet, run, 1)))
                for (boolean end : new boolean[]{false, true}) {
                    var door = unitDoor(new Scene(page.sheet(), page.run(), 3.6, new Host(false, null)), "X-101", page.tab());
                    pages.add(GuiPrototypes.render(new GuiPrototypes.Prototype("adsorber-door", SimulatorFrame.LEAST_W, SimulatorFrame.LEAST_H, (d, s) -> d.c.batch(() -> door(d, door, true)), true), skin, end));
                    names.add(page.name() + (end ? ", scrolled to its end" : ", opened") + (skin == PanelSkin.LIGHT ? " (light door)" : " (dark door)"));
                }
            SimulatorPrototypes.stack(out.resolve("adsorber-door" + (skin == PanelSkin.LIGHT ? "" : "-dark") + ".png"), names, pages, List.of());
        }
        for (var skin : SKINS) {
            var pages = new ArrayList<BufferedImage>();
            for (boolean end : new boolean[]{false, true}) {
                var door = unitDoor(new Scene(sheet, run, 3.6, new Host(false, null)), "X-101", 0);
                pages.add(GuiPrototypes.render(new GuiPrototypes.Prototype("adsorber-door-wide", DW, DH, (d, s) -> d.c.batch(() -> door(d, door, true)), true), skin, end));
            }
            SimulatorPrototypes.stack(out.resolve("adsorber-door-wide" + (skin == PanelSkin.LIGHT ? "" : "-dark") + ".png"), List.of("The adsorber set's door at its full size", "Scrolled to its end"), pages, List.of());
        }
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        var finished = new SimulatorHost.Finished(all.sheet(), all.run(), 1);
        var host = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true), null);
        sheet(out, "adsorber-palette", W, H, List.of("The set on the sheet and its tile in the palette"), List.of(scene(sheet, run, 3.6, new Host(false, null), s -> s.category = 2)));
        sheet(out, "adsorber-palette-least", SimulatorFrame.LEAST_W, SimulatorFrame.LEAST_H, List.of("The same in the least window"), List.of(scene(sheet, run, 3.6, new Host(false, null), s -> s.category = 2)));
        sheet(out, "adsorber-sizing", W, H, List.of("The adsorber set on the Sizing tab"), List.of(sized(host, s -> s.sizing.unit = "X-101")));
    }

    /** A host on a block after a steady run: its rating and its trickle beds' catalyst lives (S2), which hold for that run. */
    private record Designer(SimulatorHost.Finished finished, SimulatorRunner.Rated rated, SimulatorRunner.Lives lives) implements SimulatorHost {
        @Override public SimulatorHost.Finished last() {
            return finished;
        }

        @Override public SimulatorRunner.Rated rated() {
            return rated;
        }

        @Override public SimulatorRunner.Lives lives() {
            return lives;
        }

        @Override public boolean canRun() {
            return true;
        }
    }

    /**
     * The reactor designer (batch 2026-12-11-catalyst-trickle-bed, S2; {@code -Donly=reactor-designer}): the trickle bed's door
     * from shipped code on a real run. 1 kg/s of diesel (the network's cuts boiling from 200 to 370 °C, the default crude's
     * contents) at 335 °C and 65 bar with 15 mol/s of hydrogen, and a cold hydrogen quench; the reactor 1.2 m across, zones of 1,
     * 1.5 and 2 m of the reference catalyst, a plain distributor under zone 1 and a quench under zone 2, three thermowells. Its
     * rating and its catalyst life are worked out as the runner does after a run. Every page (Profiles with each curve, Catalyst
     * also with Copy from item's refusal), both themes, at the screen's door in a 464 by 254 and a 320 by 240 window, opened and
     * with its column scrolled to its end. Prints the run, the life's ends and each zone's plugged hour.
     */
    private static void reactorDesigner(Path out) throws Exception {
        var model = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
        var thermo = new FlowThermo(model, CATALOG, NETWORK, () -> {
        });
        var ids = model.components();
        var axis = new com.wormzjl.icheme.science.reactor.EngineBedThermo(model).axis(model.tagModel().tags());
        var cuts = com.wormzjl.icheme.science.reactor.BedSolve.Cuts.of(CATALOG, NETWORK, axis);
        var picked = new ArrayList<Integer>();
        for (int i = 0; i < ids.size(); i++)
            if (axis.cut()[i] && CATALOG.name(ids.get(i)).kind().equals("petroleum_fraction") && cuts.boilingKelvin()[i] >= 473.15 && cuts.boilingKelvin()[i] <= 643.15) picked.add(i);
        var amounts = new LinkedHashMap<String, Double>();
        for (int i : picked) amounts.put(ids.get(i), 1. / picked.size() / axis.molarMass()[i]);
        var diesel = new Flowsheet.Feed(608.15, 65e5, amounts, List.of(), new JsonObject(), new Flowsheet.Crude("diesel", Map.of(), new JsonObject(), Map.of()));
        var reference = com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.REFERENCE_CATALYST;
        String c = "\"catalyst\": \"" + reference + "\"";
        var door = "{\"diameter\": 1.2, \"pressure\": 6e6, \"age_hours\": 0, \"zones\": [{\"height\": 1, " + c + "}, {\"height\": 1.5, " + c + "}, {\"height\": 2, " + c + "}],"
                + " \"quench\": [{\"on\": \"off\"}, {\"on\": \"on\", \"flow\": 0.02, \"capacity\": 0.05}],"
                + " \"thermowells\": [{\"zone\": 0, \"depth\": 0.5}, {\"zone\": 1, \"depth\": 1}, {\"zone\": 2, \"depth\": 1.5}]}";
        var sheet = new Sheet().unit("R-201", com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.TYPE, 220, 90, door)
                .feed("DIESEL", "R-201", "feed", diesel, 100, 70).feed("HYDROGEN", "R-201", "hydrogen", new Flowsheet.Feed(608.15, 65e5, Map.of("Hydrogen", 15.), List.of()), 100, 110)
                .feed("QUENCH", "R-201", "quench", new Flowsheet.Feed(323.15, 65e5, Map.of("Hydrogen", 10.), List.of()), 100, 150).product("EFFLUENT", "R-201", "effluent", 360, 100).build()
                .withCatalysts(List.of(new Flowsheet.Catalyst(reference, CATALOG.catalysts().designs().get(reference).design())));
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        var report = run.reports().get("R-201");
        System.out.printf("reactor designer: run %s, readings %s, notes %s%n", run.status(), report == null ? "none" : report.readings(), com.wormzjl.icheme.client.gui.flowsheet.NoteText.all(run));
        var finished = new SimulatorHost.Finished(sheet, run, 2.4);
        var sized = MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.rate(sheet, run, thermo));
        var units = MaterialRuntime.with(CATALOG, NETWORK, () -> SimulatorRunner.Lives.of(sheet, run, thermo));
        var life = units.lives().get("R-201");
        if (life == null) System.out.printf("reactor designer: no life, %s%n", units.refused());
        else System.out.printf("reactor designer: life %d steps, sulfur %.1f to %.1f mg/kg, drop %.0f to %.0f Pa, plugged %s, stopped %.0f h %s%n", life.steps().size(),
                life.steps().isEmpty() ? Double.NaN : life.steps().getFirst().sulfur() * 1e6, life.steps().isEmpty() ? Double.NaN : life.steps().getLast().sulfur() * 1e6,
                life.steps().isEmpty() ? Double.NaN : life.steps().getFirst().pressureDrop(), life.steps().isEmpty() ? Double.NaN : life.steps().getLast().pressureDrop(),
                java.util.Arrays.toString(life.pluggedHours()), life.stoppedHours(), life.stoppedWhy());
        var host = new Designer(finished, new SimulatorRunner.Rated(sheet, finished, sized, false), new SimulatorRunner.Lives(finished, units));
        designerTours(out, tab -> {
            var view = new Door.View();
            view.tab = tab;
            return UnitDoors.door(new Scene(sheet, run, 2.4, host).context(), "R-201", view);
        });
        String[] names = {"Reactor", "Catalyst", "Profiles", "Catalyst life", "Equipment"};
        for (int[] window : new int[][]{{464, 254}, {320, 240}}) {
            int w = com.wormzjl.icheme.client.gui.common.FluidGuiLayout.imageWidth(window[0]), h = com.wormzjl.icheme.client.gui.common.FluidGuiLayout.imageHeight(window[1]);
            for (var skin : SKINS) {
                var pages = new ArrayList<BufferedImage>();
                var titles = new ArrayList<String>();
                // Each page; Profiles once a curve; Catalyst again with Copy from item's refusal on its last row.
                var views = new ArrayList<Door.View>();
                var labels = new ArrayList<String>();
                for (int page = 0; page < names.length; page++)
                    for (int curve = 0; curve < (page == 2 ? 2 : 1); curve++) {
                        var view = new Door.View();
                        view.tab = page;
                        view.zone = 1;
                        view.well = 1;
                        view.curve = curve;
                        views.add(view);
                        labels.add(names[page] + (page == 2 ? curve == 0 ? ", temperature" : ", pressure" : ""));
                    }
                var refused = new Door.View();
                refused.tab = 1;
                refused.zone = 1;
                refused.refusal = "door.reactor.no_item";
                views.add(refused);
                labels.add("Catalyst, Copy from item with no catalyst in hand");
                for (int i = 0; i < views.size(); i++)
                    for (boolean end : new boolean[]{false, true}) {
                        var shown = UnitDoors.door(new Scene(sheet, run, 2.4, host).context(), "R-201", views.get(i));
                        pages.add(GuiPrototypes.render(new GuiPrototypes.Prototype("reactor-designer", w, h, (dd, s) -> dd.c.batch(() -> door(dd, shown, true)), true), skin, end));
                        titles.add(labels.get(i) + (end ? ", scrolled to its end" : ", opened") + " at " + window[0] + " by " + window[1] + (skin == PanelSkin.LIGHT ? " (light door)" : " (dark door)"));
                    }
                SimulatorPrototypes.stack(out.resolve("reactor-designer-" + window[0] + (skin == PanelSkin.LIGHT ? "" : "-dark") + ".png"), titles, pages, List.of());
            }
        }
    }

    /** The designer's five tours stop by stop, on a door tall enough that no row scrolls, each anchor resolved as the screen resolves it. */
    private static void designerTours(Path out, java.util.function.IntFunction<Door> page) throws Exception {
        var tours = com.wormzjl.icheme.science.tutorial.guide.TourFile.load();
        var words = new com.wormzjl.icheme.client.gui.tutorial.TourLayout.Words(HeatDiagramRender.tr("tutorial.icheme.tour.back"), HeatDiagramRender.tr("tutorial.icheme.tour.next"),
                HeatDiagramRender.tr("tutorial.icheme.tour.done"), HeatDiagramRender.tr("tutorial.icheme.tour.close"), HeatDiagramRender.tr("tutorial.icheme.tour.show_me"));
        int w = 448, h = 720;
        for (int tab = 0; tab < 5; tab++) {
            var tour = tours.get(com.wormzjl.icheme.client.gui.flowsheet.SimulatorTour.reactorPage(tab));
            var shown = page.apply(tab);
            var pages = new ArrayList<BufferedImage>();
            var titles = new ArrayList<String>();
            for (int i = 0; i < tour.stops().size(); i++) {
                int stop = i;
                String anchor = tour.stops().get(i).anchor();
                titles.add("Stop " + (i + 1) + ": " + anchor);
                pages.add(GuiPrototypes.render(new GuiPrototypes.Prototype("tour", w, h, (d, s) -> {
                    d.c.batch(() -> door(d, shown, true));
                    var lit = com.wormzjl.icheme.client.gui.flowsheet.SimulatorTour.editorFrame(shown, w, h, d.m).get(anchor);
                    var area = com.wormzjl.icheme.client.gui.flowsheet.DoorFrame.areas(shown, w, h).getFirst();
                    if (lit == null) lit = com.wormzjl.icheme.client.gui.common.TourAnchors.find(anchor, Column.place(shown.columns().getFirst(), area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT),
                            key -> HeatDiagramRender.tr("gui.icheme." + key));
                    if (lit == null) {
                        System.out.println("DESIGNER TOUR " + tour.page() + ": no anchor for " + anchor);
                        return;
                    }
                    boolean last = stop == tour.stops().size() - 1;
                    com.wormzjl.icheme.client.gui.tutorial.TourLayout.of(w, h, lit, HeatDiagramRender.tr(tour.key(stop)), stop == 0, last, last && tour.shows(), words, d.m).draw(d.c, d.skin, null);
                }, true), PanelSkin.LIGHT, false));
            }
            SimulatorPrototypes.stack(out.resolve("tour-" + tour.page().replace('.', '-') + ".png"), titles, pages, List.of());
        }
    }

    private static void plunger(Path out) throws Exception {
        var model = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
        var thermo = new FlowThermo(model, CATALOG, NETWORK, () -> {
        });
        double[] co2 = new double[model.componentCount()];
        co2[model.components().indexOf("CarbonDioxide")] = 1;
        double delta = .7, lo = 1e5, hi = 8e7;
        for (int i = 0; i < 200 && hi - lo > 1e-13 * hi; i++) {
            double mid = (lo + hi) / 2;
            if (MaterialRuntime.with(CATALOG, NETWORK, () -> model.flashTP(310, mid, co2, () -> {
            })).reducedDensity() < delta) lo = mid;
            else hi = mid;
        }
        double p = (lo + hi) / 2;
        var sheet = new Sheet().unit("P-1", "pump", 220, 90, SheetEditor.defaults("pump", () -> null))
                .feed("CO2", "P-1", "in", new Flowsheet.Feed(310, p, new LinkedHashMap<>(java.util.Map.of("CarbonDioxide", 100.)), List.of()), 100, 100).product("OUT", "P-1", "out", 360, 100).build();
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        var pump = all.sized().units().get("P-1");
        System.out.printf("plunger %.1f: %.6g Pa, run %s, size %s, pump %s%n", delta, p, run.status(), pump == null ? "unsized" : pump.size(), pump == null ? "unsized" : pump.rating().readings());
        var finished = new SimulatorHost.Finished(all.sheet(), all.run(), 1);
        var host = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true), null);
        var centrifugal = withSizing(all.sheet(), all.sheet().sizing().with("P-1", all.sheet().sizing().unit("P-1").with(SizingFacts.Mode.FIXED).typed(UnitType.CENTRIFUGAL_PUMP)
                .with(new com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing.Size(Double.parseDouble(System.getProperty("discharge", ".1"))))));
        var kept = MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.rate(centrifugal, all.run(), thermo));
        var keptPump = kept.units().get("P-1");
        System.out.printf("centrifugal kept: size %s, pump %s%n", keptPump == null ? "unsized" : keptPump.size(), keptPump == null ? "unsized" : keptPump.rating().readings());
        var keptHost = new Sized(finished, new SimulatorRunner.Rated(centrifugal, finished, kept, false), null);
        grid(out, "plunger-0_7-doors", DW, DH, List.of("CO2 at 310 K, reduced density 0.7: the feed", "The pump"),
                List.of(stream(sheet, run, "CO2", 0), unit(all.sheet(), all.run(), "P-1", 0)));
        sheet(out, "plunger-0_7-sizing", W, H, List.of("Size all: Auto proposes a plunger pump", "The same pump Fixed as a centrifugal pump"),
                List.of(sized(host, s -> s.sizing.unit = "P-1"), sized(keptHost, s -> s.sizing.unit = "P-1")));
    }

    /**
     * S5's sheets (batch 2026-11-02-process-simulator): Send to block on the Sizing tab after one Size all of the sample and after a second, with
     * what its hover says; then the constructor's Import page listing the designs Send to block stores, Import on the choice page, and
     * the condenser landed on the draft.
     */
    private static void send(Path out, Flowsheet sheet, FlowsheetRun run, double seconds) throws Exception {
        var thermo = new FlowThermo(FluidThermodynamics.forNetwork(CATALOG, NETWORK), CATALOG, NETWORK, () -> {
        });
        var first = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        var second = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(first.sheet(), first.run(), thermo, FlowsheetSolver.Progress.NONE));
        int red1 = SizingPage.reds(first.sized()), red2 = SizingPage.reds(second.sized());
        var designs = SheetSizing.designs(second.sheet(), second.sized());
        System.out.printf("send: first Size all %d red, second %d red; %d designs%n", red1, red2, designs.size());
        for (var round : List.of(first, second)) {
            String which = round == first ? "first" : "second";
            round.sized().units().forEach((id, unit) -> {
                if (unit.rating().lamp() == com.wormzjl.icheme.science.flowsheet.sizing.Lamp.RED) System.out.println("red after the " + which + ": unit " + id + " " + unit.rating().closest());
            });
            round.sized().lines().forEach((id, line) -> {
                if (line.line().flows() && line.rating().lamp() == com.wormzjl.icheme.science.flowsheet.sizing.Lamp.RED) System.out.println("red after the " + which + ": line " + id + " " + line.rating().closest());
            });
            for (var path : round.sized().paths())
                if (path.rating().lamp() == com.wormzjl.icheme.science.flowsheet.sizing.Lamp.RED) System.out.println("red after the " + which + ": path " + path.start() + " " + path.rating().closest());
        }
        var f1 = new SimulatorHost.Finished(first.sheet(), first.run(), seconds);
        var f2 = new SimulatorHost.Finished(second.sheet(), second.run(), seconds);
        var host1 = new Sized(f1, new SimulatorRunner.Rated(first.sheet(), f1, first.sized(), true), null);
        var host2 = new Sized(f2, new SimulatorRunner.Rated(second.sheet(), f2, second.sized(), true), null);
        String hint1 = red1 > 0 ? HeatDiagramRender.tr("gui.icheme.flowsheet.sizing.send_red", red1) : HeatDiagramRender.tr("gui.icheme.flowsheet.sizing.send_hint", designs.size());
        String hint2 = red2 > 0 ? HeatDiagramRender.tr("gui.icheme.flowsheet.sizing.send_red", red2) : HeatDiagramRender.tr("gui.icheme.flowsheet.sizing.send_hint", designs.size());
        sheet(out, "01-send-to-block", W, H, List.of("One Size all. Send's hover: " + hint1, "A second Size all. Send's hover: " + hint2),
                List.of(sized(host1, nothing()), sized(host2, nothing())));
        var t = GuiPrototypes.DIALOG;
        var outlet = new ConstructorColumn.Outlet(1, 0, GuiPrototypes.STANDING);
        var condenser = designs.stream().filter(d -> d.member().equals("condenser")).findFirst().orElseThrow();
        var shape = condenser.shape();
        var landed = ConstructorColumn.design(new ConstructorColumn.Design(VesselPlacement.Form.EXCHANGER, shape.diameter(), (int) Math.round(shape.tangentLength()), shape.support(), 3, 0, 0,
                shape.bank(), null, outlet, 16, com.wormzjl.icheme.science.equipment.TowerBank.ONE), t);
        // The screen keeps what the unit holds on its display, as it does for any draft, and sends the import's message to chat.
        var held = UnitDesign.of(shape.kind()).held(shape);
        String said = HeatDiagramRender.tr("message.icheme.equipment.imported_unit", t.get(ConstructorColumn.KEY + "import.member", condenser.tag(), t.get("flowsheet.sizing.member.condenser")),
                t.get("vessel.title.exchanger"), condenser.count());
        grid(out, "02-constructor-import", 464, 254, List.of("Import: the designs Send to block stored", "Import on the choice page, beside the last groups", "The condenser landed on the draft. Chat: " + said),
                List.of((d, s) -> GuiPrototypes.constructorDoor(d, ConstructorColumn.imports(designs.stream().map(x -> ConstructorColumn.listed(x, t)).toList(), t), t.get(ConstructorColumn.KEY + "group.imports"), "back", null, 0, java.util.Map.of()),
                        (d, s) -> GuiPrototypes.constructorDoor(d, ConstructorColumn.choose(ConstructorColumn.Category.HEAT, ConstructorColumn.Equipment.EXCHANGER, 16, t),
                                HeatDiagramRender.tr("block.icheme.equipment_constructor"), "back", null, 0, java.util.Map.of()),
                        (d, s) -> GuiPrototypes.constructorDoor(d, landed, t.get("vessel.title.exchanger"), "change", t.get(ConstructorColumn.KEY + held.key(), held.args()), Palette.ACCENT, java.util.Map.of())));
    }

    /** W10's load: nitrogen with a little steam at 20 kPa and 50 °C. */
    private static Flowsheet.Feed ejectorLoad() {
        var amounts = new LinkedHashMap<String, Double>();
        amounts.put("Nitrogen", 10.);
        amounts.put("Water", .5);
        return new Flowsheet.Feed(323.15, 2e4, amounts, List.of());
    }

    private static Flowsheet.Feed motiveSteam(double molPerSecond) {
        var amounts = new LinkedHashMap<String, Double>();
        amounts.put("Water", molPerSecond);
        return new Flowsheet.Feed(460, 1e6, amounts, List.of());
    }

    /**
     * Main plan W10's sheets (batch 2026-11-02-process-simulator): the lit ejector tile on a small vacuum sheet, its Motive port free,
     * wired at 1.1 times the need and at 0.9 times it; their doors; the column block's Motive steam port, and the door's Ejector group;
     * the Sizing rows of the three. W10b draws them again on the vacuum set's law S1.
     */
    private static void ejector(Path out) throws Exception {
        var thermo = new FlowThermo(FluidThermodynamics.forNetwork(CATALOG, NETWORK), CATALOG, NETWORK, () -> {
        });
        String door = "{\"discharge\":1.2e5,\"motive\":1e6}";
        var free = new Sheet().unit("J-101", "ejector", 120, 60, door).feed("LOAD", "J-101", "suction", ejectorLoad(), 60, 40).product("S-1", "J-101", "discharge", 260, 70).build();
        var freeRun = FlowsheetEngine.run(free, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        double need = freeRun.reports().get("J-101").readings().get("need"), waterMass = MaterialRuntime.with(CATALOG, NETWORK, () -> thermo.waterMass());
        System.out.printf("ejector: free run %s, need %.3f kg/s (%.0f kg/h), notes %s%n", freeRun.status(), need, 3600 * need, com.wormzjl.icheme.client.gui.flowsheet.NoteText.all(freeRun));
        var sheet = new Sheet().unit("J-101", "ejector", 120, 60, door).feed("LOAD", "J-101", "suction", ejectorLoad(), 60, 40).product("S-1", "J-101", "discharge", 260, 70)
                .unit("J-102", "ejector", 120, 160, door).feed("LOAD-2", "J-102", "suction", ejectorLoad(), 60, 140).feed("STEAM-2", "J-102", "motive", motiveSteam(1.1 * need / waterMass), 40, 170)
                .product("S-2", "J-102", "discharge", 260, 170)
                .unit("J-103", "ejector", 120, 260, door).feed("LOAD-3", "J-103", "suction", ejectorLoad(), 60, 240).feed("STEAM-3", "J-103", "motive", motiveSteam(.9 * need / waterMass), 40, 270)
                .product("S-3", "J-103", "discharge", 260, 270).build();
        long start = System.nanoTime();
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        double seconds = (System.nanoTime() - start) / 1e9;
        System.out.printf("ejector sheet: %s, mass gap %.3g, heat gap %.3g W, notes %s%n", run.status(), run.massGap(), run.heatGap(), com.wormzjl.icheme.client.gui.flowsheet.NoteText.all(run));
        var host = new Host(false, null);
        sheet(out, "01-ejector-tile", W, H, List.of("The Machines tiles: the steam ejector lit. J-101 selected: its Motive port free, a utility at the need",
                        "J-102 selected: Motive wired at 1.1 times the need", "J-103 selected: Motive wired at 0.9 times the need, short"),
                List.of(scene(sheet, run, seconds, host, s -> {
                    s.category = 4;
                    s.gestures.select(new SheetGestures.Selection(true, "J-101"));
                }), scene(sheet, run, seconds, host, s -> s.gestures.select(new SheetGestures.Selection(true, "J-102"))),
                        scene(sheet, run, seconds, host, s -> s.gestures.select(new SheetGestures.Selection(true, "J-103")))));
        grid(out, "02-ejector-doors", DW, DH, List.of("J-101's door: the two pressures, the steam the law needs", "J-103's door: its wired steam short of the need", "J-102's streams"),
                List.of(unit(sheet, run, "J-101", 0), unit(sheet, run, "J-103", 0), unit(sheet, run, "J-102", 1)));

        // The column block under ambient pressure: its ejector on the vapour line, with the Motive steam port.
        var exchanger = edited(ColumnDoor.from(BASE, ColumnComponents.Condenser.EXCHANGER), j -> {
            j.addProperty("top_pressure", .3e5);
            j.add("draws", new com.google.gson.JsonArray());
            j.add("pumparounds", pumparounds(4, 6));
        });
        var air = edited(exchanger, j -> j.addProperty("condenser", ColumnComponents.Condenser.AIR_COOLER.name()));
        sheet(out, "03-ejector-block", W, H, List.of("The block's Motive steam port"), List.of((d, skin) -> {
            int gap = 4, w = (d.w - 10 - gap) / 2, x = (w - ColumnBlock.WIDTH) / 2, y = 76;
            block(d, d.well(new Rect(5, 5, w, d.h - 10)), "Top 30 kPa, exchanger condenser", List.of("The cooling water's pair one pitch higher", "Motive steam enters under it"), "T-101", "column", exchanger, x, y);
            block(d, d.well(new Rect(5 + w + gap, 5, w, d.h - 10)), "Top 30 kPa, air-cooled condenser", List.of("No cooling water pair"), "T-101", "column", air, x, y);
        }));
        var vacuum = new Sheet().unit("T-101", "column", 40, 20, exchanger).build();
        var equipment = new Door.View();
        equipment.tab = 3;
        grid(out, "04-ejector-column-door", DW, DH, List.of("The column door's Equipment page: the Ejector group's two pressures"),
                List.of((d, s) -> door(d, ColumnDoors.door(new Scene(vacuum, null, 0, host).context(), "T-101", equipment))));

        // The Sizing tab after Size all: the free port's bore, the wired ports' motive rows.
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        for (var id : List.of("J-101", "J-102", "J-103")) {
            var unit = all.sized().units().get(id);
            System.out.printf("sized %s: %s, lamp %s, closest %s%n", id, unit.size(), unit.rating().lamp(), unit.rating().closest());
        }
        var finished = new SimulatorHost.Finished(all.sheet(), all.run(), seconds);
        var sized = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true), null);
        sheet(out, "05-ejector-sizing", W, H, List.of("J-101 after Size all: the suction holds the load with its spare", "J-102: the wired steam between the need and 1.20 times it", "J-103: the wired steam short of the need"),
                List.of(sized(sized, s -> s.sizing.unit = "J-101"), sized(sized, s -> s.sizing.unit = "J-102"), sized(sized, s -> s.sizing.unit = "J-103")));
    }

    /**
     * A column on a loaded amine (batch 2026-12-25-amine-absorption, C6b b5; {@code -Donly=amine}): 30 kg/s of 30 wt% amine at a
     * loading of 0.45 over 16 trays at 2 bar, run and sized: its block and tile, its door's pages, a door whose draw the trays'
     * water refuses, and its block on each vacuum.
     */
    private static void amine(Path out) throws Exception {
        var thermo = new FlowThermo(FluidThermodynamics.forNetwork(CATALOG, NETWORK), CATALOG, NETWORK, () -> {
        });
        var axis = thermo.axis();
        double kilograms = 30, amineMoles = 1000 * .3 / 61.083 * kilograms;
        double[] apparent = new double[axis.size()];
        apparent[axis.indexOf("Water")] = 1000 * .7 / 18.0153 * kilograms;
        apparent[axis.indexOf("Monoethanolamine")] = amineMoles;
        apparent[axis.indexOf("CarbonDioxide")] = .45 * amineMoles;
        double[] moles = com.wormzjl.icheme.science.plant.column.WaterTrays.on(CATALOG, axis).network(apparent, 373.15, com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER);
        var amounts = new LinkedHashMap<String, Double>();
        for (int c = 0; c < moles.length; c++) if (moles[c] > 0) amounts.put(axis.get(c), moles[c]);
        String settings = "{\"condensate\":\"RETURNED\",\"stages\":16,\"feed_stage\":3,\"top_pressure\":2e5,\"stage_drop\":700,\"condenser_temperature\":323.15,\"reboiler_duty\":7.5e6,\"condenser\":\"EXCHANGER\",\"diameter\":2.2}";
        var sheet = new Sheet().unit("T-201", "column", 150, 50, settings).feed("RICH", "T-201", "feed", new Flowsheet.Feed(373.15, 2.5e5, amounts, List.of()), 60, 150)
                .product("ACID GAS", "T-201", "overhead", 330, 40).product("LEAN", "T-201", "bottoms", 330, 420).build();
        long start = System.nanoTime();
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        double seconds = (System.nanoTime() - start) / 1e9;
        System.out.printf("amine sheet: %s, mass gap %.3g, heat gap %.3g W, notes %s%n", run.status(), run.massGap(), run.heatGap(), com.wormzjl.icheme.client.gui.flowsheet.NoteText.all(run));
        var host = new Host(false, null);
        sheet(out, "01-amine-sheet", W, H, List.of("A regenerator: two products, no reflux ratio, distillate or water", "T-201 selected"),
                List.of(scene(sheet, run, seconds, host, nothing()), scene(sheet, run, seconds, host, s -> s.gestures.select(new SheetGestures.Selection(true, "T-201")))));
        var pages = new ArrayList<BiConsumer<GuiPrototypes.Door, Skin>>();
        for (int tab = 0; tab < 4; tab++) {
            var view = new Door.View();
            view.tab = tab;
            pages.add((d, s) -> door(d, ColumnDoors.door(new Scene(sheet, run, seconds, host).context(), "T-201", view)));
        }
        grid(out, "02-amine-door", DW, DH, List.of("The Column page", "The Feed page", "The Results page", "The Equipment page"), pages);
        var refused = withParams(sheet, "T-201", j -> j.add("draws", JsonParser.parseString("[{\"id\":\"1\",\"tray\":8,\"flow\":20}]")));
        var oil = withParams(sheet, "T-201", j -> {
            j.remove("condensate");
            j.addProperty("reflux", 2);
        });
        grid(out, "03-amine-door-states", DW, DH, List.of("A draw that water trays do not take", "The same column on a reflux ratio"),
                List.of((d, s) -> door(d, ColumnDoors.door(new Scene(refused, null, 0, host).context(), "T-201", new Door.View())),
                        (d, s) -> door(d, ColumnDoors.door(new Scene(oil, null, 0, host).context(), "T-201", new Door.View()))));
        var plain = sheet.units().getFirst().params();
        var low = edited(plain, j -> j.addProperty("top_pressure", .5e5));
        var ring = edited(low, j -> j.addProperty(ColumnDoor.VACUUM, ColumnComponents.Vacuum.LIQUID_RING.name()));
        for (var variant : List.of(Map.entry("04-amine-block; Exchanger condenser; Air then water condenser", List.of(plain, edited(plain, j -> j.addProperty("condenser", ColumnComponents.Condenser.AIR_THEN_WATER.name())))), Map.entry("05-amine-block-vacuum; Top 50 kPa, steam ejector; Top 50 kPa, liquid ring vacuum pump", List.of(low, ring))))
            sheet(out, variant.getKey().split("; ")[0], W, H, List.of("The block with all of its condensate returned"), List.of((d, skin) -> {
                int gap = 4, w = (d.w - 10 - gap) / 2, x = (w - ColumnBlock.WIDTH) / 2, y = 76;
                for (int i = 0; i < 2; i++)
                    block(d, d.well(new Rect(5 + i * (w + gap), 5, w, d.h - 10)), variant.getKey().split("; ")[i + 1], List.of(), "T-201", "column", variant.getValue().get(i), x, y);
            }));
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        var unit = all.sized().units().get("T-201");
        System.out.printf("sized T-201: %s, lamp %s, closest %s%n", unit.size(), unit.rating().lamp(), unit.rating().closest());
        var finished = new SimulatorHost.Finished(all.sheet(), all.run(), seconds);
        var sized = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true), null);
        sheet(out, "06-amine-sizing", W, H, List.of("T-201 after Size all"), List.of(sized(sized, s -> s.sizing.unit = "T-201")));
    }

    /**
     * A sour water stripper (batch 2026-12-25-amine-absorption, stage A6; {@code -Donly=stripper}): 7 kg/s of water with ammonia and hydrogen sulfide over 24
     * trays at 1.7 bar, on its reboiler and on live steam: the same column as the regenerator's, its pages at both sizes, its products and its solver page.
     */
    private static void stripper(Path out) throws Exception {
        var sour = new LinkedHashMap<String, Double>(Map.of("Water", 380., "Ammonia", 6.3, "HydrogenSulfide", 6.2));
        String settings = "{\"condensate\":\"RETURNED\",\"stages\":24,\"feed_stage\":2,\"top_pressure\":1.7e5,\"stage_drop\":700,\"diameter\":1.5,\"condenser\":\"EXCHANGER\",\"condenser_temperature\":358.15,";
        var host = new Host(false, null);
        var scenes = new ArrayList<BiConsumer<GuiPrototypes.Door, Skin>>();
        var pages = new ArrayList<BiConsumer<GuiPrototypes.Door, Skin>>();
        var small = new ArrayList<BiConsumer<GuiPrototypes.Door, Skin>>();
        var products = new ArrayList<BiConsumer<GuiPrototypes.Door, Skin>>();
        var titles = List.of("On its reboiler", "On live steam");
        for (var heat : List.of("\"reboiler_duty\":2.2e6}", "\"reboiler_duty\":0,\"steam\":[{\"id\":\"1\",\"stage\":25,\"flow\":55,\"temperature\":433.15}]}")) {
            var sheet = new Sheet().unit("T-701", "column", 150, 50, settings + heat).feed("SOUR WATER", "T-701", "feed", new Flowsheet.Feed(368.15, 2.5e5, sour, List.of()), 60, 150)
                    .product("SOUR GAS", "T-701", "overhead", 330, 40).product("STRIPPED WATER", "T-701", "bottoms", 330, 420).build();
            long start = System.nanoTime();
            var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
            }, null, FlowsheetSolver.Progress.NONE);
            double seconds = (System.nanoTime() - start) / 1e9;
            System.out.printf("stripper sheet: %s, mass gap %.3g, heat gap %.3g W, notes %s%n", run.status(), run.massGap(), run.heatGap(), com.wormzjl.icheme.client.gui.flowsheet.NoteText.all(run));
            scenes.add(scene(sheet, run, seconds, host, s -> s.gestures.select(new SheetGestures.Selection(true, "T-701"))));
            var column = new Door.View();
            pages.add((d, s) -> door(d, ColumnDoors.door(new Scene(sheet, run, seconds, host).context(), "T-701", column)));
            small.add(pages.getLast());
            var results = new Door.View();
            results.tab = 2;
            results.results = com.wormzjl.icheme.client.gui.common.CalculatorColumn.View.PRODUCTS;
            products.add((d, s) -> door(d, ColumnDoors.door(new Scene(sheet, run, seconds, host).context(), "T-701", results)));
        }
        sheet(out, "01-stripper-sheet", W, H, titles, scenes);
        grid(out, "02-stripper-door", DW, DH, titles, pages);
        grid(out, "03-stripper-door-smallest", 320, 240, titles, small);
        grid(out, "04-stripper-products", DW, DH, titles, products);
    }

    /**
     * A column without a condenser (batch 2026-12-25-amine-absorption, A2.7; {@code -Donly=absorber}): a hydrotreater's loop gas, 265 mol/s
     * at 47 bar with 0.58 % hydrogen sulfide, on 1.35 kg/s of 45 wt% amine over 15 trays: its block, its door's pages, the Results
     * page's views, the states a door shows before a run, and the assembly drawing.
     */
    private static void absorber(Path out) throws Exception {
        var axis = FluidThermodynamics.forNetwork(CATALOG, NETWORK).components();
        double kilograms = 1.35, amineMoles = 1000 * .45 / 119.163 * kilograms;
        double[] apparent = new double[axis.size()];
        apparent[axis.indexOf("Water")] = 1000 * .55 / 18.0153 * kilograms;
        apparent[axis.indexOf("Methyldiethanolamine")] = amineMoles;
        apparent[axis.indexOf("HydrogenSulfide")] = .005 * amineMoles;
        double[] moles = com.wormzjl.icheme.science.plant.column.WaterTrays.on(CATALOG, axis).network(apparent, 323.15, com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER);
        var lean = new LinkedHashMap<String, Double>();
        for (int c = 0; c < moles.length; c++) if (moles[c] > 0) lean.put(axis.get(c), moles[c]);
        var gas = new LinkedHashMap<String, Double>();
        gas.put("Hydrogen", 262.6);
        gas.put("HydrogenSulfide", 1.528);
        gas.put("Methane", .15);
        gas.put("Water", .66);
        String settings = "{\"stages\":15,\"top_pressure\":47e5,\"stage_drop\":700,\"condenser\":\"NONE\",\"diameter\":1}";
        var sheet = new Sheet().unit("T-301", "column", 170, 60, settings).feed("LOOP GAS", "T-301", "feed", new Flowsheet.Feed(318.15, 48e5, gas, List.of()), 60, 330)
                .feed("LEAN", "T-301", "solvent", new Flowsheet.Feed(323.15, 48e5, lean, List.of()), 60, 110).product("TREATED GAS", "T-301", "overhead", 360, 40).product("RICH", "T-301", "bottoms", 360, 420).build();
        long start = System.nanoTime();
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        double seconds = (System.nanoTime() - start) / 1e9;
        System.out.printf("absorber sheet: %s, mass gap %.3g, heat gap %.3g W, notes %s%n", run.status(), run.massGap(), run.heatGap(), com.wormzjl.icheme.client.gui.flowsheet.NoteText.all(run));
        var host = new Host(false, null);
        sheet(out, "01-absorber-sheet", W, H, List.of("An absorber: a solvent on the top tray, a gas under the last", "T-301 selected"),
                List.of(scene(sheet, run, seconds, host, nothing()), scene(sheet, run, seconds, host, s -> s.gestures.select(new SheetGestures.Selection(true, "T-301")))));
        for (int[] size : new int[][]{{DW, DH}, {320, 240}}) {
            var pages = new ArrayList<BiConsumer<GuiPrototypes.Door, Skin>>();
            for (int tab = 0; tab < 4; tab++) {
                var view = new Door.View();
                view.tab = tab;
                pages.add((d, s) -> door(d, ColumnDoors.door(new Scene(sheet, run, seconds, host).context(), "T-301", view)));
            }
            grid(out, size[0] == DW ? "02-absorber-door" : "03-absorber-door-smallest", size[0], size[1], List.of("The Column page", "The Feed page", "The Results page", "The Equipment page"), pages);
        }
        var views = new ArrayList<BiConsumer<GuiPrototypes.Door, Skin>>();
        var names = new ArrayList<String>();
        for (var kind : com.wormzjl.icheme.client.gui.common.CalculatorColumn.View.values()) {
            for (var metric : com.wormzjl.icheme.client.gui.common.CalculatorColumn.Metric.values()) {
                if (kind != com.wormzjl.icheme.client.gui.common.CalculatorColumn.View.PROFILES && metric.ordinal() > 0) continue;
                var view = new Door.View();
                view.tab = 2;
                view.results = kind;
                view.metric = metric;
                view.tray = 15;
                names.add("Results: " + kind.key() + (kind == com.wormzjl.icheme.client.gui.common.CalculatorColumn.View.PROFILES ? ", " + metric.key() : ""));
                views.add((d, s) -> door(d, ColumnDoors.door(new Scene(sheet, run, seconds, host).context(), "T-301", view)));
            }
        }
        grid(out, "04-absorber-results", DW, DH, names, views);
        var low = withParams(sheet, "T-301", j -> j.addProperty("top_pressure", .5e5));
        grid(out, "05-absorber-door-states", DW, DH, List.of("Under ambient pressure"),
                List.of((d, s) -> door(d, ColumnDoors.door(new Scene(low, null, 0, host).context(), "T-301", new Door.View()))));
        var trays = new com.wormzjl.icheme.science.equipment.ColumnTrays(15, 16, List.of(), List.of(), List.of(),
                new ColumnComponents(ColumnComponents.Condenser.NONE, ColumnComponents.Pump.STANDARD, List.of(), false, false));
        sheet(out, "06-absorber-assembly", W, H, List.of("The assembly check of an absorber"), List.of((d, s) -> GuiPrototypes.assemblyDoor(d, trays, GuiPrototypes.assemblyReport(trays, Map.of()), com.wormzjl.icheme.science.assembly.ColumnBlueprint.SOLVENT_VALVE, false)));
        for (int[] size : new int[][]{{464, 254}, {320, 240}}) {
            var running = new ArrayList<BiConsumer<GuiPrototypes.Door, Skin>>();
            var titles = new ArrayList<String>();
            for (var page : com.wormzjl.icheme.client.gui.common.OperationReadouts.Page.values())
                for (boolean open : page.ordinal() == 0 ? new boolean[]{false, true} : new boolean[]{false}) {
                    titles.add("A running absorber: " + page.name().toLowerCase(java.util.Locale.ROOT) + (open ? ", its set point" : ""));
                    running.add((d, s) -> OperationPrototypes.door(d, OperationPrototypes.absorber(), page, open, false, OperationPrototypes.UNITS));
                }
            grid(out, size[0] == 464 ? "07-absorber-operation" : "08-absorber-operation-smallest", size[0], size[1], titles, running);
            sheet(out, size[0] == 464 ? "09-absorber-basic-info-tall" : "10-absorber-basic-info-tall-narrow", size[0], 440, List.of("A running absorber: its whole Basic info"),
                    List.of((d, s) -> OperationPrototypes.door(d, OperationPrototypes.absorber(), com.wormzjl.icheme.client.gui.common.OperationReadouts.Page.BASIC_INFO, false, false, OperationPrototypes.UNITS)));
        }
    }

    /** {@code sheet} with unit {@code id}'s settings changed by {@code change}. */
    private static Flowsheet withParams(Flowsheet sheet, String id, Consumer<JsonObject> change) {
        var units = new ArrayList<Flowsheet.Unit>();
        for (var unit : sheet.units()) {
            if (!unit.id().equals(id)) {
                units.add(unit);
                continue;
            }
            var json = unit.params().json().deepCopy();
            change.accept(json);
            units.add(new Flowsheet.Unit(unit.id(), unit.type(), unit.name(), unit.x(), unit.y(), new Params(json), unit.unknown()));
        }
        return new Flowsheet(sheet.basis(), units, sheet.streams(), sheet.settings(), sheet.sizing(), sheet.unknown());
    }

    /**
     * C3's sheets (batch 2026-11-02-process-simulator, COOLER_MODEL_PLAN.md section 7): T-101 on an air-then-water condenser at a
     * 38 °C receiver with two trim shells, its block and its door's Equipment page; the Results' Units view and Log on that run;
     * the CWS feed whose flow T-101 sets; and the Sizing tab after Size all, E-102 (the Cooler, its type keys and fans) and T-101
     * (its proposed condenser) picked.
     */
    private static void c3(Path out, Flowsheet sheet, FlowsheetRun run, double seconds) throws Exception {
        var trimmed = withParams(sheet, "T-101", json -> {
            json.addProperty("condenser", ColumnComponents.Condenser.AIR_THEN_WATER.name());
            json.addProperty("condenser_temperature", 311.15);
            json.addProperty("trim_units", 2);
        });
        long start = System.nanoTime();
        var trimmedRun = FlowsheetEngine.run(trimmed, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        double took = (System.nanoTime() - start) / 1e9;
        System.out.printf("air then water: %s, condenser %.2f MW, air %.2f MW, water %.2f MW, notes %s%n", trimmedRun.status(), trimmedRun.reports().get("T-101").readings().getOrDefault("condenser", Double.NaN) / 1e6,
                trimmedRun.reports().get("T-101").readings().getOrDefault("condenser_air", Double.NaN) / 1e6, trimmedRun.reports().get("T-101").readings().getOrDefault("condenser_water", Double.NaN) / 1e6,
                com.wormzjl.icheme.client.gui.flowsheet.NoteText.all(trimmedRun));
        var host = new Host(false, null);
        sheet(out, "01-air-then-water-block", W, H, List.of("T-101 on air then water: the air cooler, then two trim shells on the cooling water's pair"),
                List.of(scene(trimmed, trimmedRun, took, host, s -> s.gestures.select(new SheetGestures.Selection(true, "T-101")))));
        grid(out, "02-column-door-equipment", DW, DH, List.of("The Equipment page, air then water: the third key and the trim's shells", "The sample's exchanger, for comparison"),
                List.of(unit(trimmed, trimmedRun, "T-101", 3), unit(sheet, run, "T-101", 3)));
        sheet(out, "03-results-units-log", W, H, List.of("Units: the condenser's air and trim, the steam past its valve", "Log: the steam check's margin in bar"), List.of(
                scene(trimmed, trimmedRun, took, host, s -> {
                    s.tab = SimulatorFrame.Tab.RESULTS;
                    s.results.view = ResultsPage.View.UNITS;
                }), scene(trimmed, trimmedRun, took, host, s -> {
                    s.tab = SimulatorFrame.Tab.RESULTS;
                    s.results.view = ResultsPage.View.LOG;
                })));
        grid(out, "04-feed-set-by", DW, DH, List.of("CWS: its flow set by T-101; the entry is the first guess, the readings what the run gave"), List.of(stream(sheet, run, "CWS", 0)));
        var thermo = new FlowThermo(FluidThermodynamics.forNetwork(CATALOG, NETWORK), CATALOG, NETWORK, () -> {
        });
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        var finished = new SimulatorHost.Finished(all.sheet(), all.run(), seconds);
        var sized = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true), null);
        System.out.printf("sized: E-102 %s, values %s; T-101 proposes %s; fans %.1f kW%n", all.sized().units().get("E-102").size(), all.sized().units().get("E-102").rating().values(), all.sized().condensers().get("T-101"),
                all.sized().fanPower() / 1e3);
        sheet(out, "05-sizing-values", W, H, List.of("E-102, the Cooler: its type keys (Air, Water), its fans, and the sheet's fans", "T-101: the condenser sizing proposes"),
                List.of(sized(sized, s -> s.sizing.unit = "E-102"), sized(sized, s -> s.sizing.unit = "T-101")));
    }

    /**
     * W8 (batch 2026-11-03-rotating-machinery, D43): T-101's Equipment page as the game draws it, the pumps' duties on the glass from a
     * real Size all of the sample, and before any rating; at 464, 380 and the simulator's door width, each opened and scrolled to its end.
     */
    private static void pumpDuties(Path out, Flowsheet sheet, FlowsheetRun run, double seconds) throws Exception {
        var thermo = new FlowThermo(FluidThermodynamics.forNetwork(CATALOG, NETWORK), CATALOG, NETWORK, () -> {
        });
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        var finished = new SimulatorHost.Finished(all.sheet(), all.run(), seconds);
        var host = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true), null);
        for (var member : List.of("T-101/reflux pump", "T-101/pa 1 pump", "T-101/pa 2 pump", "T-101/pa 3 pump")) {
            var unit = all.sized().units().get(member);
            System.out.printf("%s: %s%n", member, unit == null ? "none" : com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing.Duty.of(unit.rating()));
        }
        var view = new Door.View();
        view.tab = 3;
        List<BiConsumer<GuiPrototypes.Door, Skin>> bodies = List.of((d, skin) -> scrolledDoor(d, ColumnDoors.door(new Scene(all.sheet(), all.run(), seconds, host).context(), "T-101", view)),
                (d, skin) -> scrolledDoor(d, ColumnDoors.door(new Scene(sheet, run, seconds, new Host(false, null)).context(), "T-101", view)));
        var titles = List.of("Rated: the pumps' duties from Size all", "Not rated yet: dashes and the note");
        for (int[] size : new int[][]{{464, 254}, {380, 254}, {DW, DH}})
            for (var skin : SKINS) {
                var pages = new ArrayList<BufferedImage>();
                var names = new ArrayList<String>();
                for (int i = 0; i < bodies.size(); i++)
                    for (boolean end : new boolean[]{false, true}) {
                        var body = bodies.get(i);
                        pages.add(GuiPrototypes.render(new GuiPrototypes.Prototype("pump duties " + size[0] + " | " + titles.get(i), size[0], size[1], (d, s) -> d.c.batch(() -> body.accept(d, s)), true), skin, end));
                        names.add(titles.get(i) + (end ? ", scrolled to its end" : ", opened") + (skin == PanelSkin.LIGHT ? " (light door)" : " (dark door)"));
                    }
                SimulatorPrototypes.stack(out.resolve("pump-duties-" + size[0] + (skin == PanelSkin.LIGHT ? "" : "-dark") + ".png"), names, pages, List.of());
            }
    }

    /** {@link #door}, its columns in one view scrolled to the end where the page asks ({@code GuiPrototypes.doorColumn}). */
    private static void scrolledDoor(GuiPrototypes.Door d, Door door) {
        // The glass's own view (D44): opened at its top; scrolled to its end, drawn once to lay it out, then again at the end.
        var scroll = door.glass().scroll();
        if (scroll != null) scroll.reset();
        var box = DoorFrame.back(d.c, d.skin, door, d.w, d.h);
        if (scroll != null) {
            if (!d.end && d.skin == PanelSkin.LIGHT) System.out.printf(java.util.Locale.ROOT, "column door %d by %d: glass content %d px in a %d px view (%d wide)%n", d.w, d.h, scroll.content(), box.h(), box.w());
            if (d.end && scroll.max() > 0) {
                // At the glass's foot, inside a view that leaves key rows above it (a stream's Contents table); stops where the view does not move.
                for (int was = -1; scroll.offset() < scroll.max() && scroll.offset() != was; ) {
                    was = scroll.offset();
                    scroll.wheel(box.x() + 2, box.bottom() - 2, -1);
                }
                box = DoorFrame.back(d.c, d.skin, door, d.w, d.h);
            }
        }
        d.skin.iconKey(d.c, com.wormzjl.icheme.client.gui.common.CalculatorColumn.theme(d.w), Skin.Icon.THEME, false);
        var tabs = DoorFrame.tabs(door, d.w);
        for (int i = 0; i < door.tabs().size(); i++) d.skin.button(d.c, tabs.get(i), door.tabs().get(i).text(), SimulatorPage.press(door.tabs().get(i)), false);
        var areas = DoorFrame.areas(door, d.w, d.h);
        for (int i = 0; i < areas.size(); i++) GuiPrototypes.doorColumn(d, DoorFrame.columns(door, d.w).get(i), areas.get(i), door.values(), "column door " + d.w + " by " + d.h + ", glass " + box.w() + " by " + box.h());
        var footer = DoorFrame.footer(door, d.w, d.h, d.m);
        d.skin.button(d.c, footer.getFirst(), T.get("fluid.close"), Skin.Press.REST, false);
        for (int i = 0; i < door.footer().size(); i++) {
            var key = door.footer().get(i);
            if (key.soft()) d.skin.softKey(d.c, footer.get(i + 1), key.text(), false);
            else d.skin.button(d.c, footer.get(i + 1), key.text(), SimulatorPage.press(key), false);
        }
    }

    private static Flowsheet withType(Flowsheet sheet, String id, String type) {
        var units = new ArrayList<Flowsheet.Unit>();
        for (var unit : sheet.units()) units.add(unit.id().equals(id) ? new Flowsheet.Unit(unit.id(), type, unit.name(), unit.x(), unit.y(), unit.params(), unit.unknown()) : unit);
        return new Flowsheet(sheet.basis(), units, sheet.streams(), sheet.settings(), sheet.sizing(), sheet.unknown());
    }

    /** The law's naphtha (BatchStillTest) at 0.3 mol/s: over the still's 2 h cycle, 2,160 mol, a little over half its 500 L pot. */
    private static Flowsheet.Feed stillNaphtha() {
        var amounts = new LinkedHashMap<String, Double>();
        amounts.put("Isopentane", .06);
        amounts.put("N-pentane", .09);
        amounts.put("crude_pc01", .075);
        amounts.put("crude_pc02", .045);
        amounts.put("crude_pc03", .03);
        return new Flowsheet.Feed(300, 1.5e5, amounts, List.of());
    }

    /**
     * The batch still (batch 2026-11-09-batch-distiller, W7), on sheets of their own: the Vessels tiles with the still lit and B-101
     * selected, a pot still and a still with a four-stage column cutting the same naphtha; their Design doors, the column's Batch tab
     * (the curve) and the pot's; and the Sizing rows after a real Size all. Prints each run's cuts and its closure.
     */
    private static void still(Path out) throws Exception {
        // The editor's drop defaults (SheetEditor.defaults), so the doors show what a dropped still shows.
        String dropped = "\"volume\":0.5,\"heater\":\"solid\",\"firing\":1,\"condenser\":\"built_in\",\"water\":298.15,\"cycle\":7200,";
        String cuts = "\"cuts\":[{\"id\":\"1\",\"end\":\"head\",\"value\":333.15},{\"id\":\"2\",\"end\":\"head\",\"value\":393.15}]";
        var sheet = new Sheet().unit("B-101", "batch_still", 140, 60, "{" + dropped + cuts + "}").feed("NAPHTHA", "B-101", "charge", stillNaphtha(), 40, 70)
                .product("LIGHT", "B-101", "cut/1", 280, 50).product("HEAVY", "B-101", "cut/2", 280, 80).product("VENT", "B-101", "vent", 260, 20).product("RESIDUE", "B-101", "residue", 200, 130)
                .unit("B-102", "batch_still", 140, 200, "{" + dropped + "\"stages\":4,\"reflux\":2," + cuts + "}").feed("NAPHTHA-2", "B-102", "charge", stillNaphtha(), 40, 210)
                .product("LIGHT-2", "B-102", "cut/1", 280, 190).product("HEAVY-2", "B-102", "cut/2", 280, 220).product("VENT-2", "B-102", "vent", 260, 160).product("RESIDUE-2", "B-102", "residue", 200, 270).build();
        long start = System.nanoTime();
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        double seconds = (System.nanoTime() - start) / 1e9;
        System.out.printf("still sheet: %s in %.2f s, mass gap %.3g, heat gap %.3g W, notes %s%n", run.status(), seconds, run.massGap(), run.heatGap(), com.wormzjl.icheme.client.gui.flowsheet.NoteText.all(run));
        for (var id : List.of("B-101", "B-102")) {
            var r = run.reports().get(id).readings();
            System.out.printf("%s: batch %.2f h, heat %.1f kW, condenser %.1f kW, fill %.0f %%, distilled %.0f %%, pot end %.1f K, %s steps%n", id, r.get("batch") / 3600, r.get("duty") / 1e3,
                    r.get("condenser") / 1e3, 100 * r.get("fill"), 100 * r.get("distilled"), r.get("pot_end"), r.get("steps").intValue());
        }
        var host = new Host(false, null);
        sheet(out, "01-still-tile", W, H, List.of("The Vessels tiles: the batch still lit; B-101 selected, a pot still", "B-102 selected: four stages at reflux 2"),
                List.of(scene(sheet, run, seconds, host, s -> {
                    s.category = 2;
                    s.gestures.select(new SheetGestures.Selection(true, "B-101"));
                }), scene(sheet, run, seconds, host, s -> s.gestures.select(new SheetGestures.Selection(true, "B-102")))));
        grid(out, "02-still-doors", DW, DH, List.of("B-101's design: pot, heater, worm tub, two head cuts", "B-102's design: the column's stages and reflux", "B-102's Batch tab: the curve",
                        "B-101's Batch tab", "B-101's streams"),
                List.of(unit(sheet, run, "B-101", 0), unit(sheet, run, "B-102", 0), unit(sheet, run, "B-102", 2), unit(sheet, run, "B-101", 2), unit(sheet, run, "B-101", 1)));
        // The Sizing tab after Size all: each still's pot, with its heater's rating, its worm's area and its column's diameter beside the limits.
        var thermo = new FlowThermo(FluidThermodynamics.forNetwork(CATALOG, NETWORK), CATALOG, NETWORK, () -> {
        });
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        for (var id : List.of("B-101", "B-102")) {
            var unit = all.sized().units().get(id);
            System.out.printf("sized %s: %s, lamp %s, closest %s%n", id, unit.size(), unit.rating().lamp(), unit.rating().closest());
        }
        var finished = new SimulatorHost.Finished(all.sheet(), all.run(), seconds);
        var sized = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true), null);
        sheet(out, "03-still-sizing", W, H, List.of("B-101 after Size all: the smallest pot that holds the charge and the cycle's spare", "B-102: its column's flood and F-factor rows"),
                List.of(sized(sized, s -> s.sizing.unit = "B-101"), sized(sized, s -> s.sizing.unit = "B-102")));
    }

    /**
     * WP8e (batch 2026-11-16-solute-reaction-system, the owner's picks A for all four): on the sample whose CRUDE feed states the
     * medium crude, the feed's Crude group, RESIDUE's and WATER's Contents key, H-101's and T-101's Reactions group, and the Materials
     * tab on a real Size all; at the least window (464 by 254) and the smallest GUI window (320 by 240), each opened and scrolled to its end.
     */
    private static void wp8e(Path out) throws Exception {
        var plain = sample();
        var streams = new ArrayList<Flowsheet.Stream>();
        for (var s : plain.streams()) {
            if (s.id().equals("CRUDE")) {
                var f = s.feed();
                var crude = new Flowsheet.Crude("medium_crude", Map.of(), new com.google.gson.JsonObject(), Map.of("salt", 91e-6 * (1 - .1667), "hydrolysable_chloride", 91e-6 * .1667));
                s = new Flowsheet.Stream(s.id(), s.name(), s.from(), s.to(), new Flowsheet.Feed(f.temperature(), f.pressure(), f.amounts(), f.solids(), f.unknown(), crude), s.route(), s.unknown());
            }
            streams.add(s);
        }
        var sheet = new Flowsheet(plain.basis(), plain.units(), streams, plain.settings(), plain.sizing(), plain.unknown());
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        System.out.printf("wp8e sample: %s, log %s%n", run.status(), run.log());
        wp8eCrude(sheet);
        var thermo = new FlowThermo(FluidThermodynamics.forNetwork(CATALOG, NETWORK), CATALOG, NETWORK, () -> {
        });
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, thermo, FlowsheetSolver.Progress.NONE));
        var rows = MaterialRuntime.with(CATALOG, NETWORK, () -> com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.rate(all.sheet(), all.run(), thermo, all.sized()));
        var finished = new SimulatorHost.Finished(all.sheet(), all.run(), 3.6);
        var host = new Sized(finished, new SimulatorRunner.Rated(all.sheet(), finished, all.sized(), true, rows), null);
        // The whole stream's Contents under its composition (CONTENTS_DISPLAY_REVIEW.md): opened on its phase, at the end its glass scrolled to the Contents.
        java.util.function.BiFunction<String, Integer, BiConsumer<GuiPrototypes.Door, Skin>> contents = (id, phase) -> (d, skin) -> {
            var view = new Door.View();
            view.phase = phase;
            view.phasePicked = true;
            var door = StreamDoors.door(new Scene(sheet, run, 3.6, new Host(false, null)).context(), id, view);
            if (d.end) {
                slottedDoor(d, door);
                view.glass.scrollTo(Integer.MAX_VALUE);
            }
            slottedDoor(d, door);
        };
        // Paste A: the RESIDUE's copy (its carriers' own tags) pasted into the CRUDE feed; the Crude group reads the stated contents.
        var residue = run.streams().get("RESIDUE");
        var residueAmounts = new java.util.LinkedHashMap<String, Double>();
        for (int c = 0; c < residue.amounts().length; c++) if (residue.amounts()[c] > 0) residueAmounts.put(FLUIDS.axis().get(c), residue.amounts()[c]);
        var copy = new com.wormzjl.icheme.client.gui.flowsheet.SheetClipboard.Held("RESIDUE", residueAmounts, residue.temperature(), residue.pressure(), null)
                .withTags(com.wormzjl.icheme.client.gui.flowsheet.SheetClipboard.tags(com.wormzjl.icheme.client.gui.flowsheet.StreamContents.contents(FLUIDS.model(), residue)));
        var pastedStreams = new ArrayList<Flowsheet.Stream>();
        for (var s : sheet.streams()) {
            if (s.id().equals("CRUDE"))
                s = new Flowsheet.Stream(s.id(), s.name(), s.from(), s.to(), com.wormzjl.icheme.client.gui.flowsheet.SheetClipboard.paste(copy, s.feed(), FLUIDS.axis(), false).feed(), s.route(), s.unknown());
            pastedStreams.add(s);
        }
        var pasted = new Flowsheet(sheet.basis(), sheet.units(), pastedStreams, sheet.settings(), sheet.sizing(), sheet.unknown());
        System.out.printf("wp8e pasted CRUDE crude: %s%n", pasted.streams().stream().filter(s -> s.id().equals("CRUDE")).findFirst().orElseThrow().feed().crude().carriers().keySet());
        // The sheet runs again on the pasted feed, so its door's composition and Contents are the pasted feed's, as in game.
        var pastedRun = FlowsheetEngine.run(pasted, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        System.out.printf("wp8e pasted run: %s, log %s%n", pastedRun.status(), pastedRun.log());
        var titles = List.of("CRUDE: the Crude group", "RESIDUE: its Contents under the composition", "WATER: its Contents under the composition", "H-101: the Reactions group", "T-101: the Reactions group",
                "CRUDE pasted from RESIDUE: the stated contents");
        List<BiConsumer<GuiPrototypes.Door, Skin>> doors = List.of(
                (d, skin) -> slottedDoor(d, StreamDoors.door(new Scene(sheet, run, 3.6, new Host(false, null)).context(), "CRUDE", new Door.View())),
                contents.apply("RESIDUE", 0),
                contents.apply("WATER", 1),
                (d, skin) -> scrolledDoor(d, UnitDoors.door(new Scene(sheet, run, 3.6, new Host(false, null)).context(), "H-101", new Door.View())),
                (d, skin) -> scrolledDoor(d, ColumnDoors.door(new Scene(sheet, run, 3.6, new Host(false, null)).context(), "T-101", new Door.View())),
                (d, skin) -> slottedDoor(d, StreamDoors.door(new Scene(pasted, pastedRun, 3.6, new Host(false, null)).context(), "CRUDE", new Door.View())));
        BiConsumer<GuiPrototypes.Door, Skin> materials = scene(host.rated().sheet(), host.finished().run(), host.finished().seconds(), host, s -> {
            s.tab = SimulatorFrame.Tab.METALLURGY;
            s.materials.unit = "T-101";
        });
        for (int[] size : new int[][]{{464, 254}, {320, 240}})
            for (var skin : SKINS) {
                var pages = new ArrayList<BufferedImage>();
                var names = new ArrayList<String>();
                for (int i = 0; i < doors.size(); i++)
                    for (boolean end : new boolean[]{false, true}) {
                        var body = doors.get(i);
                        pages.add(GuiPrototypes.render(new GuiPrototypes.Prototype("wp8e " + size[0] + " | " + titles.get(i), size[0], size[1], (d, s) -> d.c.batch(() -> body.accept(d, s)), true), skin, end));
                        names.add(titles.get(i) + (end ? ", scrolled to its end" : ", opened") + (skin == PanelSkin.LIGHT ? " (light door)" : " (dark door)"));
                    }
                pages.add(page("wp8e " + size[0] + " | materials", size[0], size[1], skin, materials));
                names.add("The Materials tab, T-101 picked" + (skin == PanelSkin.LIGHT ? " (light)" : " (dark)"));
                SimulatorPrototypes.stack(out.resolve("wp8e-" + size[0] + (skin == PanelSkin.LIGHT ? "" : "-dark") + ".png"), names, pages, List.of());
            }
        // The doors at the simulator's door size, where each column shows whole (the Crude group stands mid-column at the least windows).
        sheet(out, "wp8e-door", DW, DH, titles, doors);
    }

    /**
     * The even re-spread (CONTENTS_DISPLAY_REVIEW.md): the RESIDUE's stream door on WP8e's sample (the CRUDE feed states the
     * medium crude) at the least window, its lightest cut row hovered, so the hover shows the cut's own salt; prints each
     * cut's salt per kg. {@code -Donly=even}.
     */
    private static void evenRespread(Path out) throws Exception {
        var plain = sample();
        var streams = new ArrayList<Flowsheet.Stream>();
        for (var s : plain.streams()) {
            if (s.id().equals("CRUDE")) {
                var f = s.feed();
                var crude = new Flowsheet.Crude("medium_crude", Map.of(), new com.google.gson.JsonObject(), Map.of("salt", 91e-6 * (1 - .1667), "hydrolysable_chloride", 91e-6 * .1667));
                s = new Flowsheet.Stream(s.id(), s.name(), s.from(), s.to(), new Flowsheet.Feed(f.temperature(), f.pressure(), f.amounts(), f.solids(), f.unknown(), crude), s.route(), s.unknown());
            }
            streams.add(s);
        }
        var sheet = new Flowsheet(plain.basis(), plain.units(), streams, plain.settings(), plain.sizing(), plain.unknown());
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        var contents = com.wormzjl.icheme.client.gui.flowsheet.StreamContents.contents(FLUIDS.model(), run.streams().get("RESIDUE"));
        var line = new StringBuilder("even RESIDUE salt kg/kg:");
        for (var carrier : contents.carriers()) if (carrier.kgPerKg("salt") > 0) line.append(String.format(java.util.Locale.ROOT, " %s=%.6g", carrier.component(), carrier.kgPerKg("salt")));
        System.out.println(line);
        BiConsumer<GuiPrototypes.Door, Skin> hovered = (d, skin) -> {
            var view = new Door.View();
            view.phase = 0;
            view.phasePicked = true;
            var door = StreamDoors.door(new Scene(sheet, run, 3.6, new Host(false, null)).context(), "RESIDUE", view);
            slottedDoor(d, door);
            var box = DoorFrame.back(d.c, d.skin, door, d.w, d.h);
            var g = DoorFrame.glass(door, d.w, d.h);
            var slots = new com.wormzjl.icheme.client.gui.common.kit.Rect(g.x() + 3, g.y() + 3, g.w() - 6, g.h() - 7);
            for (var slot : door.glass().slots(slots)) {
                if (slot.button()) d.skin.button(d.c, slot.rect(), slot.text(), slot.latched() ? Skin.Press.CURRENT : Skin.Press.REST, false);
                else d.skin.field(d.c, slot.rect(), slot.text(), slot.hint() == null ? "" : slot.hint(), false);
            }
            int hx = box.x() + 20;
            for (int y = box.y(); y < box.bottom(); y++) {
                var hint = door.glass().hint(box, hx, y);
                if (hint == null || hint.isBlank()) continue;
                if (d.skin == PanelSkin.LIGHT) System.out.println("even hover at y " + y + ": " + hint.replace('\n', '|'));
                tooltip(d, hint, d.w - 4, y + 12);
                break;
            }
        };
        sheet(out, "even-respread-residue-light-cut", 464, 254, List.of("RESIDUE: its lightest cut's row hovered"), List.of(hovered));
    }

    /** Prints the CRUDE feed's salt and hydrolysable chloride per kg of oil, the Crude group's Salt (the Contents' mg of sodium chloride per kg), and what typing 150.0 writes. */
    private static void wp8eCrude(Flowsheet sheet) {
        var axis = com.wormzjl.icheme.science.fluid.thermo.StockAxes.contents(CATALOG, FLUIDS.model());
        var feed = sheet.streams().stream().filter(s -> s.id().equals("CRUDE")).findFirst().orElseThrow().feed();
        var moles = new double[FLUIDS.axis().size()];
        for (var e : feed.amounts().entrySet()) moles[FLUIDS.axis().indexOf(e.getKey())] = e.getValue();
        var salt = com.wormzjl.icheme.client.gui.flowsheet.CrudeEntries.entries(axis).stream().filter(e -> e.name().equals("salt")).findFirst().orElseThrow();
        for (var crude : List.of(feed.crude(), com.wormzjl.icheme.client.gui.flowsheet.CrudeEntries.typed(axis, FLUIDS.axis(), feed.crude(), moles, salt, 150.0))) {
            var model = axis.tags();
            var tags = com.wormzjl.icheme.science.flowsheet.SheetTags.crude(model, FLUIDS.axis(), crude, moles);
            double oil = 0, s = 0, h = 0;
            int ts = model.indexOf("salt"), th = model.indexOf("hydrolysable_chloride");
            for (int c = 0; c < moles.length; c++) {
                if (c == model.water()) continue;
                oil += moles[c] * model.molarMassAt(c);
                s += tags.get(ts, c);
                h += tags.get(th, c);
            }
            var r = com.wormzjl.icheme.client.gui.flowsheet.CrudeEntries.reading(axis, FLUIDS.axis(), crude, moles);
            System.out.printf(java.util.Locale.ROOT, "wp8e CRUDE targets %s factors %s: salt %.4g kg/kg oil (%.1f mg/kg), hydrolysable_chloride %.4g kg/kg (%.1f mg/kg); Contents salt %.2f mg NaCl/kg, hydrolysable %.1f mg/kg%n",
                    crude.targets(), crude.factors(), s / oil, 1e6 * s / oil, h / oil, 1e6 * h / oil, r.salt(), r.hydrolysableChloride());
        }
    }

    /** {@link #scrolledDoor}, then the glass's own keys (a stream's phase keys) as the screen places them on the panel skin's glass. */
    private static void slottedDoor(GuiPrototypes.Door d, Door door) {
        scrolledDoor(d, door);
        var g = DoorFrame.glass(door, d.w, d.h);
        var box = new com.wormzjl.icheme.client.gui.common.kit.Rect(g.x() + 3, g.y() + 3, g.w() - 6, g.h() - 7);
        for (var slot : door.glass().slots(box)) {
            if (slot.button()) d.skin.button(d.c, slot.rect(), slot.text(), slot.latched() ? Skin.Press.CURRENT : Skin.Press.REST, false);
            else d.skin.field(d.c, slot.rect(), slot.text(), slot.hint() == null ? "" : slot.hint(), false);
        }
    }

    /** Both water tower tiles and design doors, with illustrative readings supplied directly to the GUI. */
    private static void coolingTowers(Path out) throws Exception {
        var warmWater = new Flowsheet.Feed(308.15, 150_000, Map.of("Water", 1500.0), List.of());
        var sheet = new Sheet()
                .unit("CT-101", CoolingTowerUnit.INDUCED, 240, 80, SheetEditor.defaults(CoolingTowerUnit.INDUCED, SimulatorRender::columnDoor))
                .feed("HOT-1", "CT-101", "in", warmWater, 90, 80)
                .product("COLD-1", "CT-101", "out", 390, 80)
                .unit("CT-102", CoolingTowerUnit.NATURAL, 240, 170, SheetEditor.defaults(CoolingTowerUnit.NATURAL, SimulatorRender::columnDoor))
                .feed("HOT-2", "CT-102", "in", warmWater, 90, 170)
                .product("COLD-2", "CT-102", "out", 390, 170)
                .build();
        var induced = new Report();
        induced.reading(CoolingTowerUnit.FILL_TEMPERATURE, 298.15);
        induced.reading(CoolingTowerUnit.OUTLET_TEMPERATURE, 298.25);
        induced.reading(CoolingTowerUnit.DUTY, -1_110_000);
        induced.reading(CoolingTowerUnit.EVAPORATION, 0.40);
        induced.reading(CoolingTowerUnit.FAN_SPEED, 0.59);
        induced.reading(CoolingTowerUnit.FAN_POWER, 7_200);
        var natural = new Report();
        natural.reading(CoolingTowerUnit.FILL_TEMPERATURE, 300.55);
        natural.reading(CoolingTowerUnit.OUTLET_TEMPERATURE, 300.65);
        natural.reading(CoolingTowerUnit.DUTY, -820_000);
        natural.reading(CoolingTowerUnit.EVAPORATION, 0.30);
        var run = new FlowsheetRun(FlowsheetRun.Status.STEADY, Map.of(),
                Map.of("CT-101", FlowsheetRun.Outcome.SOLVED, "CT-102", FlowsheetRun.Outcome.SOLVED),
                Map.of("CT-101", induced, "CT-102", natural), List.of(), List.of(), 0, 0, 0, 0, 0, List.of(), List.of());
        var host = new Host(false, null);
        var palette = scene(sheet, null, 0, host, s -> s.category = 3);
        Door inducedDoor = unitDoor(new Scene(sheet, run, 0, host), "CT-101", 0);
        Door naturalDoor = unitDoor(new Scene(sheet, run, 0, host), "CT-102", 0);
        for (int[] size : new int[][]{{DW, DH}, {SimulatorFrame.LEAST_W, SimulatorFrame.LEAST_H}}) {
            int width = size[0], height = size[1];
            var views = new ArrayList<>(List.of(
                    new GuiPrototypes.Prototype("Heat palette", width, height, palette),
                    new GuiPrototypes.Prototype("Induced draft · illustrative readings", width, height, (d, skin) -> door(d, inducedDoor, true)),
                    new GuiPrototypes.Prototype("Natural draft · illustrative readings", width, height, (d, skin) -> door(d, naturalDoor, true))));
            boolean compact = width == SimulatorFrame.LEAST_W;
            if (compact) views.add(new GuiPrototypes.Prototype("Induced draft · scrolled", width, height, (d, skin) -> door(d, inducedDoor, true)));
            var titles = new ArrayList<String>();
            var pages = new ArrayList<BufferedImage>();
            for (var view : views) {
                boolean end = compact && view == views.getLast();
                for (var skin : SKINS) {
                    titles.add(view.file() + (skin == PanelSkin.LIGHT ? " · light" : " · dark"));
                    pages.add(GuiPrototypes.render(view, skin, end));
                }
            }
            SimulatorPrototypes.grid(out, "cooling-towers-" + width + "x" + height, titles, pages);
        }
    }

    /** The furnace's two possible connections and its Design door, with illustrative readings. */
    private static void furnacePorts(Path out) throws Exception {
        String heater = "H-101";
        var settings = edited(SheetEditor.defaults("fired_heater", SimulatorRender::columnDoor), j -> j.addProperty("limit", 10e6));
        var series = new Sheet()
                .unit(heater, "fired_heater", 210, 100, settings)
                .feed("CRUDE", heater, "convection_a", crude(423.15, 850_000), 106, 120)
                .line("PREHEAT", heater, "convection_b", heater, "radiant_a")
                .product("CHARGE", heater, "radiant_b", 343, 142)
                .build();

        var steam = new Flowsheet.Feed(453.15, 660_000, Map.of("Water", 160.0), List.of());
        var separate = new Sheet()
                .unit(heater, "fired_heater", 210, 100, settings)
                .feed("STEAM", heater, "convection_a", steam, 106, 120)
                .product("SUPERHEAT", heater, "convection_b", 343, 120)
                .feed("CRUDE", heater, "radiant_a", crude(453.15, 820_000), 106, 166)
                .product("CHARGE", heater, "radiant_b", 343, 142)
                .build();

        var convection = new Report();
        convection.reading("duty", 2_100_000);
        var radiant = new Report();
        radiant.reading("duty", 4_600_000);
        radiant.reading("vapour", 0.15);
        String convectionId = heater + "/convection", radiantId = heater + "/radiant";
        var run = new FlowsheetRun(FlowsheetRun.Status.STEADY, Map.of(),
                Map.of(convectionId, FlowsheetRun.Outcome.SOLVED, radiantId, FlowsheetRun.Outcome.SOLVED),
                Map.of(convectionId, convection, radiantId, radiant), List.of(), List.of(), 0, 0, 0, 0, 0, List.of(), List.of());
        var host = new Host(false, null);
        var seriesView = scene(series, null, 0, host, s -> s.category = 3);
        var separateView = scene(separate, null, 0, host, s -> s.category = 3);
        var design = unitDoor(new Scene(series, run, 0, host), heater, 0);

        for (int[] size : new int[][]{{DW, DH}, {SimulatorFrame.LEAST_W, SimulatorFrame.LEAST_H}}) {
            int width = size[0], height = size[1];
            var views = new ArrayList<>(List.of(
                    new GuiPrototypes.Prototype("Series through a sheet stream", width, height, seriesView),
                    new GuiPrototypes.Prototype("Separate convection and radiant circuits", width, height, separateView),
                    new GuiPrototypes.Prototype("Furnace Design · illustrative readings", width, height, (d, s) -> door(d, design, true))));
            boolean compact = width == SimulatorFrame.LEAST_W;
            if (compact) views.add(new GuiPrototypes.Prototype("Furnace Design · scrolled", width, height, (d, s) -> door(d, design, true)));
            var titles = new ArrayList<String>();
            var pages = new ArrayList<BufferedImage>();
            for (var view : views) {
                boolean end = compact && view == views.getLast();
                for (var skin : SKINS) {
                    titles.add(view.file() + (skin == PanelSkin.LIGHT ? " · light" : " · dark"));
                    pages.add(GuiPrototypes.render(view, skin, end));
                }
            }
            SimulatorPrototypes.grid(out, "furnace-ports-" + width + "x" + height, titles, pages);
        }
    }

    /** The two bundled crude sheets and a closer view of each furnace's connections, before a run. */
    /** The reaction test world's units, by the names of their stored cases. */
    static final List<String> TEST_WORLD_UNITS = List.of("u300", "u400", "u500", "u600", "u700", "u800");

    /** The sheet of {@code unit} as its case holds it: the shipped one, or the one in the folder {@code -Dcases}. */
    static Flowsheet stored(String unit) throws Exception {
        var folder = Path.of(System.getProperty("cases", "src/main/resources/data/icheme/test_world"));
        return FlowsheetFile.read(com.wormzjl.icheme.science.flowsheet.SheetBody.unpack(Files.readAllBytes(folder.resolve(unit + ".case"))).sheet());
    }

    /** {@code -Donly=test-world}: the reaction test world's six flowsheets as its process simulators open them (batch 2026-12-25-amine-absorption, L7), in the light and the dark door and at the least window. */
    private static void testWorld(Path out) throws Exception {
        for (var unit : TEST_WORLD_UNITS) {
            var drawn = stored(unit);
            for (int[] size : new int[][]{{W, H}, {SimulatorFrame.LEAST_W, SimulatorFrame.LEAST_H}})
                sheet(out, "simulator-" + unit + "-" + size[0] + "x" + size[1], size[0], size[1], List.of("U-" + unit.substring(1) + ", process simulator"), List.of(scene(drawn, null, 0, new Host(false, null), nothing())));
        }
    }

    private static void bundledFurnaces(Path out) throws Exception {
        var builtIn = examples();
        var host = new Host(false, null);
        for (var stem : List.of("crude_unit", "small_crude_unit")) {
            var example = builtIn.stream().filter(e -> e.stem().equals(stem)).findFirst().orElseThrow();
            var drawn = example.sheet();
            if (drawn == null) throw new IllegalStateException(stem + " does not read: " + example.refused());

            var titles = new ArrayList<String>();
            var views = new ArrayList<BiConsumer<GuiPrototypes.Door, Skin>>();
            titles.add(T.get("flowsheet.example." + stem));
            views.add(scene(drawn, null, 0, host, nothing()));
            for (var unit : drawn.units()) {
                if (!unit.type().equals("fired_heater")) continue;
                titles.add(unit.name());
                views.add(scene(drawn, null, 0, host, s -> {
                    var furnace = s.editor.layout().box(unit.id()).rect();
                    s.view.fit(new Rect(furnace.x() - 48, furnace.y() - 24, furnace.w() + 96, furnace.h() + 48));
                }));
            }
            for (int[] size : new int[][]{{DW, DH}, {SimulatorFrame.LEAST_W, SimulatorFrame.LEAST_H}}) {
                var name = "bundled-furnaces-" + stem + "-" + size[0] + "x" + size[1];
                grid(out, name, size[0], size[1], titles, views);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        HeatDiagramRender.lang = HeatDiagramRender.lang(Path.of(args[0]));
        FLUIDS = fluids(InformationDetail.NORMAL);
        var out = Path.of(args[1]);
        Files.createDirectories(out);
        var jar = Path.of(args.length > 2 ? args[2] : "build/moddev/artifacts/neoforge-21.1.219-client-extra-aka-minecraft-resources.jar");
        HeatDiagramRender.font = Files.exists(jar) ? HeatDiagramRender.GameFont.load(jar) : null;
        // -Donly=reactor-designer: the trickle bed's door, every page (batch 2026-12-11-catalyst-trickle-bed, S2).
        if ("reactor-designer".equals(System.getProperty("only"))) {
            reactorDesigner(out);
            return;
        }
        if ("bundled-furnaces".equals(System.getProperty("only"))) {
            bundledFurnaces(out);
            return;
        }
        if ("test-world".equals(System.getProperty("only"))) {
            testWorld(out);
            return;
        }
        if ("furnace-ports".equals(System.getProperty("only"))) {
            furnacePorts(out);
            return;
        }
        if ("cooling-towers".equals(System.getProperty("only"))) {
            coolingTowers(out);
            return;
        }
        if ("information-detail".equals(System.getProperty("only"))) {
            DETAILED_FLUIDS = fluids(InformationDetail.DETAILED);
            var sample = sample();
            var host = new Host(false, null);
            sheet(out, "information-detail-basis", W, H, List.of("Normal", "Detailed"), List.of(
                    scene(sample, null, 0, host, s -> s.tab = SimulatorFrame.Tab.BASIS),
                    scene(sample, null, 0, host, s -> {
                        s.tab = SimulatorFrame.Tab.BASIS;
                        s.informationDetail = InformationDetail.DETAILED;
                    })));
            return;
        }
        // -Donly=still: the batch still's sheets alone (batch 2026-11-09-batch-distiller, W7).
        if ("still".equals(System.getProperty("only"))) {
            still(out);
            return;
        }
        // -Donly=ejector: W10's sheets alone, on a sheet of their own.
        if ("ejector".equals(System.getProperty("only"))) {
            ejector(out);
            return;
        }
        // -Donly=amine: a column on a loaded amine (batch 2026-12-25-amine-absorption, C6b b5).
        if ("amine".equals(System.getProperty("only"))) {
            amine(out);
            return;
        }
        // -Donly=stripper: a column on sour water (the same batch, stage A6).
        if ("stripper".equals(System.getProperty("only"))) {
            stripper(out);
            return;
        }
        // -Donly=absorber: a column without a condenser (the same batch, A2.7).
        if ("absorber".equals(System.getProperty("only"))) {
            absorber(out);
            return;
        }
        // -Donly=open: Open, with the bundled examples first, and its prompts (sheets 17 and 25), with no run.
        if ("open".equals(System.getProperty("only"))) {
            opened(out);
            return;
        }
        // -Donly=tours: the help tours of the simulator's four pages on the bundled small crude unit (batch 2026-11-12-tutorial-system, P4b).
        if ("tours".equals(System.getProperty("only"))) {
            tours(out);
            return;
        }
        // -Donly=wp8e: the simulator's pages of batch 2026-11-16-solute-reaction-system, WP8e, on the sample with a crude feed.
        if ("even".equals(System.getProperty("only"))) {
            evenRespread(out);
            return;
        }
        if ("wp8e".equals(System.getProperty("only"))) {
            wp8e(out);
            return;
        }
        var sheet = sample();
        long start = System.nanoTime();
        var run = FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        double seconds = (System.nanoTime() - start) / 1e9;
        System.out.printf("sample: %s, %d streams, %d loops, %.1f s, notes %s%n", run.status(), run.streams().size(), run.loops().size(), seconds, com.wormzjl.icheme.client.gui.flowsheet.NoteText.all(run));
        // -Donly=member-counts: S3b's two sheets alone.
        if ("member-counts".equals(System.getProperty("only"))) {
            memberCounts(out, sheet, run, seconds);
            return;
        }
        // -Donly=materials: the Materials tab (batch 2026-11-16-fouling-corrosion, WP6) on a real Size all of the sample.
        if ("materials".equals(System.getProperty("only"))) {
            materials(out, sheet, run, seconds);
            return;
        }
        // -Donly=dense: a pump on dense carbon dioxide (batch 2026-11-15-supercritical-fluids, S5).
        if ("dense".equals(System.getProperty("only"))) {
            dense(out);
            return;
        }
        // -Donly=desalter: the electric desalter's door and sizing (batch 2026-11-16-solute-reaction-system, WP6 P5a).
        if ("desalter".equals(System.getProperty("only"))) {
            desalter(out);
            return;
        }
        // -Donly=adsorber: the adsorber set's door and sizing (batch 2026-12-25-pressure-swing-adsorption, S1).
        if ("adsorber".equals(System.getProperty("only"))) {
            adsorber(out);
            return;
        }
        // -Donly=plunger: the Pump tile's plunger pump on dense carbon dioxide (batch 2026-11-15-supercritical-fluids, S8).
        if ("plunger".equals(System.getProperty("only"))) {
            plunger(out);
            return;
        }
        // -Donly=sizing: S4b's sheets alone.
        if ("sizing".equals(System.getProperty("only")) || "sizing-controls".equals(System.getProperty("only"))) {
            sizing(out, sheet, run, seconds);
            return;
        }
        // -Donly=pump-duties: W8's column door, its Equipment page with the pumps' duties on the glass (D43).
        if ("pump-duties".equals(System.getProperty("only"))) {
            pumpDuties(out, sheet, run, seconds);
            return;
        }
        // -Donly=c3: C3's sheets alone.
        if ("c3".equals(System.getProperty("only"))) {
            c3(out, sheet, run, seconds);
            return;
        }
        // -Donly=run-key: the Run key's states (28) and what grabs the column (29).
        if ("run-key".equals(System.getProperty("only"))) {
            runKey(out, sheet, run, seconds);
            return;
        }
        // -Donly=stream-doors: OFFGAS and NAPHTHA's doors (10b): no tabs, the largest phase first, flows to three significant figures; -Dtime=PER_SECOND for the owner's /s.
        if ("stream-doors".equals(System.getProperty("only"))) {
            sheet(out, "10b-stream-doors", DW, DH, List.of("OFFGAS, opened", "NAPHTHA, opened"), List.of(stream(sheet, run, "OFFGAS", 0), stream(sheet, run, "NAPHTHA", 0)));
            return;
        }
        // -Donly=arrows-keys: the line heads and the keys on the title row (30, and 31 on a wide window).
        if ("arrows-keys".equals(System.getProperty("only"))) {
            arrowsKeys(out, sheet, run, seconds);
            return;
        }
        // -Donly=send: S5's sheets alone.
        if ("send".equals(System.getProperty("only"))) {
            send(out, sheet, run, seconds);
            return;
        }
        var more = vessels();
        var moreRun = FlowsheetEngine.run(more, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        System.out.printf("vessels: %s, log %s%n", moreRun.status(), moreRun.log());
        var missing = withType(sheet, "H-101", "old_heater");
        var missingRun = FlowsheetEngine.run(missing, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        System.out.printf("missing: %s, log %s%n", missingRun.status(), missingRun.log());
        var host = new Host(false, null);

        sheet(out, "01-main-screen", W, H, List.of("The main screen with nothing selected"), List.of(scene(sheet, run, seconds, host, nothing())));
        sheet(out, "02-selection-panel", W, H, List.of("A unit selected", "A column selected: its ring follows the frame", "A feed selected", "A stream a unit makes selected"), List.of(
                scene(sheet, run, seconds, host, s -> s.gestures.select(new SheetGestures.Selection(true, "E-101"))),
                scene(sheet, run, seconds, host, s -> s.gestures.select(new SheetGestures.Selection(true, "T-101"))),
                scene(sheet, run, seconds, host, s -> s.gestures.select(new SheetGestures.Selection(false, "CRUDE"))),
                scene(sheet, run, seconds, host, s -> s.gestures.select(new SheetGestures.Selection(false, "S-5")))));
        sheet(out, "03-interaction", W, H, List.of("A tile dragged from the palette", "The Heat tiles: a cooling tower stands drawn, off", "A stream drawn from a free port: what can take it is ringed", "A name typed in place", "Right click S-8: its end follows the cursor", "A port's hover"), List.of(
                scene(sheet, run, seconds, host, s -> {
                    s.gestures.carry(Tiles.tile("drum"));
                    s.gestures.move(cx(s, 138), cy(s, 140));
                }), scene(sheet, run, seconds, host, s -> s.category = 3), scene(sheet, run, seconds, host, s -> {
                    s.editor.removeStream("KERO");
                    s.editor.addUnit("pump", 640, 138);
                    var port = s.editor.layout().place("T-101", "draw/1");
                    s.gestures.press(cx(s, port.x()), cy(s, port.y()), 0, 1000);
                    s.gestures.drag(cx(s, 626), cy(s, 152));
                }), scene(sheet, run, seconds, host, s -> {
                    var tag = s.editor.layout().name(s.editor.layout().line("S-9"));
                    s.gestures.press(cx(s, tag.x() + 2), cy(s, tag.y() + 2), 0, 1000);
                    s.gestures.release(cx(s, tag.x() + 2), cy(s, tag.y() + 2), 0);
                    s.gestures.press(cx(s, tag.x() + 2), cy(s, tag.y() + 2), 0, 1100);
                    s.gestures.typed("RES-HOT");
                }), scene(sheet, run, seconds, host, s -> {
                    s.editor.addUnit("pump", 640, 138);
                    var p = s.editor.layout().line("S-8").points();
                    s.gestures.press(cx(s, p[p.length - 2] - 8), cy(s, p[p.length - 1]), 1, 1000);
                    s.gestures.move(cx(s, 626), cy(s, 152));
                }),
                scene(sheet, run, seconds, host, s -> {
                    for (var place : s.editor.layout().box("T-101").places()) if (place.port().startsWith("pa/") && place.direction() == com.wormzjl.icheme.science.flowsheet.Port.Direction.IN && s.hover == null) s.hover = place;
                })));
        var small = new ArrayList<BufferedImage>();
        small.add(page(624, 344, PanelSkin.LIGHT, scene(sheet, run, seconds, host, nothing())));
        small.add(page(464, 254, PanelSkin.DARK, scene(sheet, run, seconds, host, nothing())));
        SimulatorPrototypes.stack(out.resolve("05-small-windows.png"), List.of("1280 by 720 window, scale 2: 624 by 344", "The design minimum, 464 by 254"), small, List.of());
        var running = new Host(false, new SheetState.Running(3.1, 2, 30, "T-101", com.wormzjl.icheme.science.flowsheet.Report.Start.LAST, SheetState.Task.RUN));
        sheet(out, "06-run-in-progress", W, H, List.of("A run in progress", "An edit refused during the run", "A second player, read only"), List.of(
                scene(sheet, run, seconds, running, nothing()), scene(sheet, run, seconds, running, s -> s.editor.moveUnit("P-101", 92, 84, null)), scene(sheet, run, seconds, new Host(true, null), nothing())));
        var empty = new Flowsheet(sheet.basis(), List.of(), List.of(), sheet.settings());
        sheet(out, "24-block-words", W, H, List.of("Saved on the block", "A stored sheet this version cannot read: the block opens empty and keeps it", "The data changed: the sheet stands, its results went"), List.of(
                scene(sheet, run, seconds, new Host(false, null, new SimulatorHost.Said("store.saved", List.of(), false)), nothing()),
                scene(empty, null, 0, new Host(false, null, new SimulatorHost.Said("store.kept", List.of(), true)), nothing()),
                scene(sheet, null, 0, new Host(false, null, new SimulatorHost.Said("store.results_dropped", List.of(), false)), nothing())));
        sheet(out, "07-feed-stream", DW, DH, List.of("A feed stream's door"), List.of(stream(sheet, run, "CRUDE", 0)));
        var tank = new LinkedHashMap<String, Double>();
        tank.putAll(crude(298.15, 8e5).amounts());
        tank.put("Bitumen", 12.0);
        tank.put("Sulfolane", 3.0);
        var held = new SheetClipboard.Held("Tank at 120, 64, -310", tank, 313.15, 1.013e5);
        sheet(out, "08-feed-composition", DW, DH, List.of("A feed stream's Composition tab, nothing copied yet", "Something copied: Paste is live, and the clipboard's contents show", "Paste with T and P: it says what it could not place"), List.of(stream(sheet, run, "CRUDE", 1), pasted(sheet, run, "CRUDE", held, false), pasted(sheet, run, "CRUDE", held, true)));
        SimulatorPrototypes.both(out, "09-reservoir-copy", DW, DH, (d, s) -> SimulatorPrototypes.reservoirCopy(d), "Copy on the tank's own page",
                List.of("1. Copy takes the composition, temperature and pressure the page already shows, from the last published snapshot: no packet, no solve. Paste on a feed's Composition tab takes it from there."));
        sheet(out, "10-product-stream", DW, DH, List.of("A product stream's door"), List.of(stream(sheet, run, "NAPHTHA", 0)));
        grid(out, "11-unit-doors", DW, DH, List.of("Heat exchanger", "Fired heater", "Pump", "Drum", "Control valve", "Splitter"), List.of(unit(sheet, run, "E-101", 0), unit(sheet, run, "H-101", 0), unit(sheet, run, "P-101", 0), unit(more, moreRun, "D-101", 0), unit(sheet, run, "V-101", 0), unit(more, moreRun, "TEE-1", 0)));
        grid(out, "12-column-door", DW, DH, List.of("The Column page, D1 open", "The Feed page: read from S-7", "The Results page, T-101's real profile", "The Equipment page"), List.of(unit(sheet, run, "T-101", 0), unit(sheet, run, "T-101", 1), columnResults(sheet, run), unit(sheet, run, "T-101", 3)));
        var ticks = List.of("CRUDE", "S-7", "OFFGAS", "NAPHTHA", "KERO", "RESIDUE");
        var bundled = new ArrayList<FileColumns.ColumnTemplate>();
        try (var index = Files.newBufferedReader(Path.of("src/main/resources/assets/icheme/columnpreset/index.json"))) {
            for (var file : com.google.gson.JsonParser.parseReader(index).getAsJsonArray())
                try (var in = Files.newBufferedReader(Path.of("src/main/resources/assets/icheme/columnpreset/" + file.getAsString()))) {
                    var o = com.google.gson.JsonParser.parseReader(in).getAsJsonObject();
                    bundled.add(new FileColumns.ColumnTemplate(o.get("name").getAsString(), com.wormzjl.icheme.science.column.v3.V3ColumnTemplate.read(o), true, file.getAsString()));
                }
        }
        var streams = new ArrayList<FileColumns.StreamTemplate>();
        for (var preset : com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog.resolve(CATALOG)) {
            var amounts = new LinkedHashMap<String, Double>();
            double[] shares = preset.moleFractions();
            for (int i = 0; i < shares.length && i < FLUIDS.axis().size(); i++) if (shares[i] > 0) amounts.put(FLUIDS.axis().get(i), shares[i]);
            streams.add(new FileColumns.StreamTemplate(preset.name(), amounts, Double.NaN, Double.NaN, Double.NaN));
        }
        streams.add(new FileColumns.StreamTemplate("Boiler feed", Map.of("Water", 1.0), 393.15, 40e5, 27.8));
        var templates = new ArrayList<BufferedImage>();
        for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK)) {
            templates.add(page(FileColumns.W, FileColumns.H, skin, (d, s) -> list(d, FileColumns.columnTemplates(bundled, 0, SheetUnits.DEFAULT, T))));
            templates.add(page(FileColumns.W, FileColumns.H, skin, (d, s) -> list(d, SimulatorPage.listing("TEMPLATES", new Scene(sheet, run, seconds, host).context(), List.of(), streams, List.of(), 0))));
            templates.add(page(FileColumns.W, FileColumns.H, skin, (d, s) -> naming(d, T.get("flowsheet.file.template_title"), "Boiler feed", T.get("flowsheet.file.cancel"), T.get("flowsheet.file.save"))));
            templates.add(page(FileColumns.W, FileColumns.H, skin, (d, s) -> naming(d, T.get("flowsheet.file.column_title"), "CDU two draws", T.get("flowsheet.file.cancel"), T.get("flowsheet.file.save"))));
        }
        SimulatorPrototypes.stack(out.resolve("13-templates.png"), List.of("Column templates, a column's door", "Stream templates, a feed's door: a saved one shows its conditions", "Save as template, a feed's door", "Save current, the Templates dialog"), templates.subList(0, 4), List.of());
        sheet(out, "14-results-streams", W, H, List.of("The Results tab"), List.of(scene(sheet, run, seconds, host, s -> {
            s.tab = SimulatorFrame.Tab.RESULTS;
            s.results.ticked.addAll(ticks);
        })));
        var units = scene(sheet, run, seconds, host, s -> {
            s.tab = SimulatorFrame.Tab.RESULTS;
            s.results.view = ResultsPage.View.UNITS;
        });
        var log = scene(sheet, run, seconds, host, s -> {
            s.tab = SimulatorFrame.Tab.RESULTS;
            s.results.view = ResultsPage.View.LOG;
        });
        sheet(out, "15-results-units-log", W, H, List.of("The Units view", "The Log view"), List.of(units, log));
        sheet(out, "16-basis", W, H, List.of("The Basis tab"), List.of(scene(sheet, run, seconds, host, s -> s.tab = SimulatorFrame.Tab.BASIS)));
        opened(out);
        // Solve alone on a real runner: the door's reflux edited, then the column on what it had.
        var runner = new com.wormzjl.icheme.client.gui.flowsheet.SimulatorRunner(() -> CATALOG);
        runner.run(sheet);
        while (runner.running() != null) Thread.sleep(50);
        var alone = new Scene(sheet, null, 0, host);
        var door = alone.editor.unit("T-101").params().json().deepCopy();
        door.addProperty("reflux", door.get("reflux").getAsDouble() * 1.05);
        alone.editor.setParams("T-101", new com.wormzjl.icheme.science.flowsheet.Params(door), null);
        var edited = alone.editor.sheet();
        var ranWhole = runner.last();
        runner.alone(edited, "T-101");
        while (runner.running() != null) Thread.sleep(50);
        var solved = runner.last();
        System.out.printf("alone: %s, %s%n", solved.alone().status(), solved.alone().why());
        Consumer<Scene> fresh = s -> {
            s.editor.setParams("T-101", new com.wormzjl.icheme.science.flowsheet.Params(door), null);
            s.finished = ranWhole;
        };
        Consumer<Scene> settled = s -> {
            s.editor.setParams("T-101", new com.wormzjl.icheme.science.flowsheet.Params(door), null);
            s.finished = solved;
        };
        sheet(out, "22-solve-alone", W, H, List.of("T-101's reflux edited: the loop greys, the column's own feed with it", "Solve alone: T-101 solved on what it had, and what lies after it waits for a Run"),
                List.of(scene(sheet, null, 0, host, fresh), scene(sheet, null, 0, host, settled)));
        grid(out, "22-column-door-keys", DW, DH, List.of("Solve alone and Templates live", "No stream yet: the hover says why", "During a run"), List.of(doorKeys(sheet, run, host, "T-101", false), doorKeys(columnOnly(sheet), null, host, "T-101", true), doorKeys(sheet, run, running, "T-101", false)));
        sheet(out, "23-revision-notice", W, H, List.of("A client on a dedicated server whose data differ: a notice, and nothing blocked"), List.of(scene(sheet, run, seconds, host, s -> s.differing = List.of(NETWORK))));
        sheet(out, "18-missing-unit", W, H, List.of("A sheet after an update removed a unit"), List.of(scene(missing, missingRun, 1.2, host, s -> s.gestures.select(new SheetGestures.Selection(true, "H-101")))));
        sheet(out, "19-block-ports", 1450, 500, List.of("One block: the door's settings add the connection points"), List.of((d, s) -> blockPorts(d)));
        sheet(out, "21-other-blocks", W, 402, List.of("The same rule for every block"), List.of((d, s) -> otherBlocks(d)));
        sheet(out, "26-block-variants", 1450, 1020, List.of("What the door can ask of the block"), List.of((d, s) -> blockVariants(d)));
        var warned = withDoor(sheet, j -> j.addProperty("condenser_temperature", 300));
        var warnedRun = FlowsheetEngine.run(warned, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        var failed = withDoor(sheet, j -> j.addProperty("top_pressure", 1e3));
        var failedRun = FlowsheetEngine.run(failed, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE);
        System.out.printf("tones: warned %s %s; failed %s %s%n", warnedRun.status(), warnedRun.log(), failedRun.status(), failedRun.log());
        sheet(out, "27-block-tones", W, H, List.of("Not solved: every line greys", "A warning", "Failed"), List.of(scene(sheet, null, 0, host, nothing()), scene(warned, warnedRun, 1.2, host, nothing()), scene(failed, failedRun, 1.2, host, nothing())));
        System.out.println("sheets in " + out);
    }
}
