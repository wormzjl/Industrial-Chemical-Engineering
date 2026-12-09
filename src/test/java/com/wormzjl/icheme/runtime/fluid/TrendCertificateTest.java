package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.TagPlan;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The slow-drift plan's trend certificates (T1, documentation/2026-12-09-reservoir-vessel-cost/SLOW_DRIFT_PLAN.md), on its
 * step 0 probe: a rigid liquid-full live-oil vessel drained at about 1.6 kg/s to a void, run through a real
 * {@link IslandCoordinator} on time factor 4 and a 5 s cadence under {@link CertificatePolicy#defaults()}. Tests (a) to (e):
 * (a) the depleting vessel on a regulating valve certifies with the horizon its summaries give (B_inv / d_inv); (b) the
 * fixed-opening variant certifies with d_flow in the horizon; (c) a transient with d_state above B_state is refused with
 * the state-budget text; (d) a replay conserves exactly; (e) a revalidating slice renews in one solved interval. It prints
 * one line per certificate and per island.
 */
class TrendCertificateTest {
    private static final Runnable NOOP = () -> {};
    private static final SimulationTime FACTOR = SimulationTime.of(4);
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery")
            .on(List.of("Methane", "crude_pc05", "crude_pc11")).withTime(FACTOR);
    private static final double T = 360, P = 25e6, P_VOID = 1e6, TARGET = 1.6;
    private static final int CADENCE = 100;
    private static final long ISLAND = 1, VESSEL = 1, VOID = 2, PIPE = 10;
    private static final UUID SENSOR = new UUID(5, 1);
    private static final PipeResistance.Geometry LINE = new PipeResistance.Geometry(10, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0, 1);
    private static final int METHANE = MODEL.components().indexOf("Methane"), PC05 = MODEL.components().indexOf("crude_pc05"), PC11 = MODEL.components().indexOf("crude_pc11");
    private static final double[] MW = MODEL.molecularWeights();
    private static final List<String> COMPOUNDS = List.of("Methane", "crude_pc05", "crude_pc11");
    /** The live oil per cubic metre of liquid at T, P: crude_pc05 and crude_pc11 at 3:1 by mass, with the most methane that keeps the bubble point at or below 0.8 P. */
    private static final double[] LIVE_OIL;
    private static final double METHANE_FRACTION, BUBBLE;
    static {
        double[] chosen = null; double fraction = 0, bubble = 0;
        for (double x : new double[]{.40, .35, .30, .25, .20, .15, .10}) {
            var n = new double[MW.length];
            n[PC05] = 600 / MW[PC05]; n[PC11] = 200 / MW[PC11];
            double oil = n[PC05] + n[PC11];
            n[METHANE] = oil * x / (1 - x);
            double b = bubble(T, n);
            if (b <= .8 * P) { chosen = n; fraction = x; bubble = b; break; }
        }
        if (chosen == null) throw new IllegalStateException("no live oil stays liquid at 0.8 P");
        LIVE_OIL = scaled(chosen, 1); METHANE_FRACTION = fraction; BUBBLE = bubble;
    }

    @BeforeEach void count() { SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true; FluidRuntimeDiagnostics.reset(); FluidRuntimeDiagnostics.ENABLED = true; }
    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); FluidRuntimeDiagnostics.ENABLED = false; FluidRuntimeDiagnostics.reset(); }

    // ---------------- islands ----------------

    /**
     * (a), (d), (e): every volume certifies with floor(B_inv / d_inv) intervals (d_inv measured 1.001e-7, 2.003e-8, 2.003e-9,
     * 2.0028e-10 in step 0) and renews in one solved interval. Before T1: A and B never certified, C and D had 14 and 149.
     */
    @Test void islandOneRegulatingValve() {
        var valve = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, TARGET, SENSOR, 1);
        double[] volumes = {4e5, 2e6, 2e7, 2e8}; long[] horizons = {9, 49, 499, 4_993};
        for (int k = 0; k < volumes.length; k++) {
            var run = new Probe("1 regulating " + label(volumes[k])).run(graph(vessel(volumes[k]), LINE, valve), 300, 4_000_000);
            run.report();
            run.assertCommon();
            run.assertStiffness();
            run.assertRenewals(horizons[k]);
        }
    }

    /**
     * (b): the fixed line's flow falls with the pressure, 0.536 dP/P per interval. At 4e5 m3 the pipe moves 1.0e-7 of the
     * vessel per interval, above tol, so d_flow (1.79e-6) enters the horizon (B_flow / d_flow = 55) but B_inv still limits; at
     * 2e8 m3 it is quiet and sets none.
     */
    @Test void islandTwoFixedOpening() {
        var line = fixedLine();
        double[] volumes = {4e5, 2e8}; long[] horizons = {9, 4_993};
        for (int k = 0; k < volumes.length; k++) {
            var run = new Probe("2 fixed opening " + label(volumes[k])).run(graph(vessel(volumes[k]), line, new FlowControl.Passive()), 300, 4_000_000);
            run.report();
            run.assertCommon();
            run.assertRenewals(horizons[k]);
            if (k == 0) run.assertRestores();
            var certified = run.coordinator.observe(ISLAND).certificate().orElseThrow();
            double flowDrift = certified.saved().orElseThrow().flowDrift();
            if (k == 0) assertEquals(1.79e-6, flowDrift, .02e-6, "d_flow of the fixed line at 4e5 m3");
            else assertEquals(0, flowDrift, "a quiet pipe sets no d_flow");
        }
    }

    /**
     * (c): a transient whose pressure moves 5e-4 in one interval while its inventory moves 1e-9 is refused with the state
     * budget's text, and its d_inv alone would allow 1,000 intervals. The interval is built by hand: no liquid-full vessel
     * drifts in pressure without its inventory (K/P = 33), so the case is the restated vessel's pressure fall.
     */
    @Test void aTransientAboveTheStateBudgetIsRefused() {
        var before = vessel(1e3);
        var low = unit(T, P * (1 - 5e-4), 1e3);
        var inventory = before.inventory(); var moles = inventory.moles();
        for (int c = 0; c < moles.length; c++) moles[c] *= 1 - 1e-9;
        var after = new PassiveNetwork.Reservoir(VESSEL, 0, low, NodeKind.RESERVOIR, inventory.with(moles, inventory.internalEnergy() * (1 - 1e-9), inventory.solids()));
        var result = new PassiveIntervalSolver.Result(new PassiveNetwork(List.of(after), List.of()), 20, new double[0], 3, 0, 0, List.of(), Map.of(), List.of(), new double[0], new double[0], List.of());
        var summary = new IslandCertificate.Summary(new IslandCertificate.Interval(0, CADENCE, new PassiveNetwork(List.of(before), List.of()), result), MODEL);
        assertEquals(1e-9, summary.inventoryDrift(), 1e-11);
        assertEquals(5e-4, summary.stateChange, 1e-5);
        var issued = IslandCertificate.issue(summary, CertificatePolicy.defaults());
        assertNull(issued.certificate());
        assertTrue(issued.refusal().endsWith("per interval exceeds the state budget"), issued.refusal());
        System.out.println("SLOW_DRIFT transient: " + issued.refusal());
        var policy = CertificatePolicy.defaults();
        long inventoryLimit = (long) Math.floor(policy.inventoryBudget() / summary.inventoryDrift());
        // B_state sets the horizon: the pressure moves 2e-6 per interval (B_state / d_state about 50, below B_inv / d_inv 1,000).
        var slow = falling(2e-6);
        long stateLimit = (long) Math.floor(policy.stateBudget() / slow.stateChange);
        assertTrue(stateLimit < inventoryLimit);
        assertEquals(stateLimit, horizon(IslandCertificate.issue(slow, policy)), "B_state / d_state sets the horizon");
        // B_flow sets it: no state drift, d_flow 1e-5 (B_flow / d_flow 10).
        var still = falling(0);
        assertEquals(0, still.stateChange);
        assertEquals((long) Math.floor(policy.flowBudget() / 1e-5), horizon(IslandCertificate.issue(still, policy, 1e-5)), "B_flow / d_flow sets the horizon");
        // A flow drift above B_flow is refused with the flow budget's text.
        var loud = IslandCertificate.issue(still, policy, 2e-4);
        assertNull(loud.certificate());
        assertTrue(loud.refusal().endsWith("per interval exceeds the flow budget"), loud.refusal());
    }
    /** A 1,000 m3 vessel's hand-built interval: its inventory falls 1e-9, its pressure by {@code fall} of itself. */
    private static IslandCertificate.Summary falling(double fall) {
        var before = vessel(1e3);
        var end = fall == 0 ? before.state() : unit(T, P * (1 - fall), 1e3);
        var inventory = before.inventory(); var moles = inventory.moles();
        for (int c = 0; c < moles.length; c++) moles[c] *= 1 - 1e-9;
        var after = new PassiveNetwork.Reservoir(VESSEL, 0, end, NodeKind.RESERVOIR, inventory.with(moles, inventory.internalEnergy() * (1 - 1e-9), inventory.solids()));
        var result = new PassiveIntervalSolver.Result(new PassiveNetwork(List.of(after), List.of()), 20, new double[0], 3, 0, 0, List.of(), Map.of(), List.of(), new double[0], new double[0], List.of());
        return new IslandCertificate.Summary(new IslandCertificate.Interval(0, CADENCE, new PassiveNetwork(List.of(before), List.of()), result), MODEL);
    }
    private static long horizon(IslandCertificate.Result issued) {
        assertNotNull(issued.certificate(), issued.refusal());
        return (issued.certificate().horizonTick() - issued.certificate().baseTick()) / CADENCE;
    }

    /**
     * The trend breaks inside a horizon, with no input changed: the 4e5 m3 vessel starts 330 Pa above its bubble point
     * and its pressure falls about 55 Pa per interval. It certifies on liquid-full intervals (horizon 9), but over the
     * replay the real pressure passes the bubble point, so the revalidating slice starts from a refresh that holds gas.
     * The slice does not continue the certified interval: it is refused ("revalidation: ..."), the certificate ends, and
     * the island qualifies again from a fresh streak.
     */
    @Test void aRevalidationAcrossTheBubblePointIsRefusedAndStartsAFreshStreak() {
        var valve = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, TARGET, SENSOR, 1);
        var probe = new Probe("bubble crossing"); probe.everyRow = true;
        var run = probe.run(graph(vessel(4e5, BUBBLE + 330), LINE, valve), 30, 10_000);
        run.report();
        int at = -1;
        for (int i = 0; i < run.rows.size(); i++) if (run.rows.get(i).revalidation()) { at = i; break; }
        assertTrue(at > 0, "a horizon was reached");
        var revalidation = run.rows.get(at);
        assertTrue(run.rows.get(1).outcome().startsWith("certified"), run.rows.get(1).outcome());
        assertEquals(0, run.rows.get(1).phases() & 1, "certified liquid-full");
        assertTrue(revalidation.outcome().startsWith("revalidation: "), revalidation.outcome());
        assertTrue(revalidation.outcome().contains("a phase appeared or disappeared"), revalidation.outcome());
        assertNotEquals(0, revalidation.phases() & 1, "the slice holds gas");
        // A fresh streak: the next interval is compared with the revalidating one (refused, its start held no gas), the one
        // after certifies anew, two-phase; its certificate's since is its own base, not the first certificate's.
        assertTrue(run.rows.size() > at + 2, "the island solves on after the refusal");
        var next = run.rows.get(at + 1); var fresh = run.rows.get(at + 2);
        assertFalse(next.revalidation()); assertFalse(fresh.revalidation());
        assertEquals("a phase appeared or disappeared", next.outcome());
        assertTrue(fresh.outcome().startsWith("certified"), fresh.outcome());
        assertEquals(fresh.endTick(), run.coordinator.observe(ISLAND).certificate().orElseThrow().sinceTick(), "certified since the fresh streak's end");
        System.out.println("SLOW_DRIFT bubble crossing: revalidation at " + revalidation.endTick() + " " + revalidation.outcome() + "; next " + next.outcome() + "; then " + fresh.outcome());
    }

    @Test void islandThreeGeneratorControl() {
        var valve = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, TARGET, SENSOR, 1);
        var generator = new PassiveNetwork.Reservoir(VESSEL, 0, unit(T, P, 1), NodeKind.GENERATOR);
        // No finite node: d = 0 and the horizon is K_max (17,280 intervals, 1.7 million ticks); stop after the first certificate and a replay.
        var run = new Probe("3 generator").run(graph(generator, LINE, valve), 300, 20_000);
        run.report();
        run.assertCommon();
        // Measured 2026-12-09: certified after its second solved interval, with the K_max horizon.
        assertEquals(2, run.rows.size());
        assertEquals(17_280, run.rows.get(1).horizonIntervals());
    }

    // ---------------- the probe ----------------

    /** One solved interval as the probe saw it. */
    private record Row(long startTick, long endTick, boolean revalidation, double dInv, double stateChange, double drift, double evidenceDrift,
                       IslandCertificate.Stationarity stationarity, String outcome, long horizonIntervals, long newtonSolves, long newtonIterations,
                       long residualEvaluations, int accepted, int rejected, String rejections, double flow, double pressure, int phases, double seconds) {}

    /** A coordinator on its own epoch, on factor 4, whose worker solves each admitted slice at once, recording each solve. */
    private static final class Probe {
        final String name; final long[] epoch = {0};
        final Map<Long, IslandCoordinator.Attempt> attempts = new LinkedHashMap<>();
        final Map<Long, ProcessSolveJobs.FluidIslandCommand> commands = new HashMap<>();
        final List<IslandCoordinator.Snapshot> replayed = new ArrayList<>();
        final List<Row> rows = new ArrayList<>();
        final IslandCoordinator coordinator; long requests;
        PassiveNetwork start; double kAcoustic, kDifference, bubble;
        /** The ledger check over one replayed span: the largest |stock change - crossed| per component and energy, relative to the scale it is held to. */
        double ledgerError = Double.NaN; String ledger = "none";
        /** Print every solved interval, not one line per certificate. */
        boolean everyRow;
        long certificates, renewals, revalidations, seenWakes = FluidRuntimeDiagnostics.certificateWakes.sum();

        Probe(String name) {
            this.name = name;
            coordinator = new IslandCoordinator(new IslandCoordinator.Dispatcher() {
                public int availableWorkers() { return 64 - attempts.size(); }
                public long nextRequestId() { return ++requests; }
                public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) { attempts.put(attempt.slice().requestId(), attempt); commands.put(attempt.slice().requestId(), command); return true; }
                public void cancel(long request) { throw new AssertionError("no deadlines here"); }
            }, changed -> {}, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, CADENCE, CertificatePolicy.defaults(), FACTOR), () -> epoch[0]);
            coordinator.onReplayed(replayed::addAll);
        }

        Probe run(PassiveNetwork graph, int maxSolved, long maxTicks) {
            start = graph;
            var node = graph.reservoirs().get(0);
            if (node.kind() == NodeKind.RESERVOIR) {
                kAcoustic = kOverPAcoustic(node.state()); kDifference = kOverPDifference(node.state());
            } else { kAcoustic = kDifference = Double.NaN; }
            coordinator.register(new IslandCoordinator.Snapshot(ISLAND, 0, graph, new IslandClock.Snapshot(epoch[0], epoch[0], 0, CADENCE), Optional.empty(), "READY"), MODEL);
            boolean finite = node.kind() == NodeKind.RESERVOIR;
            while (rows.size() < maxSolved && epoch[0] < maxTicks) {
                tick();
                // Three horizons: the first certificate and three more after it (renewed or re-issued).
                if (certificates >= 4) break;
                var certified = coordinator.observe(ISLAND).certificate();
                if (certified.isPresent() && ledger.equals("none")) {
                    var c = certified.orElseThrow();
                    if (c.horizonTick() - c.baseTick() >= 3 * CADENCE) ledgerCheck(c, finite);
                    if (!finite) break;
                }
            }
            return this;
        }
        void tick() { epoch[0]++; coordinator.tick(); drain(); }
        void drain() {
            while (!attempts.isEmpty()) {
                for (long request : List.copyOf(attempts.keySet())) {
                    var attempt = attempts.remove(request); var command = commands.remove(request);
                    // The slice a horizon wake dispatched (its status is SOLVING by now): the first solve after a wake.
                    long wakes = FluidRuntimeDiagnostics.certificateWakes.sum();
                    boolean revalidation = wakes != seenWakes; seenWakes = wakes;
                    long s0 = SolverDiagnostics.newtonSolves.sum(), i0 = SolverDiagnostics.newtonIterations.sum(), r0 = SolverDiagnostics.residualEvaluations.sum();
                    var solved = (ProcessSolveJobs.FluidIslandSolveResult) command.solve(FluidTestSupport.NEVER);
                    long s = SolverDiagnostics.newtonSolves.sum() - s0, i = SolverDiagnostics.newtonIterations.sum() - i0, r = SolverDiagnostics.residualEvaluations.sum() - r0;
                    // What qualify compares from: the island's graph when the round closes (for a revalidating slice, the replayed graph).
                    var before = coordinator.observe(ISLAND).graph();
                    coordinator.completed(attempt, Optional.of(solved));
                    // The round closes, and qualify runs, in the pump (closeRound); the next slice is dispatched there too, not yet solved.
                    coordinator.pump();
                    var result = solved.candidate().orElseThrow(() -> new AssertionError(name + ": slice refused: " + solved.detail()));
                    var summary = new IslandCertificate.Summary(new IslandCertificate.Interval(attempt.slice().startTick(), attempt.slice().endTick(), before, result), MODEL);
                    var evidence = coordinator.certificationEvidence(ISLAND);
                    if (evidence != null && evidence.endTick() != attempt.slice().endTick()) throw new AssertionError(name + ": the evidence is not this interval's: " + evidence.endTick());
                    var stored = coordinator.observe(ISLAND);
                    String outcome; long horizon = -1;
                    var certificate = stored.certificate();
                    if (certificate.isPresent() && certificate.orElseThrow().baseTick() == attempt.slice().endTick()) {
                        var c = certificate.orElseThrow(); horizon = (c.horizonTick() - c.baseTick()) / CADENCE;
                        certificates++; if (revalidation) renewals++;
                        outcome = (revalidation ? "renewed" : "certified") + ", horizon " + horizon + " intervals";
                    } else outcome = String.valueOf(coordinator.certificationRefusal(ISLAND));
                    if (revalidation) revalidations++;
                    var vessel = result.graph().reservoirs().get(0);
                    rows.add(new Row(attempt.slice().startTick(), attempt.slice().endTick(), revalidation, inventoryDrift(summary), summary.stateChange, summary.drift(),
                            evidence == null ? Double.NaN : evidence.drift(), evidence == null ? null : evidence.stationarity(), outcome, horizon, s, i, r,
                            result.acceptedSubsteps(), result.rejectedSubsteps(), result.rejectionReasons().toString(),
                            result.averageMassFlows()[0], vessel.state().pressure(), summary.phases[0], result.advancedSeconds()));
                }
                coordinator.pump();
            }
        }
        /** Replays from the base to 2.5 intervals on and checks the finite stock against what crossed the boundaries. */
        void ledgerCheck(IslandCoordinator.Certified certified, boolean finite) {
            var saved = certified.saved().orElseThrow();
            var base = saved.interval().result().graph();
            long target = saved.baseTick() + CADENCE * 5 / 2;
            if (epoch[0] >= target) return;
            var initial = stock(base); int from = replayed.size();
            while (epoch[0] < target) { epoch[0]++; coordinator.tick(); if (!attempts.isEmpty()) throw new AssertionError(name + ": a solve inside a certificate"); }
            var now = coordinator.snapshot(ISLAND);
            assertEquals(target, now.clock().committedTick(), name + ": materialised to the target");
            var after = stock(now.graph()); int components = MW.length;
            var crossed = new double[components + 1]; var through = new double[components + 1];
            for (var snapshot : replayed.subList(from, replayed.size())) for (var boundary : snapshot.lastResult().orElseThrow().boundaries()) {
                var n = boundary.moles();
                for (int c = 0; c < n.length; c++) { crossed[c] += n[c]; through[c] += Math.abs(n[c]); }
                crossed[components] += boundary.totalEnergyJoule(); through[components] += Math.abs(boundary.totalEnergyJoule());
            }
            double worst = 0;
            for (int c = 0; c <= components; c++) {
                double scale = 1e-12 * Math.max(Math.max(Math.abs(initial[c]), through[c]), 1);
                worst = Math.max(worst, Math.abs(after[c] - initial[c] - crossed[c]) / scale);
            }
            assertTrue(through[METHANE] > 0, name + ": the replayed span booked a crossing");
            ledgerError = worst;
            ledger = String.format(Locale.ROOT, "replayed %d to %d (%s): largest |stock change - crossed| %.3g of its 1e-12 scale; %s crossed %.6g mol (%.6g mol through the boundaries)", saved.baseTick(), target,
                    finite ? "vessel" : "no finite node", worst, finite ? "vessel" : "generator and void", crossed[METHANE], through[METHANE]);
        }

        void report() {
            var out = new StringBuilder();
            out.append(String.format(Locale.ROOT, "SLOW_DRIFT island %s: live oil %.2f methane by mole, bubble %.4g Pa at %.1f K; K/P acoustic %.4g, finite difference %.4g; start mass %.4g kg%n",
                    name, METHANE_FRACTION, BUBBLE, T, kAcoustic, kDifference, mass(start.reservoirs().get(0))));
            out.append("SLOW_DRIFT   tick | reval | d_inv | stateChange | drift (mine / evidence) | stat: state component energy flow flowChange flowMoves | q kg/s | P Pa | solves iters residuals | steps accepted/rejected [reasons] | outcome\n");
            for (var r : rows) {
                if (!everyRow && r.horizonIntervals() < 0 && !r.revalidation() && r.endTick() > 2 * CADENCE) continue;
                var st = r.stationarity();
                out.append(String.format(Locale.ROOT, "SLOW_DRIFT   %d-%d | %s | %.3e | %.3e | %.3e / %.3e | %s | %.6f | %.8e | %d %d %d | %d/%d %s | %s%n",
                        r.startTick(), r.endTick(), r.revalidation() ? "R" : "-", r.dInv(), r.stateChange(), r.drift(), r.evidenceDrift(),
                        st == null ? "none" : String.format(Locale.ROOT, "%.3e %.3e %.3e %.3e %.3e %.3e d_flow %.3e%s", st.state(), st.component(), st.energy(), st.flow(), st.flowChange(), st.flowMoves(), st.flowDrift(), st.discrete() == null ? "" : " [" + st.discrete() + "]"),
                        r.flow(), r.pressure(), r.newtonSolves(), r.newtonIterations(), r.residualEvaluations(), r.accepted(), r.rejected(), r.rejections(), r.outcome()));
            }
            long committed = coordinator.observe(ISLAND).clock().committedTick();
            long replayedIntervals = committed / CADENCE - rows.size();
            double solves = 0, iterations = 0, residuals = 0;
            for (var r : rows) { solves += r.newtonSolves(); iterations += r.newtonIterations(); residuals += r.residualEvaluations(); }
            int n = Math.max(rows.size(), 1);
            out.append(String.format(Locale.ROOT, "SLOW_DRIFT island %s totals: committed tick %d, %d solved and %d replayed intervals, %d certificates (%d renewals, %d revalidations), solved per horizon %s; mean per solved interval: %.2f Newton solves, %.2f iterations, %.2f residual evaluations; ledger %s%n",
                    name, committed, rows.size(), replayedIntervals, certificates, renewals, revalidations, solvedPerHorizon(), solves / n, iterations / n, residuals / n, ledger));
            System.out.print(out);
        }
        /** The solved intervals between consecutive certificates (a horizon's renewal cost), as a list. */
        String solvedPerHorizon() {
            var counts = new ArrayList<Integer>(); int since = -1;
            for (var r : rows) {
                if (since >= 0) since++;
                if (r.horizonIntervals() >= 0) { if (since >= 0) counts.add(since); since = 0; }
            }
            return counts.toString();
        }
        /**
         * T1: the island certifies at its second interval and every horizon renews in the one revalidating slice, with the
         * same horizon; the slice reads its own state drift (its start refresh), not the replayed span's.
         */
        void assertRenewals(long horizon) {
            assertEquals(4, certificates, name + ": the first certificate and three renewals");
            assertEquals(3, renewals, name + ": every revalidation renews");
            assertEquals(3, revalidations, name);
            assertEquals("[1, 1, 1]", solvedPerHorizon(), name + ": solved intervals per horizon");
            assertEquals(2, rows.get(1).endTick() / CADENCE, name + ": certified at the second interval");
            Row certified = null;
            for (var r : rows) {
                if (r.horizonIntervals() >= 0) {
                    assertEquals(horizon, r.horizonIntervals(), name + ": horizon at " + r.endTick());
                    // (a): the horizon is the one the interval's own summary gives, B_inv / d_inv (B_inv limits every case here).
                    double quotient = CertificatePolicy.defaults().inventoryBudget() / r.dInv();
                    assertEquals((long) Math.floor(quotient), r.horizonIntervals(), name + ": floor(B_inv / d_inv) at " + r.endTick());
                    if (!r.revalidation()) { certified = r; System.out.printf(Locale.ROOT, "SLOW_DRIFT %s horizon: d_inv %.12e, B_inv / d_inv %.6f%n", name, r.dInv(), quotient); }
                }
                if (r.revalidation()) {
                    assertTrue(r.outcome().startsWith("renewed"), name + " at " + r.endTick() + ": " + r.outcome());
                    assertEquals(certified.stateChange(), r.stateChange(), .01 * certified.stateChange(), name + ": the revalidating slice reads one interval's drift");
                }
            }
        }
        /**
         * Measured 2026-12-09: K/P of the live oil is 31.1 read from the model's acoustic bound and 33.1 by the finite
         * difference, and each interval's pressure drift is the finite difference's K/P times its inventory drift.
         */
        void assertStiffness() {
            assertEquals(31.12, kAcoustic, .05, name + ": K/P from the acoustic bound");
            assertEquals(33.09, kDifference, .05, name + ": K/P by the finite difference");
            for (var r : rows) assertEquals(kDifference, r.stateChange() / r.dInv(), .02 * kDifference, name + ": d_state / d_inv at " + r.endTick());
        }
        /**
         * A drifting certificate survives a save: the island, certified on a renewed base (a revalidating slice whose start
         * graph is the replay's, its states stale) with a flow drift, is encoded, decoded and registered in a fresh coordinator,
         * which restores the certificate with the same horizon (restore re-derives it from the saved start states and d_flow).
         */
        void assertRestores() {
            var stored = coordinator.snapshot(ISLAND);
            var saved = stored.certificate().orElseThrow().saved().orElseThrow();
            assertTrue(saved.flowDrift() > 0, name + ": the certificate has a flow drift");
            assertTrue(saved.interval().result().startStates().length > 0, name + ": its interval has start states");
            var entry = new FluidCheckpointCodec.IslandEntry("minecraft:overworld", "icheme:refinery", COMPOUNDS, stored);
            var image = FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(entry)), key -> MODEL);
            var loaded = FluidCheckpointCodec.decode(image, key -> MODEL).islands().getFirst().snapshot();
            var reloaded = loaded.certificate().orElseThrow().saved().orElseThrow();
            assertEquals(saved.flowDrift(), reloaded.flowDrift(), 0, name + ": d_flow saved");
            assertArrayEquals(saved.interval().result().startStates(), reloaded.interval().result().startStates(), 0, name + ": start states saved");
            var fresh = new Probe(name + " reloaded"); fresh.epoch[0] = loaded.clock().onlineTick();
            long restoredBefore = FluidRuntimeDiagnostics.certificatesRestored.sum();
            fresh.coordinator.register(loaded, MODEL);
            var restored = fresh.coordinator.observe(ISLAND).certificate();
            assertTrue(restored.isPresent(), name + ": restored, not discarded: " + fresh.coordinator.certificationRefusal(ISLAND));
            assertEquals(1, FluidRuntimeDiagnostics.certificatesRestored.sum() - restoredBefore, name + ": counted as restored");
            assertEquals(saved.horizonTick(), restored.orElseThrow().horizonTick(), name + ": the same horizon");
            System.out.printf(Locale.ROOT, "SLOW_DRIFT %s: saved and restored at base %d, horizon %d, d_flow %.4e%n", name, saved.baseTick(), saved.horizonTick(), saved.flowDrift());
        }
        void assertCommon() {
            for (var r : rows) {
                assertEquals(20, r.seconds(), 0, name + ": an interval is 5 s of play at factor 4");
                if (start.reservoirs().get(0).kind() == NodeKind.RESERVOIR) assertEquals(0, r.phases() & 1, name + ": the vessel stays liquid-full at tick " + r.endTick());
                if (!Double.isNaN(r.evidenceDrift())) assertEquals(r.evidenceDrift(), r.drift(), 0, name + ": the probe's summary is the one qualify read");
            }
            if (!Double.isNaN(ledgerError)) assertTrue(ledgerError <= 1, name + ": replay conserves: " + ledger);
        }
    }

    // ---------------- fixtures ----------------

    private static String label(double v) { return String.format(Locale.ROOT, "%.0e m3", v); }
    private static PassiveNetwork graph(PassiveNetwork.Reservoir source, PipeResistance.Geometry line, FlowControl control) {
        var sink = new PassiveNetwork.Reservoir(VOID, 0, unit(T, P_VOID, 1), NodeKind.VOID);
        return new PassiveNetwork(List.of(source, sink), List.of(new PassiveNetwork.Pipe(PIPE, 0, 1, line, control)));
    }
    /** A rigid, liquid-full vessel of {@code v} m3 holding the live oil at T, P. */
    private static PassiveNetwork.Reservoir vessel(double v) { return vessel(v, P); }
    /** A rigid, liquid-full vessel of {@code v} m3 holding the live oil at T and {@code p}. */
    private static PassiveNetwork.Reservoir vessel(double v, double p) {
        var state = unit(T, p, v);
        assertFalse(gas(state), "liquid-full at the start");
        var plain = new PassiveNetwork.Reservoir(VESSEL, 0, state, NodeKind.RESERVOIR);
        var node = new PassiveNetwork.Reservoir(VESSEL, 0, state, NodeKind.RESERVOIR, plain.inventory().withRigid(true));
        assertTrue(node.inventory().rigid()); assertEquals(-node.inventory().volume(), node.inventory().wallCapacity());
        return node;
    }
    /**
     * A passive line of 10 mm bore sized for about 1.6 kg/s from the live oil at P to the void: its length scaled by
     * (q / 1.6)^2 over direct solves of the generator island.
     */
    private static PipeResistance.Geometry fixedLine() {
        double length = 20; double q = 0;
        var settings = PassiveIntervalSolver.Settings.defaults(FACTOR);
        for (int k = 0; k < 6; k++) {
            var line = new PipeResistance.Geometry(length, .01, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0, 1);
            var generator = new PassiveNetwork.Reservoir(VESSEL, 0, unit(T, P, 1), NodeKind.GENERATOR);
            var result = new PassiveIntervalSolver(MODEL).solve(graph(generator, line, new FlowControl.Passive()), 20, settings, NOOP, settings.initialStep(), Map.of(), Map.of(), TagPlan.EMPTY);
            q = result.averageMassFlows()[0];
            if (Math.abs(q / TARGET - 1) < .01) break;
            length *= (q / TARGET) * (q / TARGET);
        }
        System.out.printf(Locale.ROOT, "SLOW_DRIFT fixed line: 10 mm bore, %.4g m long, %.5f kg/s from the generator%n", length, q);
        assertEquals(TARGET, q, .05 * TARGET, "the fixed line passes about 1.6 kg/s");
        return new PipeResistance.Geometry(length, .01, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0, 1);
    }
    /** The live oil at {@code t}, {@code p} in {@code v} m3. */
    private static FluidThermodynamics.State unit(double t, double p, double v) {
        var n = LIVE_OIL.clone();
        var once = MODEL.flashTP(t, p, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] *= v / once.volume();
        return MODEL.flashTP(t, p, n, NOOP);
    }
    private static double[] scaled(double[] n, double v) {
        var once = MODEL.flashTP(T, P, n.clone(), NOOP); var out = n.clone();
        for (int c = 0; c < out.length; c++) out[c] *= v / once.volume();
        return out;
    }
    private static boolean gas(FluidThermodynamics.State s) { double n = 0; for (double v : s.vaporAmountsView()) n += v; return n > 0; }
    /** The pressure at which the TP flash of {@code n} at {@code t} first holds a gas, Pa (bisection in log P). */
    private static double bubble(double t, double[] n) {
        double lo = 1e4, hi = 5e7;
        if (!gas(MODEL.flashTP(t, lo, n, NOOP)) || gas(MODEL.flashTP(t, hi, n, NOOP))) return Double.POSITIVE_INFINITY;
        for (int i = 0; i < 60; i++) { double mid = Math.sqrt(lo * hi); if (gas(MODEL.flashTP(t, mid, n, NOOP))) lo = mid; else hi = mid; }
        return hi;
    }
    /** K/P = rho c^2 / P, c the model's isothermal acoustic bound. */
    private static double kOverPAcoustic(FluidThermodynamics.State s) {
        double c = MODEL.isothermalAcousticBound(s);
        return s.mass() / s.volume() * c * c / s.pressure();
    }
    /** K/P = -V dP/dV / P: the vessel restated with 1e-6 more moles at the same internal energy per mole and the same volume. */
    private static double kOverPDifference(FluidThermodynamics.State s) {
        double e = 1e-6; var n = s.totals().clone();
        for (int c = 0; c < n.length; c++) n[c] *= 1 + e;
        var r = MODEL.equilibriumAtVolume(s.temperature(), s.pressure(), s.internalEnergy() * (1 + e), s.volume(), n, NOOP);
        return (r.pressure() - s.pressure()) * (1 + e) / e / s.pressure();
    }
    /** The interval's largest relative component or energy change of a finite node: {@link IslandCertificate.Summary#drift} without the T and P term. */
    private static double inventoryDrift(IslandCertificate.Summary s) {
        double relative = 0;
        for (int n = 0; n < s.moles.length; n++) {
            if (s.moles[n] == null) continue; var node = s.after.reservoirs().get(n); var inventory = node.inventory().moles();
            if (s.energy[n] != 0) relative = Math.max(relative, Math.abs(s.energy[n]) / IslandCertificate.energyScale(node));
            for (int c = 0; c < inventory.length; c++) if (s.moles[n][c] != 0) relative = Math.max(relative, Math.abs(s.moles[n][c]) / inventory[c]);
        }
        return relative;
    }
    /** The finite nodes' moles per component, then their energy field. */
    private static double[] stock(PassiveNetwork graph) {
        var out = new double[MW.length + 1];
        for (var node : graph.reservoirs()) {
            if (node.kind() != NodeKind.RESERVOIR && !node.junction()) continue;
            var m = node.inventory().moles(); for (int c = 0; c < m.length; c++) out[c] += m[c];
            out[MW.length] += node.inventory().internalEnergy();
        }
        return out;
    }
    private static double mass(PassiveNetwork.Reservoir node) {
        double kg = 0; var m = node.inventory().moles();
        for (int c = 0; c < m.length; c++) kg += m[c] * MW[c];
        return kg;
    }
}
