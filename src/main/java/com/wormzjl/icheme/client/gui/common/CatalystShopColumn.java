package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.reactor.CatalystTrial;
import com.wormzjl.icheme.world.inventory.CatalystShopGeometry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * The catalyst shop's door (batch 2026-12-12-catalyst-item-shop, C2.2 to C2.4; CATALYST_SCREENS_PLAN.md 3, option A): the
 * frame's places and the rows of its four pages, Design, Test, Make and Regenerate, with no Minecraft class, so the gates
 * and the render tool place the rows the screen draws. The Design and Test pages put the door column at the left and the
 * glass ({@link PelletGlass}) at the right; the Make and Regenerate pages put the shop's two slots and the player's
 * inventory at the left ({@link CatalystShopGeometry}: container slots stand where the menu placed them, so they keep one
 * place at every window) and the door column at the right of them. What the shop says (a refusal, a wait, an answer, a test's
 * progress) stands on the message display over the door on Design and Test, where it is in view wherever the column is
 * scrolled, and on the column's last row on Make and Regenerate, which have no display. On a screen under {@link #compact} width the Design and Test
 * pages show the column or the glass, one at a time behind two keys.
 */
public final class CatalystShopColumn {
    private CatalystShopColumn() {
    }

    /** The keys' prefix under {@code gui.icheme.}. */
    public static final String KEY = "catalyst_shop.";
    /** The design size, and the smallest the screen takes (a 320 by 240 GUI window less its margins). */
    public static final int WIDTH = 464, HEIGHT = 254, LEAST_WIDTH = 304, LEAST_HEIGHT = 224;
    /** The door column's width on the Design and Test pages, and its top. */
    public static final int COLUMN = 190, TOP = FluidGuiLayout.DOOR_TOP;
    /**
     * The glass's least width beside the door column: the pellet (62 px), its gap and the pore with its widest label,
     * "Sulfur compound 0.8 nm" (about 130 px), inside the well and its bar. A narrower screen shows the two in one pane.
     */
    public static final int GLASS_LEAST = 216, SHOW_KEYS = 18;
    /** The column of the Make and Regenerate pages: from the slots' right, under the tabs. */
    public static final int CONTROLS_X = CatalystShopGeometry.INVENTORY_RIGHT + 10, CONTROLS_TOP = CatalystShopGeometry.TOP;

    /** The screen's width in a window {@code width} GUI px wide: the design width where it fits, never under {@link #LEAST_WIDTH}. */
    public static int imageWidth(int width) {
        return Math.max(LEAST_WIDTH, Math.min(WIDTH, width - 16));
    }

    /** The screen's height in a window {@code height} GUI px high. */
    public static int imageHeight(int height) {
        return Math.max(LEAST_HEIGHT, Math.min(HEIGHT, height - 16));
    }

    /** The shop's pages, as its tabs order them. */
    public enum Page {
        DESIGN, TEST, MAKE, REGENERATE;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Whether the page shows the shop's slots and the player's inventory. */
        public boolean slots() {
            return this == MAKE || this == REGENERATE;
        }
    }

    /** What the shop makes, chosen in the title strip on every page: catalyst or an adsorbent ({@link AdsorbentShopColumn}). */
    public enum Product {
        CATALYST(Page.DESIGN, Page.TEST, Page.MAKE, Page.REGENERATE), ADSORBENT(Page.DESIGN, Page.TEST, Page.MAKE);

        private final List<Page> pages;

        Product(Page... pages) {
            this.pages = List.of(pages);
        }

