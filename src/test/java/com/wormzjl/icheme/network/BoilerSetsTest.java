package com.wormzjl.icheme.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import org.junit.jupiter.api.Test;

/**
 * A boiler's set points on its page's edit form (steam generation batch, WP8): each range the server checks, a kettle's
 * firing limit kept as stored, and the form opening on the stored sets.
 */
class BoilerSetsTest {
    private static final FluidDeviceSpec.Boiler FIRED = new FluidDeviceSpec.Boiler(60, 3.26e6, FluidDeviceSpec.Heater.FUEL, 10e5, 10.2e5, 3000e-6, 1);

    @Test
    void theServerChecksEachRange() {
        var edited = FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(12e5, 15e5, 2500e-6, .6));
        assertEquals(new FluidDeviceSpec.Boiler(60, 3.26e6, FluidDeviceSpec.Heater.FUEL, 12e5, 15e5, 2500e-6, .6), edited);
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(12e5, 12.1e5, 3000e-6, 1)),
                "the drum set at least 0.2 bar above the delivery");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(10e5, 102e5, 3000e-6, 1)),
                "the drum set at most 101 bar");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(10e5, 10.2e5, 400e-6, 1)),
                "the target from 500 mg/kg");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(10e5, 10.2e5, 6000e-6, 1)),
                "the target to 5000 mg/kg");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(.5e5, 10.2e5, 3000e-6, 1)),
                "the delivery above the ambient");
        assertThrows(IllegalArgumentException.class, () -> new FluidNetwork.BoilerSets(10e5, 10.2e5, 3000e-6, 1.5), "a limit of 0 to 1");
        var kettle = new FluidDeviceSpec.Boiler(60, 0, FluidDeviceSpec.Heater.PROCESS, 10e5, 10.2e5, 3000e-6, 1);
        assertEquals(1, FluidNetwork.boilerSets(kettle, new FluidNetwork.BoilerSets(10e5, 10.2e5, 3000e-6, .3)).limit(), "a kettle's limit stays as stored");
    }

    @Test
    void theServerChecksTheTowersBlowdownTarget() {
        var natural = com.wormzjl.icheme.science.fluid.network.CoolingTower.natural(40);
        var tower = new FluidDeviceSpec(natural.basinVolume(), 298.15, 101325, new double[]{1}, com.wormzjl.icheme.runtime.fluid.SlurryFeed.NONE,
                com.wormzjl.icheme.science.fluid.network.CoolingTower.BASIN_DEPTH, true).withTower(natural);
        assertSame(tower, FluidNetwork.towerTds(tower, 550e-6), "the default sent back: the saved 0 stays");
        assertSame(tower, FluidNetwork.towerTds(tower, null), "no target sent");
        assertEquals(1200e-6, FluidNetwork.towerTds(tower, 1200e-6).towerTarget());
        assertEquals(250e-6, FluidNetwork.towerTds(tower, 250e-6).towerTarget(), "the range's ends");
        assertEquals(5000e-6, FluidNetwork.towerTds(tower, 5000e-6).towerTarget());
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.towerTds(tower, 200e-6));
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.towerTds(tower, 6000e-6));
        var drum = new FluidDeviceSpec(1, 298.15, 101325, new double[]{1});
        assertSame(drum, FluidNetwork.towerTds(drum, 6000e-6), "no tower: nothing to set");
    }

    /** F9 (steam batch review): a boiler's safety valve below its drum set is refused naming the drum pressure set. */
    @Test
    void theSafetyValvesRefusalNamesTheUnitsPressureSet() {
        var boiler = new FluidDeviceSpec(1, 298.15, 101325, new double[]{1}).withBoiler(FIRED).withValves(0, 12e5);
        assertEquals("The safety valve's set pressure must lie above the drum pressure set", FluidNetwork.reliefBelowSet(boiler, 10e5));
        assertNull(FluidNetwork.reliefBelowSet(boiler, 11e5), "above the drum set (10.2 bar)");
        assertNull(FluidNetwork.reliefBelowSet(new FluidDeviceSpec(1, 298.15, 101325, new double[]{1}).withValves(0, 12e5), 2e5), "no pressure set");
    }

    @Test
    void theFormOpensOnTheStoredSets() {
        var spec = new FluidDeviceSpec(1, 298.15, 101325, new double[]{1}).withBoiler(FIRED);
        var published = FluidNetwork.BoilerSets.of(spec);
        assertEquals(new FluidNetwork.BoilerSets(10e5, 10.2e5, 3000e-6, 1), published);
        assertNull(FluidNetwork.BoilerSets.of(new FluidDeviceSpec(1, 298.15, 101325, new double[]{1})), "no boiler, no set points");
    }
}
