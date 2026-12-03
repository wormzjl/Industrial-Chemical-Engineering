package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.runtime.control.WallFacts;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * What a display wall shows (control system brief 20, section 4.2), in the looking client's units and language, no Minecraft
 * class: the wall's title and layout, its station's plant sheet with the bubbles' values, its chosen readings, the alarm line,
 * the alarms (layout C lists them), the plotted readings' last 30 minutes (layout C) and the framed part of the sheet (null:
 * fit all).
 *
 * @param plant  the station's plant sheet; null before a view arrived
 * @param shown  the bubbles' values and tones by reading key, as the console's Flowsheet page shows them
 * @param alarm  the alarm line, as the console's status line reads it; empty while no alarm is not acknowledged
 * @param framed the framed part of the sheet in design px; null to fit all
 */
public record WallView(String title, WallFacts.Layout layout, @Nullable PlantSheet plant, Map<String, PlantOverlay.Shown> shown,
                       List<Readout> readouts, String alarm, List<Alarm> alarms, List<TrendPlot.Line> trends, @Nullable Rect framed) {
    public WallView {
        Objects.requireNonNull(title);
        Objects.requireNonNull(layout);
        shown = Map.copyOf(shown);
        readouts = List.copyOf(readouts);
        Objects.requireNonNull(alarm);
        alarms = List.copyOf(alarms);
        trends = List.copyOf(trends);
    }

    /**
     * One chosen reading: its tag ID, its mode word (AUTO, HAND or its alarm's word; empty for none), its name, its value and unit
     * formatted, where the value stands in its instrument's span (0 to 1; NaN with no span: no bar), and its tone (0 plain, 1 no
     * value, 2 an alarm not acknowledged, 3 an acknowledged one; PlantOverlay.Shown's tones).
     */
    public record Readout(String key, String tag, String mode, String name, String value, String unit, double fraction, int tone) {
        public Readout {
            Objects.requireNonNull(key);
            Objects.requireNonNull(tag);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(name);
            Objects.requireNonNull(value);
            Objects.requireNonNull(unit);
        }

        /** Whether it draws a bar: only where its instrument has a span. */
        public boolean bar() {
            return !Double.isNaN(fraction);
        }
    }

    /** One alarm as the console lists it: its reading's key (empty for a program alarm), its line, acknowledged or not. */
    public record Alarm(String key, String line, boolean acknowledged) {
        public Alarm {
            Objects.requireNonNull(key);
            Objects.requireNonNull(line);
        }
    }
}
