package com.wormzjl.icheme.science.integrity;

import org.junit.jupiter.api.Test;

import static com.wormzjl.icheme.science.integrity.Anchors.*;
import static com.wormzjl.icheme.science.integrity.Metallurgy.*;
import static org.junit.jupiter.api.Assertions.*;

/** Plan sections 3.1 and 6.2: the corrosion rates, their anchors, monotony and guards. */
class CorrosionLawTest {
    private static CorrosionDigest oil(double celsius, double sulfur, double acid) {
        return digest(celsius, false, true, sulfur, acid, 0, 0, 0, 0, 0, 0);
    }

    private static CorrosionDigest water(double celsius, double h2s, double co2, double so2, double nh3, double o2) {
        return digest(celsius, true, false, 0, 0, h2s, co2, so2, nh3, o2, 0);
    }

    /** M1 on carbon steel at 0.6 wt%: 0.08 at 260 °C, 0.18 at 288 °C, 1.3 at 370 °C, 2.4 at 400 °C. */
    @Test
    void sulfidationAnchors() {
        double[] celsius = {260, 288, 370, 400}, rate = {.08, .18, 1.3, 2.4};
        for (int i = 0; i < celsius.length; i++)
            plan(rate[i], CorrosionLaw.rate(Mechanism.SULFIDATION, oil(celsius[i], .6, 0)), "M1 at " + celsius[i] + " °C");
        var crude = oil(370, .6, 0);
        var carbon = CorrosionLaw.inside(CARBON_STEEL, crude);
        assertEquals(Mechanism.SULFIDATION, carbon.mechanism());
        plan(1.3, carbon.rate(), "crude at 370 °C on carbon steel");
        plan(.078, CorrosionLaw.inside(CHROME_STEEL, crude).rate(), "on chrome steel (the plan's 3.1 prints 0.08)");
        plan(.013, CorrosionLaw.inside(STAINLESS_STEEL, crude).rate(), "on stainless");
        assertEquals(0, CorrosionLaw.rate(Mechanism.SULFIDATION, oil(229, .6, 0)), "below 503 K");
        assertEquals(0, CorrosionLaw.rate(Mechanism.SULFIDATION, oil(370, 0, 0)), "no sulfur");
        // H2S counts as 60 wt% per bar, the sulfur capped at 5 wt%.
        assertEquals(CorrosionLaw.rate(Mechanism.SULFIDATION, oil(370, .6, 0)),
                CorrosionLaw.rate(Mechanism.SULFIDATION, digest(370, false, false, 0, 0, .01, 0, 0, 0, 0, 0)), 1e-12);
        assertEquals(CorrosionLaw.rate(Mechanism.SULFIDATION, oil(370, 5, 0)), CorrosionLaw.rate(Mechanism.SULFIDATION, oil(370, 9, 0)));
    }

    /** Sections 3.1 and 6.2: naphthenic acid, sour water, wet CO2, aerated water. */
    @Test
    void wetAndAcidAnchors() {
        var heavy = oil(350, 0, 3);
        plan(1.5, CorrosionLaw.rate(Mechanism.NAPHTHENIC_ACID, heavy), "acid number 3 at 350 °C");
        plan(.03, CorrosionLaw.inside(STAINLESS_STEEL, heavy).rate(), "on stainless");
        assertEquals(0, CorrosionLaw.rate(Mechanism.NAPHTHENIC_ACID, oil(350, 0, .49)), "below acid number 0.5");
        assertEquals(0, CorrosionLaw.rate(Mechanism.NAPHTHENIC_ACID, oil(401, 0, 3)), "above 673 K");
        var sour = water(60, 1, 0, 0, 0, 0);
        plan(.3, CorrosionLaw.rate(Mechanism.SOUR_WATER, sour), "sour water at 1 bar");
        plan(.003, CorrosionLaw.inside(STAINLESS_STEEL, sour).rate(), "on stainless");
        assertEquals(0, CorrosionLaw.rate(Mechanism.SOUR_WATER, water(150, 1, 0, 0, 0, 0)), "from 423 K");
        var co2 = water(60, 0, 1, 0, 0, 0);
        plan(1.4, CorrosionLaw.rate(Mechanism.WET_CO2, co2), "wet CO2 at 1 bar, 60 °C");
        plan(.007, CorrosionLaw.inside(STAINLESS_STEEL, co2).rate(), "on stainless");
        formula(.316073794730484, CorrosionLaw.rate(Mechanism.AERATED_WATER, water(35, 0, 0, 0, 0, .21)),
                "open cooling water at 35 °C (the plan prints 0.3)");
        assertEquals(2 * Math.sqrt(.1), CorrosionLaw.rate(Mechanism.AMMONIUM_BISULFIDE, water(40, .1, 0, 0, 1, 0)), 1e-12);
        assertEquals(Math.sqrt(10), CorrosionLaw.rate(Mechanism.ACID_CONDENSATE, water(40, 0, 0, .01, 0, 0)), 1e-12);
        for (var m : new Mechanism[]{Mechanism.SOUR_WATER, Mechanism.WET_CO2, Mechanism.AMMONIUM_BISULFIDE, Mechanism.ACID_CONDENSATE, Mechanism.AERATED_WATER})
            assertEquals(0, CorrosionLaw.rate(m, digest(60, false, false, 0, 0, 1, 1, 1, 1, 1, 0)), m + " needs free water");
        assertEquals(0, CorrosionLaw.rate(Mechanism.OVERHEATING, water(60, 1, 1, 1, 1, 1)), "rate() is M1 to M7 only");
    }

