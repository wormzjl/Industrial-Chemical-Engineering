package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Fault 9 of batch 2026-12-23-test-world-hydroprocessing: a fitting has a volume. One full of water that hydrogen then fills passed on as
 * much mass as it took in, and so ended with a hundred times the hydrogen its volume holds, drawn from the plant behind it.
 */
class FittingVolumeTest {
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final Runnable NOOP = () -> {};
    private static final double WARM = 313.15;

    private static FluidThermodynamics.State pure(String compound, double pressure) {
        var n = new double[MODEL.componentCount()];
        n[MODEL.components().indexOf(compound)] = 1;
        var once = MODEL.flashTP(WARM, pressure, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return MODEL.flashTP(WARM, pressure, n, NOOP);
    }

    /** {@code feed} at 36 bar through two fittings sized on {@code held} to a void at 35 bar. */
    private static PassiveNetwork line(String feed, String held) {
        return line(feed, held, new FlowControl.Passive());
    }

    /** The same, {@code outlet} on its last run. */
    private static PassiveNetwork line(String feed, String held, FlowControl outlet) {
        var run = new PipeResistance.Geometry(10, .05, .000045, 0);
        return PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, pure(feed, 36e5), NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, pure(held, 35.7e5), NodeKind.JUNCTION), new PassiveNetwork.Reservoir(3, 0, pure(held, 35.3e5), NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(4, 0, pure("Nitrogen", 35e5), NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(5, 0, 1, run), new PassiveNetwork.Pipe(6, 1, 2, run), new PassiveNetwork.Pipe(7, 2, 3, run, outlet))), MODEL);
    }

    private static double mass(PassiveNetwork graph, int node) {
        return PassiveNetwork.bufferMass(graph.reservoirs().get(node), MODEL);
    }

    private static double moles(PassiveNetwork graph, String compound) {
        int c = MODEL.components().indexOf(compound);
        return graph.reservoirs().get(1).inventory().moles()[c] + graph.reservoirs().get(2).inventory().moles()[c];
    }

    /** Nothing over the volume stays, of a liquid or a gas. {@code share}: at most what the volume holds in the end, over what it held. */
    @ParameterizedTest
    @CsvSource({"Hydrogen, Water, .1", "Hydrogen, Nitrogen, .1", "Methane, Nitrogen, .7"})
    void aFittingHoldsWhatItsVolumeTakesOfALighterFluid(String arrives, String stood, double share) {
        var line = line(arrives, stood);
        double full = mass(line, 1);
        var result = new PassiveIntervalSolver(MODEL).solve(line, 20, new PassiveIntervalSolver.Settings(4, 8, 64), NOOP);
        for (int node = 1; node <= 2; node++) {
            var state = result.graph().reservoirs().get(node).state();
            double takes = PassiveNetwork.fittingVolume(PassiveNetwork.fittingAreas(result.graph())[node], MODEL) * state.mass() / state.volume();
            assertTrue(takes < share * full, arrives + " for " + stood + ": " + takes + " of " + full + " kg");
            assertTrue(mass(result.graph(), node) <= PhaseActiveSet.OVERFULL * takes, "fitting " + node + " holds " + mass(result.graph(), node) + " kg, its volume " + takes);
        }
        double[] booked = new double[MODEL.componentCount()];
        double energy = 0;
        for (var b : result.boundaries()) {
            for (int c = 0; c < booked.length; c++) booked[c] += b.moles()[c];
            energy += b.totalEnergyJoule();
        }
        for (var compound : List.of(arrives, stood)) {
            double moved = moles(result.graph(), compound) - moles(line, compound);
            assertEquals(moved, booked[MODEL.components().indexOf(compound)], 1e-9 * full / .018, compound);
        }
        double held = 0;
        for (int node = 1; node <= 2; node++) held += result.graph().reservoirs().get(node).inventory().internalEnergy() - line.reservoirs().get(node).inventory().internalEnergy();
        assertEquals(held, energy, 1e-9 * Math.abs(held), "the energy");
    }

    /**
     * A gas too slow to carry the liquid along leaves it standing: behind a valve set to the gas's grams a second, a line that had to pass its
     * water first took a hundredth of them, and the column whose off gas it was stopped.
     */
    @Test
    void aTrickleOfGasDoesNotPushTheLiquidOut() {
        double set = 1e-3;
        var line = line("Hydrogen", "Water", new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, set, new java.util.UUID(5, 1), 1));
        var result = new PassiveIntervalSolver(MODEL).solve(line, 20, new PassiveIntervalSolver.Settings(4, 8, 64), NOOP);
        assertEquals(mass(line, 1), mass(result.graph(), 1), 1e-9 * mass(line, 1));
        assertEquals(set, result.averageMassFlows()[0], 1e-6 * set, "the gas arrives at the valve's set");
    }

    /** A generator of hydrogen on a flow valve of {@code rate} kg/s, three fittings of water, and a closed drum of {@code wide} m3 of nitrogen at 1.2 bar. */
    private static PassiveNetwork behindWater(double rate, double wide) {
        return behindWater(pure("Hydrogen", 36e5), rate, wide);
    }

    /** The same with {@code comes} for the hydrogen. */
    private static PassiveNetwork behindWater(FluidThermodynamics.State comes, double rate, double wide) {
        var run = new PipeResistance.Geometry(5, .05, .000045, 0);
        var once = pure("Nitrogen", 1.2e5);
        var n = PhaseLayout.totalAmounts(once);
        for (int c = 0; c < n.length; c++) n[c] *= wide / once.volume();
        var drum = MODEL.flashTP(WARM, 1.2e5, n, NOOP);
        var nodes = new java.util.ArrayList<PassiveNetwork.Reservoir>(List.of(new PassiveNetwork.Reservoir(1, 0, comes, NodeKind.GENERATOR)));
        for (int id = 2; id <= 4; id++) nodes.add(new PassiveNetwork.Reservoir(id, 0, pure("Water", 1.2e5), NodeKind.JUNCTION));
        nodes.add(new PassiveNetwork.Reservoir(5, 0, drum));
        return PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(nodes, List.of(new PassiveNetwork.Pipe(10, 0, 1, run, set(rate)), new PassiveNetwork.Pipe(11, 1, 2, run),
                new PassiveNetwork.Pipe(12, 2, 3, run), new PassiveNetwork.Pipe(13, 3, 4, run))), MODEL);
    }

    private static FlowControl.ControlValve set(double rate) {
        return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, rate, new java.util.UUID(5, 2), 1);
    }

    /** {@code graph} with its flow valve at {@code rate}. */
    private static PassiveNetwork at(PassiveNetwork graph, double rate) {
        var pipes = new java.util.ArrayList<>(graph.pipes());
        pipes.set(0, pipes.getFirst().withControl(set(rate)));
        return new PassiveNetwork(graph.reservoirs(), pipes);
    }

    /**
     * Hydrogen with water, 92 % of it water by mass and nearly all of it gas by volume, through fittings of water into a closed drum: a loop's cooler while it fills. By mass it is what
     * the fittings hold, and three of them kept 0.7 of 1.3 kg of the hydrogen, 239 times their volume (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md, section 12). It brings gas
     * there is no room for: slow, it runs over their water; fast, it takes it along. Neither leaves hydrogen in a fitting beyond its volume.
     */
    @ParameterizedTest
    @CsvSource({"2e-3, 40, true", "0.1, 8, false"})
    void hydrogenInWaterIsNotKeptAsWater(double rate, int slices, boolean stands) {
        int gas = MODEL.components().indexOf("Hydrogen"), water = MODEL.components().indexOf("Water");
        var n = new double[MODEL.componentCount()];
        n[gas] = .08 / MODEL.molecularWeight(gas);
        n[water] = .92 / MODEL.molecularWeight(water);
        var graph = behindWater(MODEL.flashTP(WARM, 36e5, n, NOOP), rate, 4);
        double full = mass(graph, 1);
        double[] began = new double[n.length], booked = new double[n.length], ended = new double[n.length];
        for (var node : graph.reservoirs()) if (node.kind() != NodeKind.GENERATOR) for (int c = 0; c < n.length; c++) began[c] += node.inventory().moles()[c];
        var solver = new PassiveIntervalSolver(MODEL);
        for (int slice = 0; slice < slices; slice++) {
            var result = solver.solve(graph, 20, new PassiveIntervalSolver.Settings(4, 8, 256), NOOP);
            graph = result.graph();
            for (var b : result.boundaries()) for (int c = 0; c < n.length; c++) booked[c] += b.moles()[c];
        }
        for (int node = 1; node <= 3; node++) {
            var buffer = graph.reservoirs().get(node);
            var held = MODEL.flashTP(buffer.state().temperature(), buffer.state().pressure(), buffer.inventory().moles(), NOOP);
            double takes = PassiveNetwork.fittingVolume(PassiveNetwork.fittingAreas(graph)[node], MODEL);
            assertTrue(held.volume() <= PhaseActiveSet.OVERFULL * takes, "fitting " + node + " holds " + held.volume() + " m3 in " + takes);
            if (stands) assertEquals(full, mass(graph, node), 1e-9 * full, "the water of fitting " + node);
        }
        for (var node : graph.reservoirs()) if (node.kind() != NodeKind.GENERATOR) for (int c = 0; c < n.length; c++) ended[c] += node.inventory().moles()[c];
        for (int c = 0; c < n.length; c++) assertEquals(began[c] + booked[c], ended[c], 1e-9 * (began[c] + booked[c] + 1), MODEL.components().get(c));
        assertTrue(graph.reservoirs().get(4).inventory().moles()[gas] >= .99 * booked[gas], "the drum has what arrived");
    }

    /**
     * The gas over standing water stops, for one slice and for many, and comes again. Nothing passes, so nothing moves: the water stays to the bit and the drum's pressure with it. The fitting's
     * rows, which are what arrives, then said nothing, and the network held (batch 2026-12-25-amine-absorption, package T).
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 40})
    void aGasOverStandingWaterStopsAndComesAgain(int slices) {
        double rate = 1e-3;
        int gas = MODEL.components().indexOf("Hydrogen");
        var solver = new PassiveIntervalSolver(MODEL);
        var graph = behindWater(rate, 4);
        double gave = 0;
        for (int k = 0; k < 10; k++) {
            var result = solver.solve(graph, 20, new PassiveIntervalSolver.Settings(4, 8, 64), NOOP);
            graph = result.graph();
            for (var b : result.boundaries()) gave += b.moles()[gas];
        }
        var before = graph;
        graph = at(graph, 0);
        for (int k = 0; k < slices; k++) {
            var result = solver.solve(graph, 20, new PassiveIntervalSolver.Settings(4, 8, 64), NOOP);
            graph = result.graph();
            for (int node = 1; node <= 3; node++) {
                assertArrayEquals(before.reservoirs().get(node).inventory().moles(), graph.reservoirs().get(node).inventory().moles(), "slice " + k + " fitting " + node);
                assertTrue(PhaseLayout.totalAmounts(graph.reservoirs().get(node).state())[gas] > .9 * PhaseLayout.sum(PhaseLayout.totalAmounts(graph.reservoirs().get(node).state())), "the gas stands over the water of " + node);
            }
            double was = before.reservoirs().get(4).state().pressure();
            assertEquals(was, graph.reservoirs().get(4).state().pressure(), 1e-9 * was, "the drum's pressure, slice " + k);
        }
        graph = at(graph, rate);
        double held = graph.reservoirs().get(4).inventory().moles()[gas], more = 0;
        for (int k = 0; k < 5; k++) {
            var result = solver.solve(graph, 20, new PassiveIntervalSolver.Settings(4, 8, 64), NOOP);
            graph = result.graph();
            for (var b : result.boundaries()) more += b.moles()[gas];
        }
        assertEquals(gave, held, 1e-4 * gave);
        assertEquals(rate * 100 / MODEL.molecularWeight(gas), more, 1e-3 * more, "the valve gives its set again");
        assertEquals(held + more, graph.reservoirs().get(4).inventory().moles()[gas], 1e-9 * held, "all of it reaches the drum");
    }

    /**
     * Another gas follows the one that stands over the water, less of it than a gauge resolves: the fittings take it in one slice, and hold their water. The rows leaned on the gas that stood
     * there and the books passed what came, so no step size had a result (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md, section 22).
     */
    @ParameterizedTest
    @CsvSource({"Methane, 1e-3", "Methane, 1e-5", "Nitrogen, 1e-4"})
    void anotherGasOverStandingWater(String follows, double rate) {
        var solver = new PassiveIntervalSolver(MODEL);
        var graph = behindWater(rate, 4);
        for (int k = 0; k < 3; k++) graph = solver.solve(graph, 20, new PassiveIntervalSolver.Settings(4, 8, 64), NOOP).graph();
        double water = graph.reservoirs().get(1).inventory().moles()[MODEL.components().indexOf("Water")];
        var nodes = new java.util.ArrayList<>(graph.reservoirs());
        nodes.set(0, new PassiveNetwork.Reservoir(1, 0, pure(follows, 36e5), NodeKind.GENERATOR));
        graph = new PassiveNetwork(nodes, graph.pipes());
        int gas = MODEL.components().indexOf(follows);
        double gave = 0, had = graph.reservoirs().get(4).inventory().moles()[gas];
        for (int k = 0; k < 3; k++) {
            var result = solver.solve(graph, 20, new PassiveIntervalSolver.Settings(4, 8, 64), NOOP);
            graph = result.graph();
            for (var b : result.boundaries()) gave += b.moles()[gas];
        }
        assertEquals(rate * 60 / MODEL.molecularWeight(gas), gave, 1e-6 * gave, "the valve gives its set");
        assertEquals(gave, graph.reservoirs().get(4).inventory().moles()[gas] - had, 1e-9 * Math.max(had, gave), "all of it reaches the drum");
        assertEquals(water, graph.reservoirs().get(1).inventory().moles()[MODEL.components().indexOf("Water")], 1e-9 * water, "the water stands");
        assertTrue(PhaseLayout.totalAmounts(graph.reservoirs().get(2).state())[gas] > .9 * PhaseLayout.sum(PhaseLayout.totalAmounts(graph.reservoirs().get(2).state())), "and the new gas over it");
    }

    /** {@code volume} m3 of nitrogen with {@code water}, a mole share. */
    private static FluidThermodynamics.State wet(double water, double kelvin, double pressure, double volume) {
        var n = new double[MODEL.componentCount()];
        n[MODEL.components().indexOf("Water")] = water;
        n[MODEL.components().indexOf("Nitrogen")] = 1 - water;
        var once = MODEL.flashTP(kelvin, pressure, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] *= volume / once.volume();
        return MODEL.flashTP(kelvin, pressure, n, NOOP);
    }

    /**
     * A tank of water under nitrogen and two fittings 1 m over it, in a ring: one holds the gas alone, the other a little water too, on either side. Its weight drives the gas round, until the
     * water stands and the gas over it weighs the same on both sides. The ring then comes to rest: stated on the one side's fluid the fitting drew the other's, and no
     * step size had a result (batch 2026-12-25-amine-absorption, CHECK_VALVE_CUT_PLAN.md, section 18.5). The fitting nothing
     * reaches shows the gas that went over it, at its own temperature, and the ring keeps every mole.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aRingWhoseWaterStandsComesToRest(boolean heavierFirst) {
        var wide = new PipeResistance.Geometry(.5, .05, .000045, 0);
        var narrow = new PipeResistance.Geometry(.5, .02, .000045, 0);
        var bulk = PassiveNetwork.PhasePort.BULK;
        var tank = wet(.94487, 310.5366, 332_374.567, 1);
        var gas = new PassiveNetwork.Reservoir(2, 0, wet(.01991, 313.9568, 332_339.358, 1), NodeKind.JUNCTION);
        // Minted on water, so its buffer is the 7.1 g of then, more than its volume takes of the gas.
        var damp = wet(.21474, 311.3902, 332_336.456, 1);
        var stock = PhaseLayout.totalAmounts(damp);
        double part = .007125 / damp.mass();
        for (int c = 0; c < stock.length; c++) stock[c] *= part;
        var water = new PassiveNetwork.Reservoir(3, 0, damp, NodeKind.JUNCTION, new PassiveNetwork.Inventory(damp.volume(), stock, part * damp.enthalpy()));
        int g = heavierFirst ? 2 : 1, w = 3 - g;
        var graph = PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(
                new PassiveNetwork.Reservoir(1, -1, tank, NodeKind.RESERVOIR, new PassiveNetwork.Inventory(1, PhaseLayout.totalAmounts(tank), tank.internalEnergy()).withRigid(true)),
                heavierFirst ? water : gas, heavierFirst ? gas : water),
                List.of(new PassiveNetwork.Pipe(5, g, 0, List.of(wide), new FlowControl.Passive(), 0, null, bulk, PassiveNetwork.PhasePort.VAPOR),
                        new PassiveNetwork.Pipe(6, g, w, List.of(wide, narrow), new FlowControl.Passive()),
                        new PassiveNetwork.Pipe(7, w, 0, List.of(narrow, wide, wide), new FlowControl.Passive()))), MODEL);
        var built = graph;
        var solver = new PassiveIntervalSolver(MODEL);
        PassiveIntervalSolver.Result result = null;
        for (int k = 0; k < 24; k++) {
            result = solver.solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
            assertEquals(5, result.advancedSeconds(), 1e-9, "slice " + k);
            assertTrue(result.boundaries().isEmpty(), "nothing leaves the ring");
            graph = result.graph();
            for (var node : graph.reservoirs()) assertEquals(311, node.state().temperature(), 4, "node " + node.id() + ", slice " + k);
        }
        for (int c = 0; c < MODEL.componentCount(); c++) {
            double had = 0, has = 0;
            for (int i = 0; i < 3; i++) { had += built.reservoirs().get(i).inventory().moles()[c]; has += graph.reservoirs().get(i).inventory().moles()[c]; }
            assertEquals(had, has, 1e-9 * had, MODEL.components().get(c));
        }
        for (double flow : result.endpointFlows()) assertEquals(0, flow, 2e-4, "under what a gauge resolves");
    }

    /**
     * Water that comes to standing water after its gas releases it: the fitting holds what it held and what comes, one liquid.
     */
    @Test
    void waterThatFollowsTheGasEndsTheStanding() {
        var solver = new PassiveIntervalSolver(MODEL);
        var graph = solver.solve(behindWater(1e-3, 4), 20, new PassiveIntervalSolver.Settings(4, 8, 64), NOOP).graph();
        var nodes = new java.util.ArrayList<>(graph.reservoirs());
        nodes.set(0, new PassiveNetwork.Reservoir(1, 0, pure("Water", 36e5), NodeKind.GENERATOR));
        graph = solver.solve(at(new PassiveNetwork(nodes, graph.pipes()), .5), 20, new PassiveIntervalSolver.Settings(4, 8, 64), NOOP).graph();
        int water = MODEL.components().indexOf("Water");
        for (int node = 1; node <= 3; node++) {
            var state = graph.reservoirs().get(node).state();
            assertTrue(PhaseLayout.totalAmounts(state)[water] > .99 * PhaseLayout.sum(PhaseLayout.totalAmounts(state)), "fitting " + node + " shows the water it holds");
            assertEquals(mass(behindWater(1e-3, 4), node), mass(graph, node), 1e-6 * mass(graph, node));
        }
    }

    /**
     * Hydrogen on a flow valve fills a closed drum behind three fittings of water. Under the speed that carries a liquid along ({@link PhaseActiveSet#SWEEP}: 2 to 5 g/s in this
     * line) the water stands, every gram of the gas goes on and no fitting holds more than its volume: one swallowed 168 of a train's
     * 200 kg while it mixed what it let through (batch 2026-12-25-amine-absorption, package T). Over it the water is in the drum; what the first slug leaves
     * in a fitting swells as the line's pressure falls and keeps its mass, as a fitting's own fluid does (D46).
     */
    @ParameterizedTest
    @CsvSource({"1e-3, 40, true", "5e-2, 8, false"})
    void aGasReachesTheDrumBehindFittingsOfWater(double rate, int slices, boolean stands) {
        int gas = MODEL.components().indexOf("Hydrogen"), water = MODEL.components().indexOf("Water");
        double wide = 4;
        var graph = behindWater(rate, wide);
        double full = mass(graph, 1), seconds = 0;
        double[] began = new double[MODEL.componentCount()], booked = new double[began.length];
        for (var node : graph.reservoirs()) if (node.kind() != NodeKind.GENERATOR) for (int c = 0; c < began.length; c++) began[c] += node.inventory().moles()[c];
        var solver = new PassiveIntervalSolver(MODEL);
        for (int slice = 0; slice < slices; slice++) {
            var result = solver.solve(graph, 20, new PassiveIntervalSolver.Settings(4, 8, 256), NOOP);
            graph = result.graph();
            seconds += result.advancedSeconds();
            for (var b : result.boundaries()) for (int c = 0; c < booked.length; c++) booked[c] += b.moles()[c];
            for (int node = 1; node <= 3; node++) {
                var buffer = graph.reservoirs().get(node);
                var held = MODEL.flashTP(buffer.state().temperature(), buffer.state().pressure(), buffer.inventory().moles(), NOOP);
                double takes = PassiveNetwork.fittingVolume(PassiveNetwork.fittingAreas(graph)[node], MODEL);
                if (!stands) continue;
                assertTrue(held.volume() <= PhaseActiveSet.OVERFULL * takes, "slice " + slice + " fitting " + node + " holds " + held.volume() + " m3 in " + takes);
                assertEquals(full, buffer.inventory().moles()[water] * MODEL.molecularWeight(water), 1e-3 * full, "the water of fitting " + node);
            }
        }
        double gave = booked[gas] * MODEL.molecularWeight(gas);
        assertEquals(rate * seconds, gave, 1e-3 * gave, "what the valve is set to arrives");
        double[] ended = new double[began.length];
        for (var node : graph.reservoirs()) if (node.kind() != NodeKind.GENERATOR) for (int c = 0; c < ended.length; c++) ended[c] += node.inventory().moles()[c];
        for (int c = 0; c < ended.length; c++) assertEquals(began[c] + booked[c], ended[c], 1e-9 * (began[c] + booked[c] + 1), MODEL.components().get(c));
        var end = graph.reservoirs().get(4);
        double inDrum = end.inventory().moles()[gas] * MODEL.molecularWeight(gas), wet = end.inventory().moles()[water] * MODEL.molecularWeight(water);
        assertTrue(inDrum >= (stands ? .9999 : .94) * gave, inDrum + " of " + gave + " kg in the drum");
        if (stands) assertTrue(wet < 1e-3 * full, "water in the drum: " + wet);
        else assertTrue(wet > 2.5 * full, "water in the drum: " + wet + " of " + 3 * full);
        double expected = (PhaseLayout.sum(end.inventory().moles()) - end.inventory().moles()[water]) * 8.314 * end.state().temperature() / (wide - wet / 990);
        assertEquals(expected, end.state().pressure(), .06 * expected, "the drum's pressure follows what arrived");
    }

    /** A fitting full of a gas in one pass is not filled up by the water a later pass brings: it passes what arrives. */
    @Test
    void aFullFittingNeverTakesMoreThanItHeld() {
        var water = pure("Water", 36e5);
        assertEquals(0, new ConservativeTransport.Emptying(10, 0, 1, 0, 5).passes(water, 2));
        assertTrue(new ConservativeTransport.Emptying(2000, 0, 1, 0, 5).passes(water, 2) > 0);
    }

    /** What a fitting was sized with is the most it holds: water that follows hydrogen mixes in the mass it finds. */
    @Test
    void aFittingSizedOnAGasTakesNoMoreOfALiquid() {
        var line = line("Water", "Hydrogen");
        var result = new PassiveIntervalSolver(MODEL).solve(line, 20, new PassiveIntervalSolver.Settings(4, 8, 64), NOOP);
        assertEquals(mass(line, 1), mass(result.graph(), 1), 1e-9 * mass(line, 1));
        assertTrue(moles(result.graph(), "Water") > 0 && PhaseLayout.totalAmounts(result.graph().reservoirs().get(1).state())[MODEL.components().indexOf("Water")] > 0);
    }

    /** A step that starts from a balance states the fittings at what arrives: what they hold is still the water the step began with. */
    @Test
    void whatAFittingHoldsIsTheStepsStartState() {
        var line = line("Hydrogen", "Water");
        var solver = new PassiveStepSolver(MODEL);
        var result = solver.solve(line, 1, NOOP);
        var states = new java.util.ArrayList<>(line.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList());
        states.set(1, pure("Hydrogen", 35.7e5));
        states.set(2, pure("Hydrogen", 35.3e5));
        var arrived = new java.util.ArrayList<PassiveNetwork.Reservoir>();
        for (int i = 0; i < states.size(); i++) {
            var n = line.reservoirs().get(i);
            arrived.add(new PassiveNetwork.Reservoir(n.id(), n.elevation(), states.get(i), n.kind(), n.inventory()));
        }
        var flows = result.massFlows();
        var full = solver.phaseSet.full(new PassiveNetwork(arrived, line.pipes()), states, flows, null, 1, NOOP);
        assertNotNull(full);
        assertArrayEquals(solver.phaseSet.full(line, states, flows, null, 1, NOOP), full);
        assertNotNull(full[1]);
        assertEquals(0, solver.phaseSet.emptyings(new PassiveNetwork(arrived, line.pipes()), null, full, 1)[1].over(), 1e-6, "it was not over its volume");
    }

    /**
     * Water that comes to fittings of water and gas displaces nothing, whatever their gas does as the pressure falls: the fitting behind a blanketed
     * drum's outlet, 20 kg/s of water into 0.4 % of gas, was asked for its volume again at every step, and the drum's start held.
     */
    @Test
    void aLiquidThatArrivesDisplacesNoGas() {
        int water = MODEL.components().indexOf("Water"), gas = MODEL.components().indexOf("Hydrogen");
        var mixed = pure("Water", 35.7e5);
        var n = PhaseLayout.totalAmounts(mixed);
        n[gas] = n[water] * .06 / .94 * MODEL.molecularWeight(water) / MODEL.molecularWeight(gas);
        var line = line("Water", "Water");
        var solver = new PassiveStepSolver(MODEL);
        var flows = solver.solve(line, 1, NOOP).massFlows();
        var foam = new java.util.ArrayList<>(line.reservoirs());
        var states = new java.util.ArrayList<FluidThermodynamics.State>();
        for (int i = 0; i < foam.size(); i++) {
            var node = foam.get(i);
            if (node.kind() == NodeKind.JUNCTION) {
                var state = MODEL.flashTP(WARM, 36e5, n, NOOP);
                foam.set(i, new PassiveNetwork.Reservoir(node.id(), node.elevation(), state, node.kind(), PassiveNetwork.mintedJunction(state, mass(line, i))));
                states.add(MODEL.flashTP(WARM, 34e5, n, NOOP));
            } else states.add(node.state());
        }
        var held = new PassiveNetwork(foam, line.pipes());
        solver.solve(held, 1, NOOP);
        assertNull(solver.phaseSet.full(held, states, flows, null, 1, NOOP), "its own gas expands");
    }

    /**
     * Gas that a fitting holds expands as its line's pressure falls, whatever arrives: a step asks it to pass on what the arrivals displace, not
     * what its own gas grows by, which no flow could in a short one (batch 2026-12-23-test-world-hydroprocessing, fault 96: 1.4 t of water with
     * gas, 8.3 to 0.7 bar as the first hydrogen came).
     */
    @Test
    void whatItsOwnGasExpandsToStays() {
        int water = MODEL.components().indexOf("Water"), gas = MODEL.components().indexOf("Hydrogen");
        var n = PhaseLayout.totalAmounts(pure("Water", 35.7e5));
        n[gas] = n[water] * .0008;
        var line = line("Hydrogen", "Water");
        var solver = new PassiveStepSolver(MODEL);
        var foam = new java.util.ArrayList<>(line.reservoirs());
        var states = new java.util.ArrayList<FluidThermodynamics.State>();
        for (int i = 0; i < foam.size(); i++) {
            var node = foam.get(i);
            if (node.kind() == NodeKind.JUNCTION) {
                var state = MODEL.flashTP(WARM, 36e5, n, NOOP);
                foam.set(i, new PassiveNetwork.Reservoir(node.id(), node.elevation(), state, node.kind(), PassiveNetwork.mintedJunction(state, mass(line, i))));
                states.add(MODEL.flashTP(WARM, 3e5, n, NOOP));
            } else states.add(node.state());
        }
        var held = new PassiveNetwork(foam, line.pipes());
        solver.solve(held, 1, NOOP);
        double[] flows = {2, 2, 2};
        var full = solver.phaseSet.full(held, states, flows, null, 1e-6, NOOP);
        assertNotNull(full);
        var own = MODEL.flashTP(WARM, 3e5, n, NOOP);
        double room = mass(held, 1) * own.volume() / own.mass();
        assertTrue(room > 1.3 * full[1].volume(), "its gas takes more than the fitting: " + room);
        assertEquals(room, full[1].ends(2), 1e-6 * room);
    }

    /** A line at rest on one fluid is solved in no pass more than before. */
    @Test
    void aStandingLineShedsNothing() {
        var line = line("Hydrogen", "Hydrogen");
        var solver = new PassiveIntervalSolver(MODEL);
        var first = solver.solve(line, 20, new PassiveIntervalSolver.Settings(4, 8, 64), NOOP);
        assertEquals(mass(line, 1), mass(first.graph(), 1), 1e-9 * mass(line, 1));
        assertNull(solver.implicit.phaseSet.full(first.graph(), first.graph().reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList(), first.endpointFlows(), null, 1, NOOP));
    }

    /** Hydrogen with {@code nitrogen} of nitrogen, by moles. */
    private static FluidThermodynamics.State hydrogen(double nitrogen, double pressure) {
        var n = new double[MODEL.componentCount()];
        n[MODEL.components().indexOf("Nitrogen")] = nitrogen;
        n[MODEL.components().indexOf("Hydrogen")] = 1 - nitrogen;
        var once = MODEL.flashTP(WARM, pressure, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return MODEL.flashTP(WARM, pressure, n, NOOP);
    }

    /**
     * A make-up ring, from the loop of U-500 as it was held: a supply at 43 bar, its suction header, a compressor, and the discharge, which gives its user 0.67 kg/s and spills
     * the rest back to the header at 120 bar. The discharge still holds {@code nitrogen} from its first fill.
     */
    private static PassiveNetwork makeUpRing(double nitrogen) {
        java.util.function.BiFunction<Double, Double, PipeResistance.Geometry> run = (length, bore) -> new PipeResistance.Geometry(length, bore, .000045, 0);
        return PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, hydrogen(0, 43.06e5), NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, hydrogen(0, 43.05e5), NodeKind.JUNCTION), new PassiveNetwork.Reservoir(3, 0, hydrogen(nitrogen, 120e5), NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(4, 0, hydrogen(nitrogen, 120e5), NodeKind.JUNCTION), new PassiveNetwork.Reservoir(5, 0, hydrogen(0, 110e5), NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, run.apply(4., .2)), new PassiveNetwork.Pipe(11, 1, 2, run.apply(33., .1), new FlowControl.Compressor(.3, 3, true, .3, 0, 0)),
                        new PassiveNetwork.Pipe(12, 2, 4, run.apply(10., .1), set(.67)), new PassiveNetwork.Pipe(13, 2, 3, run.apply(2., .2)),
                        new PassiveNetwork.Pipe(14, 3, 1, run.apply(170., .2), new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE, 120e5, new java.util.UUID(5, 3), 1)))), MODEL);
    }

    /**
     * What a full fitting displaces and no end takes stays in it (batch 2026-12-25-amine-absorption): the hydrogen that comes pushes the old gas out of the discharge, more than
     * the user takes, and it would come round by the spillback into the supply, which takes nothing. The supply stands, the user has its set, and the discharge keeps the rest.
     */
    @ParameterizedTest
    @CsvSource({".1, .4", ".2, 1", ".4, 4"})
    void whatNoEndTakesStaysInTheFitting(double nitrogen, double seconds) {
        var ring = makeUpRing(nitrogen);
        var result = new PassiveIntervalSolver(MODEL).solve(ring, seconds, new PassiveIntervalSolver.Settings(seconds, seconds, 64), NOOP);
        var flows = result.averageMassFlows();
        assertEquals(0, result.rejectedSubsteps());
        assertEquals(0, flows[0], 1e-5, "the supply stands");
        assertEquals(.67, flows[2], 1e-6, "the user has its set");
        assertEquals(flows[1], flows[4], 1e-5, "the header passes on what comes round");
        assertEquals(mass(ring, 2) + (flows[1] - flows[2] - flows[3]) * seconds, mass(result.graph(), 2), 1e-6 * mass(ring, 2), "the discharge keeps what is not taken");
        for (int node = 1; node <= 3; node++) assertTrue(mass(result.graph(), node) > 0);
        assertTrue(result.boundaries().stream().noneMatch(b -> b.kind() == ConservativeTransport.BoundaryTransfer.Kind.MINT), "nothing is minted");
    }

    /** The old gas leaves with what the user takes, and the supply comes back to the user's set. */
    @Test
    void theSupplyComesBackOnceTheOldGasIsGone() {
        var result = new PassiveIntervalSolver(MODEL).solve(makeUpRing(.2), 120, new PassiveIntervalSolver.Settings(4, 8, 256), NOOP);
        assertEquals(0, result.rejectedSubsteps());
        assertEquals(.67, result.endpointFlows()[0], .01);
        assertEquals(.67, result.endpointFlows()[2], 1e-6);
    }

    /**
     * A full fitting of gas states the pressure of a header whose valves all hold their flows (batch 2026-12-25-amine-absorption), from the hydrogen header as it was held: a supply at
     * 25 bar behind a wide-open valve, a purge of lighter gas and an outlet that takes {@code asked}. The purge alone brings less than that, and with the old gas it pushes out more.
     * The supply shuts and the header's pressure rises, until it holds what the outlet leaves or the purge's own 28 bar stop it.
     */
    @ParameterizedTest
    @CsvSource({".2, .1, .25, .5, 25.9", ".5, .1, .4, .5, 26.6", ".5, .2, .9, .5, 27.0", ".2, .2, .25, 4, 28.0"})
    void aHeaderOfSetFlowsStandsAtThePressureItsGasIsHeldAt(double nitrogen, double purge, double asked, double seconds, double bar) {
        java.util.function.BiFunction<Double, Double, PipeResistance.Geometry> run = (length, bore) -> new PipeResistance.Geometry(length, bore, .000045, 0);
        var header = PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, hydrogen(nitrogen, 25e5), NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, hydrogen(nitrogen, 25e5 - 50), NodeKind.JUNCTION), new PassiveNetwork.Reservoir(3, 0, hydrogen(0, 28e5), NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(4, 0, hydrogen(nitrogen, 22.5e5), NodeKind.VOID), new PassiveNetwork.Reservoir(5, 0, hydrogen(nitrogen, 25e5 - 20), NodeKind.JUNCTION)),
                List.of(new PassiveNetwork.Pipe(10, 0, 4, run.apply(5., .2)), new PassiveNetwork.Pipe(11, 2, 1, run.apply(10., .1), set(purge)),
                        new PassiveNetwork.Pipe(12, 1, 3, run.apply(40., .2), set(asked)), new PassiveNetwork.Pipe(13, 4, 1, run.apply(40., .2), set(10.8)))), MODEL);
        var result = new PassiveIntervalSolver(MODEL).solve(header, seconds, new PassiveIntervalSolver.Settings(seconds, seconds, 64), NOOP);
        var flows = result.averageMassFlows();
        assertEquals(0, result.rejectedSubsteps());
        assertEquals(asked, flows[2], 1e-6, "the outlet has its set");
        assertEquals(0, flows[0], 1e-6, "the supply stands");
        assertEquals(bar < 28 ? FlowControl.Mode.VALVE_REGULATING : FlowControl.Mode.VALVE_OPEN, result.endpointModes().get(1), "the purge");
        assertEquals(bar, result.graph().reservoirs().get(1).state().pressure() / 1e5, .1);
        assertEquals(mass(header, 1) + (flows[1] + flows[3] - flows[2]) * seconds, mass(result.graph(), 1), 1e-6 * mass(header, 1), "what the header holds");
    }

    /**
     * A dew is no liquid that stands: a trickle of hydrogen sweeps a fitting of gas with a few millilitres of water in it, and leaves one standing whose water fills
     * a fifth of it (batch 2026-12-31-hold-17039, WORK_LIMIT_17036_REVIEW.md: 5 mL of oil in 1.6 m3 of gas had every step size refused).
     */
    @ParameterizedTest
    @CsvSource({"1e-5, false", ".2, true"})
    void aGasWithADewDoesNotStand(double wet, boolean stands) {
        int water = MODEL.components().indexOf("Water"), nitrogen = MODEL.components().indexOf("Nitrogen");
        double pressure = 35.7e5;
        var n = PhaseLayout.totalAmounts(pure("Nitrogen", pressure));
        for (int c = 0; c < n.length; c++) n[c] *= 1 - wet;
        // Its gas is saturated: what is over that is the liquid.
        var damp = n.clone();
        damp[water] = .5 * n[nitrogen];
        var vapor = MODEL.flashTP(WARM, pressure, damp, NOOP).vaporAmountsView();
        n[water] = n[nitrogen] * vapor[water] / vapor[nitrogen] + wet * PhaseLayout.totalAmounts(pure("Water", pressure))[water];
        var state = MODEL.flashTP(WARM, pressure, n, NOOP);
        double liquid = (state.volume() - state.vaporVolume()) / state.volume();
        assertTrue(liquid > 0 && Math.abs(liquid - wet) < .2 * wet, "the liquid's share " + liquid);
        var line = line("Hydrogen", "Nitrogen");
        var nodes = new java.util.ArrayList<>(line.reservoirs());
        var states = new java.util.ArrayList<FluidThermodynamics.State>();
        for (int i = 0; i < nodes.size(); i++) {
            var node = nodes.get(i);
            if (node.kind() == NodeKind.JUNCTION) {
                double volume = PassiveNetwork.fittingVolume(PassiveNetwork.fittingAreas(line)[i], MODEL);
                nodes.set(i, new PassiveNetwork.Reservoir(node.id(), node.elevation(), state, node.kind(), PassiveNetwork.mintedJunction(state, volume * state.mass() / state.volume())));
                // The pass's end: the hydrogen has mixed in and the fitting stands over its volume.
                var end = PhaseLayout.totalAmounts(state).clone();
                end[MODEL.components().indexOf("Hydrogen")] += n[nitrogen];
                states.add(MODEL.flashTP(WARM, pressure, end, NOOP));
            } else states.add(node.state());
        }
        var held = new PassiveNetwork(nodes, line.pipes());
        var solver = new PassiveStepSolver(MODEL);
        solver.solve(held, 1, NOOP);
        var full = solver.phaseSet.full(held, states, new double[] {1e-4, 1e-4, 1e-4}, null, 1, NOOP);
        assertNotNull(full);
        assertNotNull(full[1]);
        assertEquals(stands, full[1].stands());
    }

    /**
     * Crystals may lie in a fitting's stock while its state, what passes over it, shows none: the step solver tells such a network from the clean one
     * (batch 2026-12-31-hold-17039: "Newton workspace structure changed", at every step size).
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void iceInAFittingsStockAloneIsAnotherSystem(boolean iceFirst) {
        var clean = line("Water", "Water");
        var ice = new com.wormzjl.icheme.science.fluid.state.SolidInventory(List.of(new com.wormzjl.icheme.science.fluid.state.SolidInventory.Population(
                MODEL.solid("icheme:crystal_ice_ih"), new com.wormzjl.icheme.science.fluid.state.ParticleSize("0.00025"), 1e-6)));
        var nodes = new java.util.ArrayList<>(clean.reservoirs());
        var node = nodes.get(1);
        nodes.set(1, new PassiveNetwork.Reservoir(node.id(), node.elevation(), node.state(), node.kind(), node.inventory().with(node.inventory().moles(), node.inventory().internalEnergy(), ice)));
        var iced = new PassiveNetwork(nodes, clean.pipes());
        var solver = new PassiveStepSolver(MODEL);
        solver.solve(iceFirst ? iced : clean, .05, NOOP);
        solver.solve(iceFirst ? clean : iced, .05, NOOP);
    }

    /**
     * A tank full of water whose bottom line and top line meet 12 m up, a pressure valve on the top one and a little gas in the fitting before it (batch
     * 2026-12-31-hold-17039, a let-down drum full of oil). Shut, the light fitting gives the valve a hair of head; open, the tank's own head runs the water back.
     * Where neither lasts the valve stands shut for the step, which held the network at every step size; where the reopened valve finds a forward flow it keeps it.
     */
    @ParameterizedTest
    @CsvSource({".002, true", ".006, false", ".012, true"})
    void aFullTanksGasValveWithNoLastingPlaceStandsShut(double nitrogen, boolean shut) {
        double pressure = 5e5, tall = 3, weight = 992 * PassiveStepSolver.GRAVITY;
        var full = wet(0, pressure, 2);
        var own = new PassiveNetwork.Reservoir(1, 0, full).inventory();
        var tank = new PassiveNetwork.Reservoir(1, 0, full, NodeKind.RESERVOIR, new PassiveNetwork.Inventory(own.volume(), own.moles(), own.internalEnergy(), own.solids(), tall).withRigid(true));
        var low = new PassiveNetwork.Reservoir(2, 4, wet(nitrogen, pressure - 4 * weight, 0), NodeKind.JUNCTION);
        var top = new PassiveNetwork.Reservoir(3, 12, wet(0, pressure - (12 - tall) * weight, 0), NodeKind.JUNCTION);
        var run = List.of(new PipeResistance.Geometry(6, .05, .000045, 0));
        var valve = new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE, 2e5, 1, .01, new java.util.UUID(5, 1), 1);
        var graph = PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(tank, low, top), List.of(
                new PassiveNetwork.Pipe(10, 0, 2, run, new FlowControl.Passive(), 0, null, PassiveNetwork.PhasePort.LIQUID, PassiveNetwork.PhasePort.BULK),
                new PassiveNetwork.Pipe(11, 0, 1, run, new FlowControl.Passive(), 0, null, PassiveNetwork.PhasePort.VAPOR, PassiveNetwork.PhasePort.BULK),
                new PassiveNetwork.Pipe(12, 1, 2, run, valve, 0, null, PassiveNetwork.PhasePort.BULK, PassiveNetwork.PhasePort.BULK))), MODEL);
        var result = new PassiveStepSolver(MODEL).solve(graph, 4, NOOP);
        assertEquals(shut ? FlowControl.Mode.CLOSED : FlowControl.Mode.VALVE_OPEN, result.modes().get(2));
        if (shut) for (double flow : result.massFlows()) assertEquals(0, flow, 1e-9, "nothing flows round");
        else assertEquals(.73, result.massFlows()[2], .01, "the lighter leg rises, kg/s");
    }

    /** Water at 40 °C with {@code nitrogen} mol to a mole of it, a mole or {@code volume} m3 where that is over 0. */
    private static FluidThermodynamics.State wet(double nitrogen, double pressure, double volume) {
        var n = new double[MODEL.componentCount()];
        n[MODEL.components().indexOf("Water")] = 1;
        n[MODEL.components().indexOf("Nitrogen")] = nitrogen;
        var once = MODEL.flashTP(WARM, pressure, n, NOOP);
        if (!(volume > 0)) return once;
        for (int c = 0; c < n.length; c++) n[c] *= volume / once.volume();
        return MODEL.flashTP(WARM, pressure, n, NOOP);
    }
}
