package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * A fluid trace's step floor is its node's (batch 2026-11-16-solute-reaction-system, WPD-2): a compound present as a trace
 * cannot bound the Newton step of an island. The island is a coking test world's at its hold, stated at full precision
 * (the resource): a rigid coked tank of hot crude holding 3.11 mol of hydrogen chloride stands 19.6 kPa below the line that
 * feeds it through a junction of 5.86 mol holding 6.9e-24 mol of it, the tank line at rest (-3.1e-10 kg/s). The first
 * Newton asks for -0.9 kg/s into the tank. Before the floor was the node's, that trace, 1e-6 of its own value above its
 * floor, bounded the step at 2.2e-21 at every step size and the step stalled at residual 0.10463544023700783.
 */
class TraceStepFloorTest {
    private static final Runnable NOOP = () -> {};
    private static final Path ISLAND = Path.of("src/test/resources/science/fluid/trace_step_floor/hcl-junction-island.txt");

    private record Island(FluidThermodynamics model, PassiveNetwork graph, double[] flows) {}

    private static double[] slot(String text, String name, int n) {
        var m = Pattern.compile("(?<![A-Za-z])" + name + "=?\\{([^}]*)\\}").matcher(text); var out = new double[n];
        if (!m.find()) throw new IllegalStateException("no " + name + " in " + text);
        for (var t : m.group(1).trim().split(" ")) if (!t.isEmpty()) { var kv = t.split(":"); out[Integer.parseInt(kv[0])] = Double.parseDouble(kv[1]); }
        return out;
    }
    private static double num(String text, String key) {
        var m = Pattern.compile("(?<![A-Za-z])" + key + "=(\\S+)").matcher(text);
        if (!m.find()) throw new IllegalStateException(key);
        return Double.parseDouble(m.group(1));
    }
    private static SolidInventory solids(FluidThermodynamics model, String text) {
        var m = Pattern.compile("solid\\[(\\S+) ParticleSize\\[metres=(\\S+)\\] (\\S+)\\]").matcher(text); var list = new ArrayList<SolidInventory.Population>();
        while (m.find()) list.add(new SolidInventory.Population(model.solids.require(m.group(1)), new ParticleSize(m.group(2)), Double.parseDouble(m.group(3))));
        return list.isEmpty() ? SolidInventory.EMPTY : new SolidInventory(list);
    }