        /** The product's pages, as its tabs order them. */
        public List<Page> pages() {
            return pages;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * The product keys on the title strip of a screen {@code width} wide, right of its {@code plate}, as wide as their texts
     * ask, in {@link Product} order; where they do not both fit before the help key, each half the room.
     */
    public static List<Rect> productKeys(int width, Rect plate, HeatControlColumn.Texts t, com.wormzjl.icheme.client.gui.common.kit.Measure m) {
        int x = plate.right() + TitleStrip.GAP, room = TitleStrip.keys(width, 2).getLast().x() - TitleStrip.GAP - x;
        int[] w = new int[Product.values().length];
        for (var p : Product.values()) w[p.ordinal()] = m.width(t.get(KEY + "product." + p.key())) + 10;
        if (w[0] + Column.BUTTON_GAP + w[1] > room) w[0] = w[1] = (room - Column.BUTTON_GAP) / 2;
        return List.of(new Rect(x, TitleStrip.TOP, w[0], TitleStrip.HEIGHT), new Rect(x + w[0] + Column.BUTTON_GAP, TitleStrip.TOP, w[1], TitleStrip.HEIGHT));
    }

    /**
     * Whether a screen {@code width} wide shows the Design and Test pages' door and glass in one pane, one at a time behind
     * two keys ({@link #showKeys}): where the glass beside the column would be under {@link #GLASS_LEAST} px, as the
     * equipment Overviews share a pane at compact widths.
     */
    public static boolean compact(int width) {
        return width < 10 + COLUMN + 15 + GLASS_LEAST + 10;
    }

    /** The door column's area on {@code page} of a screen {@code width} by {@code height}. */
    public static Rect area(Page page, int width, int height) {
        if (page.slots()) return new Rect(CONTROLS_X, CONTROLS_TOP, width - CONTROLS_X - 10, height - 40 - CONTROLS_TOP);
        if (compact(width)) return new Rect(10, TOP + SHOW_KEYS, width - 20, height - FluidGuiLayout.DOOR_FOOT - TOP - SHOW_KEYS);
        return new Rect(10, TOP, COLUMN, height - FluidGuiLayout.DOOR_FOOT - TOP);
    }

    /** The glass of the Design and Test pages: beside the column, or in its place on a compact screen. */
    public static Rect glass(int width, int height) {
        if (compact(width)) return new Rect(10, TOP + SHOW_KEYS - 2, width - 20, height - 50 - TOP - SHOW_KEYS + 2);
        int x = 10 + COLUMN + 15;
        return new Rect(x, 72, width - x - 10, height - 50 - 72);
    }

    /**
     * The rows the door lays its view for: {@code rows} and a gap as tall as the view, so the bar's room is kept in every
     * state and a press, a wait or an answer never narrows the column under its widgets.
     */
    public static List<Column.Row> tallest(List<Column.Row> rows, Rect area) {
        var out = new ArrayList<Column.Row>(rows);
        out.add(new Column.Gap(area.h() + 1));
        return out;
    }

    /** The width the door's rows are placed at in {@code area}: less the bar's room, which {@link #tallest} keeps. */
    public static int width(Rect area) {
        return area.w() - com.wormzjl.icheme.client.gui.common.kit.ScrollView.BAR - 4;
    }

    /** A compact screen's two keys over the pane: the door's entries, then the glass. */
    public static List<Rect> showKeys(int width) {
        int w = (width - 20 - 4) / 2;
        return List.of(new Rect(10, TOP - 1, w, 15), new Rect(10 + w + 4, TOP - 1, width - 20 - w - 4, 15));
    }

    /** The message display, on the Design and Test pages: the draft's refusal, a wait, an answer or a test's progress. */
    public static Rect display(int width) {
        return new Rect(10, 59, width - 20, 9);
    }

    /** A loaded phase or an additive on the Design page: its key after {@code metal:} or {@code additive:}, and its label. */
    public record Entry(String id, String label) {
    }

    /**
     * What the Design page shows: the form; the support's label, whether the supports are listed to pick from (with their ids
     * and labels) and whether it carries a zeolite; whether the texture is the finished catalyst's; the loaded phases and the
     * phases that may be added (listed while {@code pickingMetal}); the additives shown and those that may be added (listed
     * while {@code pickingAdditive}); the preparation and the delivery; whether the draft reads and checks; whether the
     * player may edit; the draft's name.
     */
    public record Design(CatalystDesign.Form form, String support, boolean pickingSupport, List<Entry> supports, boolean zeolite, boolean finished,
                         List<Entry> metals, boolean pickingMetal, List<Entry> addableMetals, List<Entry> additives, boolean pickingAdditive,
                         List<Entry> addableAdditives, CatalystDesign.Preparation preparation, CatalystDesign.Delivery delivery, boolean valid, boolean editable,
                         String name) {
        public Design {
            supports = List.copyOf(supports);
            metals = List.copyOf(metals);
            addableMetals = List.copyOf(addableMetals);
            additives = List.copyOf(additives);
            addableAdditives = List.copyOf(addableAdditives);
        }
    }

    /** A page's rows and its footer's push buttons, left to right (the last the confirming one where it confirms). */
    public record Shown(List<Column.Row> rows, List<Column.Button> footer, @Nullable String primary) {
        public Shown {
            rows = List.copyOf(rows);
            footer = List.copyOf(footer);
        }
    }

    /** The footer's push buttons of {@code shown} on a screen {@code height} high, left to right, each as wide as its text asks. */
    public static List<Rect> footer(Shown shown, int height, com.wormzjl.icheme.client.gui.common.kit.Measure m) {
        var out = new ArrayList<Rect>();
        int x = 10;
        for (var spec : shown.footer()) {
            int w = Math.max(50, m.width(spec.text()) + 14);
            out.add(new Rect(x, height - 27, w, 18));
            x += w + 6;
        }
        return out;
    }

    private static Column.Button position(String key, String text, boolean current, boolean editable, @Nullable String hint) {
        return new Column.Button(key, text, editable && !current, hint, current);
    }

    private static Column.Button push(String key, boolean active, HeatControlColumn.Texts t) {
        return new Column.Button(key, t.get(KEY + key), active, t.get(KEY + key + ".hint"));
    }

    private static Column.Field field(String key, String label, String unit, HeatControlColumn.Texts t) {
        return new Column.Field(key, t.get(KEY + label), unit, t.get(KEY + label + ".hint"));
    }

    /** The close key every page's footer starts with. */
    static Column.Button close(HeatControlColumn.Texts t) {
        return new Column.Button("close", t.get(KEY + "close"), true, null);
    }

    /**
     * The Design page: the draft's name, form, support, texture, metals, additives and preparation; then the shop's saved
     * designs ({@code saved}, their names in order: a press loads one into the draft, Delete removes the one the draft is
     * named as), under the widgets since the list's length varies; last the catalog's reference designs ({@code references}, by
     * record id), which a press loads the same way: the designs the simulator's reactor offers too.
     */
    public static Shown design(Design in, List<String> saved, List<Entry> references, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        boolean e = in.editable();
        rows.add(new Column.Group(t.get(KEY + "group.name"), t.get(KEY + "group.name.hint"), List.of(new Column.Wide("name", t.get(KEY + "name.hint")))));
        var forms = new ArrayList<Column.Button>();
        for (var form : CatalystDesign.Form.values()) {
            String k = form.name().toLowerCase(Locale.ROOT);
            forms.add(position("form:" + k, t.get(KEY + "form." + k), form == in.form(), e, t.get(KEY + "form." + k + ".hint")));
        }
        rows.add(new Column.Group(t.get(KEY + "group.form"), t.get(KEY + "group.form.hint"), List.of(new Column.Buttons(forms.subList(0, 3)),
                new Column.Buttons(forms.subList(3, 5)), field("size", "size", "mm", t), field("ratio", "ratio", "", t))));
        var support = new ArrayList<Column.Row>();
        support.add(new Column.Choice(in.support(), t.get(KEY + "support.hint"), in.pickingSupport(), e ? "supports" : null));
        if (in.pickingSupport()) for (var s : in.supports()) support.add(new Column.Choice(s.label(), null, false, e ? "support:" + s.id() : null));
        if (in.zeolite()) {
            support.add(field("zeolite_share", "zeolite_share", "%", t));
            support.add(field("zeolite_ratio", "zeolite_ratio", "", t));
        }
        rows.add(new Column.Group(t.get(KEY + "group.support"), t.get(KEY + "group.support.hint"), support));
        var texture = new ArrayList<Column.Row>(List.of(field("volume", "volume", "cm³/g", t), field("pore", "pore", "nm", t), field("macro", "macro", "%", t)));
        if (in.finished()) texture.add(new Column.Line(t.get(KEY + "texture.finished"), Palette.MUTED));
        rows.add(new Column.Group(t.get(KEY + "group.texture"), t.get(in.finished() ? KEY + "group.texture.finished.hint" : KEY + "group.texture.hint"), texture));
        var metals = new ArrayList<Column.Row>();
        for (var m : in.metals()) metals.add(new Column.Field("metal:" + m.id(), m.label(), "wt%", t.get(KEY + "metal.hint")));
        metals.add(new Column.Buttons(List.of(push("add_metal", e && !in.addableMetals().isEmpty(), t))));
        if (in.pickingMetal()) for (var m : in.addableMetals()) metals.add(new Column.Choice(m.label(), null, false, e ? "phase:" + m.id() : null));
        rows.add(new Column.Group(t.get(KEY + "group.metals"), t.get(KEY + "group.metals.hint"), metals));
        var additives = new ArrayList<Column.Row>();
        for (var a : in.additives()) additives.add(new Column.Field("additive:" + a.id(), a.label(), "wt%", t.get(KEY + "additive.hint")));
        additives.add(new Column.Buttons(List.of(push("add_additive", e && !in.addableAdditives().isEmpty(), t))));
        if (in.pickingAdditive()) for (var a : in.addableAdditives()) additives.add(new Column.Choice(a.label(), null, false, e ? "additive:" + a.id() : null));
        rows.add(new Column.Group(t.get(KEY + "group.additives"), t.get(KEY + "group.additives.hint"), additives));
        boolean chelated = in.preparation() == CatalystDesign.Preparation.CHELATED, presulfided = in.delivery() == CatalystDesign.Delivery.PRESULFIDED;
        rows.add(new Column.Group(t.get(KEY + "group.preparation"), t.get(KEY + "group.preparation.hint"), List.of(
                new Column.Selector(t.get(KEY + "preparation"), position("prep:standard", t.get(KEY + "prep.standard"), !chelated, e, t.get(KEY + "prep.standard.hint")),
                        position("prep:chelated", t.get(KEY + "prep.chelated"), chelated, e, t.get(KEY + "prep.chelated.hint"))),
                new Column.Selector(t.get(KEY + "delivery"), position("delivery:oxide", t.get(KEY + "delivery.oxide"), !presulfided, e, t.get(KEY + "delivery.oxide.hint")),
                        position("delivery:presulfided", t.get(KEY + "delivery.presulfided"), presulfided, e, t.get(KEY + "delivery.presulfided.hint"))))));
        String draftName = in.name();
        var list = new ArrayList<Column.Row>();
        list.add(new Column.Buttons(List.of(push("delete", e && saved.contains(draftName), t))));
        if (saved.isEmpty()) list.add(new Column.Line(t.get(KEY + "saved.none"), Palette.MUTED));
        for (int i = 0; i < saved.size(); i++)
            list.add(new Column.Choice(saved.get(i), t.get(KEY + "saved.load.hint"), saved.get(i).equals(draftName), e ? "load:" + i : null));
        rows.add(new Column.Group(t.get(KEY + "group.saved"), t.get(KEY + "group.saved.hint", com.wormzjl.icheme.world.level.block.entity.CatalystShopTags.MOST), list));
        var offered = new ArrayList<Column.Row>();
        for (var r : references) offered.add(new Column.Choice(r.label(), t.get(KEY + "saved.load.hint"), r.label().equals(draftName), e ? "reference:" + r.id() : null));
        if (!offered.isEmpty()) rows.add(new Column.Group(t.get(KEY + "group.references"), t.get(KEY + "group.references.hint"), offered));
        var footer = List.of(close(t), push("copy", e, t), push("save", e && in.valid(), t));
        return new Shown(rows, footer, "save");
    }

    /** The Make and Regenerate columns' last row: the answer line, amber for a wait or a refusal, or an empty line of the same room. */
    static Column.Row answer(String text, boolean warns) {
        return text.isEmpty() ? new Column.Paragraph(" ", Palette.MUTED) : new Column.Paragraph(text, warns ? Palette.WARN : Palette.ACCENT);
    }

    /** What the Test page shows: the feed whose conditions it reads, and whether the player may run a test. */
    public record Test(CatalystTrial.Feed feed, boolean canRun) {
    }

    /** The Test page: Run test, the catalyst's state, the feeds' keys and the shown feed's fixed conditions. */
    public static Shown test(Test in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Group(t.get(KEY + "group.test"), t.get(KEY + "group.test.hint"), List.of(new Column.Buttons(List.of(push("run", in.canRun(), t))),
                new Column.Line(t.get(KEY + "test.fresh"), Palette.TEXT))));
        var feeds = new ArrayList<Column.Button>();
        for (var feed : CatalystTrial.Feed.values())
            feeds.add(new Column.Button("feed:" + feed.key, t.get(KEY + "feed." + feed.key), feed != in.feed(), t.get(KEY + "feed." + feed.key + ".hint"), feed == in.feed()));
        var f = in.feed();
        String range = Double.isInfinite(f.toKelvin) ? t.get(KEY + "boils.above", celsius(f.fromKelvin)) : t.get(KEY + "boils.range", celsius(f.fromKelvin), celsius(f.toKelvin));
        rows.add(new Column.Group(t.get(KEY + "group.feed"), t.get(KEY + "group.feed.hint"), List.of(new Column.Buttons(feeds), new Column.Line(range, Palette.TEXT),
                new Column.Reading("temperature", t.get(KEY + "temperature"), celsius(f.kelvin), "°C", t.get(KEY + "temperature.hint")),
                new Column.Reading("pressure", t.get(KEY + "pressure"), String.format(Locale.ROOT, "%.0f", f.pascal / 1e5), "bar", t.get(KEY + "pressure.hint")),
                new Column.Reading("space_velocity", t.get(KEY + "space_velocity"), String.format(Locale.ROOT, "%.1f", f.spaceVelocity), "/h", t.get(KEY + "space_velocity.hint")),
                new Column.Reading("gas_to_oil", t.get(KEY + "gas_to_oil"), String.format(Locale.ROOT, "%.0f", f.gasToOil), "Nm³/m³", t.get(KEY + "gas_to_oil.hint")))));
        return new Shown(rows, List.of(close(t)), null);
    }

