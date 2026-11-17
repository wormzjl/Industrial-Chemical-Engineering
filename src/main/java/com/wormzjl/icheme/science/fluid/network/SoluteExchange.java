package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.ThermoHold;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.solute.Speciation;
import com.wormzjl.icheme.science.solute.SpeciationPlan;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel;
import java.util.ArrayList;
import java.util.List;

/**
 * The speciation exchange at an interval's start (batch 2026-11-16-solute-reaction-system, plan 7.4 "How it is booked",
 * WP4b-2 step 2): each vessel that holds an acid or base of the model's plan ({@link SpeciationPlan}), or its ions, is split
 * between the compound and its ion tag by {@link Speciation#solve} on its free water; a vessel without free water gives
 * every ion back to its compound. Within the interval the split is frozen: what arrives is split at the next start.
 *
 * <p>Per vessel: the totals {@code N} (the compound's moles plus the ion tag's kg on every carrier over its molar mass), the
 * caustic left on the water, the free water {@code W} (the aqueous slot's water, kg), the fugacity per mole
 * {@code F = P / sum_p (n_p / phi_p)} over the slots that hold fluid ({@code HydrocarbonModel.Phase.logFugacityView} holds
 * {@code ln phi}; a slot whose support does not carry the compound is evaluated again on the whole list, at infinite
 * dilution where the vessel holds none). The compound is set to {@code N - ions}, the ions to the water carrier (with no
 * free water to none), and the vessel restated at its temperature and pressure (one TP flash, as
 * {@code PassiveIntervalSolver.flushTraces} restates a node); a molecular share that moved by more than 1 % of its
 * {@code N} is solved once more on the restated state. The interval start's refresh ({@link InventoryEquilibrium#completed})
 * then closes every vessel to its inventory and its wall, a rigid vessel included.</p>
 *
 * <p>Booking: one {@link ConservativeTransport.BoundaryTransfer.Kind#SOLUTE} transfer at the vessel, the fluid's change
 * (negative where a compound was ionised) and the change of its internal energy at its temperature and pressure (the
 * records' {@code enthalpy} is {@code none}: no heat of ionisation). The tag pass books the same moles on the ion tags
 * ({@code TagTransport}). A vessel whose compounds move by no more than {@link #THRESHOLD} of their totals keeps every bit,
 * so a steady vessel solved again books nothing.</p>
 */
public final class SoluteExchange {
    /** The relative change of a compound below which a vessel keeps every bit. */
    static final double THRESHOLD = 1e-9;
    /** The molecular share's move, of its total, above which the vessel is solved once more on its restated state. */
    static final double SECOND_SOLVE = .01;

    private SoluteExchange() {}

    /**
     * The island after the exchange of every vessel of {@code graph}: the graph itself, no boundary and not converted when the
     * model has no plan or no vessel was set.
     */
    public static InventoryEquilibrium.Refreshed exchange(PassiveNetwork graph, FluidThermodynamics model, Runnable checkpoint) {
        var tags = model.tagModel(); var plan = tags.speciation();
        if (plan == null) return InventoryEquilibrium.Refreshed.as(graph);
        List<PassiveNetwork.Reservoir> nodes = null; List<ConservativeTransport.BoundaryTransfer> booked = null;
        for (int i = 0; i < graph.reservoirs().size(); i++) {
            var node = graph.reservoirs().get(i);
            if (node.kind() != PassiveNetwork.NodeKind.RESERVOIR || node.fixed() || node.empty()) continue;
            Exchanged done;
            try { done = vessel(node, model, tags, plan, checkpoint); }
            catch (ThermoHold hold) { throw hold.at(node.id()); }
            catch (SparseNewton.Nonconvergence failure) { throw failure.at(node.id()); }
            if (done == null) continue;
            if (nodes == null) { nodes = new ArrayList<>(graph.reservoirs()); booked = new ArrayList<>(); }
            nodes.set(i, done.node()); booked.add(done.boundary());
            SolverDiagnostics.count(SolverDiagnostics.speciationExchanges);
        }
        return nodes == null ? InventoryEquilibrium.Refreshed.as(graph)
                : new InventoryEquilibrium.Refreshed(new PassiveNetwork(nodes, graph.pipes(), graph.scheduledTransfers()), booked, true);
    }

