package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.reaction.CrackingPlug;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.thermo.NumericalBox;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The hot coil in the engine's job (batch 2026-11-16-solute-reaction-system, T3 stage 2): per hot passage of the plan
 * ({@link TagPlan#hotIds}, the server's switch), before the solve, the plug ({@link CrackingPlug}) on the island's committed
 * interval. On a complete pass the pipe takes the reaction heat {@code q} (J/kg, above 0 where the light compounds' steps run back) on the snapshot, a fired coil
 * the same {@code q} in its demand ({@link FiredCoil#reaction}), and the plan the paid cracking ({@link TagPlan#withPaid}: per
 * carrier {@code w_c X_c} kg per kg of the stream, posted as {@code cracked_paid} in place of the passage's warm terms). A
 * pass that does not complete leaves the passage warm for the slice, and so does a pipe still over the committed interval
 * (the engine's rest rule, {@code SolidEventIntegrator.still}): it gets no pass. Every other fired coil's reaction heat is 0, so a stale
 * one never stays. As {@code Decoke.apply}: the heat and the paid mass of a slice come from one pass.
 *
 * <p>The passage, read on the committed interval as {@code Decoke.passage} reads it: the donor is the end the larger mass
 * left (a reversed flow marches from its own donor), the inlet its state (the other end's where it gave all it held); the
 * residence time the passage's volume over the whole stream's volume flow, both directions (the warm form's,
 * {@code Reactions.volumeFlow}); the mass flow the donor direction's. The reacting mass per kg of the stream
 * {@code w_c = max(0, m_c - S_c - C_c) / m}: {@code m_c} the carrier's mass moved, {@code S_c} the spent tags it carried
 * (dissolved: the donor's spent kg over its liquid mass of the carrier, times the liquid mass moved) and {@code C_c} the
 * cracked mass it carried ({@code cracked} and {@code cracked_paid}, bound: the donor's kg over its mass of the carrier,
 * times the mass moved), {@code m} the whole mass moved. No tag is a reactant.</p>
 *
 * <p>The heat capacity is the donor stream's mean on its own heat curve ({@link HeatCurve#sample}, the curve the step
 * solver samples for the side, the same span): {@code cp = (h(T_out) - h_in) / (T_out - T_in)}, {@code T_out} the coil's set
 * point, or the side's outlet without reaction ({@link HeatSide}'s march); a two-phase stream so marches as one stream with
 * its mean {@code cp}. A fired coil's demand is {@code D = h(T_set) - h_in} and its cap the duty at its limit over the mass
 * flow ({@link CrackingPlug#hold}); an exchanger side gives each cell's heat of its march without reaction, even over its
 * share of the residence time; another heat law its heat, even.</p>
 *
 * <p>T4: on a model whose plan holds the light compounds' steps ({@code CrackingPlan.light}), the same march takes their gas
 * steps ({@link CrackingPlug.Gas}): the species' gas moles per kg of the stream from the transfer's gas row (both directions,
 * the whole mass moved), the other gas inert, the donor's pressure, and the moles each cut's cracking makes of them. The moles
 * the steps change leave as the species' accounts ({@link TagPlan.Burn}: kg per kg of what passes, a gain or a debt, summed
 * with a decoking burn on the same pipe), settled into the compounds at the receiver at 0 J: the pipe takes the steps'
 * standard heat. A passage with the light compounds and no cut runs the gas steps alone.</p>
 */
public final class CrackingCoil {
    private CrackingCoil() {
    }

    /**
     * A hot passage's pass: its reaction heat (J/kg), its wall heat (J/kg), its outlet (K), its paid kg per kg by carrier, its
     * largest share, and (T4) the light compounds' accounts it books (null for none) with the steps' extents (mol/kg).
     */
    public record Term(double joulePerKg, double wall, double outlet, double[] kgPerKg, double largest, TagPlan.Burn accounts, double[] extents) {
        public Term(double joulePerKg, double wall, double outlet, double[] kgPerKg, double largest) { this(joulePerKg, wall, outlet, kgPerKg, largest, null, new double[0]); }
        public Term { kgPerKg = kgPerKg.clone(); extents = extents.clone(); }
        @Override public double[] kgPerKg() { return kgPerKg.clone(); }
        @Override public double[] extents() { return extents.clone(); }
    }

    /** What a job solves with: its snapshot, its plan (with the paid cracking) and the terms by pipe id. */
    public record Applied(PassiveNetwork snapshot, TagPlan plan, Map<Long, Term> terms) {
        public Applied { terms = Map.copyOf(terms); }
    }

    /** The slice's hot coils, in the job before the solve, after {@code Decoke.apply}: its reaction heat adds to a pipe's. */
    public static Applied apply(FluidThermodynamics model, PassiveIntervalSolver.Result committed, PassiveNetwork snapshot, TagPlan plan, Runnable checkpoint) {
        var cracking = model.tagModel().cracking();
        var terms = new TreeMap<Long, Term>();
        var paid = new TreeMap<Long, List<TagPlan.Crack>>();
        var burns = new TreeMap<Long, TagPlan.Burn>();
        if (cracking != null && committed != null && !plan.hotIds().isEmpty()) {
            var still = still(committed);
            for (long id : plan.hotIds()) {
                if (still.contains(id)) continue;
                var warm = plan.passages(id);
                if (warm.isEmpty() && cracking.light() == null) continue;
                var law = lawOf(snapshot, id);
                if (law == null) continue;
                var term = pass(model, committed, id, law, cracking, checkpoint);
                if (term == null) continue;
                terms.put(id, term);
                if (term.accounts() != null) burns.put(id, term.accounts());
                if (warm.isEmpty()) continue;
                var list = new ArrayList<TagPlan.Crack>();
                int record = warm.getFirst().reaction();
                for (int c = 0; c < term.kgPerKg().length; c++) if (term.kgPerKg()[c] > 0) list.add(new TagPlan.Crack(record, c, Math.min(1, term.kgPerKg()[c])));
                if (!list.isEmpty()) paid.put(id, list);
            }
        }
        List<PassiveNetwork.Pipe> pipes = null;
        for (int e = 0; e < snapshot.pipes().size(); e++) {
            var pipe = snapshot.pipes().get(e);
            var term = terms.get(pipe.id());
            var next = pipe;
            if (term != null) next = next.withReactionHeat(pipe.reactionHeat() + term.joulePerKg());
            if (next.heat() instanceof FiredCoil coil) next = next.withHeat(coil.withReaction(term == null ? 0 : term.joulePerKg()));
            if (next == pipe || next.equals(pipe)) continue;
            if (pipes == null) pipes = new ArrayList<>(snapshot.pipes());
            pipes.set(e, next);
        }
        var solved = pipes == null ? snapshot : new PassiveNetwork(snapshot.reservoirs(), pipes, snapshot.scheduledTransfers());
        var next = plan.withPaid(paid);
        if (!burns.isEmpty()) next = next.withBurns(merged(plan, burns));
        return new Applied(solved, next, terms);
    }

    /** The plan's burns with the coils' accounts {@code burns} added by pipe, a tag on both summed (T4: a decoking burn and a coil's accounts on one pipe). */
    static Map<Long, TagPlan.Burn> merged(TagPlan plan, Map<Long, TagPlan.Burn> burns) {
        var out = new TreeMap<Long, TagPlan.Burn>();
        for (long id : plan.burnIds()) out.put(id, plan.burn(id));
        for (var e : burns.entrySet()) {
            var old = out.get(e.getKey());
            if (old == null) { out.put(e.getKey(), e.getValue()); continue; }
            var sum = new TreeMap<Integer, Double>();
            for (var b : new TagPlan.Burn[]{old, e.getValue()}) { var t = b.tags(); var k = b.kgPerKg(); for (int i = 0; i < t.length; i++) sum.merge(t[i], k[i], Double::sum); }
            out.put(e.getKey(), new TagPlan.Burn(sum.keySet().stream().mapToInt(Integer::intValue).toArray(), sum.values().stream().mapToDouble(Double::doubleValue).toArray()));
        }
        return out;
    }

    /**
     * The pipes still over the committed interval, by id: the engine's rest rule ({@link SolidEventIntegrator#still}) on each
     * transfer's mean mass flow, both directions. A roundoff flow is no stream: it has no residence time (the passage's volume
     * over a vanishing volume flow, 1.6e22 s at 1.9e-19 kg/s) and reacts nothing, so its passage stays warm for the slice.
     */
    private static Set<Long> still(PassiveIntervalSolver.Result committed) {
        var transfers = committed.pipeTransfers();
        double seconds = committed.advancedSeconds();
        if (!(seconds > 0)) return Set.of();
        var flows = new double[transfers.size()];
        for (int i = 0; i < flows.length; i++) flows[i] = (transfers.get(i).forward().massKg() + transfers.get(i).reverse().massKg()) / seconds;
        var rest = SolidEventIntegrator.still(flows);
        var ids = new HashSet<Long>();
        for (int i = 0; i < flows.length; i++) if (rest[i]) ids.add(transfers.get(i).pipeId());
        return ids;
    }

    private static HeatLaw lawOf(PassiveNetwork graph, long id) {
        for (var p : graph.pipes()) if (p.id() == id) return p.heat();
        return null;
    }

    /** One hot passage's pass on {@code committed}; null where it has no passage, nothing reacts, or the march did not complete. */
    static Term pass(FluidThermodynamics model, PassiveIntervalSolver.Result committed, long id, HeatLaw law, com.wormzjl.icheme.science.solute.CrackingPlan cracking, Runnable checkpoint) {
        double seconds = committed.advancedSeconds();
        if (!(seconds > 0)) return null;
        var graph = committed.graph();
        PassiveNetwork.Pipe pipe = null;
        for (var p : graph.pipes()) if (p.id() == id) { pipe = p; break; }
        PipeTransfer transfer = null;
        for (var t : committed.pipeTransfers()) if (t.pipeId() == id) { transfer = t; break; }
        if (pipe == null || transfer == null) return null;
        boolean forward = transfer.forward().massKg() >= transfer.reverse().massKg();
        var stream = forward ? transfer.forward() : transfer.reverse();
        double mass = transfer.forward().massKg() + transfer.reverse().massKg();
        if (!(stream.massKg() > 0) || !(mass > 0)) return null;
        var a = graph.reservoirs().get(pipe.first()); var b = graph.reservoirs().get(pipe.second());
        var from = forward ? a : b;
        var donor = from.empty() ? (forward ? b : a) : from;
        if (donor.empty()) return null;
        int donorIndex = donor == a ? pipe.first() : pipe.second();
        double volume = 0;
        for (var s : new PipeTransfer.Stream[]{transfer.forward(), transfer.reverse()}) for (double v : s.phaseVolumes()) volume += v;
        double tau = volume > 0 ? pipe.volume() * seconds / volume : 0;
        if (!(tau > 0)) return null;
        // The reacting mass per kg of the stream, by carrier.
        var mw = model.molecularWeights();
        var axis = model.tagModel();
        var held = donor.inventory().tags() != null ? donor.inventory().tags() : axis.defaults(donor.inventory().moles());
        var moles = donor.inventory().moles();
        var state = donor.state();
        double[] liquid = state.liquidAmounts(), aqueous = state.aqueousAmounts(), vapour = state.vaporAmounts();
        var spent = cracking.spent();
        int carriers = Math.min(cracking.carriers(), mw.length);
        var reactants = new ArrayList<Integer>(); var shares = new ArrayList<Double>(); var at = new ArrayList<Integer>();
        for (int c = 0; c < carriers; c++) {
            int r = cracking.reactant(c);
            if (r < 0) continue;
            double moved = 0, movedLiquid = 0;
            for (var s : new PipeTransfer.Stream[]{transfer.forward(), transfer.reverse()}) {
                var rows = s.phaseMoles();
                moved += rows[0][c] + rows[1][c] + rows[2][c]; movedLiquid += rows[0][c] + rows[1][c];
            }
            if (!(moved > 0)) continue;
            double carrier = moles[c] * mw[c], total = liquid[c] + aqueous[c] + vapour[c];
            double liquidShare = total > 0 ? (liquid[c] + aqueous[c]) / total : 0;
            double dissolved = 0;
            for (int t : spent) if (t != cracking.paid()) dissolved += Math.max(0, held.get(t, c));
            double bound = Math.max(0, held.get(cracking.cracked(), c)) + (cracking.paid() >= 0 ? Math.max(0, held.get(cracking.paid(), c)) : 0);
            double carriedSpent = carrier * liquidShare > 0 ? Math.min(1, dissolved / (carrier * liquidShare)) * movedLiquid * mw[c] : 0;
            double carriedCracked = carrier > 0 ? Math.min(1, bound / carrier) * moved * mw[c] : 0;
            double w = Math.max(0, moved * mw[c] - carriedSpent - carriedCracked) / mass;
            if (!(w > 0)) continue;
            reactants.add(r); shares.add(w); at.add(c);
        }
        var gas = gas(cracking, transfer, mass, mw, at, state.pressure());
        if (reactants.isEmpty() && gas == null) return null;
        var feed = new CrackingPlug.Feed(cracking.table(), reactants.stream().mapToInt(Integer::intValue).toArray(), shares.stream().mapToDouble(Double::doubleValue).toArray(), gas);
        // The donor stream's heat curve, as the step solver samples a side's.
        var port = pipe.portAt(donorIndex);
        double[] amounts = PortStreams.endMoles(model, state, port, pipe.volume());
        double hIn = PortStreams.endSpecificEnthalpy(model, state, port, pipe.volume()), tIn = state.temperature();
        double low = Math.max(NumericalBox.MINIMUM_TEMPERATURE, Math.min(tIn, law.coldest()) - 10), high = Math.min(NumericalBox.MAXIMUM_TEMPERATURE, Math.max(tIn, law.hottest()) + 10);
        if (!(high > low)) return null;
        var curve = HeatCurve.sample(model, amounts, state.pressure(), low, high, law.films(), NetworkReduction.particles(model, donor), checkpoint);
        double massFlow = stream.massKg() / seconds;
        CrackingPlug.Result r; double wall; int passes, steps; long evaluations;
        if (law instanceof FiredCoil coil) {
            double demand = curve.enthalpyAt(coil.setTemperature()) - hIn, rise = coil.setTemperature() - tIn;
            double cp = rise > 0 && demand > 0 ? demand / rise : capacity(curve, tIn);
            double cap = coil.available() > 0 ? coil.available() / massFlow : 0;
            var held2 = CrackingPlug.hold(feed, tIn, cp, tau, demand, cap);
            r = held2.pass(); wall = held2.wall(); passes = held2.rounds(); steps = held2.steps(); evaluations = held2.evaluations();
        } else {
            var segments = new ArrayList<CrackingPlug.Segment>();
            wall = 0;
            if (law instanceof HeatSide side && side.routing() == HeatRouting.SERIES) {
                double share = side.active() * (1 - side.bypass()), cell = side.area() / side.cells(), value = hIn, part = tau / side.cells();
                double back = side.returnedTo(curve, hIn, forward ? massFlow : -massFlow) / side.cells();
                for (int k = 0; k < side.cells(); k++) {
                    double next = curve.march(value, (1 - side.bypass()) * massFlow, cell, side.wallTemperature(forward ? k : side.cells() - 1 - k));
                    double q = share * (next - value) + back;
                    segments.add(new CrackingPlug.Segment(part, q / part)); wall += q; value = next;
                }
            } else {
                double q = law.heat(curve, hIn, massFlow) / massFlow;
                segments.add(new CrackingPlug.Segment(tau, q / tau)); wall = q;
            }
            double tOut = curve.temperatureAt(hIn + wall), rise = tOut - tIn;
            double cp = Math.abs(rise) > 1e-6 ? wall / rise : capacity(curve, tIn);
            if (!(cp > 0)) cp = capacity(curve, tIn);
            r = CrackingPlug.run(feed, tIn, cp, segments); passes = 1; steps = r.steps(); evaluations = r.evaluations();
        }
        SolverDiagnostics.count(SolverDiagnostics.crackingPlugs, passes);
        SolverDiagnostics.count(SolverDiagnostics.crackingPlugSteps, steps);
        SolverDiagnostics.count(SolverDiagnostics.crackingPlugEvaluations, evaluations);
        if (!r.complete()) return null;
        var kg = new double[mw.length];
        for (int i = 0; i < at.size(); i++) kg[at.get(i)] = feed.w()[i] * r.x()[i];
        return new Term(r.heat(), wall, r.outlet(), kg, r.largest(), accounts(cracking.light(), r.extents()), r.extents());
    }

    /**
     * The light compounds' gas steps of a pass (T4), or null where the plan has none or the stream carries none of their
     * species and no cut makes one: per kg of the whole mass moved {@code mass}, the species' gas moles (the transfer's gas row,
     * both directions), the other gas's moles, the moles each feed term's cut makes per kg cracked, the pressure {@code pascal}.
     */
    static CrackingPlug.Gas gas(com.wormzjl.icheme.science.solute.CrackingPlan cracking, PipeTransfer transfer, double mass, double[] mw, List<Integer> at, double pascal) {
        var light = cracking.light();
        if (light == null) return null;
        int species = light.species().size();
        var amounts = new double[species];
        double inert = 0;
        var index = new int[mw.length];
        java.util.Arrays.fill(index, -1);
        for (int i = 0; i < species; i++) if (light.component(i) >= 0 && light.component(i) < mw.length) index[light.component(i)] = i;
        for (var s : new PipeTransfer.Stream[]{transfer.forward(), transfer.reverse()}) {
            var row = s.phaseMoles()[2];
            for (int c = 0; c < Math.min(row.length, mw.length); c++) {
                double v = Math.max(0, row[c]) / mass;
                if (index[c] >= 0) amounts[index[c]] += v; else inert += v;
            }
        }
        var made = new double[at.size()][species];
        boolean any = false;
        for (double v : amounts) any |= v > 0;
        for (int t = 0; t < at.size(); t++) {
            int c = at.get(t);
            var products = cracking.products(c); var yields = cracking.yields(c);
            for (int p = 0; p < products.length; p++) if (products[p] < mw.length && index[products[p]] >= 0 && mw[products[p]] > 0) {
                made[t][index[products[p]]] += yields[p] / mw[products[p]];
                any = true;
            }
        }
        if (!any) return null;
        return new CrackingPlug.Gas(light, light.nu(), light.heats(), amounts, inert, pascal, made, light.reversible(), light.atoms());
    }

    /** The accounts the extents {@code xi} book (T4): per species {@code sum_j nu_ij xi_j} moles as kg of its account per kg; null for none. */
    static TagPlan.Burn accounts(com.wormzjl.icheme.science.solute.LightCrackingPlan light, double[] xi) {
        if (light == null || xi.length == 0) return null;
        int species = light.species().size();
        var tags = new ArrayList<Integer>(); var kg = new ArrayList<Double>();
        boolean any = false;
        for (int i = 0; i < species; i++) {
            double n = 0;
            for (int j = 0; j < xi.length; j++) n += light.nu(j)[i] * xi[j];
            tags.add(light.account(i)); kg.add(n * light.accountMolarMass(i));
            any |= n != 0;
        }
        if (!any) return null;
        return new TagPlan.Burn(tags.stream().mapToInt(Integer::intValue).toArray(), kg.stream().mapToDouble(Double::doubleValue).toArray());
    }

    /** The curve's slope at {@code kelvin}, J/kg K, over a 1 K step: the heat capacity where the pass's own span gives none. */
    private static double capacity(HeatCurve curve, double kelvin) {
        return curve.enthalpyAt(kelvin + 1) - curve.enthalpyAt(kelvin);
    }
}
