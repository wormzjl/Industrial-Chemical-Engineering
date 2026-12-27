package com.wormzjl.icheme.science.column.v3;

import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.AMMONIA;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.CARBON_DIOXIDE;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.HYDROGEN_SULFIDE;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.METHANE;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.WATER;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.WATER_KG_PER_MOL;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.moles;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.reference;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.stripper;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * A refinery's sour water stripper on its cold start (package C2b of batch 2026-12-25-amine-absorption): 10 kg/s of water with 0.30
 * mol/kg of ammonia and 0.20 of hydrogen sulfide at 95 °C onto tray 2 of 10 ideal ones, the top at 1.6 bar, a condenser at 85 °C.
 */
class V3SourWaterStripperTest {
    private record Solved(V3ColumnInput input, V3ColumnResult result, V3NeuralSeed profile, String path) {
        double[] bottoms() { return profile.liquid()[profile.liquid().length - 1]; }
        double[] overhead() { return profile.vapor()[0]; }

        /** A gas in the bottoms, mg per kg of water. */
        double milligrams(int gas) {
            double grams = switch (gas) { case AMMONIA -> 17.0305; case HYDROGEN_SULFIDE -> 34.0809; default -> 44.0095; };
            return bottoms()[gas] * grams * 1e3 / (bottoms()[WATER] * V3SourWaterTestInputs.WATER_KG_PER_MOL);
        }

        double share(int component) { return overhead()[component] / total(overhead()); }
    }

    /**
     * Hydrogen sulfide goes first and ammonia is the hard one, and falls steeply with the duty: at 2.5, 3.0 and 3.5 MW (116, 139 and
     * 162 kg of steam per m³ of feed) the bottoms hold 512, 135 and 41 mg/kg of ammonia and 43, 7.9 and 1.1 of hydrogen sulfide. By
     * hand the sulfide was under 1: the ammonia that is left holds it, 99 % of it as bisulfide, so it is halved a tray and no more.
     */
    @Test
    void ammoniaFallsSteeplyWithTheDuty() {
        double[] megawatts = {2.5, 3.0, 3.5}, ammonia = {512, 135, 40.9}, sulfide = {43.3, 7.90, 1.13};
        for (int d = 0; d < megawatts.length; d++) {
            var solved = solve(reference(megawatts[d]));
            assertCloses(solved);
            assertEquals("cold/aqueous/fine-fd", solved.path());
            assertEquals(ammonia[d], solved.milligrams(AMMONIA), 0.03 * ammonia[d]);
            assertEquals(sulfide[d], solved.milligrams(HYDROGEN_SULFIDE), 0.05 * sulfide[d]);
            assertEquals(273.15 + 114.4, solved.profile().temperatures()[11], 0.3);
            assertEquals(0.34, solved.share(WATER), 0.02, "the vapour is saturated at 85 °C");
            assertTrue(solved.share(AMMONIA) > 0.36 && solved.share(HYDROGEN_SULFIDE) > 0.25);
        }
    }

    /**
     * 0.01 mol/kg of chloride keeps as much ammonia (170 mg/kg) whatever the duty, and the sulfide, which it frees, goes; as much
     * sodium sets the ammonia free again.
     */
    @Test
    void chlorideFixesAmmoniaAndSodiumFreesIt() {
        double fixed = 0.01 * 17030.5;
        var little = solve(reference(3).withChemistry(new V3Chemistry(0.01, 0, false)));
        var much = solve(reference(4.5).withChemistry(new V3Chemistry(0.01, 0, false)));
        assertCloses(little);
        assertCloses(much);
        assertEquals(285, little.milligrams(AMMONIA), 10);
        assertTrue(much.milligrams(AMMONIA) > fixed && much.milligrams(AMMONIA) < 1.2 * fixed, () -> "at 4.5 MW " + much.milligrams(AMMONIA));
        assertTrue(little.milligrams(HYDROGEN_SULFIDE) < 0.05);
        var freed = solve(reference(3).withChemistry(new V3Chemistry(0.01, 0.01, false)));
        assertCloses(freed);
        assertEquals(solve(reference(3)).milligrams(AMMONIA), freed.milligrams(AMMONIA), 10);
    }

