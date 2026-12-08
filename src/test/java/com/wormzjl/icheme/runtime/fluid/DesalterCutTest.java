package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The desalter unit's save (batch 2026-11-26-desalter-unit, {@code DESALTER_UNIT_PLAN.md} gate 6; its line side from the
 * island cut of batch 2026-11-24-test-world-desalter): the small desalter of {@link DesalterOperationTest} (2 by 6 m, set
 * 1000 kPa). The cut's gates 1 to 5 moved to {@link DesalterOperationTest}'s gates 2 to 5 with the vessel's laws.
 */
class DesalterCutTest {
    /** The island that holds the port node of {@code nozzle} of desalter {@code id}. */
    static long island(EventPathWorld w, long id, DesalterCut.Nozzle nozzle) {
        Long island = w.registry.portOwner(DesalterCut.identity(id, nozzle, true));
        assertNotNull(island, "the port node " + nozzle + " is in an island");
        return island;
    }

    static PassiveIntervalSolver.Result last(EventPathWorld w, long island) {
        return w.coordinator.lastResult(island).orElseThrow();
    }

    /** The mass flow, kg/s, of the port valve at port node {@code node} over island {@code island}'s last slice. */
    static double planned(EventPathWorld w, long island, long node) {
        var r = last(w, island);
        var g = r.graph();
        for (int e = 0; e < g.pipes().size(); e++) {
            var p = g.pipes().get(e);
            if (!(p.control() instanceof FlowControl.ControlValve)) continue;
            if (g.reservoirs().get(p.first()).id() == node || g.reservoirs().get(p.second()).id() == node) return r.averageMassFlows()[e];
        }
        return Double.NaN;
    }

    /** Ticks {@code w} until the round of islands its one worker runs a job a tick is done (at most 10 ticks), then checks it keeps up. */
    static void keptUp(EventPathWorld w, String label) {
        for (int k = 0; k < 10 && w.coordinator.snapshots().stream().anyMatch(s -> w.ledger.onlineTick() - s.clock().committedTick() >= s.clock().cadenceTicks()); k++) w.tick();
        w.assertKeptUp(label);
        assertEquals(0, w.cut.clamped(), label + ": no account's clamp made moles");
    }

    /** Every holding of {@code b} equals {@code a}'s, bit for bit: each account and the contents, their moles, energy, solids and tags. */
    static void sameHoldings(DesalterUnit a, DesalterUnit b, String label) {
        var x = a.holdings();
        var y = b.holdings();
        assertEquals(x.size(), y.size(), label + ": holdings");
        for (int k = 0; k < x.size(); k++) {
            String what = label + ": " + (k < DesalterCut.Nozzle.values().length ? DesalterCut.Nozzle.values()[k].name() : "contents");
            assertArrayEquals(x.get(k).account().moles(), y.get(k).account().moles(), 0, what + " moles");
            assertEquals(x.get(k).account().energy(), y.get(k).account().energy(), 0, what + " energy");
            assertEquals(x.get(k).solids(), y.get(k).solids(), what + " solids");
            assertEquals(x.get(k).tags(), y.get(k).tags(), what + " tags");
        }
    }

    /** {@code b}'s cycle state equals {@code a}'s: its next cycle, its jobs, its interface sample and its logs. */
    static void sameState(DesalterUnit.State a, DesalterUnit.State b, String label) {
        assertNotNull(b, label + ": the cycle state is loaded");
        assertEquals(a.nextCycle(), b.nextCycle(), label + ": next cycle");
        assertEquals(a.sample(), b.sample(), label + ": interface sample");
        assertEquals(a.inForce() == null, b.inForce() == null, label + ": a table in force");
        var jobs = new java.util.ArrayList<DesalterUnit.Saved>();
        var again = new java.util.ArrayList<DesalterUnit.Saved>();
        if (a.inForce() != null) { jobs.add(a.inForce()); again.add(b.inForce()); }
        jobs.addAll(a.pending());
        again.addAll(b.pending());
        assertEquals(jobs.size(), again.size(), label + ": jobs");
        for (int k = 0; k < jobs.size(); k++) {
            var j = jobs.get(k);
            var q = again.get(k);
            assertEquals(j.tick(), q.tick(), label + ": job tick");
            assertEquals(j.applyAt(), q.applyAt(), label + ": job applies at");
            assertEquals(j.compounds(), q.compounds(), label + ": job list");
            assertArrayEquals(j.moles(), q.moles(), 0, label + ": job moles");
            assertEquals(j.energy(), q.energy(), 0, label + ": job energy");
            assertEquals(j.tags(), q.tags(), label + ": job tags");
            assertArrayEquals(new double[]{j.pressure(), j.temperatureGuess(), j.oilIn(), j.oilOut(), j.waterIn(), j.waterOut(), j.wash()},
                    new double[]{q.pressure(), q.temperatureGuess(), q.oilIn(), q.oilOut(), q.waterIn(), q.waterOut(), q.wash()}, 0, label + ": job inputs");
        }
        assertEquals(a.logs().size(), b.logs().size(), label + ": log entries");
        for (int k = 0; k < a.logs().size(); k++) {
            var e = a.logs().get(k);
            var f = b.logs().get(k);
            assertEquals(List.of(e.nozzle(), e.start(), e.end(), e.arrival(), e.energy(), e.mass()), List.of(f.nozzle(), f.start(), f.end(), f.arrival(), f.energy(), f.mass()), label + ": log entry " + k);
            assertArrayEquals(e.moles(), f.moles(), 0, label + ": log entry " + k + " moles");
        }
    }

