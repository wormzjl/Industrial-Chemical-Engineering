package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagModel;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A column's acid and base gases at its top (batch 2026-11-16-solute-reaction-system, WP7c; plan 7.4, 8.3): the water chemistry's law
 * on the sour water of one second of the medium crude's column (330.707 mol of stripping steam, 332.15 K, 250 kPa, the
 * hydrolysable chloride of 8.7 kg/h of Cl), with Henry's constants standing in for the kernel's fugacity coefficients
 * ({@code P / (n_gas + n_water P / H)}), against the script of the same law ({@code tools/amine-absorption/aqueous-law.mjs}), whose chloride is a
 * strong anion without a pair term: 0.001 to 0.002 of pH.
 */
class TopSplitTest {
    private static final com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics MODEL = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery")
            .on(List.of("Nitrogen", "HydrogenChloride", "Ammonia", "crude_pc02"));
    private static final TagModel AXIS = MODEL.tagModel();
    private static final com.wormzjl.icheme.science.aqueous.AqueousPlan PLAN = AXIS.aqueous();
    private static final int N2 = index("Nitrogen"), HCL = index("HydrogenChloride"), NH3 = index("Ammonia"), PC02 = index("crude_pc02"), WATER = 4;
    private static int index(String id) { int i = MODEL.components().indexOf(id); if (i < 0) throw new AssertionError(id); return i; }
    private static final int OFF_GAS = 0, SOUR_WATER = 1, DISTILLATE = 2;
    private static final double T = 332.15, P = 250_000, ATM = P / 101_325, NW = 330.707, MW = .0180153;
    /** Henry's constants of the script, atm per mole fraction. */
    private static final double H_HCL = .1 * Math.pow(100, (T - 298.15) / 75), H_NH3 = 55.51 / (59.8 * Math.exp(4200 * (1 / T - 1 / 298.15)));
    private static final double ACID = 8.7 / 3600 / .035453;

