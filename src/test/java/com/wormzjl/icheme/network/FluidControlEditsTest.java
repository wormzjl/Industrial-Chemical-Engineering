package com.wormzjl.icheme.network;

import com.wormzjl.icheme.network.FluidNetwork.Controls;
import com.wormzjl.icheme.network.FluidNetwork.Power;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.SlurryFeed;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FluidControlEditsTest {
    @Test
    void aSecondMenuKeepsThePendingSwitchAndTheFirstMenuCanReverseIt() {
        var published = form(Power.ON, 100000, 0.01);
        var off = form(Power.OFF, 100000, 0.01);
        var projected = FluidNetwork.mergeEdits(published, published, off);
        var higherPressure = form(Power.ON, 150000, 0.01);
        projected = FluidNetwork.mergeEdits(projected, published, higherPressure);
        assertEquals(Power.OFF, projected.power());
        assertEquals(150000, projected.pressure());

        var onAndHigherFlow = form(Power.ON, 100000, 0.02);
        var finalSettings = FluidNetwork.mergeEdits(projected, off, onAndHigherFlow);
        assertEquals(Power.ON, finalSettings.power());
        assertEquals(150000, finalSettings.pressure());
        assertEquals(0.02, finalSettings.volumeFlow());
    }

    @Test
    void stoppingTheBurnersKeepsTheProjectedTargetWhenTheDraftIsOutOfRange() {
        var domain = com.wormzjl.icheme.fluid.support.FluidTestSupport.networkModel().domain();
        double target = 450;
        assertEquals(target, FluidNetwork.stoppedBurnerTarget(domain, target, domain.envelope().maximumTemperature() + 1));
        assertEquals(500, FluidNetwork.stoppedBurnerTarget(domain, target, 500));
    }

    @Test
    void anInducedTowerAcceptsOnlyItsTemperatureTarget() {
        var saved = CoolingTower.induced(10, 2, 2, 1);
        var requested = CoolingTower.induced(12, 3, 1, 1).withSetPoint(301.15);
        assertEquals(saved.withSetPoint(301.15), FluidNetwork.towerTarget(saved, requested), "only the target moves, never the geometry");
        assertThrows(IllegalArgumentException.class, () -> CoolingTower.induced(10, 2, 2, 1).withControl(CoolingTower.Mode.FAN_SPEED, .4, 298.15),
                "a fan tower has no manual fan speed");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.towerTarget(CoolingTower.natural(60), requested));
    }

    /** WP8 after WP7: a natural-draft tower's form ends at its blowdown target; a fan tower's goes on to its fan control. */
    @Test
    void aNaturalTowersFormEndsAtItsBlowdownTarget() {
        var natural = CoolingTower.natural(40);
        var fan = CoolingTower.induced(10, 2, 2, 1);
        var basin = new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec(natural.basinVolume(), 298.15, 101325, new double[]{1}, SlurryFeed.NONE,
                CoolingTower.BASIN_DEPTH, true);
        var fanBasin = new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec(fan.basinVolume(), 298.15, 101325, new double[]{1}, SlurryFeed.NONE,
                CoolingTower.BASIN_DEPTH, true).withTower(fan);
        assertTrue(FluidNetwork.towerTdsOnly(basin.withTower(natural), towerForm(natural).withTowerTds(800e-6)), "the form carries the passive tower");
        assertTrue(FluidNetwork.towerTdsOnly(basin.withTower(natural), towerForm(null).withTowerTds(800e-6)));
        assertFalse(FluidNetwork.towerTdsOnly(fanBasin, towerForm(fan).withTowerTds(800e-6)), "a fan tower's target goes on to its fan control");
        assertTrue(FluidNetwork.towerTdsOnly(fanBasin, towerForm(null).withTowerTds(800e-6)));
        assertFalse(FluidNetwork.towerTdsOnly(basin.withTower(natural), towerForm(natural)), "no target sent");
        assertFalse(FluidNetwork.towerTdsOnly(basin, towerForm(null).withTowerTds(800e-6)), "no tower");
    }

    /**
     * A trickle-bed reactor's sets (batch 2026-12-11-catalyst-trickle-bed, W4.4): three zones, the upper distributor only
     * redistributing, the lower one's valve 2 kg/s; the outlet set 60 bar, the lower valve set to 1.2 kg/s.
     */
    private static final FluidDeviceSpec.Reactor REACTOR = new FluidDeviceSpec.Reactor(2.4, new double[]{2, 6, 8}, new double[]{0, 0, 0}, 0b10,
            new double[]{0, 2}, new int[]{0, 1}, new double[]{1, 3}, true, 60e5, new double[]{0, 1.2}, 0, 0);
    private static final FluidDeviceSpec VESSEL = new FluidDeviceSpec(1, 298.15, 101325, new double[]{1});

    /** The outlet set and each valve's set merge by themselves: a second menu's outlet edit keeps the first one's pending valve set. */
    @Test
    void aReactorsSetsMergeOneByOne() {
        var published = form(Power.ON, 100000, 0.01).withReactor(new FluidNetwork.ReactorSets(60e5, new double[]{0, 1.2, 0.5}));
        var valve = published.withReactor(new FluidNetwork.ReactorSets(60e5, new double[]{0, 1.6, 0.5}));
        var projected = FluidNetwork.mergeEdits(published, published, valve);
        assertEquals(new FluidNetwork.ReactorSets(60e5, new double[]{0, 1.6, 0.5}), projected.reactor(), "one quench index changes, the others stay");
        var outlet = published.withReactor(new FluidNetwork.ReactorSets(62e5, new double[]{0, 1.2, 0.5}));
        projected = FluidNetwork.mergeEdits(projected, published, outlet);
        assertEquals(new FluidNetwork.ReactorSets(62e5, new double[]{0, 1.6, 0.5}), projected.reactor(), "the outlet change merges; the pending valve set stays");
        var other = published.withReactor(new FluidNetwork.ReactorSets(60e5, new double[]{0, 1.2, 0.9}));
        projected = FluidNetwork.mergeEdits(projected, published, other);
        assertEquals(new FluidNetwork.ReactorSets(62e5, new double[]{0, 1.6, 0.9}), projected.reactor(), "a third valve's step leaves both");
        assertEquals(100000, projected.pressure(), "nothing else moves");
        assertEquals(published.reactor(), FluidNetwork.ReactorSets.of(VESSEL.withReactor(new FluidDeviceSpec.Reactor(2.4, new double[]{2, 6, 8, 3},
                new double[]{0, 0, 0, 0}, 0b110, new double[]{0, 2, 1}, new int[0], new double[0], true, 60e5, new double[]{0, 1.2, 0.5}, 0, 0))),
                "the form opens on the stored sets");
        assertNull(FluidNetwork.ReactorSets.of(VESSEL), "a vessel that is no reactor has no sets");
        assertNull(FluidNetwork.mergeEdits(form(Power.ON, 100000, 0.01), form(Power.ON, 100000, 0.01), form(Power.ON, 100000, 0.01)).reactor());
    }

    /** The engine's application in the vessel's case: the ranges, a redistributor's 0, the refusals in words. */
    @Test
    void theEngineChecksAReactorsSets() {
        var spec = VESSEL.withReactor(REACTOR);
        var moved = FluidNetwork.reactorSets(spec, new FluidNetwork.ReactorSets(55e5, new double[]{0, 1.5})).reactor();
        assertEquals(55e5, moved.outletSet(), "the outlet set taken");
        assertArrayEquals(new double[]{0, 1.5}, moved.quenchSets(), "the valve set taken");
        assertEquals(REACTOR.inletStep(), moved.inletStep(), "the port steps are the engine's");
        assertArrayEquals(new double[]{0, 2}, FluidNetwork.reactorSets(spec, new FluidNetwork.ReactorSets(60e5, new double[]{0, 2})).reactor().quenchSets(),
                "a valve's whole capacity taken");
        var above = assertThrows(IllegalArgumentException.class, () -> FluidNetwork.reactorSets(spec, new FluidNetwork.ReactorSets(60e5, new double[]{0, 7})));
        assertEquals("FV-2 passes from 0 to 2 kg/s", above.getMessage(), "a set above its valve's capacity is refused by its number");
        assertArrayEquals(new double[]{0, 1.2}, FluidNetwork.reactorSets(spec, new FluidNetwork.ReactorSets(60e5, new double[]{0.8, 1.2})).reactor().quenchSets(),
                "a set on a distributor that does not inject is 0");
        var below = assertThrows(IllegalArgumentException.class, () -> FluidNetwork.reactorSets(spec, new FluidNetwork.ReactorSets(60e5, new double[]{0, -0.1})));
        assertEquals("FV-2 passes from 0 to 2 kg/s", below.getMessage());
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.reactorSets(spec, new FluidNetwork.ReactorSets(60e5, new double[]{0, Double.NaN})));
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.reactorSets(spec, new FluidNetwork.ReactorSets(0, new double[]{0, 1.2})), "the outlet set above 0");
        double top = com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_OPERATING_PRESSURE;
        assertEquals(top, FluidNetwork.reactorSets(spec, new FluidNetwork.ReactorSets(top, new double[]{0, 1.2})).reactor().outletSet(), "the top taken");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.reactorSets(spec, new FluidNetwork.ReactorSets(top + 1e5, new double[]{0, 1.2})));
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.reactorSets(spec, new FluidNetwork.ReactorSets(60e5, new double[]{1.2})), "another layout");
        // A reactor built with no outlet set keeps its 0 while its valve is set.
        var unset = VESSEL.withReactor(REACTOR.withSets(0, new double[]{0, 0}));
        assertEquals(0, FluidNetwork.reactorSets(unset, new FluidNetwork.ReactorSets(0, new double[]{0, 1})).reactor().outletSet());
        assertSame(spec, FluidNetwork.reactorSets(spec, new FluidNetwork.ReactorSets(60e5, new double[]{0, 1.2})), "the stored sets sent back: nothing changes");
        assertSame(VESSEL, FluidNetwork.reactorSets(VESSEL, new FluidNetwork.ReactorSets(60e5, new double[]{0, 1.2})), "a vessel that is no reactor: the sets are ignored");
        assertSame(spec, FluidNetwork.reactorSets(spec, null), "no sets sent");
    }

    private static Controls towerForm(CoolingTower tower) {
        return new Controls(298.15, 101325, 0.05, 0.000045, 0, 500000, new double[]{1}, SlurryFeed.NONE,
                FluidNetwork.DEFAULT_PRESSURE_RATIO, Power.ON, com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.PRESSURE, 0, null, tower);
    }

    private static Controls form(Power power, double pressure, double flow) {
        return new Controls(298.15, pressure, 0.05, 0.000045, flow, 500000,
                new double[]{1}, SlurryFeed.NONE, FluidNetwork.DEFAULT_PRESSURE_RATIO, power);
    }
}
