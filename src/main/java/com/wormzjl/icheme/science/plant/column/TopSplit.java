package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.aqueous.AqueousLaw;
import com.wormzjl.icheme.science.aqueous.AqueousPlan;
import com.wormzjl.icheme.science.aqueous.AqueousState;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.AqueousExchange;
import java.util.Arrays;

/**
 * A running column's acid and base gases through one cycle (batch 2026-11-16-solute-reaction-system, WP7c; plan 7.4 and 8.3).
 * Pure and Minecraft-free, on the world list and its tag axis, beside {@link TagSplit}.
 *
 * <p>Inside a crude column there is no free water: every ion returns to its gas, which leaves at the top.
 * In the condenser's receiver the gas meets the sour water, and the law of the water chemistry ({@link AqueousLaw}, each molecule at its
 * fugacity over the receiver's phases) splits each compound's total {@code N} (the
 * compound the cycle took plus its ion tag's kilograms over the molar mass, signed: the tag is an account) between ions on the
 * sour water's water and the molecular compound. The molecular part goes whole to the overhead: the off gas, else the
 * distillate (a total condenser: it leaves dissolved and the next vessel flashes it), else by the compound's own row of the
 * table. A debt at least as large as the compound ({@code N <= 0}, D15) leaves the compound at 0 in every product and stays at
 * the feed. The ion tags' rows do not reach {@link TagSplit}: the ions of a volatile do not take their carrier's way.</p>
 *
 * <p>A weak acid (hydrogen sulfide, carbon dioxide) that the products hold keeps the column's own split
 * (batch 2026-12-25-amine-absorption, W1). Its molecule dissolves in the distillate and the draws as well as in the water, so only
 * what the receiver's water takes can ionise: the ions come from the overhead products' part, and what stays molecular keeps the
 * shares the column gave it. One that no product holds (a tag alone) leaves at the top as the others do.
 * The amine that the sour water holds binds its part of them there.</p>
 *
 * <p>Per compound the closure is by construction: the products' compound, what was bound at the top and the ions (plus a kept debt) are {@code N}.</p>
 */
public final class TopSplit {
    private TopSplit() {}

    /** Compound {@code compound}'s fugacity per mole of molecular compound in the receiver, Pa/mol (plan 7.4 step 2). */
    @FunctionalInterface
    public interface Fugacity {
        double perMole(int compound);
    }

    /**
     * Where a compound goes when the top has no overhead product (WP8b of batch 2026-11-16-solute-reaction-system): its rows per
     * product, {@code [product][carrier]}, for {@code alone} (mol, the one compound). The world answers with its table's
     * {@link SplitTable#split}; a sheet, which has no table, with its products' own shares of that compound.
     */
    @FunctionalInterface
    public interface Lone {
        double[][] split(double[] alone);
    }

    /**
     * One cycle's result. {@code after}: per product and compound what the product holds now, mol; {@code change}: that
     * less the cycle's product (signed). {@code tags}: per product the ion tags' rows, kg {@code [product][tag][carrier]}. {@code kept}: what stays at
     * the feed, kg {@code [tag][carrier]}. By master of the plan: {@code made}, the compound made from its tag (mol, signed; the
     * tag consumed is this times the molar mass); {@code consumed}, the tag consumed, kg, what was pooled less
     * the ions and the debt kept (signed); {@code ions}, mol. {@code pH}: the sour water's, NaN where nothing was
     * solved. {@code rest}: the pooled tags with the split tags' rows at 0, for {@link TagSplit}.
     */
    public record Result(double[][] after, double[][] change, double[][][] tags, double[][] kept, double[] made, double[] consumed, double[] ions, double pH, double[][] rest) {}

    /**
     * @param plan         the world model's water chemistry
     * @param strong       whether strong acids take part: not in an amine solvent, whose salts they are, which never leave as their gas
     * @param pooled       what the cycle took, kg {@code [tag][carrier]}; not changed
     * @param pooledMoles  the moles the cycle took, per carrier
     * @param productMoles the cycle's products' moles, {@code [product][carrier]}
     * @param table        the table, for a compound with no overhead product
     * @param offGas       the table's index of {@code OFF_GAS, 0}, or -1
     * @param distillate   the table's index of {@code DISTILLATE, 0}, or -1
     * @param sourWater    the table's index of {@code SOUR_WATER, 0}, or -1
     * @param kelvin       the receiver's temperature
     * @param fugacity     the fugacity per mole of each compound, asked only where a law is solved
     * @param waterMolarMass water's molar mass, kg/mol
     */
    public static Result split(AqueousPlan plan, boolean strong, double[][] pooled, double[] pooledMoles, double[][] productMoles, SplitTable table,
                               int offGas, int distillate, int sourWater, double kelvin, Fugacity fugacity, double waterMolarMass) {
        return splitWith(plan, strong, pooled, pooledMoles, productMoles, alone -> table.split(alone), offGas, distillate, sourWater, kelvin, fugacity, waterMolarMass);
    }

