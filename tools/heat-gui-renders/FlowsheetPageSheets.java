import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.DcsStreamDetails;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.control.FlowsheetPanel;
import com.wormzjl.icheme.client.gui.control.PlantGestures;
import com.wormzjl.icheme.client.gui.control.PlantGlass;
import com.wormzjl.icheme.client.gui.control.PlantOverlay;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.client.gui.control.TrendPlot;
import com.wormzjl.icheme.client.gui.control.WallPainter;
import com.wormzjl.icheme.client.gui.control.WallView;
import com.wormzjl.icheme.client.gui.flowsheet.SheetLayout;
import com.wormzjl.icheme.client.gui.flowsheet.SheetState;
import com.wormzjl.icheme.client.gui.flowsheet.SheetView;
import com.wormzjl.icheme.client.gui.flowsheet.SimulatorFrame;
import com.wormzjl.icheme.runtime.control.PlantBubbles;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.Params;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;
import net.minecraft.nbt.CompoundTag;

/**
 * The DCS's Flowsheet page as shipped (batch 2026-12-01-control-system, brief 13 step 7): the plant of sheet 16 (the bundled crude
 * unit example standing in for what a console reaches) as a {@code PlantSheet}, drawn through the shipped {@code PlantOverlay},
 * {@code PlantGlass} and {@code FlowsheetPanel}, at 944 by 524, 464 by 254 and 320 by 240, light and dark: nothing picked, a
 * controller, an instrument with its trend, an equipment, a column with Open page, a column's member (the reflux pump), a
 * placeholder tile, and a plant of 40 tiles fitted. Brief 14 step 7 adds the panel's Open page, Outputs (one held, one by hand) and
 * Add controller, a refusal of Open page on the status line, and a valve's page opened from the console with Back to console. The status line, the panel's data and the view follow {@code
 * ControlFlowsheetPage} (which needs the game's classes): the screen's own rules are restated here, the drawing is shipped code.
 * Run with {@code -Donly=dcs-flowsheet} through {@code ControlPrototypes}; the class path needs gson and the NeoForge merged jar
 * ({@code PlantSheet} names the game's NBT classes).
 */
final class FlowsheetPageSheets {
    private FlowsheetPageSheets() {}

    static final int[][] SIZES = {{944, 524}, {464, 254}, {320, 240}};
    static final HeatControlColumn.Texts T = ControlPageSheets.TEXTS;
    static final List<String> CASES = List.of("nothing", "controller", "instrument", "equipment", "column", "member", "valve", "placeholder", "forty", "refusal",
            "hand", "hand-state", "alarms", "acknowledged", "held", "held-status", "connections", "utilities", "instrument-hover", "streams", "stream-live", "stream-composition",
            "stream-no-flow", "stream-unavailable", "values", "values-instrument", "station");
    private static final ProgramUnits STREAM_UNITS = new ProgramUnits(TemperatureUnit.CELSIUS, PressureUnit.BAR, FlowRateUnit.PER_MINUTE);
    private static final DcsStreamDetails.Sample DIESEL = new DcsStreamDetails.Sample(DcsStreamDetails.Quality.AVAILABLE,
            655.0 / 60, 46.93, 539.35, 325_000, List.of(new DcsStreamDetails.Component("Dodecane", .20),
                    new DcsStreamDetails.Component("Hexadecane", .49), new DcsStreamDetails.Component("Eicosane", .31)));
    private static final DcsStreamDetails.Sample NO_FLOW = new DcsStreamDetails.Sample(DcsStreamDetails.Quality.NO_FLOW,
            0, 0, Double.NaN, Double.NaN, List.of());

