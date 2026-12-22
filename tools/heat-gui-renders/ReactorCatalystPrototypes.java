import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.ReactorCatalystLayout;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;

import java.util.ArrayList;
import java.util.List;

/**
 * The reactor catalyst screen as shipped (batch 2026-12-11-catalyst-trickle-bed, W3.2's screen): {@link ReactorCatalystLayout}'s
 * door as {@code ReactorCatalystScreen} draws it, centred in a 464 by 254 and a 320 by 240 window: a three-zone reactor's
 * second zone holding 31 items, ready; its first zone empty while the reactor runs; and a four-zone reactor offered another design.
 */
final class ReactorCatalystPrototypes {
    static final HeatControlColumn.Texts TEXTS = (key, a) -> HeatDiagramRender.tr("gui.icheme." + key, a);

    static List<GuiPrototypes.Prototype> sheets() {
        var held = new ReactorCatalystLayout.Input(1, 3, "Nickel molybdenum on alumina, trilobe 1.3 mm (1994)", 31, 42, ReactorCatalystLayout.Message.READY);
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (int[] window : new int[][]{{464, 254}, {320, 240}})
            out.add(new GuiPrototypes.Prototype("reactor-catalyst-" + window[0] + "x" + window[1], window[0], window[1], (d, s) -> door(d, held)));
        out.add(new GuiPrototypes.Prototype("reactor-catalyst-empty-running-320x240", 320, 240,
                (d, s) -> door(d, new ReactorCatalystLayout.Input(0, 3, null, 0, 0, ReactorCatalystLayout.Message.RUNNING))));
        out.add(new GuiPrototypes.Prototype("reactor-catalyst-four-zones-other-320x240", 320, 240,
                (d, s) -> door(d, new ReactorCatalystLayout.Input(2, 4, "Cobalt molybdenum, 1994", 12, 87, ReactorCatalystLayout.Message.OTHER_DESIGN))));
        return out;
    }

    static void door(GuiPrototypes.Door d, ReactorCatalystLayout.Input in) {
        var skin = d.skin;
        d.c.fill(0, 0, d.w, d.h, 0xFF15181A);
        int ox = (d.w - ReactorCatalystLayout.WIDTH) / 2, oy = (d.h - ReactorCatalystLayout.HEIGHT) / 2;
        skin.plainPage(d.c, new Rect(ox, oy, ReactorCatalystLayout.WIDTH, ReactorCatalystLayout.HEIGHT));
        skin.group(d.c, ReactorCatalystLayout.LOAD_GROUP.moved(ox, oy), List.of(TEXTS.get(ReactorCatalystLayout.KEY + "load")));
        skin.group(d.c, ReactorCatalystLayout.UNLOAD_GROUP.moved(ox, oy), List.of(TEXTS.get(ReactorCatalystLayout.KEY + "unload")));
        var wells = ReactorCatalystLayout.slots();
        for (var r : wells) skin.slot(d.c, r.moved(ox, oy));
        if (in.items() > 0) FeederPrototypes.item(d, new FeederPrototypes.Stack("icheme:textures/item/catalyst.png", Math.min(64, in.items())), wells.get(1).moved(ox, oy));
        FeederPrototypes.item(d, new FeederPrototypes.Stack("icheme:textures/item/catalyst.png", 20), wells.get(2 + 4).moved(ox, oy));
        FeederPrototypes.item(d, new FeederPrototypes.Stack("minecraft:textures/item/bread.png", 5), wells.get(2 + 30).moved(ox, oy));
        var strip = TitleStrip.place(ReactorCatalystLayout.WIDTH, TitleStrip.KEY, TEXTS.get(ReactorCatalystLayout.KEY + "title"), d.m);
        skin.title(d.c, ox + TitleStrip.TITLE_X, oy + TitleStrip.TITLE_Y, strip.kind());
        if (strip.name() != null) {
            int[] at = TitleStrip.textAt(strip.name());
            skin.text(d.c, "R-201", ox + at[0], oy + at[1], Palette.TEXT);
        }
        skin.iconKey(d.c, new Rect(ox + ReactorCatalystLayout.WIDTH - 10 - TitleStrip.KEY, oy + TitleStrip.TOP, TitleStrip.KEY, TitleStrip.KEY), Skin.Icon.THEME, false);
        skin.status(d.c, ReactorCatalystLayout.DISPLAY.moved(ox, oy), ReactorCatalystLayout.message(in, TEXTS), ReactorCatalystLayout.messageTone(in));
        var column = ReactorCatalystLayout.place(in, TEXTS, ox, oy, d.m);
        column.draw(d.c, 0, skin);
        var zones = ReactorCatalystLayout.placeZones(in, TEXTS, ox, oy, d.m);
        zones.draw(d.c, 0, skin);
        // The zone keys, as the screen's SkinButtons draw them.
        for (var p : zones.rows())
            if (p.row() instanceof Column.Buttons b) for (var k : b.buttons()) {
                var slot = p.slots().get(k.key());
                skin.button(d.c, slot, k.text(), k.latched() ? Skin.Press.CURRENT : Skin.Press.REST, false);
            }
        if (skin == PanelSkin.LIGHT)
            System.out.printf(java.util.Locale.ROOT, "%-40s column to y %d (place ends at %d), zones to y %d (place ends at %d)%n", "reactor catalyst " + d.w + "x" + d.h + " zones " + in.zones(),
                    column.bounds().bottom() - oy, ReactorCatalystLayout.COLUMN.bottom(), zones.bounds().bottom() - oy, ReactorCatalystLayout.ZONES.bottom());
    }
}
