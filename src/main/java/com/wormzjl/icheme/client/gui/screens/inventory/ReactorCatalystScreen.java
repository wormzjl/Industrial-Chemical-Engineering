package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.ReactorCatalystLayout;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.DoorInput;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.KitDoor;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.SkinButton;
import com.wormzjl.icheme.client.gui.tutorial.TourHost;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.world.inventory.ReactorCatalystMenu;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * A trickle-bed reactor's catalyst (batch 2026-12-11-catalyst-trickle-bed, W3.2's screen): {@link ReactorCatalystLayout}'s
 * fixed door drawn through the kit in the client's theme, the Load and Unload groups with the selected zone's slots, the zone
 * selector, the zone's design, items held and capacity, the message display (ready, or why the items in Load do not go in) and the
 * player's inventory. The game draws the items. A zone key selects the zone (a menu button); the slots move items at once,
 * as the server's handler allows. Nothing here asks for a solve.
 */
public final class ReactorCatalystScreen extends AbstractContainerScreen<ReactorCatalystMenu> {
    private final KitDoor door = new KitDoor();
    private @Nullable String hovered;
    /** The screen's help tour, opened by the ? key left of the theme key. */
    private final TourHost tour = new TourHost(() -> com.wormzjl.icheme.client.gui.common.ScreenTours.REACTOR_CATALYST, this::anchor);

    /** A tour's anchor on the screen: the title, else the door's frame ({@link ReactorCatalystLayout#tourFrame}). */
    private @Nullable Rect anchor(String key, boolean reveal) {
        if (key.equals("title")) return strip().plate().moved(leftPos, topPos);
        return TourHost.resolve(ReactorCatalystLayout.tourFrame().get(key), door, key, reveal, k -> tr(k), leftPos, topPos);
    }
    /** What the widgets were built for: the zone count and the selected zone. */
    private long signature = -1;

    /**
     * Client: the reactor of the open device page in container {@code container} opens its catalyst menu in place of the
     * page (the reactor page's Catalyst key, W4.6). The server checks the page, the reactor and the player's place.
     */
    public static void request(int container) {
        PacketDistributor.sendToServer(new FluidNetwork.ReactorCatalystOpen(container));
    }

    public ReactorCatalystScreen(ReactorCatalystMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = ReactorCatalystLayout.WIDTH;
        imageHeight = ReactorCatalystLayout.HEIGHT;
    }

