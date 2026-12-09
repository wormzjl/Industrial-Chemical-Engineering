package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.integrity.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * The walls of constructed equipment (batch 2026-11-16-fouling-corrosion, WP2; plan sections 4, 6.5, 7, 8, 9, 10, 11 and
 * 12): corrosion, erosion and fouling booked over process time, the failure of a wall that is through, blast damage, and
 * the structure repair and cleaning events. One record per device, keyed by its device identity: its wall loss (mm), its
 * fouling deposit (m²K/W) and {@code wrecked} are facts ({@link WorldTopologyLedger.IntegrityFacts}); its rate, governing
 * mechanism and fouling asymptote are state. Server thread only, beside {@link MachineHealth}. A fired heater has one wall
 * (owner, 2026-11-29: "Single corrosion entity for furnace"): its radiant coil's record holds it ({@link #holder}) and wears
 * at the faster of its two coils' rates; its convection coil's record keeps its own fouling, salt and coke and no wall loss.
 * <ul>
 * <li>Which devices ({@link #kind}): a device a structure registers (with ports; one-block devices, pipes and port lanes are
 * not) that is a closed vessel (a kettle's shell is one; not built open, not a cooling tower's basin, not a still's pot), a
 * heat side, or a machine with a health record ({@link MachineHealth#pump}: casings and steam turbines).</li>
 * <li>At a commit or replay ({@link #booked}) only the island's last result is kept: no arithmetic per slice.</li>
 * <li>At the cadence ({@link #cadence}): every record books its rate over the process time since its last booking
 * ({@code rate × Δt / year}) and a flowing heat side its deposit ({@link FoulingLaw#step}); then at most {@link #EVALUATIONS}
 * records whose island booked a span since their last evaluation, round-robin, read their fluid's digest from that result
 * (a vessel its own node, a heat side and a machine the hotter end of its connection) and set their inside and erosion rates.
 * A separate round-robin reads corrosive air ({@link CorrosionLaw#outside}) on the same cadence, including walls with no
 * new solve. A wall through
 * ({@link WallState.Stage#THROUGH}) fails once by the failure its kind has today: a vessel stands breached, a machine
 * fails ({@link MachineHealth#breach}), a heat side's passage closes and its holdup is released once. A wall lost to an
 * oxygen fire is one of the plant's flames for the next pollution pass ({@link #fires}).</li>
 * <li>A blast wrecks a structure's devices ({@link #wreck}): final, no repair.</li>
 * <li>The repair ({@link #queueRepair}) is a queued engine event applied at the tick
 * drain ({@link #apply}), accepted only while every listed device is idle and every vessel among them empty.</li>
 * </ul>
 * Nothing here wakes an island but a failure, a repair or a heat side's deposit stepping a whole
 * {@link FoulingLaw#STEP} (WP5): wear above 0 changes nothing the solver reads, and a deposit only its whole steps, which the
 * compile reads from the ledger's facts ({@link PhysicalRegistry#fouling}). When a side's step moves, the facts go to the
 * ledger first, then one restate of the side ({@link Host#restate}) recompiles its island.
 */
public final class Integrity {
    /** The cadence, online ticks (the machines' health's). */
    public static final int CADENCE = MachineHealth.CADENCE;
    /** Records evaluated per cadence in each of the process and outside-air scans at most. */
    public static final int EVALUATIONS = 256;
    /** Registrations the discovery sweep reads per cadence at most. */
    public static final int SWEEP = 4096;
    /** The mass flow, kg/s, at and below which a connection carries nothing: the step solver's own {@code flowing} test. */
    public static final double IDLE_FLOW = 1e-10;
    /** An empty vessel: less liquid than this share of its volume, and within {@link #EMPTY_PRESSURE} Pa of the ambient. */
    public static final double EMPTY_SHARE = .01, EMPTY_PRESSURE = 2e4;
    /** The corrosive air cubes' read and the pollution's ignition list are bounded: at most this many fires wait. */
    static final int FIRES = 256;

    /** The switches and the time scales (config {@code corrosion.*}, {@code erosion.*}, {@code fouling.*}). */
    public record Settings(boolean corrosion, double yearProcessHours, boolean external, boolean erosion, boolean fouling, double asymptoteProcessHours) {
        public static final Settings DEFAULT = new Settings(true, com.wormzjl.icheme.science.integrity.WallState.DEFAULT_YEAR_PROCESS_HOURS, true, true,
                true, com.wormzjl.icheme.science.integrity.FoulingLaw.DEFAULT_TIME_PROCESS_HOURS);

        public Settings {
            if (!(yearProcessHours > 0) || !Double.isFinite(yearProcessHours) || !(asymptoteProcessHours > 0) || !Double.isFinite(asymptoteProcessHours))
                throw new IllegalArgumentException("Invalid integrity time scales " + yearProcessHours + " h, " + asymptoteProcessHours + " h");
        }
    }

    /** What a record stands for. */
    public enum Kind { VESSEL, HEAT_SIDE, MACHINE }

    /** What a structure repair came to. */
    public enum Outcome { REPAIRED, NOT_IDLE, NOT_EMPTY, WRECKED, NOTHING_TO_REPAIR }

    /**
     * A wall as its page reads it (WP4): its loss and allowance (mm), its stage, its rate (mm/y) and governing mechanism at
     * its last evaluation (null for none), and its life left in process seconds (infinite at a rate of 0).
     */
    public record Wall(double loss, double allowance, WallState.Stage stage, double rate, Mechanism mechanism, double life) {
    }

    /** What the walls do to the world: the authority's queued edits and reads. */
    public interface Host {
        /** Queues the device's spec {@code breached} (a vessel stands open, a heat side's passage closes); false when nothing was queued. */
        boolean close(long id);

        /** Queues the device's spec whole again; false when it was not breached. */
        boolean open(long id);

        /** A heat side's holdup let into the air once, as a burst line block's is ({@link FluidWorldAuthority#releaseContents}). */
        void release(long id);

        /**
         * Queues device {@code id}'s registration again, unchanged, at its next revision (WP5): its island compiles again on the
         * engine's schedule and reads the heat side's deposit level from the ledger's facts, as an installed flowmeter's tap is
         * compiled ({@link PhysicalRegistry#flowmeter}). False when nothing was queued.
         */
        default boolean restate(long id) {
            return false;
        }

        /** The corrosive air index of the cube at {@code at} (0 while pollution is off). */
        double corrosiveAir(PhysicalFluidTopology.Position at);

        /** The corrosion standard of compound list {@code compounds} (an island's own list), or null when it cannot be built. */
        CorrosionStandard standard(List<String> compounds);

        /**
         * Device {@code id}'s wall weeps ({@link WallState.Stage#WEEPING}) or no longer does (batch 2026-11-16-fouling-corrosion,
         * WP4): its structure's drips and weep loop. Called at every cadence for each weeping wall and once when one stops; the
         * host sends only a change. No fluid leaves.
         */
        default void weeping(long id, boolean weeping) {
        }
    }

    /** A queued repair. */
    private record Request(List<Long> devices, Consumer<Outcome> reply) {
    }

    /** An island's last booked span: its result and the online tick it ended at. */
    private record Booked(PassiveIntervalSolver.Result result, long end) {
    }

    /**
     * A desalter unit's contents at its last cycle (batch 2026-11-26-desalter-unit, option O-j (j1)): its vessel is no node of
     * any island, so each cycle hands its table's state as a node value, on the table's own compound list, read as a
     * vessel's island node is.
     */
    private record Unit(PassiveNetwork.Reservoir node, List<String> compounds, com.wormzjl.icheme.science.solute.TagModel tags, long end, double metal) {
    }

    private final Map<Long, Unit> units = new HashMap<>();

    /**
     * Unit {@code id}'s contents as {@code node}, on {@code model}'s list, at its cycle of online tick {@code end}, with the
     * mid-wall metal temperature {@code metalTemperature}, K, of a fired boiler's heated wall (steam generation batch, WP3, S6;
     * 0 for none: a desalter's, a kettle's). The wall's inside rate is then the larger of the digest's and M8 at that metal.
     */
    void unitBooked(long id, PassiveNetwork.Reservoir node, com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model, long end, double metalTemperature) {
        units.put(id, new Unit(node, model.components(), model.tagModel(), end, Double.isFinite(metalTemperature) ? metalTemperature : 0));
    }

    private static final class Record {
        /**
         * Wall loss (mm), the scale (m²K/W), (WP4d-3) the salt load, kg of salt per m² of the side's wetted wall, and (WPK-1)
         * the coke load, kg of coke per m² of the side's clean wall ({@link #cleanWall}).
         */
        double loss, fouling, salt, coke;
        boolean wrecked;
        Kind kind;
        /** The rates, mm/y, kept apart so that a switch turned off stops its part at once. */
        double inside, outside, erosion, asymptote;
        /** The governing mechanism inside, or null. */
        Mechanism corrodingInside;
        /** Its wall through has failed since it was last below through: a failure is applied once, whatever its edit's timing. */
        boolean flowing, failed;
        /** A heat side's hotter end holds oil liquid at its last evaluation (WP4s: its Kern–Seaton step then only grows). */
        boolean oil;
        final long id;
        /** The deposit level the side's compiled passage carries, as last handed to the ledger (WP5; state). */
        int compiled;
        long bookedTick, evaluated = Long.MIN_VALUE;

        Record(long id, long now) {
            this.id = id;
            bookedTick = now;
        }

        boolean isNew() {
            return loss == 0 && fouling == 0 && salt == 0 && coke == 0 && !wrecked;
        }

        /** The wall's rate under {@code s}, mm/y: each part only while its switch is on. */
        double rate(Settings s) {
            double r = corrosion(s) + (s.erosion() ? erosion : 0);
            return Math.min(r, CorrosionLaw.MAX_RATE);
        }

        /** The governing mechanism under {@code s}: the larger part's, null at a rate of 0. */
        Mechanism mechanism(Settings s) {
            double c = corrosion(s), e = s.erosion() ? erosion : 0;
            if (e > c) return Mechanism.EROSION;
            if (!(c > 0)) return null;
            return s.external() && outside > inside ? Mechanism.CORROSIVE_AIR : corrodingInside;
        }

        private double corrosion(Settings s) {
            return s.corrosion() ? Math.min(inside + (s.external() ? outside : 0), CorrosionLaw.MAX_RATE) : 0;
        }
    }

    private final WorldTopologyLedger topology;
    private final LongFunction<Long> owner;
    private final IslandCoordinator coordinator;
    private final MachineHealth health;
    private final Supplier<Settings> settings;
    private final Host host;
    /** Each heat side's surface coking growth, m²K/W per process second (WP4s, {@link Reactions#depositRate}); none until installed. */
    private java.util.function.LongToDoubleFunction deposits = id -> 0;
    /** Whether a heat side's coke is booked by the tag pass (WPK-1, {@link Reactions#booksCoke}); none until installed. */
    private java.util.function.LongPredicate booksCoke = id -> false;
    private final TreeMap<Long, Record> walls = new TreeMap<>();
    private final Map<Long, Booked> islands = new HashMap<>();
    private final Map<List<String>, CorrosionStandard> standards = new HashMap<>();
    /** The tag model of each standard's list and its indices of the tags {@code sulfur} and {@code acid}, -1 where the catalog lacks one (WP3a). */
    private final Map<List<String>, Contents> contents = new HashMap<>();

    /** A list's tag axis and where the corrosion digest's two contents lie on it. */
    private record Contents(com.wormzjl.icheme.science.solute.TagModel tags, int sulfur, int acid, int acidIon, int baseIon, int caustic, int fines, int hardness) {
        /** {@code tags}' indices of the contents and (WP5) of the strong acid's ion {@code acidIon}, the base's {@code baseIon} and {@code caustic}. */
        static Contents of(com.wormzjl.icheme.science.solute.TagModel tags, String acidIon, String baseIon) {
            int sulfur = -1, acid = -1, ai = -1, bi = -1, caustic = -1, fines = -1, hardness = -1;
            for (int t = 0; t < tags.tagCount(); t++) {
                var id = tags.tags().get(t).id();
                if (id.equals("sulfur")) sulfur = t;
                else if (id.equals("acid")) acid = t;
                else if (id.equals("caustic")) caustic = t;
                else if (id.equals("coke_fines")) fines = t;
                else if (id.equals("hardness")) hardness = t;
                if (id.equals(acidIon)) ai = t;
                if (id.equals(baseIon)) bi = t;
            }
            return new Contents(tags, sulfur, acid, ai, bi, caustic, fines, hardness);
        }

        /** Tag {@code t}'s mol in {@code node}'s stock, signed (a debt below 0); 0 for no such tag ({@code TagModel.mol}). */
        double mol(PassiveNetwork.Reservoir node, int t) { return tags.mol(node.inventory().tags(), t); }

        /** Tag {@code t}'s kg per kg of each carrier of {@code node}'s stock, 0 where it holds none; null for no such tag ({@code TagModel.perKg}). */
        double[] perKg(PassiveNetwork.Reservoir node, int t) { return tags.perKg(node.inventory().tags(), t, node.inventory().moles()); }
    }
    private final ArrayDeque<Request> events = new ArrayDeque<>();
    private final ArrayDeque<PhysicalFluidTopology.Position> fires = new ArrayDeque<>();
    private List<Long> sweep = List.of();
    private int sweepAt;
    private long cursor = Long.MIN_VALUE;
    private long outsideCursor = Long.MIN_VALUE;
    private long evaluations;

    public Integrity(WorldTopologyLedger topology, LongFunction<Long> owner, IslandCoordinator coordinator, MachineHealth health, Supplier<Settings> settings, Host host) {
        this.topology = Objects.requireNonNull(topology);
        this.owner = Objects.requireNonNull(owner);
        this.coordinator = Objects.requireNonNull(coordinator);
        this.health = Objects.requireNonNull(health);
        this.settings = Objects.requireNonNull(settings);
        this.host = Objects.requireNonNull(host);
        long now = coordinator.now();
        topology.integrity().forEach((id, facts) -> {
            var w = new Record(id, now);
            w.loss = facts.wallLoss();
            w.fouling = facts.fouling();
            w.wrecked = facts.wrecked();
            w.salt = facts.saltLoad();
            w.coke = facts.cokeLoad();
            walls.put(id, w);
        });
        // One whole discovery at the start; later ones sweep SWEEP registrations per cadence.
        discover(Integer.MAX_VALUE, now);
        // A fired heater's one wall: a convection coil's own loss (a world saved before the coils shared it) joins its
        // radiant coil's, the larger of the two; the convection coil holds none.
        for (var w : walls.values()) {
            long h = holder(w.id);
            if (h == w.id || !(w.loss > 0)) continue;
            var held = walls.get(h);
            held.loss = Math.max(held.loss, w.loss);
            w.loss = 0;
        }
        // The restored graph was compiled from these facts (PhysicalRegistry#fouling), and so are its pending events.
        var s = settings.get();
        for (var w : walls.values()) w.compiled = level(w, s);
    }

    /** The deposit level a heat side's passage compiles with under {@code s} (WP5): its whole steps, 0 with fouling off. */
    private int level(Record w, Settings s) {
        return s.fouling() && w.kind == Kind.HEAT_SIDE ? FoulingLaw.level(resistance(w)) : 0;
    }

    /**
     * {@code w}'s resistance, m²K/W: its scale, its coke's ({@link FoulingLaw#cokeResistance}, WPK-1) and its salt's
     * ({@link FoulingLaw#saltResistance}, WP4d-3); every level reads it.
     */
    private double resistance(Record w) {
        double r = w.fouling + FoulingLaw.cokeResistance(w.coke);
        return w.salt > 0 ? r + FoulingLaw.saltResistance(w.salt, saltDensity) : r;
    }

    // ---------------- the salt on a heat side's wall (WP4d-3) ----------------

    /** The salt record whose load a wall keeps ({@code ammonium_chloride}), its law and its first used account's id; null for none. */
    private com.wormzjl.icheme.science.reaction.Reaction salt;
    private double saltDensity = Double.NaN;
    private boolean overdrawnLogged;

    /** The salt record of {@code records} a wall's load is kept for, {@code ammonium_chloride}; null where the catalog has none. */
    public static com.wormzjl.icheme.science.reaction.Reaction saltRecord(List<com.wormzjl.icheme.science.reaction.Reaction> records) {
        for (var r : records) if (r.id().equals("ammonium_chloride") && r.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Equilibrium) return r;
        return null;
    }

    /** The salt's density, kg/m³, of {@code records}' salt record; NaN for none (its load then weighs nothing). */
    public static double saltDensity(List<com.wormzjl.icheme.science.reaction.Reaction> records) {
        var r = saltRecord(records);
        return r == null ? Double.NaN : ((com.wormzjl.icheme.science.reaction.Reaction.Equilibrium) r.law()).saltDensity();
    }

    /** Installs the catalog's transformation records (WP4d-3): the salt whose bookings at a heat side's pipe the wall keeps. */
    public void salts(List<com.wormzjl.icheme.science.reaction.Reaction> records) {
        salt = saltRecord(records);
        saltDensity = saltDensity(records);
        // WPK-1: the surface coking record, whose used tag's DEPOSIT at a heat side's pipe is the wall's coke.
        coking = null;
        for (var r : records) if (r.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.ThresholdDeposit) { coking = r; break; }
        // WP5: the ionisation records the pH of a wet stock reads: the strong acid's ion, the base's, water's own product.
        acidIon = null; baseIon = null; waterIonisation = null;
        for (var r : records) {
            if (!(r.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Ionisation law)) continue;
            switch (law.kind()) {
                case ACID -> { if (law.strong() && acidIon == null) acidIon = law.ion(); }
                case BASE -> { if (baseIon == null) baseIon = law.ion(); }
                case WATER -> { if (waterIonisation == null) waterIonisation = law; }
            }
        }
        // CK-2b: the compounds the combustion mechanism names; their account records' tags book a burn at a heat side.
        burnSpecies.clear(); burnRecords = List.copyOf(records); burnTags.clear();
        for (var r : records) if (r.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Kinetic law && law.combustion()) for (var branch : law.branches()) for (var s : branch) burnSpecies.add(s.compound());
        contents.clear();
    }
    /** The strong acid's and the base's ion tags and water's own product (WP5), null before {@link #salts} or without such records. */
    private String acidIon, baseIon;
    private com.wormzjl.icheme.science.reaction.Reaction.Ionisation waterIonisation;

    /** Heat side {@code device}'s coke load, kg per m² of its clean wall (WPK-1); 0 for none. */
    public double cokeLoad(long device) {
        var w = walls.get(device);
        return w == null ? 0 : w.coke;
    }

    /** Heat side {@code device}'s salt load, kg per m² of its wetted wall; 0 for none. */
    public double saltLoad(long device) {
        var w = walls.get(device);
        return w == null ? 0 : w.salt;
    }

    /**
     * The salt {@code result} booked at heat sides' pipes (WP4d-3): each {@code DEPOSIT} boundary at a heat side's passage
     * ({@link PhysicalFluidTopology#sideIdentity}) moves its wall's load by the moles of the salt record's first used account
     * ({@code ammonium}) times the salt's molar mass over the clean wall's area ({@link #cleanWall}): left the stream ({@code -1}) onto the wall, entered it ({@code +1}) off the wall. A load within 1e-9 of
     * its value before of 0 is 0; one that would end further below 0 is set to 0 and counted
     * ({@link FluidRuntimeDiagnostics#saltOverdrawn}), never thrown. Nothing without a {@code DEPOSIT} boundary.
     */
    private void salt(long island, PassiveIntervalSolver.Result result) {
        int t = -2; double molar = 0;
        for (var b : result.tagBoundaries()) {
            if (b.kind() != com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT) continue;
            long device = b.nodeId() - Long.MIN_VALUE / 2;
            if (PhysicalFluidTopology.sideIdentity(device) != b.nodeId()) continue;
            var r = topology.active().get(device);
            if (kind(r) != Kind.HEAT_SIDE) continue;
            if (t == -2) {
                var tags = coordinator.model(island).tagModel(); String used = salt.uses().getFirst().tag(); t = -1;
                for (int k = 0; k < tags.tagCount(); k++) if (tags.tags().get(k).id().equals(used)) { t = k; molar = tags.tags().get(k).molarMass(); }
            }
            if (t < 0) return;
            double kg = b.kg().total(t);
            if (!(kg > 0)) continue;
            double area = cleanWall(r);
            if (!(area > 0)) continue;
            double load = kg / molar * ((com.wormzjl.icheme.science.reaction.Reaction.Equilibrium) salt.law()).saltMolarMass() / area;
            var w = walls.get(device);
            if (w == null) {
                w = new Record(device, coordinator.now());
                w.kind = Kind.HEAT_SIDE;
                walls.put(device, w);
            }
            double before = w.salt, after = b.direction() < 0 ? before + load : before - load;
            if (Math.abs(after) <= 1e-9 * before) after = 0;
            else if (after < 0) {
                FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.saltOverdrawn);
                if (!overdrawnLogged) {
                    overdrawnLogged = true;
                    com.wormzjl.icheme.IChemE.LOGGER.warn("integrity status=SALT_OVERDRAWN device={} load={} taken={} detail=the wall gave more salt than it held; set to 0", device, before, load);
                }
                after = 0;
            }
            w.salt = after;
        }
    }

    // ---------------- the coke on a heat side's wall (WPK-1) ----------------

    /** The surface coking record whose deposit a wall keeps as its coke; null where the catalog has none. */
    private com.wormzjl.icheme.science.reaction.Reaction coking;
    private double cokeOverCapKg;
    private boolean overCapLogged;

    /** The coke kilograms the walls could not take since the start: what the tag pass booked above a wall's cap (WPK-1). */
    public double cokeOverCapKg() {
        return cokeOverCapKg;
    }

    /**
     * The coke {@code result} booked at heat sides' pipes (WPK-1): each {@code DEPOSIT} boundary of direction {@code -1} at a
     * heat side's passage ({@link PhysicalFluidTopology#sideIdentity}) adds the kilograms of the surface coking record's used
     * tag ({@code asphaltenes}) over the clean wall's area ({@link #cleanWall}) to its wall's coke, up to what its scale leaves
     * below {@link FoulingLaw#CAP}; the kilograms above are counted ({@link FluidRuntimeDiagnostics#cokeOverCap},
     * {@link #cokeOverCapKg}) and logged once. The salt's {@code DEPOSIT} at the same pipe is read by its own tag
     * ({@link #salt}). A burn is booked by its own tags ({@link #burn}).
     */
    private void coke(long island, PassiveIntervalSolver.Result result) {
        int t = -2;
        for (var b : result.tagBoundaries()) {
            if (b.kind() != com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT || b.direction() >= 0) continue;
            long device = b.nodeId() - Long.MIN_VALUE / 2;
            if (PhysicalFluidTopology.sideIdentity(device) != b.nodeId()) continue;
            var r = topology.active().get(device);
            if (kind(r) != Kind.HEAT_SIDE) continue;
            if (t == -2) {
                var tags = coordinator.model(island).tagModel(); String used = coking.uses().getFirst().tag(); t = -1;
                for (int k = 0; k < tags.tagCount(); k++) if (tags.tags().get(k).id().equals(used)) t = k;
            }
            if (t < 0) return;
            double kg = b.kg().total(t);
            if (!(kg > 0)) continue;
            double area = cleanWall(r);
            if (!(area > 0)) continue;
            var w = walls.get(device);
            if (w == null) {
                w = new Record(device, coordinator.now());
                w.kind = Kind.HEAT_SIDE;
                walls.put(device, w);
            }
            double cap = capped(w), after = w.coke + kg / area;
            if (after > cap) {
                double over = (after - Math.max(cap, w.coke)) * area;
                FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.cokeOverCap);
                cokeOverCapKg += over;
                if (!overCapLogged) {
                    overCapLogged = true;
                    com.wormzjl.icheme.IChemE.LOGGER.warn("integrity status=COKE_OVER_CAP device={} load={} cap={} over={} kg detail=the wall is at its cap; the coke above it is counted", device, w.coke, cap, over);
                }
                after = Math.max(cap, w.coke);
            }
            w.coke = after;
        }
    }

    /**
     * Hands the facts to the ledger, then queues one restate for each heat side whose deposit level moved since its graph
     * was compiled (WP5, plan section 12): the graph changes only in whole steps, so between two steps nothing the solver reads
     * changes and no event is queued.
     */
    private void flushAndRestate(Settings s) {
        flush();
        for (var e : walls.entrySet()) {
            var w = e.getValue();
            int level = level(w, s);
            if (level == w.compiled) continue;
            w.compiled = level;
            host.restate(e.getKey());
            restates++;
        }
    }

    private long restates;

    /** The restates queued for a deposit level's change since the start (a counter for the tests and the diagnostics). */
    public long restates() {
        return restates;
    }

    // ---------------- which devices ----------------

    /**
     * What registration {@code r} is to the walls, or null: a device a structure registers (with ports; never a one-block
     * device, a pipe or a port lane) that is a closed vessel (kind {@code RESERVOIR}, not built open, no cooling tower's basin,
     * no still's pot; a kettle's shell is a vessel), a heat side, or a machine that wears ({@link MachineHealth#pump}).
     */
    /**
     * Heat side {@code r}'s clean wetted wall, m2 (WP4d-3b): {@code pi d L} times the channels of its registration's
     * passage, the geometry the compile narrows by a deposit; the area a wall's salt load is per. A fouled side's compiled
     * passage ({@link com.wormzjl.icheme.science.fluid.network.SurfaceCoking#wall} of it) is smaller, and changes at each
     * level step; the load's kilograms must not.
     */
    public static double cleanWall(WorldTopologyLedger.Registration r) {
        var g = r.device().geometry();
        return Math.PI * g.diameter() * g.length() * g.channels();
    }

    public static Kind kind(WorldTopologyLedger.Registration r) {
        if (r == null) return null;
        var d = r.device();
        if (!constructed(r)) return null;
        if (d.kind() == TopologyCompiler.Kind.RESERVOIR) return r.spec().open() || r.spec().tower() != null || d.stillPot() || d.burner() ? null : Kind.VESSEL;
        if (d.kind() == TopologyCompiler.Kind.HEAT_SIDE && d.heat() != null) return Kind.HEAT_SIDE;
        return MachineHealth.pump(r) ? Kind.MACHINE : null;
    }

    /**
     * The record that holds device {@code id}'s wall: a fired heater's convection coil's is its radiant coil's, where that
     * partner is registered and booked; every other device's is its own.
     */
    private long holder(long id) {
        long partner = coil(id, HeatSides.Side.CONVECTION);
        return partner != 0 && walls.containsKey(partner) && coil(partner, HeatSides.Side.RADIANT) == id ? partner : id;
    }

    /** The convection coil whose wall radiant coil {@code id} holds, or null. */
    private Record member(long id) {
        long partner = coil(id, HeatSides.Side.RADIANT);
        if (partner == 0 || coil(partner, HeatSides.Side.CONVECTION) != id) return null;
        var m = walls.get(partner);
        return m != null && m.kind != null ? m : null;
    }

    /** Device {@code id}'s partner where {@code id} is a fired heater's coil of side {@code side}; else 0. */
    private long coil(long id, HeatSides.Side side) {
        var r = topology.active().get(id);
        var heat = r == null ? null : r.device().heat();
        return heat != null && heat.unit() == HeatSides.Unit.FIRED_HEATER && heat.side() == side ? heat.partner() : 0;
    }

    /** The rate {@code w}'s wall wears at under {@code s}, mm/y: a fired heater's, the faster of its two coils'. */
    private double wallRate(Record w, Settings s) {
        var m = member(w.id);
        return m == null ? w.rate(s) : Math.max(w.rate(s), m.rate(s));
    }

    /** The governing mechanism of {@code w}'s wall under {@code s}: a fired heater's, the faster coil's. */
    private Mechanism wallMechanism(Record w, Settings s) {
        var m = member(w.id);
        return m != null && m.rate(s) > w.rate(s) ? m.mechanism(s) : w.mechanism(s);
    }

    /**
     * Whether registration {@code r} is a device of constructed equipment: one a structure registers at its node with its
     * nozzle ports ({@code EquipmentStructure.heldAt}'s test), not a one-block device, a pipe or a port lane, which register
     * without ports.
     */
    public static boolean constructed(WorldTopologyLedger.Registration r) {
        return r != null && !r.device().ports().isEmpty() && !r.device().port();
    }

    /** Sweeps up to {@code limit} registrations: new walls join, records of devices no longer registered leave. */
    private void discover(int limit, long now) {
        if (sweepAt >= sweep.size()) {
            sweep = new ArrayList<>(topology.active().keySet());
            sweepAt = 0;
            // A record whose device is gone (neither registered nor queued) leaves with it.
            var latest = topology.latest();
            walls.keySet().removeIf(id -> !latest.containsKey(id));
            islands.keySet().removeIf(island -> !live(island));
            units.keySet().removeIf(id -> !walls.containsKey(id));
        }
        var active = topology.active();
        for (int k = 0; k < limit && sweepAt < sweep.size(); k++) {
            long id = sweep.get(sweepAt++);
            var r = active.get(id);
            if (r == null) continue;
            var kind = kind(r);
            var w = walls.get(id);
            if (kind == null) {
                if (w != null) {
                    if (w.isNew()) walls.remove(id);
                    else w.kind = null;
                }
                continue;
            }
            if (w == null) walls.put(id, w = new Record(id, now));
            w.kind = kind;
        }
    }

    private boolean live(long island) {
        for (var id : walls.keySet()) {
            Long o = owner.apply(id);
            if (o != null && o == island) return true;
        }
        return false;
    }

    // ---------------- the engine ----------------

    /** A commit or replay of {@code island} over online ticks {@code start} to {@code end}: its result is kept, nothing else. */
    void booked(long island, long start, long end, PassiveIntervalSolver.Result result) {
        if (end <= start || result == null) return;
        islands.put(island, new Booked(result, end));
        // WP4d-3: the salt the span booked at heat sides' pipes reaches their walls now, before the island's next dispatch.
        if (salt != null) salt(island, result);
        // WPK-1: and the coke, by its own tag.
        if (coking != null) coke(island, result);
        // CK-2b: and the coke a burn took, by the six accounts.
        if (!burnSpecies.isEmpty()) burn(island, result);
    }

    // ---------------- the coke a burn takes (CK-2b) ----------------

    /** The compounds of the combustion mechanism, the records the account plans index, each tag axis's burn tags. */
    private final Set<String> burnSpecies = new TreeSet<>();
    private List<com.wormzjl.icheme.science.reaction.Reaction> burnRecords = List.of();
    private final Map<com.wormzjl.icheme.science.solute.TagModel, int[]> burnTags = new IdentityHashMap<>();
    private double cokeOverBurnKg;
    private boolean overBurnLogged;

    /** The coke kilograms a burn would have taken beyond what the walls held since the start (CK-2b, S4). */
    public double cokeOverBurnKg() {
        return cokeOverBurnKg;
    }

    /** The account tags of {@code axis} whose record's compound the mechanism names, found through its account plan. */
    private int[] burnTags(com.wormzjl.icheme.science.solute.TagModel axis) {
        return burnTags.computeIfAbsent(axis, a -> {
            var plan = a.accountPlan();
            if (plan == null) return new int[0];
            var out = new ArrayList<Integer>();
            for (var entry : plan.entries()) {
                if (entry.record() >= burnRecords.size()) continue;
                if (burnRecords.get(entry.record()).law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Account law && burnSpecies.contains(law.compound())) out.add(entry.tag());
            }
            return out.stream().mapToInt(Integer::intValue).toArray();
        });
    }

    /**
     * The coke {@code result}'s burns took at heat sides' pipes (CK-2b): per heat side, the six accounts' {@code DEPOSIT}
     * boundaries at its passage, entered less left (the kg the accounts gained), over its clean wall's area come off its coke;
     * never below 0: what would go below is set to 0, counted ({@link FluidRuntimeDiagnostics#cokeOverBurn},
     * {@link #cokeOverBurnKg}) and logged once.
     */
    private void burn(long island, PassiveIntervalSolver.Result result) {
        int[] tags = null;
        var burnt = new TreeMap<Long, Double>();
        for (var b : result.tagBoundaries()) {
            if (b.kind() != com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT) continue;
            long device = b.nodeId() - Long.MIN_VALUE / 2;
            if (PhysicalFluidTopology.sideIdentity(device) != b.nodeId()) continue;
            if (kind(topology.active().get(device)) != Kind.HEAT_SIDE) continue;
            if (tags == null) tags = burnTags(coordinator.model(island).tagModel());
            if (tags.length == 0) return;
            double kg = 0;
            for (int t : tags) kg += b.kg().total(t);
            if (kg != 0) burnt.merge(device, b.direction() > 0 ? kg : -kg, Double::sum);
        }
        for (var e : burnt.entrySet()) {
            long device = e.getKey(); double kg = e.getValue();
            var r = topology.active().get(device);
            double area = cleanWall(r);
            if (!(area > 0) || kg == 0) continue;
            var w = walls.get(device);
            if (w == null) {
                w = new Record(device, coordinator.now());
                w.kind = Kind.HEAT_SIDE;
                walls.put(device, w);
            }
            double after = w.coke - kg / area;
            if (after < 0) {
                double over = -after * area;
                FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.cokeOverBurn);
                cokeOverBurnKg += over;
                if (!overBurnLogged) {
                    overBurnLogged = true;
                    com.wormzjl.icheme.IChemE.LOGGER.warn("integrity status=COKE_OVER_BURN device={} load={} burnt={} kg over={} kg detail=the burn took more coke than the wall held; set to 0", device, w.coke, kg, over);
                }
                after = 0;
            }
            w.coke = after;
        }
    }

    /** One island's lookups for one cadence's evaluations, built at its first record's. */
    private static final class View {
        final PassiveIntervalSolver.Result result;
        final List<String> compounds;
        /** The island model's tag axis (WP3a). */
        final com.wormzjl.icheme.science.solute.TagModel tags;
        final Map<Long, Integer> nodes = new HashMap<>(), pipes = new HashMap<>(), movers = new HashMap<>();
        final double[] flows;
        final boolean solids;
        Map<Long, PassiveStepSolver.PipeObservation> rows;
        Map<Long, PipeTransfer> transfers;
        /** A desalter unit's contents, where this view is of one (no island result). */
        final PassiveNetwork.Reservoir unit;

        View(Unit u) {
            result = null;
            compounds = u.compounds();
            tags = u.tags();
            flows = new double[0];
            solids = false;
            unit = u.node();
        }

        View(PassiveIntervalSolver.Result result, List<String> compounds, com.wormzjl.icheme.science.solute.TagModel tags) {
            this.unit = null;
            this.result = result;
            this.compounds = compounds;
            this.tags = tags;
            var g = result.graph();
            for (int n = 0; n < g.reservoirs().size(); n++) nodes.put(g.reservoirs().get(n).id(), n);
            for (int e = 0; e < g.pipes().size(); e++) {
                var p = g.pipes().get(e);
                pipes.put(p.id(), e);
                if (MachineHealth.worn(p.control())) movers.putIfAbsent(g.reservoirs().get(p.first()).id(), e);
            }
            flows = result.averageMassFlows();
            boolean any = false;
            for (var t : result.pipeTransfers()) if (!t.forward().solids().empty() || !t.reverse().solids().empty()) { any = true; break; }
            solids = any;
        }

        PassiveStepSolver.PipeObservation row(long pipe) {
            if (rows == null) {
                rows = new HashMap<>();
                for (var r : result.observations()) rows.put(r.pipe(), r);
            }
            return rows.get(pipe);
        }

        /** The inert solid mass share of what connection {@code pipe} carried over the slice, 0 to 1. */
        double solidShare(long pipe) {
            if (!solids) return 0;
            return MachineHealth.solidShare(transfer(pipe));
        }

        PipeTransfer transfer(long pipe) {
            if (transfers == null) {
                transfers = new HashMap<>();
                for (var t : result.pipeTransfers()) transfers.put(t.pipeId(), t);
            }
            return transfers.get(pipe);
        }

        /**
         * The {@code coke_fines} share of what connection {@code pipe} carried (batch 2026-11-16-solute-reaction-system, WP5):
         * {@code sum_c perKg_c x (liquid moles of c carried, both directions) x M_c} over the mass carried, {@code perKg_c}
         * the fines' kg per kg of carrier {@code c} in {@code node}'s stock (the hotter end's); 0 without the tag or the
         * stock's contents.
         */
        double fines(long pipe, PassiveNetwork.Reservoir node, Contents held) {
            if (held == null || held.fines() < 0 || node == null || node.inventory().tags() == null) return 0;
            var t = transfer(pipe);
            if (t == null) return 0;
            double mass = t.forward().massKg() + t.reverse().massKg();
            if (!(mass > 0)) return 0;
            var perKg = held.perKg(node, held.fines());
            double kg = 0;
            for (var stream : new PipeTransfer.Stream[]{t.forward(), t.reverse()}) {
                var phases = stream.phaseMoles();
                for (int c = 0; c < perKg.length; c++) kg += perKg[c] * (phases[0][c] + phases[1][c]) * tags.molarMassAt(c);
            }
            double share = kg / mass;
            return share > 0 && Double.isFinite(share) ? share : 0;
        }
    }

    /**
     * The cadence: discovery, then every record books to now, then at most {@link #EVALUATIONS} records whose island booked a
     * span since their last evaluation set their rates, round-robin; a wall through fails; the facts go to the ledger.
     */
    public void cadence() {
        long now = coordinator.now();
        var s = settings.get();
        discover(SWEEP, now);
        boolean outsideEnabled = s.corrosion() && s.external();
        for (var w : walls.values()) {
            book(w, now, s);
            if (!outsideEnabled) w.outside = 0;
        }
        if (outsideEnabled) sampleOutside();
        var views = new HashMap<Long, View>();
        int done = 0;
        long last = cursor;
        var order = new ArrayList<Map.Entry<Long, Record>>(walls.tailMap(cursor, false).entrySet());
        order.addAll(walls.headMap(cursor, true).entrySet());
        for (var e : order) {
            if (done >= EVALUATIONS) break;
            var w = e.getValue();
            if (w.kind == null) continue;
            long id = e.getKey();
            Long island = owner.apply(id);
            var b = island == null ? null : islands.get(island);
            if (b == null && w.kind == Kind.VESSEL && units.containsKey(id)) {
                // A desalter unit's vessel: its last cycle's contents (O-j (j1)).
                var u = units.get(id);
                if (u.end <= w.evaluated) continue;
                evaluate(id, w, new View(u));
                // A fired boiler's heated wall (WP3, S6): M8 on its mid-wall metal, where it passes the digest's rate.
                var held = u.metal() > 0 ? topology.active().get(id) : null;
                double hot = held == null ? 0 : CorrosionLaw.overheating(held.spec().metallurgy(), u.metal());
                if (hot > w.inside) {
                    w.inside = Math.min(hot, CorrosionLaw.MAX_RATE);
                    w.corrodingInside = Mechanism.OVERHEATING;
                }
                w.evaluated = u.end;
                last = id;
                done++;
                continue;
            }
            if (b == null || b.end <= w.evaluated) continue;
            var view = views.get(island);
            if (view == null || view.result != b.result) {
                var model = coordinator.model(island);
                view = new View(b.result, model.components(), model.tagModel());
                views.put(island, view);
            }
            evaluate(id, w, view);
            w.evaluated = b.end;
            last = id;
            done++;
        }
        cursor = last;
        evaluations += done;
        // With both switches off nothing fails from a wall (plan section 12); a wall already through stays so, its failure waits.
        if (s.corrosion() || s.erosion()) for (var e : walls.entrySet()) {
            var w = e.getValue();
            // A fired heater's convection coil fails with its radiant coil's wall, below.
            if (w.kind == null || holder(e.getKey()) != e.getKey()) continue;
            var r = topology.active().get(e.getKey());
            if (r == null) continue;
            var m = member(e.getKey());
            if (WallState.stage(w.loss, r.spec().metallurgy().allowance()) != WallState.Stage.THROUGH) {
                w.failed = false;
                if (m != null) m.failed = false;
            } else if (!w.failed) {
                fail(e.getKey(), w, r, s);
                w.failed = true;
                var mr = m == null ? null : topology.active().get(m.id);
                if (mr != null && !m.failed) {
                    fail(m.id, m, mr, s);
                    m.failed = true;
                }
            }
        }
        weeps();
        flushAndRestate(s);
    }

    /** Reads the next walls' outside exposure from the installed pollution field, independent of process bookings. */
    private void sampleOutside() {
        var active = topology.active();
        int sampled = 0;
        for (var entries : List.of(walls.tailMap(outsideCursor, false), walls.headMap(outsideCursor, true))) {
            for (var e : entries.entrySet()) {
                long id = e.getKey();
                var wall = e.getValue();
                var r = active.get(id);
                if (wall.kind == null || r == null) continue;
                wall.outside = CorrosionLaw.outside(r.spec().metallurgy(), host.corrosiveAir(r.device().position()));
                outsideCursor = id;
                if (++sampled >= EVALUATIONS) return;
            }
        }
    }

    /** The walls that weep, as last told to the host (state, not saved: the first cadence after a load tells them again). */
    private final java.util.Set<Long> weeping = new java.util.HashSet<>();

    /** Tells the host which walls weep (WP4): each weeping wall at every cadence, a wall that stopped once. */
    private void weeps() {
        var active = topology.active();
        var now = new java.util.HashSet<Long>();
        for (var e : walls.entrySet()) {
            var w = e.getValue();
            if (w.kind == null || w.wrecked) continue;
            var r = active.get(e.getKey());
            var held = walls.get(holder(e.getKey()));
            if (r != null && WallState.stage(held.loss, r.spec().metallurgy().allowance()) == WallState.Stage.WEEPING) now.add(e.getKey());
        }
        for (long id : weeping) if (!now.contains(id)) host.weeping(id, false);
        for (long id : now) host.weeping(id, true);
        weeping.clear();
        weeping.addAll(now);
    }

    /** Whether device {@code id}'s wall weeps, as the last cadence or repair told the host. */
    public boolean weeping(long id) {
        return weeping.contains(id);
    }

    /** Installs the heat sides' surface coking growth (WP4s): {@code Reactions#depositRate}, read at each booking. */
    public void deposits(java.util.function.LongToDoubleFunction value) {
        deposits = Objects.requireNonNull(value);
    }

    /** Installs whether a heat side's coke is booked by the tag pass (WPK-1): {@code Reactions#booksCoke}, read at each booking. */
    public void booksCoke(java.util.function.LongPredicate value) {
        booksCoke = Objects.requireNonNull(value);
    }

    /**
     * Books {@code w}'s rate and, on a flowing heat side, its deposit, from its last booking to {@code now}: the Kern–Seaton
     * step towards its asymptote (water, and the particulate part), then the surface coking growth ({@link #deposits}, WP4s)
     * times the process seconds, up to {@link FoulingLaw#CAP}. On a side that cokes or carries oil the Kern–Seaton step only
     * grows the deposit (S8: an oil side's deposit never shrinks).
     * <p>WPK-1: the step reads the scale and the coke together ({@code total}); its growth goes to the scale, the surface
     * coking's to the coke ({@code coking dt k_d rho_d} kg per m² of the clean wall), capped so that scale and coke stay at
     * or below {@link FoulingLaw#CAP}: the wall's resistance after any bookings is the one number before, to roundoff.
     */
    private void book(Record w, long now, Settings s) {
        long ticks = now - w.bookedTick;
        if (ticks <= 0) return;
        double dt = coordinator.time().seconds(ticks);
        // A fired heater's convection coil books no loss: its wall is the radiant coil's, which books the faster rate.
        double rate = holder(w.id) == w.id ? wallRate(w, s) : 0;
        if (rate > 0 && dt > 0) w.loss = Math.min(WorldTopologyLedger.IntegrityFacts.MAX_LOSS, w.loss + rate * dt / (s.yearProcessHours() * 3600));
        if (s.fouling() && w.kind == Kind.HEAT_SIDE && w.flowing) {
            double coking = deposits.applyAsDouble(w.id), coke = FoulingLaw.cokeResistance(w.coke), total = w.fouling + coke;
            double step = FoulingLaw.step(total, w.asymptote, dt, s.asymptoteProcessHours());
            if (coking > 0 || w.oil) w.fouling += Math.max(0, step - total);
            else w.fouling = Math.max(0, step - coke);
            // WPK-1: where the tag pass books the coke ({@link #coke}), the wall takes its kilograms, not the rate.
            if (coking > 0 && dt > 0 && !booksCoke.test(w.id)) w.coke = Math.min(w.coke + FoulingLaw.cokeLoad(coking * dt), capped(w));
        }
        w.bookedTick = now;
    }

    /** The most coke {@code w}'s wall holds, kg/m² of its clean wall: what its scale leaves below {@link FoulingLaw#CAP}. */
    private static double capped(Record w) {
        return FoulingLaw.cokeLoad(FoulingLaw.CAP - w.fouling);
    }

    /** {@code w}'s rate, mechanism and fouling state from its island's last result. */
    private void evaluate(long id, Record w, View view) {
        var r = topology.active().get(id);
        if (r == null) return;
        var metal = r.spec().metallurgy();
        var g = view.result == null ? null : view.result.graph();
        PassiveNetwork.Reservoir node = null, cold = null;
        long pipe = 0;
        int edge = -1;
        switch (w.kind) {
            case VESSEL -> {
                Integer n = view.nodes.get(id);
                if (view.unit != null) node = view.unit.empty() ? null : view.unit;
                else if (n != null && !g.reservoirs().get(n).empty()) node = g.reservoirs().get(n);
            }
            case HEAT_SIDE -> {
                pipe = PhysicalFluidTopology.sideIdentity(id);
                Integer e = view.pipes.get(pipe);
                if (e != null) {
                    edge = e;
                    node = hotter(g, g.pipes().get(e));
                    cold = colder(g, g.pipes().get(e));
                }
            }
            case MACHINE -> {
                Integer e = view.movers.get(id);
                if (e != null) {
                    edge = e;
                    pipe = g.pipes().get(e).id();
                    node = hotter(g, g.pipes().get(e));
                }
            }
        }
        var digest = digest(node, view);
        // WP5: a heat side's wet mechanisms read its colder end; one end (the other empty) is both.
        var colder = cold == null || cold == node ? digest : digest(cold, view);
        double share = edge >= 0 && w.kind == Kind.HEAT_SIDE ? Math.min(1, view.solidShare(pipe) + view.fines(pipe, node, node != null && node.inventory().tags() != null ? contents(view) : null)) : 0;
        // The inside and erosion rates are ready for their switches; the outside rate comes from the air snapshot.
        var in = CorrosionLaw.inside(metal, digest, colder);
        // M13 (WP5): under the wall's salt, where the colder end's vapour holds water, joins the comparison last.
        if (w.kind == Kind.HEAT_SIDE) {
            double under = CorrosionLaw.underSalt(metal, colder, w.salt);
            if (under > in.rate()) in = new CorrosionLaw.Inside(Mechanism.SALT_DEPOSIT, under);
        }
        double erosion = 0;
        if (w.kind == Kind.HEAT_SIDE && edge >= 0 && share > 0) {
            var row = view.row(pipe);
            var sections = g.pipes().get(edge).sections();
            double area = sections.isEmpty() ? 0 : sections.getFirst().area();
            double density = row == null ? 0 : row.density();
            double speed = row != null && density > 0 && area > 0 ? Math.abs(row.massFlow()) / density / area : 0;
            erosion = ErosionLaw.wall(metal, share, speed);
        }
        w.inside = in.rate();
        w.erosion = Double.isFinite(erosion) && erosion > 0 ? Math.min(erosion, CorrosionLaw.MAX_RATE) : 0;
        w.corrodingInside = in.mechanism();
        if (w.kind == Kind.HEAT_SIDE) {
            w.flowing = edge >= 0 && Math.abs(view.flows[edge]) > IDLE_FLOW;
            w.asymptote = FoulingLaw.asymptote(digest, share, hardness(cold != null ? cold : node, view), boilsDry(g, view, edge, cold, node, colder, digest),
                    keyTemperature(g, edge, digest));
            w.oil = digest.oil();
        }
    }


    /**
     * The hardness of the water arriving at a heat side, kg per kg of {@code node}'s free water (batch 2026-12-04-steam-generation,
     * plan 3.7): its stock's {@code hardness} tag on the state's basis ({@link com.wormzjl.icheme.science.integrity.StockDigest#hardness});
     * 0 for no node, a stock with no tags or a list without the tag.
     */
    private double hardness(PassiveNetwork.Reservoir node, View view) {
        if (node == null || node.inventory().tags() == null || view.tags == null) return 0;
        var state = node.state();
        var phases = new com.wormzjl.icheme.science.integrity.StockDigest.Phases(state.vaporAmountsView(), state.liquidAmountsView(), state.aqueousAmountsView(), state.temperature(), state.pressure());
        return com.wormzjl.icheme.science.integrity.StockDigest.hardness(phases, view.tags, node.inventory().tags(), node.inventory().moles(), contents(view).hardness());
    }

    /**
     * Whether the heat side at {@code edge} boils its water dry (S3 of batch 2026-12-04-steam-generation): its colder end is wet,
     * its hotter end is not, and the flow leaves the colder end, so the water arrives liquid and leaves as vapour. A condensing
     * side (steam in at the hotter end, condensate out at the colder) is not.
     */
    private static boolean boilsDry(PassiveNetwork g, View view, int edge, PassiveNetwork.Reservoir cold, PassiveNetwork.Reservoir hot,
                             com.wormzjl.icheme.science.integrity.CorrosionDigest colder, com.wormzjl.icheme.science.integrity.CorrosionDigest hotter) {
        if (edge < 0 || cold == null || hot == null || cold == hot || !colder.wet() || hotter.wet()) return false;
        var pipe = g.pipes().get(edge);
        double flow = view.flows[edge];
        if (!(Math.abs(flow) > IDLE_FLOW)) return false;
        return g.reservoirs().get(flow > 0 ? pipe.first() : pipe.second()) == cold;
    }

    /**
     * The temperature that picks a water side's cool or warm row, K (S5 of batch 2026-12-04-steam-generation): the side's hottest
     * wall cell where its law is a heat side with a partner (a wall the relay solved), else the stream's ({@code digest}'s).
     */
    private static double keyTemperature(PassiveNetwork g, int edge, com.wormzjl.icheme.science.integrity.CorrosionDigest digest) {
        if (edge >= 0 && g.pipes().get(edge).heat() instanceof com.wormzjl.icheme.science.fluid.network.HeatSide side && side.coupled() && side.cells() > 0)
            return side.hottestWall();
        return digest.temperature();
    }

    /**
     * The corrosion digest of {@code node}'s last state ({@link CorrosionDigest#EMPTY} for none). A stock with its own contents
     * (WP3a) reads the oil's sulfur and acid number from them; one without, the static path. The pH (WP5) takes the stock's
     * ion accounts and caustic, mol from its tags, onto the state's basis: a junction's state is a relaxation state whose
     * amounts are not the inventory's moles, so each account is scaled by the state's total over the inventory's (1 at a
     * vessel); a stock without tags has none. Without water's own product no pH.
     */
    private CorrosionDigest digest(PassiveNetwork.Reservoir node, View view) {
        if (node == null) return CorrosionDigest.EMPTY;
        var state = node.state();
        var standard = standard(view.compounds);
        if (standard == null || standard.size() != state.componentCount()) return CorrosionDigest.EMPTY;
        double kw = waterIonisation == null ? Double.NaN : waterIonisation.constant(state.temperature());
        // The one function a sheet's Materials tab calls too (WP8d, StockDigest).
        var tags = node.inventory().tags();
        var phases = new com.wormzjl.icheme.science.integrity.StockDigest.Phases(state.vaporAmountsView(), state.liquidAmountsView(), state.aqueousAmountsView(), state.temperature(), state.pressure());
        if (tags == null) return com.wormzjl.icheme.science.integrity.StockDigest.of(standard, phases, null, null, null, null, kw);
        var held = contents(view);
        return com.wormzjl.icheme.science.integrity.StockDigest.of(standard, phases, held.tags(), tags, node.inventory().moles(),
                new com.wormzjl.icheme.science.integrity.StockDigest.Indices(held.sulfur(), held.acid(), held.acidIon(), held.baseIon(), held.caustic(), held.hardness()), kw);
    }

    /** The colder of {@code pipe}'s two end nodes (WP5), null when both are empty; the other where one is empty. */
    private static PassiveNetwork.Reservoir colder(PassiveNetwork g, PassiveNetwork.Pipe pipe) {
        var a = g.reservoirs().get(pipe.first());
        var b = g.reservoirs().get(pipe.second());
        boolean ea = a.empty(), eb = b.empty();
        if (ea && eb) return null;
        if (ea) return b;
        if (eb) return a;
        return b.state().temperature() > a.state().temperature() ? a : b;
    }

    /** The hotter of {@code pipe}'s two end nodes, null when both are empty. */
    private static PassiveNetwork.Reservoir hotter(PassiveNetwork g, PassiveNetwork.Pipe pipe) {
        var a = g.reservoirs().get(pipe.first());
        var b = g.reservoirs().get(pipe.second());
        boolean ea = a.empty(), eb = b.empty();
        if (ea && eb) return null;
        if (ea) return b;
        if (eb) return a;
        return b.state().temperature() > a.state().temperature() ? b : a;
    }

    /** {@code view}'s list's tag indices, cached beside its corrosion standard. */
    private Contents contents(View view) {
        var cached = contents.get(view.compounds);
        if (cached != null && cached.tags() == view.tags) return cached;
        if (contents.size() >= 64) contents.clear();
        var built = Contents.of(view.tags, acidIon, baseIon);
        contents.put(List.copyOf(view.compounds), built);
        return built;
    }

    private CorrosionStandard standard(List<String> compounds) {
        var cached = standards.get(compounds);
        if (cached != null || standards.containsKey(compounds)) return cached;
        if (standards.size() >= 64) standards.clear();
        CorrosionStandard built;
        try {
            built = host.standard(compounds);
        } catch (RuntimeException failure) {
            built = null;
        }
        standards.put(List.copyOf(compounds), built);
        return built;
    }

    /** A wall through fails once by its kind's failure; a repeat finds it failed and does nothing. */
    private void fail(long id, Record w, WorldTopologyLedger.Registration r, Settings s) {
        boolean changed = switch (w.kind) {
            case VESSEL -> !r.spec().breached() && host.close(id);
            case HEAT_SIDE -> {
                boolean closed = !r.spec().breached() && host.close(id);
                if (closed) host.release(id);
                yield closed;
            }
            case MACHINE -> {
                // The breach makes the machine's health record if it has none yet; nothing while machines.wear.enabled is false.
                if (health.failed(id)) yield false;
                health.breach(id);
                yield true;
            }
        };
        if (changed && wallMechanism(walls.get(holder(id)), s) == Mechanism.OXYGEN_FIRE && fires.size() < FIRES) fires.add(r.device().position());
    }

    // ---------------- blast and repair ----------------

    /**
     * Marks device {@code id} wrecked (a blast, plan section 9): final; its structure is deconstructed and rebuilt, never
     * repaired. Any device of constructed equipment takes it. Server thread; the fact goes to the ledger at once.
     */
    public void wreck(long id) {
        var r = topology.active().get(id);
        if (!constructed(r)) return;
        var w = walls.get(id);
        if (w == null) {
            w = new Record(id, coordinator.now());
            w.kind = kind(r);
            walls.put(id, w);
        }
        if (w.wrecked) return;
        w.wrecked = true;
        flush();
    }

    /**
     * Queues the Equipment Constructor's repair of a structure's devices {@code devices}; applied at the next tick drain
     * ({@link #apply}): {@link Outcome#WRECKED} when one is wrecked, {@link Outcome#NOTHING_TO_REPAIR} when none has wall
     * loss, a breach or worn health, {@link Outcome#NOT_IDLE} while one carries flow or runs, {@link Outcome#NOT_EMPTY}
     * while a vessel holds liquid or pressure; else every wall is new, every machine's health 1, every breach closed and
     * every closed heat side open again ({@link Outcome#REPAIRED}). No item is consumed.
     */
    public void queueRepair(List<Long> devices, Consumer<Outcome> reply) {
        events.add(new Request(List.copyOf(devices), Objects.requireNonNull(reply)));
    }

    public boolean hasEvents() {
        return !events.isEmpty();
    }

    /** Applies the queued repairs. */
    public void apply() {
        long now = coordinator.now();
        var s = settings.get();
        while (!events.isEmpty()) {
            var q = events.poll();
            Outcome outcome;
            try {
                outcome = repair(q.devices(), now, s);
            } catch (RuntimeException failure) {
                com.wormzjl.icheme.IChemE.LOGGER.warn("integrity status=REPAIR_FAILED devices={} detail={}", q.devices(), String.valueOf(failure));
                outcome = Outcome.NOTHING_TO_REPAIR;
            }
            q.reply().accept(outcome);
        }
        // A repaired wall stops weeping at once (WP4).
        if (!weeping.isEmpty()) weeps();
        flushAndRestate(s);
    }

    private Outcome repair(List<Long> devices, long now, Settings s) {
        var active = topology.active();
        boolean needed = false;
        for (long id : devices) {
            var w = walls.get(id);
            if (w != null && w.wrecked) return Outcome.WRECKED;
            var r = active.get(id);
            if (r == null) continue;
            Double h = health.health(id);
            var held = walls.get(holder(id));
            if (held != null && held.loss > 0 || r.spec().breached() || h != null && h < 1) needed = true;
        }
        if (!needed) return Outcome.NOTHING_TO_REPAIR;
        var refusal = idleAndEmpty(devices);
        if (refusal != null) return refusal;
        for (long id : devices) {
            var r = active.get(id);
            if (r == null) continue;
            var w = walls.get(id);
            if (w != null) {
                book(w, now, s);
                w.loss = 0;
                w.failed = false;
            }
            // A fired heater's coil renews the heater's one wall, whichever coil the list names.
            var held = walls.get(holder(id));
            if (held != null && held != w) {
                book(held, now, s);
                held.loss = 0;
                held.failed = false;
            }
            if (r.spec().breached()) host.open(id);
            health.renew(id);
        }
        return Outcome.REPAIRED;
    }

    /** Null when every device is idle and every vessel among them empty; else what is missing. */
    private Outcome idleAndEmpty(List<Long> devices) {
        var active = topology.active();
        for (long id : devices) if (!idle(id, active.get(id))) return Outcome.NOT_IDLE;
        for (long id : devices) {
            var r = active.get(id);
            if (r != null && r.device().kind() == TopologyCompiler.Kind.RESERVOIR && !r.device().burner() && !empty(id)) return Outcome.NOT_EMPTY;
        }
        return null;
    }

    /**
     * Whether device {@code id} carries nothing: no connection at its node moved more than {@link #IDLE_FLOW} over its
     * island's last committed slice and no mover of it runs ({@link MachineHealth#idle}); a heat side: its passage moved nothing. A device held by a running column is not idle; one in no
     * island is.
     */
    boolean idle(long id, WorldTopologyLedger.Registration r) {
        if (r == null) return true;
        if (r.device().suspendedBy() != 0) return false;
        if (r.device().kind() != TopologyCompiler.Kind.HEAT_SIDE) return health.idle(id);
        // A heat side is its passage, a connection of its own: idle when the passage moved nothing.
        Long island = owner.apply(id);
        var result = island == null ? null : coordinator.observe(island).lastResult().orElse(null);
        if (result == null) return true;
        long passage = PhysicalFluidTopology.sideIdentity(id);
        var pipes = result.graph().pipes();
        for (int e = 0; e < pipes.size(); e++) if (pipes.get(e).id() == passage) return Math.abs(result.averageMassFlows()[e]) <= IDLE_FLOW;
        return true;
    }

    /** Whether vessel {@code id} is empty: less than {@link #EMPTY_SHARE} of its volume liquid, within {@link #EMPTY_PRESSURE} of the ambient. */
    boolean empty(long id) {
        Long island = owner.apply(id);
        if (island == null) return true;
        var g = coordinator.observe(island).graph();
        for (var n : g.reservoirs()) {
            if (n.id() != id) continue;
            if (n.kind() != PassiveNetwork.NodeKind.RESERVOIR || n.empty()) return true;
            var st = n.state();
            return st.condensedVolume() < EMPTY_SHARE * n.inventory().volume()
                    && Math.abs(st.pressure() - com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE) <= EMPTY_PRESSURE;
        }
        return true;
    }

    // ---------------- facts and reads ----------------

    /** Hands the walls' facts to the ledger: at the cadence, after an event and before a save. */
    public void flush() {
        topology.integrity(facts());
    }

    /** The walls' facts, by device: only those away from new and clean. */
    public Map<Long, WorldTopologyLedger.IntegrityFacts> facts() {
        var out = new HashMap<Long, WorldTopologyLedger.IntegrityFacts>();
        walls.forEach((id, w) -> {
            if (!w.isNew()) out.put(id, new WorldTopologyLedger.IntegrityFacts(Math.min(w.loss, WorldTopologyLedger.IntegrityFacts.MAX_LOSS),
                    Math.min(Math.max(w.fouling, 0), FoulingLaw.CAP), w.wrecked, w.salt, Math.min(Math.max(w.coke, 0), WorldTopologyLedger.IntegrityFacts.MAX_COKE)));
        });
        return out;
    }

    /** Device {@code id}'s wall (WP4's Integrity group), or null for a device whose wall is not booked; a fired heater's coil reads the heater's one wall. */
    public Wall wall(long id) {
        var own = walls.get(id);
        if (own == null || own.kind == null) return null;
        long h = holder(id);
        var w = walls.get(h);
        var r = topology.active().get(h);
        if (r == null) return null;
        double allowance = r.spec().metallurgy().allowance();
        var s = settings.get();
        double rate = wallRate(w, s);
        return new Wall(w.loss, allowance, WallState.stage(w.loss, allowance), rate, wallMechanism(w, s),
                WallState.lifeProcessSeconds(w.loss, allowance, rate, s.yearProcessHours()));
    }

    /** Heat side {@code id}'s fouling resistance, m²K/W: its scale, its coke's (WPK-1) and its salt's (WP4d-3); 0 for none. */
    public double fouling(long id) {
        var w = walls.get(id);
        return w == null ? 0 : resistance(w);
    }

    /**
     * Whether heat side {@code id}'s status line says {@code FOULED} (WP5, plan section 12): its deposit at least
     * {@link FoulingLaw#FOULED}, fouling on, not wrecked (a wreck says so instead).
     */
    public boolean fouled(long id) {
        var w = walls.get(id);
        return w != null && w.kind == Kind.HEAT_SIDE && !w.wrecked && resistance(w) >= FoulingLaw.FOULED && settings.get().fouling();
    }

    /** Heat side {@code id}'s deposit in whole steps of {@link FoulingLaw#STEP}, 0 to 40: what the films read (WP5). */
    public int foulingLevel(long id) {
        return FoulingLaw.level(fouling(id));
    }

    /** Whether a blast wrecked device {@code id}. */
    public boolean wrecked(long id) {
        var w = walls.get(id);
        return w != null && w.wrecked;
    }

    /** Device {@code id}'s kind as last discovered, or null. */
    public Kind kindOf(long id) {
        var w = walls.get(id);
        return w == null ? null : w.kind;
    }

    /** Records evaluated since the start (a counter for the tests and the diagnostics). */
    public long evaluations() {
        return evaluations;
    }

    /**
     * The plant's fires from walls an oxygen fire burnt through, at {@code dimension}'s chunk {@code (chunkX, chunkZ)}: each is
     * read once, by the next pollution pass that asks for its chunk.
     */
    public List<PhysicalFluidTopology.Position> fires(String dimension, int chunkX, int chunkZ) {
        if (fires.isEmpty()) return List.of();
        var out = new ArrayList<PhysicalFluidTopology.Position>();
        for (var it = fires.iterator(); it.hasNext(); ) {
            var p = it.next();
            if (p.dimension().equals(dimension) && p.x() >> 4 == chunkX && p.z() >> 4 == chunkZ) {
                out.add(p);
                it.remove();
            }
        }
        return out;
    }

    /**
     * Device {@code id}'s wall words for its status line, said once: {@code WRECKED: deconstruct and rebuild} first; then
     * from the used allowance {@code THIN WALL} (0.5), {@code WEEPING} (0.9) and {@code LEAKING} (through; a heat side adds
     * {@code tube leak}; a machine through says nothing here, its {@code FAILED} stands); else empty.
     */
    public String status(long id) {
        var w = walls.get(id);
        if (w == null) return "";
        if (w.wrecked) return "WRECKED: deconstruct and rebuild";
        var r = topology.active().get(id);
        if (w.kind == null || r == null) return "";
        var held = walls.get(holder(id));
        return switch (WallState.stage(held.loss, r.spec().metallurgy().allowance())) {
            case SOUND -> "";
            case THIN -> "THIN WALL";
            case WEEPING -> "WEEPING";
            case THROUGH -> w.kind == Kind.MACHINE ? "" : w.kind == Kind.HEAT_SIDE ? "LEAKING: tube leak" : "LEAKING";
        };
    }

    /** Sets device {@code id}'s wall facts (the {@code /icheme integrity} command and the tests); a device the walls do not book takes only {@code wrecked}. */
    public boolean set(long id, double loss, double fouling, boolean wrecked) {
        var w = walls.get(id);
        return set(id, loss, fouling, wrecked, w == null ? 0 : w.salt);
    }

    /** {@link #set(long, double, double, boolean)} with the wall's salt load, kg/m² (WP4d-3); the wall keeps its coke. */
    public boolean set(long id, double loss, double fouling, boolean wrecked, double saltLoad) {
        var w = walls.get(id);
        return set(id, loss, fouling, wrecked, saltLoad, w == null ? 0 : w.coke);
    }

    /** {@link #set(long, double, double, boolean, double)} with the wall's coke load, kg/m² of its clean wall (WPK-1). */
    public boolean set(long id, double loss, double fouling, boolean wrecked, double saltLoad, double cokeLoad) {
        var r = topology.active().get(id);
        if (!constructed(r)) return false;
        var facts = new WorldTopologyLedger.IntegrityFacts(loss, fouling, wrecked, saltLoad, cokeLoad);
        var w = walls.get(id);
        if (w == null) {
            w = new Record(id, coordinator.now());
            w.kind = kind(r);
            walls.put(id, w);
        }
        // A fired heater's convection coil: the loss is the heater's one wall's, its radiant coil's.
        long h = holder(id);
        if (h != id) walls.get(h).loss = facts.wallLoss();
        else w.loss = facts.wallLoss();
        w.fouling = facts.fouling();
        w.wrecked = facts.wrecked();
        w.salt = facts.saltLoad();
        w.coke = facts.cokeLoad();
        flushAndRestate(settings.get());
        return true;
    }

    /** Sets record {@code id}'s rate (mm/y) and mechanism directly: a test's hook, as an evaluation would. */
    void rate(long id, double rate, Mechanism mechanism) {
        var w = walls.get(id);
        if (w == null) return;
        if (mechanism == Mechanism.EROSION) w.erosion = rate;
        else {
            w.inside = rate;
            w.corrodingInside = mechanism;
        }
    }
}
