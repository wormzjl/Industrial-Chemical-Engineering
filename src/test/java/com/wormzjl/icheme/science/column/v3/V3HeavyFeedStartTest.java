package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * Steam columns on a hydrotreated residue, 31.5 kg/s with an eighth of its moles in crude_pc10 to crude_pc12 (batch
 * 2026-12-25-amine-absorption, HEAVY_END_COLUMNS_PLAN.md). The whole feed has a vapour root of its own up to 0.21 MPa at 584 K and
 * 0.13 MPa at 507 K, less than either column's pressure on most of its trays, so a start that gives a tray the feed's composition gives it one fluid.
 * Each column is solved as the process simulator's backup solves it: the classical chain at the strict closure.
 */
class V3HeavyFeedStartTest {
    private static final String NETWORK = "icheme:refinery";
    /** Both oils of the residue unit's separators, mol/s. Their water, 0.035, enters as steam at the feed tray, as the simulator's column block takes it. */
    private static final String OILS = "Hydrogen 1.048 HydrogenSulfide 0.325 Methane 0.094 Ethane 0.116 Propane 0.177 N-butane 0.204 N-pentane 0.515"
            + " Ammonia 0.061 CarbonMonoxide 0.004 crude_pc01 0.614 crude_pc02 0.925 crude_pc03 0.867 crude_pc04 0.843 crude_pc05 1.234 crude_pc06 14.79"
            + " crude_pc07 19.13 crude_pc08 17.06 crude_pc09 12.82 crude_pc10 6.434 crude_pc11 3.011 crude_pc12 1.623";
    private static final double WATER = 0.035;

    /**
     * The stripper at 0.3 MPa: 8 trays, the feed on tray 3 at 584.1 K (3 % vapour without steam, 18 % over it), reflux 1, 60 mol/s of steam. At rest its two
     * top trays are 60 to 70 % vapour at 520 and 554 K, and 72 of the 82 mol/s leave at the bottom (a hand model's flash cascade).
     *
     * <p>Its run proves that the cold chain comes to that column and to no tray of one fluid. Until the cold start is cured it fails: the first grid of the
     * chain, 4 trays without steam, ends on trays that hold the unseparated feed as liquid and vapour, and the audit refuses it.</p>
     */
    @Test
    void aStripperOfAHeavyOilStartsCold() {
        column(584.1, 8, 3, 3e5, 1, 60, input -> {
            var result = solved(input);
            assertEquals(72.0, flow(result, "bottoms_liquid"), 3.0, "bottoms, mol/s");
            assertTrue(fraction(result, "bottoms_liquid", "HydrogenSulfide") < 1e-6, "hydrogen sulfide in the bottoms");
        });
    }

    /**
     * The fractionator at 0.16 MPa: 24 trays, the feed on tray 20 at 633.0 K (11 % vapour without steam, 46 % over it), reflux 2, 70 mol/s of steam. The same
     * column with a feed 2.6 K hotter solved on 2026-12-29: 16 mol/s of naphtha and 64 mol/s of bottoms at 584 K.
     *
     * <p>Its run proves that a column between ones that solve solves too, and that no residue goes up it. Until the cold start is cured it fails in the
     * chain's first grid, where the heavy cuts sink from the feed's share of the upper trays' vapour to under their floor.</p>
     */
    @Test
    void aFractionatorOfAHeavyOilStartsColdAtALowReflux() {
        column(633.0, 24, 20, 1.6e5, 2, 70, input -> {
            var result = solved(input);
            assertEquals(64.0, flow(result, "bottoms_liquid"), 3.0, "bottoms, mol/s");
            assertTrue(fraction(result, "distillate_liquid", "crude_pc09") < 1e-6, "vacuum gas oil in the naphtha");
        });
    }

    /**
     * The first seed of each column's chain, 4 trays without steam: every node with a liquid and a vapour of their own, where the feed itself has a vapour root on
     * none of the stripper's six nodes and on two of the fractionator's.
     */
    @Test
    void theFirstSeedOfAHeavyOilGivesNoNodeOneFluid() {
        column(584.1, 8, 3, 3e5, 1, 60, V3HeavyFeedStartTest::assertSeedSeparates);
        column(633.0, 24, 20, 1.6e5, 2, 70, V3HeavyFeedStartTest::assertSeedSeparates);
    }

