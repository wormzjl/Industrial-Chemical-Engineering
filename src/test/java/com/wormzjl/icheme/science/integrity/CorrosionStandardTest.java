package com.wormzjl.icheme.science.integrity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Plan section 6.1: the digest of a state on a hand-made compound list. */
class CorrosionStandardTest {
    // H2S, CO2, two crude cuts (CHx, sulfur from the sub-record), water last.
    private static final double[] MOLAR = {34.08e-3, 44.01e-3, 200e-3, 400e-3, 18.015e-3};
    private static final double[][] FORMULAS = {{0, 2, 0, 0, 1}, {1, 0, 0, 2, 0}, {14, 30, 0, 0, 0}, {28, 56, 0, 0, 0}, {0, 2, 0, 1, 0}};
    private static final double[] SULFUR = {0, 0, .5, 3}, ACID = {0, 0, 0, 2}, FOULING = {0, 0, .0005, .0018};

    private static CorrosionStandard standard() {
        return new CorrosionStandard(MOLAR, FORMULAS, append(SULFUR), append(ACID), append(FOULING));
    }

    private static double[] append(double[] cuts) {
        var out = new double[5];
        System.arraycopy(cuts, 0, out, 0, 4);
        return out;
    }

    @Test
    void theDigestOfAHandMadeList() {
        var s = standard();
        assertEquals(5, s.size());
        assertEquals(4, s.water());
        assertEquals(100 * 32.06 / 34.08, s.sulfur(0), 1e-9, "H2S by its formula");
        assertEquals(3, s.sulfur(3), "a cut by its sub-record");
        double[] moles = {1, 2, 3, 1, 3}, oil = {0, 0, 3, 1, 0}, aqueous = {0, 0, 0, 0, 3};
        var d = s.digest(moles, 600, 20e5, oil, aqueous);
        assertEquals(600, d.temperature());
        assertTrue(d.wet());
        assertTrue(d.oil());
        assertEquals(1 / 10. * 20, d.h2s(), 1e-12, "y P in bar");
        assertEquals(2 / 10. * 20, d.co2(), 1e-12);
        assertEquals(0, d.so2());
        assertEquals(0, d.nh3());
        assertEquals(0, d.o2());
        assertEquals(0, d.h2(), "no hydrogen on the list");
        double m2 = 3 * .2, m3 = .4;
        assertEquals((m2 * .5 + m3 * 3) / (m2 + m3), d.sulfur(), 1e-12, "mass-weighted over the oil");
        assertEquals(m3 * 2 / (m2 + m3), d.acid(), 1e-12);
        // A trace of a liquid is none.
        var dry = s.digest(moles, 600, 20e5, new double[]{0, 0, 1e-10, 0, 0}, new double[5]);
        assertFalse(dry.oil());
        assertFalse(dry.wet());
        assertEquals(0, dry.sulfur());
        assertFalse(s.digest(moles, 600, 20e5, null, null).oil(), "no phase split: no liquid");
    }

    @Test
    void aListWithoutCrudeCutsGivesNoSulfur() {
        double[] molar = {16.04e-3, 44.01e-3, 31.998e-3, 2.016e-3, 17.031e-3, 64.066e-3, 18.015e-3};
        double[][] formulas = {{1, 4, 0, 0, 0}, {1, 0, 0, 2, 0}, {0, 0, 0, 2, 0}, {0, 2, 0, 0, 0}, {0, 3, 1, 0, 0}, {0, 0, 0, 2, 1}, {0, 2, 0, 1, 0}};
        var zero = new double[7];
        var s = new CorrosionStandard(molar, formulas, zero, zero, zero);
        double[] moles = {1, 1, 1, 1, 1, 1, 4};
        var d = s.digest(moles, 300, 10e5, new double[]{1, 0, 0, 0, 0, 0, 0}, new double[]{0, 0, 0, 0, 0, 0, 4});
        assertEquals(0, d.sulfur());
        assertEquals(0, d.acid());
        assertEquals(1, d.co2(), 1e-12);
        assertEquals(1, d.o2(), 1e-12);
        assertEquals(1, d.h2(), 1e-12);
        assertEquals(1, d.nh3(), 1e-12);
        assertEquals(1, d.so2(), 1e-12);
        assertEquals(0, d.h2s());
        assertEquals(6, s.water());
    }

