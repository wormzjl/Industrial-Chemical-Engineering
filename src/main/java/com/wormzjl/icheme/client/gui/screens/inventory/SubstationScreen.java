package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.MachineOverview;
import com.wormzjl.icheme.client.gui.common.SubstationColumn;
import com.wormzjl.icheme.client.gui.common.ScreenTours;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.DoorInput;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.KitDoor;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.SkinButton;
import com.wormzjl.icheme.network.SubstationNetwork;
import com.wormzjl.icheme.world.inventory.SubstationMenu;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

/**
 * An electrical substation's own page (batch 2026-12-01-control-system, brief 18, step 6): the machine page's frame (the
 * title strip with the structure's name, the Overview tab, the message display, the door column, the HMI glass, the footer
 * with Close and Datasheet), the door column from {@link SubstationColumn}, and its cabinets and nameplate on the glass. It
 * shows the view its session last received and sends nothing that changes the plant.
 */
public final class SubstationScreen extends AbstractContainerScreen<SubstationMenu> {
    private final KitDoor door = new KitDoor();
    private final ScrollView overviewScroll = new ScrollView();
    private MachineOverview.Layout layout;
    private @Nullable String hovered;
    /** The page's help tour, opened by the ? key left of the theme key. */
    private final com.wormzjl.icheme.client.gui.tutorial.TourHost tour = new com.wormzjl.icheme.client.gui.tutorial.TourHost(() -> ScreenTours.SUBSTATION, this::anchor);

    /** A tour's anchor on the screen: the title, the display, else the door's Readings group (ScreenTours.machine's frame). */
    private @Nullable Rect anchor(String key, boolean reveal) {
        if (key.equals("title")) return strip().plate().moved(leftPos, topPos);
        return com.wormzjl.icheme.client.gui.tutorial.TourHost.resolve(ScreenTours.machine(imageWidth, imageHeight, true, false).get(key), door, key, reveal,
                SubstationScreen::tr, leftPos, topPos);
    }

    public SubstationScreen(SubstationMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        inventoryLabelY = 1000;
    }

    private static Skin skin() {
        return ClientConfig.skin();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    private List<Column.Row> rows() {
        return SubstationColumn.rows(SubstationColumn.input(menu.view()), SubstationScreen::tr);
    }

    private String currentName() {
        return minecraft == null || minecraft.level == null ? "" : EquipmentStructure.name(minecraft.level, menu.origin());
    }

    private TitleStrip.Strip strip() {
        return TitleStrip.placeKeys(imageWidth, 2, title.getString(), GuiCanvas.measure(font));
    }

    @Override
    protected void init() {
        imageWidth = FluidGuiLayout.imageWidth(width);
        imageHeight = FluidGuiLayout.imageHeight(height);
        super.init();
        titleLabelY = -1000;
        var m = GuiCanvas.measure(font);
        layout = MachineOverview.layout(imageWidth, imageHeight);
        door.layout(layout.door(), rows(), m);
        overviewScroll.layout(layout.viewport(), layout.barX(), layout.contentHeight());
        // The door holds meters only: no widget to keep.
        door.keep((field, slot) -> null, (spec, slot) -> addRenderableWidget(SkinButton.of(spec, slot, key -> {}, SubstationScreen::skin)));
        var tab = FluidGuiLayout.tabs(imageWidth, 1).getFirst();
        var overview = push(tr("fluid.overview"), new Rect(tab.x(), 29, tab.width(), 18), () -> {}).latched(true);
        overview.active = false;
        String theme = tr(ClientConfig.theme() == ClientConfig.Theme.DARK ? "fluid.theme.dark" : "fluid.theme.light");
        var titleKeys = FluidGuiLayout.titleKeys(imageWidth, true);
        push(theme, titleKeys.get(0), () -> {
            ClientConfig.toggleTheme();
            rebuildWidgets();
        }).icon(Skin.Icon.THEME).setTooltip(Tooltip.create(Component.literal(theme + "\n").append(Component.translatable("gui.icheme.fluid.theme.hint"))));
        var help = tour.key(titleKeys.get(1).moved(leftPos, topPos), SubstationScreen::skin);
        if (help != null) addRenderableWidget(help);
        int by = imageHeight - 27;
        push(tr("fluid.close"), new Rect(10, by, 50, 18), this::onClose);
        push(tr("fluid.datasheet"), new Rect(66, by, 60, 18), () -> SubstationNetwork.datasheet(menu.containerId))
                .setTooltip(Tooltip.create(Component.translatable("gui.icheme.fluid.datasheet.hint")));
        door.place(leftPos, topPos);
    }

    private SkinButton push(String text, Rect at, Runnable run) {
        return addRenderableWidget(new SkinButton(leftPos + at.x(), topPos + at.y(), at.w(), at.h(), Component.literal(text), b -> run.run(), SubstationScreen::skin));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        door.place(leftPos, topPos);
        hovered = null;
        // An open tour takes the pointer: the page under it shows no hover.
        int px = tour.pointer(mouseX), py = tour.pointer(mouseY);
        GuiCanvas.of(g, font).batch(() -> super.render(g, px, py, partialTick));
        DoorInput.overlay(this, g, font, tour, hovered, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        skin().page(canvas, new Rect(0, 0, imageWidth, imageHeight));
        skin().well(canvas, layout.glass());
        g.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        var skin = skin();
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        int hx = mouseX - leftPos, hy = mouseY - topPos;
        var strip = strip();
        skin.title(canvas, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, strip.kind());
        if (strip.name() != null) {
            int[] at = TitleStrip.textAt(strip.name());
            skin.text(canvas, TitleStrip.text(currentName(), strip.name(), GuiCanvas.measure(font)), at[0], at[1], Palette.TEXT);
        }
        // The status, once, on the message display: an alarm, else which way the power goes.
        var v = menu.view();
        var word = v == null ? null : SubstationColumn.status(v);
        String status = word == null ? tr("machine.waiting_first") : tr(word.key());
        int tone = word != null && word.warns() ? Palette.WARN : Palette.MUTED;
        int width = imageWidth - 20;
        String shown = font.plainSubstrByWidth(status, width);
        skin.status(canvas, new Rect(10, 59, width, 9), shown, tone);
        if (hx >= 10 && hx < 10 + width && hy >= 55 && hy < 69) hovered = word == null ? status : status + "\n" + tr(word.key() + ".hint");
        skin.vDivider(canvas, layout.glass().x() - 2, FluidGuiLayout.DOOR_TOP, imageHeight - FluidGuiLayout.DOOR_FOOT);
        skin.hDivider(canvas, 8, imageWidth - 8, imageHeight - 35);
        door.place(rows(), GuiCanvas.measure(font));
        String hint = door.draw(canvas, skin, hx, hy);
        if (hint != null) hovered = hint;
        overviewScroll.shown(v != null);
        SubstationColumn.draw(canvas, layout, overviewScroll.offset(), v, SubstationScreen::tr);
        overviewScroll.drawBar(canvas, skin);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return DoorInput.press(this, font, tour, door, x, y, leftPos, topPos, button)
                || overviewScroll.press(x - leftPos, y - topPos, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return door.drag(y - topPos) || overviewScroll.drag(y - topPos) || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        door.release();
        overviewScroll.release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return DoorInput.wheel(tour, door, x, y, leftPos, topPos, vertical)
                || overviewScroll.wheel(x - leftPos, y - topPos, vertical) || super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return tour.keyPressed(key) || super.keyPressed(key, scan, modifiers);
    }
}
