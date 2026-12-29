package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * An ordinary column whose condenser's set temperature passes the dew point of its overhead, and a drum whose phase alone
 * refuses a converged column ({@link V3DrumAsSolved}, batch 2026-12-25-amine-absorption).
 */
class V3DrumAsSolvedTest {
    private static final String LIBRARY = "icheme:refinery";
    /** The top tray of the light column without reflux stands at 361.6 K, that of the naphtha column at 436.7 K. */
    private static final String LIGHT = "Propane 5 N-butane 20 N-pentane 40 crude_pc03 35",
            NAPHTHA = "Propane 2 N-butane 6 N-pentane 12 crude_pc01 20 crude_pc02 25 crude_pc03 20 crude_pc04 15";

    @Test void aCondenserAboveTheDewPointGivesGasAndNoReflux() {
        var result = in(LIGHT, () -> solved(light(370)));
        assertEquals(V3CondenserPhaseBranch.VAPOR_ONLY, result.problem().topology().condenserPhaseBranch());
        double gas = flow(result, "overhead_vapor"), bottoms = flow(result, "bottoms_liquid");
        assertEquals(0, flow(result, "distillate_liquid"), 0);
        assertEquals(100, gas + bottoms, 1e-5);
        assertEquals(62, gas, .1);
        assertTrue(warnings(result).stream().anyMatch(w -> w.contains("the condenser takes no duty at its set temperature of 96.9 °C") && w.contains("no reflux")), () -> "" + warnings(result));
        assertTrue(result.acceptanceAudit().accepted());
    }

    @Test void aCondenserJustUnderItCondensesAndRefluxes() {
        var result = in(LIGHT, () -> solved(light(361)));
        assertEquals(V3CondenserPhaseBranch.TWO_PHASE, result.problem().topology().condenserPhaseBranch());
        assertTrue(flow(result, "distillate_liquid") > .01, "distillate " + flow(result, "distillate_liquid"));
        assertEquals(List.of(), warnings(result));
    }

    /** Its next solve starts without reflux, and gets it back where the set temperature falls. */
    @Test void theColumnWithoutRefluxIsAStartOnBothSidesOfTheDewPoint() {
        in(LIGHT, () -> {
            var idle = solved(light(370));
            var hotter = solved(light(380), idle.warmSeed().orElseThrow());
            assertEquals(flow(idle, "overhead_vapor"), flow(hotter, "overhead_vapor"), 1e-6);
            var colder = solved(light(340), idle.warmSeed().orElseThrow());
            assertEquals(flow(solved(light(340)), "distillate_liquid"), flow(colder, "distillate_liquid"), 1e-4);
            return null;
        });
    }

    /**
     * Within 1.3 K under the dew point neither the column with reflux nor the change of its branch solves here. A total condenser converges, its liquid all gas
     * at equilibrium, and the column without reflux, of whose overhead 0.4 % would condense: the drum nearer to its flash stands.
     */
    @Test void ofTwoDrumsThatStandAsSolvedTheOneNearerToItsFlashStands() {
        var result = in(NAPHTHA, () -> solved(naphtha(436.2)));
        assertEquals(V3CondenserPhaseBranch.VAPOR_ONLY, result.problem().topology().condenserPhaseBranch());
        assertTrue(warnings(result).stream().anyMatch(w -> w.contains("stands without reflux") && w.contains("at equilibrium 0.39 % of it would condense")), () -> "" + warnings(result));
    }

    @Test void aConvergedPassStandsOnItsDrumAloneAndSaysWhatTheFlashFound() {
        in(NAPHTHA, () -> {
            var pass = overheated();
            var failed = pass.audit().checks().stream().filter(check -> !check.passed()).toList();
            assertEquals(1, failed.size(), failed::toString);
            assertTrue(failed.getFirst().hasFamily(V3AuditFamily.CONDENSER_PHASE));

            var stands = V3AttemptLoop.asSolved(pass);
            assertSame(pass.attempt(), stands.attempt());
            assertTrue(stands.audit().accepted());
            assertEquals(pass.audit().checks().stream().filter(check -> !check.hasFamily(V3AuditFamily.CONDENSER_PHASE)).toList(), stands.audit().checks());
            assertTrue(stands.audit().advisoryEvidence().stream().anyMatch(e -> e.contains("gas and liquid at 163.2 °C and 250 kPa: at equilibrium all of it would be gas")),
                    () -> "" + stands.audit().advisoryEvidence());

            var checks = new ArrayList<>(pass.audit().checks());
            checks.add(new V3AcceptanceAudit.Check("another", 1, 0, false, "a check of something else"));
            var other = new V3SolvePass(pass.attempt(), new V3AcceptanceAudit(checks), pass.feedMolarEnthalpyJoulesPerMol(), pass.solvePath(), pass.recoverySeed(),
                    pass.terminalStageCount(), pass.reachedRequestedProblem(), pass.attemptedRequestedProblem(), false, pass.solverEvents(), pass.prepared());
            assertSame(other, V3AttemptLoop.asSolved(other), "another failed check refuses as before");
            return null;
        });
    }

