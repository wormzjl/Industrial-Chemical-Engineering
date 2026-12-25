package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;

/**
 * The line under an entry that a data-network controller holds (control system brief 17, the parent's option A; the still's
 * door before it): "Controller: <value in force> <unit>" in the accent colour, its hint saying that the equipment follows the
 * controller while it runs and the player's setting again when it stops. It stands wherever a plan is in force, whatever its
 * value. One builder for the still's door and the column's, the converter's and the desalter's pages.
 */
public final class ControllerHeld {
    private ControllerHeld() {
    }

    /** The line for the value in force {@code shown} (its unit after it), with texts keyed under {@code gui.icheme.fluid.}. */
    public static Column.Paragraph row(String shown, HeatControlColumn.Texts t) {
        return row(shown, t, "");
    }

    /** As {@link #row(String, HeatControlColumn.Texts)}, with texts keyed under {@code prefix} ({@code "fluid."} under {@code gui.icheme.}). */
    public static Column.Paragraph row(String shown, HeatControlColumn.Texts t, String prefix) {
        return new Column.Paragraph(t.get(prefix + "controller_held", rounded(shown.trim())), Palette.ACCENT, t.get(prefix + "controller_held.hint"));
    }

    /** A value and its unit, the value to a meter's digits ({@link com.wormzjl.icheme.client.gui.common.kit.Format#meter}). */
    private static String rounded(String shown) {
        int unit = shown.indexOf(' ');
        return unit < 0 ? com.wormzjl.icheme.client.gui.common.kit.Format.meter(shown) : com.wormzjl.icheme.client.gui.common.kit.Format.meter(shown.substring(0, unit)) + shown.substring(unit);
    }
}
