package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.CatalystTrial;
import com.wormzjl.icheme.world.inventory.CatalystShopGeometry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The catalyst shop's door (batch 2026-12-12-catalyst-item-shop, C2): every text of the four pages and the glass has its
 * English line; at the door's width and that width less the bar, at the design size and the smallest, every text fits and the
 * boxes of a group stand in line; the rows above the last keep their slots while a wait or an answer comes and goes;
 * an editor sees keys to press and a reader none; the slots fit the smallest screen; the draft reads the catalog's designs
 * back exactly and refuses a bad entry by its field; the glass draws inside its box for every form.
 */
class CatalystShopColumnTest {
    private static final Measure M = Measure.fixed(6);
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();

    private static CatalystDesign reference() {
        return CATALOG.catalysts().designs().get("nickel_molybdenum_1994").design();
    }

    private static List<CatalystShopColumn.Entry> entries(List<String> ids) {
        return ids.stream().map(id -> new CatalystShopColumn.Entry(id, id)).toList();
    }

    private static CatalystShopColumn.Design design(boolean valid, boolean editable, boolean zeolite, boolean picking) {
        var d = reference();
        return new CatalystShopColumn.Design(d.form(), "Gamma alumina", picking, entries(List.of("none", "gamma_alumina", "silica_alumina", "zeolite_y_alumina")),
                zeolite, false, entries(List.of("molybdenum", "nickel")), picking, entries(List.of("cobalt", "tungsten")), entries(List.of("phosphorus_pentoxide")),
                picking, entries(List.of("boron", "fluorine")), d.preparation(), d.delivery(), valid, editable, d.name());
    }

    private static CatalystShopColumn.Shown shown(CatalystShopColumn.Design in, List<String> saved, HeatControlColumn.Texts t) {
        return CatalystShopColumn.design(in, saved, CATALOG.catalysts().designs().entrySet().stream()
                .map(d -> new CatalystShopColumn.Entry(d.getKey(), d.getValue().design().name())).toList(), t);
    }

    /** Every page in its states, the states of one page listed together (the last row the one that changes). */
    private static List<List<CatalystShopColumn.Shown>> pages(HeatControlColumn.Texts t) {
        var out = new ArrayList<List<CatalystShopColumn.Shown>>();
        for (boolean edit : new boolean[]{true, false})
            for (boolean zeolite : new boolean[]{false, true})
                for (boolean picking : new boolean[]{false, true})
                    out.add(List.of(shown(design(true, edit, zeolite, picking), List.of(), t),
                            shown(design(false, edit, zeolite, picking), List.of(), t),
                            shown(design(true, edit, zeolite, picking), List.of("Nickel-molybdenum, 1994", "Residue, second bed",
                                    "A design named at its whole length of sixty-four characters, long"), t),
                            shown(design(true, edit, zeolite, picking), java.util.stream.IntStream.range(0, com.wormzjl.icheme.world.level.block.entity.CatalystShopTags.MOST)
                                    .mapToObj(i -> "Saved design number " + i).toList(), t)));
        for (var feed : CatalystTrial.Feed.values())
            out.add(List.of(CatalystShopColumn.test(new CatalystShopColumn.Test(feed, true), t),
                    CatalystShopColumn.test(new CatalystShopColumn.Test(feed, false), t)));
        for (var delivery : CatalystDesign.Delivery.values())
            out.add(List.of(CatalystShopColumn.make(new CatalystShopColumn.Make("Nickel-molybdenum 1994", "1", delivery, true, true, "", false, false), t),
                    CatalystShopColumn.make(new CatalystShopColumn.Make("", "64", delivery, true, true, "Waiting for the shop's answer", true, false), t),
                    CatalystShopColumn.make(new CatalystShopColumn.Make("A design named at its whole length of sixty-four characters, long", "12", delivery, true, true, "Take the items out of the output slot first", false, true), t)));
        out.add(List.of(CatalystShopColumn.regenerate(new CatalystShopColumn.Regenerate("Put a used catalyst in the input slot", false, "", false, false), t),
                CatalystShopColumn.regenerate(new CatalystShopColumn.Regenerate("Input: Nickel-molybdenum 1994", true, "Waiting for the shop's answer", true, false), t),
                CatalystShopColumn.regenerate(new CatalystShopColumn.Regenerate("Input: Nickel-molybdenum 1994", true, "Spent: its pore mouths are closed with nickel and vanadium, a burn cannot open them", false, true), t)));
        return out;
    }

    /** {@code page} in each of its states: what the tour gate and the render draw. */
    public static List<CatalystShopColumn.Shown> states(CatalystShopColumn.Page page, HeatControlColumn.Texts t) {
        return pages(t).stream().filter(states -> pageOf(states.getFirst()) == page).flatMap(List::stream).toList();
    }

