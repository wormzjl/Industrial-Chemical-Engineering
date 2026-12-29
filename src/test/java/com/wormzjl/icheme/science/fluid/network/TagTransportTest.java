package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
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
            // The largest term by size (WP4d-1: an account's debt is below 0).
            double largest = Math.max(Math.max(Math.abs(start), Math.abs(end)), Math.max(left, entered));
            assertEquals(start, end + left - entered, 1e-12 * largest, model.tags().get(t).id() + ": start " + start + ", end " + end + ", left " + left + ", entered " + entered);
        }
    }
    /**
     * A still line's exchange with its vessel carries contents (S48, {@link StillLines}): the oil that runs down brings its sulfur to
     * a line that held gas, and none is made or lost in the interval.
     */
    @Test
    void aStillLineTakesItsVesselsContentsWithItsLiquid() {
        var drum = vessel(298.15, 2e5, .5, 0); var gas = MODEL.initialNitrogenCharge(1, 298.15, 2e5, NOOP);
        var graph = PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(tank(1, drum, scaled(com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(drum), "sulfur", 2)),
                new PassiveNetwork.Reservoir(2, -5, gas, PassiveNetwork.NodeKind.JUNCTION)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, List.of(LINE), new FlowControl.Passive(), 0, null, PassiveNetwork.PhasePort.LIQUID, PassiveNetwork.PhasePort.BULK))), MODEL);
        var solver = new PassiveIntervalSolver(MODEL); solver.replayStart(graph, NetworkReduction.restInterval(graph, 5));
        var result = solver.solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        assertBalanced(tags, graph, result);
        var line = result.graph().reservoirs().get(1); int t = tag("sulfur");
        assertTrue(line.state().mass() / line.state().volume() > 500, "the line holds oil");
        double[] before = graph.reservoirs().getFirst().inventory().moles(), held = line.inventory().moles();
        assertEquals(of(graph.reservoirs().getFirst(), tags).get(t, pc05) / before[pc05], of(line, tags).get(t, pc05) / held[pc05], 1e-9 * of(graph.reservoirs().getFirst(), tags).get(t, pc05) / before[pc05], "at the drum's content");
    }

    /**
     * Gas that rises through a line at rest and the liquid that comes down for it carry contents ({@link RisingGas}): the oil of a drum brings its sulfur down into the leg
     * under it in an interval that knows of no flow before it, where {@link StillLines} does nothing, and none is made or lost.
     */
    @Test
    void theOilThatComesDownForRisingGasBringsItsContents() {
        var drum = vessel(298.15, 2e5, .5, 0); var gas = MODEL.initialNitrogenCharge(1, 298.15, 2e5, NOOP);
        var graph = PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(tank(1, drum, scaled(com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(drum), "sulfur", 2)),
                new PassiveNetwork.Reservoir(2, -5, gas, PassiveNetwork.NodeKind.JUNCTION)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, List.of(LINE), new FlowControl.Passive(), 0, null, PassiveNetwork.PhasePort.LIQUID, PassiveNetwork.PhasePort.BULK))), MODEL);
        var result = solve(graph, 5);
        assertBalanced(tags, graph, result);
        var line = result.graph().reservoirs().get(1); int t = tag("sulfur");
        double came = 0; for (var transfer : result.pipeTransfers()) came += transfer.forward().phaseMoles()[0][pc05];
        double content = of(graph.reservoirs().getFirst(), tags).get(t, pc05) / graph.reservoirs().getFirst().inventory().moles()[pc05];
        assertTrue(came > 0, "oil came down");
        assertEquals(content * line.inventory().moles()[pc05], of(line, tags).get(t, pc05), 1e-9 * content * line.inventory().moles()[pc05], "at the drum's content");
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

    /** A fill: the fitting of a dead branch between the line and a valve set to 0 holds the line's contents, not those of the supply behind the valve. */
    @Test void aDeadBranchIsFilledWithNoContentsFromBehindAShutValve() {
        var crude = vessel(350, 5e5, .9, 0);
        var moles = new PassiveNetwork.Reservoir(1, 0, crude, NodeKind.GENERATOR).inventory().moles();
        java.util.function.BiFunction<Long, Double, PassiveNetwork.Reservoir> supply = (id, factor) -> new PassiveNetwork.Reservoir(id, 0, crude, NodeKind.GENERATOR,
                new PassiveNetwork.Reservoir(id, 0, crude, NodeKind.GENERATOR).inventory().withTags(scaled(moles, "sulfur", factor)));
        var ambient = NetworkReduction.ambient(MODEL);
        var graph = new PassiveNetwork(List.of(supply.apply(1L, 1.0), new PassiveNetwork.Reservoir(2, 0, ambient, NodeKind.JUNCTION), new PassiveNetwork.Reservoir(3, 0, MODEL.initialNitrogenCharge(1, 350, 101325, NOOP), NodeKind.VOID),
                new PassiveNetwork.Reservoir(4, 0, ambient, NodeKind.JUNCTION), supply.apply(5L, 7.0)),
                List.of(new PassiveNetwork.Pipe(11, 0, 1, LINE), new PassiveNetwork.Pipe(12, 1, 2, LINE), new PassiveNetwork.Pipe(13, 1, 3, LINE),
                        new PassiveNetwork.Pipe(14, 4, 3, LINE, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 0, new UUID(5, 1), 1))));
        var filled = PassiveNetwork.mintJunctions(graph, MODEL);
        int sulfur = tag("sulfur");
        for (int i : new int[] {1, 3}) {
            var node = filled.reservoirs().get(i);
            assertFalse(node.inventory().placeholder());
            double normal = tags.defaults(node.inventory().moles()).total(sulfur);
            assertEquals(1, of(node, tags).total(sulfur) / normal, 1e-9, "fitting " + node.id());
        }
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

    // 5. The aqueous port is a boot's water port: it draws the heavier liquid first (a LIQUID port draws the layers over its bore).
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
        // WP6 P3a: the salt is an ion and rides the free water: O the aqueous row moved, N the donor's aqueous water at the end
        // (moved pin: both were the liquid water, oil and aqueous, before; 0.5959494 of 5 then, 0.5960508 now).
        double o = transfer[1][water];
        double n = freeWater(donorEnd);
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
        var solved = solve(two, new double[][]{{1, 0}});
        assertEquals(.01, solved.end()[0][0], 1e-15); assertEquals(.99, solved.end()[0][1], 1e-15);
        for (double v : solved.end()[0]) assertTrue(v >= 0);
        // A junction of buffer 1 passing 100 keeps 1/101; the chain conserves.
        var chain = rows(new boolean[3], new boolean[]{false, true, false}, new double[]{5, 1, 7}, new int[]{0, 1}, new int[]{1, 2}, new double[]{100, 100});
        solved = solve(chain, new double[][]{{2, 1, 0}});
        double sum = 0; for (double v : solved.end()[0]) sum += v;
        assertEquals(3, sum, 3e-15);
        double through = 1 + 2 * 100. / 105;
        assertEquals(through / 101, solved.end()[0][1], 1e-15, "the junction keeps 1/101 of what it had and received");
        assertTrue(solved.factored());
        // A junction whose scope holds and moved nothing passes its amount with its total flow; a vessel keeps it.
        var dry = new TagTransport.Rows(3, new boolean[3], new boolean[]{false, true, false}, new double[]{0, 0, 0}, new double[TagTransport.REMOVALS.size()][3],
                new int[]{1, 0}, new int[]{2, 2}, new double[]{0, 0}, new double[]{1, 1, 1}, new double[TagTransport.REMOVALS.size()][3], new double[]{9, 4});
        solved = solve(dry, new double[][]{{3, 1, 0}});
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
        var solved = solve(rows, new double[][]{{4}, {.5}});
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
        // Salt is re-spread (the holdup weight): over the cuts with liquid by their liquid mass times their weight.
        assertEquals(0, amounts[salt][water]);
        double w05 = mw[pc05] * tags.holdupAt(pc05), w11 = mw[pc11] * tags.holdupAt(pc11);
        assertEquals(w11 / (w05 + w11), amounts[salt][pc11], 1e-15, "the cuts with liquid take the salt by mass and weight");
        assertEquals(1, amounts[salt][pc05] + amounts[salt][pc11], 1e-15);
        assertEquals(.2, amounts[ammonium][water], "ammonium has no carrier with liquid that may take it (D-e)");
        assertEquals(.3, amounts[asphaltenes][pc11], "asphaltenes stay");
        liquid[pc11] = 0;
        amounts[salt][water] = 1; amounts[salt][pc11] = 0; amounts[salt][pc05] = 0;
        TagTransport.strand(tags, amounts, liquid);
        assertEquals(1, amounts[salt][pc05], "the next heaviest with liquid"); assertEquals(.3, amounts[asphaltenes][pc11], "stay never moves");
        var none = new double[mw.length]; amounts[salt][water] = 1; amounts[salt][pc05] = 0;
        TagTransport.strand(tags, amounts, none);
        assertEquals(1, amounts[salt][water], "with no liquid at all it stays");
    }

    /**
     * The re-spread with the holdup weight (CONTENTS_DISPLAY_REVIEW.md): a vessel whose light cut is almost all vapour (1e-9
     * of a mole of it liquid) holds its salt over its liquid cuts in the ratio of their holdup weights, not a share sized to
     * the light cut's whole moles on its trace of liquid; the brine's salt on the water stays while the water holds liquid,
     * to the bit.
     */
    @Test void aVesselHoldsItsSaltByWeightOverItsLiquidCutsAndTheBrineKeepsItsOwn() {
        int salt = tag("salt");
        var amounts = new double[tags.tagCount()][mw.length];
        amounts[salt][pc05] = .5; amounts[salt][pc11] = .5; amounts[salt][water] = .7;
        var liquid = new double[mw.length]; liquid[pc05] = 1e-9; liquid[pc11] = 1; liquid[water] = 2;
        TagTransport.strand(tags, amounts, liquid);
        assertEquals(.7, amounts[salt][water], 0, "the brine's salt stays on the water");
        assertEquals(1, amounts[salt][pc05] + amounts[salt][pc11], 0, "the cuts' salt, whole");
        double perKg = amounts[salt][pc11] / (liquid[pc11] * mw[pc11] * tags.holdupAt(pc11));
        assertEquals(perKg, amounts[salt][pc05] / (liquid[pc05] * mw[pc05] * tags.holdupAt(pc05)), 1e-12 * perKg, "the same salt per kg and weight on the trace cut");
        assertTrue(tags.holdupAt(pc05) < tags.holdupAt(pc11), "the bundled weights rise");
        assertEquals(0, amounts[salt][nitrogen]);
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

    /** One system alone, on factors of its own. */
    private static TagTransport.Solved solve(TagTransport.Rows rows, double[][] b) {
        return TagTransport.solve(rows, b, "test", null, new ConservativeTransport.Workspace(com.wormzjl.icheme.science.fluid.SolverOwnership.confinedToCurrentThread()));
    }
    private static TagTransport.Rows rows(boolean[] fixed, boolean[] junction, double[] held, int[] donor, int[] receiver, double[] moved) {
        int n = held.length, kinds = TagTransport.REMOVALS.size();
        return new TagTransport.Rows(n, fixed, junction, held, new double[kinds][n], donor, receiver, moved, held.clone(), new double[kinds][n], moved.clone());
    }

    // ---------------- transformations (WP4a, decisions D-r1 to D-r7) ----------------

    private static final List<com.wormzjl.icheme.science.reaction.Reaction> RECORDS = MaterialCatalog.bundled().reactions();
    private static int record(String id) {
        for (int r = 0; r < RECORDS.size(); r++) if (RECORDS.get(r).id().equals(id)) return r;
        throw new AssertionError(id);
    }
    private static com.wormzjl.icheme.science.reaction.TagPlan.Term term(String id, double coefficient) { return new com.wormzjl.icheme.science.reaction.TagPlan.Term(record(id), coefficient); }
    private static com.wormzjl.icheme.science.reaction.TagPlan plan(Map<Long, List<com.wormzjl.icheme.science.reaction.TagPlan.Term>> nodes, Map<Long, List<com.wormzjl.icheme.science.reaction.TagPlan.Term>> pipes, Map<Long, List<Integer>> atOnce) {
        return com.wormzjl.icheme.science.reaction.TagPlan.of(RECORDS, nodes, pipes, atOnce);
    }
    /** The largest relative residual of the balance identity over every case of this section. */
    private static double residual = 0;

    /** Per tag: start + entered + made = end + left + used, within 1e-12 of the largest term (the pitfall's identity). */
    private static void assertBalanced(TagModel model, PassiveNetwork initial, TagTransport.Applied applied) {
        var result = applied.result();
        for (int t = 0; t < model.tagCount(); t++) {
            double start = 0, end = 0, left = 0, entered = 0, made = applied.made()[t], used = applied.used()[t];
            for (var node : initial.reservoirs()) if (!node.fixed()) start += of(node, model).total(t);
            for (var node : result.graph().reservoirs()) if (!node.fixed()) end += node.inventory().tags().total(t);
            // A DEPOSIT (WP4s, WP4d-2) is what a transformation used: it is in used, not again in left.
            for (var b : result.tagBoundaries()) if (b.kind() != BoundaryTransfer.Kind.DEPOSIT) { if (b.direction() < 0) left += b.kg().total(t); else entered += b.kg().total(t); }
            double largest = Math.max(Math.max(Math.max(Math.abs(start), Math.abs(end)), Math.max(left, entered)), Math.max(made, used));
            double r = Math.abs(start + entered + made - end - left - used);
            if (largest > 0) residual = Math.max(residual, r / largest);
            assertEquals(start + entered + made, end + left + used, 1e-12 * largest, model.tags().get(t).id() + ": start " + start + ", entered " + entered + ", made " + made + ", end " + end + ", left " + left + ", used " + used);
        }
        System.out.println("WP4A_RESIDUAL largest relative so far " + residual);
    }
    private static void assertSameTags(PassiveIntervalSolver.Result a, PassiveIntervalSolver.Result b, String what) {
        for (int i = 0; i < a.graph().reservoirs().size(); i++) {
            var x = a.graph().reservoirs().get(i).inventory().tags(); var y = b.graph().reservoirs().get(i).inventory().tags();
            if (x == null || y == null) { assertSame(x, y, what); continue; }
            assertTrue(Arrays.deepEquals(x.kg(), y.kg()), what + ": node " + i + " bit for bit");
        }
        assertEquals(a.tagBoundaries().size(), b.tagBoundaries().size(), what);
        for (int k = 0; k < a.tagBoundaries().size(); k++) {
            var x = a.tagBoundaries().get(k); var y = b.tagBoundaries().get(k);
            assertEquals(x.nodeId(), y.nodeId()); assertEquals(x.kind(), y.kind()); assertEquals(x.direction(), y.direction());
            assertTrue(Arrays.deepEquals(x.kg().kg(), y.kg().kg()), what + ": boundary " + k + " bit for bit");
        }
    }
    /** A stock of {@code state}'s moles at its defaults with {@code amounts} (tag id, carrier, kg) set. */
    private TagSet stock(FluidThermodynamics.State state, Object... amounts) {
        var kg = tags.defaults(new PassiveNetwork.Reservoir(0, 0, state).inventory().moles()).kg();
        for (int k = 0; k < amounts.length; k += 3) kg[tag((String) amounts[k])][(Integer) amounts[k + 1]] = (Double) amounts[k + 2];
        return TagSet.of(kg, mw.length);
    }
    private static double total(PassiveNetwork.Reservoir node, TagModel model, int t) { return of(node, model).total(t); }

    // 11. D-r4: with the empty plan, and with a plan whose terms name nothing on the island, the pass is WP2's bit for bit.
    @Test void theEmptyPlanAndAPlanOfOtherNodesGiveTheSameResultBitForBit() {
        var donor = vessel(350, 3e5, .5, 0);
        var crude = vessel(350, 3e5, .9, 0);
        var supply = new PassiveNetwork.Reservoir(1, 0, crude, NodeKind.GENERATOR);
        supply = new PassiveNetwork.Reservoir(1, 0, crude, NodeKind.GENERATOR, supply.inventory().withTags(scaled(supply.inventory().moles(), "nitrogen", 3)));
        var fixtures = List.of(
                new PassiveNetwork(List.of(tank(1, donor, scaled(new PassiveNetwork.Reservoir(1, 0, donor).inventory().moles(), "sulfur", 2)), tank(2, vessel(350, 1e5, .1, 0), null)),
                        List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE))),
                new PassiveNetwork(List.of(supply, tank(2, vessel(350, 2e5, .1, 0), null), new PassiveNetwork.Reservoir(3, 0, MODEL.initialNitrogenCharge(1, 350, 101325, NOOP), NodeKind.VOID)),
                        List.of(new PassiveNetwork.Pipe(4, 0, 1, LINE), new PassiveNetwork.Pipe(5, 1, 2, LINE))),
                new PassiveNetwork(List.of(tank(1, donor, scaled(new PassiveNetwork.Reservoir(1, 0, donor).inventory().moles(), "sulfur", 2)),
                        new PassiveNetwork.Reservoir(2, 0, donor, NodeKind.JUNCTION), tank(3, vessel(350, 1e5, .1, 0), null)),
                        List.of(new PassiveNetwork.Pipe(4, 0, 1, LINE), new PassiveNetwork.Pipe(5, 1, 2, LINE))));
        var elsewhere = plan(Map.of(999L, List.of(term("chloride_hydrolysis", .1))), Map.of(998L, List.of(term("asphaltene_reaction", .5))), Map.of(997L, List.of(record("caustic_on_oil"))));
        assertFalse(elsewhere.empty());
        for (var graph : fixtures) {
            var solved = solve(graph, 5);
            var three = TagTransport.apply(tags, graph, solved);
            assertSameTags(solved, three, "the three-parameter call is the solver's own pass");
            assertSameTags(three, TagTransport.apply(tags, graph, solved, com.wormzjl.icheme.science.reaction.TagPlan.EMPTY), "the empty plan");
            assertSameTags(three, TagTransport.apply(tags, graph, solved, elsewhere), "a plan of other nodes and pipes");
            var applied = TagTransport.run(tags, graph, solved, elsewhere);
            for (int t = 0; t < tags.tagCount(); t++) { assertEquals(0, applied.used()[t]); assertEquals(0, applied.made()[t]); }
        }
    }

    // 12. D-r1: a stirred vessel at steady through-flow transforms k tau / (1 + k tau) of what arrives, at any interval length.
    @Test void aStirredVesselAtSteadyThroughFlowConvertsKTauOverOnePlusKTau() {
        double held = 10, flow = 1, k = .05, tau = held / flow, inflow = 2e-3;
        int kinds = TagTransport.REMOVALS.size();
        for (double ratio : new double[]{.1, 1, 10}) {
            double dt = ratio * tau, supplied = inflow * flow * dt;
            var rows = new TagTransport.Rows(3, new boolean[]{true, false, true}, new boolean[3], new double[]{0, held, 0}, new double[kinds][3], new int[]{0, 1}, new int[]{1, 2},
                    new double[]{flow * dt, flow * dt}, new double[]{0, held, 0}, new double[kinds][3], new double[]{flow * dt, flow * dt}, TagTransport.outgoing(3, new int[]{0, 1}),
                    new double[]{0, k * dt * held, 0}, null, null);
            double end = 0; TagTransport.Solved solved = null;
            for (int interval = 0; interval < 5000; interval++) {
                solved = solve(rows, new double[][]{{0, end + supplied, 0}});
                double next = solved.end()[0][1];
                if (Math.abs(next - end) <= 1e-18 * supplied) { end = next; break; }
                end = next;
            }
            double converted = solved.reacted()[0][1] / supplied;
            assertEquals(k * tau / (1 + k * tau), converted, 1e-9, "dt / tau " + ratio);
            assertEquals(supplied, solved.reacted()[0][1] + solved.toFixed()[0][1], 1e-15 * supplied, "steady: what arrives reacts or leaves");
        }
    }

    // 13. D-r1, D-r7: a closed vessel transforms k dt / (1 + k dt) per interval; the acid lands on the water, else on the lightest cut with liquid.
    @Test void aClosedVesselTransformsKDtOverOnePlusKDtAndPlacesTheAcid() {
        double k = .038, dt = 20;
        int hydrolysable = tag("hydrolysable_chloride"), acid = tag("acid_chloride");
        for (boolean wet : new boolean[]{true, false}) {
            var state = wet ? vessel(330, 3e5, .3, .3) : vessel(330, 3e5, .5, 0);
            var graph = new PassiveNetwork(List.of(tank(1, state, stock(state, "hydrolysable_chloride", pc11, 1e-3, "acid_chloride", water, 0.0, "acid_chloride", pc05, 0.0, "acid_chloride", pc11, 0.0))), List.of());
            var solved = solve(graph, dt);
            var applied = TagTransport.run(tags, graph, solved, plan(Map.of(1L, List.of(term("chloride_hydrolysis", k))), Map.of(), Map.of()));
            assertBalanced(tags, graph, applied);
            var end = applied.result().graph().reservoirs().getFirst().inventory().tags();
            double start = 1e-3, share = k * dt / (1 + k * dt);
            assertEquals(start * (1 - share), end.total(hydrolysable), 1e-15 * start, "keeps 1 / (1 + k dt)");
            assertEquals(start * share, end.total(acid), 1e-15 * start, "chlorine mole for mole");
            int target = wet ? water : pc05;
            assertEquals(start * share, end.get(acid, target), 1e-15 * start, wet ? "on the water" : "on the lightest cut with liquid");
        }
    }

    // 14. D-r2: a passage converts X of what the link carried; it arrives at the receiver as product.
    @Test void aPassageConvertsXOfWhatTheLinkCarried() {
        var donor = vessel(350, 3e5, .5, 0); var after = vessel(350, 1e5, .1, 0);
        int hydrolysable = tag("hydrolysable_chloride"), acid = tag("acid_chloride");
        var graph = new PassiveNetwork(List.of(tank(1, donor, stock(donor, "hydrolysable_chloride", pc11, 1e-3, "hydrolysable_chloride", pc05, 2e-3)),
                tank(2, after, stock(after, "hydrolysable_chloride", pc11, 0.0, "hydrolysable_chloride", pc05, 0.0, "acid_chloride", pc05, 0.0, "acid_chloride", pc11, 0.0))),
                List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE)));
        var solved = solve(graph, 5);
        var none = TagTransport.apply(tags, graph, solved);
        double arrived = none.graph().reservoirs().get(1).inventory().tags().total(hydrolysable);
        assertTrue(arrived > 0);
        double x = .4;
        var applied = TagTransport.run(tags, graph, solved, plan(Map.of(), Map.of(3L, List.of(term("chloride_hydrolysis", x))), Map.of()));
        assertBalanced(tags, graph, applied);
        var receiver = applied.result().graph().reservoirs().get(1).inventory().tags();
        assertEquals(arrived * (1 - x), receiver.total(hydrolysable), 1e-12 * arrived, "1 - X arrives as the tag");
        assertEquals(arrived * x, receiver.total(acid), 1e-12 * arrived, "X arrives as product");
        assertEquals(arrived * x, applied.made()[acid], 1e-12 * arrived);
        assertEquals(none.graph().reservoirs().get(0).inventory().tags().total(hydrolysable), applied.result().graph().reservoirs().get(0).inventory().tags().total(hydrolysable), 1e-15,
                "the donor keeps what it kept");
    }

    // 15. D-r6: caustic at once uses up the smaller reactant by the ratio; the salt keeps the chlorine.
    @Test void causticAtOnceUsesUpTheSmallerReactantAndKeepsTheChlorine() {
        double ratio = 0.039997 / 0.035453;
        int hydrolysable = tag("hydrolysable_chloride"), caustic = tag("caustic"), salt = tag("salt");
        var state = vessel(330, 3e5, .3, .3);
        for (double[] amounts : new double[][]{{1e-3, 2e-3}, {3e-3, 1e-3}}) {
            var graph = new PassiveNetwork(List.of(tank(1, state, stock(state, "hydrolysable_chloride", pc11, amounts[0], "caustic", water, amounts[1], "caustic", pc11, 0.0, "caustic", pc05, 0.0))), List.of());
            var solved = solve(graph, 5);
            var applied = TagTransport.run(tags, graph, solved, plan(Map.of(), Map.of(), Map.of(1L, List.of(record("caustic_on_oil")))));
            assertBalanced(tags, graph, applied);
            var start = graph.reservoirs().getFirst(); var end = applied.result().graph().reservoirs().getFirst().inventory().tags();
            double reacted = Math.min(amounts[0], amounts[1] / ratio);
            assertEquals(amounts[0] - reacted, end.total(hydrolysable), 1e-15, "chloride left");
            assertEquals(amounts[1] - reacted * ratio, end.total(caustic), 1e-15, "caustic left");
            assertTrue(end.total(hydrolysable) == 0 || end.total(caustic) == 0, "the smaller is used up exactly");
            assertEquals(total(start, tags, salt) + reacted, end.total(salt), 1e-15, "salt by the chlorine");
            // The salt made stands on the oil's cuts (the even re-spread spreads it over the cuts with liquid, not on pc11 alone).
            assertEquals(end.get(salt, pc05) + end.get(salt, pc11) - start.inventory().tags().get(salt, pc05) - start.inventory().tags().get(salt, pc11), reacted, 1e-15, "on the oil's cuts");
            double chlorine = total(start, tags, hydrolysable) + total(start, tags, salt);
            assertEquals(chlorine, end.total(hydrolysable) + end.total(salt), 1e-15 * chlorine, "chlorine exact");
        }
    }

    // 16. D-r3, D-r6: hydrolysis, then caustic in water, in one pass, three intervals: chlorine exact.
    @Test void hydrolysisThenCausticInOnePassKeepsTheChlorineOverThreeIntervals() {
        int hydrolysable = tag("hydrolysable_chloride"), acid = tag("acid_chloride"), caustic = tag("caustic"), salt = tag("salt");
        var state = vessel(330, 3e5, .3, .3);
        var graph = new PassiveNetwork(List.of(tank(1, state, stock(state, "hydrolysable_chloride", pc11, 1e-3, "caustic", water, 5e-4, "acid_chloride", water, 0.0))), List.of());
        var plan = plan(Map.of(1L, List.of(term("chloride_hydrolysis", .02))), Map.of(), Map.of(1L, List.of(record("caustic_in_water"))));
        var first = graph.reservoirs().getFirst();
        double chlorine = total(first, tags, hydrolysable) + total(first, tags, acid) + total(first, tags, salt);
        for (int interval = 0; interval < 3; interval++) {
            var solved = solve(graph, 20);
            var applied = TagTransport.run(tags, graph, solved, plan);
            assertBalanced(tags, graph, applied);
            graph = applied.result().graph();
            var end = graph.reservoirs().getFirst().inventory().tags();
            assertEquals(chlorine, end.total(hydrolysable) + end.total(acid) + end.total(salt), 1e-15 * chlorine, "interval " + interval + ": chlorine exact");
            assertTrue(end.total(caustic) >= 0 && end.total(acid) >= 0);
            assertTrue(end.total(acid) == 0 || end.total(caustic) == 0, "interval " + interval + ": the acid made met the caustic in the same pass");
            System.out.println("WP4A_CHAIN interval " + interval + ": hydrolysable " + end.total(hydrolysable) + " acid " + end.total(acid) + " caustic " + end.total(caustic) + " salt " + end.total(salt));
        }
    }

    // 16a. Batch 2026-12-04-steam-generation, plan 3.1a: the tag pass's counters where acid meets hard water (a desalter's
    // wash), with caustic_in_water alone (the plan before the record) and with hardness_in_water after it; and the pass
    // without a plan. The at-once records settle after the solve, so they cost no factorization or solve.
    @Test void hardnessInWaterAddsNoTagPassCounterWhereAcidMeetsHardWater() {
        var state = vessel(330, 3e5, .3, .3);
        var graph = new PassiveNetwork(List.of(tank(1, state, stock(state, "acid_chloride", water, 1e-3, "hardness", water, 1e-3, "salt", water, 0.0)), tank(2, vessel(330, 1e5, .1, .1), null)),
                List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE)));
        var solved = solve(graph, 5);
        var before = plan(Map.of(), Map.of(), Map.of(1L, List.of(record("caustic_in_water"))));
        var after = plan(Map.of(), Map.of(), Map.of(1L, List.of(record("caustic_in_water"), record("hardness_in_water"))));
        var none = counted(() -> TagTransport.apply(tags, graph, solved));
        TagTransport.Applied[] out = new TagTransport.Applied[2];
        var without = counted(() -> out[0] = TagTransport.run(tags, graph, solved, before));
        var with = counted(() -> out[1] = TagTransport.run(tags, graph, solved, after));
        System.out.println("HARDNESS_COUNTERS passes, factorizations, solves: no plan " + Arrays.toString(none) + " without the record " + Arrays.toString(without) + " with it " + Arrays.toString(with));
        assertArrayEquals(without, with, "the record adds no counted work");
        assertBalanced(tags, graph, out[0]); assertBalanced(tags, graph, out[1]);
        int acid = tag("acid_chloride"), hardness = tag("hardness");
        assertEquals(0, out[0].used()[hardness], "without the record the hardness stays");
        assertTrue(out[1].used()[hardness] > 0, "with it the hardness takes the acid");
        assertEquals(out[1].used()[hardness], out[1].used()[acid] * 0.10009 / 2 / 0.035453, 1e-15 * out[1].used()[hardness], "1.41159 kg per kg of chlorine");
    }

    // 17. D-r4: a reacting tag costs its own factorization per carrier it is held on; the empty plan none.
    @Test void aReactingTagCostsOneFactorizationPerCarrierAndTheEmptyPlanNone() {
        var donor = vessel(350, 3e5, .5, 0);
        var graph = new PassiveNetwork(List.of(tank(1, donor, scaled(new PassiveNetwork.Reservoir(1, 0, donor).inventory().moles(), "sulfur", 2)), tank(2, vessel(350, 1e5, .1, 0), null)),
                List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE)));
        var solved = solve(graph, 5);
        int resins = tag("resins");
        assertEquals(0, tags.profileAt(resins, pc05), "the resins sit on the heavy cut only");
        assertTrue(tags.profileAt(resins, pc11) > 0);
        var plan = plan(Map.of(1L, List.of(term("resin_reaction", 1e-4)), 2L, List.of(term("resin_reaction", 1e-4))), Map.of(), Map.of());
        var none = counted(() -> TagTransport.apply(tags, graph, solved));
        var empty = counted(() -> TagTransport.apply(tags, graph, solved, com.wormzjl.icheme.science.reaction.TagPlan.EMPTY));
        TagTransport.Applied[] out = new TagTransport.Applied[1];
        var planned = counted(() -> out[0] = TagTransport.run(tags, graph, solved, plan));
        assertArrayEquals(none, empty, "the empty plan costs nothing more");
        assertEquals(none[1] + 1, planned[1], "one more factorization: the resins alone on crude_pc11");
        // The resins left the shared system of crude_pc11 and the cores and the cracked mass they make joined it (T2: cracked
        // too, old count none + 1): two back-substitutions more.
        assertEquals(none[2] + 2, planned[2], "two back-substitutions more: the cores and cracked on crude_pc11");
        assertBalanced(tags, graph, out[0]);
        int cores = tag("asphaltene_cores");
        assertTrue(out[0].used()[resins] > 0);
        assertEquals(.55 * out[0].used()[resins], out[0].made()[cores], 1e-15 * out[0].used()[resins], "0.55 kg of cores per kg of resins");
        int cracked = tag("cracked");
        assertEquals(.45 * out[0].used()[resins], out[0].made()[cracked], 1e-15 * out[0].used()[resins], "T2: 0.45 kg of cracked per kg of resins");
        for (int t = 0; t < tags.tagCount(); t++) if (t != cores && t != cracked) assertEquals(0, out[0].made()[t], tags.tags().get(t).id());
        System.out.println("TAG_COUNTERS case17 empty " + Arrays.toString(none) + " planned " + Arrays.toString(planned));
    }

    // 18. D-r9: the cores above 1.3 x the node's resins leave at once, 0.7 of them as coke on the carrier they sat on.
    @Test void theCoresAboveTheLimitCokeAtOnceFromEachCarrierInProportion() {
        int cores = tag("asphaltene_cores"), resins = tag("resins"), coke = tag("coke_fines");
        int record = record("core_coking");
        double factor = ((com.wormzjl.icheme.science.reaction.Reaction.Transfer) RECORDS.get(record).law()).limit().orElseThrow().factor();
        var state = vessel(330, 3e5, .5, 0);
        for (double[] amounts : new double[][]{{2e-3, 6e-3, 2e-3}, {2e-4, 6e-4, 2e-3}}) {
            var graph = new PassiveNetwork(List.of(tank(1, state, stock(state, "asphaltene_cores", pc05, amounts[0], "asphaltene_cores", pc11, amounts[1], "resins", pc11, amounts[2], "resins", pc05, 0.0))), List.of());
            var solved = solve(graph, 5);
            var applied = TagTransport.run(tags, graph, solved, plan(Map.of(), Map.of(), Map.of(1L, List.of(record))));
            assertBalanced(tags, graph, applied);
            var start = graph.reservoirs().getFirst().inventory().tags(); var end = applied.result().graph().reservoirs().getFirst().inventory().tags();
            double held = amounts[0] + amounts[1], e = Math.max(0, held - factor * amounts[2]);
            assertEquals(held - e, end.total(cores), 1e-15, "the cores keep factor x resins");
            for (int c : new int[]{pc05, pc11}) {
                double taken = start.get(cores, c) * (e / held);
                assertEquals(start.get(cores, c) - taken, end.get(cores, c), 1e-15, "in proportion on carrier " + c);
                assertEquals(start.get(coke, c) + .7 * taken, end.get(coke, c), 1e-15, "0.7 of it as coke on carrier " + c);
            }
            assertEquals(start.total(resins), end.total(resins), "the resins stay");
            if (e == 0) assertEquals(0, applied.used()[cores], "below the limit nothing");
        }
    }

    // ---------------- the thermal cracking term (T2) ----------------

    /** A plan with the first-order terms {@code nodes}, the at-once records {@code atOnce} and the cracking terms {@code cracks} (T2). */
    private static com.wormzjl.icheme.science.reaction.TagPlan cracking(Map<Long, List<com.wormzjl.icheme.science.reaction.TagPlan.Term>> nodes, Map<Long, List<Integer>> atOnce,
                                                                         Map<Long, List<com.wormzjl.icheme.science.reaction.TagPlan.Crack>> cracks) {
        return com.wormzjl.icheme.science.reaction.TagPlan.of(RECORDS, nodes, Map.of(), atOnce, Map.of(), Map.of(), Map.of(), cracks);
    }
    private static com.wormzjl.icheme.science.reaction.TagPlan.Crack crack(int carrier, double k) {
        return new com.wormzjl.icheme.science.reaction.TagPlan.Crack(record("thermal_cracking"), carrier, k);
    }
    /** The spent tags of carrier {@code c} in {@code held} (plan 5.1), kg. */
    private double spent(TagSet held, int c) {
        double s = 0;
        for (String id : com.wormzjl.icheme.science.solute.CrackingPlan.SPENT) s += held.get(tag(id), c);
        return s;
    }

    /**
     * T2 test 2 (a): one closed vessel, a cracking term on the heavy cut alone, a fixed k: over three intervals cracked follows
     * {@code cracked_end (1 + k dt) = cracked_start + k dt (m_c - S_c)} to 1e-14, {@code S_c} the four spent tags; the other
     * cut's cracked stays; no record reacts (no use, no product), and the ledger books the net as made.
     */
    @Test void aCrackingTermMovesKDtOfTheReactingMassIntoCrackedByItsClosedForm() {
        double k = .0321, dt = 5;
        int cracked = tag("cracked");
        var state = vessel(700, 30e5, .5, 0);
        var graph = new PassiveNetwork(List.of(tank(1, state, stock(state, "cracked", pc11, 1.5, "cracked", pc05, .25))), List.of());
        var plan = cracking(Map.of(), Map.of(), Map.of(1L, List.of(crack(pc11, k))));
        assertEquals(k, plan.largestNodeCoefficient(), "a cracking term counts in a span's parts");
        double mass = graph.reservoirs().getFirst().inventory().moles()[pc11] * mw[pc11];
        var held0 = graph.reservoirs().getFirst().inventory().tags();
        double s = spent(held0, pc11), expected = held0.get(cracked, pc11), other = held0.get(cracked, pc05);
        for (int interval = 1; interval <= 3; interval++) {
            var solved = solve(graph, dt);
            var applied = TagTransport.run(tags, graph, solved, plan);
            assertBalanced(tags, graph, applied);
            graph = applied.result().graph();
            var end = graph.reservoirs().getFirst().inventory().tags();
            expected = (expected + k * dt * (mass - s)) / (1 + k * dt);
            assertEquals(expected, end.get(cracked, pc11), 1e-14 * expected, "interval " + interval + ": the closed form");
            assertEquals(other, end.get(cracked, pc05), 1e-14 * other, "no term on the light cut: its cracked stays");
            assertEquals(s, spent(end, pc11), 1e-14 * s, "the spent tags stay");
            for (int t = 0; t < tags.tagCount(); t++) if (t != cracked) { assertEquals(0, applied.made()[t], tags.tags().get(t).id()); assertEquals(0, applied.used()[t], tags.tags().get(t).id()); }
        }
        System.out.printf(Locale.ROOT, "T2_TERM k %.4f 1/s, dt %.0f s: cracked %.6f kg of %.3f kg of pc11 after three intervals (reacting %.3f kg)%n", k, dt, expected, mass, mass - s);
    }

    /**
     * T2 test 2 (b, d): with the asphaltenes' and resins' terms and the cores' coking at once, the source reads the four spent
     * tags' end amounts; the asphaltenes at Wiehe's rate make 0.825 cores and 0.175 cracked, the resins 0.55 and 0.45; (c) a
     * carrier whose spent tags exceed its mass has no source: cracked only keeps {@code 1 / (1 + k dt)} of what it had.
     */
    @Test void theSourceReadsTheSpentTagsEndAmountsAndTheRecordsMakeCracked() {
        double t = 673.15, dt = 30, k = .004;
        int cracked = tag("cracked"), asphaltenes = tag("asphaltenes"), resins = tag("resins"), cores = tag("asphaltene_cores"), coke = tag("coke_fines");
        double ka = ((com.wormzjl.icheme.science.reaction.Reaction.FirstOrder) RECORDS.get(record("asphaltene_reaction")).law()).k(t);
        double kr = ((com.wormzjl.icheme.science.reaction.Reaction.FirstOrder) RECORDS.get(record("resin_reaction")).law()).k(t);
        assertEquals(4.333e-4, ka, 1e-15, "Wiehe's rate at 400 C");
        var state = vessel(t, 30e5, .5, 0);
        double mass = new PassiveNetwork.Reservoir(0, 0, state).inventory().moles()[pc11] * mw[pc11];
        double a0 = .25 * mass, r0 = .2 * mass, c0 = .3 * mass, f0 = 0, x0 = .02 * mass;
        var graph = new PassiveNetwork(List.of(tank(1, state, stock(state, "asphaltenes", pc11, a0, "resins", pc11, r0, "asphaltene_cores", pc11, c0, "coke_fines", pc11, f0, "cracked", pc11, x0,
                "asphaltenes", pc05, 0.0, "resins", pc05, 0.0, "cracked", pc05, 0.0))), List.of());
        var plan = cracking(Map.of(1L, List.of(term("asphaltene_reaction", ka), term("resin_reaction", kr))), Map.of(1L, List.of(record("core_coking"))), Map.of(1L, List.of(crack(pc11, k))));
        var applied = TagTransport.run(tags, graph, solve(graph, dt), plan);
        assertBalanced(tags, graph, applied);
        var end = applied.result().graph().reservoirs().getFirst().inventory().tags();
        double a = a0 / (1 + ka * dt), r = r0 / (1 + kr * dt);
        double made = .175 * (a0 - a) + .45 * (r0 - r), heldCores = c0 + .825 * (a0 - a) + .55 * (r0 - r);
        double excess = Math.max(0, heldCores - 1.3 * r), fines = f0 + .7 * excess;
        assertTrue(excess > 0, "the cores coke in the pass");
        assertEquals(a, end.get(asphaltenes, pc11), 1e-14 * a0); assertEquals(r, end.get(resins, pc11), 1e-14 * r0);
        assertEquals(heldCores - excess, end.get(cores, pc11), 1e-13 * c0, "the cores after the coking"); assertEquals(fines, end.get(coke, pc11), 1e-13 * c0);
        double s = a + r + (heldCores - excess) + fines;
        assertEquals(s, spent(end, pc11), 1e-13 * s);
        double expected = (x0 + made + k * dt * (mass - s)) / (1 + k * dt);
        assertEquals(expected, end.get(cracked, pc11), 1e-14 * expected, "cracked from the spent tags' end amounts");
        // (d) Without the cracking term the records still make cracked: 0.175 of the asphaltenes, 0.45 of the resins.
        var plain = TagTransport.run(tags, graph, solve(graph, dt), cracking(Map.of(1L, List.of(term("asphaltene_reaction", ka))), Map.of(), Map.of()));
        assertBalanced(tags, graph, plain);
        var only = plain.result().graph().reservoirs().getFirst().inventory().tags();
        assertEquals(.175 * (a0 - a), only.get(cracked, pc11) - x0, 1e-13 * a0, "0.175 of the asphaltenes become cracked");
        assertEquals(.825 * (a0 - a), only.get(cores, pc11) - c0, 1e-13 * a0, "0.825 become cores");
        // (c) Spent tags above the carrier's mass: no source.
        var over = new PassiveNetwork(List.of(tank(1, state, stock(state, "resins", pc11, 1.1 * mass, "cracked", pc11, x0, "asphaltenes", pc11, 0.0, "asphaltene_cores", pc11, 0.0, "coke_fines", pc11, 0.0))), List.of());
        var none = TagTransport.run(tags, over, solve(over, dt), cracking(Map.of(), Map.of(), Map.of(1L, List.of(crack(pc11, k)))));
        assertBalanced(tags, over, none);
        assertEquals(x0 / (1 + k * dt), none.result().graph().reservoirs().getFirst().inventory().tags().get(cracked, pc11), 1e-14 * x0, "no reacting mass: no source");
    }

    // ---------------- accounts with a sign (WP4d-1) ----------------

    /** {@code node}'s tags at its defaults with tag {@code id} on carrier {@code c} set to {@code kg}, on the axis's accounts. */
    private TagSet debt(PassiveNetwork.Reservoir node, String id, int c, double kg) {
        var held = tags.defaults(node.inventory().moles()).kg(); held[tag(id)][c] = kg;
        return tags.set(held);
    }
    /** Whether the interval booked a {@code FLUSH} of tag {@code id} (a roundoff set to 0 or a carrier flushed). */
    private boolean flushed(PassiveIntervalSolver.Result result, String id) {
        for (var b : result.tagBoundaries()) if (b.kind() == ConservativeTransport.BoundaryTransfer.Kind.FLUSH && b.kg().total(tag(id)) != 0) return true;
        return false;
    }

    @Test void aDebtOnAStreamPassesTwoVesselsAndAJunctionAndArrivesWhole() {
        // A wet donor holding an acid_chloride debt on its water, a vessel, a junction and a last vessel, each lower in pressure.
        var donor = vessel(330, 4e5, .3, .3);
        var first = new PassiveNetwork.Reservoir(1, 0, donor);
        double d = -2e-3;
        var graph = PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(tank(1, donor, debt(first, "acid_chloride", water, d)), tank(2, vessel(330, 3e5, .3, .3), null),
                new PassiveNetwork.Reservoir(3, 0, vessel(330, 2.5e5, .3, .3), NodeKind.JUNCTION), tank(4, vessel(330, 2e5, .3, .3), null)),
                List.of(new PassiveNetwork.Pipe(5, 0, 1, LINE), new PassiveNetwork.Pipe(6, 1, 2, LINE), new PassiveNetwork.Pipe(7, 2, 3, LINE))), MODEL);
        var result = solve(graph, 20);
        assertBalanced(tags, graph, result);
        assertFalse(flushed(result, "acid_chloride"), "nothing of the debt flushed");
        int t = tag("acid_chloride"); double sum = 0;
        for (var n : result.graph().reservoirs()) { double held = n.inventory().tags().total(t); assertTrue(held <= 0, "node " + n.id() + " holds " + held); sum += held; }
        double moved = result.graph().reservoirs().get(1).inventory().tags().total(t);
        System.out.printf(Locale.ROOT, "WP4D1_STREAM debt %.6e kg: end %.15e kg over the four nodes; the second vessel %.6e, the junction %.6e, the last %.6e%n",
                d, sum, moved, result.graph().reservoirs().get(2).inventory().tags().total(t), result.graph().reservoirs().get(3).inventory().tags().total(t));
        assertEquals(d, sum, 1e-12 * Math.abs(d), "the debt arrives whole");
        assertTrue(moved < 0, "the debt moved with the stream");
        assertTrue(result.graph().reservoirs().get(3).inventory().tags().total(t) < 0, "through the junction to the last vessel");
    }

    /**
     * WP6 P3a, the donor that ends dry: a vessel with a little free water whose boot drains it within the interval, so its
     * link drew aqueous water but its end state holds none. The donor's end state decides: it holds its salt on its liquid
     * water (the oil's dissolved water), and its link moves the salt with all the liquid water it carried, aqueous and
     * dissolved. The salt's mass is exact, nothing strands (the salt stays on the water), and the shares are printed.
     */
    @Test void aDonorThatEndsWithoutFreeWaterSendsItsIonsWithAllTheLiquidWater() {
        var donor = vessel(330, 3e5, .3, 2e-4);
        assertTrue(FluidThermodynamics.holdsPhase(donor, FluidThermodynamics.AQUEOUS), "free water at the start");
        var first = new PassiveNetwork.Reservoir(1, 0, donor);
        var kg = tags.defaults(first.inventory().moles()).kg(); int salt = tag("salt");
        java.util.Arrays.fill(kg[salt], 0); kg[salt][water] = 5;
        var graph = new PassiveNetwork(List.of(tank(1, donor, TagSet.of(kg, mw.length)), tank(2, MODEL.initialNitrogenCharge(1, 330, 101325, NOOP), null)),
                List.of(new PassiveNetwork.Pipe(3, 0, 1, List.of(LINE), new FlowControl.Passive(), 0, null, PhasePort.BOOT_WATER, PhasePort.BULK)));
        var result = solve(graph, 4);
        assertBalanced(tags, graph, result);
        var transfer = result.pipeTransfers().getFirst().forward().phaseMoles();
        var donorEnd = result.graph().reservoirs().get(0);
        double aqueous = transfer[1][water], dissolved = transfer[0][water];
        assertTrue(aqueous > 0, "the link drew free water");
        assertTrue(donorEnd.state().slot(FluidThermodynamics.AQUEOUS) < 0 || donorEnd.state().aqueousAmountsView()[water] == 0, "the donor ends without free water");
        var arrived = result.graph().reservoirs().get(1).inventory().tags(); var kept = donorEnd.inventory().tags();
        double liquid = donorEnd.inventory().moles()[water] * (1 - donorEnd.state().vaporAmountsView()[water] / donorEnd.state().totals()[water]);
        System.out.printf(java.util.Locale.ROOT, "WP6P3A_DRAINED salt arrived %.9f of 5 kg (the link's water: %.6e mol aqueous, %.6e dissolved), kept %.9f on the donor's %.6e mol of liquid water%n",
                arrived.get(salt, water), aqueous, dissolved, kept.get(salt, water), liquid);
        assertEquals(5 * (aqueous + dissolved) / (liquid + aqueous + dissolved), arrived.get(salt, water), 1e-9 * 5, "the salt with all the liquid water moved");
        assertEquals(5, arrived.get(salt, water) + kept.get(salt, water), 1e-12 * 5, "the salt's mass exact");
        for (int c = 0; c < mw.length; c++) if (c != water) { assertEquals(0, arrived.get(salt, c), 0); assertEquals(0, kept.get(salt, c), 0, "nothing strands off the water"); }
    }

    /** A node's free water at its end, mol: its water's moles times the aqueous phase's share of them (WP6 P3a). */
    private double freeWater(PassiveNetwork.Reservoir node) {
        return node.inventory().moles()[water] * (node.state().aqueousAmountsView()[water] / node.state().totals()[water]);
    }

    @Test void anAmmoniumDebtFollowsTheWatersLiquidOnATwoPhaseStream() {
        // As the aqueous port's salt: what arrives is the donor's debt times O / (N + O) of the free water moved (WP6 P3a: the
        // liquid water before; moved pin -0.5959494 -> -0.5960508).
        var donor = vessel(330, 3e5, .3, .3);
        var first = new PassiveNetwork.Reservoir(1, 0, donor);
        double d = -5;
        var graph = new PassiveNetwork(List.of(tank(1, donor, debt(first, "ammonium", water, d)), tank(2, MODEL.initialNitrogenCharge(1, 330, 101325, NOOP), null)),
                List.of(new PassiveNetwork.Pipe(3, 0, 1, List.of(LINE), new FlowControl.Passive(), 0, null, PhasePort.BOOT_WATER, PhasePort.BULK)));
        var result = solve(graph, 2);
        assertBalanced(tags, graph, result);
        assertFalse(flushed(result, "ammonium"));
        var transfer = result.pipeTransfers().getFirst().forward().phaseMoles();
        var donorEnd = result.graph().reservoirs().get(0);
        double o = transfer[1][water];
        double n = freeWater(donorEnd);
        double arrived = result.graph().reservoirs().get(1).inventory().tags().get(tag("ammonium"), water);
        assertTrue(o > 0);
        assertEquals(d * o / (n + o), arrived, 1e-9 * Math.abs(d), "the water's debt leaves in the ratio of the water moved");
        for (int c = 0; c < mw.length; c++) if (c != water) assertEquals(0, result.graph().reservoirs().get(1).inventory().tags().get(tag("ammonium"), c), "only the water carries ammonium");
    }

    @Test void anAcidChlorideDebtOnAVapourCarrierFollowsTheVapour() {
        // A vapour of nitrogen with 0.5 mol % of the light cut at 520 K: the cut holds no liquid through the interval, so its
        // acid_chloride rides the gas.
        var n = new double[mw.length]; n[nitrogen] = .995; n[pc05] = .005;
        var unit = MODEL.flashTP(520, 2e5, n, NOOP); for (int c = 0; c < n.length; c++) n[c] /= unit.volume();
        var donor = MODEL.flashTP(520, 2e5, n, NOOP);
        assertFalse(FluidThermodynamics.holdsLiquid(donor));
        var first = new PassiveNetwork.Reservoir(1, 0, donor);
        double d = -1e-3;
        var graph = new PassiveNetwork(List.of(tank(1, donor, debt(first, "acid_chloride", pc05, d)), tank(2, MODEL.initialNitrogenCharge(1, 520, 101325, NOOP), null)),
                List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE)));
        var result = solve(graph, 2);
        assertBalanced(tags, graph, result);
        assertFalse(flushed(result, "acid_chloride"));
        double o = result.pipeTransfers().getFirst().forward().phaseMoles()[2][pc05], end = result.graph().reservoirs().get(0).inventory().moles()[pc05];
        double arrived = result.graph().reservoirs().get(1).inventory().tags().get(tag("acid_chloride"), pc05);
        assertTrue(o > 0);
        assertFalse(FluidThermodynamics.holdsLiquid(result.graph().reservoirs().get(0).state()), "the donor stays a vapour");
        assertEquals(0, result.pipeTransfers().getFirst().forward().phaseMoles()[0][pc05], "no liquid of the cut moved");
        assertEquals(d * o / (end + o), arrived, 1e-12 * Math.abs(d), "the debt leaves with the cut's vapour");
    }

    // ---------------- the salt's posting at a dry heat side (WP4d-2) ----------------

    /** An island of the refinery package on nitrogen, hydrogen chloride, ammonia and the water; and one without the acid. */
    private static final FluidThermodynamics SALT = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery").on(List.of("Nitrogen", "HydrogenChloride", "Ammonia"));
    private static final FluidThermodynamics NO_ACID = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery").on(List.of("Nitrogen", "Ammonia"));
    private static final com.wormzjl.icheme.science.reaction.Reaction.Equilibrium SALT_LAW = (com.wormzjl.icheme.science.reaction.Reaction.Equilibrium) RECORDS.get(record("ammonium_chloride")).law();
    private static final double M_CL = .035453, M_N = .014007, BAR = 1.5;
    private static final long SUPPLY = 100, DRAIN = 101, FIRST = 10, SECOND = 11;

    private static int tagOf(FluidThermodynamics model, String id) {
        var axis = model.tagModel();
        for (int t = 0; t < axis.tagCount(); t++) if (axis.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    /** 1 m3 of gas at {@code t} and {@code p}: mole fractions {@code hcl} (where the model lists it), {@code nh3}, {@code vapour} of water, the rest nitrogen. */
    private static FluidThermodynamics.State gas(FluidThermodynamics model, double t, double p, double hcl, double nh3, double vapour) {
        var names = model.components(); var n = new double[model.componentCount()]; double total = p / (FluidThermodynamics.R * t);
        int h = names.indexOf("HydrogenChloride");
        if (h >= 0) n[h] = hcl * total;
        n[names.indexOf("Ammonia")] = nh3 * total; n[model.componentCount() - 1] = vapour * total;
        n[names.indexOf("Nitrogen")] = total * (1 - (h >= 0 ? hcl : 0) - nh3 - vapour);
        var once = model.flashTP(t, p, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        var state = model.flashTP(t, p, n, NOOP);
        assertFalse(FluidThermodynamics.holdsLiquid(state), "a dry gas");
        return state;
    }
    /** A node of {@code state} whose stock is its defaults with both accounts 0, then {@code acid} kg of acid_chloride on the water. */
    private static PassiveNetwork.Reservoir saltNode(FluidThermodynamics model, long id, FluidThermodynamics.State state, NodeKind kind, double acid) {
        var plain = new PassiveNetwork.Reservoir(id, 0, state, kind); var axis = model.tagModel();
        var kg = axis.defaults(plain.inventory().moles()).kg();
        for (String account : new String[]{"acid_chloride", "ammonium"}) Arrays.fill(kg[tagOf(model, account)], 0);
        kg[tagOf(model, "acid_chloride")][model.componentCount() - 1] = acid;
        return new PassiveNetwork.Reservoir(id, 0, state, kind, plain.inventory().withTags(axis.set(kg)));
    }
    private static com.wormzjl.icheme.science.reaction.TagPlan.Salt salt(double kelvin) {
        return new com.wormzjl.icheme.science.reaction.TagPlan.Salt(record("ammonium_chloride"), SALT_LAW.constant(kelvin), BAR);
    }
    private static com.wormzjl.icheme.science.reaction.TagPlan salts(Map<Long, List<com.wormzjl.icheme.science.reaction.TagPlan.Salt>> salts) {
        return com.wormzjl.icheme.science.reaction.TagPlan.of(RECORDS, Map.of(), Map.of(), Map.of(), salts);
    }
    private static TagTransport.Applied pass(FluidThermodynamics model, PassiveNetwork graph, double seconds, com.wormzjl.icheme.science.reaction.TagPlan plan) {
        var solved = new PassiveIntervalSolver(model).solve(graph, seconds, PassiveIntervalSolver.Settings.defaults(), NOOP);
        return TagTransport.run(model.tagModel(), graph, solved, plan);
    }
    /** The salt by hand: {@code xi = min((reacted(P n_a / n_gas, P n_b / n_gas, K) / P) n_gas, n_a, n_b)}, 0 unless both above 0. */
    private static double xi(double nGas, double na, double nb, double k) {
        if (!(na > 0) || !(nb > 0)) return 0;
        double d = com.wormzjl.icheme.science.reaction.SaltEquilibrium.reacted(BAR * na / nGas, BAR * nb / nGas, k);
        return Math.min(d / BAR * nGas, Math.min(na, nb));
    }
    /** What link {@code pipe} moved forward: [gas moles, the acid's gas moles, the base's gas moles]. */
    private static double[] movedGas(FluidThermodynamics model, PassiveIntervalSolver.Result result, long pipe) {
        var names = model.components(); int h = names.indexOf("HydrogenChloride"), a = names.indexOf("Ammonia");
        for (var tr : result.pipeTransfers()) if (tr.pipeId() == pipe) {
            var g = tr.forward().phaseMoles()[2]; double sum = 0;
            for (double v : g) sum += v;
            return new double[]{sum, h >= 0 ? g[h] : 0, g[a]};
        }
        throw new AssertionError(pipe);
    }
    private static double deposit(FluidThermodynamics model, PassiveIntervalSolver.Result result, long pipe, String account) {
        double kg = 0;
        for (var b : result.tagBoundaries()) if (b.nodeId() == pipe && b.kind() == BoundaryTransfer.Kind.DEPOSIT) { assertEquals(-1, b.direction()); kg += b.kg().total(tagOf(model, account)); }
        return kg;
    }
    private static long postings(Runnable run) {
        boolean enabled = SolverDiagnostics.ENABLED;
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        try { run.run(); return SolverDiagnostics.saltPostings.sum(); } finally { SolverDiagnostics.ENABLED = enabled; }
    }
    /** A supply at 1.6 bar and 400 K of {@code supply} through pipe {@link #FIRST} to {@code receiver}. */
    private static PassiveNetwork side(FluidThermodynamics model, PassiveNetwork.Reservoir supply, PassiveNetwork.Reservoir receiver) {
        return new PassiveNetwork(List.of(supply, receiver), List.of(new PassiveNetwork.Pipe(FIRST, 0, 1, LINE)));
    }

    // A. One side at 393.15 K, 1.5 bar, 50 ppm of the acid and 100 ppm of the base: 61.22 % of the acid becomes salt.
    @Test void aDrySideTurnsTheTwoGasesIntoSaltAndPostsTheDebtOnTheReceiversWater() {
        assertEquals(3.0272e-9, SALT_LAW.constant(393.15), 1e-4 * 3.0272e-9, "K at 393.15 K, bar2");
        var graph = side(SALT, saltNode(SALT, SUPPLY, gas(SALT, 400, 1.6e5, 5e-5, 1e-4, 0), NodeKind.GENERATOR, 0), saltNode(SALT, 1, gas(SALT, 400, 1.4e5, 0, 0, 0), NodeKind.RESERVOIR, 0));
        TagTransport.Applied[] applied = new TagTransport.Applied[1];
        long posted = postings(() -> applied[0] = pass(SALT, graph, 5, salts(Map.of(FIRST, List.of(salt(393.15))))));
        var result = applied[0].result(); var m = movedGas(SALT, result, FIRST);
        double expected = xi(m[0], m[1], m[2], SALT_LAW.constant(393.15)), got = deposit(SALT, result, FIRST, "acid_chloride") / M_CL;
        System.out.printf(Locale.ROOT, "WP4D2_A n_gas %.6e mol, acid %.6e, base %.6e: xi %.9e mol (by hand %.9e), %.7e per 1000 mol of gas (%.4f %% of the acid); deposit %.6e kg Cl, %.6e kg N, %.6e kg of salt%n",
                m[0], m[1], m[2], got, expected, 1000 * got / m[0], 100 * got / m[1], got * M_CL, got * M_N, got * SALT_LAW.saltMolarMass());
        assertEquals(1, posted, "one link posted");
        assertEquals(expected, got, 1e-12 * expected, "the salt of what passed");
        assertEquals(3.061066e-2, 1000 * got / m[0], 1e-6 * 3.061066e-2, "A's 3.061066e-2 mol per 1000 mol of gas");
        assertEquals(got * M_N, deposit(SALT, result, FIRST, "ammonium"), 1e-12 * got * M_N, "the base's account by the same moles");
        var drum = result.graph().reservoirs().get(1).inventory().tags(); int w = SALT.componentCount() - 1;
        assertEquals(-got * M_CL, drum.get(tagOf(SALT, "acid_chloride"), w), 1e-12 * got * M_CL, "the acid's debt on the receiver's water");
        assertEquals(-got * M_N, drum.get(tagOf(SALT, "ammonium"), w), 1e-12 * got * M_N, "the base's debt on the receiver's water");
        assertEquals(-got * M_CL, drum.total(tagOf(SALT, "acid_chloride")), 1e-12 * got * M_CL, "on the water alone");
        assertEquals(got * M_CL, applied[0].used()[tagOf(SALT, "acid_chloride")], 1e-12 * got * M_CL);
        assertBalanced(SALT.tagModel(), graph, applied[0]);
    }

    /** Two sides in a row with a junction between, 393.15 K then 373.15 K, over 20 intervals: [xi1, xi2, gas1, gas2] of the last, and the totals. */
    private double[] twoSides(long first, long second) {
        var supply = saltNode(SALT, SUPPLY, gas(SALT, 400, 1.6e5, 5e-5, 1e-4, 0), NodeKind.GENERATOR, 0);
        var junction = saltNode(SALT, 2, gas(SALT, 400, 1.5e5, 0, 0, 0), NodeKind.JUNCTION, 0);
        var drain = saltNode(SALT, DRAIN, gas(SALT, 400, 1.4e5, 0, 0, 0), NodeKind.VOID, 0);
        var graph = PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(supply, junction, drain), List.of(new PassiveNetwork.Pipe(first, 0, 1, LINE), new PassiveNetwork.Pipe(second, 1, 2, LINE))), SALT);
        var plan = salts(Map.of(first, List.of(salt(393.15)), second, List.of(salt(373.15))));
        double supplied = 0, deposited = 0; double[] last = null;
        for (int k = 0; k < 20; k++) {
            var applied = pass(SALT, graph, 5, plan); var result = applied.result();
            assertBalanced(SALT.tagModel(), graph, applied);
            var a = movedGas(SALT, result, first); var b = movedGas(SALT, result, second);
            double x1 = deposit(SALT, result, first, "acid_chloride") / M_CL, x2 = deposit(SALT, result, second, "acid_chloride") / M_CL;
            supplied += a[1]; deposited += x1 + x2;
            assertTrue(deposited <= supplied, "interval " + k + ": deposited " + deposited + " of " + supplied + " mol of the acid supplied");
            last = new double[]{x1, x2, a[0], b[0]};
            graph = result.graph();
        }
        return last;
    }

    // B. The second side reads the first one's debt: the two take what one side at 373.15 K takes.
    @Test void aSecondSideReadsTheFirstSidesDebtSoTheTwoTakeWhatTheColderAloneTakes() {
        var forward = twoSides(FIRST, SECOND);
        double a = forward[0] / forward[2], b = forward[1] / forward[3];
        System.out.printf(Locale.ROOT, "WP4D2_B last interval: xi1 %.7e, xi2 %.7e per mol of gas; sum %.7e (one side at 373.15 K: 4.854568e-5)%n", a, b, a + b);
        assertEquals(3.061066e-5, a, 1e-6 * 3.061066e-5, "the first side as A");
        assertEquals(1.793502e-5, b, 1e-6 * 1.793502e-5, "the second reads the compound less the debt");
        assertEquals(4.854568e-5, a + b, 1e-6 * 4.854568e-5, "path independent");
        // The pipe ids against the flow: the same numbers (the flow order, not the id order).
        var reversed = twoSides(SECOND, FIRST);
        assertEquals(forward[0], reversed[0], 1e-9 * forward[0]); assertEquals(forward[1], reversed[1], 1e-9 * forward[1]);
    }

    // C. Above the deposition temperature (403.0 K): nothing.
    @Test void aSideAboveTheDepositionTemperatureMakesNoSalt() {
        var graph = side(SALT, saltNode(SALT, SUPPLY, gas(SALT, 400, 1.6e5, 5e-5, 1e-4, 0), NodeKind.GENERATOR, 0), saltNode(SALT, 1, gas(SALT, 400, 1.4e5, 0, 0, 0), NodeKind.RESERVOIR, 0));
        TagTransport.Applied[] applied = new TagTransport.Applied[1];
        long posted = postings(() -> applied[0] = pass(SALT, graph, 5, salts(Map.of(FIRST, List.of(salt(408.15))))));
        var none = pass(SALT, graph, 5, com.wormzjl.icheme.science.reaction.TagPlan.EMPTY);
        assertEquals(0, posted);
        for (var b : applied[0].result().tagBoundaries()) assertNotEquals(BoundaryTransfer.Kind.DEPOSIT, b.kind());
        for (String account : new String[]{"acid_chloride", "ammonium"})
            assertEquals(none.result().graph().reservoirs().get(1).inventory().tags().total(tagOf(SALT, account)), applied[0].result().graph().reservoirs().get(1).inventory().tags().total(tagOf(SALT, account)), 0.0, account + " untouched");
    }

    // 4. The acid as an account alone: the supply's stock holds acid_chloride on its water vapour and no compound.
    @Test void theAcidAsAnAccountAloneMakesTheSameSalt() {
        var state = gas(NO_ACID, 400, 1.6e5, 0, 1e-4, .01); double moles = 0;
        for (double v : new PassiveNetwork.Reservoir(0, 0, state).inventory().moles()) moles += v;
        var graph = side(NO_ACID, saltNode(NO_ACID, SUPPLY, state, NodeKind.GENERATOR, 5e-5 * moles * M_CL), saltNode(NO_ACID, 1, gas(NO_ACID, 400, 1.4e5, 0, 0, 0), NodeKind.RESERVOIR, 0));
        var applied = pass(NO_ACID, graph, 5, salts(Map.of(FIRST, List.of(salt(393.15)))));
        var m = movedGas(NO_ACID, applied.result(), FIRST);
        double got = deposit(NO_ACID, applied.result(), FIRST, "acid_chloride") / M_CL;
        System.out.printf(Locale.ROOT, "WP4D2_ACCOUNT xi %.9e mol, %.7e per 1000 mol of gas%n", got, 1000 * got / m[0]);
        assertEquals(xi(m[0], 5e-5 * m[0], m[2], SALT_LAW.constant(393.15)), got, 1e-9 * got, "the account's moles as the compound's");
        assertEquals(3.061066e-2, 1000 * got / m[0], 1e-6 * 3.061066e-2, "A's numbers");
        assertBalanced(NO_ACID.tagModel(), graph, applied);
    }

    // F and G. A debt on the acid: the side reads compound plus debt; a debt larger than the compound makes nothing.
    @Test void aDebtLowersWhatASideTakesAndALargerOneStopsIt() {
        var state = gas(SALT, 400, 1.6e5, 5e-5, 1e-4, .01); double moles = 0;
        for (double v : new PassiveNetwork.Reservoir(0, 0, state).inventory().moles()) moles += v;
        double total = moles;
        for (double[] c : new double[][]{{-2e-5, 1.430075e-2}, {-6e-5, 0}}) {
            var graph = side(SALT, saltNode(SALT, SUPPLY, state, NodeKind.GENERATOR, c[0] * total * M_CL), saltNode(SALT, 1, gas(SALT, 400, 1.4e5, 0, 0, 0), NodeKind.RESERVOIR, 0));
            TagTransport.Applied[] applied = new TagTransport.Applied[1];
            long posted = postings(() -> applied[0] = pass(SALT, graph, 5, salts(Map.of(FIRST, List.of(salt(393.15))))));
            var m = movedGas(SALT, applied[0].result(), FIRST);
            double got = deposit(SALT, applied[0].result(), FIRST, "acid_chloride") / M_CL;
            System.out.printf(Locale.ROOT, "WP4D2_DEBT debt %.0e per mol: xi %.7e per 1000 mol of gas%n", c[0], 1000 * got / m[0]);
            if (c[1] == 0) { assertEquals(0, posted); assertEquals(0, got); continue; }
            assertEquals(1, posted);
            assertEquals(xi(m[0], m[1] + c[0] * m[0], m[2], SALT_LAW.constant(393.15)), got, 1e-9 * got);
            assertEquals(c[1], 1000 * got / m[0], 1e-6 * c[1], "F's 1.430075e-2");
            assertBalanced(SALT.tagModel(), graph, applied[0]);
        }
    }

    // 6. A side between a fixed supply and a fixed drain: deposit and debt booked, the debt leaves by the drain's booking.
    @Test void aSideBetweenTwoFixedNodesBooksTheDepositAndTheDrainsDebt() {
        var graph = side(SALT, saltNode(SALT, SUPPLY, gas(SALT, 400, 1.6e5, 5e-5, 1e-4, 0), NodeKind.GENERATOR, 0), saltNode(SALT, DRAIN, gas(SALT, 400, 1.4e5, 0, 0, 0), NodeKind.VOID, 0));
        var applied = pass(SALT, graph, 5, salts(Map.of(FIRST, List.of(salt(393.15)))));
        var m = movedGas(SALT, applied.result(), FIRST);
        double got = deposit(SALT, applied.result(), FIRST, "acid_chloride") / M_CL;
        assertEquals(xi(m[0], m[1], m[2], SALT_LAW.constant(393.15)), got, 1e-12 * got);
        int w = SALT.componentCount() - 1;
        assertEquals(got * M_CL, booked(applied.result(), DRAIN, 1, tagOf(SALT, "acid_chloride"), w), 1e-12 * got * M_CL, "the drain's debt, turned to entered");
        assertEquals(got * M_N, booked(applied.result(), DRAIN, 1, tagOf(SALT, "ammonium"), w), 1e-12 * got * M_N);
        assertBalanced(SALT.tagModel(), graph, applied);
    }

    // D. The hydrotreater effluent: 60 bar, 2 ppm of the acid, 0.2 % of the base, 423.15 K.
    @Test void theHydrotreaterEffluentDepositsHalfAKilogramAnHour() {
        var graph = side(SALT, saltNode(SALT, SUPPLY, gas(SALT, 423.15, 60.5e5, 2e-6, 2e-3, 0), NodeKind.GENERATOR, 0), saltNode(SALT, DRAIN, gas(SALT, 423.15, 59.5e5, 0, 0, 0), NodeKind.VOID, 0));
        var plan = com.wormzjl.icheme.science.reaction.TagPlan.of(RECORDS, Map.of(), Map.of(), Map.of(), Map.of(FIRST, List.of(new com.wormzjl.icheme.science.reaction.TagPlan.Salt(record("ammonium_chloride"), SALT_LAW.constant(423.15), 60))));
        var applied = pass(SALT, graph, 5, plan);
        var m = movedGas(SALT, applied.result(), FIRST);
        double got = deposit(SALT, applied.result(), FIRST, "acid_chloride") / M_CL, hour = got / m[0] * 1417 * 3600;
        System.out.printf(Locale.ROOT, "WP4D2_D %.7e mol per mol of gas: %.5f mol, %.4f kg of salt in an hour at 1417 mol/s%n", got / m[0], hour, hour * SALT_LAW.saltMolarMass());
        assertEquals(10.10432, hour, 1e-6 * 10.10432, "D's 10.10432 mol an hour");
    }

    // 8. A plan with a salt term on a pipe that moved no gas: the pass is the one without the term, bit for bit.
    @Test void aSaltTermOnALineThatMovedNoGasChangesNothing() {
        var donor = vessel(330, 3e5, .3, .3);
        var graph = new PassiveNetwork(List.of(tank(1, donor, debt(new PassiveNetwork.Reservoir(1, 0, donor), "ammonium", water, -5)), tank(2, MODEL.initialNitrogenCharge(1, 330, 101325, NOOP), null)),
                List.of(new PassiveNetwork.Pipe(3, 0, 1, List.of(LINE), new FlowControl.Passive(), 0, null, PhasePort.BOOT_WATER, PhasePort.BULK)));
        var solved = solve(graph, 2);
        double gasMoved = 0;
        for (double v : solved.pipeTransfers().getFirst().forward().phaseMoles()[2]) gasMoved += v;
        assertEquals(0, gasMoved, "the boot's water line moves no gas");
        var plan = salts(Map.of(3L, List.of(salt(393.15))));
        long[] none = counted(() -> TagTransport.run(tags, graph, solved, com.wormzjl.icheme.science.reaction.TagPlan.EMPTY));
        long[] with = new long[3]; TagTransport.Applied[] applied = new TagTransport.Applied[1];
        long posted = postings(() -> { applied[0] = TagTransport.run(tags, graph, solved, plan); });
        with = counted(() -> TagTransport.run(tags, graph, solved, plan));
        System.out.println("WP4D2_NOGAS counters (passes, factorizations, solves) without " + Arrays.toString(none) + ", with the term " + Arrays.toString(with) + ", postings " + posted);
        assertSameTags(TagTransport.run(tags, graph, solved, com.wormzjl.icheme.science.reaction.TagPlan.EMPTY).result(), applied[0].result(), "the term on a line without gas");
        assertArrayEquals(none, with, "the same counters");
        assertEquals(0, posted);
    }

    // ---------------- the wash of a wet side's wall (WP4d-3) ----------------

    private static com.wormzjl.icheme.science.reaction.TagPlan washes(long pipe, double kg) {
        return com.wormzjl.icheme.science.reaction.TagPlan.of(RECORDS, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(pipe, List.of(new com.wormzjl.icheme.science.reaction.TagPlan.Wash(record("ammonium_chloride"), kg, .3))));
    }
    /** 1 m3 at 330 K and {@code p}: {@code free} m3 of liquid water, the rest nitrogen. */
    private static FluidThermodynamics.State wet(FluidThermodynamics model, double p, double free) {
        var n = new double[model.componentCount()]; int w = n.length - 1;
        n[w] = free * 990 / model.molecularWeights()[w]; n[model.components().indexOf("Nitrogen")] = p * (1 - free) / (FluidThermodynamics.R * 330);
        var once = model.flashTP(330, p, n, NOOP); for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return model.flashTP(330, p, n, NOOP);
    }
    private static double liquidWater(FluidThermodynamics model, PassiveIntervalSolver.Result result, long pipe) {
        int w = model.componentCount() - 1; double kg = 0;
        for (var tr : result.pipeTransfers()) if (tr.pipeId() == pipe) for (var s : new PipeTransfer.Stream[]{tr.forward(), tr.reverse()}) kg += (s.phaseMoles()[0][w] + s.phaseMoles()[1][w]) * model.molecularWeights()[w];
        return kg;
    }
    private static double entered(FluidThermodynamics model, PassiveIntervalSolver.Result result, long pipe, String account) {
        double kg = 0;
        for (var b : result.tagBoundaries()) if (b.nodeId() == pipe && b.kind() == BoundaryTransfer.Kind.DEPOSIT) { assertEquals(1, b.direction()); kg += b.kg().total(tagOf(model, account)); }
        return kg;
    }

    @Test void aWetSidesWallGivesItsSaltBackUpToWhatTheWaterDissolves() {
        var graph = side(SALT, saltNode(SALT, SUPPLY, wet(SALT, 3e5, .3), NodeKind.GENERATOR, 0), saltNode(SALT, 1, wet(SALT, 2e5, .3), NodeKind.RESERVOIR, 0));
        var solved = new PassiveIntervalSolver(SALT).solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        double water = liquidWater(SALT, solved, FIRST);
        assertTrue(water > 0, "liquid water passed");
        // Ample water: the whole offer, to the last bit.
        double offer = 1e-3 * water;
        TagTransport.Applied[] ample = new TagTransport.Applied[1];
        boolean enabled = SolverDiagnostics.ENABLED; SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        try { ample[0] = TagTransport.run(SALT.tagModel(), graph, solved, washes(FIRST, offer)); assertEquals(1, SolverDiagnostics.saltWashes.sum()); }
        finally { SolverDiagnostics.ENABLED = enabled; }
        for (var account : new String[][]{{"acid_chloride", "" + M_CL}, {"ammonium", "" + M_N}}) {
            double expected = offer / SALT_LAW.saltMolarMass() * Double.parseDouble(account[1]);
            assertEquals(expected, entered(SALT, ample[0].result(), FIRST, account[0]), 1e-15 * expected, account[0] + ": the offer to the last bit");
            assertEquals(expected, ample[0].made()[tagOf(SALT, account[0])], 1e-15 * expected);
            assertEquals(expected, ample[0].result().graph().reservoirs().get(1).inventory().tags().total(tagOf(SALT, account[0])), 1e-12 * expected, account[0] + " on the receiver");
        }
        assertBalanced(SALT.tagModel(), graph, ample[0]);
        // Little water: 0.3 kg of salt per kg of water.
        var little = TagTransport.run(SALT.tagModel(), graph, solved, washes(FIRST, 1e3 * water));
        double x = .3 * water;
        System.out.printf(Locale.ROOT, "WP4D3_WASH %.6e kg of liquid water passed: the whole offer of %.6e kg; of a large offer %.6e kg (0.3 x water)%n", water, offer, entered(SALT, little.result(), FIRST, "ammonium") / M_N * SALT_LAW.saltMolarMass());
        assertEquals(x, entered(SALT, little.result(), FIRST, "ammonium") / M_N * SALT_LAW.saltMolarMass(), 1e-12 * x, "x = 0.3 water");
        assertBalanced(SALT.tagModel(), graph, little);
        // A fixed receiver: the washed ions are delivered there.
        var drained = side(SALT, saltNode(SALT, SUPPLY, wet(SALT, 3e5, .3), NodeKind.GENERATOR, 0), saltNode(SALT, DRAIN, wet(SALT, 2e5, .3), NodeKind.VOID, 0));
        var drainSolved = new PassiveIntervalSolver(SALT).solve(drained, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        var toDrain = TagTransport.run(SALT.tagModel(), drained, drainSolved, washes(FIRST, 1e-6));
        double kgN = 1e-6 / SALT_LAW.saltMolarMass() * M_N;
        assertEquals(kgN, booked(toDrain.result(), DRAIN, -1, tagOf(SALT, "ammonium"), SALT.componentCount() - 1), 1e-12 * kgN, "left to the drain");
        assertBalanced(SALT.tagModel(), drained, toDrain);
    }

    @Test void aGasLineWashesNothing() {
        var graph = side(SALT, saltNode(SALT, SUPPLY, gas(SALT, 400, 1.6e5, 0, 0, 0), NodeKind.GENERATOR, 0), saltNode(SALT, 1, gas(SALT, 400, 1.4e5, 0, 0, 0), NodeKind.RESERVOIR, 0));
        var solved = new PassiveIntervalSolver(SALT).solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        boolean enabled = SolverDiagnostics.ENABLED; SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        try {
            var applied = TagTransport.run(SALT.tagModel(), graph, solved, washes(FIRST, 1));
            assertEquals(0, SolverDiagnostics.saltWashes.sum());
            assertEquals(0, entered(SALT, applied.result(), FIRST, "ammonium"));
        } finally { SolverDiagnostics.ENABLED = enabled; }
    }

    @Test void aDrySideAfterAWetOneReadsTheWashedIons() {
        // A wet supply through a washing side to a wet junction, then a side with a salt term to a void.
        var supply = saltNode(SALT, SUPPLY, wet(SALT, 3e5, .3), NodeKind.GENERATOR, 0);
        var junction = saltNode(SALT, 2, wet(SALT, 2.5e5, .3), NodeKind.JUNCTION, 0);
        var drain = saltNode(SALT, DRAIN, wet(SALT, 2e5, .3), NodeKind.VOID, 0);
        var graph = PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(supply, junction, drain), List.of(new PassiveNetwork.Pipe(FIRST, 0, 1, LINE), new PassiveNetwork.Pipe(SECOND, 1, 2, LINE))), SALT);
        var solved = new PassiveIntervalSolver(SALT).solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        var salt = new com.wormzjl.icheme.science.reaction.TagPlan.Salt(record("ammonium_chloride"), SALT_LAW.constant(393.15), BAR);
        double offer = .3 * liquidWater(SALT, solved, FIRST);
        var with = TagTransport.run(SALT.tagModel(), graph, solved, com.wormzjl.icheme.science.reaction.TagPlan.of(RECORDS, Map.of(), Map.of(), Map.of(), Map.of(SECOND, List.of(salt)),
                Map.of(FIRST, List.of(new com.wormzjl.icheme.science.reaction.TagPlan.Wash(record("ammonium_chloride"), offer, .3)))));
        var without = TagTransport.run(SALT.tagModel(), graph, solved, salts(Map.of(SECOND, List.of(salt))));
        double read = deposit(SALT, with.result(), SECOND, "ammonium");
        System.out.printf(Locale.ROOT, "WP4D3_WET_THEN_DRY the second side deposits %.6e kg N after the wash, %.1e without%n", read, deposit(SALT, without.result(), SECOND, "ammonium"));
        assertEquals(0, deposit(SALT, without.result(), SECOND, "ammonium"), "no gas of either: nothing");
        assertTrue(read > 0, "the washed ions reach the dry side");
        assertBalanced(SALT.tagModel(), graph, with);
    }

    // WPK-2b: a compound may carry an account.
    private static final FluidThermodynamics AIR = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery").on(List.of("Nitrogen", "Oxygen"));
    /** Dry air (21 % oxygen, 79 % nitrogen by mole) at 300 K and {@code p}, 1 m3. */
    static FluidThermodynamics.State air(double p) {
        var names = AIR.components(); var n = new double[AIR.componentCount()];
        double total = p / (FluidThermodynamics.R * 300);
        n[names.indexOf("Oxygen")] = .21 * total; n[names.indexOf("Nitrogen")] = .79 * total;
        return AIR.flashTP(300, p, n, NOOP);
    }

    @Test void anAccountOnADryGasArrivesWholeInTheProportionOfWhatPassed() {
        var axis = AIR.tagModel(); int o2 = AIR.components().indexOf("Oxygen"), n2 = AIR.components().indexOf("Nitrogen"), t = -1;
        for (int k = 0; k < axis.tagCount(); k++) if (axis.tags().get(k).id().equals("oxygen_account")) t = k;
        var w = AIR.molecularWeights();
        var g = new PassiveNetwork.Reservoir(1, 0, air(1.5e5), NodeKind.GENERATOR);
        var moles = g.inventory().moles(); double mo = moles[o2] * w[o2], mn = moles[n2] * w[n2];
        System.out.printf(Locale.ROOT, "WPK2B_AIR mass shares: oxygen %.6f, nitrogen %.6f%n", mo / (mo + mn), mn / (mo + mn));
        assertEquals(.2329, mo / (mo + mn), 5e-5); assertEquals(.7671, mn / (mo + mn), 5e-5);
        // An oxygen debt of -0.010 kg per kg of air, in proportion to the mass that carries it.
        var kg = new double[axis.tagCount()][AIR.componentCount()];
        kg[t][o2] = -.010 * mo; kg[t][n2] = -.010 * mn;
        g = new PassiveNetwork.Reservoir(1, 0, g.state(), NodeKind.GENERATOR, g.inventory().withTags(axis.set(kg)));
        // The vessel holds no oxygen, so nothing settles before the account arrives: dry nitrogen.
        var nitrogenOnly = new double[AIR.componentCount()]; nitrogenOnly[n2] = 1e5 / (FluidThermodynamics.R * 300);
        var vessel = new PassiveNetwork.Reservoir(2, 0, AIR.flashTP(300, 1e5, nitrogenOnly, NOOP));
        vessel = new PassiveNetwork.Reservoir(2, 0, vessel.state(), NodeKind.RESERVOIR, vessel.inventory().withTags(axis.defaults(vessel.inventory().moles())));
        var graph = new PassiveNetwork(List.of(g, vessel), List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE)));
        var result = new PassiveIntervalSolver(AIR).solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        assertBalanced(axis, graph, result);
        var passed = result.pipeTransfers().stream().filter(p -> p.pipeId() == 3).findFirst().orElseThrow().forward().phaseMoles();
        double po = 0, pn = 0;
        for (var phase : passed) { po += phase[o2] * w[o2]; pn += phase[n2] * w[n2]; }
        var end = result.graph().reservoirs().get(1).inventory().tags();
        double expected = -.010 * (po + pn);
        System.out.printf(Locale.ROOT, "WPK2B_ARRIVED %.6e kg of air passed; the account %.12e kg (expected %.12e): oxygen %.12e, nitrogen %.12e%n",
                po + pn, end.total(t), expected, end.get(t, o2), end.get(t, n2));
        assertTrue(po + pn > 0, "air passed");
        assertEquals(expected, end.total(t), 1e-12 * Math.abs(expected), "the account arrives whole");
        assertEquals(-.010 * po, end.get(t, o2), 1e-12 * Math.abs(expected), "on the oxygen, as its mass passed");
        assertEquals(-.010 * pn, end.get(t, n2), 1e-12 * Math.abs(expected), "on the nitrogen, as its mass passed");
        assertEquals(0, end.get(t, AIR.componentCount() - 1), "none on the water: the air is dry");
    }

    /**
     * WPK-2b, decision B: a wet vessel (steam, liquid water, oxygen dissolved in it as a trace) whose oxygen and water carry
     * an account leaves it by a vapour and a liquid outlet in proportion to each carrier's whole outflow (class bound). The
     * account is carbon monoxide's, whose compound the island does not list, so nothing settles it at the start (an oxygen
     * account beside oxygen would settle before it flowed).
     */
    @Test void aBoundAccountLeavesAWetVesselWithEachCarriersWholeOutflow() {
        var axis = AIR.tagModel(); var names = AIR.components(); int o2 = names.indexOf("Oxygen"), n2 = names.indexOf("Nitrogen"), w = AIR.componentCount() - 1, t = -1;
        for (int k = 0; k < axis.tagCount(); k++) if (axis.tags().get(k).id().equals("carbon_monoxide_account")) t = k;
        assertEquals(-1, axis.accountPlan().entries().stream().filter(e -> axis.tags().get(e.tag()).id().equals("carbon_monoxide_account")).findFirst().orElseThrow().compound());
        var mw = AIR.molecularWeights();
        var n = new double[AIR.componentCount()]; double gas = 1.5e5 * .7 / (FluidThermodynamics.R * 350);
        n[w] = .3 * 970 / mw[w]; n[o2] = .21 * gas; n[n2] = .79 * gas;
        var once = AIR.flashTP(350, 1.5e5, n, NOOP); for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        var state = AIR.flashTP(350, 1.5e5, n, NOOP);
        assertTrue(FluidThermodynamics.holdsVapor(state) && FluidThermodynamics.holdsPhase(state, FluidThermodynamics.AQUEOUS), "steam over liquid water");
        var donor = new PassiveNetwork.Reservoir(1, 0, state);
        var kg = new double[axis.tagCount()][AIR.componentCount()]; kg[t][o2] = 2e-3; kg[t][w] = 5e-3;
        donor = new PassiveNetwork.Reservoir(1, 0, state, NodeKind.RESERVOIR, donor.inventory().withTags(axis.set(kg)));
        var top = new PassiveNetwork.Reservoir(2, 0, AIR.initialNitrogenCharge(1, 350, 101325, NOOP), NodeKind.VOID);
        var bottom = new PassiveNetwork.Reservoir(3, 0, AIR.initialNitrogenCharge(1, 350, 101325, NOOP), NodeKind.VOID);
        var graph = new PassiveNetwork(List.of(donor, top, bottom), List.of(
                new PassiveNetwork.Pipe(4, 0, 1, List.of(LINE), new FlowControl.Passive(), 0, null, PhasePort.VAPOR, PhasePort.BULK),
                new PassiveNetwork.Pipe(5, 0, 2, List.of(LINE), new FlowControl.Passive(), 0, null, PhasePort.BOOT_WATER, PhasePort.BULK)));
        var result = new PassiveIntervalSolver(AIR).solve(graph, 2, PassiveIntervalSolver.Settings.defaults(), NOOP);
        assertBalanced(axis, graph, result);
        var vapour = result.pipeTransfers().stream().filter(p -> p.pipeId() == 4).findFirst().orElseThrow().forward().phaseMoles();
        var liquid = result.pipeTransfers().stream().filter(p -> p.pipeId() == 5).findFirst().orElseThrow().forward().phaseMoles();
        var end = result.graph().reservoirs().getFirst().inventory().moles();
        for (int c : new int[]{o2, w}) {
            double ov = 0, ol = 0;
            for (var phase : vapour) ov += phase[c];
            for (var phase : liquid) ol += phase[c];
            assertTrue(ov > 0 && ol > 0, "carrier " + c + " leaves by both outlets: " + ov + ", " + ol);
            double share = kg[t][c] / (end[c] + ov + ol);
            double byTop = booked(result, 2, -1, t, c), byBottom = booked(result, 3, -1, t, c);
            System.out.printf(Locale.ROOT, "WPK2B_WET carrier %s: outflow %.6e mol vapour, %.6e mol liquid (%.3e of it); account %.12e and %.12e kg (expected %.12e and %.12e)%n",
                    names.size() > c ? names.get(c) : "Water", ov, ol, ol / (ov + ol), byTop, byBottom, share * ov, share * ol);
            assertEquals(share * ov, byTop, 1e-12 * kg[t][c], "carrier " + c + ": by the vapour outlet, its whole vapour outflow");
            assertEquals(share * ol, byBottom, 1e-12 * kg[t][c], "carrier " + c + ": by the liquid outlet, its whole liquid outflow");
        }
    }

    // CK-2a: a burn on a dry air line, by the six accounts.
    private static final String[] BURNT = {"oxygen_account", "carbon_dioxide_account", "carbon_monoxide_account", "water_account", "hydrogen_account", "methane_account"};
    private static final double[] PER_KG = {-.006, .005, .002, -.0003, .0001, 0};

    private static com.wormzjl.icheme.science.reaction.TagPlan burn(long pipe) {
        var tags = new int[BURNT.length];
        for (int k = 0; k < tags.length; k++) tags[k] = tagOf(AIR, BURNT[k]);
        return com.wormzjl.icheme.science.reaction.TagPlan.EMPTY.withBurns(Map.of(pipe, new com.wormzjl.icheme.science.reaction.TagPlan.Burn(tags, PER_KG)));
    }

    /** {@code reverse}: the pipe runs from the vessel to the supply, so the air passes on its reverse link. {@code drain}: a void receiver. */
    private static void burnOn(boolean reverse, boolean drain) {
        var axis = AIR.tagModel();
        var supply = new PassiveNetwork.Reservoir(1, 0, air(1.5e5), NodeKind.GENERATOR);
        supply = new PassiveNetwork.Reservoir(1, 0, supply.state(), NodeKind.GENERATOR, supply.inventory().withTags(axis.defaults(supply.inventory().moles())));
        var receiver = new PassiveNetwork.Reservoir(2, 0, air(1e5), drain ? NodeKind.VOID : NodeKind.RESERVOIR);
        receiver = new PassiveNetwork.Reservoir(2, 0, receiver.state(), receiver.kind(), receiver.inventory().withTags(axis.defaults(receiver.inventory().moles())));
        var graph = reverse ? new PassiveNetwork(List.of(receiver, supply), List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE)))
                : new PassiveNetwork(List.of(supply, receiver), List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE)));
        var solved = new PassiveIntervalSolver(AIR).solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        var transfer = solved.pipeTransfers().stream().filter(p -> p.pipeId() == 3).findFirst().orElseThrow();
        double mass = (reverse ? transfer.reverse() : transfer.forward()).massKg();
        assertTrue(mass > 0, "air passed");
        assertEquals(0, (reverse ? transfer.forward() : transfer.reverse()).massKg(), "one way only");
        long[] burns = new long[1];
        TagTransport.Applied applied;
        boolean enabled = SolverDiagnostics.ENABLED; SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        try { applied = TagTransport.run(axis, graph, solved, burn(3)); burns[0] = SolverDiagnostics.decokeBurns.sum(); }
        finally { SolverDiagnostics.ENABLED = enabled; }
        assertEquals(1, burns[0], "one decokeBurns count");
        var result = applied.result();
        int at = reverse ? 0 : 1;
        double coke = 0, entered = 0, left = 0;
        for (int k = 0; k < BURNT.length; k++) {
            int t = tagOf(AIR, BURNT[k]); double expected = mass * PER_KG[k];
            coke += expected;
            for (var b : result.tagBoundaries()) if (b.nodeId() == 3 && b.kind() == BoundaryTransfer.Kind.DEPOSIT) { if (b.direction() > 0) entered += b.kg().total(t); else left += b.kg().total(t); }
            double got = drain ? -booked(result, 2, -1, t, -1) + booked(result, 2, 1, t, -1) : result.graph().reservoirs().get(at).inventory().tags().total(t);
            // A void receiver: a gain delivered as left there, a debt as entered (less delivered).
            if (drain) got = -got;
            System.out.printf(Locale.ROOT, "CK2_BURN %s%s %s: %.12e kg against %.12e%n", reverse ? "reverse" : "forward", drain ? " to a drain" : "", BURNT[k], got, expected);
            assertEquals(expected, got, 1e-12 * Math.max(Math.abs(expected), 1e-12 * mass), BURNT[k] + ": mass passed x kg per kg");
        }
        System.out.printf(Locale.ROOT, "CK2_BURN %.6e kg of air passed: DEPOSIT entered %.12e, left %.12e, coke %.12e%n", mass, entered, left, coke);
        assertEquals(coke, entered - left, 1e-12 * mass * .006, "the DEPOSIT boundaries' sum is the coke");
        assertBalanced(axis, graph, applied);
    }

    @Test void aBurnPostsTheSixAccountsOnTheReceiverAsMassPassedTimesItsTerm() { burnOn(false, false); }
    @Test void aBurnOnTheReverseLinkPostsTheSameOnItsReceiver() { burnOn(true, false); }
    @Test void aBurnToAFixedReceiverIsDelivered() { burnOn(false, true); }

    @Test void aBurnOfATagThatIsNoAccountIsRefused() {
        var axis = AIR.tagModel(); int plain = -1;
        for (int t = 0; t < axis.tagCount(); t++) if (!axis.accountAt(t)) { plain = t; break; }
        var supply = new PassiveNetwork.Reservoir(1, 0, air(1.5e5), NodeKind.GENERATOR);
        var receiver = new PassiveNetwork.Reservoir(2, 0, air(1e5));
        receiver = new PassiveNetwork.Reservoir(2, 0, receiver.state(), NodeKind.RESERVOIR, receiver.inventory().withTags(axis.defaults(receiver.inventory().moles())));
        var graph = new PassiveNetwork(List.of(supply, receiver), List.of(new PassiveNetwork.Pipe(3, 0, 1, LINE)));
        var solved = new PassiveIntervalSolver(AIR).solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        var plan = com.wormzjl.icheme.science.reaction.TagPlan.EMPTY.withBurns(Map.of(3L, new com.wormzjl.icheme.science.reaction.TagPlan.Burn(new int[]{plain}, new double[]{.001})));
        assertThrows(IllegalStateException.class, () -> TagTransport.run(axis, graph, solved, plan));
    }

    // P2 of batch 2026-12-04-steam-generation (plan sections 3.7 and 8a WP1): the water's tags where its water leaves as vapour.

    /** {@code state}'s defaults with {@code kgPerKgWater} kg of hardness per kg of its water, on the water carrier. */
    private TagSet hard(double[] moles, double kgPerKgWater) {
        var kg = tags.defaults(moles).kg(); int h = tag("hardness");
        assertEquals(0, tags.profileAt(h, water), "the hardness' default is 0: a stock without tags holds none");
        kg[h][water] = kgPerKgWater * moles[water] * mw[water];
        return TagSet.of(kg, mw.length);
    }
    private FluidThermodynamics.State water(double t, double p, double cubicMetres) {
        var n = new double[mw.length]; n[water] = 1;
        double scale = cubicMetres / MODEL.flashTP(t, p, n, NOOP).volume(); n[water] *= scale;
        return MODEL.flashTP(t, p, n, NOOP);
    }

    /**
     * An open basin's evaporation is an {@code ATMOSPHERE} loss of water vapour: the hardness dissolved in its water stays in the
     * basin, none of it is booked as left, and the basin ends with what it held and what its feed brought.
     */
    @Test void anOpenBasinsAtmosphereLossKeepsItsDissolvedTags() {
        int h = tag("hardness");
        var tower = CoolingTower.induced(8, 2, 1, 1);
        var feedState = water(308.15, 250000, 1);
        var supply = new PassiveNetwork.Reservoir(1, 2 + tower.distributorHeight(), feedState, NodeKind.GENERATOR);
        supply = new PassiveNetwork.Reservoir(1, supply.elevation(), feedState, NodeKind.GENERATOR, supply.inventory().withTags(hard(supply.inventory().moles(), 1.1e-4)));
        var held = water(308.15, com.wormzjl.icheme.science.fluid.solver.PhaseLayout.atmosphere(CoolingTower.BASIN_DEPTH), 64);
        var amounts = com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(held);
        var stock = new PassiveNetwork.Inventory(tower.basinVolume(), amounts, held.internalEnergy(), held.solids(), CoolingTower.BASIN_DEPTH, true)
                .withTower(tower).withTags(hard(amounts, 1.1e-4));
        var basin = new PassiveNetwork.Reservoir(2, 0, held, NodeKind.RESERVOIR, stock);
        var graph = new PassiveNetwork(List.of(supply, basin),
                List.of(new PassiveNetwork.Pipe(5, 0, 1, LINE).withPorts(PhasePort.BULK, PhasePort.SPRAY)));
        var result = solve(graph, 5);
        assertTrue(result.boundaries().stream().anyMatch(b -> b.nodeId() == 2 && b.kind() == BoundaryTransfer.Kind.ATMOSPHERE),
                "the basin lost water to the air");
        assertBalanced(tags, graph, result);
        assertEquals(0, booked(result, 2, -1, h, -1), "no hardness left with the vapour");
        double entered = booked(result, 1, 1, h, -1), before = stock.tags().total(h);
        assertTrue(entered > 0, "the feed brought hardness");
        assertEquals(before + entered, result.graph().reservoirs().get(1).inventory().tags().total(h), 1e-12 * (before + entered),
                "the basin keeps what it held and what came in");
    }

    /**
     * A junction that holds only steam (a once-through coil's outlet) holds no free water to keep the water's dissolved tags on:
     * it passes them with its total flow to the vessel downstream, nothing piles up and nothing is lost (plan section 3.7, S3).
     */
    @Test void aSteamOnlyJunctionPassesTheWatersTagsWithItsFlow() {
        int h = tag("hardness");
        var steam = water(450, 3e5, 1);
        assertTrue(steam.aqueousAmountsView()[water] == 0 && steam.liquidAmountsView()[water] == 0, "superheated: no liquid water");
        var source = tank(1, steam, null);
        // A junction holding the steam of its last interval (sized: an unsized one holds nothing), with the water's hardness on it.
        var held = new PassiveNetwork.Inventory(steam.volume(), com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(steam), steam.internalEnergy(), steam.solids());
        double load = 1e-3 * held.moles()[water] * mw[water];
        assertTrue(load > 0);
        var junction = new PassiveNetwork.Reservoir(2, 0, steam, NodeKind.JUNCTION, held.withTags(hard(held.moles(), 1e-3)));
        var receiver = tank(3, vessel(300, 1e5, 0, .5), null);
        var graph = new PassiveNetwork(List.of(source, junction, receiver),
                List.of(new PassiveNetwork.Pipe(4, 0, 1, LINE), new PassiveNetwork.Pipe(5, 1, 2, LINE)));
        var result = solve(graph, 5);
        assertBalanced(tags, graph, result);
        double kept = result.graph().reservoirs().get(1).inventory().tags().total(h), arrived = result.graph().reservoirs().get(2).inventory().tags().total(h);
        double flowed = result.pipeTransfers().stream().filter(p -> p.pipeId() == 5).findFirst().orElseThrow().forward().massKg();
        assertTrue(flowed > 0, "steam flowed on");
        assertTrue(arrived > 0 && kept < load, "the junction passed the hardness on: kept " + kept + " of " + load + ", arrived " + arrived);
        assertEquals(load, kept + arrived + result.graph().reservoirs().get(0).inventory().tags().total(h), 1e-12 * load, "nothing lost");
        assertTrue(result.tagBoundaries().stream().noneMatch(b -> b.kg().total(h) != 0), "nothing crossed a boundary");
    }

    /**
     * Fault 15 of batch 2026-12-23-test-world-hydroprocessing: a line's first fill is the stream that arrives, with its sulfur
     * and nitrogen, not the package's default crude. A supply that states a thousandth of the default nitrogen and twice the
     * sulfur opens onto two empty fittings: each holds the supply's contents at once, and the {@code MINT} record books them.
     */
    @Test void aLinesFirstFillCarriesWhatArrivesInPlaceOfTheDefaults() {
        var crude = vessel(350, 3e5, .9, 0); var air = MODEL.initialNitrogenCharge(1, 350, 101325, NOOP);
        var supply = new PassiveNetwork.Reservoir(1, 0, crude, NodeKind.GENERATOR);
        var kg = scaled(supply.inventory().moles(), "nitrogen", 1e-3).kg(); int n = tag("nitrogen"), s = tag("sulfur");
        for (int c = 0; c < kg[s].length; c++) kg[s][c] *= 2;
        supply = new PassiveNetwork.Reservoir(1, 0, crude, NodeKind.GENERATOR, supply.inventory().withTags(TagSet.of(kg, mw.length)));
        var sensor = new UUID(0x15, 1); var shut = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 0, sensor, 1);
        // Minted while a void stood in the supply's place: both fittings are empty, on the ambient.
        var built = PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, air, NodeKind.VOID), PassiveNetwork.placeholderJunction(2, 0, air),
                PassiveNetwork.placeholderJunction(3, 0, air), new PassiveNetwork.Reservoir(4, 0, air, NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, List.of(LINE), shut), new PassiveNetwork.Pipe(11, 1, 2, LINE), new PassiveNetwork.Pipe(12, 2, 3, LINE))), MODEL);
        var nodes = new ArrayList<>(built.reservoirs()); nodes.set(0, supply);
        var pipes = new ArrayList<>(built.pipes()); pipes.set(0, pipes.getFirst().withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 2, sensor, 2)));
        var graph = new PassiveNetwork(nodes, pipes);
        for (int j = 1; j <= 2; j++) assertTrue(graph.reservoirs().get(j).inventory().placeholder(), "fitting " + j + " is empty at the opening");
        var result = solve(graph, .1);
        assertBalanced(tags, graph, result);
        for (int j = 1; j <= 2; j++) {
            var node = result.graph().reservoirs().get(j); var moles = node.inventory().moles();
            assertFalse(node.inventory().placeholder(), "fitting " + j + " filled");
            for (int c : new int[]{pc05, pc11}) {
                double full = tags.profileAt(n, c) * moles[c] * mw[c], heavy = tags.profileAt(s, c) * moles[c] * mw[c];
                assertTrue(full > 0 && heavy > 0);
                assertEquals(1e-3 * full, node.inventory().tags().get(n, c), 1e-12 * full, "fitting " + j + ": the supply's nitrogen on carrier " + c);
                assertEquals(2 * heavy, node.inventory().tags().get(s, c), 1e-9 * heavy, "fitting " + j + ": the supply's sulfur on carrier " + c);
                double filled = 0;
                for (var b : result.boundaries()) if (b.nodeId() == node.id()) { assertEquals(BoundaryTransfer.Kind.MINT, b.kind()); filled += b.moles()[c]; }
                assertTrue(filled > 0, "the fill is booked at the fitting");
                assertEquals(1e-3 * tags.profileAt(n, c) * filled * mw[c], booked(result, node.id(), 1, n, c), 1e-9 * full, "its record's nitrogen is the supply's");
            }
        }
    }

    /**
     * The same fault where a line is built on running supplies: what the mint's balance brings a fitting it brings with its
     * contents. A clean crude (a thousandth of the default nitrogen, a hundredth of the sulfur) and a default one meet in a
     * fitting: it and the next one hold the mean of the two by what each brings, so a step changes nothing; the fitting before
     * the meeting holds the clean crude; a dead end that nothing reaches holds none. Before, all of them held the default
     * crude's sulfur, and a plant's product was off its specification each time its lines were built again.
     */
    @Test void aLineBuiltOnRunningSuppliesHoldsTheirContents() {
        var crude = vessel(350, 3e5, .9, 0); var air = MODEL.initialNitrogenCharge(1, 350, 101325, NOOP); int n = tag("nitrogen"), s = tag("sulfur");
        var dirty = new PassiveNetwork.Reservoir(1, 0, crude, NodeKind.GENERATOR); var kg = scaled(dirty.inventory().moles(), "nitrogen", 1e-3).kg();
        for (int c = 0; c < kg[s].length; c++) kg[s][c] *= .01;
        var clean = new PassiveNetwork.Reservoir(2, 0, crude, NodeKind.GENERATOR, dirty.inventory().withTags(TagSet.of(kg, mw.length)));
        var graph = PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(dirty, clean, PassiveNetwork.placeholderJunction(3, 0, air), PassiveNetwork.placeholderJunction(4, 0, air),
                PassiveNetwork.placeholderJunction(5, 0, air), PassiveNetwork.placeholderJunction(6, 0, air), new PassiveNetwork.Reservoir(7, 0, air, NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10, 1, 2, LINE), new PassiveNetwork.Pipe(11, 2, 3, LINE), new PassiveNetwork.Pipe(12, 0, 3, LINE), new PassiveNetwork.Pipe(13, 3, 4, LINE), new PassiveNetwork.Pipe(14, 4, 6, LINE),
                        new PassiveNetwork.Pipe(15, 4, 5, List.of(LINE), new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 0, new UUID(0x15, 2), 1)))), MODEL);
        var result = solve(graph, 1e-3);
        double[] flows = result.averageMassFlows();
        double share = flows[1] / (flows[1] + flows[2]);
        assertTrue(share > .1 && share < .9, "both supplies feed the line: " + share);
        for (int c : new int[]{pc05, pc11}) {
            assertEquals(.01, content(graph, 2, s, c), 1e-9, "the clean crude's fitting");
            assertEquals(1e-3, content(graph, 2, n, c), 1e-9, "the clean crude's fitting");
            for (int node : new int[]{3, 4}) {
                assertEquals(1 - .99 * share, content(graph, node, s, c), 1e-3, "the mean, node " + node);
                assertEquals(content(graph, node, s, c), content(result.graph(), node, s, c), 1e-4, "a step changes nothing, node " + node);
            }
        }
        assertTrue(graph.reservoirs().get(5).inventory().placeholder(), "nothing reaches the dead end");
        assertNull(graph.reservoirs().get(5).inventory().tags(), "and it holds no contents of its own");
    }

    /** At rest: a line open to a clean crude and shut at its end stands full of it, with its contents, though nothing flows. */
    @Test void aLineAtRestOnItsSupplyHoldsTheSupplysContents() {
        var crude = vessel(350, 3e5, .9, 0); var air = MODEL.initialNitrogenCharge(1, 350, 101325, NOOP); int s = tag("sulfur");
        var supply = new PassiveNetwork.Reservoir(1, 0, crude, NodeKind.GENERATOR); supply = new PassiveNetwork.Reservoir(1, 0, crude, NodeKind.GENERATOR, supply.inventory().withTags(scaled(supply.inventory().moles(), "sulfur", .01)));
        var graph = PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(supply, PassiveNetwork.placeholderJunction(2, 0, air), PassiveNetwork.placeholderJunction(3, 0, air), new PassiveNetwork.Reservoir(4, 0, air, NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, LINE), new PassiveNetwork.Pipe(11, 1, 2, LINE),
                        new PassiveNetwork.Pipe(12, 2, 3, List.of(LINE), new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 0, new UUID(0x15, 3), 1)))), MODEL);
        for (int node = 1; node <= 2; node++) {
            assertFalse(graph.reservoirs().get(node).inventory().placeholder(), "fitting " + node + " is full");
            assertEquals(.01, content(graph, node, s, pc05), 1e-9, "fitting " + node);
        }
    }

    /** Tag {@code t} on carrier {@code c} at node {@code node} of {@code graph}, over the default contents of what it holds. */
    private double content(PassiveNetwork graph, int node, int t, int c) {
        var held = graph.reservoirs().get(node).inventory(); double full = tags.profileAt(t, c) * held.moles()[c] * mw[c];
        return held.tags() == null ? 1 : held.tags().get(t, c) / full;
    }

    /** Two fittings that fill and pass some of it back and forth end on the supply's content, whatever part of each is fill. */
    @Test void aFirstFillInACycleTakesTheContentThatReachesIt() {
        // 0 the supply (fixed), 1 and 2 the fittings, 3 a void; 1 received 10 + 4 and filled with 6, 2 received 12 and filled with 8.
        var rows = new TagTransport.Rows(4, new boolean[]{true, false, false, true}, new boolean[]{false, true, true, false}, new double[]{1, 8, 5, 1}, new double[TagTransport.REMOVALS.size()][4],
                new int[]{0, 1, 2, 2}, new int[]{1, 2, 1, 3}, new double[]{10, 12, 4, 11}, new double[4], new double[TagTransport.REMOVALS.size()][4], new double[4],
                TagTransport.outgoing(4, new int[]{0, 1, 2, 2}), null, null, new double[]{0, 6. / 14, 8. / 12, 0});
        // What the supply gives counts with its part of the fill, which the right-hand side has and books; the solve's record is of what 2 gave back.
        var solved = solve(rows, new double[][]{{0, 10 * .25 * (1 + 6. / 14), 0, 0}});
        assertEquals(8 * .25, solved.end()[0][1], 1e-14); assertEquals(5 * .25, solved.end()[0][2], 1e-14);
        assertEquals(11 * .25, solved.toFixed()[0][3], 1e-14);
        assertEquals(4 * .25 * (6. / 14), solved.minted()[0][1], 1e-14); assertEquals(8 * .25, solved.minted()[0][2], 1e-14);
    }

    /**
     * Section 45 of NETWORK_FAULTS_REVIEW.md: a fitting whose fill is next to nothing beside what arrives, 1e-13 to 1e-16 of it, takes the arriving stream's content with it
     * and no more. A fill of 1.5e-19 mol took 1.2 % more than that, the rounding of its share beside a 1, and its network was held.
     */
    @Test void aFillOfNextToNothingTakesNoMoreThanItsStreamHolds() {
        var crude = vessel(350, 3e5, .9, 0); int s = tag("sulfur"); var pipe = new PassiveNetwork.Pipe(10, 0, 1, LINE);
        var tank = tank(1, crude, scaled(tank(1, crude, null).inventory().moles(), "sulfur", .01));
        var before = new PassiveNetwork.Reservoir(2, 0, crude, NodeKind.JUNCTION).inventory().with(tank.inventory().moles(), 0, SolidInventory.EMPTY);
        var stream = PipeTransfer.of(10, PortStreams.endStream(MODEL, crude, PortEnd.of(tank, pipe.firstPort(), pipe)), 1e-3, true); var arrived = new double[mw.length];
        for (var phase : stream.forward().phaseMoles()) for (int c = 0; c < phase.length; c++) arrived[c] += phase[c];
        var half = new double[mw.length]; // What a fill of half of what arrives takes, a fill like any other.
        for (double share : new double[]{.5, 1.1e-13, 8.4e-15, 3.7e-15, 1.3e-15, 1e-16}) {
            var fill = arrived.clone(); for (int c = 0; c < fill.length; c++) fill[c] *= share;
            var nodes = List.of(tank, new PassiveNetwork.Reservoir(2, 0, crude, NodeKind.JUNCTION, before)); var graph = new PassiveNetwork(nodes, List.of(pipe));
            var result = TagTransport.apply(tags, graph, new PassiveIntervalSolver.Result(graph, 20, new double[1], 1, 0, 0,
                    List.of(new ConservativeTransport.BoundaryTransfer(2, fill, 0, SolidInventory.EMPTY, 0, BoundaryTransfer.Kind.MINT)), Map.of(), List.of(), new double[1], new double[1], List.of(stream)));
            for (int c : new int[]{pc05, pc11}) {
                double most = .01 * tags.profileAt(s, c) * fill[c] * mw[c]; assertTrue(most > 0);
                double takes = booked(result, 2, 1, s, c); String what = "a fill of " + share + " of what arrives"; if (share == .5) half[c] = takes;
                assertTrue(takes > 0 && takes <= most * (1 + 1e-9), what + " takes " + takes + " kg of " + most);
                assertEquals(half[c] * share / .5, takes, 1e-9 * most, what);
            }
        }
    }

    /** More than the richest stream gives is a defect where there is something to it: 1.2 % over on a mole, not on 1.5e-19 of one beside 2e-5 that arrive. */
    @Test void aFillRicherThanItsStreamsIsADefectWhereItIsAnything() {
        double richest = 4.5e-7;
        assertTrue(TagTransport.overRichest(1.012 * richest, 1, richest, richest), "a mole beside a mole");
        assertTrue(TagTransport.overRichest(1.012 * richest, 1, richest, 1e6 * richest), "a mole beside a million");
        assertFalse(TagTransport.overRichest(richest * (1 + 1e-12), 1, richest, richest), "rounding");
        assertFalse(TagTransport.overRichest(1.012 * 1.5e-19 * richest, 1.5e-19, richest, 2e-5 * richest), "nothing beside what arrives");
    }

    /**
     * Section 13 of NETWORK_FAULTS_REVIEW.md (batch 2026-12-25-amine-absorption): a line that ends shut fills as the step's start flows
     * reach it and then passes nothing on, so the books bring its fittings the rounding of a flow, 1e-33 kg or none. Two fittings behind a
     * tank whose oil holds a hundredth of the default sulfur fill with that oil's sulfur in both cases, and what the first held before, a trace or
     * a hundredth of its fill with the default sulfur, counts once. Before, the trace counted 1e35 times (8.4 t of sulfur in 285 kg of
     * oil), and with none arriving the fill had the default crude's.
     */
    @Test void aFillThatNextToNothingReachesHoldsWhatItIsJoinedTo() {
        var crude = vessel(350, 3e5, .9, 0); var tank = tank(1, crude, null); int s = tag("sulfur");
        tank = tank(1, crude, scaled(tank.inventory().moles(), "sulfur", .01));
        var full = new PassiveNetwork.Reservoir(2, 0, crude, NodeKind.JUNCTION).inventory().with(tank.inventory().moles(), 0, SolidInventory.EMPTY);
        var pipes = List.of(new PassiveNetwork.Pipe(10, 0, 1, LINE), new PassiveNetwork.Pipe(11, 1, 2, LINE));
        for (double before : new double[]{0, 1e-35, .01}) for (double arrives : new double[]{0, 1e-33}) {
            var held = full.moles(); var net = held.clone();
            for (int c = 0; c < held.length; c++) { held[c] *= before; net[c] -= held[c]; }
            var start = new PassiveNetwork(List.of(tank, new PassiveNetwork.Reservoir(2, 0, crude, NodeKind.JUNCTION, full.with(held, 0, SolidInventory.EMPTY)),
                    new PassiveNetwork.Reservoir(3, 0, crude, NodeKind.JUNCTION, full.with(new double[held.length], 0, SolidInventory.EMPTY))), pipes);
            var end = new PassiveNetwork(List.of(tank, new PassiveNetwork.Reservoir(2, 0, crude, NodeKind.JUNCTION, full), new PassiveNetwork.Reservoir(3, 0, crude, NodeKind.JUNCTION, full)), pipes);
            var fills = List.of(new ConservativeTransport.BoundaryTransfer(2, net, 0, SolidInventory.EMPTY, 0, BoundaryTransfer.Kind.MINT),
                    new ConservativeTransport.BoundaryTransfer(3, full.moles(), 0, SolidInventory.EMPTY, 0, BoundaryTransfer.Kind.MINT));
            var streams = new ArrayList<PipeTransfer>();
            if (arrives > 0) streams.add(PipeTransfer.of(10, PortStreams.endStream(MODEL, crude, PortEnd.of(tank, pipes.getFirst().firstPort(), pipes.getFirst())), arrives, true));
            var result = TagTransport.apply(tags, start, new PassiveIntervalSolver.Result(end, 20, new double[2], 1, 0, 0, fills, Map.of(), List.of(), new double[2], new double[2], streams));
            assertBalanced(tags, start, result);
            String what = "held " + before + " of its fill, " + arrives + " kg arrive";
            for (int c : new int[]{pc05, pc11}) {
                assertEquals(before + .01 * (1 - before), content(result.graph(), 1, s, c), 1e-9, what);
                assertTrue(content(result.graph(), 2, s, c) <= before + .01 && content(result.graph(), 2, s, c) >= .01 - 1e-9, what + ", the fitting behind: " + content(result.graph(), 2, s, c));
            }
        }
    }
}
