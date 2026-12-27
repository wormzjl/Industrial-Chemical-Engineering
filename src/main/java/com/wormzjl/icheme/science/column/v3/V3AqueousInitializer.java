package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3FlashResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3FugacityResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.Arrays;
import java.util.List;

/**
 * The cold seed of a column with chemistry (package C4 of batch 2026-12-25-amine-absorption): a stripper of an aqueous
 * solution, from what its liquid does rather than from the classical seed's constant splits.
 *
 * <p>The sump boils at the bubble point of the solvent with a tenth of its gas; the reboiler's duty over water's heat of
 * vaporisation is the steam that rises through every tray. The feed tray holds the feed at its bubble point, or, of a feed that
 * flashes there, the liquid at the feed's temperature, and the flashed vapour joins the overhead. Below it the temperature runs straight to the sump and the gas falls tray by tray by its stripping factor; above it the liquid is the
 * reflux, with the amine that rises from below washed back. The drum starts with the liquid its gas gathers in it ({@link #gathered}).</p>
 *
 * <p>A process feed beside the solvent adds its liquid to the trays from its stage down and its vapour to the steam that rises;
 * live steam into the sump is boil-up beside the reboiler's, and its water leaves with the bottoms.</p>
 *
 * <p>A component the law does not bind (methane, hydrogen, nitrogen, a hydrocarbon) stands in neither boiling point: a feed
 * holds 1e-4 to 1e-3 of it dissolved, it leaves on the feed tray and moves no temperature by a kelvin, while the first bubble of
 * the whole feed would be its own, far below any tray's.</p>
 *
 * <p>Range: boiling points of {@value #COLDEST_KELVIN} to {@value #HOTTEST_KELVIN} K, water's at 1.8 MPa; a feed of at least 2.5 % water. Outside it
 * the seed fails, typed. Side draws, steam feeds and stage heat are not in the seed. The shares and limits below are choices of
 * a start, not data.</p>
 */
final class V3AqueousInitializer {
    /** The share of the feed's gas the sump's solvent still holds, for its boiling point alone. */
    private static final double SUMP_GAS_SHARE = 0.1;
    /** The gas a tray passes down: at most this share of its own, at least the other, whatever the stripping factor says. */
    private static final double LARGEST_TRAY_RATIO = 0.9, SMALLEST_TRAY_RATIO = 0.3;
    /** The same share in sour water, whose sump is water with a trace of gas. */
    private static final double SOUR_SUMP_GAS_SHARE = 1.0e-3;
    /** Water beyond saturation, over it, in the overhead whose first drops are the reflux. */
    private static final double REFLUX_DROPS = 0.02;
    /** The least flow of a component in a phase, over its feed. */
    private static final double LEAST_SHARE = 1.0e-12;
    private static final double COLDEST_KELVIN = 280.0, HOTTEST_KELVIN = 480.0;

    private V3AqueousInitializer() {}

