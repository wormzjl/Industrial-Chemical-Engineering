import com.wormzjl.icheme.client.gui.common.AdsorberChargeLayout;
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
 * The adsorber set's adsorbent screen as shipped (batch 2026-12-25-pressure-swing-adsorption, W1): {@link AdsorberChargeLayout}'s
 * door as {@code AdsorberChargeScreen} draws it, centred in a 464 by 254 and a 320 by 240 window: a part-charged set, ready;
 * an uncharged set on feed; and a set offered another adsorbent.
 */
final class AdsorberChargePrototypes {
    static final HeatControlColumn.Texts TEXTS = (key, a) -> HeatDiagramRender.tr("gui.icheme." + key, a);

    static List<GuiPrototypes.Prototype> sheets() {
        var hydrogen = List.of(TEXTS.get("adsorption_process.hydrogen_purification"));
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (int[] window : new int[][]{{464, 254}, {320, 240}})
            out.add(new GuiPrototypes.Prototype("adsorber-charge-" + window[0] + "x" + window[1], window[0], window[1],
                    (d, s) -> door(d, new AdsorberChargeLayout.Input(TEXTS.get("adsorbent.carbon_molecular_sieve"), List.of(TEXTS.get("adsorption_process.nitrogen_from_air")), 31, 1042, AdsorberChargeLayout.Message.READY))));
        out.add(new GuiPrototypes.Prototype("adsorber-charge-empty-running-320x240", 320, 240,
                (d, s) -> door(d, new AdsorberChargeLayout.Input(null, List.of(), 0, 0, AdsorberChargeLayout.Message.RUNNING))));
        out.add(new GuiPrototypes.Prototype("adsorber-charge-other-320x240", 320, 240,
                (d, s) -> door(d, new AdsorberChargeLayout.Input(TEXTS.get("adsorbent.activated_carbon"), hydrogen, 12, 87, AdsorberChargeLayout.Message.OTHER_ADSORBENT))));
        return out;
    }

    static void door(GuiPrototypes.Door d, AdsorberChargeLayout.Input in) {
        var skin = d.skin;
        d.c.fill(0, 0, d.w, d.h, 0xFF15181A);
        int ox = (d.w - ReactorCatalystLayout.WIDTH) / 2, oy = (d.h - ReactorCatalystLayout.HEIGHT) / 2;
        skin.plainPage(d.c, new Rect(ox, oy, ReactorCatalystLayout.WIDTH, ReactorCatalystLayout.HEIGHT));
        skin.group(d.c, ReactorCatalystLayout.LOAD_GROUP.moved(ox, oy), List.of(TEXTS.get(AdsorberChargeLayout.KEY + "load")));
        skin.group(d.c, ReactorCatalystLayout.UNLOAD_GROUP.moved(ox, oy), List.of(TEXTS.get(AdsorberChargeLayout.KEY + "unload")));
        var wells = ReactorCatalystLayout.slots();
        for (var r : wells) skin.slot(d.c, r.moved(ox, oy));
        if (in.items() > 0) FeederPrototypes.item(d, new FeederPrototypes.Stack("icheme:textures/item/catalyst.png", Math.min(64, in.items())), wells.get(1).moved(ox, oy));
        FeederPrototypes.item(d, new FeederPrototypes.Stack("icheme:textures/item/catalyst.png", 20), wells.get(2 + 4).moved(ox, oy));
        FeederPrototypes.item(d, new FeederPrototypes.Stack("minecraft:textures/item/bread.png", 5), wells.get(2 + 30).moved(ox, oy));
        var strip = TitleStrip.place(ReactorCatalystLayout.WIDTH, TitleStrip.KEY, TEXTS.get(AdsorberChargeLayout.KEY + "title"), d.m);
        skin.title(d.c, ox + TitleStrip.TITLE_X, oy + TitleStrip.TITLE_Y, strip.kind());
        if (strip.name() != null) {
            int[] at = TitleStrip.textAt(strip.name());
            skin.text(d.c, "A-301", ox + at[0], oy + at[1], Palette.TEXT);
        }
        skin.iconKey(d.c, new Rect(ox + ReactorCatalystLayout.WIDTH - 10 - TitleStrip.KEY, oy + TitleStrip.TOP, TitleStrip.KEY, TitleStrip.KEY), Skin.Icon.THEME, false);
        skin.status(d.c, ReactorCatalystLayout.DISPLAY.moved(ox, oy), AdsorberChargeLayout.message(in, TEXTS), AdsorberChargeLayout.messageTone(in));
        var column = AdsorberChargeLayout.place(in, TEXTS, ox, oy, d.m);
        column.draw(d.c, 0, skin);
        var processes = AdsorberChargeLayout.placeProcesses(in, TEXTS, ox, oy, d.m);
        processes.draw(d.c, 0, skin);
        if (skin == PanelSkin.LIGHT)
            System.out.printf(java.util.Locale.ROOT, "%-40s column to y %d (place ends at %d), processes to y %d (place ends at %d)%n", "adsorber charge " + d.w + "x" + d.h + "",
                    column.bounds().bottom() - oy, ReactorCatalystLayout.COLUMN.bottom(), processes.bounds().bottom() - oy, ReactorCatalystLayout.ZONES.bottom());
    }
}
