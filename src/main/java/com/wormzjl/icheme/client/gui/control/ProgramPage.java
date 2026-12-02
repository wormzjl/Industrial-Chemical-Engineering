package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The control box's Program page frame (batch 2026-12-01-control-system, brief 5; sheets 01 to 03 and 07): where the page keys,
 * the status line, the glass, the selected block's panel, the palette and the footer stand at a window's size, every key the
 * frame shows, and the palette's tiles with their hit test. The screen makes widgets of the keys; the render tool draws them.
 * The page takes the window: below 480 wide the palette's families fold to one key that steps, from 640 the tiles show their
 * names. No Minecraft class.
 */
public final class ProgramPage {
    private ProgramPage() {}

    /** The keys' prefix under {@code gui.icheme.}. */
    public static final String KEY = "control.program.";
    /** The selected block's panel's width over the glass's right end. */
    public static final int PANEL = 182;
    /** The page's smallest size: the smallest GUI window less its margin. */
    public static final int MIN_WIDTH = 312, MIN_HEIGHT = 232;

    public enum Arrangement { WIDE, COMPACT, TINY }

    /** Which page the frame shows: the program, or the templates' list. */
    public enum Page { PROGRAM, TEMPLATES }

    /**
     * The frame at {@code w} by {@code h}: the status line, the glass (the well's outer box), the palette, the panel over the glass's
     * right end, the templates' list and preview, and the footer's top.
     */
    public record Layout(int w, int h, Arrangement arrangement, Rect status, Rect glass, Rect palette, Rect panel, Rect list, Rect preview,
                         int footer) {
        public boolean tiny() {
            return arrangement == Arrangement.TINY;
        }
    }

    /** The page's size in a window of {@code guiWidth} by {@code guiHeight} GUI px: the window less 4 px each side. */
    public static Layout layout(int guiWidth, int guiHeight) {
        int w = Math.max(MIN_WIDTH, guiWidth - 8), h = Math.max(MIN_HEIGHT, guiHeight - 8);
        // Below 512 the Math family's ten tiles would narrow under 46 px, where a written-out sign ("Maximum") no longer fits (brief 16).
        var arrangement = w < 512 ? Arrangement.TINY : w < 640 ? Arrangement.COMPACT : Arrangement.WIDE;
        int paletteH = switch (arrangement) {
            case TINY -> 40;
            case COMPACT -> 58;
            case WIDE -> 80;
        };
        int bottom = h - 38;
        var palette = new Rect(5, bottom - paletteH, w - 10, paletteH);
        var glass = new Rect(5, 71, w - 10, Math.max(20, palette.y() - 4 - 71));
        int pw = Math.min(PANEL, glass.w() - 60);
        // On the tiny page the panel reaches over the palette's right part too: the glass alone leaves it a few rows.
        int panelBottom = arrangement == Arrangement.TINY ? palette.bottom() : glass.bottom() + 3;
        var panel = new Rect(glass.right() + 3 - pw, glass.y() - 3, pw, panelBottom - (glass.y() - 3));
        int lw = arrangement == Arrangement.TINY ? 120 : 176;
        var list = new Rect(10, 72, lw, bottom - 72 - 4);
        var preview = new Rect(lw + 16, 71, w - lw - 21, Math.max(20, bottom - 71 - 34));
        return new Layout(w, h, arrangement, new Rect(10, 59, w - 20, 9), glass, palette, panel, list, preview, h - 35);
    }

    /** A key of the frame: what it does, its word, where, how it stands, a display key ({@code soft}), its hover. */
    public record Key(String key, String text, Rect rect, Skin.Press press, boolean soft, String hint) {}

