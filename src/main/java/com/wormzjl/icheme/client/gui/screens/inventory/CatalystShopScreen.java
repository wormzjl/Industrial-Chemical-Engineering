package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.world.inventory.CatalystShopGeometry;
import com.wormzjl.icheme.world.inventory.CatalystShopMenu;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * The catalyst shop's plain screen (batch 2026-12-12-catalyst-item-shop, C1.4): the kit's door in the client's theme with the
 * Input and Output groups, their slots' wells and the player's inventory; the game draws the items. No design controls: the
 * shop's real screen is package C2's.
 */
public final class CatalystShopScreen extends AbstractContainerScreen<CatalystShopMenu> {
    private static final Rect INPUT_GROUP = new Rect(CatalystShopGeometry.INPUT_X, CatalystShopGeometry.TOP, CatalystShopGeometry.GROUP_WIDTH, CatalystShopGeometry.GROUP_HEIGHT),
            OUTPUT_GROUP = new Rect(CatalystShopGeometry.OUTPUT_X, CatalystShopGeometry.TOP, CatalystShopGeometry.GROUP_WIDTH, CatalystShopGeometry.GROUP_HEIGHT);

    public CatalystShopScreen(CatalystShopMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = CatalystShopGeometry.WIDTH;
        imageHeight = CatalystShopGeometry.HEIGHT;
    }

    private static String tr(String key) {
        return Component.translatable("gui.icheme.catalyst_shop." + key).getString();
    }

    @Override
    protected void init() {
        super.init();
        titleLabelY = -1000;
        inventoryLabelY = -1000;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    /** The door, the groups' frames and every slot's well, under the items the game draws. */
    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        Skin skin = ClientConfig.skin();
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        canvas.batch(() -> {
            skin.plainPage(canvas, new Rect(0, 0, imageWidth, imageHeight));
            skin.group(canvas, INPUT_GROUP, List.of(tr("input")));
            skin.group(canvas, OUTPUT_GROUP, List.of(tr("output")));
            for (int i = 0; i < CatalystShopMenu.SHOP_SLOTS + CatalystShopMenu.PLAYER_SLOTS; i++)
                skin.slot(canvas, new Rect(CatalystShopGeometry.x(i), CatalystShopGeometry.y(i), CatalystShopGeometry.SLOT, CatalystShopGeometry.SLOT));
        });
        g.pose().popPose();
    }

    /** The title and the inventory's label, over the items. */
    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        Skin skin = ClientConfig.skin();
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        canvas.batch(() -> {
            skin.title(canvas, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, title.getString());
            skin.text(canvas, tr("inventory"), CatalystShopGeometry.INPUT_X + 2, com.wormzjl.icheme.world.inventory.FeederGeometry.INVENTORY, Palette.MUTED);
        });
    }
}
