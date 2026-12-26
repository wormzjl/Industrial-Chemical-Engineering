package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.ReactorCatalystLayout;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.DoorInput;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.KitDoor;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.SkinButton;
import com.wormzjl.icheme.client.gui.tutorial.TourHost;
import com.wormzjl.icheme.world.inventory.BedSlotsMenu;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

/**
 * The screen of a {@link BedSlotsMenu}, a reactor's catalyst or an adsorber set's adsorbent: a fixed door
 * ({@link ReactorCatalystLayout}'s places) drawn through the kit in the client's theme, with the Load and Unload groups, a
 * column of its own at a fixed place under them, the column of what the bed holds, the message display (ready, or why the
 * items in Load do not go in) and the player's inventory. The game draws the items; the slots move items at once, as the
 * server's handler allows. Nothing here asks for a solve.
 */
abstract class BedSlotsScreen<M extends BedSlotsMenu> extends AbstractContainerScreen<M> {
    private final KitDoor door = new KitDoor();
    private @Nullable String hovered;
    /** The language prefix of the door's own texts. */
    private final String key;
    /** The tour's anchors on the door. */
    private final Map<String, Rect> frame;
    /** The screen's help tour, opened by the ? key left of the theme key. */
    private final TourHost tour;
    /** What the widgets were built for ({@link #signature}). */
    private long signature = -1;

    BedSlotsScreen(M menu, Inventory inventory, Component title, String key, String tour, Map<String, Rect> frame) {
        super(menu, inventory, title);
        this.key = key;
        this.frame = frame;
        this.tour = new TourHost(() -> tour, this::anchor);
        imageWidth = ReactorCatalystLayout.WIDTH;
        imageHeight = ReactorCatalystLayout.HEIGHT;
    }

    /** What the bed holds: the rows of the column right of the Unload group. */
    abstract List<Column.Row> rows();

    /** The column at a fixed place under the slot groups, placed on a door at {@code x}, {@code y}: no scroll there. */
    abstract Column fixed(int x, int y, Measure m);

    /** The message display's line, its hover and its tone. */
    abstract String message();

    abstract String messageHint();

    abstract int messageTone();

    /** A number for what the widgets show and where they stand: a change lays the door out again. */
    abstract long signature();

    /** A press of the key {@code key} of the fixed column. */
    void act(String key) {
    }

    /** A tour's anchor on the screen: the title, else the door's frame ({@link ReactorCatalystLayout#tourFrame}). */
    private @Nullable Rect anchor(String key, boolean reveal) {
        if (key.equals("title")) return strip().plate().moved(leftPos, topPos);
        return TourHost.resolve(frame.get(key), door, key, reveal, k -> tr(k), leftPos, topPos);
    }

    static Skin skin() {
        return ClientConfig.skin();
    }

    static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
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
        door.layout(ReactorCatalystLayout.COLUMN, rows(), m);
        door.keep((spec, slot) -> {
            throw new IllegalArgumentException("No entry on this door: " + spec.key());
        }, (spec, slot) -> addRenderableWidget(SkinButton.of(spec, slot, this::act, BedSlotsScreen::skin)));
        for (var p : fixed(leftPos, topPos, m).rows())
            if (p.row() instanceof Column.Buttons b)
                for (var spec : b.buttons()) addRenderableWidget(SkinButton.of(spec, p.slots().get(spec.key()), this::act, BedSlotsScreen::skin));
        signature = signature();
        String theme = tr(ClientConfig.theme() == ClientConfig.Theme.DARK ? "fluid.theme.dark" : "fluid.theme.light");
        var titleKeys = FluidGuiLayout.titleKeys(imageWidth, true);
        var themeKey = titleKeys.get(0).moved(leftPos, topPos);
        addRenderableWidget(new SkinButton(themeKey.x(), themeKey.y(), themeKey.w(), themeKey.h(), Component.literal(theme), b -> {
            ClientConfig.toggleTheme();
            rebuildWidgets();
        }, BedSlotsScreen::skin)).icon(Skin.Icon.THEME).setTooltip(Tooltip.create(Component.literal(theme + "\n").append(Component.translatable("gui.icheme.fluid.theme.hint"))));
        var help = tour.key(titleKeys.get(1).moved(leftPos, topPos), BedSlotsScreen::skin);
        if (help != null) addRenderableWidget(help);
        door.place(leftPos, topPos);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        // The menu's data arrives after the screen opens, and changes with each move: the door follows.
        if (signature() != signature) rebuildWidgets();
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
            skin.group(canvas, ReactorCatalystLayout.LOAD_GROUP, List.of(tr(key + "load")));
            skin.group(canvas, ReactorCatalystLayout.UNLOAD_GROUP, List.of(tr(key + "unload")));
            for (var r : ReactorCatalystLayout.slots()) skin.slot(canvas, r);
        });
        g.pose().popPose();
    }

    /** The title strip, the message display, the fixed column and the column of what the bed holds, over the items. */
    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        var skin = skin();
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        var m = GuiCanvas.measure(font);
        int hx = mouseX - leftPos, hy = mouseY - topPos;
        canvas.batch(() -> {
            var strip = strip();
            skin.title(canvas, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, strip.kind());
            if (strip.name() != null) {
                int[] at = TitleStrip.textAt(strip.name());
                skin.text(canvas, TitleStrip.text(currentName(), strip.name(), m), at[0], at[1], Palette.TEXT);
            }
            var display = ReactorCatalystLayout.DISPLAY;
            skin.status(canvas, display, font.plainSubstrByWidth(message(), display.w()), messageTone());
            if (ReactorCatalystLayout.WINDOW.contains(hx, hy)) hovered = messageHint();
            var fixed = fixed(0, 0, m);
            fixed.draw(canvas, 0, skin);
            String fixedHint = fixed.hover(hx, hy);
            if (fixedHint != null) hovered = fixedHint;
            door.place(rows(), m);
            String hint = door.draw(canvas, skin, hx, hy);
            if (hint != null) hovered = hint;
        });
    }
}
