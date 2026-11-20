package com.wormzjl.icheme.client.gui.common.kit;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class RotarySwitchWidgetTest {
    @Test
    void aPressUsesTheAcknowledgedPositionAndWaitsForAnAnswer() {
        var shown = new AtomicReference<>(new RotarySwitch.State(false, false));
        var commands = new ArrayList<Boolean>();
        var widget = new RotarySwitchWidget(new Rect(0, 0, RotarySwitch.WIDTH, RotarySwitch.HEIGHT),
                Component.literal("Run"), Component.literal("Off"), Component.literal("On"), null,
                () -> PanelSkin.LIGHT, shown::get, () -> true, requested -> {
                    commands.add(requested);
                    shown.set(new RotarySwitch.State(shown.get().on(), true));
                });

        widget.onPress();
        widget.onPress();
        assertFalse(widget.mouseClicked(50, 18, 0));
        assertFalse(widget.keyPressed(32, 0, 0));
        assertEquals(List.of(true), commands);

        shown.set(new RotarySwitch.State(false, false)); // Start refused: the selector remains Off.
        widget.onPress();
        assertEquals(List.of(true, true), commands);

        shown.set(new RotarySwitch.State(true, false)); // Start accepted: the next request is Stop.
        widget.onPress();
        widget.onPress();
        assertEquals(List.of(true, true, false), commands);
    }
}
