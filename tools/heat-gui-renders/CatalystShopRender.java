import com.wormzjl.icheme.client.gui.common.CatalystShopColumn;
import com.wormzjl.icheme.client.gui.common.CatalystShopDraft;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.PelletGlass;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.CatalystTrial;
import com.wormzjl.icheme.world.inventory.CatalystShopGeometry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The catalyst shop's screen as the game builds it (batch 2026-12-12-catalyst-item-shop, C2; option A of
 * CATALYST_SCREENS_PLAN.md 3.2): the shipped door columns ({@link CatalystShopColumn}), glass ({@link PelletGlass}) and slot
 * places ({@link CatalystShopGeometry}) of the four pages, at 464 by 254, at 435 by 240 (the narrowest with the glass beside
 * the column) and at the 320 by 240 window (304 by 224), light and dark. The Test page's numbers are the reference catalyst's in {@code CatalystTrialTest}'s run; the items in the slots are
 * the game's and are not drawn.
 */
final class CatalystShopRender {
    private static final String PREFIX = "catalyst-shop-built-";
    private static final HeatControlColumn.Texts T = (key, a) -> HeatDiagramRender.tr("gui.icheme." + key, a);
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();

    private CatalystShopRender() {}

    /**
     * One sheet: what the page shows, and on a compact screen whether its pane shows the glass (the Pellet or Results key)
     * rather than the door's entries. Design is tested (the reach drawn), Untested before any run.
     */
    enum Case {
        DESIGN(false), DESIGN_GLASS(true), UNTESTED_GLASS(true), DESIGN_PICKING(false), TEST_RUNNING(false), TEST_DONE(true), MAKE(false), MAKE_WAITING(false),
        REGENERATE(false);

        final boolean glass;

        Case(boolean glass) {
            this.glass = glass;
        }
    }

