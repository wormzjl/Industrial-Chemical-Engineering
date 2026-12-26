package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.adsorption.SwingSolid.Gas;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.*;

/** The isotherm against hand numbers, and what an adsorbent refuses. */
class SwingSolidTest {
    private static final double ATM = 101325, KELVIN = 300;
    /** Langmuir: 2 mol/kg at the most, 0.5 per atmosphere. */
    private static final double[] LANGMUIR = {2, 0, .5, 0, 1, 0};

    private static Gas gas(double[]... sites) {
        return new Gas(sites, 1e4, .1);
    }

    private static SwingSolid solid(Gas... gases) {
        return SwingSolid.of(500, .4, .5, 1000, .002, 850, gases);
    }

    @Test void oneSiteIsLangmuir() {
        // 2 x 0.5 x 3 / (1 + 0.5 x 3) = 1.2
        assertEquals(1.2, solid(gas(LANGMUIR)).loading(0, new double[]{3 * ATM}, KELVIN), 1e-12);
        assertEquals(0, solid(gas(LANGMUIR)).loading(0, new double[]{0}, KELVIN));
    }

    @Test void theConstantsMoveWithTheTemperature() {
        // qm = 5 - 0.01 x 300 = 2; B = 0.5 exp(600 / 300); n = 0.5 + 150 / 300 = 1; at 1 atm
        double b = .5 * Math.exp(2);
        assertEquals(2 * b / (1 + b), solid(gas(new double[]{5, -.01, .5, 600, .5, 150})).loading(0, new double[]{ATM}, KELVIN), 1e-12);
        // n = 0.5: 4 atm count as 2
        assertEquals(1, solid(gas(new double[]{2, 0, .5, 0, .5, 0})).loading(0, new double[]{4 * ATM}, KELVIN), 1e-12);
        // a capacity under zero is none
        assertEquals(0, solid(gas(new double[]{1, -.01, .5, 0, 1, 0})).loading(0, new double[]{ATM}, KELVIN));
    }

    @Test void twoSitesAdd() {
        // 1.2 on the first; 1 x 1 x 3 / (1 + 3) = 0.75 on the second
        assertEquals(1.95, solid(gas(LANGMUIR, new double[]{1, 0, 1, 0, 1, 0})).loading(0, new double[]{3 * ATM}, KELVIN), 1e-12);
    }

    @Test void gasesCompeteOnEachSite() {
        var both = solid(gas(LANGMUIR), gas(new double[]{1, 0, 1, 0, 1, 0}));
        double[] p = {3 * ATM, 2 * ATM};
        // 1 + 1.5 + 2 = 4.5
        assertEquals(2 * 1.5 / 4.5, both.loading(0, p, KELVIN), 1e-12);
        assertEquals(1 * 2 / 4.5, both.loading(1, p, KELVIN), 1e-12);
        // the second gas has no second site: it takes no room there
        var second = solid(gas(LANGMUIR, new double[]{1, 0, 1, 0, 1, 0}), gas(LANGMUIR));
        assertEquals(2 * 1.5 / 3.5 + .75, second.loading(0, p, KELVIN), 1e-12);
    }

    /** The law check names each case's light gas: the one its product is. */
    @ParameterizedTest @MethodSource("com.wormzjl.icheme.science.adsorption.SwingLaw#cases") void theLightGasIsTheOneTheBedKeepsLeastOf(String name) {
        var c = SwingLaw.aCase(name);
        var feed = SwingLaw.feed(c);
        var set = SwingLaw.settings(c);
        assertEquals(SwingLaw.light(c), SwingLaw.solid(c).light(feed.shares(), set.high(), feed.kelvin(), set.adsorptionSeconds()));
    }

    @Test void aGasWithoutConstantsTakesNoRoom() {
        var solid = solid(gas(LANGMUIR), null);
        double[] p = {3 * ATM, 50 * ATM};
        assertEquals(1.2, solid.loading(0, p, KELVIN), 1e-12);
        assertEquals(0, solid.loading(1, p, KELVIN));
    }

    @Test void theArraysAreCopiedIn() {
        double[] row = LANGMUIR.clone();
        var solid = solid(gas(row));
        row[0] = 100;
        assertEquals(1.2, solid.loading(0, new double[]{3 * ATM}, KELVIN), 1e-12);
    }

    @Test void theVoidHoldsThePores() {
        assertEquals(.4 + .6 * .5, solid(gas(LANGMUIR)).totalVoid, 1e-15);
    }

