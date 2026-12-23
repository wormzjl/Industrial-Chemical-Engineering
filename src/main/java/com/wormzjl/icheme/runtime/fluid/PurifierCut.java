package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.purifier.GasPurifier;
import com.wormzjl.icheme.science.purifier.PurifierTable;
import java.util.*;
import java.util.function.LongFunction;
import org.jetbrains.annotations.Nullable;

/**
 * A gas purifier unit's line side (batch 2026-12-23-test-world-hydroprocessing, PG): the adsorber set, which stands for an amine absorber
 * and a pressure swing unit ({@link GasPurifier}). It holds no fluid and is no node of any island; each of its three nozzles ends its line
 * at a boundary node with an account behind it:
 * <ul>
 * <li>FEED, the inlet: a void at the product's set pressure and the {@link GasPurifier#PRESSURE_DROP} over it;</li>
 * <li>PRODUCT: a generator at the set pressure;</li>
 * <li>REGENERATION_OUTLET, the off gas: a generator at {@link PurifierTable#offGasPressure}.</li>
 * </ul>
 * The cycle ({@link PurifierOperation}) splits the whole feed account into the two outlets'. The feed's valve is what holds them: it opens
 * by {@link #OPENING} a cycle while both lines take what they are given, and holds the fuller account at {@link #HELD} cycles of what its
 * line takes where one takes less ({@link #intake}). So a compressor that takes less than the unit gives throttles the feed, the vessel
 * the gas comes from rises, and the purge valve there opens.
 */
public final class PurifierCut extends LoggedUnitCut<PurifierCut.Nozzle, PurifierUnit.Entry, PurifierUnit> {
    /** A nozzle of a purifier, in its accounts' order, by the role of the shape's nozzle: the first, second and third {@code BULK} port. */
    public enum Nozzle implements UnitPorts.Nozzle {
        FEED(true), PRODUCT(false), REGENERATION_OUTLET(false);
        private final UnitPorts.Place place;

        Nozzle(boolean inlet) {
            place = new UnitPorts.Place(PassiveNetwork.PhasePort.BULK, ordinal(), inlet);
        }

        @Override public UnitPorts.Place place() {
            return place;
        }

        /** The nozzle of the {@code index}-th declared port of class {@code port}, or null. */
        public static Nozzle of(PassiveNetwork.PhasePort port, int index) {
            return UnitPorts.of(values(), port, index);
        }
    }

    /** The feed's valve asks at most this many times what the last cycle brought, and at least this much where that is less, kg/s: it opens over some cycles, as a valve does. */
    static final double OPENING = 2, FIRST = .01;
    /** An outlet's line takes what it is given where it took at least this share of it. */
    static final double TAKEN = .98;
    /** The cycles of its line's flow an outlet's account is held at after a credit, over the {@link #MOST_HELD} at which the outlet offers more than that; and the cycles over which it is brought there. */
    static final double HELD = 3, RETURN = 4;

    static final UnitPorts.Kind<Nozzle> KIND = new UnitPorts.Kind<>("purifier", List.of(Nozzle.values()), PurifierCut::cut, PurifierCut::pressure, null);

    /** The compiled node of purifier {@code unit}'s {@code nozzle}: its line's end ({@code far}). */
    public static long identity(long unit, Nozzle nozzle, boolean far) {
        return KIND.identity(unit, nozzle, far);
    }

    /** The port node {@code node} names read as a purifier's, or null for a node that is no unit's port (the caller checks the unit is a purifier). */
    public static UnitPorts.Port<Nozzle> port(long node) {
        return KIND.port(node);
    }

    /** Whether {@code r} is a purifier unit. */
    public static boolean cut(WorldTopologyLedger.@Nullable Registration r) {
        return r != null && r.device().kind() == TopologyCompiler.Kind.RESERVOIR && r.spec().purifier() != null;
    }

    /** Whether unit {@code id} of {@code topology} is a purifier: registered as one, or holding a purifier unit's facts. */
    static boolean purifier(WorldTopologyLedger topology, long id) {
        return cut(topology.active().get(id)) || topology.purifier(id) != null;
    }

    /** The pressure each port node of a purifier with {@code spec} stands at, Pa; the ambient for every one while it has no set (it then takes nothing). */
    static double pressure(FluidDeviceSpec spec, Nozzle nozzle) {
        double set = spec.purifier() == null ? 0 : spec.purifier().productSet();
        if (!(set > 0)) return DesalterCut.NO_SET;
        return switch (nozzle) {
            case FEED -> set + GasPurifier.PRESSURE_DROP;
            case PRODUCT -> set;
            case REGENERATION_OUTLET -> PurifierTable.offGasPressure(set);
        };
    }

