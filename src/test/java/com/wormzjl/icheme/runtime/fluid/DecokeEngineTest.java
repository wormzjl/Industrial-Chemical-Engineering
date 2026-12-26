package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.combustion.Decoke;
import com.wormzjl.icheme.science.combustion.Mechanism;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A coked heat side that passes gas loses its coke to the gas in the engine (batch 2026-11-16-solute-reaction-system,
 * CK-2b): the walls' screen, the job's term from the committed interval, the burn booked by the six accounts. One heat side
 * (device {@link #SIDE}) between a supply and a drain of the refinery package on the mechanism's gases and water.
 */
class DecokeEngineTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final List<Reaction> RECORDS = CATALOG.reactions();
    private static final List<String> GASES = List.of("Nitrogen", "Oxygen", "CarbonDioxide", "CarbonMonoxide", "Hydrogen", "Methane");
    private static final FluidThermodynamics GAS = FluidTestSupport.model(CATALOG, "icheme:refinery").on(GASES);
    private static final Mechanism MECHANISM = Mechanism.of(CATALOG);
    private static final long SIDE = 2;
    private static final PipeResistance.Geometry PASSAGE = com.wormzjl.icheme.science.equipment.HeatSides.tubePassage(1, 6);
    /** The brief's coked coil: 0.6 kg of coke per m² of the clean wall. */
    private static final double LOAD = .6;
    /** The largest relative change of the term per kg between uncapped slices of a constant supply (K14; measured 0). */
    private static final double SPREAD = 1e-12;

    @AfterEach void reset() {
        SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset();
        FluidRuntimeDiagnostics.ENABLED = false; FluidRuntimeDiagnostics.reset();
    }

    /** The engine around the side: the walls, the reactions with the combustion mechanism, the shafts. */
    private static final class Engine {
        final CertifyingRig rig; final Reactions reactions; final Integrity integrity;
        Engine(PassiveNetwork graph) { this(graph, 0); }
        Engine(PassiveNetwork graph, long start) {
            rig = new CertifyingRig(new CertificatePolicy(true, 1e-6, 1e-3, 5, 2, 0), GAS, start);
            var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, -20, 64, 0);
            var device = PhysicalFluidTopology.Device.builder(SIDE, at, com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, PASSAGE, new FlowControl.Passive())
                    .ports(List.of(new PhysicalFluidTopology.Port(at, PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                            new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM, -18, 64, 0), PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                    .heat(new HeatUnit(com.wormzjl.icheme.science.equipment.HeatSides.Unit.EXCHANGER, com.wormzjl.icheme.science.equipment.HeatSides.Side.TUBE, 450, 99)).build();
            var active = new LinkedHashMap<Long, WorldTopologyLedger.Registration>(Map.of(SIDE, new WorldTopologyLedger.Registration(device, FluidDeviceSpec.water(EventPathWorld.CATALOG), 0)));
            var empty = WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG);
            var ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
            java.util.function.LongFunction<Long> owner = id -> active.containsKey(id) ? 1L : null;
            reactions = new Reactions(ledger, owner, rig.coordinator, RECORDS);
            var health = new MachineHealth(ledger, owner, rig.coordinator, id -> false, id -> null, () -> new com.wormzjl.icheme.science.machine.Wear.Settings(true, 1, 1));
            integrity = new Integrity(ledger, owner, rig.coordinator, health, () -> Integrity.Settings.DEFAULT, new Integrity.Host() {
                public boolean close(long id) { return true; }
                public boolean open(long id) { return true; }
                public void release(long id) {}
                public double corrosiveAir(PhysicalFluidTopology.Position p) { return 0; }
                public com.wormzjl.icheme.science.integrity.CorrosionStandard standard(List<String> compounds) { return null; }
            });
            integrity.salts(RECORDS, CATALOG.aqueous()); integrity.deposits(reactions::depositRate); integrity.booksCoke(reactions::booksCoke); reactions.saltLoads(integrity::saltLoad);
            // CK-2b, as FluidWorldAuthority installs it.
            reactions.combustion(CATALOG); reactions.cokeLoads(integrity::cokeLoad); rig.coordinator.decokes(reactions::decokes);
            var trains = new ShaftTrains(ledger, owner, rig.coordinator); trains.host(ShaftTrains.Host.NONE); trains.reactions(reactions); trains.integrity(integrity);
            rig.coordinator.shafts(trains); rig.coordinator.tagPlans(reactions::plan);
            if (graph != null) rig.register(1, graph);
        }
        void cadence() { rig.read(1); integrity.cadence(); reactions.cadence(); }
        void tick() { rig.tick(); if (rig.epoch[0] % ElectricStores.CADENCE == 0) cadence(); }
        boolean certified() { return rig.stored(1).certificate().isPresent(); }
        double coke() { return integrity.cokeLoad(SIDE); }
    }

    /** 1 m³ of gas at {@code t} and {@code p}: {@code air} kg of air and {@code steam} kg of steam in each kg. */
    private static FluidThermodynamics.State gas(double t, double p, double air, double steam) {
        var names = GAS.components(); var n = new double[GAS.componentCount()];
        double a = air / .02897, s = steam / .018015, total = a + s, per = p / (FluidThermodynamics.R * t) / total;
        n[names.indexOf("Oxygen")] = .2095 * a * per; n[names.indexOf("Nitrogen")] = .7905 * a * per; n[GAS.componentCount() - 1] = s * per;
        var once = GAS.flashTP(t, p, n, NOOP); for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return GAS.flashTP(t, p, n, NOOP);
    }
    /**
     * The side between a supply of {@code supply} and a drain at {@code drop} Pa less. Neither holds a tag: a decoking gas
     * of steam and air carries none until its first burn.
     */
    private static PassiveNetwork line(FluidThermodynamics.State supply, double drop) {
        var stocked = new PassiveNetwork.Reservoir(100, 0, supply, NodeKind.GENERATOR);
        var drain = gas(supply.temperature(), supply.pressure() - drop, 0, 1);
        return new PassiveNetwork(List.of(stocked, new PassiveNetwork.Reservoir(101, 0, drain, NodeKind.VOID)), List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 0, 1, PASSAGE)));
    }

    /** The mechanism's species' account molar masses, kg/mol, in its order. */
    private static double[] molar() {
        var out = new double[MECHANISM.species().size()];
        for (int i = 0; i < out.length; i++) {
            String tag = switch (MECHANISM.species().get(i)) {
                case "CarbonDioxide" -> "carbon_dioxide_account"; case "CarbonMonoxide" -> "carbon_monoxide_account"; case "Hydrogen" -> "hydrogen_account";
                case "Methane" -> "methane_account"; case "Oxygen" -> "oxygen_account"; case "Water" -> "water_account"; default -> throw new AssertionError();
            };
            out[i] = CATALOG.tags().stream().filter(k -> k.id().equals(tag)).findFirst().orElseThrow().molarMass();
        }
        return out;
    }

    /** One run's slices: per new accepted result, its pipe's mass, its REACTION energy and its term. */
    private record Slice(long tick, double seconds, double coke, double massKg, double reactionJoule, Decoke.Term term, boolean certified) {}

    /** Runs {@code engine} for {@code ticks}, recording every new accepted result. */
    private static List<Slice> run(Engine engine, long ticks) {
        var out = new ArrayList<Slice>(); PassiveIntervalSolver.Result last = engine.rig.stored(1).lastResult().orElse(null);
        long pipe = PhysicalFluidTopology.sideIdentity(SIDE);
        for (long i = 0; i < ticks; i++) {
            engine.tick();
            var r = engine.rig.stored(1).lastResult().orElse(null);
            if (r == null || r == last) continue;
            last = r; double mass = 0, reacted = 0;
            for (var t : r.pipeTransfers()) if (t.pipeId() == pipe) mass += t.forward().massKg() + t.reverse().massKg();
            for (var b : r.boundaries()) if (b.nodeId() == pipe && b.kind() == ConservativeTransport.BoundaryTransfer.Kind.REACTION) reacted += b.totalEnergyJoule();
            out.add(new Slice(engine.rig.epoch[0], r.advancedSeconds(), engine.coke(), mass, reacted, engine.rig.coordinator.decokeTerms(1).get(pipe), engine.certified()));
        }
        return out;
    }

    private static double area(Engine engine) { return SurfaceCoking.wall(engine.rig.stored(1).graph().pipes().getFirst()); }

    private static String counters() {
        var s = SolverDiagnostics.sample();
        return String.format(Locale.ROOT, "decokeScreens %d, decokeEvaluations %d, decokeBurns %d, cokeOverBurn %d", s.value("decokeScreens"), s.value("decokeEvaluations"), s.value("decokeBurns"), FluidRuntimeDiagnostics.sample().get("cokeOverBurn"));
    }
    private static void count() {
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        FluidRuntimeDiagnostics.reset(); FluidRuntimeDiagnostics.ENABLED = true;
    }

    /** The elements of a term's accounts: carbon equals the coke's, hydrogen and oxygen sum to 0, relative to their flows. */
    private static void assertElements(Decoke.Term term, double[] molar, String what) {
        double c = 0, h = 0, o = 0, cAbs = 0, hAbs = 0, oAbs = 0;
        for (int i = 0; i < molar.length; i++) {
            double n = term.kgPerKg()[i] / molar[i];
            int[] e = switch (MECHANISM.species().get(i)) {
                case "CarbonDioxide" -> new int[]{1, 0, 2}; case "CarbonMonoxide" -> new int[]{1, 0, 1}; case "Hydrogen" -> new int[]{0, 2, 0};
                case "Methane" -> new int[]{1, 4, 0}; case "Oxygen" -> new int[]{0, 0, 2}; case "Water" -> new int[]{0, 2, 1}; default -> throw new AssertionError();
            };
            c += e[0] * n; h += e[1] * n; o += e[2] * n; cAbs += Math.abs(e[0] * n); hAbs += Math.abs(e[1] * n); oAbs += Math.abs(e[2] * n);
        }
        double coke = term.cokePerKg();
        // The coke is carbon by the accounts' molar masses: its moles of carbon are the accounts' mass over the sum's carbon.
        assertEquals(0, h, 1e-5 * hAbs + 1e-300, what + ": hydrogen");
        assertEquals(0, o, 1e-5 * oAbs + 1e-300, what + ": oxygen");
        assertTrue(c > 0 && coke > 0, what + ": carbon leaves the wall");
        System.out.printf(Locale.ROOT, "CK2B_ELEMENTS %s: C %.6e mol/kg (coke %.6e kg/kg, %.6e mol/kg as carbon), H %.3e of %.3e, O %.3e of %.3e%n", what, c, coke, coke / .012011, h, hAbs, o, oAbs);
    }

    @Test void steamWithAirBurnsTheCokeSliceBySliceAndTheAccountsTakeIt() {
        var engine = new Engine(line(gas(973.15, 3e5, .03, .97), 5e3));
        // The supply runs clean until the island has a committed interval, then the wall is coked.
        for (int i = 0; i < 2 * ElectricStores.CADENCE; i++) engine.tick();
        assertTrue(engine.integrity.set(SIDE, 0, 0, false, 0, LOAD));
        double area = area(engine), molar[] = molar();
        count();
        var slices = run(engine, 40 * ElectricStores.CADENCE);
        double lost = (LOAD - engine.coke()) * area, byTerms = 0, heat = 0, heatByTerms = 0; double last = LOAD; int burning = 0;
        var trace = new StringBuilder();
        for (var s : slices) {
            trace.append(String.format(Locale.ROOT, " %d:%.6e%s", s.tick(), s.coke(), s.term() == null ? "" : s.term().capped() ? "c" : "t"));
            assertTrue(s.coke() <= last && s.coke() >= 0, "the coke only falls, never below 0");
            if (s.term() != null) {
                burning++;
                byTerms += s.massKg() * s.term().cokePerKg(); heat += s.reactionJoule(); heatByTerms += s.massKg() * s.term().joulePerKg();
                assertFalse(s.certified(), "a burning slice is not certified");
                assertEquals(s.massKg() * s.term().joulePerKg(), s.reactionJoule(), 1e-9 * Math.abs(s.reactionJoule()), "the REACTION boundary is mass passed times the term's heat");
                assertElements(s.term(), molar, "tick " + s.tick());
            }
            last = s.coke();
        }
        var first = slices.stream().filter(s -> s.term() != null).findFirst().orElseThrow();
        // A constant supply: the inlet state, so the term per kg, does not change from slice to slice while uncapped (K14).
        double spread = 0;
        for (var s : slices) if (s.term() != null && !s.term().capped()) spread = Math.max(spread, Math.abs(s.term().cokePerKg() / first.term().cokePerKg() - 1));
        System.out.printf(Locale.ROOT, "CK2C_SPREAD the largest relative difference of cokePerKg over the uncapped slices: %.3e%n", spread);
        assertTrue(spread < SPREAD, "the term per kg is the inlet's: " + spread);
        double perHour = first.massKg() * first.term().cokePerKg() / first.seconds() * 3600;
        System.out.printf(Locale.ROOT, "CK2B_STEAM area %.4f m2, %d slices, %d burning; coke %.6e -> %.6e kg/m2; lost %.9e kg, by the terms %.9e kg; REACTION %.6e J, by the terms %.6e J; first term %.4f mg/kg, %.1f J/kg on %.6e kg a slice (%.4f kg/h); %s; trace%s%n",
                area, slices.size(), burning, LOAD, engine.coke(), lost, byTerms, heat, heatByTerms, 1e6 * first.term().cokePerKg(), first.term().joulePerKg(), first.massKg(), perHour, counters(), trace);
        assertTrue(burning >= 2, "slice by slice");
        // The table's 2 234 mg/kg at 1 kg/s, 1 s and 200 m2 (8 kg/h); the fixture: its own mass flow, residence and area.
        assertTrue(first.term().cokePerKg() > 2234e-6 / 2 && first.term().cokePerKg() < 2 * 2234e-6, "within a factor 2 of the table's coke per kg");
        assertEquals(byTerms, lost, 1e-9 * lost, "the wall's coke lost is the accounts' gain");
        assertTrue(heat > 0, "the burn heats the gas");
    }

    /**
     * The energy of the burn (the orchestrator's check): steam with 3 % air at 700 C through the coil into a 1 m3 vessel and
     * on to a drain. The pipe gives the stream the standard heat; the vessel's settlement turns the accounts into their
     * compounds at its internal energy. On the engine's datum (0 at 298.15 K for every gas) the two give the plug's own
     * adiabatic outlet temperature for the first burning slice's passage, within the heat capacities' difference.
     */
    @Test void theSettledVesselReachesThePlugsAdiabaticOutlet() {
        var supply = gas(973.15, 3e5, .03, .97);
        var vessel = new PassiveNetwork.Reservoir(101, 0, gas(973.15, 2.975e5, .03, .97), NodeKind.RESERVOIR);
        var graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(100, 0, supply, NodeKind.GENERATOR), vessel, new PassiveNetwork.Reservoir(102, 0, gas(973.15, 2.95e5, 0, 1), NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 0, 1, PASSAGE), new PassiveNetwork.Pipe(900, 1, 2, PASSAGE)));
        var engine = new Engine(graph);
        for (int i = 0; i < 2 * ElectricStores.CADENCE; i++) engine.tick();
        assertTrue(engine.integrity.set(SIDE, 0, 0, false, 0, LOAD));
        count();
        var slices = run(engine, 20 * ElectricStores.CADENCE);
        assertTrue(slices.stream().filter(s -> s.term() != null).count() >= 10, "burning");
        // The plug on the first burning slice's passage, from the engine's committed result before it.
        var setup = Decoke.Setup.of(GAS, MECHANISM, RECORDS, id -> CATALOG.idealGasThermo(id).orElse(null));
        var end = engine.rig.stored(1).lastResult().orElseThrow();
        var passage = Decoke.passage(GAS, end, PhysicalFluidTopology.sideIdentity(SIDE), setup, true);
        // The term reads the inlet end (K14), the supply: the plug on the same passage gives the outlet the stream must reach.
        var f = passage.feed();
        var plug = com.wormzjl.icheme.science.combustion.Plug.run(MECHANISM, f, passage.pascal(), passage.residence(), area(engine), com.wormzjl.icheme.science.combustion.Energy.adiabatic(), Decoke.TOLERANCE);
        // The vessel at the slice's end, its accounts settled as its next start settles them (a closed copy, 1 s).
        PassiveNetwork.Reservoir held = null;
        for (var node : end.graph().reservoirs()) if (node.id() == 101) held = node;
        var closed = new PassiveNetwork(List.of(held), List.of());
        var settled = new PassiveIntervalSolver(GAS).solve(closed, 1, PassiveIntervalSolver.Settings.defaults(), NOOP).graph().reservoirs().getFirst();
        double before = held.state().temperature(), after = settled.state().temperature();
        System.out.printf(Locale.ROOT, "CK2B_ENERGY the passage's feed %.3f K (the supply %.3f K); plug outlet %.3f K (standard heat %.6e W); the vessel %.3f K before its settlement, %.3f K after; the vessel minus the plug %.3f K; internal energy %.9e -> %.9e J%n",
                f.kelvin(), supply.temperature(), plug.kelvin(), plug.standardHeat(), before, after, after - plug.kelvin(), held.inventory().internalEnergy(), settled.inventory().internalEnergy());
        assertEquals(supply.temperature(), f.kelvin(), 0, "the passage starts at its inlet (K14)");
        assertEquals(plug.kelvin(), after, 5, "the settled vessel at the plug's adiabatic outlet: the heat is counted once");
        assertEquals(held.inventory().internalEnergy(), settled.inventory().internalEnergy(), 0, "the settlement keeps the vessel's internal energy");
    }

    @Test void steamAt370CelsiusDoesNotBurnAndKeepsItsCertificate() {
        var engine = new Engine(line(gas(643.15, 3e5, 0, 1), 5e3));
        long certifiedAt = -1;
        for (long i = 0; i < 40_000 && certifiedAt < 0; i++) { engine.tick(); if (engine.certified()) certifiedAt = engine.rig.epoch[0]; }
        assertTrue(certifiedAt > 0, "steam certifies: " + engine.rig.coordinator.certificationRefusal(1));
        assertTrue(engine.integrity.set(SIDE, 0, 0, false, 0, LOAD));
        count();
        var slices = run(engine, 20 * ElectricStores.CADENCE);
        System.out.printf(Locale.ROOT, "CK2B_370 certified at tick %d; %d slices after the coke; coke %.17g; burning %s; certified %s; %s%n", certifiedAt, slices.size(), engine.coke(), engine.reactions.burning(SIDE), engine.certified(), counters());
        assertFalse(engine.reactions.burning(SIDE), "below the screen (K10)");
        assertEquals(LOAD, engine.coke(), 0, "the coke bit for bit");
        assertTrue(engine.certified(), "the island keeps its certificate");
        assertTrue(slices.stream().allMatch(s -> s.term() == null), "no term");
    }

    @Test void dryAirAt600CelsiusIsCappedAndNeverGoesNegative() {
        var engine = new Engine(line(gas(873.15, 3e5, 1, 0), 5e3));
        for (int i = 0; i < 2 * ElectricStores.CADENCE; i++) engine.tick();
        assertTrue(engine.integrity.set(SIDE, 0, 0, false, 0, LOAD));
        count();
        // About 0.005 kg/m2 a slice: the cap binds after some 120 slices.
        var slices = assertDoesNotThrow(() -> run(engine, 125 * ElectricStores.CADENCE));
        boolean capped = false; double rise = 0; var trace = new StringBuilder();
        for (var s : slices) {
            assertTrue(s.coke() >= 0, "no negative coke");
            if (s.term() != null) { capped |= s.term().capped(); rise = Math.max(rise, s.term().joulePerKg() / 1100); }
            trace.append(String.format(Locale.ROOT, " %d:%.4e%s", s.tick(), s.coke(), s.term() == null ? "" : s.term().capped() ? "c" : "t"));
        }
        System.out.printf(Locale.ROOT, "CK2B_AIR %d slices; coke %.6e kg/m2; capped %s; the heat over 1100 J/(kg K): %.0f K; %s; trace%s%n", slices.size(), engine.coke(), capped, rise, counters(), trace);
        assertTrue(capped, "the cap binds");
        assertTrue(rise > 1000, "the gas would rise by more than 1 000 K");
        // K13: the wall reaches its floor within a few slices of the cap, then the island certifies again (item 4).
        long cleanAt = -1, againAt = -1;
        for (long i = 0; i < 40_000 && againAt < 0; i++) {
            engine.tick();
            if (cleanAt < 0 && engine.coke() <= Decoke.CLEAN) cleanAt = engine.rig.epoch[0];
            if (cleanAt > 0 && engine.certified()) againAt = engine.rig.epoch[0];
        }
        System.out.printf(Locale.ROOT, "CK2B_AIR_CLEAN coke %.6e kg/m2 at tick %d (the floor %.1e); certified again at tick %d; over-burn %.6e kg; %s%n", engine.coke(), cleanAt, Decoke.CLEAN, againAt, engine.integrity.cokeOverBurnKg(), counters());
        assertTrue(cleanAt > 0, "the wall is clean");
        assertTrue(engine.coke() >= 0 && engine.coke() <= Decoke.CLEAN, "never negative, at or below the floor");
        assertFalse(engine.reactions.burning(SIDE), "no longer burning");
        assertTrue(againAt > 0, "certified again once clean: " + engine.rig.coordinator.certificationRefusal(1));
    }

    @Test void aSaveAndLoadInTheBurnContinuesWithTheSameWall() {
        var engine = new Engine(line(gas(973.15, 3e5, .03, .97), 5e3));
        for (int i = 0; i < 2 * ElectricStores.CADENCE; i++) engine.tick();
        assertTrue(engine.integrity.set(SIDE, 0, 0, false, 0, LOAD));
        run(engine, 6 * ElectricStores.CADENCE);
        assertTrue(engine.reactions.burning(SIDE), "burning before the save");
        double atSave = engine.coke();
        var loaded = FluidCheckpointCodec.decode(FluidCheckpointCodec.encode(engine.rig.checkpoint(), key -> GAS), key -> GAS);
        var again = new Engine(null, engine.rig.epoch[0]);
        again.rig.load(loaded);
        assertTrue(again.integrity.set(SIDE, 0, 0, false, 0, engine.coke()), "the wall's coke is a fact, saved with the ledger");
        assertEquals(engine.coke(), again.coke(), 0);
        var heldBefore = engine.rig.stored(1).graph().reservoirs().getFirst().inventory().tags();
        var heldAfter = again.rig.stored(1).graph().reservoirs().getFirst().inventory().tags();
        assertEquals(heldBefore, heldAfter, "the accounts held come back");
        count();
        var a = run(engine, 10 * ElectricStores.CADENCE);
        var b = run(again, 10 * ElectricStores.CADENCE);
        System.out.printf(Locale.ROOT, "CK2B_LOAD coke at the save %.9e kg/m2; after 10 cadences: kept %.9e, loaded %.9e; terms kept %d of %d, loaded %d of %d (the first slices after a load wait for the screen); %s%n",
                atSave, a.isEmpty() ? Double.NaN : a.getLast().coke(), b.isEmpty() ? Double.NaN : b.getLast().coke(),
                a.stream().filter(s -> s.term() != null).count(), a.size(), b.stream().filter(s -> s.term() != null).count(), b.size(), counters());
        assertTrue(b.stream().anyMatch(s -> s.term() != null), "the loaded engine burns again");
        assertTrue(again.coke() < a.getFirst().coke() && again.coke() >= 0, "the loaded wall goes on falling");
    }
}