    /** {@code kelvin} in whole degrees Celsius. */
    static String celsius(double kelvin) {
        return String.format(Locale.ROOT, "%.0f", kelvin - 273.15);
    }

    /**
     * What the Make page shows: the draft's name (empty: no valid draft), the count to make, the draft's delivery, whether the
     * player may make, and the answer line (empty: none) with whether it waits or refuses.
     */
    public record Make(String design, String count, CatalystDesign.Delivery delivery, boolean editable, boolean canMake, String answer, boolean waiting,
                       boolean refused) {
    }

    /**
     * The Make page: the count and Make, then the draft it makes (its length varies, so under the widgets) and how it is
     * delivered, both as the Design page sets them; the answer last.
     */
    public static Shown make(Make in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        var made = new ArrayList<Column.Row>(List.of(
                in.editable() ? new Column.Field("count", t.get(KEY + "count"), "", t.get(KEY + "count.hint"))
                        : new Column.Reading("count", t.get(KEY + "count"), in.count(), "", t.get(KEY + "count.hint")),
                new Column.Buttons(List.of(push("make", in.canMake() && !in.waiting(), t))),
                new Column.Paragraph(in.design().isEmpty() ? t.get(KEY + "make.none") : in.design(), in.design().isEmpty() ? Palette.WARN : Palette.TEXT)));
        made.add(in.design().isEmpty() ? new Column.Gap(Column.Metrics.COMPACT.line())
                : new Column.Line(t.get(KEY + "delivery." + in.delivery().name().toLowerCase(Locale.ROOT)), Palette.MUTED));
        rows.add(new Column.Group(t.get(KEY + "group.make"), t.get(KEY + "group.make.hint"), made));
        rows.add(answer(in.answer(), in.waiting() || in.refused()));
        return new Shown(rows, List.of(close(t)), null);
    }

