package com.wormzjl.icheme.network;

import com.wormzjl.icheme.network.FluidNetwork.Controls;
import com.wormzjl.icheme.network.FluidNetwork.Power;
import com.wormzjl.icheme.runtime.fluid.SlurryFeed;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    private static Controls towerForm(CoolingTower tower) {
        return new Controls(298.15, 101325, 0.05, 0.000045, 0, 500000, new double[]{1}, SlurryFeed.NONE,
                FluidNetwork.DEFAULT_PRESSURE_RATIO, Power.ON, com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.PRESSURE, 0, null, tower);
    }

    private static Controls form(Power power, double pressure, double flow) {
        return new Controls(298.15, pressure, 0.05, 0.000045, flow, 500000,
                new double[]{1}, SlurryFeed.NONE, FluidNetwork.DEFAULT_PRESSURE_RATIO, power);
    }
}
