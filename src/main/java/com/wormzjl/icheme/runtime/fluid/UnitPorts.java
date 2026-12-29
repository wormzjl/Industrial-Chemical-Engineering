package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.NetworkReduction;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.ToDoubleBiFunction;
import java.util.function.ToDoubleFunction;

/**
 * The identities of a cut unit's port nodes (steam generation batch, plan section 8a WP3 step 1; the arithmetic moved from
 * {@link DesalterCut}). A cut unit's vessel is no node of any island: each of its valved nozzles ends its line at one fixed
 * boundary node whose identity names the unit and the nozzle's slot, sixteen slots a unit, and a fitted safety outlet at a
 * node of its own in a range apart. One identity range serves every kind of cut unit (the desalter, the boiler, the reactor, the gas purifier, the storage tank),
 * since their device identities differ; a {@link Kind} says what one kind's nozzles are and where their nodes stand. A check valve takes the first
 * two slots of its pipe's identity ({@link CheckCut}).
 */
public final class UnitPorts {
    private UnitPorts(){}
    /** The slots a unit's nozzles take: a storage tank has nine. */
    public static final int SLOTS=16;
    /** The identities of one unit's slots, two a slot. */
    private static final long SPAN=2L*SLOTS;
    /** The fewest nozzles a unit has. */
    static final int FEWEST=3;
    /** A check valve's slots: the void its upstream line ends in, and the generator its downstream line starts at. */
    static final int CHECK_INLET=0,CHECK_OUTLET=1;
    static final long BASE=Long.MIN_VALUE/128;
    static final long RELIEF_BASE=BASE/2;

    /**
     * The node of unit {@code device}'s nozzle in slot {@code slot}: its line's end ({@code far}). The unit's side
     * ({@code far} false) is no node of a unit; its identity stays reserved.
     */
    public static long identity(long device,int slot,boolean far){return BASE+SPAN*device+2L*slot+(far?0:1);}
    /** The slot of the port node {@code node} names, or -1 for any other node (a unit has only far nodes). */
    public static int slot(long node) {
        if(node<BASE+SPAN||node>=BASE/2)return -1;
        long x=node-BASE;if(x%2!=0)return -1;
        return (int)(x%SPAN)/2;
    }
    /** The unit whose port node {@code node} is, or 0 for any other node. */
    public static long device(long node){return slot(node)<0?0:(node-BASE)/SPAN;}
    /** A fitted safety outlet's boundary, separate from the unit's process accounts. */
    public static long reliefPort(long device){return RELIEF_BASE+device;}
    /** The unit owning this safety outlet boundary, or zero for another node. */
    public static long reliefOwner(long node){return node>RELIEF_BASE&&node<RELIEF_BASE/2?node-RELIEF_BASE:0;}
    /**
     * The unit's side of its safety outlet (batch 2026-12-09-boiler-revision, D4): no node, as a nozzle's unit side; its
     * identity keys what an outlet plan took (a boiler's RELIEF account), in a range of its own below the outlets'.
     */
    public static long reliefNear(long device){return RELIEF_BASE/2+device;}
    /** The unit whose process port or safety outlet {@code node} is, or zero for another node. */
    public static long owner(long node){long d=device(node);return d!=0?d:reliefOwner(node);}

    /** Where a nozzle stands on its vessel: its port class, which declared port of that class (-1: none, a safety valve's outlet), whether an inlet. */
    public record Place(PassiveNetwork.PhasePort port, int index, boolean inlet) {
    }

    /** A valved nozzle of a cut unit: an enum of its kind's, in the unit's accounts' order. */
    public interface Nozzle {
        Place place();

        int ordinal();

        default PassiveNetwork.PhasePort port() {
            return place().port();
        }

        default int index() {
            return place().index();
        }

        default boolean inlet() {
            return place().inlet();
        }

        /** Whether it is a declared nozzle, with a built-in valve at its slot; else a fitted safety valve's outlet. */
        default boolean declared() {
            return index() >= 0;
        }
    }

