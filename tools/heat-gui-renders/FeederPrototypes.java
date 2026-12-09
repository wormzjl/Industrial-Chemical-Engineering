import com.wormzjl.icheme.client.gui.common.FeederLayout;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.runtime.fluid.FeederView;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

/**
 * The feeder screen as shipped (batch 2026-12-09-boiler-revision D8, the owner's pick A, the sunk socket): {@link FeederLayout}'s
 * door, {@link Skin#slot} wells and the Fire group's readings, as {@code FeederScreen} draws them, centred in a 464 by 254 and
 * a 320 by 240 window, with the game's items in the slots; and before the first view.
 */
final class FeederPrototypes {
    static List<GuiPrototypes.Prototype> sheets() {
        double heat = .62 * 13.3e6;
        var view = new FeederView(7, .62, 105 * 2.31e9 / (heat / .75), .10, (9 * 80 + 37.5) / (128 * 80.), "minecraft:coal", 0);
        var out = new ArrayList<GuiPrototypes.Prototype>();
        for (int[] window : new int[][]{{464, 254}, {320, 240}})
            out.add(new GuiPrototypes.Prototype("feeder-" + window[0] + "x" + window[1], window[0], window[1], (d, s) -> door(d, view, "Coal")));
        out.add(new GuiPrototypes.Prototype("feeder-waiting-320x240", 320, 240, (d, s) -> door(d, null, "None")));
        return out;
    }

    /** One item in a slot: its texture and its count (1 shows none). */
    record Stack(String texture, int count) {
    }

    static void door(GuiPrototypes.Door d, FeederView view, String burning) {
        var skin = d.skin;
        // The world behind, dimmed as the game dims it under a container screen.
        d.c.fill(0, 0, d.w, d.h, 0xFF15181A);
        int ox = (d.w - FeederLayout.WIDTH) / 2, oy = (d.h - FeederLayout.HEIGHT) / 2;
        skin.plainPage(d.c, new Rect(ox, oy, FeederLayout.WIDTH, FeederLayout.HEIGHT));
        skin.group(d.c, FeederLayout.FUEL_GROUP.moved(ox, oy), List.of(GuiPrototypes.Door.tr("gui.icheme.feeder.fuel")));
        skin.group(d.c, FeederLayout.ASH_GROUP.moved(ox, oy), List.of(GuiPrototypes.Door.tr("gui.icheme.feeder.ash")));
        var wells = FeederLayout.slots();
        for (var r : wells) skin.slot(d.c, r.moved(ox, oy));
        // The items, as the game draws them over the wells.
        var stacks = new ArrayList<Stack>(Arrays.asList(new Stack[wells.size()]));
        if (view != null) {
            stacks.set(0, new Stack("minecraft:textures/item/coal.png", 41));
            stacks.set(1, new Stack("minecraft:textures/item/coal.png", 64));
            stacks.set(3, new Stack("icheme:textures/item/ash.png", 9));
        }
        stacks.set(5, new Stack("minecraft:textures/item/charcoal.png", 23));
        stacks.set(6, new Stack("minecraft:textures/item/coal.png", 64));
        stacks.set(14, new Stack("minecraft:textures/item/stick.png", 12));
        stacks.set(19, new Stack("minecraft:textures/item/iron_ingot.png", 30));
        stacks.set(32, new Stack("minecraft:textures/item/bread.png", 5));
        stacks.set(35, new Stack("minecraft:textures/item/coal.png", 64));
        for (int i = 0; i < wells.size(); i++) if (stacks.get(i) != null) item(d, stacks.get(i), wells.get(i).moved(ox, oy));
        // The labels, as FeederScreen.renderLabels draws them.
        var strip = TitleStrip.place(FeederLayout.WIDTH, TitleStrip.KEY, GuiPrototypes.Door.tr("gui.icheme.feeder.title"), d.m);
        skin.title(d.c, ox + TitleStrip.TITLE_X, oy + TitleStrip.TITLE_Y, strip.kind());
        if (strip.name() != null) {
            int[] at = TitleStrip.textAt(strip.name());
            skin.text(d.c, "B-101", ox + at[0], oy + at[1], Palette.TEXT);
        }
        skin.iconKey(d.c, new Rect(ox + FeederLayout.WIDTH - 10 - TitleStrip.KEY, oy + TitleStrip.TOP, TitleStrip.KEY, TitleStrip.KEY), Skin.Icon.THEME, false);
        if (view != null && view.burningSlot() >= 0) {
            var lamp = FeederLayout.lamp(view.burningSlot()).moved(ox, oy);
            d.c.fill(lamp.x(), lamp.y(), lamp.right(), lamp.bottom(), skin instanceof PanelSkin panel ? panel.lampOn() : Palette.TEAL);
        }
        skin.text(d.c, GuiPrototypes.Door.tr("gui.icheme.feeder.burning"), ox + FeederLayout.BURNING_X, oy + FeederLayout.BURNING_Y, Palette.MUTED);
        skin.text(d.c, burning, ox + FeederLayout.BURNING_X, oy + FeederLayout.BURNING_Y + 11, Palette.TEXT);
        skin.text(d.c, GuiPrototypes.Door.tr("gui.icheme.feeder.inventory"), ox + FeederLayout.BURNING_X, oy + FeederLayout.INVENTORY, Palette.MUTED);
        var column = FeederLayout.place(FeederLayout.input(view), GuiPrototypes.TEXTS, ox, oy, d.m);
        column.draw(d.c, 0, skin);
        if (skin == PanelSkin.LIGHT)
            System.out.printf(java.util.Locale.ROOT, "%-24s door %d by %d, readings %d px to y %d (inventory at %d)%n", "feeder " + d.w + "x" + d.h,
                    FeederLayout.WIDTH, FeederLayout.HEIGHT, column.bounds().h(), column.bounds().bottom() - oy, FeederLayout.INVENTORY);
    }

    /** An item in well {@code r}: its 16 px texture 1 px in, its count at the bottom right with the game's shadow. */
    static void item(GuiPrototypes.Door d, Stack s, Rect r) {
        var image = ICONS.computeIfAbsent(s.texture(), FeederPrototypes::load);
        ((HeatDiagramRender.Java2dCanvas) d.c).graphics().drawImage(image, r.x() + 1, r.y() + 1, 16, 16, null);
        if (s.count() <= 1) return;
        String n = Integer.toString(s.count());
        int tx = r.x() + 18 - d.m.width(n), ty = r.y() + 10;
        d.c.text(n, tx + 1, ty + 1, 0xFF3F3F3F);
        d.c.text(n, tx, ty, 0xFFFFFFFF);
    }

    private static final Map<String, BufferedImage> ICONS = new HashMap<>();

    /** A texture: the game's from its resources jar, the mod's from its assets. */
    private static BufferedImage load(String texture) {
        var at = texture.split(":");
        try {
            if (at[0].equals("icheme")) return ImageIO.read(Path.of("src/main/resources/assets/icheme", at[1]).toFile());
            try (var zip = new ZipFile("build/moddev/artifacts/neoforge-21.1.219-client-extra-aka-minecraft-resources.jar");
                 var in = zip.getInputStream(zip.getEntry("assets/minecraft/" + at[1]))) {
                return ImageIO.read(in);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
