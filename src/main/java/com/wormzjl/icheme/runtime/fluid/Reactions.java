package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.network.SurfaceCoking;
import com.wormzjl.icheme.science.integrity.FoulingLaw;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.TagModel;
import java.util.*;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * The transformations at their sites (batch 2026-11-16-solute-reaction-system, WP4r; plan 7.2 and 7.3, decisions D-r1 to
 * D-r10): at the walls' cadence ({@link Integrity#CADENCE}) each site of constructed equipment reads its island's last
 * committed result and stores the coefficient each record has there; the island's next slice applies them through its
 * {@link TagPlan} ({@link IslandCoordinator.TagPlans}). Server thread only, beside {@link Integrity}.
 * <ul>
 * <li><b>Sites.</b> A closed vessel of constructed equipment ({@link Integrity#kind} {@code VESSEL}): its node, a
 * first-order record's {@code k(T)} at its temperature (the tag pass makes it the loss {@code k dt N}, D-r1), and the
 * at-once records listed. A heat side ({@code HEAT_SIDE}): its pipe ({@link PhysicalFluidTopology#sideIdentity}), the
 * converted share {@code X = 1 - exp(-k tau)} (D-r2), {@code k} the Simpson mean at its inlet, mean and outlet temperature,
 * {@code tau} the passage's volume over the oil liquid's volume flow, the mean of its two ends (D-r10); no at-once record
 * (what meets in a passage settles in the next vessel). A record's {@code column_bottom} is not served here.</li>
 * <li><b>Which records.</b> A record is read at a site only where its island's last result holds the record's first used
 * tag (a bit per island and tag) and the site's state lies in its window: the temperature first (one comparison, before any
 * {@code exp}), then the phases. A heat side's window reads its hotter end. {@code threshold_deposit} records are WP4c's.</li>
 * <li><b>State.</b> The coefficients are state the engine computes again, kept in memory and never saved: a reloaded world
 * has the empty plan until its first pass. A stored coefficient is replaced only when the new one differs by more than
 * {@link #MOVE} of the larger or crosses 0, so a steady island keeps one plan; the island's plan is rebuilt only when one
 * of its coefficients changed, and a plan that changed by value ends the island's certificate
 * ({@link IslandCoordinator#plansMoved}).</li>
 * </ul>
 * At most {@link #EVALUATIONS} site evaluations a pass, round-robin; a discovery sweep of {@link Integrity#SWEEP}
 * registrations a pass, as the walls'.
 */
public final class Reactions {
    /** Site evaluations per cadence at most. */
    public static final int EVALUATIONS = 256;
    /** The relative change below which a stored coefficient stays. */
    public static final double MOVE = .01;
    /**
     * T3 stage 2: a heat side turns hot where its warm form's largest share {@code X_c} reaches {@code HOT}, and warm again
     * where it falls below {@code WARM}: the band between them keeps a side near the threshold from chattering.
     */
    public static final double HOT = .01, WARM = .005;

    /**
     * A site: its kind, its coefficient per record (0: no term) and a threshold record's deposit part, its at-once records,
     * its island at its last evaluation, and a heat side's deposit growth, m²K/W per process second (WP4s), which the walls
     * book ({@link #depositRate}).
     */
    private static final class Site {
        Integrity.Kind kind;
        /** Per record its coefficient (a salt term's constant, bar², WP4d-2), a threshold record's deposit part, a salt term's pressure, bar. */
        final double[] coefficient, deposit, pressure;
        final boolean[] atOnce;
        double depositRate;
        /** A heat side's colder end holds free water and liquid water passed its pipe (WP4d-3), and its wall's area, m². */
        boolean wet;
        double area;
        /** A coked heat side whose coke's flux at its inlet state is at or above {@link com.wormzjl.icheme.science.combustion.Decoke#NEGLIGIBLE} (CK-2b, K10). */
        boolean burning;
        /**
         * The site moved here from another island and no booking that holds it has been read yet (WPR-1): a booking of an
         * island that keeps its id across a join ended before the site arrived and says nothing of it.
         */
        boolean arrived;
        long island = Long.MIN_VALUE, evaluated = Long.MIN_VALUE;

        Site(int records) {
            coefficient = new double[records];
            deposit = new double[records];
            pressure = new double[records];
            atOnce = new boolean[records];
        }

        /**
         * T2: the cracking record's {@code k} per carrier of the island's list {@link #crackList} (1/s, 0: no term), and the
         * list they are on: a site whose island's list changed starts again from none.
         */
        double[] crack = new double[0];
        List<String> crackList = List.of();
        /**
         * T3 stage 2: the heat side's passage is hot (its plug runs in the job, {@code CrackingCoil}): engine state in memory,
         * never saved; a reloaded side starts warm and its first evaluation sets it again ({@link #HOT}, {@link #WARM}).
         */
        boolean hot;
        /**
         * T4: the heat side's largest share of the light compounds' gas steps (per reactant, {@code 1 - exp(-sum_j k_j tau)}),
         * 0 for none: it turns the side hot as a cut's share does ({@link #HOT}, {@link #WARM}). Engine state, never saved.
         */
        double gas;
        /** WP6 P3b: a vessel's salt law at entry (its shares and inputs), null for none. Planned, saved with the plan (kind 7). */
        TagPlan.Entry entry;

        boolean any() {
            for (int r = 0; r < coefficient.length; r++) if (coefficient[r] > 0 || atOnce[r]) return true;
            for (double k : crack) if (k > 0) return true;
            return gas > 0 || entry != null;
        }
    }

    /** An island's last booked span: its result and the online tick it ended at. */
    private record Booked(PassiveIntervalSolver.Result result, long end) {}

    private final WorldTopologyLedger topology;
    private final LongFunction<Long> owner;
    private final IslandCoordinator coordinator;
    private final List<Reaction> records;
    private final Supplier<Integrity.Settings> settings;
    private final TreeMap<Long, Site> sites = new TreeMap<>();
    private final Map<Long, Booked> islands = new HashMap<>();
    private final Map<Long, TagPlan> plans = new HashMap<>();
    private List<Long> sweep = List.of();
    private int sweepAt;
    private long cursor = Long.MIN_VALUE;


    /** {@code records}: the catalog's transformation records ({@code MaterialCatalog.reactions}), in its order. */
    public Reactions(WorldTopologyLedger topology, LongFunction<Long> owner, IslandCoordinator coordinator, List<Reaction> records) {
        this(topology, owner, coordinator, records, () -> Integrity.Settings.DEFAULT);
    }

    /** {@code settings}: the walls' switches and time scales, whose fouling switch and time the surface coking law reads (WP4s, S2). */
    public Reactions(WorldTopologyLedger topology, LongFunction<Long> owner, IslandCoordinator coordinator, List<Reaction> records, Supplier<Integrity.Settings> settings) {
        this.topology = Objects.requireNonNull(topology);
        this.owner = Objects.requireNonNull(owner);
        this.coordinator = Objects.requireNonNull(coordinator);
        this.records = List.copyOf(records);
        this.settings = Objects.requireNonNull(settings);
        var salt = Integrity.saltRecord(this.records);
        saltIndex = salt == null ? -1 : this.records.indexOf(salt);
        int cracking = -1;
        for (int r = 0; r < this.records.size(); r++) if (this.records.get(r).law() instanceof Reaction.Cracking) { cracking = r; break; }
        crackingIndex = cracking;
        discover(Integer.MAX_VALUE);
    }

    /**
     * Heat side {@code device}'s deposit growth by surface coking, m²K/W per process second, from its last evaluation (WP4s):
     * what the walls add to its deposit while it flows ({@code Integrity.book}); 0 for none.
     */
    public double depositRate(long device) {
        var site = sites.get(device);
        return site == null || site.kind != Integrity.Kind.HEAT_SIDE ? 0 : site.depositRate;
    }

    /**
     * Whether heat side {@code device}'s last evaluation gave the surface coking a tag term (WPK-1): its stock has its own
     * contents and the term is in the plan, so the tag pass books the coke at its pipe and the walls take those kilograms
     * ({@code Integrity.booked}), not the rate; false for none (the static path).
     */
    public boolean booksCoke(long device) {
        var site = sites.get(device);
        if (site == null || site.kind != Integrity.Kind.HEAT_SIDE) return false;
        for (int r = 0; r < records.size(); r++) if (site.coefficient[r] > 0 && records.get(r).law() instanceof Reaction.ThresholdDeposit) return true;
        return false;
    }

    /**
     * The plan island {@code island}'s next slice applies: {@link TagPlan#EMPTY} for none (the same instance). Where a wet heat
     * side of the island holds salt (WP4d-3), the stored plan with its washes: {@code load x area} kg offered at the record's
     * solubility, read from the wall now (one slice at a time: the wall's booking lands before the next dispatch). An island
     * without a wet side costs one lookup and gets the stored instance.
     */
    public TagPlan plan(long island) {
        var stored = plans.getOrDefault(island, TagPlan.EMPTY);
        var wet = wetSides.get(island);
        if (wet == null || saltIndex < 0) return stored;
        Map<Long, List<TagPlan.Wash>> washes = null;
        double solubility = ((Reaction.Equilibrium) records.get(saltIndex).law()).solubilityKgPerKgWater();
        for (long device : wet) {
            var site = sites.get(device);
            double kg = site == null ? 0 : saltLoads.applyAsDouble(device) * site.area;
            if (!(kg > 0) || Double.isInfinite(kg)) continue;
            if (washes == null) washes = new TreeMap<>();
            washes.put(PhysicalFluidTopology.sideIdentity(device), List.of(new TagPlan.Wash(saltIndex, kg, solubility)));
        }
        if (washes == null) return stored;
        return stored.empty() ? TagPlan.of(records, Map.of(), Map.of(), Map.of(), Map.of(), washes) : stored.withWashes(washes);
    }

    // ---------------- decoking a coked heat side (CK-2b) ----------------

    /** The mechanism ({@code null} without kinetic records) and the catalog it reads thermochemistry from. */
    private com.wormzjl.icheme.science.combustion.Mechanism mechanism;
    private com.wormzjl.icheme.science.material.MaterialCatalog catalog;
    /** Each island model's setup, an empty value for a model without the six accounts. */
    private final Map<FluidThermodynamics, Optional<com.wormzjl.icheme.science.combustion.Decoke.Setup>> setups = new IdentityHashMap<>();
    /** Each heat side's coke load, kg per m² of its clean wall ({@code Integrity#cokeLoad}); none until installed. */
    private java.util.function.LongToDoubleFunction cokeLoads = id -> 0;

    /** Installs the combustion mechanism of {@code catalog} (CK-2b): none where it has no kinetic record. */
    public void combustion(com.wormzjl.icheme.science.material.MaterialCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog);
        boolean kinetic = false;
        for (var r : catalog.reactions()) kinetic |= r.law() instanceof Reaction.Kinetic k && k.combustion();
        mechanism = kinetic ? com.wormzjl.icheme.science.combustion.Mechanism.of(catalog) : null;
        setups.clear();
    }

    /** Installs the walls' coke loads (CK-2b): {@code Integrity#cokeLoad}, read at the screen and at each dispatch. */
    public void cokeLoads(java.util.function.LongToDoubleFunction value) {
        cokeLoads = Objects.requireNonNull(value);
    }

    private com.wormzjl.icheme.science.combustion.Decoke.Setup setup(FluidThermodynamics model) {
        if (mechanism == null || model == null) return null;
        return setups.computeIfAbsent(model, m -> Optional.ofNullable(com.wormzjl.icheme.science.combustion.Decoke.Setup.of(m, mechanism, catalog.reactions(), id -> catalog.idealGasThermo(id).orElse(null)))).orElse(null);
    }

    /**
     * Heat side {@code id}'s screen (K10): burning where its wall holds more coke than a clean wall ({@code Decoke.CLEAN}, K13), its island's last result has a passage of gas
     * ({@link com.wormzjl.icheme.science.combustion.Decoke#passage}) and the coke's flux at
     * the passage's inlet state is at or above {@code NEGLIGIBLE}. One rates call ({@code decokeScreens}). Whether the flag changed.
     */
    private boolean screen(long id, Site site, View view) {
        boolean before = site.burning;
        site.burning = false;
        if (mechanism != null && cokeLoads.applyAsDouble(id) > com.wormzjl.icheme.science.combustion.Decoke.CLEAN) {
            var setup = setup(view.model);
            var r = topology.active().get(id);
            double area = r == null ? 0 : Integrity.cleanWall(r);
            if (setup != null && area > 0) {
                site.area = area;
                var passage = com.wormzjl.icheme.science.combustion.Decoke.passage(view.model, view.result, PhysicalFluidTopology.sideIdentity(id), setup, false);
                if (passage != null) {
                    SolverDiagnostics.count(SolverDiagnostics.decokeScreens);
                    site.burning = com.wormzjl.icheme.science.combustion.Decoke.flux(mechanism, passage.feed(), passage.pascal(), area) >= com.wormzjl.icheme.science.combustion.Decoke.NEGLIGIBLE;
                }
            }
        }
        return site.burning != before;
    }

    /**
     * Island {@code island}'s burning sides at a dispatch (CK-2b): per burning side whose wall still holds coke, its pipe, the
     * coke ({@code load x area} kg, read from the wall now) and the clean wall's area, with the island model's setup.
     * {@code Requests.NONE} for none.
     */
    public com.wormzjl.icheme.science.combustion.Decoke.Requests decokes(long island) {
        var sides = burningSides.get(island);
        if (sides == null || mechanism == null) return com.wormzjl.icheme.science.combustion.Decoke.Requests.NONE;
        var list = new ArrayList<com.wormzjl.icheme.science.combustion.Decoke.Request>();
        for (long device : sides) {
            var site = sites.get(device);
            if (site == null || !site.burning || cokeLoads.applyAsDouble(device) <= com.wormzjl.icheme.science.combustion.Decoke.CLEAN) continue;
            double kg = cokeLoads.applyAsDouble(device) * site.area;
            if (!(kg > 0) || Double.isInfinite(kg)) continue;
            list.add(new com.wormzjl.icheme.science.combustion.Decoke.Request(PhysicalFluidTopology.sideIdentity(device), kg, site.area));
        }
        var setup = list.isEmpty() ? null : setup(coordinator.model(island));
        return setup == null ? com.wormzjl.icheme.science.combustion.Decoke.Requests.NONE : new com.wormzjl.icheme.science.combustion.Decoke.Requests(setup, list);
    }

    /** Each island's burning heat sides (CK-2b), rebuilt at the cadence; an island without one is absent. */
    private final Map<Long, List<Long>> burningSides = new HashMap<>();

    /** Whether heat side {@code device} is burning (CK-2b, K10). */
    public boolean burning(long device) {
        var site = sites.get(device);
        return site != null && site.burning;
    }

    /**
     * Heat side {@code device}'s decoking words for its status line (CK-2b): {@code DECOKING} with the coke left, then whether
     * its last slice's gas steps ran below their fit and whether its burn's integration was cut short; empty where it is not burning.
     */
    public String decokeStatus(long device) {
        var site = sites.get(device);
        if (site == null || !site.burning) return "";
        var s = new StringBuilder(String.format(Locale.ROOT, "DECOKING: %.3g kg of coke left", cokeLoads.applyAsDouble(device) * site.area));
        var term = site.island == Long.MIN_VALUE ? null : coordinator.decokeTerms(site.island).get(PhysicalFluidTopology.sideIdentity(device));
        if (term != null && term.belowFit()) s.append(" / burn: gas steps below their fit");
        if (term != null && !term.complete()) s.append(" / burn: integration cut short");
        return s.toString();
    }

    /** Each island's heat sides that are wet (WP4d-3), rebuilt at the cadence; an island without one is absent. */
    private final Map<Long, List<Long>> wetSides = new HashMap<>();
    /** The salt record whose wall load a wet side washes ({@code Integrity#saltRecord}), -1 for none. */
    private final int saltIndex;
    /** The thermal cracking record's index (T2), -1 where the catalog has none. */
    private final int crackingIndex;
    /**
     * The screen of a cracking term (plan 7.1): a carrier whose {@code k} times its island's interval is below this share has
     * no term, so a cold site costs no plan entry and its island runs as without the law.
     */
    public static final double CRACK_SCREEN = 1e-9;
    /** Each heat side's salt load, kg per m² of its wall ({@code Integrity#saltLoad}); none until installed. */
    private java.util.function.LongToDoubleFunction saltLoads = id -> 0;

    /** Installs the walls' salt loads (WP4d-3): {@code Integrity#saltLoad}, read at each dispatch's {@link #plan}. */
    public void saltLoads(java.util.function.LongToDoubleFunction value) {
        saltLoads = Objects.requireNonNull(value);
    }

    /** A commit or replay of {@code island} over online ticks {@code start} to {@code end}: its result is kept, nothing else. */
    void booked(long island, long start, long end, PassiveIntervalSolver.Result result) {
        if (end <= start || result == null) return;
        islands.put(island, new Booked(result, end));
    }

    /** Sweeps up to {@code limit} registrations: vessels and heat sides of constructed equipment join, gone devices leave. */
    private void discover(int limit) {
        if (sweepAt >= sweep.size()) {
            sweep = new ArrayList<>(topology.active().keySet());
            sweepAt = 0;
            var latest = topology.latest();
            sites.keySet().removeIf(id -> !latest.containsKey(id));
        }
        var active = topology.active();
        for (int k = 0; k < limit && sweepAt < sweep.size(); k++) {
            long id = sweep.get(sweepAt++);
            var r = active.get(id);
            if (r == null) continue;
            var kind = Integrity.kind(r);
            if (kind != Integrity.Kind.VESSEL && kind != Integrity.Kind.HEAT_SIDE) {
                sites.remove(id);
                continue;
            }
            sites.computeIfAbsent(id, x -> new Site(records.size())).kind = kind;
        }
    }

    /** One island's lookups for one pass: its nodes and pipes by id, which tags it holds, its model. */
    private static final class View {
        final PassiveIntervalSolver.Result result;
        final FluidThermodynamics model;
        final Map<Long, Integer> nodes = new HashMap<>(), pipes = new HashMap<>();
        final boolean[] holds;
        final boolean any;
        /** T4: a node holds a reactant of the light compounds' gas steps (a heat side's gas share is read; nothing else). */
        final boolean light;
        /** Per record (WP4d-2): an {@code equilibrium} record's two gases may both be on the island; false for any other. */
        final boolean[] gases;
        Map<Long, PipeTransfer> transfers;

        /** Whether the booked graph holds site {@code id}: its node, or its heat side's pipe (WPR-1). */
        boolean has(long id, Integrity.Kind kind) {
            return kind == Integrity.Kind.VESSEL ? nodes.containsKey(id) : pipes.containsKey(PhysicalFluidTopology.sideIdentity(id));
        }

        View(PassiveIntervalSolver.Result result, FluidThermodynamics model, List<Reaction> records) {
            this.result = result;
            this.model = model;
            var g = result.graph();
            for (int n = 0; n < g.reservoirs().size(); n++) nodes.put(g.reservoirs().get(n).id(), n);
            for (int e = 0; e < g.pipes().size(); e++) pipes.put(g.pipes().get(e).id(), e);
            TagModel tags = model.tagModel();
            holds = new boolean[tags.tagCount()];
            boolean found = false;
            for (var node : g.reservoirs()) {
                var held = node.inventory().tags();
                var moles = node.inventory().moles();
                for (int t = 0; t < holds.length; t++) {
                    if (holds[t]) continue;
                    if (held != null) holds[t] = held.total(t) > 0;
                    else for (int c = 0; c < moles.length && !holds[t]; c++) holds[t] = tags.profileAt(t, c) > 0 && moles[c] > 0;
                    found |= holds[t];
                }
            }
            // WP4d-2: a gas may be on the island where the model lists its compound (the speciation plan has its account's
            // entry) or a node holds its account other than 0 (a debt counts).
            gases = new boolean[records.size()];
            boolean salts = false;
            for (var record : records) salts |= record.law() instanceof Reaction.Equilibrium;
            if (salts) {
                var plan = tags.speciation();
                var account = new boolean[holds.length];
                // Only the accounts an equilibrium record uses are read.
                var read = new boolean[holds.length];
                for (var record : records) if (record.law() instanceof Reaction.Equilibrium) for (var use : record.uses())
                    for (int k = 0; k < holds.length; k++) if (tags.tags().get(k).id().equals(use.tag())) read[k] = true;
                for (int t = 0; t < account.length; t++) {
                    if (!read[t]) continue;
                    account[t] = plan != null && plan.ofTag(t) != null;
                    for (var node : g.reservoirs()) {
                        if (account[t]) break;
                        var held = node.inventory().tags();
                        account[t] = held != null && held.total(t) != 0;
                    }
                }
                for (int r = 0; r < records.size(); r++) {
                    if (!(records.get(r).law() instanceof Reaction.Equilibrium)) continue;
                    boolean both = true;
                    for (var use : records.get(r).uses()) {
                        int t = -1;
                        for (int k = 0; k < holds.length; k++) if (tags.tags().get(k).id().equals(use.tag())) { t = k; break; }
                        both &= t >= 0 && account[t];
                    }
                    gases[r] = both;
                    found |= both;
                }
            }
            // T4: the light compounds' gas steps may run where a node holds one of their reactants, tagged or not ({@link #light}).
            var cracking = tags.cracking();
            var light = cracking == null ? null : cracking.light();
            boolean reactant = false;
            if (light != null) for (var node : g.reservoirs()) {
                var moles = node.inventory().moles();
                for (int j = 0; j < light.steps() && !reactant; j++) { int c = light.component(light.reactant(j)); reactant = c >= 0 && c < moles.length && moles[c] > 0; }
                if (reactant) break;
            }
            this.light = reactant;
            any = found;
        }

        PipeTransfer transfer(long pipe) {
            if (transfers == null) {
                transfers = new HashMap<>();
                for (var t : result.pipeTransfers()) transfers.put(t.pipeId(), t);
            }
            return transfers.get(pipe);
        }
    }

    /**
     * The pass: discovery, then at most {@link #EVALUATIONS} sites whose island booked a span since their last evaluation
     * store their coefficients, round-robin; then each island whose coefficients changed gets its plan again, and an island
     * whose plan changed by value is told to the coordinator.
     */
    public void cadence() {
        discover(Integrity.SWEEP);
        var views = new HashMap<Long, View>();
        var changed = new TreeSet<Long>();
        int done = 0;
        long last = cursor;
        var order = new ArrayList<Map.Entry<Long, Site>>(sites.tailMap(cursor, false).entrySet());
        order.addAll(sites.headMap(cursor, true).entrySet());
        for (var e : order) {
            if (done >= EVALUATIONS) break;
            long id = e.getKey();
            var site = e.getValue();
            Long island = owner.apply(id);
            if (island == null) {
                if (site.island != Long.MIN_VALUE && site.any()) changed.add(site.island);
                if (site.burning && site.island != Long.MIN_VALUE) coordinator.decokesMoved(site.island);
                site.burning = false;
                Arrays.fill(site.coefficient, 0);
                Arrays.fill(site.deposit, 0);
                Arrays.fill(site.pressure, 0);
                Arrays.fill(site.atOnce, false);
                site.crack = new double[0]; site.crackList = List.of();
                site.gas = 0;
                site.entry = null;
                site.depositRate = 0;
                site.arrived = false;
                site.island = Long.MIN_VALUE;
                continue;
            }
            if (site.island != island) {
                // The site moved island (a split or merge): its old island loses its terms and its new island gains them
                // (WPR-1): its stored coefficients hold where it is, and the 1 % rule finds no change to rebuild by.
                if (site.island != Long.MIN_VALUE && site.any()) changed.add(site.island);
                if (site.any()) changed.add(island);
                site.arrived = site.island != Long.MIN_VALUE;
                if (site.burning && site.island != Long.MIN_VALUE) coordinator.decokesMoved(site.island);
                site.burning = false;
                site.island = island;
                site.evaluated = Long.MIN_VALUE;
            }
            var b = islands.get(island);
            if (b == null || b.end <= site.evaluated) continue;
            var view = views.get(island);
            if (view == null || view.result != b.result) {
                view = new View(b.result, coordinator.model(island), records);
                views.put(island, view);
            }
            // WPR-1: a site that arrived keeps its coefficients until a booking holds it.
            if (site.arrived && !view.has(id, site.kind)) continue;
            site.arrived = false;
            if (evaluate(id, site, view)) changed.add(island);
            // CK-2b: a coked side's screen; a change of its flag wakes its island, whose next dispatch reads it.
            if (site.kind == Integrity.Kind.HEAT_SIDE && screen(id, site, view)) coordinator.decokesMoved(island);
            site.evaluated = b.end;
            last = id;
            done++;
        }
        cursor = last;
        SolverDiagnostics.count(SolverDiagnostics.reactionEvaluations, done);
        // An island no site belongs to any more (merged, split or gone) leaves; its plan with it.
        var live = new HashSet<Long>();
        for (var site : sites.values()) live.add(site.island);
        islands.keySet().removeIf(island -> !live.contains(island));
        plans.keySet().removeIf(island -> !live.contains(island));
        for (long island : changed) rebuild(island);
        // WP5v: each island booked since the last pass tells the coordinator its nodes' contents, which a certificate's
        // flows were solved on; a particle vector moved by more than 1 % wakes it.
        particlesChecked.keySet().removeIf(island -> !islands.containsKey(island));
        for (var e : islands.entrySet()) {
            long end = e.getValue().end();
            if (particlesChecked.getOrDefault(e.getKey(), Long.MIN_VALUE) == end) continue;
            particlesChecked.put(e.getKey(), end);
            coordinator.particlesMoved(e.getKey(), e.getValue().result().graph());
        }
        // WP4d-3: each island's wet sides; an island whose wet side's wall holds salt is told, so a certified one ends its
        // certificate and its next slice carries the wall's offer (the coordinator compares by value, as for any plan).
        wetSides.clear();
        if (saltIndex >= 0) for (var e : sites.entrySet()) {
            var site = e.getValue();
            if (site.kind == Integrity.Kind.HEAT_SIDE && site.wet && site.island != Long.MIN_VALUE) wetSides.computeIfAbsent(site.island, x -> new ArrayList<>()).add(e.getKey());
        }
        for (var e : wetSides.entrySet()) {
            boolean salted = false;
            for (long device : e.getValue()) salted |= saltLoads.applyAsDouble(device) > 0;
            if (salted) coordinator.plansMoved(e.getKey());
        }
        // CK-2b: each island's burning sides, read at its dispatch (Reactions#decokes).
        burningSides.clear();
        for (var e : sites.entrySet()) {
            var site = e.getValue();
            if (site.burning && site.island != Long.MIN_VALUE) burningSides.computeIfAbsent(site.island, x -> new ArrayList<>()).add(e.getKey());
        }
        // WP4b-2: an island whose vessels hold the ions of a compound it does not list grows it.
        ionsChecked.keySet().removeIf(island -> !islands.containsKey(island));
        grown.keySet().removeIf(island -> !islands.containsKey(island));
        for (var e : islands.entrySet()) {
            long end = e.getValue().end();
            if (ionsChecked.getOrDefault(e.getKey(), Long.MIN_VALUE) == end) continue;
            ionsChecked.put(e.getKey(), end);
            ions(e.getKey(), e.getValue().result().graph());
            cracks(e.getKey(), e.getValue().result().graph());
            boundGases(e.getKey(), e.getValue().result().graph());
        }
    }
    /** Each island's last booking end its contents were told to the coordinator at (WP5v). */
    private final Map<Long, Long> particlesChecked = new HashMap<>();

    // ---------------- an island grows an ion's compound (WP4b-2 step 4) ----------------

    /** Each island's last booking end its ions were read at, and the records it has asked to grow for. */
    private final Map<Long, Long> ionsChecked = new HashMap<>();
    private final Map<Long, BitSet> grown = new HashMap<>();
    /** The vessels whose islands must grow before their ions can return to the compound: queued edits, applied on the engine's tick. */
    private final Set<Long> growth = new LinkedHashSet<>();

    /**
     * Island {@code island}'s ions on its last booked {@code graph} (plan 7.4, WP4b-2 step 4): each ionisation record whose
     * ion tag a vessel holds above 0 and whose volatile the package lists but the island's model does not asks once that the
     * island grow, through that vessel ({@link #grow}); its recompiled list holds the compound ({@code IslandSets.ions}).
     * Until then the ions stay a tag. One test per record and booking for an island whose model lists every volatile or
     * whose vessels hold no ions.
     */
    private void ions(long island, PassiveNetwork graph) {
        var model = coordinator.model(island);
        var names = model.compounds(); var whole = model.whole().compounds(); var tags = model.tagModel();
        for (int r = 0; r < records.size(); r++) {
            if (!(records.get(r).law() instanceof Reaction.Ionisation law) || law.volatileId() == null) continue;
            if (names.contains(law.volatileId()) || !whole.contains(law.volatileId())) continue;
            var asked = grown.computeIfAbsent(island, x -> new BitSet());
            if (asked.get(r)) continue;
            int t = -1;
            for (int k = 0; k < tags.tagCount(); k++) if (tags.tags().get(k).id().equals(law.ion())) { t = k; break; }
            if (t < 0) continue;
            for (var node : graph.reservoirs()) {
                var held = node.inventory().tags();
                if (node.kind() != PassiveNetwork.NodeKind.RESERVOIR || held == null || held.total(t) == 0) continue;
                asked.set(r); growth.add(node.id());
                break;
            }
        }
    }

    /**
     * Island {@code island}'s cracking products on its last booked {@code graph} (T2, choice 7 (a)): where a vessel holds
     * {@code cracked} above 0 on a carrier that cracks but is not ready (the island's model lacks a product of its row, or
     * hydrogen sulfide), the island asks once to grow, through that vessel ({@link #grow}); its recompiled list holds every
     * product of the law ({@code IslandSets.cracking}). Until then the {@code cracked} waits as a tag. Counted in
     * {@code crackingGrowths}. One test per carrier and booking for an island whose vessels hold none.
     */
    private void cracks(long island, PassiveNetwork graph) {
        if (crackingIndex < 0) return;
        var plan = coordinator.model(island).tagModel().cracking();
        if (plan == null) return;
        var asked = grown.computeIfAbsent(island, x -> new BitSet());
        if (asked.get(crackingIndex)) return;
        for (var node : graph.reservoirs()) {
            var held = node.inventory().tags();
            if (node.kind() != PassiveNetwork.NodeKind.RESERVOIR || held == null) continue;
            for (int c = 0; c < held.carriers() && c < plan.carriers(); c++) {
                if (!(plan.crackedOn(held, c) > 0) || plan.reactant(c) < 0 || plan.ready(c)) continue;
                asked.set(crackingIndex); growth.add(node.id());
                SolverDiagnostics.count(SolverDiagnostics.crackingGrowths);
                return;
            }
        }
    }

    /**
     * Island {@code island}'s list on its last booking (N1 of batch 2026-12-25-amine-absorption): where it lacks a compound that
     * binding an acid gas to an amine can make or give back ({@link IslandSets#boundGas}), the island asks once to grow, through
     * its first vessel ({@link #grow}). Every compile closes its list, so only an island loaded from a save that kept an older
     * list asks; one without a site of these reactions waits for an edit, as for the ions.
     */
    private void boundGases(long island, PassiveNetwork graph) {
        var model = coordinator.model(island);
        var set = new HashSet<>(model.compounds());
        if (model.wet()) set.add(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER);
        int listed = set.size();
        IslandSets.boundGas(set, model);
        if (set.size() == listed) return;
        var asked = grown.computeIfAbsent(island, x -> new BitSet());
        if (asked.get(records.size())) return;
        for (var node : graph.reservoirs()) if (node.kind() == PassiveNetwork.NodeKind.RESERVOIR) { asked.set(records.size()); growth.add(node.id()); return; }
    }

    /**
     * Queues, through {@code submit}, an edit of every vessel whose island must grow for its ions (its registration at its
     * next revision, which recompiles its island on the engine's schedule), as {@code ColumnOperation.grow} does; a vessel
     * with an event already queued waits for it. Nothing when none is waiting.
     */
    public void grow(java.util.function.Consumer<List<WorldTopologyLedger.Edit>> submit) {
        if (growth.isEmpty()) return;
        var waiting = List.copyOf(growth); growth.clear();
        for (long device : waiting) {
            var r = topology.latest().get(device);
            if (r == null) continue;
            if (topology.pending(device)) { growth.add(device); continue; }
            submit.accept(List.of(new WorldTopologyLedger.Edit(device, new WorldTopologyLedger.Registration(r.device(), r.spec(), Math.addExact(r.revision(), 1)))));
        }
    }

    /** Builds island {@code island}'s plan from its sites' stored coefficients; tells the coordinator if it changed by value. */
    private void rebuild(long island) {
        var nodes = new TreeMap<Long, List<TagPlan.Term>>();
        var pipes = new TreeMap<Long, List<TagPlan.Term>>();
        var atOnce = new TreeMap<Long, List<Integer>>();
        var salts = new TreeMap<Long, List<TagPlan.Salt>>();
        var cracks = new TreeMap<Long, List<TagPlan.Crack>>();
        var passages = new TreeMap<Long, List<TagPlan.Crack>>();
        var hot = new TreeSet<Long>();
        var entries = new TreeMap<Long, TagPlan.Entry>();
        for (var e : sites.entrySet()) {
            var site = e.getValue();
            if (site.island != island || !site.any()) continue;
            if (site.kind == Integrity.Kind.VESSEL && site.entry != null) entries.put(e.getKey(), site.entry);
            // T2: a vessel's cracking terms (k); T3: a heat side's (its passage share X), keyed by its pipe.
            if (crackingIndex >= 0) {
                var crack = new ArrayList<TagPlan.Crack>();
                for (int c = 0; c < site.crack.length; c++) if (site.crack[c] > 0) crack.add(new TagPlan.Crack(crackingIndex, c, site.crack[c]));
                if (!crack.isEmpty()) {
                    if (site.kind == Integrity.Kind.VESSEL) cracks.put(e.getKey(), crack);
                    else passages.put(PhysicalFluidTopology.sideIdentity(e.getKey()), crack);
                }
            }
            // T3 stage 2 and T4: a hot heat side's plug runs in the job, on its cuts or its light compounds' gas steps.
            if (site.kind == Integrity.Kind.HEAT_SIDE && site.hot) hot.add(PhysicalFluidTopology.sideIdentity(e.getKey()));
            var terms = new ArrayList<TagPlan.Term>();
            var listed = new ArrayList<Integer>();
            var salt = new ArrayList<TagPlan.Salt>();
            for (int r = 0; r < records.size(); r++) {
                if (site.coefficient[r] > 0) {
                    if (records.get(r).law() instanceof Reaction.Equilibrium) salt.add(new TagPlan.Salt(r, site.coefficient[r], site.pressure[r]));
                    else terms.add(new TagPlan.Term(r, site.coefficient[r], site.deposit[r]));
                }
                if (site.atOnce[r]) listed.add(r);
            }
            if (site.kind == Integrity.Kind.VESSEL) {
                if (!terms.isEmpty()) nodes.put(e.getKey(), terms);
                if (!listed.isEmpty()) atOnce.put(e.getKey(), listed);
            } else {
                if (!terms.isEmpty()) pipes.put(PhysicalFluidTopology.sideIdentity(e.getKey()), terms);
                if (!salt.isEmpty()) salts.put(PhysicalFluidTopology.sideIdentity(e.getKey()), salt);
            }
        }
        var plan = TagPlan.of(records, nodes, pipes, atOnce, salts, Map.of(), Map.of(), cracks, passages, hot, Map.of(), entries);
        SolverDiagnostics.count(SolverDiagnostics.reactionPlans);
        var before = plans.getOrDefault(island, TagPlan.EMPTY);
        if (plan.equals(before)) return;
        if (plan.empty()) plans.remove(island);
        else plans.put(island, plan);
        coordinator.plansMoved(island);
    }

    /** Stores site {@code id}'s coefficients from {@code view}; whether one of them changed. */
    private boolean evaluate(long id, Site site, View view) {
        var next = new double[records.size()];
        var parts = new double[records.size()];
        var bar = new double[records.size()];
        var listed = new boolean[records.size()];
        double[] rate = {0};
        // T2: the cracking terms are on the island's list; a site whose list changed starts again from none.
        var list = view.model.components();
        var crack = new double[list.size()];
        double gas = 0;
        TagPlan.Entry entry = null;
        boolean relisted = !site.crackList.equals(list);
        boolean dropped = false;
        if (relisted) { for (double k : site.crack) dropped |= k > 0; site.crack = new double[list.size()]; site.crackList = List.copyOf(list); }
        if (view.any) {
            var g = view.result.graph();
            if (site.kind == Integrity.Kind.VESSEL) {
                Integer n = view.nodes.get(id);
                var node = n == null ? null : g.reservoirs().get(n);
                if (node != null && !node.fixed() && !node.empty()) {
                    vessel(node.state(), view, next, listed);
                    cracking(node, view, crack);
                    // WP6 P3b: the salt law at entry, on the last committed state and the last interval's links into the vessel, at
                    // a vessel's 0.1 mm brine drop (a desalter is no island node: its unit lands its salt, batch 2026-11-26-desalter-unit).
                    var removal = com.wormzjl.icheme.science.fluid.network.SaltEntry.plan(view.model, view.result, n, viscosity -> com.wormzjl.icheme.science.fluid.network.Separation.DROPS);
                    if (removal != null && (removal.salt() > 0 || removal.hydrolysable() > 0))
                        entry = new TagPlan.Entry(removal.salt(), removal.hydrolysable(), removal.number(), removal.wash());
                }
            } else {
                Integer e = view.pipes.get(PhysicalFluidTopology.sideIdentity(id));
                // WPK-1: the clean wall's area, the one the coke's kilograms are per (never the compiled, narrowed passage's).
                site.area = Integrity.cleanWall(topology.active().get(id));
                if (e != null) {
                    side(g, g.pipes().get(e), site.area, view, next, parts, bar, rate, crack);
                    gas = gasPassage(g, g.pipes().get(e), view);
                }
            }
        } else if (view.light && site.kind == Integrity.Kind.HEAT_SIDE) {
            // T4: an island that holds no tag: only its heat sides' gas share.
            var g = view.result.graph();
            Integer e = view.pipes.get(PhysicalFluidTopology.sideIdentity(id));
            if (e != null) gas = gasPassage(g, g.pipes().get(e), view);
        }
        boolean moved = dropped, deposits = false;
        for (int c = 0; c < crack.length; c++) if (moves(site.crack[c], crack[c])) { site.crack[c] = crack[c]; moved = true; }
        if (moves(site.gas, gas)) { site.gas = gas; moved = true; }
        if (site.entry == null ? entry != null : entry == null || moves(site.entry.salt(), entry.salt()) || moves(site.entry.hydrolysable(), entry.hydrolysable())) { site.entry = entry; moved = true; }
        // T3 stage 2: a heat side's switch, on its warm form's largest share: hot from HOT, warm again below WARM. T4: the
        // light compounds' gas share counts as a cut's.
        if (site.kind == Integrity.Kind.HEAT_SIDE) {
            double largest = gas;
            for (double x : crack) largest = Math.max(largest, x);
            boolean hot = site.hot ? largest >= WARM : largest >= HOT;
            if (hot != site.hot) { site.hot = hot; moved = true; }
        }
        for (int r = 0; r < next.length; r++) {
            double old = site.coefficient[r], now = next[r];
            if (moves(old, now) || moves(site.deposit[r], parts[r]) || moves(site.pressure[r], bar[r])) {
                site.coefficient[r] = now;
                site.deposit[r] = parts[r];
                site.pressure[r] = bar[r];
                moved = true;
                if (records.get(r).law() instanceof Reaction.ThresholdDeposit) deposits = true;
            }
            if (site.atOnce[r] != listed[r]) {
                site.atOnce[r] = listed[r];
                moved = true;
            }
        }
        // WP4d-3: whether a heat side washes, and its wall's area; read at every evaluation, no 1 % rule.
        if (site.kind == Integrity.Kind.HEAT_SIDE && saltIndex >= 0) wet(id, topology.active().get(id), site, view);
        // The deposit growth moves with its record's X and d (one evaluation, one set of numbers); on the static path, where
        // no term carries it, by the same 1 % rule on itself.
        if (deposits || moves(site.depositRate, rate[0])) site.depositRate = rate[0];
        return moved;
    }

    /**
     * Heat side {@code id}'s wash state from {@code view} (WP4d-3): wet where its colder end that is not empty holds free water
     * and liquid water passed its pipe in either direction; its clean wall's area ({@link Integrity#cleanWall} of
     * registration {@code r}, the area the wall's load is per).
     */
    private static void wet(long id, WorldTopologyLedger.Registration r, Site site, View view) {
        site.wet = false;
        Integer e = view.nodes.isEmpty() ? null : view.pipes.get(PhysicalFluidTopology.sideIdentity(id));
        if (e == null) return;
        var g = view.result.graph(); var pipe = g.pipes().get(e);
        var a = g.reservoirs().get(pipe.first()); var b = g.reservoirs().get(pipe.second());
        if (a.empty() && b.empty()) return;
        var cold = a.empty() ? b : b.empty() ? a : b.state().temperature() < a.state().temperature() ? b : a;
        site.area = r == null ? 0 : Integrity.cleanWall(r);
        if (!FluidThermodynamics.holdsPhase(cold.state(), FluidThermodynamics.AQUEOUS)) return;
        var transfer = view.transfer(pipe.id());
        if (transfer == null) return;
        int w = view.model.componentCount() - 1;
        for (var stream : new PipeTransfer.Stream[]{transfer.forward(), transfer.reverse()}) {
            var phases = stream.phaseMoles();
            if (phases[0][w] + phases[1][w] > 0) { site.wet = true; return; }
        }
    }

    /** Whether a stored value {@code old} is replaced by {@code now}: a move above {@link #MOVE} of the larger, or across 0. */
    private static boolean moves(double old, double now) {
        return (old > 0) != (now > 0) || Math.abs(now - old) > MOVE * Math.max(Math.abs(now), Math.abs(old));
    }

    /**
     * Record {@code r}'s first used tag on {@code view}'s axis is held, and {@code site} serves the record; an
     * {@code equilibrium} record's two gases may both be on the island ({@link View#gases}, WP4d-2).
     */
    private boolean applies(int r, View view, Reaction.Site at) {
        var record = records.get(r);
        // The speciation law is no transformation of a site (WP4b-1): no term, no evaluation; nor is a compound's account
        // (WPK-2), which the exchange at an interval's start settles; nor is a step of the combustion mechanism (CK-1), which
        // its own module runs; nor is a catalytic law (K1), which uses no tag and which the reactor's cycle runs at the catalyst bed.
        if (record.law() instanceof Reaction.Ionisation || record.law() instanceof Reaction.Account || record.law() instanceof Reaction.Kinetic
                || record.law() instanceof Reaction.Catalytic || !record.sites().contains(at)) return false;
        // T2: the thermal cracking law uses no tag; it serves a vessel (T2) and a heat side's passage (T3) on a model with the
        // law's plan; a column's bottom takes it in its own cycle (BottomSite), not here.
        if (record.law() instanceof Reaction.Cracking) return (at == Reaction.Site.VESSEL || at == Reaction.Site.HEAT_SIDE) && view.model.tagModel().cracking() != null;
        if (record.law() instanceof Reaction.Equilibrium) return view.gases[r];
        var tags = view.model.tagModel().tags();
        String used = record.uses().getFirst().tag();
        for (int t = 0; t < tags.size(); t++) if (tags.get(t).id().equals(used)) return view.holds[t];
        return false;
    }

    /** Whether {@code state} lies in record {@code r}'s window: the temperature first, then the phases. */
    private boolean inside(int r, FluidThermodynamics.State state) {
        var window = records.get(r).window();
        if (state.temperature() < window.minimumKelvin()) return false;
        if (window.oil() && !FluidThermodynamics.holdsPhase(state, FluidThermodynamics.OIL)) return false;
        if (window.freeWater() && !FluidThermodynamics.holdsPhase(state, FluidThermodynamics.AQUEOUS)) return false;
        if (window.freeWaterForbidden() && FluidThermodynamics.holdsPhase(state, FluidThermodynamics.AQUEOUS)) return false;
        return !window.gas() || FluidThermodynamics.holdsPhase(state, FluidThermodynamics.GAS);
    }

    /** A vessel at {@code state}: each first-order record's {@code k(T)}, each at-once record listed. */
    private void vessel(FluidThermodynamics.State state, View view, double[] next, boolean[] listed) {
        for (int r = 0; r < records.size(); r++) {
            // A salt in a vessel is WP4d-4's.
            if (records.get(r).law() instanceof Reaction.Equilibrium || !applies(r, view, Reaction.Site.VESSEL) || !inside(r, state)) continue;
            var law = records.get(r).law();
            if (law instanceof Reaction.FirstOrder first) {
                SolverDiagnostics.count(SolverDiagnostics.reactionRates);
                next[r] = first.k(state.temperature());
            } else if (law instanceof Reaction.Transfer) listed[r] = true;
        }
    }

    /**
     * A vessel {@code node}'s cracking terms (T2, plan 7.1): where the cracking record applies and its state lies in the
     * record's window, per carrier the vessel holds that cracks ({@code CrackingPlan.reactant}), {@code k = Table.rate(c, T)}
     * into {@code crack}, kept only at or above {@link #CRACK_SCREEN} over the island's interval. One {@code reactionRates}
     * count per carrier evaluated.
     */
    private void cracking(PassiveNetwork.Reservoir node, View view, double[] crack) {
        if (crackingIndex < 0 || !applies(crackingIndex, view, Reaction.Site.VESSEL) || !inside(crackingIndex, node.state())) return;
        var plan = view.model.tagModel().cracking();
        var moles = node.inventory().moles();
        double t = node.state().temperature(), interval = view.result.advancedSeconds();
        for (int c = 0; c < crack.length && c < moles.length; c++) {
            if (plan.reactant(c) < 0 || !(moles[c] > 0)) continue;
            SolverDiagnostics.count(SolverDiagnostics.reactionRates);
            double k = plan.rate(c, t);
            if (k * interval >= CRACK_SCREEN) crack[c] = k;
        }
    }

    /**
     * A heat side on {@code pipe}: each first-order record's {@code X} over the passage, and the threshold record's
     * ({@link #coking}). Its window reads the hotter end; its residence time the oil liquid's volume flow
     * ({@link #volumeFlow}); no oil liquid moved, no term. Each {@code equilibrium} record's salt term ({@link #salt}),
     * on the colder end, into {@code next} (its constant) and {@code bar} (its pressure). The cracking record's passage
     * shares into {@code crack} ({@link #passage}, T3).
     */
    private void side(PassiveNetwork g, PassiveNetwork.Pipe pipe, double area, View view, double[] next, double[] parts, double[] bar, double[] rate, double[] crack) {
        var a = g.reservoirs().get(pipe.first());
        var b = g.reservoirs().get(pipe.second());
        if (a.empty() && b.empty()) return;
        var cold = a.empty() ? b : b.empty() ? a : b.state().temperature() < a.state().temperature() ? b : a;
        for (int r = 0; r < records.size(); r++)
            if (records.get(r).law() instanceof Reaction.Equilibrium law && applies(r, view, Reaction.Site.HEAT_SIDE)) salt(r, law, cold.state(), next, bar);
        var hot = a.empty() ? b : b.empty() ? a : b.state().temperature() > a.state().temperature() ? b : a;
        if (crackingIndex >= 0 && applies(crackingIndex, view, Reaction.Site.HEAT_SIDE) && inside(crackingIndex, hot.state())) passage(pipe, a, b, view, crack);
        double tau = Double.NaN;
        for (int r = 0; r < records.size(); r++) {
            if (records.get(r).law() instanceof Reaction.ThresholdDeposit law) {
                if (applies(r, view, Reaction.Site.HEAT_SIDE) && inside(r, hot.state())) coking(r, law, pipe, area, hot, view, next, parts, rate);
                continue;
            }
            if (!applies(r, view, Reaction.Site.HEAT_SIDE) || !(records.get(r).law() instanceof Reaction.FirstOrder first) || !inside(r, hot.state())) continue;
            if (Double.isNaN(tau)) {
                double flow = volumeFlow(view, pipe, a, b, false);
                double volume = pipe.volume();
                tau = flow > 0 && volume > 0 ? volume / flow : 0;
            }
            if (!(tau > 0)) return;
            double in = (a.empty() ? b : a).state().temperature(), out = (b.empty() ? a : b).state().temperature();
            SolverDiagnostics.count(SolverDiagnostics.reactionRates, 3);
            next[r] = Reaction.passage(first.k(in, (in + out) / 2, out), tau);
        }
    }

    /**
     * A heat side's cracking terms (T3, stage 1; plan 7.1): per carrier that cracks ({@code CrackingPlan.reactant}) and that
     * the passage moved, {@code X_c = 1 - exp(-k_c tau)}, {@code k_c} Simpson's mean of {@code Table.rate} at the two ends'
     * temperatures and their middle ({@link Reaction.FirstOrder#k(double, double, double)}'s form), {@code tau} the passage's
     * volume over the whole stream's volume flow ({@link #volumeFlow}: a vapour cracks too), kept only at or above
     * {@link #CRACK_SCREEN} of the carrier, into {@code crack}. Three {@code reactionRates} counts per carrier evaluated.
     */
    /**
     * T4: a heat side's largest share of the light compounds' gas steps ({@code CrackingPlan.light}), 0 for none: per reactant
     * the passage's gas row moved, {@code X = 1 - exp(-tau sum_j k_j)} over its steps, {@code k_j} Simpson's mean of the forward
     * constant at the two ends' temperatures and their middle, {@code tau} as {@link #passage}'s; kept only at or above
     * {@link #CRACK_SCREEN}, and 0 where the hotter end is below the cracking record's {@code minimum_kelvin} (owner,
     * 2026-11-23: the cuts' floor; a still side's residence time made a 458 K side hot). Three {@code reactionRates} counts
     * per step evaluated.
     */
    private double gasPassage(PassiveNetwork g, PassiveNetwork.Pipe pipe, View view) {
        var cracking = view.model.tagModel().cracking();
        var light = cracking == null ? null : cracking.light();
        if (light == null) return 0;
        var a = g.reservoirs().get(pipe.first()); var b = g.reservoirs().get(pipe.second());
        if (a.empty() && b.empty()) return 0;
        // The cuts' floor is the gas steps' too: below the cracking record's window on the hotter end, no share at any
        // residence time.
        var hot = a.empty() ? b : b.empty() ? a : b.state().temperature() > a.state().temperature() ? b : a;
        if (crackingIndex >= 0 && hot.state().temperature() < records.get(crackingIndex).window().minimumKelvin()) return 0;
        var transfer = view.transfer(pipe.id());
        if (transfer == null) return 0;
        double flow = volumeFlow(view, pipe, a, b, true), volume = pipe.volume();
        double tau = flow > 0 && volume > 0 ? volume / flow : 0;
        if (!(tau > 0)) return 0;
        double in = (a.empty() ? b : a).state().temperature(), out = (b.empty() ? a : b).state().temperature(), middle = (in + out) / 2;
        var forward = transfer.forward().phaseMoles()[2]; var reverse = transfer.reverse().phaseMoles()[2];
        int species = light.species().size();
        var k = new double[species];
        for (int j = 0; j < light.steps(); j++) {
            int i = light.reactant(j), c = light.component(i);
            if (c < 0 || c >= forward.length || !(forward[c] + reverse[c] > 0)) continue;
            SolverDiagnostics.count(SolverDiagnostics.reactionRates, 3);
            k[i] += (light.forward(j, in) + 4 * light.forward(j, middle) + light.forward(j, out)) / 6;
        }
        double largest = 0;
        for (double v : k) if (v > 0) largest = Math.max(largest, Reaction.passage(v, tau));
        return largest >= CRACK_SCREEN ? largest : 0;
    }

    private void passage(PassiveNetwork.Pipe pipe, PassiveNetwork.Reservoir a, PassiveNetwork.Reservoir b, View view, double[] crack) {
        var plan = view.model.tagModel().cracking();
        var transfer = view.transfer(pipe.id());
        if (transfer == null) return;
        double flow = volumeFlow(view, pipe, a, b, true), volume = pipe.volume();
        double tau = flow > 0 && volume > 0 ? volume / flow : 0;
        if (!(tau > 0)) return;
        double in = (a.empty() ? b : a).state().temperature(), out = (b.empty() ? a : b).state().temperature(), middle = (in + out) / 2;
        var forward = transfer.forward().phaseMoles(); var reverse = transfer.reverse().phaseMoles();
        for (int c = 0; c < crack.length && c < forward[0].length; c++) {
            double moved = 0;
            for (int p = 0; p < 3; p++) moved += forward[p][c] + reverse[p][c];
            if (plan.reactant(c) < 0 || !(moved > 0)) continue;
            SolverDiagnostics.count(SolverDiagnostics.reactionRates, 3);
            double k = (plan.rate(c, in) + 4 * plan.rate(c, middle) + plan.rate(c, out)) / 6;
            double x = Reaction.passage(k, tau);
            if (x >= CRACK_SCREEN) crack[c] = x;
        }
    }

    /**
     * Surface coking at a heat side (WP4s, S1 to S7): on the bulk state of its hotter end {@code hot}, its oil liquid's
     * properties ({@link SurfaceCoking#oilLiquid}) at the speed its oil liquid's mass flow gives through the first section,
     * the law's formation {@code F} and removal {@code R} on the reference bore, the crude's factor {@code p} from the
     * precursors its oil liquid holds and the scale {@code s} of the fouling time. A stock with its own contents gets the tag
     * term: of the asphaltenes passing at {@code m_a} kg/s the share {@code X = min(1, s p F k_d rho_d A / m_a)} cokes, its
     * deposit part {@code d = max(0, F - R) / F} leaves for the wall and the rest becomes {@code coke_fines}; the wall grows
     * at {@code d X m_a / (k_d rho_d A)}, which is {@code s p max(0, F - R)} until all of the asphaltenes coke, so the mass
     * the tag ledger books on the wall is what the deposit holds. A stock without own contents (the static path) grows the
     * wall at {@code s p max(0, F - R)} with no term. The fouling switch off: nothing. {@code A} is the side's clean wall
     * ({@code wall}, {@link Integrity#cleanWall}; WPK-1), the area the wall's coke load is per.
     */
    private void coking(int r, Reaction.ThresholdDeposit law, PassiveNetwork.Pipe pipe, double wall, PassiveNetwork.Reservoir hot, View view, double[] next, double[] parts, double[] rate) {
        var s = settings.get();
        if (!s.fouling()) return;
        var transfer = view.transfer(pipe.id());
        double seconds = view.result.advancedSeconds();
        var sections = pipe.sections();
        if (transfer == null || !(seconds > 0) || sections.isEmpty()) return;
        var mw = view.model.molecularWeights();
        double moved = 0;
        for (var stream : new PipeTransfer.Stream[]{transfer.forward(), transfer.reverse()}) {
            var oil = stream.phaseMoles()[0];
            for (int c = 0; c < oil.length; c++) moved += oil[c] * mw[c];
        }
        double flow = moved / seconds;
        if (!(flow > 0)) return;
        var oil = SurfaceCoking.oilLiquid(view.model, hot.state(), com.wormzjl.icheme.science.fluid.network.NetworkReduction.particles(view.model, hot));
        if (oil == null) return;
        SolverDiagnostics.count(SolverDiagnostics.reactionRates);
        var held = hot.inventory().tags();
        var precursors = SurfaceCoking.precursors(view.model.tagModel(), held, hot.inventory().moles(), hot.state(), oil.mass());
        double p = law.factor(precursors[0], precursors[1], precursors[2]);
        if (!(p > 0)) return;
        double speed = flow / oil.density() / sections.getFirst().area();
        var terms = law.terms(oil.density(), speed, oil.viscosity(), oil.heatCapacity(), oil.conductivity(), oil.temperature());
        double scale = law.scale(s.asymptoteProcessHours());
        if (held == null) {
            rate[0] = law.rate(scale, p, terms);
            return;
        }
        double asphaltenes = precursors[1] * flow, perResistance = FoulingLaw.DEPOSIT_CONDUCTIVITY * FoulingLaw.DEPOSIT_DENSITY * wall;
        if (!(asphaltenes > 0) || !(wall > 0) || !(terms.formation() > 0)) return;
        double x = Math.min(1, scale * p * terms.formation() * perResistance / asphaltenes), d = terms.depositShare();
        next[r] = x;
        parts[r] = d;
        rate[0] = d * x * asphaltenes / perResistance;
    }

    /**
     * A salt term at a heat side (WP4d-2, plan 7.5): where the stream's colder end holds a gas phase and lies in the record's
     * window (its free water forbidden: a wet end has none), {@code K} at that end's temperature (the stream's, not the
     * wall's skin: the plan's simplification) and its pressure in bar; the tag pass applies them to what passed. {@code K}
     * moves 1 % per 0.075 K at 400 K, so an island whose cold end drifts gets a new plan at most once per cadence; a certified
     * island's last result does not move, so its plan stays.
     */
    private void salt(int r, Reaction.Equilibrium law, FluidThermodynamics.State cold, double[] next, double[] bar) {
        if (!FluidThermodynamics.holdsPhase(cold, FluidThermodynamics.GAS) || !inside(r, cold)) return;
        SolverDiagnostics.count(SolverDiagnostics.reactionRates);
        next[r] = law.constant(cold.temperature());
        bar[r] = cold.pressure() / 1e5;
    }

    /**
     * The volume flow through {@code pipe} over the last interval that a passage's residence time reads, m³/s; the record's
     * kind chooses the form. {@code whole} (the cracking record, T3): the whole stream's, every phase's volume as the
     * transfer states it at its donor (both directions) over the interval's seconds, as {@code Decoke.passage} reads it.
     * Otherwise the oil liquid's (D-r10): the oil-liquid moles it moved (both directions), as mass over each end's oil-liquid
     * density, over the interval's seconds; the mean of the two ends, an end without oil liquid taking the other's. 0 when
     * nothing (no oil liquid) moved or neither end holds oil liquid.
     */
    static double volumeFlow(View view, PassiveNetwork.Pipe pipe, PassiveNetwork.Reservoir a, PassiveNetwork.Reservoir b, boolean whole) {
        var transfer = view.transfer(pipe.id());
        double seconds = view.result.advancedSeconds();
        if (transfer == null || !(seconds > 0)) return 0;
        if (whole) {
            double volume = 0;
            for (var stream : new PipeTransfer.Stream[]{transfer.forward(), transfer.reverse()}) for (double v : stream.phaseVolumes()) volume += v;
            return volume / seconds;
        }
        var mw = view.model.molecularWeights();
        double mass = 0;
        for (var stream : new PipeTransfer.Stream[]{transfer.forward(), transfer.reverse()}) {
            var oil = stream.phaseMoles()[0];
            for (int c = 0; c < oil.length; c++) mass += oil[c] * mw[c];
        }
        if (!(mass > 0)) return 0;
        double ra = oilDensity(a, mw), rb = oilDensity(b, mw);
        if (!(ra > 0)) ra = rb;
        if (!(rb > 0)) rb = ra;
        if (!(ra > 0)) return 0;
        return (mass / ra + mass / rb) / 2 / seconds;
    }

    /** {@code node}'s oil-liquid density, kg/m³; 0 for none. */
    private static double oilDensity(PassiveNetwork.Reservoir node, double[] mw) {
        if (node.empty() || !FluidThermodynamics.holdsPhase(node.state(), FluidThermodynamics.OIL)) return 0;
        double volume = FluidThermodynamics.phaseVolume(node.state(), FluidThermodynamics.OIL);
        var moles = FluidThermodynamics.phaseMoles(node.state(), FluidThermodynamics.OIL);
        double mass = 0;
        for (int c = 0; c < moles.length; c++) mass += moles[c] * mw[c];
        return volume > 0 ? mass / volume : 0;
    }
}
