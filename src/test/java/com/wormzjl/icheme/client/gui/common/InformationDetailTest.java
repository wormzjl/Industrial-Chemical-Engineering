package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InformationDetailTest {
    @Test
    void theClientConfigDefaultsToNormal() {
        assertEquals(List.of("gui", "information_detail"), ClientConfig.INFORMATION_DETAIL.getPath());
        assertEquals(InformationDetail.NORMAL, ClientConfig.INFORMATION_DETAIL.getDefault());
    }

    @Test
    void normalHidesPropertyEvidenceAndContinuationDetails() {
        var evidence = MaterialCatalog.bundled().requirePackage("icheme:refinery").evidence();
        assertTrue(evidence.stream().anyMatch(text -> text.startsWith("THERMAL_FIT:")));
        for (String text : evidence) {
            assertFalse(InformationDetail.NORMAL.showsColumnAdvisory(text), text);
            assertTrue(InformationDetail.DETAILED.showsColumnAdvisory(text), text);
        }
        for (String text : List.of(
                "Water viscosity follows a fitted curve that was supplied with this package.",
                "Warning: tray 4 uses continued properties outside the package data range",
                "Warning: the steam on tray 7 at 900.0 K uses water properties continued past their data (273.16 to 800 K)")) {
            assertFalse(InformationDetail.NORMAL.showsColumnAdvisory(text), text);
            assertTrue(InformationDetail.DETAILED.showsColumnAdvisory(text), text);
        }
    }

    @Test
    void operatingAdvisoriesRemainInBothLevels() {
        for (String text : List.of(
                "Warning: tray 16 is above its flood limit",
                "Warning: the flow-dependent tray pressure profile left the property package's pressure envelope; the column was published on the authored uniform drop instead",
                "cooled tray 6 is condensation-capped: vapor leaving/entering 0.001",
                "smallest cooled-tray vapor leaving/entering ratio: tray 6 at 0.04",
                "wet trays: [4, 5]; free water: 12.0/6.0 kmol/h",
                "free water returned with the reflux: 1.2 kmol/h; decanted product: 8.0 kmol/h")) {
            assertTrue(InformationDetail.NORMAL.showsColumnAdvisory(text), text);
            assertTrue(InformationDetail.DETAILED.showsColumnAdvisory(text), text);
        }
    }
}
