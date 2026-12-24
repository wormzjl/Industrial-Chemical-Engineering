package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.HeatCurve;
import com.wormzjl.icheme.science.fluid.network.HeatSide;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a rebuilt island's junctions fill on (batch 2026-12-23-test-world-hydroprocessing, fault 16): a unit's outlet port feeds a line, a water supply joins it at a tee. */
class RanPlansTest {
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final long PORT = UnitPorts.identity(7, 0, true), VALVE = 11, TEE = 12, SUPPLY = 13, SINK = 14, FRAME = 15;
    private static final int WATER = MODEL.components().indexOf("Water"), HYDROGEN = MODEL.components().indexOf("Hydrogen");

    /** The line: the port's valve set to {@code port}, kg/s, its generator on {@code gives}; the supply's valve to {@code water}, kg/s; a frame that moves {@code frame}, m³/s, off the tee. */
    private static PassiveNetwork line(String gives, double port, double water, double frame) {
        var nodes = List.of(node(PORT, gives, 50e5, PassiveNetwork.NodeKind.GENERATOR), node(VALVE, "Water", 50e5, PassiveNetwork.NodeKind.JUNCTION), node(TEE, "Water", 50e5, PassiveNetwork.NodeKind.JUNCTION),
                node(SUPPLY, "Water", 52e5, PassiveNetwork.NodeKind.GENERATOR), node(SINK, "Water", 45e5, PassiveNetwork.NodeKind.VOID), node(FRAME, "Water", 50e5, PassiveNetwork.NodeKind.JUNCTION));
        return new PassiveNetwork(nodes, List.of(pipe(1, 0, 2, port(port)), pipe(2, 3, 1, new FlowControl.Passive()), pipe(3, 1, 2, valve(water)),
                pipe(4, 2, 5, new FlowControl.Passive()), pipe(5, 5, 4, new FlowControl.Compressor(frame, 3, true, .2, 0))));
    }

    private static PassiveNetwork.Reservoir node(long id, String fluid, double pressure, PassiveNetwork.NodeKind kind) {
        double[] n = new double[MODEL.componentCount()];
        n[MODEL.components().indexOf(fluid)] = 1;
        return new PassiveNetwork.Reservoir(id, 0, MODEL.flashTP(313.15, pressure, n, () -> {
        }), kind);
    }

    private static PassiveNetwork.Pipe pipe(long id, int first, int second, FlowControl law) {
        return new PassiveNetwork.Pipe(id, first, second, new PipeResistance.Geometry(5, .1, .000045, 0), law);
    }

    private static FlowControl.ControlValve port(double kilograms) {
        return FlowControl.ControlValve.port().withMassTarget(kilograms);
    }

