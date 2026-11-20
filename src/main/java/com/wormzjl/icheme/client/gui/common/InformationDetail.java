package com.wormzjl.icheme.client.gui.common;

import java.util.Locale;

/** The client-wide visibility of scientific data notes on process screens. */
public enum InformationDetail {
    NORMAL,
    DETAILED;

    public boolean detailed() {
        return this == DETAILED;
    }

    /**
     * The column's published advisory channel combines property package evidence with operating
     * observations from the acceptance audit. Keep the operating messages in either mode.
     */
    public boolean showsColumnAdvisory(String text) {
        if (detailed()) return true;
        String advisory = text.toLowerCase(Locale.ROOT);
        if (advisory.startsWith("warning: ")) {
            return !advisory.contains("uses continued properties outside the")
                    && !advisory.contains("uses water properties continued");
        }
        return advisory.startsWith("cooled tray ")
                || advisory.startsWith("smallest cooled-tray ")
                || advisory.startsWith("free water returned with the reflux:")
                || advisory.startsWith("wet trays:");
    }
}
