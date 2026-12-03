package com.wormzjl.icheme.science.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The composition sensor's sample tap (batch 2026-12-01-control-system; owner: "Dedicated sample tap now", "Side, in the
 * liquid"): every drum, tank and sphere has one place for it, a fitted probe the player's sensor takes. On a shell's side
 * the lance stands out by its length and its tip reaches into the liquid, in the lower half; on a sphere it is a dip probe
 * on the top platform. Its cable joins the shape's instrument wiring.
 */
class SampleTapTest {
    private static boolean tapped(EquipmentShape shape) {
        return shape.kind() == Kind.DRUM || shape.kind().storage();
    }

    @Test
    void everyDrumTankAndSphereHasOneSampleTapInItsLiquid() {
        int side = 0, top = 0;
        for (var base : EquipmentLayoutGoldenTest.shapes()) {
            if (!tapped(base)) continue;
            for (var heading : Heading.values()) {
                var shape = base.withFront(heading);
                var label = shape + " " + heading;
                var taps = EquipmentInstruments.of(shape).probes().stream().filter(p -> p.id().equals("sample_tap")).toList();
                assertEquals(1, taps.size(), label);
                var tap = taps.get(0);
                assertEquals(EquipmentInstruments.Quantity.COMPOSITION, tap.quantity(), label);
                assertTrue(tap.manual() && tap.display(), label + ": a fitted probe with its head");
                assertNotNull(tap.tip(), label + ": a tip in the contents");
                double[] n = tap.normal(), at = tap.tap(), head = tap.centre(), tip = tap.tip();
                if (tap.top()) {
                    top++;
                    assertTrue(tip[1] < at[1] - 1, label + ": the dip probe reaches down into the contents");
                    continue;
                }
                side++;
                assertEquals(0, n[1], 1e-12, label + ": a side tap is level");
                for (int axis = 0; axis < 3; axis++) {
                    assertEquals(at[axis] + InstrumentGeometry.LANCE * n[axis], head[axis], 1e-9, label + ": the head a lance's length out");
                    assertEquals(at[axis] - InstrumentGeometry.LANCE_DEPTH * n[axis], tip[axis], 1e-9, label + ": the tip inside");
                }
                // The vessel stands on its support: its lower half ends midway between the support's top and the shape's.
                double middle = (shape.support() + shape.sizeY()) / 2.0;
                assertTrue(at[1] <= middle, label + ": in the lower half, at " + at[1] + ", the middle at " + middle);
            }
        }
        assertTrue(side >= 24 && top >= 4, "side taps " + side + ", top taps " + top);
    }

    @Test
    void theSampleTapJoinsTheInstrumentWiring() {
        int checked = 0;
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            if (!tapped(shape)) continue;
            var wiring = ShapeRasterizer.instrumentWiring(shape, Set.of(), RenderDetail.NORMAL);
            assertEquals(List.of(), wiring.unresolved(), shape.toString());
            checked++;
        }
        assertTrue(checked >= 6, "shapes checked: " + checked);
    }
}
