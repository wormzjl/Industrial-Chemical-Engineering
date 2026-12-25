package com.wormzjl.icheme.science.reaction;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.wormzjl.icheme.science.material.MaterialCatalog;

/** The amines' thermal loss (batch 2026-12-25-amine-absorption, L1): the bundled records against the source note's weekly losses. */
class DegradationTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final double HOUR = 3600, WEEK = 168 * HOUR;

    private static Reaction.Degradation law(String amine) {
        return (Reaction.Degradation) CATALOG.reaction(amine + "_degradation").orElseThrow().law();
    }

    @Test
    void theRecordsNameTheirAmineAndTheTag() {
        var records = CATALOG.reactions().stream().filter(r -> r.law() instanceof Reaction.Degradation).toList();
        assertEquals(List.of("diethanolamine_degradation", "methyldiethanolamine_degradation", "monoethanolamine_degradation"), records.stream().map(Reaction::id).toList());
        for (var r : records) {
            assertEquals(r.id() + "-r1", r.revision());
            assertTrue(r.source().startsWith("Batch 2026-12-25-amine-absorption"), r.id());
            assertEquals(Set.of(Reaction.Site.COLUMN_BOTTOM), r.sites());
            assertTrue(r.uses().isEmpty());
            assertEquals(List.of(new Reaction.Make("degraded_amine", 1, Reaction.Placement.SAME)), r.makes());
        }
        assertEquals(1, law("monoethanolamine").concentrationOrder());
        assertEquals(.5, law("diethanolamine").loadingCap());
        assertEquals(Double.POSITIVE_INFINITY, law("methyldiethanolamine").loadingCap());
    }

    /** Plan D9's numbers: 30 wt% is 4.95 mol/L, 20 wt% 3.3. */
    @Test
    void theWeeklyLosses() {
        var mea = law("monoethanolamine");
        assertEquals(.022, mea.lost(393.15, .4, 4.95, WEEK), .0005);
        assertEquals(.10, mea.lost(408.15, .4, 4.95, WEEK), .005);
        assertEquals(.0043, mea.lost(393.15, .12, 3.3, WEEK), .0001);
        assertEquals(.022, mea.lost(408.15, .12, 3.3, WEEK), .0007);
        var mdea = law("methyldiethanolamine");
        assertEquals(.0009, mdea.lost(393.15, .01, 4.3, WEEK), .00002);
        assertEquals(.003, mdea.lost(408.15, .01, 4.3, WEEK), .0001);
        assertEquals(mdea.lost(393.15, .01, 4.3, WEEK), mdea.lost(393.15, .01, 1, WEEK), 0, "first order in the amine");
        var dea = law("diethanolamine");
        assertEquals(-Math.expm1(-.0055 * 168), dea.lost(393.15, .5, 3, WEEK), 1e-12);
        assertEquals(dea.lost(393.15, .5, 3, WEEK), dea.lost(393.15, .8, 3, WEEK), 0, "no rise past the cap");
        assertEquals(-Math.expm1(-.0011 * 168), dea.lost(393.15, .1, 3, WEEK), 1e-12);
    }

    /** Plan D9's laws at 120 °C and a loading of 0.2, the share lost per real hour. */
    @Test
    void theHourlyLossAtTheReboiler() {
        assertEquals(2 * 1.05e16 * Math.exp(-17312 / 393.15) / 24 * 4.95 * .2, law("monoethanolamine").lost(393.15, .2, 4.95, HOUR), 1e-8, "6.5e-5 of 30 wt%");
        assertEquals(5.5e-3 * .2 / .5, law("diethanolamine").lost(393.15, .2, 3, HOUR), 3e-6);
        assertEquals(4e10 * Math.exp(-12555 / 393.15) * .2, law("methyldiethanolamine").lost(393.15, .2, 4.3, HOUR), 1e-8);
    }

    /** The law answers how long it acts: sump and kettles on the wear's clock; every other law of a column's bottom the sump alone. */
    @Test
    void theLawAnswersItsHoldUp() {
        var hold = new Reaction.Hold(100, 300, 17.52);
        for (var r : CATALOG.reactions()) if (r.sites().contains(Reaction.Site.COLUMN_BOTTOM))
            assertEquals(r.law() instanceof Reaction.Degradation ? 400 * 17.52 : 100, r.law().seconds(hold), 1e-9, r.id());
    }

    @Test
    void withoutCarbonDioxideNothingIsLostAndNeverMoreThanAll() {
        for (var amine : List.of("monoethanolamine", "diethanolamine", "methyldiethanolamine")) {
            assertEquals(0, law(amine).lost(420, 0, 4, 1e6 * HOUR), 0);
            assertEquals(1, law(amine).lost(420, .5, 5, 1e9 * HOUR), 1e-12);
        }
    }

    @Test
    void anImpossibleLawIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new Reaction.Degradation("", 1, 393.15, 1e4, .5, 1));
        assertThrows(IllegalArgumentException.class, () -> new Reaction.Degradation("Monoethanolamine", 0, 393.15, 1e4, .5, 1));
        assertThrows(IllegalArgumentException.class, () -> new Reaction.Degradation("Monoethanolamine", 1, 393.15, 1e4, .5, 2));
    }
}
