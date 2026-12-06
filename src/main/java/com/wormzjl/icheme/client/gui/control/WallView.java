package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * What a display wall's mirrored Flowsheet page shows (control system brief 20, section 4.2), in the looking client's units and
 * language, no Minecraft class: its station's plant sheet with the bubbles' values, the alarm line and the framed part of the
 * sheet (null: fit all).
 *
 * @param plant  the station's plant sheet; null before a view arrived
 * @param shown  the bubbles' values and tones by reading key, as the console's Flowsheet page shows them
 * @param alarm  the alarm line, as the console's status line reads it; empty while no alarm is not acknowledged
 * @param framed the framed part of the sheet in design px; null to fit all
 */
public record WallView(@Nullable PlantSheet plant, Map<String, PlantOverlay.Shown> shown, String alarm, @Nullable Rect framed) {
    public WallView {
        shown = Map.copyOf(shown);
        Objects.requireNonNull(alarm);
    }
}