    private static FlowControl.ControlValve valve(double kilograms) {
        return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, kilograms, new UUID(1, 1), 1);
    }

    private static PassiveNetwork seen(PassiveNetwork built, PassiveNetwork ran, Set<Long> edited) {
        return RanPlans.asRan(built, MODEL, List.of(new RanPlans.Ran(ran, MODEL)), edited);
    }

    private static double target(PassiveNetwork graph, int pipe) {
        return ((FlowControl.ControlValve) graph.pipes().get(pipe).control()).massTarget();
    }

    /** The compile's port is shut on water and its frame at rest: the fill sees the hydrogen the port gave, its flow and the frame's. */
    @Test
    void theFillSeesThePortAndTheFrameAsTheyRan() {
        var seen = seen(line("Water", 0, 1, 0), line("Hydrogen", .6, .7, .15), Set.of());
        assertEquals(.6, target(seen, 0));
        assertEquals(PortPlan.COLUMN_SENSOR, ((FlowControl.ControlValve) seen.pipes().getFirst().control()).sensor());
        assertTrue(seen.reservoirs().getFirst().inventory().moles()[HYDROGEN] > 0, "the port's hydrogen");
        assertEquals(.15, ((FlowControl.Compressor) seen.pipes().get(4).control()).requestedVolumeFlow());
    }

    /** A reactor's inlet port stands at its outlet set and its bed's drop: the fill sees the pressure it last had, and the facts' where the edit changes the reactor. */
    @Test
    void theFillSeesAnInletPortAtItsLastPressure() {
        long inlet = UnitPorts.identity(8, 1, true);
        assertEquals(8, UnitPorts.owner(inlet));
        for (boolean edited : new boolean[]{false, true}) {
            var graphs = new ArrayList<PassiveNetwork>();
            for (double pressure : new double[]{45e5, 46e5})
                graphs.add(new PassiveNetwork(List.of(node(SUPPLY, "Water", 52e5, PassiveNetwork.NodeKind.GENERATOR), node(TEE, "Water", 50e5, PassiveNetwork.NodeKind.JUNCTION), node(inlet, "Water", pressure, PassiveNetwork.NodeKind.VOID)),
                        List.of(pipe(1, 0, 1, new FlowControl.Passive()), pipe(2, 1, 2, port(0)))));
            var seen = seen(graphs.get(0), graphs.get(1), edited ? Set.of(8L) : Set.of());
            assertEquals(edited ? 45e5 : 46e5, seen.reservoirs().get(2).state().pressure(), 1e-3);
            var minted = RanPlans.mint(graphs.get(0), MODEL, List.of(new RanPlans.Ran(graphs.get(1), MODEL)), Set.of());
            assertEquals(45e5, minted.reservoirs().get(2).state().pressure(), 1e-3, "the port itself keeps the facts' until its unit plans it");
        }
    }

    /** A valve the edit leaves alone keeps its controller's order; the one it changes takes its new set, and a frame it changes still moves what its shaft gave it. */
    @Test
    void anEditedDeviceTakesItsNewSet() {
        var built = line("Water", 0, 1, 0);
        var ran = line("Hydrogen", .6, .7, .15);
        assertEquals(.7, target(seen(built, ran, Set.of()), 2), "left alone: the order it ran on");
        var edited = seen(built, ran, Set.of(VALVE, FRAME, PORT));
        assertEquals(1, target(edited, 2), "changed: its new set");
        assertEquals(.6, target(edited, 0), "a port's flow is its unit's");
        assertEquals(.15, ((FlowControl.Compressor) edited.pipes().get(4).control()).requestedVolumeFlow());
    }

    /** With no island before it, or one that ran nothing else, the compiled graph itself is filled. */
    @Test
    void whatNeverRanGivesNothing() {
        var built = line("Water", 0, 1, 0);
        assertSame(built, RanPlans.asRan(built, MODEL, List.of(), Set.of()));
        var minted = RanPlans.mint(built, MODEL, List.of(), Set.of());
        assertEquals(0, minted.reservoirs().get(2).inventory().moles()[HYDROGEN]);
    }

    /** The junctions come back filled, with the port's hydrogen in the tee; every boundary and law stays the compile's. */
    @Test
    void onlyTheJunctionsComeBack() {
        var built = line("Water", 0, 1, 0);
        var minted = RanPlans.mint(built, MODEL, List.of(new RanPlans.Ran(line("Hydrogen", .6, .7, .15), MODEL)), Set.of());
        assertEquals(built.pipes(), minted.pipes());
        var boundaries = new ArrayList<PassiveNetwork.Reservoir>();
        for (int i = 0; i < built.reservoirs().size(); i++) {
            if (!built.reservoirs().get(i).junction()) assertSame(built.reservoirs().get(i), minted.reservoirs().get(i));
            else boundaries.add(minted.reservoirs().get(i));
        }
        for (var junction : boundaries) assertTrue(junction.inventory().moles()[WATER] + junction.inventory().moles()[HYDROGEN] > 0, "filled: " + junction.id());
        assertTrue(minted.reservoirs().get(2).inventory().moles()[HYDROGEN] > 0, "the tee holds the port's hydrogen");
    }

    /** A supply through an exchanger's side to a sink, {@code valve} kg/s, the side's wall at {@code wall} K. */
    private static PassiveNetwork heated(double valve, double wall) {
        double[] cells = new double[8];
        java.util.Arrays.fill(cells, wall);
        var nodes = List.of(node(SUPPLY, "Water", 52e5, PassiveNetwork.NodeKind.GENERATOR), node(VALVE, "Water", 50e5, PassiveNetwork.NodeKind.JUNCTION), node(TEE, "Water", 50e5, PassiveNetwork.NodeKind.JUNCTION),
                node(SINK, "Water", 45e5, PassiveNetwork.NodeKind.VOID));
        return new PassiveNetwork(nodes, List.of(pipe(1, 0, 1, new FlowControl.Passive()), pipe(2, 1, 2, new FlowControl.Passive()).withHeat(new HeatSide(400, HeatCurve.Films.DEFAULT, cells, 0, 0, 99, 1)), pipe(3, 2, 3, valve(valve))));
    }

    /** The compile's wall stands at the air's 25 °C. An edit of the flow fills the line behind the side as the wall it ran on heats it, not cold, and the side starts from that wall. */
    @Test
    void theLineBehindAnExchangerStaysHot() {
        var ran = heated(1, 420);
        var minted = RanPlans.mint(heated(1.2, 298.15), MODEL, List.of(new RanPlans.Ran(ran, MODEL)), Set.of(TEE));
        double hot = minted.reservoirs().get(2).state().temperature(), before = PassiveNetwork.mintJunctions(ran, MODEL).reservoirs().get(2).state().temperature();
        System.out.println("RAN_PLANS behind the side " + hot + " K, at the old flow " + before);
        assertTrue(before > 400, "the side heats its water: " + before);
        assertEquals(before, hot, 5, "a fifth more water leaves a little colder");
        assertEquals(420, ((HeatSide) minted.pipes().get(1).heat()).wallTemperature(0), "its last wall");
        var fresh = RanPlans.mint(heated(1.2, 298.15), MODEL, List.of(), Set.of());
        assertTrue(fresh.reservoirs().get(2).state().temperature() < 314, "a side that never ran heats nothing");
    }

    /** The compile's port states no contents; the port gave water with 100 ppm of salts. The fittings its water fills hold that, the edited valve's own set or not. */
    @Test
    void theFittingsHoldThePortsContents() {
        var tags = MODEL.tagModel();
        int salts = 0;
        while (!tags.tags().get(salts).id().equals("dissolved_salts")) salts++;
        var ran = line("Water", .6, .7, .15);
        var nodes = new ArrayList<>(ran.reservoirs());
        var port = nodes.getFirst();
        double[] moles = port.inventory().moles();
        var kg = tags.defaults(moles).kg();
        kg[salts][WATER] = 1e-4 * moles[WATER] * MODEL.molecularWeight(WATER);
        nodes.set(0, new PassiveNetwork.Reservoir(port.id(), port.elevation(), port.state(), port.kind(), port.inventory().withTags(com.wormzjl.icheme.science.solute.TagSet.of(kg, moles.length))));
        // An outlet that gives nothing stands on the fluid it last gave, contents and all; an edit then fills its line from there.
        var rested = new com.wormzjl.icheme.science.fluid.network.PassiveStepSolver(MODEL).ports(new PassiveNetwork(nodes, ran.pipes()),
                java.util.Map.of(PORT, com.wormzjl.icheme.science.plant.port.PortAccounts.idle(nodes.getFirst(), PORT)), () -> {
                });
        assertEquals(0, target(rested, 0), "it gives nothing");
        assertEquals(kg[salts][WATER], rested.reservoirs().getFirst().inventory().tags().get(salts, WATER), 1e-12 * kg[salts][WATER], "its own contents");
        // The water supply's valve is shut: all that reaches the tee and the frame is the port's.
        var minted = RanPlans.mint(line("Water", 0, 0, 0), MODEL, List.of(new RanPlans.Ran(new PassiveNetwork(nodes, ran.pipes()), MODEL)), Set.of(VALVE, FRAME));
        for (int i : new int[] {2, 5}) {
            var held = minted.reservoirs().get(i).inventory();
            assertTrue(held.tags() != null, "fitting " + i + " holds the port's contents");
            assertEquals(1e-4, held.tags().get(salts, WATER) / (held.moles()[WATER] * MODEL.molecularWeight(WATER)), 1e-10, "fitting " + i);
        }
        assertTrue(minted.reservoirs().getFirst().inventory().tags() == null, "the compile's port stays the compile's");
    }
}