    /** The nozzle among {@code nozzles} of the {@code index}-th declared port of class {@code port}, or null. */
    static <N extends Nozzle> N of(N[] nozzles, PassiveNetwork.PhasePort port, int index) {
        for (var n : nozzles) if (n.declared() && n.port() == port && n.index() == index) return n;
        return null;
    }

    /** A cut unit's port node: its unit, its nozzle and its identity. */
    public record Port<N extends Nozzle>(long unit, N nozzle, long id) {
        /** Whether it gives into its line (an outlet's); else it takes from it (an inlet's). */
        public boolean generator() {
            return !nozzle.inlet();
        }
    }

    /**
     * A kind of cut unit: its name in the log, its nozzles in its accounts' order, which registrations are one, the pressure a
     * unit's port nodes stand at, Pa, and the pressure its fitted safety outlet's node stands at (null: it has none).
     */
    record Kind<N extends Nozzle>(String name, List<N> nozzles, Predicate<WorldTopologyLedger.Registration> cut, ToDoubleBiFunction<FluidDeviceSpec, N> pressure,
                                  ToDoubleFunction<FluidDeviceSpec> relief) {
        /** The compiled node of {@code unit}'s {@code nozzle}: its line's end ({@code far}), or the unit's side, which is no node and keys what a plan took. */
        long identity(long unit, N nozzle, boolean far) {
            if (nozzle.declared()) return UnitPorts.identity(unit, nozzle.ordinal(), far);
            return far ? reliefPort(unit) : reliefNear(unit);
        }

        Port<N> port(long unit, N nozzle) {
            return new Port<>(unit, nozzle, identity(unit, nozzle, true));
        }

        /** The port node {@code node} names read as this kind's, or null for a node that names none (the caller checks the unit is of this kind). */
        Port<N> port(long node) {
            int slot = slot(node);
            if (slot >= 0) return slot < nozzles.size() ? port(device(node), nozzles.get(slot)) : null;
            long unit = reliefOwner(node);
            if (unit > 0) for (var n : nozzles) if (!n.declared()) return port(unit, n);
            return null;
        }

        /**
         * The port nodes' states of every unit of this kind among {@code records}, put in {@code stock} under their identities,
         * as a buffered burner's firebox is ({@link PhysicalRegistry#addBurnerSinks}): the ambient at the node's pressure
         * ({@link NetworkReduction#ambient}, a pressure and never a fluid) at the elevation of its nozzle's cell. A generator's
         * plan restates it at every slice. A port node is the first boundary of its island (its identity is the lowest), so the
         * island's junctions are built as placeholders on it ({@code PhysicalFluidTopology}), which take what first reaches
         * them: no port's nitrogen seeds the line.
         */
        void boundaries(Collection<WorldTopologyLedger.Registration> records, Map<Long, PassiveNetwork.Reservoir> stock, FluidThermodynamics model) {
            for (var r : records) {
                if (!cut.test(r)) continue;
                var d = r.device();
                var seen = new EnumMap<PassiveNetwork.PhasePort, Integer>(PassiveNetwork.PhasePort.class);
                for (var port : d.ports()) {
                    int index = seen.merge(port.port(), 1, Integer::sum) - 1;
                    for (var n : nozzles) {
                        if (!n.declared() || n.port() != port.port() || n.index() != index) continue;
                        var p = port(d.id(), n);
                        stock.put(p.id(), new PassiveNetwork.Reservoir(p.id(), port.cell().y(), NetworkReduction.ambient(model, pressure.applyAsDouble(r.spec(), n)),
                                p.generator() ? PassiveNetwork.NodeKind.GENERATOR : PassiveNetwork.NodeKind.VOID));
                    }
                }
                var outlet = d.reliefPort();
                if (relief == null || outlet == null || !(r.spec().relief() > 0)) continue;
                long id = reliefPort(d.id());
                stock.put(id, new PassiveNetwork.Reservoir(id, outlet.cell().y(), NetworkReduction.ambient(model, relief.applyAsDouble(r.spec())), PassiveNetwork.NodeKind.GENERATOR));
            }
        }
    }
}
