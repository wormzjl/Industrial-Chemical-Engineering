package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnService;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What stands between a sour water of the network and a stripper's axis ({@code SOUR_WATER_SERVICE_PLAN.md}): its ions, its strong charge and its refusals. */
class SourWaterServiceTest {
    private static final FluidThermodynamics WORLD = FluidThermodynamics.forNetwork(MaterialCatalog.bundled(), "icheme:refinery");
    private static final List<String> AXIS = WORLD.components();
    private static final SourWaterService SERVICE = new SourWaterService(AXIS);
    private static final int WATER = AXIS.size() - 1, AMMONIA = AXIS.indexOf("Ammonia"), SULFIDE = AXIS.indexOf("HydrogenSulfide");

    /** Mol of water, ammonia and hydrogen sulfide on the world list. */
    static double[] moles(double water, double ammonia, double sulfide) {
        double[] out = new double[AXIS.size()];
        out[WATER] = water;
        out[AMMONIA] = ammonia;
        out[SULFIDE] = sulfide;
        return out;
    }

    /** Tags of the world by id, kg on the water. */
    static TagSet tags(Object... kilograms) {
        var model = WORLD.tagModel();
        double[][] kg = new double[model.tagCount()][AXIS.size()];
        for (int i = 0; i < kilograms.length; i += 2) kg[model.indexOf((String) kilograms[i])][WATER] = (Double) kilograms[i + 1];
        return model.set(kg);
    }

    /** Every ion of a weak acid or base becomes its gas by its own molar mass; a strong acid's and caustic stay. */
    @Test
    void theIonsOfAFeedAreItsGases() {
        var plan = WORLD.tagModel().aqueous();
        assertNotNull(plan);
        double[] expected = new double[AXIS.size()];
        double[][] kg = new double[WORLD.tagModel().tagCount()][AXIS.size()];
        int weak = 0;
        for (int m : plan.tagged()) {
            kg[plan.tag(m)][WATER] = 3 * plan.molarMass(m);
            if (plan.strong(m)) continue;
            expected[plan.compound(m)] = 3;
            weak++;
        }
        kg[plan.causticTag()][WATER] = 1;
        assertTrue(weak > 0 && expected[AMMONIA] == 3, "ammonia has an ion");
        var held = WORLD.tagModel().set(kg);
        var freed = SourWaterService.freed(plan, held, AXIS.size());
        assertArrayEquals(expected, freed.moles(), 1e-12);
        var left = WORLD.tagModel().less(held.kg(), freed.kg());
        for (int m : plan.tagged()) assertEquals(plan.strong(m) ? 3 * plan.molarMass(m) : 0, Arrays.stream(left[plan.tag(m)]).sum(), 1e-15);
        assertEquals(1, left[plan.causticTag()][WATER], 0);
        assertTrue(SourWaterService.freed(plan, tags(), AXIS.size()).none());
        assertTrue(SourWaterService.freed(plan, null, AXIS.size()).none());
        // A debt is no gas.
        assertTrue(SourWaterService.freed(plan, tags("ammonium", -1.0), AXIS.size()).none());
    }

    /** Strong charge is counted per kg of water. */
    @Test
    void theStrongIonsStandPerKilogramOfWater() {
        double[] feed = moles(1000 / 18.0153, 1, 0);
        var plan = WORLD.tagModel().aqueous();
        assertEquals(1, SERVICE.basis(feed), 1e-6);
        var held = tags("acid_chloride", .035453 * .02, "caustic", .039997 * .01);
        assertEquals(.02, SERVICE.strongAnion(plan, feed, held), 1e-6);
        assertEquals(.01, SERVICE.strongCation(plan, feed, held), 1e-6);
        assertEquals(V3Chemistry.sourWater(.02, .01), SERVICE.chemistry(.02, .01));
    }

    /** What the bottoms hold is ionised by the network's law: with chloride in it at least as much ammonia as chloride, with as much caustic hardly any. */
    @Test
    void chlorideHoldsAmmoniaInTheBottomsAndCausticFreesIt() {
        double[] liquid = moles(10_000 / 18.0153, .2, 0);
        double none = SourWaterService.ionised(WORLD, liquid, 0, 0, 388, 1.7e5)[AMMONIA], held = SourWaterService.ionised(WORLD, liquid, .1, 0, 388, 1.7e5)[AMMONIA],
                freed = SourWaterService.ionised(WORLD, liquid, .1, .1, 388, 1.7e5)[AMMONIA];
        assertTrue(none > 0 && none < .1, "ammonia alone hardly ionises: " + none);
        assertTrue(held >= .5 && held < .6, "the chloride's own ammonia: " + held);
        assertEquals(none, freed, .02);
        for (double share : SourWaterService.ionised(WORLD, new double[AXIS.size()], 0, 0, 388, 1.7e5)) assertEquals(0, share, 0);
    }

    /** A molecule's dissolved enthalpy is what it adds to the water: the water keeps its temperature when an ion becomes one. */
    @Test
    void anIonThatBecomesItsGasKeepsTheWatersTemperature() {
        double[] liquid = moles(1000, 4, 2), more = liquid.clone(), none = new double[AXIS.size()];
        double each = SourWaterService.dissolved(WORLD, liquid, 360, 6e5)[AMMONIA];
        more[AMMONIA] += 5;
        double before = WORLD.state(360, 6e5, none, none, liquid.clone()).enthalpy(), after = WORLD.state(360, 6e5, none, none, more).enthalpy();
        double slope = WORLD.state(361, 6e5, none, none, liquid.clone()).enthalpy() - before;
        assertEquals(0, (before + 5 * each - after) / slope, .01, "K");
    }

