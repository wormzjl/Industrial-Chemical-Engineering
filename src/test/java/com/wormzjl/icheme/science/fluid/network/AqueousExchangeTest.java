package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.aqueous.AqueousLaw;
import com.wormzjl.icheme.science.aqueous.AqueousState;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagModel;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * One water chemistry in a vessel (stage A2 of batch 2026-12-25-amine-absorption, UNIFIED_AQUEOUS_A2_DESIGN.md section 8): an amine, ammonia, both
 * acid gases and a strong acid in one water, solved once; the compounds' accounts beside their ions; a sheet's drum beside the world's vessel.
 */
class AqueousExchangeTest {
    private static final Runnable NOOP = () -> {};
    private static final String CO2 = "CarbonDioxide", H2S = "HydrogenSulfide", MDEA = "Methyldiethanolamine", NH3 = "Ammonia", HCL = "HydrogenChloride";
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", CO2, H2S, NH3, HCL, MDEA, MDEA + CO2, MDEA + H2S));
    private static final TagModel TAGS = MODEL.tagModel();
    private static final int WATER = MODEL.componentCount() - 1;

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }

    private static int at(String id) { int k = MODEL.components().indexOf(id); assertTrue(k >= 0, id); return k; }
    private static int tag(String id) { int t = TAGS.indexOf(id); assertTrue(t >= 0, id); return t; }
    private static double molar(String tag) { return TAGS.tags().get(tag(tag)).molarMass(); }

    /** 1000 kg of water with {@code moles} of the compounds, by name. */
    private static double[] water(Object... moles) {
        double[] n = new double[WATER + 1];
        n[WATER] = 1000 / MODEL.molecularWeight(WATER);
        n[at("Nitrogen")] = 50;
        for (int i = 0; i < moles.length; i += 2) n[at((String) moles[i])] = ((Number) moles[i + 1]).doubleValue();
        return n;
    }
    /** A rigid vessel that {@code n} fills at {@code kelvin} and {@code pascal}, with {@code tags} (id, mol on the water). */
    private static PassiveNetwork vessel(double[] n, double kelvin, double pascal, Object... tags) {
        var state = MODEL.flashTP(kelvin, pascal, n, NOOP);
        var kg = new double[TAGS.tagCount()][WATER + 1];
        for (int i = 0; i < tags.length; i += 2) kg[tag((String) tags[i])][WATER] = ((Number) tags[i + 1]).doubleValue() * molar((String) tags[i]);
        var inventory = new PassiveNetwork.Reservoir(1, 0, state).inventory().withRigid(true).withTags(TAGS.set(kg));
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, inventory)), List.of());
    }
    private static PassiveNetwork.Reservoir only(PassiveNetwork graph) { return graph.reservoirs().getFirst(); }
    private static double ions(PassiveNetwork graph, String tag) { return only(graph).inventory().tags().total(tag(tag)) / molar(tag); }
    private static double held(PassiveNetwork graph, String... ids) { double sum = 0; for (String id : ids) sum += only(graph).inventory().moles()[at(id)]; return sum; }

    /** Mol of each element's compound in all its homes: carbon dioxide, hydrogen sulfide, ammonia, hydrogen chloride, the amine. */
    private static double[] whole(PassiveNetwork graph) {
        return new double[] {held(graph, CO2, MDEA + CO2) + ions(graph, "bicarbonate"), held(graph, H2S, MDEA + H2S) + ions(graph, "bisulfide"),
                held(graph, NH3) + ions(graph, "ammonium"), held(graph, HCL) + ions(graph, "acid_chloride"), held(graph, MDEA, MDEA + CO2, MDEA + H2S)};
    }

    /** Starts until none moves anything: the vessel at rest and how many moved it. */
    private record Rested(PassiveNetwork graph, int moves) {}
    private static Rested rest(PassiveNetwork graph) {
        double[] before = whole(graph);
        double energy = only(graph).inventory().internalEnergy();
        for (int i = 0; i < 12; i++) {
            var r = SoluteExchange.exchange(graph, MODEL, NOOP);
            if (!r.converted()) return new Rested(graph, i);
            for (var b : r.boundaries()) { assertEquals(ConservativeTransport.BoundaryTransfer.Kind.SOLUTE, b.kind()); energy += b.totalEnergyJoule(); }
            graph = r.graph();
            assertArrayEquals(before, whole(graph), 1e-9, "each compound over its homes");
            assertEquals(energy, only(graph).inventory().internalEnergy(), 1e-6, "the inventory takes what the transfers carry");
            for (double v : only(graph).inventory().moles()) assertTrue(v >= 0);
        }
        throw new AssertionError("the vessel does not rest");
    }

    /** The law at the vessel's own temperature on what its water holds: each molecule stands at the cubic's fugacity. */
    private static AqueousState law(PassiveNetwork graph) {
        var plan = TAGS.aqueous(); var node = only(graph); var state = node.state();
        double w = SoluteExchange.freeWater(MODEL, state);
        double[] total = new double[plan.size()], capacity = new double[plan.size()], all = whole(graph);
        for (int m = 0; m < plan.size(); m++) {
            int c = plan.compound(m); String id = MODEL.components().get(c);
            total[m] = all[List.of(CO2, H2S, NH3, HCL, MDEA).indexOf(id)] / w;
            capacity[m] = plan.binder(m) ? AqueousLaw.IN_WATER : plan.capacity(m, SoluteExchange.fugacityPerMole(MODEL, state, c), w, state.temperature());
        }
        var out = new AqueousState();
        AqueousLaw.solve(plan, state.temperature(), total, capacity, 0, 0, out);
        assertTrue(out.converged);
        return out;
    }

    /** One water with an amine, ammonia, both gases and hydrogen chloride: one solve gives every home, and more ammonia takes gas off the amine. */
    @Test void ammoniaSharesTheGasesWithTheAmine() {
        double last = Double.POSITIVE_INFINITY, bicarbonate = -1;
        for (double ammonia : new double[] {0, 200, 800}) {
            var rested = rest(vessel(water(MDEA, 3000, CO2, 900, H2S, 600, NH3, ammonia, HCL, 100), 313.15, 5e5));
            var graph = rested.graph();
            var law = law(graph); var plan = TAGS.aqueous();
            double w = SoluteExchange.freeWater(MODEL, only(graph).state()), bound = held(graph, MDEA + CO2, MDEA + H2S);
            System.out.printf(Locale.ROOT, "A2 mixed water, %.0f mol of ammonia: %d starts, pH %.3f, %.2f K; bound %.2f + %.2f, tags bicarbonate %.2f, bisulfide %.2f, ammonium %.2f, chloride %.4f, free %.3f + %.3f, ammonia %.3f mol%n",
                    ammonia, rested.moves(), law.pH, only(graph).state().temperature(), held(graph, MDEA + CO2), held(graph, MDEA + H2S), ions(graph, "bicarbonate"), ions(graph, "bisulfide"), ions(graph, "ammonium"),
                    ions(graph, "acid_chloride"), held(graph, CO2), held(graph, H2S), held(graph, NH3));
            // 1500 mol of free gas and 9 K at first; each start leaves about a hundredth, and the floor is 1e-6 of a home.
            assertTrue(rested.moves() <= 4, "starts: " + rested.moves());
            assertEquals(100, ions(graph, "acid_chloride"), 1e-3, "the strong acid is ions");
            for (int m : plan.tagged()) assertEquals(law.tagged(m) * w, only(graph).inventory().tags().total(plan.tag(m)) / plan.molarMass(m), 2e-2, "the tag of " + plan.master(m));
            assertEquals(law.bound(plan.masterOf(CO2), plan.masterOf(MDEA)) * w, held(graph, MDEA + CO2), .5);
            assertEquals(law.bound(plan.masterOf(H2S), plan.masterOf(MDEA)) * w, held(graph, MDEA + H2S), .5);
            assertTrue(bound < last, "ammonia is the stronger base: the amine holds " + bound + " after " + last);
            assertTrue(ions(graph, "bicarbonate") + ions(graph, "bisulfide") > bicarbonate, "and the tags more");
            last = bound; bicarbonate = ions(graph, "bicarbonate") + ions(graph, "bisulfide");
        }
    }

    /** A solve of the law on a vessel at rest: one, without a flash, and nothing is pending. */
    @Test void aMixedWaterAtRestCostsOneSolve() {
        var graph = rest(vessel(water(MDEA, 3000, CO2, 900, H2S, 600, NH3, 200, HCL, 100), 313.15, 5e5)).graph();
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        assertFalse(SoluteExchange.exchange(graph, MODEL, NOOP).converted());
        assertEquals(1, SolverDiagnostics.speciations.sum());
        assertEquals(0, SolverDiagnostics.flashCalls.sum());
        assertTrue(SoluteExchange.pending(graph, MODEL).none());
        assertEquals(1, SolverDiagnostics.speciations.sum(), "the certificate's question solves nothing");
    }

    private static PassiveIntervalSolver.Result interval(PassiveNetwork graph) {
        return new PassiveIntervalSolver(MODEL).solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
    }
    /** Kg that node 1's tag {@code id} got by {@code SOLUTE} in {@code r}, less what it gave. */
    private static double booked(PassiveIntervalSolver.Result r, String id) {
        double kg = 0;
        for (var b : r.tagBoundaries()) if (b.nodeId() == 1 && b.kind() == ConservativeTransport.BoundaryTransfer.Kind.SOLUTE) kg += b.direction() * b.kg().total(tag(id));
        return kg;
    }

    /**
     * Carbon dioxide has an account and ions. In one interval the account's 20 mol join the compound and then 90 % of it turns to ions on the
     * ammonia's water: two transfers of one compound at one node, each booked on its own tag, and the carbon closes over the three.
     */
    @Test void carbonDioxidesAccountAndIonsMoveInOneInterval() {
        for (double account : new double[] {20, -20, -60}) {
            // -60 against 50 mol of the compound: the compound goes, 10 mol of debt wait and nothing is left to ionise.
            var start = vessel(water(NH3, 100, CO2, 50), 313.15, 5e5, "carbon_dioxide_account", account);
            var r = interval(start);
            var solutes = r.boundaries().stream().filter(b -> b.kind() == ConservativeTransport.BoundaryTransfer.Kind.SOLUTE).toList();
            double settled = Math.max(account, -50), left = 50 + settled, ions = ions(r.graph(), "bicarbonate");
            System.out.printf(Locale.ROOT, "A2 account %.0f mol: transfers %s of carbon dioxide; compound %.6f, bicarbonate %.6f, account %.6f mol%n", account,
                    solutes.stream().map(b -> String.format(Locale.ROOT, "%.6f", b.moles()[at(CO2)])).toList(), held(r.graph(), CO2), ions, ions(r.graph(), "carbon_dioxide_account"));
            assertEquals(account < -50 ? 1 : 2, solutes.size());
            assertEquals(settled, solutes.getFirst().moles()[at(CO2)], 1e-12, "the account first, whole");
            assertEquals(0, solutes.getFirst().totalEnergyJoule(), 0);
            assertEquals(account - settled, ions(r.graph(), "carbon_dioxide_account"), 1e-12);
            assertEquals(-settled * molar("carbon_dioxide_account"), booked(r, "carbon_dioxide_account"), 1e-12, "the account's tag by the account alone");
            if (account > -50) {
                assertTrue(ions > .9 * left, "ions " + ions + " of " + left);
                assertEquals(-ions, solutes.getLast().moles()[at(CO2)], 1e-10, "then the ions");
                assertEquals(ions(r.graph(), "ammonium"), -solutes.getLast().moles()[at(NH3)], 1e-10);
            }
            assertEquals(ions * molar("bicarbonate"), booked(r, "bicarbonate"), 1e-12, "the bicarbonate's tag by the ions alone");
            assertEquals(50 + account, held(r.graph(), CO2) + ions + ions(r.graph(), "carbon_dioxide_account"), 1e-10, "carbon");
            assertEquals(only(r.graph()).inventory().tags().total(tag("bicarbonate")), only(r.graph()).inventory().tags().get(tag("bicarbonate"), WATER), 0, "on the water");
        }
    }

    /** A water without an acid or base but carbon dioxide has a pH and no ions worth a tag; its account settles alone. */
    @Test void carbonDioxideAloneStaysACompound() {
        var graph = vessel(water(CO2, 50), 313.15, 5e5);
        assertSame(graph, SoluteExchange.exchange(graph, MODEL, NOOP).graph());
        assertTrue(SoluteExchange.pending(graph, MODEL).none());
    }

    /** A sheet's drum takes the world's answer: the same split at one temperature and pressure, to the bit; and what the vessel ends as moves no more in the drum. */
    @Test void aSheetsDrumHoldsWhatTheVesselDoes() {
        var thermo = new FlowThermo(MODEL, CATALOG, "icheme:refinery", NOOP);
        var start = vessel(water(NH3, 300, CO2, 100, H2S, 80, HCL, 20), 313.15, 5e5);
        var end = only(SoluteExchange.exchange(start, MODEL, NOOP).graph()).inventory();
        var out = SheetTags.speciate(thermo, stream(only(start)), new Report());
        assertArrayEquals(end.moles(), out.amounts(), 0);
        for (int t = 0; t < TAGS.tagCount(); t++) assertEquals(end.tags().total(t), out.tags().total(t), 0, TAGS.tags().get(t).id());
        assertEquals(313.15, out.temperature(), 0);

        // With an amine the vessel keeps its volume and energy and the drum its pressure and enthalpy: one end, two ways to it.
        var rested = rest(vessel(water(MDEA, 3000, CO2, 900, H2S, 600, NH3, 200, HCL, 100), 313.15, 5e5)).graph();
        var held = stream(only(rested));
        assertSame(held, SheetTags.speciate(thermo, held, new Report()), "what rests in the vessel rests in the drum");
        var fresh = stream(only(vessel(water(MDEA, 3000, CO2, 900, H2S, 600, NH3, 200, HCL, 100), 313.15, 5e5)));
        var report = new Report();
        var drum = SheetTags.speciate(thermo, fresh, report);
        assertTrue(drum.temperature() > 320 && drum.temperature() < 324, "the gas warms the drum: " + drum.temperature());
        assertEquals(fresh.enthalpy(), drum.enthalpy() + report.enthalpyOut(), 1e-9 * Math.abs(fresh.enthalpy()));
        assertEquals(fresh.mass(), drum.mass() + report.massOut(), 1e-9 * fresh.mass());
    }
    private static FlowStream stream(PassiveNetwork.Reservoir node) {
        var state = node.state();
        return new FlowStream(state.temperature(), state.pressure(), node.inventory().moles(), state.enthalpy(), state.mass(), state, node.inventory().tags());
    }

    /** More ions than the law reads: the vessel keeps them, is counted, and its island rests. */
    @Test void aWaterPastTheLawsIonsRests() {
        double[] n = water(NH3, 5);
        n[WATER] = 10 / MODEL.molecularWeight(WATER);
        var graph = vessel(n, 313.15, 5e5, "ammonium", 1100, "acid_chloride", 1100);
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        assertFalse(SoluteExchange.exchange(graph, MODEL, NOOP).converted());
        assertEquals(1, SolverDiagnostics.aqueousSkips.sum());
        assertTrue(SoluteExchange.pending(graph, MODEL).none());
    }
}