    /** A vessel after its exchange and the transfer that books it. */
    record Exchanged(PassiveNetwork.Reservoir node, ConservativeTransport.BoundaryTransfer boundary, Speciation.Result solved) {}

    /** The free water of {@code state}, kg: the water of its aqueous slot, 0 where it holds no aqueous liquid. */
    public static double freeWater(FluidThermodynamics model, FluidThermodynamics.State state) {
        int slot = state.slot(FluidThermodynamics.AQUEOUS);
        if (slot < 0) return 0;
        int w = state.componentCount() - 1;
        return state.amountsView(slot)[w] * model.molecularWeight(w);
    }

    /** One vessel's exchange, or null where it keeps every bit. */
    static Exchanged vessel(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags, SpeciationPlan plan, Runnable checkpoint) {
        var inventory = node.inventory(); var moles = inventory.moles(); var held = inventory.tags();
        int water = tags.water(), count = plan.entries().size();
        // Step 1: the totals, the ions on every carrier (a stock without tags at its defaults).
        double[] total = new double[count]; boolean strong = false, acid = false, base = false, any = false;
        for (int e = 0; e < count; e++) {
            var entry = plan.entries().get(e);
            double ions = 0;
            for (int c = 0; c < moles.length; c++) ions += held != null ? held.get(entry.tag(), c) : tags.profileAt(entry.tag(), c) * moles[c] * tags.molarMassAt(c);
            total[e] = moles[entry.compound()] + ions / entry.molarMass();
            if (!(total[e] > 0)) continue;
            any = true; strong |= entry.law().strong();
            if (entry.law().kind() == Reaction.Ionisation.Kind.ACID) acid = true; else base = true;
        }
        double caustic = 0;
        if (plan.caustic() >= 0) caustic = (held != null ? held.get(plan.caustic(), water) : tags.profileAt(plan.caustic(), water) * moles[water] * tags.molarMassAt(water)) / plan.causticMolarMass();
        // Step 2: whether to solve.
        if (!(strong || caustic > 0 && any || acid && base)) return null;
        SolverDiagnostics.count(SolverDiagnostics.speciations);
        var state = node.state(); double t = state.temperature(), p = state.pressure();
        var solved = solve(model, plan, state, total, caustic);
        var amounts = set(plan, moles, total, solved.ions());
        // Step 7 on the first solve, before any flash: a steady vessel solved again keeps every bit and costs no restate.
        if (!moved(plan, moles, amounts, total)) return null;
        var restated = restate(model, state, amounts, checkpoint);
        boolean again = false;
        for (int e = 0; e < count; e++) {
            var entry = plan.entries().get(e);
            if (Math.abs(amounts[entry.compound()] - moles[entry.compound()]) > SECOND_SOLVE * total[e]) again = true;
        }
        if (again) {
            SolverDiagnostics.count(SolverDiagnostics.speciations);
            solved = solve(model, plan, restated, total, caustic);
            amounts = set(plan, moles, total, solved.ions());
            restated = restate(model, state, amounts, checkpoint);
        }
        // Step 7 again on the final amounts.
        if (!moved(plan, moles, amounts, total)) return null;
        // Step 6: the ion tags, all on the water carrier (none without free water).
        double w = freeWater(model, state);
        var kg = held != null ? held.kg() : tags.defaults(moles).kg();
        var ions = solved.ions();
        for (int e = 0; e < count; e++) {
            var entry = plan.entries().get(e);
            java.util.Arrays.fill(kg[entry.tag()], 0);
            if (w > 0) kg[entry.tag()][water] = ions[e] * entry.molarMass();
        }
        // Step 8: the change of the fluid and of its internal energy at the vessel's temperature and pressure.
        var before = restate(model, state, moles, checkpoint);
        double energy = restated.internalEnergy() - before.internalEnergy();
        var change = new double[moles.length];
        for (int c = 0; c < moles.length; c++) change[c] = amounts[c] - moles[c];
        var vessel = new PassiveNetwork.Reservoir(node.id(), node.elevation(), restated, node.kind(),
                inventory.with(amounts, inventory.internalEnergy() + energy, inventory.solids()).withTags(TagSet.of(kg, moles.length)));
        return new Exchanged(vessel, new ConservativeTransport.BoundaryTransfer(node.id(), change, energy,
                com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY, 0, ConservativeTransport.BoundaryTransfer.Kind.SOLUTE), solved);
    }