    /** The island as stated: its compounds, nodes (states and inventories), pipes and their start flows. */
    private static Island island() throws IOException {
        var lines = Files.readAllLines(ISLAND);
        var head = lines.get(0);
        var names = Arrays.stream(head.substring(head.indexOf("components [") + 12, head.lastIndexOf(']')).split(", ")).filter(c -> !c.equals("Water")).toList();
        var model = FluidTestSupport.networkModel().on(names);
        int n = model.componentCount();
        var nodes = new ArrayList<PassiveNetwork.Reservoir>(); var pipes = new ArrayList<PassiveNetwork.Pipe>(); var flows = new ArrayList<Double>();
        Pattern nodeLine = Pattern.compile("NODE (\\d+) id=(\\d+) (\\w+) elevation=(\\S+) fixed=(\\w+)");
        Pattern pipeLine = Pattern.compile("PIPE (\\d+) id=(-?\\d+) (\\d+)->(\\d+) x0=(\\S+)");
        Pattern section = Pattern.compile("section\\[L=(\\S+) D=(\\S+) e=(\\S+) K=(\\S+) n=(\\d+)\\]");
        for (int k = 1; k < lines.size(); k++) {
            var line = lines.get(k); Matcher m = nodeLine.matcher(line);
            if (m.find()) {
                String stateText = lines.get(k + 1), inventoryText = lines.get(k + 3);
                var state = model.adoptingState(num(stateText, "T"), num(stateText, "P"), slot(stateText, "G", n), slot(stateText, "L", n), slot(stateText, "A", n), null);
                var held = solids(model, stateText); if (!held.empty()) state = state.withSolids(held);
                long id = Long.parseLong(m.group(2)); double elevation = Double.parseDouble(m.group(4)); var kind = PassiveNetwork.NodeKind.valueOf(m.group(3));
                if (Boolean.parseBoolean(m.group(5))) nodes.add(new PassiveNetwork.Reservoir(id, elevation, state, kind));
                else nodes.add(new PassiveNetwork.Reservoir(id, elevation, state, kind, new PassiveNetwork.Inventory(num(inventoryText, "volume"), slot(inventoryText, "moles", n),
                        num(inventoryText, "U"), solids(model, inventoryText)).withRigid(inventoryText.contains("rigid=true"))));
                continue;
            }
            m = pipeLine.matcher(line);
            if (m.find()) {
                var sections = new ArrayList<PipeResistance.Geometry>(); var s = section.matcher(line);
                while (s.find()) sections.add(new PipeResistance.Geometry(Double.parseDouble(s.group(1)), Double.parseDouble(s.group(2)), Double.parseDouble(s.group(3)), Double.parseDouble(s.group(4)), Integer.parseInt(s.group(5))));
                pipes.add(new PassiveNetwork.Pipe(Long.parseLong(m.group(2)), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)), sections, new FlowControl.Passive()));
                flows.add(Double.parseDouble(m.group(5)));
            }
        }
        assertEquals(6, nodes.size(), "nodes stated"); assertEquals(6, pipes.size(), "pipes stated");
        return new Island(model, new PassiveNetwork(nodes, pipes), flows.stream().mapToDouble(Double::doubleValue).toArray());
    }

    /** A solver whose carried point is the island at rest with {@code flows}: the point its interval's first step starts from. */
    private static PassiveStepSolver carried(Island island, double[] flows) {
        var solver = new PassiveStepSolver(island.model()); var graph = island.graph();
        var modes = new ArrayList<FlowControl.Mode>(); for (int i = 0; i < flows.length; i++) modes.add(FlowControl.Mode.PASSIVE);
        solver.carry = new PassiveStepSolver.CarriedPoint(graph.pipes().stream().map(PassiveNetwork.Pipe::identity).toList(), PassiveStepSolver.nodeIds(graph),
                graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList(), List.of(), false, flows.clone(), flows.clone(), new double[flows.length], List.copyOf(modes));
        return solver;
    }

    private static void accepted(Island island, double[] flows, String form) {
        var solver = carried(island, flows);
        PassiveStepSolver.Result result;
        try { result = solver.solve(island.graph(), 4, NOOP); }
        catch (SparseNewton.Nonconvergence held) { fail(form + ": the step is held: " + held.getMessage()); return; }
        var equations = solver.acceptedEquations();
        // The trace's column, junction 11's hydrogen chloride: below its floor, so it bounds no step.
        int node = -1; for (int i = 0; i < island.graph().reservoirs().size(); i++) if (island.graph().reservoirs().get(i).id() == 11) node = i;
        int hcl = island.model().components().indexOf("HydrogenChloride");
        var layout = equations.layout[node]; int column = equations.offsets[node] + layout.amountVariable(hcl);
        double floor = equations.clampFloors[column], value = equations.initial()[column];
        assertEquals(PhaseLayout.TRACE_SHARE, floor, form + ": the floor is the node's");
        assertTrue(value <= floor, form + ": the trace " + value + " stands at or below its floor " + floor);
        double line = result.massFlows()[3];
        System.out.printf(Locale.ROOT, "TRACE_STEP_FLOOR %s: accepted at dt 4 in %d Newton iterations (residual %.3e); trace %.6e against its floor %.6e; tank line %.6f kg/s%n",
                form, result.numerical().iterations(), result.numerical().residualNorm(), value, floor, line);
        assertTrue(line < -1e-3, form + ": crude flows into the tank: " + line + " kg/s");
    }

    @Test void aTraceInAJunctionDoesNotBoundTheStepOfItsIsland() throws IOException {
        var island = island();
        accepted(island, island.flows(), "line at -3.1e-10 kg/s");
    }

    @Test void aTraceInAJunctionDoesNotBoundTheStepWithTheLineExactlyAtRest() throws IOException {
        var island = island(); var flows = island.flows().clone(); flows[3] = 0;
        accepted(island, flows, "line at 0");
    }

    /**
     * Fault 100 of batch 2026-12-23-test-world-hydroprocessing: a line of water at rest, each fitting with a few millionths of
     * hydrogen, takes up its flow. In one step of 4 s the flow changes each fitting's water some hundred times over, so the
     * linear step asks every trace to fall far below zero. Each of them cut the step to 1e-5 of itself, one after the other.
     */
    @Test void theTracesASweepingFlowCarriesOutBoundNoStep() {
        var model = FluidTestSupport.networkModel(); int n = model.componentCount(), water = model.components().indexOf("Water"), hydrogen = model.components().indexOf("Hydrogen");
        double[] clean = new double[n], traced = new double[n]; clean[water] = 55; traced[water] = 55; traced[hydrogen] = 55 * 5e-6;
        var source = model.flashTP(313.15, 6e5, clean, NOOP); var sink = model.flashTP(313.15, 3e5, clean, NOOP); var held = model.flashTP(313.15, 3e5, traced, NOOP);
        var nodes = new ArrayList<PassiveNetwork.Reservoir>(); var pipes = new ArrayList<PassiveNetwork.Pipe>(); int fittings = 6;
        nodes.add(new PassiveNetwork.Reservoir(1, 0, source, PassiveNetwork.NodeKind.GENERATOR));
        for (int k = 0; k < fittings; k++) nodes.add(new PassiveNetwork.Reservoir(2 + k, 0, held, PassiveNetwork.NodeKind.JUNCTION));
        nodes.add(new PassiveNetwork.Reservoir(2 + fittings, 0, sink, PassiveNetwork.NodeKind.VOID));
        for (int k = 0; k <= fittings; k++) pipes.add(new PassiveNetwork.Pipe(20 + k, k, k + 1, new PipeResistance.Geometry(5, .1, 4.5e-5, 0)));
        var graph = PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(nodes, pipes), model);
        var result = carried(new Island(model, graph, new double[pipes.size()]), new double[pipes.size()]).solve(graph, 4, NOOP);
        System.out.printf(Locale.ROOT, "TRACE_SWEEP %d fittings: %.3f kg/s in %d Newton iterations%n", fittings, result.massFlows()[0], result.numerical().iterations());
        assertTrue(result.massFlows()[0] > 10, "the line takes up its flow: " + result.massFlows()[0]);
        assertTrue(result.numerical().iterations() <= 15, "in " + result.numerical().iterations() + " Newton iterations");
    }
}
