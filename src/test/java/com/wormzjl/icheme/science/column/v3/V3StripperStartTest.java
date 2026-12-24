package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Diesel strippers after a hydrotreater (faults 2 and 3 of batch 2026-12-23-test-world-hydroprocessing): 0.4 to 0.8 MPa,
 * hydrogen and hydrogen sulfide in the feed, on the world's package. Above about 0.4 MPa the oil's own vapour root is gone
 * at a top tray's temperature, so a cold start falls on the root where a tray's vapour is its liquid.
 */
class V3StripperStartTest {
    private static final String NETWORK = "icheme:refinery";
    /** The crude unit's diesel, mol/s: the draw of the plan's crude sheet. */
    private static final String DIESEL = "Methane 0.0023 Ethane 0.0099 Propane 0.0441 Isobutane 0.0326 N-butane 0.0824 Isopentane 0.0944"
            + " N-pentane 0.1333 crude_pc01 0.6156 crude_pc02 2.7407 crude_pc03 8.5794 crude_pc04 68.8673 crude_pc05 51.1482 crude_pc06 0.0059";
    private static final double HYDROGEN_SULFIDE = 2.1;

    @ParameterizedTest
    @CsvSource({"4e5, 0.005", "4e5, 0.05", "6e5, 0.02", "8e5, 0.005", "8e5, 0.05"})
    void aSteamStrippedDieselStartsColdAndLosesItsHydrogenSulfide(double pressure, double hydrogen) {
        stripper(pressure, hydrogen, 553.15, 12, 2, 0, 20, input -> {
            var success = assertInstanceOf(V3ColumnOutcome.Success.class, world(input), "the column solves");
            var result = success.result();
            assertTrue(result.acceptanceAudit().accepted());
            assertTrue(fraction(result, "bottoms_liquid", "HydrogenSulfide") < 1e-4, "hydrogen sulfide in the bottoms");
            assertTrue(fraction(result, "bottoms_liquid", "Hydrogen") < 1e-6, "hydrogen in the bottoms");
            assertClosed(result);
            return null;
        });
    }

