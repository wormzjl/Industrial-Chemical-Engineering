package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A boiler's page from its facts and its last cycle's reading (steam generation batch, WP8): before the first cycle, an
 * empty drum's cycle (a pressure of 0 or not finite shows as none), a refused set's cycle (no salts read), a running drum and a
 * kettle; the page and the tank the view builds with it are valid in each.
 */
class BoilerViewTest {
    private static final VesselGeometry DRUM = VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM, 2.4, 6, 0, 0);

    private static FluidDeviceSpec spec(FluidDeviceSpec.Heater heater) {
        return new FluidDeviceSpec(DRUM.capacity(), 298.15, 101325, new double[]{1}, SlurryFeed.NONE, DRUM.height(), false, DRUM, null)
                .withBoiler(new FluidDeviceSpec.Boiler(60, 3.26e6, heater, 10e5, 10.2e5, 3000e-6, .9));
    }

    private static BoilerOperation.Reading reading(double pressure, double temperature, double liquid, double tds, double metal) {
        return new BoilerOperation.Reading(pressure, temperature, liquid, DRUM.volumeAt(.65 * DRUM.height()), 1.389, 1.442, .053, 3.26e6,
                tds, 12e-6, 4.2, BoilerLaws.resistance(4.2, 60), metal, List.of(), Set.of(EquipmentAlarm.HIGH_TDS, EquipmentAlarm.BLOWDOWN_HELD));
    }

    /** The page is valid, and so is the tank the view builds with its pressure. */
    private static FluidView.Boiler page(FluidDeviceSpec spec, BoilerOperation.Reading reading, double scale) {
        var page = BoilerView.of(spec, reading, scale, null);
        var top = page.pressure();
        assertDoesNotThrow(() -> new FluidView.Tank(spec.levelHeight(), false, 0, 0, DRUM.capacity(), top, top, DRUM, null, List.of(), null));
        return page;
    }

    @Test
    void beforeTheFirstCycleOnlyTheFactsShow() {
        var page = page(spec(FluidDeviceSpec.Heater.FUEL), null, 4.2);
        assertNull(page.pressure());
        assertNull(page.level());
        assertNull(page.steam());
        assertEquals(10e5, page.delivery());
        assertEquals(.65 * DRUM.height(), page.levelSet(), 1e-12);
        assertEquals(4.2, page.scaleKg());
        assertEquals(4.2 / 60, page.scaleLoad(), 1e-15);
        assertEquals(List.of(), page.alarms());
        assertNull(BoilerView.of(new FluidDeviceSpec(1, 298.15, 101325, new double[]{1}), null, 0, null), "no boiler, no page");
    }

    @Test
    void anEmptyDrumsCycleShowsNoPressure() {
        var page = page(spec(FluidDeviceSpec.Heater.FUEL), reading(0, 0, 0, Double.NaN, Double.NaN), 0);
        assertNull(page.pressure(), "a pressure of 0 shows as none");
        assertNull(page.temperature());
        assertEquals(0, page.level(), 1e-12);
        assertNull(page.tds());
        assertNull(page.metalTemperature());
    }

    @Test
    void aRunningDrumShowsItsCycle() {
        double liquid = DRUM.volumeAt(1.2);
        var page = page(spec(FluidDeviceSpec.Heater.FUEL), reading(10.17e5, 453.4, liquid, 2980e-6, 553), 4.2);
        assertEquals(10.17e5, page.pressure());
        assertEquals(1.2, page.level(), 1e-9);
        assertEquals(3.26e6, page.firing());
        assertEquals(553.0, page.metalTemperature());
        assertEquals(List.of("HIGH_TDS", "BLOWDOWN_HELD"), page.alarms(), "the alarms in their declared order");
        // WP10's trigger: the drum pressure, the set in force and the steam rate of the last publication.
        assertEquals(10.2e5, page.setInForce(), "no plan: the stored set");
        assertEquals(1.389, page.steamRate());
        var held = BoilerView.of(spec(FluidDeviceSpec.Heater.FUEL), reading(10.17e5, 453.4, liquid, 2980e-6, 553), 4.2,
                new FluidView.BoilerHeld(10.1e5, null, null));
        assertEquals(10.1e5, held.setInForce(), "a controller's plan in force");
        assertNull(page(spec(FluidDeviceSpec.Heater.FUEL), null, 0).steamRate(), "before the first cycle");
    }

    @Test
    void aKettleShowsNoFiringAndNoMetalTemperature() {
        var page = page(spec(FluidDeviceSpec.Heater.PROCESS), reading(10.17e5, 453.4, DRUM.volumeAt(1.2), 2980e-6, 0), 4.2);
        assertEquals("PROCESS", page.heater());
        assertNull(page.firing());
        assertNull(page.metalTemperature());
        assertEquals(1.389, page.steam());
    }

    /**
     * The drum's contents on the page (WP8, the main thread's choice B): a 2.4 m by 6 m drum at 65 % of its height, its
     * water 887 kg/m³ and its steam 5.15 kg/m³ at 10.17 bar, a second component of 2 mol. The page carries the unit's moles
     * whole, the water split by the closure's liquid and vapour mass, the rest in the liquid; the drum state built from it
     * holds the level's volume of water, the steam above and the moles' mass. The boiler stays on the view through
     * {@code withIntegrity}.
     */
    @Test
    void thePageCarriesTheUnitsContentsSplitByTheClosure() {
        double water = DRUM.volumeAt(.65 * DRUM.height()), vapour = DRUM.capacity() - water;
        double liquidKg = 887 * water, steamKg = 5.15 * vapour;
        double[] contents = {2, (liquidKg + steamKg) / .018};
        var reading = new BoilerOperation.Reading(10.17e5, 453.4, water, water, 1.389, 1.442, .053, 3.26e6, 2980e-6, 12e-6, 4.2,
                BoilerLaws.resistance(4.2, 60), 553, List.of(), Set.of(), liquidKg, steamKg);
        var page = BoilerView.of(spec(FluidDeviceSpec.Heater.FUEL), reading, 4.2, null, contents, 1);
        var inventory = page.inventory();
        assertNotNull(inventory);
        for (int i = 0; i < contents.length; i++)
            assertEquals(contents[i], inventory.liquid()[i] + inventory.vapour()[i], 1e-12 * contents[i], "component " + i + " whole");
        assertEquals(2, inventory.liquid()[0], 1e-12, "the other component in the liquid");
        assertEquals(0, inventory.vapour()[0]);
        assertEquals(liquidKg / .018, inventory.liquid()[1], 1e-9 * liquidKg / .018, "the closure's liquid");
        assertEquals(steamKg / .018, inventory.vapour()[1], 1e-9 * liquidKg / .018, "the closure's steam");
        var state = page.drumState(DRUM, List.of(.03, .018));
        assertNotNull(state);
        assertEquals(water, state.phaseVolumes()[1], 1e-9 * water, "the water at the level");
        assertEquals(vapour, state.phaseVolumes()[2], 1e-9 * water, "the steam above");
        assertEquals(0, state.phaseVolumes()[0]);
        assertEquals(2 * .03 + liquidKg + steamKg, state.mass(), 1e-9 * liquidKg, "the moles' mass");
        assertEquals(10.17e5, state.pressure());
        assertNull(BoilerView.of(spec(FluidDeviceSpec.Heater.FUEL), null, 4.2, null, contents, 1).inventory(), "before the first cycle");
        assertNull(BoilerView.of(spec(FluidDeviceSpec.Heater.FUEL), null, 4.2, null).drumState(DRUM, List.of(.03, .018)), "no contents, no state");
        var view = new FluidView(1, 1, 0, 0, "RUNNING", null, 0, List.of(), null, 1, List.of(), null, null, List.of(), null, null, null, null, null, null, null, null, null, null)
                .withBoiler(page).withIntegrity(null, null);
        assertSame(page, view.boiler(), "withIntegrity keeps the boiler");
    }
}
