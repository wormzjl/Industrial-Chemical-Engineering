package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.HeatOrder;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.HeatControl;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A heat side's orders (batch 2026-12-01-control-system, brief 9 step 2, owner decision of 2026-12-02): the last of a side's
 * outlet, duty and effort written is its order; a kettle's tubes and an air cooler take it on their own heat law's path, an
 * exchanger side on its fitted bypass's valves (never an internal bypass); the side's own control acts again when the order
 * goes; a write out of range is clamped or refused, never thrown into the engine's slice.
 */
class HeatOrderTest {
    private static final UUID BOX = new UUID(0, 1);
    private static final long SIDE = 40;
    /** An air cooler on its outlet with a freeze guard, its fans at 60 %. */
    static final HeatUnit AIR = new HeatUnit(HeatSides.Unit.AIR_COOLER, HeatSides.Side.TUBE, 40, 0)
            .withControl(new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 320, 270, .6));
    /** A kettle's tubes on a duty, 30 % of the steam round the bundle. */
    static final HeatUnit KETTLE = new HeatUnit(HeatSides.Unit.KETTLE, HeatSides.Side.TUBE, 40, 13)
            .withControl(new HeatUnit.Control(HeatUnit.Mode.DUTY, 1e5, 0, .3));
    /** An exchanger's tube side with its bypass fitted, its trim on an outlet with a low limit, 25 % round the exchanger. */
    static final HeatUnit FITTED = new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, 40, 13)
            .withExchangerBypass(ExchangerBypass.TUBE_PAIRED)
            .withTrim(new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 330, 280, .25));

    /** The record ControlPlans.apply built for an outlet plan before brief 9, as it was written there. */
    private static HeatControl before(HeatUnit base, double set) {
        return new HeatControl(HeatControl.Target.OUTLET_TEMPERATURE, set, base.control().lowLimit(),
                base.fans() ? base.control().share() : 1 - base.control().share());
    }

    @Test
    void anOutletOrderBuildsTheRecordTheOutletPlanBuiltBefore() {
        for (var base : new HeatUnit[] {AIR, KETTLE}) {
            var order = new HeatOrder(HeatControl.Target.OUTLET_TEMPERATURE, 310);
            assertEquals(before(base, 310), ControlPlans.heatControl(base, order), base.unit() + ": equal records, no outlet loop moves");
        }
    }

    @Test
    void aDutyAndAnEffortOrderBuildTheirsOnTheSidesOwnPath() {
        assertEquals(new HeatControl(HeatControl.Target.DUTY, 2e5, 0, .7),
                ControlPlans.heatControl(KETTLE, new HeatOrder(HeatControl.Target.DUTY, 2e5)), "the tubes' manual share through the bundle kept");
        assertEquals(new HeatControl(HeatControl.Target.MANUAL, 0, 0, .4),
                ControlPlans.heatControl(KETTLE, new HeatOrder(HeatControl.Target.MANUAL, .4)), "an effort is held as the manual one");
        assertEquals(new HeatControl(HeatControl.Target.DUTY, 3e5, 270, .6),
                ControlPlans.heatControl(AIR, new HeatOrder(HeatControl.Target.DUTY, 3e5)), "an air cooler's fans and its freeze guard kept");
        assertEquals(new HeatControl(HeatControl.Target.MANUAL, 0, 270, .9),
                ControlPlans.heatControl(AIR, new HeatOrder(HeatControl.Target.MANUAL, .9)));
    }

    @Test
    void anExchangerSidesOrderActsOnItsFittedBypassNeverOnItsHeatSide() {
        var order = new HeatOrder(HeatControl.Target.OUTLET_TEMPERATURE, 315);
        assertNull(ControlPlans.heatControl(FITTED, order), "the exchanger's heat law takes no controller: it has no internal bypass");
        assertEquals(FITTED.controller(), ControlPlans.heatControl(FITTED, null));
        assertEquals(new HeatControl(HeatControl.Target.OUTLET_TEMPERATURE, 315, 280, .75), order.trim(FITTED),
                "the trim's own low limit and its share through the exchanger");
        assertEquals(new HeatControl(HeatControl.Target.DUTY, 5e4, 280, .75), new HeatOrder(HeatControl.Target.DUTY, 5e4).trim(FITTED));
        assertEquals(new HeatControl(HeatControl.Target.MANUAL, 0, 280, .2), new HeatOrder(HeatControl.Target.MANUAL, .2).trim(FITTED),
                "an effort of 0.2: a fifth of the feed through the exchanger");
        assertEquals(FITTED.trimController().lowLimit(), order.trim(FITTED).lowLimit());
        assertEquals(FITTED.trimController().manual(), order.trim(FITTED).manual());
    }

    @Test
    void theLastOfASidesHeatWritesIsItsOrderAndTheSidesOwnControlActsAgainWhenItGoes() {
        var plans = new ControlPlans(null);
        var writes = new LinkedHashMap<ControlOutput, HandleWrite>();
        writes.put(ControlOutput.of(SIDE, ControlOutput.Kind.HEAT_OUTLET), new HandleWrite.Value(320));
        writes.put(ControlOutput.of(SIDE, ControlOutput.Kind.HEAT_DUTY), new HandleWrite.Value(4e4));
        plans.scanned(BOX, writes);
        assertEquals(Set.of(SIDE), plans.commit());
        assertEquals(new HeatOrder(HeatControl.Target.DUTY, 4e4), plans.heat(SIDE), "the duty, written last");
        plans.scanned(BOX, Map.of(ControlOutput.of(SIDE, ControlOutput.Kind.HEAT_EFFORT), new HandleWrite.Value(.5)));
        assertEquals(Set.of(SIDE), plans.commit());
        assertEquals(new HeatOrder(HeatControl.Target.MANUAL, .5), plans.heat(SIDE));
        plans.retain(Set.of());
        assertEquals(Set.of(SIDE), plans.commit());
        assertNull(plans.heat(SIDE));
        assertEquals(KETTLE.controller(), ControlPlans.heatControl(KETTLE, plans.heat(SIDE)), "the side's own control, its settings kept as facts");
        assertTrue(plans.isEmpty());
    }

    @Test
    void anEffortAndADutyOutOfRangeAreClampedAndABadOutletIsRefusedWithoutAThrowInTheSlice() {
        var effort = ControlLaw.write(ControlOutput.of(SIDE, ControlOutput.Kind.HEAT_EFFORT), 1.2, Dimension.FRACTION, null, new UUID(1, 1), 0, 0);
        assertEquals(1, ((HandleWrite.Value) effort.write()).value(), "an effort of 1.2 holds at 1");
        var duty = ControlLaw.write(ControlOutput.of(SIDE, ControlOutput.Kind.HEAT_DUTY), -1, Dimension.POWER, null, new UUID(1, 1), 0, 0);
        assertEquals(0, ((HandleWrite.Value) duty.write()).value(), "a duty of -1 W holds at 0");
        // The write refuses (a status where it is caught: INVALID SETTINGS in a loop, a program's invalid write), so no order the
        // slice cannot build is ever planned.
        assertThrows(IllegalArgumentException.class,
                () -> ControlLaw.write(ControlOutput.of(SIDE, ControlOutput.Kind.HEAT_OUTLET), -5, Dimension.TEMPERATURE, null, new UUID(1, 1), 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> ControlLaw.write(ControlOutput.of(SIDE, ControlOutput.Kind.HEAT_EFFORT), Double.NaN, Dimension.FRACTION, null, new UUID(1, 1), 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new HeatOrder(HeatControl.Target.MANUAL, 1.2));
        assertThrows(IllegalArgumentException.class, () -> new HeatOrder(HeatControl.Target.DUTY, -1));
        assertEquals(ControlOutput.Kind.HEAT_DUTY, ControlPlans.heatKind(HeatControl.Target.DUTY));
        assertEquals(ControlOutput.Kind.HEAT_EFFORT, ControlPlans.heatKind(HeatControl.Target.MANUAL));
        assertEquals(ControlOutput.Kind.HEAT_OUTLET, ControlPlans.heatKind(HeatControl.Target.OUTLET_TEMPERATURE));
    }
}
