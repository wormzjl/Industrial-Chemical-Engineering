package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.CoolingFigure.Connection;
import com.wormzjl.icheme.client.gui.common.CoolingFigure.Flow;
import com.wormzjl.icheme.client.gui.common.CoolingFigure.Input;
import com.wormzjl.icheme.client.gui.common.CoolingFigure.Instrument;
import com.wormzjl.icheme.client.gui.common.CoolingFigure.Kind;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoolingFigureTest {
    private static final Measure FONT = Measure.fixed(6);
    private static final Rect COMPACT = new Rect(11, 97, 118, 70);
    private static final Rect STANDARD = new Rect(165, 80, 108, 113);
    private static final List<Connection> PROCESS = List.of(
            new Connection("inlet", true, Flow.UNAVAILABLE, List.of("inlet")),
            new Connection("outlet", false, Flow.BOTH, List.of("outlet")));

    @Test
    void coolingTowersKeepBasinNozzlesAndLevelTransmitterAccessibleInBothLayouts() {
        var level = new Instrument("LT", List.of("Liquid level", "0.6 m"));
        for (var area : List.of(COMPACT, STANDARD)) {
            for (var kind : List.of(Kind.INDUCED_TOWER, Kind.NATURAL_TOWER)) {
                var input = new Input(kind, PROCESS, .4, List.of(CoolingFigure.BASIN), level, true);
                var layout = CoolingFigure.layout(area, input, FONT);
                assertEquals(Set.of("inlet", "outlet", CoolingFigure.BASIN), hitKeys(layout, level.tooltip()));
            }
        }
    }

    @Test
    void airCoolerExposesProcessInletAndOutletAcrossTheBundle() {
        var input = new Input(Kind.AIR_COOLER, PROCESS, Double.NaN, List.of(), null, true);
        for (var area : List.of(COMPACT, STANDARD)) {
            var layout = CoolingFigure.layout(area, input, FONT);
            assertEquals(Set.of("inlet", "outlet"), hitKeys(layout, List.of()));
            int centerX = area.x() + area.w() / 2;
            assertNull(layout.hit(centerX, area.y() + area.h() / 2));
            assertNull(layout.hit(centerX, area.y() - 1));
        }
    }

    private static Set<String> hitKeys(CoolingFigure.Layout layout, List<String> instrumentTip) {
        var area = layout.area();
        var found = new HashSet<String>();
        boolean instrumentFound = instrumentTip.isEmpty();
        for (int x = area.x(); x < area.right(); x++) {
            for (int y = area.y(); y < area.bottom(); y++) {
                var key = layout.hit(x, y);
                if (key != null) {
                    found.add(key);
                    assertEquals(List.of(key), layout.tip(x, y));
                } else if (layout.tip(x, y).equals(instrumentTip)) {
                    instrumentFound = true;
                }
            }
        }
        assertTrue(instrumentFound);
        return found;
    }
}
