package com.wormzjl.icheme.science.combustion;

import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.IdealGasThermo;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Decoking a coked heat side from the plug (CK-2, {@code COMBUSTION_PLAN.md} K10 to K12; S2 to S6 of the decoking plan).
 * Pure and static. The passage is a plug ({@link Plug#run}, adiabatic, {@link #TOLERANCE}): the gas that passed in an
 * interval, at the hotter end's temperature and pressure, over the clean wall's area, for the passage's volume over the
 * stream's volume flow. Per kg of what passes it gives the change of the mechanism's six species as their accounts (kg),
 * the coke used (by mass: the kg the accounts gain in sum) and the standard heat ({@code -sum dn Hf}: on the engine's datum,
 * the heat the stream must be given beside the accounts).
 */
public final class Decoke {
    private Decoke() {
    }

    /** K10: a coked side gets no term while the coke's flux at the inlet state is below this, kg/(m² s). */
    public static final double NEGLIGIBLE = 1e-9;
    /** S4: a term never takes more than this share of the wall's coke over the last interval's mass passed. */
    public static final double CAP = .5;
    /**
     * A clean wall (K13), kg of coke per m² of clean wall: 1 nm of coke at 1 200 kg/m³, 1e-9 m²K/W. A wall at or below it is
     * not screened; a slice that would leave no more than {@code CLEAN area} takes all that is left.
     */
    public static final double CLEAN = 1.2e-6;
    /** The plug's tolerance. */
    public static final double TOLERANCE = 1e-4;
    /** The gas row of a {@link PipeTransfer.Stream}'s {@code phaseMoles} (rows: the oil liquid 0, the aqueous liquid 1, the gas 2). */
    public static final int GAS_ROW = 2;
    /** kg of carbon per mole: the flux's unit only; the wall's coke is booked by the accounts' mass. */
    static final double CARBON = .012011;
    /** The central difference of the frozen heat capacity, K. */
    static final double FROZEN_STEP = .05;

    /**
     * What a passage needs of the island's model: the mechanism; per species (its order) the account tag on the model's axis
     * and the tag's molar mass, kg/mol; per conserved component of the model (its order) the ideal-gas thermochemistry of a
     * gas that is not a species (an inert, K12), null for the species and for a gas without one (a diluent).
     */
    public record Setup(Mechanism mechanism, int[] accountTags, double[] accountMolarMass, IdealGasThermo[] inerts, int[] speciesComponent) {
        public Setup {
            Objects.requireNonNull(mechanism);
            accountTags = accountTags.clone(); accountMolarMass = accountMolarMass.clone(); inerts = inerts.clone(); speciesComponent = speciesComponent.clone();
            int m = mechanism.species().size();
            if (accountTags.length != m || accountMolarMass.length != m || speciesComponent.length != m) throw new IllegalArgumentException("decoke: one account per species");
        }
        @Override public int[] accountTags() { return accountTags.clone(); }
        @Override public double[] accountMolarMass() { return accountMolarMass.clone(); }

        /**
         * The setup of {@code model} under {@code mechanism} and {@code reactions} (the catalog's records): each species' account
         * is the tag of the {@code account} record of its compound; the inerts are the model's other compounds with
         * thermochemistry in {@code thermo}. Null where a species has no account on the model's axis: such an island gets no term.
         */
        public static Setup of(FluidThermodynamics model, Mechanism mechanism, List<Reaction> reactions, java.util.function.Function<String, IdealGasThermo> thermo) {
            var tagModel = model.tagModel();
            if (tagModel == null) return null;
            int m = mechanism.species().size();
            var tags = new int[m]; var molar = new double[m]; var at = new int[m];
            var components = model.components();
            for (int i = 0; i < m; i++) {
                String id = mechanism.species().get(i);
                at[i] = components.indexOf(id);
                tags[i] = -1;
                for (var record : reactions) {
                    if (!(record.law() instanceof Reaction.Account law) || !law.compound().equals(id)) continue;
                    String tag = record.uses().getFirst().tag();
                    for (int t = 0; t < tagModel.tagCount(); t++) if (tagModel.tags().get(t).id().equals(tag)) { tags[i] = t; molar[i] = tagModel.tags().get(t).molarMass(); }
                }
                if (tags[i] < 0 || !tagModel.accountAt(tags[i])) return null;
            }
            var inerts = new IdealGasThermo[components.size()];
            for (int c = 0; c < components.size(); c++) if (mechanism.index(components.get(c)) < 0) inerts[c] = thermo.apply(components.get(c));
            return new Setup(mechanism, tags, molar, inerts, at);
        }
    }

    /**
     * A passage over an interval: the plug's feed (mol/s), the inlet end's pressure (Pa, K14), the mass passed (kg) and its
     * flow (kg/s), and the residence time (s, K11).
     */
    public record Passage(Feed feed, double pascal, double massKg, double massFlow, double residence) {
    }

    /**
     * The passage of pipe {@code pipeId} over {@code last} (an island's committed interval): the direction with the larger
     * mass passed (the other is ignored), over {@code last.advancedSeconds()}. Species {@code i}: its gas-phase moles passed
     * ({@link #GAS_ROW}) per second plus its account (the donor node's account kg over its mass, times the mass passed per
     * second, over the tag's molar mass; a debt lowers it), floored at 0. Inerts (K12): every other gas component with
     * thermochemistry; the remaining gas moles are the diluent. {@code heatCapacity}: the stream's frozen heat capacity per kg
     * at the inlet end ({@link #frozenHeatCapacity}) times the mass flow, less the species' and the inerts' {@code n cp(T)},
     * at or above 0; false gives 0 (the screen reads no temperature change). The temperature and pressure: the inlet end's,
     * the donor the gas came from (K14); where the donor is empty at the interval's end (it gave all it held), the other
     * end's. Null where the pipe is not in {@code last}, no gas passed, the volume passed is 0, or both ends are empty.
     */
    public static Passage passage(FluidThermodynamics model, PassiveIntervalSolver.Result last, long pipeId, Setup setup, boolean heatCapacity) {
        double seconds = last.advancedSeconds();
        if (!(seconds > 0)) return null;
        var graph = last.graph();
        PassiveNetwork.Pipe pipe = null;
        for (var p : graph.pipes()) if (p.id() == pipeId) { pipe = p; break; }
        PipeTransfer transfer = null;
        for (var t : last.pipeTransfers()) if (t.pipeId() == pipeId) { transfer = t; break; }
        if (pipe == null || transfer == null) return null;
        boolean forward = transfer.forward().massKg() >= transfer.reverse().massKg();
        var stream = forward ? transfer.forward() : transfer.reverse();
        if (!(stream.massKg() > 0)) return null;
        var a = graph.reservoirs().get(pipe.first()); var b = graph.reservoirs().get(pipe.second());
        if (a.empty() && b.empty()) return null;
        var from = forward ? a : b;
        var inlet = from.empty() ? (forward ? b : a) : from;
        double volume = 0;
        for (double v : stream.phaseVolumes()) volume += v;
        var gas = stream.phaseMoles()[GAS_ROW];
        double gasMoles = 0;
        for (double n : gas) gasMoles += n;
        if (!(gasMoles > 0) || !(volume > 0)) return null;
        var mechanism = setup.mechanism(); int m = mechanism.species().size();
        var donor = from;
        var mw = model.molecularWeights();
        double donorMass = 0;
        for (int c = 0; c < mw.length; c++) donorMass += donor.inventory().moles()[c] * mw[c];
        var held = donor.inventory().tags();
        double massFlow = stream.massKg() / seconds;
        var amounts = new double[m];
        boolean[] species = new boolean[gas.length];
        double speciesGas = 0;
        for (int i = 0; i < m; i++) {
            int c = setup.speciesComponent[i];
            double n = c >= 0 ? gas[c] / seconds : 0;
            if (c >= 0) { species[c] = true; speciesGas += gas[c]; }
            if (held != null && donorMass > 0) n += held.total(setup.accountTags[i]) / donorMass * massFlow / setup.accountMolarMass[i];
            amounts[i] = Math.max(0, n);
        }
        var inerts = new java.util.ArrayList<Feed.Inert>();
        double inertGas = 0;
        for (int c = 0; c < gas.length; c++) {
            if (species[c] || !(gas[c] > 0) || setup.inerts[c] == null) continue;
            inerts.add(new Feed.Inert(setup.inerts[c], gas[c] / seconds)); inertGas += gas[c];
        }
        double diluent = Math.max(0, gasMoles - speciesGas - inertGas) / seconds;
        double t = inlet.state().temperature(), capacity = 0;
        if (heatCapacity) {
            capacity = frozenHeatCapacity(model, inlet.state()) * massFlow;
            for (int i = 0; i < m; i++) capacity -= amounts[i] * mechanism.thermo(i).cp(t);
            for (var inert : inerts) capacity -= inert.moles() * inert.thermo().cp(t);
            capacity = Math.max(0, capacity);
        }
        var feed = new Feed(amounts, inerts, capacity, t, diluent);
        double residence = pipe.volume() * seconds / volume;
        return new Passage(feed, inlet.state().pressure(), stream.massKg(), massFlow, residence);
    }

    /**
     * The frozen heat capacity of {@code state}, J/(kg K): its fluid enthalpy on its own phase amounts
     * ({@link FluidThermodynamics#state}, no flash) at {@code T ± FROZEN_STEP}, over the step and its fluid mass. A passage
     * changes no phase in the plug.
     */
    static double frozenHeatCapacity(FluidThermodynamics model, FluidThermodynamics.State state) {
        double t = state.temperature(), p = state.pressure();
        var up = model.state(t + FROZEN_STEP, p, state.vaporAmounts(), state.liquidAmounts(), state.aqueousAmounts());
        var down = model.state(t - FROZEN_STEP, p, state.vaporAmounts(), state.liquidAmounts(), state.aqueousAmounts());
        var mw = model.molecularWeights(); double mass = 0;
        for (var amounts : new double[][]{state.vaporAmounts(), state.liquidAmounts(), state.aqueousAmounts()}) for (int c = 0; c < mw.length; c++) mass += amounts[c] * mw[c];
        return mass > 0 ? (up.fluidEnthalpy() - down.fluidEnthalpy()) / (2 * FROZEN_STEP) / mass : 0;
    }

    /** The coke's flux at {@code feed}'s state (K10), kg/(m² s): the surface steps' rates over {@code area} m², no march. */
    public static double flux(Mechanism mechanism, Feed feed, double pascal, double area) {
        if (!(area > 0) || !(feed.totalMoles() > 0)) return 0;
        var out = new double[mechanism.steps().size()];
        mechanism.rates(feed.amounts(), feed.inertMoles() + feed.diluentMoles(), feed.kelvin(), pascal, 1, area, out, new Mechanism.Tally());
        double carbon = 0;
        for (int j = 0; j < out.length; j++) if (mechanism.steps().get(j).surface()) carbon += out[j];
        return carbon * CARBON / area;
    }

    /** A burning side at a dispatch: its pipe, the coke its wall holds (kg, load times area) and the clean wall's area, m². */
    public record Request(long pipeId, double cokeKg, double area) {}

    /** A slice's requests, with the island model's setup; {@link #NONE} for none. Immutable: built on the server, read by the job. */
    public record Requests(Setup setup, List<Request> list) {
        public static final Requests NONE = new Requests(null, List.of());
        public Requests {
            list = List.copyOf(list);
            if (!list.isEmpty()) Objects.requireNonNull(setup, "decoke requests need their setup");
        }
        public boolean empty() { return list.isEmpty(); }
    }

    /** What a job solves with: its snapshot (each burning pipe at its term's heat), its plan (with the burns), the terms by pipe id, the plug's evaluations. */
    public record Applied(PassiveNetwork snapshot, com.wormzjl.icheme.science.reaction.TagPlan plan, Map<Long, Term> terms, long evaluations) {
        public Applied { terms = Map.copyOf(terms); }
    }

    /**
     * The slice's decoking, in the job before the solve (CK-2b): per request, its passage over {@code committed} (the island's
     * committed interval, with the heat capacity), its term, then the pipe takes {@code withReactionHeat(joulePerKg)} on the
     * snapshot and the plan a {@link com.wormzjl.icheme.science.reaction.TagPlan.Burn} of the six accounts. No committed
     * interval, a request without a passage or a term: no term, the snapshot and plan as given. The heat and the accounts of a
     * slice so come from one term. Counts {@code decokeEvaluations}.
     */
    public static Applied apply(FluidThermodynamics model, PassiveIntervalSolver.Result committed, PassiveNetwork snapshot, com.wormzjl.icheme.science.reaction.TagPlan plan, Requests requests) {
        if (requests.empty() || committed == null) return new Applied(snapshot, plan, Map.of(), 0);
        var setup = requests.setup();
        var terms = new java.util.TreeMap<Long, Term>();
        var burns = new java.util.TreeMap<Long, com.wormzjl.icheme.science.reaction.TagPlan.Burn>();
        long evaluations = 0;
        for (var request : requests.list()) {
            var passage = passage(model, committed, request.pipeId(), setup, true);
            if (passage == null) continue;
            var term = term(setup.mechanism(), passage, request.area(), setup.accountMolarMass, request.cokeKg());
            if (term == null) continue;
            evaluations += term.evaluations();
            terms.put(request.pipeId(), term);
            burns.put(request.pipeId(), new com.wormzjl.icheme.science.reaction.TagPlan.Burn(setup.accountTags, term.kgPerKg()));
        }
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.count(com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.decokeEvaluations, evaluations);
        if (terms.isEmpty()) return new Applied(snapshot, plan, Map.of(), evaluations);
        var pipes = new java.util.ArrayList<PassiveNetwork.Pipe>(snapshot.pipes().size());
        for (var pipe : snapshot.pipes()) {
            var term = terms.get(pipe.id());
            pipes.add(term == null ? pipe : pipe.withReactionHeat(term.joulePerKg()));
        }
        var solved = new PassiveNetwork(snapshot.reservoirs(), pipes, snapshot.scheduledTransfers());
        return new Applied(solved, plan.withBurns(burns), terms, evaluations);
    }

    /**
     * A slice's term per kg of what passes: the six accounts' kg ({@code kgPerKg}, the mechanism's species order, either
     * sign), the coke used ({@code cokePerKg}, their sum: the mass closes exactly) and the heat to give the stream, J/kg;
     * whether the cap scaled it, whether a gas step ran below its fit, whether the plug's march was complete, its rate
     * evaluations.
     */
    public record Term(double[] kgPerKg, double cokePerKg, double joulePerKg, boolean capped, boolean belowFit, boolean complete, long evaluations) {
        public Term { kgPerKg = kgPerKg.clone(); }
        @Override public double[] kgPerKg() { return kgPerKg.clone(); }
    }

    /**
     * The term of {@code passage} over {@code area} m² of clean wall holding {@code cokeKg} kg: the plug's change of each
     * species times its account's molar mass ({@code accountMolarMass}) over the mass flow, the coke their sum, the standard
     * heat over the mass flow; then the cap (S4) {@code f = min(1, CAP cokeKg / (cokePerKg massKg))} scales all three. Where
     * the coke left, {@code cokeKg - f cokePerKg massKg}, would be at or below {@code CLEAN area} (K13), the slice takes all
     * of it: {@code f = min(1, cokeKg / (cokePerKg massKg))}. The wall is lowered by what the tag pass books, so nothing
     * leaves it unbooked. Null where the coke used is not above 0 (the surface steps never lay carbon down).
     */
    public static Term term(Mechanism mechanism, Passage passage, double area, double[] accountMolarMass, double cokeKg) {
        var feed = passage.feed();
        var r = Plug.run(mechanism, feed, passage.pascal(), passage.residence(), area, Energy.adiabatic(), TOLERANCE);
        var in = feed.amounts(); var out = r.amounts();
        var kg = new double[in.length];
        double coke = 0;
        for (int i = 0; i < in.length; i++) { kg[i] = (out[i] - in[i]) * accountMolarMass[i] / passage.massFlow(); coke += kg[i]; }
        if (!(coke > 0)) return null;
        double heat = r.standardHeat() / passage.massFlow();
        double f = Math.min(1, CAP * cokeKg / (coke * passage.massKg()));
        if (cokeKg - f * coke * passage.massKg() <= CLEAN * area) f = Math.min(1, cokeKg / (coke * passage.massKg()));
        boolean capped = f < 1;
        if (capped) { coke = 0; for (int i = 0; i < kg.length; i++) { kg[i] *= f; coke += kg[i]; } heat *= f; }
        return new Term(kg, coke, heat, capped, r.belowFit(), r.complete(), r.evaluations());
    }
}
