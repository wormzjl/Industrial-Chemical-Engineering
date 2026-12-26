package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3FlashResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3FugacityResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.Arrays;

/**
 * The cold seed of a column without condenser and reboiler (package A1 of batch 2026-12-25-amine-absorption), after Kremser: a
 * component the gas brings is absorbed by its absorption factor {@code A = L / (K V)} over the trays, each counted by the
 * component's efficiency, and is held by the liquid at no more than its equilibrium with the entering gas.
 *
 * <p>The ratios K are those of the lean and of the rich solvent against the gas that passes them. The vapour a solvent gives by itself is no
 * measure of them: under the column's pressure a lean one gives none, and against its own subcooled water hydrogen at 47 bar had a K of
 * 0.36 for 2,300, from which the substitution came back or left all of the gas in the solvent. The loading, which moves them, is found by substitution. A
 * component with A above 1 falls in the gas by the same factor on every tray; one with A below 1 saturates the liquid on the
 * top tray and passes through the rest. What the solvent brings, water above all, saturates the gas. The liquids follow by
 * balance. The gas leaves at the lean solvent's temperature, the rich solvent takes the heat that is left, by the model's own
 * enthalpies, and between them the liquid warms with what it has absorbed.</p>
 */
final class V3AbsorberInitializer {
    /** The least flow of a component in a phase, over its feed. */
    private static final double LEAST_SHARE = 1.0e-12;
    private static final int PASSES = 12;
    /** The rich solvent is at most this much hotter than the hotter feed. */
    private static final double LARGEST_RISE_KELVIN = 60.0;

    private V3AbsorberInitializer() {}

