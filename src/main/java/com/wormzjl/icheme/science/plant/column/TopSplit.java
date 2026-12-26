package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.solute.Speciation;
import com.wormzjl.icheme.science.solute.SpeciationPlan;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * A running column's acid and base gases through one cycle (batch 2026-11-16-solute-reaction-system, WP7c; plan 7.4 and 8.3).
 * Pure and Minecraft-free, on the world list and its tag axis, beside {@link TagSplit}.
 *
 * <p>Inside a crude column there is no free water: every ion of a speciation entry returns to its gas, which leaves at the top.
 * In the condenser's receiver the gas meets the sour water, and the law of plan 7.4 splits each entry's total {@code N} (the
 * compound the cycle took plus the ion tag's kilograms over its molar mass, signed: the tag is an account) between ions on the
 * sour water's water and the molecular compound. The molecular part goes whole to the overhead: the off gas, else the
 * distillate (a total condenser: it leaves dissolved and the next vessel flashes it), else by the compound's own row of the
 * table. A debt at least as large as the compound ({@code N <= 0}, D15) leaves the compound at 0 in every product and stays at
 * the feed. The entries' rows do not reach {@link TagSplit}: the ions of a volatile do not take their carrier's way.</p>
 *
 * <p>A weak acid ({@link SpeciationPlan.Entry#weakAcid}: hydrogen sulfide) that the products hold keeps the column's own split
 * (batch 2026-12-25-amine-absorption, W1). Its molecule dissolves in the distillate and the draws as well as in the water, so only
 * what the receiver's water takes can ionise: the ions come from the overhead products' part, and what stays molecular keeps the
 * shares the column gave it. One that no product holds (a tag alone) leaves at the top as the others do.</p>
 *
 * <p>Per entry the closure is by construction: the products' compound plus the ions (plus a kept debt) is {@code N}.</p>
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
     * One cycle's result. {@code after}: per product, per entry, the compound the product holds now, mol; {@code change}: that
     * less the cycle's product (signed). {@code tags}: per product the entries' tag rows, kg {@code [product][tag][carrier]}. {@code kept}: what stays at
     * the feed, kg {@code [tag][carrier]}. {@code made}: per entry the compound made, {@code N - ions - C} (mol, signed; the
     * tag consumed is this times the entry's molar mass). {@code consumed}: per entry the tag consumed, kg, what was pooled less
     * the ions and the debt kept (signed). {@code ions}: per entry, mol. {@code pH}: the sour water's, NaN where nothing was
     * solved. {@code rest}: the pooled tags with the entries' rows at 0, for {@link TagSplit}.
     */
    public record Result(double[][] after, double[][] change, double[][][] tags, double[][] kept, double[] made, double[] consumed, double[] ions, double pH, double[][] rest) {}

    /**
     * @param plan         the world model's speciation plan
     * @param pooled       what the cycle took, kg {@code [tag][carrier]}; not changed
     * @param pooledMoles  the moles the cycle took, per carrier
     * @param productMoles the cycle's products' moles, {@code [product][carrier]}
     * @param table        the table, for a compound with no overhead product
     * @param offGas       the table's index of {@code OFF_GAS, 0}, or -1
     * @param distillate   the table's index of {@code DISTILLATE, 0}, or -1
     * @param sourWater    the table's index of {@code SOUR_WATER, 0}, or -1
     * @param kelvin       the receiver's temperature
     * @param fugacity     the fugacity per mole of each entry's compound, asked only where a law is solved
     * @param waterMolarMass water's molar mass, kg/mol
     */
    public static Result split(SpeciationPlan plan, double[][] pooled, double[] pooledMoles, double[][] productMoles, SplitTable table,
                               int offGas, int distillate, int sourWater, double kelvin, Fugacity fugacity, double waterMolarMass) {
        return splitWith(plan, pooled, pooledMoles, productMoles, alone -> table.split(alone), offGas, distillate, sourWater, kelvin, fugacity, waterMolarMass);
    }

    /** {@link #split(SpeciationPlan, double[][], double[], double[][], SplitTable, int, int, int, double, Fugacity, double)} with {@code lone} for a compound with no overhead product. */
    public static Result splitWith(SpeciationPlan plan, double[][] pooled, double[] pooledMoles, double[][] productMoles, Lone lone,
                               int offGas, int distillate, int sourWater, double kelvin, Fugacity fugacity, double waterMolarMass) {
        int entries = plan.entries().size(), products = productMoles.length, carriers = pooledMoles.length, tagCount = pooled.length;
        int water = plan.waterComponent();
        var rest = new double[tagCount][];
        for (int t = 0; t < tagCount; t++) rest[t] = pooled[t].clone();
        var after = new double[products][entries];
        var change = new double[products][entries];
        var consumed = new double[entries];
        var tags = new double[products][tagCount][carriers];
        var kept = new double[tagCount][carriers];
        var made = new double[entries];
        var ions = new double[entries];
        var total = new double[entries];
        var ion = new double[entries];
        // What meets the sour water, mol; per entry that keeps the column's split its moles in all products and in the overhead's, else 0.
        var top = new double[entries];
        var held = new double[entries];
        var overhead = new double[entries];
        for (int e = 0; e < entries; e++) {
            var entry = plan.entries().get(e);
            double kg = 0;
            for (int c = 0; c < carriers; c++) kg += pooled[entry.tag()][c];
            ion[e] = kg / entry.molarMass();
            total[e] = pooledMoles[entry.compound()] + ion[e];
            Arrays.fill(rest[entry.tag()], 0);
            if (entry.weakAcid()) for (int k = 0; k < products; k++) {
                held[e] += productMoles[k][entry.compound()];
                if (k == offGas || k == distillate || k == sourWater) overhead[e] += productMoles[k][entry.compound()];
            }
            top[e] = held[e] > 0 ? overhead[e] * (total[e] / held[e]) : total[e];
        }
        double w = sourWater < 0 ? 0 : productMoles[sourWater][water] * waterMolarMass;
        double pH = Double.NaN;
        // The law over the entries with something to split, on the sour water of this cycle.
        if (w > 0) {
            var solved = new ArrayList<Integer>();
            var species = new ArrayList<Speciation.Species>();
            for (int e = 0; e < entries; e++) {
                if (!(top[e] > 0)) continue;
                var entry = plan.entries().get(e);
                solved.add(e);
                species.add(new Speciation.Species(entry.law(), top[e], fugacity.perMole(entry.compound())));
            }
            if (!species.isEmpty()) {
                SolverDiagnostics.count(SolverDiagnostics.speciations);
                var result = Speciation.solve(species, plan.water(), w, 0, kelvin);
                pH = result.pH();
                var found = result.ions();
                for (int s = 0; s < solved.size(); s++) {
                    int e = solved.get(s);
                    ions[e] = Math.max(0, Math.min(top[e], found[s]));
                }
            }
        }
        for (int e = 0; e < entries; e++) {
            var entry = plan.entries().get(e);
            int compound = entry.compound();
            double before = pooledMoles[compound];
            if (!(total[e] > 0)) {
                // A debt at least as large as the compound (D15): the compound is 0 and the debt stays at the feed, on the
                // entry's row as it was pooled (scaled), on the water where the row sums to 0.
                made[e] = -before;
                double debt = total[e] * entry.molarMass();
                if (debt != 0) {
                    var row = pooled[entry.tag()];
                    double sum = ion[e] * entry.molarMass();
                    if (sum != 0) for (int c = 0; c < carriers; c++) kept[entry.tag()][c] += row[c] * (total[e] / ion[e]);
                    else kept[entry.tag()][water] += debt;
                }
            } else {
                double molecular = total[e] - ions[e];
                made[e] = molecular - before;
                if (ions[e] > 0) tags[sourWater][entry.tag()][water] += ions[e] * entry.molarMass();
                int target = offGas >= 0 ? offGas : distillate;
                if (held[e] > 0) for (int k = 0; k < products; k++) {
                    double solved = productMoles[k][compound];
                    if (solved > 0) after[k][e] = k == offGas || k == distillate || k == sourWater ? solved * ((top[e] - ions[e]) / overhead[e]) : solved * (total[e] / held[e]);
                } else if (target >= 0) after[target][e] = molecular;
                else {
                    var alone = new double[carriers];
                    alone[compound] = molecular;
                    var rows = lone.split(alone);
                    for (int k = 0; k < products; k++) after[k][e] = rows[k][compound];
                }
            }
            for (int k = 0; k < products; k++) change[k][e] = after[k][e] - productMoles[k][compound];
            double left = 0;
            for (int c = 0; c < carriers; c++) left += pooled[entry.tag()][c] - kept[entry.tag()][c];
            consumed[e] = left - ions[e] * entry.molarMass();
        }
        return new Result(after, change, tags, kept, made, consumed, ions, pH, rest);
    }
}