    @Test
    void anEmptyOrDamagedStateGivesAFiniteDigest() {
        var s = standard();
        assertSame(CorrosionDigest.EMPTY, s.digest(new double[5], 600, 1e5, new double[5], new double[5]));
        assertSame(CorrosionDigest.EMPTY, s.digest(new double[]{-1, Double.NaN, 0, Double.NEGATIVE_INFINITY, 0}, 600, 1e5, null, null));
        double[] values = {Double.NaN, -1, 0, 1e-300, 1, 1e300, Double.MAX_VALUE, Double.POSITIVE_INFINITY};
        for (double x : values) for (double t : values) {
            double[] moles = {x, 1, x, 1, x};
            var d = s.digest(moles, t, x, moles, moles);
            for (double v : new double[]{d.temperature(), d.sulfur(), d.acid(), d.h2s(), d.co2(), d.so2(), d.nh3(), d.o2(), d.h2()})
                assertTrue(Double.isFinite(v) && v >= 0, x + " " + t + ": " + d);
        }
        assertThrows(IllegalArgumentException.class, () -> s.digest(new double[4], 300, 1e5, null, null));
        assertThrows(IllegalArgumentException.class, () -> new CorrosionStandard(MOLAR, FORMULAS, new double[4], new double[5], new double[5]));
        assertThrows(IllegalArgumentException.class, () -> new CorrosionStandard(new double[]{0, 1, 1, 1, 1}, FORMULAS, new double[5], new double[5], new double[5]));
        assertThrows(IllegalArgumentException.class, () -> new CorrosionStandard(MOLAR, FORMULAS, new double[]{-1, 0, 0, 0, 0}, new double[5], new double[5]));
    }

    // ---------------- a stock's own contents (batch 2026-11-16-solute-reaction-system, WP3a) ----------------

    private static final double[] MOLES = {1, 2, 3, 1, 3}, OIL = {.5, 0, 3, 1, 0}, AQUEOUS = {0, 0, 0, 0, 3};
    /** The oil's masses, kg: H2S, then the two cuts. */
    private static final double H2S = .5 * 34.08e-3, CUT2 = 3 * .2, CUT3 = .4, OIL_MASS = H2S + CUT2 + CUT3;

    @Test
    void withoutContentsTheDigestIsTheStaticOneBitForBit() {
        var s = standard();
        var plain = s.digest(MOLES, 600, 20e5, OIL, AQUEOUS);
        var none = s.digest(MOLES, 600, 20e5, OIL, AQUEOUS, null, null);
        assertEquals(plain, none, "every field, bit for bit");
        assertEquals(Double.doubleToLongBits(plain.sulfur()), Double.doubleToLongBits(none.sulfur()));
        assertEquals(Double.doubleToLongBits(plain.acid()), Double.doubleToLongBits(none.acid()));
    }

    @Test
    void contentsEqualToTheStaticValuesReadTheStaticDigest() {
        var s = standard();
        var sulfur = append(SULFUR);
        var acid = append(ACID);
        for (int i = 0; i < sulfur.length; i++) {
            sulfur[i] /= 100;
            acid[i] /= 1000;
        }
        var plain = s.digest(MOLES, 600, 20e5, OIL, AQUEOUS);
        var stated = s.digest(MOLES, 600, 20e5, OIL, AQUEOUS, sulfur, acid);
        assertEquals(plain.sulfur(), stated.sulfur(), 1e-12);
        assertEquals(plain.acid(), stated.acid(), 1e-12);
    }

    @Test
    void twiceTheCutsSulfurDoublesTheirPartAndAFormulasSulfurKeepsItsOwn() {
        var s = standard();
        double formula = H2S * s.sulfur(0), cuts = CUT2 * .5 + CUT3 * 3;
        assertEquals((formula + cuts) / OIL_MASS, s.digest(MOLES, 600, 20e5, OIL, AQUEOUS).sulfur(), 1e-12, "the static digest");
        var twice = append(SULFUR);
        for (int i = 0; i < twice.length; i++) twice[i] *= 2. / 100;
        // H2S's entry is set too: its formula's sulfur is never replaced.
        twice[0] = .9;
        assertEquals((formula + 2 * cuts) / OIL_MASS, s.digest(MOLES, 600, 20e5, OIL, AQUEOUS, twice, null).sulfur(), 1e-12);
        var hydrotreated = new double[5];
        assertEquals(formula / OIL_MASS, s.digest(MOLES, 600, 20e5, OIL, AQUEOUS, hydrotreated, null).sulfur(), 1e-12, "content 0: only the formula sulfur");
        assertEquals(CUT3 * 2 / OIL_MASS, s.digest(MOLES, 600, 20e5, OIL, AQUEOUS, hydrotreated, null).acid(), 1e-12, "no acid content given: the static acid number");
    }