    static List<GuiPrototypes.Prototype> sheets() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        // The design size, the narrowest screen with the glass beside the column, and the 320 by 240 window (304 by 224).
        int beside = 10 + CatalystShopColumn.COLUMN + 15 + CatalystShopColumn.GLASS_LEAST + 10;
        for (int[] size : new int[][]{{CatalystShopColumn.WIDTH, CatalystShopColumn.HEIGHT}, {beside, 240}, {CatalystShopColumn.LEAST_WIDTH, CatalystShopColumn.LEAST_HEIGHT}})
            for (var c : Case.values()) {
                String name = PREFIX + c.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-') + "-" + size[0] + "x" + size[1];
                if (c.glass && !CatalystShopColumn.compact(size[0]) && c != Case.TEST_DONE && c != Case.UNTESTED_GLASS) continue;
                out.add(new GuiPrototypes.Prototype(name, size[0], size[1], (d, s) -> draw(d, c), c == Case.DESIGN || c == Case.DESIGN_PICKING || c.glass));
            }
        return out;
    }

    private static CatalystDesign reference() {
        return CATALOG.catalysts().designs().get("nickel_molybdenum_1994").design();
    }

    private static List<CatalystShopColumn.Entry> entries(List<String> ids, String prefix) {
        return ids.stream().map(id -> new CatalystShopColumn.Entry(id, T.get(CatalystShopColumn.KEY + prefix + id))).toList();
    }

    private static CatalystShopColumn.Page page(Case c) {
        return switch (c) {
            case DESIGN, DESIGN_GLASS, UNTESTED_GLASS, DESIGN_PICKING -> CatalystShopColumn.Page.DESIGN;
            case TEST_RUNNING, TEST_DONE -> CatalystShopColumn.Page.TEST;
            case MAKE, MAKE_WAITING -> CatalystShopColumn.Page.MAKE;
            case REGENERATE -> CatalystShopColumn.Page.REGENERATE;
        };
    }

    /** The reference catalyst's three outcomes, as CatalystTrialTest's run of 2026-12-21 printed them (the bed held at each feed's temperature). */
    static final List<CatalystTrial.Outcome> DONE = List.of(
            new CatalystTrial.Tested(TrialNumbers.DIESEL[0], TrialNumbers.DIESEL[1], Double.NaN, TrialNumbers.DIESEL[2], TrialNumbers.DIESEL[3], TrialNumbers.DIESEL[4], Double.NaN, ""),
            new CatalystTrial.Tested(TrialNumbers.GAS_OIL[0], TrialNumbers.GAS_OIL[1], TrialNumbers.GAS_OIL[5], TrialNumbers.GAS_OIL[2], TrialNumbers.GAS_OIL[3], TrialNumbers.GAS_OIL[4], Double.NaN, ""),
            new CatalystTrial.Tested(TrialNumbers.RESIDUE[0], TrialNumbers.RESIDUE[1], TrialNumbers.RESIDUE[5], TrialNumbers.RESIDUE[2], TrialNumbers.RESIDUE[3], TrialNumbers.RESIDUE[4], Double.NaN, ""));

    /** The numbers of the run: sulfur, nitrogen, free metal effectiveness, sulfur after 2000 h, hours to the pore mouths' plug, metals removed. */
    static final class TrialNumbers {
        static final double[] DIESEL = {.95529, .83681, .90987, .90454, Double.NaN, Double.NaN};
        static final double[] GAS_OIL = {.91794, .71303, .75965, .86361, Double.NaN, Double.NaN};
        static final double[] RESIDUE = {.98245, .93050, .67190, .94264, 11000, .73349};
    }

    static void draw(GuiPrototypes.Door d, Case c) {
        var page = page(c);
        var draft = CatalystShopDraft.of(reference());
        var pellet = Pellet.of(reference(), CATALOG.catalysts());
        d.skin.page(d.c, new Rect(0, 0, d.w, d.h));
        d.title(HeatDiagramRender.tr("block.icheme.catalyst_shop"), 18);
        var pages = CatalystShopColumn.Page.values();
        var tabs = FluidGuiLayout.tabs(d.w, pages.length);
        for (int i = 0; i < pages.length; i++)
            d.skin.button(d.c, new Rect(tabs.get(i).x(), 29, tabs.get(i).width(), 18), T.get(CatalystShopColumn.KEY + "page." + pages[i].key()),
                    pages[i] == page ? Skin.Press.CURRENT : Skin.Press.REST, false);
        boolean picking = c == Case.DESIGN_PICKING;
        boolean compact = CatalystShopColumn.compact(d.w) && !page.slots();
        boolean doorShown = !compact || !c.glass, glassShown = !page.slots() && (!compact || c.glass);
        String refusal = "";
        if (picking) {
            // The page's own refusal for a pore typed out of its range.
            var wide = CatalystShopDraft.of(reference());
            wide.set("pore", "80");
            try {
                wide.design(CATALOG.catalysts());
            } catch (CatalystShopDraft.Refusal r) {
                refusal = r.text(T);
            }
        }
        var shown = switch (page) {
            case DESIGN -> CatalystShopColumn.design(new CatalystShopColumn.Design(draft.form, T.get(CatalystShopColumn.KEY + "support.gamma_alumina"), false,
                    List.of(), false, false, entries(draft.metals, "phase."), picking, entries(List.of("cobalt", "palladium", "platinum", "tungsten"), "phase."),
                    entries(draft.additives, "additive."), false, entries(List.of("boron", "fluorine"), "additive."), draft.preparation, draft.delivery, refusal.isEmpty(), true,
                    draft.text("name")), List.of(draft.text("name"), "Residue, second bed"), CATALOG.catalysts().designs().entrySet().stream()
                    .map(r -> new CatalystShopColumn.Entry(r.getKey(), r.getValue().design().name())).toList(), T);
            case TEST -> CatalystShopColumn.test(new CatalystShopColumn.Test(CatalystTrial.Feed.DIESEL, c == Case.TEST_DONE), T);
            case MAKE -> CatalystShopColumn.make(new CatalystShopColumn.Make(reference().name(), "16", CatalystDesign.Delivery.PRESULFIDED, true, true,
                    c == Case.MAKE_WAITING ? T.get(CatalystShopColumn.KEY + "waiting") : HeatDiagramRender.tr("message.icheme.catalyst_shop.made"),
                    c == Case.MAKE_WAITING, false), T);
            case REGENERATE -> CatalystShopColumn.regenerate(new CatalystShopColumn.Regenerate(T.get(CatalystShopColumn.KEY + "regenerate.input", reference().name()), true,
                    "", false, false), T);
        };
        Map<String, String> drafts = new HashMap<>();
        for (String k : List.of("name", "size", "ratio", "volume", "pore", "macro")) drafts.put(k, draft.text(k));
        for (String m : draft.metals) drafts.put("metal:" + m, draft.text("metal:" + m));
        for (String a : draft.additives) drafts.put("additive:" + a, draft.text("additive:" + a));
        if (picking) drafts.put("pore", "80");
        drafts.put("count", "16");
        var area = CatalystShopColumn.area(page, d.w, d.h);
        if (page.slots()) {
            d.skin.group(d.c, new Rect(CatalystShopGeometry.INPUT_X, CatalystShopGeometry.TOP, CatalystShopGeometry.GROUP_WIDTH, CatalystShopGeometry.GROUP_HEIGHT),
                    List.of(T.get(CatalystShopColumn.KEY + "input")));
            d.skin.group(d.c, new Rect(CatalystShopGeometry.OUTPUT_X, CatalystShopGeometry.TOP, CatalystShopGeometry.GROUP_WIDTH, CatalystShopGeometry.GROUP_HEIGHT),
                    List.of(T.get(CatalystShopColumn.KEY + "output")));
            for (int i = 0; i < 38; i++)
                d.skin.slot(d.c, new Rect(CatalystShopGeometry.x(i), CatalystShopGeometry.y(i), CatalystShopGeometry.SLOT, CatalystShopGeometry.SLOT));
            d.skin.text(d.c, T.get(CatalystShopColumn.KEY + "inventory"), CatalystShopGeometry.INPUT_X + 2, CatalystShopGeometry.INVENTORY, Palette.MUTED);
            d.skin.vDivider(d.c, CatalystShopColumn.CONTROLS_X - 5, CatalystShopGeometry.TOP, d.h - 40);
        } else {
            String message = !refusal.isEmpty() ? refusal : switch (c) {
                case DESIGN -> HeatDiagramRender.tr("message.icheme.catalyst_shop.saved");
                case TEST_RUNNING -> T.get(CatalystShopColumn.KEY + "test.running", 2, 3);
                case TEST_DONE -> T.get(CatalystShopColumn.KEY + "test.done");
                default -> T.get(CatalystShopColumn.KEY + "ready", reference().name());
            };
            d.skin.status(d.c, CatalystShopColumn.display(d.w), d.m.cut(message, CatalystShopColumn.display(d.w).w()), refusal.isEmpty() && c != Case.TEST_RUNNING ? Palette.MUTED : Palette.WARN);
            var glass = CatalystShopColumn.glass(d.w, d.h);
            if (compact) {
                var keys = CatalystShopColumn.showKeys(d.w);
                String glassKey = page == CatalystShopColumn.Page.DESIGN ? "show.pellet" : "show.results";
                d.skin.button(d.c, keys.get(0), T.get(CatalystShopColumn.KEY + "show.entries"), c.glass ? Skin.Press.REST : Skin.Press.CURRENT, false);
                d.skin.button(d.c, keys.get(1), T.get(CatalystShopColumn.KEY + glassKey), c.glass ? Skin.Press.CURRENT : Skin.Press.REST, false);
            } else d.skin.vDivider(d.c, glass.x() - 2, FluidGuiLayout.DOOR_TOP, d.h - FluidGuiLayout.DOOR_FOOT);
            if (glassShown) {
                d.well(glass);
                glass(d, glass, page, pellet, c);
            }
        }
        if (doorShown) GuiPrototypes.doorColumn(d, shown.rows(), area, drafts, d.w + " " + c);
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - 35);
        int x = 10;
        for (var spec : shown.footer()) {
            int w = Math.max(50, d.m.width(spec.text()) + 14);
            d.skin.button(d.c, new Rect(x, d.h - 27, w, 18), spec.text(),
                    !spec.active() ? Skin.Press.OFF : spec.key().equals(shown.primary()) ? Skin.Press.PRIMARY : Skin.Press.REST, false);
            x += w + 6;
        }
    }

    static void glass(GuiPrototypes.Door d, Rect glass, CatalystShopColumn.Page page, Pellet pellet, Case c) {
        var inside = new Rect(glass.x() + 1, glass.y() + 1, glass.w() - 2 - ScrollView.BAR, glass.h() - 2);
        var view = new ScrollView();
        if (page == CatalystShopColumn.Page.DESIGN) {
            var in = PelletGlass.of(pellet, pellet, c == Case.UNTESTED_GLASS ? Double.NaN : TrialNumbers.RESIDUE[2], T);
            PelletGlass.drawings(d.c, PelletGlass.drawings(inside), in);
            var table = PelletGlass.table(inside);
            int h = PelletGlass.table(d.c, table, in, 0, false);
            view.layout(table, glass.right() - ScrollView.BAR - 1, h);
            if (d.end) view.scrollTo(view.max());
            d.c.clip(table);
            PelletGlass.table(d.c, table, in, view.offset(), true);
            d.c.unclip();
        } else {
            var outcomes = c == Case.TEST_DONE ? DONE : Arrays.asList(DONE.get(0), null, null);
            var entries = PelletGlass.entries(outcomes, c == Case.TEST_RUNNING, "", T);
            int h = PelletGlass.test(d.c, inside, entries, 0, false);
            view.layout(inside, glass.right() - ScrollView.BAR - 1, h);
            if (d.end) view.scrollTo(view.max());
            d.c.clip(inside);
            PelletGlass.test(d.c, inside, entries, view.offset(), true);
            d.c.unclip();
        }
        view.drawBar(d.c, d.skin);
    }
}