    private static void assertSeedSeparates(V3ColumnInput input) {
        var thermo = V3PengRobinsonThermo.fromRegisteredPackage(NETWORK);
        var first = V3ContinuationLadder.withStageGeometry(V3ContinuationLadder.withoutSteamWithSurrogateDuty(input), 4);
        var seed = V3ColumnInitializer.initialize(V3ColumnProblemResolver.resolve(first, V3CondenserPhaseBranch.TWO_PHASE), thermo, thermo.newWorkspace(),
                V3ColumnInitializer.Mode.SEQUENTIAL_MATERIAL_VLE).state();
        double[][] liquid = V3ColumnInitializer.flows(seed, true), vapor = V3ColumnInitializer.flows(seed, false);
        for (int n = 0; n < seed.nodeCount(); n++) assertTrue(separation(liquid[n], vapor[n]) > 1e-3, "node " + n + " of the seed on " + input.stageCount() + " trays separates");
    }

    /** The accepted answer of {@code input}, every tray of it with a liquid and a vapour of its own and no residue overhead; a refusal says its path and events. */
    private static V3ColumnResult solved(V3ColumnInput input) {
        var outcome = V3TestInputs.calculate(input);
        if (outcome instanceof V3ColumnOutcome.Failure failure) throw new AssertionError(failure.code() + ": " + failure.summary() + "\n"
                + failure.diagnostics().solvePath() + ", " + failure.diagnostics().newtonIterations() + " iterations, " + failure.diagnostics().events() + "\n"
                + failure.diagnostics().acceptanceAudit().checks().stream().filter(check -> !check.passed()).toList());
        var result = ((V3ColumnOutcome.Success) outcome).result();
        assertTrue(result.acceptanceAudit().accepted());
        var profile = result.warmSeed().orElseThrow();
        for (int n = 1; n < profile.liquid().length; n++) assertTrue(separation(profile.liquid()[n], profile.vapor()[n]) > 1e-2, "node " + n + " separates");
        for (String cut : List.of("crude_pc10", "crude_pc11", "crude_pc12")) assertTrue(fraction(result, "distillate_liquid", cut) < 1e-8, cut + " in the distillate");
        return result;
    }

    /** The largest difference of a mole fraction between a tray's liquid and its vapour. */
    private static double separation(double[] liquid, double[] vapor) {
        double l = Arrays.stream(liquid).sum(), v = Arrays.stream(vapor).sum(), largest = 0;
        for (int c = 0; c < liquid.length; c++) largest = Math.max(largest, Math.abs(liquid[c] / l - vapor[c] / v));
        return largest;
    }

    private static double flow(V3ColumnResult result, String stream) {
        return stream(result, stream).molarFlowMolPerSecond();
    }

    private static double fraction(V3ColumnResult result, String stream, String component) {
        return stream(result, stream).moleFractions().stream().filter(c -> c.componentId().equals(component))
                .mapToDouble(V3ColumnStreamProperties.ComponentFraction::moleFraction).sum();
    }

    private static V3ColumnStreamProperties stream(V3ColumnResult result, String stream) {
        return result.streams().stream().filter(s -> s.streamId().equals(stream)).findFirst().orElseThrow();
    }

    /** 700 Pa a tray, 2.5 m, condenser 318.15 K, no reboiler; the steam at 573.15 K under the last tray. */
    static void column(double feedKelvin, int trays, int feedTray, double topPressure, double reflux, double steam, Consumer<V3ColumnInput> check) {
        var amounts = new LinkedHashMap<String, Double>();
        String[] rows = OILS.split(" ");
        for (int i = 0; i < rows.length; i += 2) amounts.put(rows[i], Double.parseDouble(rows[i + 1]));
        MaterialRuntime.with(MaterialCatalog.bundled().restrict(NETWORK, new ArrayList<>(amounts.keySet())), NETWORK, () -> {
            var basis = V3PengRobinsonThermo.fromRegisteredPackage(NETWORK).componentBasis();
            double[] feed = basis.componentIds().stream().mapToDouble(amounts::get).toArray();
            check.accept(new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, NETWORK, NETWORK, basis, feed, feedKelvin, trays, feedTray, topPressure, 700,
                    List.of(new V3ColumnSpecification.CondenserOutletTemperature(318.15), new V3ColumnSpecification.OrganicRefluxRatio(reflux),
                            new V3ColumnSpecification.ReboilerDuty(0)),
                    List.of(), List.of(new V3SteamFeedSpec(trays + 1, steam, 573.15), new V3SteamFeedSpec(feedTray, WATER, feedKelvin)), List.of(), 2.5));
            return null;
        });
    }
}