    @Test
    void everyTextHasItsEnglishLine() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        pages(t);
        var pellet = Pellet.of(reference(), CATALOG.catalysts());
        PelletGlass.of(pellet, pellet, .4, t);
        PelletGlass.of(pellet, null, Double.NaN, t);
        PelletGlass.entries(null, false, "", t);
        PelletGlass.entries(Arrays.asList(new CatalystTrial.Tested(.9, .5, Double.NaN, .6, .85, Double.NaN, Double.NaN, ""),
                new CatalystTrial.Tested(.9, .5, .2, .6, .85, 9000, Double.NaN, ""), null), true, "", t);
        PelletGlass.entries(Arrays.asList(new CatalystTrial.Refused("x"), new CatalystTrial.Tested(.9, .5, .2, .6, Double.NaN, Double.NaN, 4500, "y"), null), false, "z", t);
        for (var p : CatalystShopColumn.Page.values()) t.get(CatalystShopColumn.KEY + "page." + p.key());
        for (var f : CatalystDesign.Form.values()) t.get(CatalystShopColumn.KEY + "form." + f.name().toLowerCase(java.util.Locale.ROOT));
        for (String id : CATALOG.catalysts().supports().keySet()) t.get(CatalystShopColumn.KEY + "support." + id);
        for (String id : CATALOG.catalysts().phases().keySet()) t.get(CatalystShopColumn.KEY + "phase." + id);
        for (String id : CatalystShopDraft.ADDITIVES) t.get(CatalystShopColumn.KEY + "additive." + id);
        for (String key : List.of("refusal", "waiting", "ready", "copy.none", "test.none", "test.running", "test.done", "test.broken", "regenerate.empty",
                "regenerate.blank", "regenerate.input", "input", "output", "inventory", "support.none", "name"))
            t.get(CatalystShopColumn.KEY + key);
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /** Every image size the screen takes, its width from the least to the design size, at the least and the design height. */
    static List<int[]> sizes() {
        var out = new ArrayList<int[]>();
        for (int h : new int[]{CatalystShopColumn.LEAST_HEIGHT, CatalystShopColumn.HEIGHT})
            for (int w = CatalystShopColumn.LEAST_WIDTH; w <= CatalystShopColumn.WIDTH; w++) out.add(new int[]{w, h});
        return out;
    }

    @Test
    void everyPageFitsAndKeepsItsWidgetsAtEverySize() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var all = pages(t);
        for (int[] size : sizes())
            for (var states : all) {
                var page = pageOf(states.getFirst());
                var area = CatalystShopColumn.area(page, size[0], size[1]);
                assertTrue(area.w() > 60 && area.h() > 40, page + " at " + size[0] + ": " + area);
                // The width the screen places at: the bar's room kept in every state (CatalystShopColumn.tallest).
                for (int width : new int[]{CatalystShopColumn.width(area)}) {
                    List<Column.Placed> first = null;
                    for (var shown : states) {
                        var column = Column.place(shown.rows(), 0, 0, width, M, Column.Metrics.COMPACT);
                        String what = page + " at " + size[0] + "x" + size[1] + ", " + width + " px";
                        for (var placed : column.rows()) {
                            assertTrue(placed.rect().right() <= width, what + ": a row out of the column " + placed.row());
                            for (var text : placed.texts()) assertTrue(M.width(text) <= placed.rect().w(), what + ": a text cut: " + text);
                            var slots = new ArrayList<>(placed.slots().values());
                            for (int i = 0; i < slots.size(); i++) {
                                var r = slots.get(i);
                                assertTrue(r.x() >= 0 && r.right() <= width, what + ": a widget out of the column " + r + " in " + placed.row());
                                for (int j = i + 1; j < slots.size(); j++) {
                                    var q = slots.get(j);
                                    assertFalse(r.x() < q.right() && q.x() < r.right() && r.y() < q.bottom() && q.y() < r.bottom(),
                                            what + ": two widgets overlap " + r + " " + q + " in " + placed.row());
                                }
                            }
                        }
                        inLine(shown.rows(), width, what);
                        // Every row above the ones whose length varies (the saved designs' list, then the last row) keeps its slots.
                        if (first == null) first = column.rows();
                        else {
                            int fixed = fixedRows(first, t), here = fixedRows(column.rows(), t);
                            assertEquals(fixed, here, what);
                            for (int i = 0; i < fixed; i++)
                                assertEquals(first.get(i).slots(), column.rows().get(i).slots(), what + ": a widget moved, row " + i);
                        }
                    }
                }
            }
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /** The placed rows before the saved designs' group, else before the last row. */
    private static int fixedRows(List<Column.Placed> rows, HeatControlColumn.Texts t) {
        String saved = t.get(CatalystShopColumn.KEY + "group.saved");
        for (int i = 0; i < rows.size(); i++)
            if (rows.get(i).row() instanceof Column.Group g && g.title().equals(saved)) return i;
        return rows.size() - 1;
    }

