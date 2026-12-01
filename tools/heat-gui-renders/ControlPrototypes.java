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
    }

    static BufferedImage page(int w, int h, Skin skin, java.util.function.BiConsumer<GuiPrototypes.Door, Skin> body) {
        return GuiPrototypes.render(new GuiPrototypes.Prototype("x", w, h, body), skin, false);
    }

    // ---- The program's parts ----

    enum Kind { TAG, ENTRY, BLOCK, HANDLE, ALARM }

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
        d.title("Controller");
        d.name(name, true);
        String[] tabs = {"Simple", "Program", "Alarms"};
        int tw = narrow ? 56 : 84;
        for (int i = 0; i < tabs.length; i++)
            d.skin.button(d.c, new Rect(10 + i * (tw + 4), 29, tw, 18), tabs[i], i == tab ? Skin.Press.CURRENT : i == 0 && !template ? Skin.Press.OFF : Skin.Press.REST, false);
        String[] keys = {"Templates", "Clear"};
        int kw = narrow ? 56 : 64, x = d.w - 10 - keys.length * kw - (keys.length - 1) * 4;
        for (int i = 0; i < keys.length; i++) d.skin.button(d.c, new Rect(x + i * (kw + 4), 29, kw, 18), keys[i], Skin.Press.REST, false);
        d.skin.status(d.c, new Rect(10, 59, d.w - 20, 9), d.m.cut(status, d.w - 24), tone);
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
