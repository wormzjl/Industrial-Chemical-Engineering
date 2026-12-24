package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Cracking;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The hot coil in the engine (batch 2026-11-16-solute-reaction-system, T3 stage 2): the visbreaker's fired coil, the medium
 * crude's residue from a supply at 673.15 K, set to 733.15 K, about 120 s in the coil, into a large closed vessel under
 * nitrogen. Each interval's job runs {@link CrackingCoil#apply} on the committed interval before the solve, as the retained
 * solver does, after the dispatch's reaction heat reset ({@link ShaftPlan#apply}); the plan is the passage's, hot.
 */
class HotCoilTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final List<Reaction> RECORDS = CATALOG.reactions();
    private static final Cracking.Table TABLE = CATALOG.crackingTable("icheme:refinery").orElseThrow();
    private static final List<String> RESIDUE = List.of("crude_pc10", "crude_pc11", "crude_pc12");
    private static final double[] SHARES = {0.0892052942723466, 0.060017683174603605, 0.05300905201189427};
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(products());
    private static final long SUPPLY = 1, VESSEL = 2, COIL = 10;
    private static final double SET = 733.15, INLET = 673.15, TAU = 120;
    /** The narrow run that sets the flow, and the wide one that holds the stream for the residence time. */
    private static final PipeResistance.Geometry NARROW = new PipeResistance.Geometry(10, .02, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }

    private static List<String> products() {
        var out = new ArrayList<String>(List.of("Nitrogen", "HydrogenSulfide"));
        out.addAll(RESIDUE);
        int r = TABLE.reactantOf("crude_pc12");
        for (int j = 0; j < TABLE.species().size(); j++) if (TABLE.yield(r, j) > 0 && !out.contains(TABLE.species().get(j).id())) out.add(TABLE.species().get(j).id());
        return out;
    }
    private static int index(String id) { return MODEL.components().indexOf(id); }
    /** {@code volume} m3 at {@code t} and {@code p}: {@code liquid} of it the residue (950 kg/m3 at the reference), the rest nitrogen. */
    private static FluidThermodynamics.State residue(double t, double p, double liquid, double volume) {
        var w = MODEL.molecularWeights(); var n = new double[w.length]; double sum = SHARES[0] + SHARES[1] + SHARES[2];
        for (int k = 0; k < 3; k++) n[index(RESIDUE.get(k))] = liquid * 950 * SHARES[k] / sum / w[index(RESIDUE.get(k))];
        n[index("Nitrogen")] = p * (1 - liquid) / (FluidThermodynamics.R * t);
        var once = MODEL.flashTP(t, p, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] *= volume / once.volume();
        return MODEL.flashTP(t, p, n, NOOP);
    }
    /** A node of {@code state} at its default contents, its sulfur none (so the products are the yield rows' alone). */
    private static PassiveNetwork.Reservoir node(long id, FluidThermodynamics.State state, NodeKind kind) {
        var plain = new PassiveNetwork.Reservoir(id, 0, state, kind);
        var axis = MODEL.tagModel();
        var kg = axis.defaults(plain.inventory().moles()).kg();
        int sulfur = axis.indexOf("sulfur");
        if (sulfur >= 0) Arrays.fill(kg[sulfur], 0);
        return new PassiveNetwork.Reservoir(id, 0, state, kind, plain.inventory().withTags(TagSet.of(kg, MODEL.molecularWeights().length)));
    }
    private static PassiveNetwork graph(double wideLength, PassiveNetwork.Reservoir vessel) { return graph(wideLength, vessel, new FiredCoil(SET, 1e7, 1, 0)); }
    private static PassiveNetwork graph(double wideLength, PassiveNetwork.Reservoir vessel, HeatLaw law) {
        var supply = node(SUPPLY, residue(INLET, 15.6e5, 1, 1), NodeKind.GENERATOR);
        var wide = new PipeResistance.Geometry(wideLength, .3, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        var coil = new PassiveNetwork.Pipe(COIL, 0, 1, List.of(NARROW, wide), new FlowControl.Passive()).withHeat(law);
        return new PassiveNetwork(List.of(supply, vessel), List.of(coil));
    }
    /** The probe's length of the wide run for {@link #TAU} at the flow the narrow run sets. */
    private static double sized(PassiveNetwork.Reservoir vessel, HeatLaw law) {
        var probe = solve(graph(2, vessel, law), TagPlan.EMPTY);
        var t0 = transfer(probe);
        double volumeFlow = (Arrays.stream(t0.forward().phaseVolumes()).sum() + Arrays.stream(t0.reverse().phaseVolumes()).sum()) / probe.advancedSeconds();
        return (TAU * volumeFlow - NARROW.length() * Math.PI * .02 * .02 / 4) / (Math.PI * .3 * .3 / 4);
    }

    /**
     * T3 stage 2: an exchanger's side in place of the fired coil, its six cells' wall at 748 K: the plug takes each cell's
     * heat of the side's own march without reaction, so the plug's wall heat is the side's HEAT per kg and its outlet the
     * engine's; the conversion is stated.
     */
    @Test void anExchangerSideCracksOnItsCellsHeat() {
        var vessel0 = node(VESSEL, residue(SET, 15e5, .002, 50), NodeKind.RESERVOIR);
        HeatLaw side = new HeatSide(12, HeatCurve.Films.DEFAULT, new double[]{748, 748, 748, 748, 748, 748}, 0, 0);
        var graph = graph(sized(vessel0, side), vessel0, side);
        var committed = solve(graph, TagPlan.EMPTY);
        for (int interval = 1; interval <= 2; interval++) {
            var applied = CrackingCoil.apply(MODEL, committed, ShaftPlan.apply(committed.graph(), Map.of()), hot(), NOOP);
            var term = applied.terms().get(COIL);
            assertNotNull(term, "the hot side's pass completes");
            var result = solve(applied.snapshot(), applied.plan());
            var t = transfer(result);
            double moved = t.forward().massKg() + t.reverse().massKg();
            double heat = booked(result, BoundaryTransfer.Kind.HEAT), reaction = booked(result, BoundaryTransfer.Kind.REACTION);
            var supply = result.graph().reservoirs().get(0).state();
            double hIn = supply.enthalpy() / supply.mass();
            var curve = HeatCurve.sample(MODEL, com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(supply), supply.pressure(), 650, 760, HeatCurve.Films.DEFAULT,
                    NetworkReduction.particles(MODEL, result.graph().reservoirs().get(0)), NOOP);
            double outlet = curve.temperatureAt(hIn + (heat + reaction) / moved), dry = curve.temperatureAt(hIn + heat / moved);
            System.out.printf(Locale.ROOT, "T3_SIDE interval %d: %.4f kg/s; wall heat %.4f kJ/kg (plug %.4f), reaction %.4f kJ/kg, outlet %.3f K (plug %.3f K, %+.3f K; %.3f K without reaction), largest X %.4f %%, paid %.4f %% of the stream%n",
                    interval, moved / result.advancedSeconds(), heat / moved / 1000, term.wall() / 1000, term.joulePerKg() / 1000, outlet, term.outlet(), term.outlet() - outlet, dry,
                    100 * term.largest(), 100 * Arrays.stream(term.kgPerKg()).sum());
            assertEquals(term.joulePerKg() * moved, reaction, 1e-12 * Math.abs(reaction), "q times the mass moved");
            assertEquals(term.wall(), heat / moved, .01 * term.wall(), "the plug's wall heat is the side's HEAT");
            assertTrue(Math.abs(term.outlet() - outlet) < 2, "the plug's outlet against the engine's own enthalpy: within 2 K");
            assertTrue(term.largest() > .01, "hot");
            committed = result;
        }
    }
    private static PassiveIntervalSolver.Result solve(PassiveNetwork graph, TagPlan plan) {
        var settings = PassiveIntervalSolver.Settings.defaults();
        return new PassiveIntervalSolver(MODEL).solve(graph, 5, settings, NOOP, settings.initialStep(), Map.of(), Map.of(), plan);
    }
    private static PipeTransfer transfer(PassiveIntervalSolver.Result r) {
        for (var t : r.pipeTransfers()) if (t.pipeId() == COIL) return t;
        throw new AssertionError("no transfer on the coil");
    }
    private static double booked(PassiveIntervalSolver.Result r, BoundaryTransfer.Kind kind) {
        double sum = 0;
        for (var b : r.boundaries()) if (b.kind() == kind && b.nodeId() == COIL) sum += b.totalEnergyJoule();
        return sum;
    }
    /** The passage's plan, hot: a warm term per cut (the job replaces it with the plug's paid cracking). */
    private static TagPlan hot() {
        int record = -1;
        for (int r = 0; r < RECORDS.size(); r++) if (RECORDS.get(r).law() instanceof Reaction.Cracking) record = r;
        var warm = new ArrayList<TagPlan.Crack>();
        for (String id : RESIDUE) warm.add(new TagPlan.Crack(record, index(id), .01));
        return TagPlan.of(RECORDS, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(COIL, warm), Set.of(COIL), Map.of());
    }

    /**
     * A pipe still over the committed interval gets no pass (batch 2026-11-23-cracking-still-pipe: a remnant of 1.9e-19 kg/s
     * through a hot side gave a residence time of 1.6e22 s and a march of 20 000 steps a slice). The coil's own interval
     * with its transfer at 1e-19 of what it moved is within the Newton's tolerance of 1 kg/s: no plug runs, the passage
     * keeps its warm terms and the coil's reaction heat is 0. The interval as solved still takes its pass.
     */
    @Test void aStillCoilGetsNoPass() {
        var vessel0 = node(VESSEL, residue(SET, 15e5, .002, 50), NodeKind.RESERVOIR);
        var moving = solve(graph(sized(vessel0, new FiredCoil(SET, 1e7, 1, 0)), vessel0), TagPlan.EMPTY);
        var t = transfer(moving);
        var remnant = new PipeTransfer(COIL, scaled(t.forward(), 1e-19), scaled(t.reverse(), 1e-19));
        var still = new PassiveIntervalSolver.Result(moving.graph(), moving.advancedSeconds(), moving.averageMassFlows(), moving.acceptedSubsteps(), moving.rejectedSubsteps(),
                moving.pumpWorkJoule(), moving.boundaries(), moving.rejectionReasons(), moving.endpointModes(), moving.endpointHeads(), moving.endpointFlows(), List.of(remnant),
                moving.observations(), moving.towers(), moving.tagBoundaries());
        double flow = (remnant.forward().massKg() + remnant.reverse().massKg()) / still.advancedSeconds();
        assertTrue(flow > 0 && flow <= PassiveStepSolver.NEWTON_TOLERANCE, "the remnant moves, within the rest rule: " + flow + " kg/s");
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        var applied = CrackingCoil.apply(MODEL, still, ShaftPlan.apply(still.graph(), Map.of()), hot(), NOOP);
        assertTrue(applied.terms().isEmpty(), "a still coil has no term");
        assertEquals(0, SolverDiagnostics.crackingPlugs.sum(), "no plug runs on a still coil");
        assertEquals(hot().passages(COIL), applied.plan().passages(COIL), "the passage stays warm");
        assertEquals(0, ((FiredCoil) applied.snapshot().pipes().getFirst().heat()).reaction(), 0, "the coil's demand holds no reaction heat");
        var passed = CrackingCoil.apply(MODEL, moving, ShaftPlan.apply(moving.graph(), Map.of()), hot(), NOOP);
        assertNotNull(passed.terms().get(COIL), "the interval as solved takes its pass");
        assertTrue(SolverDiagnostics.crackingPlugs.sum() > 0, "its plug ran");
    }
    private static PipeTransfer.Stream scaled(PipeTransfer.Stream s, double factor) {
        var moles = s.phaseMoles(); var volumes = s.phaseVolumes();
        for (var row : moles) for (int c = 0; c < row.length; c++) row[c] *= factor;
        for (int p = 0; p < volumes.length; p++) volumes[p] *= factor;
        return new PipeTransfer.Stream(s.massKg() * factor, moles, volumes, s.solids().scale(factor));
    }

    /**
     * Fault 54 of batch 2026-12-23-test-world-hydroprocessing: the reaction heat of a coil in a hydrogen loop is of either sign. A trace of
     * ethylene in hydrogen at 145 bar takes hydrogen up and gives heat, 137 kJ a mole: at 460 °C the coil fires that much less for the
     * same outlet, and one set just above its inlet, or put out, fires nothing. The coil refused any heat above 0 and held its network.
     */
    @Test void aTraceOfEthyleneInHydrogenGivesTheCoilHeat() {
        var model = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Hydrogen", "Ethylene"));
        double[] feed = new double[model.componentCount()];
        feed[model.components().indexOf("Hydrogen")] = 1000; feed[model.components().indexOf("Ethylene")] = 1;
        var plan = TagPlan.of(RECORDS, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Set.of(COIL), Map.of());
        var settings = PassiveIntervalSolver.Settings.defaults();
        // The inlet and the set point, K: heated, set 0.2 K above the inlet, put out.
        for (double[] at : new double[][]{{700, SET}, {SET, SET + .2}, {SET, 373.15}}) {
            String name = at[0] + " K to " + at[1] + " K";
            var supply = new PassiveNetwork.Reservoir(SUPPLY, 0, model.flashTP(at[0], 145e5, feed, NOOP), NodeKind.GENERATOR);
            var sink = new PassiveNetwork.Reservoir(VESSEL, 0, model.flashTP(at[0], 144e5, feed, NOOP), NodeKind.VOID);
            var coil = new PassiveNetwork.Pipe(COIL, 0, 1, List.of(new PipeResistance.Geometry(200, .15, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0)), new FlowControl.Passive()).withHeat(new FiredCoil(at[1], 2e7, 1, 0));
            var graph = new PassiveNetwork(List.of(supply, sink), List.of(coil));
            var committed = new PassiveIntervalSolver(model).solve(graph, 5, settings, NOOP, settings.initialStep(), Map.of(), Map.of(), TagPlan.EMPTY);
            var applied = CrackingCoil.apply(model, committed, ShaftPlan.apply(committed.graph(), Map.of()), plan, NOOP);
            var term = applied.terms().get(COIL);
            assertNotNull(term, name);
            var result = new PassiveIntervalSolver(model).solve(applied.snapshot(), 5, settings, NOOP, settings.initialStep(), Map.of(), Map.of(), applied.plan());
            var t = transfer(result);
            double moved = t.forward().massKg() + t.reverse().massKg(), heat = booked(result, BoundaryTransfer.Kind.HEAT) / moved, reaction = booked(result, BoundaryTransfer.Kind.REACTION) / moved;
            double demand = (model.flashTP(at[1], 144e5, feed, NOOP).enthalpy() - supply.state().enthalpy()) / supply.state().mass();
            System.out.printf(Locale.ROOT, "FAULT54 %s: reaction %.6g J/kg (plug %.6g), fired %.6g J/kg (plug %.6g), demand %.6g J/kg, extents %s%n", name, reaction, term.joulePerKg(), heat, term.wall(), demand, Arrays.toString(term.extents()));
            assertTrue(term.joulePerKg() > 0, name + ": the hydrogen taken up gives heat");
            assertEquals(term.joulePerKg(), reaction, 1e-9 * reaction, name + ": the pipe takes it once");
            assertTrue(term.wall() >= 0, name + ": a coil never cools");
            assertEquals(Math.max(0, demand - reaction), heat, 1e-3 * Math.abs(demand), name + ": the coil fires what the reaction leaves of its demand");
            if (at[1] < SET + 1 && at[0] == SET) assertEquals(0, term.wall(), name + ": fires nothing");
        }
    }

    /**
     * T3 stage 2 engine test: the coil holds its outlet at 733.15 K and fires the wall heat that holds it with the reaction
     * heat counted, its pipe takes the reaction heat once (REACTION, q times the mass moved), the vessel receives
     * {@code cracked_paid} (the plug's {@code w_c X_c} per kg of the stream) and turns it into the yield rows' products at the
     * next start without taking its heat again; the energy of the vessel closes over every booking. The same paid mass held as
     * {@code cracked} would take {@code -q} per kg once more. T4: the n-butane, propane and ethane the cuts make crack further in
     * the same march; their steps' moles reach the vessel as accounts, settled at the next start, and their heat is in {@code q}.
     */
    @Test void theVisbreakerCoilHoldsItsOutletAndPaysTheCrackingHeatOnce() {
        // 0.1 m3 of residue under 50 m3 of nitrogen: what arrives stays a small share of its liquid, so the exchange's flag
        // (1e-3 of the liquid's mass) passes at every start and the pressure barely moves.
        var vessel0 = node(VESSEL, residue(SET, 15e5, .002, 50), NodeKind.RESERVOIR);
        // A probe interval, warm, sizes the wide run to 120 s at the flow the narrow run sets.
        var graph = graph(sized(vessel0, new FiredCoil(SET, 1e7, 1, 0)), vessel0);
        var committed = solve(graph, TagPlan.EMPTY);
        graph = committed.graph();
        var axis = MODEL.tagModel(); var cracking = axis.cracking();
        int paid = cracking.paid(), cracked = cracking.cracked();
        var mw = MODEL.molecularWeights();
        var start = graph.reservoirs().get(1);
        double u0 = start.inventory().internalEnergy(), booked = 0, scale = 0;
        var posted = new double[mw.length];
        var light = cracking.light(); var accountKg = new double[axis.tagCount()];
        assertNotNull(light, "T4: the light steps are on the model");
        CrackingCoil.Term last = null; double lastMass = 0;
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        for (int interval = 1; interval <= 4; interval++) {
            var dispatched = ShaftPlan.apply(graph, Map.of());
            var applied = CrackingCoil.apply(MODEL, committed, dispatched, hot(), NOOP);
            var term = applied.terms().get(COIL);
            assertNotNull(term, "the hot coil's pass completes");
            var result = solve(applied.snapshot(), applied.plan());
            var t = transfer(result);
            double moved = t.forward().massKg() + t.reverse().massKg();
            double heat = booked(result, BoundaryTransfer.Kind.HEAT), reaction = booked(result, BoundaryTransfer.Kind.REACTION);
            for (var b : result.boundaries()) { booked += b.totalEnergyJoule(); scale = Math.max(scale, Math.abs(b.totalEnergyJoule())); }
            for (int c = 0; c < mw.length; c++) posted[c] += term.kgPerKg()[c] * moved;
            if (term.accounts() != null) for (int k = 0; k < term.accounts().tags().length; k++) accountKg[term.accounts().tags()[k]] += term.accounts().kgPerKg()[k] * moved;
            // The outlet: the stream's enthalpy into the vessel, on the supply's own heat curve.
            var supply = result.graph().reservoirs().get(0).state();
            double hIn = supply.enthalpy() / supply.mass(), hOut = hIn + (heat + reaction) / moved;
            var curve = HeatCurve.sample(MODEL, com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(supply), supply.pressure(), 650, 760, HeatCurve.Films.DEFAULT,
                    NetworkReduction.particles(MODEL, result.graph().reservoirs().get(0)), NOOP);
            double outlet = curve.temperatureAt(hOut), cp = (curve.enthalpyAt(SET) - hIn) / (SET - INLET);
            double residence = applied.snapshot().pipes().getFirst().volume() * result.advancedSeconds() / (Arrays.stream(t.forward().phaseVolumes()).sum() + Arrays.stream(t.reverse().phaseVolumes()).sum());
            System.out.printf(Locale.ROOT, "T3_COIL interval %d: %.4f kg/s, residence %.2f s, cp %.1f J/kg K; firing %.4f kJ/kg (plug's wall %.4f), reaction %.4f kJ/kg (plug %.4f), outlet %.3f K (plug %.3f K, %+.3f K), largest X %.4f %%, paid %.4f %% of the stream%n",
                    interval, moved / result.advancedSeconds(), residence, cp, heat / moved / 1000, term.wall() / 1000, reaction / moved / 1000, term.joulePerKg() / 1000, outlet, term.outlet(), term.outlet() - outlet,
                    100 * term.largest(), 100 * Arrays.stream(term.kgPerKg()).sum());
            assertEquals(term.joulePerKg() * moved, reaction, 1e-12 * Math.abs(reaction), "the reaction heat: q times the mass moved, booked once at the coil");
            assertEquals(SET, outlet, .5, "the outlet holds its set point");
            assertEquals(term.wall(), heat / moved, .01 * term.wall(), "the firing is the plug's wall heat");
            // The brief's table is at cp 2.9 kJ/kg K (217.8 kJ/kg fired, 43.76 taken); the model's residue has its own cp,
            // which moves the firing by cp times 60 K and the heat taken little.
            assertEquals(-43.76e3, term.joulePerKg(), .015 * 43.76e3, "the reaction heat against the brief's table");
            assertEquals(cp * (SET - INLET) - term.joulePerKg(), term.wall(), 1e-3 * term.wall(), "the firing: the demand of no reaction less q");
            assertTrue(Math.abs(term.outlet() - outlet) < 2, "the plug's outlet against the engine's own enthalpy: within 2 K");
            graph = result.graph(); committed = result; last = term; lastMass = moved;
        }
        assertTrue(SolverDiagnostics.crackingPlugs.sum() >= 4 && SolverDiagnostics.crackingPlugSteps.sum() > 0, "the counters");
        SolverDiagnostics.ENABLED = false;
        var end = graph.reservoirs().get(1);
        assertEquals(u0 + booked, end.inventory().internalEnergy(), 1e-9 * scale, "the vessel's energy is its start's and every booking's");
        // The paid mass the vessel holds is the last interval's, its earlier paid turned into the yield rows' products.
        var held = end.inventory().tags();
        double made = 0, expected = 0;
        for (String id : RESIDUE) {
            int c = index(id);
            assertEquals(last.kgPerKg()[c] * lastMass, held.get(paid, c), 1e-9 * held.get(paid, c), id + ": the last interval's paid mass waits");
            assertEquals(0, held.get(cracked, c), 1e-12, id + ": nothing is cracked unpaid");
        }
        var convertedKg = new double[mw.length];
        for (String id : RESIDUE) { int c = index(id); convertedKg[c] = posted[c] - held.get(paid, c); }
        for (int j = 0; j < mw.length; j++) {
            String id = MODEL.components().get(j);
            if (RESIDUE.contains(id) || id.equals("Nitrogen")) continue;
            double kg = (end.inventory().moles()[j] - start.inventory().moles()[j]) * mw[j], want = 0;
            for (String r : RESIDUE) {
                int c = index(r); var p = cracking.products(c); var y = cracking.yields(c);
                for (int k = 0; k < p.length; k++) if (p[k] == j) want += convertedKg[c] * y[k];
            }
            // T4: the light steps' accounts the vessel settled (posted less what still waits).
            for (int i = 0; i < light.species().size(); i++) if (light.component(i) == j) want += accountKg[light.account(i)] - (held.total(light.account(i)) - start.inventory().tags().total(light.account(i)));
            made += kg; expected += want;
            assertEquals(want, kg, 1e-9 * Math.max(want, 1e-12) + 1e-12, id + ": the plug's X_c through the yield rows");
        }
        System.out.printf(Locale.ROOT, "T3_COIL products %.6f kg against %.6f kg by the yield rows%n", made, expected);
        // The same paid mass as cracked: the exchange would take -q per kg of the last interval's stream once more.
        var kg = held.kg(); var swapped = new double[kg.length][];
        for (int t = 0; t < kg.length; t++) swapped[t] = kg[t].clone();
        for (int c = 0; c < mw.length; c++) { swapped[cracked][c] += swapped[paid][c]; swapped[paid][c] = 0; }
        var asPaid = cracking.apply(end.inventory().moles(), kg, mw, axis);
        var asCracked = cracking.apply(end.inventory().moles(), swapped, mw, axis);
        assertEquals(0, asPaid.heat(), 0, "paid: the exchange takes no heat");
        assertArrayEquals(asPaid.moles(), asCracked.moles(), 1e-12, "the same products");
        double gas = 0; var xi = last.extents();
        for (int j = 0; j < xi.length; j++) gas += xi[j] * light.heat(j);
        System.out.printf(Locale.ROOT, "T4_COIL the light steps of the last interval: %.6e J/kg of %.6f kJ/kg%n", gas, -last.joulePerKg() / 1000);
        assertEquals(-(last.joulePerKg() + gas) * lastMass, asCracked.heat(), 1e-9 * asCracked.heat(), "as cracked it would take the cuts' -q per kg again");
    }
}
