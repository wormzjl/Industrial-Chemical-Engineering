package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.DataRangeNotices;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.aqueous.OneAmine;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * An amine's bound gas in a vessel (N1 of batch 2026-12-25-amine-absorption): at an interval's start the free water of a
 * vessel takes up acid gas, or gives it back, until the gas's fugacity is the law's over the liquid; one mole of amine and one
 * of gas against one of the bound compound, at the vessel's internal energy. Every vessel holds 1000 kg of solution.
 */
class BoundGasExchangeTest {
    private static final Runnable NOOP = () -> {};
    private static final String CO2 = "CarbonDioxide", H2S = "HydrogenSulfide", MEA = "Monoethanolamine", MDEA = "Methyldiethanolamine", DEA = "Diethanolamine", OIL = "crude_pc05";
    private static final FluidThermodynamics WHOLE = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery");
    private static final FluidThermodynamics MODEL = WHOLE.on(List.of("Nitrogen", CO2, H2S, MEA, MEA + CO2, MEA + H2S, MDEA, MDEA + CO2, MDEA + H2S, DEA, DEA + CO2, DEA + H2S, OIL));
    private static final double[] MASS = MODEL.molecularWeights();
    private static final int WATER = MASS.length - 1;

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }
    private static void countFromHere() { SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true; }

    // ---------------- fixtures ----------------

    private static int at(String id) { int k = MODEL.components().indexOf(id); assertTrue(k >= 0, id); return k; }
    private static double total(double[] n, String... ids) { double sum = 0; for (String id : ids) sum += n[at(id)]; return sum; }

    /** 1000 kg of solution at {@code weight} of {@code amine}, bound to {@code carbon} and {@code sulfur} mol per mol of it, with free gas. */
    private static double[] solution(String amine, double weight, double carbon, double sulfur, double carbonDioxide, double hydrogenSulfide, double nitrogen) {
        double[] n = new double[MASS.length];
        double a = 1000 * weight / MASS[at(amine)];
        n[WATER] = 1000 * (1 - weight) / MASS[WATER];
        n[at(amine)] = a * (1 - carbon - sulfur); n[at(amine + CO2)] = a * carbon; n[at(amine + H2S)] = a * sulfur;
        n[at(CO2)] = carbonDioxide; n[at(H2S)] = hydrogenSulfide; n[at("Nitrogen")] = nitrogen;
        return n;
    }
    /** A rigid vessel that {@code n} fills at {@code kelvin} and {@code pascal}. */
    private static PassiveNetwork vessel(double[] n, double kelvin, double pascal) {
        var state = MODEL.flashTP(kelvin, pascal, n, NOOP);
        var inventory = new PassiveNetwork.Reservoir(1, 0, state).inventory().withRigid(true);
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, inventory)), List.of());
    }
    private static PassiveNetwork.Reservoir only(PassiveNetwork graph) { return graph.reservoirs().getFirst(); }

    /** {@code graph} after an interval's start asked its vessel, with what the water said. */
    private static PassiveNetwork asked(PassiveNetwork graph, Runnable checkpoint) {
        var readings = WaterReadings.none(graph);
        return WaterReadings.on(SoluteExchange.exchange(graph, MODEL, checkpoint, readings).graph(), readings, MODEL);
    }

    /** The starts a vessel took to rest, each checked for its balances; the last one moved nothing. */
    private record Rested(PassiveNetwork graph, PassiveNetwork first, int exchanges) {}
    private static Rested rest(PassiveNetwork start, String amine) {
        double energy = only(start).inventory().internalEnergy(); double[] held = only(start).inventory().moles();
        PassiveNetwork graph = start, first = null;
        for (int i = 0; i < 12; i++) {
            var r = SoluteExchange.exchange(graph, MODEL, NOOP);
            assertTrue(r.converted() || SoluteExchange.pending(asked(graph, NOOP), MODEL).none(), "nothing is due where the start does nothing");
            if (!r.converted()) { assertSame(graph, r.graph()); assertTrue(r.boundaries().isEmpty()); return new Rested(graph, first, i); }
            assertEquals(1, r.boundaries().size());
            var b = r.boundaries().getFirst(); double mass = 0;
            assertEquals(ConservativeTransport.BoundaryTransfer.Kind.AQUEOUS, b.kind());
            assertEquals(0, b.totalEnergyJoule(), "no heat is booked: it is in the bound compound's enthalpy");
            for (int c = 0; c < MASS.length; c++) mass += b.moles()[c] * MASS[c];
            assertEquals(0, mass, 1e-10, "kg made of 1000 kg");
            double[] n = only(r.graph()).inventory().moles();
            for (String gas : List.of(CO2, H2S)) assertEquals(total(held, gas, amine + gas), total(n, gas, amine + gas), 1e-10, gas);
            assertEquals(total(held, amine, amine + CO2, amine + H2S), total(n, amine, amine + CO2, amine + H2S), 1e-10, amine);
            assertEquals(energy, only(r.graph()).inventory().internalEnergy(), 0, "the inventory keeps its internal energy");
            assertEquals(energy, only(r.graph()).state().internalEnergy(), 1e-8 * Math.abs(energy), "and its state is closed at it");
            graph = r.graph(); if (first == null) first = graph;
        }
        throw new AssertionError("the vessel does not rest");
    }
    /** Gas {@code gas}'s fugacity in the vessel over the law's for its liquid's own totals. */
    private static double overTheLaw(PassiveNetwork graph, String amine, String gas) {
        var node = only(graph); double[] n = node.inventory().moles(); double kg = SoluteExchange.freeWater(MODEL, node.state());
        double fugacity = n[at(gas)] * SoluteExchange.fugacityPerMole(MODEL, node.state(), at(gas));
        // The law's molecular gas joins the bound: found by substitution, since it is a small part of the total.
        var state = new OneAmine(amine); double carbon = n[at(amine + CO2)] / kg, sulfur = n[at(amine + H2S)] / kg, a = (node.state().amountsView(node.state().slot(FluidThermodynamics.AQUEOUS))[at(amine)] + total(n, amine + CO2, amine + H2S)) / kg;
        double free = 0, acid = 0;
        for (int i = 0; i < 60; i++) {
            state.solve(node.state().temperature(), a, carbon + free, sulfur + acid);
            free = state.carbonDioxide(); acid = state.hydrogenSulfide();
        }
        return fugacity / (gas.equals(CO2) ? state.carbonDioxidePascal() : state.hydrogenSulfidePascal());
    }

    // ---------------- the physics ----------------

    @Test void aLeanSolutionTakesUpItsCapAndWarms() {
        // 4911 mol of MEA at a loading of 0.2 under 400 mol of carbon dioxide: nearly all is taken, a loading of 0.2814.
        var start = vessel(solution(MEA, .3, .2, 0, 400, 0, 50), 313.15, 1.5e5);
        var rested = rest(start, MEA); var end = only(rested.graph()); double[] n = end.inventory().moles();
        double amine = 1000 * .3 / MASS[at(MEA)], bound = n[at(MEA + CO2)] - .2 * amine;
        assertEquals(.2 + (400 - n[at(CO2)]) / amine, n[at(MEA + CO2)] / amine, 1e-12, "the loading by balance");
        assertEquals(.2814, n[at(MEA + CO2)] / amine, 1e-4);
        // The floor, 1e-6 of 1382 mol bound, is up to 6e-3 of the 0.23 mol left.
        assertEquals(1, overTheLaw(rested.graph(), MEA, CO2), 6e-3);
        assertTrue(n[at(CO2)] < 1, "under 100 Pa is left: " + n[at(CO2)]);
        // The compound frees 81.6 kJ/mol at 40 C and 85 at 80 C; at a fixed volume the gas's RT, 2.6 kJ/mol, stays inside: 79.0.
        double p = end.state().pressure();
        double capacity = MODEL.flashTP(318.15, p, n, NOOP).enthalpy() - MODEL.flashTP(317.15, p, n, NOOP).enthalpy();
        double warmed = end.state().temperature() - 313.15;
        assertEquals(79.0e3, warmed * capacity / bound, 1e3, "J per mole bound");
        assertEquals(8.45, warmed, .1);
        assertTrue(rested.exchanges() <= 3, "starts: " + rested.exchanges());
    }

    @Test void aLargeCapDoesNotMakeTheVesselSwing() {
        // 20 kmol over the solution: a kelvin takes 0.002 of loading back and a unit of loading warms 104 K, a gain of 0.2.
        var rested = rest(vessel(solution(MEA, .3, 0, 0, 20_000, 0, 50), 313.15, 1.5e5), MEA);
        double first = only(rested.first()).inventory().moles()[at(MEA + CO2)], last = only(rested.graph()).inventory().moles()[at(MEA + CO2)];
        assertEquals(last, first, .02 * last, "the first start makes nearly the whole move");
        assertEquals(1, overTheLaw(rested.graph(), MEA, CO2), 1e-4);
        assertTrue(rested.exchanges() <= 5, "starts: " + rested.exchanges());
    }

    @Test void aRichSolutionInADrumGivesGasBackAndCools() {
        var start = vessel(solution(MEA, .3, .45, 0, 0, 0, 40), 373.15, 1.5e5);
        var rested = rest(start, MEA); double[] n = only(rested.graph()).inventory().moles();
        double before = only(start).inventory().moles()[at(MEA + CO2)];
        assertTrue(n[at(MEA + CO2)] < .97 * before && n[at(MEA + CO2)] > .95 * before, "bound " + n[at(MEA + CO2)] + " of " + before);
        assertEquals(1, overTheLaw(rested.graph(), MEA, CO2), 1e-5);
        double cooled = 373.15 - only(rested.graph()).state().temperature();
        assertEquals(1.6, cooled, .2);
        assertTrue(only(rested.graph()).state().pressure() > only(start).state().pressure(), "the gas raises the drum's pressure");
    }

    @Test void bothGasesShareTheAmine() {
        var rested = rest(vessel(solution(MDEA, .5, .1, .1, 300, 900, 100), 313.15, 5e5), MDEA); double[] n = only(rested.graph()).inventory().moles();
        for (String gas : List.of(CO2, H2S)) assertEquals(1, overTheLaw(rested.graph(), MDEA, gas), 1e-4, gas);
        double amine = 1000 * .5 / MASS[at(MDEA)];
        assertEquals(.160, n[at(MDEA + CO2)] / amine, .002);
        assertEquals(.297, n[at(MDEA + H2S)] / amine, .002);
    }

    /** F1: the gas that comes needs the amine the leaving one frees; the amine moves once, so none is made. */
    @Test void oneGasDrivesTheOtherOffAndNoAmineIsMade() {
        record Case(String amine, double weight, double sulfur, double carbonDioxide) {}
        for (var c : List.of(new Case(MEA, .3, .8, 1500), new Case(MEA, .3, .8, 3000), new Case(MDEA, .5, .7, 3000))) {
            var start = vessel(solution(c.amine, c.weight, 0, c.sulfur, c.carbonDioxide, 0, 50), 313.15, 1.5e5);
            double[] n0 = only(start).inventory().moles();
            var rested = rest(start, c.amine); double[] n = only(rested.graph()).inventory().moles();
            assertTrue(n[at(c.amine + CO2)] > n0[at(c.amine)], c + ": more binds than there was free amine");
            assertTrue(n[at(H2S)] > 100, c + ": the sulfide is driven off");
            for (String gas : List.of(CO2, H2S)) assertEquals(1, overTheLaw(rested.graph(), c.amine, gas), 1e-3, c + " " + gas);
        }
    }

    @Test void diethanolamineTakesUpItsGas() {
        var rested = rest(vessel(solution(DEA, .3, .1, .05, 300, 100, 50), 313.15, 1.5e5), DEA);
        for (String gas : List.of(CO2, H2S)) assertEquals(1, overTheLaw(rested.graph(), DEA, gas), 1e-2, gas);
        assertTrue(only(rested.graph()).inventory().moles()[at(DEA + CO2)] > only(rested.first()).inventory().moles()[at(DEA + H2S)]);
    }

    /** Two amines stand in one water: each binds by its own constants, and both rest together. */
    @Test void bothAminesOfAWaterTakeUpTheGas() {
        double[] n = solution(MDEA, .4, .1, 0, 300, 0, 100); n[at(MEA)] = 300; n[at(MEA + CO2)] = 100;
        var graph = vessel(n, 313.15, 5e5);
        for (int i = 0; i < 12; i++) graph = SoluteExchange.exchange(graph, MODEL, NOOP).graph();
        assertSame(graph, SoluteExchange.exchange(graph, MODEL, NOOP).graph(), "at rest");
        double[] after = only(graph).inventory().moles();
        // The primary amine is the stronger base and makes a carbamate: it fills first.
        double first = after[at(MEA + CO2)] / 400, second = after[at(MDEA + CO2)] / total(n, MDEA, MDEA + CO2);
        System.out.printf(java.util.Locale.ROOT, "A2 two amines: MEA %.4f, MDEA %.4f mol of carbon dioxide per mole%n", first, second);
        assertTrue(first > .3 && first > 2 * second, first + " and " + second);
        assertEquals(total(n, MEA, MEA + CO2), total(after, MEA, MEA + CO2), 1e-10); assertEquals(total(n, MDEA, MDEA + CO2), total(after, MDEA, MDEA + CO2), 1e-10);
        assertEquals(total(n, CO2, MDEA + CO2, MEA + CO2), total(after, CO2, MDEA + CO2, MEA + CO2), 1e-10);
    }

    /** A vessel its liquid fills has no vapour to give gas to: the gas stays in the water at the law's fugacity. */
    @Test void aLiquidFullVesselExchanges() {
        var start = vessel(solution(MEA, .3, .3, 0, 5, 0, 0), 313.15, 20e5);
        assertEquals(0, only(start).state().vaporVolume(), 0);
        assertEquals(1, overTheLaw(rest(start, MEA).graph(), MEA, CO2), 1e-2);
    }

    @Test void anOilLayerTakesItsShareOfTheGas() {
        double[] n = solution(MEA, .3, .2, 0, 400, 0, 50); n[at(OIL)] = 2000;
        var rested = rest(vessel(n, 313.15, 3e5), MEA); var end = only(rested.graph());
        assertTrue(end.state().slot(FluidThermodynamics.AQUEOUS) >= 0 && end.state().slot(FluidThermodynamics.OIL) >= 0);
        assertEquals(1, overTheLaw(rested.graph(), MEA, CO2), 1e-2);
        assertEquals(n[at(OIL)], end.inventory().moles()[at(OIL)], 0);
    }

    /** F5: a vessel that is not rigid keeps its internal energy too, as in the account part; no work is booked. */
    @Test void aSlackVesselKeepsItsInternalEnergy() {
        double[] n = solution(MEA, .3, .2, 0, 400, 0, 50);
        var state = MODEL.flashTP(313.15, 101325, n, NOOP);
        var node = new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, new PassiveNetwork.Reservoir(1, 0, state).inventory().withRigid(false));
        rest(new PassiveNetwork(List.of(node), List.of()), MEA);
    }

    @Test void theGasBeyondTheAmineStaysMolecular() {
        // 1.2 mol of carbon dioxide per mole of amine, all of the amine taken: the compounds cannot hold more, and give some back.
        double amine = 1000 * .3 / MASS[at(MEA)];
        var rested = rest(vessel(solution(MEA, .3, 1, 0, .2 * amine, 0, 10), 313.15, 20e5), MEA); double[] n = only(rested.graph()).inventory().moles();
        assertTrue(n[at(MEA + CO2)] < amine && n[at(MEA)] > 0);
        assertTrue(n[at(CO2)] > .2 * amine, "molecular " + n[at(CO2)]);
    }

    // ---------------- rest ----------------

    @Test void aSettledVesselKeepsEveryBitAndItsIslandRests() {
        var rested = rest(vessel(solution(MEA, .3, .2, 0, 400, 0, 50), 313.15, 1.5e5), MEA);
        countFromHere();
        assertFalse(SoluteExchange.exchange(rested.graph(), MODEL, NOOP).converted());
        assertTrue(SolverDiagnostics.speciations.sum() <= 10, "law solves of a vessel at rest: " + SolverDiagnostics.speciations.sum());
        assertEquals(0, SolverDiagnostics.flashCalls.sum(), "and no flash");
        assertEquals(0, SolverDiagnostics.boundGasExchanges.sum());
        SolverDiagnostics.ENABLED = false;
        var result = new PassiveIntervalSolver(MODEL).solve(rested.graph(), 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        assertTrue(result.boundaries().stream().noneMatch(b -> b.kind() == ConservativeTransport.BoundaryTransfer.Kind.AQUEOUS));
        assertArrayEquals(only(rested.graph()).inventory().moles(), only(result.graph()).inventory().moles(), 0);
    }

    @Test void anExchangeTakesFewSolvesOfTheLaw() {
        for (var start : List.of(vessel(solution(MEA, .3, .2, 0, 400, 0, 50), 313.15, 1.5e5), vessel(solution(MEA, .3, .45, 0, 0, 0, 40), 373.15, 1.5e5),
                vessel(solution(MDEA, .5, .1, .1, 300, 900, 100), 313.15, 5e5))) {
            countFromHere();
            assertTrue(SoluteExchange.exchange(start, MODEL, NOOP).converted());
            assertEquals(1, SolverDiagnostics.boundGasExchanges.sum());
            long solves = SolverDiagnostics.speciations.sum();
            assertTrue(solves > 0 && solves <= 150, "law solves " + solves);
        }
    }

    // ---------------- where nothing happens ----------------

    @Test void withoutFreeWaterOrAnAmineNothingMoves() {
        double[] steam = new double[MASS.length]; steam[WATER] = 90; steam[at(CO2)] = 5; steam[at(MEA)] = .01; steam[at(MEA + CO2)] = 0;
        double[] sour = new double[MASS.length]; sour[WATER] = 4e4; sour[at(CO2)] = 50; sour[at("Nitrogen")] = 50;
        double[] lean = solution(MEA, .3, 0, 0, 0, 0, 50);
        countFromHere();
        for (var graph : List.of(vessel(steam, 450, 1e5), vessel(sour, 313.15, 1.5e5), vessel(lean, 313.15, 1.5e5))) {
            assertFalse(SoluteExchange.exchange(graph, MODEL, NOOP).converted());
            assertTrue(SoluteExchange.pending(graph, MODEL).none());
        }
        assertEquals(0, SolverDiagnostics.speciations.sum());
    }

    @Test void outsideTheLawsDataTheExchangeGoesOnWithANotice() {
        // MEA at 60 wt% is 25 mol per kg of water, past the law's 9; at 430 K the law's temperatures end.
        var strong = vessel(solution(MEA, .6, .2, 0, 400, 0, 50), 313.15, 1.5e5); var hot = vessel(solution(MEA, .3, .3, 0, 0, 0, 20), 430, 9e5);
        for (var graph : List.of(strong, hot)) {
            double before = only(graph).inventory().moles()[at(MEA + CO2)];
            var rested = rest(graph, MEA);
            assertTrue(Math.abs(only(rested.graph()).inventory().moles()[at(MEA + CO2)] - before) > 1, "the gas moves");
        }
        for (var graph : List.of(strong, hot)) assertTrue(only(asked(graph, NOOP)).water().outside());
        assertFalse(only(asked(vessel(solution(MEA, .3, .2, 0, 400, 0, 50), 313.15, 1.5e5), NOOP)).water().outside());
        // 50 wt% MDEA stands at 8.392 mol/kg, under the 8.4 of the data: a little less water passes it, and nothing jumps.
        double[] bound = new double[2];
        for (int k = 0; k < 2; k++) {
            double[] n = solution(MDEA, .5, .1, 0, 300, 0, 100); n[WATER] *= k == 0 ? 1 : .995;
            var graph = vessel(n, 313.15, 5e5);
            assertEquals(k == 1, only(asked(graph, NOOP)).water().outside());
            bound[k] = only(rest(graph, MDEA).graph()).inventory().moles()[at(MDEA + CO2)];
        }
        assertEquals(bound[0], bound[1], 2e-3 * bound[0]);
    }

    /** Too little water for the law: the vessel keeps its gas and its status says why. */
    @Test void aNearlyDryAmineKeepsItsGasAndSaysSo() {
        // 90 wt% MEA is 73 % amine by moles, a liquid the water does not name; a few moles of water beside oil hold no solution.
        double[] dry = solution(MEA, .9, .2, 0, 50, 0, 20), drop = new double[MASS.length];
        drop[at(OIL)] = 1000; drop[WATER] = .05; drop[at(MEA + CO2)] = 1; drop[at("Nitrogen")] = 5;
        for (double[] n : List.of(dry, drop)) {
            var graph = vessel(n, 313.15, 5e5);
            assertFalse(SoluteExchange.exchange(graph, MODEL, NOOP).converted());
            assertTrue(SoluteExchange.pending(asked(graph, NOOP), MODEL).none(), "a certificate is not refused for what never moves");
        }
        assertEquals(DataRangeNotices.LITTLE_WATER, notice(vessel(dry, 313.15, 5e5)));
    }

    /** A flash that has no answer leaves the vessel as it is, counted; only a cancelled solve goes through. */
    @Test void anExchangeWithoutAnAnswerIsSkippedAndCounted() {
        var graph = vessel(solution(MEA, .3, .2, 0, 400, 0, 50), 313.15, 1.5e5);
        countFromHere();
        assertNull(AqueousExchange.vessel(only(graph), MODEL, MODEL.tagModel(), () -> { throw new IllegalArgumentException("no answer"); }));
        assertEquals(1, SolverDiagnostics.aqueousSkips.sum()); assertEquals(0, SolverDiagnostics.boundGasExchanges.sum());
        // Loaded otherwise, the vessel shows itself off its balance; asked without an answer it is not due again before the next interval.
        var fresh = vessel(solution(MEA, .3, 0, 0, 400, 0, 50), 313.15, 1.5e5);
        assertFalse(SoluteExchange.pending(fresh, MODEL).none());
        assertTrue(SoluteExchange.pending(asked(fresh, () -> { throw new IllegalArgumentException("no answer"); }), MODEL).none());
        assertEquals(2, SolverDiagnostics.aqueousSkips.sum());
        assertThrows(java.util.concurrent.CancellationException.class,
                () -> AqueousExchange.vessel(only(graph), MODEL, MODEL.tagModel(), () -> { throw new java.util.concurrent.CancellationException(); }));
        assertEquals(2, SolverDiagnostics.aqueousSkips.sum());
    }

    /** The certificate's question reads amounts and what the last interval asked: gas all molecular, or all bound, is off any balance. It solves nothing. */
    @Test void pendingReadsAmountsAndSolvesNothing() {
        var fresh = vessel(solution(MEA, .3, 0, 0, 400, 0, 50), 313.15, 1.5e5); var rich = vessel(solution(MEA, .3, .45, 0, 0, 0, 40), 373.15, 1.5e5);
        var both = vessel(solution(MEA, .3, .2, 0, 400, 0, 50), 313.15, 1.5e5);
        countFromHere();
        assertEquals(List.of(1L), SoluteExchange.pending(fresh, MODEL).speciation());
        assertEquals(List.of(1L), SoluteExchange.pending(rich, MODEL).speciation());
        assertTrue(SoluteExchange.pending(both, MODEL).none(), "with both, the interval's own exchange and drift tell");
        assertEquals(0, SolverDiagnostics.speciations.sum()); assertEquals(0, SolverDiagnostics.flashCalls.sum());
        SolverDiagnostics.ENABLED = false;
        for (var graph : List.of(fresh, rich)) assertTrue(SoluteExchange.pending(rest(graph, MEA).graph(), MODEL).none(), "and a vessel that has exchanged is not due");
    }
    private static String notice(PassiveNetwork graph) {
        var notices = new DataRangeNotices(); MODEL.dataRanges(only(graph).state(), 1, notices);
        return String.join("; ", notices.notices().stream().map(n -> n.text("")).toList());
    }

    // ---------------- the tag pass ----------------

    @Test void bindingMovesNoTag() {
        var start = vessel(solution(MEA, .3, .2, 0, 400, 0, 50), 313.15, 1.5e5); var node = only(start); var tags = MODEL.tagModel();
        var kg = new double[tags.tagCount()][tags.carrierCount()];
        int chloride = tags.indexOf("acid_chloride"), account = tags.indexOf("oxygen_account");
        kg[chloride][WATER] = .5; kg[account][WATER] = -.25;
        var tagged = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, node.state(), node.kind(), node.inventory().withTags(tags.set(kg)))), List.of());
        var result = new PassiveIntervalSolver(MODEL).solve(tagged, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        assertTrue(result.boundaries().stream().anyMatch(b -> SoluteExchange.binds(tags, b)));
        var end = only(result.graph()).inventory();
        assertTrue(end.moles()[at(MEA + CO2)] > node.inventory().moles()[at(MEA + CO2)]);
        assertEquals(.5, end.tags().total(chloride), 0); assertEquals(-.25, end.tags().total(account), 0);
    }

    /** The vessel's chloride tag, kg of chlorine on the water, reaches the law as moles of anion. */
    @Test void aVesselsChlorideTagReachesTheLaw() {
        var node = only(vessel(solution(MEA, .3, .2, 0, 400, 0, 50), 313.15, 1.5e5)); var tags = MODEL.tagModel();
        double chlorine = 1000 * .035453; // 1000 mol against 4911 of amine
        var kg = new double[tags.tagCount()][tags.carrierCount()]; kg[tags.indexOf("acid_chloride")][WATER] = chlorine;
        var graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, node.state(), node.kind(), node.inventory().withTags(tags.set(kg)))), List.of());
        for (int i = 0; i < 12; i++) graph = SoluteExchange.exchange(graph, MODEL, NOOP).graph();
        assertFalse(SoluteExchange.exchange(graph, MODEL, NOOP).converted());
        var end = only(graph); double[] n = end.inventory().moles(); double water = SoluteExchange.freeWater(MODEL, end.state());
        double fugacity = n[at(CO2)] * SoluteExchange.fugacityPerMole(MODEL, end.state(), at(CO2)), amine = (n[at(MEA)] + n[at(MEA + CO2)]) / water;
        var state = new OneAmine(MEA); double free = 0;
        for (int i = 0; i < 60; i++) { state.solve(end.state().temperature(), amine, n[at(MEA + CO2)] / water + free, 0, 1000 / water); free = state.carbonDioxide(); }
        assertEquals(1, fugacity / state.carbonDioxidePascal(), 1e-2);
        state.solve(end.state().temperature(), amine, n[at(MEA + CO2)] / water + free, 0);
        assertTrue(fugacity > 1.5 * state.carbonDioxidePascal(), "without the anion the law would stand far lower");
    }

    /** Only a transfer that moves a bound compound is left alone: any other without solids must move a compound whose ions a tag counts. */
    @Test void aSoluteTransferThatSettlesNothingIsStillRefused() {
        var start = vessel(solution(MEA, .3, .2, 0, 400, 0, 50), 313.15, 1.5e5);
        var r = new PassiveIntervalSolver(MODEL).solve(rest(start, MEA).graph(), 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        double[] moles = new double[MASS.length]; moles[at("Nitrogen")] = 1;
        var stray = new ConservativeTransport.BoundaryTransfer(1, moles, 0, com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY, 0, ConservativeTransport.BoundaryTransfer.Kind.AQUEOUS);
        assertFalse(SoluteExchange.binds(MODEL.tagModel(), stray));
        var boundaries = new ArrayList<>(r.boundaries()); boundaries.add(stray);
        var wrong = new PassiveIntervalSolver.Result(r.graph(), r.advancedSeconds(), r.averageMassFlows(), r.acceptedSubsteps(), r.rejectedSubsteps(), r.pumpWorkJoule(), boundaries,
                r.rejectionReasons(), r.endpointModes(), r.endpointHeads(), r.endpointFlows(), r.pipeTransfers(), r.observations(), r.towers(), r.tagBoundaries());
        var failure = assertThrows(IllegalStateException.class, () -> TagTransport.run(MODEL.tagModel(), r.graph(), wrong, com.wormzjl.icheme.science.reaction.TagPlan.EMPTY));
        assertTrue(failure.getMessage().contains("settles nothing"), failure.getMessage());
    }

    // ---------------- the island's list ----------------

    @Test void anIslandListsWhatBindingCanMake() {
        var all = WHOLE.compounds();
        assertEquals(Set.of("Water", MEA, CO2, MEA + CO2), closed(all, "Water", MEA, CO2), "amine, gas and water, from anywhere in the island");
        assertEquals(Set.of("Water", MEA, H2S, CO2, MEA + CO2, MEA + H2S), closed(all, "Water", MEA + CO2, H2S), "what a bound compound gives back binds too");
        assertEquals(Set.of(MEA, CO2), closed(all, MEA, CO2), "nothing binds without water");
        assertEquals(Set.of("Water", MEA, MEA + CO2), closed(List.of(MEA, MEA + CO2), "Water", MEA + CO2), "only what the package lists");
        var plain = new HashSet<>(all); plain.removeIf(id -> id.contains("ethanolamine")); plain.add("Water");
        var same = new HashSet<>(plain); WHOLE.catalog().aqueous().close(same, all);
        assertEquals(plain, same, "an island without an amine keeps its list");
        assertTrue(all.size() <= 64, "the whole package fits an island's list, so closing it never meets the limit: " + all.size());
    }
    private static Set<String> closed(List<String> all, String... ids) { var set = new HashSet<>(Set.of(ids)); WHOLE.catalog().aqueous().close(set, all); return set; }
}
