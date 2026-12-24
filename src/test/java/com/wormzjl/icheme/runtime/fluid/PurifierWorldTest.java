package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.testworld.HydroResidueUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The gas purifier as a cut unit in the fluid engine (batch 2026-12-23-test-world-hydroprocessing, PG), at the full rate of the residue
 * unit's settled sheet: alone, its feed metered to the sheet's stream; and with the drum its gas comes from, a compressor of a set flow on
 * its product and a purge valve on the drum. Its tables are solved at once.
 */
final class PurifierWorldTest {
    private static final int Y = 64, CYCLE = PurifierOperation.CYCLE_TICKS;
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final PhysicalFluidTopology.Direction NORTH = PhysicalFluidTopology.Direction.NORTH, SOUTH = PhysicalFluidTopology.Direction.SOUTH, EAST = PhysicalFluidTopology.Direction.EAST,
            WEST = PhysicalFluidTopology.Direction.WEST;

    /** The residue unit's streams at its purifier, on the settled sheet the simulator at spawn opens. */
    private record Sheet(FlowStream feed, FlowStream product, FlowStream offGas) {
        static Sheet read() throws Exception {
            var body = SheetBody.unpack(HydroResidueUnit.simulatorCase());
            var streams = SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), MODEL).run().streams();
            return new Sheet(streams.get(HydroResidueUnit.PURIFIER_FEED), streams.get(HydroResidueUnit.RECYCLE), streams.get(HydroResidueUnit.PURIFIER_OFF_GAS));
        }
    }

    private static double bore(String line) {
        return HydroResidueUnit.SIZED.bore(line);
    }

    // ---- The rig ----

    /** A purifier at {@code node}, its feed to the south, its product to the north, its off gas to the east, with what its lines booked. */
    private static final class Rig {
        final EventPathWorld w;
        final long id;
        final ReactorWorldClosureTest.Booked booked;
        /** What each booked slice of the product's line drew, kg/s. */
        final List<Double> products = new ArrayList<>();

        Rig(EventPathWorld w, PhysicalFluidTopology.Position node, double set) {
            this.w = w;
            w.purifiers();
            var shape = HydroResidueUnit.SIZED.shape(HydroResidueUnit.PURIFIER);
            var ports = List.of(new PhysicalFluidTopology.Port(node, SOUTH, PassiveNetwork.PhasePort.BULK), new PhysicalFluidTopology.Port(node, NORTH, PassiveNetwork.PhasePort.BULK),
                    new PhysicalFluidTopology.Port(node, EAST, PassiveNetwork.PhasePort.BULK));
            id = w.placePurifier(node, ports, shape.fluidGeometry(), set);
            booked = new ReactorWorldClosureTest.Booked(w, id) {
                @Override UnitPorts.Port<?> port(long at) {
                    return PurifierCut.port(at);
                }

                @Override public void booked(long island, PassiveNetwork graph, long start, long end, PassiveIntervalSolver.Result result) {
                    super.booked(island, graph, start, end, result);
                    var own = w.coordinator.model(island);
                    double kg = 0;
                    boolean product = false;
                    for (var b : result.boundaries()) {
                        if (b.kind() != ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE || !(port(b.nodeId()) instanceof UnitPorts.Port<?> p) || p.nozzle() != PurifierCut.Nozzle.PRODUCT) continue;
                        product = true;
                        for (int i = 0; i < b.moles().length; i++) kg += Math.abs(b.moles()[i]) * own.molecularWeights()[i];
                    }
                    if (product && end > start) products.add(kg / w.coordinator.time().seconds(end - start));
                }
            };
            w.coordinator.ports(IslandCoordinator.Ports.both(IslandCoordinator.Ports.both(w.cut, w.purifiers), booked));
        }

        PurifierOperation operation() {
            return w.purifiers.operation();
        }

        PurifierOperation.Shown shown() {
            return operation().shown(id);
        }

        void cycles(int n) {
            w.runTo(w.ledger.onlineTick() + (long) n * CYCLE);
        }

        /** Runs {@code n} cycles and gives the unit's readings after each. */
        List<PurifierOperation.Shown> watch(int n) {
            var out = new ArrayList<PurifierOperation.Shown>();
            for (int i = 0; i < n; i++) {
                cycles(1);
                out.add(shown());
            }
            return out;
        }

        Long island(PurifierCut.Nozzle nozzle) {
            return w.registry.portOwner(PurifierCut.identity(id, nozzle, true));
        }

        /** What the unit's accounts hold: the moles by component, the energy, then each tag by carrier. */
        double[] held() {
            int n = w.model.components().size(), q = w.model.tagModel().tagCount();
            double[] out = new double[n + 1 + q * n];
            for (var h : w.ledger.purifier(id).holdings()) {
                for (int i = 0; i < n; i++) out[i] += h.account().moles()[i];
                out[n] += h.account().energy();
                var kg = (h.tags() == null ? w.model.tagModel().defaults(h.account().moles()) : AccountTags.onAxis(h.tags(), w.model.tagModel())).kg();
                for (int g = 0; g < q; g++) for (int c = 0; c < n; c++) out[n + 1 + g * n + c] += kg[g][c];
            }
            return out;
        }

        /** Every component, the energy and every tag over {@code n} cycles: what the lines brought less what they took is what the accounts gained, to 1e-12 of what passed. */
        void closes(int n, String label) {
            Arrays.fill(booked.moles, 0);
            booked.energy = booked.gross = booked.grossMoles = 0;
            for (var row : booked.tags) Arrays.fill(row, 0);
            double[] before = held();
            cycles(n);
            double[] after = held();
            int size = w.model.components().size();
            double moles = 0, tags = 0, through = 0;
            for (int i = 0; i < size; i++) moles = Math.max(moles, Math.abs(after[i] - before[i] - booked.moles[i]) / booked.grossMoles);
            double energy = Math.abs(after[size] - before[size] - booked.energy) / booked.gross;
            for (int g = 0; g < booked.tags.length; g++)
                for (int c = 0; c < size; c++) {
                    tags = Math.max(tags, Math.abs(after[size + 1 + g * size + c] - before[size + 1 + g * size + c] - booked.tags[g][c]));
                    through = Math.max(through, Math.abs(booked.tags[g][c]));
                }
            System.out.println("PURIFIER_CLOSURE " + label + " moles=" + moles + " energy=" + energy + " tags_kg=" + tags + " of " + through);
            assertTrue(moles <= 1e-12, label + ": the components close: " + moles);
            assertTrue(energy <= 1e-12, label + ": the energy closes: " + energy);
            assertTrue(tags <= 1e-12 * booked.grossMoles, label + ": the tags close: " + tags);
        }

        /** Edits what stands at {@code x}, {@code z}, and runs until the edit has applied. */
        void edit(int x, int z, UnaryOperator<WorldTopologyLedger.Registration> change) {
            var was = w.registry.at(ReactorWorldClosureTest.at(x, Y, z)).orElseThrow();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(was.device().id(), change.apply(was))), w.ledger.nextIdentity(), null);
            w.runTo(w.ledger.onlineTick() + CYCLE);
            assertTrue(!w.ledger.hasPendingEvents(), "the edit applied");
        }

        void sound(String label) {
            for (var nozzle : PurifierCut.Nozzle.values()) if (island(nozzle) != null && !w.held.isEmpty()) System.out.println("PURIFIER_LINE " + nozzle + " " + w.describe(island(nozzle)));
            assertTrue(w.held.isEmpty(), label + ": no held island: " + w.held);
            assertEquals(0, w.purifiers.overdrawn(), label + ": no account overdrawn");
            assertEquals(0, w.purifiers.clamped(), 1e-12, label + ": no account clamped");
        }
    }

    private static void line(EventPathWorld w, int x, int z, PhysicalFluidTopology.Direction in, double bore) {
        w.place(x, Y, z, Kind.PIPE, in, bore);
    }

    private static void sink(EventPathWorld w, int x, int z, PhysicalFluidTopology.Direction in, double pressure, double bore) {
        w.place(x, Y, z, Kind.VOID, in, new FluidDeviceSpec(1, 298.15, pressure, FluidDeviceSpec.nitrogen(w.catalog).composition()), bore);
    }

    /** The purifier with the sheet's feed at {@code rate} kg/s, a void a bar under its product and one a bar under its off gas. */
    private static Rig alone(Sheet sheet, double rate) {
        return alone(sheet, rate, HydroResidueUnit.PURIFIER_PRESSURE);
    }

    /** {@link #alone(Sheet, double)} at product set pressure {@code set}, Pa. */
    private static Rig alone(Sheet sheet, double rate, double set) {
        return alone(sheet.feed(), 2e5, rate, set);
    }

    /** The purifier alone on {@code gas} at {@code rate} kg/s from a generator {@code over} Pa above the gas's own pressure; the product's void a bar under {@code set}, or under the sheet's where it has none. */
    private static Rig alone(FlowStream gas, double over, double rate, double set) {
        var w = new EventPathWorld();
        w.runTo(100);
        var rig = new Rig(w, ReactorWorldClosureTest.at(0, Y, 0), set);
        double feed = bore(HydroResidueUnit.PURIFIER_FEED), product = bore(HydroResidueUnit.RECYCLE), offGas = bore(HydroResidueUnit.PURIFIER_OFF_GAS);
        line(w, 0, 1, NORTH, feed);
        w.place(0, Y, 2, Kind.VALVE, NORTH, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, rate, new UUID(8, 1), 1), null, feed);
        line(w, 0, 3, NORTH, feed);
        var from = HydroReactorWorldTest.source(w, gas);
        w.place(0, Y, 4, Kind.GENERATOR, NORTH, new FluidDeviceSpec(1, from.temperature(), from.pressure() + over, from.composition()).withContents(from.contents()), feed);
        line(w, 0, -1, NORTH, product);
        sink(w, 0, -2, NORTH, (set > 0 ? set : HydroResidueUnit.PURIFIER_PRESSURE) - 1e5, product);
        line(w, 1, 0, EAST, offGas);
        sink(w, 2, 0, EAST, 4e5, offGas);
        return rig;
    }

    private static double mass(double[] moles) {
        double kg = 0;
        for (int i = 0; i < moles.length; i++) kg += moles[i] * MODEL.molecularWeights()[i];
        return kg;
    }

    private static void print(String label, PurifierOperation.Shown s) {
        System.out.printf(Locale.ROOT, "PURIFIER %s feed=%.5f product=%.5f off=%.5f kg/s T=%.3f K H2=%.3f lost=%.3f mol/s H2S %.1f -> %.2f ppm %s%n", label, s.feed(), s.product(), s.offGas(), s.temperature(), s.hydrogen(), s.hydrogenLost(),
                s.sulfideIn() * 1e6, s.sulfideOut() * 1e6, s.notices());
    }

    // ---- The tests ----

    /** The world makes what the sheet makes; at rest the unit solves nothing. */
    @Test
    void theUnitMakesTheSheetsStreams() throws Exception {
        var sheet = Sheet.read();
        var rig = alone(sheet, sheet.feed().mass());
        rig.cycles(40);
        for (int i = 0; i < 4; i++) print("alone", rig.watch(1).getFirst());
        rig.closes(20, "alone");
        long solved = rig.operation().solved();
        var shown = rig.watch(20).getLast();
        print("alone, at rest", shown);
        System.out.println("PURIFIER tables=" + solved + ", at rest " + (rig.operation().solved() - solved) + "; certified " + Arrays.stream(PurifierCut.Nozzle.values()).filter(n -> rig.w.coordinator.certified(rig.island(n))).toList());
        rig.sound("alone");
        assertEquals(solved, rig.operation().solved(), "no table is asked for an unchanged feed");
        for (var outlet : List.of(PurifierCut.Nozzle.PRODUCT, PurifierCut.Nozzle.REGENERATION_OUTLET)) assertTrue(rig.w.coordinator.certified(rig.island(outlet)), outlet + "'s line rests");
        assertEquals(sheet.feed().mass(), shown.feed(), .01 * sheet.feed().mass(), "the feed");
        assertEquals(sheet.product().mass(), shown.product(), .01 * sheet.product().mass(), "the product");
        assertEquals(sheet.offGas().mass(), shown.offGas(), .01 * sheet.offGas().mass(), "the off gas");
        assertEquals(sheet.product().temperature(), shown.temperature(), .5, "the outlets' temperature");
        double hydrogen = sheet.product().amounts()[MODEL.components().indexOf("Hydrogen")];
        assertEquals(hydrogen, shown.hydrogen(), .01 * hydrogen, "the hydrogen kept");
    }

    /** A save carries the unit whole, its accounts, its set and its cycle; loaded, it runs on without a stop. */
    @Test
    void aSaveCarriesTheUnit() throws Exception {
        var sheet = Sheet.read();
        var rig = alone(sheet, sheet.feed().mass());
        rig.cycles(20);
        var before = rig.shown();
        var saved = FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(rig.w.ledger.snapshot()), rig.w.ledger.onlineTick(), key -> MODEL);
        var was = rig.w.ledger.purifier(rig.id);
        var now = saved.purifiers().get(rig.id);
        assertNotNull(now, "the unit is saved");
        for (var nozzle : PurifierCut.Nozzle.values()) {
            assertArrayEquals(was.held(nozzle).account().moles(), now.held(nozzle).account().moles(), nozzle + "'s moles");
            assertEquals(was.held(nozzle).account().energy(), now.held(nozzle).account().energy(), nozzle + "'s energy");
        }
        assertEquals(HydroResidueUnit.PURIFIER_PRESSURE, saved.active().get(rig.id).spec().purifier().productSet(), "the set pressure");
        assertEquals(was.state().nextCycle(), now.state().nextCycle(), "the next cycle");
        assertArrayEquals(was.state().inForce().moles(), now.state().inForce().moles(), "the table's feed");
        assertEquals(was.state().logs().size(), now.state().logs().size(), "the logs");

        var w = new EventPathWorld(1, saved, rig.w.entries());
        w.purifiers();
        w.runTo(w.ledger.onlineTick() + 10L * CYCLE);
        assertTrue(w.held.isEmpty(), "no held island after the load: " + w.held);
        var after = w.purifiers.operation().shown(rig.id);
        print("loaded", after);
        assertEquals(before.product(), after.product(), 1e-3 * before.product(), "the product after the load");
        assertEquals(1, w.purifiers.operation().solved(), "the table in force is solved again, and no other");

        // Its facts alone (a state of another format): the accounts stand, the cycle starts again.
        var store = FluidCheckpointStore.memory();
        store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(rig.w.entries()), java.util.Optional.of(rig.w.ledger.snapshot()), rig.w.ledger.onlineTick(), key -> key.on(MODEL)));
        var core = store.image().core().copy();
        core.putInt("StateFormat", FluidCheckpointCodec.VERSION + 1);
        CheckpointImages.reseal(core);
        var loaded = FluidCheckpointStore.memory(new FluidCheckpointCodec.Image(core, store.image().packs())).load(core, key -> key.on(MODEL), EventPathWorld.CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS, loaded.route(), loaded.reason());
        var facts = new EventPathWorld(1, loaded.world().orElseThrow(), loaded.checkpoint().islands());
        facts.purifiers();
        assertArrayEquals(rig.w.ledger.purifier(rig.id).held(PurifierCut.Nozzle.PRODUCT).account().moles(), facts.ledger.purifier(rig.id).held(PurifierCut.Nozzle.PRODUCT).account().moles(), "the product's account from the facts");
        facts.runTo(facts.ledger.onlineTick() + 30L * CYCLE);
        assertTrue(facts.held.isEmpty(), "no held island on the facts: " + facts.held);
        assertEquals(before.product(), facts.purifiers.operation().shown(rig.id).product(), .01 * before.product(), "the product on the facts");
    }

    /**
     * The unit divides the networks at it (owner, 2026-12-24): an edit on one of its lines ends at it, and the networks of the other
     * two keep their results; an edit of the unit itself changes all three. The feed's source is switched off and on, then the
     * product's pipe at the nozzle is registered again, then the unit's set pressure changes; it runs on and closes after each.
     */
    @Test
    void anEditOnOneLineEndsAtTheUnit() throws Exception {
        var sheet = Sheet.read();
        var rig = alone(sheet, sheet.feed().mass());
        rig.cycles(30);
        Long feed = rig.island(PurifierCut.Nozzle.FEED), product = rig.island(PurifierCut.Nozzle.PRODUCT), offGas = rig.island(PurifierCut.Nozzle.REGENERATION_OUTLET);
        for (boolean on : new boolean[]{false, true}) {
            rig.edit(0, 4, r -> new WorldTopologyLedger.Registration(r.device().withGeneratorEnabled(on), r.spec(), r.revision() + 1));
            assertNotEquals(feed, rig.island(PurifierCut.Nozzle.FEED), "the feed's network is another");
            feed = rig.island(PurifierCut.Nozzle.FEED);
            assertEquals(product, rig.island(PurifierCut.Nozzle.PRODUCT), "the product's network stands, source " + on);
            assertEquals(offGas, rig.island(PurifierCut.Nozzle.REGENERATION_OUTLET), "the off gas's network stands, source " + on);
        }
        rig.cycles(30);
        rig.closes(20, "after the feed's source");
        rig.edit(0, -1, r -> new WorldTopologyLedger.Registration(r.device(), r.spec(), r.revision() + 1));
        assertNotEquals(product, rig.island(PurifierCut.Nozzle.PRODUCT), "the product's network is another");
        product = rig.island(PurifierCut.Nozzle.PRODUCT);
        assertEquals(feed, rig.island(PurifierCut.Nozzle.FEED), "the feed's network stands");
        assertEquals(offGas, rig.island(PurifierCut.Nozzle.REGENERATION_OUTLET), "the off gas's network stands");
        rig.closes(20, "after the product's pipe");
        rig.edit(0, 0, r -> new WorldTopologyLedger.Registration(r.device(), r.spec().withPurifier(new FluidDeviceSpec.Purifier(HydroResidueUnit.PURIFIER_PRESSURE - 1e4)), r.revision() + 1));
        assertNotEquals(feed, rig.island(PurifierCut.Nozzle.FEED), "an edit of the unit changes the feed's network");
        assertNotEquals(product, rig.island(PurifierCut.Nozzle.PRODUCT), "and the product's");
        assertNotEquals(offGas, rig.island(PurifierCut.Nozzle.REGENERATION_OUTLET), "and the off gas's");
        rig.cycles(30);
        rig.closes(20, "after the unit");
        rig.sound("edits");
        assertEquals(sheet.feed().mass(), rig.shown().feed(), 1e-3 * sheet.feed().mass(), "it takes the sheet's feed again");
    }

    /** A compound the lines have never carried reaches the unit: its product's line runs on while its list grows (fault 51). */
    @Test
    void aNewCompoundLeavesTheProductRunning() throws Exception {
        var sheet = Sheet.read();
        var rig = alone(hydrogen(sheet, 0), 2e5, 2, HydroResidueUnit.PURIFIER_PRESSURE);
        rig.cycles(20);
        double before = rig.products.getLast();
        rig.products.clear();
        var from = HydroReactorWorldTest.source(rig.w, hydrogen(sheet, 1e-4));
        rig.edit(0, 4, r -> new WorldTopologyLedger.Registration(r.device(), new FluidDeviceSpec(1, from.temperature(), from.pressure() + 2e5, from.composition()).withContents(from.contents()), r.revision() + 1));
        rig.cycles(20);
        double least = rig.products.stream().mapToDouble(Double::doubleValue).min().orElseThrow();
        System.out.println("PURIFIER new compound: product " + before + " kg/s before, at least " + least + " in " + rig.products.size() + " slices after");
        assertTrue(rig.w.coordinator.model(rig.island(PurifierCut.Nozzle.PRODUCT)).components().contains("Propane"), "the product's list has grown");
        assertEquals(before, least, .02 * before, "the product's line never stops");
        rig.closes(10, "a new compound");
        rig.sound("a new compound");
    }

    /** Hydrogen at the sheet's feed's temperature and pressure with {@code propane} of its moles propane. */
    private static FlowStream hydrogen(Sheet sheet, double propane) {
        var moles = new double[MODEL.components().size()];
        moles[MODEL.components().indexOf("Hydrogen")] = 1 - propane;
        moles[MODEL.components().indexOf("Propane")] = propane;
        return stream(sheet.feed().temperature(), sheet.feed().pressure(), moles);
    }

    /** With no set pressure the unit takes nothing and says so; the set given to it starts it. */
    @Test
    void aUnitWithNoSetPressureTakesNothing() throws Exception {
        var sheet = Sheet.read();
        var rig = alone(sheet, sheet.feed().mass(), 0);
        rig.cycles(10);
        assertEquals(0, rig.shown().feed(), "no feed is taken");
        assertTrue(rig.shown().notices().getFirst().startsWith(PurifierOperation.NO_SET), "it says why: " + rig.shown().notices());
        assertEquals(0, rig.operation().solved(), "no table is asked");
        var r = rig.w.registry.registrations().get(rig.id);
        rig.w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.id, new WorldTopologyLedger.Registration(r.device(), r.spec().withPurifier(new FluidDeviceSpec.Purifier(HydroResidueUnit.PURIFIER_PRESSURE)), r.revision() + 1))),
                rig.w.ledger.nextIdentity(), null);
        rig.cycles(30);
        rig.sound("set given");
        assertEquals(sheet.product().mass(), rig.shown().product(), .01 * sheet.product().mass(), "the product once it has a set");
    }

    /** {@code compound} alone at {@code kelvin} and {@code pressure}. */
    private static FlowStream pure(String compound, double kelvin, double pressure) {
        var moles = new double[MODEL.components().size()];
        moles[MODEL.components().indexOf(compound)] = 1;
        return stream(kelvin, pressure, moles);
    }

    private static FlowStream stream(double kelvin, double pressure, double[] moles) {
        var state = MODEL.flashTP(kelvin, pressure, moles, FluidTestSupport.NEVER::throwIfCancellationRequested);
        return new FlowStream(kelvin, pressure, moles, state.enthalpy(), mass(moles), state);
    }

    /** A pure compound that boils between the feed and the off gas has a step in its enthalpy: its table serves it, and the lines run on. */
    @Test
    void aPureCompoundThatBoilsOnItsWayRunsOn() {
        boils("liquid propane", pure("Propane", 298, 11.5e5), 2, 10e5);
        boils("water that flashes to wet steam", pure("Water", 470, 20.5e5), 2, 19e5);
    }

    private static void boils(String label, FlowStream feed, double rate, double set) {
        var rig = alone(feed, 0, rate, set);
        rig.cycles(20);
        long before = rig.w.purifiers.operation().nextCycle(rig.id);
        rig.cycles(20);
        print(label, rig.shown());
        System.out.println("PURIFIER " + label + " tables=" + rig.operation().solved());
        assertEquals(before + 20L * CYCLE, rig.operation().nextCycle(rig.id), label + ": twenty cycles ran");
        for (var nozzle : PurifierCut.Nozzle.values())
            assertTrue(rig.w.coordinator.through(rig.island(nozzle), rig.w.ledger.onlineTick() - CYCLE), label + ": " + nozzle + "'s line runs: " + rig.w.describe(rig.island(nozzle)));
        assertEquals(rate, rig.shown().feed(), .01 * rate, label + ": the feed is taken");
        assertEquals(rate, rig.shown().product() + rig.shown().offGas(), .01 * rate, label + ": and leaves");
        assertTrue(rig.shown().notices().isEmpty(), label + ": " + rig.shown().notices());
        assertTrue(rig.operation().solved() <= 10, label + ": " + rig.operation().solved() + " tables for one feed");
        rig.closes(10, label);
        rig.sound(label);
    }

    /** A feed whose table is refused runs its cycles, says so, and is let in no further than its account's room. */
    @Test
    void aRefusedTableShutsTheFeed() throws Exception {
        var sheet = Sheet.read();
        var rig = alone(sheet, sheet.feed().mass());
        rig.operation().solves((unit, model, job, done) -> {
            done.accept(new com.wormzjl.icheme.science.purifier.PurifierTable.Refused("the test's"));
            return true;
        });
        rig.cycles(20);
        double held = mass(rig.w.ledger.purifier(rig.id).held(PurifierCut.Nozzle.FEED).account().moles());
        long asked = rig.operation().solved();
        rig.cycles(40);
        double after = mass(rig.w.ledger.purifier(rig.id).held(PurifierCut.Nozzle.FEED).account().moles());
        System.out.println("PURIFIER refused: the feed's account " + held + " kg, 40 cycles later " + after + " kg, tables asked in them " + (rig.operation().solved() - asked));
        assertTrue(rig.shown().notices().getFirst().startsWith(PurifierOperation.TABLE_REFUSED), "it says why: " + rig.shown().notices());
        assertEquals(held, after, 1e-6, "the account stands");
        assertTrue(after <= 4 * sheet.feed().mass() * rig.w.coordinator.time().seconds(CYCLE), "within its room: " + after);
        assertEquals(asked, rig.operation().solved(), "the same feed is not asked again");
        rig.sound("refused");
    }

    /**
     * The drum, the purifier, a compressor that moves a set flow of its product, and a purge valve that holds the drum. The compressor takes
     * less than the gas would give it: the product's account fills, the purifier takes less feed, the drum rises to the purge valve's
     * pressure, and what the compressor leaves goes out there. A slower compressor opens the purge further; its speed back closes it again.
     */
    @Test
    void aCompressorThatTakesLessOpensThePurge() throws Exception {
        var sheet = Sheet.read();
        double full = suction(sheet), gas = sheet.feed().mass(), share = sheet.product().mass() / gas;
        var loop = Loop.of(sheet, .9 * full);
        var rig = loop.rig;
        settled(rig, 200, loop.vessel, loop.purge, HOLD, gas, .9 * sheet.product().mass(), share, "at 90 %");
        speed(rig.w, loop.compressor, .7 * full);
        settled(rig, 20, loop.vessel, loop.purge, HOLD, gas, .7 * sheet.product().mass(), share, "at 70 %");
        speed(rig.w, loop.compressor, .9 * full);
        settled(rig, 20, loop.vessel, loop.purge, HOLD, gas, .9 * sheet.product().mass(), share, "back at 90 %");
        rig.closes(10, "with the drum");
        rig.sound("with the drum");
    }

    /**
     * A compressor finds its gas when it starts: the purifier fills its beds with product while nothing takes it and then takes no more gas;
     * from the first cycle on the compressor's flow is there, and it stays there while the feed opens, at the pace of real time and at the
     * game's, where a cycle is four times as long: a stock counted for the one starved a hydrocracker's compressor in the other.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, SimulationTime.DEFAULT_FACTOR})
    void aCompressorFindsTheStockWhenItStarts(int factor) throws Exception {
        EventPathWorld.time = SimulationTime.of(factor);
        try {
            var sheet = Sheet.read();
            double full = suction(sheet), wanted = .9 * sheet.product().mass();
            var loop = Loop.of(sheet, 0);
            var rig = loop.rig;
            rig.cycles(80);
            double stock = mass(rig.w.ledger.purifier(rig.id).held(PurifierCut.Nozzle.PRODUCT).account().moles()), idle = rig.shown().feed();
            speed(rig.w, loop.compressor, .9 * full);
            rig.cycles(1);
            int from = rig.products.size();
            rig.cycles(30);
            // Its displacement is a volume, and the stock is warm from the drum's filling: its mass flow rises as cooler gas follows, and never falls.
            double first = rig.products.get(from), least = rig.products.subList(from, rig.products.size()).stream().mapToDouble(Double::doubleValue).min().orElseThrow();
            double held = mass(rig.w.ledger.purifier(rig.id).held(PurifierCut.Nozzle.PRODUCT).account().moles());
            System.out.println("PURIFIER_START factor=" + factor + " stock=" + stock + " kg, idle feed=" + idle + ", product flows=" + rig.products.subList(from - 1, from + 12)
                    + ", least=" + least + " of " + wanted + " kg/s, feed after=" + rig.shown().feed() + " held=" + held);
            assertEquals(0, idle, 1e-3 * wanted, "no more feed once the stock stands");
            assertTrue(first > .75 * wanted, "it runs from the first cycle: " + first);
            assertTrue(least > .97 * first, "and never starves: " + least);
            assertEquals(stock, held, .2 * stock, "the stock comes back");
            rig.sound("a start");
        } finally {
            EventPathWorld.time = SimulationTime.ONLINE;
        }
    }

    /** A shut off gas line holds the feed shut: the off gas fills its account once and no more, whatever the product line takes. */
    @Test
    void aShutOffGasLineShutsTheFeed() throws Exception {
        var sheet = Sheet.read();
        var w = new EventPathWorld();
        w.runTo(100);
        var rig = new Rig(w, ReactorWorldClosureTest.at(0, Y, 0), HydroResidueUnit.PURIFIER_PRESSURE);
        double feed = bore(HydroResidueUnit.PURIFIER_FEED), product = bore(HydroResidueUnit.RECYCLE), offGas = bore(HydroResidueUnit.PURIFIER_OFF_GAS);
        line(w, 0, 1, NORTH, feed);
        var from = HydroReactorWorldTest.source(w, sheet.feed());
        w.place(0, Y, 2, Kind.GENERATOR, NORTH, new FluidDeviceSpec(1, from.temperature(), from.pressure() + 2e5, from.composition()).withContents(from.contents()), feed);
        line(w, 0, -1, NORTH, product);
        sink(w, 0, -2, NORTH, HydroResidueUnit.PURIFIER_PRESSURE - 1e5, product);
        line(w, 1, 0, EAST, offGas);
        w.place(2, Y, 0, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 0, new UUID(8, 3), 1), null, offGas);
        line(w, 3, 0, EAST, offGas);
        sink(w, 4, 0, EAST, 4e5, offGas);
        rig.cycles(60);
        double[] before = rig.held();
        for (var s : rig.watch(20)) assertEquals(0, s.feed(), 1e-9, "it takes no feed");
        // Nothing comes in, so nothing gathers: the product account is what its line emptied it to.
        assertEquals(before[rig.w.model.components().indexOf("Methane")], rig.held()[rig.w.model.components().indexOf("Methane")], 1e-9, "the off gas account stands");
        rig.sound("a shut off gas line");
    }

    /** An off gas line that takes half of what is made holds the feed to half, and the unit stands there: it does not swing between shut and wide open. */
    @ParameterizedTest
    @ValueSource(ints = {1, SimulationTime.DEFAULT_FACTOR})
    void aSlowOffGasLineHoldsTheFeed(int factor) throws Exception {
        EventPathWorld.time = SimulationTime.of(factor);
        try {
            var sheet = Sheet.read();
            var w = new EventPathWorld();
            w.runTo(100);
            var rig = new Rig(w, ReactorWorldClosureTest.at(0, Y, 0), HydroResidueUnit.PURIFIER_PRESSURE);
            double feed = bore(HydroResidueUnit.PURIFIER_FEED), product = bore(HydroResidueUnit.RECYCLE), offGas = bore(HydroResidueUnit.PURIFIER_OFF_GAS);
            line(w, 0, 1, NORTH, feed);
            var from = HydroReactorWorldTest.source(w, sheet.feed());
            w.place(0, Y, 2, Kind.GENERATOR, NORTH, new FluidDeviceSpec(1, from.temperature(), from.pressure() + 2e5, from.composition()).withContents(from.contents()), feed);
            line(w, 0, -1, NORTH, product);
            sink(w, 0, -2, NORTH, HydroResidueUnit.PURIFIER_PRESSURE - 1e5, product);
            line(w, 1, 0, EAST, offGas);
            w.place(2, Y, 0, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, .5 * sheet.offGas().mass(), new UUID(8, 3), 1), null, offGas);
            line(w, 3, 0, EAST, offGas);
            sink(w, 4, 0, EAST, 4e5, offGas);
            rig.cycles(80);
            double least = Double.POSITIVE_INFINITY, most = 0;
            for (var s : rig.watch(12)) {
                least = Math.min(least, s.feed());
                most = Math.max(most, s.feed());
            }
            System.out.println("PURIFIER_SLOW factor=" + factor + " feed " + least + " to " + most + " kg/s, of " + sheet.feed().mass() + " on the sheet");
            assertEquals(.5 * sheet.feed().mass(), least, .02 * sheet.feed().mass(), "the off gas sets the feed");
            assertEquals(least, most, .01 * most, "and it stands");
            rig.closes(5, "a slow off gas line");
            rig.sound("a slow off gas line");
        } finally {
            EventPathWorld.time = SimulationTime.ONLINE;
        }
    }

    private static final double HOLD = 146e5;

    /** What the sheet's compressor takes at its suction, m³/s. */
    private static double suction(Sheet sheet) {
        return MODEL.flashTP(sheet.product().temperature(), HydroResidueUnit.PURIFIER_PRESSURE, sheet.product().amounts(), FluidTestSupport.NEVER::throwIfCancellationRequested).vaporVolume();
    }

    /** A drum the sheet's gas enters, held at {@link #HOLD} by a purge valve; the purifier behind it; a compressor of {@code displacement}, m³/s, on its product. */
    private record Loop(Rig rig, long vessel, long purge, long compressor) {
        static Loop of(Sheet sheet, double displacement) {
            var w = new EventPathWorld();
            w.runTo(100);
            double feed = bore(HydroResidueUnit.PURIFIER_FEED), product = bore(HydroResidueUnit.RECYCLE), offGas = bore(HydroResidueUnit.PURIFIER_OFF_GAS), gas = sheet.feed().mass();
            var drum = ReactorWorldClosureTest.at(0, Y, 3);
            long vessel = w.placeVessel(drum, List.of(new PhysicalFluidTopology.Port(drum, WEST, PassiveNetwork.PhasePort.BULK), new PhysicalFluidTopology.Port(drum, NORTH, PassiveNetwork.PhasePort.VAPOR),
                    new PhysicalFluidTopology.Port(drum, EAST, PassiveNetwork.PhasePort.VAPOR)), 12, 3);
            // The gas into the drum, metered.
            line(w, -1, 3, EAST, feed);
            w.place(-2, Y, 3, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, gas, new UUID(8, 1), 1), null, feed);
            line(w, -3, 3, EAST, feed);
            var from = HydroReactorWorldTest.source(w, sheet.feed());
            w.place(-4, Y, 3, Kind.GENERATOR, EAST, new FluidDeviceSpec(1, from.temperature(), 150e5, from.composition()).withContents(from.contents()), feed);
            // The purge: a valve that holds the drum.
            line(w, 1, 3, EAST, .1);
            long purge = w.place(2, Y, 3, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE, HOLD, new UUID(8, 2), 1), null, .1);
            line(w, 3, 3, EAST, .1);
            sink(w, 4, 3, EAST, 101325, .1);
            // The purifier, its off gas to fuel, its product through the compressor.
            line(w, 0, 2, NORTH, feed);
            line(w, 0, 1, NORTH, feed);
            var rig = new Rig(w, ReactorWorldClosureTest.at(0, Y, 0), HydroResidueUnit.PURIFIER_PRESSURE);
            line(w, 1, 0, EAST, offGas);
            sink(w, 2, 0, EAST, 4e5, offGas);
            line(w, 0, -1, NORTH, product);
            long compressor = PurifierWorldTest.compressor(w, displacement, product);
            line(w, 0, -4, NORTH, product);
            sink(w, 0, -5, NORTH, HydroResidueUnit.LOOP_PRESSURE, product);
            return new Loop(rig, vessel, purge, compressor);
        }
    }

    /** After {@code cycles} cycles the compressor takes {@code wanted} kg/s, the purifier's feed is what that needs, the drum stands at {@code hold}, and the purge takes the rest; none of them swings. */
    private static void settled(Rig rig, int cycles, long vessel, long purge, double hold, double gas, double wanted, double share, String label) {
        var w = rig.w;
        for (int i = 0; i < cycles; i++) {
            rig.cycles(1);
            if (i % 5 == 4) System.out.printf(Locale.ROOT, "PURIFIER_DRUM %s cycle=%d P=%.4f bar feed=%.4f product=%.4f held=%.3f kg purge=%.4f kg/s %s%n", label, i + 1, pressure(w, vessel) / 1e5, rig.shown() == null ? 0 : rig.shown().feed(),
                    rig.shown() == null ? 0 : rig.shown().product(), mass(w.ledger.purifier(rig.id) == null ? new double[MODEL.components().size()] : w.ledger.purifier(rig.id).held(PurifierCut.Nozzle.PRODUCT).account().moles()), purged(w, purge), w.held.isEmpty() ? "" : "HELD " + w.held.getFirst());
        }
        double[] feed = {Double.POSITIVE_INFINITY, 0}, vented = {Double.POSITIVE_INFINITY, 0};
        for (int i = 0; i < 6; i++) {
            rig.cycles(1);
            double f = rig.shown().feed(), p = purged(w, purge);
            feed = new double[]{Math.min(feed[0], f), Math.max(feed[1], f)};
            vented = new double[]{Math.min(vented[0], p), Math.max(vented[1], p)};
        }
        System.out.println("PURIFIER_DRUM " + label + " feed " + Arrays.toString(feed) + " purge " + Arrays.toString(vented) + " kg/s, P=" + pressure(w, vessel) + ", tables " + rig.operation().solved());
        rig.sound(label);
        assertEquals(hold, pressure(w, vessel), .2e5, label + ": the purge holds the drum");
        for (double f : feed) assertEquals(wanted / share, f, .03 * wanted / share, label + ": the feed is what the compressor needs");
        for (double p : vented) assertEquals(gas - wanted / share, p, .03 * gas, label + ": the purge takes the rest");
    }

    private static double pressure(EventPathWorld w, long vessel) {
        return w.coordinator.observe(w.registry.owner(vessel)).graph().reservoirs().stream().filter(n -> n.id() == vessel).findFirst().orElseThrow().state().pressure();
    }

    /** The purge valve's flow over its island's last step, kg/s. */
    private static double purged(EventPathWorld w, long valve) {
        var last = w.coordinator.observe(w.registry.owner(valve)).lastResult().orElse(null);
        if (last == null) return 0;
        var graph = last.graph();
        for (int e = 0; e < graph.pipes().size(); e++) {
            var pipe = graph.pipes().get(e);
            if (pipe.control() instanceof FlowControl.ControlValve v && v.source() == FlowControl.ValveSource.PRESSURE) return last.averageMassFlows()[e];
        }
        throw new AssertionError("no purge valve");
    }

    /** A compressor of a set suction flow, m³/s, north of the product's line. */
    private static long compressor(EventPathWorld w, double flow, double bore) {
        PhysicalFluidTopology.Position in = ReactorWorldClosureTest.at(0, Y, -2), out = ReactorWorldClosureTest.at(0, Y, -3);
        var ports = List.of(new PhysicalFluidTopology.Port(in, SOUTH, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.SUCTION),
                new PhysicalFluidTopology.Port(out, NORTH, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.DISCHARGE));
        long id = w.ledger.nextIdentity();
        var device = PhysicalFluidTopology.Device.builder(id, in, Kind.COMPRESSOR, NORTH, new PipeResistance.Geometry(1, bore, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Compressor(flow, 3)).ports(ports).build();
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(device, FluidDeviceSpec.nitrogen(w.catalog), 0))), id + 1, null);
        return id;
    }

    private static void speed(EventPathWorld w, long compressor, double flow) {
        var r = w.registry.registrations().get(compressor);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(compressor, new WorldTopologyLedger.Registration(r.device().withControl(((FlowControl.Compressor) r.device().control()).withDisplacement(flow)), r.spec(), r.revision() + 1))),
                w.ledger.nextIdentity(), null);
    }
}
