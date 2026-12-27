package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * What stands between the network's streams and a column whose trays hold water ({@code UNIFIED_AQUEOUS_A3_DESIGN.md} sections 4 and 5): one conversion for
 * an amine solution, a sour water, both at once and water alone, which keeps every compound and the mass.
 */
class WaterTraysTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics WORLD = FluidThermodynamics.forNetwork(CATALOG, "icheme:refinery");
    private static final List<String> AXIS = WORLD.components();
    private static final WaterTrays TRAYS = WaterTrays.on(CATALOG, AXIS);
    private static final int WATER = AXIS.size() - 1, AMMONIA = AXIS.indexOf("Ammonia"), SULFIDE = AXIS.indexOf("HydrogenSulfide"), CARBON = AXIS.indexOf("CarbonDioxide");
    private static final String MEA = "Monoethanolamine", DEA = "Diethanolamine", MDEA = "Methyldiethanolamine";

    /** The mixtures a column's water may be, mol beside 1000 mol of water, and the mol of strong anion and cation in it. */
    private static final Map<String, Object[]> MIXTURES = new java.util.TreeMap<>(Map.of(
            "one amine", new Object[] {0., 0., MEA, 120., "CarbonDioxide", 45., "HydrogenSulfide", 5.},
            "an amine's salt", new Object[] {6., 0., MDEA, 120., "CarbonDioxide", 5., "HydrogenSulfide", 30.},
            "two amines", new Object[] {0., 0., MEA, 40., MDEA, 80., "CarbonDioxide", 30., "HydrogenSulfide", 12.},
            "an amine with ammonia", new Object[] {3., 0., DEA, 100., "Ammonia", 4., "CarbonDioxide", 10., "HydrogenSulfide", 25.},
            "a sour water", new Object[] {0., 0., "Ammonia", 5.4, "HydrogenSulfide", 3.6},
            "a sour water's chloride and caustic", new Object[] {.3, .1, "Ammonia", 5.4, "HydrogenSulfide", 3.6},
            "a sour water with a trace of amine", new Object[] {.2, 0., "Ammonia", 5.4, "HydrogenSulfide", 3.6, MDEA, .01},
            "carbon dioxide in water", new Object[] {0., 0., "CarbonDioxide", .5},
            "water alone", new Object[] {0., 0.},
            "everything", new Object[] {4., 1., MEA, 10., DEA, 20., MDEA, 90., "Ammonia", 3., "CarbonDioxide", 20., "HydrogenSulfide", 15., "Methane", .2, "Propane", .05}));

    /** Mol on the world list of 1000 mol of water with {@code of}, compound and mol, from the third on. */
    private static double[] moles(double water, Object... of) {
        double[] out = new double[AXIS.size()];
        out[WATER] = water;
        for (int i = 0; i < of.length; i += 2) out[AXIS.indexOf((String) of[i])] = (Double) of[i + 1];
        return out;
    }

    private static double[] moles(Object[] mixture) {
        return moles(1000, Arrays.copyOfRange(mixture, 2, mixture.length));
    }

    /** Tags of the world by id, kg on the water. */
    private static TagSet tags(Object... kilograms) {
        var model = WORLD.tagModel();
        double[][] kg = new double[model.tagCount()][AXIS.size()];
        for (int i = 0; i < kilograms.length; i += 2) kg[model.indexOf((String) kilograms[i])][WATER] = (Double) kilograms[i + 1];
        return model.set(kg);
    }

    private static double mass(double[] moles) {
        return SolventFoaming.mass(moles, WORLD.molecularWeights());
    }

    /** From the trays into the network and back: bound to every amine and as ions, no compound and no mass is lost by more than rounding. */
    @Test
    void everyMixtureClosesFromTheTraysToTheNetworkAndBack() {
        var plan = WORLD.tagModel().aqueous();
        for (var mixture : MIXTURES.entrySet()) {
            var of = mixture.getValue();
            double[] apparent = moles(of);
            for (double kelvin : new double[] {313.15, 353.15, 393.15}) {
                var homes = TRAYS.homes(WORLD, apparent, (Double) of[0], (Double) of[1], kelvin, 3e5);
                assertNotNull(homes, () -> mixture.getKey() + " settles at " + kelvin);
                double[] network = apparent.clone();
                TRAYS.bind(network, homes.bound());
                assertEquals(mass(apparent), mass(network), 1e-15 * mass(apparent), mixture.getKey());
                // Its ions leave the moles as tags, and come back as their gases.
                double[][] kg = new double[WORLD.tagModel().tagCount()][AXIS.size()];
                double[] ions = new double[AXIS.size()];
                for (int k = 0; k < homes.ionised().length; k++) ions[TRAYS.ions()[k]] = Math.min(network[TRAYS.ions()[k]], homes.ionised()[k] * apparent[TRAYS.ions()[k]]);
                for (int m : plan.tagged()) if (!plan.strong(m)) kg[plan.tag(m)][WATER] = ions[plan.compound(m)] * plan.molarMass(m);
                for (int i = 0; i < ions.length; i++) network[i] -= ions[i];
                for (double n : network) assertTrue(n >= 0, mixture.getKey());
                double[] freed = WaterTrays.freed(plan, WORLD.tagModel().set(kg), AXIS.size()).moles(), back = TRAYS.apparent(network);
                for (int i = 0; i < back.length; i++) assertEquals(apparent[i], back[i] + freed[i], 1e-15 * Math.max(1, apparent[i]), mixture.getKey() + ": " + AXIS.get(i));
            }
        }
    }

    /** What a liquid product is given is what a vessel of it finds: the bound gas and the ions of the network's own law, at every mixture. */
    @Test
    void theLiquidStandsAsAVesselHoldsIt() {
        for (var mixture : MIXTURES.entrySet()) {
            var of = mixture.getValue();
            double[] liquid = moles(of);
            double anion = (Double) of[0], cation = (Double) of[1];
            var homes = TRAYS.homes(WORLD, liquid, anion, cation, 353.15, 3e5);
            // The gas's molecule keeps its fugacity, so most of the gas an amine holds is bound, and what the strong ions leave open is closed by the weak ones.
            for (double share : homes.bound()) assertTrue(share >= 0 && share <= 1);
            for (double share : homes.ionised()) assertTrue(share >= 0 && share <= 1);
            double charge = cation - anion;
            for (int k = 0; k < homes.ionised().length; k++) charge += (TRAYS.ions()[k] == AMMONIA ? 1 : -1) * homes.ionised()[k] * liquid[TRAYS.ions()[k]];
            double protonated = -charge;
            assertTrue(protonated > -.02 && protonated < TRAYS.amines(liquid) + .02, () -> mixture.getKey() + ": only its amine carries what is left of the charge, " + protonated);
        }
    }

    /** The law's order on the trays, checked against its random states: bound gas never passes the amine there is, whatever is asked. */
    @Test
    void theBoundGasNeverExceedsTheAmine() {
        var bonds = TRAYS.bonds();
        double[] all = new double[bonds.size()];
        Arrays.fill(all, 1);
        double[] moles = moles(1000, MEA, 100., "CarbonDioxide", 90., "HydrogenSulfide", 60.);
        for (int b = 0; b < all.length; b++) if (bonds.get(b).amine() != AXIS.indexOf(MEA)) all[b] = 0;
        TRAYS.bind(moles, all);
        assertEquals(0, moles[AXIS.indexOf(MEA)], 1e-12);
        assertEquals(30, moles[CARBON], 1e-9);
        assertEquals(20, moles[SULFIDE], 1e-9);
        var random = new Random(20261227);
        for (int n = 0; n < 200; n++) {
            double[] apparent = moles(1000, MEA, 100 * random.nextDouble(), MDEA, 100 * random.nextDouble(), "CarbonDioxide", 60 * random.nextDouble(), "HydrogenSulfide", 60 * random.nextDouble());
            double[] network = TRAYS.network(apparent, 300 + 100 * random.nextDouble(), V3Chemistry.WATER), back = TRAYS.apparent(network);
            for (int i = 0; i < back.length; i++) assertEquals(apparent[i], back[i], 1e-13 * Math.max(1, apparent[i]), AXIS.get(i));
            assertEquals(mass(apparent), mass(network), 1e-14 * mass(apparent));
            assertTrue(Arrays.stream(network).allMatch(v -> v >= 0));
        }
    }

    /** Every ion of a weak acid or base becomes its gas by its own molar mass and weighs what it becomes; a strong acid's, caustic and a debt stay. */
    @Test
    void theIonsOfAFeedAreItsGases() {
        var plan = WORLD.tagModel().aqueous();
        double[] expected = new double[AXIS.size()];
        double[][] kg = new double[WORLD.tagModel().tagCount()][AXIS.size()];
        for (int m : plan.tagged()) {
            kg[plan.tag(m)][WATER] = 3 * plan.molarMass(m);
            if (!plan.strong(m)) expected[plan.compound(m)] = 3;
        }
        kg[plan.causticTag()][WATER] = 1;
        assertEquals(3, expected[AMMONIA], "ammonia has an ion");
        var held = WORLD.tagModel().set(kg);
        var freed = WaterTrays.freed(plan, held, AXIS.size());
        assertArrayEquals(expected, freed.moles(), 1e-12);
        var left = WORLD.tagModel().less(held.kg(), freed.kg());
        for (int m : plan.tagged()) assertEquals(plan.strong(m) ? 3 * plan.molarMass(m) : 0, Arrays.stream(left[plan.tag(m)]).sum(), 1e-15);
        assertEquals(1, left[plan.causticTag()][WATER], 0);
        assertTrue(WaterTrays.freed(plan, tags(), AXIS.size()).none());
        assertTrue(WaterTrays.freed(plan, null, AXIS.size()).none());
        assertTrue(WaterTrays.freed(plan, tags("ammonium", -1.0), AXIS.size()).none(), "a debt is no gas");
        double ammonium = WaterTrays.freed(plan, tags("ammonium", 1.0), AXIS.size()).moles()[AMMONIA] * WORLD.molecularWeight(AMMONIA);
        assertEquals(1.216, ammonium, .001, "an ion's tag weighs its atom");
    }

    /** A salt goes with what does not boil: counted per kg of water, a mole of amine as 18 kg of it, so that no trace of an amine makes a jump. */
    @Test
    void theStrongIonsGoWithTheAmineAndTheWater() {
        var plan = WORLD.tagModel().aqueous();
        double[] charge = WaterTrays.charges(plan, tags("acid_chloride", .035453 * .02, "caustic", .039997 * .01));
        assertEquals(.02, charge[0], 1e-6);
        assertEquals(.01, charge[1], 1e-6);
        double[] water = moles(1000 / 18.0153, "Ammonia", 1.);
        assertEquals(new V3Chemistry(.02, .01), rounded(TRAYS.strong(.02, .01, water)));
        assertEquals(new V3Chemistry(Math.rint(2000 / (1 + 18.0153 * 2)) / 1e5, Math.rint(1000 / (1 + 18.0153 * 2)) / 1e5), rounded(TRAYS.strong(.02, .01, moles(1000 / 18.0153, MDEA, 1.5, MDEA + "HydrogenSulfide", .5))));
        double last = .02;
        for (double amine = 1e-7; amine < 1; amine *= 1.1) {
            double now = TRAYS.strong(.02, 0, moles(1000 / 18.0153, MDEA, amine)).strongAnion();
            assertTrue(now < last && now > last / 1.1, "from the water to the amine without a jump: " + amine);
            last = now;
        }
        // The band of a water at one end, an amine's at the other.
        assertEquals(DriftBands.STRONG_IONS, TRAYS.strongBand(water), 1e-15);
        double[] solvent = moles(1000 / 18.0153, MDEA, 4.);
        assertEquals(DriftBands.STRONG_ANION, TRAYS.strongBand(solvent) * V3Chemistry.holds(4, 1) / 4, .0006);
        assertFalse(TRAYS.holdsAmine(moles(1000 / 18.0153, MDEA, .055)));
        assertTrue(TRAYS.holdsAmine(moles(1000 / 18.0153, MDEA, .03, MDEA + "HydrogenSulfide", .03)));
        assertArrayEquals(new double[2], WaterTrays.charges(null, tags()));
    }

    private static V3Chemistry rounded(V3Chemistry c) {
        return new V3Chemistry(Math.rint(c.strongAnion() * 1e5) / 1e5, Math.rint(c.strongCation() * 1e5) / 1e5);
    }

    /** With chloride in it a water keeps at least as much ammonia as chloride, with as much caustic hardly any. */
    @Test
    void chlorideHoldsAmmoniaInTheBottomsAndCausticFreesIt() {
        double[] liquid = moles(10_000 / 18.0153, "Ammonia", .2);
        int at = TRAYS.ion(AMMONIA);
        double none = TRAYS.homes(WORLD, liquid, 0, 0, 388, 1.7e5).ionised()[at], held = TRAYS.homes(WORLD, liquid, .1, 0, 388, 1.7e5).ionised()[at],
                freed = TRAYS.homes(WORLD, liquid, .1, .1, 388, 1.7e5).ionised()[at];
        assertTrue(none > 0 && none < .1, "ammonia alone hardly ionises: " + none);
        assertTrue(held >= .5 && held < .6, "the chloride's own ammonia: " + held);
        assertEquals(none, freed, .02);
        assertTrue(Arrays.stream(TRAYS.homes(WORLD, new double[AXIS.size()], 0, 0, 388, 1.7e5).ionised()).allMatch(share -> share == 0));
    }

    /** A molecule's dissolved enthalpy is what it adds to the water: the water keeps its temperature when an ion becomes one. */
    @Test
    void anIonThatBecomesItsGasKeepsTheWatersTemperature() {
        double[] liquid = moles(1000, "Ammonia", 4., "HydrogenSulfide", 2.), more = liquid.clone(), none = new double[AXIS.size()];
        double each = TRAYS.dissolved(WORLD, liquid, 360, 6e5)[TRAYS.ion(AMMONIA)];
        more[AMMONIA] += 5;
        double before = WORLD.state(360, 6e5, none, none, liquid.clone()).enthalpy(), after = WORLD.state(360, 6e5, none, none, more).enthalpy();
        double slope = WORLD.state(361, 6e5, none, none, liquid.clone()).enthalpy() - before;
        assertEquals(0, (before + 5 * each - after) / slope, .01, "K");
    }

    /** The heavier liquid is the trays'; the one in force stays until the other is twice as heavy, and where there is none at all. */
    @Test
    void theTraysHoldTheHeavierLiquid() {
        for (boolean standing : new boolean[] {false, true}) {
            assertTrue(WaterTrays.heavier(30, 0, standing));
            assertFalse(WaterTrays.heavier(0, 30, standing));
            assertEquals(standing, WaterTrays.heavier(0, 0, standing));
            assertEquals(standing, WaterTrays.heavier(10, 19, standing));
            assertEquals(standing, WaterTrays.heavier(19, 10, standing));
        }
        assertTrue(WaterTrays.may(CATALOG, "icheme:refinery", AXIS, moles(1000)));
        assertFalse(WaterTrays.may(CATALOG, "icheme:refinery", AXIS, moles(0, "Propane", 10.)), "no water, no flash");
        assertFalse(WaterTrays.may(CATALOG, "icheme:refinery", AXIS, moles(1000, "Ethanol", 100.)), "an alcohol's water is the cubic's");
        assertTrue(WaterTrays.may(CATALOG, "icheme:refinery", AXIS, moles(1000, "Ethanol", 100., "Ammonia", 1.)), "nothing but the law ionises");
    }

    /** What a column is asked: the apparent compounds above a trace, whatever they are, an amine too; and its feed in the network's moles. */
    @Test
    void aRequestHoldsWhatIsThereAndNoTrace() {
        double[] feed = moles(1000, "Ammonia", 5., MDEA, 1e-4, MEA + "CarbonDioxide", 1., MEA, 1.);
        var request = WaterTrays.request(AXIS, feed);
        assertEquals(Set.of("Water", "Ammonia", MEA, "CarbonDioxide"), Set.copyOf(request.basis().componentIds()));
        assertEquals(1008, Arrays.stream(request.flows()).sum(), 1e-9);
        double bound = 1008 - WaterTrays.networkMoles(request.basis().componentIds(), request.flows(), 353.15);
        assertTrue(bound > .5 && bound < 1, "the amine binds most of its gas, the ammonia's bicarbonate is the rest: " + bound);
        assertEquals(9, WaterTrays.networkMoles(List.of("Propane", "Water"), new double[] {4, 5}, 353.15), 0);
        assertTrue(WaterTrays.holdsAmine(AXIS, moles(1000, MEA, 2.)));
        assertFalse(WaterTrays.holdsAmine(AXIS, moles(1000, MEA, .5)));
        assertTrue(Double.isNaN(WaterTrays.loading(AXIS, moles(1000, "HydrogenSulfide", 1.))));
        assertEquals(.5, WaterTrays.loading(AXIS, moles(1000, MEA, 2., MEA + "CarbonDioxide", 1., "HydrogenSulfide", 1., MDEA, 1.)), 1e-12);
    }

    /** The reference's off gas, 3 of ammonia to 2 of hydrogen sulfide at 1.6 bar with the water of its own temperature, salts under 38.8 °C; more pressure salts warmer. */
    @Test
    void theOffGasSaltsWhereItsTwoGasesMeetTheSolidsConstant() {
        double water = 6_800 / (160_000 - 6_800.0) * 5;
        double salt = TRAYS.salt(moles(water, "Ammonia", 3., "HydrogenSulfide", 2.), 1.6e5);
        assertEquals(273.15 + 38.8, salt, .3);
        assertTrue(TRAYS.salt(moles(water, "Ammonia", 3., "HydrogenSulfide", 2.), 3e5) > salt + 8);
        assertTrue(TRAYS.salt(moles(2.8, "Ammonia", 3., "HydrogenSulfide", 2.), 1.6e5) < 273.15 + 40, "at the default 85 °C a third of it is water: far from its salt");
        assertEquals(0, TRAYS.salt(moles(1, "Ammonia", 3.), 1.6e5));
    }

    /** Twice the ammonia of a sour water is 0.5 % of its moles: the band of what it holds sees it. */
    @Test
    void theBandIsOfWhatTheWaterHolds() {
        double[] solved = Arrays.stream(moles(1000, "Ammonia", 5., "HydrogenSulfide", 5.)).map(n -> n / 1010).toArray();
        assertEquals(0, TRAYS.drift(moles(2000, "Ammonia", 10., "HydrogenSulfide", 10.), solved), 1e-12);
        assertEquals(.5, TRAYS.drift(moles(1000, "Ammonia", 10., "HydrogenSulfide", 5.), solved), .01);
        assertEquals(1, TRAYS.drift(moles(1000, "Ammonia", .01), moles(1000)), 0, "a gas where the solved water held none");
        assertEquals(0, TRAYS.drift(moles(1000, "Ammonia", 1e-4), moles(1000)), 0, "a trace is none");
    }
}