    /** M8, M10, M11 on the material itself; 3.1's hydrogen and oxygen rows. */
    @Test
    void theMaterialsOwnLimits() {
        var h30at250 = digest(250, false, false, 0, 0, 0, 0, 0, 0, 0, 30);
        var h30at300 = digest(300, false, false, 0, 0, 0, 0, 0, 0, 0, 30);
        formula(.8337240088717347, CorrosionLaw.inside(CARBON_STEEL, h30at250).rate(), "carbon steel, 30 bar H2, 250 °C (the plan prints 0.8)");
        formula(3.3348960354869392, CorrosionLaw.inside(CARBON_STEEL, h30at300).rate(), "carbon steel, 30 bar H2, 300 °C (the plan prints 3.3)");
        assertEquals(Mechanism.HYDROGEN_ATTACK, CorrosionLaw.inside(CARBON_STEEL, h30at300).mechanism());
        plan(1.6, CorrosionLaw.inside(CARBON_STEEL, digest(250, false, false, 0, 0, 0, 0, 0, 0, 0, 100)).rate(), "100 bar H2 at 250 °C");
        assertTrue(3 / CorrosionLaw.inside(CARBON_STEEL, h30at300).rate() < 1, "under a year");
        assertSame(CorrosionLaw.Inside.NONE, CorrosionLaw.inside(CHROME_STEEL, h30at300), "chrome steel to 524 °C at 30 bar");
        assertEquals(0, CorrosionLaw.hydrogenAttack(CHROME_STEEL, 524 + K, 30));
        assertTrue(CorrosionLaw.hydrogenAttack(CHROME_STEEL, 525 + K, 30) > 0);
        assertSame(CorrosionLaw.Inside.NONE, CorrosionLaw.inside(STAINLESS_STEEL, digest(700, false, false, 0, 0, 0, 0, 0, 0, 0, 300)));
        assertEquals(0, CorrosionLaw.hydrogenAttack(CARBON_STEEL, 400 + K, 6.9), "below 7 bar");
        // Hydrogen with H2S at 370 °C: sulfidation at the hydrogen factor on chrome steel.
        var hydrotreater = digest(370, false, false, 0, 0, .01, 0, 0, 0, 0, 30);
        assertTrue(CorrosionLaw.inside(CARBON_STEEL, hydrotreater).rate() >= 1.3, "1.3 mm/y or more on carbon steel");
        formula(1.3041078637325965 * .6, CorrosionLaw.inside(CHROME_STEEL, hydrotreater).rate(), "chrome steel (the plan prints 0.8)");
        assertEquals(Mechanism.SULFIDATION, CorrosionLaw.inside(CHROME_STEEL, hydrotreater).mechanism());
        plan(.013, CorrosionLaw.inside(STAINLESS_STEEL, hydrotreater).rate(), "stainless");
        // Oxygen at 10 bar burns carbon steel through in minutes; stainless stands to 14 bar, nickel alloy to 69.
        var oxygen = digest(20, false, false, 0, 0, 0, 0, 0, 0, 10, 0);
        var fire = CorrosionLaw.inside(CARBON_STEEL, oxygen);
        assertEquals(Mechanism.OXYGEN_FIRE, fire.mechanism());
        assertEquals(250, fire.rate(), 1e-9);
        assertTrue(WallState.lifeProcessSeconds(0, 3, fire.rate(), 20) < 15 * 60, "minutes of process time");
        assertSame(CorrosionLaw.Inside.NONE, CorrosionLaw.inside(STAINLESS_STEEL, oxygen));
        assertEquals(0, CorrosionLaw.oxygenFire(STAINLESS_STEEL, 20 + K, 14));
        assertTrue(CorrosionLaw.oxygenFire(STAINLESS_STEEL, 20 + K, 14.1) > 0);
        assertEquals(0, CorrosionLaw.oxygenFire(NICKEL_ALLOY, 20 + K, 69));
        assertEquals(0, CorrosionLaw.oxygenFire(CARBON_STEEL, 1000 + K, .21), "air at one atmosphere never burns");
        // Overheating above the limit.
        assertEquals(0, CorrosionLaw.overheating(CARBON_STEEL, CARBON_STEEL.limit()));
        assertEquals(.5, CorrosionLaw.overheating(CARBON_STEEL, CARBON_STEEL.limit() + 25), 1e-12);
        assertEquals(Mechanism.OVERHEATING, CorrosionLaw.inside(CARBON_STEEL, digest(600, false, false, 0, 0, 0, 0, 0, 0, 0, 0)).mechanism());
        assertSame(CorrosionLaw.Inside.NONE, CorrosionLaw.inside(NICKEL_ALLOY, digest(600, false, false, 0, 0, 0, 0, 0, 0, 0, 0)));
    }

