package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;
import org.jetbrains.annotations.Nullable;

/**
 * The line side of a storage tank (batch 2026-12-25-amine-absorption, {@code STORAGE_CUT_PLAN.md} section 2): a floating-roof tank is no node of any
 * island, and each of its nozzles ends its line. Its contents are every nozzle's account:
 * <ul>
 * <li>an inlet is a void under the liquid's head, whose valve stands wide open: an open tank refuses its line nothing, and one too full overflows and
 * then spills;</li>
 * <li>an outlet is a generator under that head with what its foot draws, as much as the last cycle left it ({@link StorageOperation}). Its valve stands
 * wide open too, so the line and its pump set the flow; a dry one is shut;</li>
 * <li>the overflow gives what stands over the fill height.</li>
 * </ul>
 */
public final class StorageCut extends LoggedUnitCut<StorageCut.Nozzle, StorageUnit.Entry, StorageUnit> {
    /** A nozzle of a tank, in its slots' order: the inlets by the shape's {@code FEED} nozzles, the outlets by its {@code LIQUID_OUTLET} ones, each in the design's order; a small tank has the first two of each. */
    public enum Nozzle implements UnitPorts.Nozzle {
        INLET_1(PassiveNetwork.PhasePort.BULK, 0, true), INLET_2(PassiveNetwork.PhasePort.BULK, 1, true), INLET_3(PassiveNetwork.PhasePort.BULK, 2, true), INLET_4(PassiveNetwork.PhasePort.BULK, 3, true),
        OUTLET_1(PassiveNetwork.PhasePort.LIQUID, 0, false), OUTLET_2(PassiveNetwork.PhasePort.LIQUID, 1, false), OUTLET_3(PassiveNetwork.PhasePort.LIQUID, 2, false), OUTLET_4(PassiveNetwork.PhasePort.LIQUID, 3, false),
        OVERFLOW(PassiveNetwork.PhasePort.OVERFLOW, 0, false);
        private final UnitPorts.Place place;

        Nozzle(PassiveNetwork.PhasePort port, int index, boolean inlet) {
            place = new UnitPorts.Place(port, index, inlet);
        }

        @Override public UnitPorts.Place place() {
            return place;
        }

        /** The nozzle of the {@code index}-th declared port of class {@code port}, or null. */
        public static Nozzle of(PassiveNetwork.PhasePort port, int index) {
            return UnitPorts.of(values(), port, index);
        }
    }

    /**
     * The share of its allotment an outlet's plan offers. Its valve stands wide open, so its generator must stand through what the contents move from
     * cycle to cycle ({@code PassiveStepSolver.stands}): a makeup may stand off by the valves' deadband where the account covers the difference, which
     * twice the deadband left over does whatever the line takes.
     */
    static final double OFFERED = 1 - 2 * DEADBAND;

    static final UnitPorts.Kind<Nozzle> KIND = new UnitPorts.Kind<>("storage", List.of(Nozzle.values()), StorageCut::cut, (spec, nozzle) -> DesalterCut.NO_SET, null);

    /** The compiled node of tank {@code unit}'s {@code nozzle}: its line's end ({@code far}). */
    public static long identity(long unit, Nozzle nozzle, boolean far) {
        return KIND.identity(unit, nozzle, far);
    }

    /** Whether {@code r} is a storage unit. */
    public static boolean cut(WorldTopologyLedger.@Nullable Registration r) {
        return r != null && r.device().kind() == TopologyCompiler.Kind.RESERVOIR && r.spec().storage();
    }

    /** Whether unit {@code id} of {@code topology} is a storage tank: registered as one, or holding a tank unit's facts. */
    static boolean storage(WorldTopologyLedger topology, long id) {
        return cut(topology.active().get(id)) || topology.storage(id) != null;
    }

    /** The port nodes' states of every tank among {@code records} ({@link UnitPorts.Kind#boundaries}): the ambient, until the first plan states the tank's own pressure there. */
    static void boundaries(Collection<WorldTopologyLedger.Registration> records, Map<Long, PassiveNetwork.Reservoir> stock, FluidThermodynamics model) {
        KIND.boundaries(records, stock, model);
    }

    private final StorageOperation operation;

    public StorageCut(WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        super(KIND, new Ledger<StorageUnit>(topology::storage, topology::storage, topology::storages, topology::removeStorage), topology, coordinator, owner, world);
        operation = new StorageOperation(this, topology, coordinator, world);
    }

