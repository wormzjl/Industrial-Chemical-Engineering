package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VesselOverviewTest {
    private static final HeatControlColumn.Texts KEYS = (key, args) -> key;

    @Test
    void compositionGetsTheLargestPaneAndCompactControlsDoNotCoverIt() {
        for (int width = 300; width <= 790; width++) {
            for (int height : new int[]{180, 224, 254, 540}) {
                var layout = VesselOverview.layout(width, height);
                var frame = new Rect(0, 0, width, height);
                assertTrue(layout.readings().inside(frame));
                assertTrue(layout.figure().inside(frame));
                assertTrue(layout.composition().inside(frame));
                assertTrue(layout.composition().x() > layout.figure().right());
                assertTrue(layout.composition().w() > layout.figure().w());
                assertTrue(layout.composition().w() > layout.readings().w());
                assertEquals(height - 51, layout.composition().bottom());
                if (layout.compact()) {
                    assertEquals(layout.readings(), layout.figure());
                    assertTrue(layout.vesselTab().bottom() < layout.readings().y());
                    assertTrue(layout.readingsTab().right() < layout.composition().x());
                } else assertTrue(layout.readings().right() < layout.figure().x());
            }
        }
    }

    @Test
    void onlyFittedAccessoriesFollowTheVesselPressureReadingsAndPrecedeCorrosion() {
        var view = new FluidView(1, 1, 1, 1, "OPERATING", null, 0, List.of())
                .withIntegrity(new FluidView.Integrity(.12, .08, "", null, "steel"), null);
        var data = new DeviceMeters.Data(TopologyCompiler.Kind.RESERVOIR, view, List.of("Water"), List.of(.018),
                true, null, false, List.of());
        var meters = new DeviceMeters(data, null, DeviceMeters.PhaseRatioBasis.VOLUME, TemperatureUnit.CELSIUS,
                PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, false, KEYS);
        var accessories = VesselOverview.accessories(true, 250_000.0, 400_000.0, null,
                PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, KEYS);
        var wall = meters.wall(KEYS);
        var rows = VesselOverview.rows(meters, accessories, wall, KEYS);
        var groups = rows.stream().filter(Column.Group.class::isInstance).map(Column.Group.class::cast).toList();
        assertEquals(List.of("device_group.readings", "accessory.blanket.group", "accessory.relief.group", "overview.corrosion"),
                groups.stream().map(Column.Group::title).toList());
        assertEquals(3, groups.getFirst().rows().size());
        assertEquals("blanket", assertInstanceOf(Column.Field.class, groups.get(1).rows().getFirst()).key());
        assertEquals("relief", assertInstanceOf(Column.Field.class, groups.get(2).rows().getFirst()).key());
        assertTrue(groups.get(2).rows().stream().noneMatch(row -> row instanceof Column.Reading r && r.key().contains("pressure")));
        assertTrue(VesselOverview.accessories(false, null, null, null,
                PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, KEYS).isEmpty());
    }
}
