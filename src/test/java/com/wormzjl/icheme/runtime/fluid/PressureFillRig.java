package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.*;

/**
 * Hydrogen from a source at 160 bar through a control valve into a drum, for the control system's tests (S49 of batch 2026-12-25-amine-absorption):
 * placed blocks on the event path at the game's default time factor 4, a control cadence 20 s of process time. The drum gives a set flow. As a loop the
 * valve joins at the discharge of a compressor from the drum to a second vessel, which gives back to the drum through a narrow line.
 */
public final class PressureFillRig {
    /** The controllers' cadence, ticks, and the seconds of process time it is. */
    public static final int CADENCE = 100;
    public static final double SECONDS = 20;
    private static final UUID SENSOR = new UUID(49, 1);
    private static final double BORE = .1;

    private final EventPathWorld w;
    private final Map<Long, FlowControl.ControlValve> plans = new HashMap<>();
    /** The make-up valve, a second one on the same drum (0: none), the drum, the second vessel (0: none), the outlet valve and the pipe between the make-up valve and what it feeds. */
    public final long valve, second, drum, vessel, outlet, pipe;
    private final int z;

    public PressureFillRig(boolean loop, boolean two, boolean source, double volume) {
        w = world();
        compressor = inlet = 0;
        z = loop ? 3 : 0;
        drum = tank(4, 0, volume);
        if (source) w.place(0, 66, z, Kind.GENERATOR, EAST, hydrogen(160e5), BORE);
        else tank(0, z, 1);
        pipe(1, z);
        valve = valve(2, z, EAST, 0);
        pipe = pipe(3, z);
        if (two) {
            w.place(4, 66, 4, Kind.GENERATOR, NORTH, hydrogen(160e5), BORE);
            pipe(4, 3);
            second = valve(4, 2, NORTH, 0);
            pipe(4, 1);
        } else second = 0;
        if (loop) {
            pipe(4, 1);
            w.place(4, 66, 2, Kind.COMPRESSOR, SOUTH, new FlowControl.Compressor(.067, 3), null, BORE);
            pipe(4, 3);
            vessel = tank(4, 4, volume);
            for (int[] at : new int[][] {{5, 4}, {6, 4}, {6, 3}, {6, 2}, {6, 1}, {6, 0}, {5, 0}}) w.place(at[0], 66, at[1], Kind.PIPE, NORTH, new FlowControl.Passive(), null, .06);
        } else vessel = 0;
        pipe(4, -1);
        outlet = valve(4, -2, NORTH, 0);
        pipe(4, -3);
        w.place(4, 66, -4, Kind.VOID, NORTH, hydrogen(1e5), BORE);
    }

    /** The compressor and the second inlet's valve of {@link #suction}; 0 without. */
    public final long compressor, inlet;

    /**
     * A recycle compressor's suction: the make-up valve and a second inlet, which gives a set flow as an absorber's treated gas does, on open lines that a
     * compressor draws {@code displacement} m³/s from, to a user at 150 bar; with a drum of {@code volume} m³ on the lines, or none for 0.
     */
    public static PressureFillRig suction(double displacement, double volume) { return new PressureFillRig(displacement, volume); }

    private PressureFillRig(double displacement, double volume) {
        w = world();
        z = 0;
        w.place(0, 66, 0, Kind.GENERATOR, EAST, hydrogen(160e5), BORE);
        pipe(1, 0);
        valve = valve(2, 0, EAST, 0);
        pipe = pipe(3, 0);
        drum = volume > 0 ? tank(4, 0, volume) : pipe(4, 0);
        w.place(4, 66, 4, Kind.GENERATOR, NORTH, hydrogen(160e5), BORE);
        pipe(4, 3);
        inlet = valve(4, 2, NORTH, 0);
        pipe(4, 1);
        pipe(5, 0);
        compressor = w.place(6, 66, 0, Kind.COMPRESSOR, EAST, new FlowControl.Compressor(displacement, 3), null, BORE);
        outlet = pipe(7, 0);
        w.place(8, 66, 0, Kind.VOID, EAST, hydrogen(150e5), BORE);
        second = vessel = 0;
    }

