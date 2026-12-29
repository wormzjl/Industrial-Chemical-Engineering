package com.wormzjl.icheme.science.integrity;

import com.wormzjl.icheme.science.column.v3.thermo.V3WaterProperties;
import org.junit.jupiter.api.Test;

import com.wormzjl.icheme.science.aqueous.Waters;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The parts of a column's wall and the fluid each sees (batch 2026-11-16-solute-reaction-system, WP7e). WP7c's rig: 5.958 kg
 * of sour water and 0.06768 mol of acid on it per second, nitrogen in the off gas, a decane-like oil in the distillate, at
 * 250 kPa; the rates are {@link CorrosionLaw#inside} on the four materials.
 */
class ColumnPartsTest {
    // Hydrogen chloride, ammonia, nitrogen, an oil, water last (formulas C, H, N, O, S, Cl).
    private static final double[] MOLAR = {36.461e-3, 17.031e-3, 28.014e-3, 142.28e-3, 18.015e-3};
    private static final double[][] FORMULAS = {{0, 1, 0, 0, 0, 1}, {0, 3, 1, 0, 0, 0}, {0, 0, 2, 0, 0, 0}, {10, 22, 0, 0, 0, 0}, {0, 2, 0, 1, 0, 0}};
    private static final CorrosionStandard STANDARD = new CorrosionStandard(MOLAR, FORMULAS, new double[]{0, 0, 0, .5, 0}, new double[]{0, 0, 0, .1, 0}, new double[5],
            Waters.reader("HydrogenChloride", "Ammonia", "Nitrogen", "N-decane", "Water"));
    private static final int OIL = 3, WATER = 4;
    private static final double P = 250e3, SOUR_KG = 5.958, ACID = .06768;
    private static final DoubleUnaryOperator DEW = V3WaterProperties::saturationTemperatureKelvin;
    private static final Metallurgy[] MATERIALS = {Metallurgy.CARBON_STEEL, Metallurgy.CHROME_STEEL, Metallurgy.STAINLESS_STEEL, Metallurgy.NICKEL_ALLOY};

    private static double[] moles(int c, double n) { var m = new double[5]; m[c] = n; return m; }

    /** The rig's three top products, the sour water at {@code sourKelvin}; {@code base} mol of ammonium per mol of acid. */
    private static List<ColumnParts.Product> overhead(double sourKelvin, double base, double nitrogen) {
        return List.of(new ColumnParts.Product(ColumnParts.Stream.OFF_GAS, 0, moles(2, nitrogen), sourKelvin, P),
                new ColumnParts.Product(ColumnParts.Stream.DISTILLATE, 0, moles(OIL, 10), sourKelvin, P),
                new ColumnParts.Product(ColumnParts.Stream.SOUR_WATER, 0, moles(WATER, SOUR_KG / MOLAR[WATER]), sourKelvin, P, null, null, Waters.ions(ACID, base * ACID, 0, 0)));
    }

    private static CorrosionDigest part(List<ColumnParts.Read> parts, ColumnParts.Kind kind) {
        return parts.stream().filter(r -> r.part().kind() == kind).findFirst().map(ColumnParts.Read::digest).orElse(null);
    }

    private static void rates(String label, CorrosionDigest d, double ph, double... expected) {
        var line = new StringBuilder(String.format(Locale.ROOT, "WP7E_PART %s pH %.4f", label, d.ph()));
        for (var material : MATERIALS) line.append(String.format(Locale.ROOT, ", %s %.4f", material, CorrosionLaw.inside(material, d).rate()));
        System.out.println(line);
        if (Double.isNaN(ph)) assertTrue(Double.isNaN(d.ph()), label + ": no pH");
        else if (ph > 5.5) assertTrue(d.ph() > 5.5, label + ": pH " + d.ph());
        else assertEquals(ph, d.ph(), 5e-5, label + ": pH");
        for (int i = 0; i < MATERIALS.length; i++) {
            var in = CorrosionLaw.inside(MATERIALS[i], d);
            double e = expected[i];
            // To the digits the table gives: half its last place.
            double place = e == 0 ? 1e-12 : e >= 1 ? 5e-4 : 5e-5;
            assertEquals(e, in.rate(), place + 1e-12, label + " on " + MATERIALS[i]);
            if (e > 0) assertEquals(Mechanism.ACID_CHLORIDE, in.mechanism(), label);
        }
    }

    @Test
    void theTableOfTheBriefOnTheFourMaterials() {
        var top = new ColumnParts.Top(370, P, 5);
        var parts = ColumnParts.read(STANDARD, overhead(332.15, 0, 1), MOLAR, top, Double.NaN, DEW);
        assertEquals(List.of(ColumnParts.Kind.TOP, ColumnParts.Kind.CONDENSER), parts.stream().map(r -> r.part().kind()).toList(), "no bottoms: no bottom");
        rates("condenser at 332.15 K", part(parts, ColumnParts.Kind.CONDENSER), 1.9874, 4.033, 4.033, 1.210, .0807);
        rates("wet top at 370 K", part(parts, ColumnParts.Kind.TOP), 1.0305, 13.360, 13.360, 4.008, .2672);
        var at366 = ColumnParts.read(STANDARD, overhead(332.15, 0, 1), MOLAR, new ColumnParts.Top(366, P, 5), Double.NaN, DEW);
        rates("wet top at 366 K", part(at366, ColumnParts.Kind.TOP), 1.0296, 13.369, 13.369, 4.011, .2674);
        var at350 = ColumnParts.read(STANDARD, overhead(332.15, 0, 1), MOLAR, new ColumnParts.Top(350, P, 5), Double.NaN, DEW);
        // 2.5 · 10^(0.35 · (2.25 - 1.0263)) · 2^(39/55) = 10.957.
        rates("wet top at 350 K", part(at350, ColumnParts.Kind.TOP), 1.0263, 10.957, 10.957, 3.2871, .2191);
        var base = ColumnParts.read(STANDARD, overhead(332.15, 2, 1), MOLAR, top, Double.NaN, DEW);
        rates("condenser, 2 mol of ammonia per mol of acid", part(base, ColumnParts.Kind.CONDENSER), 6, 0, 0, 0, 0);
        rates("wet top, 2 mol of ammonia per mol of acid", part(base, ColumnParts.Kind.TOP), 6, 0, 0, 0, 0);
    }

    @Test
    void theTopIsWetBelowFifteenKelvinOverTheDewPointOfItsVapour() {
        for (double[] at : new double[][]{{.2, 354.5}, {.3, 365.0}, {.4, 372.8}}) {
            double dew = DEW.applyAsDouble(at[0] * P);
            System.out.printf(Locale.ROOT, "WP7E_DEW y_w %.1f at 250 kPa: %.2f K%n", at[0], dew);
            assertEquals(at[1], dew, .3, "the brief's dew point by hand");
        }
        // y_w = 0.3 with no reflux: the water against nitrogen and the distillate's oil.
        double water = SOUR_KG / MOLAR[WATER], nitrogen = water / .3 - water - 10, dew = DEW.applyAsDouble(.3 * P);
        for (double side : new double[]{-1, 1}) {
            double t = dew + ColumnParts.DEW_MARGIN + side;
            var parts = ColumnParts.read(STANDARD, overhead(332.15, 0, nitrogen), MOLAR, new ColumnParts.Top(t, P, 0), Double.NaN, DEW);
            var d = part(parts, ColumnParts.Kind.TOP);
            if (side < 0) {
                assertTrue(d.wet(), "1 K below dew + 15: wet");
                assertEquals(1.0325, d.ph(), 5e-5, "a tenth of the water holds the acid");
                assertTrue(CorrosionLaw.inside(Metallurgy.CARBON_STEEL, d).rate() > 0);
            } else {
                assertFalse(d.wet(), "1 K above dew + 15: dry");
                assertTrue(Double.isNaN(d.ph()), "dry: no pH");
                rates("dry top", d, Double.NaN, 0, 0, 0, 0);
            }
        }
    }

    @Test
    void withoutTheTopsReadingsThereIsNoTop() {
        var parts = ColumnParts.read(STANDARD, overhead(332.15, 0, 1), MOLAR, null, Double.NaN, DEW);
        assertEquals(List.of(ColumnParts.Kind.CONDENSER), parts.stream().map(r -> r.part().kind()).toList());
        assertEquals("the condenser", parts.getFirst().part().label());
    }

    @Test
    void theBottomWithTheDefaultContentsIsTodaysStaticDigestAndItsSulfurFollowsItsContent() {
        double[] bottoms = {0, 0, 0, 5, .1};
        var oil = bottoms.clone(); oil[WATER] = 0; var aqueous = moles(WATER, .1);
        var products = List.of(new ColumnParts.Product(ColumnParts.Stream.BOTTOMS, 0, bottoms, 600, 3e5),
                new ColumnParts.Product(ColumnParts.Stream.DRAW, 1, moles(OIL, 2), 500, 2.8e5), new ColumnParts.Product(ColumnParts.Stream.DRAW, 0, moles(OIL, 3), 450, 2.6e5));
        var parts = ColumnParts.read(STANDARD, products, MOLAR, null, Double.NaN, DEW);
        assertEquals(List.of(ColumnParts.Part.BOTTOM, new ColumnParts.Part(ColumnParts.Kind.DRAW, 0), new ColumnParts.Part(ColumnParts.Kind.DRAW, 1)),
                parts.stream().map(ColumnParts.Read::part).toList(), "the bottom, then the draws in order; no top products: no top or condenser");
        assertEquals(STANDARD.digest(bottoms, 600, 3e5, oil, aqueous), parts.getFirst().digest(), "today's static digest, field by field");
        assertEquals(STANDARD.digest(bottoms, 600, 3.3e5, oil, aqueous), ColumnParts.read(STANDARD, products, MOLAR, null, 3.3e5, DEW).getFirst().digest(), "at the bottom's pressure");
        double[] content = new double[5]; content[OIL] = .01;
        double[] twice = new double[5]; twice[OIL] = .02;
        var one = ColumnParts.read(STANDARD, List.of(new ColumnParts.Product(ColumnParts.Stream.BOTTOMS, 0, bottoms, 600, 3e5, content, null, com.wormzjl.icheme.science.aqueous.WaterReader.Ions.NONE)), MOLAR, null, Double.NaN, DEW).getFirst().digest();
        var two = ColumnParts.read(STANDARD, List.of(new ColumnParts.Product(ColumnParts.Stream.BOTTOMS, 0, bottoms, 600, 3e5, twice, null, com.wormzjl.icheme.science.aqueous.WaterReader.Ions.NONE)), MOLAR, null, Double.NaN, DEW).getFirst().digest();
        assertEquals(1, one.sulfur(), 1e-12, "1 wt%");
        assertEquals(2 * one.sulfur(), two.sulfur(), 1e-12, "doubled sulfur content, doubled sulfur");
    }

    // ---------------- WP7g: the feed spot and the one rating ----------------

    /** The rig's sour water with its acid as a feed at {@code kelvin} and 250 kPa, its flash's free water {@code wet} of it (WP7g, B), no oil. */
    private static ColumnParts.Product feed(double kelvin, double wet) {
        var n = moles(WATER, SOUR_KG / MOLAR[WATER]);
        return new ColumnParts.Product(ColumnParts.Stream.FEED, 0, n, kelvin, P, null, null, Waters.ions(ACID, 0, 0, 0), null, wet > 0 ? moles(WATER, wet * n[WATER]) : null);
    }

    @Test
    void aFeedIsReadOnItsFlashAndComesFirst() {
        var vapour = ColumnParts.read(STANDARD, List.of(new ColumnParts.Product(ColumnParts.Stream.BOTTOMS, 0, moles(OIL, 5), 600, 3e5), feed(410, 0)), MOLAR, null, Double.NaN, DEW);
        assertEquals(List.of(new ColumnParts.Part(ColumnParts.Kind.FEED, 0), ColumnParts.Part.BOTTOM), vapour.stream().map(ColumnParts.Read::part).toList(), "the feed first");
        assertEquals("the feed", vapour.getFirst().part().label());
        assertFalse(vapour.getFirst().digest().wet(), "all vapour: dry");
        assertFalse(vapour.getFirst().digest().oil(), "all vapour: no oil");
        assertEquals(0, CorrosionLaw.inside(Metallurgy.CARBON_STEEL, vapour.getFirst().digest()).rate(), 0, "a feed all vapour does not attack");
        var water = ColumnParts.read(STANDARD, List.of(feed(390, 1)), MOLAR, null, Double.NaN, DEW).getFirst().digest();
        assertTrue(water.wet(), "free water in the flash: wet");
        assertTrue(water.ph() < 2, "the acid's pH: " + water.ph());
        var rate = CorrosionLaw.inside(Metallurgy.CARBON_STEEL, water);
        assertEquals(Mechanism.ACID_CHLORIDE, rate.mechanism());
        assertTrue(rate.rate() > 1, "the wet acid feed on carbon steel: " + rate.rate());
        // The oil the wall sees is the flash's liquid oil: half the oil liquid, the same sulfur per kg, the same digest.
        double[] n = {0, 0, 0, 10, 0}, half = {0, 0, 0, 5, 0};
        var liquid = ColumnParts.read(STANDARD, List.of(new ColumnParts.Product(ColumnParts.Stream.FEED, 0, n, 600, P, null, null, com.wormzjl.icheme.science.aqueous.WaterReader.Ions.NONE, half, null)), MOLAR, null, Double.NaN, DEW).getFirst().digest();
        assertTrue(liquid.oil());
        assertEquals(STANDARD.digest(n, 600, P, half, new double[5]), liquid, "the static digest on the liquid oil");
        System.out.printf(Locale.ROOT, "WP7G_FEED wet at pH %.4f, %.4f mm/y on carbon steel%n", water.ph(), rate.rate());
    }

    @Test
    void theRatingIsTheLargestSpotsTheFirstOnATieAndNoneWhereNothingAttacks() {
        var same = ColumnParts.read(STANDARD, List.of(feed(330, 1), new ColumnParts.Product(ColumnParts.Stream.SOUR_WATER, 0, moles(WATER, SOUR_KG / MOLAR[WATER]), 330, P, null, null, Waters.ions(ACID, 0, 0, 0))), MOLAR, null, Double.NaN, DEW);
        assertEquals(CorrosionLaw.inside(Metallurgy.CARBON_STEEL, same.get(0).digest()).rate(), CorrosionLaw.inside(Metallurgy.CARBON_STEEL, same.get(1).digest()).rate(), 0, "a tie");
        var tie = ColumnParts.rating(same, Metallurgy.CARBON_STEEL);
        assertEquals(new ColumnParts.Part(ColumnParts.Kind.FEED, 0), tie.part(), "the first in the order");
        assertTrue(tie.wet());
        assertEquals(same.getFirst().digest().ph(), tie.ph(), 0);
        var top = ColumnParts.read(STANDARD, overhead(332.15, 0, 1), MOLAR, null, Double.NaN, DEW);
        var worst = ColumnParts.rating(top, Metallurgy.CARBON_STEEL);
        double largest = 0;
        for (var s : top) largest = Math.max(largest, CorrosionLaw.inside(Metallurgy.CARBON_STEEL, s.digest()).rate());
        assertEquals(largest, worst.rate(), 0, "the largest spot's rate");
        assertEquals(4.033, worst.rate(), 5e-4);
        assertEquals(ColumnParts.Kind.CONDENSER, worst.part().kind());
        assertEquals(Mechanism.ACID_CHLORIDE, worst.mechanism());
        // Erosion at the bottom: smaller than the condenser's acid, the condenser governs with no erosion; larger, erosion governs.
        var spots = new java.util.ArrayList<>(top);
        spots.addAll(ColumnParts.read(STANDARD, List.of(new ColumnParts.Product(ColumnParts.Stream.BOTTOMS, 0, moles(OIL, 5), 400, 3e5)), MOLAR, null, Double.NaN, DEW));
        var small = ColumnParts.rating(spots, Metallurgy.CARBON_STEEL, true, p -> p.kind() == ColumnParts.Kind.BOTTOM ? 1 : 0);
        assertEquals(worst.rate(), small.rate(), 0, "the condenser governs: the bottom's erosion adds nothing");
        assertEquals(Mechanism.ACID_CHLORIDE, small.mechanism());
        var large = ColumnParts.rating(spots, Metallurgy.CARBON_STEEL, true, p -> p.kind() == ColumnParts.Kind.BOTTOM ? 20 : 0);
        assertEquals(ColumnParts.Kind.BOTTOM, large.part().kind());
        assertEquals(Mechanism.EROSION, large.mechanism());
        assertEquals(20 + CorrosionLaw.inside(Metallurgy.CARBON_STEEL, spots.getLast().digest()).rate(), large.rate(), 1e-12);
        // Nothing attacks: no part, rate 0, no mechanism; corrosion off: the erosion alone.
        var base = ColumnParts.read(STANDARD, overhead(332.15, 2, 1), MOLAR, null, Double.NaN, DEW);
        assertEquals(ColumnParts.Rating.NONE, ColumnParts.rating(base, Metallurgy.CARBON_STEEL));
        assertEquals(ColumnParts.Rating.NONE, ColumnParts.rating(top, Metallurgy.CARBON_STEEL, false, p -> 0));
    }

    /** Batch 2026-12-25-amine-absorption, L1: a regenerator's bottom is one aqueous solvent, not water beside an oil. */
    @Test
    void theBottomOfARegeneratorIsItsSolvent() {
        double[] molar = {44.01e-3, 61.083e-3, 105.093e-3, 142.28e-3, 18.015e-3};
        double[][] formulas = {{1, 0, 0, 2, 0}, {2, 7, 1, 1, 0}, {3, 7, 1, 3, 0}, {10, 22, 0, 0, 0}, {0, 2, 0, 1, 0}};
        var standard = new CorrosionStandard(molar, formulas, new double[5], new double[5], new double[5], Waters.reader("CarbonDioxide", "Monoethanolamine", "MonoethanolamineCarbonDioxide", "N-decane", "Water"));
        double[] lean = {.001, 4, 1, .1, 38};
        var d = part(ColumnParts.read(standard, List.of(new ColumnParts.Product(ColumnParts.Stream.BOTTOMS, 0, lean, 393.15, 2e5, null, null, Waters.ions(.05, 0, 0, 0))), molar, null, Double.NaN, DEW),
                ColumnParts.Kind.BOTTOM);
        assertTrue(d.oil(), "the hydrocarbon it carried round the trays");
        assertEquals(1.001 / 5, d.solvent().carbon(), 1e-12);
        assertEquals(100 * 5 * .061083 / (5 * .061083 + 38 * .018015), d.solvent().strength(), 1e-9);
        assertTrue(d.ph() > 7 && !d.strongAcid(), "the amine's pH: " + d.ph());
        var in = CorrosionLaw.inside(Metallurgy.CARBON_STEEL, d);
        assertEquals(Mechanism.LOADED_AMINE, in.mechanism(), "never the acid chloride of an unbuffered water");
        double s = d.solvent().strength(), law = .225 * Math.pow(s / 30, 2.33) * d.solvent().carbon() / .4 * Math.exp(-3190 * (1 / 393.15 - 1 / 333.15));
        assertEquals(law * (1 + .95 * d.solvent().salts()), in.rate(), 1e-9, "30 wt% at a loading of 0.2 and 120 °C");
    }
}
