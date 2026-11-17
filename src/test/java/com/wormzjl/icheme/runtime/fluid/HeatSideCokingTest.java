package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.integrity.FoulingLaw;
import com.wormzjl.icheme.science.machine.Wear;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.SolidMaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Surface coking at a heat side (batch 2026-11-16-solute-reaction-system, WP4s): the reactions store the law's growth and
 * tag term at the side, the walls book the growth, the tag pass books the deposit in the tag ledger. One island (1): an
 * exchanger's tube side between a supply and a drain of the medium crude on the network model; its results are synthesized
 * at a stated speed, so nothing solves.
 */
class HeatSideCokingTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final List<Reaction> RECORDS = CATALOG.reactions();
    private static final Reaction.ThresholdDeposit LAW = (Reaction.ThresholdDeposit) SurfaceCoking.record(RECORDS).law();
    private static final PipeResistance.Geometry PASSAGE = HeatSides.tubePassage(1, 6);
    private static final long SIDE = 2, SUPPLY = 100, DRAIN = 101;
    private static final long PIPE = PhysicalFluidTopology.sideIdentity(SIDE);
    private final TagModel tags = MODEL.tagModel();
    private final double[] mw = MODEL.molecularWeights();

    // ---------------- fixtures ----------------

    private static PhysicalFluidTopology.Position at(int x) { return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, 0); }
    private static PhysicalFluidTopology.Port port(int x, PhysicalFluidTopology.ConnectionRole role) {
        return new PhysicalFluidTopology.Port(at(x), PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, role);
    }
    private static WorldTopologyLedger.Registration side() {
        var device = PhysicalFluidTopology.Device.builder(SIDE, at(-20), TopologyCompiler.Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, PASSAGE, new FlowControl.Passive())
                .ports(List.of(port(-20, PhysicalFluidTopology.ConnectionRole.INLET), port(-18, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                .heat(new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, 450, 99)).build();
        return new WorldTopologyLedger.Registration(device, FluidDeviceSpec.water(EventPathWorld.CATALOG), 0);
    }
    /** The medium crude (its preset's moles) at {@code kelvin} and 20 bar. */
    private static FluidThermodynamics.State crude(double kelvin) {
        var preset = FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        return MODEL.flashTP(kelvin, 20e5, preset.moleFractions().clone(), () -> {});
    }
    private static double[] moles(FluidThermodynamics.State state) { return new PassiveNetwork.Reservoir(0, 0, state).inventory().moles(); }
    private static double oilMass(FluidThermodynamics.State state) {
        var oil = FluidThermodynamics.phaseMoles(state, FluidThermodynamics.OIL);
        double m = 0;
        for (int c = 0; c < oil.length; c++) m += oil[c] * MODEL.molecularWeights()[c];
        return m;
    }
    /** {@code state}'s default contents with the asphaltenes scaled to {@code share} kg per kg of its oil liquid and no cores. */
    private TagSet contents(FluidThermodynamics.State state, double share) {
        var n = moles(state);
        var kg = tags.defaults(n).kg();
        int a = SurfaceCoking.index(tags, SurfaceCoking.ASPHALTENES), cores = SurfaceCoking.index(tags, SurfaceCoking.CORES);
        double now = SurfaceCoking.precursors(tags, TagSet.of(kg, mw.length), n, state, oilMass(state))[1];
        assertTrue(now > 0, "the medium crude's cuts carry asphaltenes");
        for (int c = 0; c < kg[a].length; c++) { kg[a][c] *= share / now; kg[cores][c] = 0; }
        return TagSet.of(kg, mw.length);
    }
    /** {@code state}'s contents of nothing at all. */
    private TagSet none() { return TagSet.of(new double[tags.tagCount()][mw.length], mw.length); }
    private static PassiveNetwork.Reservoir node(long id, FluidThermodynamics.State state, NodeKind kind, TagSet held) {
        var plain = new PassiveNetwork.Reservoir(id, 0, state, kind);
        return held == null ? plain : new PassiveNetwork.Reservoir(id, 0, state, kind, plain.inventory().withTags(held));
    }
    private static PassiveNetwork graph(FluidThermodynamics.State state, TagSet held) {
        return new PassiveNetwork(List.of(node(SUPPLY, state, NodeKind.GENERATOR, held), node(DRAIN, state, NodeKind.VOID, null)), List.of(new PassiveNetwork.Pipe(PIPE, 0, 1, PASSAGE)));
    }
    /** 5 s of {@code graph}'s supply's oil liquid through the side at {@code speed} m/s, with {@code solids} beside it. */
    private static PassiveIntervalSolver.Result flow(PassiveNetwork graph, double speed, SolidInventory solids) {
        var state = graph.reservoirs().getFirst().state();
        var oil = SurfaceCoking.oilLiquid(MODEL, state,MODEL.defaultParticles());
        double rate = oil.density() * speed * PASSAGE.area(), seconds = 5;
        var phases = new double[3][MODEL.componentCount()];
        var liquid = FluidThermodynamics.phaseMoles(state, FluidThermodynamics.OIL);
        for (int c = 0; c < liquid.length; c++) phases[0][c] = liquid[c] * rate * seconds / oil.mass();
        var transfer = new PipeTransfer(PIPE, new PipeTransfer.Stream(rate * seconds, phases, new double[3], solids), new PipeTransfer.Stream(0, new double[3][MODEL.componentCount()], new double[3]));
        return new PassiveIntervalSolver.Result(graph, seconds, new double[]{rate}, 1, 0, 0, List.of(), Map.of(), List.of(FlowControl.Mode.PASSIVE), new double[1], new double[]{rate}, List.of(transfer));
    }
    private static SolidInventory sand(double kg) {
        return new SolidInventory(List.of(new SolidInventory.Population(new SolidMaterialCatalog.SolidMaterial("icheme:sand", "1", 2600, 800), new ParticleSize(".0001"), kg)));
    }

    private static final class Host implements Integrity.Host {
        public boolean close(long id) { return true; }
        public boolean open(long id) { return true; }
        public void release(long id) {}
        public double corrosiveAir(PhysicalFluidTopology.Position at) { return 0; }
        public com.wormzjl.icheme.science.integrity.CorrosionStandard standard(List<String> compounds) { return FluidWorldAuthority.corrosionStandards(CATALOG, MODEL).apply(compounds); }
    }

    /** The world: the side in island 1, the walls and the reactions on one coordinator, the walls reading the reactions' growth. */
    private static final class Rig {
        final long[] epoch = {0};
        final IslandCoordinator coordinator;
        final Integrity integrity;
        final Reactions reactions;
        Integrity.Settings settings = Integrity.Settings.DEFAULT;

        Rig(PassiveNetwork graph) {
            coordinator = new IslandCoordinator(new IslandCoordinator.Dispatcher() {
                public int availableWorkers() { return 0; }
                public long nextRequestId() { return 1; }
                public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) { throw new AssertionError("nothing dispatches here"); }
                public void cancel(long request) { throw new AssertionError("nothing dispatches here"); }
            }, changed -> {}, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, 100, CertificatePolicy.defaults()).withTime(SimulationTime.of(1)), () -> epoch[0]);
            var empty = WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG);
            var active = new LinkedHashMap<Long, WorldTopologyLedger.Registration>(Map.of(SIDE, side()));
            var ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
            coordinator.register(new IslandCoordinator.Snapshot(1, 0, graph, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), MODEL);
            java.util.function.LongFunction<Long> owner = id -> active.containsKey(id) ? 1L : null;
            var health = new MachineHealth(ledger, owner, coordinator, id -> false, id -> null, () -> new Wear.Settings(true, 1, 1));
            integrity = new Integrity(ledger, owner, coordinator, health, () -> settings, new Host());
            reactions = new Reactions(ledger, owner, coordinator, RECORDS, () -> settings);
            integrity.deposits(reactions::depositRate);
        }

        /** Island 1 commits {@code result} over {@code ticks} online ticks ending now; the walls' and the reactions' cadence run. */
        void book(PassiveIntervalSolver.Result result, long ticks) {
            epoch[0] += ticks;
            integrity.booked(1, epoch[0] - ticks, epoch[0], result);
            reactions.booked(1, epoch[0] - ticks, epoch[0], result);
            integrity.cadence();
            reactions.cadence();
        }

        TagPlan.Term term() {
            var terms = reactions.plan(1).pipe(PIPE);
            return terms.isEmpty() ? null : terms.getFirst();
        }
    }
    /** Online ticks of {@code hours} process hours at time factor 1. */
    private static long ticks(double hours) { return Math.round(hours * 3600 / SimulationTime.of(1).seconds(1)); }

    // ---------------- the cases ----------------

    // 1. Medium crude through a side at 623.15 K and 1 m/s: 0.0001 m²K/W after 100 process hours; the mass exact.
    @Test void aHotCrudeSideGrowsItsDepositAndTheLedgerBooksItsMass() {
        var state = crude(623.15);
        var graph = graph(state, contents(state, .04));
        var rig = new Rig(graph);
        var result = flow(graph, 1, SolidInventory.EMPTY);
        rig.book(result, 100);
        var term = rig.term();
        assertNotNull(term, "a coking term at the side");
        double rate = rig.reactions.depositRate(SIDE);
        assertTrue(term.coefficient() > 0 && term.coefficient() < 1 && term.deposit() > 0 && term.deposit() < 1, "X and d: " + term);
        rig.book(result, ticks(100));
        double rf = rig.integrity.fouling(SIDE);
        System.out.println("WP4S_SIDE X " + term.coefficient() + ", d " + term.deposit() + ", net rate " + rate + " m2K/W per s, deposit after 100 h " + rf);
        assertEquals(1e-4, rf, 2e-6, "0.0001 m2K/W after 100 process hours (rate " + rate + ")");

        // The tag pass over the 5 s interval: the deposit boundary at the pipe and the fines.
        var applied = TagTransport.apply(tags, graph, result, rig.reactions.plan(1));
        int asphaltenes = SurfaceCoking.index(tags, SurfaceCoking.ASPHALTENES), fines = SurfaceCoking.index(tags, "coke_fines");
        double deposit = 0, entered = 0, left = 0, finesIn = 0, finesOut = 0;
        for (var b : applied.tagBoundaries()) {
            if (b.kind() == ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT) { assertEquals(PIPE, b.nodeId()); deposit += b.kg().total(asphaltenes); assertEquals(0, b.kg().total(fines)); continue; }
            if (b.direction() > 0) { entered += b.kg().total(asphaltenes); finesIn += b.kg().total(fines); }
            else { left += b.kg().total(asphaltenes); finesOut += b.kg().total(fines); }
        }
        double lost = entered - left - deposit, made = finesOut - finesIn;
        double wall = SurfaceCoking.wall(PASSAGE_PIPE), expected = rate * FoulingLaw.DEPOSIT_CONDUCTIVITY * FoulingLaw.DEPOSIT_DENSITY * wall * result.advancedSeconds();
        System.out.println("WP4S_MASS deposit " + deposit + " kg, rate x k_d rho_d A x s " + expected + " kg, fines " + made + " kg, asphaltenes entered " + entered + ", left " + left + " kg");
        assertEquals(expected, deposit, .02 * expected, "the ledger's deposit is the wall's");
        assertEquals(entered - left, made + deposit, 1e-12 * entered, "asphaltenes lost = fines + deposit");
        assertTrue(lost >= 0);
    }
    private static final PassiveNetwork.Pipe PASSAGE_PIPE = new PassiveNetwork.Pipe(PIPE, 0, 1, PASSAGE);

    // 2. A fast cold side, above the threshold speed: all fines, no growth.
    @Test void aFastSideAboveTheThresholdMakesFinesAndNoDeposit() {
        var state = crude(503.15);
        var oil = SurfaceCoking.oilLiquid(MODEL, state,MODEL.defaultParticles());
        double speed = 6;
        var terms = LAW.terms(oil.density(), speed, oil.viscosity(), oil.heatCapacity(), oil.conductivity(), oil.temperature());
        assertTrue(terms.removal() > terms.formation(), "above the threshold at " + speed + " m/s: " + terms);
        var graph = graph(state, contents(state, .04));
        var rig = new Rig(graph);
        var result = flow(graph, speed, SolidInventory.EMPTY);
        rig.book(result, 100);
        var term = rig.term();
        assertNotNull(term);
        assertTrue(term.coefficient() > 0, "X above 0");
        assertEquals(0, term.deposit(), "d 0");
        assertEquals(0, rig.reactions.depositRate(SIDE));
        rig.book(result, ticks(100));
        assertEquals(0, rig.integrity.fouling(SIDE), "no growth");
    }

    // 3. A distillate side and a side below the window: no term, no growth; the particulate part still grows with solids.
    @Test void aDistillateOrACoolSideHasNoTermAndSolidsStillFoulIt() {
        for (var state : List.of(crude(623.15), crude(450))) {
            // At 623.15 K an oil that holds none of the precursors (a distillate's contents); at 450 K the medium crude.
            var graph = graph(state, state.temperature() < 473 ? contents(state, .04) : none());
            var rig = new Rig(graph);
            var result = flow(graph, 1, SolidInventory.EMPTY);
            rig.book(result, 100);
            assertNull(rig.term(), state.temperature() + " K: no term");
            assertEquals(0, rig.reactions.depositRate(SIDE));
            rig.book(result, ticks(100));
            assertEquals(0, rig.integrity.fouling(SIDE), state.temperature() + " K: no growth");
            // With 1 % of sand by mass the particulate part grows as before.
            var sandy = flow(graph, 1, sand(.01 * result.pipeTransfers().getFirst().forward().massKg()));
            rig.book(sandy, 100);
            rig.book(sandy, ticks(100));
            assertTrue(rig.integrity.fouling(SIDE) > 0, state.temperature() + " K: the particulate part grows");
        }
    }

    // 4. Fouling off: no term and no rate.
    @Test void foulingOffGivesNoTerm() {
        var state = crude(623.15);
        var graph = graph(state, contents(state, .04));
        var rig = new Rig(graph);
        rig.settings = new Integrity.Settings(true, 500, true, true, false, 500);
        rig.book(flow(graph, 1, SolidInventory.EMPTY), 100);
        assertNull(rig.term());
        assertEquals(0, rig.reactions.depositRate(SIDE));
    }

    // 6. WPK-1: a static-path oil side (no own contents) over 20 bookings keeps today's resistance, scale and coke apart.
    @Test void aStaticPathOilSideKeepsTodaysResistanceOverTwentyBookings() {
        var state = crude(623.15);
        var graph = graph(state, null);
        var rig = new Rig(graph);
        var result = flow(graph, 1, SolidInventory.EMPTY);
        rig.book(result, 100);
        assertNull(rig.term(), "the static path has no term");
        assertTrue(rig.reactions.depositRate(SIDE) > 0);
        for (int k = 0; k < 20; k++) rig.book(result, ticks(25));
        double rf = rig.integrity.fouling(SIDE);
        System.out.printf(java.util.Locale.ROOT, "WPK1_STATIC resistance after 20 bookings %.17g m2K/W, rate %.17g%n", rf, rig.reactions.depositRate(SIDE));
        assertEquals(STATIC_PIN, rf, 1e-12 * STATIC_PIN, "today's resistance");
    }
    private static final double STATIC_PIN = 0.00053177068498669600; // the branch tip 6c884707e, before WPK-1

    // 5. The deposit never shrinks when the crude changes to a distillate.
    @Test void theDepositNeverShrinksWhenTheOilTurnsClean() {
        var state = crude(623.15);
        var graph = graph(state, contents(state, .04));
        var rig = new Rig(graph);
        var result = flow(graph, 1, SolidInventory.EMPTY);
        rig.book(result, 100);
        rig.book(result, ticks(100));
        assertTrue(rig.integrity.fouling(SIDE) > 0);
        var clean = graph(state, none());
        var cleanFlow = flow(clean, 1, SolidInventory.EMPTY);
        // The first booking after the change covers process time before it, at the old contents' rate.
        rig.book(cleanFlow, 100);
        double rf = rig.integrity.fouling(SIDE);
        rig.book(cleanFlow, ticks(500));
        assertEquals(rf, rig.integrity.fouling(SIDE), 1e-18, "the deposit stays");
    }
}
