package com.wormzjl.icheme.client.gui.common.kit;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** One mouse and keyboard actuator for a {@link RotarySwitch}. */
public final class RotarySwitchWidget extends AbstractButton {
    private final Component off, on;
    private final Supplier<Skin> skin;
    private final Supplier<RotarySwitch.State> state;
    private final BooleanSupplier enabled;
    private final Consumer<Boolean> command;

    /** Binds a selector to its column slot and the screen's existing actions. */
    public static RotarySwitchWidget of(Column.Selector selector, Rect slot, Supplier<Skin> skin,
                                       BooleanSupplier waiting, Consumer<String> action) {
        var target = selector.target();
        var hint = target.hint() == null ? null : Component.literal(target.hint());
        return new RotarySwitchWidget(slot, Component.literal(selector.title()), Component.literal(selector.off().text()),
                Component.literal(selector.on().text()), hint, skin, () -> selector.state(waiting.getAsBoolean()),
                target::active, on -> action.accept((on ? selector.on() : selector.off()).key()));
    }

    /**
     * The caller supplies the visible position, pending flag, permission, and current skin. A press queues the opposite
     * position. A pending position remains interactive.
     */
    public RotarySwitchWidget(Rect slot, Component title, Component off, Component on, @Nullable Component hint,
                              Supplier<Skin> skin, Supplier<RotarySwitch.State> state, BooleanSupplier enabled, Consumer<Boolean> command) {
        super(slot.x(), slot.y(), slot.w(), slot.h(), title);
        this.off = off;
        this.on = on;
        this.skin = skin;
        this.state = state;
        this.enabled = enabled;
        this.command = command;
        if (hint != null) setTooltip(Tooltip.create(hint));
    }

    @Override
    public boolean isActive() {
        return super.isActive() && enabled.getAsBoolean();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return isActive() && super.mouseClicked(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return isActive() && super.keyPressed(key, scan, modifiers);
    }

    @Override
    public @Nullable ComponentPath nextFocusPath(FocusNavigationEvent event) {
        return isActive() ? super.nextFocusPath(event) : null;
    }

    @Override
    public void onPress() {
        if (!super.isActive() || !enabled.getAsBoolean()) return;
        var shown = state.get();
        command.accept(!shown.on());
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var shown = state.get();
        boolean hover = isHoveredOrFocused() && isActive();
        var canvas = GuiCanvas.of(graphics, Minecraft.getInstance().font);
        RotarySwitch.draw(canvas, skin.get(), new Rect(getX(), getY(), width, height), shown, off.getString(), on.getString(), hover);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narration) {
        var shown = state.get();
        var position = getMessage().copy().append(", ").append(shown.on() ? on : off);
        narration.add(NarratedElementType.TITLE, wrapDefaultNarrationMessage(position));
        if (isActive()) {
            narration.add(NarratedElementType.USAGE, Component.translatable(isFocused()
                    ? "narration.button.usage.focused" : "narration.button.usage.hovered"));
        }
    }
}