    /** 77 mol/s of steam at the sump, 3 MW of latent heat, and no duty: the bottoms are as clean and carry the steam. */
    @Test
    void liveSteamStripsAsTheReboilerDoesAndLeavesWithTheBottoms() {
        double steam = 77;
        var solved = solve(reference(0).withFurtherFeeds(List.of(new V3FeedSpec(11, 406.7, new double[] {steam, 0, 0, 0, 0}))));
        assertCloses(solved);
        assertEquals(84.8, solved.milligrams(AMMONIA), 4);
        var reboiled = solve(reference(3));
        double lost = solved.overhead()[WATER] - reboiled.overhead()[WATER];
        assertEquals(steam - lost, solved.bottoms()[WATER] - reboiled.bottoms()[WATER], 1e-6 * steam);
    }

    /**
     * A condenser set over the overhead's dew point idles: all the steam leaves with the gas and nothing washes ammonia back, so the
     * bottoms are cleaner, 57 mg/kg. A cold one returns ammonium bisulfide of tens of moles per kg, and they are worse.
     */
    @Test
    void theCondenserDecidesWhatComesBack() {
        var idle = solve(condensingAt(reference(3), 115));
        assertCloses(idle);
        assertTrue(idle.path().contains("/idle-condenser"), idle.path());
        assertEquals(56.7, idle.milligrams(AMMONIA), 3);
        assertEquals(0.915, idle.share(WATER), 0.01);
        double before = idle.milligrams(AMMONIA);
        for (double celsius : new double[] {105, 85, 60, 40}) {
            var solved = solve(condensingAt(reference(3), celsius));
            assertCloses(solved);
            assertTrue(solved.milligrams(AMMONIA) > before, celsius + " °C");
            before = solved.milligrams(AMMONIA);
            boolean strong = solved.profile().liquid()[0][AMMONIA] / solved.profile().liquid()[0][WATER] / V3SourWaterTestInputs.WATER_KG_PER_MOL > 10;
            assertEquals(strong, solved.result().acceptanceAudit().advisoryEvidence().stream().anyMatch(line -> line.contains("its water's chemistry")), celsius + " °C");
        }
    }

    /** Carbon dioxide and a trace of methane go overhead; a tray diameter gives the pressures; a finite ratio draws ammonia water. */
    @Test
    void otherGasesTraysAndAFiniteReflux() {
        var gases = solve(stripper(moles(0.30, 0.20, 0.05, 1e-3), 95, 10, 1.6, 3, V3Chemistry.WATER));
        assertCloses(gases);
        assertTrue(gases.milligrams(CARBON_DIOXIDE) < 0.01);
        assertEquals(1e-2, gases.overhead()[METHANE], 1e-8);
        assertEquals(135, gases.milligrams(AMMONIA), 5);

        var sized = solve(reference(3).copy().diameter(1.2).build());
        assertTrue(sized.path().endsWith("/hyd"), sized.path());
        assertTrue(sized.result().trayHydraulics().orElseThrow().maximumFloodFraction() < 1);
        assertEquals(133, sized.milligrams(AMMONIA), 5);

        var drawn = solve(reference(3).copy().specification(new V3ColumnSpecification.OrganicRefluxRatio(3)).build());
        assertTrue(drawn.result().streams().stream().anyMatch(stream -> stream.streamId().equals("distillate_liquid")));
        assertTrue(drawn.milligrams(AMMONIA) < 120);
    }

    /** The amine that a sour water carries, 1 mol in two million of its ammonia: it leaves with the bottoms and moves nothing else. */
    @Test
    void aTraceOfAmineMovesNothing() {
        double[] feed = {353, 6.57, 6.29, 0, 0};
        var clean = traced(feed);
        feed[4] = 3e-6;
        var traced = traced(feed);
        assertTrue(traced.result().acceptanceAudit().accepted());
        var a = clean.result().warmSeed().orElseThrow();
        var b = traced.result().warmSeed().orElseThrow();
        for (int c = 0; c < 3; c++) assertEquals(a.liquid()[11][c], b.liquid()[11][c], 3e-6, "no more than its own moles, component " + c);
        assertEquals(3e-6, b.liquid()[11][b.input().componentBasis().componentIds().indexOf("Methyldiethanolamine")], 1e-12);
    }