    static V3DryMeshState initialize(V3ColumnProblem problem, V3ColumnProperties thermo, V3ThermoWorkspace workspace) {
        V3ColumnTopology topology = problem.topology();
        V3ColumnInput input = problem.input();
        V3ActiveComponentBasis active = problem.activeComponentBasis();
        int nodes = topology.nodeCount(), sump = topology.reboilerNode(), feedNode = topology.feedTrayNumber();
        int water = input.componentBasis().componentIds().indexOf("Water");
        // None in a sour water, whose only solvent is water.
        boolean[] amine = V3Chemistry.amines(input.componentBasis().componentIds());
        boolean watery = !any(amine);
        double[] first = input.feedComponentMolarFlowsMolPerSecond(), feed = input.totalFeedFlowsMolPerSecond();
        int components = feed.length;
        // What the further feeds add to the liquid of a tray, water and amine alone, and the vapour they bring.
        double[][] added = new double[nodes][components];
        double liveSteam = 0.0;
        for (V3FeedSpec further : input.furtherFeeds()) {
            V3FlashResult flash = V3ProcessFeeds.flash(problem, thermo, further);
            double[] flows = further.flows(), x = flash.liquidComposition();
            double total = further.totalMolPerSecond();
            liveSteam += flash.vaporFraction() * total;
            for (int c = 0; c < components; c++) if (c == water || amine[c]) {
                for (int n = further.stageNumber(); n < sump; n++) added[n][c] += x.length == 0 ? 0.0 : total * (1.0 - flash.vaporFraction()) * x[c];
                added[sump][c] += flows[c];
            }
        }

        double[] boundFeed = withoutLightGases(input, first), boundFeeds = withoutLightGases(input, feed);
        double[] lean = boundFeed.clone();
        for (int c = 0; c < components; c++) lean[c] += added[sump][c];
        for (int c = 0; c < components; c++) if (c != water && !amine[c]) lean[c] *= watery ? SOUR_SUMP_GAS_SHARE : SUMP_GAS_SHARE;
        double sumpKelvin = bubblePoint(thermo, problem.nodePressurePascal(sump), lean, workspace);
        // A feed above its bubble point brings its flashed vapour to the overhead and only its liquid to the trays below.
        double[] liquidFeed = boundFeed.clone();
        double overheadWater = 0.0, feedKelvin;
        V3FlashResult inlet = thermo.flashTP(input.feedTemperatureKelvin(), problem.nodePressurePascal(feedNode), boundFeed, workspace);
        if (inlet.vaporFraction() > 0.0 && (inlet.vaporFraction() < 1.0 || watery)) {
            for (int c = 0; c < components; c++) liquidFeed[c] = boundFeed[c] * liquidShare(inlet, c);
            overheadWater = first[water] - liquidFeed[water];
            feedKelvin = Math.min(sumpKelvin, input.feedTemperatureKelvin());
        } else {
            feedKelvin = Math.min(sumpKelvin, bubblePoint(thermo, problem.nodePressurePascal(feedNode), boundFeed, workspace));
        }
        double condenserKelvin = V3ColumnCalculator.specValue(input, V3ColumnSpecification.CondenserOutletTemperature.class);
        double[] temperatures = new double[nodes];
        temperatures[0] = condenserKelvin;
        for (int n = 1; n < nodes; n++) {
            temperatures[n] = n <= feedNode ? feedKelvin
                    : feedKelvin + (sumpKelvin - feedKelvin) * (n - feedNode) / (double) (sump - feedNode);
        }

        double[] steamAlone = new double[components];
        steamAlone[water] = 1.0;
        double pressure = problem.nodePressurePascal(sump);
        double latent = thermo.molarEnthalpy(sumpKelvin, pressure, steamAlone, Root.VAPOR, workspace)
                - thermo.molarEnthalpy(sumpKelvin, pressure, steamAlone, Root.LIQUID, workspace);
        double feedTotal = Arrays.stream(feed).sum();
        double steam = Math.clamp(V3ColumnCalculator.specValue(input, V3ColumnSpecification.ReboilerDuty.class) / latent + liveSteam,
                0.02 * feedTotal, 0.8 * feed[water]);

        double[][] liquid = new double[nodes][components], vapor = new double[nodes][components];
        // From the feed tray down: the solvent and the reflux, the gas by its stripping factor.
        overheadWater += steam;
        double[] gas = liquidFeed.clone();
        // The reflux returns the water of a feed that flashed; what leaves with the gas is saturation alone.
        double solvent = liquidFeed[water];
        boolean refluxed = topology.hasLiquidPhase(0);
        if (refluxed) {
            double heating = !(liquidFeed[water] > 0.0) ? 0.0 : Math.max(0.0, thermo.molarEnthalpy(feedKelvin, problem.nodePressurePascal(feedNode), liquidFeed, Root.LIQUID, workspace)
                    - thermo.molarEnthalpy(Math.min(feedKelvin, input.feedTemperatureKelvin()), problem.nodePressurePascal(feedNode), liquidFeed, Root.LIQUID, workspace))
                    * Arrays.stream(liquidFeed).sum();
            double rising = Math.max(0.1 * overheadWater, overheadWater - heating / latent);
            double[] leaving = boundFeeds.clone();
            for (int c = 0; c < components; c++) if (amine[c]) leaving[c] = 0.0;
            gathered(problem, thermo, leaving, rising, condenserKelvin, liquid, vapor, temperatures, water, workspace);
            solvent = Math.max(0.1 * first[water], first[water] - vapor[0][water]);
            for (int c = 0; c < components; c++) if (c != water && !amine[c]) gas[c] += feedNode > 1 ? liquid[feedNode - 1][c] : liquid[0][c];
        }
        for (int n = feedNode; n < nodes; n++) {
            double[] down = liquid[n];
            for (int c = 0; c < components; c++) down[c] = c == water ? solvent + added[n][c] + (n == sump ? 0.0 : steam) : amine[c] ? first[c] + added[n][c] : gas[c];
            double[] k = equilibrium(thermo, temperatures[n], problem.nodePressurePascal(n), down, workspace);
            rise(vapor[n], k, down, steam, water);
            double liquidTotal = Arrays.stream(down).sum(), vaporTotal = Arrays.stream(vapor[n]).sum();
            for (int c = 0; c < components; c++) {
                if (c != water && !amine[c]) {
                    double strippingFactor = k[c] * vaporTotal / liquidTotal;
                    gas[c] *= Math.clamp(1.0 / strippingFactor, SMALLEST_TRAY_RATIO, LARGEST_TRAY_RATIO);
                }
            }
        }
        // The gathered reflux takes back what amine rises, tray by tray.
        for (int n = feedNode - 1; n >= 1 && refluxed && !watery; n--) {
            for (int c = 0; c < components; c++) if (amine[c]) liquid[n][c] = Math.min(vapor[n + 1][c], LARGEST_TRAY_RATIO * feed[c]);
            double[] k = equilibrium(thermo, temperatures[n], problem.nodePressurePascal(n), liquid[n], workspace);
            double liquidTotal = Arrays.stream(liquid[n]).sum(), vaporTotal = Arrays.stream(vapor[n]).sum();
            for (int c = 0; c < components; c++) if (amine[c]) vapor[n][c] = vaporTotal * k[c] * liquid[n][c] / liquidTotal;
        }
        // Above it: the steam and the stripped gas rise, the reflux washes the amine back; with no reflux the trays are dry.
        double[] overhead = new double[components];
        for (int c = 0; c < components && !refluxed; c++) overhead[c] = c == water ? overheadWater : amine[c] ? 0.0 : Math.max(0.0, feed[c] - liquid[sump][c]);
        for (int n = feedNode - 1; n >= 1 && !refluxed; n--) {
            if (!topology.hasLiquidPhase(n)) {
                vapor[n] = vapor[n + 1].clone();
                continue;
            }
            double[] rising = vapor[n + 1];
            double[] held = overhead.clone();
            for (int c = 0; c < components; c++) if (amine[c]) held[c] = Math.min(rising[c], LARGEST_TRAY_RATIO * feed[c]);
            liquid[n] = washed(thermo, temperatures[n], problem.nodePressurePascal(n), held, water, amine, workspace);
            for (int c = 0; c < components; c++) liquid[n][c] += added[n][c];
            double[] k = equilibrium(thermo, temperatures[n], problem.nodePressurePascal(n), liquid[n], workspace);
            double liquidTotal = Arrays.stream(liquid[n]).sum(), overheadTotal = Arrays.stream(overhead).sum();
            vapor[n] = overhead.clone();
            for (int c = 0; c < components; c++) if (amine[c]) vapor[n][c] = overheadTotal * k[c] * liquid[n][c] / liquidTotal;
        }
        // A light gas rises from the feed tray; a tray's liquid holds what its vapour leaves in it, and the trays below a trace.
        for (int c = 0; c < components; c++) if (boundFeeds[c] != feed[c]) {
            int lowest = first[c] > 0.0 ? feedNode : 1;
            for (V3FeedSpec further : input.furtherFeeds()) if (further.componentMolarFlowsMolPerSecond().get(c) > 0.0) lowest = Math.max(lowest, further.stageNumber());
            for (int n = 1; n <= lowest; n++) {
                vapor[n][c] = feed[c];
                if (!topology.hasLiquidPhase(n)) continue;
                double k = equilibrium(thermo, temperatures[n], problem.nodePressurePascal(n), liquid[n], workspace)[c];
                liquid[n][c] = feed[c] / Arrays.stream(vapor[n]).sum() * Arrays.stream(liquid[n]).sum() / k;
            }
        }
        double[] top = vapor[1].clone();
        if (!topology.hasLiquidPhase(0)) vapor[0] = top;

        double[][] seedLiquid = new double[nodes][active.componentCount()], seedVapor = new double[nodes][active.componentCount()];
        for (int n = 0; n < nodes; n++) for (int c = 0; c < active.componentCount(); c++) {
            double least = LEAST_SHARE * active.flowScale(c);
            int component = active.publicIndex(c);
            seedLiquid[n][c] = problem.hasLiquidUnknown(n, c) ? Math.max(least, liquid[n][component]) : 0.0;
            seedVapor[n][c] = problem.hasVaporUnknown(n, c) ? Math.max(least, vapor[n][component]) : 0.0;
        }
        return new V3DryMeshState(topology, active.componentCount(), seedLiquid, seedVapor, temperatures);
    }

