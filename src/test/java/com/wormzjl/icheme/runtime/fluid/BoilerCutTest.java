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
     * A boiler with no valve sends steam at its delivery pressure. A valve fitted at its default stands at 1.1 times the drum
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
     * A world loaded from it by route EXACT takes both back and runs on with the world that saved (its drum within 1e-4: an
     * island's certification evidence is not saved); by route FACTS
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
                // Not bit for bit: an island's certification evidence (its stationary streak) is not saved, so the steady feed
                // island certifies in the world that saved (48 ticks after the save) and not at that tick in the loaded one, and
                // a certificate's replay books its interval again where the loaded world solves. The drum stays within 1e-4.
                var a = w.ledger.boiler(id).contents().account();
                var b = again.ledger.boiler(id).contents().account();
                int iw = w.model.components().indexOf("Water");
                System.out.println("BOILER_CONTINUATION water=" + Math.abs(a.moles()[iw] / b.moles()[iw] - 1) + " energy=" + Math.abs(a.energy() / b.energy() - 1)
                        + " scale=" + w.ledger.boiler(id).scaleKg() + "/" + again.ledger.boiler(id).scaleKg());
                assertEquals(a.moles()[iw], b.moles()[iw], 1e-4 * a.moles()[iw], route + " continuation: the drum's water");
                assertEquals(a.energy(), b.energy(), 1e-4 * Math.abs(a.energy()), route + " continuation: the drum's energy");
                assertEquals(w.ledger.boiler(id).scaleKg(), again.ledger.boiler(id).scaleKg(), 1e-3 * w.ledger.boiler(id).scaleKg(), route + " continuation: the scale");
            }
        }
    }
}
