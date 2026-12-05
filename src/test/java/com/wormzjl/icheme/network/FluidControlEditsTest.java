package com.wormzjl.icheme.network;

import com.wormzjl.icheme.network.FluidNetwork.Controls;
import com.wormzjl.icheme.network.FluidNetwork.Power;
import com.wormzjl.icheme.runtime.fluid.SlurryFeed;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        var saved = CoolingTower.induced(10, 2, 2, 1).withControl(CoolingTower.Mode.FAN_SPEED, .4, 298.15);
        var requested = CoolingTower.induced(12, 3, 1, 1).withControl(CoolingTower.Mode.TARGET_TEMPERATURE, .8, 301.15);
        var accepted = FluidNetwork.towerTarget(saved, requested);
        assertEquals(saved.withControl(CoolingTower.Mode.TARGET_TEMPERATURE, .4, 301.15), accepted);
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.towerTarget(accepted, saved));
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.towerTarget(CoolingTower.natural(60), requested));
    }

    private static Controls form(Power power, double pressure, double flow) {
        return new Controls(298.15, pressure, 0.05, 0.000045, flow, 500000,
                new double[]{1}, SlurryFeed.NONE, FluidNetwork.DEFAULT_PRESSURE_RATIO, power);
    }
}
