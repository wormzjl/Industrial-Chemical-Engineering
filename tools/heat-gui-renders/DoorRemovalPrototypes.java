import com.wormzjl.icheme.client.gui.common.DeviceTour;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * The device screen's pages after the old door (batch 2026-11-28-old-gui-removal; the owner's picks "A A"): a fluid
 * generator's Recipe and Solids pages, each one glass across the screen at FluidDeviceScreen's places (tableX 18, the
 * keys and the search at y 80, the rows from tableTop). These mirror the screen's drawing; they do not run it. A heat
 * side's controls on its Overview render in ProcessEquipmentOverviewRender and ExchangerOverviewPrototypes, from
 * {@link #heat}.
 */
final class DoorRemovalPrototypes {
    private static final String PREFIX = "door-removal-";
    private static final HeatControlColumn.Texts T = GuiPrototypes.TEXTS;

    private DoorRemovalPrototypes() {}

    static List<GuiPrototypes.Prototype> sheets() {
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (boolean compact : new boolean[]{false, true}) {
            int w = compact ? com.wormzjl.icheme.client.gui.common.FluidGuiLayout.imageWidth(320) : 464;
            int h = compact ? com.wormzjl.icheme.client.gui.common.FluidGuiLayout.imageHeight(240) : 254;
            String suffix = compact ? "-compact" : "";
            out.add(new GuiPrototypes.Prototype(PREFIX + "recipe" + suffix, w, h, (d, s) -> recipe(d, false), false));
            out.add(new GuiPrototypes.Prototype(PREFIX + "solids" + suffix, w, h, (d, s) -> recipe(d, true), false));
        }
        return out;
    }

    /** A heat side {@code unit}/{@code side} held at its outlet, its bypass trimming, as the Overview renders show its controls. */
    static HeatControlColumn.Input heat(String unit, String side) {
        var heat = new FluidView.Heat(unit, side, true, 318, -1e6, null, null, null, null, null, null)
                .with("bypass", .2, "NONE", List.of(), null).withFouling(1.5e-3).withConductance(30_000.0, 40_000.0);
        return new HeatControlColumn.Input(heat, new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 318.15, 0, .25), true, true,
                HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS);
    }

    private static final List<String[]> MIXTURE = List.of(new String[]{"Nitrogen", "8", "8.000"}, new String[]{"Methane", "92", "92.000"},
            new String[]{"Ethane", "", "—"});

    private static void recipe(GuiPrototypes.Door d, boolean solids) {
        d.title("Fluid Generator");
        d.name("B-101", true);
        d.tabs(solids ? 2 : 1, "Overview", T.get("overview.recipe"), T.get("solids"));
        d.status(T.get("flowing"), Palette.MUTED);
        d.well(new Rect(8, 72, d.w - 13, d.h - 50 - 72));
        int x = 18, w = d.w - x - 22;
        if (solids) {
            d.c.text(T.get("solid_fraction"), x, 80, Palette.MUTED);
            d.skin.field(d.c, new Rect(x, 92, Math.min(160, w), 18), "2.0", "", false);
            int[] at = {x, x + w / 2, x + 3 * w / 4};
            for (int c = 0; c < 3; c++) d.c.text(T.get("solid_col." + c), at[c], 116, Palette.TEXT);
            String[][] grades = {{"icheme:sand", "150", "0.7"}, {"icheme:clay", "20", "0.3"}, {"", "", ""}};
            for (int i = 0, y = 130; i < grades.length && y + 21 <= d.h - 52; i++, y += 21) {
                d.skin.field(d.c, new Rect(at[0], y, w / 2 - 6, 18), grades[i][0], "", false);
                d.skin.field(d.c, new Rect(at[1], y, w / 4 - 6, 18), grades[i][1], "", false);
                d.skin.field(d.c, new Rect(at[2], y, w / 4 - 6, 18), grades[i][2], "", false);
            }
        } else {
            var r = DeviceTour.recipe(d.w);
            d.skin.button(d.c, r.load(), T.get("load_mixture"), Skin.Press.REST, false);
            d.skin.button(d.c, r.create(), T.get("new_mixture"), Skin.Press.REST, false);
            d.skin.field(d.c, r.search(), "", HeatDiagramRender.tr("gui.icheme.common.component_search"), false);
            d.c.text(T.get("component"), x, r.header(), Palette.TEXT);
            d.c.text(T.get("relative"), r.amount(), r.header(), Palette.TEXT);
            d.c.text(T.get("mole_percent"), r.share(), r.header(), Palette.TEXT);
            for (int i = 0, y = r.top(); i < MIXTURE.size() && y + 22 <= d.h - 52; i++, y += 22) {
                var row = MIXTURE.get(i);
                d.c.text(row[0], x + 3, y + 5, Palette.MUTED);
                d.skin.field(d.c, new Rect(r.amount(), y, 64, 18), row[1], "", false);
                d.c.text(row[2], r.share(), y + 5, Palette.TEXT);
                d.skin.button(d.c, new Rect(r.remove(), y, 22, 18), "×", Skin.Press.REST, false);
                d.c.hLine(x, x + w, y + 21, Palette.LINE);
            }
        }
        d.footer(2, "Close", "Apply", "Mole", "°C", "kPa", "/min");
    }
}
