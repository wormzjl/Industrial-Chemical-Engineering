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

/** One mouse and keyboard actuator for a {@link RotarySwitch}. Its position always comes from the screen's snapshot. */
public final class RotarySwitchWidget extends AbstractButton {
    private final Component off, on;
    private final Supplier<Skin> skin;
    private final Supplier<RotarySwitch.State> state;
    private final BooleanSupplier enabled;
    private final Consumer<Boolean> command;

    /**
     * The caller supplies the acknowledged position and waiting flag live, separate from its permission to operate the
     * switch, and the panel's current skin. A press requests the opposite position through {@code command}; a queued
     * command makes later presses inert.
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
        return super.isActive() && enabled.getAsBoolean() && !state.get().waiting();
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
        if (!shown.waiting()) command.accept(!shown.on());
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var shown = state.get();
        boolean hover = isHoveredOrFocused() && super.isActive() && enabled.getAsBoolean() && !shown.waiting();
        var canvas = GuiCanvas.of(graphics, Minecraft.getInstance().font);
        RotarySwitch.draw(canvas, skin.get(), new Rect(getX(), getY(), width, height), shown, off.getString(), on.getString(), hover);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narration) {
        var shown = state.get();
        var position = getMessage().copy().append(", ").append(shown.on() ? on : off);
        narration.add(NarratedElementType.TITLE, wrapDefaultNarrationMessage(position));
        if (super.isActive() && enabled.getAsBoolean() && !shown.waiting()) {
            narration.add(NarratedElementType.USAGE, Component.translatable(isFocused()
                    ? "narration.button.usage.focused" : "narration.button.usage.hovered"));
        }
    }
}
