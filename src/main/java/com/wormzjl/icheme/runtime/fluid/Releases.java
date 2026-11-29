package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.ShaftPlan;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.pollution.Channel;
import com.wormzjl.icheme.science.pollution.GroundField;

import com.wormzjl.icheme.science.pollution.HazardStandard;
import java.util.*;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * What the fluid network lets into the open air, as pollution releases (batch 2026-11-15-pollution-system, WP4; plan
 * sections 2, 3 and 9): read-only arithmetic on each committed or replayed span of an island, on the server thread on the
 * shaft trains' booking hook, after the flares and the chimneys. A span's boundary transfers are its own totals (a replay
 * scales its interval's by the span's share, {@code IslandCertificate.replay}); each is scaled by the span's process seconds
 * over the result's, which is 1 on a commit and on a replay. What left the network at a node is, per compound, what its
 * transfers of one kind took out net ({@code max(0, -sum)}: a boundary transfer is signed, into the island positive).
 * <ul>
 * <li>An open vessel's {@code VENT}: its gas, at its roof. Not a closed vessel's (its gas blanketing valve's vent, owner:
 * not counted for now) and not a batch still's pot (its vent and spill go to the still's head).</li>
 * <li>An open vessel's {@code SPILL}: the spill law ({@link #spill}): the volatile share of its liquid
 * ({@link HazardStandard#volatileMoles}) to the air at its foot; the rest of the liquid and its solids to the ground there
 * (batch 2026-11-18-ground-pollution).</li>
 * <li>A chimney's tip (its void's {@code EXCHANGE}): its gas and, as particulate, the solids it carries, above its top cell.</li>
 * <li>A flare's tip: while its flame holds ({@link Flares}), the combustion products only: one SO2 per sulphur atom (corrosive,
 * at SO2's reference) and soot ({@link #SOOT_YIELD} of the gas's carbon, by the flame's soot index); while it is out, its gas
 * unburnt. Above the tip's cell: the registration carries no stack height. Of the hydrocarbon liquid that reached the tip
 * (batch 2026-11-28-engine-equipment-tweaks, owner option B; {@link Flares.Liquid}): the burnt part's soot is its yield of its
 * mass, and the unburnt part, or all of it while the flame is out, falls to the flare's foot by the spill law.</li>
 * <li>A fired heater's burners, a liquid-fired still's burners (WP9 P5b: its fuel void, {@code Device.stillBurners}) and a
 * prime mover's fuel void: the fuel burns there and its flue or exhaust is no stream of
 * the network ({@code Burners#flueFlow} and {@code ShaftPlan.Kind#EXHAUST} are presentation and a coil's heat), so its SO2,
 * at the unit's cell.</li>
 * <li>A one-time {@code FLUSH} of a node's trace components: its gas, at the node. A certificate is not issued on an interval
 * that flushed ({@code IslandCertificate}), so a replay never carries one and a flush is booked once.</li>
 * <li>A cooling tower's {@code ATMOSPHERE}: what its plume carries, at its top.</li>
 * <li>A waste outfall's void ({@code EXCHANGE}, batch 2026-11-18-water-intake-outfall): the same spill law on all it
 * discharged, at its own cube: a boundary transfer carries no phase, so a compound volatile at 25 C goes whole.</li>
 * </ul>
 * What the spill law leaves on the ground is a deposit ({@link Sink#deposit}): its toxic and corrosive amounts, its
 * solids as particulate (a liquid sets them down, unlike a chimney's gas), and each compound with a hazard under the
 * channel of its larger term; never the air field. A device a blast destroys spills its liquid the same way.
 * <ul>
 * </ul>
 * The solute tags that cross the same boundaries (batch 2026-11-16-solute-reaction-system, WP9 P5; the result's
 * {@code tagBoundaries}) are no gas: what reaches the air is what burning makes of them. A tag whose record burns to sulfur
 * dioxide ({@code TagKind.burnsTo}: the sulfur tag, one SO2 per sulfur atom, 1.998 kg per kg) adds its SO2 to the formula
 * sulphur's wherever that burns: a burning flare's tip, a burner's and an engine's fuel ({@code Device.flare},
 * {@code burner}, {@code engineFuel}). A particulate tag (coke fines) that leaves with a gas, at a chimney's tip or an open
 * vessel's vent, is particulate by its mass. An ion tag stays with its water: a spill books no gas of it. A tag is a share of
 * its carrier's mass, so these are bookings in the pollution store only: no stream gains or loses mass or energy.
 * Each amount is in air-mole equivalents of its channel. Nothing is saved; no fluid fact, state or reference changes. A
 * fault here is caught and logged ({@link #booked}): it never stops the bookings after it.
 */
public final class Releases {
    /** Where a release goes: the pollution service in the world, a recorder in a test. */
    @FunctionalInterface
    public interface Sink {
        void release(PhysicalFluidTopology.Position position, Channel channel, double amount);

        /**
         * What the spill law left on the ground at {@code position} (batch 2026-11-18-ground-pollution): four channel
         * amounts in air-mole equivalents (the air ledger books each, the ground takes their sum) and the compounds. Never
         * the air. None by default.
         */
        default void deposit(PhysicalFluidTopology.Position position, double[] amounts, List<GroundField.Compound> compounds) {}
    }

    /**
     * A flare tip's flame over the span just booked: whether it holds, and its soot index, 0 to 1 ({@code Flare#soot}); of the
     * hydrocarbon liquid that reached the tip ({@link Flares.Liquid}), each compound's share of what entered the tip (world
     * axis; null for no liquid), the burnt liquid's soot yield and its unburnt share.
     */
    record Flame(boolean burns, double soot, double[] liquid, double liquidSoot, double unburnt) {
        static final Flame OUT = new Flame(false, 0);

        /** A flame with no liquid. */
        Flame(boolean burns, double soot) {
            this(burns, soot, null, 0, 0);
        }

        /** The liquid part of {@code moles} (world axis): a new array, all 0 for no liquid. */
        double[] liquidOf(double[] moles) {
            var out = new double[moles.length];
            if (liquid != null)
                for (int c = 0; c < moles.length && c < liquid.length; c++) out[c] = moles[c] * Math.clamp(liquid[c], 0, 1);
            return out;
        }
    }

    /** The flame of the flare whose tip is {@code id}, as its last booked span left it. */
    @FunctionalInterface
    interface Flames {
        Flame flame(long id);
    }

    /** The share of a flame's carbon that leaves as soot at a soot index of 1 (plan section 9). */
    public static final double SOOT_YIELD = 0.01;
    /** kg/mol of carbon. */
    public static final double CARBON_MOLAR_MASS = 0.012011;
    /** SO2's reference where the world's package has no SO2 compound: NIOSH IDLH 100 ppm, as a mole fraction. */
    public static final double SO2_REFERENCE = 100e-6;
    /** The formula columns ({@code MaterialCatalog.FORMULA_ELEMENTS}: C, H, N, O, S, Cl). */
    static final int CARBON = 0, OXYGEN = 3, SULFUR = 4;
    /** A failure is logged at its first occurrence and then once per this many. */
    static final int LOG_EVERY = 1000;
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("icheme/pollution");

    private final WorldTopologyLedger topology;
    private final List<String> axis;
    private final HazardStandard standard;
    private final double[][] formulas;
    private final double so2Reference;
    private final Flames flames;
    private final LongFunction<List<String>> islandAxis;
    private final LongFunction<com.wormzjl.icheme.science.solute.TagModel> islandTags;
    /** SO2's compound id on the world's axis (the S1 O2 compound, else {@code SulfurDioxide}): a tag that burns to it adds to the formula sulphur's SO2. */
    private final String so2Compound;
    private final Supplier<SimulationTime> time;
    private final Sink sink;
    private long failures;

    /**
     * @param axis         the world's conserved components (the network model's, water last): the order of {@code standard}
     *                     and {@code formulas}
     * @param formulas     atoms of C, H, N, O, S per molecule on {@code axis}
     * @param so2Reference SO2's corrosive reference, a mole fraction ({@link #so2Reference(double[], double[][])})
     * @param islandAxis   island {@code id}'s own compound list (its model's components), on which its transfers are stated
     * @param islandTags   island {@code id}'s tag axis (its model's), on which its tag transfers are stated; null for none
     * @param time         process time against online ticks (the coordinator's)
     */
    public Releases(WorldTopologyLedger topology, List<String> axis, HazardStandard standard, double[][] formulas, double so2Reference,
                    Flares flares, LongFunction<List<String>> islandAxis, LongFunction<com.wormzjl.icheme.science.solute.TagModel> islandTags, Supplier<SimulationTime> time, Sink sink) {
        this(topology, axis, standard, formulas, so2Reference, flames(flares), islandAxis, islandTags, time, sink);
    }

    /** Releases that read no tags. */
    Releases(WorldTopologyLedger topology, List<String> axis, HazardStandard standard, double[][] formulas, double so2Reference,
             Flames flames, LongFunction<List<String>> islandAxis, Supplier<SimulationTime> time, Sink sink) {
        this(topology, axis, standard, formulas, so2Reference, flames, islandAxis, id -> null, time, sink);
    }

    Releases(WorldTopologyLedger topology, List<String> axis, HazardStandard standard, double[][] formulas, double so2Reference,
             Flames flames, LongFunction<List<String>> islandAxis, LongFunction<com.wormzjl.icheme.science.solute.TagModel> islandTags, Supplier<SimulationTime> time, Sink sink) {
        this.topology = Objects.requireNonNull(topology);
        this.axis = List.copyOf(axis);
        this.standard = Objects.requireNonNull(standard);
        if (standard.size() != this.axis.size() || formulas.length != this.axis.size())
            throw new IllegalArgumentException("Releases: the hazard standard, the formulas and the components disagree");
        this.formulas = formulas.clone();
        if (!(so2Reference > 0 && so2Reference <= 1)) throw new IllegalArgumentException("Releases: SO2's reference must be in (0, 1]");
        this.so2Reference = so2Reference;
        this.flames = Objects.requireNonNull(flames);
        this.islandAxis = Objects.requireNonNull(islandAxis);
        this.islandTags = Objects.requireNonNull(islandTags);
        String so2 = "SulfurDioxide";
        for (int c = 0; c < formulas.length; c++) {
            var f = formulas[c];
            if (f[SULFUR] == 1 && f[OXYGEN] == 2 && f[CARBON] == 0 && f[1] == 0 && f[2] == 0) {
                so2 = this.axis.get(c);
                break;
            }
        }
        this.so2Compound = so2;
        this.time = Objects.requireNonNull(time);
        this.sink = Objects.requireNonNull(sink);
    }

    /** A flare's flame from {@link Flares}: it holds while its last booked span released heat; its liquid, either way. */
    private static Flames flames(Flares flares) {
        Objects.requireNonNull(flares);
        return id -> {
            var view = flares.view(id);
            if (view == null) return Flame.OUT;
            boolean burns = view.heat() > 0;
            var flame = burns ? flares.flame(id) : null;
            var liquid = flares.liquid(id);
            return new Flame(burns, flame == null ? 0 : flame.soot(), liquid == null ? null : liquid.share(), liquid == null ? 0 : liquid.soot(), liquid == null ? 0 : liquid.unburnt());
        };
    }

    /** How many spans failed since the start. */
    long failures() {
        return failures;
    }

    /**
     * A committed or replayed span {@code [start, end)} of island {@code island}: what it let into the air, to the sink. Never
     * throws: a fault is logged at its first occurrence and then once per {@link #LOG_EVERY}.
     */
    public void booked(long island, long start, long end, PassiveIntervalSolver.Result result) {
        try {
            book(island, start, end, result);
        } catch (RuntimeException failure) {
            if (failures++ % LOG_EVERY == 0)
                LOGGER.error("pollution status=RELEASE_BOOKING_FAILED island={} failures={} detail={}", island, failures, String.valueOf(failure));
        }
    }

    /**
     * What one node let out over the span by one kind of transfer: per compound net (island axis, signed), solids out (kg);
     * of its tags (WP9 P5), the SO2 their burning makes, mol, and the particulate tags' mass out, kg.
     */
    private static final class Out {
        final double[] moles;
        double solids, so2, particulate;
        Out(int components) {
            moles = new double[components];
        }
    }

    /** A release source: one node and one kind of transfer, in a fixed order (node, then kind). */
    private record Key(long node, ConservativeTransport.BoundaryTransfer.Kind kind) implements Comparable<Key> {
        @Override
        public int compareTo(Key other) {
            int c = Long.compare(node, other.node);
            return c != 0 ? c : kind.compareTo(other.kind);
        }
    }

    private void book(long island, long start, long end, PassiveIntervalSolver.Result result) {
        if (end <= start || result == null || !(result.advancedSeconds() > 0) || result.boundaries().isEmpty() && result.tagBoundaries().isEmpty()) return;
        var registrations = topology.active();
        TreeMap<Key, Out> outs = null;
        var nodes = nodes(result.graph());
        var own = islandAxis.apply(island);
        Map<Long, Long> receivers = null;
        for (var b : result.boundaries()) {
            var r = registrations.get(b.nodeId());
            if (r == null && b.kind() == ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE && b.nodeId() < 0) {
                if (receivers == null) receivers = burnerReceivers(result.graph());
                r = registrations.get(receivers.getOrDefault(b.nodeId(), b.nodeId()));
            }
            if (r == null || !source(b.kind(), r, nodes.get(b.nodeId()))) continue;
            if (outs == null) outs = new TreeMap<>();
            var moles = b.moles();
            var out = outs.computeIfAbsent(new Key(r.device().id(), b.kind()), k -> new Out(moles.length));
            if (out.moles.length != moles.length) throw new IllegalStateException("Releases: transfers of " + moles.length + " and " + out.moles.length + " compounds at node " + b.nodeId());
            for (int c = 0; c < moles.length; c++) out.moles[c] += moles[c];
            if (!b.solids().empty()) out.solids -= b.solidDirection() * b.solids().massKg();
        }
        // The tags that left by the same sources (WP9 P5): the SO2 a burnt tag makes, the particulate tags' mass. Read only.
        var tags = result.tagBoundaries().isEmpty() ? null : islandTags.apply(island);
        if (tags != null)
            for (var b : result.tagBoundaries()) {
                var r = registrations.get(b.nodeId());
                if (b.direction() != -1 || r == null || !source(b.kind(), r, nodes.get(b.nodeId()))) continue;
                double so2 = 0, particulate = 0;
                for (int t = 0; t < Math.min(tags.tagCount(), b.kg().tags()); t++) {
                    var kind = tags.tags().get(t);
                    double kg = b.kg().total(t);
                    if (!(kg > 0)) continue;
                    var burns = kind.burnsTo();
                    if (burns.isPresent() && burns.get().compound().equals(so2Compound)) so2 += kg / kind.molarMass() * burns.get().molesPerMole();
                    if (kind.particulate()) particulate += kg;
                }
                if (!(so2 > 0) && !(particulate > 0)) continue;
                if (outs == null) outs = new TreeMap<>();
                var out = outs.computeIfAbsent(new Key(b.nodeId(), b.kind()), k -> new Out(own.size()));
                out.so2 += so2;
                out.particulate += particulate;
            }
        if (outs == null) return;
        double scale = scale(time.get().seconds(end - start), result.advancedSeconds());
        if (!(scale > 0)) return;
        for (var entry : outs.entrySet()) {
            var key = entry.getKey();
            var r = registrations.get(key.node());
            var out = entry.getValue();
            var gone = leaving(out.moles, scale);
            double solids = Math.max(0, out.solids) * scale, so2 = out.so2 * scale, fines = out.particulate * scale;
            if (!any(gone) && !(solids > 0) && !(so2 > 0) && !(fines > 0)) continue;
            var world = PortAccounts.onWorld(island, own, axis, gone);
            var at = r.device().position();
            switch (key.kind()) {
                case VENT -> {
                    var node = nodes.get(key.node());
                    var roof = above(at, node == null ? 0 : node.inventory().levelHeight());
                    gas(roof, world);
                    emit(roof, Channel.PARTICULATE, HazardStandard.particulate(fines));
                }
                case SPILL -> spill(above(at, 0), world, solids);
                case FLUSH -> gas(above(at, 0), world);
                case ATMOSPHERE -> {
                    var tower = r.spec().tower();
                    gas(above(at, tower == null ? 0 : tower.height()), world);
                }
                case EXCHANGE -> {
                    var d = r.device();
                    if (d.chimney()) {
                        // The tip is the stack's top cell (FluidWorldAuthority.placeChimney): the plume leaves above it.
                        var top = above(at, 1);
                        gas(top, world);
                        emit(top, Channel.PARTICULATE, HazardStandard.particulate(solids + fines));
                    } else if (d.flare()) {
                        var tip = above(at, 1);
                        var flame = flames.flame(key.node());
                        if (flame == null) flame = Flame.OUT;
                        // The liquid that reached the tip and the gas: the gas burns or leaves unburnt as before; the liquid burns
                        // but for its unburnt share, which falls to the foot, as all of it does while the flame is out.
                        var liquid = flame.liquidOf(world);
                        var vapour = minus(world, liquid);
                        if (flame.burns()) {
                            var rain = times(liquid, Math.clamp(flame.unburnt(), 0, 1));
                            var burnt = minus(liquid, rain);
                            // The tags' SO2 burns with what burns: the share of the mass that does not fall.
                            double whole = formulaMass(world, formulas), fired = whole > 0 ? 1 - formulaMass(rain, formulas) / whole : 1;
                            emit(tip, Channel.CORROSIVE, (sulfur(plus(vapour, burnt), formulas) + fired * so2) / so2Reference);
                            emit(tip, Channel.PARTICULATE, HazardStandard.particulate(gasSoot(vapour, formulas, flame.soot()) + liquidSoot(burnt, formulas, flame.liquidSoot())));
                            spill(above(at, 0), rain, 0);
                        } else {
                            gas(tip, vapour);
                            spill(above(at, 0), liquid, 0);
                        }
                    } else if (FluidWorldAuthority.outfall(r)) {
                        // A waste outfall (owner: "Ground only"): the spill law at its own cube.
                        spill(above(at, 0), world, solids);
                    } else emit(above(at, 0), Channel.CORROSIVE, (sulfur(world, formulas) + so2) / so2Reference);
                }
                default -> {
                }
            }
        }
    }

    /**
     * Whether a boundary of {@code kind} at registration {@code r} (its node {@code node}) lets into the air: an open vessel's
     * vent and spill (a closed vessel's vent is its gas blanketing valve's; a still's pot's go to its head); a flush; a cooling
     * tower's plume; the exchange at a chimney's, a flare's, a burner's, a still's burners' or an engine's fuel tip. A still's
     * outlet (a generator) and its pot's vent and spill (its head's) are none.
     */
    private static boolean source(ConservativeTransport.BoundaryTransfer.Kind kind, WorldTopologyLedger.Registration r, PassiveNetwork.Reservoir node) {
        return switch (kind) {
            case VENT, SPILL -> !r.device().stillPot() && node != null && node.kind() == PassiveNetwork.NodeKind.RESERVOIR && node.inventory().open();
            case FLUSH, ATMOSPHERE -> true;
            case EXCHANGE -> {
                var d = r.device();
                yield d.chimney() || d.flare() || d.burner() || d.stillBurners() || d.engineFuel() || FluidWorldAuthority.outfall(r);
            }
            default -> false;
        };
    }

    /** Each synthetic firebox's discharge belongs to its physical fuel receiver. */
    private static Map<Long, Long> burnerReceivers(PassiveNetwork graph) {
        var out = new HashMap<Long, Long>();
        for (var pipe : graph.pipes()) {
            if (pipe.control() instanceof FlowControl.ControlValve valve && valve.source() == FlowControl.ValveSource.BURNER) {
                long firebox = graph.reservoirs().get(pipe.second()).id();
                long receiver = ShaftPlan.sinkActuator(graph, pipe, valve);
                if (firebox != receiver) out.put(firebox, receiver);
            }
        }
        return out;
    }

    private static Map<Long, PassiveNetwork.Reservoir> nodes(PassiveNetwork graph) {
        var out = new HashMap<Long, PassiveNetwork.Reservoir>();
        for (var node : graph.reservoirs()) out.put(node.id(), node);
        return out;
    }

    /** What a destroyed device held (WP6a): its gas and its liquid, kg; a dense fluid's liquid-like part that flashes to the air counts as gas (P2, {@code FluidWorldAuthority.releaseContents}). */
    public record Spilled(double gasKilograms, double liquidKilograms) {
        public static final Spilled NONE = new Spilled(0, 0);
    }

    /**
     * A device a blast destroyed (batch 2026-11-15-pollution-system, WP6a, S5): its gas {@code gasMoles} whole and the
     * volatile share of its liquid {@code liquidMoles} ({@link HazardStandard#volatileMoles}, as a spill), both on the world
     * axis, at {@code at}. The rest of the liquid goes to the ground, as a spill's does ({@link #spill}).
     */
    public void contents(PhysicalFluidTopology.Position at, double[] gasMoles, double[] liquidMoles) {
        if (gasMoles.length != axis.size() || liquidMoles.length != axis.size())
            throw new IllegalArgumentException("Releases: contents of " + gasMoles.length + " and " + liquidMoles.length + " compounds on an axis of " + axis.size());
        gas(at, gasMoles);
        spill(at, liquidMoles, 0);
    }

    /**
     * The spill law (batch 2026-11-18-ground-pollution: one law for an open vessel's spill, a waste outfall and a destroyed
     * device's liquid): {@code moles} (world axis) split into what evaporates at 25 C ({@link #outfall}), to the air at
     * {@code at}, and the rest, with {@code solids} kg, to the ground there ({@link #ground}).
     */
    private void spill(PhysicalFluidTopology.Position at, double[] moles, double solids) {
        var split = outfall(standard, moles);
        gas(at, split[0]);
        ground(at, split[1], solids);
    }

    /**
     * A deposit on the ground at {@code at}: the toxic and corrosive amounts of {@code rest} (world axis), {@code solids}
     * kg as particulate (the ground adds them into its one amount), and each compound with a toxic or corrosive term (a
     * compound with neither, water above all, is not kept: it carries no hazard).
     */
    private void ground(PhysicalFluidTopology.Position at, double[] rest, double solids) {
        var amounts = new double[Channel.values().length];
        amounts[Channel.TOXIC.ordinal()] = standard.toxic(rest);
        amounts[Channel.CORROSIVE.ordinal()] = standard.corrosive(rest);
        amounts[Channel.PARTICULATE.ordinal()] = solids > 0 && Double.isFinite(solids) ? HazardStandard.particulate(solids) : 0;
        var compounds = new ArrayList<GroundField.Compound>();
        for (int i = 0; i < rest.length; i++) {
            if (!(rest[i] > 0) || !Double.isFinite(rest[i])) continue;
            double toxic = standard.term(Channel.TOXIC, i, rest[i]), corrosive = standard.term(Channel.CORROSIVE, i, rest[i]);
            if (!(toxic > 0) && !(corrosive > 0)) continue;
            compounds.add(new GroundField.Compound(axis.get(i), rest[i]));
        }
        boolean any = !compounds.isEmpty();
        for (double a : amounts) any |= a > 0 && Double.isFinite(a);
        if (any) sink.deposit(at, amounts, compounds);
    }

    /** What liquid {@code liquidMoles} (world axis) gives the air as a spill ({@link HazardStandard#volatileMoles}): a new array. */
    public double[] volatileMoles(double[] liquidMoles) {
        return standard.volatileMoles(liquidMoles);
    }

    /** The gas {@code moles} (world axis) through the standard's three gas channels, at {@code at}. */
    private void gas(PhysicalFluidTopology.Position at, double[] moles) {
        emit(at, Channel.TOXIC, standard.toxic(moles));
        emit(at, Channel.COMBUSTIBLE, standard.combustible(moles));
        emit(at, Channel.CORROSIVE, standard.corrosive(moles));
    }

    private void emit(PhysicalFluidTopology.Position at, Channel channel, double amount) {
        if (amount > 0 && Double.isFinite(amount)) sink.release(at, channel, amount);
    }

    // ---------------- the arithmetic ----------------

    /**
     * The factor that turns a result's transfers into the span's: the span's process seconds over the seconds the result
     * advanced (1 on a commit and on a replay, whose transfers are the span's own); 0 for an empty span or result.
     */
    static double scale(double spanSeconds, double advancedSeconds) {
        return spanSeconds > 0 && advancedSeconds > 0 && Double.isFinite(spanSeconds) && Double.isFinite(advancedSeconds) ? spanSeconds / advancedSeconds : 0;
    }

    /** What left, per compound, from the net signed transfers {@code net} (into the island positive), times {@code scale}. */
    static double[] leaving(double[] net, double scale) {
        var out = new double[net.length];
        for (int c = 0; c < net.length; c++) out[c] = net[c] < 0 ? -net[c] * scale : 0;
        return out;
    }

    private static boolean any(double[] moles) {
        for (double n : moles) if (n > 0) return true;
        return false;
    }

    /** Sulphur atoms in {@code moles}, mol: one SO2 each when they burn. */
    static double sulfur(double[] moles, double[][] formulas) {
        double s = 0;
        for (int c = 0; c < moles.length; c++) s += Math.abs(moles[c]) * formulas[c][SULFUR];
        return s;
    }

    /** The carbon in {@code moles}, kg. */
    static double carbonMass(double[] moles, double[][] formulas) {
        double carbon = 0;
        for (int c = 0; c < moles.length; c++) carbon += Math.abs(moles[c]) * formulas[c][CARBON];
        return carbon * CARBON_MOLAR_MASS;
    }

    /**
     * A burning flare's products from the gas {@code moles} it burnt: {corrosive, particulate} air-mole equivalents. Its SO2
     * (one per sulphur atom) at {@code so2Reference}; its soot, {@code soot * SOOT_YIELD} of the carbon's mass, as particulate.
     */
    static double[] flareProducts(double[] moles, double[][] formulas, double soot, double so2Reference) {
        return new double[]{sulfur(moles, formulas) / so2Reference, HazardStandard.particulate(gasSoot(moles, formulas, soot))};
    }

    /** The soot of a flare's gas {@code moles} at soot index {@code soot}, kg: {@code soot * SOOT_YIELD} of its carbon's mass. */
    static double gasSoot(double[] moles, double[][] formulas, double soot) {
        return Math.clamp(Double.isFinite(soot) ? soot : 0, 0, 1) * SOOT_YIELD * carbonMass(moles, formulas);
    }

    /** The soot of a flare's burnt liquid {@code moles} at yield {@code yield} ({@code Flare#liquidSoot}), kg: that share of its mass. */
    static double liquidSoot(double[] moles, double[][] formulas, double yield) {
        return Math.clamp(Double.isFinite(yield) ? yield : 0, 0, 1) * formulaMass(moles, formulas);
    }

    /** Atomic masses of the formula columns (C, H, N, O, S, Cl), kg/mol. */
    static final double[] ATOMIC_MASSES = {.012011, .001008, .014007, .015999, .03206, .03545};

    /** The mass of {@code moles} from their formulas, kg. */
    static double formulaMass(double[] moles, double[][] formulas) {
        double mass = 0;
        for (int c = 0; c < moles.length; c++) {
            double n = Math.abs(moles[c]);
            if (n == 0) continue;
            var f = formulas[c];
            for (int e = 0; e < f.length && e < ATOMIC_MASSES.length; e++) mass += n * f[e] * ATOMIC_MASSES[e];
        }
        return mass;
    }

    private static double[] plus(double[] a, double[] b) {
        var out = new double[a.length];
        for (int c = 0; c < a.length; c++) out[c] = a[c] + b[c];
        return out;
    }

    private static double[] minus(double[] a, double[] b) {
        var out = new double[a.length];
        for (int c = 0; c < a.length; c++) out[c] = Math.max(0, a[c] - b[c]);
        return out;
    }

    private static double[] times(double[] a, double factor) {
        var out = new double[a.length];
        for (int c = 0; c < a.length; c++) out[c] = a[c] * factor;
        return out;
    }

    /**
     * SO2's corrosive reference on an axis: that of the compound whose formula is S1 O2 (and nothing else) with a corrosive
     * reference, else {@link #SO2_REFERENCE}.
     */
    static double so2Reference(double[] corrosiveReferences, double[][] formulas) {
        for (int c = 0; c < formulas.length && c < corrosiveReferences.length; c++) {
            var f = formulas[c];
            if (f[SULFUR] == 1 && f[OXYGEN] == 2 && f[CARBON] == 0 && f[1] == 0 && f[2] == 0 && corrosiveReferences[c] > 0) return corrosiveReferences[c];
        }
        return SO2_REFERENCE;
    }

    /**
     * A waste outfall's discharge {@code moles} (world axis, all phases: a boundary transfer carries no phase) split by the
     * spill law on the whole stream ({@link HazardStandard#volatileMoles}; batch 2026-11-18-water-intake-outfall, owner:
     * "Ground only"): {vapour, rest}. The vapour goes to the air as a vent's gas: a compound volatile at 25 C (a gas, share 1)
     * whole, of a liquid its volatile share; the rest is the liquid left on the ground, which the ledger books {@code GROUND}
     * (toxic and corrosive) and the air never sees. Clean water books nothing anywhere: water has no reference.
     */
    static double[][] outfall(HazardStandard standard, double[] moles) {
        var vapour = standard.volatileMoles(moles);
        var rest = new double[moles.length];
        for (int c = 0; c < moles.length; c++) rest[c] = Math.max(0, Math.abs(moles[c]) - Math.abs(vapour[c]));
        return new double[][]{vapour, rest};
    }


    /** {@code at} raised by {@code height} blocks, rounded up (a block column), on the block lane. */
    static PhysicalFluidTopology.Position above(PhysicalFluidTopology.Position at, double height) {
        int dy = height > 0 && Double.isFinite(height) ? (int) Math.min(4096, Math.ceil(height)) : 0;
        return new PhysicalFluidTopology.Position(at.dimension(), at.x(), at.y() + dy, at.z());
    }
}