    /**
     * What the frame's keys show: the page; whether the player may edit; the palette's family and its first tile (the tiny
     * palette's step); undo and redo; whether the draft differs from the running program; whether an Apply waits for its answer
     * (Apply stays usable); whether the box holds a program; the display keys' words; whether the panel is a device's own
     * controller (brief 7: its page keys are the device's tabs, Overview, Control and Program).
     */
    public record State(Page page, boolean editor, int family, int first, boolean undo, boolean redo, boolean draft, boolean pending,
                        boolean program, String temperature, String pressure, String time, boolean hosted) {
        /** A control box's page. */
        public State(Page page, boolean editor, int family, int first, boolean undo, boolean redo, boolean draft, boolean pending,
                     boolean program, String temperature, String pressure, String time) {
            this(page, editor, family, first, undo, redo, draft, pending, program, temperature, pressure, time, false);
        }
    }

    /** Every key the frame shows in {@code state}, at {@code l}. */
    public static List<Key> keys(Layout l, State s, HeatControlColumn.Texts t) {
        var out = new ArrayList<Key>();
        boolean tiny = l.tiny();
        // A device's own controller has three page keys: at the least window they narrow to 52 so the title row keeps 4 px between keys (sheet 08).
        int tw = tiny ? s.hosted() ? 52 : 56 : 84;
        // The page keys at the title row's foot: Simple and Program; the Program page's own keys at the right.
        // A reader goes back to the simple form too: only a builder's press drops a program.
        // A device's own controller (brief 7): its device's tabs, Overview first, the simple form named Control.
        int px = 10;
        if (s.hosted()) {
            out.add(new Key("page:overview", t.get(KEY + "overview"), new Rect(px, 29, tw, 18), Skin.Press.REST, false, t.get(KEY + "overview.hint")));
            px += tw + 4;
        }
        out.add(new Key("page:simple", t.get(KEY + (s.hosted() ? "control" : "simple")), new Rect(px, 29, tw, 18), Skin.Press.REST, false,
                t.get(KEY + (s.program() ? "simple.drop_hint" : "simple.hint"))));
        px += tw + 4;
        out.add(new Key("page:program", t.get(KEY + "program"), new Rect(px, 29, tw, 18),
                s.page() == Page.PROGRAM ? Skin.Press.CURRENT : Skin.Press.REST, false, t.get(KEY + "program.hint")));
        int kw = tiny ? 60 : 64, x = l.w() - 10 - 2 * kw - 4;
        out.add(new Key("templates", t.get(KEY + "templates"), new Rect(x, 29, kw, 18),
                s.page() == Page.TEMPLATES ? Skin.Press.CURRENT : s.editor() ? Skin.Press.REST : Skin.Press.OFF, false, t.get(KEY + "templates.hint")));
        out.add(new Key("clear", t.get(KEY + "clear"), new Rect(x + kw + 4, 29, kw, 18),
                s.editor() && s.page() == Page.PROGRAM ? Skin.Press.REST : Skin.Press.OFF, false, t.get(KEY + "clear.hint")));
        if (s.page() == Page.PROGRAM) {
            var g = l.glass();
            int zx = g.x() + 10;
            String[] zoom = {"zoom_out", "zoom_in", "fit"};
            for (int i = 0; i < 3; i++)
                out.add(new Key(zoom[i], t.get(KEY + zoom[i]), new Rect(zx + i * 30, g.y() + 8, 26, 15), Skin.Press.REST, true, t.get(KEY + zoom[i] + ".hint")));
            if (s.editor()) out.addAll(families(l, s, t));
        }
        // The footer: Close, Apply (the only primary key), Revert, Undo and Redo; the display keys on their tray at the right.
        int fx = 10, fy = l.h() - 27;
        out.add(new Key("close", t.get(KEY + "close"), new Rect(fx, fy, 50, 18), Skin.Press.REST, false, t.get(KEY + "close.hint")));
        fx += 54;
        if (s.page() == Page.TEMPLATES) {
            out.add(new Key("use", t.get(KEY + "use"), new Rect(fx, fy, 60, 18), s.editor() ? Skin.Press.PRIMARY : Skin.Press.OFF, false, t.get(KEY + "use.hint")));
        } else if (s.editor()) {
            out.add(new Key("apply", t.get(KEY + "apply"), new Rect(fx, fy, 60, 18), s.draft() ? Skin.Press.PRIMARY : Skin.Press.OFF, false, t.get(KEY + "apply.hint")));
            fx += 64;
            // The tiny footer has no Undo and Redo keys: Revert's hover names their shortcuts.
            out.add(new Key("revert", t.get(KEY + "revert"), new Rect(fx, fy, 50, 18), s.draft() ? Skin.Press.REST : Skin.Press.OFF, false,
                    t.get(KEY + (tiny ? "revert.hint_tiny" : "revert.hint"))));
            fx += 54;
            if (!tiny) {
                out.add(new Key("undo", t.get(KEY + "undo"), new Rect(fx, fy, 50, 18), s.undo() ? Skin.Press.REST : Skin.Press.OFF, false, t.get(KEY + "undo.hint")));
                fx += 54;
                out.add(new Key("redo", t.get(KEY + "redo"), new Rect(fx, fy, 50, 18), s.redo() ? Skin.Press.REST : Skin.Press.OFF, false, t.get(KEY + "redo.hint")));
            }
        }
        int uw = tiny ? 30 : 40, gap = 6, ux = l.w() - 10 - (3 * uw + 2 * gap);
        String[] units = {s.temperature(), s.pressure(), s.time()};
        String[] keys = {"unit:temperature", "unit:pressure", "unit:time"};
        for (int i = 0; i < 3; i++)
            out.add(new Key(keys[i], units[i], new Rect(ux + i * (uw + gap), fy, uw, 18), Skin.Press.REST, true, t.get(KEY + keys[i].replace(':', '.') + ".hint")));
        return out;
    }

