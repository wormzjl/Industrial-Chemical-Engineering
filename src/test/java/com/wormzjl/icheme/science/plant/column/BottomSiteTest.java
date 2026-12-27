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
        assertEquals(0, sum(r.pooled()[FINES]), 0); assertEquals(0, r.depositKg(), 0);
        // T3 stage 3: the residue cracks at 620 K (moved pin: the heat was 0, the cores carry none); the heat is the cracking's.
        assertEquals(crackHeat(c, r, 620, 810), r.heat(), 1e-12 * r.heat(), "the cracking's heat alone");
        assertEquals(4404.85, r.heat(), .01, "the heat, J per kg of residue (moved pin, was 0)");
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
        // T3 stage 3: the coke's heat is 0 since T2; the heat is the cracking's (moved pin, was the coke's alone).
        assertEquals(RECORDS.get(record("core_coking")).enthalpyJoulePerKg() * .7 * excess + crackHeat(c, r, 700, 3600), r.heat(), 1e-9 * r.heat(), "the coke's heat and the cracking's");
        assertEquals(2.964374e5, r.heat(), 1, "the heat, J per kg of residue (moved pin)");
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

    // ---------------- T3 stage 3: the cracking ----------------

    private static final int CRACK = record("thermal_cracking");
    private static final com.wormzjl.icheme.science.solute.CrackingPlan PLAN = AXIS.cracking();

    /**
     * The cracking's heat on {@code c}'s bottoms (1 kg on pc12) after the other records: {@code X(T, tau)} of the reacting
     * mass (the kg less the spent tags the other records leave in the oil) at the plan's heat per kg.
     */
    private static double crackHeat(Case c, BottomSite.Result r, double kelvin, double tau) {
        var without = RECORDS.stream().filter(x -> !(x.law() instanceof Reaction.Cracking)).toList();
        var w = BottomSite.apply(AXIS, without, c.pooled(), c.pooledMoles(), c.bottoms(), kelvin, tau);
        double reacting = 1;
        for (int t : PLAN.spent()) reacting -= w.pooled()[t][PC12];
        // The asphaltenes' and resins' records leave their part that is no core as cracked: already cracked, not reacting.
        reacting -= w.pooled()[PLAN.cracked()][PC12];
        assertEquals(w.pooled()[PLAN.cracked()][PC12], r.pooled()[PLAN.cracked()][PC12], 0, "the records' cracked stays for a vessel downstream");
        System.out.printf(Locale.ROOT, "T3_REACTING %.1f K: %.9f kg (cracked by the records %.6e kg); cracked %.9e kg%n", kelvin, reacting, w.pooled()[PLAN.cracked()][PC12], r.converted()[CRACK]);
        double x = Reaction.passage(PLAN.rate(PC12, kelvin), tau);
        assertEquals(x, r.share()[CRACK], 1e-15, "the cracking's share");
        return x * reacting * PLAN.heatPerKg(PC12);
    }

    /** One kg of the medium crude's residue: pc10-12 by the assay's mass shares (assays/medium_crude.json), their default contents. */
    private static Case assayResidue() {
        String[] ids = {"crude_pc10", "crude_pc11", "crude_pc12"};
        double[] x = {0.0892052942723466, 0.060017683174603605, 0.05300905201189427};
        double s = 0; for (double v : x) s += v;
        var moles = new double[M];
        for (int i = 0; i < 3; i++) { int c = MODEL.components().indexOf(ids[i]); moles[c] = x[i] / s / MODEL.molecularWeight(c); }
        var held = AXIS.defaults(moles);
        var pooled = new double[AXIS.tagCount()][M];
        for (int t = 0; t < AXIS.tagCount(); t++) for (int c = 0; c < M; c++) pooled[t][c] = held.get(t, c);
        return new Case(pooled, moles, moles.clone());
    }
    private static double massChange(double[] moles) { double s = 0; for (int c = 0; c < M; c++) s += moles[c] * MODEL.molecularWeight(c); return s; }

    /**
     * T3 stage 3 (the brief's numbers, tools/cracking-law/plug.mjs to full digits): the residue at 633.15 K for 300 s, by the cracking
     * record alone, cracks 0.334287 % of the bottoms and takes 1.471266 kJ/kg; the products by the plan's yields keep the
     * mass to the bit's rounding.
     */
    @Test
    void theResidueCracksAThirdOfAPercentAt633KIn300s() {
        var c = assayResidue();
        var r = BottomSite.apply(AXIS, List.of(RECORDS.get(CRACK)), c.pooled(), c.pooledMoles(), c.bottoms(), 633.15, 300);
        double cracked = r.converted()[0], gas = 0, h2s = 0;
        for (var g : PLAN.table().law().gas()) { int i = MODEL.components().indexOf(g.compound()); gas += r.moles()[i] * MODEL.molecularWeight(i); }
        int hs = MODEL.components().indexOf(com.wormzjl.icheme.science.solute.CrackingPlan.HYDROGEN_SULFIDE);
        if (hs >= 0) h2s = r.moles()[hs] * MODEL.molecularWeight(hs);
        System.out.printf(Locale.ROOT, "T3_BOTTOM633 cracked %.6f %% of the bottoms (share %.6f %% of the reacting mass), gas %.4f %%, hydrogen sulfide %.3e kg/kg, heat %.6f kJ/kg, mass change %.3e kg%n",
                100 * cracked, 100 * r.share()[0], 100 * gas, h2s, r.heat() / 1000, massChange(r.moles()));
        assertEquals(.00334287, cracked, .005 * .00334287, "cracked, of the bottoms");
        assertEquals(1471.266, r.heat(), .01 * 1471.266, "the heat, J/kg");
        assertTrue(gas > 0, "gas made");
        assertEquals(0, massChange(r.moles()), 1e-12, "the moles' mass closes");
        for (int t = 0; t < AXIS.tagCount(); t++) assertEquals(sum(c.pooled()[t]) - sum(r.pooled()[t]), r.consumed()[t], 0, AXIS.tags().get(t).id());
        assertEquals(0, sum(r.pooled()[PLAN.cracked()]), 0, "every cut ready: nothing left as cracked");
    }

    /** The medium crude preset's bottoms (574.73 K) lie below the 613 K window: the full records give what they give without the cracking, to the bit. */
    @Test
    void thePresetsBottomsAt574KCrackNothing() {
        var c = residue(true);
        var without = RECORDS.stream().filter(x -> !(x.law() instanceof Reaction.Cracking)).toList();
        var r = BottomSite.apply(AXIS, RECORDS, c.pooled(), c.pooledMoles(), c.bottoms(), 574.73, 453);
        var w = BottomSite.apply(AXIS, without, c.pooled(), c.pooledMoles(), c.bottoms(), 574.73, 453);
        for (int t = 0; t < AXIS.tagCount(); t++) assertArrayEquals(w.pooled()[t], r.pooled()[t], AXIS.tags().get(t).id());
        assertArrayEquals(w.consumed(), r.consumed());
        assertEquals(w.heat(), r.heat(), 0);
        assertArrayEquals(new double[M], r.moles());
        assertEquals(0, r.share()[CRACK], 0);
    }

    /** A list that lacks a cut's products keeps that cut's cracked mass as {@code cracked} on it: no mole change, no heat. */
    @Test
    void aListWithoutTheProductsKeepsTheMassAsCracked() {
        var lean = com.wormzjl.icheme.science.solute.CrackingPlan.of(PLAN.table(), List.of("crude_pc12"), AXIS.tags());
        assertFalse(lean.ready(0), "pc12 alone lists none of its products");
        var moles = new double[]{1 / MODEL.molecularWeight(PC12)};
        var amounts = new double[AXIS.tagCount()][1];
        var out = com.wormzjl.icheme.science.reaction.SiteReaction.crack(lean, AXIS, moles, amounts, new double[]{MODEL.molecularWeight(PC12)}, 633.15, 300);
        double x = Reaction.passage(lean.rate(0, 633.15), 300);
        assertEquals(x, out.delta()[lean.cracked()][0], 1e-15, "the cracked mass stays as cracked on pc12");
        assertEquals(0, out.moles()[0], 0); assertEquals(0, out.heat(), 0);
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

    /** Batch 2026-12-25-amine-absorption, L1: an amine solvent loses its own amine alone, for the hold-up its law answers, kg for kg into the tag on the water. */
    @Test
    void anAmineSolventLosesItsFreeAmine() {
        int amine = MODEL.components().indexOf("Monoethanolamine"), tag = tag("degraded_amine"), r = record("monoethanolamine_degradation");
        var pooled = new double[AXIS.tagCount()][M];
        pooled[tag][WATER] = .01;
        var moles = new double[M];
        moles[amine] = 4; moles[WATER] = 38;
        var solvent = new BottomSite.Solvent("Monoethanolamine", amine, 5, .2, 4.95);
        var law = (Reaction.Degradation) RECORDS.get(r).law();
        var hold = new Reaction.Hold(600, 1200, 17.52);
        var out = BottomSite.apply(AXIS, RECORDS, pooled, moles, moles, 393.15, hold, List.of(solvent));
        double share = law.lost(393.15, .2, 4.95, 1800 * 17.52);
        assertEquals(share, out.share()[r], 1e-15);
        for (int k = 0; k < RECORDS.size(); k++) if (k != r) assertEquals(0, out.share()[k], 0, RECORDS.get(k).id());
        assertEquals(-5 * share, out.moles()[amine], 1e-15);
        assertEquals(.01 + 5 * share * MODEL.molecularWeight(amine), out.pooled()[tag][WATER], 1e-15);
        assertEquals(-5 * share * MODEL.molecularWeight(amine), out.consumed()[tag], 1e-15);
        assertEquals(0, out.heat(), 0);
        // Never more than the free amine; none in a bottom that is no solvent.
        var all = BottomSite.apply(AXIS, RECORDS, pooled, moles, moles, 420, new Reaction.Hold(1e9, 0, 17.52), List.of(solvent));
        assertEquals(-4, all.moles()[amine], 0);
        assertEquals(.8, all.share()[r], 0, "the share is of what went");
        assertEquals(0, BottomSite.apply(AXIS, RECORDS, pooled, moles, moles, 393.15, 1800).moles()[amine], 0);
    }
}