    /** The bundled records on the axes of the law check's cases: the same numbers, loadings and bed step as the fixture's own adsorbent. */
    @ParameterizedTest @CsvSource({"h2_carbon, activated_carbon", "o2_13x, zeolite_13x", "n2_cms, carbon_molecular_sieve"})
    void aRecordIsTheLawChecksAdsorbent(String name, String id) {
        var c = SwingLaw.aCase(name);
        var compounds = c.getAsJsonArray("compounds").asList().stream().map(e -> e.getAsString()).toList();
        var law = SwingLaw.solid(c);
        var record = SwingSolid.of(MaterialCatalog.bundled().adsorbents().adsorbents().get(id), compounds);
        assertArrayEquals(new double[]{law.bulkDensity, law.bedVoid, law.totalVoid, law.heatCapacity, law.pelletDiameter, law.pelletDensity, law.sites},
                new double[]{record.bulkDensity, record.bedVoid, record.totalVoid, record.heatCapacity, record.pelletDiameter, record.pelletDensity, record.sites});
        assertArrayEquals(law.heat, record.heat);
        assertArrayEquals(law.rate, record.rate);
        for (int i = 0; i < compounds.size(); i++) {
            // a gas that passes is an entry of zeros in the record (with the exponent 1) and has none in the fixture
            if (!law.held[i]) continue;
            for (int m = i; m < law.k.length; m += compounds.size()) assertEquals(law.k[m], record.k[m], compounds.get(i) + " constant " + m / compounds.size());
        }
        var feed = SwingLaw.feed(c);
        double high = SwingLaw.settings(c).high();
        double[] partial = feed.shares().clone();
        for (int i = 0; i < partial.length; i++) partial[i] *= high;
        for (int i = 0; i < partial.length; i++) assertEquals(law.loading(i, partial, feed.kelvin()), record.loading(i, partial, feed.kelvin()), compounds.get(i));
        assertArrayEquals(stepped(c, law), stepped(c, record));
    }

    /** The state of a bed full of feed at the high pressure after a step that takes feed and gives gas at the product end. */
    private static double[] stepped(com.google.gson.JsonObject c, SwingSolid solid) {
        var bed = new SwingBed(SwingLaw.d(c, "diameter"), SwingLaw.d(c, "height"), c.get("cells").getAsInt(), solid, SwingLaw.array(c, "heatCapacity"));
        var feed = SwingLaw.feed(c);
        bed.fill(feed.shares(), SwingLaw.settings(c).high(), feed.kelvin());
        var end = new SwingBed.End().begin(SwingBed.Mode.BOTH_FLOWS);
        end.a = feed.flow();
        end.b = -.5 * feed.flow();
        end.feedShares = feed.shares();
        end.feedKelvin = feed.kelvin();
        var out = new SwingBed.Sink(bed.compounds);
        double dt = bed.step(1, end, out, out);
        return java.util.stream.Stream.of(bed.g, bed.q, bed.kelvin, out.moles, new double[]{dt, bed.pressure(), out.heat, out.capacity}).flatMapToDouble(java.util.Arrays::stream).toArray();
    }

    @Test void aCompoundTheRecordDoesNotKnowIsRefused() {
        var sieve = MaterialCatalog.bundled().adsorbents().adsorbents().get("carbon_molecular_sieve");
        refused("Methane", () -> SwingSolid.of(sieve, List.of("Nitrogen", "Methane")));
    }

    private static void refused(String what, org.junit.jupiter.api.function.Executable make) {
        var e = assertThrows(IllegalArgumentException.class, make);
        assertTrue(e.getMessage().contains(what), e.getMessage());
    }

    @Test void badNumbersAreRefused() {
        Gas[] g = {gas(LANGMUIR)};
        refused("bulk density", () -> SwingSolid.of(0, .4, .5, 1000, .002, 850, g));
        refused("bed void", () -> SwingSolid.of(500, 1, .5, 1000, .002, 850, g));
        refused("pellet void", () -> SwingSolid.of(500, .4, 0, 1000, .002, 850, g));
        refused("heat capacity", () -> SwingSolid.of(500, .4, .5, -1, .002, 850, g));
        refused("pellet diameter", () -> SwingSolid.of(500, .4, .5, 1000, 0, 850, g));
        refused("pellet density", () -> SwingSolid.of(500, .4, .5, 1000, .002, Double.NaN, g));
        refused("no compound", () -> solid());
        refused("one or two rows", () -> solid(gas()));
        refused("one or two rows", () -> solid(gas(LANGMUIR, LANGMUIR, LANGMUIR)));
        refused("six constants", () -> solid(gas(new double[5])));
        refused("not finite", () -> solid(gas(new double[]{2, 0, Double.NaN, 0, 1, 0})));
        refused("heat of compound 0", () -> solid(new Gas(new double[][]{LANGMUIR}, -1, .1)));
        refused("rate of compound 0", () -> solid(new Gas(new double[][]{LANGMUIR}, 1, Double.POSITIVE_INFINITY)));
    }
}