    @Test
    void aNaNNegativeOrInfiniteContentReadsZero() {
        var s = standard();
        double formula = H2S * s.sulfur(0);
        for (double bad : new double[]{Double.NaN, -1e-3, Double.POSITIVE_INFINITY}) {
            var d = s.digest(MOLES, 600, 20e5, OIL, AQUEOUS, new double[]{0, 0, bad, bad, 0}, new double[]{0, 0, bad, bad, 0});
            assertEquals(formula / OIL_MASS, d.sulfur(), 1e-12, bad + ": sulfur");
            assertEquals(0, d.acid(), bad + ": acid");
        }
        assertThrows(IllegalArgumentException.class, () -> s.digest(MOLES, 600, 20e5, OIL, AQUEOUS, new double[4], null));
    }

    // ---------------- the pH and the steam (batch 2026-11-16-solute-reaction-system, WP5) ----------------

    // Hydrogen chloride (chlorine the sixth atom), ammonia, nitrogen, water last.
    private static final double[] WET_MOLAR = {36.461e-3, 17.031e-3, 28.014e-3, 18.015e-3};
    private static final double[][] WET_FORMULAS = {{0, 1, 0, 0, 0, 1}, {0, 3, 1, 0, 0, 0}, {0, 0, 2, 0, 0, 0}, {0, 2, 0, 1, 0, 0}};

    @Test
    void theDigestsPhFromCompoundsFromAccountsAndFromBoth() {
        var zero = new double[4];
        var s = new CorrosionStandard(WET_MOLAR, WET_FORMULAS, zero, zero, zero);
        assertEquals(0, s.hydrogenChloride());
        assertEquals(1, s.ammonia());
        double water = 1 / 18.015e-3, kw = 1e-14;
        // 1 kg of water, 0.0128 mol of acid in it, nitrogen and a little water in the vapour.
        double[] compounds = {.0128, 0, 1, water + .1}, aqueous = {.0128, 0, 0, water};
        var d = s.digest(compounds, 298.15, 2e5, null, aqueous, null, null, kw, 0, 0, 0);
        assertEquals(1.893, d.ph(), .005, "from the compound alone");
        assertTrue(d.steam(), "0.1 mol of water in the vapour");
        double[] none = {0, 0, 1, water + .1}, aqNone = {0, 0, 0, water};
        assertEquals(d.ph(), s.digest(none, 298.15, 2e5, null, aqNone, null, null, kw, .0128, 0, 0).ph(), 1e-12, "from the account alone");
        double[] half = {.0064, 0, 1, water + .1}, aqHalf = {.0064, 0, 0, water};
        assertEquals(d.ph(), s.digest(half, 298.15, 2e5, null, aqHalf, null, null, kw, .0064, 0, 0).ph(), 1e-12, "half and half");
        assertEquals(2.194, s.digest(half, 298.15, 2e5, null, aqHalf, null, null, kw, .0064, .0064, 0).ph(), .005, "the base takes half");
        assertEquals(7, s.digest(none, 298.15, 2e5, null, aqNone, null, null, kw, 0, 0, 0).ph(), 1e-9, "neither: neutral");
        assertTrue(Double.isNaN(s.digest(compounds, 298.15, 2e5, null, aqueous).ph()), "without the overload: no pH");
        assertTrue(Double.isNaN(s.digest(compounds, 298.15, 2e5, null, aqueous, null, null, Double.NaN, 0, 0, 0).ph()), "no water product: no pH");
        // Dry: no aqueous liquid, no pH; all the water in the liquid: no steam.
        double[] dry = {.0128, 0, 1, .1};
        assertTrue(Double.isNaN(s.digest(dry, 400, 2e5, null, null, null, null, kw, 0, 0, 0).ph()));
        assertTrue(s.digest(dry, 400, 2e5, null, null, null, null, kw, 0, 0, 0).steam());
        assertFalse(s.digest(new double[]{0, 0, 1, water}, 298.15, 2e5, null, new double[]{0, 0, 0, water}, null, null, kw, 0, 0, 0).steam(), "no water in the vapour");
        assertFalse(s.digest(new double[]{0, 0, 1, 0}, 298.15, 2e5, null, null, null, null, kw, 0, 0, 0).steam(), "no water at all");
        assertFalse(CorrosionDigest.EMPTY.steam());
        assertTrue(Double.isNaN(CorrosionDigest.EMPTY.ph()));
        // The other lists find no hydrogen chloride.
        assertEquals(-1, standard().hydrogenChloride());
    }

