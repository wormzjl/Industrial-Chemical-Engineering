package com.wormzjl.icheme.science.catalyst;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The coke law's behaviour (batch 2026-12-25-catalyst-life): hydrogen keeps the catalyst clear of coke and slows its hardening,
 * an oil's coke follows its precursors, a catalyst with no sites carries the whole layer, and only a burn gives hardened sites back.
 * Its numbers are the law check's ({@link CatalystLawFixtureTest}).
 */
class CokeLawTest {
    private static final CatalystCatalog CATALOG = MaterialCatalog.bundled().catalysts();
    private static final Pellet PELLET = Pellet.of(CATALOG.designs().get("nickel_molybdenum_1994").design(), CATALOG);
    /** A diesel, a vacuum gas oil and an atmospheric residue: asphaltenes and resins, kg/kg. */
    private static final double[] DIESEL = {0, 0}, GAS_OIL = {0, .041}, RESIDUE = {.08, .2};

    private static CokeLaw.Level at(double[] oil, double megapascal, double celsius) {
        return CokeLaw.level(200e3, 1, oil[0], oil[1], megapascal / 12, celsius + 273.15);
    }

    @Test void hydrogenSuppressesCokeAndItsHardening() {
        for (var oil : List.of(DIESEL, GAS_OIL, RESIDUE)) {
            var before = at(oil, 0, 380);
            assertTrue(Double.isFinite(before.level()) && Double.isFinite(before.hardening()), "bounded with no hydrogen");
            for (double pressure : new double[]{2, 5, 8, 12, 16, 20}) {
                var now = at(oil, pressure, 380);
                assertTrue(now.level() < before.level(), "less coke at " + pressure + " MPa: " + now.level());
                assertTrue(now.hardening() < before.hardening(), "slower hardening at " + pressure + " MPa: " + now.hardening());
                before = now;
            }
            assertTrue(at(oil, 16, 380).level() < .4 * at(oil, 2, 380).level(), "at 16 MPa two fifths of the coke at 2");
        }
    }

    @Test void aLighterOilLaysLessCokeAndLosesLessActivity() {
        double diesel = left(at(DIESEL, 6.4, 355)), gasOil = left(at(GAS_OIL, 12, 385)), residue = left(at(RESIDUE, 13.5, 400));
        assertTrue(at(DIESEL, 8, 380).level() < at(GAS_OIL, 8, 380).level() && at(GAS_OIL, 8, 380).level() < at(RESIDUE, 8, 380).level(), "by its precursors");
        assertEquals(.88, diesel, .03, "a diesel's line-out (READ: 4.4 wt% of carbon after 12 days)");
        assertEquals(.72, gasOil, .05, "a vacuum gas oil's line-out");
        assertTrue(residue > .6 && residue < .8, "a residue's line-out (READ: 0.6 to 0.8 within 100 h): " + residue);
    }

    private static double left(CokeLaw.Level level) {
        return 1 - Activity.COVER * Math.min(Activity.COVER_CAP, level.level() / CokeLaw.covered(200e3));
    }

    @Test void aCatalystWithNoSitesCarriesTheWholeLayer() {
        var bare = CokeLaw.level(200e3, 0, .08, .2, 1, 653.15);
        assertEquals(bare.level(), CokeLaw.level(200e3, 0, .08, .2, 2, 653.15).level(), "hydrogen finds no site to split on");
        assertTrue(bare.level() > 1.8 * CokeLaw.level(200e3, 1, .08, .2, 1, 653.15).level(), "about twice its catalyst's (READ: 1.8 to 2.5)");
    }

    @Test void hydrogenTakesHeldCokeBackAndNeverHardenedSites() {
        double low = at(RESIDUE, 6, 390).level(), high = at(RESIDUE, 14, 390).level();
        assertEquals(high, CokeLaw.step(low, high, 1e5, PELLET.poreVolume()), 1e-12, "the held coke follows the hydrogen down");
        double hardened = CokeLaw.harden(0, at(RESIDUE, 6, 390).hardening(), 2000);
        assertTrue(hardened > .05, "two thousand hours harden some: " + hardened);
        assertTrue(CokeLaw.harden(hardened, at(RESIDUE, 14, 390).hardening(), 1000) > hardened, "more hydrogen slows it and gives nothing back");
        assertEquals(hardened, CokeLaw.harden(hardened, 0, 1000), "no oil: nothing hardens");
        var worn = new CatalystState(low, 0, 0, 0, 0, 0, 1, 2000, 0, hardened);
        var burnt = Regeneration.burn(PELLET, worn, Regeneration.SHOP_KELVIN, Regeneration.SHOP_HOURS).state();
        assertEquals(1, Activity.of(PELLET, new CatalystState(burnt.coke(), 0, 0, 0, 0, 0, 1, 2000, 0, burnt.hardened())).cokeActivity(), "a burn gives them back");
    }

    /** A steady diesel unit's catalyst lasts years, not weeks: its sites after one and three years at 5.6 MPa and 365 °C. */
    @Test void aDieselCatalystLastsYears() {
        var level = at(DIESEL, 5.57, 365);
        double year = CokeLaw.harden(0, level.hardening(), 8760), three = CokeLaw.harden(0, level.hardening(), 3 * 8760);
        assertTrue(year > .15 && year < .35, "a year: " + year);
        assertTrue(three > .4 && three < .7, "three years: " + three);
    }
}