    /**
     * Gate 6: the unit's accounts and contents are facts and its cycle state is state (format 56). A save carries both
     * exactly. A world loaded from it by route EXACT takes both back and runs on; by route FACTS (another state format) it
     * takes the facts back, starts its cycles again and runs on: no hold, the vessel full and the oil outlet at its flow.
     */
    @Test
    void theUnitSavesExactlyAndALoadedWorldRunsOnFromIt() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = DesalterOperationTest.desalter(w, .05, 14e5, 20, .05, 14e5);
        w.runTo(30000);
        long oilNode = DesalterCut.identity(id, DesalterCut.Nozzle.OIL, true);
        double oil = planned(w, island(w, id, DesalterCut.Nozzle.OIL), oilNode);
        double capacity = DesalterOperationTest.SMALL.fluidGeometry().capacity();
        // The store's save first: a save materialises any certified island (an outlet island certifies at a steady load), which
        // books its span on the unit's accounts.
        var store = FluidCheckpointStore.memory();
        store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(w.entries()), java.util.Optional.of(w.ledger.snapshot()), w.ledger.onlineTick(), key -> key.on(w.model)));
        var before = w.ledger.desalter(id);
        assertNotNull(before.state(), "the unit has its cycle state");
        var saved = FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(w.ledger.snapshot()), w.ledger.onlineTick(), k -> w.model);
        var after = saved.desalters().get(id);
        assertNotNull(after, "the save holds the desalter unit");
        sameHoldings(before, after, "round trip");
        sameState(before.state(), after.state(), "round trip");
        // The whole checkpoint through the store: loaded exactly, and (another state format) rebuilt from its facts.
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
            var restored = again.ledger.desalter(id);
            assertNotNull(restored, route + ": the unit is loaded");
            sameHoldings(before, restored, route);
            if (exact) sameState(before.state(), restored.state(), route);
            else assertNull(restored.state(), route + ": the cycle state is dropped");
            again.runTo(from + 6000);
            var reading = again.cut.operation().reading(id);
            assertNotNull(reading, route + ": the unit runs");
            assertNotNull(reading.volumes(), route + ": the unit has a table");
            double volume = reading.volumes()[0] + reading.volumes()[1] + reading.volumes()[2];
            double flow = planned(again, island(again, id, DesalterCut.Nozzle.OIL), oilNode);
            System.out.println("UNIT_LOAD route=" + route + " volume=" + volume + " capacity=" + capacity + " oilBefore=" + oil + " oilAfter=" + flow + " notices=" + reading.notices());
            assertTrue(again.held.isEmpty(), route + ": no hold: " + again.held);
            assertEquals(capacity, volume, .5, route + ": the vessel full");
            assertEquals(oil, flow, Math.abs(oil) * 1e-2, route + ": the oil outlet at its flow");
            keptUp(again, "a desalter unit loaded by route " + route);
            if (exact) {
                // The continuation: the world that saved, run on to the same tick, against the one loaded, bit for bit.
                w.runTo(again.ledger.onlineTick());
                // Both materialised to the same tick: the reads above materialised the loaded world's certified islands only.
                w.coordinator.snapshots();again.coordinator.snapshots();
                var a = w.ledger.desalter(id).contents();
                var b = again.ledger.desalter(id).contents();
                double moles = 0, scale = 0;
                for (int i = 0; i < a.account().moles().length; i++) { moles = Math.max(moles, Math.abs(a.account().moles()[i] - b.account().moles()[i])); scale = Math.max(scale, Math.abs(a.account().moles()[i])); }
                System.out.println("UNIT_CONTINUATION route=" + route + " ticks=" + (again.ledger.onlineTick() - from) + " moles=" + moles / scale + " energy=" + Math.abs(a.account().energy() - b.account().energy()) / Math.abs(a.account().energy()));
                assertTrue(again.ledger.onlineTick() - from >= 50L * DesalterOperation.CYCLE_TICKS, "over 50 cycles");
                sameHoldings(w.ledger.desalter(id), again.ledger.desalter(id), route + " continuation");
            }
        }
    }
}