    /** Section 3.1's lives: 2.3 years at 1.3 mm/y, 2 at 1.5, 10 at 0.3; dry gas and clean liquid 0. */
    @Test
    void cleanServiceIsFreeAndLivesFollow() {
        plan(2.3, CARBON_STEEL.allowance() / 1.3041078637325965, "2.3 years");
        plan(2, CARBON_STEEL.allowance() / CorrosionLaw.rate(Mechanism.NAPHTHENIC_ACID, oil(350, 0, 3)), "2 years");
        plan(10, CARBON_STEEL.allowance() / CorrosionLaw.rate(Mechanism.SOUR_WATER, water(60, 1, 0, 0, 0, 0)), "10 years");
        for (double c : new double[]{20, 150, 300, 500})
            for (var d : new CorrosionDigest[]{digest(c, false, false, 0, 0, 0, 0, 0, 0, 0, 0), oil(c, 0, 0), water(c, 0, 0, 0, 0, 0)})
                assertSame(CorrosionLaw.Inside.NONE, CorrosionLaw.inside(CARBON_STEEL, d), c + " °C");
        assertEquals(0, CorrosionLaw.outside(CARBON_STEEL, .0099));
        assertEquals(.005, CorrosionLaw.outside(CARBON_STEEL, .01), 1e-15);
        assertEquals(2.5, CorrosionLaw.outside(CARBON_STEEL, 50));
        assertEquals(2.5 * .6, CorrosionLaw.outside(CHROME_STEEL, 5), 1e-12);
        assertEquals(2.5 * .005, CorrosionLaw.outside(NICKEL_ALLOY, 5), 1e-12);
    }