    /** The panel's column area inside the panel (its view's; a tall column leaves the scroll bar's room at its right). */
    public static Rect panelArea(Layout l) {
        var p = l.panel();
        return new Rect(p.x() + 7, p.y() + 5, p.w() - 12, p.h() - 10);
    }

    /**
     * The simple form's page keys, its column's first rows: Simple, latched, and Program; where the box runs a program
     * ({@code holds}), a line says the form does not run; {@code note} (null: none), the drop to the form pending (amber) or
     * refused ({@code refused}, red).
     */
    public static List<Column.Row> simpleKeys(boolean holds, @Nullable String note, boolean refused, HeatControlColumn.Texts t) {
        return simpleKeys(false, holds, note, refused, t);
    }

    /**
     * As {@link #simpleKeys(boolean, String, boolean, HeatControlColumn.Texts)}; for a device's own controller ({@code hosted},
     * brief 7) the keys are its device's tabs: Overview, Control (latched) and Program.
     */
    public static List<Column.Row> simpleKeys(boolean hosted, boolean holds, @Nullable String note, boolean refused, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        var keys = new ArrayList<Column.Button>();
        if (hosted) keys.add(new Column.Button("page:overview", t.get(KEY + "overview"), true, t.get(KEY + "overview.hint")));
        keys.add(new Column.Button("page:simple", t.get(KEY + (hosted ? "control" : "simple")), true, t.get(KEY + "simple.hint"), true));
        keys.add(new Column.Button("page:program", t.get(KEY + "program"), true, t.get(KEY + "program.hint")));
        rows.add(new Column.Buttons(keys));
        if (note != null) rows.add(new Column.Paragraph(note, refused ? Palette.RED : Palette.WARN));
        if (holds) rows.add(new Column.Paragraph(t.get(KEY + "runs_program"), Palette.WARN));
        return rows;
    }

    /**
     * The mode word of a device's own controller (brief 7), from its host's handles' modes as the view lists them: REMOTE
     * where a box holds one, else AUTO where its own controller does, else HAND (the registry setting acts).
     */
    public static String mode(java.util.Collection<String> modes) {
        return modes.contains("REMOTE") ? "REMOTE" : modes.contains("AUTO") ? "AUTO" : "HAND";
    }

    /** The units' tray under the footer's display keys. */
    public static Rect unitTray(Layout l) {
        int uw = l.tiny() ? 30 : 40, strip = 3 * uw + 12;
        return new Rect(l.w() - 10 - strip - 4, l.h() - 31, strip + 8, 26);
    }

