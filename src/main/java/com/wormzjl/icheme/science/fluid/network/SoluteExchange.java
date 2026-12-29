package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.ThermoHold;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel;
import java.util.ArrayList;
import java.util.List;

/**
 * What a vessel's contents do among themselves at an interval's start (batch 2026-11-16-solute-reaction-system, plan 7.4 "How it is booked"): its accounts
 * settle, its salt dissolves or sets, its water's acids and bases split between molecules, ions and bound compounds ({@link AqueousExchange}), its fines
 * become solids and its cracked mass products. Within the interval all of it is frozen: what arrives is exchanged at the next start.
 *
 * <p>Each part is booked as {@link ConservativeTransport.BoundaryTransfer.Kind#SOLUTE} transfers at the vessel, the fluid's change and its energy; the
 * tag pass books the same moles on the tags ({@code TagTransport}). A steady vessel keeps every bit and books nothing. A vessel's state after a part is
 * {@link #stated}: a rigid vessel at its wall, its energy and its amounts, a bag or an open vessel at its pressure. The interval
 * start's refresh ({@link InventoryEquilibrium#completed}) then closes every vessel to its inventory and its wall.</p>
 */
public final class SoluteExchange {
    /** The relative change of a compound below which a vessel whose water binds no gas keeps every bit. */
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

    private SoluteExchange() {}

    /**
     * The island after the exchange of every vessel of {@code graph}: the graph itself, no boundary and not converted when the
     * model has no plan or no vessel was set.
     */
    public static InventoryEquilibrium.Refreshed exchange(PassiveNetwork graph, FluidThermodynamics model, Runnable checkpoint) {
        return exchange(graph, model, checkpoint, WaterReadings.none(graph));
    }

    /** Whether an interval's start exchanges {@code node}: a vessel with something in it. */
    static boolean exchanges(PassiveNetwork.Reservoir node) { return node.kind() == PassiveNetwork.NodeKind.RESERVOIR && !node.fixed() && !node.empty(); }