    /** Step 7: whether a compound of the plan moves from {@code moles} to {@code amounts} by more than {@link #THRESHOLD} of its total. */
    private static boolean moved(SpeciationPlan plan, double[] moles, double[] amounts, double[] total) {
        for (int e = 0; e < plan.entries().size(); e++) {
            int k = plan.entries().get(e).compound();
            if (Math.abs(amounts[k] - moles[k]) > THRESHOLD * total[e]) return true;
        }
        return false;
    }

    /** Steps 3 to 5 on {@code state}: the free water, each listed volatile's fugacity per mole, the law. */
    static Speciation.Result solve(FluidThermodynamics model, SpeciationPlan plan, FluidThermodynamics.State state, double[] total, double caustic) {
        double w = freeWater(model, state);
        var species = new ArrayList<Speciation.Species>(plan.entries().size());
        for (int e = 0; e < plan.entries().size(); e++) {
            var entry = plan.entries().get(e);
            double f = total[e] > 0 && w > 0 ? fugacityPerMole(model, state, entry.compound()) : 0;
            species.add(new Speciation.Species(entry.law(), total[e], f));
        }
        return Speciation.solve(species, plan.water(), w, caustic, state.temperature());
    }

    /**
     * Plan 7.4 step 2: compound {@code k}'s fugacity per mole of molecular compound in {@code state}, Pa/mol,
     * {@code P / sum_p (n_p / phi_k,p)} over the slots that hold fluid; 0 where none does.
     */
    static double fugacityPerMole(FluidThermodynamics model, FluidThermodynamics.State state, int k) {
        double sum = 0, t = state.temperature(), p = state.pressure();
        for (int slot = 0; slot < 3; slot++) {
            var phase = state.phase(slot);
            if (phase == null || !(state.slotVolume(slot) > 0)) continue;
            var x = state.amountsView(slot); double n = 0;
            for (double v : x) n += v;
            if (!(n > 0)) continue;
            double lnPhi = phase.carries(k) ? phase.logFugacityView()[k]
                    : model.hydrocarbon.phase(t, p, x, slot == FluidThermodynamics.State.VAPOR ? PengRobinsonKernel.Root.VAPOR : PengRobinsonKernel.Root.LIQUID).logFugacityView()[k];
            sum += n / DeterministicMath.exp(lnPhi);
        }
        return sum > 0 ? p / sum : 0;
    }

    /** Each listed compound set to {@code N - ions}, at or above 0; every other amount as held. */
    private static double[] set(SpeciationPlan plan, double[] moles, double[] total, double[] ions) {
        var out = moles.clone();
        for (int e = 0; e < plan.entries().size(); e++) {
            var entry = plan.entries().get(e);
            out[entry.compound()] = Math.max(0, total[e] - ions[e]);
        }
        return out;
    }

    /** {@code amounts} at {@code state}'s temperature and pressure with its solids. */
    private static FluidThermodynamics.State restate(FluidThermodynamics model, FluidThermodynamics.State state, double[] amounts, Runnable checkpoint) {
        var flashed = model.flashTP(state.temperature(), state.pressure(), amounts, checkpoint);
        return state.solids().empty() ? flashed : flashed.withSolids(state.solids());
    }
}