    /** What the Regenerate page shows: the input's catalyst, or (not {@code named}) why there is none, whether the player may regenerate, and the answer line as on Make. */
    public record Regenerate(String input, boolean named, boolean canRegenerate, String answer, boolean waiting, boolean refused) {
    }

    /** The Regenerate page: the shop's fixed burn and Regenerate, then the input in words (under the key); the answer last. */
    public static Shown regenerate(Regenerate in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Group(t.get(KEY + "group.regenerate"), t.get(KEY + "group.regenerate.hint"), List.of(
                new Column.Reading("burn_temperature", t.get(KEY + "burn.temperature"), celsius(com.wormzjl.icheme.science.catalyst.Regeneration.SHOP_KELVIN), "°C", t.get(KEY + "burn.hint")),
                new Column.Reading("burn_hours", t.get(KEY + "burn.hours"), String.format(Locale.ROOT, "%.0f", com.wormzjl.icheme.science.catalyst.Regeneration.SHOP_HOURS), "h", t.get(KEY + "burn.hint")),
                new Column.Buttons(List.of(push("regenerate", in.canRegenerate() && !in.waiting(), t))),
                in.named() ? new Column.Words(t.get(KEY + "input"), in.input(), null) : new Column.Paragraph(in.input(), Palette.TEXT))));
        rows.add(answer(in.answer(), in.waiting() || in.refused()));
        return new Shown(rows, List.of(close(t)), null);
    }
}