    /**
     * The drum and the trays above the feed. All of the feed's gas leaves the drum with the water that
     * saturates it, and the reflux is the first drop in that vapour: a sour water's at 85 °C holds twenty times the feed's ammonia, so
     * more ammonia goes round than enters, and an amine's holds the ammonia its acid gas carries out, whatever its feed's share. Down the trays the reflux loses it by its stripping factor; each tray's vapour is the product
     * and the liquid of the tray above.
     *
     * @param rising the water that rises to the drum, mol/s
     */
    private static void gathered(V3ColumnProblem problem, V3ColumnProperties thermo, double[] feed, double rising, double condenserKelvin,
            double[][] liquid, double[][] vapor, double[] temperatures, int water, V3ThermoWorkspace workspace) {
        int feedNode = problem.topology().feedTrayNumber();
        double pressure = problem.nodePressurePascal(0), dry = 0.0;
        for (int c = 0; c < feed.length; c++) if (c != water) dry += feed[c];
        double[] alone = new double[feed.length];
        alone[water] = 1.0;
        double saturated = Math.min(0.95, equilibrium(thermo, condenserKelvin, pressure, alone, workspace)[water]);
        double[] product = feed.clone();
        product[water] = dry * saturated / (1.0 - saturated);
        double[] drops = product.clone();
        drops[water] *= 1.0 + REFLUX_DROPS;
        V3FlashResult drum = thermo.flashTP(condenserKelvin, pressure, drops, workspace);
        double[] reflux = drum.liquidComposition().length == 0 ? alone : drum.liquidComposition();
        double returned = Math.max(0.1 * rising, rising - product[water]) / reflux[water];
        vapor[0] = product;
        for (int c = 0; c < feed.length; c++) liquid[0][c] = returned * reflux[c];
        for (int n = 1; n < feedNode; n++) {
            double[] above = liquid[n - 1];
            for (int c = 0; c < feed.length; c++) vapor[n][c] = product[c] + above[c];
            double[] k = equilibrium(thermo, temperatures[n], problem.nodePressurePascal(n), above, workspace);
            double ratio = Arrays.stream(vapor[n]).sum() / Arrays.stream(above).sum();
            for (int c = 0; c < feed.length; c++) liquid[n][c] = c == water ? above[c] : above[c] * Math.clamp(1.0 / (k[c] * ratio), SMALLEST_TRAY_RATIO, LARGEST_TRAY_RATIO);
            temperatures[n] = Math.min(temperatures[n], bubblePoint(thermo, problem.nodePressurePascal(n), liquid[n], workspace));
        }
    }

