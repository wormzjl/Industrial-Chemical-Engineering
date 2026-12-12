package com.wormzjl.icheme.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import org.junit.jupiter.api.Test;

/**
 * A boiler's set points on its page's edit form (steam generation batch, WP8): each range the server checks, a kettle's
 * switch kept as stored (on), and the form opening on the stored sets.
 */
class BoilerSetsTest {
    private static final FluidDeviceSpec.Boiler FIRED = new FluidDeviceSpec.Boiler(60, 3.26e6, FluidDeviceSpec.Heater.FUEL, 10.2e5, 3000e-6, true);

    @Test
    void theServerChecksEachRange() {
        var edited = FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(15e5, 2500e-6, false));
        assertEquals(new FluidDeviceSpec.Boiler(60, 3.26e6, FluidDeviceSpec.Heater.FUEL, 15e5, 2500e-6, false), edited, "switched off with the sets");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(1.3e5, 3000e-6, true)),
                "the drum set at least the safety valve's least set plus the outlet's 0.2 bar, 1.31 bar");
        assertEquals(FluidDeviceSpec.MIN_RELIEF + com.wormzjl.icheme.science.fluid.network.BoilerLaws.OUTLET_LOSS,
                FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(FluidDeviceSpec.MIN_RELIEF + com.wormzjl.icheme.science.fluid.network.BoilerLaws.OUTLET_LOSS, 3000e-6, true)).set(),
                "the least set taken");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(102e5, 3000e-6, true)),
                "the drum set at most 101 bar");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(10.2e5, 400e-6, true)),
                "the target from 500 mg/kg");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(10.2e5, 6000e-6, true)),
                "the target to 5000 mg/kg");
        var kettle = new FluidDeviceSpec.Boiler(60, 0, FluidDeviceSpec.Heater.PROCESS, 10.2e5, 3000e-6, true);
        assertTrue(FluidNetwork.boilerSets(kettle, new FluidNetwork.BoilerSets(10.2e5, 3000e-6, false)).on(), "a kettle's switch stays as stored");
    }

    /**
     * A boiler keeps its own top set, 101 bar, while the largest operating pressure of other equipment rises to 20 MPa over
     * the ambient (batch 2026-12-12-pressure-limit-20-mpa): 102 bar is still refused, on the form and in the facts.
     */
    @Test
    void theDrumKeepsItsOwnTopSet() {
        var refused = assertThrows(IllegalArgumentException.class, () -> FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(102e5, 3000e-6, true)));
        assertTrue(refused.getMessage().endsWith("and 101 bar"), refused.getMessage());
        assertEquals(com.wormzjl.icheme.science.fluid.network.BoilerLaws.MAX_SET,
                FluidNetwork.boilerSets(FIRED, new FluidNetwork.BoilerSets(com.wormzjl.icheme.science.fluid.network.BoilerLaws.MAX_SET, 3000e-6, true)).set(),
                "the top set taken");
        assertThrows(IllegalArgumentException.class, () -> new FluidDeviceSpec.Boiler(60, 3.26e6, FluidDeviceSpec.Heater.FUEL, 102e5, 3000e-6, true));
        assertTrue(com.wormzjl.icheme.science.fluid.network.BoilerLaws.MAX_SET < com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_OPERATING_PRESSURE,
                "the drum's top lies under the shared limit");
    }

    /**
     * A boiler's safety valve stays under its drum's top, 101 bar, while another vessel's goes to 20 MPa over the ambient
     * (P0b.3 of the catalyst work plan): the valve edit, the facts and the form's check all read {@code reliefTop}.
     */
    @Test
    void aBoilersSafetyValveStaysUnderItsDrumsTop() {
        var boiler = new FluidDeviceSpec(1, 298.15, 101325, new double[]{1}).withBoiler(FIRED).withValves(0, 12e5);
        assertEquals(com.wormzjl.icheme.science.fluid.network.BoilerLaws.MAX_SET, boiler.reliefTop());
        assertTrue(boiler.reliefTakes(com.wormzjl.icheme.science.fluid.network.BoilerLaws.MAX_SET), "the drum's top taken");
        assertFalse(boiler.reliefTakes(102e5), "102 bar refused");
        assertFalse(FluidDeviceSpec.reliefTakes(102e5, 0, boiler.reliefTop()), "102 bar refused on the form");
        assertThrows(IllegalArgumentException.class, () -> boiler.withValves(0, 102e5), "and in the facts");
        var vessel = new FluidDeviceSpec(1, 298.15, 101325, new double[]{1}).withValves(0, 12e5);
        assertEquals(FluidDeviceSpec.MAX_RELIEF, vessel.reliefTop());
        assertTrue(vessel.reliefTakes(150e5), "another vessel's valve at 150 bar");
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
        assertEquals(new FluidNetwork.BoilerSets(10.2e5, 3000e-6, true), published);
        assertNull(FluidNetwork.BoilerSets.of(new FluidDeviceSpec(1, 298.15, 101325, new double[]{1})), "no boiler, no set points");
    }
}
