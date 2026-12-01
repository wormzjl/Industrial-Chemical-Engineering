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
 * Design sheets of the controller's screen (batch 2026-12-01-control-system, CONTROL_SYSTEM_PLAN.md section 7; owner: "start
 * by prototyping the controller"). Nothing here is built: the frame, the glass, the palette and the selection's panel follow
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

        SimulatorPrototypes.both(out, "01-program", W, H, (d, s) -> program(d, Layout.WIDE, mix(), "holdTemp", 3, true),
                "The Program page: a mix temperature held by two valves, the hot tank's level first",
                List.of("1 Tabs: Simple, Program, Alarms. Simple is lit while the program is still one of the templates; Program always shows the same program as a diagram. 2 Templates: level, pressure and flow valve, cascade, ratio, split range, override, duty and standby, filter changeover.",
                        "3 The one status display: the controller's state and what limits it. 4 A tag (teal): a reading this controller reaches over its data cables, by its ID; its name stands over it and its place is in its hover. 5 An entry (amber): a value the operator sets, here or on the DCS.",
                        "6 A block: its inputs at the left, its outputs at the right. Hold has no tuning: under it stands the law it took (native, balance or search). 7 A wire carries a number with its unit, or a state; each shows its value at the last scan.",
                        "8 Min takes the lower hot flow: the tank's level wins over the temperature. 9 A handle: a set value of an actuator this controller holds. 10 The selected block's panel, over the glass's right end as in the simulator: its entries first, its readings after.",
                        "11 The palette: families over their blocks. Press a block, then the glass, to place it; press an output pin, then an input pin, to wire. 12 Apply compiles the draft and queues it; the running program stays until the engine answers. Revert drops the draft."));
        SimulatorPrototypes.both(out, "02-program-logic", W, H, (d, s) -> program(d, Layout.WIDE, filter(), null, 2, false),
                "Logic on the same page: a filter's pressure drop latches the changeover to the standby filter",
                List.of("A state's wire is dashed: teal while on, grey while off. The latch stays set until the operator presses Reset, a push button the DCS shows on this controller's faceplate.",
                        "One output may feed several inputs: the latch opens the standby pair, raises the alarm and, through Not, shuts the duty pair."));
        var small = new ArrayList<BufferedImage>();
        small.add(page(624, 344, PanelSkin.LIGHT, (d, s) -> program(d, Layout.COMPACT, mix(), null, 3, false)));
        small.add(page(464, 254, PanelSkin.DARK, (d, s) -> program(d, Layout.TINY, mix(), null, 3, false)));
        SimulatorPrototypes.stack(out.resolve("03-small-windows.png"), List.of("1280 by 720 window, scale 2: 624 by 344, the Fit view", "The design minimum, 464 by 254: zoomed in and panned to the temperature loop"), small,
                List.of("The page takes the window, as the simulator's. Below 480 wide the families fold to one key that steps and the tiles lose their names. Fit shows the whole program; the wheel zooms and a drag on the grid pans."));
        SimulatorPrototypes.both(out, "04-simple", 464, 254, (d, s) -> simple(d),
                "The Simple page: the same engine, one loop, no diagram",
                List.of("Measure and Acts on open a list of the tags and handles this controller reaches. The law is chosen by the engine and shown on the status display, never set. Pressing Program shows this loop as a diagram of one Hold block."));
        SimulatorPrototypes.single(out, "05-blocks", W, 26 + FAMILIES.size() * 61 + 6, (d, s) -> blockSheet(d),
                "The block list, by family", List.of());
        var pickers = new ArrayList<BufferedImage>();
        pickers.add(page(320, 230, PanelSkin.LIGHT, (d, s) -> picker(d, false)));
        pickers.add(page(320, 230, PanelSkin.DARK, (d, s) -> picker(d, true)));
        SimulatorPrototypes.stack(out.resolve("06-pickers.png"), List.of("Measure, or a Tag block: the readings this controller reaches", "Acts on, or a Handle block: the set values it reaches"), pickers,
                List.of("Both lists hold only what this controller's data cables reach, its own equipment first. The keys filter by kind: pressure, temperature, flow, level, speed, analysis, power, state.",
                        "A handle has one holder. One that another controller holds is listed with its holder and cannot be chosen."));
        SimulatorPrototypes.both(out, "07-templates", 624, 344, (d, s) -> templates(d),
                "Templates: a ready program that asks only for its readings and handles",
                List.of("The yellow parts are still to pick: press one for its list. Use puts the template in place of the program; from there it is an ordinary program, and the Simple page shows it while it stays one loop."));
        SimulatorPrototypes.both(out, "08-alarms", 464, 254, (d, s) -> alarms(d),
                "The Alarms tab: what this controller's Alarm blocks raised",
                List.of("An alarm is active, returned (the cause is gone, nobody acknowledged it) or acknowledged. Priority 1 is the highest. The same alarms stand on the DCS's Alarms page and drive the beacons on the data network."));
        var builtIn = new ArrayList<BufferedImage>();
        builtIn.add(page(464, 254, PanelSkin.LIGHT, (d, s) -> builtIn(d, false)));
        builtIn.add(page(464, 254, PanelSkin.DARK, (d, s) -> builtIn(d, true)));
        SimulatorPrototypes.stack(out.resolve("09-built-in.png"), List.of("A control valve's own controller: with a level reading it is a level valve", "A motor's own controller, with no data cable to the pump it drives"), builtIn,
                List.of("Equipment with a built-in controller gains two tabs: Control, the Simple page for its own set values, and Program, the same editor with 16 blocks. No control box is needed for one loop.",
                        "Every link is a data cable: the valve reads the tank's level over one, and the motor reads its pump over one. Without it the motor keeps its last speed and says so."));
        SimulatorPrototypes.both(out, "10-dcs-loops", W, H, (d, s) -> dcsLoops(d),
                "The DCS's Loops page: one faceplate for each controller its data cables reach",
                List.of("A faceplate shows a controller's reading, target and output, its mode and its status. The DCS runs nothing: a change here is queued to the controller that owns it. Open shows that controller's own screen.",
                        "A program with no single loop (XC-0005) shows its entries and push buttons instead. A controller's own trouble stands on its faceplate: LIC-0020 lost the data cable to its level sensor."));
        SimulatorPrototypes.both(out, "11-dcs-tags", 624, 344, (d, s) -> dcsTags(d),
                "The DCS's Tags page: every reading on its data network",
                List.of("ID letters: P pressure, T temperature, F flow, L level, N speed, A analysis (the composition sensor), W power, X state. Read by names the controllers that use the tag."));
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

    // ---- The lists a Measure, an Acts on, a Tag or a Handle opens ----

    static void picker(GuiPrototypes.Door d, boolean handles) {
        d.skin.title(d.c, 10, 10, handles ? "Acts on" : "Measure");
        kindKeys(d, 28);
        var box = d.well(new Rect(5, 48, d.w - 10, d.h - 48 - DialogColumns.FOOTER - 22));
        if (handles) {
            var cols = List.of(new Col("Handle", 104, false), new Col("Now", 66, true), new Col("Mode", 52, false), new Col("Held by", 70, false));
            var rows = List.of(new String[]{"FV-0004 flow", "5.14 kg/s", "HAND", "free"}, new String[]{"FV-0004 opening", "62 %", "HAND", "free"},
                    new String[]{"FV-0005 flow", "2.86 kg/s", "HAND", "free"}, new String[]{"XV-0031 open", "on", "REMOTE", "XC-0005"},
                    new String[]{"M-0003 speed", "1480 rpm", "AUTO", "M-0003"}, new String[]{"E-0002 outlet", "218.4 °C", "HAND", "free"},
                    new String[]{"E-0002 duty", "25.3 MW", "HAND", "free"});
            table(d, box, cols, rows, 0, new int[]{0, 0, 0, Palette.LINE, Palette.LINE, 0, 0});
        } else {
            var cols = List.of(new Col("ID", 50, false), new Col("Name", 110, false), new Col("Now", 66, true), new Col("On", 66, false));
            var rows = List.of(new String[]{"L-0007", "Hot tank level", "34.2 %", "V-101"}, new String[]{"L-0008", "Cold tank level", "61.0 %", "V-102"},
                    new String[]{"T-0012", "Mix temperature", "64.6 °C", "pipe"}, new String[]{"T-0013", "Hot supply", "90.1 °C", "pipe"},
                    new String[]{"F-0031", "Hot valve flow", "5.14 kg/s", "FV-0004"}, new String[]{"P-0021", "Filter inlet", "4.82 bar", "pipe"},
                    new String[]{"A-0002", "Water in crude", "0.42 %", "V-103"});
            table(d, box, cols, rows, 2, null);
        }
        pages(d, d.h - DialogColumns.FOOTER - 19, "1 / 3");
        GuiPrototypes.dialogFooter(d, "Cancel", "Choose");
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

    static void templates(GuiPrototypes.Door d) {
        frame(d, -1, "FFIC-0006", "Templates: choose one, then give it its readings and handles.", Palette.ACCENT, true, false, 0);
        int bottom = d.h - 38, lw = 176;
        String[] names = {"Level valve", "Pressure valve", "Flow valve", "Cascade", "Ratio", "Split range", "Override", "Duty and standby", "Filter changeover", "High-level cut-off"};
        var choices = new ArrayList<Column.Row>();
        for (int i = 0; i < names.length; i++) choices.add(new Column.Choice(names[i], null, i == 4, "template:" + i));
        d.column(List.of(new Column.Group("Templates", "Ready programs", choices)), 10, 72, lw, Map.of());
        var box = d.well(new Rect(lw + 16, 71, d.w - lw - 21, bottom - 71 - 34));
        var c = d.c;
        c.clip(box);
        for (int y = box.y() + 8; y < box.bottom(); y += 16) for (int x = box.x() + 8; x < box.right(); x += 16) c.fill(x, y, x + 1, y + 1, 0x24FFFFFF);
        var g = ratio();
        diagram(new FlowsheetPainter(c, box.x() + (box.w() - g.width()) / 2, box.y() + (box.h() - g.height()) / 2 - 10, 1, 1), g, null);
        c.unclip();
        d.skin.text(c, "Ratio: one flow follows another, times a ratio.", lw + 20, bottom - 28, Palette.TEXT);
        d.skin.text(c, "Needs 1 flow reading and 1 flow handle.", lw + 20, bottom - 17, Palette.MUTED);
        d.footer(2, "Close", "Use", "°C", "bar", "/s");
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
                : compact ? "Controlling. 12 blocks of 64." : "Controlling. 12 blocks of 64, scanned when a reading changes. Draft: 1 change not applied.";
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

    static void blockSheet(GuiPrototypes.Door d) {
        d.skin.title(d.c, 10, 10, "Blocks");
        int y = 26, h = 61;
        for (var family : FAMILIES) {
            var box = d.well(new Rect(5, y, d.w - 10, h - 2));
            d.c.text(family.name(), box.x() + 5, box.y() + box.h() / 2 - 4, Palette.TEXT);
            for (int k = 0; k < family.tiles().size(); k++) tile(d, box.x() + 64 + k * 68, box.y(), 66, box.h(), family.tiles().get(k), true);
            y += h;
        }
    }

    // ---- The Simple page ----

    static void simple(GuiPrototypes.Door d) {
        frame(d, 0, "LIC-0002 Hot tank level", "Controlling. Law: balance.", Palette.ACCENT, true, true);
        int top = 72, half = (d.w - 28) / 2;
        var left = new ArrayList<Column.Row>();
        left.add(new Column.Group("Mode", "Hand: the valve keeps the value set on its own page. Auto: this controller holds it.", List.of(
                new Column.Selector("Mode", new Column.Button("hand", "Hand", true, null, false), new Column.Button("auto", "Auto", true, null, true)))));
        left.add(new Column.Group("Measure", "The reading this loop holds", List.of(new Column.Buttons(List.of(new Column.Button("measure", "L-0007 Hot tank level", true, null))))));
        left.add(new Column.Group("Target", "The value the reading is held at", List.of(new Column.Field("target", "Hold at", "%", null))));
        var right = new ArrayList<Column.Row>();
        right.add(new Column.Group("Acts on", "The set value this loop writes, and its range", List.of(new Column.Buttons(List.of(new Column.Button("output", "FV-0004 flow", true, null))),
                new Column.Field("low", "Low", "kg/s", null), new Column.Field("high", "High", "kg/s", null))));
        right.add(new Column.Group("Readings", "The last scan", List.of(SimulatorPrototypes.meter("Reads", "49.6", "%"), SimulatorPrototypes.meter("Output", "3.42", "kg/s"))));
        d.column(left, 10, top, half, Map.of("target", "50.0"));
        d.column(right, 18 + half, top, half, Map.of("low", "0.00", "high", "12.00"));
        footer(d, true, false);
    }
}