    static V3DryMeshState initialize(V3ColumnProblem problem, V3ColumnProperties thermo, V3ThermoWorkspace workspace) {
        V3ColumnTopology topology = problem.topology();
        V3ColumnInput input = problem.input();
        V3ActiveComponentBasis active = problem.activeComponentBasis();
        int sump = topology.reboilerNode(), trays = topology.trayCount(), components = input.componentBasis().componentCount();
        // The feeds by phase and node; the solvent is the liquid on tray one, the gas the vapour of the sump.
        double[][] liquidFeed = new double[sump + 1][components], vaporFeed = new double[sump + 1][components];
        double solventKelvin = 0.0, gasKelvin = 0.0, solvent = 0.0, gas = 0.0, feedWatts = 0.0;
        for (V3FeedSpec feed : input.feeds()) {
            V3FlashResult flash = V3ProcessFeeds.flash(problem, thermo, feed);
            int node = feed.stageNumber();
            double liquid = feed.totalMolPerSecond() * (1.0 - flash.vaporFraction()), vapor = feed.totalMolPerSecond() * flash.vaporFraction();
            for (int c = 0; c < components; c++) {
                if (liquid > 0.0) liquidFeed[node][c] += liquid * flash.liquidComposition()[c];
                if (vapor > 0.0) vaporFeed[node][c] += vapor * flash.vaporComposition()[c];
            }
            if (node == 1) { solventKelvin += liquid * feed.temperatureKelvin(); solvent += liquid; }
            if (node == sump) { gasKelvin += vapor * feed.temperatureKelvin(); gas += vapor; }
            feedWatts += feed.totalMolPerSecond() * flash.referenceMolarEnthalpyJoulesPerMol();
        }
        solventKelvin /= solvent;
        gasKelvin /= gas;
        double mean = 0.5 * (solventKelvin + gasKelvin), pressure = problem.nodePressurePascal(sump);
        double[] lean = new double[components], entering = new double[components];
        for (int n = 1; n <= sump; n++) for (int c = 0; c < components; c++) { lean[c] += liquidFeed[n][c]; entering[c] += vaporFeed[n][c]; }

        double[] stages = new double[components];
        Arrays.fill(stages, sump);
        V3TrayEfficiencies efficiencies = input.trayEfficiencies();
        for (int c = 0; c < components && efficiencies != null; c++) {
            int index = efficiencies.componentIds().indexOf(input.componentBasis().componentId(c));
            if (index >= 0) stages[c] = Math.max(0.1, trays * efficiencies.mean(index));
        }
        double leanTotal = Arrays.stream(lean).sum(), enteringTotal = Arrays.stream(entering).sum();
        double[] leanRatio = ratios(thermo, mean, pressure, lean, entering, workspace);
        double[] absorbed = new double[components], factor = new double[components];
        for (int pass = 0; pass < PASSES; pass++) {
            double[] rich = new double[components];
            for (int c = 0; c < components; c++) rich[c] = lean[c] + absorbed[c];
            double richTotal = Arrays.stream(rich).sum(), left = enteringTotal - Arrays.stream(absorbed).sum();
            double[] richRatio = ratios(thermo, mean, pressure, rich, entering, workspace);
            for (int c = 0; c < components; c++) {
                if (!(entering[c] > 0.0)) continue;
                double below = richTotal / (richRatio[c] * enteringTotal), above = leanTotal / (leanRatio[c] * left);
                double a = factor[c] = below < 1.0 ? below : Math.max(1.0, Math.sqrt(below * above));
                // What the lean solvent holds already leaves with the gas in equilibrium with it.
                double most = Math.max(0.0, entering[c] - leanRatio[c] * lean[c] / leanTotal * left);
                absorbed[c] = 0.5 * (absorbed[c] + Math.min(most, entering[c] * share(a, stages[c])));
            }
        }

        // The gas from the sump up, dry of what only the solvent brings.
        double[][] liquid = new double[sump + 1][components], vapor = new double[sump + 1][components];
        double total = Arrays.stream(absorbed).sum();
        for (int c = 0; c < components; c++) {
            double left = Math.max(LEAST_SHARE, 1.0 - absorbed[c] / Math.max(entering[c], Double.MIN_NORMAL));
            for (int n = 1; n <= sump; n++) {
                vapor[n][c] = !(entering[c] > 0.0) ? 0.0 : factor[c] < 1.0 ? entering[c] - (n == 1 ? absorbed[c] : 0.0)
                        : entering[c] * DeterministicMath.exp(DeterministicMath.log(left) * (sump - n) / (double) trays);
            }
        }
        double[] rich = new double[components], treated = vapor[1].clone();
        for (int c = 0; c < components; c++) rich[c] = lean[c] + entering[c] - treated[c];
        saturate(thermo, solventKelvin, problem.nodePressurePascal(1), lean, entering, treated, workspace);
        for (int c = 0; c < components; c++) if (!(entering[c] > 0.0)) rich[c] = Math.max(0.5 * lean[c], lean[c] - treated[c]);
        double richKelvin = richKelvin(thermo, problem, feedWatts, solventKelvin, Math.min(solventKelvin, gasKelvin),
                Math.max(solventKelvin, gasKelvin) + LARGEST_RISE_KELVIN, treated, rich, workspace);
        double[] temperatures = new double[sump + 1];
        for (int n = 1; n <= sump; n++) {
            double taken = 0.0;
            for (int c = 0; c < components; c++) if (n < sump) taken += vapor[n + 1][c] - vapor[1][c]; else taken += absorbed[c];
            double progress = total > 0.0 ? Math.clamp(taken / total, 0.0, 1.0) : n / (double) sump;
            temperatures[n] = solventKelvin + (richKelvin - solventKelvin) * progress;
        }
        temperatures[0] = temperatures[1];
        for (int n = 1; n <= sump; n++) {
            double[] held = new double[components];
            for (int c = 0; c < components; c++) held[c] = lean[c] + (entering[c] > 0.0 ? (n < sump ? vapor[n + 1][c] : entering[c]) - vapor[1][c] : 0.0);
            liquid[n] = held;
            saturate(thermo, temperatures[n], problem.nodePressurePascal(n), held, entering, vapor[n], workspace);
        }
        for (int n = 1; n <= sump; n++) for (int c = 0; c < components; c++) {
            if (!(entering[c] > 0.0)) liquid[n][c] = Math.max(0.5 * lean[c], lean[c] + (n < sump ? vapor[n + 1][c] : 0.0) - vapor[1][c]);
        }
        vapor[0] = vapor[1].clone();

        double[][] seedLiquid = new double[sump + 1][active.componentCount()], seedVapor = new double[sump + 1][active.componentCount()];
        for (int n = 0; n <= sump; n++) for (int c = 0; c < active.componentCount(); c++) {
            double least = LEAST_SHARE * active.flowScale(c);
            int component = active.publicIndex(c);
            seedLiquid[n][c] = problem.hasLiquidUnknown(n, c) ? Math.max(least, liquid[n][component]) : 0.0;
            seedVapor[n][c] = problem.hasVaporUnknown(n, c) ? Math.max(least, vapor[n][component]) : 0.0;
        }
        return new V3DryMeshState(topology, active.componentCount(), seedLiquid, seedVapor, temperatures);
    }

