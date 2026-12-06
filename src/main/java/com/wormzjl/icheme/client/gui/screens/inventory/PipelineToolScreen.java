package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.PaintSwatch;
import com.wormzjl.icheme.client.gui.common.ProcessUi;
import com.wormzjl.icheme.client.gui.common.ScreenTours;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.DoorInput;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.KitDoor;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitch;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitchWidget;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.SkinButton;
import com.wormzjl.icheme.client.gui.common.kit.SkinField;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.world.inventory.PipelineToolMenu;
import com.wormzjl.icheme.world.item.PipeLayingToolItem;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * The Piping Multitool settings on a panel door. The opening menu supplies the saved mode, bore and paints without
 * process requests. The bore, paint channels and rack preference are kept as drafts when the player switches modes.
 */
public final class PipelineToolScreen extends AbstractContainerScreen<PipelineToolMenu> {
    private static final int WIDTH = 230;
    private final KitDoor door = new KitDoor();
    private String bore;
    private @Nullable Double parsed;
    /** The paint drafts, saved with the bore, each 0xRRGGBB or {@link Paint#BARE}: the primary ({@link Paint#BODY}) and the secondary ({@link Paint#STRUCTURE}). */
    private final int[] paints = new int[2];
    /** The channel the palette, the custom field and bare steel edit. */
    private int channel = Paint.BODY;
    private PipelineToolMode mode;
    private boolean snapToPipeRack;
    private @Nullable EditBox custom;
    private @Nullable SkinButton bare, save;
    private @Nullable String hovered;
    /** The page's help tour (batch 2026-11-12-tutorial-system, P6), opened by the ? key at the title row's right. */
    private final com.wormzjl.icheme.client.gui.tutorial.TourHost tour = new com.wormzjl.icheme.client.gui.tutorial.TourHost(
            () -> ScreenTours.pipelineTool(mode), this::anchor);

    public PipelineToolScreen(PipelineToolMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = WIDTH;
        inventoryLabelY = 1000;
        bore = Double.toString(menu.initialSettings().diameter());
        paints[Paint.BODY] = menu.initialPaint();
        paints[Paint.STRUCTURE] = menu.initialSecondary();
        mode = menu.initialMode();
        snapToPipeRack = menu.initialSnapToPipeRack();
    }

