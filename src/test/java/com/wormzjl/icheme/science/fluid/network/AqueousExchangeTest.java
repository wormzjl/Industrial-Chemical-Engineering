package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.aqueous.AqueousLaw;
import com.wormzjl.icheme.science.aqueous.AqueousState;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * One water chemistry in a vessel (stage A2 of batch 2026-12-25-amine-absorption, UNIFIED_AQUEOUS_A2_DESIGN.md section 8): an amine, ammonia, both
 * acid gases and a strong acid in one water, solved once; the compounds' accounts beside their ions; a sheet's drum beside the world's vessel.
 */
class AqueousExchangeTest {
    private static final Runnable NOOP = () -> {};
    private static final String CO2 = "CarbonDioxide", H2S = "HydrogenSulfide", MDEA = "Methyldiethanolamine", NH3 = "Ammonia", HCL = "HydrogenChloride", SO2 = "SulfurDioxide", METHYL = "MethylMercaptan", ETHYL = "EthylMercaptan";
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", CO2, H2S, NH3, HCL, MDEA, MDEA + CO2, MDEA + H2S, SO2, METHYL, ETHYL));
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

    /** Mol of each element's compound in all its homes: carbon dioxide, hydrogen sulfide, ammonia, hydrogen chloride, the amine, sulfur dioxide, the mercaptans. */
    private static double[] whole(PassiveNetwork graph) {
        return new double[] {held(graph, CO2, MDEA + CO2) + ions(graph, "bicarbonate"), held(graph, H2S, MDEA + H2S) + ions(graph, "bisulfide"),
                held(graph, NH3) + ions(graph, "ammonium"), held(graph, HCL) + ions(graph, "acid_chloride"), held(graph, MDEA, MDEA + CO2, MDEA + H2S),
                held(graph, SO2) + ions(graph, "bisulfite"), held(graph, METHYL) + ions(graph, "methyl_mercaptide"),
                held(graph, ETHYL) + ions(graph, "ethyl_mercaptide")};
    }

    /** A graph after an interval's start asked its vessels, each node with what its water said, and whether any moved. */
    private record Asked(PassiveNetwork graph, boolean moved) {}
    private static Asked asked(PassiveNetwork graph) { return asked(graph, NOOP); }
    private static Asked asked(PassiveNetwork graph, Runnable checkpoint) {
        var readings = WaterReadings.none(graph);
        var r = SoluteExchange.exchange(graph, MODEL, checkpoint, readings);
        return new Asked(WaterReadings.on(r.graph(), readings, MODEL), r.converted());
    }

    /** Starts until none moves anything: the vessel at rest and how many moved it. */
    private record Rested(PassiveNetwork graph, int moves) {}
    private static Rested rest(PassiveNetwork graph) { return rest(graph, 12); }
    private static Rested rest(PassiveNetwork graph, int most) {
        double[] before = whole(graph);
        double energy = only(graph).inventory().internalEnergy();
        for (int i = 0; i < most; i++) {
            var r = SoluteExchange.exchange(graph, MODEL, NOOP);
            if (!r.converted()) return new Rested(graph, i);
            for (var b : r.boundaries()) { assertEquals(ConservativeTransport.BoundaryTransfer.Kind.AQUEOUS, b.kind()); energy += b.totalEnergyJoule(); }
            graph = r.graph();
            assertArrayEquals(before, whole(graph), 1e-9, "each compound over its homes");
            assertEquals(energy, only(graph).inventory().internalEnergy(), 1e-6, "the inventory takes what the transfers carry");
            for (double v : only(graph).inventory().moles()) assertTrue(v >= 0);
        }
        throw new AssertionError("the vessel does not rest");
    }