    /** Kremser's absorbed share {@code (A^(N+1) - A) / (A^(N+1) - 1)}. */
    private static double share(double factor, double stages) {
        if (Math.abs(factor - 1.0) < 1.0e-6) return stages / (stages + 1.0);
        double logarithm = DeterministicMath.log(factor) * (stages + 1.0);
        if (logarithm > 300.0) return 1.0;
        double power = DeterministicMath.exp(logarithm);
        return (power - factor) / (power - 1.0);
    }

    /** {@code K = y/x} of {@code liquid} against {@code gas}. */
    private static double[] ratios(V3ColumnProperties thermo, double kelvin, double pascal, double[] liquid, double[] gas, V3ThermoWorkspace workspace) {
        V3FugacityResult below = thermo.fugacity(kelvin, pascal, liquid, Root.LIQUID, workspace), above = thermo.fugacity(kelvin, pascal, gas, Root.VAPOR, workspace);
        double[] k = new double[liquid.length];
        for (int c = 0; c < k.length; c++) k[c] = DeterministicMath.exp(below.logFugacityCoefficient(c) - above.logFugacityCoefficient(c));
        return k;
    }

    /** Gives {@code gas} the vapour of what it does not bring itself, in equilibrium with {@code held}. */
    private static void saturate(V3ColumnProperties thermo, double kelvin, double pascal, double[] held, double[] entering, double[] gas,
            V3ThermoWorkspace workspace) {
        double[] k = ratios(thermo, kelvin, pascal, held, gas, workspace);
        double total = Arrays.stream(held).sum(), dry = 0.0, taken = 0.0;
        for (int c = 0; c < gas.length; c++) if (entering[c] > 0.0) dry += gas[c]; else taken += k[c] * held[c] / total;
        taken = Math.min(taken, 0.5);
        for (int c = 0; c < gas.length; c++) if (!(entering[c] > 0.0)) gas[c] = Math.min(0.5 * held[c], k[c] * held[c] / total * dry / (1.0 - taken));
    }

    /** The temperature at which the rich solvent holds what the treated gas leaves of the feeds' enthalpy. */
    private static double richKelvin(V3ColumnProperties thermo, V3ColumnProblem problem, double feedWatts, double treatedKelvin, double low, double high,
            double[] treated, double[] rich, V3ThermoWorkspace workspace) {
        double left = feedWatts - watts(thermo, treatedKelvin, problem.nodePressurePascal(1), treated, Root.VAPOR, workspace);
        double pressure = problem.nodePressurePascal(problem.topology().reboilerNode());
        while (high - low > 0.01) {
            double middle = 0.5 * (low + high);
            if (watts(thermo, middle, pressure, rich, Root.LIQUID, workspace) > left) high = middle; else low = middle;
        }
        return 0.5 * (low + high);
    }

    private static double watts(V3ColumnProperties thermo, double kelvin, double pascal, double[] flows, Root root, V3ThermoWorkspace workspace) {
        double total = Arrays.stream(flows).sum();
        double[] share = flows.clone();
        for (int c = 0; c < share.length; c++) share[c] /= total;
        return total * thermo.molarEnthalpy(kelvin, pascal, share, root, workspace);
    }
}