    /** The zoom keys' tray on the glass. */
    public static Rect zoomTray(Layout l) {
        var g = l.glass();
        return new Rect(g.x() + 7, g.y() + 5, 3 * 26 + 8 + 6, 21);
    }

    // ---- the palette ------------------------------------------------------------------------------------------------------

    private static List<Key> families(Layout l, State s, HeatControlColumn.Texts t) {
        var out = new ArrayList<Key>();
        var families = BlockKinds.Family.values();
        var p = l.palette();
        if (l.tiny()) {
            var family = families[Math.floorMod(s.family(), families.length)];
            out.add(new Key("family:" + family.ordinal(), t.get(KEY + "family." + family.name().toLowerCase(java.util.Locale.ROOT)),
                    new Rect(p.x() + 5, p.y() + 3, 54, 18), Skin.Press.CURRENT, false, t.get(KEY + "family.hint")));
            out.add(new Key("tiles:prev", "<", new Rect(p.x() + 5, p.y() + 22, 26, 15), Skin.Press.REST, false, t.get(KEY + "tiles.prev.hint")));
            out.add(new Key("tiles:next", ">", new Rect(p.x() + 33, p.y() + 22, 26, 15), Skin.Press.REST, false, t.get(KEY + "tiles.next.hint")));
            return out;
        }
        int gap = 3, n = families.length, kw = (p.w() - 10 - (n - 1) * gap) / n;
        for (int i = 0; i < n; i++)
            out.add(new Key("family:" + i, t.get(KEY + "family." + families[i].name().toLowerCase(java.util.Locale.ROOT)),
                    new Rect(p.x() + 5 + i * (kw + gap), p.y(), kw, 18), i == s.family() ? Skin.Press.CURRENT : Skin.Press.REST, false,
                    t.get(KEY + "family.hint")));
        return out;
    }

    /** The palette's well: below its family keys, beside the tiny palette's keys. */
    public static Rect tileWell(Layout l) {
        var p = l.palette();
        return l.tiny() ? new Rect(p.x() + 62, p.y(), p.w() - 62, p.h()) : new Rect(p.x(), p.y() + 20, p.w(), p.h() - 20);
    }