    private static Skin skin() {
        return ClientConfig.skin();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    private TitleStrip.Strip strip() {
        return TitleStrip.placeKeys(imageWidth, 2, title.getString(), GuiCanvas.measure(font));
    }

    private String currentName() {
        return minecraft == null || minecraft.level == null ? "" : EquipmentStructure.name(minecraft.level, menu.origin());
    }

    /** What the door shows now: the menu's data and the output slot's design. */
    private ReactorCatalystLayout.Input input() {
        var shown = menu.getSlot(ReactorCatalystMenu.OUTPUT).getItem();
        var design = shown.isEmpty() ? null : shown.get(ModItems.CATALYST_DESIGN.get());
        if (menu.items() <= 0) design = null;
        var waiting = menu.getSlot(ReactorCatalystMenu.INPUT).getItem().get(ModItems.CATALYST_DESIGN.get());
        return new ReactorCatalystLayout.Input(menu.zone(), menu.zones(), design == null ? null : design.name(), menu.items(), menu.capacity(),
                ReactorCatalystLayout.message(menu.running(), waiting, design, menu.items(), menu.capacity()));
    }

    @Override
    protected void init() {
        super.init();
        titleLabelY = -1000;
        inventoryLabelY = -1000;
        var m = GuiCanvas.measure(font);
        var in = input();
        door.layout(ReactorCatalystLayout.COLUMN, ReactorCatalystLayout.rows(in, ReactorCatalystScreen::tr), m);
        door.keep((spec, slot) -> {
            throw new IllegalArgumentException("No entry on the reactor catalyst door: " + spec.key());
        }, (spec, slot) -> addRenderableWidget(SkinButton.of(spec, slot, this::act, ReactorCatalystScreen::skin)));
        // The zone keys stand at fixed places under the slot groups: no scroll there.
        for (var p : ReactorCatalystLayout.placeZones(in, ReactorCatalystScreen::tr, leftPos, topPos, m).rows())
            if (p.row() instanceof com.wormzjl.icheme.client.gui.common.kit.Column.Buttons b)
                for (var spec : b.buttons()) addRenderableWidget(SkinButton.of(spec, p.slots().get(spec.key()), this::act, ReactorCatalystScreen::skin));
        signature = signature(in);
        String theme = tr(ClientConfig.theme() == ClientConfig.Theme.DARK ? "fluid.theme.dark" : "fluid.theme.light");
        var titleKeys = FluidGuiLayout.titleKeys(imageWidth, true);
        var themeKey = titleKeys.get(0).moved(leftPos, topPos);
        addRenderableWidget(new SkinButton(themeKey.x(), themeKey.y(), themeKey.w(), themeKey.h(), Component.literal(theme), b -> {
            ClientConfig.toggleTheme();
            rebuildWidgets();
        }, ReactorCatalystScreen::skin)).icon(Skin.Icon.THEME).setTooltip(Tooltip.create(Component.literal(theme + "\n").append(Component.translatable("gui.icheme.fluid.theme.hint"))));
        var help = tour.key(titleKeys.get(1).moved(leftPos, topPos), ReactorCatalystScreen::skin);
        if (help != null) addRenderableWidget(help);
        door.place(leftPos, topPos);
    }

    private static long signature(ReactorCatalystLayout.Input in) {
        // The Catalyst column's height follows the design's name: a new name lays the door out again.
        return ((long) in.zones() << 16 | in.zone()) ^ (long) java.util.Objects.hashCode(in.design()) << 24;
    }

    /** A zone key: the menu's button for that zone. */
    private void act(String key) {
        int zone = ReactorCatalystLayout.zone(key);
        if (zone < 0 || zone == menu.zone() || minecraft == null || minecraft.gameMode == null) return;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, zone);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        // The zone count arrives with the menu's data, and the selected zone changes on a press: the keys follow.
        if (signature(input()) != signature) rebuildWidgets();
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
    public boolean keyPressed(int key, int scan, int modifiers) {
        return tour.keyPressed(key) || super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return DoorInput.press(this, font, tour, door, x, y, leftPos, topPos, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return DoorInput.wheel(tour, door, x, y, leftPos, topPos, vertical) || super.mouseScrolled(x, y, horizontal, vertical);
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
            skin.group(canvas, ReactorCatalystLayout.LOAD_GROUP, List.of(tr(ReactorCatalystLayout.KEY + "load")));
            skin.group(canvas, ReactorCatalystLayout.UNLOAD_GROUP, List.of(tr(ReactorCatalystLayout.KEY + "unload")));
            for (var r : ReactorCatalystLayout.slots()) skin.slot(canvas, r);
        });
        g.pose().popPose();
    }

    /** The title strip, the message display, the zone selector's frame and the Catalyst column, over the items. */
    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        var skin = skin();
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        var m = GuiCanvas.measure(font);
        int hx = mouseX - leftPos, hy = mouseY - topPos;
        var in = input();
        canvas.batch(() -> {
            var strip = strip();
            skin.title(canvas, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, strip.kind());
            if (strip.name() != null) {
                int[] at = TitleStrip.textAt(strip.name());
                skin.text(canvas, TitleStrip.text(currentName(), strip.name(), m), at[0], at[1], Palette.TEXT);
            }
            var display = ReactorCatalystLayout.DISPLAY;
            skin.status(canvas, display, font.plainSubstrByWidth(ReactorCatalystLayout.message(in, ReactorCatalystScreen::tr), display.w()), ReactorCatalystLayout.messageTone(in));
            if (ReactorCatalystLayout.WINDOW.contains(hx, hy)) hovered = ReactorCatalystLayout.messageHint(in, ReactorCatalystScreen::tr);
            var zones = ReactorCatalystLayout.placeZones(in, ReactorCatalystScreen::tr, 0, 0, m);
            zones.draw(canvas, 0, skin);
            String zoneHint = zones.hover(hx, hy);
            if (zoneHint != null) hovered = zoneHint;
            door.place(ReactorCatalystLayout.rows(in, ReactorCatalystScreen::tr), m);
            String hint = door.draw(canvas, skin, hx, hy);
            if (hint != null) hovered = hint;
        });
    }
}