    /** That exchange, with what each vessel's water chemistry read in {@code readings}, by node. */
    static InventoryEquilibrium.Refreshed exchange(PassiveNetwork graph, FluidThermodynamics model, Runnable checkpoint, WaterReadings.Reading[] readings) {
        var tags = model.tagModel(); var plan = tags.aqueous(); var solids = tags.solids(); var salts = tags.salts(); var accounts = tags.accountPlan(); var cracking = tags.cracking();
        if (plan == null && solids == null && salts == null && accounts == null && cracking == null) return InventoryEquilibrium.Refreshed.as(graph);
        List<PassiveNetwork.Reservoir> nodes = null; List<ConservativeTransport.BoundaryTransfer> booked = null;
        for (int i = 0; i < graph.reservoirs().size(); i++) {
            var node = graph.reservoirs().get(i);
            if (!exchanges(node)) continue;
            Exchanged settled = null, wetSalt = null, done = null, drySalt = null, solid = null, cracked = null;
            try {
                var at = node;
                // WPK-2: the compounds' accounts settle first; every part after reads the vessel they left.
                if (accounts != null) { settled = account(at, model, tags, accounts, checkpoint); if (settled != null) at = settled.node(); }
                // WP4d-4: a wet vessel dissolves its salt before the speciation part ionises it; a dry one sets its salt after
                // the speciation part gave every ion back. Each part on what the one before left.
                boolean wet = salts != null && freeWater(model, at.state()) > 0;
                if (wet) { wetSalt = salt(at, model, tags, salts, checkpoint); if (wetSalt != null) at = wetSalt.node(); }
                // The water's acids and bases: their ions, and the gas bound to an amine.
                if (plan != null) { done = AqueousExchange.vessel(at, model, tags, checkpoint, readings, i); if (done != null) at = done.node(); }
                if (salts != null && !wet) { drySalt = salt(at, model, tags, salts, checkpoint); if (drySalt != null) at = drySalt.node(); }
                // WP4c: the solid part on the same pass, after the speciation part, on what it left.
                if (solids != null) { solid = solid(at, model, tags, solids, checkpoint); if (solid != null) at = solid.node(); }
                // T2 (choice 6 (a)): the cracking part last, on what the solid part left.
                if (cracking != null) cracked = crack(at, model, tags, cracking, checkpoint);
            }
            catch (ThermoHold hold) { throw hold.at(node.id()); }
            catch (SparseNewton.Nonconvergence failure) { throw failure.at(node.id()); }
            if (settled == null && wetSalt == null && done == null && drySalt == null && solid == null && cracked == null) continue;
            if (nodes == null) { nodes = new ArrayList<>(graph.reservoirs()); booked = new ArrayList<>(); }
            for (var part : new Exchanged[]{settled, wetSalt, done, drySalt, solid, cracked}) {
                if (part == null) continue;
                nodes.set(i, part.node()); booked.addAll(part.boundaries());
                if (part == done) for (var b : part.boundaries()) SolverDiagnostics.count(binds(tags, b) ? SolverDiagnostics.boundGasExchanges : SolverDiagnostics.speciationExchanges);
                else SolverDiagnostics.count(part == settled ? SolverDiagnostics.accountExchanges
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
     * part; one that (b) shows its water off its balance ({@link AqueousExchange#pending}), in its speciation part. No solve and no flash:
     * tag sums and the aqueous slot only. {@link Pending#NONE} after two null tests on a model without either plan. A
     * certificate's replay runs no exchange beyond the {@code SOLUTE} transfers its interval holds, so a certificate ends at
     * the first interval start of its replay where a vessel's part is pending that its certified interval does not book
     * ({@code IslandCertificate.exchangeDue}, WPX-1). WPK-2: a vessel whose account part would make a transfer ({@link #settles})
     * is pending in its speciation part. T2: a vessel whose cracked mass on its ready carriers
     * ({@link com.wormzjl.icheme.science.solute.CrackingPlan#due}) passes the cracking part's flag is pending in its cracking part.
     */
    public static Pending pending(PassiveNetwork graph, FluidThermodynamics model) {
        var tags = model.tagModel(); var plan = tags.aqueous(); var solids = tags.solids(); var salts = tags.salts(); var accounts = tags.accountPlan(); var cracking = tags.cracking();
        if (plan == null && solids == null && salts == null && accounts == null && cracking == null) return Pending.NONE;
        int water = tags.water();
        List<Long> solid = null, speciation = null, cracks = null;
        for (var node : graph.reservoirs()) {
            if (!exchanges(node)) continue;
            // WP4d-4: a vessel that holds the salt's solid or both its compounds, whose salt part would move (no flash).
            if (salts != null) for (var entry : salts.entries()) {
                if (Double.isNaN(saltMove(node, model, tags, entry, node.state(), true))) continue;
                if (solid == null) solid = new ArrayList<>();
                solid.add(node.id());
                break;
            }
            // A vessel whose water shows itself off its balance is pending in its speciation part, with or without tags.
            boolean found = plan != null && AqueousExchange.pending(node, model, tags);
            var held = node.inventory().tags();
            if (held == null) { if (found) { if (speciation == null) speciation = new ArrayList<>(); speciation.add(node.id()); } continue; }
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
            if (accounts != null) for (var entry : accounts.entries()) if (!found) found = settles(entry, node.inventory().moles(), held) != null;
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
                ConservativeTransport.BoundaryTransfer.Kind.SOLUTE));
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

    /** A vessel after a part of its exchange and the transfers that book it, in their order. */
    record Exchanged(PassiveNetwork.Reservoir node, List<ConservativeTransport.BoundaryTransfer> boundaries) {
        Exchanged(PassiveNetwork.Reservoir node, ConservativeTransport.BoundaryTransfer boundary) { this(node, List.of(boundary)); }
    }

    /** The free water of {@code state}, kg: the water of its aqueous slot, 0 where it holds no aqueous liquid. */
    public static double freeWater(FluidThermodynamics model, FluidThermodynamics.State state) {
        int slot = state.slot(FluidThermodynamics.AQUEOUS);
        if (slot < 0) return 0;
        int w = state.componentCount() - 1;
        return state.amountsView(slot)[w] * model.molecularWeight(w);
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
                        ConservativeTransport.BoundaryTransfer.Kind.SOLUTE));
    }

    /** Whether {@code boundary} is a vessel's bound-gas part (N1): the water chemistry's transfer that moves a bound compound; its other moves the tagged ones. */
    static boolean binds(TagModel tags, ConservativeTransport.BoundaryTransfer boundary) {
        return boundary.kind() == ConservativeTransport.BoundaryTransfer.Kind.AQUEOUS && tags.aqueous() != null && tags.aqueous().binds(boundary.moles());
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
        return new Exchanged(vessel, new ConservativeTransport.BoundaryTransfer(node.id(), change, energy, gained, 1, ConservativeTransport.BoundaryTransfer.Kind.SOLUTE));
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
                ConservativeTransport.BoundaryTransfer.Kind.SOLUTE));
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
}
