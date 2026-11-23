package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Cracking;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.CrackingPlan;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The cracking part of a vessel's exchange (batch 2026-11-16-solute-reaction-system, THERMAL_CRACKING_PLAN.md 7.1 step 2, T2
 * test 3): a vessel of {@code crude_pc12} whose {@code cracked} passes the flag turns it into the products of its yield row;
 * mass, hydrogen by formula (with {@code hydrogen_given}), sulfur (with hydrogen sulfide) and energy close; below the flag
 * nothing happens; a carrier whose row names a product the island does not list waits; the tag pass books the exchange's tags
 * from the same expression.
 */
class CrackingExchangeTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final Cracking.Table TABLE = CATALOG.crackingTable("icheme:refinery").orElseThrow();
    /** Nitrogen, hydrogen sulfide, the heavy cut and every product of its row. */
    private static final List<String> LIST = list(null);
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(LIST);
    private final int pc12 = MODEL.components().indexOf("crude_pc12"), nitrogen = MODEL.components().indexOf("Nitrogen"), h2s = MODEL.components().indexOf("HydrogenSulfide");
    private final double[] mw = MODEL.molecularWeights();
    private final CrackingPlan plan = MODEL.tagModel().cracking();
    private final int cracked = tag("cracked"), given = tag("hydrogen_given"), sulfur = tag("sulfur");

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }

    /** The list without {@code dropped} (null: none). */
    private static List<String> list(String dropped) {
        int r = TABLE.reactantOf("crude_pc12");
        var out = new ArrayList<String>(List.of("Nitrogen", "HydrogenSulfide", "crude_pc12"));
        for (int j = 0; j < TABLE.species().size(); j++) if (TABLE.yield(r, j) > 0) out.add(TABLE.species().get(j).id());
        if (dropped != null) out.remove(dropped);
        return out;
    }
    private int tag(String id) {
        var tags = MODEL.tagModel();
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    /** 1 m3 at {@code t} and {@code p}: {@code liquid} m3 of the heavy cut (950 kg/m3), the rest nitrogen, on {@code model}. */
    private static FluidThermodynamics.State vessel(FluidThermodynamics model, double t, double p, double liquid) {
        var w = model.molecularWeights(); var n = new double[w.length];
        n[model.components().indexOf("crude_pc12")] = liquid * 950 / w[model.components().indexOf("crude_pc12")];
        n[model.components().indexOf("Nitrogen")] = p * (1 - liquid) / (FluidThermodynamics.R * t);
        var once = model.flashTP(t, p, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return model.flashTP(t, p, n, NOOP);
    }
    /** A vessel of {@code state} at its default tags with {@code kg} of cracked on the heavy cut and its sulfur times {@code sulfurFactor}. */
    private static PassiveNetwork.Reservoir withCracked(FluidThermodynamics model, FluidThermodynamics.State state, double kg, double sulfurFactor) {
        var plain = new PassiveNetwork.Reservoir(1, 0, state);
        var axis = model.tagModel(); var held = axis.defaults(plain.inventory().moles()).kg();
        int c = model.components().indexOf("crude_pc12");
        for (int t = 0; t < axis.tagCount(); t++) {
            if (axis.tags().get(t).id().equals("cracked")) held[t][c] = kg;
            if (axis.tags().get(t).id().equals("sulfur")) for (int k = 0; k < held[t].length; k++) held[t][k] *= sulfurFactor;
        }
        return new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().withTags(TagSet.of(held, model.componentCount())));
    }
    private static PassiveNetwork graph(PassiveNetwork.Reservoir node) { return new PassiveNetwork(List.of(node), List.of()); }
    private double mass(double[] moles) { double kg = 0; for (int c = 0; c < moles.length; c++) kg += moles[c] * mw[c]; return kg; }
    /** The table's species of model compound {@code c}. */
    private Cracking.Species species(int c) {
        var id = MODEL.components().get(c);
        for (var s : TABLE.species()) if (s.id().equals(id)) return s;
        throw new AssertionError(id);
    }
    private static ConservativeTransport.BoundaryTransfer solute(InventoryEquilibrium.Refreshed r) {
        return r.boundaries().stream().filter(b -> b.kind() == ConservativeTransport.BoundaryTransfer.Kind.SOLUTE && b.solids().empty()).findFirst().orElseThrow();
    }

    @Test void aHeavyCutsCrackedMassBecomesItsRowsProductsWithMassHydrogenAndEnergyExact() {
        double t = 753.15, p = 20e5;
        var state = vessel(MODEL, t, p, .6);
        double cut = new PassiveNetwork.Reservoir(1, 0, state).inventory().moles()[pc12] * mw[pc12], kg = .02 * cut;
        assertTrue(plan.ready(pc12), "every product of the row is on the list");
        // Sulfur 0: each product's moles by the row; hydrogen by formula closes with hydrogen_given.
        var node = withCracked(MODEL, state, kg, 0);
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        var r = SoluteExchange.exchange(graph(node), MODEL, NOOP);
        assertTrue(r.converted()); assertEquals(1, SolverDiagnostics.crackingExchanges.sum());
        var b = solute(r); var dn = b.moles();
        var after = r.graph().reservoirs().getFirst();
        assertEquals(-kg / mw[pc12], dn[pc12], 1e-12 * kg / mw[pc12], "the cut loses cracked / M");
        var products = plan.products(pc12); var yields = plan.yields(pc12);
        for (int k = 0; k < products.length; k++) assertEquals(kg * yields[k] / mw[products[k]], dn[products[k]], 1e-12 * kg / mw[products[k]], MODEL.components().get(products[k]));
        assertEquals(0, dn[nitrogen]); assertEquals(0, dn[h2s], "no sulfur, no hydrogen sulfide");
        double in = mass(node.inventory().moles()), out = mass(after.inventory().moles());
        assertEquals(in, out, 1e-12 * in, "mass in equals mass out");
        double hydrogen = 0;
        for (int c = 0; c < dn.length - 1; c++) if (dn[c] != 0) hydrogen += dn[c] * mw[c] * species(c).hydrogenShare();
        var held = after.inventory().tags();
        assertEquals(0, held.get(cracked, pc12), "cracked is spent");
        assertEquals(kg * plan.hydrogenGivenPerKg(pc12), held.get(given, pc12), 1e-15 * kg);
        assertEquals(held.get(given, pc12), hydrogen, 1e-12 * kg, "the products' hydrogen less the reactant's is the hydrogen given");
        // Energy: H(after) - H(before) - heat, both TP flashes at the vessel's T and P.
        double heat = kg * plan.heatPerKg(pc12);
        double h0 = MODEL.flashTP(t, p, node.inventory().moles(), NOOP).enthalpy(), h1 = MODEL.flashTP(t, p, after.inventory().moles(), NOOP).enthalpy();
        assertEquals(h1 - h0 - heat, b.totalEnergyJoule(), 1e-9 * Math.abs(h0), "the energy booked");
        assertEquals(node.inventory().internalEnergy() + b.totalEnergyJoule(), after.inventory().internalEnergy(), 1e-9 * Math.abs(h0));
        System.out.printf(Locale.ROOT, "T2_EXCHANGE %.3f kg cracked of %.1f kg of pc12 at %.2f K: heat %.4e J (%.1f kJ/kg), dH %.4e J, booked %.4e J, hydrogen given %.4e kg%n",
                kg, cut, t, heat, heat / kg / 1e3, h1 - h0, b.totalEnergyJoule(), held.get(given, pc12));
    }

    @Test void theGasShareOfTheSulfurBecomesHydrogenSulfideAndTheCutsTakeTheRest() {
        double t = 753.15, p = 20e5;
        var state = vessel(MODEL, t, p, .6);
        double cut = new PassiveNetwork.Reservoir(1, 0, state).inventory().moles()[pc12] * mw[pc12], kg = .02 * cut;
        var node = withCracked(MODEL, state, kg, 1);
        var start = node.inventory().tags();
        assertTrue(start.get(sulfur, pc12) > 0, "the heavy cut holds its default sulfur");
        var r = SoluteExchange.exchange(graph(node), MODEL, NOOP);
        var b = solute(r); var after = r.graph().reservoirs().getFirst(); var end = after.inventory().tags();
        double lost = start.get(sulfur, pc12) - end.get(sulfur, pc12), cuts = 0;
        for (int c = 0; c < MODEL.componentCount() - 1; c++) if (c != pc12 && !Double.isNaN(MODEL.tagModel().cutLowerKelvinAt(c))) cuts += end.get(sulfur, c) - start.get(sulfur, c);
        double hs = b.moles()[h2s] * CrackingPlan.SULFUR_MOLAR_MASS;
        assertTrue(hs > 0, "hydrogen sulfide made");
        assertEquals(start.get(sulfur, pc12) * (kg / cut), lost, 1e-12 * lost, "the cracked share of the cut's sulfur leaves it");
        assertEquals(lost, cuts + hs, 1e-12 * lost, "sulfur: lost by the reactant = gained by the product cuts + the hydrogen sulfide's");
        double in = mass(node.inventory().moles()), out = mass(after.inventory().moles());
        assertEquals(in, out, 1e-12 * in, "mass exact with the hydrogen sulfide's mass taken from the gas products");
        System.out.printf(Locale.ROOT, "T2_SULFUR %.4e kg of sulfur cracked: %.4e kg on the cuts, %.4e kg as %.4e mol of hydrogen sulfide%n", lost, cuts, hs, b.moles()[h2s]);
    }

    @Test void belowTheFlagNothingHappensAndAMissingProductKeepsCrackedWaiting() {
        double t = 753.15, p = 20e5;
        var state = vessel(MODEL, t, p, .6);
        double liquid = 0;
        for (int c = 0; c < mw.length; c++) liquid += (state.totals()[c] - state.vaporAmountsView()[c]) * mw[c];
        var below = graph(withCracked(MODEL, state, .5e-3 * liquid, 1));
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        var r = SoluteExchange.exchange(below, MODEL, NOOP);
        assertSame(below, r.graph()); assertFalse(r.converted());
        assertEquals(0, SolverDiagnostics.flashCalls.sum(), "below the flag: no flash");
        assertTrue(SoluteExchange.pending(below, MODEL).none(), "nothing pending below the flag");
        assertEquals(List.of(1L), SoluteExchange.pending(graph(withCracked(MODEL, state, 2e-3 * liquid, 1)), MODEL).cracking(), "above it the cracking part is");
        // An island without methane: pc12's row names a product it does not list, so its cracked waits as a tag.
        var lacking = FluidTestSupport.model(CATALOG, "icheme:refinery").on(list("Methane"));
        var cut = lacking.components().indexOf("crude_pc12");
        assertFalse(lacking.tagModel().cracking().ready(cut));
        var waiting = graph(withCracked(lacking, vessel(lacking, t, p, .6), .05 * liquid, 1));
        assertSame(waiting, SoluteExchange.exchange(waiting, lacking, NOOP).graph(), "it waits");
        assertTrue(SoluteExchange.pending(waiting, lacking).none(), "and nothing is pending for it");
    }

    /** 1 m3 of nitrogen at {@code t} and {@code p} with {@code share} kg of the heavy cut per kg: a gas space. */
    private FluidThermodynamics.State gasSpace(double t, double p, double share) {
        var n = new double[mw.length];
        n[nitrogen] = p / (FluidThermodynamics.R * t);
        n[pc12] = share / (1 - share) * n[nitrogen] * mw[nitrogen] / mw[pc12];
        var state = MODEL.flashTP(t, p, n, NOOP);
        assertFalse(FluidThermodynamics.holdsPhase(state, FluidThermodynamics.OIL), "a gas space holds no liquid");
        return state;
    }

    /**
     * A vessel with no liquid (the drum island's hold of 2026-11-23): its flag is on its whole fluid's mass, so a trace of
     * cracked carried in with the gas is not due, costs no flash and stays on its cut; above the flag the part is due.
     */
    @Test void aTraceOfCrackedInAGasSpaceIsNotDue() {
        var state = gasSpace(900, 1e5, .01);
        double fluid = mass(state.totals());
        var trace = graph(withCracked(MODEL, state, 2.042095429913155e-24, 1));
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        assertSame(trace, SoluteExchange.exchange(trace, MODEL, NOOP).graph(), "the trace stays a tag");
        assertEquals(0, SolverDiagnostics.flashCalls.sum(), "no flash for it");
        assertTrue(SoluteExchange.pending(trace, MODEL).none(), "nothing pending for a trace");
        assertTrue(SoluteExchange.pending(graph(withCracked(MODEL, state, .5e-3 * fluid, 1)), MODEL).none(), "nor below the flag of the fluid's mass");
        assertEquals(List.of(1L), SoluteExchange.pending(graph(withCracked(MODEL, state, 2e-3 * fluid, 1)), MODEL).cracking(), "above it the cracking part is due");
    }

    /**
     * A carrier whose cracked and cracked_paid crack whole, at the amounts of the drum island's vessel (2026-11-23): both
     * tags end at exactly 0, where the paid part taken as a difference of their sum left -4.3e-41 kg and the tag set refused it.
     */
    @Test void aCarrierThatCracksWholeLeavesBothProgressTagsAtZero() {
        var axis = MODEL.tagModel(); int paid = tag("cracked_paid");
        var moles = new PassiveNetwork.Reservoir(1, 0, gasSpace(900, 1e5, .01)).inventory().moles();
        var kg = new double[axis.tagCount()][MODEL.componentCount()];
        kg[cracked][pc12] = 2.042095429913155e-24; kg[paid][pc12] = 1.4788430953693964e-27;
        var applied = plan.apply(moles, kg, axis.molarMass(), axis);
        assertEquals(0.0, applied.kg()[cracked][pc12], "cracked is spent");
        assertEquals(0.0, applied.kg()[paid][pc12], "cracked_paid is spent, exactly");
        assertEquals(2.042095429913155e-24 + 1.4788430953693964e-27, applied.crackedKg(), "the mass that cracks is their sum");
        assertEquals(2.042095429913155e-24 * plan.heatPerKg(pc12), applied.heat(), "heat for the unpaid part alone");
        axis.set(applied.kg());
        // The carrier's mass limits the exchange: cracked first, then the rest from cracked_paid.
        double m = moles[pc12] * mw[pc12];
        kg[cracked][pc12] = .75 * m; kg[paid][pc12] = .5 * m;
        var limited = plan.apply(moles, kg, axis.molarMass(), axis);
        assertEquals(0.0, limited.kg()[cracked][pc12], "cracked first");
        assertEquals(.5 * m - (m - .75 * m), limited.kg()[paid][pc12], "the rest of the carrier from cracked_paid");
        assertEquals(m, limited.crackedKg(), "the carrier's mass");
    }

    @Test void theTagPassBooksTheExchangesTagsAndClosesEachTag() {
        double t = 753.15, p = 20e5;
        var state = vessel(MODEL, t, p, .6);
        double cut = new PassiveNetwork.Reservoir(1, 0, state).inventory().moles()[pc12] * mw[pc12], kg = .02 * cut;
        var node = withCracked(MODEL, state, kg, 1);
        var g = graph(node);
        var settings = PassiveIntervalSolver.Settings.defaults();
        var result = new PassiveIntervalSolver(MODEL).solve(g, 5, settings, NOOP, settings.initialStep(), java.util.Map.of(), java.util.Map.of(), TagPlan.EMPTY);
        var exchanged = SoluteExchange.exchange(g, MODEL, NOOP).graph().reservoirs().getFirst().inventory().tags();
        var end = result.graph().reservoirs().getFirst().inventory().tags();
        var start = node.inventory().tags();
        for (int tg = 0; tg < start.tags(); tg++) {
            double booked = 0;
            for (var b : result.tagBoundaries()) booked += b.direction() * b.kg().total(tg);
            assertEquals(start.total(tg) + booked, end.total(tg), 1e-12 * Math.max(start.total(tg), 1e-30), MODEL.tagModel().tags().get(tg).id() + ": start and bookings");
            for (int c = 0; c < start.carriers(); c++)
                assertEquals(exchanged.get(tg, c), end.get(tg, c), 1e-12 * Math.max(Math.abs(exchanged.get(tg, c)), 1e-12 * kg), MODEL.tagModel().tags().get(tg).id() + " on " + c + ": the pass gives the exchange's tags");
        }
        assertEquals(0, end.get(cracked, pc12)); assertTrue(end.get(given, pc12) > 0);
    }
}
