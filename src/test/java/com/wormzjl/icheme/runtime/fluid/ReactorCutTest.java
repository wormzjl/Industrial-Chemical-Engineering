package com.wormzjl.icheme.runtime.fluid;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The trickle-bed reactor's registration, save and load (batch 2026-12-11-catalyst-trickle-bed, W2.1, W2.3, W2.8, W2.9), on
 * {@link ReactorWorldClosureTest}'s pilot rig.
 */
class ReactorCutTest {
    /** The rig at a steady cycle with its inlet ports stepped up 0.2 bar by an edit of its facts (a step is a registration revision). */
    static ReactorWorldClosureTest.Rig stepped() {
        var rig = ReactorWorldClosureTest.rig(true, 150);
        var w = rig.w();
        w.runTo(3000);
        var r = w.registry.registrations().get(rig.id());
        var x = r.spec().reactor();
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.id(), new WorldTopologyLedger.Registration(r.device(), r.spec().withReactor(x.withSteps(ReactorCut.STEP, ReactorCut.STEP)), r.revision() + 1))),
                w.ledger.nextIdentity(), null);
        w.runTo(w.ledger.onlineTick() + 5L * ReactorOperation.CYCLE_TICKS);
        return rig;
    }

    /** The cycle bookings (a take or a credit at one tick) of {@code logs} after {@code from}, by nozzle and tick. */
    static void collect(List<ReactorUnit.Entry> logs, long from, Map<String, Double> into) {
        for (var e : logs) if (e.start() == e.end() && e.end() > from) into.put(e.nozzle() + "@" + e.end(), e.mass());
    }

    static void sameUnit(ReactorUnit a, ReactorUnit b, String label) {
        assertNotNull(b, label + ": the unit");
        for (var n : ReactorCut.Nozzle.values()) {
            assertArrayEquals(a.accounts().get(n.ordinal()).account().moles(), b.accounts().get(n.ordinal()).account().moles(), label + ": " + n + "'s moles");
            assertEquals(a.accounts().get(n.ordinal()).account().energy(), b.accounts().get(n.ordinal()).account().energy(), label + ": " + n + "'s energy");
        }
        for (int z = 0; z < a.zones().size(); z++) {
            assertSame(a.zones().get(z).design(), b.zones().get(z).design(), label + ": zone " + z + "'s design is the one shared instance");
            assertEquals(a.zones().get(z), b.zones().get(z), label + ": zone " + z);
        }
    }

    /**
     * A save carries the reactor whole: its facts (accounts, zones with the one shared design, its registration's steps and
     * sets) and its cycle state (state format 58), bit for bit. Loaded exactly, the world runs on: over 30 more cycles every
     * cycle's take of each inlet and credit of the effluent is the same mass in both worlds, to 1e-12 (measured: the saved
     * run's inlet islands stood certified at the save and replay their certificate, the loaded ones solve their first slice,
     * and those slices' bookings differ in the last bit; the reactor adds no difference of its own). Loaded from the facts alone (a state of another format), the cycle state
     * is dropped and rebuilt: the reactor's four lines get their islands, it asks its table again and converts, with no hold.
     * The store's save comes first, as {@code FluidWorldAuthority.capture}'s: it materialises any certified island, which books
     * its span on the unit's accounts.
     */
    @Test
    void aSaveCarriesTheReactorExactlyAndItsFactsRebuildIt() {
        var rig = stepped();
        var w = rig.w();
        long id = rig.id();
        var x = w.registry.registrations().get(id).spec().reactor();
        assertEquals(ReactorCut.STEP, x.inletStep(), "the step stands");
        var store = FluidCheckpointStore.memory();
        store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(w.entries()), java.util.Optional.of(w.ledger.snapshot()), w.ledger.onlineTick(), key -> key.on(w.model)));
        var before = w.ledger.reactor(id);
        assertNotNull(before.state(), "the unit has its cycle state");
        var saved = FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(w.ledger.snapshot()), w.ledger.onlineTick(), k -> w.model);
        sameUnit(before, saved.reactors().get(id), "round trip");
        assertEquals(before.state().nextCycle(), saved.reactors().get(id).state().nextCycle(), "round trip: the next cycle");
        assertEquals(before.state().logs(), saved.reactors().get(id).state().logs(), "round trip: the logs");
        assertEquals(before.state().pending().size(), saved.reactors().get(id).state().pending().size(), "round trip: the tables in flight");
        assertEquals(w.registry.registrations().get(id).spec(), saved.active().get(id).spec(), "the reactor's facts round trip");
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
            again.reactors();
            var restored = again.ledger.reactor(id);
            sameUnit(before, restored, route);
            if (exact) assertEquals(before.state().logs(), restored.state().logs(), route + ": the logs");
            else assertNull(restored.state(), route + ": the cycle state is dropped");
            // The cycles' takes and credits (a cycle's booking is at one tick), collected tick by tick: a loaded world may run a
            // cycle some ticks after the saved one did (its islands reach the cycle tick on their own clocks), never otherwise.
            var cycles = new TreeMap<String, Double>();
            var cyclesAgain = new TreeMap<String, Double>();
            while (again.ledger.onlineTick() < from + 30L * ReactorOperation.CYCLE_TICKS) {
                if (exact) {
                    w.tick();
                    collect(w.reactors.logs(id), from, cycles);
                }
                again.tick();
                collect(again.reactors.logs(id), from, cyclesAgain);
            }
            for (var n : ReactorCut.Nozzle.values()) assertNotNull(again.registry.portOwner(ReactorCut.identity(id, n, true)), route + ": " + n + "'s line has its island");
            var shownAgain = again.reactors.operation().shown(id);
            assertNotNull(shownAgain, route + ": it cycles");
            assertTrue(shownAgain.converting(), route + ": it converts: " + shownAgain);
            assertTrue(again.held.isEmpty(), route + ": no hold: " + again.held);
            assertEquals(0, again.reactors.overdrawn(), route + ": no account overdrawn");
            assertEquals(0, again.reactors.ahead(), route + ": no composition read ahead of a booking");
            if (exact) {
                int same = 0;
                for (var e : cycles.entrySet())
                    if (cyclesAgain.containsKey(e.getKey())) {
                        assertEquals(e.getValue(), cyclesAgain.get(e.getKey()), 1e-12 * e.getValue(), route + " continuation: the cycle booking " + e.getKey());
                        same++;
                    }
                assertTrue(same >= 4 * 25, route + " continuation: 25 cycles' four bookings compared, got " + same);
            }
        }
        ReactorWorldClosureTest.sound(rig, "saved");
    }

    /**
     * The port steps on a ramp (plan T10): the feed valve raised from 0.5 to 5 kg/s by 0.5 kg/s every ten cycles (the drop passes 20 kPa, one step, near 3 kg/s). The bed's
     * drop grows with the flow; the inlet ports move in 0.2 bar steps, each a registration revision (a recompile of the four
     * lines), and only when the drop leaves its step by more than one step (half a step's hysteresis past the rounding). The
     * edits are counted against the steps the drop crossed: at most one an edit, never back and forth, with no hold.
     */
    @Test
    void thePortsStepOnARampWithoutChattering() {
        var rig = ReactorWorldClosureTest.rig(true, 150);
        var w = rig.w();
        w.runTo(3000);
        var op = rig.cuts().operation();
        var steps = new java.util.ArrayList<Double>();
        double drop = 0;
        // the cycles the bed ran (review K3R-06's counter), less the worker's wall steps on each new table (W2R-14): one a cycle period while the unit converts
        boolean enabled = com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED;
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED = true;
        long cycles0 = com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.bedCycles.sum() - com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.bedWallSteps.sum(), from = w.ledger.onlineTick();
        for (int k = 1; k <= 10; k++) {
            var r = w.registry.registrations().get(rig.feedValve());
            var v = (com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve) r.device().control();
            var law = new com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve(com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.MASS_FLOW,
                    v.targetPressure(), .5 * k, v.volumeTarget(), v.sensor(), v.revision() + 1);
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.feedValve(), new WorldTopologyLedger.Registration(r.device().withControl(law), r.spec(), r.revision() + 1))), w.ledger.nextIdentity(), null);
            w.runTo(w.ledger.onlineTick() + 10L * ReactorOperation.CYCLE_TICKS);
            double step = w.registry.registrations().get(rig.id()).spec().reactor().inletStep();
            if (steps.isEmpty() || steps.getLast() != step) steps.add(step);
            var shown = op.shown(rig.id());
            drop = shown.readings() == null ? drop : shown.readings().pressureDrop();
            System.out.println("REACTOR_RAMP feed=" + .5 * k + " flow=" + shown.feedKilogramsPerSecond() + " drop=" + drop + " step=" + step + " edits=" + op.stepEdits());
        }
        long cycles = com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.bedCycles.sum() - com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.bedWallSteps.sum() - cycles0, periods = (w.ledger.onlineTick() - from) / ReactorOperation.CYCLE_TICKS;
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED = enabled;
        System.out.println("REACTOR_RAMP steps=" + steps + " edits=" + op.stepEdits() + " bed cycles=" + cycles + " over " + periods + " cycle periods");
        assertTrue(cycles >= periods - 1 && cycles <= periods + 1, "one bed cycle a period: " + cycles + " over " + periods);
        assertTrue(steps.size() >= 2, "the ramp crosses a step: " + steps);
        for (int i = 1; i < steps.size(); i++) assertTrue(steps.get(i) > steps.get(i - 1), "the step only rises on a rising ramp: " + steps);
        assertEquals(steps.size() - 1, op.stepEdits(), "one edit a step: " + steps);
        assertTrue(Math.abs(drop - steps.getLast()) <= ReactorCut.STEP, "the last step within one step of the drop: " + drop + " " + steps);
        ReactorWorldClosureTest.sound(rig, "ramp");
    }

    /**
     * A desalter beside a reactor: each is its own kind of unit. The reactor holds no desalter unit and the desalter no reactor
     * unit; both run, with no hold.
     */
    @Test
    void aDesalterBesideAReactorIsNoReactor() {
        var rig = ReactorWorldClosureTest.rig(true, 150);
        var w = rig.w();
        long desalter = DesalterOperationTest.desalter(w, .01, 10e5, 1, .05, 12e5);
        w.runTo(3000);
        assertNull(w.ledger.desalter(rig.id()), "the reactor is no desalter");
        assertNull(w.ledger.reactor(desalter), "the desalter is no reactor");
        assertNotNull(w.ledger.desalter(desalter), "the desalter runs");
        assertTrue(w.reactors.operation().shown(rig.id()).converting(), "the reactor converts");
        ReactorWorldClosureTest.sound(rig, "beside a desalter");
    }
}
