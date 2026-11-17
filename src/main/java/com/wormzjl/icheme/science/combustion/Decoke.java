package com.wormzjl.icheme.science.combustion;

import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.IdealGasThermo;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.List;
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
     * A passage over an interval: the plug's feed (mol/s), the hotter end's pressure (Pa), the mass passed (kg) and its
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
     * at the hotter end ({@link #frozenHeatCapacity}) times the mass flow, less the species' and the inerts' {@code n cp(T)},
     * at or above 0; false gives 0 (the screen reads no temperature change). The temperature and pressure: the hotter end's
     * (S6). Null where the pipe is not in {@code last}, no gas passed, the volume passed is 0, or both ends are empty.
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
        var hot = a.empty() ? b : b.empty() ? a : b.state().temperature() > a.state().temperature() ? b : a;
        double volume = 0;
        for (double v : stream.phaseVolumes()) volume += v;
        var gas = stream.phaseMoles()[GAS_ROW];
        double gasMoles = 0;
        for (double n : gas) gasMoles += n;
        if (!(gasMoles > 0) || !(volume > 0)) return null;
        var mechanism = setup.mechanism(); int m = mechanism.species().size();
        var donor = graph.reservoirs().get(forward ? pipe.first() : pipe.second());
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
        double t = hot.state().temperature(), capacity = 0;
        if (heatCapacity) {
            capacity = frozenHeatCapacity(model, hot.state()) * massFlow;
            for (int i = 0; i < m; i++) capacity -= amounts[i] * mechanism.thermo(i).cp(t);
            for (var inert : inerts) capacity -= inert.moles() * inert.thermo().cp(t);
            capacity = Math.max(0, capacity);
        }
        var feed = new Feed(amounts, inerts, capacity, t, diluent);
        double residence = pipe.volume() * seconds / volume;
        return new Passage(feed, hot.state().pressure(), stream.massKg(), massFlow, residence);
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
     * heat over the mass flow; then the cap (S4) {@code f = min(1, CAP cokeKg / (cokePerKg massKg))} scales all three. Null
     * where the coke used is not above 0 (the surface steps never lay carbon down).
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
        boolean capped = f < 1;
        if (capped) { coke = 0; for (int i = 0; i < kg.length; i++) { kg[i] *= f; coke += kg[i]; } heat *= f; }
        return new Term(kg, coke, heat, capped, r.belowFit(), r.complete(), r.evaluations());
    }
}