    /** The rise withheld fails the start that needs it; asked for alone, it gives what the whole chain gives. */
    @Test
    void theRiseAskedForAloneGivesWhatTheWholeColdChainGives() {
        stripper(8e5, 0.05, 553.15, 12, 2, 0, 20, input -> {
            var whole = assertInstanceOf(V3ColumnOutcome.Success.class, world(input));
            assertTrue(whole.diagnostics().solvePath().contains("pressure-rise"), whole.diagnostics().solvePath());
            double screen = V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO;
            var failure = assertInstanceOf(V3ColumnOutcome.Failure.class, V3ColumnCalculator.calculateWithoutPressureRise(input,
                    V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE, null, screen));
            assertTrue(V3ColumnCalculator.mayRiseInPressure(input, failure));
            var risen = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculatePressureRise(input,
                    V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE, null, screen));
            assertEquals(whole.result().streams(), risen.result().streams());
            return null;
        });
    }

    /** The case the planning survey found accepted with its distillate and bottoms at the feed's composition. */
    @ParameterizedTest
    @CsvSource({"3e6, 503.15", "1.5e6, 503.15", "3e6, 553.15"})
    void aReboiledStripperIsNeverAcceptedSeparatingNothing(double duty, double temperature) {
        stripper(7e5, 0.004, temperature, 10, 2, duty, 0, input -> {
            switch (world(input)) {
                case V3ColumnOutcome.Success success -> {
                    assertClosed(success.result());
                    var seed = success.result().warmSeed().orElseThrow();
                    for (int n = 1; n < seed.liquid().length; n++)
                        assertTrue(separation(seed.liquid()[n], seed.vapor()[n]) > 1e-2, "tray " + (n + 1) + " separates");
                }
                case V3ColumnOutcome.Failure failure -> assertFalse(failure.diagnostics().acceptanceAudit().accepted());
            }
            return null;
        });
    }

    /** A tray whose liquid and vapour are one fluid is a trivial root where a flash splits that fluid; the ladder still projects it. */
    @Test
    void aTrayOfOneFluidThatSplitsIsRefusedByItsOwnName() {
        stripper(6e5, 0.01, 503.15, 10, 2, 3e6, 0, input -> {
            var problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE);
            var thermo = V3PengRobinsonThermo.fromRegisteredPackage(NETWORK);
            int nodes = problem.topology().nodeCount(), count = problem.activeComponentBasis().componentCount();
            double[] feed = input.feedComponentMolarFlowsMolPerSecond();
            double[][] liquid = new double[nodes][count], vapor = new double[nodes][count];
            double[] temperature = new double[nodes];
            Arrays.fill(temperature, 440);
            for (int n = 0; n < nodes; n++) for (int c = 0; c < count; c++)
                liquid[n][c] = vapor[n][c] = feed[problem.activeComponentBasis().publicIndex(c)];
            var state = new V3DryMeshState(problem.topology(), count, liquid, vapor, temperature);
            var auditor = new V3AcceptanceAuditor(problem, thermo, 0);
            var refused = auditor.interiorPhaseIdentity(state, thermo.newWorkspace(), V3SolveControl.UNBOUNDED);
            assertFalse(refused.passed());
            assertTrue(refused.detail().startsWith("tray 2 holds the same fluid as liquid and vapour, though this fluid splits in two"), refused.detail());
            assertFalse(refused.detail().contains("critical point"), refused.detail());
            assertTrue(auditor.interiorPhaseIdentity(state, thermo.newWorkspace(), V3SolveControl.UNBOUNDED, false).passed());
            return null;
        });
    }

    /** The largest difference of a mole fraction between a tray's liquid and its vapour. */
    private static double separation(double[] liquid, double[] vapor) {
        double l = Arrays.stream(liquid).sum(), v = Arrays.stream(vapor).sum(), largest = 0;
        for (int c = 0; c < liquid.length; c++) largest = Math.max(largest, Math.abs(liquid[c] / l - vapor[c] / v));
        return largest;
    }

    /** The running column's own cold start. */
    private static V3ColumnOutcome world(V3ColumnInput input) {
        return V3ColumnCalculator.calculateWithStrategy(input, V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE, null,
                V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
    }

    /** Feed tray 4, 700 Pa a tray, 1.5 m, condenser 313 K; the hydrogen a mole fraction of the feed. */
    private static void stripper(double pressure, double hydrogen, double temperature, int trays, double reflux, double duty,
            double steam, Function<V3ColumnInput, Void> check) {
        var amounts = new LinkedHashMap<String, Double>();
        String[] rows = DIESEL.split(" ");
        for (int i = 0; i < rows.length; i += 2) amounts.put(rows[i], Double.parseDouble(rows[i + 1]));
        amounts.put("HydrogenSulfide", HYDROGEN_SULFIDE);
        amounts.put("Ammonia", 0.009);
        double rest = amounts.values().stream().mapToDouble(Double::doubleValue).sum();
        amounts.put("Hydrogen", rest * hydrogen / (1 - hydrogen));
        MaterialRuntime.with(MaterialCatalog.bundled().restrict(NETWORK, new ArrayList<>(amounts.keySet())), NETWORK, () -> {
            var basis = V3PengRobinsonThermo.fromRegisteredPackage(NETWORK).componentBasis();
            double[] feed = basis.componentIds().stream().mapToDouble(amounts::get).toArray();
            return check.apply(new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, NETWORK, NETWORK, basis, feed, temperature, trays, 4, pressure, 700,
                    List.of(new V3ColumnSpecification.CondenserOutletTemperature(313.15), new V3ColumnSpecification.OrganicRefluxRatio(reflux),
                            new V3ColumnSpecification.ReboilerDuty(duty)),
                    List.of(), steam > 0 ? List.of(new V3SteamFeedSpec(trays + 1, steam, 523.15)) : List.of(), List.of(), 1.5));
        });
    }

    private static double fraction(V3ColumnResult result, String stream, String component) {
        return result.streams().stream().filter(s -> s.streamId().equals(stream)).findFirst().orElseThrow().moleFractions().stream()
                .filter(c -> c.componentId().equals(component)).mapToDouble(V3ColumnStreamProperties.ComponentFraction::moleFraction).sum();
    }

    /** Each compound and the water leave as they came, to the closure the world's start publishes at; the audit holds the heat. */
    private static void assertClosed(V3ColumnResult result) {
        var input = result.problem().input();
        var ids = input.componentBasis().componentIds();
        double[] feed = input.feedComponentMolarFlowsMolPerSecond();
        double total = Arrays.stream(feed).sum(), water = 0;
        double[] out = new double[feed.length];
        for (var stream : result.streams()) for (var c : stream.moleFractions()) {
            int i = ids.indexOf(c.componentId());
            if (i >= 0) out[i] += stream.molarFlowMolPerSecond() * c.moleFraction();
            else water += stream.molarFlowMolPerSecond() * c.moleFraction();
        }
        double closure = result.closureTolerance();
        for (int i = 0; i < feed.length; i++) assertEquals(feed[i], out[i], closure * total, ids.get(i));
        double steam = input.steamFeeds().stream().mapToDouble(V3SteamFeedSpec::molarFlowMolPerSecond).sum();
        assertEquals(steam, water, closure * total, "water");
        // Every tray's heat, and the whole column's, which the audit checks where steam or stage heat crosses its boundary.
        var heat = result.acceptanceAudit().checks().stream()
                .filter(c -> c.hasFamily(V3AuditFamily.ENERGY_BALANCE) || c.hasFamily(V3AuditFamily.GLOBAL_ENERGY_BALANCE)).toList();
        assertEquals(input.steamFeeds().isEmpty() ? 1 : 2, heat.size());
        assertTrue(heat.stream().allMatch(V3AcceptanceAudit.Check::passed), "the heat closes");
    }
}