    /**
     * Batch 2026-12-04-steam-generation, plan 3.1a: the wall reads the water's hardness as bicarbonate alkalinity. At 311 K (the
     * acid chloride law's reference), 100 mg/kg of hydrogen chloride on 110 mg/kg of hardness reads pH 3.26 and an acid chloride
     * rate of 1.11 mm/y; without hardness 2.56 and 1.94. A water without hardness reads the digest before, bit for bit; 110 mg/kg
     * of hardness alone reads 8.3, above the attack's onset.
     */
    @Test
    void theHardnessBuffersTheWallsPhAndItsAcidChlorideRate() {
        var zero = new double[4];
        var s = new CorrosionStandard(WET_MOLAR, WET_FORMULAS, zero, zero, zero);
        double water = 1 / 18.015e-3, kelvin = 311, kw = 1e-14 * Math.exp(-6710 * (1 / kelvin - 1 / 298.15));
        double acid = 100e-6 / .036461, hardness = 110e-6 / .10009;
        double[] compounds = {acid, 0, 0, water}, aqueous = {acid, 0, 0, water};
        var soft = s.digest(compounds, kelvin, 2e5, null, aqueous, null, null, kw, 0, 0, 0);
        var hard = s.digest(compounds, kelvin, 2e5, null, aqueous, null, null, kw, 0, 0, 0, hardness);
        System.out.printf(java.util.Locale.ROOT, "WP1_WALL 311 K, 100 mg/kg HCl: soft pH %.4f rate %.4f mm/y; 110 mg/kg hardness pH %.4f rate %.4f mm/y%n",
                soft.ph(), CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, soft), hard.ph(), CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, hard));
        assertEquals(2.56, soft.ph(), .005);assertEquals(1.94, CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, soft), .005);
        assertEquals(3.26, hard.ph(), .005);assertEquals(1.11, CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, hard), .005);
        assertEquals(soft, s.digest(compounds, kelvin, 2e5, null, aqueous, null, null, kw, 0, 0, 0, 0), "no hardness: the digest before");
        assertEquals(Double.doubleToRawLongBits(soft.ph()), Double.doubleToRawLongBits(s.digest(compounds, kelvin, 2e5, null, aqueous, null, null, kw, 0, 0, 0, 0).ph()));
        double[] pure = {0, 0, 0, water};
        var alone = s.digest(pure, 298.15, 2e5, null, pure, null, null, 1e-14, 0, 0, 0, hardness);
        assertEquals(8.32, alone.ph(), .005, "110 mg/kg of hardness alone");
        assertEquals(0, CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, alone), 0, "above the onset: no attack");
    }

    /**
     * Batch 2026-12-04-steam-generation, Q7 B: the acid chloride attack needs strong acid after the water's caustic and base.
     * With the mod's Kw (one slope, 6710 K) neutral water reads pH 5.33 at 180 C and 4.90 at 250 C, under the 5.5 onset; the
     * pH reading stays, the rate is 0 (0.42 and 0.59 mm/y before). Ammonia at or above the acid nets it to 0: no attack. A
     * trace of net acid brings the attack back at the pH's rate.
     */
    @Test
    void hotNeutralWaterReadsItsPhButDrawsNoAcidChlorideAttack() {
        var zero = new double[4];
        var s = new CorrosionStandard(WET_MOLAR, WET_FORMULAS, zero, zero, zero);
        double water = 1 / 18.015e-3;
        double[] pure = {0, 0, 0, water};
        for (double[] at : new double[][]{{453.15, 5.33}, {523.15, 4.90}}) {
            double kelvin = at[0], kw = 1e-14 * Math.exp(-6710 * (1 / kelvin - 1 / 298.15));
            var d = s.digest(pure, kelvin, 2e6, null, pure, null, null, kw, 0, 0, 0);
            assertEquals(at[1], d.ph(), .005, "the hot neutral reading stays at " + kelvin);
            assertFalse(d.strongAcid(), "no acid");
            assertEquals(0, CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, d), 0, "under the onset, no acid: no attack at " + kelvin);
            var before = new CorrosionDigest(d.temperature(), d.wet(), d.oil(), d.sulfur(), d.acid(), d.h2s(), d.co2(), d.so2(), d.nh3(), d.o2(), d.h2(), d.ph(), d.steam());
            System.out.printf(java.util.Locale.ROOT, "Q7B %.2f K: pH %.4f, rate before %.4f mm/y, after 0%n", kelvin, d.ph(), CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, before));
            assertEquals(kelvin < 500 ? .42 : .59, CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, before), .005, "the law on the pH alone (before Q7 B)");
            double acid = 1e-3;
            double[] sour = {acid, 2 * acid, 0, water};
            var netted = s.digest(sour, kelvin, 2e6, null, sour, null, null, kw, 0, 0, 0);
            assertFalse(netted.strongAcid(), "the ammonia takes the acid");
            assertEquals(0, CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, netted), 0);
            double[] acidic = {acid, 0, 0, water};
            var hot = s.digest(acidic, kelvin, 2e6, null, acidic, null, null, kw, 0, 0, 0);
            assertTrue(hot.strongAcid());
            assertTrue(CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, hot) > 0, "net acid: the attack at its pH");
        }
    }

    /** Batch 2026-12-25-amine-absorption, L1: the three amines of the bundled catalog, by their formulas, free and bound; a trace of one holds what acid it can. */
    @Test
    void theAmineSolventOfAWater() {
        var catalog = com.wormzjl.icheme.science.material.MaterialCatalog.bundled();
        var model = com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(catalog, catalog.presets().network().packageId());
        var axis = model.components();
        var s = CorrosionStandards.of(catalog, catalog.presets().network().packageId(), axis, model.molecularWeights()).apply(axis);
        var kinds = java.util.Map.of("Monoethanolamine", CorrosionDigest.Amine.MONOETHANOLAMINE, "Diethanolamine", CorrosionDigest.Amine.DIETHANOLAMINE,
                "Methyldiethanolamine", CorrosionDigest.Amine.METHYLDIETHANOLAMINE);
        int water = axis.indexOf("Water"), co2 = axis.indexOf("CarbonDioxide"), h2s = axis.indexOf("HydrogenSulfide");
        for (var e : kinds.entrySet()) {
            var n = new double[axis.size()];
            int amine = axis.indexOf(e.getKey());
            n[amine] = 5; n[axis.indexOf(e.getKey() + "CarbonDioxide")] = 3; n[axis.indexOf(e.getKey() + "HydrogenSulfide")] = 2;
            n[co2] = .2; n[h2s] = .1; n[water] = 80;
            var d = s.digest(n, 380, 2e5, null, n, null, null, 1e-13, .5, 0, 0);
            double kg = 10 * model.molecularWeight(amine), mass = 0;
            for (int i = 0; i < n.length; i++) mass += n[i] * model.molecularWeight(i);
            assertEquals(e.getValue(), d.solvent().amine());
            assertEquals(100 * kg / (kg + 80 * model.molecularWeight(water)), d.solvent().strength(), 1e-9);
            assertEquals(.32, d.solvent().carbon(), 1e-12);
            assertEquals(.21, d.solvent().sulfur(), 1e-12);
            double salts = .5 * .035453;
            assertEquals(100 * salts / (mass + salts), d.solvent().salts(), 1e-9);
            assertTrue(Double.isNaN(d.ph()) && !d.strongAcid(), "the acid is the amine's salt");
            // The gas over it, and a hydrocarbon beside it, are no part of the solvent.
            assertNull(s.digest(n, 380, 2e5, null, null).solvent(), "no aqueous liquid");
            n[axis.indexOf("N-hexane")] = 1;
            var part = s.solventPart(n);
            assertEquals(0, part[axis.indexOf("N-hexane")], 0);
            assertEquals(5, part[amine], 0);
            var trace = new double[axis.size()];
            trace[water] = 80; trace[amine] = .1; trace[co2] = .1;
            assertEquals(0, s.digest(trace, 380, 2e5, null, trace).solvent().unheld(), 0, "as much amine as gas holds it");
            trace[co2] = .4;
            assertEquals(.75, s.digest(trace, 380, 2e5, null, trace).solvent().unheld(), 1e-12, "a quarter of the gas has its amine");
            assertEquals(.1, s.solventPart(trace)[amine], 0);
            var oil = new double[axis.size()];
            oil[axis.indexOf("N-hexane")] = 100; oil[h2s] = 1; oil[amine] = 1e-9; oil[water] = 1e-9;
            assertNull(s.solventPart(oil), "a trace of water and amine is no liquid of its own");
        }
    }

    /**
     * From water to a dilute amine the wall's rate has no step (batch 2026-12-25-amine-absorption, the review's F7): water at 60 °C
     * under 1 bar of carbon dioxide falls from its own 1.39 mm/y as the amine takes up the gas; and an amine with twice its
     * moles of a strong acid leaves half the acid's attack.
     */
    @Test
    void aDiluteAmineTakesOverTheWatersAttackWithoutAStep() {
        var catalog = com.wormzjl.icheme.science.material.MaterialCatalog.bundled();
        var model = com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(catalog, catalog.presets().network().packageId());
        var axis = model.components();
        var s = CorrosionStandards.of(catalog, catalog.presets().network().packageId(), axis, model.molecularWeights()).apply(axis);
        var law = com.wormzjl.icheme.science.solute.BoundGas.amine("Monoethanolamine");
        int water = axis.indexOf("Water"), co2 = axis.indexOf("CarbonDioxide"), mea = axis.indexOf("Monoethanolamine"), bound = axis.indexOf("MonoethanolamineCarbonDioxide");
        double kelvin = 333.15, moles = 1 / model.molecularWeight(water), last = Double.NaN, first = 0;
        for (int k = 0; k <= 400; k++) {
            double strength = 2. * k / 400, amine = Math.max(1e-7, strength / (100 - strength) / model.molecularWeight(mea)), low = 0, high = 2 * amine + .1;
            for (int i = 0; i < 60; i++) {
                double mid = (low + high) / 2;
                if (com.wormzjl.icheme.science.solute.BoundGas.split(law, kelvin, moles, amine, mid, 0, 0).carbonDioxidePascal() < 1e5) low = mid;
                else high = mid;
            }
            var at = com.wormzjl.icheme.science.solute.BoundGas.split(law, kelvin, moles, amine, low, 0, 0);
            var n = new double[axis.size()];
            n[water] = moles; n[mea] = amine - at.boundCarbonDioxide(); n[bound] = at.boundCarbonDioxide(); n[co2] = at.molecularCarbonDioxide();
            double total = 0;
            for (double x : n) total += x;
            // One bar of the gas on the digest's partial pressure.
            var in = CorrosionLaw.inside(Metallurgy.CARBON_STEEL, s.digest(n, kelvin, 1e5 * total / n[co2], null, n, null, null, 1e-13, 0, 0, 0));
            if (k == 0) {
                n[mea] = 0; n[co2] += n[bound]; n[bound] = 0;
                first = CorrosionLaw.inside(Metallurgy.CARBON_STEEL, s.digest(n, kelvin, 1e5 * total / n[co2], null, n, null, null, 1e-13, 0, 0, 0)).rate();
                assertEquals(first, in.rate(), 1e-3 * first, "a trace of amine is water");
            } else {
                assertTrue(in.rate() < last + 1e-4, strength + " wt%: " + in + " after " + last);
                assertTrue(last - in.rate() < .1 * first, strength + " wt%: " + in + " after " + last);
            }
            if (k % 20 == 0) System.out.printf(java.util.Locale.ROOT, "F7 %.1f wt%%: loading %.3f, %.5f mm/y, %s%n", strength, low / amine, in.rate(), in.mechanism());
            last = in.rate();
        }
        assertEquals(1.39, first, .01);
        assertTrue(last < 1e-3 * first);
        var acid = new double[axis.size()];
        acid[water] = 50;
        double alone = CorrosionLaw.inside(Metallurgy.CARBON_STEEL, s.digest(acid, kelvin, 2e5, null, acid, null, null, 1e-13, 2, 0, 0)).rate();
        acid[mea] = 1;
        var in = CorrosionLaw.inside(Metallurgy.CARBON_STEEL, s.digest(acid, kelvin, 2e5, null, acid, null, null, 1e-13, 2, 0, 0));
        assertEquals(Mechanism.ACID_CHLORIDE, in.mechanism());
        assertTrue(alone > 0 && in.rate() >= .5 * alone, in + " beside " + alone);
    }
}