    /** {@link #split} with {@code lone} for a compound with no overhead product. */
    public static Result splitWith(AqueousPlan plan, boolean strong, double[][] pooled, double[] pooledMoles, double[][] productMoles, Lone lone,
                               int offGas, int distillate, int sourWater, double kelvin, Fugacity fugacity, double waterMolarMass) {
        int n = plan.size(), products = productMoles.length, carriers = pooledMoles.length, tagCount = pooled.length;
        int water = plan.water();
        int[] split = Arrays.stream(plan.tagged()).filter(m -> strong || !plan.strong(m)).toArray();
        var rest = new double[tagCount][];
        for (int t = 0; t < tagCount; t++) rest[t] = pooled[t].clone();
        var after = new double[products][];
        for (int k = 0; k < products; k++) after[k] = productMoles[k].clone();
        var tags = new double[products][tagCount][carriers];
        var kept = new double[tagCount][carriers];
        double[] made = new double[n], consumed = new double[n], ions = new double[n], total = new double[n], ion = new double[n];
        // What meets the sour water, mol; per weak acid that keeps the column's split its moles in all products and in the overhead's, else 0;
        // and what the sour water's amine takes up of it, below 0 where it gives back.
        double[] top = new double[n], held = new double[n], overhead = new double[n], taken = new double[n];
        for (int m : split) {
            double kg = 0;
            int compound = plan.compound(m);
            for (int c = 0; c < carriers; c++) kg += pooled[plan.tag(m)][c];
            ion[m] = kg / plan.molarMass(m);
            total[m] = pooledMoles[compound] + ion[m];
            Arrays.fill(rest[plan.tag(m)], 0);
            if (!plan.strong(m) && !plan.base(m)) for (int k = 0; k < products; k++) {
                held[m] += productMoles[k][compound];
                if (overhead(k, offGas, distillate, sourWater)) overhead[m] += productMoles[k][compound];
            }
            // A debt larger than the compound meets the sour water whole: what its amine has bound pays it too.
            top[m] = total[m] > 0 && held[m] > 0 ? overhead[m] * (total[m] / held[m]) : total[m];
        }
        double w = sourWater < 0 ? 0 : productMoles[sourWater][water] * waterMolarMass;
        double pH = w > 0 ? receive(plan, split, ion, top, taken, ions, after[sourWater], w, kelvin, fugacity) : Double.NaN;
        for (int m : split) {
            int compound = plan.compound(m), tag = plan.tag(m);
            for (int k = 0; k < products; k++) after[k][compound] = 0;
            double whole = total[m] - taken[m];
            if (!(total[m] > 0) && !(whole > 0)) {
                // A debt at least as large as the compound and what its amine gave back (D15): the compound is 0 and the debt stays at the
                // feed, on the tag's row as it was pooled (scaled), on the water where the row sums to 0.
                made[m] = ion[m] - whole;
                if (whole != 0) {
                    var row = pooled[tag];
                    if (ion[m] != 0) for (int c = 0; c < carriers; c++) kept[tag][c] += row[c] * (whole / ion[m]);
                    else kept[tag][water] += whole * plan.molarMass(m);
                }
            } else {
                made[m] = ion[m] - ions[m];
                if (ions[m] > 0) tags[sourWater][tag][water] += ions[m] * plan.molarMass(m);
                int target = offGas >= 0 ? offGas : distillate;
                double left = Math.max(0, top[m] - ions[m] - taken[m]);
                if (total[m] > 0 && held[m] > 0) {
                    for (int k = 0; k < products; k++) {
                        double solved = productMoles[k][compound];
                        if (solved > 0) after[k][compound] = overhead(k, offGas, distillate, sourWater) ? solved * (left / overhead[m]) : solved * (total[m] / held[m]);
                    }
                    if (!(overhead[m] > 0) && left > 0) after[sourWater][compound] = left;
                } else if (target >= 0) after[target][compound] = left;
                else if (!(total[m] > 0)) after[sourWater][compound] = left;
                else {
                    var alone = new double[carriers];
                    alone[compound] = left;
                    var rows = lone.split(alone);
                    for (int k = 0; k < products; k++) after[k][compound] = rows[k][compound];
                }
            }
            double gone = 0;
            for (int c = 0; c < carriers; c++) gone += pooled[tag][c] - kept[tag][c];
            consumed[m] = gone - ions[m] * plan.molarMass(m);
        }
        var change = new double[products][carriers];
        for (int k = 0; k < products; k++) for (int c = 0; c < carriers; c++) change[k][c] = after[k][c] - productMoles[k][c];
        return new Result(after, change, tags, kept, made, consumed, ions, pH, rest);
    }