    private static CatalystShopColumn.Page pageOf(CatalystShopColumn.Shown shown) {
        if (shown.primary() != null) return CatalystShopColumn.Page.DESIGN;
        var group = (Column.Group) shown.rows().getFirst();
        var keys = new ArrayList<String>();
        for (var r : group.rows()) if (r instanceof Column.Buttons b) b.buttons().forEach(x -> keys.add(x.key()));
        if (keys.contains("run")) return CatalystShopColumn.Page.TEST;
        if (keys.contains("make")) return CatalystShopColumn.Page.MAKE;
        return CatalystShopColumn.Page.REGENERATE;
    }

    /** Within each group, the boxes of its entries and readings stand at one x. */
    private static void inLine(List<Column.Row> rows, int width, String what) {
        for (var row : rows) {
            if (!(row instanceof Column.Group g)) continue;
            var placed = Column.place(List.of(g), 0, 0, width, M, Column.Metrics.COMPACT);
            Integer x = null;
            for (var p : placed.rows()) {
                String key = p.row() instanceof Column.Field f ? f.key() : p.row() instanceof Column.Reading r ? r.key() : p.row() instanceof Column.Setting s ? s.key() : null;
                if (key == null || p.slots().get(key) == null) continue;
                int boxX = p.slots().get(key).x();
                if (x == null) x = boxX;
                assertEquals(x, boxX, what + ": a box out of line in " + g.title() + ": " + key);
            }
        }
    }

