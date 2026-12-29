package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.*;

/**
 * The commonest layout of all, for the control system's tests: an open drum of water, its pump, the pump's check valve, or two in a row, each a unit boundary, then a control valve, to
 * 0.95 bar; a second valve feeds the drum from 1.5 bar (batch 2026-12-25-amine-absorption, {@code CHECK_VALVE_CUT_PLAN.md} section 15). Placed blocks along x on the event path.
 */
public final class CheckLoopRig {
    private static final int Y = 64;
    private static final double BORE = .1;
    private static final PhysicalFluidTopology.Direction EAST = PhysicalFluidTopology.Direction.EAST, WEST = PhysicalFluidTopology.Direction.WEST;

    private final EventPathWorld w = new EventPathWorld();
    private final Map<Long, FlowControl.ControlValve> plans = new HashMap<>();
    /** The feed's valve, the drum, the pipe between the drum and its pump, which carries a meter, the first check valve and the control valve behind them. */
    public final long feed, drum, meter, check, valve;

    /** {@code checks} valves in a row; the drum holds {@code water} m³ of 10 under nitrogen at 1 bar and is 2 m high. */
    public CheckLoopRig(int checks, double water) {
        w.coordinator.controls(this::planned);
        w.runTo(100);
        w.place(0, Y, 0, Kind.GENERATOR, EAST, StorageRig.water(0), BORE);
        pipe(1);
        feed = valve(2, 0);
        pipe(3);
        drum = w.placeCharged(at(4), List.of(new PhysicalFluidTopology.Port(at(4), WEST, PassiveNetwork.PhasePort.BULK), new PhysicalFluidTopology.Port(at(4), EAST, PassiveNetwork.PhasePort.LIQUID)),
                10, 2, false, new StartingCharge(Map.of("Water", water * 997 / .018015, "Nitrogen", (10 - water) * 1e5 / (8.314462618 * 298.15)), 298.15));
        meter = pipe(5);
        w.place(6, Y, 0, Kind.PUMP, EAST, new FlowControl.Pump(.006, 500_000), null, BORE);
        pipe(7);
        long first = 0;
        int x = 8;
        for (int i = 0; i < checks; i++) {
            long pipe = pipe(x++);
            assertTrue(w.registry.installPipeValve(pipe, EAST, PhysicalFluidTopology.Cutoff.CHECK));
            assertTrue(w.unitBoundary(pipe, true));
            if (i == 0) first = pipe;
            pipe(x++);
        }
        check = first;
        valve = valve(x++, 0);
        pipe(x++);
        w.place(x, Y, 0, Kind.VOID, EAST, StorageRig.sink(), BORE);
        w.runTo(w.ledger.onlineTick() + 1);
    }

    private static PhysicalFluidTopology.Position at(int x) { return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, Y, 0); }
    private long pipe(int x) { return w.place(x, Y, 0, Kind.PIPE, EAST, BORE); }
    private long valve(int x, double flow) { return w.place(x, Y, 0, Kind.VALVE, EAST, law(FlowControl.ValveSource.MASS_FLOW, flow), null, BORE); }
    private static FlowControl.ControlValve law(FlowControl.ValveSource source, double target) {
        boolean mass = source == FlowControl.ValveSource.MASS_FLOW;
        return new FlowControl.ControlValve(source, 101_325, mass ? target : 0, mass ? 0 : target, new UUID(15, 1), 1);
    }

    private PassiveNetwork planned(PassiveNetwork graph) {
        var pipes = new ArrayList<>(graph.pipes());
        for (int e = 0; e < pipes.size(); e++) {
            var plan = plans.get(graph.reservoirs().get(pipes.get(e).first()).id());
            if (plan != null && pipes.get(e).control() instanceof FlowControl.ControlValve) pipes.set(e, pipes.get(e).withControl(plan));
        }
        return new PassiveNetwork(graph.reservoirs(), pipes, graph.scheduledTransfers());
    }

    /** Sets valve {@code id} to {@code target}, kg/s or with {@code volume} m³/s, from its network's next slice on. */
    public void set(long id, double target, boolean volume) {
        var law = law(volume ? FlowControl.ValveSource.VOLUME_FLOW : FlowControl.ValveSource.MASS_FLOW, target);
        if (!law.equals(plans.put(id, law))) w.coordinator.controlsMoved(List.of(w.registry.owner(id)));
    }

    /** Runs {@code loop} at every decision point of the engine, after its commits and before the check valves' cycles, as the control service runs. */
    public void decides(Runnable loop) { w.coordinator.controlDecisions(loop::run); }

    /** Runs {@code cycles} cadences. */
    public void run(int cycles) { w.runTo(w.ledger.onlineTick() + 100L * cycles); }
    public long tick() { return w.ledger.onlineTick(); }
    public SimulationTime time() { return w.model.time(); }
    /** The tick device {@code id}'s network shows, -1 without one. */
    public long shown(long id) { var owner = w.registry.owner(id); return owner == null ? -1 : w.coordinator.presentation(owner).clock().committedTick(); }
    public FluidWorldAuthority.InstrumentReading reading(long id) { return w.registry.pipeReading(id); }
    public IslandCoordinator.Transported transported(long id) { var owner = w.registry.owner(id); return owner == null ? null : w.coordinator.transported(owner, id).orElse(null); }
    /** The drum as {@code FluidWorldAuthority.levelRead} gives it. */
    public LevelRead level() {
        var node = w.coordinator.presentation(w.registry.owner(drum)).graph().reservoirs().stream().filter(n -> n.id() == drum).findFirst().orElseThrow();
        return new LevelRead(FluidView.State.from(node.state(), node.inventory().volume()), node.inventory().geometry());
    }

    /** As {@code FluidWorldAuthority.controlPath}. */
    public CheckPath path(long sensor, long output, long tick) { var reach = w.registry.reach(sensor, output); return reach == null ? null : w.checks.path(reach, tick); }

    /** The check valves between two devices' networks, step by step; empty where none alone lead from the one to the other. */
    public List<List<Long>> steps(long sensor, long output) { var reach = w.registry.reach(sensor, output); return reach == null ? List.of() : reach.steps(); }

    /** No hold, and every network keeps up: the one behind a check valve commits a tick after the one before it. */
    public void sound(String what) {
        w.runTo(w.ledger.onlineTick() + 2);
        w.assertKeptUp(what);
    }
}