    private static boolean overhead(int product, int offGas, int distillate, int sourWater) {
        return product == offGas || product == distillate || product == sourWater;
    }

    /**
     * The law on the receiver's {@code w} kg of water with what meets it, {@code top}: fills {@code ions} and {@code taken}, sets the amine and its bound
     * compounds of {@code sour}, the sour water's moles, and gives its pH; not a number, and nothing set, where nothing is solved or the law has no answer.
     * One weak gas alone ionises to nothing worth a tag, as in a vessel: its water has a pH and no ions.
     */
    private static double receive(AqueousPlan plan, int[] split, double[] ion, double[] top, double[] taken, double[] ions, double[] sour, double w, double kelvin, Fugacity fugacity) {
        int n = plan.size();
        double[] totals = new double[n], capacities = new double[n], bound = new double[n * n];
        boolean asks = false, acid = false, base = false, any = false;
        for (int a = 0; a < n; a++) if (plan.binder(a)) totals[a] = Math.max(0, sour[plan.compound(a)]);
        for (int m : split) { totals[m] = top[m]; for (int a = 0; a < n; a++) if (plan.bound(m, a) >= 0) totals[m] += Math.max(0, sour[plan.bound(m, a)]); }
        // On a list that lacks a bound compound the amine takes no part, and what it holds stays.
        var aside = new boolean[n];
        for (int a = 0; a < n; a++) aside[a] = plan.lacks(totals, a);
        for (int a = 0; a < n; a++) if (aside[a]) totals[a] = 0;
        for (int m : split) {
            totals[m] = top[m];
            asks |= ion[m] != 0;
            for (int a = 0; a < n; a++) if (plan.bound(m, a) >= 0 && !aside[a]) {
                double b = bound[m * n + a] = Math.max(0, sour[plan.bound(m, a)]);
                totals[m] += b; totals[a] += b; asks |= b > 0;
                // A debt that takes all of it leaves nothing to solve for.
                any |= b > 0;
            }
            totals[m] = Math.max(0, totals[m]);
        }
        for (int m = 0; m < n; m++) {
            capacities[m] = AqueousLaw.IN_WATER;
            if (!(totals[m] > 0)) continue;
            acid |= !plan.base(m); base |= plan.base(m); asks |= plan.strong(m);
            if (!plan.binder(m)) {
                any = true;
                capacities[m] = plan.capacity(m, fugacity.perMole(plan.compound(m)), w, kelvin);
                if (Double.isNaN(capacities[m]) || Double.isInfinite(capacities[m])) return none();
            }
            totals[m] /= w;
        }
        if (!any) return Double.NaN;
        SolverDiagnostics.count(SolverDiagnostics.speciations);
        var law = new AqueousState();
        AqueousLaw.solve(plan, kelvin, totals, capacities, 0, 0, law);
        if (!law.converged) return none();
        double[] tagged = new double[n], binds = new double[n * n];
        for (int m = 0; m < n; m++) { tagged[m] = law.tagged(m); for (int a = 0; a < n; a++) binds[m * n + a] = law.bound(m, a); }
        if (AqueousExchange.ions(plan, tagged, binds, 0, 0) > AqueousExchange.MOST_IONS) return none();
        if (asks || acid && base) for (int m : split) {
            double there = totals[m] * w;
            ions[m] = Math.clamp(law.tagged(m) * w, 0, there);
            for (int a = 0; a < n; a++) if (plan.bound(m, a) >= 0 && !aside[a] && totals[a] > 0) {
                double now = Math.clamp(law.bound(m, a) * w, 0, there - ions[m]), more = now - bound[m * n + a];
                sour[plan.bound(m, a)] = now;
                sour[plan.compound(a)] = Math.max(0, sour[plan.compound(a)] - more);
                taken[m] += more;
            }
        }
        return law.pH;
    }

    /** No answer: every ion goes with its gas, and it is counted as a vessel's is. */
    private static double none() {
        SolverDiagnostics.count(SolverDiagnostics.aqueousSkips);
        return Double.NaN;
    }
}
