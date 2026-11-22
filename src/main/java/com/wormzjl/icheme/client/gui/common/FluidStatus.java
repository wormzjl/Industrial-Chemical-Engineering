package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.science.fluid.thermo.DataRangeNotices;

/** What of the published fluid status is shown at the selected information level. */
public final class FluidStatus {
    private FluidStatus() {
    }

    public static String forDisplay(String status, InformationDetail detail) {
        if (detail.detailed()) return status;
        int start = status.indexOf(DataRangeNotices.STATUS_MARKER);
        if (start < 0) return status;
        // A device can append machine modes, alarms or other clauses after the island's status.
        int end = status.indexOf(" / ", start + DataRangeNotices.STATUS_MARKER.length());
        return status.substring(0, start) + (end < 0 ? "" : status.substring(end));
    }
}