    @Test void onlyARefusalThatAnotherStartMayAnswerRunsAgain() {
        V3ColumnInput input = in(LIGHT, () -> light(340));
        var accepted = in(LIGHT, () -> solvedOutcome(light(340)));
        var runs = new AtomicInteger();
        assertSame(accepted, V3DrumAsSolved.within(null, () -> { runs.incrementAndGet(); return accepted; }));
        assertEquals(1, runs.get());

        var invalid = failure(V3SolverFailureCode.INVALID_INPUT);
        assertSame(invalid, V3DrumAsSolved.within(null, () -> { runs.incrementAndGet(); return V3DrumAsSolved.kept(input, invalid); }));
        assertEquals(2, runs.get());

        var stuck = failure(V3SolverFailureCode.NONCONVERGENCE);
        assertSame(accepted, V3DrumAsSolved.within(null, () -> {
            runs.incrementAndGet();
            if (!V3DrumAsSolved.second()) return V3DrumAsSolved.kept(input, stuck);
            assertSame(stuck, V3DrumAsSolved.failure(input));
            return accepted;
        }));
        assertEquals(4, runs.get());

        var late = assertInstanceOf(V3ColumnOutcome.Failure.class, V3DrumAsSolved.within(null, () -> {
            if (V3DrumAsSolved.second()) throw new CancellationException("a deadline");
            return V3DrumAsSolved.kept(input, stuck);
        }));
        assertEquals(stuck.code(), late.code());
        assertTrue(late.summary().startsWith("The last start ran out of time"), late.summary());
        assertFalse(V3DrumAsSolved.second(), "the scope is closed");
    }

    /** The naphtha column's column with reflux 0.4 K under the dew point, from the one without: it converges with no liquid left in its drum. */
    private static V3SolvePass overheated() {
        V3ColumnInput input = naphtha(436.3);
        var thermo = com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties.of(input);
        var idle = solved(naphtha(440)).warmSeed().orElseThrow();
        var problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE);
        return V3AttemptLoop.solveSingleProblem(problem, thermo, V3IdleCondenser.refluxed(input, idle, thermo).stateFor(problem), V3SolveControl.UNBOUNDED, "test",
                RungOptions.of(ContinuationJacobianPolicy.STAGE_LOCAL_BLOCKS, 128), V3SolvePolicy.OFF_FAST);
    }

    private static V3ColumnOutcome.Failure failure(V3SolverFailureCode code) {
        var d = in(LIGHT, () -> solvedOutcome(light(340))).diagnostics();
        return new V3ColumnOutcome.Failure(code, "a test's failure", d);
    }

    private static List<String> warnings(V3ColumnResult result) {
        return result.acceptanceAudit().advisoryEvidence().stream().filter(e -> e.startsWith("Warning: ")).toList();
    }

    private static double flow(V3ColumnResult result, String stream) {
        return result.streams().stream().filter(s -> s.streamId().equals(stream)).mapToDouble(s -> s.molarFlowMolPerSecond()).sum();
    }

    private static V3ColumnResult solved(V3ColumnInput input) {
        return solvedOutcome(input).result();
    }

    private static V3ColumnOutcome.Success solvedOutcome(V3ColumnInput input) {
        return assertInstanceOf(V3ColumnOutcome.Success.class, calculate(input, null));
    }

    private static V3ColumnResult solved(V3ColumnInput input, V3NeuralSeed warm) {
        return assertInstanceOf(V3ColumnOutcome.Success.class, calculate(input, warm)).result();
    }

    private static V3ColumnOutcome calculate(V3ColumnInput input, V3NeuralSeed warm) {
        return V3ColumnCalculator.calculateWithStrategy(input, V3SolveControl.UNBOUNDED, V3SolveStrategy.AGGRESSIVE, warm, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
    }

    private static V3ColumnInput light(double condenser) {
        return input(LIGHT, 350, 12, 6, 4e5, condenser, 2, 2.5e6);
    }

    private static V3ColumnInput naphtha(double condenser) {
        return input(NAPHTHA, 400, 16, 8, 2.5e5, condenser, 1.5, 3e6);
    }

    private static V3ColumnInput input(String feed, double feedKelvin, int trays, int feedTray, double pressure, double condenser, double reflux, double duty) {
        var rates = new LinkedHashMap<String, Double>();
        String[] words = feed.split(" ");
        for (int i = 0; i < words.length; i += 2) rates.put(words[i], Double.parseDouble(words[i + 1]));
        var basis = V3PengRobinsonThermo.fromRegisteredPackage(LIBRARY).componentBasis();
        return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, LIBRARY, LIBRARY, basis, basis.componentIds().stream().mapToDouble(rates::get).toArray(), feedKelvin, trays, feedTray,
                pressure, 700, List.of(new V3ColumnSpecification.CondenserOutletTemperature(condenser), new V3ColumnSpecification.OrganicRefluxRatio(reflux),
                new V3ColumnSpecification.ReboilerDuty(duty)), List.of(), List.of(), List.of(), 2);
    }

    private static <T> T in(String feed, Supplier<T> body) {
        var ids = new ArrayList<String>();
        String[] words = feed.split(" ");
        for (int i = 0; i < words.length; i += 2) ids.add(words[i]);
        return MaterialRuntime.with(MaterialCatalog.bundled().restrict(LIBRARY, ids), LIBRARY, body);
    }
}
