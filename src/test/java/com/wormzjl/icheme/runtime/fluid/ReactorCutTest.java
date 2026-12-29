package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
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
    /** The rig on 5 kg/s of feed for {@code cycles} cycles: its bed's drop has moved the inlet ports up. */
    static ReactorWorldClosureTest.Rig stepped(int cycles) {
        var rig = ReactorWorldClosureTest.rig(true, 150);
        rig.w().runTo(3000);
        feed(rig, 5);
        rig.w().runTo(rig.w().ledger.onlineTick() + (long) cycles * ReactorOperation.CYCLE_TICKS);
        return rig;
    }

    /** Sets the feed valve to {@code kilograms}, kg/s: an edit of the feed's line alone. */
    private static void feed(ReactorWorldClosureTest.Rig rig, double kilograms) {
        var w = rig.w();
        var r = w.registry.registrations().get(rig.feedValve());
        var v = (FlowControl.ControlValve) r.device().control();
        var law = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, v.targetPressure(), kilograms, v.volumeTarget(), v.sensor(), v.revision() + 1);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.feedValve(), new WorldTopologyLedger.Registration(r.device().withControl(law), r.spec(), r.revision() + 1))), w.ledger.nextIdentity(), null);
    }

    /** The step in force at inlet {@code n} of reactor {@code id}: its port node's pressure over the outlet set, Pa. */
    static double step(EventPathWorld w, long id, ReactorCut.Nozzle n) {
        long port = ReactorCut.identity(id, n, true);
        for (var node : w.coordinator.snapshot(w.registry.portOwner(port)).graph().reservoirs())
            if (node.id() == port) return node.state().pressure() - w.registry.registrations().get(id).spec().reactor().outletSet();
        throw new AssertionError("no node for " + n);
    }

    /**
     * A bed on oil, then on nothing, then on oil again (batch 2026-12-25-amine-absorption): at rest its inlets come down to the outlet's pressure, for nothing flows that
     * could lose any, so a supply at half the drop it ran on starts the line again by itself. While the inlets kept the drop, that supply stood under them for good.
     */
    @Test
    void aBedThatTakesNothingHasNoDropAndItsLineStartsAgain() {
        var rig = ReactorWorldClosureTest.rig(true, 600);
        var w = rig.w();
        w.runTo(3000);
        feed(rig, 8);
        w.runTo(w.ledger.onlineTick() + 20L * ReactorOperation.CYCLE_TICKS);
        double ran = step(w, rig.id(), ReactorCut.Nozzle.FEED);
        assertTrue(ran > 2 * ReactorCut.STEP, "the inlets stand on the bed's drop: " + ran);
        ReactorWorldClosureTest.shut(rig, -2);
        ReactorWorldClosureTest.shut(rig, 2);
        w.runTo(w.ledger.onlineTick() + 6L * ReactorOperation.CYCLE_TICKS);
        // The quench still runs, some grams a second through the lower bed.
        for (var n : List.of(ReactorCut.Nozzle.FEED, ReactorCut.Nozzle.HYDROGEN)) assertEquals(0, step(w, rig.id(), n), 100, n + " of the bed at rest");
        double outlet = w.registry.registrations().get(rig.id()).spec().reactor().outletSet();
        var source = w.registry.registrations().get(rig.feedSource());
        var low = new FluidDeviceSpec(1, source.spec().temperature(), outlet + ran / 2, source.spec().composition()).withContents(source.spec().contents());
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.feedSource(), new WorldTopologyLedger.Registration(source.device(), low, source.revision() + 1))), w.ledger.nextIdentity(), null);
        feed(rig, 5);
        w.runTo(w.ledger.onlineTick() + 8L * ReactorOperation.CYCLE_TICKS);
        assertTrue(rig.cuts().operation().shown(rig.id()).feedKilogramsPerSecond() > .5, "oil again: " + rig.cuts().operation().shown(rig.id()).feedKilogramsPerSecond());
        assertTrue(w.held.isEmpty(), "no held island: " + w.held);
    }

    /** A log's bookings with their arrays' values. */
    private static List<String> text(List<ReactorUnit.Entry> log) {
        return log.stream().map(e -> e.nozzle() + " " + e.start() + " " + e.end() + " " + e.arrival() + " " + e.mass() + " " + java.util.Arrays.toString(e.moles()) + " " + e.energy() + " " + e.solids()
                + " " + (e.tags() == null ? "" : e.tags().byId().entrySet().stream().map(t -> t.getKey() + java.util.Arrays.toString(t.getValue())).toList())).toList();
    }

    /** The hydrogen {@code rig}'s cycles have made, kg: below 0, what they took. */
    private static double hydrogenMade(ReactorWorldClosureTest.Rig rig) {
        int k = rig.w().model.components().indexOf("Hydrogen");
        return ReactorWorldClosureTest.totals(rig.cuts().operation()).made()[k] * rig.w().model.molecularWeights()[k];
    }

    /** What the effluent's account of {@code rig}'s reactor holds of compound {@code c}, kg. */
    private static double effluent(ReactorWorldClosureTest.Rig rig, String c) {
        int k = rig.w().model.components().indexOf(c);
        return rig.w().ledger.reactor(rig.id()).held(ReactorCut.Nozzle.EFFLUENT).account().moles()[k] * rig.w().model.molecularWeights()[k];
    }

    /**
     * The oil stops, the hydrogen goes on (fault 53 of batch 2026-12-23-test-world-hydroprocessing). In real life the gas leaves the
     * bed at once and the oil drains behind it. The outlet gave the mix of its whole account, mostly the old oil, and three quarters
     * of a cycle's gas stayed back: on a large unit half of what the separator behind it held, and its compressor ran dry.
     */
    @Test
    void theGasLeavesWhenTheOilStops() {
        var rig = stepped(20);
        var w = rig.w();
        String gas = "Hydrogen", oil = rig.cut();
        double oilHeld = effluent(rig, oil), held = effluent(rig, gas), before = hydrogenMade(rig);
        w.runTo(w.ledger.onlineTick() + ReactorOperation.CYCLE_TICKS);
        // a cycle's gas with no oil to take any of it: what the account holds and what the bed's oil took on the way
        double fed = held + before - hydrogenMade(rig);
        assertTrue(oilHeld > held, "mostly oil: " + oilHeld + " kg for " + held);
        ReactorWorldClosureTest.shut(rig, -2);
        double most = 0;
        for (int cycle = 0; cycle < 40; cycle++) {
            w.runTo(w.ledger.onlineTick() + ReactorOperation.CYCLE_TICKS);
            most = Math.max(most, effluent(rig, gas));
        }
        assertTrue(effluent(rig, oil) < .02 * oilHeld, "the oil has drained: " + effluent(rig, oil) + " kg of " + oilHeld);
        assertTrue(most <= 1.1 * fed, "no gas is kept back: " + most + " kg for " + fed);
        ReactorWorldClosureTest.close(rig, 4, "the oil off");
        ReactorWorldClosureTest.sound(rig, "the oil off");
    }

    /**
     * Fault 103: an outlet that takes four fifths of its older products may state its last credit's makeup in place of theirs, and
     * its line may stand off what is stated, each by a fifth of a trace. Together they gave more than the account held (measured
     * on U-400's purifier, whose shares these are: 6.69e-9 on the line, 6.10e-9 in the credit, 5.22e-9 in the older products).
     */
    @Test
    void aLineAndItsCreditTogetherStandOffNoFurtherThanTheAccountCovers() {
        double[] older = {1, 5.224667504716417e-9}, made = {1, 6.096012172881037e-9}, line = {1, 6.6943560749299924e-9};
        double taken = .7999535508314362, mass = 1;
        var plan = plan(older, taken);
        assertTrue(PassiveStepSolver.stands(plan(made, 1), mass, plan), "the credit's makeup stands for the older products'");
        assertFalse(PassiveStepSolver.stands(plan(line, 1), mass, plan), "the line's own does not");
        assertTrue(PassiveStepSolver.stands(plan(line, 1), mass, plan(made, taken)), "as it did: the line stood for the credit's, read with the older products' share");
        double share = UnitCut.share(taken * mass, mass, contents(older), contents(made));
        assertEquals(taken * made[1] / older[1], share, 1e-12, "the account covers less of the credit's makeup");
        assertFalse(PassiveStepSolver.stands(plan(line, 1), mass, plan(made, share)), "the line is set to the credit's makeup");
        assertTrue(PassiveStepSolver.stands(plan(made, 1), mass, plan(made, share)), "and rests on it");
        assertEquals(1, UnitCut.share(taken * mass, mass, contents(new double[]{1, 0}), contents(made)), "a trace the older products lack lets nothing stand off");
        assertEquals(taken, UnitCut.share(taken * mass, mass, contents(made), contents(made)), 1e-15, "a steady unit's share is the older products' own");
    }

    private static PortPlan plan(double[] moles, double taken) {
        return new PortPlan(1, 1, .01, 350, moles, SolidInventory.EMPTY, Double.NaN, null, Double.POSITIVE_INFINITY, taken);
    }

    private static UnitCut.Contents contents(double[] moles) {
        return new UnitCut.Contents(moles, 0, SolidInventory.EMPTY, null);
    }

    /** Each nozzle's island. */
    private static Map<ReactorCut.Nozzle, Long> islands(ReactorWorldClosureTest.Rig rig) {
        var out = new java.util.EnumMap<ReactorCut.Nozzle, Long>(ReactorCut.Nozzle.class);
        for (var n : ReactorCut.Nozzle.values()) out.put(n, rig.w().registry.portOwner(ReactorCut.identity(rig.id(), n, true)));
        return out;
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
        var rig = stepped(10);
        var w = rig.w();
        long id = rig.id();
        double held = step(w, id, ReactorCut.Nozzle.FEED);
        assertTrue(held >= .5 * ReactorCut.STEP, "the inlet stands a step up: " + held);
        assertEquals(0, w.registry.registrations().get(id).spec().reactor().inletStep(), "the step is the island's state, not a fact");
        var store = FluidCheckpointStore.memory();
        store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(w.entries()), java.util.Optional.of(w.ledger.snapshot()), w.ledger.onlineTick(), key -> key.on(w.model)));
        var before = w.ledger.reactor(id);
        assertNotNull(before.state(), "the unit has its cycle state");
        var saved = FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(w.ledger.snapshot()), w.ledger.onlineTick(), k -> w.model);
        sameUnit(before, saved.reactors().get(id), "round trip");
        assertEquals(before.state().nextCycle(), saved.reactors().get(id).state().nextCycle(), "round trip: the next cycle");
        assertEquals(text(before.state().logs()), text(saved.reactors().get(id).state().logs()), "round trip: the logs");
        assertTrue(before.state().logs().stream().anyMatch(e -> e.moles() != null), "the last product is among them, whole");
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
            assertEquals(exact ? held : 0, step(again, id, ReactorCut.Nozzle.FEED), route + ": the step in force, or the registration's");
            if (exact) assertEquals(text(before.state().logs()), text(restored.state().logs()), route + ": the logs");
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
            assertEquals(held, step(again, id, ReactorCut.Nozzle.FEED), exact ? 1e-6 : ReactorCut.STEP, route + ": the port keeps its drop, or finds it again");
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
     * The inlet ports' pressure on a ramp (fault 31 of batch 2026-12-23-test-world-hydroprocessing): the feed raised from 0.5 to
     * 8 kg/s, 0.5 kg/s every ten cycles. The bed's drop grows with it, and the feed's, the hydrogen's and the quench's lines push
     * against that much more: their port nodes move together, once one is 0.2 bar off its drop, never back and forth, and on the way
     * down too the quench, which enters below the first bed, stands under the feed (fault 52). No step compiles an island: the hydrogen's, the quench's and the effluent's stay the same islands throughout, and the
     * feed's is replaced by the valve's own edits alone. Moles, energy and tags close over every rung.
     */
    @Test
    void theInletPortsFollowTheBedsDropWithoutAnEdit() {
        var rig = ReactorWorldClosureTest.rig(true, 600);
        var w = rig.w();
        w.runTo(3000);
        var op = rig.cuts().operation();
        var steps = new java.util.ArrayList<Double>();
        double drop = 0;
        var before = islands(rig);
        long revision = w.registry.registrations().get(rig.id()).revision();
        for (int k = 1; k <= 16; k++) {
            feed(rig, .5 * k);
            w.runTo(w.ledger.onlineTick() + 2L * ReactorOperation.CYCLE_TICKS);
            var after = islands(rig);
            ReactorWorldClosureTest.close(rig, 8, "ramp at " + .5 * k + " kg/s");
            assertEquals(after, islands(rig), "no island replaced between two edits, at " + .5 * k + " kg/s");
            double step = step(w, rig.id(), ReactorCut.Nozzle.FEED);
            assertEquals(step, step(w, rig.id(), ReactorCut.Nozzle.HYDROGEN), 1e-6, "one bed: the two inlets at one pressure");
            assertTrue(step(w, rig.id(), ReactorCut.Nozzle.QUENCH) <= step + 1e-6, "the quench enters below");
            if (steps.isEmpty() || Math.abs(steps.getLast() - step) > 1) steps.add(step);
            var shown = op.shown(rig.id());
            drop = shown.readings() == null ? drop : shown.readings().pressureDrop();
            assertTrue(Math.abs(drop - step) <= 1.5 * ReactorCut.STEP, "the ports follow the drop: " + drop + " at " + step);
            System.out.println("REACTOR_RAMP feed=" + .5 * k + " flow=" + shown.feedKilogramsPerSecond() + " drop=" + drop + " step=" + step);
        }
        assertTrue(steps.size() >= 3, "the ramp crosses several steps: " + steps);
        // Once: from 7 kg/s on the bed's drop itself falls a little, 109 to 105 kPa, for more oil dissolves and takes up more of the same hydrogen.
        int peak = steps.indexOf(java.util.Collections.max(steps));
        assertTrue(peak >= 3 && steps.getLast() > .9 * steps.get(peak), "the step rises on a rising ramp: " + steps);
        for (int i = 1; i < steps.size(); i++) assertEquals(i <= peak, steps.get(i) > steps.get(i - 1), "the step goes with the drop, never back and forth: " + steps);
        for (int k = 15; k >= 4; k--) {
            feed(rig, .5 * k);
            // The feed's line starts from the facts' pressure after its valve's edit; from its first cycle on the three move as one.
            w.runTo(w.ledger.onlineTick() + 3L * ReactorOperation.CYCLE_TICKS);
            for (int cycle = 0; cycle < 6; cycle++) {
                w.runTo(w.ledger.onlineTick() + ReactorOperation.CYCLE_TICKS);
                double feed = step(w, rig.id(), ReactorCut.Nozzle.FEED), quench = step(w, rig.id(), ReactorCut.Nozzle.QUENCH);
                assertEquals(feed, step(w, rig.id(), ReactorCut.Nozzle.HYDROGEN), 1e-6, "on the way down: one pressure at the bed's top");
                assertTrue(quench < feed, "on the way down at " + .5 * k + " kg/s the quench stands under the feed: " + quench + " and " + feed);
            }
        }
        var after = islands(rig);
        for (var n : ReactorCut.Nozzle.values()) if (n != ReactorCut.Nozzle.FEED) assertEquals(before.get(n), after.get(n), n + "'s island stands through the ramp");
        assertEquals(revision, w.registry.registrations().get(rig.id()).revision(), "no revision of the reactor");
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