    private static V3ColumnOutcome.Success traced(double[] feed) {
        var ids = List.of("Water", "Ammonia", "HydrogenSulfide", "CarbonDioxide", "Methyldiethanolamine");
        var held = java.util.stream.IntStream.range(0, feed.length).filter(c -> feed[c] > 0).toArray();
        var input = reference(2.4);
        return assertInstanceOf(V3ColumnOutcome.Success.class, game(new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(),
                new V3ComponentBasis(Arrays.stream(held).mapToObj(ids::get).toList()), Arrays.stream(held).mapToDouble(c -> feed[c]).toArray(), 368.15, 10, 3, 1.6e5, 700,
                input.specifications(), List.of(), List.of(), List.of(), 1.4, 0, V3Chemistry.WATER), V3SolveControl.UNBOUNDED));
    }

    /** At 1.2 bar water of 105 °C is a vapour: the condenser returns all of it, and the column solves. */
    @Test
    void aFeedThatFlashesSolves() {
        for (double[] feed : new double[][] {moles(0.05, 1, 0.05, 0), moles(0.3, 0.2, 0, 0)}) {
            for (double bar : new double[] {1.2, 1.6}) assertCloses(solve(stripper(feed, 105, 10, bar, 3, V3Chemistry.WATER)));
        }
    }

    /**
     * The game's closure over trays, pressure, duty, strengths, carbon dioxide and feed temperature: 1,458 columns. Each is accepted,
     * or its reboiler cannot boil the feed. Left out of the lane ({@code tools/merge-lane/left-out.txt}); run by name when the seed or the model changes.
     */
    @Test
    void theGamesColdStartSolvesTheSweep() {
        var other = new ArrayList<String>();
        var classes = new TreeMap<String, Integer>();
        var iterations = new ArrayList<Integer>();
        int cases = 0;
        for (int trays : new int[] {6, 10, 16}) for (double bar : new double[] {1.2, 1.6, 3}) for (double megawatts : new double[] {2, 3, 4})
            for (double ammonia : new double[] {0.05, 0.3, 1}) for (double sulfide : new double[] {0.05, 0.2, 1}) for (double carbon : new double[] {0, 0.05})
                for (double celsius : new double[] {80, 95, 105}) {
                    cases++;
                    var outcome = V3ColumnCalculator.calculateWithStrategy(stripper(moles(ammonia, sulfide, carbon, 0), celsius, trays, bar, megawatts,
                            V3Chemistry.WATER), V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE, null, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
                    if (outcome instanceof V3ColumnOutcome.Failure failure) {
                        classes.merge(failure.code().name(), 1, Integer::sum);
                        if (failure.code() == V3SolverFailureCode.INFEASIBLE_SPECIFICATION) continue;
                        other.add(trays + " trays, " + bar + " bar, " + megawatts + " MW, " + ammonia + ", " + sulfide + ", " + carbon + " mol/kg, "
                                + celsius + " °C: " + failure.code() + " " + failure.summary());
                    } else {
                        classes.merge(outcome.diagnostics().solvePath(), 1, Integer::sum);
                        iterations.add(outcome.diagnostics().newtonIterations());
                    }
                }
        iterations.sort(null);
        System.out.println("C2b sweep: " + iterations.size() + " of " + cases + " accepted, median " + iterations.get(iterations.size() / 2) + " and at most "
                + iterations.getLast() + " Newton iterations, " + classes);
        assertTrue(other.isEmpty(), () -> String.join("\n", other));
    }

    /**
     * Two strippers at the edge, which the cold start alone does not find. At 3 bar 2 MW bring water of 80 °C to 127 °C, 6 K under its
     * boiling point: gas alone bubbles in the sump, and the condenser idles. At 1.2 bar water of 105 °C is steam: the condenser returns all
     * of it, and the sixteen trays strip the ammonia it dissolves. The first is reached from another duty and says so: its path, an event with the
     * duty it came from, and the iterations of the way; its own duty is the one asked. The second is reached from a column of fewer trays.
     */
    @Test
    void aStripperAtTheEdgeIsReachedFromAnotherDuty() {
        var barely = reached(stripper(moles(0.05, 0.05, 0.05, 0), 80, 6, 3, 2, V3Chemistry.WATER));
        assertEquals(127.4, barely.temperatures()[7] - 273.15, 0.1);
        assertEquals(4.20, Arrays.stream(barely.vapor()[7]).sum(), 0.1);
        assertEquals(V3CondenserPhaseBranch.VAPOR_ONLY, barely.branch());
        var solved = assertInstanceOf(V3ColumnOutcome.Success.class, game(stripper(moles(1, 0.2, 0, 0), 105, 16, 1.2, 2, V3Chemistry.WATER), V3SolveControl.UNBOUNDED));
        assertTrue(solved.diagnostics().solvePath().startsWith("cold/aqueous/stage-continuation"), solved.diagnostics().solvePath());
        var steam = solved.result().warmSeed().orElseThrow();
        assertEquals(V3CondenserPhaseBranch.TWO_PHASE, steam.branch());
        assertEquals(0.00848, steam.liquid()[17][AMMONIA] / steam.liquid()[17][WATER] / WATER_KG_PER_MOL, 0.0001);
    }

    private static V3NeuralSeed reached(V3ColumnInput input) {
        var success = assertInstanceOf(V3ColumnOutcome.Success.class, game(input, V3SolveControl.UNBOUNDED));
        var diagnostics = success.diagnostics();
        assertTrue(diagnostics.solvePath().startsWith("cold/aqueous/duty-continuation"), diagnostics.solvePath());
        assertEquals(1, diagnostics.events().stream().filter(event -> event.matches(".*reached from the same column on (4\\.000|0\\.6000) MW of reboiler duty")).count(),
                () -> diagnostics.events().toString());
        assertTrue(diagnostics.newtonIterations() > 50, "iterations " + diagnostics.newtonIterations());
        var seed = success.result().warmSeed().orElseThrow();
        assertEquals(2e6, V3ColumnCalculator.specValue(seed.input(), V3ColumnSpecification.ReboilerDuty.class));
        return seed;
    }

    private static V3ColumnOutcome game(V3ColumnInput input, V3SolveControl control) {
        return V3ColumnCalculator.calculateWithStrategy(input, control, V3SolveStrategy.AGGRESSIVE, null, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
    }

    /** A deadline in the start from another duty leaves the failure of the seeds, by type and with its text after the deadline's; one before it is the deadline. */
    @Test
    void aDeadlineInTheLastStartLeavesTheFailureThatIsKnown() {
        var input = stripper(moles(0.05, 0.05, 0.05, 0), 80, 6, 3, 2, V3Chemistry.WATER);
        var polls = new AtomicInteger();
        assertInstanceOf(V3ColumnOutcome.Success.class, game(input, polls::incrementAndGet));
        int all = polls.get();
        var failure = assertInstanceOf(V3ColumnOutcome.Failure.class, game(input, expiresAfter(all - 1)));
        assertEquals(V3SolverFailureCode.NONCONVERGENCE, failure.code());
        assertEquals("The last start ran out of time; a changed set point tries again. no admissible Armijo-reducing Newton or descent step", failure.summary());
        assertThrows(CancellationException.class, () -> game(input, expiresAfter(all / 20)));
    }

    private static V3SolveControl expiresAfter(int polls) {
        var left = new AtomicInteger(polls);
        return () -> { if (left.decrementAndGet() < 0) throw new CancellationException("deadline"); };
    }

    /** The chloride and the sodium of a sour water drift apart from one another: 1 % of either starts warm, a change of its size does not. */
    @Test
    void sourWaterWhoseSaltsDriftStartsWarm() {
        var seed = solve(reference(3).withChemistry(new V3Chemistry(0.01, 0.02, false))).result().warmSeed().orElseThrow();
        double[][] salts = {{0.0101, 0.02}, {0.01, 0.0198}, {0.02, 0.02}, {0.01, 0}, {0, 0.02}};
        for (int k = 0; k < salts.length; k++) {
            var outcome = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculateWithStrategy(
                    reference(3).withChemistry(new V3Chemistry(salts[k][0], salts[k][1], false)), V3SolveControl.UNBOUNDED, V3SolveStrategy.DRIFT_SPEC, seed,
                    V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
            assertEquals(k < 2, outcome.diagnostics().solvePath().startsWith("warm/"), salts[k][0] + ", " + salts[k][1] + ": " + outcome.diagnostics().solvePath());
        }
    }

    private static V3ColumnInput condensingAt(V3ColumnInput input, double celsius) {
        return input.copy().specification(new V3ColumnSpecification.CondenserOutletTemperature(273.15 + celsius)).build();
    }

    private static Solved solve(V3ColumnInput input) {
        var outcome = V3ColumnCalculator.calculateWithAcceptedProfile(input, V3SolveControl.UNBOUNDED, profile -> { });
        var success = assertInstanceOf(V3ColumnOutcome.Success.class, outcome, outcome::toString);
        var solved = new Solved(input, success.result(), success.result().warmSeed().orElseThrow(), success.diagnostics().solvePath());
        System.out.printf(Locale.ROOT, "C2b: %.1f MW, %s: bottoms %.4g mg/kg NH3, %.3g H2S, %.2f °C; overhead %.3f water, %.3f NH3, %.3f H2S; condenser %.3f MW; %d Newton iterations, %s%n",
                V3ColumnCalculator.specValue(input, V3ColumnSpecification.ReboilerDuty.class) / 1e6, input.chemistry(), solved.milligrams(AMMONIA),
                solved.milligrams(HYDROGEN_SULFIDE), solved.profile().temperatures()[input.stageCount() + 1] - 273.15, solved.share(WATER), solved.share(AMMONIA),
                solved.share(HYDROGEN_SULFIDE), success.result().dutyLedger().orElseThrow().condenserWatts() / 1e6, success.diagnostics().newtonIterations(), solved.path());
        return solved;
    }

    /** Accepted at the strict closure; every component and the energy close over the column. */
    private static void assertCloses(Solved solved) {
        var input = solved.input();
        var result = solved.result();
        assertTrue(result.acceptanceAudit().accepted());
        assertEquals(V3ConvergenceEvidence.MAXIMUM_LOG_FLOW_CHANGE, result.closureTolerance());
        assertEquals(List.of("overhead_vapor", "bottoms_liquid"), result.streams().stream().map(V3ColumnStreamProperties::streamId).toList());
        double[] feed = input.totalFeedFlowsMolPerSecond(), top = solved.overhead(), bottom = solved.bottoms();
        for (int c = 0; c < feed.length; c++) assertEquals(feed[c], top[c] + bottom[c], 1e-7 * feed[WATER], "component " + c);
        var ledger = result.dutyLedger().orElseThrow();
        var model = V3ColumnProperties.of(input);
        var workspace = model.newWorkspace();
        double out = 0;
        for (var stream : result.streams()) {
            boolean vapor = stream.streamId().equals("overhead_vapor");
            out += stream.molarFlowMolPerSecond() * model.molarEnthalpy(stream.temperatureKelvin(), stream.pressurePascal(), vapor ? top : bottom, vapor ? Root.VAPOR : Root.LIQUID, workspace);
        }
        double duty = V3ColumnCalculator.specValue(input, V3ColumnSpecification.ReboilerDuty.class);
        assertEquals(out, ledger.feedEnthalpyWatts() + duty + ledger.condenserWatts(), 1e-6 * Math.abs(ledger.feedEnthalpyWatts()), "the column's energy");
    }

    private static double total(double[] flows) { return java.util.Arrays.stream(flows).sum(); }
}
