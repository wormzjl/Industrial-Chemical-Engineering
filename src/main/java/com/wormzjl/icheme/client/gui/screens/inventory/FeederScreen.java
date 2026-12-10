package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.FeederLayout;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.ScreenTours;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.DoorInput;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.KitDoor;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.SkinButton;
import com.wormzjl.icheme.client.gui.tutorial.TourHost;
import com.wormzjl.icheme.world.inventory.FeederMenu;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

/**
 * A solid fire's feeder (batch 2026-12-09-boiler-revision D8, the owner's pick A): {@link FeederLayout}'s fixed door drawn
 * through the kit in the client's theme, with the slots' wells ({@link Skin#slot}), the Fuel and Ash groups, the lamp under
 * the fuel slot that burns next, the item that burns, the Fire group's readings and the player's inventory. The game draws the
 * items. The readings are the view the menu's session last received; nothing here asks for a solve.
 */
public final class FeederScreen extends AbstractContainerScreen<FeederMenu> {
    private final KitDoor door = new KitDoor();
    private @Nullable String hovered;
    /** The feeder's help tour, opened by the ? key left of the theme key. */
    private final TourHost tour = new TourHost(() -> ScreenTours.FEEDER, this::anchor);

    /** A tour's anchor on the screen: the title, the slot groups and the inventory ({@link FeederLayout#tourFrame}), else the Fire group. */
    private @Nullable Rect anchor(String key, boolean reveal) {
        if (key.equals("title")) return strip().plate().moved(leftPos, topPos);
        return TourHost.resolve(FeederLayout.tourFrame().get(key), door, key, reveal, FeederScreen::fluid, leftPos, topPos);
    }

    public FeederScreen(FeederMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = FeederLayout.WIDTH;
        imageHeight = FeederLayout.HEIGHT;
    }

    private static Skin skin() {
        return ClientConfig.skin();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    private static String fluid(String key, Object... args) {
        return tr("fluid." + key, args);
    }

    private TitleStrip.Strip strip() {
        return TitleStrip.placeKeys(imageWidth, 2, title.getString(), GuiCanvas.measure(font));
    }

    private String currentName() {
        return minecraft == null || minecraft.level == null ? "" : EquipmentStructure.name(minecraft.level, menu.origin());
    }

    @Override
    protected void init() {
        super.init();
        titleLabelY = -1000;
        inventoryLabelY = -1000;
        var m = GuiCanvas.measure(font);
        door.layout(new Rect(FeederLayout.READINGS_X, FeederLayout.TOP, FeederLayout.READINGS_WIDTH, FeederLayout.INVENTORY - FeederLayout.TOP),
                FeederLayout.rows(FeederLayout.input(menu.view()), FeederScreen::fluid), m);
        String theme = fluid(ClientConfig.theme() == ClientConfig.Theme.DARK ? "theme.dark" : "theme.light");
        var titleKeys = FluidGuiLayout.titleKeys(imageWidth, true);
        var themeKey = titleKeys.get(0).moved(leftPos, topPos);
        addRenderableWidget(new SkinButton(themeKey.x(), themeKey.y(), themeKey.w(), themeKey.h(), Component.literal(theme), b -> {
            ClientConfig.toggleTheme();
            rebuildWidgets();
        }, FeederScreen::skin)).icon(Skin.Icon.THEME).setTooltip(Tooltip.create(Component.literal(theme + "\n").append(Component.translatable("gui.icheme.fluid.theme.hint"))));
        var help = tour.key(titleKeys.get(1).moved(leftPos, topPos), FeederScreen::skin);
        if (help != null) addRenderableWidget(help);
        door.place(leftPos, topPos);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        door.place(leftPos, topPos);
        hovered = null;
        // An open tour takes the pointer: the page under it shows no hover.
        int px = tour.pointer(mouseX), py = tour.pointer(mouseY);
        super.render(g, px, py, partialTick);
        if (tour.isOpen() || menu.getCarried().isEmpty() && hoveredSlot == null) DoorInput.overlay(this, g, font, tour, hovered, mouseX, mouseY);
        if (!tour.isOpen()) renderTooltip(g, px, py);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return DoorInput.press(this, font, tour, door, x, y, leftPos, topPos, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return DoorInput.wheel(tour, door, x, y, leftPos, topPos, vertical) || super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return tour.keyPressed(key) || super.keyPressed(key, scan, modifiers);
    }

    /** The door, the groups' frames and every slot's well, under the items the game draws. */
    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        var skin = skin();
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        canvas.batch(() -> {
            skin.plainPage(canvas, new Rect(0, 0, imageWidth, imageHeight));
            skin.group(canvas, FeederLayout.FUEL_GROUP, List.of(tr("feeder.fuel")));
            skin.group(canvas, FeederLayout.ASH_GROUP, List.of(tr("feeder.ash")));
            for (var r : FeederLayout.slots()) skin.slot(canvas, r);
        });
        g.pose().popPose();
    }

    /** The title strip, the lamp and the burning item, the readings and the inventory's label, over the items. */
    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        var skin = skin();
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        var m = GuiCanvas.measure(font);
        int hx = mouseX - leftPos, hy = mouseY - topPos;
        var view = menu.view();
        canvas.batch(() -> {
            var strip = strip();
            skin.title(canvas, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, strip.kind());
            if (strip.name() != null) {
                int[] at = TitleStrip.textAt(strip.name());
                skin.text(canvas, TitleStrip.text(currentName(), strip.name(), m), at[0], at[1], Palette.TEXT);
            }
            if (view != null && view.burningSlot() >= 0) {
                var lamp = FeederLayout.lamp(view.burningSlot());
                canvas.fill(lamp.x(), lamp.y(), lamp.right(), lamp.bottom(), skin instanceof com.wormzjl.icheme.client.gui.common.kit.PanelSkin panel ? panel.lampOn() : Palette.TEAL);
            }
            String burning = burning(view);
            skin.text(canvas, tr("feeder.burning"), FeederLayout.BURNING_X, FeederLayout.BURNING_Y, Palette.MUTED);
            int width = FeederLayout.ASH_GROUP.right() - FeederLayout.BURNING_X;
            var lines = m.wrap(burning, width);
            for (int i = 0; i < Math.min(FeederLayout.BURNING_LINES, lines.size()); i++)
                skin.text(canvas, lines.get(i), FeederLayout.BURNING_X, FeederLayout.BURNING_Y + 11 + 10 * i, Palette.TEXT);
            skin.text(canvas, tr("feeder.inventory"), FeederLayout.BURNING_X, FeederLayout.INVENTORY, Palette.MUTED);
            door.place(FeederLayout.rows(FeederLayout.input(view), FeederScreen::fluid), m);
            String hint = door.draw(canvas, skin, hx, hy);
            if (hint != null) hovered = hint;
        });
    }

    /** The item that burns next, by its name; "None" with empty fuel slots. */
    private static String burning(com.wormzjl.icheme.runtime.fluid.@Nullable FeederView view) {
        if (view == null || view.burning().isEmpty()) return tr("feeder.burning.none");
        var id = net.minecraft.resources.ResourceLocation.tryParse(view.burning());
        var item = id == null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return item == null ? view.burning() : new net.minecraft.world.item.ItemStack(item).getHoverName().getString();
    }
}