    private static int tag(String id) {
        for (int t = 0; t < AXIS.tagCount(); t++) if (AXIS.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    private static int entry(int compound) {
        for (int m : PLAN.tagged()) if (PLAN.compound(m) == compound) return m;
        throw new AssertionError(compound);
    }

    /** One second's cycle: the acid as ions on the steam's water (all of it hydrolysed times {@code share}), ammonium at {@code ratio} per acid, {@code gas} mol of nitrogen overhead. */
    private static TopSplit.Result cycle(double share, double ratio, double gas, int offGas, int sourWater, int distillate) {
        int m = MODEL.componentCount();
        var pooled = new double[AXIS.tagCount()][m];
        double acid = share * ACID, base = ratio * acid;
        pooled[tag("acid_chloride")][WATER] = acid * .035453;
        pooled[tag("ammonium")][WATER] = base * .014007;
        var pooledMoles = new double[m];
        pooledMoles[WATER] = NW; pooledMoles[N2] = gas; pooledMoles[PC02] = 10;
        var products = new double[3][m];
        if (sourWater >= 0) products[sourWater][WATER] = NW; else products[offGas >= 0 ? offGas : distillate][WATER] = NW;
        if (offGas >= 0) products[offGas][N2] = gas; else products[distillate][N2] = gas;
        products[distillate][PC02] = 10;
        double nGas = offGas >= 0 ? gas : 0, nWater = sourWater >= 0 ? NW : 0;
        TopSplit.Fugacity f = c -> P / (nGas + nWater * ATM / (c == HCL ? H_HCL : H_NH3));
        return TopSplit.split(PLAN, true, pooled, pooledMoles, products, null, offGas, distillate, sourWater, T, f, MW);
    }

    /** The script's pH, chloride as ions and ammonia as ions (of their totals), by hydrolysed share, ammonia per acid and gas. */
    private static final double[][] SCRIPT = {
            {1, 0, 0, 1.985714, 0.999993182, Double.NaN},
            {1, 0, 50, 1.985714, 0.999992845, Double.NaN},
            {1, 0.5, 0, 2.286743, 0.999996591, 0.999999206},
            {1, 0.5, 50, 2.286743, 0.999996422, 0.999999015},
            {1, 1, 0, 5.186024, 0.999999996, 0.999370850},
            {1, 1, 50, 5.139322, 0.999999995, 0.999299130},
            {1, 2, 0, 8.385185, 1.000000000, 0.501072940},
            {1, 2, 50, 8.291919, 1.000000000, 0.500865514},
            {0.3, 0, 0, 2.491602, 0.999997760, Double.NaN},
            {0.3, 0, 50, 2.491602, 0.999997649, Double.NaN},
    };

    @Test
    void theLawAtTheReceiverGivesTheScriptsPhAndIonShares() {
        assertNotNull(PLAN, "the model has a water chemistry");
        int a = entry(HCL), b = entry(NH3);
        double worstPh = 0, worstShare = 0;
        for (var row : SCRIPT) {
            var r = cycle(row[0], row[1], row[2], OFF_GAS, SOUR_WATER, DISTILLATE);
            double acid = row[0] * ACID, base = row[1] * acid;
            worstPh = Math.max(worstPh, Math.abs(r.pH() - row[3]));
            assertEquals(row[3], r.pH(), .01, "pH at " + java.util.Arrays.toString(row));
            assertEquals(row[4], r.ions()[a] / acid, 1e-6, "chloride as ions at " + java.util.Arrays.toString(row));
            worstShare = Math.max(worstShare, Math.abs(r.ions()[a] / acid - row[4]));
            if (base > 0) {
                assertEquals(row[5], r.ions()[b] / base, 2e-6, "ammonia as ions at " + java.util.Arrays.toString(row));
                worstShare = Math.max(worstShare, Math.abs(r.ions()[b] / base - row[5]));
            }
            // The molecular part overhead, none elsewhere; the ions on the sour water's water; per entry the closure.
            assertEquals(acid - r.ions()[a], r.after()[OFF_GAS][HCL], 1e-15 * acid, "the molecular acid to the off gas");
            assertEquals(0, r.after()[SOUR_WATER][HCL] + r.after()[DISTILLATE][HCL], 0);
            assertEquals(r.ions()[a] * .035453, r.tags()[SOUR_WATER][tag("acid_chloride")][WATER], 0, "the ions on the water");
            for (int e : new int[]{a, b}) {
                double total = e == a ? acid : base, sum = 0;
                for (int k = 0; k < 3; k++) sum += r.after()[k][PLAN.compound(e)];
                assertEquals(total, sum + r.ions()[e], 1e-15 * total, "closure of entry " + e);
                assertEquals(r.made()[e] * PLAN.molarMass(e), r.consumed()[e], 1e-15 * Math.max(total * PLAN.molarMass(e), 1e-300), "the tag consumed is the compound made");
            }
            for (var t : r.rest()) for (double v : t) assertEquals(0, v, 0, "no entry row reaches TagSplit");
        }
        System.out.printf(Locale.ROOT, "WP7C_TOPSPLIT pH worst %.2e, ion share worst %.2e against the script%n", worstPh, worstShare);
    }

    @Test
    void withoutSourWaterEveryIonReturnsToItsCompoundOverheadAndWithoutAnOffGasToTheDistillate() {
        int a = entry(HCL);
        var noWater = cycle(1, 0, 50, OFF_GAS, -1, DISTILLATE);
        assertEquals(0, noWater.ions()[a], 0);
        assertTrue(Double.isNaN(noWater.pH()), "nothing solved");
        assertEquals(ACID, noWater.after()[OFF_GAS][HCL], 1e-15 * ACID, "all the acid as its gas in the off gas");
        assertEquals(ACID, noWater.made()[a], 1e-15 * ACID, "made from the tag");
        var neither = cycle(1, 0, 50, -1, -1, DISTILLATE);
        assertEquals(ACID, neither.after()[DISTILLATE][HCL], 1e-15 * ACID, "a total condenser: in the distillate");
        for (int k = 0; k < 3; k++) if (k != DISTILLATE) assertEquals(0, neither.after()[k][HCL], 0);
    }

    /**
     * Hydrogen sulfide keeps the column's own split (W1 of batch 2026-12-25-amine-absorption): 0.8 of it in the off gas, 0.1 in the
     * distillate, 0.1 in a product below. The overhead's part meets the sour water with as much ammonia; what stays molecular
     * keeps the overhead's shares, the product below its own to the bit. A feed's bisulfide goes by the same shares.
     */
    @Test
    void aWeakAcidKeepsTheColumnsSplit() {
        var model = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery").on(List.of("HydrogenSulfide", "Ammonia", "crude_pc02"));
        var axis = model.tagModel(); var plan = axis.aqueous();
        int m = model.componentCount(), sulfide = model.components().indexOf("HydrogenSulfide"), ammonia = model.components().indexOf("Ammonia"), water = m - 1, draw = 3;
        int s = plan.masterOf("HydrogenSulfide"), tag = plan.tag(s);
        assertTrue(!plan.strong(s) && !plan.base(s) && plan.base(plan.masterOf("Ammonia")));
        var moles = new double[m];
        moles[water] = NW; moles[sulfide] = 10; moles[ammonia] = 2;
        var products = new double[4][m];
        products[SOUR_WATER][water] = NW; products[OFF_GAS][sulfide] = 8; products[DISTILLATE][sulfide] = 1; products[draw][sulfide] = 1; products[OFF_GAS][ammonia] = 2;
        for (double bisulfide : new double[]{0, 5}) {
            var pooled = new double[axis.tagCount()][m];
            pooled[tag][water] = bisulfide * .032065;
            var r = TopSplit.split(plan, true, pooled, moles, products, null, OFF_GAS, DISTILLATE, SOUR_WATER, T, c -> c == sulfide ? 2e3 : 50, MW);
            double grown = 1 + bisulfide / 10, left = 9 * grown - r.ions()[s];
            assertTrue(r.ions()[s] > .4 && r.ions()[s] < 2, "the ammonia's bisulfide: " + r.ions()[s]);
            assertEquals(grown, r.after()[draw][sulfide], 1e-15, "below the top nothing meets the water");
            assertEquals(left * 8 / 9, r.after()[OFF_GAS][sulfide], 1e-14);
            assertEquals(left / 9, r.after()[DISTILLATE][sulfide], 1e-14);
            assertEquals(r.ions()[s] * .032065, r.tags()[SOUR_WATER][tag][water], 0);
            double sum = r.ions()[s];
            for (var product : r.after()) sum += product[sulfide];
            assertEquals(10 + bisulfide, sum, 1e-14 * 15, "sulfur");
        }
        var dry = TopSplit.split(plan, true, new double[axis.tagCount()][m], moles, products, null, OFF_GAS, DISTILLATE, -1, T, c -> 1, MW);
        for (int k = 0; k < 4; k++) assertEquals(0, dry.change()[k][sulfide], 0, "without a sour water the column's products to the bit");
    }

    @Test
    void aDebtLargerThanTheCompoundLeavesTheCompoundAtZeroAndStaysAtTheFeed() {
        int m = MODEL.componentCount(), a = entry(HCL), t = tag("acid_chloride");
        var pooled = new double[AXIS.tagCount()][m];
        pooled[t][PC02] = -2 * .035453; pooled[t][WATER] = -1 * .035453;
        var pooledMoles = new double[m];
        pooledMoles[WATER] = NW; pooledMoles[HCL] = 1; pooledMoles[PC02] = 10;
        var products = new double[3][m];
        products[SOUR_WATER][WATER] = NW; products[OFF_GAS][HCL] = .7; products[DISTILLATE][HCL] = .3; products[DISTILLATE][PC02] = 10;
        var r = TopSplit.split(PLAN, true, pooled, pooledMoles, products, null, OFF_GAS, DISTILLATE, SOUR_WATER, T, c -> 1, MW);
        for (int k = 0; k < 3; k++) assertEquals(0, r.after()[k][HCL], 0, "no compound in product " + k);
        assertEquals(-1, r.made()[a], 0, "the compound is taken");
        // N = 1 - 3 = -2 mol, kept on the row as pooled: 2/3 on pc02, 1/3 on the water.
        assertEquals(-2 * (2. / 3) * .035453, r.kept()[t][PC02], 1e-17);
        assertEquals(-2 * (1. / 3) * .035453, r.kept()[t][WATER], 1e-17);
        assertEquals(-1 * .035453, r.consumed()[a], 1e-17, "the tag gains the compound's chlorine");
        for (int k = 0; k < 3; k++) assertEquals(0, r.tags()[k][t][WATER], 0);
    }

    /**
     * A sour water with an amine that has bound hydrogen sulfide, and a debt of bisulfide larger than the free sulfide: the bound gas pays it, and the
     * sulfur closes over the products, the ions and the debt kept.
     */
    @Test
    void aDebtTakesWhatTheAmineHasBound() {
        String amine = "Methyldiethanolamine";
        var model = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery").on(List.of("HydrogenSulfide", amine, amine + "HydrogenSulfide"));
        var axis = model.tagModel(); var plan = axis.aqueous(); var names = model.components();
        int m = model.componentCount(), water = m - 1, sulfide = names.indexOf("HydrogenSulfide"), free = names.indexOf(amine), bound = names.indexOf(amine + "HydrogenSulfide"), s = plan.masterOf("HydrogenSulfide"), tag = plan.tag(s);
        var moles = new double[m];
        moles[water] = NW; moles[sulfide] = 1; moles[free] = 20; moles[bound] = 5;
        var products = new double[3][m];
        products[SOUR_WATER][water] = NW; products[SOUR_WATER][free] = 20; products[SOUR_WATER][bound] = 5; products[OFF_GAS][sulfide] = 1;
        for (double debt : new double[] {-.5, -3, -8}) {
            var pooled = new double[axis.tagCount()][m];
            pooled[tag][water] = debt * .032065;
            var r = TopSplit.split(plan, true, pooled, moles, products, null, OFF_GAS, DISTILLATE, SOUR_WATER, T, c -> 2e3, MW);
            double kept = r.kept()[tag][water] / .032065, sum = r.ions()[s] + kept, solvent = 0;
            for (var product : r.after()) { sum += product[sulfide] + product[bound]; solvent += product[free] + product[bound]; for (double v : product) assertTrue(v >= 0); }
            assertEquals(6 + debt, sum, 1e-12, "sulfur at a debt of " + debt);
            assertEquals(25, solvent, 1e-12, "the amine");
            assertEquals(Math.min(0, 6 + debt), kept, 1e-12, "what is still owed");
            assertEquals(r.made()[s] * .032065, r.consumed()[s], 1e-12);
        }
    }

    /** A law without an answer makes every ion gas and is counted, as a vessel's is. */
    @Test
    void noAnswerIsCounted() {
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reset();
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED = true;
        try {
            int m = MODEL.componentCount();
            var pooled = new double[AXIS.tagCount()][m];
            pooled[tag("acid_chloride")][WATER] = 1000 * .035453; pooled[tag("ammonium")][WATER] = 1000 * .014007;
            var moles = new double[m]; moles[WATER] = NW;
            var products = new double[3][m]; products[SOUR_WATER][WATER] = NW;
            var r = TopSplit.split(PLAN, true, pooled, moles, products, null, OFF_GAS, DISTILLATE, SOUR_WATER, T, c -> 1, MW);
            assertTrue(Double.isNaN(r.pH()));
            assertEquals(1000, r.after()[OFF_GAS][HCL], 1e-9);
            assertEquals(1, com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.aqueousSkips.sum());
        } finally {
            com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED = false;
            com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reset();
        }
    }
}