    /** This model's flash of the overhead {@code top} at the condenser, into {@code liquid} and {@code vapor}. */
    static void condense(V3ColumnProperties thermo, double kelvin, double pascal, double[] top, double[] liquid, double[] vapor, V3ThermoWorkspace workspace) {
        V3FlashResult drum = thermo.flashTP(kelvin, pascal, top, workspace);
        double topTotal = Arrays.stream(top).sum(), share = drum.vaporFraction();
        double[] x = drum.liquidComposition(), y = drum.vaporComposition();
        for (int c = 0; c < top.length; c++) {
            liquid[c] = x.length == 0 ? 0.0 : topTotal * (1.0 - share) * x[c];
            vapor[c] = y.length == 0 ? 0.0 : topTotal * share * y[c];
        }
    }

    private static boolean any(boolean[] amine) {
        for (boolean one : amine) if (one) return true;
        return false;
    }

    /** {@code feed} with only water and the components the law reads. */
    static double[] withoutLightGases(V3ColumnInput input, double[] feed) {
        List<String> axis = input.componentBasis().componentIds();
        var plan = com.wormzjl.icheme.science.material.MaterialRuntime.current().aqueousPlan(axis);
        double[] bound = feed.clone();
        for (int c = 0; c < bound.length; c++) if (!axis.get(c).equals("Water") && (plan == null || plan.masterOf(axis.get(c)) < 0)) bound[c] = 0.0;
        return bound;
    }

