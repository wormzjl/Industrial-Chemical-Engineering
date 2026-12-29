package com.wormzjl.icheme.science.pollution;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The soil's water (batch 2026-12-04-steam-generation, WP12, plan section 3.13, numbers from the research script
 * {@code soil.py}): the natural column's pH, the pH of acid and caustic on it, and the references derived from the two pH
 * anchors by section 3.1a's law.
 */
class SoilWaterTest {
    @Test void theNaturalColumnReads832() {
        assertEquals(8.32, SoilWater.ph(0, 0, 0, 0), 0.005);
        assertEquals(1.0238e6, SoilWater.WATER_KG, 1e2, "5.68e7 mol of water");
    }

    @Test void acidAndCausticMoveThePhAsTheLawSays() {
        assertEquals(4.51, SoilWater.ph(2250, 0, 0, 0), 0.01, "2.25 kmol of acid");
        assertEquals(10.12, SoilWater.ph(0, 0, 1000, 0), 0.01, "1 kmol of NaOH");
        assertEquals(8.32, SoilWater.ph(3000, 0, 3000, 0), 0.005, "acid and NaOH at 3 kmol each neutralise");
        assertEquals(8.32, SoilWater.ph(3000, 3000, 0, 0), 0.005, "ammonium takes the acid");
        assertTrue(SoilWater.ph(3000, 0, 0, 1000) > SoilWater.ph(3000, 0, 0, 0), "hardness buffers as lime does");
    }

    @Test void theReferencesFollowFromTheAnchors() {
        assertEquals(7216, SoilWater.ACID_REFERENCE, 7216 * 0.005);
        assertEquals(353, SoilWater.CAUSTIC_REFERENCE, 353 * 0.005);
        assertEquals(256, SoilWater.AMMONIUM_REFERENCE, 0.5);
        assertEquals(10_238, SoilWater.TDS_REFERENCE_KG, 1);
        assertEquals(SoilWater.ACID_ANCHOR_PH, SoilWater.ph(SoilWater.ACID_REFERENCE * SoilWater.ANCHOR_INDEX, 0, 0, 0), 1e-6);
        assertEquals(SoilWater.CAUSTIC_ANCHOR_PH, SoilWater.ph(0, 0, SoilWater.CAUSTIC_REFERENCE * SoilWater.ANCHOR_INDEX, 0), 1e-6);
    }

    @Test void theListedTagsAndTheirIndex() {
        var acid = SoilWater.tag("acid_chloride");
        assertEquals(Channel.CORROSIVE, acid.channel());
        assertEquals(Channel.CORROSIVE, SoilWater.tag("caustic").channel());
        assertEquals(Channel.TOXIC, SoilWater.tag("ammonium").channel());
        for (var salt : List.of("hardness", "dissolved_salts", "salt", "hydrolysable_chloride")) assertEquals(Channel.TOXIC, SoilWater.tag(salt).channel(), salt);
        for (var out : List.of("sulfur", "nickel", "vanadium", "coke_fines", "acid", "water_account")) assertNull(SoilWater.tag(out), out);
        assertEquals(1, SoilWater.index(acid, SoilWater.ACID_REFERENCE * 0.035453, 0.035453), 1e-12, "the reference's moles: index 1");
        assertEquals(1, SoilWater.index(SoilWater.tag("dissolved_salts"), SoilWater.TDS_REFERENCE_KG, 0.05844), 1e-12);
        assertEquals(1, SoilWater.index(SoilWater.tag("salt"), SoilWater.TDS_REFERENCE_KG / SoilWater.SODIUM_CHLORIDE_PER_CHLORINE, 0.035453), 1e-12,
                "salt's chlorine counts as sodium chloride");
        assertEquals(0, SoilWater.index(acid, -1, 0.035453), "an account below 0 adds nothing");
        assertEquals("tag:salt", SoilWater.entry("salt"));
        assertTrue(SoilWater.isTag("tag:salt"));
        assertFalse(SoilWater.isTag("Water"));
    }

    /** Each ion counts by its charge and its strength in the records: what caustic took up holds it, an acid's water is acid, and a mercaptide leaves its caustic free. */
    @Test void theIonsOfOtherAcidsCountByTheirRecords() {
        assertEquals(10.12, ph("caustic", 1000), .01);
        for (String taken : List.of("bicarbonate", "bisulfide")) {
            assertEquals(8.32, ph("caustic", 1000, taken, 1000), .02, "caustic that has taken up its " + taken);
            assertEquals(8.32, ph("ammonium", 1000, taken, 1000), .02, "ammonium's salt");
        }
        assertEquals(ph("acid_chloride", 2250), ph("bisulfite", 2250), 0, "sulfur dioxide's water is as acid as hydrochloric acid's");
        assertEquals(ph("caustic", 1000), ph("caustic", 1000, "methyl_mercaptide", 1000), 0);
        assertEquals(Channel.CORROSIVE, SoilWater.tag("bisulfite").channel());
        assertEquals(1, SoilWater.index(SoilWater.tag("bisulfite"), SoilWater.ACID_REFERENCE * .032, .032), 1e-12);
        assertEquals(0, SoilWater.index(SoilWater.tag("bicarbonate"), 1000, .012), "it only takes the caustic's charge");
        assertNull(SoilWater.tag("methyl_mercaptide"));
    }
    private static double ph(Object... ions) {
        long column = MapColumns.column(1, 1);
        var held = new java.util.ArrayList<GroundField.Entry>();
        for (int i = 0; i < ions.length; i += 2) held.add(new GroundField.Entry(column, SoilWater.entry((String) ions[i]), ((Number) ions[i + 1]).doubleValue()));
        return SoilWater.ph(GroundField.of(new long[] {column}, new double[] {10}, held), column);
    }

    @Test void aColumnWithoutAPhEntryReadsNone() {
        long column = MapColumns.column(1, 1);
        var field = GroundField.of(new long[] {column}, new double[] {10}, List.of(new GroundField.Entry(column, "tag:salt", 100),
                new GroundField.Entry(column, "HydrogenSulfide", 3)));
        assertTrue(Double.isNaN(SoilWater.ph(field, column)), "salt is neutral; no pH entry");
        var acid = GroundField.of(new long[] {column}, new double[] {10}, List.of(new GroundField.Entry(column, "tag:acid_chloride", 2250)));
        assertEquals(4.51, SoilWater.ph(acid, column), 0.01);
    }
}
