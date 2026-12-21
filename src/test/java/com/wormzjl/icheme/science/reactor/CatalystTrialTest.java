package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.Locale;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The catalyst shop's test (batch 2026-12-12-catalyst-item-shop, C1.6): the three standard feeds are made of the catalog's
 * cuts by boiling range (the diesel of cuts 5 to 7, no metals; the residue of cuts 7 to 12, its metals and asphaltenes), and
 * the reference catalyst tested on each, the bed held at the feed's temperature, gives shares removed in 0 to 1, the residue's
 * metals harder to take than its sulfur, a life in which the residue's removal falls, and no diesel spent.
 * A design out of its ranges is refused with its field's name, before any solve.
 */
class CatalystTrialTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String PACKAGE = "icheme:refinery";

    private static CatalystDesign reference() {
        return CATALOG.catalysts().designs().get("nickel_molybdenum_1994").design();
    }

    @Test
    void theFeedsAreMadeOfTheirBoilingRanges() {
        MaterialRuntime.with(CATALOG, PACKAGE, () -> {
            var bed = CatalystTrial.bed(CATALOG, PACKAGE);
            var axis = bed.axis();
            for (var feed : CatalystTrial.Feed.values()) {
                double[] w = CatalystTrial.shares(feed, axis, CATALOG);
                double total = 0;
                var line = new StringBuilder(feed.key);
                for (int i = 0; i < w.length; i++) {
                    total += w[i];
                    if (w[i] > 0) line.append(String.format(Locale.ROOT, " %s=%.3f", axis.components().get(i), w[i]));
                    if (!axis.cut()[i]) assertEquals(0, w[i], feed.key + ": only cuts");
                }
                assertEquals(1, total, 1e-12, feed.key);
                var oil = CatalystTrial.oil(feed, bed, 1);
                int sulfur = axis.tag("sulfur"), nickel = axis.tag("nickel"), vanadium = axis.tag("vanadium"), nitrogen = axis.tag("nitrogen");
                line.append(String.format(Locale.ROOT, " | density %.1f kg/m3, S %.3f wt%%, N %.0f mg/kg, Ni+V %.1f mg/kg",
                        CatalystTrial.standardDensity(feed, bed), 100 * oil.tag(sulfur), 1e6 * oil.tag(nitrogen),
                        1e6 * ((nickel < 0 ? 0 : oil.tag(nickel)) + (vanadium < 0 ? 0 : oil.tag(vanadium)))));
                System.out.println(line);
                if (feed == CatalystTrial.Feed.DIESEL) assertEquals(0, (nickel < 0 ? 0 : oil.tag(nickel)) + (vanadium < 0 ? 0 : oil.tag(vanadium)), 1e-15, "a diesel carries no metals");
                if (feed == CatalystTrial.Feed.ATMOSPHERIC_RESIDUE) assertTrue(oil.tag(vanadium) > 0, "a residue carries vanadium");
            }
            return null;
        });
    }

    @Test
    void theReferenceCatalystIsTestedOnTheThreeFeeds() {
        MaterialRuntime.with(CATALOG, PACKAGE, () -> {
            var bed = CatalystTrial.bed(CATALOG, PACKAGE);
            CatalystTrial.Tested diesel = null, residue = null;
            for (var feed : CatalystTrial.Feed.values()) {
                var outcome = CatalystTrial.test(reference(), feed, bed, () -> {});
                System.out.printf(Locale.ROOT, "%s: %s%n", feed.key, outcome);
                var tested = assertInstanceOf(CatalystTrial.Tested.class, outcome, feed.key);
                for (double share : new double[]{tested.sulfur(), tested.nitrogen()}) assertTrue(share >= 0 && share <= 1, feed.key + ": " + share);
                assertTrue(tested.effectiveness() > 0 && tested.effectiveness() <= 1, feed.key);
                if (feed == CatalystTrial.Feed.DIESEL) diesel = tested;
                if (feed == CatalystTrial.Feed.ATMOSPHERIC_RESIDUE) residue = tested;
            }
            assertTrue(Double.isNaN(diesel.metals()), "a diesel has no metals to remove");
            assertTrue(residue.metals() > 0, "the residue's metals are taken");
            assertTrue(residue.metals() < residue.sulfur(), "a residue's metals go harder than its sulfur");
            assertTrue(residue.sulfurAfter() < residue.sulfur(), "the residue's metals and coke cost removal over 2000 h");
            assertTrue(Double.isNaN(diesel.pluggedHours()), "a diesel plugs no pore mouth");
            // The residue's deposit narrows the mouths to the free carriers over the ratio (SPENT_RULE_REVIEW.md: 11 000 h at 500 h steps).
            assertTrue(residue.pluggedHours() > 5000 && residue.pluggedHours() < CatalystTrial.SPAN_HOURS, "the residue plugs at " + residue.pluggedHours());
            return null;
        });
    }

    @Test
    void aDesignOutOfItsRangesIsRefusedBeforeAnySolve() {
        var d = reference();
        var wide = new CatalystDesign(d.name(), d.form(), 9e-3, d.lengthRatio(), d.support(), d.poreVolume(), d.poreDiameterMetres(), d.macroporeShare(),
                d.loadings(), d.additives(), d.preparation(), d.zeolite(), d.delivery(), d.texture());
        MaterialRuntime.with(CATALOG, PACKAGE, () -> {
            var bed = CatalystTrial.bed(CATALOG, PACKAGE);
            var outcome = CatalystTrial.test(wide, CatalystTrial.Feed.DIESEL, bed, () -> fail("no solve for a refused design"));
            assertTrue(assertInstanceOf(CatalystTrial.Refused.class, outcome).reason().contains("size"), outcome.toString());
            return null;
        });
    }
}
