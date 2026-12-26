package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.wormzjl.icheme.science.fluid.network.FlowControl;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The plans kept by box (batch 2026-12-01-control-system, brief 4 step 3): a box scans when it is due, and the plans are the
 * union of every box's last writes. No world: the plans' commit reads none.
 */
class ControlPlansTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    private static final FlowControl.ControlValve LAW = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 2, new UUID(5, 1), 3);

    private static Map<ControlOutput, HandleWrite> valve(long host, double target) {
        return Map.of(ControlOutput.of(host, ControlOutput.Kind.VALVE_MASS_FLOW), new HandleWrite.Valve(LAW.withMassTarget(target)));
    }

    @Test
    void aScanOfOneBoxLeavesAnothersPlanAndTheChangedSetSaysOnlyTheMovedHosts() {
        var plans = new ControlPlans(null);
        plans.scanned(A, valve(10, 1));
        plans.scanned(B, valve(20, 2));
        assertEquals(Set.of(10L, 20L), plans.commit());
        plans.scanned(A, valve(10, 1.5));
        assertEquals(Set.of(10L), plans.commit(), "only box A's host moved");
        assertEquals(1.5, plans.valve(10).massTarget());
        assertEquals(2, plans.valve(20).massTarget(), "box B's plan stays");
        plans.scanned(A, valve(10, 1.5));
        assertEquals(Set.of(), plans.commit(), "the same write moves nothing");
    }

    @Test
    void aBoxThatNoLongerRunsLosesItsPlanAtTheCadence() {
        var plans = new ControlPlans(null);
        plans.scanned(A, valve(10, 1));
        plans.scanned(B, valve(20, 2));
        plans.commit();
        plans.retain(Set.of(B));
        assertEquals(Set.of(10L), plans.commit());
        assertNull(plans.valve(10));
        assertEquals(2, plans.valve(20).massTarget());
        plans.retain(Set.of());
        assertEquals(Set.of(20L), plans.commit());
        assertEquals(true, plans.isEmpty());
    }

    @Test
    void twoBoxesColumnFeedsGiveTheLowestAndWakeNothing() {
        var plans = new ControlPlans(null);
        plans.scanned(A, Map.of(ControlOutput.of(30, ControlOutput.Kind.COLUMN_FEED), new HandleWrite.Feed(5, 2)));
        plans.scanned(B, Map.of(ControlOutput.of(31, ControlOutput.Kind.COLUMN_FEED), new HandleWrite.Feed(5, 1)));
        assertEquals(Set.of(), plans.commit(), "a column's feed plan is read at its own cycle: no island wakes");
        assertEquals(1, plans.columnFeed(5));
        plans.scanned(B, Map.of());
        plans.commit();
        assertEquals(2, plans.columnFeed(5), "box A's feed stands once B plans none");
    }

    @Test
    void ofTwoBoxesWritingOneHandleTheLaterInIdOrderStands() {
        var plans = new ControlPlans(null);
        plans.scanned(B, valve(10, 2));
        plans.scanned(A, valve(10, 1));
        plans.commit();
        assertEquals(2, plans.valve(10).massTarget(), "B after A, as one map of every box's writes in id order");
    }

    /**
     * A shaft unit's writes give one order (brief 8): its run where written, the last of speed, flow and pressure written its
     * mode and target, a generator's power its target; a changed order names its unit, and the order goes with its writes.
     */
    @Test
    void aDrivesWritesGiveOneOrderTheLastOfSpeedFlowAndPressureItsMode() {
        var plans = new ControlPlans(null);
        var writes = new java.util.LinkedHashMap<ControlOutput, HandleWrite>();
        writes.put(ControlOutput.of(7, ControlOutput.Kind.DRIVE_RUN), new HandleWrite.Value(0));
        writes.put(ControlOutput.of(7, ControlOutput.Kind.DRIVE_FLOW), new HandleWrite.Value(.01));
        writes.put(ControlOutput.of(7, ControlOutput.Kind.DRIVE_SPEED), new HandleWrite.Value(1500));
        plans.scanned(A, writes);
        assertEquals(Set.of(7L), plans.commit());
        assertEquals(new com.wormzjl.icheme.runtime.fluid.DriveOrder(false, com.wormzjl.icheme.science.machine.ShaftTrain.Mode.SPEED, 1500), plans.drive(7));
        assertEquals(writes, plans.driveWrites(7));
        plans.scanned(A, writes);
        assertEquals(Set.of(), plans.commit(), "the same order: no change");
        var generator = Map.<ControlOutput, HandleWrite>of(ControlOutput.of(8, ControlOutput.Kind.GENERATOR_POWER), new HandleWrite.Value(3e5));
        plans.scanned(A, generator);
        assertEquals(Set.of(7L, 8L), plans.commit());
        assertNull(plans.drive(7), "no write: its own settings act");
        assertEquals(new com.wormzjl.icheme.runtime.fluid.DriveOrder(null, null, 3e5), plans.drive(8));
    }

    // ---- set points (control system brief 17) ---------------------------------------------------------------------------------

    /** Column unit 5, run from host 30: condenser 320 K, reflux 2.0, reboiler 5e4 J/mol, two steam inlets, a cooling pumparound. */
    private static final long UNIT = 5, COLUMN = 30;
    private static final com.wormzjl.icheme.science.plant.column.Setpoints SAVED = new com.wormzjl.icheme.science.plant.column.Setpoints(
            10, 10, 320, 2, 5e4, new double[]{.1, .2}, new double[]{.3}, new double[]{-4e4});
    private static final int CYCLE = com.wormzjl.icheme.runtime.fluid.ColumnOperation.CYCLE_TICKS;

    /** Plans over column {@link #UNIT}'s saved set points, at the tick {@code tick[0]}. */
    private static ControlPlans columnPlans(long[] tick) {
        return new ControlPlans(null, unit -> unit == UNIT ? SAVED : null, () -> tick[0]);
    }

    private static Map<ControlOutput, HandleWrite> column(ControlOutput.Kind kind, int index, double value) {
        return Map.of(ControlOutput.of(COLUMN, kind, index), new HandleWrite.Setpoint(UNIT, value));
    }

    private static Double plan(ControlPlans plans, ControlOutput.Kind kind, int index) {
        return plans.setPlan(ControlOutput.of(UNIT, kind, index));
    }

    /** 4.3: a first write is compared with the saved set point; inside its band it changes nothing, outside it plans. */
    @Test
    void aFirstWriteInsideItsBandOfTheSavedSetPointChangesNothing() {
        long[] tick = {1000};
        var plans = columnPlans(tick);
        plans.scanned(A, column(ControlOutput.Kind.COLUMN_REFLUX, 0, 2.03));
        assertEquals(Set.of(), plans.commit());
        assertNull(plan(plans, ControlOutput.Kind.COLUMN_REFLUX, 0), "2.03 lies within 2 % of the saved 2.0: the saved value acts");
        plans.scanned(A, column(ControlOutput.Kind.COLUMN_CONDENSER, 0, 320.9));
        plans.commit();
        assertNull(plan(plans, ControlOutput.Kind.COLUMN_CONDENSER, 0), "0.9 K: within the condenser's 1 K");
        plans.scanned(A, column(ControlOutput.Kind.COLUMN_CONDENSER, 0, 321.5));
        assertEquals(Set.of(), plans.commit(), "a column's plan is read at its own cycle: no island wakes");
        assertEquals(321.5, plan(plans, ControlOutput.Kind.COLUMN_CONDENSER, 0));
        assertEquals(Map.of(ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_CONDENSER), 321.5), plans.columnPlans(UNIT));
    }

    /** 4.3: once a plan stands, a write replaces it only outside its band, and at most once a column cycle. */
    @Test
    void aPlanMovesOnlyOutsideItsBandAndOnceACycle() {
        long[] tick = {1000};
        var plans = columnPlans(tick);
        plans.scanned(A, column(ControlOutput.Kind.COLUMN_REFLUX, 0, 2.5));
        plans.commit();
        assertEquals(2.5, plan(plans, ControlOutput.Kind.COLUMN_REFLUX, 0));
        tick[0] += CYCLE;
        plans.scanned(A, column(ControlOutput.Kind.COLUMN_REFLUX, 0, 2.54));
        plans.commit();
        assertEquals(2.5, plan(plans, ControlOutput.Kind.COLUMN_REFLUX, 0), "1.6 % of the plan in force: it stands");
        tick[0] += 1;
        plans.scanned(A, column(ControlOutput.Kind.COLUMN_REFLUX, 0, 3));
        plans.commit();
        assertEquals(3, plan(plans, ControlOutput.Kind.COLUMN_REFLUX, 0), "a write inside the band was no change: a cycle has passed");
        tick[0] += 1;
        plans.scanned(A, column(ControlOutput.Kind.COLUMN_REFLUX, 0, 3.5));
        plans.commit();
        assertEquals(3, plan(plans, ControlOutput.Kind.COLUMN_REFLUX, 0), "a cycle has not passed since the last change");
        tick[0] += CYCLE - 2;
        plans.commit();
        assertEquals(3, plan(plans, ControlOutput.Kind.COLUMN_REFLUX, 0), "one tick short of a cycle");
        tick[0] += 1;
        plans.commit();
        assertEquals(3.5, plan(plans, ControlOutput.Kind.COLUMN_REFLUX, 0), "a cycle on: the box's last write takes");
    }

    /** 4.3: several writes of one cadence to one column are one change; each takes where it lies outside its band. */
    @Test
    void severalWritesToOneColumnAreOneChange() {
        long[] tick = {1000};
        var plans = columnPlans(tick);
        var writes = new java.util.HashMap<ControlOutput, HandleWrite>();
        writes.putAll(column(ControlOutput.Kind.COLUMN_REFLUX, 0, 2.2));
        writes.putAll(column(ControlOutput.Kind.COLUMN_STEAM, 2, .3));
        writes.putAll(column(ControlOutput.Kind.COLUMN_PUMPAROUND, 1, -4.1e4));
        plans.scanned(A, writes);
        plans.commit();
        assertEquals(2.2, plan(plans, ControlOutput.Kind.COLUMN_REFLUX, 0));
        assertEquals(.3, plan(plans, ControlOutput.Kind.COLUMN_STEAM, 2));
        assertNull(plan(plans, ControlOutput.Kind.COLUMN_PUMPAROUND, 1), "2.5 % of the pumparound's duty: within its 5 %");
        assertNull(plan(plans, ControlOutput.Kind.COLUMN_STEAM, 1), "steam inlet 1 is not written");
        tick[0] += 1;
        plans.scanned(A, column(ControlOutput.Kind.COLUMN_DRAW, 3, .5));
        plans.commit();
        assertNull(plan(plans, ControlOutput.Kind.COLUMN_DRAW, 3), "a draw the column does not have plans nothing");
    }

    /** 4.2: when the holder lets go its plan leaves at the next commit, and that is the column's change for the cycle. */
    @Test
    void aPlanLeavesWithItsHolderAndTheNextWriterWaitsACycle() {
        long[] tick = {1000};
        var plans = columnPlans(tick);
        plans.scanned(A, column(ControlOutput.Kind.COLUMN_REFLUX, 0, 2.5));
        plans.commit();
        tick[0] += CYCLE;
        plans.retain(Set.of());
        plans.commit();
        assertNull(plan(plans, ControlOutput.Kind.COLUMN_REFLUX, 0), "the saved table returns");
        assertEquals(true, plans.isEmpty());
        tick[0] += 1;
        plans.scanned(B, column(ControlOutput.Kind.COLUMN_REBOILER, 0, 6e4));
        plans.commit();
        assertNull(plan(plans, ControlOutput.Kind.COLUMN_REBOILER, 0), "the release was the column's change for this cycle");
        tick[0] += CYCLE;
        plans.commit();
        assertEquals(6e4, plan(plans, ControlOutput.Kind.COLUMN_REBOILER, 0));
    }

    /** 4.3 (parent's ruling): two boxes writing one column in different cadences share its once-a-cycle limit. */
    @Test
    void twoBoxesOnOneColumnShareItsCycle() {
        long[] tick = {1000};
        var plans = columnPlans(tick);
        plans.scanned(A, column(ControlOutput.Kind.COLUMN_REFLUX, 0, 2.5));
        plans.commit();
        tick[0] += 20;
        plans.scanned(B, column(ControlOutput.Kind.COLUMN_REBOILER, 0, 6e4));
        plans.commit();
        assertEquals(2.5, plan(plans, ControlOutput.Kind.COLUMN_REFLUX, 0), "A's plan stands");
        assertNull(plan(plans, ControlOutput.Kind.COLUMN_REBOILER, 0), "B waits for the next cycle");
        tick[0] += CYCLE - 20;
        plans.commit();
        assertEquals(6e4, plan(plans, ControlOutput.Kind.COLUMN_REBOILER, 0), "a cycle after A's change, B's takes");
        assertEquals(2.5, plan(plans, ControlOutput.Kind.COLUMN_REFLUX, 0));
    }

    /** 4.3: a converter's and a desalter's set points have no band; a change names its host, and the plan leaves with its holder. */
    @Test
    void aConvertersAndADesaltersSetPointsHaveNoBand() {
        long[] tick = {1000};
        var plans = columnPlans(tick);
        var rate = ControlOutput.of(40, ControlOutput.Kind.CONVERTER_RATE);
        var ratio = ControlOutput.of(41, ControlOutput.Kind.DESALTER_RATIO);
        plans.scanned(A, Map.of(rate, new HandleWrite.Value(.002), ratio, new HandleWrite.Value(.05)));
        assertEquals(Set.of(40L, 41L), plans.commit());
        assertEquals(.002, plans.setPlan(rate));
        plans.scanned(A, Map.of(rate, new HandleWrite.Value(.00201), ratio, new HandleWrite.Value(.05)));
        assertEquals(Set.of(40L), plans.commit(), "any change of a converter's rate takes at once");
        assertEquals(.00201, plans.setPlan(rate));
        plans.retain(Set.of());
        assertEquals(Set.of(40L, 41L), plans.commit());
        assertNull(plans.setPlan(ratio));
    }

    /** 4.3: the bands, from the owner's numbers and the column's own drift bands. */
    @Test
    void theBandsAreTheOwnersNumbers() {
        assertEquals(1, ControlPlans.CONDENSER_BAND);
        assertEquals(.02, ControlPlans.RATIO_BAND);
        assertEquals(.02, ControlPlans.STEAM_BAND);
        assertEquals(.05, ControlPlans.PUMPAROUND_BAND);
        assertEquals(false, ControlPlans.outsideBand(ControlOutput.Kind.COLUMN_DRAW, .305, .3));
        assertEquals(true, ControlPlans.outsideBand(ControlOutput.Kind.COLUMN_DRAW, .307, .3));
        assertEquals(true, ControlPlans.outsideBand(ControlOutput.Kind.COLUMN_STEAM, .01, 0), "from no steam any steam moves");
    }

    /** 4.2 (step 3): the column's set points with its plans in place; a plan they cannot hold is refused, never taken. */
    @Test
    void aColumnsPlansStandInItsSavedSetPoints() {
        var planned = ControlPlans.planned(SAVED, Map.of(
                ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_CONDENSER), 330.,
                ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_REFLUX), 3.,
                ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_REBOILER), 6e4,
                ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_STEAM, 2), .25,
                ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_DRAW, 1), .35,
                ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_PUMPAROUND, 1), -5e4));
        assertEquals(new com.wormzjl.icheme.science.plant.column.Setpoints(10, 10, 330, 3, 6e4, new double[]{.1, .25}, new double[]{.35}, new double[]{-5e4}), planned);
        assertEquals(new com.wormzjl.icheme.science.plant.column.Setpoints(10, 10, 320, 2, 5e4, new double[]{.1, .2}, new double[]{.3}, new double[]{-4e4}), SAVED,
                "the saved set points do not change");
        assertThrows(IllegalArgumentException.class, () -> ControlPlans.planned(SAVED, Map.of(ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_PUMPAROUND, 1), 4e4)),
                "a cooling pumparound planned to heat");
        assertThrows(IllegalArgumentException.class, () -> ControlPlans.planned(SAVED, Map.of(ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_DRAW, 2), .1)),
                "a draw the set points do not hold");
    }

    /** Brief 17, step 6: a column set point's handle names the Operation entry its line stands under (the index from 1, the entry's from 0). */
    @Test
    void aSetPointsHandleNamesItsOperationEntry() {
        assertEquals("condenser", ControlPlans.entryKey(ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_CONDENSER)));
        assertEquals("reflux", ControlPlans.entryKey(ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_REFLUX)));
        assertEquals("reboiler", ControlPlans.entryKey(ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_REBOILER)));
        assertEquals("steam:0", ControlPlans.entryKey(ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_STEAM, 1)));
        assertEquals("draw:1", ControlPlans.entryKey(ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_DRAW, 2)));
        assertEquals("pumparound:3", ControlPlans.entryKey(ControlOutput.of(UNIT, ControlOutput.Kind.COLUMN_PUMPAROUND, 4)));
        assertThrows(IllegalArgumentException.class, () -> ControlPlans.entryKey(ControlOutput.of(UNIT, ControlOutput.Kind.CONVERTER_RATE)));
    }

    /** WP8: a boiler's and a tower's set points have no band; a change names its host; the writes' clamps. */
    @Test
    void aBoilersSetPointsHaveNoBand() {
        long[] tick = {1000};
        var plans = columnPlans(tick);
        var set = ControlOutput.of(50, ControlOutput.Kind.BOILER_PRESSURE);
        var tds = ControlOutput.of(50, ControlOutput.Kind.BOILER_TDS);
        var tower = ControlOutput.of(51, ControlOutput.Kind.TOWER_TDS);
        plans.scanned(A, Map.of(set, new HandleWrite.Value(10.1e5), tds, new HandleWrite.Value(2500e-6), tower, new HandleWrite.Value(550e-6)));
        assertEquals(Set.of(50L, 51L), plans.commit());
        assertEquals(10.1e5, plans.setPlan(set));
        plans.scanned(A, Map.of(set, new HandleWrite.Value(10.1e5), tds, new HandleWrite.Value(2501e-6), tower, new HandleWrite.Value(550e-6)));
        assertEquals(Set.of(50L), plans.commit(), "any change of a target takes at once");
        plans.retain(Set.of());
        assertEquals(Set.of(50L, 51L), plans.commit());
        assertNull(plans.setPlan(set));
        assertThrows(IllegalArgumentException.class, () -> write(set, 0));
        assertThrows(IllegalArgumentException.class, () -> write(tds, -1e-6));
        assertThrows(IllegalArgumentException.class, () -> write(tower, Double.NaN));
    }

    /**
     * W4.1: a reactor's quench flow sets are plans by distributor: each index its own key, no band, a plan of 0 kept (the valve
     * closed), a change naming the host, and every plan gone with its holder; a write below 0 holds 0, one not finite is refused.
     */
    @Test
    void aReactorsQuenchSetsArePlansByDistributor() {
        long[] tick = {1000};
        var plans = columnPlans(tick);
        var first = ControlOutput.of(52, ControlOutput.Kind.REACTOR_QUENCH, 1);
        var third = ControlOutput.of(52, ControlOutput.Kind.REACTOR_QUENCH, 3);
        plans.scanned(A, Map.of(first, new HandleWrite.Value(1.2), third, new HandleWrite.Value(0)));
        assertEquals(Set.of(52L), plans.commit());
        assertEquals(1.2, plans.setPlan(first));
        assertEquals(0.0, plans.setPlan(third), "a plan of 0 stands");
        assertNull(plans.setPlan(ControlOutput.of(52, ControlOutput.Kind.REACTOR_QUENCH, 2)), "a distributor no one writes has none");
        plans.scanned(A, Map.of(first, new HandleWrite.Value(1.21), third, new HandleWrite.Value(0)));
        assertEquals(Set.of(52L), plans.commit(), "no band: any change takes at once");
        assertEquals(1.21, plans.setPlan(first));
        plans.retain(Set.of());
        assertEquals(Set.of(52L), plans.commit());
        assertNull(plans.setPlan(first));
        assertNull(plans.setPlan(third));
        assertEquals(0.0, ((HandleWrite.Value) write(first, -.5)).value(), "a set below 0 holds 0");
        assertThrows(IllegalArgumentException.class, () -> write(first, Double.NaN));
    }

    /** An adsorber set's plans (batch 2026-12-25-pressure-swing-adsorption, W3): no band, a stop is a plan, and every plan goes with its holder. */
    @Test
    void anAdsorberSetsPlansTakeAtOnce() {
        long[] tick = {1000};
        var plans = columnPlans(tick);
        var time = ControlOutput.of(52, ControlOutput.Kind.ADSORBER_STEP_TIME);
        var run = ControlOutput.of(52, ControlOutput.Kind.ADSORBER_RUN);
        plans.scanned(A, Map.of(time, new HandleWrite.Value(120), run, new HandleWrite.Value(0)));
        assertEquals(Set.of(52L), plans.commit());
        assertEquals(120.0, plans.setPlan(time));
        assertEquals(0.0, plans.setPlan(run), "a stop is a plan");
        plans.retain(Set.of());
        assertEquals(Set.of(52L), plans.commit());
        assertNull(plans.setPlan(time));
        assertNull(plans.setPlan(run));
        assertEquals(0.0, ((HandleWrite.Value) write(time, -5)).value());
        assertEquals(1.0, ((HandleWrite.Value) write(run, 3)).value());
        assertThrows(IllegalArgumentException.class, () -> write(time, Double.NaN));
    }

    private static HandleWrite write(ControlOutput output, double value) {
        return ControlLaw.write(output, value, output.dimension(), null, new UUID(0, 9), 1, 0).write();
    }
}