    @Test
    void ratesRiseWithTemperatureAndPressure() {
        for (double c = 230; c < 500; c += 5) {
            assertTrue(CorrosionLaw.rate(Mechanism.SULFIDATION, oil(c + 5, .6, 0)) >= CorrosionLaw.rate(Mechanism.SULFIDATION, oil(c, .6, 0)), c + " °C");
            assertTrue(CorrosionLaw.rate(Mechanism.NAPHTHENIC_ACID, oil(c + 5, 0, 3)) >= CorrosionLaw.rate(Mechanism.NAPHTHENIC_ACID, oil(c, 0, 3))
                    || c + 5 + K > CorrosionLaw.ACID_TO, c + " °C: rises up to the window's top");
        }
        for (double c = 0; c < 150; c += 5) {
            assertTrue(CorrosionLaw.rate(Mechanism.WET_CO2, water(c + 5, 0, 1, 0, 0, 0)) >= CorrosionLaw.rate(Mechanism.WET_CO2, water(c, 0, 1, 0, 0, 0)));
            assertTrue(CorrosionLaw.rate(Mechanism.AERATED_WATER, water(c + 5, 0, 0, 0, 0, .21)) >= CorrosionLaw.rate(Mechanism.AERATED_WATER, water(c, 0, 0, 0, 0, .21)));
        }
        for (double c = 500; c < 1200; c += 10) for (var m : values()) {
            assertTrue(CorrosionLaw.overheating(m, c + 10 + K) >= CorrosionLaw.overheating(m, c + K));
            assertTrue(CorrosionLaw.hydrogenAttack(m, c + 10 + K, 30) >= CorrosionLaw.hydrogenAttack(m, c + K, 30));
        }
        for (double p = .001; p < 50; p *= 1.5) {
            double q = p * 1.5;
            assertTrue(CorrosionLaw.rate(Mechanism.SULFIDATION, digest(370, false, false, 0, 0, q, 0, 0, 0, 0, 0)) >= CorrosionLaw.rate(Mechanism.SULFIDATION, digest(370, false, false, 0, 0, p, 0, 0, 0, 0, 0)));
            assertTrue(CorrosionLaw.rate(Mechanism.SOUR_WATER, water(60, q, 0, 0, 0, 0)) >= CorrosionLaw.rate(Mechanism.SOUR_WATER, water(60, p, 0, 0, 0, 0)));
            assertTrue(CorrosionLaw.rate(Mechanism.WET_CO2, water(60, 0, q, 0, 0, 0)) >= CorrosionLaw.rate(Mechanism.WET_CO2, water(60, 0, p, 0, 0, 0)));
            assertTrue(CorrosionLaw.rate(Mechanism.AMMONIUM_BISULFIDE, water(60, q, 0, 0, q, 0)) >= CorrosionLaw.rate(Mechanism.AMMONIUM_BISULFIDE, water(60, p, 0, 0, p, 0)));
            assertTrue(CorrosionLaw.rate(Mechanism.ACID_CONDENSATE, water(60, 0, 0, q, 0, 0)) >= CorrosionLaw.rate(Mechanism.ACID_CONDENSATE, water(60, 0, 0, p, 0, 0)));
            assertTrue(CorrosionLaw.rate(Mechanism.AERATED_WATER, water(60, 0, 0, 0, 0, q)) >= CorrosionLaw.rate(Mechanism.AERATED_WATER, water(60, 0, 0, 0, 0, p)));
            assertTrue(CorrosionLaw.hydrogenAttack(CARBON_STEEL, 300 + K, q + 7) >= CorrosionLaw.hydrogenAttack(CARBON_STEEL, 300 + K, p + 7));
            assertTrue(CorrosionLaw.oxygenFire(CARBON_STEEL, 20 + K, q) >= CorrosionLaw.oxygenFire(CARBON_STEEL, 20 + K, p));
        }
    }