    /** The share of a component that a two-phase flash leaves in its liquid. */
    private static double liquidShare(V3FlashResult flash, int component) {
        if (flash.vaporFraction() == 1.0) return 0.0;
        double liquid = (1.0 - flash.vaporFraction()) * flash.liquidComposition()[component];
        double vapor = flash.vaporFraction() * flash.vaporComposition()[component];
        return liquid + vapor > 0.0 ? liquid / (liquid + vapor) : 0.0;
    }

    /** The vapour in equilibrium with {@code down} that carries {@code steam} of water. */
    private static void rise(double[] vapor, double[] k, double[] down, double steam, int water) {
        double perMole = steam / (k[water] * down[water]);
        for (int c = 0; c < vapor.length; c++) vapor[c] = c == water ? steam : k[c] * down[c] * perMole;
    }

    /** A reflux of as much water as the steam that holds the amine of {@code held} and the gas its vapour leaves in it. */
    private static double[] washed(V3ColumnProperties thermo, double kelvin, double pascal, double[] held, int water, boolean[] amine,
            V3ThermoWorkspace workspace) {
        double[] liquid = new double[held.length];
        liquid[water] = held[water];
        double amines = 0.0;
        for (int c = 0; c < held.length; c++) if (amine[c]) amines += liquid[c] = held[c];
        double total = Arrays.stream(held).sum();
        // The gas by substitution on its own K, from a gas-free liquid; three passes are enough for a seed.
        for (int pass = 0; pass < 3; pass++) {
            double[] k = equilibrium(thermo, kelvin, pascal, liquid, workspace);
            double liquidTotal = Arrays.stream(liquid).sum();
            for (int c = 0; c < held.length; c++) {
                if (c != water && !amine[c]) liquid[c] = Math.min(held[c] / total * liquidTotal / k[c], amines + 1.0e-3 * liquidTotal);
            }
        }
        return liquid;
    }

    /** {@code K = y/x} of a liquid against the vapour it gives. */
    static double[] equilibrium(V3ColumnProperties thermo, double kelvin, double pascal, double[] liquid, V3ThermoWorkspace workspace) {
        double total = Arrays.stream(liquid).sum();
        V3FugacityResult below = thermo.fugacity(kelvin, pascal, liquid, Root.LIQUID, workspace);
        double[] k = new double[liquid.length], vapor = new double[liquid.length];
        for (int c = 0; c < k.length; c++) k[c] = DeterministicMath.exp(below.logFugacityCoefficient(c));
        for (int pass = 0; pass < 3; pass++) {
            for (int c = 0; c < k.length; c++) vapor[c] = k[c] * liquid[c] / total;
            V3FugacityResult above = thermo.fugacity(kelvin, pascal, vapor, Root.VAPOR, workspace);
            for (int c = 0; c < k.length; c++) k[c] = DeterministicMath.exp(below.logFugacityCoefficient(c) - above.logFugacityCoefficient(c));
        }
        return k;
    }

    /**
     * The temperature at which {@code liquid} gives its first bubble, by bisection; where its chemistry does not settle it is
     * too hot.
     *
     * @throws V3ThermoException when it boils outside the bracket
     */
    static double bubblePoint(V3ColumnProperties thermo, double pascal, double[] liquid, V3ThermoWorkspace workspace) {
        double total = Arrays.stream(liquid).sum(), low = COLDEST_KELVIN, high = HOTTEST_KELVIN;
        while (high - low > 1.0e-3) {
            double middle = 0.5 * (low + high);
            double[] k;
            try {
                k = equilibrium(thermo, middle, pascal, liquid, workspace);
            } catch (V3ThermoException unsettled) {
                high = middle;
                continue;
            }
            double sum = 0.0;
            for (int c = 0; c < k.length; c++) sum += k[c] * liquid[c] / total;
            if (!Double.isFinite(sum)) throw new V3ThermoException(V3ThermoException.Code.DOMAIN, null, "V3 seed bubble point is not finite");
            if (sum > 1.0) high = middle; else low = middle;
        }
        if (low == COLDEST_KELVIN || high == HOTTEST_KELVIN) {
            throw new V3ThermoException(V3ThermoException.Code.DOMAIN, null, "V3 seed bubble point is outside "
                    + (int) COLDEST_KELVIN + " to " + (int) HOTTEST_KELVIN + " K");
        }
        return 0.5 * (low + high);
    }
}
