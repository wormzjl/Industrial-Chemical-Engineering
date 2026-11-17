package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * The tag pass of a solved interval (batch 2026-11-16-solute-reaction-system, WP2a step 6): {@link TagTransport}. Every solver
 * case closes the tag balance {@code end + left - entered = start} per tag within 1e-12 of its largest term, a null stock
 * counted at its defaults.
 */
class TagTransportTest {
    private static final Runnable NOOP = () -> {};
    private static final PipeResistance.Geometry LINE = new PipeResistance.Geometry(10, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    /** An island of the refinery package on nitrogen, two crude cuts and the water. */
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery").on(List.of("Nitrogen", "crude_pc05", "crude_pc11"));
    private final TagModel tags = MODEL.tagModel();
    private final int nitrogen = MODEL.components().indexOf("Nitrogen"), pc05 = MODEL.components().indexOf("crude_pc05"),
            pc11 = MODEL.components().indexOf("crude_pc11"), water = MODEL.componentCount() - 1;
    private final double[] mw = MODEL.molecularWeights();

    /** 1 m3 at {@code t}: {@code liquid} m3 of crude (pc05 and pc11 at 3:1 by mass, 800 kg/m3), {@code free} m3 of water, the rest nitrogen at {@code p}; scaled to the volume. */
    private FluidThermodynamics.State vessel(double t, double p, double liquid, double free) {
        var n = new double[mw.length];
        n[pc05] = liquid * 600 / mw[pc05]; n[pc11] = liquid * 200 / mw[pc11]; n[water] = free * 990 / mw[water];
        n[nitrogen] = p * Math.max(.05, 1 - liquid - free) / (FluidThermodynamics.R * t);
        var unit = MODEL.flashTP(t, p, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= unit.volume();
        return MODEL.flashTP(t, p, n, NOOP);
    }
    private static PassiveNetwork.Reservoir tank(long id, FluidThermodynamics.State state, TagSet tagged) {
        var node = new PassiveNetwork.Reservoir(id, 0, state);
        return tagged == null ? node : new PassiveNetwork.Reservoir(id, 0, state, NodeKind.RESERVOIR, node.inventory().withTags(tagged));
    }
    /** Defaults of {@code moles} with tag {@code id}'s row times {@code factor}. */
    private TagSet scaled(double[] moles, String id, double factor) {
        var kg = tags.defaults(moles).kg(); int t = tag(id);
        for (int c = 0; c < kg[t].length; c++) kg[t][c] *= factor;
        return TagSet.of(kg, mw.length);
    }
    private int tag(String id) {
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    private static PassiveIntervalSolver.Result solve(PassiveNetwork graph, double seconds) {
        return new PassiveIntervalSolver(MODEL).solve(graph, seconds, PassiveIntervalSolver.Settings.defaults(), NOOP);
    }
    private static TagSet of(PassiveNetwork.Reservoir node, TagModel model) {
        var held = node.inventory().tags();
        return held != null ? held : model.defaults(node.inventory().moles());
    }
    private static double booked(PassiveIntervalSolver.Result result, long node, int direction, int t, int c) {
        double sum = 0;
        for (var b : result.tagBoundaries()) if (b.nodeId() == node && b.direction() == direction) sum += c < 0 ? b.kg().total(t) : b.kg().get(t, c);
        return sum;
    }
    /** The balance per tag: end (vessels and junctions) + left - entered = start (vessels and junctions). */
    private static void assertBalanced(TagModel model, PassiveNetwork initial, PassiveIntervalSolver.Result result) {
        for (int t = 0; t < model.tagCount(); t++) {
            double start = 0, end = 0, left = 0, entered = 0;
            for (var node : initial.reservoirs()) if (!node.fixed()) start += of(node, model).total(t);
            for (var node : result.graph().reservoirs()) if (!node.fixed()) { assertNotNull(node.inventory().tags(), "every stock ends explicit"); end += node.inventory().tags().total(t); }
            for (var b : result.tagBoundaries()) if (b.direction() < 0) left += b.kg().total(t); else entered += b.kg().total(t);
            double largest = Math.max(Math.max(start, end), Math.max(left, entered));
            assertEquals(start, end + left - entered, 1e-12 * largest, model.tags().get(t).id() + ": start " + start + ", end " + end + ", left " + left + ", entered " + entered);
        }
    }
    private static long[] counted(Runnable run) {
        boolean enabled = SolverDiagnostics.ENABLED;
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        try { run.run(); return new long[]{SolverDiagnostics.tagPasses.sum(), SolverDiagnostics.tagFactorizations.sum(), SolverDiagnostics.tagSolves.sum()}; }
        finally { SolverDiagnostics.ENABLED = enabled; }
    }

    // 1.
    @Test void anIslandWithoutTagsGetsTheSolvesResultItself() {
        var graph = new PassiveNetwork(List.of(tank(1, vessel(350, 3e5, .5, 0), null), tank(2, vessel(350, 1e5, 0, 0), null)), List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE)));
        var result = solve(graph, 5);
        for (var node : result.graph().reservoirs()) assertNull(node.inventory().tags());
        assertTrue(result.tagBoundaries().isEmpty());
        assertSame(result, TagTransport.apply(tags, graph, result), "skipped by one test: the same Result");
    }

    // 2.
    @Test void twoTanksMoveTheDonorsTagsAndTheBalanceCloses() {
        var donor = vessel(350, 3e5, .5, 0);
        var graph = new PassiveNetwork(List.of(tank(1, donor, scaled(new PassiveNetwork.Reservoir(1, 0, donor).inventory().moles(), "sulfur", 2)), tank(2, vessel(350, 1e5, .1, 0), null)),
                List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE)));
        var result = solve(graph, 5);
        assertBalanced(tags, graph, result);
        var receiver = result.graph().reservoirs().get(1).inventory().tags();
        assertNotNull(receiver, "the receiver ends with explicit tags");
        int sulfur = tag("sulfur");
        double before = of(graph.reservoirs().get(1), tags).total(sulfur);
        assertTrue(receiver.total(sulfur) > before, "the donor's sulfur arrived: " + receiver.total(sulfur) + " over " + before);
        assertTrue(result.tagBoundaries().isEmpty(), "nothing crossed the boundary");
    }

    // 3.
    @Test void aGeneratorSuppliesItsStatedContentsAndAVoidBooksWhatLeft() {
        var crude = vessel(350, 3e5, .9, 0);
        var supply = new PassiveNetwork.Reservoir(1, 0, crude, NodeKind.GENERATOR);
        var stated = scaled(supply.inventory().moles(), "nitrogen", 3);
        supply = new PassiveNetwork.Reservoir(1, 0, crude, NodeKind.GENERATOR, supply.inventory().withTags(stated));
        var sink = MODEL.initialNitrogenCharge(1, 350, 101325, NOOP);
        var graph = new PassiveNetwork(List.of(supply, tank(2, vessel(350, 2e5, .1, 0), null), new PassiveNetwork.Reservoir(3, 0, sink, NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(4, 0, 1, LINE), new PassiveNetwork.Pipe(5, 1, 2, LINE)));
        PassiveIntervalSolver.Result[] out = new PassiveIntervalSolver.Result[1];
        var counts = counted(() -> out[0] = solve(graph, 5));
        var result = out[0];
        assertBalanced(tags, graph, result);
        int t = tag("nitrogen");
        var moved = result.pipeTransfers().stream().filter(p -> p.pipeId() == 4).findFirst().orElseThrow().forward().phaseMoles();
        double expected = 0;
        for (int c = 0; c < mw.length; c++) expected += 3 * tags.profileAt(t, c) * (moved[0][c] + moved[1][c] + moved[2][c]) * mw[c];
        assertTrue(expected > 0, "the generator supplied cuts");
        assertEquals(expected, booked(result, 1, 1, t, -1), 1e-12 * expected, "entered at the generator: its content times the cut mass the pipe moved");
        assertTrue(booked(result, 3, -1, t, -1) > 0, "left at the void, booked at its id");
        assertEquals(0, booked(result, 2, -1, t, -1)); assertEquals(0, booked(result, 2, 1, t, -1));
        assertEquals(stated, result.graph().reservoirs().getFirst().inventory().tags(), "a fixed node's tags never change");
        System.out.println("TAG_COUNTERS case3 passes=" + counts[0] + " factorizations=" + counts[1] + " solves=" + counts[2]);
    }

    // 4.
    @Test void aGasPortCarriesBoundTagsWithTheVapourAndNoDissolvedOne() {
        var donor = vessel(420, 2e5, .3, 0);
        assertTrue(FluidThermodynamics.holdsVapor(donor) && FluidThermodynamics.holdsLiquid(donor));
        var first = new PassiveNetwork.Reservoir(1, 0, donor);
        var graph = new PassiveNetwork(List.of(tank(1, donor, tags.defaults(first.inventory().moles())), tank(2, MODEL.initialNitrogenCharge(1, 420, 101325, NOOP), null)),
                List.of(new PassiveNetwork.Pipe(3, 0, 1, List.of(LINE), new FlowControl.Passive(), 0, null, PhasePort.VAPOR, PhasePort.BULK)));
        PassiveIntervalSolver.Result[] out = new PassiveIntervalSolver.Result[1];
        var counts = counted(() -> out[0] = solve(graph, 2));
        var result = out[0];
        assertBalanced(tags, graph, result);
        var moved = result.pipeTransfers().getFirst().forward().phaseMoles();
        assertEquals(0, moved[0][pc11] + moved[1][pc11], "the gas port drew no liquid");
        var start = first.inventory().tags() == null ? tags.defaults(first.inventory().moles()) : first.inventory().tags();
        var end = result.graph().reservoirs().get(0).inventory().moles();
        var arrived = result.graph().reservoirs().get(1).inventory().tags();
        int sulfur = tag("sulfur");
        for (int c : new int[]{pc05, pc11}) {
            double o = moved[2][c];
            assertTrue(o > 0, "cut " + c + " in the vapour");
            // Implicit donor: what arrives on cut c is the donor's amount times O / (N_end + O), in proportion to the cut's vapour moles.
            double expected = start.get(sulfur, c) * o / (end[c] + o);
            assertEquals(expected, arrived.get(sulfur, c), 1e-12 * expected, "sulfur on cut " + c);
        }
        for (var id : List.of("asphaltenes", "nickel")) assertEquals(0, arrived.total(tag(id)), id + " stays with the liquid");
        assertTrue(start.total(tag("asphaltenes")) > 0 && start.total(tag("nickel")) > 0);
        System.out.println("TAG_COUNTERS case4 passes=" + counts[0] + " factorizations=" + counts[1] + " solves=" + counts[2]);
    }

    // 5. The aqueous port is a boot's water port: it draws the heavier liquid first (a LIQUID port draws both liquids at equal volume rates, D11).
    @Test void anAqueousPortCarriesTheWatersSaltAndLeavesTheCutsSalt() {
        var donor = vessel(330, 3e5, .3, .3);
        assertTrue(FluidThermodynamics.holdsPhase(donor, FluidThermodynamics.AQUEOUS) && FluidThermodynamics.holdsPhase(donor, FluidThermodynamics.OIL));
        var first = new PassiveNetwork.Reservoir(1, 0, donor);
        var kg = tags.defaults(first.inventory().moles()).kg(); int salt = tag("salt");
        kg[salt][water] = 5; kg[salt][pc11] = 2;
        var graph = new PassiveNetwork(List.of(tank(1, donor, TagSet.of(kg, mw.length)), tank(2, MODEL.initialNitrogenCharge(1, 330, 101325, NOOP), null)),
                List.of(new PassiveNetwork.Pipe(3, 0, 1, List.of(LINE), new FlowControl.Passive(), 0, null, PhasePort.BOOT_WATER, PhasePort.BULK)));
        var result = solve(graph, 2);
        assertBalanced(tags, graph, result);
        var transfer = result.pipeTransfers().getFirst().forward().phaseMoles();
        var donorEnd = result.graph().reservoirs().get(0);
        double o = transfer[0][water] + transfer[1][water];
        double n = donorEnd.inventory().moles()[water] * (1 - donorEnd.state().vaporAmountsView()[water] / donorEnd.state().totals()[water]);
        var arrived = result.graph().reservoirs().get(1).inventory().tags();
        assertTrue(o > 0);
        assertEquals(5 * o / (n + o), arrived.get(salt, water), 1e-9 * 5, "the water's salt leaves in the ratio of the water moved");
        double cut = arrived.get(salt, pc11);
        System.out.println("TAG_AQUEOUS salt on the water arrived " + arrived.get(salt, water) + " of 5, on pc11 " + cut + " of 2");
        assertTrue(cut <= 1e-6 * 2, "the cuts' salt stays: " + cut);
    }

    // 6.
    @Test void aJunctionCarriesContentBetweenTheDonorsAndItsOwnStart() {
        var donor = vessel(350, 3e5, .5, 0);
        var donorNode = new PassiveNetwork.Reservoir(1, 0, donor);
        var graph = new PassiveNetwork(List.of(tank(1, donor, scaled(donorNode.inventory().moles(), "sulfur", 2)),
                new PassiveNetwork.Reservoir(2, 0, donor, NodeKind.JUNCTION), tank(3, vessel(350, 1e5, .1, 0), null)),
                List.of(new PassiveNetwork.Pipe(4, 0, 1, LINE), new PassiveNetwork.Pipe(5, 1, 2, LINE)));
        var result = solve(graph, 5);
        assertBalanced(tags, graph, result);
        var junction = result.graph().reservoirs().get(1).inventory();
        int sulfur = tag("sulfur");
        for (int c : new int[]{pc05, pc11}) {
            double perKg = junction.tags().get(sulfur, c) / (junction.moles()[c] * mw[c]);
            double donorPerKg = 2 * tags.profileAt(sulfur, c);
            assertTrue(perKg >= 0 && perKg <= donorPerKg * (1 + 1e-12), "cut " + c + ": " + perKg + " per kg, the donor's " + donorPerKg);
            assertTrue(perKg > 0, "the junction carries the donor's sulfur");
        }
    }

    // 7.
    @Test void theCoreKeepsTheDonorsShareConservesAChainAndPassesWhatNothingHolds() {
        // A donor that held 1 and sent 99 keeps 1 %.
        var two = rows(new boolean[2], new boolean[2], new double[]{1, 99}, new int[]{0}, new int[]{1}, new double[]{99});
        var solved = TagTransport.solve(two, new double[][]{{1, 0}}, "test");
        assertEquals(.01, solved.end()[0][0], 1e-15); assertEquals(.99, solved.end()[0][1], 1e-15);
        for (double v : solved.end()[0]) assertTrue(v >= 0);
        // A junction of buffer 1 passing 100 keeps 1/101; the chain conserves.
        var chain = rows(new boolean[3], new boolean[]{false, true, false}, new double[]{5, 1, 7}, new int[]{0, 1}, new int[]{1, 2}, new double[]{100, 100});
        solved = TagTransport.solve(chain, new double[][]{{2, 1, 0}}, "test");
        double sum = 0; for (double v : solved.end()[0]) sum += v;
        assertEquals(3, sum, 3e-15);
        double through = 1 + 2 * 100. / 105;
        assertEquals(through / 101, solved.end()[0][1], 1e-15, "the junction keeps 1/101 of what it had and received");
        assertTrue(solved.factored());
        // A junction whose scope holds and moved nothing passes its amount with its total flow; a vessel keeps it.
        var dry = new TagTransport.Rows(3, new boolean[3], new boolean[]{false, true, false}, new double[]{0, 0, 0}, new double[TagTransport.REMOVALS.size()][3],
                new int[]{1, 0}, new int[]{2, 2}, new double[]{0, 0}, new double[]{1, 1, 1}, new double[TagTransport.REMOVALS.size()][3], new double[]{9, 4});
        solved = TagTransport.solve(dry, new double[][]{{3, 1, 0}}, "test");
        assertEquals(1. / 10, solved.end()[0][1], 1e-15, "the junction keeps its share of the total flow");
        assertEquals(9. / 10, solved.end()[0][2], 1e-15);
        assertEquals(3, solved.end()[0][0], "the vessel keeps its dry residue");
    }

    // 8.
    @Test void aFlushOfTheCarrierTakesEveryTagOnItAsLeftWithKindFlush() {
        int flush = TagTransport.REMOVALS.indexOf(BoundaryTransfer.Kind.FLUSH);
        var removed = new double[TagTransport.REMOVALS.size()][1]; removed[flush][0] = 2;
        var rows = new TagTransport.Rows(1, new boolean[1], new boolean[1], new double[]{0}, removed, new int[0], new int[0], new double[0],
                new double[]{3}, new double[TagTransport.REMOVALS.size()][1], new double[0]);
        var solved = TagTransport.solve(rows, new double[][]{{4}, {.5}}, "test");
        for (int t = 0; t < 2; t++) {
            assertEquals(0, solved.end()[t][0], "nothing stays on the flushed carrier");
            for (int k = 0; k < TagTransport.REMOVALS.size(); k++) assertEquals(k == flush ? new double[]{4, .5}[t] : 0, solved.left()[t][k][0]);
        }
        assertFalse(solved.factored(), "no flow, no factorization");
    }

    // 9.
    @Test void strandingMovesASaltToTheHeaviestCutWithLiquidAndLeavesTheRest() {
        int salt = tag("salt"), ammonium = tag("ammonium"), asphaltenes = tag("asphaltenes");
        var amounts = new double[tags.tagCount()][mw.length];
        amounts[salt][water] = 1; amounts[ammonium][water] = .2; amounts[asphaltenes][pc11] = .3;
        var liquid = new double[mw.length]; liquid[pc05] = 1; liquid[pc11] = 1;
        TagTransport.strand(tags, amounts, liquid);
        assertEquals(0, amounts[salt][water]); assertEquals(1, amounts[salt][pc11], "the heaviest cut with liquid takes the salt");
        assertEquals(.2, amounts[ammonium][water], "ammonium has no carrier with liquid that may take it (D-e)");
        assertEquals(.3, amounts[asphaltenes][pc11], "asphaltenes stay");
        liquid[pc11] = 0;
        amounts[salt][water] = 1; amounts[salt][pc11] = 0;
        TagTransport.strand(tags, amounts, liquid);
        assertEquals(1, amounts[salt][pc05], "the next heaviest with liquid"); assertEquals(.3, amounts[asphaltenes][pc11], "stay never moves");
        var none = new double[mw.length]; amounts[salt][water] = 1; amounts[salt][pc05] = 0;
        TagTransport.strand(tags, amounts, none);
        assertEquals(1, amounts[salt][water], "with no liquid at all it stays");
    }

    // 10.
    @Test void aModelWithoutTagRecordsMovesNothingAndThrowsNothing() {
        var empty = TagModel.of(List.of(), new double[0][], mw, new boolean[mw.length], new Double[mw.length]);
        var graph = new PassiveNetwork(List.of(tank(1, vessel(350, 3e5, .5, 0), null), tank(2, vessel(350, 1e5, 0, 0), null)), List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE)));
        var result = solve(graph, 5);
        var nodes = new ArrayList<PassiveNetwork.Reservoir>();
        for (var node : graph.reservoirs()) nodes.add(new PassiveNetwork.Reservoir(node.id(), 0, node.state(), node.kind(), node.inventory().withTags(TagSet.of(new double[0][], mw.length))));
        var tagged = new PassiveNetwork(nodes, graph.pipes());
        var moved = assertDoesNotThrow(() -> TagTransport.apply(empty, tagged, result));
        for (var node : moved.graph().reservoirs()) assertEquals(0, node.inventory().tags().tags());
        assertTrue(moved.tagBoundaries().isEmpty());
        assertBalanced(empty, tagged, moved);
    }

    private static TagTransport.Rows rows(boolean[] fixed, boolean[] junction, double[] held, int[] donor, int[] receiver, double[] moved) {
        int n = held.length, kinds = TagTransport.REMOVALS.size();
        return new TagTransport.Rows(n, fixed, junction, held, new double[kinds][n], donor, receiver, moved, held.clone(), new double[kinds][n], moved.clone());
    }
}
