package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The boiler unit's line side and save (steam generation batch, plan section 3.3 and 8a WP3): {@link BoilerOperationTest}'s
 * 1 m³ rig. A boiler with no safety valve runs; a valve fitted at its default stands at 1.1 times the drum set and the boiler
 * runs on under it; a drum set at or above the valve's is refused; the unit saves exactly and a loaded world runs on from it
 * by both routes ({@link DesalterCutTest}'s gate 6).
 */
class BoilerCutTest {
    /** A safety valve fitted on the drum's top as {@code Placement.reliefValve} fits it, at its default set; returns that set. */
    static double fit(BoilerOperationTest.Rig rig) {
        var w = rig.w;
        var record = w.registry.registrations().get(rig.id);
        var ports = new ArrayList<>(record.device().ports());
        ports.add(new PhysicalFluidTopology.Port(record.device().position(), PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.VAPOR, PhysicalFluidTopology.ConnectionRole.RELIEF));
        double set = Placement.fittedRelief(record.spec());
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.id, new WorldTopologyLedger.Registration(
                record.device().withPlacement(record.device().position(), ports), record.spec().withRelief(set, null), record.revision() + 1))), w.ledger.nextIdentity(), null);
        var p = record.device().position();
        w.place(p.x(), p.y() + 1, p.z(), Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(p.x(), p.y() + 2, p.z(), Kind.VOID, PhysicalFluidTopology.Direction.NORTH,
                new FluidDeviceSpec(1, 298.15, 101325, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition()), .05);
        return set;
    }

    /** Edits the rig's boiler facts to a drum set of {@code set} Pa. */
    static void drumSet(BoilerOperationTest.Rig rig, double set) {
        var w = rig.w;
        var record = w.registry.registrations().get(rig.id);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.id, new WorldTopologyLedger.Registration(record.device(),
                record.spec().withBoiler(record.spec().boiler().withSet(set)), record.revision() + 1))), w.ledger.nextIdentity(), null);
    }

    /**
     * A boiler with no valve sends steam at its outlet, its set less 0.2 bar. A valve fitted at its default stands at 1.1 times the drum
     * set; the boiler runs on under it, the drum below the valve's set and nothing on the valve's outlet. A drum set at or
     * above the valve's is refused: a notice, and the boiler takes no feed. No hold throughout.
     */
    @Test
    void aSafetyValveStandsAboveTheDrumSetAndRefusesASetAtOrAboveIt() {
        var w0 = new EventPathWorld();
        double cap = BoilerOperationTest.capacity(w0);
        var rig = BoilerOperationTest.rig(BoilerOperationTest.SMALL, .8 * cap, Set.of(), true, BoilerOperationTest.TDS, 2000e-6);
        var w = rig.w;
        w.runTo(3000);
        var free = rig.reading();
        System.out.println("BOILER_VALVE none " + BoilerOperationTest.line(rig));
        assertTrue(free.steam() > 0 && free.notices().isEmpty(), "a boiler with no valve runs: " + free.notices());
        double set = fit(rig);
        assertEquals(Math.ceil(1.1 * BoilerOperationTest.SET / 1000) * 1000, set, 0, "the default valve at 1.1 times the drum set");
        w.runTo(6000);
        var fitted = rig.reading();
        System.out.println("BOILER_VALVE fitted set=" + set + " " + BoilerOperationTest.line(rig));
        assertEquals(set, w.registry.registrations().get(rig.id).spec().relief(), 0, "the valve stays fitted");
        assertTrue(fitted.steam() > 0 && fitted.pressure() < set, "the boiler runs on under the valve: " + fitted.pressure());
        assertTrue(fitted.notices().isEmpty(), "no notice: " + fitted.notices());
        drumSet(rig, set);
        w.runTo(9000);
        var refused = rig.reading();
        System.out.println("BOILER_VALVE refused " + BoilerOperationTest.line(rig));
        assertTrue(refused.notices().stream().anyMatch(s -> s.startsWith(BoilerOperation.SET_REFUSED)), "the set is refused: " + refused.notices());
        assertEquals(0, w.boilers.operation().inletPlan(rig.id, BoilerCut.Nozzle.FEEDWATER), "a refused boiler takes no feed");
        BoilerOperationTest.sound(rig, "a safety valve");
    }

    static void sameHoldings(BoilerUnit a, BoilerUnit b, String label) {
        var x = a.holdings();
        var y = b.holdings();
        assertEquals(x.size(), y.size(), label + ": holdings");
        for (int k = 0; k < x.size(); k++) {
            String what = label + ": " + (k < BoilerCut.Nozzle.values().length ? BoilerCut.Nozzle.values()[k].name() : "contents");
            assertArrayEquals(x.get(k).account().moles(), y.get(k).account().moles(), 0, what + " moles");
            assertEquals(x.get(k).account().energy(), y.get(k).account().energy(), 0, what + " energy");
            assertEquals(x.get(k).solids(), y.get(k).solids(), what + " solids");
            assertEquals(x.get(k).tags(), y.get(k).tags(), what + " tags");
        }
        assertEquals(a.scaleKg(), b.scaleKg(), 0, label + ": scale");
        assertEquals(a.heatLeft(), b.heatLeft(), 0, label + ": heat left");
    }

    static void sameState(BoilerUnit.State a, BoilerUnit.State b, String label) {
        assertNotNull(b, label + ": the cycle state is loaded");
        assertEquals(a.nextCycle(), b.nextCycle(), label + ": next cycle");
        assertEquals(a.level(), b.level(), label + ": level sample");
        assertEquals(a.salts(), b.salts(), label + ": salts sample");
        assertArrayEquals(new double[]{a.feed(), a.firing(), a.fuel(), a.out(), a.in()}, new double[]{b.feed(), b.firing(), b.fuel(), b.out(), b.in()}, 0, label + ": plans");
        assertEquals(a.logs().size(), b.logs().size(), label + ": log entries");
        for (int k = 0; k < a.logs().size(); k++) {
            var e = a.logs().get(k);
            var f = b.logs().get(k);
            assertEquals(List.of(e.nozzle(), e.start(), e.end(), e.arrival(), e.energy(), e.mass()), List.of(f.nozzle(), f.start(), f.end(), f.arrival(), f.energy(), f.mass()), label + ": log entry " + k);
            assertArrayEquals(e.moles(), f.moles(), 0, label + ": log entry " + k + " moles");
            assertEquals(e.solids(), f.solids(), label + ": log entry " + k + " solids");
            assertEquals(e.tags(), f.tags(), label + ": log entry " + k + " tags");
        }
    }

    /**
     * The unit's accounts, contents and scale are facts and its cycle state is state (format 57). A save carries both exactly.
     * A world loaded from it by route EXACT takes both back and runs on, bit for bit with the world that saved (an island's
     * certification streak is saved, so the steady feed island certifies at the same tick in both); by route FACTS
     * (another state format) it takes the facts back, starts its cycles again and runs on: no hold, steam at its flow.
     */
    @Test
    void theUnitSavesExactlyAndALoadedWorldRunsOnFromIt() {
        var w0 = new EventPathWorld();
        double cap = BoilerOperationTest.capacity(w0);
        var rig = BoilerOperationTest.rig(BoilerOperationTest.SMALL, .8 * cap, Set.of(), true, BoilerOperationTest.TDS, 2000e-6);
        var w = rig.w;
        long id = rig.id;
        w.runTo(4000);
        double steam = BoilerOperationTest.flow(rig);
        // The store's save first: a save materialises any certified island, which books its span on the unit's accounts.
        var store = FluidCheckpointStore.memory();
        store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(w.entries()), java.util.Optional.of(w.ledger.snapshot()), w.ledger.onlineTick(), key -> key.on(w.model)));
        var before = w.ledger.boiler(id);
        assertNotNull(before.state(), "the unit has its cycle state");
        assertTrue(before.scaleKg() > 0, "the unit holds scale");
        var saved = FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(w.ledger.snapshot()), w.ledger.onlineTick(), k -> w.model);
        var after = saved.boilers().get(id);
        assertNotNull(after, "the save holds the boiler unit");
        sameHoldings(before, after, "round trip");
        sameState(before.state(), after.state(), "round trip");
        assertEquals(w.registry.registrations().get(id).spec(), saved.active().get(id).spec(), "the boiler facts round trip");
        var image = store.image();
        var core = image.core().copy();
        core.putInt("StateFormat", FluidCheckpointCodec.VERSION + 1);
        CheckpointImages.reseal(core);
        long from = w.ledger.onlineTick();
        for (var shown : List.of(image, new FluidCheckpointCodec.Image(core, image.packs()))) {
            var loaded = FluidCheckpointStore.memory(shown).load(shown.core(), key -> key.on(w.model), EventPathWorld.CATALOG);
            String route = loaded.route().name();
            boolean exact = shown == image;
            assertEquals(exact ? FluidCheckpointStore.Route.EXACT : FluidCheckpointStore.Route.FACTS, loaded.route(), loaded.reason());
            var again = new EventPathWorld(1, loaded.world().orElseThrow(), loaded.checkpoint().islands());
            again.boilers();
            var restored = again.ledger.boiler(id);
            assertNotNull(restored, route + ": the unit is loaded");
            sameHoldings(before, restored, route);
            if (exact) sameState(before.state(), restored.state(), route);
            else assertNull(restored.state(), route + ": the cycle state is dropped");
            again.runTo(from + 3000);
            var reading = again.boilers.operation().reading(id);
            assertNotNull(reading, route + ": the unit runs");
            double flow = BoilerOperationTest.flow(new BoilerOperationTest.Rig(again, id, rig.valve));
            System.out.println("BOILER_LOAD route=" + route + " steamBefore=" + steam + " steamAfter=" + flow + " P=" + reading.pressure() + " notices=" + reading.notices());
            assertTrue(again.held.isEmpty(), route + ": no hold: " + again.held);
            assertEquals(steam, flow, Math.abs(steam) * 2e-2, route + ": the steam at its flow");
            assertEquals(0, again.boilers.overdrawn(), route + ": no account overdrawn");
            assertEquals(0, again.boilers.clamped(), route + ": no clamp");
            if (exact) {
                w.runTo(again.ledger.onlineTick());
                assertTrue(again.ledger.onlineTick() - from >= 30L * BoilerOperation.CYCLE_TICKS, "over 30 cycles");
                sameHoldings(w.ledger.boiler(id), again.ledger.boiler(id), route + " continuation");
            }
        }
    }

    /**
     * Batch 2026-12-10-test-world-utilities, WP1 step 1: a fill's port under a target far above what its line carries. A cut
     * unit's inlet is a void whose boundary valve the port plan regulates to its target ({@code PortPlan}). Asked 1000 kg/s,
     * and in a second world 2000 kg/s, of a 0.05 m line from a 20 bar supply into a void at 11.22 bar (a drum's
     * {@code P_high}), the valve opens fully: no hold, the valve open, the flow above 0 and far below the target and the same
     * at both targets, and every interval's boundary bookings (the empty line's {@code MINT} with them) close on the line's
     * inventory, water and energy.
     */
    @Test
    void aFillPortAskedFarMoreThanItsLineCarriesOpensFully() {
        double[] flows = new double[2];
        for (int k = 0; k < 2; k++) {
            double target = 1000 * (k + 1);
            var w = new EventPathWorld();
            w.runTo(20);
            var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 0, 64, 0).withLane(PhysicalFluidTopology.PORT_LANE);
            long port = w.ledger.nextIdentity();
            double[] water = FluidDeviceSpec.water(EventPathWorld.CATALOG).composition();
            var device = PhysicalFluidTopology.Device.builder(port, at, Kind.VOID, PhysicalFluidTopology.Direction.EAST,
                            new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(1, .05, com.wormzjl.icheme.science.fluid.network.PipeResistance.DEFAULT_ROUGHNESS_METRES, 0),
                            com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve.converter())
                    .ports(List.of(new PhysicalFluidTopology.Port(at, PhysicalFluidTopology.Direction.EAST, PassiveNetwork.PhasePort.BULK))).build();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(port, new WorldTopologyLedger.Registration(device, new FluidDeviceSpec(1, 378.15, 11.22e5, water), 0))), port + 1, null);
            w.place(1, 64, 0, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .05);
            w.place(2, 64, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.EAST, new FluidDeviceSpec(1, 378.15, 20e5, water), .05);
            double[] worst = new double[2];
            int[] intervals = new int[1];
            w.coordinator.ports(IslandCoordinator.Ports.both(w.cut, new IslandCoordinator.Ports() {
                public boolean ready(long island, PassiveNetwork graph, long start) {return true;}

                public java.util.Map<Long, com.wormzjl.icheme.science.fluid.network.PortPlan> plans(long island, PassiveNetwork graph, IslandClock.Slice slice) {
                    for (var node : graph.reservoirs())
                        if (node.id() == port) return java.util.Map.of(port, new com.wormzjl.icheme.science.fluid.network.PortPlan(port, port, target, 0, null));
                    return java.util.Map.of();
                }

                public void booked(long island, PassiveNetwork graph, long start, long end, com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Result result) {
                    if (graph.reservoirs().stream().noneMatch(r -> r.id() == port)) return;
                    // The interval's closure: the line's inventory (every node but the fixed ones) changes by the boundaries' sum.
                    var mw = w.coordinator.model(island).molecularWeights();
                    double moved = 0, through = 0, joule = 0, joules = 0;
                    for (var b : result.boundaries()) {
                        var n = b.moles();
                        for (int i = 0; i < n.length; i++) {moved += n[i] * mw[i];through += Math.abs(n[i] * mw[i]);}
                        joule += b.totalEnergyJoule();
                        joules += Math.abs(b.totalEnergyJoule());
                    }
                    double before = 0, after = 0, eBefore = 0, eAfter = 0;
                    for (var r : graph.reservoirs()) if (r.kind() != PassiveNetwork.NodeKind.GENERATOR && r.kind() != PassiveNetwork.NodeKind.VOID) {
                        for (int i = 0; i < mw.length; i++) before += r.inventory().moles()[i] * mw[i];
                        eBefore += r.inventory().internalEnergy();
                    }
                    for (var r : result.graph().reservoirs()) if (r.kind() != PassiveNetwork.NodeKind.GENERATOR && r.kind() != PassiveNetwork.NodeKind.VOID) {
                        for (int i = 0; i < mw.length; i++) after += r.inventory().moles()[i] * mw[i];
                        eAfter += r.inventory().internalEnergy();
                    }
                    worst[0] = Math.max(worst[0], Math.abs(after - before - moved) / Math.max(through, 1e-3));
                    worst[1] = Math.max(worst[1], Math.abs(eAfter - eBefore - joule) / Math.max(joules, 1));
                    intervals[0]++;
                }
            }));
            w.runTo(3000);
            Long island = w.registry.owner(port);
            assertNotNull(island, "the port's island");
            var last = w.coordinator.observe(island).lastResult().orElseThrow();
            var pipes = last.graph().pipes();
            int valve = -1;
            for (int e = 0; e < pipes.size(); e++)
                if (pipes.get(e).control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve v
                        && com.wormzjl.icheme.science.fluid.network.PortPlan.COLUMN_SENSOR.equals(v.sensor())) valve = e;
            assertTrue(valve >= 0, "the port's valve carries the plan");
            flows[k] = Math.abs(last.averageMassFlows()[valve]);
            var mode = last.endpointModes().get(valve);
            System.out.printf(java.util.Locale.ROOT, "FILL_PORT asked=%.0f flow=%.4f mode=%s intervals=%d water=%.3e energy=%.3e status=%s%n",
                    target, flows[k], mode, intervals[0], worst[0], worst[1], w.coordinator.observe(island).status());
            w.assertKeptUp("a fill port asked " + target + " kg/s");
            assertEquals(com.wormzjl.icheme.science.fluid.network.FlowControl.Mode.VALVE_OPEN, mode, "the valve stands fully open");
            assertTrue(flows[k] > 1 && flows[k] < .5 * target, "the line carries what it can, far below the target: " + flows[k]);
            assertTrue(intervals[0] > 0 && worst[0] <= 1e-9, "the water closes: " + worst[0]);
            assertTrue(worst[1] <= 1e-9, "the energy closes: " + worst[1]);
        }
        assertEquals(flows[0], flows[1], 1e-3 * flows[0], "the flow does not follow the target");
    }
}