    /** No NaN for NaN, zero, negative or extreme inputs; every rate finite and at most the cap. */
    @Test
    void everyRateIsFiniteAndNotNegative() {
        double[] values = {Double.NaN, -1, 0, 1e-300, .5, 7, 1e6, Double.MAX_VALUE, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        double[] temperatures = {Double.NaN, -10, 0, 1, 300, 650, 1e4, 1e300, Double.POSITIVE_INFINITY};
        for (double t : temperatures) for (double x : values) for (boolean wet : new boolean[]{false, true}) {
            var d = new CorrosionDigest(t, wet, !wet, x, x, x, x, x, x, x, x);
            for (var m : Mechanism.values()) check(CorrosionLaw.rate(m, d), m + " " + t + " " + x);
            for (var mat : Metallurgy.values()) {
                var inside = CorrosionLaw.inside(mat, d);
                check(inside.rate(), mat + " " + t + " " + x);
                assertEquals(inside.rate() == 0, inside.mechanism() == null);
                check(CorrosionLaw.outside(mat, x), "outside " + x);
                check(CorrosionLaw.overheating(mat, t), "M8 " + t);
                check(CorrosionLaw.hydrogenAttack(mat, t, x), "M10 " + t + " " + x);
                check(CorrosionLaw.oxygenFire(mat, t, x), "M11 " + t + " " + x);
            }
        }
        assertSame(CorrosionLaw.Inside.NONE, CorrosionLaw.inside(CARBON_STEEL, CorrosionDigest.EMPTY));
    }

    private static void check(double r, String what) {
        assertTrue(r >= 0 && r <= CorrosionLaw.MAX_RATE, what + ": " + r);
    }

    // ---------------- M12 and M13 (batch 2026-11-16-solute-reaction-system, WP5) ----------------

    private static CorrosionDigest acid(double celsius, double ph, boolean wet, boolean steam) {
        return new CorrosionDigest(celsius + K, wet, false, 0, 0, 0, 0, 0, 0, 0, 0, ph, steam);
    }

    /** M12's table (plan section 9): pH 1, 2.25, 3.6, 4.5, 5.5 at 38 and 93 °C; its onset, its cap; the four factors. */
    @Test
    void acidChlorideAnchors() {
        double[] ph = {1, 2.25, 3.6, 4.5, 5.5}, at38 = {6.85, 2.5, .842, .408, .182}, at93 = {13.7, 5, 1.68, .816, .364};
        for (int i = 0; i < ph.length; i++) {
            assertEquals(at38[i], CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, acid(38, ph[i], true, false)), .01 * at38[i], "M12 at pH " + ph[i] + ", 38 °C");
            assertEquals(at93[i], CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, acid(93, ph[i], true, false)), .01 * at93[i], "M12 at pH " + ph[i] + ", 93 °C");
        }
        assertEquals(0, CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, acid(38, 5.51, true, false)), "above pH 5.5");
        assertEquals(0, CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, acid(38, Double.NaN, true, false)), "no pH");
        assertEquals(0, CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, acid(38, 1, false, false)), "a dry wall");
        assertEquals(25 * Math.pow(2, (366 - 311) / 55.), CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, acid(120, -1, true, false)), 1e-9, "the cap before the temperature term: 50");
        assertEquals(CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, acid(93, 1, true, false)), CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, acid(150, 1, true, false)), "above 366 K as at 366 K");
        double[] factor = {1, 1, .3, .02};
        var d = acid(93, 2.25, true, false);
        for (var m : Metallurgy.values()) {
            assertEquals(factor[m.ordinal()], m.factor(Mechanism.ACID_CHLORIDE, false));
            assertEquals(factor[m.ordinal()], m.factor(Mechanism.SALT_DEPOSIT, true));
            var in = CorrosionLaw.inside(m, d);
            assertEquals(Mechanism.ACID_CHLORIDE, in.mechanism());
            assertEquals(5 * factor[m.ordinal()], in.rate(), .01 * 5 * factor[m.ordinal()], m + " at pH 2.25, 93 °C");
        }
        assertTrue(Mechanism.ACID_CHLORIDE.wet() && !Mechanism.SALT_DEPOSIT.wet() && !Mechanism.SULFIDATION.wet() && Mechanism.WET_CO2.wet());
    }

    /** M13: 2.5 mm/y on carbon steel under the salt in steam, the factors of M12; nothing without a load or without steam. */
    @Test
    void underTheSalt() {
        var steam = acid(120, Double.NaN, false, true);
        assertEquals(2.5, CorrosionLaw.underSalt(CARBON_STEEL, steam, 1e-6));
        assertEquals(2.5, CorrosionLaw.underSalt(CARBON_STEEL, steam, 7.65e-2), "no amount term");
        assertEquals(.05, CorrosionLaw.underSalt(NICKEL_ALLOY, steam, 1e-3), 1e-15);
        assertEquals(.75, CorrosionLaw.underSalt(STAINLESS_STEEL, steam, 1e-3), 1e-15);
        assertEquals(0, CorrosionLaw.underSalt(CARBON_STEEL, steam, 0), "no salt");
        assertEquals(0, CorrosionLaw.underSalt(CARBON_STEEL, steam, Double.NaN), "no load");
        assertEquals(0, CorrosionLaw.underSalt(CARBON_STEEL, acid(120, Double.NaN, true, false), 1e-3), "no steam");
        assertEquals(0, CorrosionLaw.inside(CARBON_STEEL, steam).rate(), "M13 is not in the inside law: the heat side adds it");
    }

    /** A heat side's two ends (WP5): the dry mechanisms on the hotter, the wet ones on the colder. */
    @Test
    void aHeatSideReadsItsWetMechanismsAtItsColderEnd() {
        var hot = new CorrosionDigest(600, false, true, 2, 0, 0, 0, 0, 0, 0, 0);
        var cold = new CorrosionDigest(366, true, false, 0, 0, 0, 0, 0, 0, 0, 0, 1, false);
        double sulfidation = CorrosionLaw.rate(Mechanism.SULFIDATION, hot), chloride = CorrosionLaw.rate(Mechanism.ACID_CHLORIDE, cold);
        assertTrue(sulfidation > 0 && chloride > 0);
        var both = CorrosionLaw.inside(CARBON_STEEL, hot, cold);
        assertEquals(Math.max(sulfidation, chloride), both.rate(), 1e-12, "the larger of M1 on the hot end and M12 on the cold");
        assertEquals(chloride > sulfidation ? Mechanism.ACID_CHLORIDE : Mechanism.SULFIDATION, both.mechanism());
        assertEquals(sulfidation, CorrosionLaw.inside(CARBON_STEEL, hot).rate(), 1e-12, "the hot end alone: no wet mechanism");
        var sulfurHot = new CorrosionDigest(650, false, true, 3, 0, 0, 0, 0, 0, 0, 0);
        var sulfurBoth = CorrosionLaw.inside(CARBON_STEEL, sulfurHot, cold);
        assertEquals(Math.max(CorrosionLaw.rate(Mechanism.SULFIDATION, sulfurHot), chloride), sulfurBoth.rate(), 1e-12);
        // Wet CO2 is read at the cold end's temperature: wet at both ends, the colder one's rate.
        var warm = new CorrosionDigest(353, true, false, 0, 0, 0, 1, 0, 0, 0, 0);
        var cool = new CorrosionDigest(313, true, false, 0, 0, 0, 1, 0, 0, 0, 0);
        assertEquals(CorrosionLaw.rate(Mechanism.WET_CO2, cool), CorrosionLaw.inside(CARBON_STEEL, warm, cool).rate(), 1e-12);
        assertTrue(CorrosionLaw.rate(Mechanism.WET_CO2, cool) < CorrosionLaw.rate(Mechanism.WET_CO2, warm));
        assertEquals(CorrosionLaw.inside(CARBON_STEEL, warm).rate(), CorrosionLaw.inside(CARBON_STEEL, warm, warm).rate(), "one digest for both ends as before");
        // Overheating and the hydrogen flag from the hot end.
        var h2Hot = new CorrosionDigest(700, false, false, 0, 0, .01, 0, 0, 0, 0, 30);
        assertEquals(CorrosionLaw.inside(CHROME_STEEL, h2Hot).rate(), CorrosionLaw.inside(CHROME_STEEL, h2Hot, CorrosionDigest.EMPTY).rate(), 1e-12);
        assertSame(CorrosionLaw.Inside.NONE, CorrosionLaw.inside(CARBON_STEEL, CorrosionDigest.EMPTY, CorrosionDigest.EMPTY));
    }

    // ---------------- M14, the loaded amine (batch 2026-12-25-amine-absorption, L1) ----------------

    /** An amine as the wall meets it, by its record. */
    private enum Amine {
        MONOETHANOLAMINE, DIETHANOLAMINE, METHYLDIETHANOLAMINE;
        final com.wormzjl.icheme.science.aqueous.AqueousRecords.Attack record = com.wormzjl.icheme.science.material.MaterialCatalog.bundled().aqueous().attacks().get(name().toLowerCase(java.util.Locale.ROOT));
    }

    private static CorrosionDigest amine(Amine amine, double celsius, double strength, double carbon, double sulfur, double salts) {
        return new CorrosionDigest(celsius + K, true, false, 0, 0, .1, .1, 0, 0, 0, 0, Double.NaN, false, true, new CorrosionDigest.Solvent(amine.record.primary(), amine.record.loadingLimit(), strength, carbon, sulfur, salts, 0));
    }

    /** The plan's numbers (D9) and the source note's rows (law 4). */
    @Test
    void loadedAmineAnchors() {
        var mea = Amine.MONOETHANOLAMINE;
        var mdea = Amine.METHYLDIETHANOLAMINE;
        assertEquals(.225, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 60, 30, .4, 0, 0)), 1e-9, "the measured rate");
        assertEquals(.448, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 60, 40, .4, 0, 0)), .01);
        assertEquals(.740, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 60, 50, .4, 0, 0)), .01);
        assertEquals(.11, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 100, 15, .35, 0, 0)), .005);
        assertEquals(1.0, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 110, 30, .5, 0, 0)), .03);
        assertEquals(.14, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mdea, 120, 50, .3, 0, 0)), 1e-12);
        assertEquals(.14, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mdea, 50, 50, .05, 0, 0)), 1e-12);
        assertEquals(Math.sqrt(.14 * CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 110, 30, .3, 0, 0))),
                CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(Amine.DIETHANOLAMINE, 110, 30, .3, 0, 0)), 1e-12, "the geometric mean");
        for (var a : Amine.values()) assertEquals(0, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(a, 120, 40, 0, 0, 3)), 0, "no gas, no attack: " + a);
    }

    /** Hydrogen sulfide's film up to its loading limit, and the salts in either service. */
    @Test
    void theSulfideFilmHoldsUpToItsLoadingLimit() {
        var mea = Amine.MONOETHANOLAMINE;
        var mdea = Amine.METHYLDIETHANOLAMINE;
        assertEquals(.04, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 110, 20, .2, .1, 0)), 1e-12);
        assertEquals(CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 110, 20, .2, 0, 0)), CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 110, 20, .2, .005, 0)), 1e-12,
                "a fortieth of the carbon dioxide makes no film");
        assertEquals(.04, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 110, 20, .2, .01, 0)), 1e-12, "a twentieth makes it whole");
        assertEquals(CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 110, 20, .4, 0, 0)), CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mea, 110, 20, .1, .3, 0)), 1e-12,
                "0.05 past the limit the bare rate at the whole loading");
        assertEquals(.04, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mdea, 110, 50, 0, .5, 0)), 1e-12);
        assertEquals(.06, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mdea, 110, 50, 0, .51, 0)), 1e-12, "a fifth of the way");
        assertEquals(.14, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mdea, 110, 50, 0, .56, 0)), 1e-12);
        assertEquals(.04, CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mdea, 121, 45, 0, .01, 1.4)), 1e-12, "the film bears 1.4 wt% of salts");
        assertEquals(.04 * (1 + 1.4 * 3.6), CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mdea, 121, 45, 0, .01, 5)), 1e-12);
        assertEquals(.14 * (1 + .95 * 1.58), CorrosionLaw.rate(Mechanism.LOADED_AMINE, amine(mdea, 120, 50, .3, 0, 1.58)), 1e-12, "measured 0.32");
    }

    /** The film comes on over the sulfide's share and goes over the loading without a step. */
    @Test
    void theSulfideFilmHasNoStep() {
        double step = 1e-4;
        for (var a : Amine.values()) for (double salts : new double[] {0, 3}) {
            double limit = a == Amine.METHYLDIETHANOLAMINE ? .5 : .35, last = Double.NaN;
            for (double s = 0; s < .1; s += step) last = near(last, amine(a, 110, 30, .3, .3 * s, salts), .02);
            last = Double.NaN;
            for (double l = limit - .05; l < limit + .15; l += step) last = near(last, amine(a, 110, 30, .5 * l, .5 * l, salts), .02);
        }
    }

    private static double near(double last, CorrosionDigest d, double most) {
        double r = CorrosionLaw.rate(Mechanism.LOADED_AMINE, d);
        if (!Double.isNaN(last)) assertEquals(last, r, most, d.toString());
        return r;
    }

    /** The hotter end, the alloys, and the water's own mechanisms that a solvent's amine puts out. */
    @Test
    void theLoadedAmineOnAWall() {
        var hot = amine(Amine.MONOETHANOLAMINE, 110, 30, .5, 0, 0);
        var cold = amine(Amine.MONOETHANOLAMINE, 60, 30, .5, 0, 0);
        double rate = CorrosionLaw.rate(Mechanism.LOADED_AMINE, hot);
        for (var pair : new CorrosionDigest[][] {{hot, cold}, {hot, hot}, {cold, hot}}) {
            var in = CorrosionLaw.inside(CARBON_STEEL, pair[0], pair[1]);
            assertEquals(Mechanism.LOADED_AMINE, in.mechanism());
            assertEquals(rate, in.rate(), 0);
        }
        assertEquals(rate, CorrosionLaw.inside(Metallurgy.CHROME_STEEL, hot).rate(), 0);
        assertEquals(.005, CorrosionLaw.inside(STAINLESS_STEEL, hot).rate(), 0);
        assertEquals(.005, CorrosionLaw.inside(NICKEL_ALLOY, hot).rate(), 0);
        for (var m : new Mechanism[] {Mechanism.SOUR_WATER, Mechanism.WET_CO2, Mechanism.ACID_CHLORIDE}) assertEquals(0, CorrosionLaw.rate(m, hot), 0, m.toString());
        assertEquals(0, CorrosionLaw.rate(Mechanism.LOADED_AMINE, acid(110, 2, true, false)), 0, "no solvent");
    }
}