    /** The law at the vessel's own temperature on what its water holds: each molecule stands at the cubic's fugacity. */
    private static AqueousState law(PassiveNetwork graph) { return law(graph, 0); }
    private static AqueousState law(PassiveNetwork graph, double caustic) {
        var plan = TAGS.aqueous(); var node = only(graph); var state = node.state();
        double w = SoluteExchange.freeWater(MODEL, state);
        double[] total = new double[plan.size()], capacity = new double[plan.size()], all = whole(graph);
        for (int m = 0; m < plan.size(); m++) {
            int c = plan.compound(m); String id = MODEL.components().get(c);
            total[m] = all[List.of(CO2, H2S, NH3, HCL, MDEA, SO2, METHYL, ETHYL).indexOf(id)] / w;
            capacity[m] = plan.binder(m) ? AqueousLaw.IN_WATER : plan.capacity(m, SoluteExchange.fugacityPerMole(MODEL, state, c), w, state.temperature());
        }
        var out = new AqueousState();
        AqueousLaw.solve(plan, state.temperature(), total, capacity, 0, caustic / w, out);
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
        for (var b : r.tagBoundaries()) if (b.nodeId() == 1 && b.kind().conversion()) kg += b.direction() * b.kg().total(tag(id));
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
            var solutes = r.boundaries().stream().filter(b -> b.kind().conversion()).toList();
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

    /** So does every other weak gas and base alone (S40), and an amine: at most 0.4 % of one ionises. */
    @Test void aWeakOneAloneStaysACompound() {
        for (String id : List.of(H2S, NH3, MDEA, METHYL, ETHYL)) {
            var graph = vessel(water(id, 50), 313.15, 5e5);
            SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
            assertSame(graph, SoluteExchange.exchange(graph, MODEL, NOOP).graph(), id);
            assertTrue(SoluteExchange.pending(graph, MODEL).none(), id);
            assertEquals(0, SolverDiagnostics.speciations.sum(), id);
        }
    }

    /**
     * Sulfur dioxide alone ionises by a quarter and more, so its water is solved (package W): what the gas loses its tag gains, a kilogram of sulfur per
     * 0.032065 of it, mass and energy are kept ({@link #rest}), and a water that was never closed says it is due.
     */
    @Test void sulfurDioxideAloneIsSolved() {
        for (double moles : new double[] {5, 100, 1500}) {
            var start = vessel(water(SO2, moles), 298.15, 5e5);
            assertFalse(SoluteExchange.pending(start, MODEL).none(), "all molecule is no balance");
            var rested = rest(start);
            var graph = rested.graph();
            var law = law(graph);
            double w = SoluteExchange.freeWater(MODEL, only(graph).state()), ions = ions(graph, "bisulfite"), lost = moles - held(graph, SO2);
            System.out.printf(Locale.ROOT, "SO2 %.0f mol over 1000 kg of water: %d starts, ions %.4f mol, pH %.3f%n", moles, rested.moves(), ions, law.pH);
            assertEquals(lost, only(graph).inventory().tags().total(tag("bisulfite")) / .032065, 1e-9 * moles);
            assertEquals(law.tagged(TAGS.aqueous().masterOf(SO2)) * w, ions, 1e-3 * moles);
            // A tenth at 1.5 mol/kg, four fifths at 0.005.
            assertTrue(ions > .09 * moles, "ions " + ions);
            assertTrue(SoluteExchange.pending(graph, MODEL).none());
            assertSame(graph, SoluteExchange.exchange(graph, MODEL, NOOP).graph());
        }
    }

    /** Caustic takes a mercaptan out of the gas (package W): what the compound loses its tag gains, and mass and energy are kept ({@link #rest}). */
    @Test void causticTakesTheMercaptans() {
        var rested = rest(vessel(water(METHYL, 10, ETHYL, 10), 298.15, 5e5, "caustic", 60));
        var graph = rested.graph();
        var law = law(graph, 60);
        double w = SoluteExchange.freeWater(MODEL, only(graph).state());
        System.out.printf(Locale.ROOT, "Mercaptans 10 + 10 mol over 1000 kg of water with 60 of caustic: %d starts, ions %.3f + %.3f mol, pH %.2f%n", rested.moves(), ions(graph, "methyl_mercaptide"), ions(graph, "ethyl_mercaptide"), law.pH);
        for (String[] pair : new String[][] {{METHYL, "methyl_mercaptide"}, {ETHYL, "ethyl_mercaptide"}}) {
            assertEquals(10 - held(graph, pair[0]), only(graph).inventory().tags().total(tag(pair[1])) / .032065, 1e-9, pair[0]);
            assertEquals(law.tagged(TAGS.aqueous().masterOf(pair[0])) * w, ions(graph, pair[1]), 1e-2, pair[0]);
            assertTrue(ions(graph, pair[1]) > 5, pair[0] + " " + ions(graph, pair[1]));
        }
        assertTrue(ions(graph, "methyl_mercaptide") > ions(graph, "ethyl_mercaptide"), "the stronger and more soluble acid");
        assertTrue(SoluteExchange.pending(graph, MODEL).none());
    }

    /** A sheet's drum takes the world's answer: what the vessel rests as moves no more in the drum, and one temperature and pressure give one split. */
    @Test void aSheetsDrumHoldsWhatTheVesselDoes() {
        var thermo = new FlowThermo(MODEL, CATALOG, "icheme:refinery", NOOP);
        var start = vessel(water(NH3, 300, CO2, 100, H2S, 80, HCL, 20), 313.15, 5e5);
        var end = only(rest(start).graph());
        var out = SheetTags.speciate(thermo, "drum", stream(only(start)), new Report());
        assertEquals(313.15, out.temperature(), 0);
        // The vessel's own pressure and temperature moved a little with its gas.
        var beside = stream(only(start));
        beside = new FlowStream(end.state().temperature(), end.state().pressure(), beside.amounts(), 0, 0, MODEL.flashTP(end.state().temperature(), end.state().pressure(), beside.amounts(), NOOP), beside.tags());
        out = SheetTags.speciate(thermo, "drum", beside, new Report());
        assertArrayEquals(end.inventory().moles(), out.amounts(), 1e-5);
        for (int t = 0; t < TAGS.tagCount(); t++) assertEquals(end.inventory().tags().total(t), out.tags().total(t), 1e-6, TAGS.tags().get(t).id());

        // With an amine the vessel keeps its volume and energy and the drum its pressure and enthalpy: one end, two ways to it.
        var rested = rest(vessel(water(MDEA, 3000, CO2, 900, H2S, 600, NH3, 200, HCL, 100), 313.15, 5e5)).graph();
        var held = stream(only(rested));
        assertSame(held, SheetTags.speciate(thermo, "drum", held, new Report()), "what rests in the vessel rests in the drum");
        var fresh = stream(only(vessel(water(MDEA, 3000, CO2, 900, H2S, 600, NH3, 200, HCL, 100), 313.15, 5e5)));
        var report = new Report();
        var drum = SheetTags.speciate(thermo, "drum", fresh, report);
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
        var end = asked(graph);
        assertFalse(end.moved());
        assertEquals(1, SolverDiagnostics.aqueousSkips.sum());
        assertTrue(SoluteExchange.pending(end.graph(), MODEL).none());
    }

    private static TagTransport.Applied replay(PassiveNetwork start, PassiveIntervalSolver.Result r, double times) {
        var boundaries = new ArrayList<ConservativeTransport.BoundaryTransfer>();
        for (var b : r.boundaries()) {
            var moles = b.moles();
            for (int c = 0; c < moles.length; c++) moles[c] *= times;
            boundaries.add(new ConservativeTransport.BoundaryTransfer(b.nodeId(), moles, times * b.totalEnergyJoule(), b.solids(), b.solidDirection(), b.kind()));
        }
        return TagTransport.run(TAGS, start, new PassiveIntervalSolver.Result(r.graph(), r.advancedSeconds(), r.averageMassFlows(), r.acceptedSubsteps(), r.rejectedSubsteps(), r.pumpWorkJoule(), boundaries,
                r.rejectionReasons(), r.endpointModes(), r.endpointHeads(), r.endpointFlows(), r.pipeTransfers(), r.observations(), r.towers()), TagPlan.EMPTY);
    }

    /**
     * A certificate's replay runs its interval's transfers on another start stock. An account that settles there and did not in the interval keeps
     * what it holds, and the ions of the whole window go to their tags; an account the interval settled gives as much for each interval of the
     * window, whatever it holds.
     */
    @Test void aReplaysTransfersKeepTheirTags() {
        var r = interval(vessel(water(NH3, 100, CO2, 50), 313.15, 5e5));
        assertEquals(List.of(ConservativeTransport.BoundaryTransfer.Kind.AQUEOUS), r.boundaries().stream().map(ConservativeTransport.BoundaryTransfer::kind).toList());
        double ions = -r.boundaries().getFirst().moles()[at(CO2)];
        for (double times : new double[] {.4, 1, 7}) {
            var end = replay(vessel(water(NH3, 100, CO2, 50), 313.15, 5e5, "carbon_dioxide_account", 20), r, times).result().graph();
            assertEquals(20, ions(end, "carbon_dioxide_account"), 1e-12, "the account waits");
            assertEquals(times * ions, ions(end, "bicarbonate"), 1e-10, "the ions of the window");
        }
        var both = interval(vessel(water(NH3, 100, CO2, 50), 313.15, 5e5, "carbon_dioxide_account", 20));
        assertEquals(2, both.boundaries().size());
        double bicarbonate = -both.boundaries().getLast().moles()[at(CO2)];
        for (double held : new double[] {0, 20, 35}) for (double times : new double[] {.4, 1, 7}) {
            var end = replay(vessel(water(NH3, 100, CO2, 50), 313.15, 5e5, "carbon_dioxide_account", held), both, times).result().graph();
            assertEquals(held - times * 20, ions(end, "carbon_dioxide_account"), 1e-10, held + " mol, " + times + " intervals");
            assertEquals(times * bicarbonate, ions(end, "bicarbonate"), 1e-10);
        }
    }

    /**
     * A sheet's drum has no next start: it leaves at rest, as the vessel is after its starts. The vessel's end gives the drum its pressure and enthalpy;
     * the vessel's last start moves up to 1e-6 of a home, and a rich amine near its bubble point leaves nine tenths of a move to the next.
     */
    @Test void aDrumLeavesAtRestAsTheVesselDoes() {
        var thermo = new FlowThermo(MODEL, CATALOG, "icheme:refinery", NOOP);
        for (double nitrogen : new double[] {1, 50}) for (double[] at : new double[][] {{313.15, 5e5}, {343.15, 1.2e5}, {363.15, 1.2e5}}) {
            double[] n = water(MDEA, 3000, CO2, 900, H2S, 600);
            n[at("Nitrogen")] = nitrogen;
            if (at[0] > 320) {
                // The rich amine of 5 bar, flashed.
                n = SheetTags.speciate(thermo, "drum", stream(only(vessel(n, 313.15, 5e5))), new Report()).amounts();
            }
            var end = only(rest(vessel(n, at[0], at[1]), 80).graph());
            var fed = thermo.atEnthalpy(end.state().pressure(), end.state().enthalpy(), n, at[0], end.state().solids(), end.inventory().tags());
            var report = new Report();
            var drum = SheetTags.speciate(thermo, "drum", fed, report);
            assertEquals(List.of(), report.notes(), "at rest");
            assertSame(drum, SheetTags.speciate(thermo, "drum", drum, new Report()), "and asked again it moves nothing");
            assertEquals(end.state().temperature(), drum.temperature(), 2e-3);
            for (String gas : List.of(CO2, H2S)) for (String home : List.of(gas, MDEA + gas))
                assertEquals(end.inventory().moles()[at(home)], drum.amounts()[at(home)], .05, home + " at " + at[0] + " K with " + nitrogen + " mol of nitrogen");
        }
    }

    /** A flash without an answer leaves the drum its split, and the sheet's log says so. */
    @Test void aDrumWithoutAnAnswerKeepsItsSplit() {
        var stop = new boolean[1];
        var thermo = new FlowThermo(MODEL, CATALOG, "icheme:refinery", () -> { if (stop[0]) throw new IllegalArgumentException("no answer"); });
        for (double[] n : List.of(water(MDEA, 3000, CO2, 900), water(NH3, 300, CO2, 100))) {
            var held = stream(only(vessel(n, 313.15, 5e5)));
            var report = new Report();
            stop[0] = true;
            assertSame(held, SheetTags.speciate(thermo, "D-1", held, report));
            stop[0] = false;
            assertEquals(List.of(Note.warning("D-1", "aqueous.no_answer")), report.notes());
            assertEquals(0, report.massOut(), 0);
        }
    }

    /** The compounds and the ion tags of every master the list holds; each anion comes with as much ammonium or caustic, as a stream's salts do. */
    private static final List<String> MASTERS = List.of(CO2, H2S, NH3, HCL, MDEA, MDEA + CO2, MDEA + H2S, SO2, METHYL, ETHYL),
            ANIONS = List.of("bicarbonate", "bisulfide", "acid_chloride", "bisulfite", "methyl_mercaptide", "ethyl_mercaptide");

    /** A random vessel of any of them, traces beside much and much beside little water; null where its first flash is one the model does not carry. */
    private static PassiveNetwork random(SplittableRandom random, String[] stock) {
        double[] n = water();
        n[WATER] *= Math.pow(10, -4 * random.nextDouble());
        for (String id : MASTERS) if (random.nextInt(3) == 0) n[at(id)] = Math.pow(10, 15 * random.nextDouble() - 12);
        var tags = new ArrayList<Object>();
        double[] cation = new double[2];
        for (String id : ANIONS) if (random.nextInt(4) == 0) {
            double salt = Math.pow(10, 14 * random.nextDouble() - 12);
            tags.add(id); tags.add(salt); cation[random.nextInt(2)] += salt;
        }
        tags.addAll(List.of("ammonium", cation[0], "caustic", cation[1]));
        double kelvin = 290 + 100 * random.nextDouble(), pascal = 1e5 * Math.pow(30, random.nextDouble());
        stock[0] = Arrays.toString(n) + " " + tags + " " + kelvin + " K " + pascal + " Pa";
        try { return vessel(n, kelvin, pascal, tags.toArray()); }
        catch (FluidThermodynamics.UnsupportedPhases crystal) { return null; }
    }

    /**
     * Any water comes to rest and is then not due: every master the list holds in random amounts, for six seeds, so that no one seed's luck decides. No flash or
     * closure without an answer holds a vessel, with an amine or without. The slowest are traces that a full amine gives up a sixteenth at a start. Below water's
     * freezing point, where none of the data reaches, a strong acid's amine water can go on between one liquid and two: such a vessel is counted, not judged.
     */
    @Test void anyWaterRestsAndIsNotDue() {
        var moving = new ArrayList<String>();
        for (long seed = 20261227; seed < 20261233; seed++) moving.addAll(moving(seed));
        assertEquals(List.of(), moving);
    }

    /** The stocks of {@code seed} that still move after 150 starts, above water's freezing point. */
    private static List<String> moving(long seed) {
        int asked = 0, skipped = 0, cold = 0, most = 0;
        var moving = new ArrayList<String>();
        var random = new SplittableRandom(seed);
        SolverDiagnostics.ENABLED = true;
        for (int i = 0; i < 600; i++) {
            var stock = new String[1];
            var graph = random(random, stock);
            if (graph == null) continue;
            asked++;
            int start = 0;
            for (; start < 150; start++) {
                SolverDiagnostics.reset();
                var end = asked(graph);
                graph = end.graph();
                if (end.moved() && start > 40 && only(graph).state().temperature() < 273.15) break;
                if (end.moved()) continue;
                most = Math.max(most, start);
                if (SolverDiagnostics.aqueousSkips.sum() > 0) skipped++;
                assertTrue(SoluteExchange.pending(graph, MODEL).none(), "seed " + seed + ", stock " + i + " " + stock[0]);
                break;
            }
            if (start == 150) moving.add("seed " + seed + ", stock " + i + " " + stock[0]);
            else if (start > 40 && only(graph).state().temperature() < 273.15) cold++;
        }
        System.out.printf("A2 pending, seed %d: %d stocks, %d at rest without an answer, %d still moving, %d of them under 0 C; the slowest rested after %d starts%n",
                seed, asked, skipped, moving.size() + cold, cold, most);
        assertTrue(asked > 550, "stocks " + asked);
        assertTrue(cold <= 1, "cold " + cold);
        return moving;
    }

    /** What an exchange must keep, whatever is in the water: each compound over its homes, the ions that do not react, and the energy but for what the transfers carry. */
    @Test void anExchangeKeepsEveryMoleAndJoule() {
        var random = new SplittableRandom(20261230);
        int moves = 0;
        for (int i = 0; i < 200; i++) {
            var stock = new String[1];
            var graph = random(random, stock);
            if (graph == null) continue;
            double[] before = whole(graph), most = before.clone();
            double caustic = ions(graph, "caustic"), energy = only(graph).inventory().internalEnergy();
            for (int start = 0; start < 10; start++) {
                var r = SoluteExchange.exchange(graph, MODEL, NOOP);
                if (!r.converted()) break;
                moves++;
                for (var b : r.boundaries()) {
                    energy += b.totalEnergyJoule();
                    // A dry vessel's ammonium chloride falls out as its salt, a transfer of its own.
                    if (b.kind() == ConservativeTransport.BoundaryTransfer.Kind.SOLUTE) { before[2] += b.moles()[at(NH3)]; before[3] += b.moles()[at(HCL)]; }
                }
                graph = r.graph();
                double[] after = whole(graph);
                for (int k = 0; k < before.length; k++) assertEquals(before[k], after[k], 1e-12 * most[k], "compound " + k + " of " + stock[0]);
                assertEquals(caustic, ions(graph, "caustic"), 1e-12 * caustic, "caustic of " + stock[0]);
                assertEquals(energy, only(graph).inventory().internalEnergy(), 1e-12 * Math.abs(energy) + 1e-6, "energy of " + stock[0]);
                for (double v : only(graph).inventory().moles()) assertTrue(v >= 0, stock[0]);
            }
        }
        assertTrue(moves > 200, "moves " + moves);
    }

    /** A move whose flash has no answer is tried at half, with an amine or without; where no part of it closes the vessel keeps its split, and its island goes on. */
    @Test void aMoveThatDoesNotCloseIsHalved() {
        for (double[] n : List.of(water(NH3, 300, H2S, 200), water(MDEA, 1000, H2S, 200))) {
            var start = vessel(n, 313.15, 5e5);
            String home = n[at(MDEA)] > 0 ? "bound" : "bisulfide";
            java.util.function.ToDoubleFunction<PassiveNetwork> ionised = g -> home.equals("bound") ? held(g, MDEA + H2S) : ions(g, "bisulfide");
            double whole = ionised.applyAsDouble(SoluteExchange.exchange(start, MODEL, NOOP).graph());
            SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
            // The flash of the whole move, and only that one, meets a state it has no answer for.
            boolean halved = false;
            for (int fails = 1; fails < 400 && !halved; fails++) {
                int[] left = {fails};
                double some = ionised.applyAsDouble(SoluteExchange.exchange(start, MODEL, () -> { if (--left[0] == 0) throw new IllegalArgumentException("made up"); }).graph());
                assertTrue(some > 0 && some <= whole * 1.2, home + " " + some + " of " + whole);
                halved = Math.abs(some / whole - .5) < .1;
            }
            assertTrue(halved, "a half of the move with " + home);
            assertEquals(0, SolverDiagnostics.aqueousSkips.sum());
            var none = asked(start, () -> { throw new IllegalArgumentException("no answer"); });
            assertFalse(none.moved());
            assertEquals(1, SolverDiagnostics.aqueousSkips.sum(), "one skip for the vessel, not one for each half");
            assertTrue(SoluteExchange.pending(none.graph(), MODEL).none(), "asked, and not due before the next interval");
            assertFalse(SoluteExchange.pending(start, MODEL).none(), "due before it was asked");
        }
    }

    /** Water that its own gas boils off gives every ion back to its molecule: carbonated condensate of 2.7 kg at 376 K and 1.07 bar with a trace of an amine. */
    @Test void aWaterThatDriesOutGivesItsIonsBack() {
        for (double trace : new double[] {0, 1e-6}) {
            double[] n = water(CO2, 115, MDEA, trace);
            n[WATER] = 2.7 / MODEL.molecularWeight(WATER);
            var graph = vessel(n, 376, 1.07e5, "ammonium", 1e-3, "bicarbonate", 1e-3);
            int start = 0;
            for (; start < 40; start++) {
                var end = asked(graph);
                graph = end.graph();
                if (!end.moved()) break;
            }
            assertTrue(start < 40, "it rests");
            assertTrue(SoluteExchange.pending(graph, MODEL).none());
            if (SoluteExchange.freeWater(MODEL, only(graph).state()) == 0) assertEquals(0, ions(graph, "bicarbonate") + ions(graph, "ammonium"), 0, "no ion without a water");
        }
    }

    /** The law's own flag is the vessel's one range notice, whatever its water holds. */
    @Test void aWaterOutsideItsDataSaysSo() {
        record Case(String what, double[] moles, double kelvin, double pascal, boolean outside) {}
        for (var c : List.of(new Case("sulfur dioxide at 25 C", water(SO2, 500), 298.15, 3e5, false), new Case("sulfur dioxide at 90 C", water(SO2, 500), 363.15, 5e5, true),
                new Case("sour water at 60 C", water(NH3, 500, H2S, 300), 333.15, 5e5, false), new Case("sour water at 160 C", water(NH3, 500, H2S, 300), 433.15, 15e5, true),
                new Case("2 mol/kg of hydrochloric acid", water(HCL, 2000), 298.15, 2e5, false), new Case("6 mol/kg of hydrochloric acid", water(HCL, 6000), 298.15, 2e5, true)))
            assertEquals(c.outside(), only(asked(vessel(c.moles(), c.kelvin(), c.pascal())).graph()).water().outside(), c.what());
    }

    /** Hydrogen chloride all molecule over free water is off its balance; all ions, it stands on it. */
    @Test void aStrongAcidIsDueWhileItIsMolecule() {
        assertFalse(SoluteExchange.pending(vessel(water(HCL, 100), 313.15, 5e5), MODEL).none());
        var salt = asked(vessel(water(NH3, 200), 313.15, 5e5, "ammonium", 100, "acid_chloride", 100)).graph();
        assertTrue(SoluteExchange.pending(salt, MODEL).none());
    }

    /** Whether a state holds one liquid in two slots. */
    private static boolean doubled(FluidThermodynamics.State state) {
        var first = state.phase(FluidThermodynamics.State.LIQUID); var second = state.phase(FluidThermodynamics.State.AQUEOUS);
        if (first == null || second == null) return false;
        double[] l = state.liquidAmounts(), a = state.aqueousAmounts(), both = l.clone();
        for (int i = 0; i < both.length; i++) both[i] += a[i];
        return FluidTpEquilibrium.onePhase(l, Arrays.stream(l).sum(), first.molarVolume(), a, Arrays.stream(a).sum(), second.molarVolume(), both, Arrays.stream(both).sum());
    }

    /**
     * Two liquids of one composition are one phase, whatever the flash's last step was: the chemistry reads one liquid's water, and an arbitrary share
     * between two equal slots gave it 10 or 89 kg of the same 100 kg, start after start (A1 of WATER_CHEMISTRY_REVIEW.md).
     */
    @Test void oneLiquidStandsInOneSlot() {
        // Kelvin, pascal, then mol of the amine, hydrogen sulfide, carbon dioxide and nitrogen beside 100 kg of water: 76 (the review's), 61, 65 and 76 wt%.
        for (double[] v : new double[][] {{304, 2.75e5, 2653, 519, 367, 383}, {313.571, 676010, 1320.75, 197.324, 480.315, 69.117},
                {317.2308, 1054728.4, 1540.5652, 137.6416, 506.2408, 39.0609}, {347.9394, 413152.5, 2597.7682, 993.8795, 134.2889, 408.4656}}) {
            double[] n = water(MDEA, v[2], H2S, v[3], CO2, v[4]);
            n[WATER] *= .1; n[at("Nitrogen")] = v[5];
            var graph = vessel(n, v[0], v[1]);
            double free = Double.NaN;
            for (int start = 1; start <= 20; start++) {
                graph = SoluteExchange.exchange(graph, MODEL, NOOP).graph();
                var state = only(graph).state();
                assertFalse(doubled(state), "start " + start + " at " + v[0] + " K");
                double kilograms = SoluteExchange.freeWater(MODEL, state);
                if (start == 6) free = kilograms;
                if (start > 6) assertEquals(free, kilograms, 1e-9 * free, "the free water of start " + start + " at " + v[0] + " K");
            }
        }
    }

    /** The same over random strong solutions, 60 to 95 wt%, with the three gases. */
    @Test void noStrongSolutionHoldsOneLiquidTwice() {
        var random = new SplittableRandom(20261229);
        for (int i = 0; i < 1000; i++) {
            double share = .6 + .35 * random.nextDouble();
            double amine = 100 * share / (1 - share) / MODEL.molecularWeight(at(MDEA));
            double[] n = water(MDEA, amine, H2S, .4 * amine * random.nextDouble(), CO2, .4 * amine * random.nextDouble());
            n[WATER] *= .1; n[at("Nitrogen")] = .3 * amine * random.nextDouble();
            var graph = vessel(n, 300 + 60 * random.nextDouble(), 1e5 * Math.pow(20, random.nextDouble()));
            for (int start = 0; start < 12; start++) {
                var r = SoluteExchange.exchange(graph, MODEL, NOOP);
                assertFalse(doubled(only(r.graph()).state()), "vessel " + i + " " + Arrays.toString(n));
                if (!r.converted()) break;
                graph = r.graph();
            }
        }
    }

    /** One count of ions, of one sign: 60 mol/kg of ammonium bisulfide is solved, 110 is not, and neither stays due. */
    @Test void aBrineIsReadToOneHundredMolesOfOneSign() {
        for (double strength : new double[] {60, 110}) {
            double[] n = water(NH3, 2);
            n[WATER] = 10 / MODEL.molecularWeight(WATER);
            var graph = vessel(n, 313.15, 5e5, "ammonium", 10 * strength, "acid_chloride", 10 * strength);
            SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
            var end = asked(graph);
            assertEquals(strength > 100 ? 1 : 0, SolverDiagnostics.aqueousSkips.sum(), strength + " mol/kg");
            assertTrue(SoluteExchange.pending(end.graph(), MODEL).none(), strength + " mol/kg");
        }
    }

    /** On a list that lacks an amine's compound with a gas it holds the amine takes no part, and the rest of the water is solved. */
    @Test void anAmineWithoutItsCompoundTakesNoPart() {
        var model = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", CO2, H2S, NH3, MDEA, MDEA + CO2));
        var names = model.components();
        double[] n = new double[names.size()];
        n[n.length - 1] = 1000 / model.molecularWeight(n.length - 1);
        n[names.indexOf("Nitrogen")] = 50; n[names.indexOf(CO2)] = 60; n[names.indexOf(H2S)] = 40; n[names.indexOf(NH3)] = 200; n[names.indexOf(MDEA)] = 500; n[names.indexOf(MDEA + CO2)] = 30;
        var state = model.flashTP(313.15, 5e5, n, NOOP);
        var graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, new PassiveNetwork.Reservoir(1, 0, state).inventory().withRigid(true))), List.of());
        var r = SoluteExchange.exchange(graph, model, NOOP);
        assertTrue(r.converted());
        var held = only(r.graph()).inventory();
        assertEquals(500, held.moles()[names.indexOf(MDEA)], 0);
        assertEquals(30, held.moles()[names.indexOf(MDEA + CO2)], 0);
        double bisulfide = held.tags().total(tag("bisulfide")) / molar("bisulfide");
        assertTrue(bisulfide > 20, "the ammonia takes the sulfide: " + bisulfide);
        assertEquals(40, held.moles()[names.indexOf(H2S)] + bisulfide, 1e-12);
        assertTrue(SoluteExchange.pending(r.graph(), model).none());
    }

    /** A debt of ions larger than the molecule takes the gas the amine has bound, each mole booked once: in the vessel, its transfers and its tags. */
    @Test void aDebtTakesTheBoundGas() {
        for (double debt : new double[] {-20, -35, -200}) {
            var start = vessel(water(MDEA, 3000, MDEA + H2S, 30, H2S, 10), 313.15, 5e5, "bisulfide", debt);
            var r = interval(start);
            double left = Math.min(0, 40 + debt), sulfide = held(r.graph(), H2S, MDEA + H2S) + ions(r.graph(), "bisulfide");
            assertEquals(40 + debt, sulfide, 1e-9, "sulfur at a debt of " + debt);
            assertEquals(3030, held(r.graph(), MDEA, MDEA + H2S), 1e-9, "the amine");
            if (left < 0) {
                assertEquals(left, ions(r.graph(), "bisulfide"), 1e-9, "what nothing paid stays owed");
                assertEquals(0, held(r.graph(), H2S, MDEA + H2S), 0);
            }
            assertEquals((ions(r.graph(), "bisulfide") - debt) * molar("bisulfide"), booked(r, "bisulfide"), 1e-9);
        }
    }

    /** A vessel nothing is asked of costs the thread no memory. */
    @Test void aWaterThatAsksNothingAllocatesNothing() {
        var graph = vessel(water(CO2, 50), 313.15, 5e5);
        var node = only(graph);
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().threadId(), before = 0;
        for (int i = 0; i < 3000; i++) {
            if (i == 2000) before = threads.getThreadAllocatedBytes(id);
            assertNull(AqueousExchange.answer(MODEL, TAGS, node.inventory().molesView(), node.inventory().tags(), node.state(), null, null, null));
            assertFalse(AqueousExchange.pending(node, MODEL, TAGS));
        }
        assertTrue(threads.getThreadAllocatedBytes(id) - before < 1000 * 16, "bytes: " + (threads.getThreadAllocatedBytes(id) - before));
    }
}
