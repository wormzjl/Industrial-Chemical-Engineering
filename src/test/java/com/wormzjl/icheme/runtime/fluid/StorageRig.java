package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A storage tank in a test world (batch 2026-12-25-amine-absorption): 2 m across and full at 2 m, 6.28 m³, its shell's top a metre above, its floor at
 * block 64. Its two inlets are to the west and the south, its two outlets to the east and the north, its overflow two blocks up to the north. Each line is
 * four blocks: a pipe, a valve, a pipe and its end.
 */
final class StorageRig {
    static final int Y = 64, CYCLE = HoldupCycles.CYCLE_TICKS;
    static final double BORE = .1, FOOTPRINT = Math.PI;
    static final VesselGeometry TANK = VesselGeometry.round(VesselGeometry.Form.CYLINDER, 2, 2, 0, 0);
    /** Under the tank's atmosphere: what its outlets' lines end at, Pa. */
    static final double BELOW = 95_000;
    private static final PhysicalFluidTopology.Direction NORTH = PhysicalFluidTopology.Direction.NORTH, SOUTH = PhysicalFluidTopology.Direction.SOUTH, EAST = PhysicalFluidTopology.Direction.EAST,
            WEST = PhysicalFluidTopology.Direction.WEST;
    static final List<PhysicalFluidTopology.Port> PORTS = List.of(
            new PhysicalFluidTopology.Port(at(0, Y, 0), WEST, PassiveNetwork.PhasePort.BULK), new PhysicalFluidTopology.Port(at(0, Y, 0), SOUTH, PassiveNetwork.PhasePort.BULK),
            new PhysicalFluidTopology.Port(at(0, Y, 0), EAST, PassiveNetwork.PhasePort.LIQUID), new PhysicalFluidTopology.Port(at(0, Y, 0), NORTH, PassiveNetwork.PhasePort.LIQUID),
            new PhysicalFluidTopology.Port(at(0, Y + 2, 0), NORTH, PassiveNetwork.PhasePort.OVERFLOW));

    final EventPathWorld w;
    final long id;
    final ReactorWorldClosureTest.Booked booked;

    /** A tank holding {@code water} mol of water at 298.15 K, 0 for an empty one. */
    StorageRig(double water) {
        this(water > 0 ? new StartingCharge(Map.of("Water", water), 298.15) : null);
    }

    StorageRig(StartingCharge charge) {
        w = new EventPathWorld();
        w.storages();
        w.runTo(100);
        id = w.placeStorage(at(0, Y, 0), PORTS, TANK, charge);
        w.runTo(w.ledger.onlineTick() + 20);
        booked = new ReactorWorldClosureTest.Booked(w, id) {
            @Override UnitPorts.Port<?> port(long node) {
                return StorageCut.KIND.port(node);
            }
        };
        w.coordinator.ports(IslandCoordinator.Ports.both(IslandCoordinator.Ports.both(w.cut, w.storages), booked));
    }