    /** Whether the make-up enters behind the compressor, whose user takes all: the drum gets it back by the inlet alone ({@link #round}). */
    public boolean round;

    /**
     * A drum of {@code volume} m³ whose gas a compressor draws at {@code displacement} m³/s to a user at 50 bar, a reactor's port as it were; the make-up valve joins on the compressor's far side,
     * and the inlet's valve gives the drum what the test sends back.
     */
    public static PressureFillRig round(double displacement, double volume) { return new PressureFillRig(volume, new FlowControl.Compressor(displacement, 3)); }

    private PressureFillRig(double volume, FlowControl.Compressor machine) {
        w = world();
        z = 0;
        round = true;
        drum = tank(4, 0, volume);
        w.place(4, 66, 4, Kind.GENERATOR, NORTH, hydrogen(160e5), BORE);
        pipe(4, 3);
        inlet = valve(4, 2, NORTH, 0);
        pipe(4, 1);
        pipe(5, 0);
        compressor = w.place(6, 66, 0, Kind.COMPRESSOR, EAST, machine, null, BORE);
        outlet = pipe(7, 0);
        w.place(8, 66, 0, Kind.VOID, EAST, hydrogen(50e5), BORE);
        w.place(7, 66, 4, Kind.GENERATOR, NORTH, hydrogen(160e5), BORE);
        pipe(7, 3);
        valve = valve(7, 2, NORTH, 0);
        pipe = pipe(7, 1);
        second = vessel = 0;
    }

    /** Runs or stands the compressor from the island's next slice on. */
    public void run(boolean on) { running = on; w.coordinator.controlsMoved(List.of(w.registry.owner(compressor))); }
    private boolean running = true;

    /** A check valve that is a unit boundary in the pipe behind the make-up valve: what it feeds is another network from there on. */
    public PressureFillRig checked() {
        if (!w.registry.installPipeValve(pipe, EAST, PhysicalFluidTopology.Cutoff.CHECK)) throw new IllegalStateException("No check valve");
        w.unitBoundary(pipe, true);
        cadence();
        // The line behind a check valve commits a tick after the one before it: a loop reads both at one tick from here on.
        w.runTo(w.ledger.onlineTick() + 1);
        return this;
    }

    /** As {@code FluidWorldAuthority.controlPath}. */
    public CheckPath path(long sensor, long output, long tick) { var reach = w.registry.reach(sensor, output); return reach == null ? null : w.checks.path(reach, tick); }

    /** Feeds the empty vessel that stands in the source's place where it was left out. */
    public void source() {
        pipe(0, z - 1);
        w.place(0, 66, z - 2, Kind.GENERATOR, SOUTH, hydrogen(160e5), BORE);
    }

