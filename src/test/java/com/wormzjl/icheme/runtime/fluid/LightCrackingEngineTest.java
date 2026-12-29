package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.combustion.Decoke;
import com.wormzjl.icheme.science.combustion.Mechanism;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * The light compounds' cracking in the engine (batch 2026-11-16-solute-reaction-system, T4): a fired coil fed ethane and
 * steam, its switch ({@code Reactions}: the gas share turns the side hot as a cut's does), the job's plug
 * ({@link CrackingCoil}), the solve, and the receiver's settlement of the accounts. Against the data without the T4 records
 * ({@link FluidTestSupport#withoutLightCracking}): a coil below the switch and a crude heater with traces run bit for bit;
 * every decoking setup is the same; a save written before the accounts loads; an island grows the compounds of the accounts
 * its vessel holds.
 */
class LightCrackingEngineTest {
    private static final Runnable NOOP = () -> {};
    private static final String PACKAGE = "icheme:refinery";
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final MaterialCatalog WITHOUT = FluidTestSupport.withoutLightCracking();
    private static final List<String> GAS = List.of("Nitrogen", "Hydrogen", "Methane", "Ethane", "Ethylene", "Propane", "Propylene");
    private static final List<String> RESIDUE = List.of("crude_pc10", "crude_pc11", "crude_pc12");
    private static final double[] SHARES = {0.0892052942723466, 0.060017683174603605, 0.05300905201189427};
    private static final PipeResistance.Geometry NARROW = new PipeResistance.Geometry(10, .02, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    private static final long SIDE = 2, SUPPLY = 100, VESSEL = 101;
    private static final double STEAM = 0.4;

    private record Data(MaterialCatalog catalog, FluidThermodynamics model) {
        double[] mw() { return model.molecularWeights(); }
        int index(String id) { return model.components().indexOf(id); }
    }
    private static Data data(MaterialCatalog catalog, List<String> list) { return new Data(catalog, FluidTestSupport.model(catalog, PACKAGE).on(list)); }

    /** The world: the side in island 1 (an exchanger's tube side, the switch's site), the coordinator holding it, and the reactions. */
    private static final class Rig {
        final long[] epoch = {0};
        final Reactions reactions;
        Rig(Data data, PassiveNetwork graph) {
            var coordinator = new IslandCoordinator(new IslandCoordinator.Dispatcher() {
                public int availableWorkers() { return 0; }
                public long nextRequestId() { return 1; }
                public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) { throw new AssertionError("nothing dispatches here"); }
                public void cancel(long request) { throw new AssertionError("nothing dispatches here"); }
            }, changed -> {}, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, 100, CertificatePolicy.defaults()).withTime(SimulationTime.of(1)), () -> epoch[0]);
            var empty = WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG);
            var active = new LinkedHashMap<Long, WorldTopologyLedger.Registration>();
            var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, -20, 64, 0);
            var device = PhysicalFluidTopology.Device.builder(SIDE, at, TopologyCompiler.Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, HeatSides.tubePassage(1, 6), new FlowControl.Passive())
                    .ports(List.of(new PhysicalFluidTopology.Port(at, PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                            new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM, -18, 64, 0), PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                    .heat(new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, 450, 99)).build();
            active.put(SIDE, new WorldTopologyLedger.Registration(device, FluidDeviceSpec.water(EventPathWorld.CATALOG), 0));
            var ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
            coordinator.register(new IslandCoordinator.Snapshot(1, 0, graph, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), data.model());
            reactions = new Reactions(ledger, id -> active.containsKey(id) ? 1L : null, coordinator, data.catalog().reactions());
        }
        TagPlan book(PassiveIntervalSolver.Result result) {
            epoch[0] += 100;
            reactions.booked(1, epoch[0] - 100, epoch[0], result);
            reactions.cadence();
            return reactions.plan(1);
        }
    }

    private static PassiveIntervalSolver.Result solve(Data data, PassiveNetwork graph, TagPlan plan) {
        var settings = PassiveIntervalSolver.Settings.defaults();
        return new PassiveIntervalSolver(data.model()).solve(graph, 5, settings, NOOP, settings.initialStep(), Map.of(), Map.of(), plan);
    }
    private static PassiveNetwork.Reservoir node(Data data, long id, FluidThermodynamics.State state, NodeKind kind) {
        var plain = new PassiveNetwork.Reservoir(id, 0, state, kind);
        var axis = data.model().tagModel();
        var kg = axis.defaults(plain.inventory().moles()).kg();
        for (String quiet : List.of("sulfur", "hydrolysable_chloride")) { int t = axis.indexOf(quiet); if (t >= 0) Arrays.fill(kg[t], 0); }
        return new PassiveNetwork.Reservoir(id, 0, state, kind, plain.inventory().withTags(TagSet.of(kg, data.mw().length)));
    }
    private static FluidThermodynamics.State flash(Data data, double t, double p, double[] n, double volume) {
        var once = data.model().flashTP(t, p, n, NOOP);
        var scaled = n.clone();
        for (int c = 0; c < scaled.length; c++) scaled[c] *= volume / once.volume();
        return data.model().flashTP(t, p, scaled, NOOP);
    }
    /** Ethane with {@link #STEAM} kg of steam per kg, {@code trace} kg of propane per kg of ethane. */
    private static FluidThermodynamics.State ethane(Data data, double t, double p, double volume) {
        var n = new double[data.mw().length];
        n[data.index("Ethane")] = 1 / data.mw()[data.index("Ethane")];
        n[n.length - 1] = STEAM / data.mw()[n.length - 1];
        return flash(data, t, p, n, volume);
    }
    private static FluidThermodynamics.State nitrogen(Data data, double t, double p, double volume) {
        var n = new double[data.mw().length];
        n[data.index("Nitrogen")] = 1;
        return flash(data, t, p, n, volume);
    }
    private static PipeTransfer transfer(PassiveIntervalSolver.Result r) {
        for (var t : r.pipeTransfers()) if (t.pipeId() == PhysicalFluidTopology.sideIdentity(SIDE)) return t;
        throw new AssertionError("no transfer on the coil");
    }
    private static double booked(PassiveIntervalSolver.Result r, BoundaryTransfer.Kind kind) {
        double sum = 0;
        for (var b : r.boundaries()) if (b.kind() == kind && b.nodeId() == PhysicalFluidTopology.sideIdentity(SIDE)) sum += b.totalEnergyJoule();
        return sum;
    }
    /** The coil: a narrow run that sets the flow and a wide one of {@code wide} m that holds it, fired to {@code set} K. */
    private static PassiveNetwork coil(PassiveNetwork.Reservoir supply, PassiveNetwork.Reservoir vessel, double wide, double set) {
        var run = new PipeResistance.Geometry(wide, .3, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        var pipe = new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 0, 1, List.of(NARROW, run), new FlowControl.Passive()).withHeat(new FiredCoil(set, 1e7, 1, 0));
        return new PassiveNetwork(List.of(supply, vessel), List.of(pipe));
    }
    /** The wide run's length for {@code tau} s at the flow the narrow run sets (a probe interval). */
    private static double sized(Data data, PassiveNetwork.Reservoir supply, PassiveNetwork.Reservoir vessel, double set, double tau) {
        var probe = solve(data, coil(supply, vessel, 2, set), TagPlan.EMPTY);
        var t = transfer(probe);
        double volumeFlow = (Arrays.stream(t.forward().phaseVolumes()).sum() + Arrays.stream(t.reverse().phaseVolumes()).sum()) / probe.advancedSeconds();
        return Math.max(.1, (tau * volumeFlow - NARROW.length() * Math.PI * .02 * .02 / 4) / (Math.PI * .3 * .3 / 4));
    }

    /** Intervals of the engine's path: the switch books the committed interval, the job's coil runs on its plan, the solve. */
    private record Run(PassiveIntervalSolver.Result first, List<PassiveIntervalSolver.Result> results, List<TagPlan> plans, List<CrackingCoil.Term> terms) {}
    private static Run run(Data data, PassiveNetwork graph, int intervals) {
        var committed = solve(data, graph, TagPlan.EMPTY);
        var first = committed;
        var rig = new Rig(data, graph);
        var results = new ArrayList<PassiveIntervalSolver.Result>(); var plans = new ArrayList<TagPlan>(); var terms = new ArrayList<CrackingCoil.Term>();
        for (int k = 0; k < intervals; k++) {
            var plan = rig.book(committed);
            var applied = CrackingCoil.apply(data.model(), committed, ShaftPlan.apply(committed.graph(), Map.of()), plan, NOOP);
            var result = solve(data, applied.snapshot(), applied.plan());
            results.add(result); plans.add(applied.plan()); terms.add(applied.terms().get(PhysicalFluidTopology.sideIdentity(SIDE)));
            committed = result;
        }
        return new Run(first, results, plans, terms);
    }
    /** The same moles, energy and temperature at every node and the same transfers, bit for bit. */
    private static void same(Run a, Run b) {
        for (int k = 0; k < a.results().size(); k++) {
            var ga = a.results().get(k).graph(); var gb = b.results().get(k).graph();
            for (int n = 0; n < ga.reservoirs().size(); n++) {
                var x = ga.reservoirs().get(n).inventory(); var y = gb.reservoirs().get(n).inventory();
                assertArrayEquals(x.moles(), y.moles(), 0, "interval " + k + " node " + n + ": the moles");
                assertEquals(Double.doubleToRawLongBits(x.internalEnergy()), Double.doubleToRawLongBits(y.internalEnergy()), "interval " + k + " node " + n + ": the energy");
                assertEquals(Double.doubleToRawLongBits(ga.reservoirs().get(n).state().temperature()), Double.doubleToRawLongBits(gb.reservoirs().get(n).state().temperature()), "the temperature");
            }
            var ta = transfer(a.results().get(k)); var tb = transfer(b.results().get(k));
            for (var pair : List.of(List.of(ta.forward(), tb.forward()), List.of(ta.reverse(), tb.reverse()))) {
                assertEquals(Double.doubleToRawLongBits(pair.get(0).massKg()), Double.doubleToRawLongBits(pair.get(1).massKg()), "interval " + k + ": the coil's mass");
                assertTrue(Arrays.deepEquals(pair.get(0).phaseMoles(), pair.get(1).phaseMoles()), "interval " + k + ": the coil's moles");
                assertArrayEquals(pair.get(0).phaseVolumes(), pair.get(1).phaseVolumes(), 0, "interval " + k + ": the coil's volumes");
            }
        }
    }

    /**
     * T4 engine test: a fired coil fed ethane and 0.4 kg of steam per kg from 923.15 K to an outlet held at 1098.15 K
     * (825 °C), about 0.6 s at the inlet's flow, into 20 m3 of nitrogen at 1098.15 K. The gas share turns it hot; its plug
     * cracks the ethane; the receiver settles the accounts into ethylene and hydrogen, mole for mole with the ethane lost; the
     * firing is the sensible heat and the reaction's; the vessel's mass, each atom and its energy close.
     */
    @Test void aFiredCoilCracksEthaneToEthyleneAndHydrogen() {
        var data = data(CATALOG, GAS);
        var supply = node(data, SUPPLY, ethane(data, 923.15, 3e5, 1), NodeKind.GENERATOR);
        var vessel0 = node(data, VESSEL, nitrogen(data, 1098.15, 1.5e5, 20), NodeKind.RESERVOIR);
        var graph = coil(supply, vessel0, sized(data, supply, vessel0, 1098.15, .6), 1098.15);
        var run = run(data, graph, 4);
        var mw = data.mw(); var axis = data.model().tagModel(); int water = mw.length - 1;
        var light = axis.cracking().light();
        assertNotNull(light, "the model's plan holds the light steps");
        double moved = 0, booked = 0, scale = 0;
        var in = new double[mw.length];
        for (int k = 0; k < run.results().size(); k++) {
            var result = run.results().get(k); var term = run.terms().get(k);
            assertTrue(run.plans().get(k).hotIds().contains(PhysicalFluidTopology.sideIdentity(SIDE)), "interval " + k + ": hot on its gas share");
            assertNotNull(term, "interval " + k + ": the pass completes");
            var t = transfer(result);
            double m = t.forward().massKg() + t.reverse().massKg();
            for (int p = 0; p < 3; p++) for (int c = 0; c < mw.length; c++) in[c] += t.forward().phaseMoles()[p][c] - t.reverse().phaseMoles()[p][c];
            moved += t.forward().massKg() - t.reverse().massKg();
            double heat = booked(result, BoundaryTransfer.Kind.HEAT), reaction = booked(result, BoundaryTransfer.Kind.REACTION);
            for (var b : result.boundaries()) { booked += b.totalEnergyJoule(); scale = Math.max(scale, Math.abs(b.totalEnergyJoule())); }
            double sensible = (heat + reaction) / m;
            System.out.printf(Locale.ROOT, "T4_COIL interval %d: %.5f kg/s; fired %.4f kJ/kg = sensible %.4f + reaction %.4f kJ/kg; plug outlet %.3f K; extents %s mol/kg%n",
                    k + 1, m / result.advancedSeconds(), heat / m / 1000, sensible / 1000, -term.joulePerKg() / 1000, term.outlet(), Arrays.toString(term.extents()));
            assertEquals(term.joulePerKg() * m, reaction, 1e-12 * Math.abs(reaction), "the reaction heat: q times the mass moved, at the coil");
            assertEquals(term.wall(), heat / m, .01 * term.wall(), "the firing is the plug's wall heat");
            assertTrue(-term.joulePerKg() > 0, "the coil takes the reaction's heat");
        }
        var start = run.first().graph().reservoirs().get(1).inventory(); var end = run.results().getLast().graph().reservoirs().get(1).inventory();
        assertEquals(start.internalEnergy() + booked, end.internalEnergy(), 1e-9 * scale, "the vessel's energy is its start's and every booking's");
        double gained = 0;
        for (int c = 0; c < mw.length; c++) gained += (end.moles()[c] - start.moles()[c]) * mw[c];
        assertEquals(moved, gained, 1e-9 * moved, "the vessel's mass: what the coil moved (the accounts move mass between compounds only)");
        // Each species with its unsettled account (the last interval's): moles held plus the account's moles.
        var held = end.tags();
        var total = new double[mw.length];
        for (int c = 0; c < mw.length; c++) total[c] = end.moles()[c] - start.moles()[c];
        for (int i = 0; i < light.species().size(); i++) {
            int c = light.component(i);
            if (c < 0) continue;
            total[c] += held.total(light.account(i)) / light.accountMolarMass(i) - start.tags().total(light.account(i)) / light.accountMolarMass(i);
        }
        int ethane = data.index("Ethane"), ethylene = data.index("Ethylene"), hydrogen = data.index("Hydrogen");
        double lost = in[ethane] - total[ethane];
        System.out.printf(Locale.ROOT, "T4_COIL vessel: ethane in %.6f mol, cracked %.6f mol (%.4f %%); ethylene %.6f mol, hydrogen %.6f mol (settled %.6f, %.6f)%n",
                in[ethane], lost, 100 * lost / in[ethane], total[ethylene], total[hydrogen], end.moles()[ethylene] - start.moles()[ethylene], end.moles()[hydrogen] - start.moles()[hydrogen]);
        assertTrue(end.moles()[ethylene] - start.moles()[ethylene] > 0 && end.moles()[hydrogen] - start.moles()[hydrogen] > 0, "the vessel holds ethylene and hydrogen");
        assertEquals(lost, total[ethylene], 1e-9 * lost, "ethylene mole for mole with the ethane cracked");
        assertEquals(lost, total[hydrogen], 1e-9 * lost, "hydrogen mole for mole with the ethane cracked");
        // Each atom: carbon and hydrogen in the vessel (with the accounts) against what the coil moved in.
        Map<String, double[]> atoms = Map.of("Nitrogen", new double[]{0, 0}, "Hydrogen", new double[]{0, 2}, "Methane", new double[]{1, 4}, "Ethane", new double[]{2, 6},
                "Ethylene", new double[]{2, 4}, "Propane", new double[]{3, 8}, "Propylene", new double[]{3, 6});
        for (int e = 0; e < 2; e++) {
            double vessel = 0, coil = 0;
            for (int c = 0; c < water; c++) { double a = atoms.get(data.model().components().get(c))[e]; vessel += total[c] * a; coil += in[c] * a; }
            vessel += total[water] * 2 * e; coil += in[water] * 2 * e;
            assertEquals(coil, vessel, 1e-9 * coil, (e == 0 ? "carbon" : "hydrogen") + " exact");
        }
    }

    /** The same coil held at 873.15 K (600 °C) from 823.15 K: below the switch, its intervals are the coil's without the records, bit for bit. */
    @Test void theSameCoilAt600CRunsBitForBitAsWithoutTheRecords() {
        Run[] runs = new Run[2];
        for (int k = 0; k < 2; k++) {
            var data = data(k == 0 ? CATALOG : WITHOUT, GAS);
            var supply = node(data, SUPPLY, ethane(data, 823.15, 3e5, 1), NodeKind.GENERATOR);
            var vessel0 = node(data, VESSEL, nitrogen(data, 873.15, 1.5e5, 20), NodeKind.RESERVOIR);
            runs[k] = run(data, coil(supply, vessel0, sized(data, supply, vessel0, 873.15, .6), 873.15), 3);
        }
        for (var plan : runs[0].plans()) assertTrue(plan.hotIds().isEmpty(), "below the switch: " + plan);
        for (var term : runs[0].terms()) assertNull(term, "no plug runs");
        same(runs[0], runs[1]);
    }

    /** A crude heater, the residue at 573.15 K held at 643.15 K, with 0.1 % of ethane and propane in its feed: bit for bit as without the records. */
    @Test void aCrudeHeaterWithTracesOfEthaneAndPropaneRunsBitForBit() {
        var list = new ArrayList<String>(List.of("Nitrogen", "Ethane", "Propane")); list.addAll(RESIDUE);
        Run[] runs = new Run[2];
        for (int k = 0; k < 2; k++) {
            var data = data(k == 0 ? CATALOG : WITHOUT, list);
            var mw = data.mw();
            var n = new double[mw.length]; double sum = SHARES[0] + SHARES[1] + SHARES[2];
            for (int r = 0; r < 3; r++) n[data.index(RESIDUE.get(r))] = 950 * SHARES[r] / sum / mw[data.index(RESIDUE.get(r))];
            n[data.index("Ethane")] = .95 / mw[data.index("Ethane")]; n[data.index("Propane")] = .95 / mw[data.index("Propane")];
            var supply = node(data, SUPPLY, flash(data, 573.15, 15.6e5, n, 1), NodeKind.GENERATOR);
            var v = new double[mw.length];
            for (int r = 0; r < 3; r++) v[data.index(RESIDUE.get(r))] = 2 * SHARES[r] / sum / mw[data.index(RESIDUE.get(r))];
            v[data.index("Nitrogen")] = 15e5 * 50 / (FluidThermodynamics.R * 643.15);
            var vessel0 = node(data, VESSEL, flash(data, 643.15, 15e5, v, 50), NodeKind.RESERVOIR);
            runs[k] = run(data, coil(supply, vessel0, sized(data, supply, vessel0, 643.15, 30), 643.15), 3);
        }
        for (var plan : runs[0].plans()) {
            double largest = 0;
            for (var t : plan.passages(PhysicalFluidTopology.sideIdentity(SIDE))) largest = Math.max(largest, t.coefficient());
            System.out.printf(Locale.ROOT, "T4_HEATER 643.15 K: the cuts' largest share %.4f %%, hot %s%n", 100 * largest, !plan.hotIds().isEmpty());
            assertTrue(plan.hotIds().isEmpty(), "warm: " + plan);
        }
        same(runs[0], runs[1]);
    }

    /** Every island's decoking setup (the world's model and the gas list's) is the same with the T4 records present. */
    @Test void everyDecokingSetupIsUnchanged() {
        for (var list : List.of(List.<String>of(), GAS)) {
            var with = list.isEmpty() ? FluidThermodynamics.forNetwork(CATALOG, FluidMaterialCatalog.networkPackage(CATALOG)) : data(CATALOG, list).model();
            var without = list.isEmpty() ? FluidThermodynamics.forNetwork(WITHOUT, FluidMaterialCatalog.networkPackage(WITHOUT)) : data(WITHOUT, list).model();
            var a = Decoke.Setup.of(with, Mechanism.of(CATALOG), CATALOG.reactions(), id -> CATALOG.idealGasThermo(id).orElse(null));
            var b = Decoke.Setup.of(without, Mechanism.of(WITHOUT), WITHOUT.reactions(), id -> WITHOUT.idealGasThermo(id).orElse(null));
            assertNotNull(a); assertNotNull(b);
            assertEquals(b.mechanism().species(), a.mechanism().species(), "the species");
            assertEquals(b.mechanism().steps().stream().map(Mechanism.Step::id).toList(), a.mechanism().steps().stream().map(Mechanism.Step::id).toList(), "the steps");
            for (int j = 0; j < a.mechanism().steps().size(); j++) assertArrayEquals(b.mechanism().steps().get(j).coefficients(), a.mechanism().steps().get(j).coefficients(), 0);
            var ta = with.tagModel().tags(); var tb = without.tagModel().tags();
            for (int i = 0; i < a.accountTags().length; i++) assertEquals(tb.get(b.accountTags()[i]).id(), ta.get(a.accountTags()[i]).id(), "species " + i + "'s account");
            assertArrayEquals(b.accountMolarMass(), a.accountMolarMass(), 0);
            assertArrayEquals(b.speciesComponent(), a.speciesComponent());
            assertEquals(b.inerts().length, a.inerts().length);
            for (int c = 0; c < a.inerts().length; c++) {
                assertEquals(b.inerts()[c] == null, a.inerts()[c] == null, "inert " + c);
                if (a.inerts()[c] != null) for (double t : new double[]{500, 1000, 1500}) {
                    assertEquals(b.inerts()[c].enthalpy(t), a.inerts()[c].enthalpy(t), 0, "inert " + c + " at " + t + " K");
                    assertEquals(b.inerts()[c].cp(t), a.inerts()[c].cp(t), 0);
                }
            }
        }
    }

    /**
     * The gas steps keep the cuts' floor (owner, 2026-11-23): an exchanger side of ethane whose stream is roundoff, a
     * residence time of 1.6e22 s, has no gas share at 458.5 K and stays warm; the same side at 620 K, inside the cracking
     * record's window, turns hot.
     */
    @Test void aSideBelowTheCutsFloorHasNoGasShareAtAnyResidenceTime() {
        var data = data(CATALOG, GAS);
        long side = PhysicalFluidTopology.sideIdentity(SIDE);
        for (double t : new double[]{458.5, 620}) {
            var graph = new PassiveNetwork(List.of(node(data, SUPPLY, ethane(data, t, 2e5, 1), NodeKind.GENERATOR), node(data, VESSEL, ethane(data, t, 2e5, 1), NodeKind.RESERVOIR)),
                    List.of(new PassiveNetwork.Pipe(side, 0, 1, HeatSides.tubePassage(1, 6))));
            double volume = graph.pipes().getFirst().volume() / 1.6e22 * 5;
            var rows = new double[3][data.mw().length]; var volumes = new double[3];
            rows[2][data.index("Ethane")] = 2e5 * volume / (8.314462618 * t); volumes[2] = volume;
            var moved = new PipeTransfer(side, new PipeTransfer.Stream(rows[2][data.index("Ethane")] * data.mw()[data.index("Ethane")], rows, volumes),
                    new PipeTransfer.Stream(0, new double[3][data.mw().length], new double[3]));
            var plan = new Rig(data, graph).book(new PassiveIntervalSolver.Result(graph, 5, new double[1], 1, 0, 0, List.of(), Map.of(), List.of(FlowControl.Mode.PASSIVE), new double[1], new double[1], List.of(moved)));
            System.out.printf(Locale.ROOT, "T4_FLOOR %.1f K, 1.6e22 s in the passage: hot %s%n", t, plan.hotIds().contains(side));
            assertEquals(t >= 613, plan.hotIds().contains(side), "the cracking record's floor decides at " + t + " K: " + plan);
        }
    }

    /** A save written before the accounts (the data without them) loads exactly: its state names its tags (state format 57), the accounts read 0, the tank's salt by id. */
    @Test void aSaveWrittenBeforeTheAccountsLoads() {
        var olderModel = FluidThermodynamics.forNetwork(WITHOUT, FluidMaterialCatalog.networkPackage(WITHOUT));
        var network = FluidTestSupport.networkModel();
        assertEquals(olderModel.tagModel().tagCount() + 8, network.tagModel().tagCount(), "eight accounts more");
        System.out.printf(Locale.ROOT, "T4_AXIS %d tags before, %d with the accounts%n", olderModel.tagModel().tagCount(), network.tagModel().tagCount());
        var world = new EventPathWorld(WITHOUT, olderModel);
        world.place(0, 64, 0, TopologyCompiler.Kind.GENERATOR, PhysicalFluidTopology.Direction.EAST,
                new FluidDeviceSpec(1, 298.15, 150000, FluidDeviceSpec.water(WITHOUT).composition()).withContents(Map.of("salt", Map.of("Water", 1e-3))), .05);
        world.place(1, 64, 0, TopologyCompiler.Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .05);
        long tank = world.place(2, 64, 0, TopologyCompiler.Kind.RESERVOIR, PhysicalFluidTopology.Direction.EAST, new FluidDeviceSpec(1, 298.15, 101325, FluidDeviceSpec.nitrogen(WITHOUT).composition()), .05);
        world.runTo(200);
        var store = FluidCheckpointStore.memory();
        store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(world.entries()), Optional.of(world.ledger.snapshot()), world.ledger.onlineTick(), key -> key.on(olderModel)));
        var image = store.image();
        var loaded = FluidCheckpointStore.memory(image).load(image.core(), key -> key.on(network), CATALOG);
        assertEquals(FluidCheckpointStore.Route.EXACT, loaded.route(), loaded.reason());
        int salted = network.tagModel().indexOf("salt");
        boolean found = false;
        for (var entry : loaded.checkpoint().islands()) for (var n : entry.snapshot().graph().reservoirs()) if (n.id() == tank) {
            var held = n.inventory().tags(); assertNotNull(held, "the tank keeps its tags"); assertTrue(held.total(salted) > 0, "its salt, by id"); found = true;
        }
        assertTrue(found, "the tank is rebuilt");
    }

    /** An island whose list lacks ethylene and hydrogen grows them where a vessel holds their accounts, as for any account. */
    @Test void anIslandWithoutTheCompoundsGrowsItsList() {
        var data = data(CATALOG, List.of("Nitrogen", "Ethane"));
        var node = node(data, VESSEL, ethane(data, 900, 2e5, 1), NodeKind.RESERVOIR);
        var axis = data.model().tagModel();
        var kg = node.inventory().tags().kg();
        int ethane = data.index("Ethane");
        kg[axis.indexOf("ethylene_account")][ethane] = 1e-3; kg[axis.indexOf("hydrogen_account")][ethane] = 7e-5; kg[axis.indexOf("ethane_account")][ethane] = -1.07e-3;
        var accounts = new boolean[axis.tagCount()];
        for (int t = 0; t < accounts.length; t++) accounts[t] = axis.accountAt(t);
        var held = new PassiveNetwork.Reservoir(VESSEL, 0, node.state(), NodeKind.RESERVOIR, node.inventory().withTags(TagSet.of(kg, data.mw().length, accounts)));
        var into = new TreeSet<String>();
        IslandSets.accounts(held.inventory(), data.model(), into);
        assertTrue(into.containsAll(List.of("Ethylene", "Hydrogen", "Ethane")), "the compounds of the accounts held: " + into);
    }
}