    static void render(Path out) throws Exception {
        for (var size : SIZES) {
            String px = size[0] + "x" + size[1];
            var f = DcsColumns.frame(size[0] + 8, size[1] + 8);
            for (var which : CASES) {
                if (which.equals("station") && System.getProperty("station") == null) continue;
                String caption = switch (which) {
                    case "streams" -> "DCS streams at " + px;
                    case "stream-live" -> "DCS stream readings and route actions at " + px;
                    case "stream-composition" -> "DCS stream composition at " + px;
                    case "stream-no-flow" -> "DCS stream with no flow at " + px;
                    case "stream-unavailable" -> "DCS stream with readings unavailable at " + px;
                    case "instrument-hover" -> "Flowsheet at " + px + ", chart hover";
                    case "values" -> "Flowsheet at " + px + ", the console's values: five recorded readings, LT-0107 in its high alarm";
                    case "values-instrument" -> "Flowsheet at " + px + ", the console's values with LT-0107 picked (the strip stays beside the panel only where the sheet keeps 150 px)";
                    default -> "Sheet 16, shipped: Flowsheet at " + px + ", " + switch (which) {
                        case "nothing" -> "nothing picked";
                        case "controller" -> "a controller picked (LIC-0107)";
                        case "instrument" -> "a recorded instrument picked";
                        case "equipment" -> "an equipment picked (P-101)";
                        case "column" -> "a column picked, with Open page (T-101)";
                        case "member" -> "a column's member picked (the reflux pump, unit 1 of 2)";
                        case "valve" -> "a column's valve picked (the reflux valve, a fitting)";
                        case "placeholder" -> "a placeholder tile picked (a column not assembled)";
                        case "refusal" -> "Open page refused: its area is not loaded (P-101)";
                        case "hand" -> "brief 15: a controller in Hand, its output held at 3.42 kg/s, with Release (LIC-0107)";
                        case "hand-state" -> "brief 15: a shutoff valve's controller in Hand, Closed or Open (XIC-0108)";
                        case "alarms" -> "brief 15: nothing picked, three alarms: one not acknowledged, one acknowledged, a program alarm";
                        case "acknowledged" -> "brief 15: an instrument in an acknowledged alarm (PT-0011, No power)";
                        case "held" -> "an instrument of a held network: its value stands (PT-0011)";
                        case "held-status" -> "nothing picked, a network of the plant held";
                        case "connections" -> "pipe and vessel connections";
                        case "utilities" -> "a shell boiler and a cooling tower with every line (batch 2026-12-12-dcs-boiler-lines)";
                        case "station" -> "a station's sheet read from " + System.getProperty("station");
                        default -> "a plant of 40 tiles, fitted";
                    };
                };
                SimulatorPrototypes.both(out, "16-shipped-flowsheet-" + which + "-" + px, f.width(), f.height(), (d, s) -> page(d, f, which),
                        caption, List.of(which.equals("connections") ? "DCS pipe routing and separate blanketing, process vapor and relief nozzles."
                                : which.startsWith("values") ? "Drawn by the shipped ValueStrip from the view's recorded rows read by WallViews.readouts; a press on a value picks its instrument."
                                : "Drawn by the shipped PlantOverlay, PlantGlass and FlowsheetPanel on the crude unit example as a PlantSheet. Names and values are illustrative."));
            }
        }
        int cols = 5, rows = 3;
        SimulatorPrototypes.single(out, "16-shipped-flowsheet-streams-wall", cols * WallPainter.CELL, rows * WallPainter.CELL, (d, s) -> {
            var plant = products(d.m, "655 kg/min");
            var view = new WallView(plant.sheet(), plant.shown(), "", null);
            var display = new CompoundTag();
            var screen = new CompoundTag();
            screen.putString("tab", "FLOWSHEET");
            display.put("screen", screen);
            WallPainter.mirror(d.c, PanelSkin.DARK, view, display, cols, rows, ProgramUnits.SI, T);
        }, "The linked wall mirrors the named and moved products", List.of("Drawn through the shipped Flowsheet mirror."));
        // Brief B: the console's values on its linked wall, at 5 by 3 and 2 by 1 panels.
        for (var size : new int[][]{{5, 3}, {2, 1}}) {
            SimulatorPrototypes.single(out, "16-shipped-flowsheet-values-wall-" + size[0] + "x" + size[1], size[0] * WallPainter.CELL, size[1] * WallPainter.CELL, (d, s) -> {
                var plant = crude(false);
                String alarm = T.get("control.flowsheet.status.unacknowledged", "LT-0107 " + T.get("control.alarm.level_high"));
                var values = com.wormzjl.icheme.client.gui.control.WallViews.readouts(valueRows(), valueAlarms(), STREAM_UNITS, T);
                for (var r : values) if (plant.shown().containsKey(r.tag())) plant.shown().put(r.tag(), new PlantOverlay.Shown((r.value() + " " + r.unit()).strip(), r.tone()));
                var view = new WallView(plant.sheet(), plant.shown(), alarm, null, values);
                var display = new CompoundTag();
                var screen = new CompoundTag();
                screen.putString("tab", "FLOWSHEET");
                display.put("screen", screen);
                WallPainter.mirror(d.c, PanelSkin.DARK, view, display, size[0], size[1], STREAM_UNITS, T);
            }, "The linked wall, " + size[0] + " by " + size[1] + " panels: the console's values at its right", List.of("Drawn through the shipped Flowsheet mirror and ValueStrip."));
        }
        // Brief 14: a valve's page opened from the console, Back to console in its footer, at the design size and the smallest window.
        for (var size : new int[][]{{464, 254}, {320, 240}}) {
            String px = size[0] + "x" + size[1];
            SimulatorPrototypes.both(out, "16-shipped-device-back-" + px, size[0], size[1], (d, s) -> devicePage(d),
                    "Sheet 16, shipped: a valve's page opened from the console at " + px + ", with Back to console",
                    List.of("The shipped DeviceColumn and FluidGuiLayout.back: the key stands in the footer's gap where it fits, else on the row above at the right."));
        }
    }

