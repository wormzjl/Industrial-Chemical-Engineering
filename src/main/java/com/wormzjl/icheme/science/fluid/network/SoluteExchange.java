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
 * free water to none), and the amounts restated at the vessel's temperature and pressure (one TP flash, as
 * {@code PassiveIntervalSolver.flushTraces} restates a node); a molecular share that moved by more than 1 % of its
 * {@code N} is solved once more on the restated state. The vessel's state after the exchange is {@link #stated}: a rigid
 * vessel at its wall, its energy and its amounts, a bag or an open vessel at its pressure. The interval start's refresh ({@link InventoryEquilibrium#completed})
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
    /**
     * The salt part's steady threshold (WP4d-4, orchestrator's decision): a move at or below this share of the larger total
     * keeps every bit, here and in {@link #pending}. The fugacity per mole is read from the vessel's state; the interval
     * start's refresh closes the vessel to its volume and energy, so the next start reads F at its volume again, less the
     * real gas's fugacity coefficient moving with the gas the salt took.
     */
    static final double SALT_STEADY = 1e-6;
    /** The molecular share's move, of its total, above which the vessel is solved once more on its restated state. */
    static final double SECOND_SOLVE = .01;

    /**
     * The bound-gas part's floor (N1 of batch 2026-12-25-amine-absorption): a vessel whose bound gas stands within this share
     * of its balance, or within {@link #BOUND_TRACE} of its amine, keeps every bit. As the salt's:
     * the fugacity per mole is read from the vessel's state, which the refresh closes again.
     */
    static final double BOUND_STEADY = 1e-6, BOUND_TRACE = 1e-12;
    /** The share of its amine above which a gas all molecular or all bound makes a vessel pending. */
    private static final double BOUND_PENDING = 1e-6;
    /** The share of the larger amounts an amount may round below 0 by. */
    private static final double ROUNDING = 1e-12;
    /** The part of a bound-gas exchange's first temperature move its answer is closed to. */
    private static final double BOUND_KELVIN = 1e-4;

    private SoluteExchange() {}

    /**
     * The island after the exchange of every vessel of {@code graph}: the graph itself, no boundary and not converted when the
     * model has no plan or no vessel was set.
     */
    public static InventoryEquilibrium.Refreshed exchange(PassiveNetwork graph, FluidThermodynamics model, Runnable checkpoint) {
        var tags = model.tagModel(); var plan = tags.speciation(); var solids = tags.solids(); var salts = tags.salts(); var accounts = tags.accountPlan(); var cracking = tags.cracking(); var amines = tags.boundGas();
        if (plan == null && solids == null && salts == null && accounts == null && cracking == null && amines == null) return InventoryEquilibrium.Refreshed.as(graph);
        List<PassiveNetwork.Reservoir> nodes = null; List<ConservativeTransport.BoundaryTransfer> booked = null;
        for (int i = 0; i < graph.reservoirs().size(); i++) {
            var node = graph.reservoirs().get(i);
            if (node.kind() != PassiveNetwork.NodeKind.RESERVOIR || node.fixed() || node.empty()) continue;
            Exchanged settled = null, wetSalt = null, done = null, bound = null, drySalt = null, solid = null, cracked = null;
            try {
                var at = node;
                // WPK-2: the compounds' accounts settle first; every part after reads the vessel they left.
                if (accounts != null) { settled = account(at, model, tags, accounts, checkpoint); if (settled != null) at = settled.node(); }
                // WP4d-4: a wet vessel dissolves its salt before the speciation part ionises it; a dry one sets its salt after
                // the speciation part gave every ion back. Each part on what the one before left.
                boolean wet = salts != null && freeWater(model, at.state()) > 0;
                if (wet) { wetSalt = salt(at, model, tags, salts, checkpoint); if (wetSalt != null) at = wetSalt.node(); }
                if (plan != null) { done = vessel(at, model, tags, plan, checkpoint); if (done != null) at = done.node(); }
                // N1: an amine's bound gas, on the water the speciation part left its anions on.
                if (amines != null) { bound = boundGas(at, model, amines, checkpoint); if (bound != null) at = bound.node(); }
                if (salts != null && !wet) { drySalt = salt(at, model, tags, salts, checkpoint); if (drySalt != null) at = drySalt.node(); }
                // WP4c: the solid part on the same pass, after the speciation part, on what it left.
                if (solids != null) { solid = solid(at, model, tags, solids, checkpoint); if (solid != null) at = solid.node(); }
                // T2 (choice 6 (a)): the cracking part last, on what the solid part left.
                if (cracking != null) cracked = crack(at, model, tags, cracking, checkpoint);
            }
            catch (ThermoHold hold) { throw hold.at(node.id()); }
            catch (SparseNewton.Nonconvergence failure) { throw failure.at(node.id()); }
            if (settled == null && wetSalt == null && done == null && bound == null && drySalt == null && solid == null && cracked == null) continue;
            if (nodes == null) { nodes = new ArrayList<>(graph.reservoirs()); booked = new ArrayList<>(); }
            for (var part : new Exchanged[]{settled, wetSalt, done, bound, drySalt, solid, cracked}) {
                if (part == null) continue;
                nodes.set(i, part.node()); booked.add(part.boundary());
                SolverDiagnostics.count(part == settled ? SolverDiagnostics.accountExchanges : part == bound ? SolverDiagnostics.boundGasExchanges : part == done ? SolverDiagnostics.speciationExchanges
                        : part == solid ? SolverDiagnostics.solidExchanges : part == cracked ? SolverDiagnostics.crackingExchanges : SolverDiagnostics.saltExchanges);
            }
        }
        return nodes == null ? InventoryEquilibrium.Refreshed.as(graph)
                : new InventoryEquilibrium.Refreshed(new PassiveNetwork(nodes, graph.pipes(), graph.scheduledTransfers()), booked, true);
    }

    /**
     * The vessels of a graph whose next interval's start would make an exchange (WP4c fix-up), by part: {@code solid}, the
     * solid part (WP4d-4: also a vessel whose salt part would make a transfer); {@code speciation}, the speciation part. Ids
     * in the graph's node order.
     */
    public record Pending(List<Long> solid, List<Long> speciation, List<Long> cracking) {
        public static final Pending NONE = new Pending(List.of(), List.of(), List.of());
        public Pending { solid = List.copyOf(solid); speciation = List.copyOf(speciation); cracking = List.copyOf(cracking); }
        /** Without the cracking part (T2): pending in the solid and speciation parts only. */
        public Pending(List<Long> solid, List<Long> speciation) { this(solid, speciation, List.of()); }
        public boolean none() { return solid.isEmpty() && speciation.isEmpty() && cracking.isEmpty(); }
    }

    /**
     * Which vessels of {@code graph} an interval's start would exchange (WP4c fix-up): a vessel (a reservoir, not fixed, not
     * empty) whose (a) tag of the solid plan is above its flag, by the test {@link #solid} uses, is pending in its solid
     * part; one that (b) holds an account of the speciation plan other than 0 while it has no free water, or (c) holds such
     * an account on a carrier other than the water while it has free water, in its speciation part. No solve and no flash:
     * tag sums and the aqueous slot only. {@link Pending#NONE} after two null tests on a model without either plan. A
     * certificate's replay runs no exchange beyond the {@code SOLUTE} transfers its interval holds, so a certificate ends at
     * the first interval start of its replay where a vessel's part is pending that its certified interval does not book
     * ({@code IslandCertificate.exchangeDue}, WPX-1). WPK-2: a vessel whose account part would make a transfer ({@link #settles})
     * is pending in its speciation part. T2: a vessel whose cracked mass on its ready carriers
     * ({@link com.wormzjl.icheme.science.solute.CrackingPlan#due}) passes the cracking part's flag is pending in its cracking part.
     * N1: a vessel whose amounts show its bound gas off its balance ({@link #boundGasDue}) is pending in its speciation part.
     */
    public static Pending pending(PassiveNetwork graph, FluidThermodynamics model) {
        var tags = model.tagModel(); var plan = tags.speciation(); var solids = tags.solids(); var salts = tags.salts(); var accounts = tags.accountPlan(); var cracking = tags.cracking(); var amines = tags.boundGas();
        if (plan == null && solids == null && salts == null && accounts == null && cracking == null && amines == null) return Pending.NONE;
        int water = tags.water();
        List<Long> solid = null, speciation = null, cracks = null;
        for (var node : graph.reservoirs()) {
            if (node.kind() != PassiveNetwork.NodeKind.RESERVOIR || node.fixed() || node.empty()) continue;
            // WP4d-4: a vessel that holds the salt's solid or both its compounds, whose salt part would move (no flash).
            if (salts != null) for (var entry : salts.entries()) {
                if (Double.isNaN(saltMove(node, model, tags, entry, node.state(), true))) continue;
                if (solid == null) solid = new ArrayList<>();
                solid.add(node.id());
                break;
            }
            // N1: a vessel whose amine's gas is all molecular or all bound is pending in its speciation part, with or without tags.
            boolean unbound = amines != null && boundGasDue(node, model, amines);
            var held = node.inventory().tags();
            if (held == null) { if (unbound) { if (speciation == null) speciation = new ArrayList<>(); speciation.add(node.id()); } continue; }
            var state = node.state();
            if (solids != null && (solid == null || solid.getLast() != node.id())) {
                double liquid = -1;
                for (var entry : solids.entries()) {
                    double fines = held.total(entry.tag());
                    if (!(fines > 0)) continue;
                    if (liquid < 0) liquid = liquidMass(model, state);
                    if (!(liquid > 0) || fines > entry.flagMassFraction() * liquid) { if (solid == null) solid = new ArrayList<>(); solid.add(node.id()); break; }
                }
            }
            boolean found = unbound;
            if (accounts != null) for (var entry : accounts.entries()) if (!found) found = settles(entry, node.inventory().moles(), held) != null;
            if (plan != null && !found) {
                boolean wet = freeWater(model, state) > 0;
                for (var entry : plan.entries()) for (int c = 0; c < held.carriers() && !found; c++)
                    found = held.get(entry.tag(), c) != 0 && (!wet || c != water);
            }
            if (found) { if (speciation == null) speciation = new ArrayList<>(); speciation.add(node.id()); }
            if (cracking != null && crackingDue(node, model, tags, cracking)) { if (cracks == null) cracks = new ArrayList<>(); cracks.add(node.id()); }
        }
        return solid == null && speciation == null && cracks == null ? Pending.NONE
                : new Pending(solid == null ? List.of() : solid, speciation == null ? List.of() : speciation, cracks == null ? List.of() : cracks);
    }

    /**
     * Whether vessel {@code node}'s cracking part is due (T2, owner's X3): its cracked mass on its ready carriers
     * ({@link com.wormzjl.icheme.science.solute.CrackingPlan#due}) is above {@link com.wormzjl.icheme.science.solute.CrackingPlan#FLAG}
     * of its liquid's mass, or of its whole fluid's where it holds no liquid (owner, 2026-11-23: a trace carried into a gas
     * space stays on its cut and moves on with it). No flash.
     */
    static boolean crackingDue(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags, com.wormzjl.icheme.science.solute.CrackingPlan plan) {
        var held = node.inventory().tags();
        if (held == null) return false;
        double due = plan.due(node.inventory().moles(), tags.molarMass(), held);
        if (!(due > 0)) return false;
        double liquid = liquidMass(model, node.state());
        return due > com.wormzjl.icheme.science.solute.CrackingPlan.FLAG * (liquid > 0 ? liquid : fluidMass(model, node.state()));
    }

    /** The mass of {@code state}'s fluid, kg: the base of the cracking flag in a vessel with no liquid. */
    private static double fluidMass(FluidThermodynamics model, FluidThermodynamics.State state) {
        double mass = 0;
        var n = state.totals();
        for (int c = 0; c < n.length; c++) mass += n[c] * model.molecularWeight(c);
        return mass;
    }

    /**
     * Whether {@code boundary} is a vessel's cracking part (T2): a {@code SOLUTE} transfer without solids that moves a cut's
     * moles on a model with a cracking plan. No other part moves a cut without solids (the speciation and account parts move
     * their compounds, the salt part its two gases, the solid part a cut with solids).
     */
    public static boolean cracks(TagModel tags, ConservativeTransport.BoundaryTransfer boundary) {
        if (tags.cracking() == null || boundary.kind() != ConservativeTransport.BoundaryTransfer.Kind.SOLUTE || !boundary.solids().empty()) return false;
        var moles = boundary.moles();
        for (int c = 0; c < moles.length && c < tags.carrierCount(); c++) if (moles[c] != 0 && !Double.isNaN(tags.cutLowerKelvinAt(c))) return true;
        return false;
    }

    /**
     * The {@code hydrogen_given} that leaves a carrier with the mass {@code taken} kg that becomes coke (T2, choice 4 (a)): its
     * share {@code given taken / mass} of the carrier's {@code mass}, all of it where the coke takes the whole carrier.
     */
    public static double givenToCoke(double given, double taken, double mass) {
        if (!(given > 0) || !(taken > 0)) return 0;
        return !(mass > taken) ? given : given * (taken / mass);
    }

    /**
     * The cracking part of a vessel's exchange (T2, plan 7.1 step 2, owner's X3): where its cracked mass passes the flag
     * ({@link #crackingDue}), the plan turns it into products ({@link com.wormzjl.icheme.science.solute.CrackingPlan#apply}) and
     * the vessel takes the energy {@code H(after) - H(before) - heat}, both TP flashes at its temperature and pressure: the heat
     * is an enthalpy of reaction, so against a conversion at constant temperature and pressure the vessel's internal energy is
     * short by {@code dH - P dV} (with internal energies the gas made would be charged {@code dn R T} too little). One
     * {@code SOLUTE} transfer with the moles' change and that energy, no solids; the tag pass books the tags' change from the
     * same expression ({@code TagTransport}). The interval start's refresh then closes the vessel to its volume and energy.
     * Null where nothing is due.
     */
    static Exchanged crack(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags, com.wormzjl.icheme.science.solute.CrackingPlan plan, Runnable checkpoint) {
        if (!crackingDue(node, model, tags, plan)) return null;
        var inventory = node.inventory(); var moles = inventory.moles();
        var applied = plan.apply(moles, inventory.tags().kg(), tags.molarMass(), tags);
        if (applied == null) return null;
        var state = node.state(); double t = state.temperature(), p = state.pressure();
        var before = model.flashTP(t, p, moles, checkpoint).withSolids(inventory.solids());
        var after = model.flashTP(t, p, applied.moles(), checkpoint).withSolids(inventory.solids());
        double energy = after.enthalpy() - before.enthalpy() - applied.heat();
        var change = new double[moles.length];
        for (int c = 0; c < moles.length; c++) change[c] = applied.moles()[c] - moles[c];
        var held = inventory.with(applied.moles(), inventory.internalEnergy() + energy, inventory.solids()).withTags(tags.set(applied.kg()));
        var vessel = new PassiveNetwork.Reservoir(node.id(), node.elevation(), stated(model, state, held, after, checkpoint), node.kind(), held);
        return new Exchanged(vessel, new ConservativeTransport.BoundaryTransfer(node.id(), change, energy, com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY, 0,
                ConservativeTransport.BoundaryTransfer.Kind.SOLUTE), null);
    }

    /** The mass of {@code state}'s liquid slots (oil and aqueous), kg: the base of a solid's flag. */
    private static double liquidMass(FluidThermodynamics model, FluidThermodynamics.State state) {
        double liquid = 0;
        for (int slot = 1; slot < 3; slot++) {
            if (!(state.slotVolume(slot) > 0)) continue;
            var x = state.amountsView(slot);
            for (int c = 0; c < x.length; c++) liquid += x[c] * model.molecularWeight(c);
        }
        return liquid;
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
        var inventory = node.inventory(); var moles = inventory.moles();
        var state = node.state();
        var speciated = speciate(model, tags, plan, moles, inventory.tags(), state, amounts -> restate(model, state, amounts, checkpoint));
        if (speciated == null) return null;
        var amounts = speciated.amounts(); var restated = speciated.restated();
        // Step 8: the change of the fluid and of its internal energy at the vessel's temperature and pressure.
        var before = restate(model, state, moles, checkpoint);
        double energy = restated.internalEnergy() - before.internalEnergy();
        var change = new double[moles.length];
        for (int c = 0; c < moles.length; c++) change[c] = amounts[c] - moles[c];
        var held = inventory.with(amounts, inventory.internalEnergy() + energy, inventory.solids()).withTags(tags.set(speciated.kg()));
        var vessel = new PassiveNetwork.Reservoir(node.id(), node.elevation(), stated(model, state, held, restated, checkpoint), node.kind(), held);
        return new Exchanged(vessel, new ConservativeTransport.BoundaryTransfer(node.id(), change, energy,
                com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY, 0, ConservativeTransport.BoundaryTransfer.Kind.SOLUTE), speciated.solved());
    }

    /** What the speciation law did to a holdup: its new amounts, its tags (kg), its state restated on them and the law's result. */
    public record Speciated(double[] amounts, double[][] kg, FluidThermodynamics.State restated, Speciation.Result solved) {}

    /**
     * The speciation law on one holdup (plan 7.4, D15; steps 1 to 7 of a vessel's exchange), without the network: {@code moles}
     * and {@code held} (kg {@code [tag][carrier]}, null: the default contents of the moles) on {@code state}, which is restated
     * on new amounts by {@code restate} (the world's TP flash at the vessel's temperature and pressure, a sheet's stream thermo
     * at its own). The world's vessel ({@link #vessel}) and a sheet's vessel both call it. Null where nothing moves: no strong
     * record, no debt beside its compound, no caustic and no acid with a base, or a solve that moves no compound.
     */
    public static Speciated speciate(FluidThermodynamics model, TagModel tags, SpeciationPlan plan, double[] moles, TagSet held,
                                     FluidThermodynamics.State state, java.util.function.Function<double[], FluidThermodynamics.State> restate) {
        int water = tags.water(), count = plan.entries().size();
        // Step 1: the totals, the ions on every carrier (a stock without tags at its defaults). The ion tag is an account
        // (WP4d-1): a debt (its signed kg below 0) lowers the total, which falls below 0 where the debt is larger than the
        // compound; such a record has nothing to ionise, its compound is set to 0 and the account keeps the total.
        double[] total = new double[count]; boolean strong = false, acid = false, base = false, any = false, settle = false;
        for (int e = 0; e < count; e++) {
            var entry = plan.entries().get(e);
            double ions = 0;
            for (int c = 0; c < moles.length; c++) ions += held != null ? held.get(entry.tag(), c) : tags.profileAt(entry.tag(), c) * moles[c] * tags.molarMassAt(c);
            total[e] = moles[entry.compound()] + ions / entry.molarMass();
            // A debt beside its compound is settled whatever the record (a holdup settles it where the compound is there).
            if (ions < 0 && moles[entry.compound()] > 0) settle = true;
            if (total[e] == 0) continue;
            any = true; strong |= entry.law().strong();
            if (!(total[e] > 0)) continue;
            if (entry.law().kind() == Reaction.Ionisation.Kind.ACID) acid = true; else base = true;
        }
        double caustic = 0;
        if (plan.caustic() >= 0) caustic = (held != null ? held.get(plan.caustic(), water) : tags.profileAt(plan.caustic(), water) * moles[water] * tags.molarMassAt(water)) / plan.causticMolarMass();
        // Step 2: whether to solve.
        if (!(strong || settle || caustic > 0 && any || acid && base)) return null;
        SolverDiagnostics.count(SolverDiagnostics.speciations);
        var solved = solve(model, plan, state, total, caustic);
        var amounts = set(plan, moles, total, solved.ions());
        // Step 7 on the first solve, before any flash: a steady vessel solved again keeps every bit and costs no restate.
        if (!moved(plan, moles, amounts, total)) return null;
        var restated = restate.apply(amounts);
        boolean again = false;
        for (int e = 0; e < count; e++) {
            var entry = plan.entries().get(e);
            if (Math.abs(amounts[entry.compound()] - moles[entry.compound()]) > SECOND_SOLVE * Math.abs(total[e])) again = true;
        }
        if (again) {
            SolverDiagnostics.count(SolverDiagnostics.speciations);
            solved = solve(model, plan, restated, total, caustic);
            amounts = set(plan, moles, total, solved.ions());
            restated = restate.apply(amounts);
        }
        // Step 7 again on the final amounts.
        if (!moved(plan, moles, amounts, total)) return null;
        // Step 6: the ion tags, all on the water carrier (none without free water). A total below 0 (a debt larger than the
        // compound) stays the account's: on the water where the vessel holds free water, else on its carriers in proportion.
        double w = freeWater(model, state);
        var kg = held != null ? held.kg() : tags.defaults(moles).kg();
        var ions = solved.ions();
        for (int e = 0; e < count; e++) {
            var entry = plan.entries().get(e); var row = kg[entry.tag()];
            if (total[e] < 0) {
                double debt = total[e] * entry.molarMass(), sum = 0;
                for (double v : row) sum += v;
                if (w > 0 || sum == 0) { java.util.Arrays.fill(row, 0); row[water] = debt; }
                else for (int c = 0; c < row.length; c++) row[c] *= debt / sum;
                continue;
            }
            java.util.Arrays.fill(row, 0);
            if (w > 0) row[water] = ions[e] * entry.molarMass();
        }
        return new Speciated(amounts, kg, restated, solved);
    }

    /**
     * The account part of a vessel's exchange (batch 2026-11-16-solute-reaction-system, WPK-2): per record of {@code plan}
     * whose compound the model lists, the account {@code a} (its tag's kg over every carrier over its molar mass, mol) and
     * the total {@code n + a} ({@link #settles}). At or above 0, the compound becomes the total and the account 0; below 0,
     * the compound becomes 0 and the account keeps the total, its row scaled. The settlement changes no energy: the
     * inventory keeps its internal energy and its state is closed again at its volume and energy
     * ({@link InventoryEquilibrium#solve}, the refresh's own closure), so the parts after read the vessel it left. One
     * {@code SOLUTE} transfer: the compounds' change, 0 J, no solids; the tag pass books the same settlement on the accounts
     * ({@code TagTransport}). Null where no record settles.
     */
    static Exchanged account(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags, com.wormzjl.icheme.science.solute.AccountPlan plan, Runnable checkpoint) {
        var inventory = node.inventory(); var held = inventory.tags();
        if (held == null) return null;
        var moles = inventory.moles();
        double[] amounts = null; double[][] kg = null;
        for (var entry : plan.entries()) {
            var row = settles(entry, moles, held);
            if (row == null) continue;
            if (amounts == null) { amounts = moles.clone(); kg = held.kg(); }
            amounts[entry.compound()] = row[0];
            var next = kg[entry.tag()];
            for (int c = 0; c < next.length; c++) next[c] = row[c + 1];
        }
        if (amounts == null) return null;
        var settled = inventory.with(amounts, inventory.internalEnergy(), inventory.solids()).withTags(tags.set(kg));
        var state = InventoryEquilibrium.solve(model, node.state(), settled, Double.NaN, checkpoint);
        var change = new double[moles.length];
        for (int c = 0; c < moles.length; c++) change[c] = amounts[c] - moles[c];
        return new Exchanged(new PassiveNetwork.Reservoir(node.id(), node.elevation(), state, node.kind(), settled),
                new ConservativeTransport.BoundaryTransfer(node.id(), change, 0, com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY, 0,
                        ConservativeTransport.BoundaryTransfer.Kind.SOLUTE), null);
    }

    /** A vessel's amine off its balance: the entry, the balance settled at the vessel's temperature, and the gas bound now. */
    private record Unbound(com.wormzjl.icheme.science.solute.BoundGasPlan.Entry entry, com.wormzjl.icheme.science.solute.BoundGasBalance balance, double[] before) {
        /** The moles of gas {@code g} that bind, below 0 that leave. */
        double change(int g) { return balance.bound(g) - before[g]; }
    }

    /**
     * Vessel {@code node}'s amine where its bound gas stands off the law's balance by more than the floor
     * ({@link #BOUND_STEADY}), else null: also without free water, without an amine and a gas it binds, and where the law does
     * not settle or has too little water to be read. Outside its data the law extrapolates. Of two amines the one with the more
     * moles takes part ({@link com.wormzjl.icheme.science.solute.BoundGasPlan#takingPart}); the other keeps its gas. The strong
     * anion is the water's chloride tag: what caustic has neutralised is no longer in it ({@code caustic_in_water}), and what
     * ammonium balances is not taken off. Solves of the law, no flash.
     */
    private static Unbound balance(PassiveNetwork.Reservoir node, FluidThermodynamics model, com.wormzjl.icheme.science.solute.BoundGasPlan plan) {
        var state = node.state();
        if (!(freeWater(model, state) > 0)) return null;
        var moles = node.inventory().moles(); var aqueous = state.amountsView(state.slot(FluidThermodynamics.AQUEOUS));
        var entry = plan.takingPart(aqueous, moles);
        if (entry == null) return null;
        double amine = com.wormzjl.icheme.science.solute.BoundGasPlan.amine(entry, aqueous, moles);
        double[] whole = new double[2], before = new double[2], perMole = new double[2];
        for (int g = 0; g < 2; g++) {
            if (!entry.binds(g)) continue;
            before[g] = moles[entry.boundAt(g)]; whole[g] = moles[entry.gasAt(g)] + before[g];
            if (whole[g] > 0) perMole[g] = fugacityPerMole(model, state, entry.gasAt(g));
        }
        var tags = node.inventory().tags();
        double anion = plan.chloride() < 0 || tags == null ? 0 : Math.max(0, tags.get(plan.chloride(), moles.length - 1)) / plan.chlorideMolarMass();
        var balance = new com.wormzjl.icheme.science.solute.BoundGasBalance(entry.law(), aqueous[aqueous.length - 1], amine, anion, whole, perMole, before);
        boolean settled = balance.settle(state.temperature()) && !balance.littleWater();
        SolverDiagnostics.count(SolverDiagnostics.boundGasSolves, balance.solves());
        if (!settled) return null;
        var off = new Unbound(entry, balance, before);
        for (int g = 0; g < 2; g++)
            if (Math.abs(off.change(g)) > Math.max(BOUND_STEADY * Math.max(before[g], balance.bound(g)), BOUND_TRACE * amine)) return off;
        return null;
    }

    /**
     * Whether vessel {@code node}'s amounts alone show that its bound gas is off its balance: an amine whose gas is all
     * molecular, or all bound, which no balance is. A vessel an interval has exchanged holds both, so a certified one is
     * judged by its interval's own exchange and drift. No solve of the law and no flash: a certificate asks on the server
     * thread. False without free water, below {@link #BOUND_PENDING} of the amine, and past the gas a kilogram of water is
     * read with.
     */
    private static boolean boundGasDue(PassiveNetwork.Reservoir node, FluidThermodynamics model, com.wormzjl.icheme.science.solute.BoundGasPlan plan) {
        var state = node.state(); double water = freeWater(model, state);
        if (!(water > 0)) return false;
        var moles = node.inventory().moles(); var aqueous = state.amountsView(state.slot(FluidThermodynamics.AQUEOUS));
        var entry = plan.takingPart(aqueous, moles);
        if (entry == null) return false;
        double trace = BOUND_PENDING * com.wormzjl.icheme.science.solute.BoundGasPlan.amine(entry, aqueous, moles);
        boolean due = false;
        for (int g = 0; g < 2; g++) {
            if (!entry.binds(g)) continue;
            double gas = moles[entry.gasAt(g)], bound = moles[entry.boundAt(g)];
            if (bound > com.wormzjl.icheme.science.solute.BoundGas.MAXIMUM_GAS_MOLALITY * water) return false;
            due |= bound == 0 && gas > trace && aqueous[entry.amine()] > trace || gas == 0 && bound > trace;
        }
        return due;
    }

    /**
     * {@code moles} with {@code change[g]} moles of each gas bound to the amine of {@code entry}, or given back; the amine moves
     * once, by the sum. Null where an amount would fall below 0 by more than the rounding of the sums: such a move is not made,
     * since a clamp would make what it cuts off.
     */
    private static double[] bind(com.wormzjl.icheme.science.solute.BoundGasPlan.Entry entry, double[] moles, double... change) {
        var out = moles.clone(); double amine = 0, scale = moles[entry.amine()];
        for (int g = 0; g < 2; g++) {
            if (change[g] == 0) continue;
            int gas = entry.gasAt(g), bound = entry.boundAt(g);
            out[gas] -= change[g]; out[bound] += change[g]; amine += change[g];
            scale = Math.max(scale, Math.max(moles[gas], moles[bound]));
        }
        out[entry.amine()] -= amine;
        for (int c = 0; c < out.length; c++) if (out[c] < 0) { if (out[c] < -ROUNDING * scale) return null; out[c] = 0; }
        return out;
    }

    /**
     * The bound-gas part of a vessel's exchange (N1 of batch 2026-12-25-amine-absorption): the amine in its free water takes up
     * acid gas, or gives it back, until the gas's fugacity in the vessel is the law's over the liquid
     * ({@link com.wormzjl.icheme.science.solute.BoundGasBalance}). One mole of amine and one of gas become one of the bound
     * compound, whose enthalpy holds the heat of absorption: the inventory keeps its internal energy, and its state is closed
     * again at it, as the account part's.
     *
     * <p>The balance is taken at the temperature the exchange ends at. Binding heats the solution, and a warmer solution holds
     * less: taken at the vessel's temperature alone, the answer overshoots (30 wt% MEA under 1.4 bar of carbon dioxide at 40 C
     * loses 0.002 of loading per K, 0.005 at 100 C and 0.3 bar, and warms about 104 K per unit of loading: by 0.2 to 0.5 of the
     * move), and the next starts would take it back. The end temperature is the root of {@code T + sum q_g d_g(T') / C = T'},
     * with {@code q_g} the heat a mole of gas frees and {@code C} the vessel's heat capacity, both of TP flashes at its state.
     * Near boiling C holds the latent heat of the water a kelvin boils off, which a rigid vessel does not boil: the correction
     * then fades, the first move is about 1.5 times too large at 100 C, and the next starts take that back. They only set how
     * far one exchange goes: a vessel on its balance has no move and stays, whatever they are.</p>
     *
     * <p>One {@code SOLUTE} transfer: the compounds' change, 0 J, no solids; no tag moves. A vessel that is not rigid also keeps
     * its internal energy, as in the account part: the ambient's work on its changed volume, 3 to 4 % of the heat of absorption,
     * is not applied. Null where {@link #balance} is, and where a flash or the closure of the moved stock has no answer: the
     * vessel then keeps what it holds until the next start ({@code SolverDiagnostics.boundGasSkips}), and is never held.</p>
     */
    static Exchanged boundGas(PassiveNetwork.Reservoir node, FluidThermodynamics model, com.wormzjl.icheme.science.solute.BoundGasPlan plan, Runnable checkpoint) {
        var off = balance(node, model, plan);
        if (off == null) return null;
        Exchanged done;
        // A thermo hold is an IllegalArgumentException too.
        try { done = exchanged(node, model, off, checkpoint); }
        catch (SparseNewton.Nonconvergence | IllegalArgumentException unanswered) { done = null; }
        if (done == null) SolverDiagnostics.count(SolverDiagnostics.boundGasSkips);
        return done;
    }

    /** The move of {@link #boundGas} for a vessel {@code off} its balance; null where its amounts cannot make it. */
    private static Exchanged exchanged(PassiveNetwork.Reservoir node, FluidThermodynamics model, Unbound off, Runnable checkpoint) {
        var inventory = node.inventory(); var moles = inventory.moles(); var state = node.state(); var entry = off.entry(); var balance = off.balance();
        double t = state.temperature(), p = state.pressure(), energy = model.flashTP(t, p, moles, checkpoint).internalEnergy();
        double capacity = model.flashTP(t + 1, p, moles, checkpoint).internalEnergy() - energy, first = 0;
        double[] change = {off.change(0), off.change(1)}, kelvin = new double[2];
        // The gas that leaves goes first: the other may need the amine it frees.
        int leaves = change[1] < change[0] ? 1 : 0; double[] made = new double[2]; double held = energy;
        for (int g : new int[] {leaves, 1 - leaves}) {
            if (change[g] == 0) continue;
            made[g] = change[g];
            var stock = bind(entry, moles, made);
            if (stock == null) return null;
            double after = model.flashTP(t, p, stock, checkpoint).internalEnergy();
            kelvin[g] = capacity > 0 ? (held - after) / capacity / change[g] : 0; first += kelvin[g] * change[g]; held = after;
        }
        // The root lies between no move of the temperature and the first answer's; a trial keeps within half and twice the vessel's own.
        double end = Math.clamp(first, -.5 * t, t);
        int solved = balance.solves();
        // The secant between no move and the first answer's (Illinois); each residual is the move an answer makes less the one it
        // was taken at. A trial the law has no answer at is halved toward the side that has; the last answer found stands.
        double a = 0, fa = first, b = end, before = 0, last = 0; boolean far = false;
        for (int pass = 0; pass < 30 && Math.abs(first) > 1e-3; pass++) {
            if (!balance.settle(t + b) || balance.littleWater()) { if (far) break; b *= .5; continue; }
            for (int g = 0; g < 2; g++) change[g] = off.change(g);
            double fb = kelvin[0] * change[0] + kelvin[1] * change[1] - b;
            if (Math.abs(fb) <= BOUND_KELVIN * Math.abs(first) || !far && fb > 0 == first > 0) break;
            double x = b, fx = fb;
            // On the same side as the last answer, that one gives way and the far end counts half; else the last answer is the far end.
            if (far) { if (fb > 0 != last > 0) { a = before; fa = last; } else fa *= .5; }
            far = true; before = x; last = fx;
            b = x - fx * (x - a) / (fx - fa);
        }
        SolverDiagnostics.count(SolverDiagnostics.boundGasSolves, balance.solves() - solved);
        var amounts = bind(entry, moles, change);
        if (amounts == null) return null;
        var settled = inventory.with(amounts, inventory.internalEnergy(), inventory.solids());
        var closed = InventoryEquilibrium.solve(model, state, settled, Double.NaN, checkpoint);
        var moved = new double[moles.length];
        for (int c = 0; c < moles.length; c++) moved[c] = amounts[c] - moles[c];
        return new Exchanged(new PassiveNetwork.Reservoir(node.id(), node.elevation(), closed, node.kind(), settled),
                new ConservativeTransport.BoundaryTransfer(node.id(), moved, 0, com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY, 0,
                        ConservativeTransport.BoundaryTransfer.Kind.SOLUTE), null);
    }

    /** Whether {@code boundary} is a vessel's bound-gas part (N1): a {@code SOLUTE} transfer that moves a bound compound, as no other part does. */
    static boolean binds(TagModel tags, ConservativeTransport.BoundaryTransfer boundary) {
        return tags.boundGas() != null && boundary.kind() == ConservativeTransport.BoundaryTransfer.Kind.SOLUTE && tags.boundGas().moves(boundary.moles());
    }

    /**
     * Record {@code entry}'s settlement of a stock holding {@code moles} and the tags {@code held} (WPK-2), or null where it
     * makes none: the model lists no compound, the account is 0, or a debt meets no compound. Otherwise {@code [compound's
     * new moles, the account's new kg per carrier...]}. The one expression the exchange, its pending test and the tag pass
     * ({@code TagTransport}) read, so the three agree to the bit.
     */
    public static double[] settles(com.wormzjl.icheme.science.solute.AccountPlan.Entry entry, double[] moles, TagSet held) {
        int k = entry.compound();
        if (k < 0 || held == null) return null;
        int carriers = held.carriers();
        double sum = 0;
        for (int c = 0; c < carriers; c++) sum += held.get(entry.tag(), c);
        return settles(entry, moles[k], sum, c -> held.get(entry.tag(), c), carriers);
    }

    /** {@link #settles(com.wormzjl.icheme.science.solute.AccountPlan.Entry, double[], TagSet)} on the compound's moles {@code n}, the row's sum and the row. */
    public static double[] settles(com.wormzjl.icheme.science.solute.AccountPlan.Entry entry, double n, double sum, java.util.function.IntToDoubleFunction row, int carriers) {
        if (sum == 0) return null;
        double total = n + sum / entry.molarMass();
        if (total < 0 && !(n > 0)) return null;
        // An account below the compound's roundoff changes no amount: it stays an account until it does. Its transfer would
        // move nothing, and the tag pass reads a settlement by the compound it moved.
        if (total == n) return null;
        var out = new double[carriers + 1];
        if (total >= 0) { out[0] = total; return out; }
        double scale = total * entry.molarMass() / sum;
        for (int c = 0; c < carriers; c++) out[c + 1] = row.applyAsDouble(c) * scale;
        return out;
    }

    /** Step 7: whether a compound of the plan moves from {@code moles} to {@code amounts} by more than {@link #THRESHOLD} of its total. */
    private static boolean moved(SpeciationPlan plan, double[] moles, double[] amounts, double[] total) {
        for (int e = 0; e < plan.entries().size(); e++) {
            int k = plan.entries().get(e).compound();
            if (Math.abs(amounts[k] - moles[k]) > THRESHOLD * Math.abs(total[e])) return true;
        }
        return false;
    }

    /**
     * The solid part of a vessel's exchange (plan 5.5, WP4c): each tag of {@code plan} whose amount over the vessel's
     * carriers passes its flag (above {@code flag} times the mass of the vessel's liquid slots; with no liquid, above 0)
     * becomes one population of its solid at its size. Each carrier gives the mass its tag states (at most what it holds:
     * the rest stays a tag), mole for mole of the carrier; the stock is taken at the vessel's temperature and pressure with
     * the new amounts and solids, less the stated heat per kg (the record's {@code enthalpy}); the inventory's internal
     * energy changes by the difference from the stock at the same temperature and pressure with the old ones. One
     * {@code SOLUTE} transfer carries the cuts' moles, that energy and the gained solids ({@code solidDirection} +1). Null
     * where no tag passes its flag.
     */
    static Exchanged solid(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags, com.wormzjl.icheme.science.solute.SolidPlan plan, Runnable checkpoint) {
        var inventory = node.inventory(); var held = inventory.tags();
        if (held == null) return null;
        // One test per tag for a vessel without fines: the liquid's mass only where some are held.
        boolean any = false;
        for (var entry : plan.entries()) any |= held.total(entry.tag()) > 0;
        if (!any) return null;
        var moles = inventory.moles(); var state = node.state();
        double liquid = liquidMass(model, state);
        double[] amounts = null; double[][] kg = null; double heat = 0;
        var gained = com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY;
        // T2 (choice 4 (a)): the hydrogen the products took from a carrier follows its mass into the coke, as a share.
        int given = tags.cracking() == null ? -1 : tags.cracking().given();
        for (var entry : plan.entries()) {
            double fines = held.total(entry.tag());
            if (!(fines > 0) || liquid > 0 && !(fines > entry.flagMassFraction() * liquid)) continue;
            if (amounts == null) { amounts = moles.clone(); kg = held.kg(); }
            double mass = 0;
            for (int c = 0; c < moles.length; c++) {
                double on = kg[entry.tag()][c];
                if (!(on > 0)) continue;
                double taken = Math.min(on, moles[c] * tags.molarMassAt(c));
                if (!(taken > 0)) continue;
                amounts[c] = taken == moles[c] * tags.molarMassAt(c) ? 0 : moles[c] - taken / tags.molarMassAt(c);
                kg[entry.tag()][c] = on - taken;
                if (given >= 0) kg[given][c] -= givenToCoke(kg[given][c], taken, moles[c] * tags.molarMassAt(c));
                mass += taken;
            }
            if (!(mass > 0)) continue;
            heat += mass * entry.heatJoulePerKg();
            gained = gained.plus(new com.wormzjl.icheme.science.fluid.state.SolidInventory(List.of(new com.wormzjl.icheme.science.fluid.state.SolidInventory.Population(
                    model.solids.require(entry.material()), com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres(entry.sizeMicrometres()), mass))));
        }
        if (amounts == null || gained.empty()) return null;
        var solids = inventory.solids().plus(gained);
        double t = state.temperature(), p = state.pressure();
        var before = model.flashTP(t, p, moles, checkpoint).withSolids(inventory.solids());
        var after = model.flashTP(t, p, amounts, checkpoint).withSolids(solids);
        double energy = after.internalEnergy() - before.internalEnergy() - heat;
        var change = new double[moles.length];
        for (int c = 0; c < moles.length; c++) change[c] = amounts[c] - moles[c];
        var kept = inventory.with(amounts, inventory.internalEnergy() + energy, solids).withTags(tags.set(kg));
        var vessel = new PassiveNetwork.Reservoir(node.id(), node.elevation(), stated(model, state, kept, after, checkpoint), node.kind(), kept);
        return new Exchanged(vessel, new ConservativeTransport.BoundaryTransfer(node.id(), change, energy, gained, 1, ConservativeTransport.BoundaryTransfer.Kind.SOLUTE), null);
    }

    /**
     * The salt part of a vessel's exchange (WP4d-4, owner 2026-11-17 "Solid in vessel"): per record of {@code plan}, the
     * salt's solid {@code s0} (the vessel's solids of its material over the salt's molar mass). Without free water, each
     * gas's total {@code T = n + s0}; the solid is set to {@code s = SaltEquilibrium.reacted(T_a, T_b, K/(F_a F_b))}, {@code F}
     * each compound's fugacity per mole in bar ({@link #fugacityPerMole}), so the gas left holds {@code p_a p_b = K}; each
     * compound falls by {@code s - s0} and the solid gains a population at the record's size or loses its material in
     * proportion. With free water {@code W}, the solid dissolves: {@code x = min(s0, max(0, solubility W / M - d))}, {@code d}
     * the pairs the water's accounts hold; each compound rises by {@code x}. A move at or below {@link #SALT_STEADY} of the
     * larger total keeps every bit. The stock is taken at the vessel's temperature and pressure with the new amounts and solids
     * against the old (the record states no heat); one {@code SOLUTE} transfer carries the compounds' change, that energy and
     * the solids gained ({@code solidDirection} +1) or lost (-1). Null where nothing moves.
     */
    static Exchanged salt(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags, com.wormzjl.icheme.science.solute.SaltPlan plan, Runnable checkpoint) {
        var inventory = node.inventory(); var state = node.state();
        double[] amounts = null; var solids = inventory.solids();
        var gained = com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY; var lost = com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY;
        for (var entry : plan.entries()) {
            double move = saltMove(node, model, tags, entry, state, false);
            if (Double.isNaN(move)) continue;
            if (amounts == null) amounts = inventory.moles().clone();
            double m = entry.law().saltMolarMass();
            boolean wet = freeWater(model, state) > 0;
            // Dry: move = s - s0, the solid formed (above 0) or given back; wet: move = x, the solid dissolved.
            double delta = wet ? -move : move;
            int a = entry.baseCompound(), b = entry.acidCompound();
            amounts[a] = delta == amounts[a] ? 0 : amounts[a] - delta;
            amounts[b] = delta == amounts[b] ? 0 : amounts[b] - delta;
            var populations = solids.populations().stream().filter(p -> p.material().id().equals(entry.material())).toList();
            if (delta > 0) {
                var population = new com.wormzjl.icheme.science.fluid.state.SolidInventory(List.of(new com.wormzjl.icheme.science.fluid.state.SolidInventory.Population(
                        model.solids.require(entry.material()), com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres(entry.sizeMicrometres()), delta * m)));
                gained = gained.plus(population); solids = solids.plus(population);
            } else {
                double held = 0;
                for (var p : populations) held += p.massKg();
                double kg = -delta * m; boolean whole = -delta >= held / m;
                var taken = new ArrayList<com.wormzjl.icheme.science.fluid.state.SolidInventory.Population>();
                for (var p : populations) taken.add(new com.wormzjl.icheme.science.fluid.state.SolidInventory.Population(p.material(), p.size(), whole ? p.massKg() : p.massKg() * (kg / held)));
                var out = new com.wormzjl.icheme.science.fluid.state.SolidInventory(taken);
                lost = lost.plus(out); solids = solids.less(out);
            }
        }
        if (amounts == null) return null;
        if (!gained.empty() && !lost.empty()) throw new IllegalStateException("salt exchange: one vessel gains one salt and loses another");
        double t = state.temperature(), p = state.pressure();
        var moles = inventory.moles();
        var before = model.flashTP(t, p, moles, checkpoint).withSolids(inventory.solids());
        var after = model.flashTP(t, p, amounts, checkpoint);
        if (!solids.empty()) after = after.withSolids(solids);
        double energy = after.internalEnergy() - before.internalEnergy();
        var change = new double[moles.length];
        for (int c = 0; c < moles.length; c++) change[c] = amounts[c] - moles[c];
        var held = inventory.with(amounts, inventory.internalEnergy() + energy, solids);
        var vessel = new PassiveNetwork.Reservoir(node.id(), node.elevation(), stated(model, state, held, after, checkpoint), node.kind(), held);
        boolean gain = !gained.empty();
        return new Exchanged(vessel, new ConservativeTransport.BoundaryTransfer(node.id(), change, energy, gain ? gained : lost, gain ? 1 : -1,
                ConservativeTransport.BoundaryTransfer.Kind.SOLUTE), null);
    }

    /**
     * Record {@code entry}'s move at {@code node} on {@code state} (WP4d-4): dry, {@code s - s0} mol of salt formed (below 0:
     * given back); wet, {@code x} mol dissolved. NaN where it does not move (no solid and not both compounds, or a move at or
     * below {@link #SALT_STEADY} of the larger total). {@code pending} counts the phases evaluated again for a fugacity. No flash.
     */
    static double saltMove(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags, com.wormzjl.icheme.science.solute.SaltPlan.Entry entry,
                           FluidThermodynamics.State state, boolean pending) {
        var inventory = node.inventory(); var moles = inventory.moles();
        double m = entry.law().saltMolarMass(), s0 = 0;
        for (var p : inventory.solids().populations()) if (p.material().id().equals(entry.material())) s0 += p.massKg();
        s0 /= m;
        double na = moles[entry.baseCompound()], nb = moles[entry.acidCompound()];
        double w = freeWater(model, state);
        if (w > 0) {
            if (!(s0 > 0)) return Double.NaN;
            var held = inventory.tags();
            double d = 0;
            // The pairs the water holds: each gas's whole amount in the vessel, its compound and its account, so the salt's totals
            // rise by x exactly and a saturated or exhausted water stops (the smaller account alone dissolved again at every
            // pass, the speciation part leaving part of the base molecular). A common-ion effect: free acid and ammonia already
            // in the vessel count against the solubility; with 1 kg of water (5.6085 mol of salt) 0.0561 mol of both gases
            // lowers x by 1 %; one gas alone changes nothing (the smaller of the two).
            double ia = held == null ? 0 : held.total(entry.baseTag()) / entry.baseMolarMass(), ib = held == null ? 0 : held.total(entry.acidTag()) / entry.acidMolarMass();
            d = Math.max(0, Math.min(na + ia, nb + ib));
            double x = Math.min(s0, Math.max(0, entry.law().solubilityKgPerKgWater() * w / m - d));
            return x > SALT_STEADY * Math.max(na + s0, nb + s0) ? x : Double.NaN;
        }
        if (!(s0 > 0) && !(na > 0 && nb > 0)) return Double.NaN;
        double ta = na + s0, tb = nb + s0;
        double fa = fugacityPerMole(model, state, entry.baseCompound(), pending) / 1e5, fb = fugacityPerMole(model, state, entry.acidCompound(), pending) / 1e5;
        if (!(fa > 0) || !(fb > 0)) return Double.NaN;
        double s = com.wormzjl.icheme.science.reaction.SaltEquilibrium.reacted(ta, tb, entry.law().constant(state.temperature()) / (fa * fb));
        double delta = Math.min(s - s0, Math.min(na, nb));
        return Math.abs(delta) > SALT_STEADY * Math.max(ta, tb) ? delta : Double.NaN;
    }

    /** Steps 3 to 5 on {@code state}: the free water, each listed volatile's fugacity per mole, the law. */
    static Speciation.Result solve(FluidThermodynamics model, SpeciationPlan plan, FluidThermodynamics.State state, double[] total, double caustic) {
        double w = freeWater(model, state);
        var species = new ArrayList<Speciation.Species>(plan.entries().size());
        for (int e = 0; e < plan.entries().size(); e++) {
            var entry = plan.entries().get(e);
            double f = total[e] > 0 && w > 0 ? fugacityPerMole(model, state, entry.compound()) : 0;
            // A debt (a total below 0) has nothing to ionise: the law takes none of it.
            species.add(new Speciation.Species(entry.law(), Math.max(0, total[e]), f));
        }
        return Speciation.solve(species, plan.water(), w, caustic, state.temperature());
    }

    /**
     * Plan 7.4 step 2: compound {@code k}'s fugacity per mole of molecular compound in {@code state}, Pa/mol,
     * {@code P / sum_p (n_p / phi_k,p)} over the slots that hold fluid; 0 where none does.
     */
    static double fugacityPerMole(FluidThermodynamics model, FluidThermodynamics.State state, int k) {
        return fugacityPerMole(model, state, k, false);
    }

    /** {@link #fugacityPerMole(FluidThermodynamics, FluidThermodynamics.State, int)}; {@code pending} counts each phase evaluated again. */
    static double fugacityPerMole(FluidThermodynamics model, FluidThermodynamics.State state, int k, boolean pending) {
        double t = state.temperature(), p = state.pressure();
        var n = new double[3]; var lnPhi = new double[3];
        for (int slot = 0; slot < 3; slot++) {
            var phase = state.phase(slot);
            if (phase == null || !(state.slotVolume(slot) > 0)) continue;
            var x = state.amountsView(slot); double held = 0;
            for (double v : x) held += v;
            if (!(held > 0)) continue;
            if (pending && !phase.carries(k)) SolverDiagnostics.count(SolverDiagnostics.saltPendingPhases);
            n[slot] = held;
            lnPhi[slot] = phase.carries(k) ? phase.logFugacityView()[k]
                    : model.hydrocarbon.phase(t, p, x, slot == FluidThermodynamics.State.VAPOR ? PengRobinsonKernel.Root.VAPOR : PengRobinsonKernel.Root.LIQUID).logFugacityView()[k];
        }
        return perMole(p, n, lnPhi);
    }

    /**
     * Compound {@code k}'s fugacity per mole over given phases at {@code t} and {@code p} (WP7c, a column's receiver): each
     * {@code amounts[i]} (mol on the model's list; a phase of none is skipped) evaluated as a vapour where {@code vapour[i]},
     * else as a liquid, whether or not it holds the compound (at infinite dilution where it holds none). Pa/mol; 0 where no
     * phase holds moles.
     */
    public static double fugacityPerMole(FluidThermodynamics model, double t, double p, int k, double[][] amounts, boolean[] vapour) {
        var n = new double[amounts.length]; var lnPhi = new double[amounts.length];
        for (int i = 0; i < amounts.length; i++) {
            var x = amounts[i]; if (x == null) continue;
            double held = 0;
            for (double v : x) held += v;
            if (!(held > 0)) continue;
            n[i] = held;
            lnPhi[i] = model.hydrocarbon.phase(t, p, x, vapour[i] ? PengRobinsonKernel.Root.VAPOR : PengRobinsonKernel.Root.LIQUID).logFugacityView()[k];
        }
        return perMole(p, n, lnPhi);
    }

    /** Plan 7.4 step 2's sum: {@code P / sum_i (n_i / phi_i)} over the phases that hold moles ({@code n_i > 0}); 0 where none does. */
    private static double perMole(double p, double[] n, double[] lnPhi) {
        double sum = 0;
        for (int i = 0; i < n.length; i++) if (n[i] > 0) sum += n[i] / DeterministicMath.exp(lnPhi[i]);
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

    /**
     * A vessel's state after its exchange, the one rule of every part that changes what it holds (hold fix 1, 2026-11-24). A
     * rigid vessel's state is fixed by its amounts, its internal energy and its wall: {@code held}'s energy-volume equilibrium
     * ({@link FluidThermodynamics#equilibriumAtVolume}) on its amounts, its internal energy less its solids' at {@code state}'s
     * temperature, its wall less the solids' volume, warm-started at {@code state}'s temperature and pressure, with
     * {@code held}'s solids (as {@code InventoryEquilibrium.gasSpace} states a rigid vessel). The interval start's refresh then
     * closes it to the inventory, its solids included. A bag or an open vessel stands at its pressure: {@code atPressure}, the
     * part's own TP flash at {@code state}'s temperature and pressure. A cracked liquid-full tank of coking seed 4 was stated
     * by that flash at 19.2 m3 inside its 1 m3 wall, and the refresh's closure from it walked to 39 MPa where its two phases
     * merged; at its wall the same tank is one dense liquid at 739.1 K and 39.9 MPa. A rigid vessel whose equilibrium does not
     * converge fails its exchange ({@link SparseNewton.Nonconvergence}, held at the node by {@link #exchange}).
     */
    static FluidThermodynamics.State stated(FluidThermodynamics model, FluidThermodynamics.State state, PassiveNetwork.Inventory held,
                                            FluidThermodynamics.State atPressure, Runnable checkpoint) {
        if (!held.rigid()) return atPressure;
        var solids = held.solids(); var moments = solids.moments(); double t = state.temperature();
        double wall = com.wormzjl.icheme.science.fluid.solver.PhaseLayout.capacityVolume(held.wallCapacity());
        var answer = model.equilibriumAtVolume(t, state.pressure(), held.internalEnergy() - moments.internalEnergy(t), wall - moments.volume(), held.moles(), checkpoint);
        if (answer == null) throw new SparseNewton.Nonconvergence("Exchange: the vessel's energy-volume equilibrium at its wall does not converge");
        return solids.empty() ? answer : answer.withSolids(solids);
    }

    /** {@code amounts} at {@code state}'s temperature and pressure with its solids. */
    private static FluidThermodynamics.State restate(FluidThermodynamics model, FluidThermodynamics.State state, double[] amounts, Runnable checkpoint) {
        var flashed = model.flashTP(state.temperature(), state.pressure(), amounts, checkpoint);
        return state.solids().empty() ? flashed : flashed.withSolids(state.solids());
    }
}