    private EventPathWorld world() {
        var made = new EventPathWorld(1, WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG), List.of(), EventPathWorld.CATALOG,
                FluidTestSupport.networkModel().withTime(new SimulationTime(4)), List.of());
        made.coordinator.controls(this::planned);
        return made;
    }
    private FluidDeviceSpec hydrogen(double pressure) { return pure("Hydrogen", 1, pressure); }
    private FluidDeviceSpec pure(String compound, double volume, double pressure) {
        double[] n = new double[w.model.components().size()];
        n[w.model.components().indexOf(compound)] = 1;
        return new FluidDeviceSpec(volume, 298.15, pressure, n);
    }
    private long tank(int x, int z, double volume) { return w.place(x, 66, z, Kind.RESERVOIR, NORTH, new FlowControl.Passive(), pure("Hydrogen", volume, 1e5), BORE); }
    private long pipe(int x, int z) { return w.place(x, 66, z, Kind.PIPE, NORTH, new FlowControl.Passive(), null, BORE); }
    private long valve(int x, int z, PhysicalFluidTopology.Direction to, double flow) { return w.place(x, 66, z, Kind.VALVE, to, law(flow), null, BORE); }
    private static FlowControl.ControlValve law(double flow) { return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, flow, SENSOR, 1); }

    private PassiveNetwork planned(PassiveNetwork graph) {
        var pipes = new ArrayList<>(graph.pipes());
        for (int e = 0; e < pipes.size(); e++) {
            var plan = plans.get(graph.reservoirs().get(pipes.get(e).first()).id());
            if (plan != null && pipes.get(e).control() instanceof FlowControl.ControlValve) pipes.set(e, pipes.get(e).withControl(plan));
            if (compressor != 0 && pipes.get(e).control() instanceof FlowControl.Compressor c) pipes.set(e, pipes.get(e).withControl(c.withEnabled(running)));
        }
        var nodes = new ArrayList<>(graph.reservoirs());
        if (taken > 0) for (int i = 0; i < nodes.size(); i++) if (nodes.get(i).id() == vessel) {
            var at = nodes.get(i);
            nodes.set(i, new PassiveNetwork.Reservoir(at.id(), at.elevation(), at.state(), at.kind(), at.inventory().withContact(solvent())));
        }
        return new PassiveNetwork(nodes, pipes, graph.scheduledTransfers());
    }

    private double taken;
    /** Makes the loop's second vessel an absorber's gas space from the island's next slice on: its solvent takes the share {@code share} of the hydrogen that comes. */
    public void absorbs(double share) { taken = share; w.coordinator.controlsMoved(List.of(w.registry.owner(vessel))); }
    private GasContact solvent() {
        var model = w.coordinator.model(w.registry.owner(vessel));
        int h = model.components().indexOf("Hydrogen");
        var kept = new double[model.components().size()];
        Arrays.fill(kept, 1);
        kept[h] = 1 - taken;
        var one = new double[kept.length];
        one[h] = 1;
        var price = new double[kept.length];
        price[h] = model.flashTP(298.15, 1000, one, () -> {}).enthalpy();
        return new GasContact(kept, new double[kept.length], price, 0);
    }

    /** Sets valve {@code id} to {@code flow}, kg/s, from the island's next slice on. */
    public void set(long id, double flow) {
        if (!law(flow).equals(plans.put(id, law(flow)))) w.coordinator.controlsMoved(List.of(w.registry.owner(id)));
    }
    /** One control cadence. */
    public void cadence() { w.runTo(w.ledger.onlineTick() + CADENCE); }
    public long tick() { return w.ledger.onlineTick(); }
    public SimulationTime time() { return w.model.time(); }
    private IslandCoordinator.Snapshot island(long id) { var owner = w.registry.owner(id); return owner == null ? null : w.coordinator.presentation(owner); }
    /** The tick device {@code id}'s island shows; -1 for none. */
    public long shown(long id) { var s = island(id); return s == null ? -1 : s.clock().committedTick(); }
    private PassiveNetwork.Reservoir node(long id) { return island(id).graph().reservoirs().stream().filter(n -> n.id() == id).findFirst().orElseThrow(); }
    public double pressure(long id) { return node(id).state().pressure(); }
    /** The gas vessel {@code id} holds, kg. */
    public double gas(long id) { return node(id).empty() ? 0 : w.coordinator.model(w.registry.owner(id)).phaseMass(node(id).state(), FluidThermodynamics.GAS); }
    public GasPocket pocket(long sensor, long valve, double measured, double set) { return w.registry.gasPocket(sensor, valve, measured, set); }
    public FluidWorldAuthority.InstrumentReading reading(long id) { return w.registry.pipeReading(id); }
    public IslandCoordinator.Transported transported(long id) { var owner = w.registry.owner(id); return owner == null ? null : w.coordinator.transported(owner, id).orElse(null); }
    /** No hold, and every island keeps up. */
    public void sound(String what) { w.assertKeptUp(what); }
}