    /** The port nodes' states of every purifier unit among {@code records} ({@link UnitPorts.Kind#boundaries}). */
    static void boundaries(Collection<WorldTopologyLedger.Registration> records, Map<Long, PassiveNetwork.Reservoir> stock, FluidThermodynamics model) {
        KIND.boundaries(records, stock, model);
    }

    private final PurifierOperation operation;

    public PurifierCut(WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        super(KIND, new Ledger<PurifierUnit>(topology::purifier, topology::purifier, topology::purifiers, topology::removePurifier), topology, coordinator, owner, world);
        operation = new PurifierOperation(this, topology, coordinator, owner, world);
    }

    /** The unit cycles. */
    @Override public PurifierOperation operation() {
        return operation;
    }

    @Override boolean holds(long unit) {
        return purifier(topology, unit);
    }

    @Override PurifierUnit empty(long unit) {
        return PurifierUnit.empty(unit, axis.size());
    }

    @Override PurifierUnit.Entry entry(Nozzle nozzle, long start, long end, boolean arrival, Contents c) {
        return new PurifierUnit.Entry(nozzle, start, end, arrival, c.moles(), c.energy(), c.solids(), c.tags() == null ? null : AccountTags.of(c.tags(), null, tags), mass(c.moles()));
    }

    /** Nothing: a purifier makes no compound. */
    @Override Collection<String> always() {
        return List.of();
    }

    // ---------------- the feed's valve ----------------

    @Override double intake(UnitPorts.Port<Nozzle> p, WorldTopologyLedger.Registration r, long cycle) {
        if (!cut(r) || !(r.spec().purifier().productSet() > 0)) return 0;
        double brought = flow(p, cycle, true), most = Math.max(FIRST, OPENING * brought);
        double taken = flow(p, cycle, false);
        for (var outlet : List.of(Nozzle.PRODUCT, Nozzle.REGENERATION_OUTLET)) most = Math.min(most, allowed(portOf(p.unit(), outlet), cycle, taken));
        // A unit whose table was refused takes nothing from its account: the account's own room then closes the valve.
        return Math.max(0, most) * room(p.unit(), p.nozzle(), cycle);
    }

    /**
     * The feed outlet {@code p} allows from the cycle at {@code t} on, kg/s, {@code taken} being what the feed's account gave that cycle,
     * kg/s; no bound where its line took all it was given over the last cycle. Else its line takes less than the unit makes: the feed that makes
     * what it takes, and brings its account to {@link #HELD} cycles of that.
     */
    private double allowed(UnitPorts.Port<Nozzle> p, long t, double taken) {
        double seconds = time.seconds(CYCLE_TICKS), held = massAsOf(p.unit(), p.nozzle(), t);
        var before = lastCredit(p, t - 1);
        double offered = outletRate(massAsOf(p.unit(), p.nozzle(), t - CYCLE_TICKS), before == null ? 0 : before.mass() / seconds), gave = flow(p, t, false);
        if (!(held > TRACE_KG) || !(offered > 0) || gave >= TAKEN * offered) return Double.POSITIVE_INFINITY;
        double made = flow(p, t, true), share = taken > 0 && made > 0 ? made / taken : 1;
        return (gave + (HELD * seconds * gave - held) / (RETURN * seconds)) / share;
    }

    /**
     * Account {@code p}'s flow over the cycle that ends at {@code t}, kg/s: what its line brought ({@code arrival}) an inlet or the cycle at
     * {@code t} took from it; what the cycle at {@code t} credited ({@code arrival}) an outlet or its line took.
     */
    private double flow(UnitPorts.Port<Nozzle> p, long t, boolean arrival) {
        double kg = 0;
        if (p.generator() != arrival) kg = span(p, t, arrival);
        else {
            var log = log(p.unit(), p.nozzle());
            if (log != null) for (var e : log) if (e.arrival() == arrival && e.start() == e.end() && e.end() == t) kg += e.mass();
        }
        return kg / time.seconds(CYCLE_TICKS);
    }

    /** What the line of {@code p} booked over the cycle that ends at {@code t}, kg, each span by its share inside it. */
    private double span(UnitPorts.Port<Nozzle> p, long t, boolean arrival) {
        var log = log(p.unit(), p.nozzle());
        double kg = 0;
        if (log != null) for (var e : log) {
            if (e.arrival() != arrival || e.end() == e.start()) continue;
            long overlap = Math.min(e.end(), t) - Math.max(e.start(), t - CYCLE_TICKS);
            if (overlap > 0) kg += e.mass() * overlap / (double) (e.end() - e.start());
        }
        return kg;
    }
}