    static PhysicalFluidTopology.Position at(int x, int y, int z) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, y, z);
    }

    // ---- lines ----

    private static FlowControl.ControlValve meter(double kg, long sensor) {
        return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, kg, new UUID(8, sensor), 1);
    }

    /** {@code spec} metered to the west inlet at {@code kg} kg/s. */
    void feed(FluidDeviceSpec spec, double kg) {
        w.place(-1, Y, 0, Kind.PIPE, EAST, BORE);
        w.place(-2, Y, 0, Kind.VALVE, EAST, meter(kg, 1), null, BORE);
        w.place(-3, Y, 0, Kind.PIPE, EAST, BORE);
        w.place(-4, Y, 0, Kind.GENERATOR, EAST, spec, BORE);
    }

    /** The south inlet's feed, as {@link #feed}. */
    void second(FluidDeviceSpec spec, double kg) {
        w.place(0, Y, 1, Kind.PIPE, NORTH, BORE);
        w.place(0, Y, 2, Kind.VALVE, NORTH, meter(kg, 2), null, BORE);
        w.place(0, Y, 3, Kind.PIPE, NORTH, BORE);
        w.place(0, Y, 4, Kind.GENERATOR, NORTH, spec, BORE);
    }

    /** The east outlet, drawn at {@code kg} kg/s. */
    void draw(double kg) {
        w.place(1, Y, 0, Kind.PIPE, EAST, BORE);
        w.place(2, Y, 0, Kind.VALVE, EAST, meter(kg, 3), null, BORE);
        w.place(3, Y, 0, Kind.PIPE, EAST, BORE);
        w.place(4, Y, 0, Kind.VOID, EAST, sink(), BORE);
    }

    /** The north outlet, drawn at {@code kg} kg/s; its valve's identity. */
    long drawNorth(double kg) {
        w.place(0, Y, -1, Kind.PIPE, NORTH, BORE);
        long valve = w.place(0, Y, -2, Kind.VALVE, NORTH, meter(kg, 4), null, BORE);
        w.place(0, Y, -3, Kind.PIPE, NORTH, BORE);
        w.place(0, Y, -4, Kind.VOID, NORTH, sink(), BORE);
        return valve;
    }

    /** A pump of 0.01 m³/s on the east outlet ({@code north}: on the north one). */
    void pump(boolean north) {
        var out = north ? NORTH : EAST;
        for (int k = 1; k <= 4; k++) {
            int x = north ? 0 : k, z = north ? -k : 0;
            if (k == 4) w.place(x, Y, z, Kind.VOID, out, sink(), BORE);
            else w.place(x, Y, z, k == 2 ? Kind.PUMP : Kind.PIPE, out, BORE);
        }
    }

    /** The overflow's line. */
    void overflow() {
        w.place(0, Y + 2, -1, Kind.PIPE, NORTH, BORE);
        w.place(0, Y + 2, -2, Kind.VOID, NORTH, sink(), BORE);
    }

    static FluidDeviceSpec sink() {
        return new FluidDeviceSpec(1, 298.15, BELOW, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition());
    }

    /** Water at 298.15 K and 1.5 bar with {@code nitrogen} mol of it a mole. */
    static FluidDeviceSpec water(double nitrogen) {
        var axis = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition();
        double[] n = new double[axis.length];
        for (int c = 0; c < axis.length; c++) if (axis[c] == 1) n[c] = nitrogen;
        n[n.length - 1] = 1 - nitrogen;
        return new FluidDeviceSpec(1, 298.15, 150_000, n);
    }

    // ---- reads ----

    void cycles(int n) {
        w.runTo(w.ledger.onlineTick() + (long) n * CYCLE);
    }

    StorageUnit unit() {
        return w.storages.unit(id);
    }

    StorageOperation operation() {
        return w.storages.operation();
    }

    Long island(StorageCut.Nozzle nozzle) {
        return w.registry.portOwner(StorageCut.identity(id, nozzle, true));
    }

    /** What the tank holds, kg. */
    double mass() {
        return mass(unit().contents());
    }

    double mass(DesalterUnit.Held held) {
        double kg = held.solids().massKg();
        var n = held.account().moles();
        for (int i = 0; i < n.length; i++) kg += n[i] * w.model.molecularWeights()[i];
        return kg;
    }

    /** What the nozzles passed since the last {@link #closes}, net into the tank, kg. */
    double net() {
        double kg = 0;
        for (int i = 0; i < booked.moles.length; i++) kg += booked.moles[i] * w.model.molecularWeights()[i];
        return kg;
    }

    /** The volume of its liquid as its table states it, m³. */
    double liquid() {
        var s = operation().shown(id, TANK.capacity()).state();
        return s.phaseVolumes()[0] + s.phaseVolumes()[1];
    }

    // ---- the closure ----

    /** Each component, the energy, then each tag's sum. */
    private double[] sums(double[] moles, double energy, java.util.function.ToDoubleFunction<Integer> tag) {
        int n = moles.length, q = w.model.tagModel().tagCount();
        var out = new double[n + 1 + q];
        System.arraycopy(moles, 0, out, 0, n);
        out[n] = energy;
        for (int t = 0; t < q; t++) out[n + 1 + t] = tag.applyAsDouble(t);
        return out;
    }

    private double[] holds() {
        var h = unit().contents();
        var model = w.model.tagModel();
        TagSet set = h.tags() == null ? model.defaults(h.account().moles()) : AccountTags.onAxis(h.tags(), model);
        return sums(h.account().moles(), h.account().energy(), set::total);
    }

    private double[] gone() {
        var s = w.ledger.snapshot();
        var made = s.constructed().moles();
        var moles = s.destroyed().moles();
        for (int i = 0; i < moles.length; i++) moles[i] -= made[i];
        var tags = w.model.tagModel().tags();
        return sums(moles, s.destroyed().totalEnergy() - s.constructed().totalEnergy(),
                t -> s.destroyed().tagMasses().getOrDefault(tags.get(t).id(), 0.) - s.constructed().tagMasses().getOrDefault(tags.get(t).id(), 0.));
    }

    /**
     * Over {@code run}, what the lines brought less what they took is what the tank gained and what left the world by its cycle, less what its water's
     * chemistry made: every component, the energy and every tag, to 1e-11 of what passed.
     */
    void closes(Runnable run, String label) {
        java.util.Arrays.fill(booked.moles, 0);
        booked.energy = booked.gross = booked.grossMoles = 0;
        for (var row : booked.tags) java.util.Arrays.fill(row, 0);
        double[] held = holds(), out = gone();
        run.run();
        double[] now = holds(), left = gone();
        int n = booked.moles.length;
        double moles = 0, tags = 0, scale = booked.grossMoles;
        for (double x : held) scale = Math.max(scale, Math.abs(x) * 1e-3);
        for (int i = 0; i < n; i++) moles = Math.max(moles, Math.abs(now[i] - held[i] + left[i] - out[i] - booked.moles[i]));
        double joules = Math.max(booked.gross, Math.max(Math.abs(held[n]), Math.abs(out[n]))), energy = Math.abs(now[n] - held[n] + left[n] - out[n] - booked.energy);
        for (int t = 0; t < booked.tags.length; t++) {
            double brought = 0;
            for (double x : booked.tags[t]) brought += x;
            tags = Math.max(tags, Math.abs(now[n + 1 + t] - held[n + 1 + t] + left[n + 1 + t] - out[n + 1 + t] - brought));
        }
        System.out.println("STORAGE_CLOSURE " + label + " moles=" + moles + " of " + booked.grossMoles + ", energy=" + energy + " of " + joules + " J, tags=" + tags + " kg");
        assertTrue(moles <= 1e-11 * scale, label + ": the components close: " + moles + " of " + scale);
        assertTrue(energy <= 1e-11 * joules, label + ": the energy closes: " + energy + " of " + joules);
        assertTrue(tags <= 1e-11 * scale, label + ": the tags close: " + tags);
    }

    void sound(String label) {
        for (var nozzle : StorageCut.Nozzle.values()) if (island(nozzle) != null && !w.held.isEmpty()) System.out.println("STORAGE_LINE " + nozzle + " " + w.describe(island(nozzle)));
        assertTrue(w.held.isEmpty(), label + ": no held island: " + w.held);
        unhurt(label);
    }

    /** No outlet gave what the tank did not hold, whatever its lines do. */
    void unhurt(String label) {
        assertEquals(0, w.storages.overdrawn(), label + ": no account overdrawn");
        assertEquals(0, w.storages.clamped(), 1e-9, label + ": no account clamped");
        for (double x : unit().contents().account().moles()) assertTrue(x >= 0, label + ": no compound below none");
    }

    // ---- saves ----

    /** This world saved with its state and loaded. */
    EventPathWorld loaded() {
        // A save brings the lines at rest up to its tick first, and what they passed to the tank with them.
        var entries = w.entries();
        byte[] bytes = FluidCheckpointCodec.encodeTopology(w.ledger.snapshot());
        var saved = FluidCheckpointCodec.decodeTopology(bytes, w.ledger.onlineTick(), key -> w.model);
        org.junit.jupiter.api.Assertions.assertArrayEquals(bytes, FluidCheckpointCodec.encodeTopology(saved), "what is read is what was written, to the bit");
        var next = new EventPathWorld(1, saved, entries);
        next.storages();
        return next;
    }

    /** This world loaded on its facts alone. */
    EventPathWorld onFacts() {
        var store = FluidCheckpointStore.memory();
        store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(w.entries()), Optional.of(w.ledger.snapshot()), w.ledger.onlineTick(), key -> key.on(w.model)));
        var core = store.image().core().copy();
        core.putInt("StateFormat", FluidCheckpointCodec.VERSION + 1);
        CheckpointImages.reseal(core);
        var read = FluidCheckpointStore.memory(new FluidCheckpointCodec.Image(core, store.image().packs())).load(core, key -> key.on(w.model), EventPathWorld.CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS, read.route(), read.reason());
        var next = new EventPathWorld(1, read.world().orElseThrow(), read.checkpoint().islands());
        next.storages();
        return next;
    }

    /** Edits what stands at {@code pos} and runs until the edit has applied. */
    void edit(PhysicalFluidTopology.Position pos, java.util.function.UnaryOperator<WorldTopologyLedger.Registration> change) {
        var was = w.registry.at(pos).orElseThrow();
        var edits = new ArrayList<WorldTopologyLedger.Edit>();
        edits.add(new WorldTopologyLedger.Edit(was.device().id(), change.apply(was)));
        w.registry.submit(edits, w.ledger.nextIdentity(), null);
        w.runTo(w.ledger.onlineTick() + CYCLE);
    }
}