    /** FV-0031's page as FluidDeviceScreen draws it when opened from a console: its door, its footer with Back to console. */
    static void devicePage(GuiPrototypes.Door d) {
        var choices = List.of(new DeviceColumn.SensorChoice("FT-0012 / FLOW", null, true, "sensor:12"));
        var in = new DeviceColumn.Input(Kind.VALVE, true, false, true, "bar", "°C", "/h", DeviceColumn.Valve.MASS_FLOW, new DeviceColumn.Opening(.42, "FIC-0101"),
                false, null, null, DeviceColumn.sensors(choices, null, true, GuiPrototypes.TEXTS), GuiPrototypes.phases("volume", 0, 1, 0, 0),
                List.of(GuiPrototypes.meter("temperature", "38.0", "°C"), GuiPrototypes.meter("inlet_pressure", "6.20", "bar"), GuiPrototypes.meter("throughput", "151.2", "t/h")));
        d.name("FV-0031", true);
        GuiPrototypes.device(d, in, Map.of());
        // FluidDeviceScreen's footer: Close and Apply, Back to console by FluidGuiLayout.back, the four display keys.
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - 49);
        var footer = FluidGuiLayout.footer(d.w);
        int by = d.h - 27;
        d.skin.button(d.c, new Rect(footer.get(0).x(), by, footer.get(0).width(), 18), T.get("fluid.close"), Skin.Press.REST, false);
        d.skin.button(d.c, new Rect(footer.get(1).x(), by, footer.get(1).width(), 18), T.get("fluid.apply"), Skin.Press.PRIMARY, false);
        String text = T.get("control.console.back");
        var back = FluidGuiLayout.back(d.w, d.h, footer.get(1).x() + footer.get(1).width() + 6, footer.get(2).x() - 6, d.m.width(text));
        d.skin.button(d.c, back, text, Skin.Press.REST, false);
        d.skin.softKeys(d.c, FluidGuiLayout.softKeys(d.w, d.h));
        String[] keys = {"Mole", "°C", "bar", "/h"};
        for (int i = 0; i < 4; i++) d.skin.softKey(d.c, new Rect(footer.get(2 + i).x(), by, footer.get(2 + i).width(), 18), keys[i], false);
    }

    // ---- The plant ----

    record Plant(PlantSheet sheet, Map<String, PlantOverlay.Shown> shown) {}

    /** Sheet 16's plant: the crude unit example's units as tiles in their places, its streams, six instruments and three controllers. */
    static Plant crude(boolean placeholder) {
        var example = ControlPrototypes.plant();
        var tiles = new ArrayList<PlantSheet.Tile>();
        long host = 1;
        for (var u : example.units()) {
            var parts = new ArrayList<PlantSheet.Part>();
            if (u.type().equals("column")) {
                parts.add(new PlantSheet.Part("column", 0, List.of(100L), List.of(u.id()), ""));
                parts.add(new PlantSheet.Part("reflux_pump", 0, List.of(101L, 102L), List.of("P-0011", "P-0012"), "on"));
                parts.add(new PlantSheet.Part("receiver", 0, List.of(103L), List.of("V-0013"), ""));
                // The reflux and distillate valves: fittings of the assembly, parts with their own devices (review of steps 1 to 4).
                parts.add(new PlantSheet.Part("reflux_valve", 0, List.of(104L), List.of("CV-0014"), ""));
                parts.add(new PlantSheet.Part("distillate_valve", 0, List.of(105L), List.of("CV-0015"), ""));
            }
            String state = u.type().equals("pump") ? "on" : "";
            tiles.add(new PlantSheet.Tile(u.id(), u.id(), name(u.id()), u.type(), null, u.params(), List.of(host++), state, u.x(), u.y(), true, parts));
        }
        // The first tile is the one a small window opens on: the crude pump, as sheet 16's small window.
        tiles.sort((a, b) -> a.id().equals("P-101") ? -1 : b.id().equals("P-101") ? 1 : 0);
        if (placeholder) tiles.add(new PlantSheet.Tile("T-201", "T-201", "Vacuum column", "", null, Params.none(), List.of(200L), "not_assembled", 40, 420, false, List.of()));
        var streams = new ArrayList<PlantSheet.Stream>();
        long pipe = 1000;
        for (var st : example.streams())
            streams.add(new PlantSheet.Stream(st.id(), st.from() == null ? PlantSheet.End.open(st.name()) : new PlantSheet.End(st.from().unit(), st.from().port(), ""),
                    st.to() == null ? PlantSheet.End.open(st.name()) : new PlantSheet.End(st.to().unit(), st.to().port(), ""), pipe++));
        var b = new ArrayList<PlantBubbles.Bubble>();
        b.add(instrument("FT-0101", "Crude flow", new PlantBubbles.Anchor("", "crude 1", "", "")));
        b.add(instrument("PT-0103", "Overhead pressure", new PlantBubbles.Anchor("", "OFFGAS", "", "")));
        b.add(instrument("TT-0102", "Bottoms temperature", new PlantBubbles.Anchor("", "bottoms", "", "")));
        b.add(instrument("LT-0107", "Column bottom level", new PlantBubbles.Anchor("T-101", "", "column:0", "")));
        b.add(instrument("PT-0011", "Reflux discharge", new PlantBubbles.Anchor("T-101", "", "reflux_pump:0", "")));
        b.add(instrument("PT-0104", "Crude pump discharge", new PlantBubbles.Anchor("P-101", "", "", "")));
        b.add(controller("FIC-0101", "Crude flow", "FT-0101", new PlantBubbles.Anchor("P-101", "", "", "")));
        b.add(controller("TIC-0102", "Charge temperature", "TT-0102", new PlantBubbles.Anchor("H-101", "", "", "")));
        b.add(controller("LIC-0107", "Column bottom level", "LT-0107", new PlantBubbles.Anchor("", "RESIDUE", "", "")));
        var shown = new HashMap<String, PlantOverlay.Shown>();
        shown.put("FT-0101", new PlantOverlay.Shown("42.0 kg/s", 0));
        shown.put("PT-0103", new PlantOverlay.Shown("1.52 bar", 0));
        shown.put("TT-0102", new PlantOverlay.Shown("352 °C", 0));
        shown.put("LT-0107", new PlantOverlay.Shown("81.0 %", 2));
        shown.put("PT-0011", new PlantOverlay.Shown("9.60 bar", 0));
        shown.put("PT-0104", new PlantOverlay.Shown("—", 1));
        return new Plant(new PlantSheet(tiles, streams, 0, b, Map.of(), Map.of()), shown);
    }

    static String name(String id) {
        return switch (id) {
            case "T-101" -> "Crude column";
            case "P-101" -> "Crude feed pump";
            case "P-102" -> "Wash water pump";
            case "H-101" -> "Charge heater";
            case "H-102" -> "Preheater";
            case "E-101" -> "Bottoms exchanger";
            case "V-101" -> "Desalter";
            default -> "";
        };
    }

    /** A close view of named product streams and the diesel outlet after a schematic edit. */
    private static Plant products(Measure measure, String dieselReading) {
        var base = crude(false).sheet();
        var column = base.tiles().stream().filter(t -> t.id().equals("T-101")).findFirst().orElseThrow();
        var labels = Map.of("NAPHTHA", "Naphtha", "KERO", "Kerosene", "DIESEL", "Diesel product", "AGO", "Gas oil");
        var streams = new ArrayList<>(base.streams().stream()
                .filter(s -> labels.containsKey(s.id())).map(s -> s.withPresentation(labels.get(s.id()), List.of())).toList());
        var layout = PlantOverlay.layout(new PlantSheet(List.of(column), streams, 0), measure);
        var outlet = layout.line("DIESEL").end();
        streams.replaceAll(s -> s.id().equals("DIESEL") ? s.withPresentation(s.name(),
                List.of(new Flowsheet.Point(PlantGestures.snap(outlet.x() + 70), PlantGestures.snap(outlet.y())))) : s);
        var bubbles = List.of(
                instrument("FT-0005", "Naphtha flow", new PlantBubbles.Anchor("", "NAPHTHA", "", "")),
                instrument("FT-0006", "Kerosene flow", new PlantBubbles.Anchor("", "KERO", "", "")),
                instrument("FT-0007", "Diesel flow", new PlantBubbles.Anchor("", "DIESEL", "", "")),
                instrument("FT-0008", "Gas oil flow", new PlantBubbles.Anchor("", "AGO", "", "")));
        var shown = Map.of("FT-0005", new PlantOverlay.Shown("562 kg/min", 0), "FT-0006", new PlantOverlay.Shown("1108 kg/min", 0),
                "FT-0007", new PlantOverlay.Shown(dieselReading, 0), "FT-0008", new PlantOverlay.Shown("453 kg/min", 0));
        return new Plant(new PlantSheet(List.of(column), streams, 0, bubbles, Map.of(), Map.of()), shown);
    }

    static PlantBubbles.Bubble instrument(String id, String name, PlantBubbles.Anchor at) {
        return new PlantBubbles.Bubble(id, id, false, id.substring(0, id.indexOf('-')), name, at, List.of(), List.of());
    }

    static PlantBubbles.Bubble controller(String id, String name, String reads, PlantBubbles.Anchor output) {
        return new PlantBubbles.Bubble(id, id, true, id.substring(0, id.indexOf('-')), name, output, List.of(reads), List.of(output));
    }

    /** Forty tiles: drums and pumps in a line of eight rows, each joined to the next, default places (5.2). */
    static Plant forty() {
        var tiles = new ArrayList<PlantSheet.Tile>();
        var streams = new ArrayList<PlantSheet.Stream>();
        for (int i = 0; i < 40; i++) {
            boolean pump = i % 2 == 1;
            String id = String.format("%s-%03d", pump ? "P" : "V", i + 1);
            tiles.add(new PlantSheet.Tile(id, id, "", pump ? "pump" : "drum", null, Params.none(), List.of((long) i + 1), pump ? "on" : "",
                    (i % 8) * 84, (i / 8) * 84, false, List.of()));
            if (i > 0) {
                var prev = tiles.get(i - 1);
                streams.add(new PlantSheet.Stream("s" + i, new PlantSheet.End(prev.id(), prev.type().equals("pump") ? "out" : "out", ""),
                        new PlantSheet.End(id, "in", ""), 2000 + i));
            }
        }
        return new Plant(new PlantSheet(tiles, streams, 0), Map.of());
    }

    static Plant connections() {
        var tiles = List.of(
                new PlantSheet.Tile("P-101", "P-101", "", "pump", null, Params.none(), List.of(1L), "", 24, 28, true, List.of()),
                new PlantSheet.Tile("P-102", "P-102", "", "pump", null, Params.none(), List.of(2L), "", 224, 28, true, List.of()),
                new PlantSheet.Tile("V-101", "V-101", "", "drum", null, Params.none(), List.of(3L), "", 125, 145, true, List.of()),
                new PlantSheet.Tile("V-102", "V-102", "", "drum", null, Params.none(), List.of(4L), "", 30, 82, true, List.of()),
                new PlantSheet.Tile("V-103", "V-103", "", "drum", null, Params.none(), List.of(5L), "", 140, 80, true, List.of()),
                new PlantSheet.Tile("V-104", "V-104", "", "drum", null, Params.none(), List.of(6L), "", 250, 82, true, List.of()));
        var streams = List.of(
                new PlantSheet.Stream("1", new PlantSheet.End("P-102", "out", ""), new PlantSheet.End("P-101", "in", ""), 1),
                new PlantSheet.Stream("2", new PlantSheet.End("V-102", "gas", ""), new PlantSheet.End("V-101", "blanket", ""), 2),
                new PlantSheet.Stream("3", new PlantSheet.End("V-101", "gas", ""), new PlantSheet.End("V-103", "in", ""), 3),
                new PlantSheet.Stream("4", new PlantSheet.End("V-101", "relief", ""), new PlantSheet.End("V-104", "in", ""), 4));
        return new Plant(new PlantSheet(tiles, streams, 0), Map.of());
    }

    /** A shell boiler and a cooling tower with every line a plant sheet draws on them, each beyond the cable an open end. */
    static Plant utilities() {
        var tower = com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit.INDUCED;
        var tiles = List.of(
                new PlantSheet.Tile("B-0029", "B-0029", "", "shell_boiler", null, Params.none(), List.of(1L), "", 60, 40, true, List.of()),
                new PlantSheet.Tile("V-0031", "V-0031", "", "drum", null, Params.none(), List.of(2L), "", 240, 40, true, List.of()),
                new PlantSheet.Tile("CT-0015", "CT-0015", "", tower, null, Params.none(), List.of(3L), "", 60, 170, true, List.of()));
        var open = PlantSheet.End.open("");
        var streams = List.of(
                new PlantSheet.Stream("1", open, new PlantSheet.End("B-0029", "feed", ""), 1),
                new PlantSheet.Stream("2", open, new PlantSheet.End("B-0029", "fuel", ""), 2),
                new PlantSheet.Stream("3", new PlantSheet.End("B-0029", "steam", ""), new PlantSheet.End("V-0031", "in", ""), 3),
                new PlantSheet.Stream("4", new PlantSheet.End("B-0029", "blowdown", ""), open, 4),
                new PlantSheet.Stream("5", new PlantSheet.End("B-0029", "relief", ""), open, 5),
                new PlantSheet.Stream("6", open, new PlantSheet.End("CT-0015", "makeup", ""), 6),
                new PlantSheet.Stream("7", new PlantSheet.End("CT-0015", "blowdown", ""), open, 7),
                new PlantSheet.Stream("8", open, new PlantSheet.End("CT-0015", "in", ""), 8),
                new PlantSheet.Stream("9", new PlantSheet.End("CT-0015", "out", ""), open, 9));
        return new Plant(new PlantSheet(tiles, streams, 0), Map.of());
    }

    /**
     * A console's sheet as a game log wrote it ({@code -Dstation=<file>}: the SNBT of {@code PlantSheet.save}, as the review
     * yard's {@code control_yard station_sheet} line), each tile moved where {@code -Dplaces} says ({@code key=x:y;...}).
     */
    static Plant station() {
        try {
            var sheet = PlantSheet.load(net.minecraft.nbt.TagParser.parseTag(java.nio.file.Files.readString(java.nio.file.Path.of(System.getProperty("station"))).strip()));
            var moved = new java.util.HashMap<String, int[]>();
            for (var entry : System.getProperty("places", "").split(";")) {
                int eq = entry.lastIndexOf('=');
                if (eq < 0) continue;
                var xy = entry.substring(eq + 1).split(":");
                moved.put(entry.substring(0, eq), new int[]{Integer.parseInt(xy[0]), Integer.parseInt(xy[1])});
            }
            var tiles = new ArrayList<PlantSheet.Tile>();
            for (var t : sheet.tiles()) {
                var at = moved.get(t.key());
                tiles.add(at == null ? t : new PlantSheet.Tile(t.id(), t.key(), t.name(), t.type(), t.variant(), t.params(), t.hosts(), t.state(), at[0], at[1], true, t.parts()));
            }
            return new Plant(new PlantSheet(tiles, sheet.streams(), 0), new java.util.HashMap<>());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- The console's values (brief B) ----

    static final java.util.UUID LT = new java.util.UUID(7, 107), PT11 = new java.util.UUID(7, 11);

    /** The recorded readings' rows as the view's {@code recorded} carries them: five, LT-0107 with its span. */
    static List<CompoundTag> valueRows() {
        var rows = new ArrayList<CompoundTag>();
        rows.add(valueRow(LT, "LT-0107", "Column bottom level", "METRE", 4.05, 5.0));
        rows.add(valueRow(new java.util.UUID(7, 102), "TT-0102", "Bottoms temperature", "KELVIN", 625.15, 0));
        rows.add(valueRow(new java.util.UUID(7, 101), "FT-0101", "Crude flow", "KILOGRAM_PER_SECOND", 42.0, 0));
        rows.add(valueRow(new java.util.UUID(7, 103), "PT-0103", "Overhead pressure", "ABSOLUTE_PASCAL", 152_000, 0));
        rows.add(valueRow(PT11, "PT-0011", "Reflux discharge", "ABSOLUTE_PASCAL", 0, 0));
        return rows;
    }

    static CompoundTag valueRow(java.util.UUID instance, String id, String name, String unit, double value, double span) {
        var row = new CompoundTag();
        row.putUUID("instance", instance);
        row.putString("id", id);
        row.putString("name", name);
        row.putString("unit", unit);
        row.putDouble("value", value);
        row.putString("quality", "AVAILABLE");
        if (span > 0) row.putDouble("span", span);
        return row;
    }

    /** LT-0107's high level alarm, not acknowledged, and PT-0011's no power, acknowledged (as the alarms case). */
    static List<CompoundTag> valueAlarms() {
        return List.of(valueAlarm(LT, "LT-0107", "LEVEL_HIGH", false), valueAlarm(PT11, "PT-0011", "NO_POWER", true));
    }

    static CompoundTag valueAlarm(java.util.UUID instance, String label, String alarm, boolean acknowledged) {
        var a = new CompoundTag();
        a.putUUID("instance", instance);
        a.putString("label", label);
        a.putString("alarm", alarm);
        a.putBoolean("acknowledged", acknowledged);
        return a;
    }

    // ---- The page ----

    /** The page with {@code which} picked, as {@code ControlPanelScreen} draws its Flowsheet tab. */
    static void page(GuiPrototypes.Door d, DcsColumns.Frame f, String which) {
        boolean trendHover = which.equals("instrument-hover");
        if (trendHover) which = "instrument";
        boolean valueCase = which.startsWith("values");
        if (valueCase) which = which.equals("values") ? "alarms" : "instrument";
        boolean streamDetailsOpen = which.startsWith("stream-");
        boolean productStreams = streamDetailsOpen || which.equals("streams");
        var plant = switch (which) {
            case "forty" -> forty();
            case "connections" -> connections();
            case "utilities" -> utilities();
            case "station" -> station();
            case "test-world" -> TestWorldSheets.shown;
            case "streams", "stream-live", "stream-composition" -> products(d.m, "655 kg/min");
            case "stream-no-flow" -> products(d.m, "0 kg/min");
            case "stream-unavailable" -> products(d.m, "—");
            default -> crude(which.equals("placeholder"));
        };
        // Brief 15: in the alarm cases PT-0011 is in an acknowledged alarm (the red ring, no fill).
        if (which.equals("alarms") || which.equals("acknowledged")) plant.shown().put("PT-0011", new PlantOverlay.Shown("0.00 bar", 3));
        // A held network's readings stand, muted.
        if (which.startsWith("held")) for (var id : List.of("PT-0011", "FT-0101")) plant.shown().put(id, new PlantOverlay.Shown(plant.shown().get(id).value(), 1));
        var layout = PlantOverlay.layout(plant.sheet(), d.m);
        var sheet = layout.sheet();
        var overlay = PlantOverlay.place(layout, plant.sheet().bubbles(), b -> Math.max(d.m.width(b.id()), 40));
        var picked = switch (which) {
            case "controller", "hand", "hand-state" -> new PlantOverlay.Pick("controller", "LIC-0107", "");
            case "acknowledged", "held" -> new PlantOverlay.Pick("instrument", "PT-0011", "");
            case "instrument" -> new PlantOverlay.Pick("instrument", "LT-0107", "");
            case "equipment", "refusal" -> new PlantOverlay.Pick("tile", "P-101", "");
            case "column" -> new PlantOverlay.Pick("tile", "T-101", "");
            case "member" -> new PlantOverlay.Pick("member", "T-101", "reflux_pump:0");
            case "valve" -> new PlantOverlay.Pick("member", "T-101", "reflux_valve:0");
            case "placeholder" -> new PlantOverlay.Pick("tile", "T-201", "");
            case "streams", "stream-live", "stream-composition", "stream-no-flow", "stream-unavailable" ->
                    PlantOverlay.pick(plant.sheet().streams().stream().filter(s -> s.id().equals("DIESEL")).findFirst().orElseThrow());
            default -> null;
        };
        boolean wide = d.w + 8 >= 600, panel = wide || picked != null && (!productStreams || streamDetailsOpen), editor = true;
        // The frame: the title, the tabs (Flowsheet latched), Close and Apply (primary while a controller's faceplate shows).
        d.skin.title(d.c, 10, 10, "DCS console");
        var tabs = DcsColumns.tabs(0, T);
        var fitted = DcsColumns.frame(f.width() + 8, f.height() + 8, d.m, T).tabs();
        for (int i = 0; i < tabs.size(); i++) d.skin.button(d.c, fitted.get(i), tabs.get(i).text(), tabs.get(i).latched() ? Skin.Press.CURRENT : Skin.Press.REST, false);
        var footer = DialogColumns.footer(f.width(), f.height(), 2);
        d.skin.button(d.c, footer.get(0), T.get("control.close"), Skin.Press.REST, false);
        d.skin.button(d.c, footer.get(1), T.get("control.apply"), picked != null && picked.kind().equals("controller") ? Skin.Press.PRIMARY : Skin.Press.OFF, false);
        // The status line under the tabs, the glass under it, as the screen places them.
        var statusLine = PlantGlass.status(f);
        var glass = PlantGlass.glass(f);
        var box = SimulatorFrame.inner(glass);
        var view = new SheetView();
        view.layout(box);
        var gestures = new PlantGestures(view);
        gestures.cover(panel ? PlantGlass.cover(box) : 0);
        var readouts = valueCase ? com.wormzjl.icheme.client.gui.control.WallViews.readouts(valueRows(), valueAlarms(), STREAM_UNITS, T)
                : List.<com.wormzjl.icheme.client.gui.control.ValueStrip.Readout>of();
        // The bubbles read the same rows as the strip, as the game formats both (host.reading and WallViews.value agree).
        for (var r : readouts) if (plant.shown().containsKey(r.tag())) plant.shown().put(r.tag(), new PlantOverlay.Shown((r.value() + " " + r.unit()).strip(), r.tone()));
        boolean strip = com.wormzjl.icheme.client.gui.control.ValueStrip.shows(box, panel ? PlantGlass.cover(box) : 0, readouts.size());
        // As ControlFlowsheetPage.cover: the values' inset where the strip shows.
        gestures.inset(strip ? com.wormzjl.icheme.client.gui.control.ValueStrip.inset() : 0);
        gestures.entry(PlantGlass.findBox(box, panel, 120));
        if (wide || which.equals("connections") || which.equals("utilities") || which.equals("station") || which.equals("test-world")) gestures.fit(PlantOverlay.bounds(layout.bounds(), overlay));
        else {
            double[] at = point(layout, overlay, picked != null ? picked : new PlantOverlay.Pick("tile", plant.sheet().tiles().getFirst().id(), ""));
            if (at != null) {
                if (productStreams) {
                    view.zoom(.75, box.x() + box.w() / 2.0, box.y() + box.h() / 2.0);
                    gestures.centre(at[0] - 36, at[1] - 26);
                } else gestures.centre(at[0], at[1]);
            }
        }
        var state = new SheetState(sheet, null, null, 0, null);
        String reply = which.equals("refusal") ? T.get("control.console.unloaded") : "";
        // Brief 15: an alarm not acknowledged turns the status line red with its count (ControlFlowsheetPage.statusTone).
        String alarmed = " " + T.get("control.flowsheet.status.alarm", "LT-0107 " + T.get("control.alarm.level_high"));
        String line = which.equals("alarms") ? T.get("control.flowsheet.status.unacknowledged", "LT-0107 " + T.get("control.alarm.level_high")) + " "
                + status(plant.sheet(), null, "").replace(alarmed, "") : status(plant.sheet(), picked, reply);
        if (which.equals("held-status")) line = T.get("control.flowsheet.status.held") + " " + status(plant.sheet(), null, "").replace(alarmed, "");
        var drawn = PlantGlass.draw(d.c, d.skin, statusLine, line,
                which.equals("alarms") ? Palette.RED : picked == null || which.equals("instrument") || !reply.isEmpty() ? Palette.WARN : Palette.MUTED,
                glass, view, new PlantGlass.Sheet(layout, state, overlay, plant.shown()), picked, null, panel, T);
        if (strip) com.wormzjl.icheme.client.gui.control.ValueStrip.drawConsole(d.c, com.wormzjl.icheme.client.gui.control.ValueStrip.console(drawn), readouts, T);
        var keys = List.of("out", "in", "fit");
        var zoom = SimulatorFrame.zoomKeys(drawn);
        for (int i = 0; i < 3; i++) d.skin.softKey(d.c, zoom.get(i), T.get("control.flowsheet.zoom_" + keys.get(i)), false);
        var find = PlantGlass.findBox(drawn, panel, 120);
        if (find != null) d.skin.field(d.c, find, "", T.get("control.flowsheet.find.hint"), false);
        if (productStreams && !panel) {
            int left = SimulatorFrame.zoomTray(drawn).right() + 6;
            int right = find == null ? drawn.right() - 5 : find.x() - 5;
            if (right - left >= 40) d.skin.button(d.c, new Rect(left, drawn.y() + 5, Math.min(58, right - left), 15),
                    T.get("control.flowsheet.stream.details"), Skin.Press.REST, false);
        }
        if (!panel) return;
        var rows = new ArrayList<Column.Row>();
        if (!wide) rows.add(FlowsheetPanel.back(T));
        var area = PlantGlass.panelArea(drawn);
        var details = productStreams ? streamDetails(which, d.m, area.w()) : null;
        if (details != null) rows.add(details.readings());
        rows.addAll(panelRows(plant.sheet(), plant.shown(), picked, editor, d, which));
        if (details != null) {
            rows.addAll(FlowsheetPanel.routeActions(true, true, true, T));
            rows.add(details.contents());
        }
        var values = Map.of("hold:lic", "60.0", "out:lic", "3.42");
        var column = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT);
        var scroll = new ScrollView();
        scroll.layout(area, PlantGlass.panelBar(drawn), column.bounds().h());
        var trendGap = which.equals("instrument") ? DcsColumns.gaps(column).getFirst().rect() : null;
        if (trendHover && trendGap != null) scroll.scrollTo(trendGap.bottom() + 5 - area.bottom());
        if (which.equals("stream-no-flow") || which.equals("stream-unavailable")) {
            var status = details.readings().rows().getLast();
            column.rows().stream().filter(row -> row.row() == status).findFirst()
                    .ifPresent(row -> scroll.scrollTo(row.rect().bottom() + 5 - area.bottom()));
        }
        var composition = details == null ? null : details.composition();
        var compositionGap = composition == null ? null : DcsColumns.gaps(column).getFirst().rect();
        if (which.equals("stream-composition") && compositionGap != null)
            scroll.scrollTo(compositionGap.bottom() + 5 - area.bottom());
        d.c.clip(area);
        DcsSheets.column(d, rows, area.x(), area.y() - scroll.offset(), area.w(), values);
        if (trendGap != null) {
            var well = d.skin.well(d.c, scroll.onScreen(trendGap));
            var points = trend();
            var pens = List.of(new TrendPlot.Line(points, DcsColumns.TREND_COLOURS.getFirst(), "LT-0107", "%", DoubleUnaryOperator.identity(), List.of()));
            var plot = TrendPlot.layout(well, pens, d.m);
            int cursor = 108;
            var range = TrendPlot.range(points);
            int mouseX = TrendPlot.x(plot.area(), cursor, points.length);
            int mouseY = TrendPlot.y(plot.area(), points[cursor], range[0], range[1]);
            var hover = trendHover && area.contains(mouseX, mouseY) ? plot.hover(mouseX, mouseY, 0) : null;
            plot.draw(d.c, TrendPlot.marks(1800, T), 0, hover,
                    hover == null ? "" : TrendPlot.compactAgo(TrendPlot.age(cursor, points.length, 1800), T), area);
        }
        if (compositionGap != null) {
            var slot = scroll.onScreen(compositionGap);
            if (slot.bottom() > area.y() && slot.y() < area.bottom()) composition.draw(d.c, d.skin.well(d.c, slot));
        }
        d.c.unclip();
        scroll.drawBar(d.c, d.skin);
    }

    private static DcsStreamDetails.View streamDetails(String which, Measure measure, int width) {
        var sample = switch (which) {
            case "stream-live", "stream-composition" -> DIESEL;
            case "stream-no-flow" -> NO_FLOW;
            default -> DcsStreamDetails.Sample.UNAVAILABLE;
        };
        // The game's translatable components unescape %% even when they have no arguments.
        HeatControlColumn.Texts translations = (key, args) -> args.length == 0 ? T.get(key).replace("%%", "%") : T.get(key, args);
        return DcsStreamDetails.of(sample, STREAM_UNITS, width, measure, translations, name -> name, Comparator.naturalOrder());
    }

    /** A level rising into its high alarm over the last 30 minutes, one point each 10 s. */
    static float[] trend() {
        var p = new float[180];
        for (int i = 0; i < p.length; i++) p[i] = (float) (62 + 19 * i / 179.0 + 1.5 * Math.sin(i / 9.0));
        return p;
    }

    static double[] point(SheetLayout layout, PlantOverlay.Overlay overlay, PlantOverlay.Pick p) {
        if (p.kind().equals("stream")) {
            var line = layout.line(p.key());
            return new double[]{line.end().x(), line.end().y()};
        }
        if (p.kind().equals("instrument") || p.kind().equals("controller"))
            for (var b : overlay.bubbles()) if (b.bubble().key().equals(p.key())) return new double[]{b.x(), b.y()};
        var box = layout.box(p.key());
        if (box == null) return null;
        if (p.kind().equals("member")) {
            var part = PlantOverlay.part(box, p.slot());
            if (part != null) return new double[]{part.x(), part.y()};
        }
        return new double[]{box.rect().x() + box.rect().w() / 2.0, box.rect().y() + box.rect().h() / 2.0};
    }

    /** ControlFlowsheetPage.status's sentences. */
    static String status(PlantSheet plant, PlantOverlay.Pick p) {
        return status(plant, p, "");
    }

    /** As ControlFlowsheetPage.status: a reply (Open page's refusal) first. */
    static String status(PlantSheet plant, PlantOverlay.Pick p, String reply) {
        if (!reply.isEmpty()) return reply;
        if (p != null)
            return switch (p.kind()) {
                case "instrument" -> p.key().equals("PT-0011") ? T.get("control.flowsheet.status.instrument", "PT-0011", "0.00 bar")
                        : T.get("control.flowsheet.status.instrument", "LT-0107", "81.0 %");
                case "controller" -> T.get("control.flowsheet.status.controller", "LIC-0107", "Column bottom level");
                case "member" -> T.get("control.flowsheet.status.member", p.slot().startsWith("reflux_valve") ? "CV-0014" : "P-0011", "T-101");
                case "stream" -> plant.streams().stream().filter(s -> s.key().equals(p.slot())).findFirst().orElseThrow().name();
                default -> {
                    var t = plant.tiles().stream().filter(x -> x.id().equals(p.key())).findFirst().orElseThrow();
                    yield T.get("control.flowsheet.status.tile", (t.id() + " " + t.name()).strip());
                }
            };
        int instruments = 0, controllers = 0;
        for (var b : plant.bubbles()) if (b.controller()) controllers++;
        else instruments++;
        String line = T.get("control.flowsheet.status.network", plant.tiles().size(), instruments, controllers);
        return instruments == 0 ? line : line + " " + T.get("control.flowsheet.status.alarm", "LT-0107 " + T.get("control.alarm.level_high"));
    }

    static DcsColumns.Loop lic() {
        return new DcsColumns.Loop("lic", "LIC-0107 Column bottom level", "LIC-0107", "LT-0107 Column bottom level", null, "%", true, "81.0", "38.5", "%", "CONTROLLING", Palette.TEAL);
    }

    /** Brief 15: LIC-0107 in Hand, its valve's mass flow held at 3.42 kg/s (Release under Output). */
    static DcsColumns.Loop licHand() {
        return new DcsColumns.Loop("lic", "LIC-0107 Column bottom level", "LIC-0107", "LT-0107 Column bottom level", null, "%", false, "81.0", "3.42", "kg/s", "HAND",
                DcsColumns.tone("HAND", false), new com.wormzjl.icheme.client.gui.common.ControlColumns.Manual("kg/s", null, 1, true));
    }

    /** Brief 15: a shutoff valve's controller in Hand, Open (its two positions on the selector). */
    static DcsColumns.Loop xicHand() {
        return new DcsColumns.Loop("xic", "XIC-0108 Bottoms shutoff", "XIC-0108", "LT-0107 Column bottom level", null, "%", false, "81.0", T.get("control.on"), "", "HAND",
                DcsColumns.tone("HAND", false), new com.wormzjl.icheme.client.gui.common.ControlColumns.Manual("",
                        com.wormzjl.icheme.client.gui.common.ControlColumns.positions("VALVE_SWITCH", k -> T.get(k)), 1, true));
    }

    /** Brief 15's three alarms: LT-0107 not acknowledged, PT-0011 acknowledged, PDIC-101's program alarm acknowledged. */
    static List<FlowsheetPanel.Alarm> threeAlarms() {
        return List.of(new FlowsheetPanel.Alarm("LT-0107", "LT-0107", T.get("control.alarm.level_high"), "a1", false, "pick:instrument:LT-0107"),
                new FlowsheetPanel.Alarm("PT-0011", "EQ-0011", T.get("control.alarm.no_power"), "a2", true, "pick:instrument:PT-0011"),
                new FlowsheetPanel.Alarm("pdic", "PDIC-101", "Differential pressure high", "a3", true, "pick:controller:pdic"));
    }

    /** The panel's rows as ControlFlowsheetPage.rows builds them from the view. */
    static List<Column.Row> panelRows(PlantSheet plant, Map<String, PlantOverlay.Shown> shown, PlantOverlay.Pick p, boolean editor, GuiPrototypes.Door d) {
        return panelRows(plant, shown, p, editor, d, "");
    }

    static List<Column.Row> panelRows(PlantSheet plant, Map<String, PlantOverlay.Shown> shown, PlantOverlay.Pick p, boolean editor, GuiPrototypes.Door d, String which) {
        // Brief 15's cases (ControlFlowsheetPage.panelRows on the view's alarm rows).
        switch (which) {
            case "alarms" -> {
                return FlowsheetPanel.nothing(threeAlarms(), List.of(new FlowsheetPanel.Listed("FIC-0101", "FIC-0101", T.get("control.dcs.auto") + " 42.0 kg/s"),
                        new FlowsheetPanel.Listed("LIC-0107", "LIC-0107", T.get("control.dcs.hand") + " 81.0 %")), List.of("LT-0107", "TT-0102"), editor, java.util.Set.of(), T);
            }
            case "hand" -> {
                return FlowsheetPanel.controller(licHand(), editor, null, d.m, T);
            }
            case "hand-state" -> {
                return FlowsheetPanel.controller(xicHand(), editor, null, d.m, T);
            }
            case "acknowledged" -> {
                var rows = new ArrayList<>(FlowsheetPanel.instrument("PT-0011 Reflux discharge", "0.00", "bar", T.get("control.dcs.quality.available"), null,
                        T.get("control.flowsheet.where", "T-101"), false, false, editor, List.of(), d.m, T));
                rows.addAll(FlowsheetPanel.raised(threeAlarms().subList(1, 2), editor, java.util.Set.of(), T));
                return rows;
            }
            case "held" -> {
                return FlowsheetPanel.instrument("PT-0011 Reflux discharge", "9.60", "bar", T.get("control.dcs.quality.held"), null,
                        T.get("control.flowsheet.where", "T-101"), false, false, editor, List.of(), true, d.m, T);
            }
            default -> {}
        }
        if (p == null) {
            if (plant.bubbles().isEmpty()) return FlowsheetPanel.nothing(List.of(), List.of(), List.of(), T);
            return FlowsheetPanel.nothing(List.of(new FlowsheetPanel.Alarm("LT-0107", "LT-0107", T.get("control.alarm.level_high"))),
                    List.of(new FlowsheetPanel.Listed("FIC-0101", "FIC-0101", T.get("control.dcs.auto") + " 42.0 kg/s"),
                            new FlowsheetPanel.Listed("TIC-0102", "TIC-0102", T.get("control.dcs.auto") + " 352 °C"),
                            new FlowsheetPanel.Listed("LIC-0107", "LIC-0107", T.get("control.dcs.auto") + " 81.0 %")),
                    List.of("LT-0107", "TT-0102", "FT-0101"), T);
        }
        return switch (p.kind()) {
            case "stream" -> FlowsheetPanel.stream(plant.streams().stream().filter(s -> s.key().equals(p.slot())).findFirst().orElseThrow().name(), editor, T);
            case "controller" -> FlowsheetPanel.controller(lic(), editor, null, d.m, T);
            case "instrument" -> FlowsheetPanel.instrument("LT-0107 Column bottom level", "81.0", "%", T.get("control.dcs.quality.available"), T.get("control.alarm.level_high"),
                    T.get("control.flowsheet.where", "T-101"), true, false, editor, List.of("LIC-0107"), d.m, T);
            // ControlFlowsheetPage.own: a member opens its unit's page; its values are worked by its column, or held by a controller.
            case "member" -> p.slot().startsWith("reflux_valve")
                    ? FlowsheetPanel.equipment("CV-0014", "T-101", 1, 1, readings(plant, shown, "T-101", "reflux_valve:0"), null, null, editor, false,
                    new FlowsheetPanel.Own(true, List.of(new FlowsheetPanel.Output("VALVE_MASS_FLOW", "held", "tic", "TIC-0102")), false), d.m, T)
                    : FlowsheetPanel.equipment("P-0011", "T-101", 1, 2, readings(plant, shown, "T-101", "reflux_pump:0"), T.get("control.flowsheet.state.on"), null,
                    editor, false, new FlowsheetPanel.Own(true, List.of(new FlowsheetPanel.Output("MOVER_RUN", "column", "", "")), false), d.m, T);
            default -> {
                var t = plant.tiles().stream().filter(x -> x.id().equals(p.key())).findFirst().orElseThrow();
                boolean column = t.type().equals("column");
                // A pump: its flow held by FIC-0101, its run by hand; it may hold a controller of its own. A column or a placeholder opens no device page.
                var own = t.type().equals("pump")
                        ? new FlowsheetPanel.Own(true, List.of(new FlowsheetPanel.Output("MOVER_FLOW", "held", "fic", "FIC-0101"), new FlowsheetPanel.Output("MOVER_RUN", "hand", "", "")), true)
                        : new FlowsheetPanel.Own(!column && !t.type().isEmpty(), List.of(), false);
                yield FlowsheetPanel.equipment((t.id() + " " + t.name()).strip(), null, 1, 1, readings(plant, shown, t.id(), null),
                        t.state().isEmpty() ? null : T.get("control.flowsheet.state." + t.state()), null, editor, column, own, d.m, T);
            }
        };
    }

    static List<FlowsheetPanel.Reading> readings(PlantSheet plant, Map<String, PlantOverlay.Shown> shown, String tile, String slot) {
        var out = new ArrayList<FlowsheetPanel.Reading>();
        for (var b : plant.bubbles()) {
            if (b.controller() || !b.at().tile().equals(tile)) continue;
            if (slot != null && !slot.equals(b.at().slot()) && !slot.equals(b.at().slot2())) continue;
            var s = shown.getOrDefault(b.key(), new PlantOverlay.Shown("—", 1)).value();
            int space = s.indexOf(' ');
            out.add(new FlowsheetPanel.Reading(b.id(), space < 0 ? s : s.substring(0, space), space < 0 ? "" : s.substring(space + 1)));
        }
        return out;
    }
}