    /** A canvas that draws nothing: what {@link #tileBox} asks the skin's well of. */
    private static final Canvas NOWHERE = new Canvas() {
        @Override
        public Measure measure() {
            return Measure.fixed(6);
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {}

        @Override
        public void text(String text, int x, int y, int argb) {}

        @Override
        public void text(String text, float x, float y, float scale, int argb) {}

        @Override
        public void clip(Rect area) {}

        @Override
        public void unclip() {}
    };

    /** The inside of the palette's well as skin {@code s} draws it: the one box the tiles are laid in, drawn, clicked and stepped. */
    public static Rect tileBox(Layout l, Skin s) {
        return s.well(NOWHERE, tileWell(l));
    }

    /** The tiles of family {@code family} from {@code first} as the palette draws them in skin {@code s}. */
    public static List<Tile> shownTiles(Layout l, Skin s, int family, int first) {
        return tiles(l, tileBox(l, s), family, first);
    }

    /** A tile on the palette: the block kind and its box. */
    public record Tile(BlockKinds.Kind kind, Rect rect) {}

    /** The tiles of family {@code family} from its {@code first}, as many as the well {@code box} (its inside) holds. */
    public static List<Tile> tiles(Layout l, Rect box, int family, int first) {
        var kinds = BlockKinds.family(BlockKinds.Family.values()[Math.floorMod(family, BlockKinds.Family.values().length)]);
        var out = new ArrayList<Tile>();
        // At least 46 px: a written-out sign of 7 letters and its box's sides (brief 16).
        int tw = l.tiny() ? 46 : l.arrangement() == Arrangement.COMPACT ? 48 : 66;
        if (!l.tiny()) tw = Math.max(46, Math.min(tw, (box.w() - 4) / Math.max(1, kinds.size()) - 2));
        for (int i = Math.max(0, first), k = 0; i < kinds.size() && 2 + (k + 1) * (tw + 2) <= box.w(); i++, k++)
            out.add(new Tile(kinds.get(i), new Rect(box.x() + 2 + k * (tw + 2), box.y(), tw, box.h())));
        return out;
    }

    /** The tile at ({@code x}, {@code y}), or null. */
    public static @Nullable BlockKinds.Kind tileAt(List<Tile> tiles, double x, double y) {
        for (var tile : tiles) if (tile.rect().contains(x, y)) return tile.kind();
        return null;
    }

    /** A tile's look: the part as it stands on the glass. */
    static Look look(BlockKinds.Kind kind) {
        return switch (kind) {
            case TAG -> Look.TEAL;
            case ENTRY, CONSTANT, TOGGLE, PUSH -> new Look(FlowsheetPainter.BODY, Palette.WARN, Palette.WARN);
            case HANDLE, PUBLISH -> new Look(FlowsheetPainter.BODY, Palette.ACCENT, Palette.TEXT);
            case ALARM -> Look.RED;
            default -> new Look(FlowsheetPainter.BODY, Palette.LINE, Palette.TEXT);
        };
    }

    /** A tile's sign: its notation or its word (brief 16: written out). */
    public static String sign(BlockKinds.Kind kind, HeatControlColumn.Texts t) {
        return kind.sign(k -> t.get(k));
    }

    /**
     * The box a tile's sign stands in: 38 px, wider where its word needs it (brief 16), at most the tile less 1 px a side; its
     * height and its top left inside {@code r}. {@code captions}: room for the name under it.
     */
    public static Rect signBox(Rect r, int signWidth, boolean captions) {
        int bw = Math.min(r.w() - 2, Math.max(Math.min(r.w() - 8, 38), signWidth + 6)), bh = 16, room = captions ? r.h() - 22 : r.h() - 4;
        return new Rect(r.x() + (r.w() - bw) / 2, r.y() + 2 + (room - bh) / 2, bw, bh);
    }

    /**
     * Draws {@code tiles}: the block as it stands on the glass, its sign inside, its name under it where {@code captions} and the
     * sign does not already say it.
     */
    public static void drawTiles(Canvas c, Measure m, List<Tile> tiles, boolean captions, @Nullable BlockKinds.Kind armed, HeatControlColumn.Texts t) {
        var p = new FlowsheetPainter(c, 0, 0, 1, 1);
        for (var tile : tiles) {
            var r = tile.rect();
            var look = look(tile.kind());
            String sign = sign(tile.kind(), t), name = t.get(tile.kind().key());
            var box = signBox(r, m.width(sign), captions);
            int bx = box.x(), by = box.y(), bw = box.w();
            if (tile.kind() == armed) c.outline(r.x(), r.y(), r.w(), r.h(), Palette.ACCENT);
            p.box(bx, by, bx + bw, by + box.h(), look);
            c.text(sign, bx + (bw - m.width(sign)) / 2, by + 4, tile.kind().shape == BlockKinds.Shape.BLOCK ? Palette.ACCENT : look.text());
            if (!captions || name.equals(sign)) continue;
            var lines = m.wrap(name, r.w() - 2);
            int ty = r.y() + r.h() - 1 - lines.size() * 9;
            for (var line : lines) {
                c.text(line, r.x() + (r.w() - m.width(line)) / 2, ty, Palette.TEXT);
                ty += 9;
            }
        }
    }

    /** Whether the tiles show their names: on the wide palette. */
    public static boolean captions(Layout l) {
        return l.arrangement() == Arrangement.WIDE;
    }

    // ---- painting: the screen draws these under its widgets, the renders of tools/heat-gui-renders/ the same ----------------

    /** The status line, the footer's divider and the display keys' tray. */
    public static void paintFrame(Canvas c, Skin s, Measure m, Layout l, String status, int tone) {
        s.status(c, l.status(), m.cut(status, l.status().w() - 4), tone);
        s.hDivider(c, 8, l.w() - 8, l.footer());
        s.softKeys(c, unitTray(l));
    }

    /**
     * The glass: its well, the grid, the program at {@code view}'s frame (the view laid over the well's inside, and fitted there where {@code fit}), {@code empty}'s
     * lines where the program has no block (null: none), and the zoom keys' tray; returns the well's inside.
     */
    public static Rect paintGlass(Canvas c, Skin s, Measure m, Layout l, ProgramDiagram d, ProgramView view, @Nullable String empty, boolean fit) {
        var box = s.well(c, l.glass());
        view.layout(box);
        if (fit) {
            // The wide page fits left of the panel, so a block selected later is not under it; the view keeps the well's origin.
            if (l.arrangement() == Arrangement.WIDE) view.layout(new Rect(box.x(), box.y(), box.w() - l.panel().w(), box.h()));
            view.fit(d.bounds());
            view.layout(box);
        }
        c.clip(box);
        for (int gy = box.y() + 8; gy < box.bottom(); gy += 16)
            for (int gx = box.x() + 8; gx < box.right(); gx += 16) c.fill(gx, gy, gx + 1, gy + 1, 0x24FFFFFF);
        d.draw(c, view.frame());
        if (d.parts().isEmpty() && empty != null) {
            int ty = box.y() + 30;
            for (var line : m.wrap(empty, box.w() - 20)) {
                c.text(line, box.x() + 10, ty, Palette.MUTED);
                ty += 10;
            }
        }
        c.unclip();
        s.softKeys(c, zoomTray(l));
        return box;
    }

    /**
     * The palette: an editor's tiles of {@code family} from {@code first} in their well; a reader's line {@code reader}. Returns
     * the tiles drawn (none for a reader): {@link #shownTiles}, which the clicks and the steps use.
     */
    public static List<Tile> paintPalette(Canvas c, Skin s, Measure m, Layout l, boolean editor, int family, int first, @Nullable BlockKinds.Kind armed,
                                          String reader, HeatControlColumn.Texts t) {
        if (editor) {
            s.well(c, tileWell(l));
            var tiles = shownTiles(l, s, family, first);
            drawTiles(c, m, tiles, captions(l), armed, t);
            return tiles;
        }
        var p = l.palette();
        // Wrapped left of where the tiny page's panel reaches over the palette.
        int width = (l.tiny() ? l.panel().x() - 4 : p.right()) - p.x() - 10;
        var lines = m.wrap(reader, width);
        int shown = Math.min(lines.size(), Math.max(1, (p.h() - 4) / 10)), y = p.y() + (p.h() - shown * 10) / 2;
        for (int i = 0; i < shown; i++) s.text(c, i == shown - 1 && shown < lines.size() ? m.cut(lines.get(i) + " …", width) : lines.get(i), p.x() + 5, y + 10 * i, Palette.MUTED);
        return List.of();
    }

    /** The panel's door over the glass's right end; its column is drawn after, in {@link #panelArea}. */
    public static void paintPanel(Canvas c, Skin s, Layout l) {
        var p = l.panel();
        c.fill(p.x(), p.y(), p.right(), p.bottom(), 0xFF000000);
        s.page(c, new Rect(p.x() + 1, p.y(), p.w() - 1, p.h()));
    }

    /** The templates' preview: the template {@code d} fitted in its well, its hint under it. */
    public static void paintTemplate(Canvas c, Skin s, Measure m, Layout l, ProgramDiagram d, ProgramView preview, String hint) {
        var box = s.well(c, l.preview());
        preview.layout(box);
        preview.fit(d.bounds());
        c.clip(box);
        d.draw(c, preview.frame());
        c.unclip();
        int ty = l.preview().bottom() + 6;
        for (var line : m.wrap(hint, l.preview().w() - 4)) {
            if (ty + 9 > l.footer() - 2) break;
            s.text(c, line, l.preview().x() + 2, ty, Palette.TEXT);
            ty += 10;
        }
    }

    /** The frame's keys as the screen's buttons draw them: for a render, where no widget draws. */
    public static void paintKeys(Canvas c, Skin s, List<Key> keys) {
        for (var k : keys) {
            if (k.soft()) s.softKey(c, k.rect(), k.text(), false);
            else s.button(c, k.rect(), k.text(), k.press(), false);
        }
    }
}