    private static Skin skin() {
        return ClientConfig.skin();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    private List<Column.Row> rows(boolean valid) {
        var draft = new DialogColumns.PipelineTool(mode, channel, paints[channel] == Paint.BARE, valid, snapToPipeRack);
        return DialogColumns.pipelineTool(draft, PipelineToolScreen::tr);
    }

    @Override
    protected void init() {
        var m = GuiCanvas.measure(font);
        // Sized for the column with its warning line, so the panel keeps its size while the player types.
        var tallest = rows(false);
        int column = Column.place(tallest, 10, DialogColumns.TOP, WIDTH - 20, m, Column.Metrics.COMPACT).bounds().h();
        imageHeight = Math.min(DialogColumns.TOP + column + DialogColumns.FOOTER, height - 8);
        super.init();
        custom = null;
        bare = null;
        door.layout(new Rect(10, DialogColumns.TOP, WIDTH - 20, imageHeight - DialogColumns.TOP - DialogColumns.FOOTER), tallest, m);
        var placed = door.place(rows(true), m);
        door.keep(this::box, (spec, slot) -> {
            var button = addRenderableWidget(SkinButton.of(spec, slot, this::act, PipelineToolScreen::skin));
            if (spec.key().equals("bare")) bare = button;
            return button;
        }, (spec, slot) -> addRenderableWidget(new RotarySwitchWidget(slot, Component.literal(spec.title()),
                Component.literal(spec.off().text()), Component.literal(spec.on().text()), Component.literal(spec.on().hint()),
                PipelineToolScreen::skin, () -> new RotarySwitch.State(snapToPipeRack, false), () -> true,
                on -> snapToPipeRack = on)));
        // The palette in the Paint group's gap: each swatch outlined while it is the edited colour.
        var swatches = DialogColumns.palette(placed, Paint.PALETTE.size());
        for (int i = 0; i < swatches.size(); i++) {
            var slot = swatches.get(i);
            var swatch = new PaintSwatch(slot.x(), slot.y(), Paint.PALETTE.get(i), () -> paints[channel], this::paint);
            swatch.setWidth(slot.w());
            door.keep(addRenderableWidget(swatch), slot);
        }
        var footer = DialogColumns.footer(WIDTH, imageHeight, 2);
        addRenderableWidget(push(CommonComponents.GUI_CANCEL.getString(), footer.get(0), this::onClose));
        save = addRenderableWidget(push(tr("pipeline_tool.save"), footer.get(1), this::save).primary(true));
        validate();
        var help = tour.key(ScreenTours.help(imageWidth).moved(leftPos, topPos), PipelineToolScreen::skin);
        if (help != null) addRenderableWidget(help);
        door.place(leftPos, topPos);
    }

    /** A tour's anchor on the screen: the title, Cancel or Save, else a door row's widget or group (ScreenTours.dialog). */
    private @Nullable Rect anchor(String key, boolean reveal) {
        var frame = ScreenTours.dialog(imageWidth, imageHeight, title.getString(), GuiCanvas.measure(font), List.of("cancel", "save"));
        return com.wormzjl.icheme.client.gui.tutorial.TourHost.resolve(frame.get(key), door, key, reveal, PipelineToolScreen::tr, leftPos, topPos);
    }

    private SkinButton push(String text, Rect at, Runnable run) {
        return new SkinButton(leftPos + at.x(), topPos + at.y(), at.w(), at.h(), Component.literal(text), b -> run.run(), PipelineToolScreen::skin);
    }

    /** The bore's LCD entry, or the custom colour's: the edited channel's colour as RRGGBB, painting it once six digits are typed. */
    private AbstractWidget box(Column.Field f, Rect slot) {
        var box = new SkinField(font, slot.x(), slot.y(), slot.w(), slot.h(), Component.literal(f.label()), PipelineToolScreen::skin);
        box.setTooltip(Tooltip.create(Component.literal(f.hint() == null ? f.label() : f.label() + "\n" + f.hint())));
        if (f.key().equals("bore")) {
            box.setMaxLength(32);
            box.setValue(bore);
            box.setResponder(text -> {
                bore = text;
                validate();
            });
            setInitialFocus(box);
        } else {
            box.setMaxLength(7);
            box.setFilter(text -> text.matches("#?[0-9a-fA-F]{0,6}"));
            box.setValue(rgb(paints[channel]));
            box.setResponder(text -> {
                if (Paint.isHex(text)) paint(Paint.parseHex(text));
            });
            custom = box;
        }
        return addRenderableWidget(box);
    }

    /** A colour as the custom field shows it: RRGGBB (its # left out, so six digits fit the box), blank for bare steel. */
    private static String rgb(int colour) {
        return colour == Paint.BARE ? "" : Paint.hex(colour).substring(1);
    }

    private void act(String key) {
        if (key.startsWith("mode:")) {
            mode = PipelineToolMode.valueOf(key.substring(5).toUpperCase(Locale.ROOT));
            door.reset();
            rebuildWidgets();
        } else if (key.startsWith("channel:")) {
            channel = Integer.parseInt(key.substring(8));
            rebuildWidgets();
        } else if (key.equals("bare")) paint(Paint.BARE);
    }

    /**
     * Paints the edited channel {@code rgb}: bare steel latches while it is bare, and the custom field shows the colour
     * unless typed in. As on the constructor's Paint page, an unchanged colour stops here: the field's responder hears
     * its own setValue.
     */
    private void paint(int rgb) {
        if (paints[channel] == rgb) return;
        paints[channel] = rgb;
        if (bare != null) {
            bare.active = rgb != Paint.BARE;
            bare.latched(rgb == Paint.BARE);
        }
        if (custom != null && !custom.isFocused()) custom.setValue(rgb(rgb));
    }

    private void validate() {
        parsed = null;
        try {
            double value = Double.parseDouble(bore.trim());
            if (PipeLayingToolItem.Settings.valid(value)) parsed = value;
        } catch (NumberFormatException invalid) {
            // Incomplete text is a normal editing state; retain it until the player enters a valid value.
        }
        if (save != null) save.active = canSave();
    }

    private boolean canSave() {
        return !mode.usesBore() || parsed != null;
    }

    private void save() {
        validate();
        if (!canSave()) return;
        double diameter = parsed == null ? menu.initialSettings().diameter() : parsed;
        FluidNetwork.savePipelineTool(menu.containerId, diameter, paints[Paint.BODY], paints[Paint.STRUCTURE], mode, snapToPipeRack);
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        door.place(leftPos, topPos);
        hovered = null;
        // An open tour takes the pointer: the page under it shows no hover.
        super.render(g, tour.pointer(mouseX), tour.pointer(mouseY), partialTick);
        DoorInput.overlay(this, g, font, tour, hovered, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        skin().page(new GuiCanvas(g, font, leftPos, topPos), new Rect(0, 0, imageWidth, imageHeight));
        g.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        var skin = skin();
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        skin.title(canvas, 10, 10, font.plainSubstrByWidth(title.getString(), ScreenTours.titleRoom(imageWidth)));
        // Placed again for this frame's texts: the warning line follows the bore; the widgets keep their slots.
        door.place(rows(parsed != null), GuiCanvas.measure(font));
        hovered = door.draw(canvas, skin, mouseX - leftPos, mouseY - topPos);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return DoorInput.press(this, font, tour, door, x, y, leftPos, topPos, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return door.drag(y - topPos) || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        door.release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return DoorInput.wheel(tour, door, x, y, leftPos, topPos, vertical) || super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        return tour.isOpen() || super.charTyped(c, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (tour.keyPressed(key)) return true;
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            save();
            return true;
        }
        if (ProcessUi.textKeyPressed(this, key, scan, modifiers)) return true;
        return super.keyPressed(key, scan, modifiers);
    }
}