    @Test
    void anEditorSeesKeysToPressAndAReaderNone() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var editor = shown(design(true, true, false, false), List.of(), t);
        var reader = shown(design(true, false, false, false), List.of(), t);
        assertEquals(List.of("close", "copy", "save"), editor.footer().stream().map(Column.Button::key).toList());
        assertEquals("save", editor.primary());
        assertTrue(editor.footer().stream().allMatch(Column.Button::active), "an editor's draft that checks: every key");
        assertEquals(List.of(true, false, false), reader.footer().stream().map(Column.Button::active).toList(), "a reader only closes");
        assertFalse(shown(design(false, true, false, false), List.of(), t).footer().getLast().active(), "a refused draft is not saved");
        for (var row : reader.rows())
            if (row instanceof Column.Group g) for (var r : g.rows()) {
                if (r instanceof Column.Buttons b) assertTrue(b.buttons().stream().noneMatch(Column.Button::active), "a reader presses nothing: " + b);
                if (r instanceof Column.Selector s) assertFalse(s.on().active() || s.off().active(), "a reader turns nothing");
                if (r instanceof Column.Choice c) assertNull(c.action(), "a reader picks nothing");
            }
        var references = ((Column.Group) editor.rows().getLast()).rows().stream().map(r -> ((Column.Choice) r).action()).toList();
        assertEquals(CATALOG.catalysts().designs().keySet().stream().map(id -> "reference:" + id).toList(), references, "every reference design of the catalog is offered");
        var make = CatalystShopColumn.make(new CatalystShopColumn.Make("Nickel-molybdenum 1994", "1", CatalystDesign.Delivery.OXIDE, true, true, "Waiting", true, false), t);
        var makeKey = ((Column.Buttons) ((Column.Group) make.rows().getFirst()).rows().get(1)).buttons().getFirst();
        assertFalse(makeKey.active(), "a press waiting for its answer is not pressed again");
        var readerMake = (Column.Group) CatalystShopColumn.make(new CatalystShopColumn.Make("Nickel-molybdenum 1994", "1", CatalystDesign.Delivery.OXIDE, false, false, "", false, false), t)
                .rows().getFirst();
        assertInstanceOf(Column.Reading.class, readerMake.rows().get(0), "a reader types no count");
        assertEquals(t.get(CatalystShopColumn.KEY + "delivery.oxide"), ((Column.Line) readerMake.rows().getLast()).text(), "the draft's own delivery is what is made");
    }

    @Test
    void theSlotsFitTheSmallestScreen() {
        assertTrue(CatalystShopGeometry.BOTTOM <= CatalystShopColumn.LEAST_HEIGHT - 35, "the hotbar above the footer's divider: " + CatalystShopGeometry.BOTTOM);
        assertTrue(CatalystShopColumn.CONTROLS_X + 100 <= CatalystShopColumn.LEAST_WIDTH - 10, "the controls' column beside the inventory");
        assertTrue(CatalystShopGeometry.TOP >= 47, "under the tabs");
        assertEquals(CatalystShopColumn.WIDTH, CatalystShopColumn.imageWidth(2000));
        assertEquals(CatalystShopColumn.LEAST_WIDTH, CatalystShopColumn.imageWidth(320));
        assertEquals(CatalystShopColumn.LEAST_HEIGHT, CatalystShopColumn.imageHeight(240));
        assertTrue(CatalystShopColumn.compact(CatalystShopColumn.LEAST_WIDTH), "the smallest screen shares one pane");
        assertFalse(CatalystShopColumn.compact(CatalystShopColumn.WIDTH), "the design size shows the glass beside the column");
        for (int width : new int[]{CatalystShopColumn.LEAST_WIDTH, CatalystShopColumn.WIDTH}) {
            var glass = CatalystShopColumn.glass(width, CatalystShopColumn.LEAST_HEIGHT);
            assertTrue(glass.w() >= CatalystShopColumn.GLASS_LEAST && glass.right() <= width - 10, width + ": " + glass);
        }
    }

    @Test
    void theDraftReadsEveryCatalogDesignBackAndRefusesByField() {
        for (var record : CATALOG.catalysts().designs().values()) {
            var draft = CatalystShopDraft.of(record.design());
            assertEquals(record.design(), draft.design(CATALOG.catalysts()), record.id() + ": a copied design reads back equal, so its items stack");
        }
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var draft = CatalystShopDraft.of(reference());
        draft.set("size", "abc");
        var refused = assertThrows(CatalystShopDraft.Refusal.class, () -> draft.design(CATALOG.catalysts()));
        assertEquals(List.of("number", "size"), List.of(refused.key, refused.label));
        assertEquals("Size: a number, not abc", refused.text(t));
        draft.set("size", "0.8");
        assertEquals(CatalystDesign.SMALLEST_SIZE, draft.design(CATALOG.catalysts()).sizeMetres(), "a bound typed as shown is the bound");
        draft.set("pore", "80");
        refused = assertThrows(CatalystShopDraft.Refusal.class, () -> draft.design(CATALOG.catalysts()));
        assertEquals("Pore diameter: 3 to 50 nm, not 80", refused.text(t));
        draft.set("pore", "9");
        draft.set("metal:molybdenum", "39");
        assertEquals("oxides", assertThrows(CatalystShopDraft.Refusal.class, () -> draft.design(CATALOG.catalysts())).key);
        draft.set("metal:molybdenum", "");
        draft.set("metal:nickel", "0");
        assertEquals("Load at least one metal", assertThrows(CatalystShopDraft.Refusal.class, () -> draft.design(CATALOG.catalysts())).text(t));
        draft.set("name", "");
        assertEquals("name", assertThrows(CatalystShopDraft.Refusal.class, () -> draft.design(CATALOG.catalysts())).key);
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /** A recording canvas: the fills' corners and the texts' places. */
    private static final class Recording implements Canvas {
        final List<int[]> fills = new ArrayList<>();

        @Override public Measure measure() {
            return M;
        }

        @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
            fills.add(new int[]{x0, y0, x1, y1});
        }

        @Override public void text(String text, int x, int y, int argb) {
            fills.add(new int[]{x, y, x + M.width(text), y + 8});
        }

        @Override public void text(String text, float x, float y, float scale, int argb) {
            text(text, (int) x, (int) y, argb);
        }

        @Override public void clip(Rect area) {
        }

        @Override public void unclip() {
        }
    }

    @Test
    void theGlassDrawsInsideItsBoxForEveryForm() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var d = reference();
        for (int[] size : sizes())
            for (var form : CatalystDesign.Form.values())
                for (double pore : new double[]{3e-9, 8e-9, 50e-9}) {
                    var design = new CatalystDesign(d.name(), form, d.sizeMetres(), d.lengthRatio(), d.support(), d.poreVolume(), pore, d.macroporeShare(),
                            d.loadings(), d.additives(), d.preparation(), d.zeolite(), d.delivery(), d.texture());
                    var pellet = Pellet.of(design, CATALOG.catalysts());
                    var glass = CatalystShopColumn.glass(size[0], size[1]);
                    var inside = new Rect(glass.x() + 1, glass.y() + 1, glass.w() - 2 - ScrollView.BAR, glass.h() - 2);
                    var band = PelletGlass.drawings(inside);
                    var c = new Recording();
                    PelletGlass.drawings(c, band, PelletGlass.of(pellet, pellet, .3, t));
                    for (var f : c.fills)
                        assertTrue(f[0] >= band.x() && f[2] <= band.right() && f[1] >= band.y() && f[3] <= band.bottom() + 2,
                                form + " at " + pore + " m, " + size[0] + ": " + Arrays.toString(f) + " out of " + band);
                }
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }
}
