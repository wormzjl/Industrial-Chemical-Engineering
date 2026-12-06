package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * What a display wall's mirrored Flowsheet page shows (control system brief 20, section 4.2), in the looking client's units and
 * language, no Minecraft class: its station's plant sheet with the bubbles' values, the alarm line and the framed part of the
 * sheet (null: fit all), and its console's values (brief B: the readings it records, the strip at the wall's right).
 *
 * @param plant  the station's plant sheet; null before a view arrived
 * @param shown  the bubbles' values and tones by reading key, as the console's Flowsheet page shows them
 * @param alarm  the alarm line, as the console's status line reads it; empty while no alarm is not acknowledged
 * @param framed the framed part of the sheet in design px; null to fit all
 * @param values the console's values in the order recorded; empty: no strip
 */
public record WallView(@Nullable PlantSheet plant, Map<String, PlantOverlay.Shown> shown, String alarm, @Nullable Rect framed,
                       List<ValueStrip.Readout> values) {
    public WallView {
        shown = Map.copyOf(shown);
        Objects.requireNonNull(alarm);
        values = List.copyOf(values);
    }

    /** A view with no values. */
    public WallView(@Nullable PlantSheet plant, Map<String, PlantOverlay.Shown> shown, String alarm, @Nullable Rect framed) {
        this(plant, shown, alarm, framed, List.of());
    }
}