    @Test
    void aFeedThatIsNoSourWaterIsRefused() {
        var amine = moles(1000, 5, 5);
        amine[AXIS.indexOf("Monoethanolamine")] = 100;
        assertEquals(SourWaterService.NO_WATER, refusal(moles(0, 5, 5)));
        assertEquals(SourWaterService.NO_GAS, refusal(moles(1000, 0, 0)));
        assertEquals(SourWaterService.NO_GAS, refusal(moles(1000, 9e-4, 9e-4)), "neither stands on the column's axis: 0.9 mg/kg of ammonia");
        assertEquals(V3Chemistry.sourWater(0, 0), ColumnService.SOUR_WATER.chemistry(AXIS, moles(1000, 2e-3, 0)));
        assertEquals(SourWaterService.AMINE, refusal(amine));
        assertEquals(V3Chemistry.sourWater(0, 0), ColumnService.SOUR_WATER.chemistry(AXIS, moles(1000, 5, 0)));
        assertEquals(V3Chemistry.sourWater(0, 0), ColumnService.SOUR_WATER.chemistry(AXIS, moles(1000, 0, 5)));
        // A trace of an amine is no compound of its column's axis.
        amine[AXIS.indexOf("Monoethanolamine")] = .1;
        assertEquals(java.util.Set.of("Water", "Ammonia", "HydrogenSulfide"), java.util.Set.copyOf(SourWaterService.request(AXIS, amine).basis().componentIds()));
    }

    private static String refusal(double[] feed) {
        return assertThrows(IllegalArgumentException.class, () -> ColumnService.SOUR_WATER.chemistry(AXIS, feed)).getMessage();
    }

    /** What the player gives a stripper that it does not take, each in its own words; an absorber takes no such service. */
    @Test
    void aStripperRefusesWhatARegeneratorDoes() {
        var service = ColumnService.SOUR_WATER;
        var pump = ColumnComponents.Vacuum.LIQUID_RING;
        assertEquals(SourWaterService.NO_DRAWS, service.refuses(true, false, false, true, 1.6e5, pump));
        assertEquals(SourWaterService.NO_STEAM, service.refuses(false, true, false, true, 1.6e5, pump));
        assertEquals(SourWaterService.NO_DUTY, service.refuses(false, false, false, false, 1.6e5, pump));
        assertEquals(SourWaterService.NO_EJECTOR, service.refuses(false, false, false, true, .3e5, ColumnComponents.Vacuum.EJECTOR));
        assertNull(service.refuses(false, false, false, true, .3e5, pump));
        // Live steam into the sump stands for the reboiler here; a circulating amine takes none.
        assertNull(service.refuses(false, false, true, false, 1.6e5, pump));
        assertEquals(SolventService.NO_STEAM, ColumnService.AMINE.refuses(false, false, true, true, 1.6e5, pump));
        assertNull(ColumnService.HYDROCARBON.refuses(true, true, true, false, .3e5, ColumnComponents.Vacuum.EJECTOR));
        assertFalse(service.absorbs());
    }

    /**
     * An ion's tag weighs its atom, not its molecule: a kilogram of ammonium tag is 1.216 kg of ammonia. Counted at its compound's molar mass a mole
     * of every tag is its whole compound, a proton with the acid that gave it, so what an ion becomes weighs what it did.
     */
    @Test
    void anIonWeighsAsTheCompoundItBecomes() {
        var plan = WORLD.tagModel().aqueous();
        for (int m : plan.tagged()) {
            if (plan.strong(m)) continue;
            double[][] kg = new double[WORLD.tagModel().tagCount()][AXIS.size()];
            kg[plan.tag(m)][WATER] = 1;
            double[] made = SourWaterService.freed(plan, WORLD.tagModel().set(kg), AXIS.size()).moles();
            double mass = 0;
            for (int c = 0; c < made.length; c++) mass += made[c] * WORLD.molecularWeight(c);
            assertEquals(WORLD.molecularWeight(plan.compound(m)) / plan.molarMass(m), mass, 1e-12, plan.master(m));
            if (plan.compound(m) == AMMONIA) assertEquals(1.216, mass, .001);
        }
    }

    /** The reference's off gas, 3 of ammonia to 2 of hydrogen sulfide at 1.6 bar with the water of its own temperature, salts under 38.8 °C; more pressure salts warmer. */
    @Test
    void theOffGasSaltsWhereItsTwoGasesMeetTheSolidsConstant() {
        double water = 6_800 / (160_000 - 6_800.0) * 5;
        double salt = SERVICE.salt(AXIS, moles(water, 3, 2), 1.6e5);
        assertEquals(273.15 + 38.8, salt, .3);
        assertTrue(SERVICE.salt(AXIS, moles(water, 3, 2), 3e5) > salt + 8);
        // At the default 85 °C a third of it is water: far from its salt.
        assertTrue(SERVICE.salt(AXIS, moles(2.8, 3, 2), 1.6e5) < 273.15 + 40);
        assertEquals(0, SERVICE.salt(AXIS, moles(1, 3, 0), 1.6e5));
        // At 25 °C the two gases stand at 0.33 atm each over the solid.
        assertEquals(.331, Math.sqrt(Math.pow(10, SourWaterService.SALT_INTERCEPT - SourWaterService.SALT_SLOPE / 298.15)), .001);
    }

    /** Twice the ammonia is 0.5 % of the feed's moles: the sour water's own band sees it. */
    @Test
    void theBandOfASourWaterIsOfWhatItHolds() {
        double[] solved = Arrays.stream(moles(1000, 5, 5)).map(n -> n / 1010).toArray();
        assertEquals(0, SourWaterService.drift(AXIS, moles(2000, 10, 10), solved), 1e-12);
        assertEquals(.5, SourWaterService.drift(AXIS, moles(1000, 10, 5), solved), .01);
    }
}