    /** The unit cycles. */
    @Override public StorageOperation operation() {
        return operation;
    }

    @Override boolean holds(long unit) {
        return storage(topology, unit);
    }

    @Override StorageUnit empty(long unit) {
        return StorageUnit.empty(unit, axis.size());
    }

    @Override StorageUnit.Entry entry(Nozzle nozzle, long start, long end, boolean arrival, Contents c) {
        return new StorageUnit.Entry(nozzle, start, end, arrival, mass(c.moles()));
    }

    /** Water: a tank is wet. */
    @Override Collection<String> always() {
        return List.of(CubicPhaseEvaluator.WATER);
    }

    /** What an outlet may give now, and all the contents for an inlet: the plans read no earlier tick, for nothing leaves a tank but by its outlets' own allotments. */
    @Override Contents asOf(long unit, Nozzle nozzle, long t) {
        var u = unit(unit);
        return contents(nozzle.inlet() || u.state() == null ? u.contents() : u.state().allotted().get(nozzle.ordinal()));
    }

    /**
     * A held network is run past at once, where every other unit waits for one that is still retried: the tank's contents are the account of all its
     * nozzles, so a held line only books nothing at its own, and its stop would stop every other line on the tank. What a held outlet may still give stays
     * set aside for it ({@link StorageOperation}), so what it books late the contents still hold.
     */
    @Override boolean through(long island, long tick) {
        return coordinator.held(island) || super.through(island, tick);
    }

    // ---------------- the nozzles' plans ----------------

    /** The most a line brings: an open tank refuses it nothing. */
    @Override double intake(UnitPorts.Port<Nozzle> p, WorldTopologyLedger.Registration r, long cycle) {
        return cut(r) ? ReactorCut.MOST_INTAKE : 0;
    }

    @Override double inletPressure(UnitPorts.Port<Nozzle> p, WorldTopologyLedger.Registration r, PassiveNetwork.Reservoir node) {
        return cut(r) ? stepped(node, operation.pressure(p.unit(), p.nozzle(), r)) : Double.NaN;
    }

    /** What the last cycle left outlet {@code p}, less what it gave since: at its makeup, at the most the slice may take of it. */
    @Override PortPlan gives(long island, PassiveNetwork.Reservoir node, UnitPorts.Port<Nozzle> p, long start, double seconds) {
        var left = asOf(p.unit(), p.nozzle(), start);
        double kg = unit(p.unit()).state() == null ? 0 : mass(left.moles()), pascal = stepped(node, operation.pressure(p.unit(), p.nozzle(), topology.active().get(p.unit())));
        if (!(kg > TRACE_KG)) return PortAccounts.idle(node, node.id()).at(pascal);
        return give(island, node, p.unit(), left, null, () -> listed(island, left), seconds, new Outflow(Math.min(ReactorCut.MOST_INTAKE, OFFERED * kg / seconds), 0), true).at(pascal);
    }

    /** Of {@code c}, the part whose compounds island {@code island} carries, at its share of the energy by mass; null for none: what an outlet gives until its island's list has grown. */
    private @Nullable Contents listed(long island, Contents c) {
        var list = coordinator.model(island).components();
        var moles = c.moles().clone();
        var off = new boolean[moles.length];
        for (int i = 0; i < moles.length; i++)
            if (moles[i] > 0 && !list.contains(axis.get(i))) {
                off[i] = true;
                moles[i] = 0;
            }
        double all = mass(c.moles()), left = mass(moles);
        if (!(left > 0)) return null;
        var tag = c.tags();
        if (tag != null) {
            var kg = tag.kg();
            for (var row : kg) for (int i = 0; i < row.length; i++) if (off[i]) row[i] = 0;
            tag = tags.adopt(kg);
        }
        return new Contents(moles, c.energy() * left / all, c.solids(), tag);
    }

    @Override void given(UnitPorts.Port<Nozzle> p, Contents out) {
        var u = unit(p.unit());
        if (u.state() == null) return;
        var left = less(asOf(p.unit(), p.nozzle(), Long.MAX_VALUE), out, 1);
        topology.storage(u.withAllotted(p.nozzle(), held(left)));
    }

    /** {@code c} as a holding. */
    DesalterUnit.Held held(Contents c) {
        return new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(c.moles(), c.energy()), c.solids(), c.tags() == null ? null : AccountTags.of(c.tags(), null, tags));
    }
}
