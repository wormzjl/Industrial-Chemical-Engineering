package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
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
        var arrangement = w < 480 ? Arrangement.TINY : w < 640 ? Arrangement.COMPACT : Arrangement.WIDE;
        int paletteH = switch (arrangement) {
            case TINY -> 40;
            case COMPACT -> 58;
            case WIDE -> 80;
        };
        int bottom = h - 38;
        var palette = new Rect(5, bottom - paletteH, w - 10, paletteH);
        var glass = new Rect(5, 71, w - 10, Math.max(20, palette.y() - 4 - 71));
        int pw = Math.min(PANEL, glass.w() - 60);
        var panel = new Rect(glass.right() + 3 - pw, glass.y() - 3, pw, glass.h() + 6);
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
     * (Apply stays usable); whether the box holds a program; the display keys' words.
     */
    public record State(Page page, boolean editor, int family, int first, boolean undo, boolean redo, boolean draft, boolean pending,
                        boolean program, String temperature, String pressure, String time) {}

    /** Every key the frame shows in {@code state}, at {@code l}. */
    public static List<Key> keys(Layout l, State s, HeatControlColumn.Texts t) {
        var out = new ArrayList<Key>();
        boolean tiny = l.tiny();
        int tw = tiny ? 56 : 84;
        // The page keys at the title row's foot: Simple and Program; the Program page's own keys at the right.
        out.add(new Key("page:simple", t.get(KEY + "simple"), new Rect(10, 29, tw, 18), s.editor() ? Skin.Press.REST : Skin.Press.OFF, false,
                t.get(KEY + (s.program() ? "simple.drop_hint" : "simple.hint"))));
        out.add(new Key("page:program", t.get(KEY + "program"), new Rect(14 + tw, 29, tw, 18),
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
            out.add(new Key("revert", t.get(KEY + "revert"), new Rect(fx, fy, 50, 18), s.draft() ? Skin.Press.REST : Skin.Press.OFF, false, t.get(KEY + "revert.hint")));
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

    /** A tile on the palette: the block kind and its box. */
    public record Tile(BlockKinds.Kind kind, Rect rect) {}

    /** The tiles of family {@code family} from its {@code first}, as many as the well {@code box} (its inside) holds. */
    public static List<Tile> tiles(Layout l, Rect box, int family, int first) {
        var kinds = BlockKinds.family(BlockKinds.Family.values()[Math.floorMod(family, BlockKinds.Family.values().length)]);
        var out = new ArrayList<Tile>();
        int tw = l.tiny() ? 42 : l.arrangement() == Arrangement.COMPACT ? 48 : 66;
        if (!l.tiny()) tw = Math.max(40, Math.min(tw, (box.w() - 4) / Math.max(1, kinds.size()) - 2));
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

    /** Draws {@code tiles}: the block as it stands on the glass, its sign inside, its name under it where {@code captions}. */
    public static void drawTiles(Canvas c, Measure m, List<Tile> tiles, boolean captions, @Nullable BlockKinds.Kind armed, HeatControlColumn.Texts t) {
        var p = new FlowsheetPainter(c, 0, 0, 1, 1);
        for (var tile : tiles) {
            var r = tile.rect();
            var look = look(tile.kind());
            int bw = Math.min(r.w() - 8, 38), bh = 16, room = captions ? r.h() - 22 : r.h() - 4, bx = r.x() + (r.w() - bw) / 2, by = r.y() + 2 + (room - bh) / 2;
            if (tile.kind() == armed) c.outline(r.x(), r.y(), r.w(), r.h(), Palette.ACCENT);
            p.box(bx, by, bx + bw, by + bh, look);
            String sign = tile.kind().sign;
            c.text(sign, bx + (bw - m.width(sign)) / 2, by + 4, tile.kind().shape == BlockKinds.Shape.BLOCK ? Palette.ACCENT : look.text());
            if (!captions) continue;
            var lines = m.wrap(t.get(tile.kind().key()), r.w() - 2);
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
}
