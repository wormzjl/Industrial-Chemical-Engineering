package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.TagModel;
import java.util.*;
import java.util.function.LongFunction;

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

    /** A site: its kind, its coefficient per record (0: no term), its at-once records, its island at its last evaluation. */
    private static final class Site {
        Integrity.Kind kind;
        final double[] coefficient;
        final boolean[] atOnce;
        long island = Long.MIN_VALUE, evaluated = Long.MIN_VALUE;

        Site(int records) {
            coefficient = new double[records];
            atOnce = new boolean[records];
        }

        boolean any() {
            for (int r = 0; r < coefficient.length; r++) if (coefficient[r] > 0 || atOnce[r]) return true;
            return false;
        }
    }

    /** An island's last booked span: its result and the online tick it ended at. */
    private record Booked(PassiveIntervalSolver.Result result, long end) {}

    private final WorldTopologyLedger topology;
    private final LongFunction<Long> owner;
    private final IslandCoordinator coordinator;
    private final List<Reaction> records;
    private final TreeMap<Long, Site> sites = new TreeMap<>();
    private final Map<Long, Booked> islands = new HashMap<>();
    private final Map<Long, TagPlan> plans = new HashMap<>();
    private List<Long> sweep = List.of();
    private int sweepAt;
    private long cursor = Long.MIN_VALUE;

    /** {@code records}: the catalog's transformation records ({@code MaterialCatalog.reactions}), in its order. */
    public Reactions(WorldTopologyLedger topology, LongFunction<Long> owner, IslandCoordinator coordinator, List<Reaction> records) {
        this.topology = Objects.requireNonNull(topology);
        this.owner = Objects.requireNonNull(owner);
        this.coordinator = Objects.requireNonNull(coordinator);
        this.records = List.copyOf(records);
        discover(Integer.MAX_VALUE);
    }

    /** The plan island {@code island}'s next slice applies: {@link TagPlan#EMPTY} for none (the same instance). */
    public TagPlan plan(long island) {
        return plans.getOrDefault(island, TagPlan.EMPTY);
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
        Map<Long, PipeTransfer> transfers;

        View(PassiveIntervalSolver.Result result, FluidThermodynamics model) {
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
                Arrays.fill(site.coefficient, 0);
                Arrays.fill(site.atOnce, false);
                site.island = Long.MIN_VALUE;
                continue;
            }
            if (site.island != island) {
                // The site moved island (a split or merge): its old island loses its terms.
                if (site.island != Long.MIN_VALUE && site.any()) changed.add(site.island);
                site.island = island;
                site.evaluated = Long.MIN_VALUE;
            }
            var b = islands.get(island);
            if (b == null || b.end <= site.evaluated) continue;
            var view = views.get(island);
            if (view == null || view.result != b.result) {
                view = new View(b.result, coordinator.model(island));
                views.put(island, view);
            }
            if (evaluate(id, site, view)) changed.add(island);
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
    }

    /** Builds island {@code island}'s plan from its sites' stored coefficients; tells the coordinator if it changed by value. */
    private void rebuild(long island) {
        var nodes = new TreeMap<Long, List<TagPlan.Term>>();
        var pipes = new TreeMap<Long, List<TagPlan.Term>>();
        var atOnce = new TreeMap<Long, List<Integer>>();
        for (var e : sites.entrySet()) {
            var site = e.getValue();
            if (site.island != island || !site.any()) continue;
            var terms = new ArrayList<TagPlan.Term>();
            var listed = new ArrayList<Integer>();
            for (int r = 0; r < records.size(); r++) {
                if (site.coefficient[r] > 0) terms.add(new TagPlan.Term(r, site.coefficient[r]));
                if (site.atOnce[r]) listed.add(r);
            }
            if (site.kind == Integrity.Kind.VESSEL) {
                if (!terms.isEmpty()) nodes.put(e.getKey(), terms);
                if (!listed.isEmpty()) atOnce.put(e.getKey(), listed);
            } else if (!terms.isEmpty()) pipes.put(PhysicalFluidTopology.sideIdentity(e.getKey()), terms);
        }
        var plan = TagPlan.of(records, nodes, pipes, atOnce);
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
        var listed = new boolean[records.size()];
        if (view.any) {
            var g = view.result.graph();
            if (site.kind == Integrity.Kind.VESSEL) {
                Integer n = view.nodes.get(id);
                var node = n == null ? null : g.reservoirs().get(n);
                if (node != null && !node.fixed() && !node.empty()) vessel(node.state(), view, next, listed);
            } else {
                Integer e = view.pipes.get(PhysicalFluidTopology.sideIdentity(id));
                if (e != null) side(g, g.pipes().get(e), view, next);
            }
        }
        boolean moved = false;
        for (int r = 0; r < next.length; r++) {
            double old = site.coefficient[r], now = next[r];
            if ((old > 0) != (now > 0) || Math.abs(now - old) > MOVE * Math.max(Math.abs(now), Math.abs(old))) {
                site.coefficient[r] = now;
                moved = true;
            }
            if (site.atOnce[r] != listed[r]) {
                site.atOnce[r] = listed[r];
                moved = true;
            }
        }
        return moved;
    }

    /** Record {@code r}'s first used tag on {@code view}'s axis is held, and {@code site} serves the record. */
    private boolean applies(int r, View view, Reaction.Site at) {
        var record = records.get(r);
        if (!record.sites().contains(at) || record.law() instanceof Reaction.ThresholdDeposit) return false;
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
        return !window.gas() || FluidThermodynamics.holdsPhase(state, FluidThermodynamics.GAS);
    }

    /** A vessel at {@code state}: each first-order record's {@code k(T)}, each at-once record listed. */
    private void vessel(FluidThermodynamics.State state, View view, double[] next, boolean[] listed) {
        for (int r = 0; r < records.size(); r++) {
            if (!applies(r, view, Reaction.Site.VESSEL) || !inside(r, state)) continue;
            var law = records.get(r).law();
            if (law instanceof Reaction.FirstOrder first) {
                SolverDiagnostics.count(SolverDiagnostics.reactionRates);
                next[r] = first.k(state.temperature());
            } else if (law instanceof Reaction.Transfer) listed[r] = true;
        }
    }

    /**
     * A heat side on {@code pipe}: each first-order record's {@code X} over the passage. Its window reads the hotter end;
     * its residence time the oil liquid's volume flow ({@link #oilVolumeFlow}); no oil liquid moved, no term.
     */
    private void side(PassiveNetwork g, PassiveNetwork.Pipe pipe, View view, double[] next) {
        var a = g.reservoirs().get(pipe.first());
        var b = g.reservoirs().get(pipe.second());
        if (a.empty() && b.empty()) return;
        var hot = a.empty() ? b : b.empty() ? a : b.state().temperature() > a.state().temperature() ? b : a;
        double tau = Double.NaN;
        for (int r = 0; r < records.size(); r++) {
            if (!applies(r, view, Reaction.Site.HEAT_SIDE) || !(records.get(r).law() instanceof Reaction.FirstOrder first) || !inside(r, hot.state())) continue;
            if (Double.isNaN(tau)) {
                double flow = oilVolumeFlow(view, pipe, a, b);
                double volume = volume(pipe);
                tau = flow > 0 && volume > 0 ? volume / flow : 0;
            }
            if (!(tau > 0)) return;
            double in = (a.empty() ? b : a).state().temperature(), out = (b.empty() ? a : b).state().temperature();
            SolverDiagnostics.count(SolverDiagnostics.reactionRates, 3);
            next[r] = Reaction.passage(first.k(in, (in + out) / 2, out), tau);
        }
    }

    /** A passage's volume, m³: each section's length times its bore area times its parallel channels. */
    static double volume(PassiveNetwork.Pipe pipe) {
        double v = 0;
        for (var s : pipe.sections()) v += s.length() * s.area();
        return v;
    }

    /**
     * The oil liquid's volume flow through {@code pipe} over the last interval, m³/s (D-r10): the oil-liquid moles it moved
     * (both directions), as mass over each end's oil-liquid density, over the interval's seconds; the mean of the two ends,
     * an end without oil liquid taking the other's. 0 when no oil liquid moved or neither end holds oil liquid.
     */
    static double oilVolumeFlow(View view, PassiveNetwork.Pipe pipe, PassiveNetwork.Reservoir a, PassiveNetwork.Reservoir b) {
        var transfer = view.transfer(pipe.id());
        double seconds = view.result.advancedSeconds();
        if (transfer == null || !(seconds > 0)) return 0;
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

    /**
     * An oil liquid's properties for the surface coking law (WP4s, S4): density kg/m3, viscosity Pa s, heat capacity J/kgK,
     * conductivity W/mK, at the state's temperature K, and its mass in kg.
     */
    public record OilLiquid(double density, double viscosity, double heatCapacity, double conductivity, double temperature, double mass) {}
    /** The chord over which an oil liquid's heat capacity is read, K: from this far below its temperature to it. */
    static final double CHORD_KELVIN = 1;

    /**
     * {@code state}'s oil liquid's properties, from the calls the liquid film of D15 uses: its slot's viscosity
     * ({@code slotViscosity}), the petroleum conductivity rule at its temperature ({@link com.wormzjl.icheme.science.fluid.network.HeatCurve#oilConductivity}),
     * and its heat capacity as the enthalpy chord of the oil liquid alone from two to one {@link #CHORD_KELVIN} below its
     * temperature (an oil at its bubble point is all liquid there). Null without oil liquid, or where a property is refused or not
     * positive and finite.
     */
    public static OilLiquid oilLiquid(FluidThermodynamics model, FluidThermodynamics.State state) {
        if (!FluidThermodynamics.holdsPhase(state, FluidThermodynamics.OIL)) return null;
        int slot = state.slot(FluidThermodynamics.OIL);
        var moles = FluidThermodynamics.phaseMoles(state, FluidThermodynamics.OIL);
        double volume = FluidThermodynamics.phaseVolume(state, FluidThermodynamics.OIL), t = state.temperature(), mass = 0;
        var mw = model.molecularWeights();
        for (int c = 0; c < moles.length; c++) mass += moles[c] * mw[c];
        if (slot < 0 || !(volume > 0) || !(mass > 0)) return null;
        try {
            double mu = model.slotViscosity(state, slot, null, null);
            var low = model.flashTP(t - 2 * CHORD_KELVIN, state.pressure(), moles, () -> {});
            var high = model.flashTP(t - CHORD_KELVIN, state.pressure(), moles, () -> {});
            double cp = (high.enthalpy() - low.enthalpy()) / mass / CHORD_KELVIN;
            double k = com.wormzjl.icheme.science.fluid.network.HeatCurve.oilConductivity(t);
            if (!(mu > 0) || !(cp > 0) || !Double.isFinite(mu + cp)) return null;
            return new OilLiquid(mass / volume, mu, cp, k, t, mass);
        } catch (IllegalArgumentException refused) {
            return null;
        }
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
