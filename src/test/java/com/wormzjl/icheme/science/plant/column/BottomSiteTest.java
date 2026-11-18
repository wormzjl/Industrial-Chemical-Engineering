package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.solute.TagModel;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A column's bottom as a reaction site (batch 2026-11-16-solute-reaction-system, WP7d; plan 7.2, 8.2, 8.5): one kg of the
 * medium crude's residue (on {@code crude_pc12}: resins 0.249, asphaltenes 0.198 kg/kg, hydrolysable chloride 15.17 mg of Cl)
 * in the sump at the bottoms' temperature for the sump's residence time, by the catalog's bottom records.
 */
class BottomSiteTest {
    private static final com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final TagModel AXIS = MODEL.tagModel();
    private static final List<Reaction> RECORDS = MaterialCatalog.bundled().reactions().stream().filter(r -> r.sites().contains(Reaction.Site.COLUMN_BOTTOM)).toList();
    private static final int M = MODEL.componentCount(), WATER = M - 1, PC12 = MODEL.components().indexOf("crude_pc12"), PC01 = MODEL.components().indexOf("crude_pc01");

    private static int tag(String id) {
        for (int t = 0; t < AXIS.tagCount(); t++) if (AXIS.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    private static int record(String id) {
        for (int r = 0; r < RECORDS.size(); r++) if (RECORDS.get(r).id().equals(id)) return r;
        throw new AssertionError(id);
    }
    private static final int RESINS = tag("resins"), ASPH = tag("asphaltenes"), CORES = tag("asphaltene_cores"), FINES = tag("coke_fines"),
            HCL = tag("hydrolysable_chloride"), ACID = tag("acid_chloride"), CAUSTIC = tag("caustic"), SALT = tag("salt");

    /** The residue's tags, kg per kg of residue on pc12; {@code withWater}: the cycle also took water (to the top). */
    private record Case(double[][] pooled, double[] pooledMoles, double[] bottoms) {}
    private static Case residue(boolean withWater) {
        var pooled = new double[AXIS.tagCount()][M];
        pooled[RESINS][PC12] = .249; pooled[ASPH][PC12] = .198; pooled[HCL][PC12] = 15.17e-6;
        var moles = new double[M]; moles[PC12] = 1 / MODEL.molecularWeight(PC12);
        if (withWater) moles[WATER] = 2;
        moles[PC01] = .5;
        var bottoms = new double[M]; bottoms[PC12] = moles[PC12];
        return new Case(pooled, moles, bottoms);
    }
    private static double sum(double[] row) { double s = 0; for (double v : row) s += v; return s; }

    @Test
    void atThePresetsBottomTheChlorideHydrolysesTheCoresFormAndNothingCokes() {
        var c = residue(true);
        var r = BottomSite.apply(AXIS, RECORDS, c.pooled(), c.pooledMoles(), c.bottoms(), 620, 810);
        double xa = r.share()[record("asphaltene_reaction")], xr = r.share()[record("resin_reaction")], xh = r.share()[record("chloride_hydrolysis")];
        double cores = sum(r.pooled()[CORES]);
        System.out.printf(Locale.ROOT, "WP7D_620 asphaltenes %.6f, resins %.6f, hydrolysis %.10f; cores %.6e kg/kg; fines %.3e, deposit %.3e, heat %.3e J%n", xa, xr, xh, cores, sum(r.pooled()[FINES]), r.depositKg(), r.heat());
        assertEquals(.01397, xa, 5e-6, "asphaltenes to cores");
        assertEquals(.00701, xr, 5e-6, "resins to cores");
        assertEquals(1, xh, 1e-12, "the hydrolysis is complete");
        assertEquals(3.24e-3, cores, 5e-6, "cores per kg of residue");
        assertEquals(0, sum(r.pooled()[FINES]), 0); assertEquals(0, r.depositKg(), 0); assertEquals(0, r.heat(), 0);
        assertEquals(15.17e-6, r.pooled()[ACID][WATER], 1e-17, "the acid on the water the cycle took");
        assertEquals(0, sum(r.pooled()[HCL]), 1e-19, "no hydrolysable chloride left");
        closes(c, r);
        // Without water the acid lands on the lightest cut the cycle took.
        var dry = residue(false);
        var d = BottomSite.apply(AXIS, RECORDS, dry.pooled(), dry.pooledMoles(), dry.bottoms(), 620, 810);
        assertEquals(15.17e-6, d.pooled()[ACID][PC01], 1e-17, "on the lightest cut");
    }

    @Test
    void aSmallColumnTurnedDownCokesSixtyPercentFinesAndFortyPercentDeposit() {
        var c = residue(true);
        var r = BottomSite.apply(AXIS, RECORDS, c.pooled(), c.pooledMoles(), c.bottoms(), 700, 3600);
        double xa = r.share()[record("asphaltene_reaction")], xr = r.share()[record("resin_reaction")];
        double excess = r.converted()[record("core_coking")], fines = sum(r.pooled()[FINES]), deposit = r.depositKg();
        double formed = .825 * r.converted()[record("asphaltene_reaction")] + .55 * r.converted()[record("resin_reaction")];
        System.out.printf(Locale.ROOT, "WP7D_700 asphaltenes %.6f, resins %.6f; cores formed %.6f against the limit %.6f; excess %.6f, fines %.6f, deposit %.6f, back to the oil %.6f kg/kg; heat %.6e J%n",
                xa, xr, formed, 1.3 * sum(r.pooled()[RESINS]), excess, fines, deposit, .3 * excess, r.heat());
        assertEquals(.9986, xa, 5e-5); assertEquals(.9627, xr, 1e-4);
        assertEquals(.2950, formed, 5e-5, "cores formed");
        assertEquals(.0121, 1.3 * sum(r.pooled()[RESINS]), 5e-5, "the limit");
        assertEquals(.2829, excess, 5e-5); assertEquals(.1188, fines, 5e-5); assertEquals(.0792, deposit, 5e-5);
        assertEquals(.6 * .7 * excess, fines, 1e-15 * fines, "60 % of the coke in the oil");
        assertEquals(.4 * .7 * excess, deposit, 1e-15 * deposit, "40 % on the trays");
        assertEquals(RECORDS.get(record("core_coking")).enthalpyJoulePerKg() * .7 * excess, r.heat(), 1e-9 * r.heat(), "the record's heat per kg of coke, the deposit counted");
        assertEquals(formed - excess, sum(r.pooled()[CORES]), 1e-15, "the cores left");
        closes(c, r);
    }

    @Test
    void belowTheWindowsNothingOrOnlyTheHydrolysisActsAndWithoutASiteThePooledTagsReturnBitForBit() {
        var c = residue(true);
        var cold = BottomSite.apply(AXIS, RECORDS, c.pooled(), c.pooledMoles(), c.bottoms(), 390, 810);
        for (int t = 0; t < AXIS.tagCount(); t++) assertArrayEquals(c.pooled()[t], cold.pooled()[t], "below 393 K: nothing acts");
        var warm = BottomSite.apply(AXIS, RECORDS, c.pooled(), c.pooledMoles(), c.bottoms(), 500, 810);
        assertTrue(warm.share()[record("chloride_hydrolysis")] > 0, "the hydrolysis acts at 500 K");
        assertEquals(0, sum(warm.pooled()[CORES]), 0, "no cores below 613 K");
        assertArrayEquals(c.pooled()[ASPH], warm.pooled()[ASPH]); assertArrayEquals(c.pooled()[RESINS], warm.pooled()[RESINS]);
        double tau = SplitTable.Sump.NONE.residence(10, 5);
        assertEquals(0, tau, "no sump: no residence");
        var none = BottomSite.apply(AXIS, RECORDS, c.pooled(), c.pooledMoles(), c.bottoms(), 700, tau);
        for (int t = 0; t < AXIS.tagCount(); t++) assertArrayEquals(c.pooled()[t], none.pooled()[t]);
        var noBottoms = BottomSite.apply(AXIS, RECORDS, c.pooled(), c.pooledMoles(), new double[M], 700, 3600);
        for (int t = 0; t < AXIS.tagCount(); t++) assertArrayEquals(c.pooled()[t], noBottoms.pooled()[t], "no bottoms: no oil in the sump");
        closes(c, warm);
    }

    /**
     * WP7e: the at-once records settle on the sump's starting amounts before the first-order ones act. Caustic at 1.1282 kg per
     * kg of Cl takes all the hydrolysable chloride as salt before any of it hydrolyses: no acid is made. Half that caustic
     * takes half; the other half hydrolyses to acid.
     */
    @Test
    void causticInTheFeedTakesTheChlorideBeforeItHydrolyses() {
        double ratio = RECORDS.get(record("caustic_on_oil")).uses().get(1).ratio(), cl = 15.17e-6;
        assertEquals(1.1282, ratio, 5e-5);
        for (double part : new double[]{1, .5}) {
            var c = residue(true);
            c.pooled()[CAUSTIC][PC12] = part * ratio * cl;
            var r = BottomSite.apply(AXIS, RECORDS, c.pooled(), c.pooledMoles(), c.bottoms(), 620, 810);
            double salt = sum(r.pooled()[SALT]), acid = sum(r.pooled()[ACID]);
            System.out.printf(Locale.ROOT, "WP7E_CAUSTIC %.2f: salt %.6e, acid %.6e kg, caustic left %.3e, caustic_on_oil share %.6f, hydrolysis share %.6f%n",
                    part, salt, acid, sum(r.pooled()[CAUSTIC]), r.share()[record("caustic_on_oil")], r.share()[record("chloride_hydrolysis")]);
            assertEquals(part * cl, salt, 1e-12 * cl, "the salt's chlorine");
            assertEquals((1 - part) * cl, acid, 1e-12 * cl, "the acid made from what caustic left");
            assertEquals(0, sum(r.pooled()[CAUSTIC]), 1e-12 * cl, "the caustic used whole");
            assertEquals(0, sum(r.pooled()[HCL]), 1e-19, "no hydrolysable chloride left");
            assertEquals(part, r.share()[record("caustic_on_oil")], 1e-12);
            assertEquals(part * cl, r.converted()[record("caustic_on_oil")], 1e-12 * cl);
            assertEquals((1 - part) * cl, r.converted()[record("chloride_hydrolysis")], 1e-12 * cl);
            for (int t = 0; t < AXIS.tagCount(); t++) assertEquals(sum(c.pooled()[t]) - sum(r.pooled()[t]), r.consumed()[t], 0, AXIS.tags().get(t).id());
        }
    }

    /** Each tag's net consumption is the difference of the pooled sums to the bit; the made tags are ratio times used. */
    private static void closes(Case c, BottomSite.Result r) {
        for (int t = 0; t < AXIS.tagCount(); t++) assertEquals(sum(c.pooled()[t]) - sum(r.pooled()[t]), r.consumed()[t], 0, AXIS.tags().get(t).id());
        int a = record("asphaltene_reaction"), s = record("resin_reaction"), k = record("core_coking"), h = record("chloride_hydrolysis");
        double cores = .825 * r.converted()[a] + .55 * r.converted()[s] - r.converted()[k];
        assertEquals(cores, sum(r.pooled()[CORES]), 1e-15 * Math.max(cores, 1e-300) + 1e-20, "cores made less used");
        assertEquals(r.converted()[h], sum(r.pooled()[ACID]), 1e-15 * r.converted()[h] + 1e-22, "acid chloride = hydrolysed");
        assertEquals(r.converted()[a], c.pooled()[ASPH][PC12] - sum(r.pooled()[ASPH]), 1e-15 * c.pooled()[ASPH][PC12], "asphaltenes used (to the starting amount's rounding)");
    }
}
