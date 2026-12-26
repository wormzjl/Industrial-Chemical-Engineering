package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.adsorption.AdsorbentBed;
import com.wormzjl.icheme.science.adsorption.SwingSequencer;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.util.*;
import java.util.function.LongFunction;
import org.jetbrains.annotations.Nullable;

/**
 * The line side of a pressure swing adsorber set (batches 2026-12-23-test-world-hydroprocessing, PG, and
 * 2026-12-25-pressure-swing-adsorption, W2). It is no node of any island; each of its three nozzles ends its line at a boundary
 * node with an account behind it:
 * <ul>
 * <li>FEED, the inlet: a void at the beds' high pressure, the product's set and the {@link AdsorbentBed#PRESSURE_DROP} over it;</li>
 * <li>PRODUCT: a generator at the set pressure;</li>
 * <li>REGENERATION_OUTLET, the tail gas: a generator at the tail pressure set.</li>
 * </ul>
 * The cycle ({@link PurifierOperation}) takes the whole feed account and credits the two outlets'. The product's account is the unit's stock, as a
 * pressure swing unit's product drum: the feed's valve makes up what the product's line took and keeps the beds' volume of it ({@link #intake}).
 * So a compressor finds gas when it starts, and one that takes less than the unit gives throttles the feed: the vessel the gas comes from
 * rises, and the purge valve there opens.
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

    /**
     * The least stock of an outlet, in cycles of what its line takes ({@link #intake}). What a line takes in one cycle the feed brings in the next, and
     * that cycle's end credits it: two cycles go by, and an account under {@link #LEAST_HELD} cycles gives less than its credit.
     */
    static final double COVERED = 3;
    /** The temperature the product that fills the beds is counted at, K. */
    static final double STOCK_KELVIN = 298.15;
    /** The cycles over which the feed brings an outlet's stock back to its size. */
    static final double RETURN = 4;
    /** The share of the stock within which it stands: the feed then brings what the line takes, and nothing where that is nothing. */
    static final double STANDS = 1e-3;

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
            case FEED -> set + AdsorbentBed.PRESSURE_DROP;
            case PRODUCT -> set;
            case REGENERATION_OUTLET -> spec.purifier().tailSet();
        };
    }

    /** The port nodes' states of every purifier unit among {@code records} ({@link UnitPorts.Kind#boundaries}). */
    static void boundaries(Collection<WorldTopologyLedger.Registration> records, Map<Long, PassiveNetwork.Reservoir> stock, FluidThermodynamics model) {
        KIND.boundaries(records, stock, model);
    }

    /**
     * A control program's plans for a set (batch 2026-12-25-pressure-swing-adsorption, W3), NaN for none: a bed's time on feed, s; the feed of a
     * step, bed volumes; the purge ratio; whether the sequencer runs, 1 or 0. The stored settings never change.
     */
    public interface Plans {
        double stepTime(long id);

        double stepFeed(long id);

        double purge(long id);

        double run(long id);
    }

    private static final Plans NO_PLANS = new Plans() {
        @Override public double stepTime(long id) {
            return Double.NaN;
        }

        @Override public double stepFeed(long id) {
            return Double.NaN;
        }

        @Override public double purge(long id) {
            return Double.NaN;
        }

        @Override public double run(long id) {
            return Double.NaN;
        }
    };

    private final PurifierOperation operation;
    private Plans controlPlans = NO_PLANS;

    public PurifierCut(WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        super(KIND, new Ledger<PurifierUnit>(topology::purifier, topology::purifier, topology::purifiers, topology::removePurifier), topology, coordinator, owner, world);
        operation = new PurifierOperation(this, topology, coordinator, owner, world);
    }

    /** Where the sequencer reads its controllers' plans ({@code FluidWorldAuthority}: the ADSORBER handles). */
    public void controlPlans(Plans plans) {
        controlPlans = Objects.requireNonNull(plans);
    }

    /** What controllers hold of set {@code id}, each plan within its setting's range; null where they hold nothing. */
    FluidView.@Nullable PurifierHeld held(long id) {
        double time = controlPlans.stepTime(id), feed = controlPlans.stepFeed(id), purge = controlPlans.purge(id), run = controlPlans.run(id);
        if (Double.isNaN(time) && Double.isNaN(feed) && Double.isNaN(purge) && Double.isNaN(run)) return null;
        return new FluidView.PurifierHeld(Double.isNaN(time) ? null : (Double) Math.clamp(time, SwingSequencer.SHORTEST_STEP, SwingSequencer.LONGEST_STEP),
                Double.isNaN(feed) ? null : (Double) Math.clamp(feed, FluidDeviceSpec.Purifier.LEAST_FEED_VOLUMES, FluidDeviceSpec.Purifier.MOST_FEED_VOLUMES),
                Double.isNaN(purge) ? null : (Double) Math.clamp(purge, 0, FluidDeviceSpec.Purifier.MOST_PURGE), Double.isNaN(run) ? null : (Boolean) (run != 0));
    }

    /** {@code stored}, set {@code id}'s settings, with what controllers hold in their place. */
    FluidDeviceSpec.Purifier planned(long id, FluidDeviceSpec.Purifier stored) {
        var h = held(id);
        return h == null ? stored : new FluidDeviceSpec.Purifier(stored.productSet(), stored.tailSet(), stored.stepMode(), h.adsorptionSeconds() == null ? stored.adsorptionSeconds() : h.adsorptionSeconds(),
                h.feedVolumes() == null ? stored.feedVolumes() : h.feedVolumes(), h.purge() == null ? stored.purge() : h.purge(), stored.equalizations(), h.run() == null ? stored.run() : h.run());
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

    /** The logs the line side keeps of {@code unit}'s accounts (the memory test's read). */
    List<Object> kept(long unit) {
        var out = new ArrayList<Object>();
        for (var n : Nozzle.values()) {
            var log = log(unit, n);
            if (log != null) out.add(log);
        }
        return out;
    }

    /** Nothing: a purifier makes no compound. */
    @Override Collection<String> always() {
        return List.of();
    }

    // ---------------- the feed's valve ----------------

    /** What a unit that runs asks for ({@link #wanted}), at most the feed that lifts its beds' pellets; nothing for one that is shut. */
    @Override double intake(UnitPorts.Port<Nozzle> p, WorldTopologyLedger.Registration r, long cycle) {
        return cut(r) && operation.runs(p.unit()) ? Math.min(wanted(p.unit(), r.spec(), cycle), operation.liftingFeed(p.unit())) : 0;
    }

    /**
     * The feed, kg/s, that makes what each outlet's line took over the cycle that ends at {@code cycle} and brings that outlet's stock back
     * to its size: the least of the two, so an outlet that backs up holds it. A unit that makes no product to speak of asks for the stock
     * as feed, mole for mole: a new one fills its beds, and its tail gas is what bounds it.
     */
    double wanted(long unit, FluidDeviceSpec spec, long cycle) {
        double share = operation.productShare(unit), made = share >= LEAST_SHARE ? share : 1;
        // A bed's volume of product, and the tail gas of the same feed.
        double feed = made < 1 ? filled(spec, weight(asOf(unit, Nozzle.PRODUCT, cycle).moles())) / made : filled(spec, operation.feedWeight(unit));
        double most = making(portOf(unit, Nozzle.PRODUCT), cycle, feed, made);
        if (share < 1) most = Math.min(most, making(portOf(unit, Nozzle.REGENERATION_OUTLET), cycle, feed, 1 - share));
        // A unit whose bed cycle was refused takes nothing from its account: the account's own room then closes the valve.
        return Math.max(0, most) * room(unit, Nozzle.FEED, cycle);
    }

    /** The product's least share of the feed's mass that its stock is counted by. */
    private static final double LEAST_SHARE = .01;

    /** The feed, kg/s, of which outlet {@code p} gets {@code share}, that replaces what its line took and a {@link #RETURN}th of what its stock lacks: what {@code feed} kg give, at least {@link #COVERED} cycles of its line. */
    private double making(UnitPorts.Port<Nozzle> p, long cycle, double feed, double share) {
        double taken = flow(p, cycle, false), seconds = time.seconds(CYCLE_TICKS);
        double stock = Math.max(feed * share, COVERED * taken * seconds), lacks = stock - massAsOf(p.unit(), p.nozzle(), cycle);
        return (taken + (Math.abs(lacks) > STANDS * stock ? lacks / (RETURN * seconds) : 0)) / share;
    }

    /** What {@code moles} of gas weigh, kg/mol; hydrogen's where there are none. */
    double weight(double[] moles) {
        double held = 0;
        for (double n : moles) held += n;
        return held > 0 ? mass(moles) / held : HYDROGEN_WEIGHT;
    }

    /** The gas of {@code weight} kg/mol that fills a bed's vessel of the set {@code spec} at the product's pressure, kg. */
    private static double filled(FluidDeviceSpec spec, double weight) {
        return spec.volume() * spec.purifier().productSet() / (GAS_CONSTANT * STOCK_KELVIN) * weight;
    }

    private static final double HYDROGEN_WEIGHT = 2.016e-3, GAS_CONSTANT = 8.314462618;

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
