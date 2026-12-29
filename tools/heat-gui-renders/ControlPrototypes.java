import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Sheets of the controller's screen (batch 2026-12-01-control-system, CONTROL_SYSTEM_PLAN.md section 7). Sheets 01 to 07 are
 * the shipped Program page, drawn through the shipped classes by {@link ControlPageSheets} (brief 5). Sheets 08 to 11 are design
 * sheets (owner: "start by prototyping the controller"), nothing of them built: the frame, the glass, the palette and the
 * selection's panel follow
 * the process simulator's screen, drawn through the shipped kit in the game font; the program's blocks and wires are drawn
 * here. The readings are illustrative. Magenta numbers are notes for the owner, not part of the screens. Run from the
 * worktree root (JDK 22+ compiles the folder's files):
 * <pre>java -Dfile.encoding=UTF-8 -Duser.language=en -Djava.awt.headless=true -cp build/classes/java/main tools/heat-gui-renders/ControlPrototypes.java
 *     src/main/resources/assets/icheme/lang/en_us.json tmp/control-prototypes [minecraft resources jar]</pre>
 */
public final class ControlPrototypes {
    /** A 1920 by 1080 window at scale 2, as the simulator's sheets. */
    static final int W = 944, H = 524;
    static final int PANEL = 182;
    /** A number's wire; a state's wire is teal while on, grey while off, and dashed. */
    static final int NUMBER = 0xFFA9BCC7;

    public static void main(String[] args) throws Exception {
        HeatDiagramRender.lang = HeatDiagramRender.lang(Path.of(args[0]));
        var out = Path.of(args[1]);
        Files.createDirectories(out);
        var jar = Path.of(args.length > 2 ? args[2] : "build/moddev/artifacts/neoforge-21.1.219-client-extra-aka-minecraft-resources.jar");
        HeatDiagramRender.font = Files.exists(jar) ? HeatDiagramRender.GameFont.load(jar) : null;

        if (System.getProperty("only", "").equals("templates")) {
            ControlPageSheets.templateSheets(out);
            return;
        }
        if (System.getProperty("only", "").equals("trends")) {
            trends(out);
            return;
        }
        if (System.getProperty("only", "").equals("dcs-flowsheet")) {
            FlowsheetPageSheets.render(out);
            return;
        }
        if (System.getProperty("only", "").equals("test-world")) {
            TestWorldSheets.render(out);
            return;
        }
        if (System.getProperty("only", "").equals("wall")) {
            WallSheets.render(out);
            return;
        }
        if (System.getProperty("only", "").equals("dcs")) {
            DcsSheets.render(out);
            return;
        }
        if (System.getProperty("only", "").equals("analysers")) {
            AnalyserSheets.render(out);
            return;
        }
        if (System.getProperty("only", "").equals("analyser")) {
            analyserSheet(out);
            return;
        }
        if (System.getProperty("only", "").equals("flowsheet")) {
            flowsheetSheets(out);
            return;
        }
        // Sheets 01 to 07 as shipped (brief 5): drawn through the shipped classes, at every size, light and dark.
        ControlPageSheets.render(out);
        SimulatorPrototypes.both(out, "08-alarms", 464, 254, (d, s) -> alarms(d),
                "The Alarms tab: what this controller's Alarm blocks raised",
                List.of("An alarm is active, returned (the cause is gone, nobody acknowledged it) or acknowledged. Priority 1 is the highest. The same alarms stand on the DCS's Alarms page and drive the beacons on the data network."));
        var builtIn = new ArrayList<BufferedImage>();
        builtIn.add(page(464, 254, PanelSkin.LIGHT, (d, s) -> builtIn(d, false)));
        builtIn.add(page(464, 254, PanelSkin.DARK, (d, s) -> builtIn(d, true)));
        SimulatorPrototypes.stack(out.resolve("09-built-in.png"), List.of("A control valve's own controller: with a level reading it is a level valve", "A motor's own controller, with no data cable to the pump it drives"), builtIn,
                List.of("Equipment with a built-in controller gains two tabs: Control, the Simple page for its own set values, and Program, the same editor with 32 blocks. No control box is needed for one loop.",
                        "Every link is a data cable: the valve reads the tank's level over one, and the motor reads its pump over one. Without it the motor keeps its last speed and says so."));
        SimulatorPrototypes.both(out, "10-dcs-loops", W, H, (d, s) -> dcsLoops(d),
                "The DCS's Loops page: one faceplate for each controller its data cables reach",
                List.of("A faceplate shows a controller's reading, target and output, its mode and its status. The DCS runs nothing: a change here is queued to the controller that owns it. Open shows that controller's own screen.",
                        "A program with no single loop (XC-0005) shows its entries and push buttons instead. A controller's own trouble stands on its faceplate: LIC-0020 lost the data cable to its level sensor."));
        SimulatorPrototypes.both(out, "11-dcs-tags", 624, 344, (d, s) -> dcsTags(d),
                "The DCS's Tags page: every reading on its data network",
                List.of("ID letters: P pressure, T temperature, F flow, L level, N speed, A analysis (the composition sensor), W power, X state. Read by names the controllers that use the tag."));
        trends(out);
    }

    /** Sheet 13 alone with {@code -Donly=trends}. */
    static void trends(Path out) throws Exception {
        SimulatorPrototypes.both(out, "13-dcs-trends", 624, 344, (d, s) -> dcsTrends(d),
                "The DCS's Trends page: chosen readings over time",
                List.of("Up to 8 readings a console, each on its own scale from its least to its most over the span; a row's colour and number are its line's. The right edge is now. The cursor follows the pointer.",
                        "The server keeps one point every 5 seconds of play time for the readings a console plots, for the last 2 hours, while the world runs; it is not saved: after a restart the plot starts empty. A reading with no signal leaves a gap."));
    }

    static BufferedImage page(int w, int h, Skin skin, java.util.function.BiConsumer<GuiPrototypes.Door, Skin> body) {
        return GuiPrototypes.render(new GuiPrototypes.Prototype("x", w, h, body), skin, false);
    }

    // ---- The program's parts ----

    /** {@code PICK}: a template's reading or handle the player has still to choose. */
    enum Kind { TAG, ENTRY, BLOCK, HANDLE, ALARM, PICK }

    enum Signal { NUMBER, ON, OFF }

    enum Layout { WIDE, COMPACT, TINY }

    /** A part on the glass, in design px: a tag, an entry, a handle or an alarm is one box with one pin; a block has a header and a pin a line. */
    record Node(String id, Kind kind, String text, String caption, int x, int y, int w, List<String> ins, List<String> outs, String note) {
        static Node tag(String id, String text, String caption, int x, int y) {
            return new Node(id, Kind.TAG, text, caption, x, y, 58, List.of(), List.of(""), null);
        }

        static Node entry(String id, String text, String caption, int x, int y) {
            return new Node(id, Kind.ENTRY, text, caption, x, y, 58, List.of(), List.of(""), null);
        }

        static Node handle(String id, String text, String caption, int x, int y) {
            return new Node(id, Kind.HANDLE, text, caption, x, y, 62, List.of(""), List.of(), null);
        }

        static Node pick(String id, String text, String caption, int x, int y, boolean sink) {
            return new Node(id, Kind.PICK, text, caption, x, y, 86, sink ? List.of("") : List.of(), sink ? List.of() : List.of(""), null);
        }

        static Node alarm(String id, String text, int x, int y) {
            return new Node(id, Kind.ALARM, text, null, x, y, 92, List.of(""), List.of(), null);
        }

        static Node block(String id, String text, int x, int y, int w, List<String> ins, List<String> outs, String note) {
            return new Node(id, Kind.BLOCK, text, null, x, y, w, ins, outs, note);
        }

        int h() {
            return kind == Kind.BLOCK ? 13 + 12 * Math.max(ins.size(), outs.size()) + 3 : 14;
        }

        int pin(int i) {
            return kind == Kind.BLOCK ? y + 19 + 12 * i : y + 7;
        }

        /** This block under the name the player gave it. */
        Node named(String name) {
            return new Node(id, kind, text, name, x, y, w, ins, outs, note);
        }
    }

    /** A wire from an output to an input: straight where their pins are level, else across to {@code mid}, along it, and across. */
    record Wire(String from, int out, String to, int in, int mid, String value, Signal signal) {
    }

    record Program(List<Node> nodes, List<Wire> wires, List<int[]> dots, int width, int height) {
        Node node(String id) {
            return nodes.stream().filter(n -> n.id().equals(id)).findFirst().orElseThrow();
        }
    }

    static Wire wire(String from, int out, String to, int in, int mid, String value) {
        return new Wire(from, out, to, in, mid, value, Signal.NUMBER);
    }

    static Wire state(String from, String to, int in, int mid, boolean on, String value) {
        return new Wire(from, 0, to, in, mid, value, on ? Signal.ON : Signal.OFF);
    }

    /** Case 1 of the plan: the hot share from the mix temperature, the hot flow no more than the tank's level allows. */
    static Program mix() {
        var nodes = List.of(
                Node.tag("level", "L-0007", "Hot tank level", 30, 48),
                Node.entry("low", "20.0 %", "Low level", 30, 78),
                Node.tag("temp", "T-0012", "Mix temperature", 30, 136),
                Node.entry("set", "65.0 °C", "Set point", 30, 166),
                Node.entry("flow", "8.0 kg/s", "Total flow", 30, 224),
                Node.block("holdLevel", "Hold", 156, 36, 62, List.of("PV", "SP"), List.of("out"), "balance").named("Tank guard"),
                Node.block("holdTemp", "Hold", 156, 124, 62, List.of("PV", "SP"), List.of("out"), "search").named("T mix"),
                Node.block("limit", "Limit", 156, 212, 62, List.of("in"), List.of("out"), "2 to 12 kg/s"),
                Node.block("split", "Split", 290, 131, 62, List.of("share", "total"), List.of("a", "b"), null),
                Node.block("min", "Min", 440, 43, 50, List.of("a", "b"), List.of("out"), null),
                Node.handle("hot", "FV-0004", "Hot valve flow", 560, 55),
                Node.handle("cold", "FV-0005", "Cold valve flow", 560, 155));
        var wires = List.of(
                wire("level", 0, "holdLevel", 0, 0, "34.2 %"),
                wire("low", 0, "holdLevel", 1, 122, null),
                wire("temp", 0, "holdTemp", 0, 0, "64.6 °C"),
                wire("set", 0, "holdTemp", 1, 122, null),
                wire("flow", 0, "limit", 0, 0, null),
                wire("holdLevel", 0, "min", 0, 430, "6.50 kg/s"),
                wire("holdTemp", 0, "split", 0, 254, "0.643"),
                wire("limit", 0, "split", 1, 280, "8.0 kg/s"),
                wire("split", 0, "min", 1, 420, "5.14 kg/s"),
                wire("min", 0, "hot", 0, 0, "5.14 kg/s"),
                wire("split", 1, "cold", 0, 0, "2.86 kg/s"));
        return new Program(nodes, wires, List.of(), 652, 262);
    }

    /** Case 2 of the plan: the drop over the duty filter, a limit, a latch with a reset, the two pairs of shutoff valves. */
    static Program filter() {
        var nodes = List.of(
                Node.tag("in", "P-0021", "Inlet pressure", 30, 48),
                Node.tag("out", "P-0022", "Outlet pressure", 30, 78),
                Node.entry("limit", "0.50 bar", "Changeover at", 30, 118),
                Node.entry("reset", "Reset", "Push button", 30, 168),
                Node.block("sub", "Subtract", 156, 36, 62, List.of("a", "b"), List.of("out"), null),
                Node.block("cmp", "Compare", 274, 36, 62, List.of("in", "limit"), List.of("out"), "above"),
                Node.block("latch", "Latch", 392, 36, 62, List.of("set", "reset"), List.of("q"), null),
                Node.block("not", "Not", 496, 140, 44, List.of("in"), List.of("out"), null),
                Node.handle("sbIn", "XV-0031", "Standby inlet", 576, 48),
                Node.handle("sbOut", "XV-0032", "Standby outlet", 576, 78),
                Node.alarm("alarm", "Filter changed", 576, 108),
                Node.handle("dutyIn", "XV-0033", "Duty inlet", 576, 152),
                Node.handle("dutyOut", "XV-0034", "Duty outlet", 576, 182));
        var wires = List.of(
                wire("in", 0, "sub", 0, 0, "4.82 bar"),
                wire("out", 0, "sub", 1, 146, "4.31 bar"),
                wire("sub", 0, "cmp", 0, 0, "0.51 bar"),
                wire("limit", 0, "cmp", 1, 246, null),
                state("cmp", "latch", 0, 0, true, "on"),
                state("reset", "latch", 1, 366, false, null),
                state("latch", "sbIn", 0, 0, true, "on"),
                state("latch", "sbOut", 0, 476, true, null),
                state("latch", "alarm", 0, 476, true, null),
                state("latch", "not", 0, 476, true, null),
                state("not", "dutyIn", 0, 0, false, "off"),
                state("not", "dutyOut", 0, 558, false, null));
        return new Program(nodes, wires, List.of(new int[]{476, 55}, new int[]{476, 85}, new int[]{476, 115}, new int[]{558, 159}), 698, 210);
    }

    static Look look(Kind kind) {
        return switch (kind) {
            case TAG -> Look.TEAL;
            case ENTRY -> new Look(FlowsheetPainter.BODY, Palette.WARN, Palette.WARN);
            case HANDLE -> new Look(FlowsheetPainter.BODY, Palette.ACCENT, Palette.TEXT);
            case ALARM -> Look.RED;
            case PICK -> Look.YELLOW;
            case BLOCK -> new Look(FlowsheetPainter.BODY, Palette.LINE, Palette.TEXT);
        };
    }

    static int colour(Signal signal) {
        return switch (signal) {
            case NUMBER -> NUMBER;
            case ON -> Palette.TEAL;
            case OFF -> Palette.LINE;
        };
    }

    /** The program on the glass: wires first, then the parts over their ends, then the names and the last scan's values. */
    static void diagram(FlowsheetPainter p, Program g, String selected) {
        var c = p.canvas();
        for (var w : g.wires()) {
            var from = g.node(w.from());
            var to = g.node(w.to());
            int x0 = from.x() + from.w(), y0 = from.pin(w.out()), x1 = to.x(), y1 = to.pin(w.in());
            int[] points = y0 == y1 ? new int[]{x0, y0, x1, y1} : new int[]{x0, y0, w.mid(), y0, w.mid(), y1, x1, y1};
            p.wire(points, true, w.signal() != Signal.NUMBER, colour(w.signal()));
        }
        for (var dot : g.dots()) c.fill(p.x(dot[0]) - 1, p.y(dot[1]) - 1, p.x(dot[0]) + 2, p.y(dot[1]) + 2, Palette.TEAL);
        for (var n : g.nodes()) {
            var look = look(n.kind());
            int x0 = p.x(n.x()), y0 = p.y(n.y()), x1 = p.x(n.x() + n.w()), y1 = p.y(n.y() + n.h());
            if (n.id().equals(selected)) c.outline(x0 - 2, y0 - 2, x1 - x0 + 4, y1 - y0 + 4, Palette.TEXT);
            p.box(x0, y0, x1, y1, look);
            if (n.kind() != Kind.BLOCK) {
                p.label(n.text(), n.x() + n.w() / 2, n.y() + 7, .5f, look.text());
                if (n.caption() != null && p.labels()) p.label(n.caption(), n.x(), n.y() - 6, 0, Palette.MUTED);
                continue;
            }
            p.label(n.text(), n.x() + n.w() / 2, n.y() + 7, .5f, Palette.ACCENT);
            if (n.caption() != null && p.labels()) p.label(n.caption(), n.x(), n.y() - 6, 0, Palette.MUTED);
            for (int i = 0; i < n.ins().size(); i++) {
                p.square(n.x(), n.pin(i), 4, 0x8A9AA5);
                p.label(n.ins().get(i), n.x() + 5, n.pin(i), 0, Palette.TEXT);
            }
            for (int i = 0; i < n.outs().size(); i++) {
                p.square(n.x() + n.w(), n.pin(i), 4, 0x8A9AA5);
                p.label(n.outs().get(i), n.x() + n.w() - 5, n.pin(i), 1, Palette.TEXT);
            }
            if (n.note() != null && p.labels()) p.label(n.note(), n.x() + n.w() / 2, n.y() + n.h() + 6, .5f, Palette.MUTED);
        }
        if (!p.labels()) return;
        for (var w : g.wires()) {
            if (w.value() == null) continue;
            var from = g.node(w.from());
            // A block's value stands over its wire; a tag's under it, clear of the name over the tag.
            p.label(w.value(), from.x() + from.w() + 6, from.pin(w.out()) + (from.kind() == Kind.BLOCK ? -6 : 6), 0, w.signal() == Signal.NUMBER ? Palette.TEXT : colour(w.signal()));
        }
    }

    // ---- The frame, as the simulator's ----

    static void frame(GuiPrototypes.Door d, int tab, String name, String status, int tone, boolean narrow, boolean template) {
        frame(d, tab, name, status, tone, narrow, template, -1);
    }

    /** {@code key}: the key at the right that stands latched (the Templates page), or -1. */
    static void frame(GuiPrototypes.Door d, int tab, String name, String status, int tone, boolean narrow, boolean template, int key) {
        d.title("Controller");
        d.name(name, true);
        String[] tabs = {"Simple", "Program", "Alarms"};
        int tw = narrow ? 56 : 84;
        for (int i = 0; i < tabs.length; i++)
            d.skin.button(d.c, new Rect(10 + i * (tw + 4), 29, tw, 18), tabs[i], i == tab ? Skin.Press.CURRENT : i == 0 && !template ? Skin.Press.OFF : Skin.Press.REST, false);
        String[] keys = {"Templates", "Clear"};
        int kw = narrow ? 56 : 64, x = d.w - 10 - keys.length * kw - (keys.length - 1) * 4;
        for (int i = 0; i < keys.length; i++) d.skin.button(d.c, new Rect(x + i * (kw + 4), 29, kw, 18), keys[i], i == key ? Skin.Press.CURRENT : Skin.Press.REST, false);
        d.skin.status(d.c, new Rect(10, 59, d.w - 20, 9), d.m.cut(status, d.w - 24), tone);
    }

    /** A footer of plain push buttons, each as wide as its text asks; the display keys at the right when {@code units}. */
    static void plainFooter(GuiPrototypes.Door d, boolean units, String... texts) {
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - 35);
        int x = 10, y = d.h - 27;
        for (var text : texts) {
            int bw = Math.max(50, d.m.width(text) + 16);
            d.skin.button(d.c, new Rect(x, y, bw, 18), text, Skin.Press.REST, false);
            x += bw + 4;
        }
        if (!units) return;
        String[] keys = {"°C", "bar", "/s"};
        int kw = 40, strip = keys.length * kw + (keys.length - 1) * 6, kx = d.w - 10 - strip;
        d.skin.softKeys(d.c, new Rect(kx - 4, d.h - 31, strip + 8, 26));
        for (int i = 0; i < keys.length; i++) d.skin.softKey(d.c, new Rect(kx + i * (kw + 6), y, kw, 18), keys[i], false);
    }

    /** A table's column: its header, its width, and whether it holds numbers (right-aligned, lit). */
    record Col(String title, int width, boolean number) {
    }

    /** A table on the glass: a header, then banded rows; row {@code selected} ringed; a row's {@code tones} colour (0: the columns' own). */
    static void table(GuiPrototypes.Door d, Rect box, List<Col> cols, List<String[]> rows, int selected, int[] tones) {
        var c = d.c;
        int y = box.y() + 3, x = box.x() + 4;
        for (var col : cols) {
            c.text(col.title(), col.number() ? x + col.width() - 10 - d.m.width(col.title()) : x, y, Palette.MUTED);
            x += col.width();
        }
        c.hLine(box.x() + 2, box.right() - 3, y + 10, Palette.LINE);
        y += 14;
        for (int r = 0; r < rows.size() && y + 10 <= box.bottom(); r++, y += 12) {
            if (r % 2 == 1) c.fill(box.x() + 1, y - 2, box.right() - 1, y + 10, DialogColumns.BAND);
            if (r == selected) c.outline(box.x() + 1, y - 2, box.w() - 2, 12, Palette.ACCENT);
            x = box.x() + 4;
            for (int i = 0; i < cols.size(); i++) {
                var col = cols.get(i);
                String cell = d.m.cut(rows.get(r)[i], col.width() - 6);
                int colour = tones != null && tones[r] != 0 ? tones[r] : i == 0 ? Palette.TEXT : col.number() ? Palette.ACCENT : Palette.MUTED;
                c.text(cell, col.number() ? x + col.width() - 10 - d.m.width(cell) : x, y, colour);
                x += col.width();
            }
        }
    }

    /** The page line and its two keys under a table. */
    static void pages(GuiPrototypes.Door d, int y, String page) {
        d.skin.text(d.c, page, 12, y + 5, Palette.TEXT);
        d.skin.button(d.c, new Rect(d.w - 10 - 124, y, 60, 16), "Previous", Skin.Press.OFF, false);
        d.skin.button(d.c, new Rect(d.w - 10 - 60, y, 60, 16), "Next", Skin.Press.REST, false);
    }

    static void kindKeys(GuiPrototypes.Door d, int y) {
        String[] kinds = {"All", "P", "T", "F", "L", "N", "A", "W", "X"};
        for (int i = 0; i < kinds.length; i++) d.skin.button(d.c, new Rect(10 + i * 30, y, 28, 16), kinds[i], i == 0 ? Skin.Press.CURRENT : Skin.Press.REST, false);
    }


    // ---- The Templates page ----

    /** The ratio template before its picks: a wild flow times a ratio is another flow's set value. */
    static Program ratio() {
        var nodes = List.of(Node.pick("wild", "Pick a reading", "Wild flow", 30, 48, false), Node.entry("ratio", "0.050", "Ratio", 30, 78),
                Node.block("ratioBlock", "Ratio", 180, 36, 62, List.of("in", "ratio"), List.of("out"), null),
                Node.pick("out", "Pick a handle", "Controlled flow", 300, 48, true));
        var wires = List.of(wire("wild", 0, "ratioBlock", 0, 0, null), wire("ratio", 0, "ratioBlock", 1, 150, null), wire("ratioBlock", 0, "out", 0, 0, null));
        return new Program(nodes, wires, List.of(), 416, 110);
    }

    // ---- The Alarms tab ----

    static void alarms(GuiPrototypes.Door d) {
        frame(d, 2, "TIC-0003 Mix temperature", "1 alarm active, 1 returned and not acknowledged.", Palette.WARN, true, false);
        var box = d.well(new Rect(5, 71, d.w - 10, d.h - 38 - 71));
        var cols = List.of(new Col("Pr.", 26, false), new Col("Alarm", 170, false), new Col("From", 96, false), new Col("Now", 60, true), new Col("State", 90, false));
        var rows = List.of(new String[]{"1", "Hot tank low level", "Tank guard", "19.4 %", "ACTIVE"}, new String[]{"2", "Mix temperature low", "T mix", "64.6 °C", "RETURNED"},
                new String[]{"3", "Hot supply: no signal", "T-0013", "-", "ACKNOWLEDGED"});
        table(d, box, cols, rows, 0, new int[]{Palette.RED, Palette.WARN, 0});
        plainFooter(d, true, "Close", "Acknowledge", "Acknowledge all");
    }

    // ---- Equipment with its own controller ----

    static void builtIn(GuiPrototypes.Door d, boolean motor) {
        d.title(motor ? "Motor" : "Control valve");
        d.name(motor ? "M-0003" : "FV-0004", true);
        d.tabs(1, "Overview", "Control", "Program");
        if (motor) d.status("NO DATA LINK to P-101: lay a data cable. Last speed held.", Palette.WARN);
        else d.status("Level valve. Controlling. Law: balance.", Palette.ACCENT);
        int top = 72, half = (d.w - 28) / 2;
        var left = new ArrayList<Column.Row>();
        left.add(new Column.Group("Mode", "Hand: the value set on the Overview holds. Auto: this controller holds it.", List.of(
                new Column.Selector("Mode", new Column.Button("hand", "Hand", true, null, false), new Column.Button("auto", "Auto", true, null, true)))));
        left.add(new Column.Group("Measure", "The reading this loop holds", List.of(new Column.Buttons(List.of(
                new Column.Button("measure", motor ? "P-101 discharge pressure" : "L-0007 Hot tank level", true, null))))));
        left.add(new Column.Group("Target", "The value the reading is held at", List.of(new Column.Field("target", "Hold at", motor ? "bar" : "%", null))));
        var right = new ArrayList<Column.Row>();
        right.add(new Column.Group("Acts on", "This equipment's own set value, and its range", List.of(new Column.Buttons(List.of(
                new Column.Button("output", motor ? "This motor's speed" : "This valve's flow", true, null))),
                new Column.Field("low", "Low", motor ? "rpm" : "kg/s", null), new Column.Field("high", "High", motor ? "rpm" : "kg/s", null))));
        right.add(new Column.Group("Readings", "The last scan", motor
                ? List.of(SimulatorPrototypes.meter("Reads", "-", "bar"), SimulatorPrototypes.meter("Output", "1480", "rpm"))
                : List.of(SimulatorPrototypes.meter("Reads", "49.6", "%"), SimulatorPrototypes.meter("Output", "3.42", "kg/s"))));
        d.column(left, 10, top, half, Map.of("target", motor ? "8.50" : "50.0"));
        d.column(right, 18 + half, top, half, motor ? Map.of("low", "890", "high", "2950") : Map.of("low", "0.00", "high", "12.00"));
        d.footer(2, "Close", "Apply", "°C", "bar", "/s");
    }

    // ---- The DCS ----

    static void dcsFrame(GuiPrototypes.Door d, int tab, String status, int tone, boolean narrow) {
        d.title("DCS");
        d.name("Control room 1", true);
        String[] tabs = {"Loops", "Tags", "Handles", "Alarms", "Equipment", "Power"};
        int tw = narrow ? 62 : 84;
        for (int i = 0; i < tabs.length; i++) d.skin.button(d.c, new Rect(10 + i * (tw + 4), 29, tw, 18), tabs[i], i == tab ? Skin.Press.CURRENT : Skin.Press.REST, false);
        d.skin.status(d.c, new Rect(10, 59, d.w - 20, 9), d.m.cut(status, d.w - 24), tone);
    }

    /** A controller as the DCS shows it: mode 0 Hand, 1 Auto, -1 a program with a push button and no single loop. */
    record Face(String tag, String name, String reads, String value, String unit, String entry, String target, String output, String outputUnit, int mode, String push, String status, int tone) {
    }

    static void dcsLoops(GuiPrototypes.Door d) {
        dcsFrame(d, 0, "8 controllers on this data network. 1 alarm active. LIC-0020 has no data link to its reading.", Palette.WARN, false);
        var faces = List.of(
                new Face("TIC-0003", "Mix temperature", "Reads", "64.6", "°C", "Hold at", "65.0", "0.643", "", 1, null, "CONTROLLING", Palette.ACCENT),
                new Face("LIC-0002", "Hot tank level", "Reads", "49.6", "%", "Hold at", "50.0", "3.42", "kg/s", 1, null, "CONTROLLING", Palette.ACCENT),
                new Face("XC-0005", "Filter changeover", "Drop", "0.51", "bar", "Limit", "0.50", null, "", -1, "Reset", "LATCHED: STANDBY IN LINE", Palette.WARN),
                new Face("FIC-0011", "Crude charge", "Reads", "50.1", "kg/s", "Hold at", "50.0", "50.0", "kg/s", 1, null, "CONTROLLING", Palette.ACCENT),
                new Face("PIC-0007", "Drum pressure", "Reads", "2.52", "bar", "Hold at", "2.40", "0.00", "kg/s", 1, null, "LIMITED LOW", Palette.WARN),
                new Face("M-0003", "P-101 drive", "Reads", "8.48", "bar", "Hold at", "8.50", "1480", "rpm", 1, null, "CONTROLLING", Palette.ACCENT),
                new Face("TIC-0015", "Heater outlet", "Reads", "362.0", "°C", "Hold at", "365.0", "71.0", "%", 0, null, "HAND", Palette.MUTED),
                new Face("LIC-0020", "Reflux drum", "Reads", "-", "%", "Hold at", "45.0", "-", "kg/s", 1, null, "NO DATA LINK", Palette.RED));
        int columns = 4, gap = 6, fw = (d.w - 20 - (columns - 1) * gap) / columns, y = 72, tallest = 0;
        for (int i = 0; i < faces.size(); i++) {
            var f = faces.get(i);
            if (i > 0 && i % columns == 0) {
                y += tallest + gap;
                tallest = 0;
            }
            var rows = new ArrayList<Column.Row>();
            rows.add(new Column.Line(f.name(), Palette.TEXT));
            rows.add(new Column.Field("target", f.entry(), f.unit(), null));
            rows.add(f.mode() < 0
                    ? new Column.Buttons(List.of(new Column.Button("push", f.push(), true, null), new Column.Button("open", "Open", true, null)))
                    : new Column.Buttons(List.of(SimulatorPrototypes.key("hand", "Hand", f.mode() == 0), SimulatorPrototypes.key("auto", "Auto", f.mode() == 1), new Column.Button("open", "Open", true, null))));
            rows.add(SimulatorPrototypes.meter(f.reads(), f.value(), f.unit()));
            if (f.output() != null) rows.add(SimulatorPrototypes.meter("Output", f.output(), f.outputUnit()));
            rows.add(new Column.Line(f.status(), f.tone()));
            var column = d.column(List.of(new Column.Group(f.tag(), null, rows)), 10 + (i % columns) * (fw + gap), y, fw, Map.of("target", f.target()));
            tallest = Math.max(tallest, column.bounds().h());
        }
        plainFooter(d, true, "Close");
    }

    static void dcsTags(GuiPrototypes.Door d) {
        dcsFrame(d, 1, "96 tags on this data network. 1 without a signal.", Palette.WARN, true);
        int bottom = d.h - 38;
        kindKeys(d, 72);
        d.skin.field(d.c, new Rect(d.w - 10 - 170, 72, 170, 16), "", "Find an ID or a name", false);
        var box = d.well(new Rect(5, 91, d.w - 10, bottom - 91 - 22));
        var cols = List.of(new Col("ID", 54, false), new Col("Name", 150, false), new Col("Now", 78, true), new Col("Quality", 70, false), new Col("On", 90, false), new Col("Read by", 150, false));
        var rows = List.of(new String[]{"A-0002", "Water in crude", "0.42 %", "GOOD", "V-103", ""}, new String[]{"F-0031", "Hot valve flow", "5.14 kg/s", "GOOD", "FV-0004", ""},
                new String[]{"F-0032", "Cold valve flow", "2.86 kg/s", "GOOD", "FV-0005", ""}, new String[]{"L-0007", "Hot tank level", "34.2 %", "GOOD", "V-101", "LIC-0002, TIC-0003"},
                new String[]{"L-0008", "Cold tank level", "61.0 %", "GOOD", "V-102", ""}, new String[]{"N-0003", "P-101 speed", "1480 rpm", "GOOD", "M-0003", ""},
                new String[]{"P-0021", "Filter inlet", "4.82 bar", "GOOD", "pipe", "XC-0005"}, new String[]{"P-0022", "Filter outlet", "4.31 bar", "GOOD", "pipe", "XC-0005"},
                new String[]{"T-0012", "Mix temperature", "64.6 °C", "GOOD", "pipe", "TIC-0003"}, new String[]{"T-0013", "Hot supply", "90.1 °C", "GOOD", "pipe", ""},
                new String[]{"T-0019", "Stripper feed", "-", "NO SIGNAL", "pipe", "TIC-0015"}, new String[]{"W-0003", "P-101 power", "37.2 kW", "GOOD", "M-0003", ""});
        table(d, box, cols, rows, -1, new int[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, Palette.RED, 0});
        pages(d, bottom - 19, "1 / 8");
        plainFooter(d, true, "Close");
    }

    // ---- The DCS's Trends page (owner decision D9): a design sheet, nothing of it built ----

    /** A reading on the plot: its place in the legend is its number; {@code shape} its value over the span, 0 the oldest point, 1 now. */
    record Pen(String id, String name, String unit, String on, int colour, double least, double most, java.util.function.DoubleUnaryOperator shape) {
    }

    static String number(double v) {
        return String.format(java.util.Locale.ROOT, Math.abs(v) >= 100 ? "%.0f" : Math.abs(v) >= 10 ? "%.1f" : "%.2f", v);
    }

    // ---- The DCS's Flowsheet page (owner, 2026-12-02: "something like the simulator flowsheet and you can click each
    // equipment/instrument to view/change its parameters"; "things should be consolidated into the main flowsheet page
    // whenever possible"). A design sheet: the simulator's own layout and painter draw a plant, here the bundled crude unit
    // example standing in for the equipment a console's data cables reach. The panel beside the sheet takes the place of the
    // Loops, Alarms and Equipment pages; Tags and Trends stay as the full table and the full plot. ----

    static final com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts SHEET_TEXTS = (key, a) -> HeatDiagramRender.tr("gui.icheme." + key, a).replace("%%", "%");

    static com.wormzjl.icheme.science.flowsheet.Flowsheet plant() {
        var example = com.wormzjl.icheme.client.gui.flowsheet.FlowsheetExamples.read(ClassLoader::getSystemResourceAsStream).stream()
                .filter(e -> e.stem().equals("crude_unit")).findFirst().orElseThrow();
        if (example.sheet() == null) throw new IllegalStateException("crude_unit does not read: " + example.refused());
        return example.sheet();
    }

    /** Sheet 16 alone with {@code -Donly=flowsheet}. */
    static void flowsheetSheets(Path out) throws Exception {
        SimulatorPrototypes.both(out, "16-dcs-flowsheet", W, H, (d, s) -> dcsFlowsheet(d, null),
                "The DCS's Flowsheet page, nothing picked: the plant with what it reads now, the alarms and the controllers beside it",
                List.of("The plant is drawn as the simulator draws a sheet, from what is built: one symbol for each equipment, a line for each pipe run between them. An instrument is a round bubble beside what it reads, a controller a square one, its dashed signal lines from its reading to the valve, machine or heater it moves.",
                        "This page is the console: with nothing picked the panel lists the active alarms and the controllers (a press on a line picks it on the sheet). The find entry picks by ID or name. Only the full table of readings (Tags) and the full plot (Trends) stay pages of their own."));
        SimulatorPrototypes.both(out, "16-dcs-flowsheet-pump", W, H, (d, s) -> dcsFlowsheet(d, "P-101"),
                "A press on an equipment: its readings and set values (here the crude feed pump)",
                List.of("What it reads, the values a player may set, and who holds them. A change here is queued to the equipment, as a change made standing at it is. Open page shows the equipment's own screen (a column's operation page, a converter's page), with a key back to the console.",
                        "Only equipment the console's data cables reach is drawn and can be changed. A set value a controller holds says so and is changed on the controller, one press away."));
        SimulatorPrototypes.both(out, "16-dcs-flowsheet-loop", W, H, (d, s) -> dcsFlowsheet(d, "LIC-0107"),
                "A press on a controller: its faceplate (here the column's level controller)",
                List.of("The faceplate of the Loops page, in the panel: what it reads, the value it holds, Hand or Auto, what it writes, its status. Open shows the controller's own pages, its form and its program."));
        SimulatorPrototypes.both(out, "16-dcs-flowsheet-reading", W, H, (d, s) -> dcsFlowsheet(d, "LT-0107"),
                "A press on an instrument: its reading, who reads it and its trend (here the level in alarm)",
                List.of("The reading with its quality, where it sits and the controllers that read it. Record keeps its history on the console (up to 8 readings, 2 hours of play, not saved); the panel draws the last 30 minutes, and the Trends page plots the recorded readings together."));
        SimulatorPrototypes.both(out, "16-dcs-flowsheet-464x254", 464, 254, (d, s) -> dcsFlowsheet(d, "small"),
                "The same page at 464 by 254: one part of the plant at reading size",
                List.of("A small window shows the sheet at reading size where the player left it, and the panel only while something is picked. A drag moves the sheet, the wheel or the keys zoom, and Fit shows the whole plant."));
    }

    /**
     * A bubble at design ({@code x}, {@code y}): an instrument's (round, a leader to the point it reads, {@code ax}, {@code ay})
     * or a controller's (square); its two label lines start or end at {@code lx} ({@code anchor} 0 left, 1 right);
     * {@code tone} 0 good, 2 alarm.
     */
    record Bubble(String letters, String number, String value, int x, int y, int ax, int ay, int tone, boolean controller, int lx, float anchor) {
    }

    /** {@code picked}: null (nothing), an equipment's tag, a controller's or an instrument's ID; "small" for the small window with nothing picked. */
    static void dcsFlowsheet(GuiPrototypes.Door d, String picked) {
        boolean small = d.w < 600;
        if ("small".equals(picked)) picked = null;
        boolean pump = "P-101".equals(picked), face = "LIC-0107".equals(picked), reading = "LT-0107".equals(picked);
        d.title("DCS");
        d.name("Control room 1", true);
        String[] tabs = {"Flowsheet", "Tags", "Trends"};
        int tw = Math.min(110, (d.w - 20 - 4 * (tabs.length - 1)) / tabs.length);
        for (int i = 0; i < tabs.length; i++) d.skin.button(d.c, new Rect(10 + i * (tw + 4), 29, tw, 18), tabs[i], i == 0 ? Skin.Press.CURRENT : Skin.Press.REST, false);
        String status = pump ? "P-101 Crude feed pump. Running. Its set flow is held by FIC-0101."
                : face ? "LIC-0107 holds the column's bottom level through the residue valve. Controlling."
                : reading ? "LT-0107 Column bottom level. High alarm: 81.0 %, above 80.0 %."
                : "7 equipment, 4 instruments and 3 controllers on this data network. 1 alarm active: LT-0107 high.";
        d.skin.status(d.c, new Rect(10, 59, d.w - 20, 9), d.m.cut(status, d.w - 24), pump || face ? Palette.ACCENT : Palette.WARN);
        var c = d.c;
        int top = 72, bottom = d.h - 38;
        var box = new Rect(10, top, d.w - 20, bottom - top);
        var glass = d.skin.well(c, box);
        boolean panel = !small || picked != null;
        var sheet = plant();
        var layout = com.wormzjl.icheme.client.gui.flowsheet.SheetLayout.of(sheet, d.m);
        var state = new com.wormzjl.icheme.client.gui.flowsheet.SheetState(sheet, null, null, 0, null);
        var view = new com.wormzjl.icheme.client.gui.flowsheet.SheetView();
        var area = panel ? new Rect(glass.x(), glass.y(), glass.w() - PANEL, glass.h()) : glass;
        view.layout(area);
        var bounds = layout.bounds();
        // Room for the bubbles that stand outside the units' own bounds.
        if (small) view.fit(new Rect(26, -16, 330, 126));
        else view.fit(new Rect(bounds.x(), bounds.y() - 4, bounds.w(), bounds.h() + 34));
        c.clip(glass);
        var selected = pump ? new com.wormzjl.icheme.client.gui.flowsheet.SheetGestures.Selection(true, picked) : null;
        com.wormzjl.icheme.client.gui.flowsheet.SheetPainter.draw(c, layout, state, view, selected, null, SHEET_TEXTS);
        var p = new FlowsheetPainter(c, (int) Math.round(view.canvasX(0)), (int) Math.round(view.canvasY(0)), view.zoom(), 1);
        var good = new Look(FlowsheetPainter.BODY, Palette.MUTED, Palette.TEXT);
        var alarm = new Look(Palette.RED_FILL, Palette.RED, 0xFFFFB4B0);
        var loop = new Look(Palette.TEAL_FILL, Palette.TEAL, Palette.ACCENT);
        // The three loops' signal lines (dashed) and the level valve on the residue line, under the bubbles.
        int signal = 0xFF5F8F88;
        p.wire(new int[]{150, 39, 150, 30, 117, 30}, false, true, signal);
        p.wire(new int[]{104, 39, 104, 64, 91, 64}, true, true, signal);
        p.wire(new int[]{305, 355, 305, 383}, false, true, signal);
        p.wire(new int[]{292, 392, 259, 392, 259, 379}, true, true, signal);
        p.wire(new int[]{492, 385, 492, 399}, false, true, signal);
        p.wire(new int[]{479, 408, 126, 408, 126, 372, 131, 372}, true, true, signal);
        p.valveDown(p.x(146), p.y(372), loop);
        var bubbles = List.of(
                new Bubble("FT", "0101", "42.0 kg/s", 150, 48, 150, 73, 0, false, 162, 0f),
                new Bubble("FIC", "0101", "Auto 42.0", 104, 30, 0, 0, 0, true, 89, 1f),
                new Bubble("PT", "0103", "1.52 bar", 470, -2, 470, 20, 0, false, 482, 0f),
                new Bubble("TT", "0102", "352 °C", 305, 346, 305, 332, 0, false, 317, 0f),
                new Bubble("TIC", "0102", "Auto 355", 305, 392, 0, 0, 0, true, 320, 0f),
                new Bubble("LT", "0107", "81.0 % HIGH", 492, 376, 470, 362, 2, false, 504, 0f),
                new Bubble("LIC", "0107", "Auto 60.0", 492, 408, 0, 0, 0, true, 507, 0f));
        boolean numbers = view.zoom() >= .8;
        for (var b : bubbles) {
            var look = b.controller() ? loop : b.tone() == 2 ? alarm : good;
            int cx = p.x(b.x()), cy = p.y(b.y()), r = Math.max(5, p.px(9));
            if (!b.controller()) p.line(p.x(b.ax()), p.y(b.ay()), cx, cy, look.stroke());
            if (b.controller()) p.box(cx - r - 2, cy - r, cx + r + 3, cy + r + 1, look);
            else p.circle(cx, cy, r, look);
            // The picked bubble's ring, as the sheet rings a picked unit.
            if ((b.letters() + "-" + b.number()).equals(picked)) c.outline(cx - r - 5, cy - r - 3, 2 * r + 11, 2 * r + 7, Palette.TEXT);
            if (p.labels()) p.label(b.letters(), b.x(), b.y(), .5f, look.text());
            if (numbers) p.label(b.letters() + "-" + b.number(), b.lx(), b.y() - 5, b.anchor(), Palette.MUTED);
            p.label(b.value(), b.lx(), b.y() + (numbers ? 5 : 0), b.anchor(), b.tone() == 2 ? 0xFFFF8A80 : Palette.ACCENT);
        }
        // The equipment's own state beside its tag, as the plant gives it.
        if (numbers) {
            p.label("Running", 75, 102, .5f, Palette.TEAL);
            p.label("Running", 124, 243, 1f, Palette.TEAL);
            p.label("Firing 62 %", 259, 272, .5f, Palette.YELLOW);
            p.label("Firing 48 %", 139, 112, .5f, Palette.YELLOW);
        }
        c.unclip();
        // The simulator's zoom keys in their tray on the glass (out, in, fit), and the find entry at the sheet's right end.
        d.skin.softKeys(c, com.wormzjl.icheme.client.gui.flowsheet.SimulatorFrame.zoomTray(glass));
        String[] zoom = {"-", "+", "Fit"};
        var zoomKeys = com.wormzjl.icheme.client.gui.flowsheet.SimulatorFrame.zoomKeys(glass);
        for (int i = 0; i < zoom.length; i++) d.skin.softKey(c, zoomKeys.get(i), zoom[i], false);
        if (!small) d.skin.field(c, new Rect(area.right() - 150, glass.y() + 5, 144, 15), "", "Find an ID or a name", false);
        if (panel) {
            com.wormzjl.icheme.client.gui.flowsheet.SimulatorPage.panel(c, d.skin, glass);
            var r = com.wormzjl.icheme.client.gui.flowsheet.SimulatorFrame.panel(glass);
            var rows = new ArrayList<Column.Row>();
            Map<String, String> values = Map.of();
            if (pump) {
                rows.add(new Column.Line("P-101 Crude feed pump", Palette.TEXT));
                rows.add(new Column.Group("Readings", "What this equipment's own channels and the instruments on it read now", List.of(
                        SimulatorPrototypes.meter("Flow rate", "42.0", "kg/s"), SimulatorPrototypes.meter("Suction", "1.20", "bar"),
                        SimulatorPrototypes.meter("Discharge", "9.60", "bar"), SimulatorPrototypes.meter("Power", "52.0", "kW"))));
                rows.add(new Column.Group("Set values", "What a player may set on this equipment. A value a controller holds is changed on the controller.", List.of(
                        new Column.Selector("Run", new Column.Button("off", "Off", true, null, false), new Column.Button("on", "On", true, null, true)),
                        new Column.Field("flow", "Set flow", "m³/s", null),
                        new Column.Line("Held by FIC-0101", Palette.MUTED))));
                rows.add(new Column.Buttons(List.of(new Column.Button("page", "Open page", true, null), new Column.Button("loop", "FIC-0101", true, null))));
                values = Map.of("flow", "0.0500");
            } else if (face) {
                rows.add(new Column.Line("LIC-0107 Bottom level", Palette.TEXT));
                rows.add(new Column.Group("Loop", "This controller's reading, the value it holds it at, and its switch", List.of(
                        new Column.Line("LT-0107 Column bottom level", Palette.MUTED),
                        new Column.Field("target", "Hold at", "%", null),
                        new Column.Selector("Mode", new Column.Button("hand", "Hand", true, null, false), new Column.Button("auto", "Auto", true, null, true)))));
                rows.add(new Column.Group("Now", "The last scan", List.of(
                        SimulatorPrototypes.meter("Reads", "81.0", "%"), SimulatorPrototypes.meter("Output", "3.40", "kg/s"),
                        new Column.Line("CONTROLLING", Palette.ACCENT))));
                rows.add(new Column.Buttons(List.of(new Column.Button("open", "Open", true, null), new Column.Button("valve", "LV-0107", true, null))));
                values = Map.of("target", "60.0");
            } else if (reading) {
                rows.add(new Column.Line("LT-0107 Column bottom level", Palette.TEXT));
                rows.add(new Column.Group("Reading", "What this instrument reads now", List.of(
                        SimulatorPrototypes.meter("Now", "81.0", "%"),
                        new Column.Line("Quality: good", Palette.MUTED),
                        new Column.Line("High alarm above 80.0 %", Palette.WARN),
                        new Column.Line("On T-101, read by LIC-0107", Palette.MUTED))));
                rows.add(new Column.Group("Trend", "The last 30 minutes of play time, while this console records the reading", List.of(new Column.Gap(64))));
                rows.add(new Column.Buttons(List.of(new Column.Button("record", "Recording", true, null), new Column.Button("loop", "LIC-0107", true, null))));
            } else {
                rows.add(new Column.Group("Alarms", "The active alarms of this data network. A press picks the instrument on the sheet.", List.of(
                        new Column.Line("LT-0107 Column bottom", 0xFFFF8A80),
                        new Column.Line("level high: 81.0 %", Palette.MUTED))));
                rows.add(new Column.Group("Controllers", "Every controller this console reaches. A press shows its faceplate.", List.of(
                        new Column.Line("FIC-0101  Auto  42.0 kg/s", Palette.TEXT),
                        new Column.Line("TIC-0102  Auto  355 °C", Palette.TEXT),
                        new Column.Line("LIC-0107  Auto  60.0 %", Palette.TEXT))));
                rows.add(new Column.Group("Recorded", "The readings this console keeps a trend of", List.of(
                        new Column.Line("LT-0107, TT-0102, FT-0101", Palette.MUTED))));
            }
            d.column(rows, r.x() + 7, r.y() + 6, r.w() - 16, values);
            if (reading) {
                // The trend's own small glass: the level rising to its alarm over the last 30 minutes, the alarm limit dashed.
                var plot = d.skin.well(c, new Rect(r.x() + 12, r.y() + 118, r.w() - 26, 56));
                int n = plot.w() - 2;
                c.batch(() -> {
                    for (int x = 0; x < plot.w(); x += 4) c.fill(plot.x() + x, plot.y() + 12, plot.x() + x + 2, plot.y() + 13, Palette.RED);
                    int last = -1;
                    for (int i = 0; i < n; i++) {
                        double t = i / (double) (n - 1), level = 58 + 23 / (1 + Math.exp(-9 * (t - .6))) + 1.2 * Math.sin(i * .45);
                        int y = plot.bottom() - 3 - (int) Math.round((level - 50) / 36 * (plot.h() - 8));
                        if (last >= 0) c.vLine(plot.x() + 1 + i, Math.min(last, y) - 1, Math.max(last, y) + 1, Palette.TEAL);
                        c.fill(plot.x() + 1 + i, y, plot.x() + 2 + i, y + 1, Palette.TEAL);
                        last = y;
                    }
                });
            }
        }
        if (small) plainFooter(d, false, "Close");
        else plainFooter(d, true, pump || face ? new String[]{"Close", "Apply"} : new String[]{"Close"});
    }

    static void dcsTrends(GuiPrototypes.Door d) {
        d.title("DCS");
        d.name("Control room 1", true);
        String[] tabs = {"Loops", "Tags", "Handles", "Alarms", "Trends", "Equipment", "Power"};
        int tw = (d.w - 20 - 4 * (tabs.length - 1)) / tabs.length;
        for (int i = 0; i < tabs.length; i++) d.skin.button(d.c, new Rect(10 + i * (tw + 4), 29, tw, 18), tabs[i], i == 4 ? Skin.Press.CURRENT : Skin.Press.REST, false);
        d.skin.status(d.c, new Rect(10, 59, d.w - 20, 9), "4 readings on the plot. The last 30 minutes of play time, one point every 5 seconds.", Palette.ACCENT);
        var c = d.c;
        int bottom = d.h - 38;
        String[] spans = {"5 minutes", "30 minutes", "2 hours"};
        int x = 10;
        for (int i = 0; i < spans.length; i++) {
            int bw = d.m.width(spans[i]) + 14;
            d.skin.button(c, new Rect(x, 72, bw, 16), spans[i], i == 1 ? Skin.Press.CURRENT : Skin.Press.REST, false);
            x += bw + 4;
        }
        String[] keys = {"Add a reading", "Remove"};
        x = d.w - 10;
        for (int i = keys.length - 1; i >= 0; i--) {
            int bw = d.m.width(keys[i]) + 14;
            x -= bw;
            d.skin.button(c, new Rect(x, 72, bw, 16), keys[i], Skin.Press.REST, false);
            x -= 4;
        }
        var pens = List.of(
                new Pen("T-0012", "Mix temperature", "°C", "pipe", Palette.TEAL, 58.0, 68.0, t -> t < .4 ? 58.4 : 64.6 - 6.2 * Math.exp(-(t - .4) * 14) * Math.cos((t - .4) * 30)),
                new Pen("F-0031", "Hot valve flow", "kg/s", "FV-0004", Palette.YELLOW, 3.5, 5.5, t -> t < .4 ? 3.80 : 5.14 - 1.34 * Math.exp(-(t - .4) * 22)),
                new Pen("L-0007", "Hot tank level", "%", "V-101", 0xFF5AA9E6, 30.0, 55.0, t -> t < .4 ? 52.0 - 8 * t : 48.8 - 24.3 * (t - .4)),
                new Pen("P-0021", "Filter inlet", "bar", "pipe", 0xFFC792EA, 4.6, 5.0, t -> 4.74 + .08 * t + .015 * Math.sin(t * 40)));
        int legend = 14 + 12 * pens.size() + 18;
        var plot = d.well(new Rect(5, 91, d.w - 10, bottom - 91 - legend - 4));
        int y0 = plot.y() + 4, y1 = plot.bottom() - 13, x0 = plot.x() + 2, x1 = plot.right() - 3;
        // The grid: four levels, a line every 10 minutes with its time under it; the plot's right edge is now.
        for (int i = 0; i <= 4; i++) c.hLine(x0, x1, y0 + (y1 - y0) * i / 4, i == 4 ? Palette.LINE : 0xFF2C3A43);
        String[] times = {"30 minutes ago", "20", "10", "now"};
        for (int i = 0; i < times.length; i++) {
            int gx = x0 + (x1 - x0) * i / (times.length - 1);
            c.vLine(gx, y0 - 1, y1 + 1, 0xFF2C3A43);
            c.text(times[i], i == 0 ? gx + 2 : i == times.length - 1 ? gx - d.m.width(times[i]) - 1 : gx - d.m.width(times[i]) / 2, y1 + 3, Palette.MUTED);
        }
        // Each reading on its own scale, least to most over the span; its number stands at its oldest point.
        double cursor = .6;
        var at = new String[pens.size()];
        for (int p = 0; p < pens.size(); p++) {
            var pen = pens.get(p);
            int last = Integer.MIN_VALUE;
            for (int px = x0; px <= x1; px++) {
                double t = (px - x0) / (double) (x1 - x0), v = pen.shape().applyAsDouble(t);
                int py = (int) Math.round(y1 - (v - pen.least()) / (pen.most() - pen.least()) * (y1 - y0));
                c.fill(px, Math.min(py, last == Integer.MIN_VALUE ? py : last), px + 1, Math.max(py, last == Integer.MIN_VALUE ? py : last) + 1, pen.colour());
                if (px == x0) c.text(String.valueOf(p + 1), px + 2, py - 9, pen.colour());
                last = py;
            }
            at[p] = number(pen.shape().applyAsDouble(cursor));
        }
        // The cursor follows the pointer: its time at its top, each reading's value there in the table.
        int cx = x0 + (int) Math.round((x1 - x0) * cursor);
        c.vLine(cx, y0 - 1, y1 + 1, Palette.TEXT);
        c.text("12 minutes ago", cx + 3, y0, Palette.TEXT);
        var table = d.well(new Rect(5, bottom - legend, d.w - 10, legend));
        var cols = List.of(new Col("", 14, false), new Col("ID", 50, false), new Col("Name", 150, false), new Col("Now", 78, true), new Col("At the cursor", 92, true),
                new Col("Least", 70, true), new Col("Most", 70, true), new Col("On", 70, false));
        var rows = new ArrayList<String[]>();
        var tones = new int[pens.size()];
        for (int p = 0; p < pens.size(); p++) {
            var pen = pens.get(p);
            rows.add(new String[]{String.valueOf(p + 1), pen.id(), pen.name(), number(pen.shape().applyAsDouble(1)) + " " + pen.unit(), at[p] + " " + pen.unit(),
                    number(pen.least()), number(pen.most()), pen.on()});
            tones[p] = pen.colour();
        }
        table(d, table, cols, rows, -1, tones);
        plainFooter(d, true, "Close");
    }

    // ---- A composition sensor's page: the Analyser tab of its host's screen. A design sheet, nothing of it built ----

    static Column.Row keys(String... texts) {
        var keys = new ArrayList<Column.Button>();
        for (var text : texts) {
            boolean on = text.startsWith("*");
            keys.add(SimulatorPrototypes.key(text, on ? text.substring(1) : text, on));
        }
        return new Column.Buttons(keys);
    }

    static Column.Group channel(int n, String reads, String value) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Line(reads, value == null ? Palette.MUTED : Palette.TEXT));
        if (value != null) rows.add(SimulatorPrototypes.meter("Reads", value, "%"));
        rows.add(new Column.Buttons(List.of(new Column.Button("use" + n, "Use selected", true, null), new Column.Button("clear" + n, "Clear", value != null, null))));
        return new Column.Group("Channel " + n, "What this channel reads: one number from 0 to 100 %", rows);
    }

    static void analyser(GuiPrototypes.Door d) {
        d.title("Drum");
        d.name("V-103", true);
        d.tabs(2, "Overview", "Composition", "Analyser");
        d.status("AT-0003 on the sample tap. 3 of 4 channels set.", Palette.ACCENT);
        int top = 72, left = 190;
        d.column(List.of(channel(1, "Toluene in the oil, by volume", "12.4"), channel(2, "Water cut, by volume", "0.42")), 10, top, left, Map.of());
        var glass = d.well(new Rect(left + 18, top, d.w - left - 28, d.h - 38 - top));
        var cols = List.of(new Col("Compound", 84, false), new Col("Oil", 48, true), new Col("Water", 48, true), new Col("Gas", 48, true));
        var table = List.of(new String[]{"n-hexane", "48.1", "0.0", "61.0"}, new String[]{"toluene", "12.4", "0.0", "4.2"}, new String[]{"n-decane", "39.1", "0.0", "0.9"},
                new String[]{"water", "0.4", "100.0", "33.9"}, new String[]{"Share of all", "71.3", "0.3", "28.4"}, new String[]{"Water cut", "", "0.42", ""});
        table(d, glass, cols, table, -1, null);
        // The cell pressed last: toluene in the oil. "Use selected" on a channel takes it, with the basis of the display keys.
        d.c.outline(glass.x() + 4 + 84 - 2, glass.y() + 3 + 14 + 12 - 2, 48, 12, Palette.ACCENT);
        d.c.text("Volume %, at the tap's conditions", glass.x() + 4, glass.bottom() - 11, Palette.MUTED);
        d.footer(2, "Close", "Apply", "Mole", "Mass", "Volume");
    }

    /** Sheet 14 alone with {@code -Donly=analyser}. */
    static void analyserSheet(Path out) throws Exception {
        SimulatorPrototypes.both(out, "14-analyser", 464, 254, (d, s) -> analyser(d),
                "A composition sensor's page: the Analyser tab on the screen of the drum or pipe it stands on",
                List.of("A channel is one number: a compound's share in a phase, a phase's share of all the contents, or the water cut of the liquids, by mole, mass or volume. Up to four channels a sensor; each is a reading for a control loop, an alarm or a trend.",
                        "The glass shows what the sensor sees now, by phase, in the basis of the display keys. Press a cell, then Use selected on a channel: the channel reads that cell, in that basis. The door scrolls to channels 3 and 4. Apply sends all four at once."));
    }

    /** The footer: Close, Apply, Revert, Undo and Redo; the display keys on their tray at the right. */
    static void footer(GuiPrototypes.Door d, boolean tiny, boolean draft) {
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - 35);
        int x = 10, y = d.h - 27;
        d.skin.button(d.c, new Rect(x, y, 50, 18), "Close", Skin.Press.REST, false);
        x += 54;
        d.skin.button(d.c, new Rect(x, y, 60, 18), "Apply", draft ? Skin.Press.PRIMARY : Skin.Press.OFF, false);
        x += 64;
        d.skin.button(d.c, new Rect(x, y, 50, 18), "Revert", draft ? Skin.Press.REST : Skin.Press.OFF, false);
        x += 54;
        if (!tiny) for (var o : List.of("Undo", "Redo")) {
            d.skin.button(d.c, new Rect(x, y, 50, 18), o, draft ? Skin.Press.REST : Skin.Press.OFF, false);
            x += 54;
        }
        String[] keys = {"°C", "bar", "/s"};
        int kw = 40, strip = keys.length * kw + (keys.length - 1) * 6, kx = d.w - 10 - strip;
        d.skin.softKeys(d.c, new Rect(kx - 4, d.h - 31, strip + 8, 26));
        for (int i = 0; i < keys.length; i++) d.skin.softKey(d.c, new Rect(kx + i * (kw + 6), y, kw, 18), keys[i], false);
    }

    static void program(GuiPrototypes.Door d, Layout layout, Program g, String selected, int family, boolean notes) {
        boolean tiny = layout == Layout.TINY, compact = layout != Layout.WIDE, logic = family == 2;
        String status = logic ? "Controlling. Latched: the standby filter is in line. Reset on this controller or on the DCS."
                : compact ? "Controlling. 12 blocks of 128." : "Controlling. 12 blocks of 128, scanned when a reading changes. Draft: 1 change not applied.";
        frame(d, 1, logic ? "XC-0005 Filter changeover" : "TIC-0003 Mix temperature", status, !logic && !compact ? Palette.WARN : Palette.ACCENT, compact, false);
        int paletteH = tiny ? 40 : compact ? 58 : 80, bottom = d.h - 38;
        var box = d.well(new Rect(5, 71, d.w - 10, bottom - paletteH - 4 - 71));
        var c = d.c;
        c.clip(box);
        for (int y = box.y() + 8; y < box.bottom(); y += 16) for (int x = box.x() + 8; x < box.right(); x += 16) c.fill(x, y, x + 1, y + 1, 0x24FFFFFF);
        FlowsheetPainter p;
        if (layout == Layout.WIDE) p = new FlowsheetPainter(c, box.x() + 28, box.y() + 36, 1, 1);
        else if (tiny) p = new FlowsheetPainter(c, box.x() - 18, box.y() - 98, 1, 1);
        else p = FlowsheetPainter.fit(c, g.width(), g.height(), box.x() + 2, box.y() + 14, box.w() - 4, box.h() - 16, 1);
        diagram(p, g, selected);
        c.unclip();
        int kw = 26, tray = 3 * kw + 8, x = box.x() + 5;
        d.skin.softKeys(c, new Rect(x - 3, box.y() + 2, tray + 6, 21));
        String[] keys = {"-", "+", "Fit"};
        for (int i = 0; i < 3; i++) d.skin.softKey(c, new Rect(x + i * (kw + 4), box.y() + 5, kw, 15), keys[i], false);
        palette(d, new Rect(5, bottom - paletteH, d.w - 10, paletteH), layout, family);
        if (selected != null) panel(d, box);
        footer(d, tiny, !logic && !compact);
        if (!notes) return;
        int ox = box.x() + 28, oy = box.y() + 36;
        SimulatorPrototypes.note(c, 280, 38, 1);
        SimulatorPrototypes.note(c, d.w - 158, 38, 2);
        SimulatorPrototypes.note(c, d.w - 200, 63, 3);
        SimulatorPrototypes.note(c, ox + 18, oy + 55, 4);
        SimulatorPrototypes.note(c, ox + 18, oy + 173, 5);
        SimulatorPrototypes.note(c, ox + 232, oy + 172, 6);
        SimulatorPrototypes.note(c, ox + 330, oy + 68, 7);
        SimulatorPrototypes.note(c, ox + 465, oy + 100, 8);
        SimulatorPrototypes.note(c, ox + 636, oy + 62, 9);
        SimulatorPrototypes.note(c, box.right() - PANEL - 10, box.y() + 14, 10);
        SimulatorPrototypes.note(c, d.w - 24, bottom - paletteH + 34, 11);
        SimulatorPrototypes.note(c, 94, d.h - 37, 12);
    }

    /** The selected block's panel: a door over the glass's right end, so the program under it does not move. */
    static void panel(GuiPrototypes.Door d, Rect box) {
        int x = box.right() + 3 - PANEL, y = box.y() - 3;
        d.c.fill(x, y, box.right() + 3, box.bottom() + 3, 0xFF000000);
        d.skin.page(d.c, new Rect(x + 1, y, PANEL - 1, box.h() + 6));
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Group("Selected", "The block selected on the glass", List.of(new Column.Gap(20), new Column.Line("Hold, search law", Palette.MUTED),
                new Column.Buttons(List.of(new Column.Button("delete", "Delete", true, null))))));
        rows.add(new Column.Group("Limits", "The output never leaves this range", List.of(new Column.Field("low", "Low", "", null), new Column.Field("high", "High", "", null))));
        rows.add(new Column.Group("Action", "Whether the reading rises or falls with the output; Auto learns it", List.of(new Column.Buttons(List.of(
                SimulatorPrototypes.key("auto", "Auto", true), SimulatorPrototypes.key("direct", "Direct", false), SimulatorPrototypes.key("reverse", "Reverse", false))))));
        rows.add(new Column.Group("Bad signal", "What the output does while the reading is missing", List.of(new Column.Buttons(List.of(
                SimulatorPrototypes.key("hold", "Hold", true), SimulatorPrototypes.key("value", "Value", false), SimulatorPrototypes.key("release", "Release", false))))));
        rows.add(new Column.Group("Readings", "The last scan", List.of(SimulatorPrototypes.meter("Reads", "64.6", "°C"), SimulatorPrototypes.meter("Target", "65.0", "°C"),
                SimulatorPrototypes.meter("Output", "0.643", ""))));
        var column = d.column(rows, x + 7, y + 5, PANEL - 18, Map.of("low", "0.000", "high", "1.000"));
        for (var q : column.rows()) if (q.row() instanceof Column.Gap) {
            d.skin.field(d.c, new Rect(q.rect().x(), q.rect().y(), q.rect().w(), 18), "T mix", "", false);
            return;
        }
    }

    // ---- The palette ----

    record Tile(String sign, String name, Kind kind) {
    }

    record Family(String name, List<Tile> tiles) {
    }

    static Tile block(String sign, String name) {
        return new Tile(sign, name, Kind.BLOCK);
    }

    static final List<Family> FAMILIES = List.of(
            new Family("Sources", List.of(new Tile("TAG", "Tag", Kind.TAG), new Tile("12.0", "Entry", Kind.ENTRY), new Tile("ON", "Switch", Kind.ENTRY), new Tile("PUSH", "Push button", Kind.ENTRY), block("1.0", "Constant"))),
            new Family("Math", List.of(block("+", "Add"), block("-", "Subtract"), block("x", "Multiply"), block("/", "Divide"), block("ax+b", "Linear"), block("f(x)", "Table"), block("MIN", "Min"),
                    block("MAX", "Max"), block("LIM", "Limit"), block("RAMP", "Ramp"), block("CALC", "Calc"))),
            new Family("Logic", List.of(block(">", "Compare"), block("&", "And"), block(">=1", "Or"), block("NOT", "Not"), block("SR", "Latch"), block("TMR", "Timer"), block("SEL", "Switch"))),
            new Family("Regulate", List.of(block("HOLD", "Hold"), block("A:B", "Ratio"), block("1>2", "Split"), block("SUM", "Totalizer"))),
            new Family("Power", List.of(block("DISP", "Dispatch"), block("SHED", "Shed"))),
            new Family("Sinks", List.of(new Tile("SET", "Handle", Kind.HANDLE), new Tile("ALM", "Alarm", Kind.ALARM), block("PUB", "Publish"))));

    static void palette(GuiPrototypes.Door d, Rect r, Layout layout, int selected) {
        boolean tiny = layout == Layout.TINY, compact = layout != Layout.WIDE;
        var tiles = FAMILIES.get(selected).tiles();
        if (tiny) {
            d.skin.button(d.c, new Rect(r.x() + 5, r.y() + 3, 54, 18), FAMILIES.get(selected).name(), Skin.Press.CURRENT, false);
            d.skin.button(d.c, new Rect(r.x() + 5, r.y() + 22, 26, 15), "<", Skin.Press.REST, false);
            d.skin.button(d.c, new Rect(r.x() + 33, r.y() + 22, 26, 15), ">", Skin.Press.REST, false);
            var box = d.well(new Rect(r.x() + 62, r.y(), r.w() - 62, r.h()));
            for (int i = 0; i < tiles.size() && (i + 1) * 44 <= box.w(); i++) tile(d, box.x() + i * 44, box.y(), 42, box.h(), tiles.get(i), false);
            return;
        }
        int gap = 3, n = FAMILIES.size(), kw = (r.w() - 10 - (n - 1) * gap) / n;
        for (int i = 0; i < n; i++)
            d.skin.button(d.c, new Rect(r.x() + 5 + i * (kw + gap), r.y(), kw, 18), FAMILIES.get(i).name(), i == selected ? Skin.Press.CURRENT : Skin.Press.REST, false);
        var box = d.well(new Rect(r.x(), r.y() + 20, r.w(), r.h() - 20));
        int tw = compact ? 48 : 66;
        for (int i = 0; i < tiles.size() && (i + 1) * (tw + 2) <= box.w(); i++) tile(d, box.x() + 2 + i * (tw + 2), box.y(), tw, box.h(), tiles.get(i), !compact);
    }

    /** A tile: the block as it stands on the glass, its sign inside, its name under it. */
    static void tile(GuiPrototypes.Door d, int x, int y, int w, int h, Tile t, boolean captions) {
        var p = new FlowsheetPainter(d.c, 0, 0, 1, 1);
        var look = look(t.kind());
        int bw = Math.min(w - 8, 38), bh = 16, room = captions ? h - 22 : h - 4, bx = x + (w - bw) / 2, by = y + 2 + (room - bh) / 2;
        p.box(bx, by, bx + bw, by + bh, look);
        d.c.text(t.sign(), bx + (bw - d.m.width(t.sign())) / 2, by + 4, t.kind() == Kind.BLOCK ? Palette.ACCENT : look.text());
        if (!captions) return;
        var lines = d.m.wrap(t.name(), w - 2);
        int ty = y + h - 1 - lines.size() * 9;
        for (var line : lines) {
            d.c.text(line, x + (w - d.m.width(line)) / 2, ty, Palette.TEXT);
            ty += 9;
        }
    }

}
