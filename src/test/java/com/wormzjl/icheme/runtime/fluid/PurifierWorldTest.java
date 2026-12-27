package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.adsorption.SwingJob;
import com.wormzjl.icheme.science.adsorption.SwingSequencer;
import com.wormzjl.icheme.science.equipment.AdsorberBeds;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The pressure swing adsorber set as a cut unit in the fluid engine (batch 2026-12-25-pressure-swing-adsorption, W2): four beds of
 * 2.6 m charged with activated carbon on the law check's reformer gas, 226 mol/s at 21.5 bar, at the game's time factor. Its bed cycles
 * are solved at once. The law check's own unit on this gas (`unit_carbon_time`) gives no product in its first bed cycle and full product
 * from its third.
 */
final class PurifierWorldTest {
    private static final int Y = 64, CYCLE = PurifierOperation.CYCLE_TICKS;
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final PhysicalFluidTopology.Direction NORTH = PhysicalFluidTopology.Direction.NORTH, SOUTH = PhysicalFluidTopology.Direction.SOUTH, EAST = PhysicalFluidTopology.Direction.EAST,
            WEST = PhysicalFluidTopology.Direction.WEST;
    private static final String CARBON = "activated_carbon";
    private static final AdsorberCharge.Size BEDS = new AdsorberCharge.Size(2.6, 4);
    /** The set's pressures, Pa; the gas's temperature, K; its flow, mol/s; the lines' bore, m. */
    private static final double SET = 21.5e5, TAIL = 1.5e5, KELVIN = 310, FLOW = 226, BORE = .25;
    private static final Map<String, Double> GAS = Map.of("Hydrogen", .755, "CarbonDioxide", .175, "Methane", .04, "CarbonMonoxide", .025, "Nitrogen", .005);
    private static final Map<String, Double> LEAN = Map.of("Hydrogen", .7, "CarbonDioxide", .22, "Methane", .05, "CarbonMonoxide", .025, "Nitrogen", .005);

    @BeforeAll static void theGamesPace() {
        EventPathWorld.time = SimulationTime.of(SimulationTime.DEFAULT_FACTOR);
    }

    @AfterAll static void theTestsPace() {
        EventPathWorld.time = SimulationTime.ONLINE;
    }

    // ---- The rig ----

    private static double[] moles(Map<String, Double> gas) {
        var moles = new double[MODEL.components().size()];
        gas.forEach((id, n) -> moles[MODEL.components().indexOf(id)] = n);
        return moles;
    }

    private static double mass(double[] moles) {
        double kg = 0;
        for (int i = 0; i < moles.length; i++) kg += moles[i] * MODEL.molecularWeights()[i];
        return kg;
    }

    /** {@code gas} at the set's own feed pressure and 2 bar more. */
    private static FluidDeviceSpec source(Map<String, Double> gas) {
        var n = moles(gas);
        double total = Arrays.stream(n).sum();
        return new FluidDeviceSpec(1, KELVIN, SET + 2.5e5, Arrays.stream(n).map(x -> x / total).toArray());
    }

    /** The mass flow of {@code flow} mol/s of {@code gas}, kg/s. */
    private static double rate(Map<String, Double> gas, double flow) {
        return flow * mass(moles(gas)) / Arrays.stream(moles(gas)).sum();
    }

    private static FluidDeviceSpec.Purifier settings(boolean run) {
        return new FluidDeviceSpec.Purifier(SET, TAIL, FluidDeviceSpec.Purifier.StepMode.TIME, 150, 1.4, 1.2, FluidDeviceSpec.Purifier.MOST_EQUALIZATIONS, run);
    }

    /** The set's full charge, kg. */
    private static double full() {
        return full(BEDS);
    }

    private static double full(AdsorberCharge.Size beds) {
        return beds.beds() * Math.PI / 4 * beds.diameter() * beds.diameter() * AdsorberBeds.depth(beds.diameter()) * MaterialRuntime.active().adsorbents().adsorbents().get(CARBON).bulkDensity();
    }

    /** One engine cycle's bookings on the unit's accounts, on the world list: the feed taken, the product and the tail gas. */
    private record Cycle(double[] feed, double[] product, double[] tail, double feedEnergy, double productEnergy, double tailEnergy) {
    }

    /** A set at {@code node}, its feed to the south, its product to the north, its tail gas to the east, with what its lines booked. */
    static final class Rig {
        final EventPathWorld w;
        final long id;
        final ReactorWorldClosureTest.Booked booked;
        /** What each booked slice of the product's line drew, kg/s. */
        final List<Double> products = new ArrayList<>();

        Rig(EventPathWorld w, FluidDeviceSpec.Purifier settings, double kilograms) {
            this(w, settings, kilograms, BEDS);
        }

        Rig(EventPathWorld w, FluidDeviceSpec.Purifier settings, double kilograms, AdsorberCharge.Size beds) {
            this.w = w;
            w.purifiers();
            var node = ReactorWorldClosureTest.at(0, Y, 0);
            var ports = List.of(new PhysicalFluidTopology.Port(node, SOUTH, PassiveNetwork.PhasePort.BULK), new PhysicalFluidTopology.Port(node, NORTH, PassiveNetwork.PhasePort.BULK),
                    new PhysicalFluidTopology.Port(node, EAST, PassiveNetwork.PhasePort.BULK));
            double height = AdsorberBeds.depth(beds.diameter());
            id = w.placePurifier(node, ports, VesselGeometry.round(VesselGeometry.Form.VERTICAL_DRUM, beds.diameter(), height, 0, 0), settings);
            w.beds.put(id, beds);
            w.runTo(w.ledger.onlineTick() + 1);
            if (kilograms > 0) charge(new PurifierUnit.Charge(CARBON, kilograms));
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

        void charge(PurifierUnit.Charge value) {
            w.ledger.purifier(unit().withCharge(value));
        }

        PurifierUnit unit() {
            return w.purifiers.unit(id);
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

        /** The bookings of the last cycle that ran; null where it took no feed. */
        Cycle last() {
            return at(operation().nextCycle(id) - CYCLE);
        }

        /** The bookings of the cycle at {@code tick}, of the last few; null where it took no feed. */
        Cycle at(long tick) {
            PurifierUnit.Entry feed = null, product = null, tail = null;
            for (var e : unit().state().logs()) {
                if (e.start() != tick || e.end() != tick) continue;
                switch (e.nozzle()) {
                    case FEED -> feed = e;
                    case PRODUCT -> product = e;
                    case REGENERATION_OUTLET -> tail = e;
                }
            }
            return feed == null ? null : new Cycle(feed.moles(), product.moles(), tail.moles(), feed.energy(), product.energy(), tail.energy());
        }

        Long island(PurifierCut.Nozzle nozzle) {
            return w.registry.portOwner(PurifierCut.identity(id, nozzle, true));
        }

        /** The pressure each port node stands at on its island, Pa: the feed's, the product's, the tail gas's. */
        List<Double> ports() {
            var out = new ArrayList<Double>();
            for (var nozzle : List.of(PurifierCut.Nozzle.FEED, PurifierCut.Nozzle.PRODUCT, PurifierCut.Nozzle.REGENERATION_OUTLET)) {
                long node = PurifierCut.identity(id, nozzle, true);
                for (var r : w.coordinator.snapshot(island(nozzle)).graph().reservoirs()) if (r.id() == node) out.add(r.state().pressure());
            }
            return out;
        }

        /** What the unit holds, accounts and beds: the moles by component, the energy, then each tag by carrier. */
        double[] held() {
            int n = w.model.components().size(), q = w.model.tagModel().tagCount();
            double[] out = new double[n + 1 + q * n];
            for (var h : unit().holdings()) {
                for (int i = 0; i < n; i++) out[i] += h.account().moles()[i];
                out[n] += h.account().energy();
                var kg = (h.tags() == null ? w.model.tagModel().defaults(h.account().moles()) : AccountTags.onAxis(h.tags(), w.model.tagModel())).kg();
                for (int g = 0; g < q; g++) for (int c = 0; c < n; c++) out[n + 1 + g * n + c] += kg[g][c];
            }
            return out;
        }

        /** Every component, the energy and every tag over {@code run}: what the lines brought less what they took is what the unit gained, to 1e-12 of what passed. */
        void closes(Runnable run, String label) {
            Arrays.fill(booked.moles, 0);
            booked.energy = booked.gross = booked.grossMoles = 0;
            for (var row : booked.tags) Arrays.fill(row, 0);
            double[] before = held();
            run.run();
            double[] after = held();
            int size = w.model.components().size();
            double moles = 0, tags = 0;
            for (int i = 0; i < size; i++) moles = Math.max(moles, Math.abs(after[i] - before[i] - booked.moles[i]) / booked.grossMoles);
            double energy = Math.abs(after[size] - before[size] - booked.energy) / booked.gross;
            for (int g = 0; g < booked.tags.length; g++) for (int c = 0; c < size; c++) tags = Math.max(tags, Math.abs(after[size + 1 + g * size + c] - before[size + 1 + g * size + c] - booked.tags[g][c]));
            System.out.println("PURIFIER_CLOSURE " + label + " moles=" + moles + " of " + booked.grossMoles + " mol, energy=" + energy + " tags_kg=" + tags);
            assertTrue(moles <= 1e-12, label + ": the components close: " + moles);
            assertTrue(energy <= 1e-12, label + ": the energy closes: " + energy);
            assertTrue(tags <= 1e-12 * booked.grossMoles, label + ": the tags close: " + tags);
        }

        /** Edits what stands at {@code x}, {@code z}, and runs until the edit has applied. */
        void edit(int x, int z, UnaryOperator<WorldTopologyLedger.Registration> change) {
            var was = w.registry.at(ReactorWorldClosureTest.at(x, Y, z)).orElseThrow();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(was.device().id(), change.apply(was))), w.ledger.nextIdentity(), null);
            w.runTo(w.ledger.onlineTick() + CYCLE);
            assertFalse(w.ledger.hasPendingEvents(), "the edit applied");
        }

        void set(FluidDeviceSpec.Purifier settings) {
            edit(0, 0, r -> new WorldTopologyLedger.Registration(r.device(), r.spec().withPurifier(settings), r.revision() + 1));
        }

        /** The feed is {@code gas} at {@code flow} mol/s from now on. */
        void feed(Map<String, Double> gas, double flow) {
            edit(0, 4, r -> new WorldTopologyLedger.Registration(r.device(), source(gas), r.revision() + 1));
            edit(0, 2, r -> new WorldTopologyLedger.Registration(r.device().withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, rate(gas, flow), new UUID(8, 1), 1)), r.spec(), r.revision() + 1));
        }

        void switched(boolean on) {
            edit(0, 4, r -> new WorldTopologyLedger.Registration(r.device().withGeneratorEnabled(on), r.spec(), r.revision() + 1));
        }

        void sound(String label) {
            for (var nozzle : PurifierCut.Nozzle.values()) if (island(nozzle) != null && !w.held.isEmpty()) System.out.println("PURIFIER_LINE " + nozzle + " " + w.describe(island(nozzle)));
            assertTrue(w.held.isEmpty(), label + ": no held island: " + w.held);
            assertEquals(0, w.purifiers.overdrawn(), label + ": no account overdrawn");
            assertEquals(0, w.purifiers.clamped(), 1e-9, label + ": no account clamped");
        }
    }

    private static void line(EventPathWorld w, int x, int z, PhysicalFluidTopology.Direction in) {
        w.place(x, Y, z, Kind.PIPE, in, BORE);
    }

    private static void sink(EventPathWorld w, int x, int z, PhysicalFluidTopology.Direction in, double pressure) {
        w.place(x, Y, z, Kind.VOID, in, at(pressure, w), BORE);
    }

    private static FluidDeviceSpec at(double pressure, EventPathWorld w) {
        return new FluidDeviceSpec(1, 298.15, pressure, FluidDeviceSpec.nitrogen(w.catalog).composition());
    }

    /** The set with {@code gas} metered to it at {@code flow} mol/s, a void a bar under its product and one at the atmosphere under its tail gas. */
    private static Rig alone(Map<String, Double> gas, double flow, FluidDeviceSpec.Purifier settings, double kilograms) {
        return alone(gas, flow, settings, kilograms, BEDS);
    }

    private static Rig alone(Map<String, Double> gas, double flow, FluidDeviceSpec.Purifier settings, double kilograms, AdsorberCharge.Size beds) {
        var rig = open(gas, settings, kilograms, beds);
        rig.edit(0, 2, r -> new WorldTopologyLedger.Registration(r.device().withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, rate(gas, flow), new UUID(8, 1), 1)), r.spec(), r.revision() + 1));
        line(rig.w, 1, 0, EAST);
        sink(rig.w, 2, 0, EAST, 101325);
        return rig;
    }

    /** The set with its feed's and product's lines, the feed's meter wide open and no tail line. */
    private static Rig open(Map<String, Double> gas, FluidDeviceSpec.Purifier settings, double kilograms, AdsorberCharge.Size beds) {
        var w = new EventPathWorld();
        w.runTo(100);
        var rig = new Rig(w, settings, kilograms, beds);
        line(w, 0, 1, NORTH);
        w.place(0, Y, 2, Kind.VALVE, NORTH, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 100, new UUID(8, 1), 1), null, BORE);
        line(w, 0, 3, NORTH);
        w.place(0, Y, 4, Kind.GENERATOR, NORTH, source(gas), BORE);
        line(w, 0, -1, NORTH);
        sink(w, 0, -2, NORTH, SET - 1e5);
        return rig;
    }

    static Rig alone() {
        return alone(GAS, FLOW, settings(true), full());
    }

    private static double sum(double[] x) {
        return Arrays.stream(x).sum();
    }

    private static void print(String label, PurifierOperation.Shown s) {
        if (s == null) return;
        var b = s.bed();
        System.out.printf(Locale.ROOT, "PURIFIER %s feed=%.4f product=%.4f tail=%.4f kg/s T=%.2f K tail T=%.2f K H2=%.2f lost=%.2f mol/s purity=%.6f recovery=%.4f phase=%.3f of %.0f s holdup=%.0f mol %s%n", label, s.feed(), s.product(), s.offGas(),
                s.temperature(), b == null ? Double.NaN : b.tailTemperature(), s.hydrogen(), s.hydrogenLost(), b == null ? Double.NaN : b.purity(), b == null ? Double.NaN : b.recovery(), b == null ? Double.NaN : b.phase(),
                b == null ? Double.NaN : b.seconds(), b == null ? 0 : b.holdup(), s.notices());
    }

    // ---- The tests ----

    /**
     * The unit books, engine cycle by engine cycle, what a sequencer fed the same gas gives on the same bed cycles. Built without gas it
     * gives no product in its first bed cycle and full product from its third.
     */
    @Test void aSteadyFeedBooksTheSequencersCycles() {
        var rig = alone();
        var solves = new ArrayList<SwingJob.Solved>();
        var jobs = new ArrayList<SwingJob.Job>();
        rig.operation().solves((unit, model, job, done) -> {
            var outcome = SwingJob.solve(model, job, () -> {
            });
            jobs.add(job);
            solves.add(assertInstanceOf(SwingJob.Solved.class, outcome));
            done.accept(outcome);
            return true;
        });
        SwingSequencer direct = null;
        int[] places = null;
        double seconds = rig.w.coordinator.time().seconds(CYCLE);
        double[] made = null, rest = null;
        var products = new ArrayList<Double>();
        int bedCycles = 0;
        long next = rig.operation().nextCycle(rig.id);
        for (int k = 0; k < 160; k++) {
            // A cycle runs once its lines have booked through its tick.
            while (rig.operation().nextCycle(rig.id) == next) rig.w.runTo(rig.w.ledger.onlineTick() + 1);
            var cycle = rig.at(next);
            next += CYCLE;
            if (cycle == null) continue;
            if (direct == null) {
                var held = jobs.getFirst().held();
                places = held.stream().mapToInt(MODEL.components()::indexOf).toArray();
                double volume = Math.PI * BEDS.diameter() * BEDS.diameter() / 4 * jobs.getFirst().height();
                direct = new SwingSequencer(new SwingSequencer.Program(4, 2, SwingSequencer.StepMode.TIME, 150, 1.4, 1.2, SET + 5e4, TAIL), volume, places.length);
                made = new double[places.length];
                rest = new double[places.length];
            }
            double[] f = Arrays.stream(places).mapToDouble(c -> cycle.feed()[c]).toArray();
            if (direct.due(f, seconds)) {
                var request = direct.request(f, seconds, KELVIN);
                var asked = jobs.get(bedCycles).request();
                assertEquals(request.feed().flow(), asked.feed().flow(), 1e-9 * request.feed().flow(), "the flow of bed cycle " + bedCycles);
                assertArrayEquals(request.feed().shares(), asked.feed().shares(), 1e-9, "the shares of bed cycle " + bedCycles);
                assertEquals(request.fill(), asked.fill());
                assertEquals(bedCycles == 0, jobs.get(bedCycles).profile() == null, "the model bed goes on");
                direct.start(solves.get(bedCycles++).result());
                products.add(0.);
            }
            direct.book(f, seconds, KELVIN, made, rest);
            double all = sum(cycle.feed());
            // Each part of the product leaves at the enthalpy of the bed cycle that made it.
            double old = direct.endedProduct(), enthalpy = (1 - old) * solves.get(bedCycles - 1).readings().productEnthalpy() + (old > 0 ? old * solves.get(bedCycles - 2).readings().productEnthalpy() : 0);
            assertEquals(enthalpy * sum(cycle.product()), cycle.productEnergy(), 1e-9 * Math.abs(cycle.productEnergy()), "the product's energy in cycle " + k);
            for (int i = 0; i < places.length; i++) {
                assertEquals(made[i], cycle.product()[places[i]], 1e-9 * all, "product in cycle " + k);
                assertEquals(rest[i], cycle.tail()[places[i]], 1e-9 * all, "tail gas in cycle " + k);
                assertEquals(direct.holdup()[i], rig.unit().holdup().moles()[places[i]], 1e-9 * all, "holdup in cycle " + k);
            }
            products.set(products.size() - 1, products.getLast() + sum(cycle.product()));
            if (k < 12 || k % 10 == 0) print("start " + k, rig.shown());
        }
        assertEquals(bedCycles, solves.size(), "one solve a bed cycle");
        System.out.println("PURIFIER_START products a bed cycle, mol: " + products + "; steps " + solves.stream().map(s -> s.readings().steps()).toList());
        assertTrue(products.size() >= 5, "bed cycles " + products.size());
        assertEquals(0, products.get(0), 1e-6, "no product while the beds fill");
        assertTrue(products.get(1) > .2 * products.get(2) && products.get(1) < .7 * products.get(2), "part product in the second bed cycle");
        assertEquals(80e3, products.get(2), .1 * 80e3, "full product from the third bed cycle (the law check: 80 kmol)");
        var shown = rig.shown();
        assertEquals(rate(GAS, FLOW), shown.feed(), .01 * rate(GAS, FLOW), "it takes the metered feed");
        assertTrue(shown.bed().purity() > .9999, "purity " + shown.bed().purity());
        assertEquals(.755 * FLOW * shown.bed().recovery(), shown.hydrogen(), .02 * .755 * FLOW, "the hydrogen kept");
        assertTrue(shown.notices().isEmpty(), "nothing to say: " + shown.notices());
        // At a steady state the tail gas carries what the product leaves of the feed's energy.
        assertTrue(shown.bed().tailTemperature() > 250 && shown.bed().tailTemperature() < KELVIN + 1, "the tail gas at " + shown.bed().tailTemperature());
        rig.sound("start");
    }

    /** Every compound and the energy close over 500 cycles with two changes of the feed, a hold of 90 cycles and a changed program. */
    @Test void everyCompoundAndTheEnergyClose() {
        var rig = alone();
        rig.closes(() -> {
            rig.cycles(150);
            rig.feed(LEAN, FLOW);
            rig.cycles(98);
            rig.switched(false);
            rig.cycles(5);
            double[] stands = rig.unit().holdup().moles();
            double phase = rig.shown().bed().phase();
            rig.cycles(85);
            assertArrayEquals(stands, rig.unit().holdup().moles(), "the beds hold what they held");
            assertEquals(phase, rig.shown().bed().phase(), "and the clock stands");
            rig.switched(true);
            rig.cycles(47);
            rig.set(new FluidDeviceSpec.Purifier(SET, TAIL, FluidDeviceSpec.Purifier.StepMode.FEED_VOLUME, 150, 1.2, 1, 1, true));
            rig.feed(GAS, .5 * FLOW);
            rig.cycles(105);
        }, "changes");
        print("after the changes", rig.shown());
        assertEquals(1, rig.shown().bed().program().equalizations(), "the changed program runs");
        assertNull(rig.shown().bed().pending());
        assertTrue(rig.shown().product() > 0);
        rig.sound("changes");
    }

    /** A set stopped where its bed cycle ends, or without feed there, stands and goes on: the next bed cycle starts with the feed's return. */
    @Test void aStopWhereABedCycleEndsHoldsIt() {
        for (boolean stop : new boolean[]{true, false}) {
            var rig = alone();
            rig.cycles(70);
            // A shut source leaves the line's gas for a cycle or two more; a stop takes nothing at once.
            while (rig.shown().bed().phase() < (stop ? .98 : .92)) rig.cycles(1);
            rig.closes(() -> {
                if (stop) rig.set(settings(false));
                else rig.switched(false);
                rig.cycles(4);
                double[] stands = rig.unit().holdup().moles();
                long solved = rig.operation().solved();
                double stored = rig.unit().state().swing().sequencer().reservoir();
                System.out.println("PURIFIER_STOP at " + rig.shown().bed().phase());
                assertTrue(rig.shown().bed().phase() > .95, "in the last engine cycles: " + rig.shown().bed().phase());
                rig.cycles(20);
                assertArrayEquals(stands, rig.unit().holdup().moles(), "the beds hold what they held");
                assertEquals(solved, rig.operation().solved(), "no bed cycle without feed");
                assertEquals(stored, rig.unit().state().swing().sequencer().reservoir(), "and store what they stored");
                if (stop) rig.set(settings(true));
                else rig.switched(true);
                rig.cycles(8);
                assertTrue(rig.operation().solved() > solved, "the next bed cycle started");
                assertEquals(sum(stands), sum(rig.unit().holdup().moles()), .02 * sum(stands), "from what the beds held");
            }, stop ? "stopped at the end of a bed cycle" : "no feed at the end of a bed cycle");
            rig.sound("a stop at the end of a bed cycle");
        }
    }

    /** A changed setting waits for the next bed cycle and is shown as waiting; a lower product pressure lets the beds down to it. */
    @Test void aChangedProgramStartsWithTheNextBedCycle() {
        var rig = alone();
        rig.cycles(70);
        while (rig.shown().bed().phase() > .5) rig.cycles(1);
        var before = rig.shown().bed().program();
        rig.edit(0, -2, r -> new WorldTopologyLedger.Registration(r.device(), at(.8 * SET - 1e5, rig.w), r.revision() + 1));
        rig.set(new FluidDeviceSpec.Purifier(.8 * SET, TAIL, FluidDeviceSpec.Purifier.StepMode.TIME, 200, 1.4, 1.2, 2, true));
        rig.cycles(1);
        assertEquals(before, rig.shown().bed().program());
        assertEquals(200, rig.shown().bed().pending().adsorptionSeconds(), "it waits");
        rig.cycles(35);
        assertNull(rig.shown().bed().pending());
        assertEquals(800, rig.shown().bed().seconds(), 1e-9);
        assertEquals(.8 * SET + 5e4, rig.shown().bed().program().high(), 1e-6);
        assertTrue(rig.shown().notices().isEmpty(), "the beds are let down: " + rig.shown().notices());
        assertEquals(rate(GAS, FLOW), rig.shown().feed(), .01 * rate(GAS, FLOW), "it takes the metered feed");
        rig.sound("a changed program");
    }

    /**
     * A controller's plan (W3) runs in the setting's place, within its range, from the next bed cycle, and leaves the stored settings;
     * a plan of off stops the set and one of on starts a stopped one; without a plan the stored settings run.
     */
    @Test void aControllersPlanRunsInTheSettingsPlace() {
        var rig = alone();
        double[] plan = {Double.NaN, Double.NaN};
        rig.w.purifiers.controlPlans(new PurifierCut.Plans() {
            @Override public double stepTime(long id) {
                return id == rig.id ? plan[0] : Double.NaN;
            }

            @Override public double stepFeed(long id) {
                return Double.NaN;
            }

            @Override public double purge(long id) {
                return Double.NaN;
            }

            @Override public double run(long id) {
                return id == rig.id ? plan[1] : Double.NaN;
            }
        });
        rig.cycles(70);
        while (rig.shown().bed().phase() > .5) rig.cycles(1);
        assertNull(rig.w.purifiers.held(rig.id));
        assertEquals(150, rig.shown().bed().program().adsorptionSeconds());
        plan[0] = 90;
        rig.cycles(1);
        assertEquals(90, rig.shown().bed().pending().adsorptionSeconds(), "it waits for the next bed cycle");
        assertEquals(90, rig.w.purifiers.held(rig.id).adsorptionSeconds());
        rig.cycles(35);
        assertEquals(90, rig.shown().bed().program().adsorptionSeconds());
        assertEquals(360, rig.shown().bed().seconds(), 1e-9);
        plan[0] = 1;
        assertEquals(10, rig.w.purifiers.held(rig.id).adsorptionSeconds(), "a plan stands within the setting's range");
        plan[0] = Double.NaN;
        plan[1] = 0;
        rig.cycles(2);
        assertTrue(rig.shown().said().stream().anyMatch(n -> n.notice() == PurifierOperation.Notice.SEQUENCER_STOPPED), "" + rig.shown().notices());
        assertEquals(settings(true), rig.w.ledger.active().get(rig.id).spec().purifier(), "the stored settings stand");
        rig.set(settings(false));
        plan[1] = 1;
        rig.cycles(30);
        assertFalse(rig.shown().said().stream().anyMatch(n -> n.notice() == PurifierOperation.Notice.SEQUENCER_STOPPED), "the plan runs a stopped set");
        assertEquals(150, rig.shown().bed().program().adsorptionSeconds(), "with no plan the stored time runs");
        plan[1] = Double.NaN;
        rig.cycles(2);
        assertTrue(rig.shown().said().stream().anyMatch(n -> n.notice() == PurifierOperation.Notice.SEQUENCER_STOPPED), "with no plan the stored switch stands");
        rig.sound("a controller's plans");
    }

    /** Beds that fill give no product and say so; the first bed cycle that gives some ends it. */
    @Test void aBedCycleWithNoProductSaysSo() {
        var rig = alone();
        boolean said = false;
        for (int k = 0; k < 100; k++) {
            rig.cycles(1);
            var shown = rig.shown();
            if (shown == null || shown.bed() == null || !(shown.feed() > 0)) continue;
            boolean none = shown.said().stream().anyMatch(s -> s.notice() == PurifierOperation.Notice.NO_NET_PRODUCT);
            if (none) assertEquals(0, shown.product(), 1e-9, "in cycle " + k);
            said |= none;
        }
        assertTrue(said, "the first bed cycle keeps all its gas");
        assertTrue(rig.shown().product() > 0);
        assertTrue(rig.shown().said().isEmpty(), "" + rig.shown().said());
    }

    /** A pressure set is its port's: an edit of the tail's recompiles the tail port at it as an edit of the product's does the product's, and no other port moves. */
    @Test void anEditedPressureSetMovesItsPort() {
        var rig = alone();
        rig.cycles(3);
        assertEquals(List.of(SET + 5e4, SET, TAIL), rig.ports());
        rig.set(new FluidDeviceSpec.Purifier(SET, 2 * TAIL, FluidDeviceSpec.Purifier.StepMode.TIME, 150, 1.4, 1.2, 2, true));
        assertEquals(List.of(SET + 5e4, SET, 2 * TAIL), rig.ports());
        rig.set(new FluidDeviceSpec.Purifier(.9 * SET, 2 * TAIL, FluidDeviceSpec.Purifier.StepMode.TIME, 150, 1.4, 1.2, 2, true));
        assertEquals(List.of(.9 * SET + 5e4, .9 * SET, 2 * TAIL), rig.ports());
        rig.sound("edited pressure sets");
    }

    /** A set that cannot run takes no feed and says why; what it lacks starts it. */
    @Test void aSetThatCannotRunTakesNothing() {
        shut(settings(true), 0, BEDS, PurifierOperation.Notice.NO_ADSORBENT.text);
        shut(settings(true), .24 * full(), BEDS, PurifierOperation.Notice.LOW_CHARGE.text);
        shut(settings(false), full(), BEDS, PurifierOperation.Notice.SEQUENCER_STOPPED.text);
        shut(settings(true).withProductSet(0), full(), BEDS, PurifierOperation.Notice.NO_SET.text);
        shut(settings(true), full(), new AdsorberCharge.Size(2.6, 1), PurifierOperation.Notice.ONE_BED.text);
        shut(new FluidDeviceSpec.Purifier(SET, SET + 5e4, FluidDeviceSpec.Purifier.StepMode.TIME, 150, 1.4, 1.2, 2, true), full(), BEDS, PurifierOperation.Notice.TAIL_PRESSURE.text);
    }

    private static void shut(FluidDeviceSpec.Purifier settings, double kilograms, AdsorberCharge.Size beds, String notice) {
        var rig = alone(GAS, FLOW, settings, kilograms, beds);
        rig.cycles(8);
        assertNotNull(rig.shown(), notice);
        assertTrue(rig.shown().notices().getFirst().startsWith(notice), notice + ": " + rig.shown().notices());
        assertEquals(0, rig.shown().feed(), notice);
        assertEquals(0, sum(rig.held()), 1e-9, notice + ": nothing came in");
        assertEquals(0, rig.operation().solved(), notice);
        rig.w.beds.put(rig.id, BEDS);
        rig.charge(new PurifierUnit.Charge(CARBON, full()));
        rig.set(settings(true));
        rig.cycles(10);
        assertEquals(rate(GAS, FLOW), rig.shown().feed(), .02 * rate(GAS, FLOW), notice + ": it runs once it can");
        rig.sound(notice);
    }

    /** What the adsorbent has no record of leaves whole with the tail gas, and is named; a gas it holds nothing of passes to the tail. */
    @Test void aCompoundWithNoRecordLeavesWithTheTailGas() {
        var gas = Map.of("Hydrogen", .755, "CarbonDioxide", .175, "Methane", .04, "Propane", .03);
        var rig = alone(gas, FLOW, settings(true), full());
        rig.cycles(75);
        int propane = MODEL.components().indexOf("Propane");
        for (int k = 0; k < 5; k++) {
            rig.cycles(1);
            var cycle = rig.last();
            assertEquals(cycle.feed()[propane], cycle.tail()[propane], "in cycle " + k);
            assertEquals(0, cycle.product()[propane]);
        }
        assertTrue(rig.shown().notices().stream().anyMatch(n -> n.startsWith(PurifierOperation.Notice.NOT_HELD.text) && n.contains("Propane")), "it is named: " + rig.shown().notices());
        assertTrue(rig.shown().product() > 0);
        rig.sound("propane");

        var alone = alone(Map.of("Propane", 1.), 20, settings(true), full());
        alone.closes(() -> alone.cycles(20), "propane alone");
        assertEquals(0, alone.operation().solved(), "no bed cycle on a gas the beds do not hold");
        assertEquals(alone.shown().feed(), alone.shown().offGas(), 1e-12);
        alone.sound("propane alone");
    }

    /** A wet feed: every model's list ends in water, so the bed cycle is solved on it, and the water leaves whole with the tail gas. */
    @Test void aWetFeedRunsAndItsWaterLeavesWithTheTailGas() {
        var gas = Map.of("Hydrogen", .755, "CarbonDioxide", .175, "Methane", .068, "Water", .002);
        var rig = alone(gas, FLOW, settings(true), full());
        rig.closes(() -> rig.cycles(75), "wet");
        print("wet", rig.shown());
        int water = MODEL.components().indexOf("Water");
        var cycle = rig.last();
        assertTrue(cycle.feed()[water] > 0, "the feed brings water");
        assertEquals(cycle.feed()[water], cycle.tail()[water]);
        assertEquals(0, cycle.product()[water]);
        assertTrue(rig.shown().product() > 0);
        assertTrue(rig.shown().notices().stream().anyMatch(n -> n.startsWith(PurifierOperation.Notice.NOT_HELD.text) && n.contains("Water")), "it is named: " + rig.shown().notices());
        rig.sound("wet");
    }

    /** A shut tail line shuts the feed: the tail gas fills its account and no more comes in. */
    @Test void aShutTailLineShutsTheFeed() {
        var rig = open(GAS, settings(true), full(), BEDS);
        line(rig.w, 1, 0, EAST);
        rig.w.place(2, Y, 0, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 0, new UUID(8, 3), 1), null, BORE);
        line(rig.w, 3, 0, EAST);
        sink(rig.w, 4, 0, EAST, 101325);
        rig.edit(0, 2, r -> new WorldTopologyLedger.Registration(r.device().withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, rate(GAS, FLOW), new UUID(8, 1), 1)), r.spec(), r.revision() + 1));
        for (int k = 0; k < 10; k++) {
            rig.cycles(20);
            print("shut tail " + 20 * (k + 1) + " held=" + mass(rig.unit().held(PurifierCut.Nozzle.REGENERATION_OUTLET).account().moles()) + " kg", rig.shown());
        }
        double before = mass(rig.unit().held(PurifierCut.Nozzle.REGENERATION_OUTLET).account().moles());
        rig.cycles(20);
        assertEquals(0, rig.shown().feed(), 1e-3 * rate(GAS, FLOW), "it takes no feed");
        assertEquals(before, mass(rig.unit().held(PurifierCut.Nozzle.REGENERATION_OUTLET).account().moles()), 1e-3 * before, "the tail gas account stands");
        rig.sound("a shut tail line");
    }

    /** The feed is held at the speed that lifts the pellets, with its notice: a set under a wide open feed line. */
    @Test void aFeedThatWouldLiftTheBedsIsHeld() {
        // Beds small enough for the line to lift.
        var small = new AdsorberCharge.Size(1, BEDS.beds());
        var rig = open(GAS, settings(true), full(small), small);
        line(rig.w, 1, 0, EAST);
        sink(rig.w, 2, 0, EAST, 101325);
        rig.cycles(90);
        double most = 0;
        for (int k = 0; k < 10; k++) {
            rig.cycles(1);
            most = Math.max(most, rig.shown().bed().speed() / rig.shown().bed().lift());
        }
        print("wide open", rig.shown());
        System.out.println("PURIFIER_LIFT speed over lifting speed at most " + most);
        assertTrue(rig.shown().notices().stream().anyMatch(n -> n.startsWith(PurifierOperation.Notice.BED_LIFTING.text)), "it says so: " + rig.shown().notices());
        assertEquals(1, most, .05, "the gas goes at the lifting speed");
        rig.sound("wide open");
    }

    /** A feed too small, or too large, for the feed set per step runs the sequencer's longest, or shortest, step and says so. */
    @Test void aFeedVolumeOutsideTheSequencersRangeRunsItsLimitAndSaysSo() {
        var small = new AdsorberCharge.Size(1, BEDS.beds());
        volumes(BEDS, 4, 1.2, PurifierOperation.Notice.LONGEST_STEP.text, 3600);
        volumes(small, 170, .6, PurifierOperation.Notice.SHORTEST_STEP.text, 10);
        volumes(BEDS, FLOW, 1.2, null, 0);
    }

    private static void volumes(AdsorberCharge.Size beds, double flow, double volumes, String notice, double seconds) {
        var rig = alone(GAS, flow, new FluidDeviceSpec.Purifier(SET, TAIL, FluidDeviceSpec.Purifier.StepMode.FEED_VOLUME, 150, volumes, 1.2, FluidDeviceSpec.Purifier.MOST_EQUALIZATIONS, true), full(beds), beds);
        // A set asks for a bed's volume of feed in four cycles until it makes product: the large feed comes after that.
        rig.cycles(PurifierOperation.Notice.SHORTEST_STEP.text.equals(notice) ? 60 : 12);
        print(flow + " mol/s", rig.shown());
        if (seconds == 3600) assertEquals(List.of(PurifierOperation.Notice.LONGEST_STEP), rig.shown().said().stream().map(PurifierOperation.Said::notice).filter(n -> n != PurifierOperation.Notice.NO_NET_PRODUCT).toList(), "by name");
        var steps = rig.shown().notices().stream().filter(n -> n.startsWith(PurifierOperation.Notice.LONGEST_STEP.text) || n.startsWith(PurifierOperation.Notice.SHORTEST_STEP.text)).toList();
        assertEquals(notice == null ? 0 : 1, steps.size(), "notices " + rig.shown().notices());
        if (notice == null) return;
        assertTrue(steps.getFirst().startsWith(notice), steps.getFirst());
        assertEquals(4 * seconds, rig.shown().bed().seconds(), 1e-9);
        assertTrue(rig.shown().feed() > 0, "it runs");
        rig.sound(notice);
    }

    /** A refused bed cycle keeps the last one for one more; with none the set takes nothing and the same feed is not asked again. */
    @Test void aRefusedBedCycleKeepsTheLastOne() {
        var rig = alone();
        rig.cycles(75);
        rig.operation().solves((unit, model, job, done) -> {
            done.accept(new SwingJob.Refused("the test's"));
            return true;
        });
        double product = rig.shown().product();
        long asked = rig.operation().solved();
        rig.cycles(60);
        print("refused", rig.shown());
        assertTrue(rig.shown().notices().getFirst().startsWith(PurifierOperation.Notice.CYCLE_REFUSED.text), "it says why: " + rig.shown().notices());
        assertEquals(product, rig.shown().product(), .02 * product, "the last bed cycle goes on");
        assertTrue(rig.operation().solved() - asked >= 2 && rig.operation().solved() - asked <= 3, "asked once a bed cycle: " + (rig.operation().solved() - asked));
        rig.operation().solves(PurifierOperation.INLINE);
        rig.cycles(35);
        assertTrue(rig.shown().notices().isEmpty(), "solved again: " + rig.shown().notices());

        var first = alone();
        // the first ask is not finished by the worker, the second is refused
        int[] calls = {0};
        first.operation().solves((unit, model, job, done) -> {
            done.accept(calls[0]++ == 0 ? null : new SwingJob.Refused("the test's"));
            return true;
        });
        first.cycles(20);
        double held = mass(first.unit().held(PurifierCut.Nozzle.FEED).account().moles());
        long refused = first.operation().solved();
        first.cycles(40);
        assertTrue(first.shown().notices().getFirst().startsWith(PurifierOperation.Notice.CYCLE_REFUSED.text), "it says why: " + first.shown().notices());
        assertEquals(held, mass(first.unit().held(PurifierCut.Nozzle.FEED).account().moles()), 1e-6, "the feed's account stands");
        assertEquals(refused, first.operation().solved(), "the same feed is not asked again");
        first.sound("refused");
    }

    /** A save in the middle of a bed cycle carries it whole; loaded, the unit runs on as if it had not stopped. */
    @Test void aSaveInABedCycleRunsOn() {
        var rig = alone();
        rig.cycles(70);
        while (rig.shown().bed().phase() < .4 || rig.shown().bed().phase() > .7) rig.cycles(1);
        long solved = rig.operation().solved();
        byte[] bytes = FluidCheckpointCodec.encodeTopology(rig.w.ledger.snapshot());
        var saved = FluidCheckpointCodec.decodeTopology(bytes, rig.w.ledger.onlineTick(), key -> MODEL);
        assertArrayEquals(bytes, FluidCheckpointCodec.encodeTopology(saved), "what is read is what was written, to the bit");
        var now = saved.purifiers().get(rig.id).state();
        assertNotNull(now.swing(), "the bed cycle in force is saved");
        assertEquals(rig.unit().state().nextCycle(), now.nextCycle(), "the next cycle");
        var w = new EventPathWorld(1, saved, rig.w.entries());
        w.beds.put(rig.id, BEDS);
        w.purifiers();
        for (int k = 0; k < 40; k++) {
            rig.cycles(1);
            w.runTo(rig.w.ledger.onlineTick());
            var a = rig.unit();
            var b = w.ledger.purifier(rig.id);
            // The feed's line starts its slice again at the load, so the first feed is a little apart; the bed cycle goes on as it was.
            double apart = 0;
            for (int i = 0; i < a.holdup().moles().length; i++) apart = Math.max(apart, Math.abs(a.holdup().moles()[i] - b.holdup().moles()[i]));
            assertEquals(0, apart, (rig.operation().solved() == solved ? 1e-12 : 1e-3) * sum(a.holdup().moles()), "the holdup in cycle " + k);
            assertEquals(a.holdup().energy(), b.holdup().energy(), 1e-3 * sum(a.holdup().moles()) * 1e4, "its energy in cycle " + k);
        }
        assertTrue(w.held.isEmpty(), "no held island after the load: " + w.held);
        assertEquals(rig.operation().solved() - solved, w.purifiers.operation().solved(), "no bed cycle but the next ones is solved");
    }

    /** Its facts alone (a state of another format): the holdup and the charge stand, and the bed cycles start again on them. */
    @Test void aLostStateRebuildsOnTheHoldup() {
        var rig = alone();
        rig.cycles(75);
        var w = onFacts(rig.w, rig.id, BEDS);
        var was = rig.unit();
        assertEquals(was.holdup(), w.ledger.purifier(rig.id).holdup(), "the holdup is a fact");
        assertEquals(was.charge(), w.ledger.purifier(rig.id).charge());
        assertNull(w.ledger.purifier(rig.id).state());
        w.runTo(w.ledger.onlineTick() + 110L * CYCLE);
        rig.cycles(110);
        double product = rig.shown().product();
        print("lost, runs on", rig.shown());
        print("lost, loaded", w.purifiers.operation().shown(rig.id));
        assertTrue(w.held.isEmpty(), "no held island on the facts: " + w.held);
        assertEquals(product, w.purifiers.operation().shown(rig.id).product(), .05 * product, "the product comes back by itself");
    }

    /** The world {@code from}, with unit {@code id} a set of {@code beds}, loaded on its facts alone. */
    private static EventPathWorld onFacts(EventPathWorld from, long id, AdsorberCharge.Size beds) {
        var store = FluidCheckpointStore.memory();
        store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(from.entries()), Optional.of(from.ledger.snapshot()), from.ledger.onlineTick(), key -> key.on(MODEL)));
        var core = store.image().core().copy();
        core.putInt("StateFormat", FluidCheckpointCodec.VERSION + 1);
        CheckpointImages.reseal(core);
        var loaded = FluidCheckpointStore.memory(new FluidCheckpointCodec.Image(core, store.image().packs())).load(core, key -> key.on(MODEL), EventPathWorld.CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS, loaded.route(), loaded.reason());
        var w = new EventPathWorld(1, loaded.world().orElseThrow(), loaded.checkpoint().islands());
        w.beds.put(id, beds);
        w.purifiers();
        return w;
    }

    /**
     * The booked tail's temperature by bed cycle beside the model bed's own, K: {lowest, mean, highest, model} of each of the next
     * {@code bedCycles} bed cycles of unit {@code id}.
     */
    private static List<double[]> tails(EventPathWorld w, long id, int bedCycles, String label) {
        var out = new ArrayList<double[]>();
        SwingJob.Readings now = null;
        double low = 0, high = 0, sum = 0;
        int n = 0;
        while (out.size() < bedCycles) {
            w.runTo(w.ledger.onlineTick() + CYCLE);
            var state = w.ledger.purifier(id).state();
            if (state == null || state.swing() == null) continue;
            var read = state.swing().readings();
            double tail = w.purifiers.operation().shown(id).bed().tailTemperature();
            if (!read.equals(now)) {
                if (n > 0) {
                    out.add(new double[]{low, sum / n, high, now.tailKelvin()});
                    System.out.printf(Locale.ROOT, "PURIFIER_TAIL %s bed cycle %d: booked %.1f, %.1f, %.1f K, the model's %.1f K, product %.1f K%n", label, out.size(), low, sum / n, high, now.tailKelvin(), now.productKelvin());
                }
                now = read;
                low = Double.MAX_VALUE;
                high = sum = n = 0;
            }
            if (Double.isNaN(tail)) continue;
            low = Math.min(low, tail);
            high = Math.max(high, tail);
            sum += tail;
            n++;
        }
        return out;
    }

    /**
     * Over a start the tail gas is booked near the model bed's own temperature: what the beds store is kept apart from what their gas
     * carries. The small beds, driven at the lifting speed, give product of up to 60 K over their feed there; each of their bed cycles is
     * solved on the feed of the one before, and their feed rises by a third over the start and falls to a sixth for a while after a loss.
     */
    @Test void theTailGasIsAsWarmAsTheModelsOverAStart() {
        var rig = alone();
        for (var t : tails(rig.w, rig.id, 8, "2.6 m")) assertEquals(t[3], t[1], 10, "the booked tail of a bed cycle");
        rig.sound("the 2.6 m beds' start");

        var small = new AdsorberCharge.Size(1, BEDS.beds());
        var lifted = alone(GAS, FLOW, settings(true), full(small), small);
        double lowest = Double.MAX_VALUE;
        for (var t : tails(lifted.w, lifted.id, 8, "1 m")) {
            assertEquals(t[3], t[1], 30, "the booked tail of a bed cycle");
            lowest = Math.min(lowest, t[0]);
        }
        // The state is dropped, the holdup and its energy kept: the tail goes on without a step.
        assertTrue(lowest > 250, "no cold tail: " + lowest);
        var w = lifted.w;
        for (String loss : List.of("1 m, its state lost", "1 m, its state lost again")) {
            w = onFacts(w, lifted.id, small);
            double after = Double.MAX_VALUE;
            for (var t : tails(w, lifted.id, 8, loss)) {
                assertEquals(t[3], t[1], 30, "the booked tail of a bed cycle: " + loss);
                after = Math.min(after, t[0]);
            }
            System.out.printf(Locale.ROOT, "PURIFIER_TAIL lowest %.1f K over the start, %.1f K: %s, energy %.0f MJ%n", lowest, after, loss, w.ledger.purifier(lifted.id).holdup().energy() / 1e6);
            assertTrue(after > 250, "no cold tail: " + after + ", " + loss);
            assertTrue(w.held.isEmpty(), "no held island on the facts: " + w.held);
        }
        lifted.sound("the 1 m beds' start");
    }

    /** The feed a third up in the middle of a start: the bed cycle solved on less moves the reservoir by what it takes, and the tail stays near the model's. */
    @Test void aFeedThatRisesInAStartKeepsTheTailWarm() {
        var rig = alone(GAS, .75 * FLOW, settings(true), full());
        for (var t : tails(rig.w, rig.id, 2, "2.6 m, before the rise")) assertEquals(t[3], t[1], 10, "the booked tail of a bed cycle");
        rig.feed(GAS, FLOW);
        for (var t : tails(rig.w, rig.id, 6, "2.6 m, after the rise")) assertEquals(t[3], t[1], 12, "the booked tail of a bed cycle after the rise");
        rig.sound("a rise in a start");
    }

    /**
     * A program changed on a set at its steady state: the product's pressure let down to six tenths, so the model bed gives off what it
     * held above it, then set back, then half the time on feed. The booked tail keeps to the model's over the bed cycle that runs out on
     * the old program and the six after it: 7.2 K apart at most, and 5 K of margin.
     */
    @Test void aChangedProgramKeepsTheTailWarm() {
        var rig = alone();
        rig.cycles(20 * 30);
        // the product's line takes gas at the lower pressure too
        rig.edit(0, -2, r -> new WorldTopologyLedger.Registration(r.device(), at(.5 * SET, rig.w), r.revision() + 1));
        for (var t : tails(rig.w, rig.id, 2, "2.6 m, steady")) assertEquals(t[3], t[1], 12, "the booked tail of a bed cycle");
        var programs = new LinkedHashMap<String, FluidDeviceSpec.Purifier>();
        programs.put("2.6 m, the pressure lowered", new FluidDeviceSpec.Purifier(.6 * SET, TAIL, FluidDeviceSpec.Purifier.StepMode.TIME, 150, 1.4, 1.2, FluidDeviceSpec.Purifier.MOST_EQUALIZATIONS, true));
        programs.put("2.6 m, the pressure raised", settings(true));
        programs.put("2.6 m, half the time on feed", new FluidDeviceSpec.Purifier(SET, TAIL, FluidDeviceSpec.Purifier.StepMode.TIME, 75, 1.4, 1.2, FluidDeviceSpec.Purifier.MOST_EQUALIZATIONS, true));
        for (var p : programs.entrySet()) {
            rig.set(p.getValue());
            var rows = tails(rig.w, rig.id, 7, p.getKey());
            assertEquals(p.getValue().productSet() + 5e4, rig.shown().bed().program().high(), 1e-6, "the program runs");
            assertEquals(p.getValue().adsorptionSeconds(), rig.shown().bed().program().adsorptionSeconds(), "the program runs");
            for (var t : rows) assertEquals(t[3], t[1], 12, "the booked tail of a bed cycle: " + p.getKey());
        }
        rig.sound("changed programs");
    }

    /**
     * Oxygen from air, the law check's `unit_air_feed` set (two beds, one equalization, 6 bar, a step by its feed) on the game's smallest
     * beds, the feed the same per volume of bed; the adsorbent holds the nitrogen, most of the gas. 3 K apart at most, and 5 K of margin.
     */
    @Test void theTailOfAnAirSetIsAsWarmAsTheModelsOverAStart() {
        var air = Map.of("Nitrogen", .7811, "Oxygen", .2096, "Argon", .0093);
        var beds = new AdsorberCharge.Size(1, 2);
        double high = 6e5, low = 101325, height = AdsorberBeds.depth(1), volume = Math.PI / 4 * height, flow = .22 / (Math.PI / 4 * .1628 * .1628 * .93) * volume;
        var spec = new FluidDeviceSpec.Purifier(high, low, FluidDeviceSpec.Purifier.StepMode.FEED_VOLUME, 30, 1.69, 1, 1, true);
        var w = new EventPathWorld();
        w.runTo(100);
        var rig = new Rig(w, spec, 0, beds);
        rig.charge(new PurifierUnit.Charge("zeolite_13x", 2 * volume * MaterialRuntime.active().adsorbents().adsorbents().get("zeolite_13x").bulkDensity()));
        line(w, 0, 1, NORTH);
        w.place(0, Y, 2, Kind.VALVE, NORTH, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, rate(air, flow), new UUID(8, 1), 1), null, BORE);
        line(w, 0, 3, NORTH);
        w.place(0, Y, 4, Kind.GENERATOR, NORTH, new FluidDeviceSpec(1, 298.15, high + 1.5e5, moles(air)), BORE);
        line(w, 0, -1, NORTH);
        sink(w, 0, -2, NORTH, high - 1e5);
        line(w, 1, 0, EAST);
        sink(w, 2, 0, EAST, .8e5);
        var rows = tails(w, rig.id, 8, "air, 1 m");
        print("air", rig.shown());
        for (var t : rows) assertEquals(t[3], t[1], 8, "the booked tail of a bed cycle");
        rig.sound("an air set's start");
    }

    /** A unit rebuilt on its facts and then saved keeps the reservoir it started from. */
    @Test void aRebuiltUnitsReservoirIsSaved() {
        var rig = alone();
        rig.cycles(75);
        var rebuilt = onFacts(rig.w, rig.id, BEDS);
        rebuilt.runTo(rebuilt.ledger.onlineTick() + 12L * CYCLE);
        double stands = rebuilt.ledger.purifier(rig.id).state().swing().sequencer().reservoir();
        assertTrue(stands < -50e6, "the old beds' store is in it: " + stands);
        byte[] bytes = FluidCheckpointCodec.encodeTopology(rebuilt.ledger.snapshot());
        var w = new EventPathWorld(1, FluidCheckpointCodec.decodeTopology(bytes, rebuilt.ledger.onlineTick(), key -> MODEL), rebuilt.entries());
        w.beds.put(rig.id, BEDS);
        w.purifiers();
        assertEquals(stands, w.ledger.purifier(rig.id).state().swing().sequencer().reservoir(), "to the bit");
        for (int k = 0; k < 40; k++) {
            rebuilt.runTo(rebuilt.ledger.onlineTick() + CYCLE);
            w.runTo(rebuilt.ledger.onlineTick());
            double a = rebuilt.purifiers.operation().shown(rig.id).bed().tailTemperature(), b = w.purifiers.operation().shown(rig.id).bed().tailTemperature();
            assertEquals(a, b, .5, "the tail in cycle " + k);
            assertTrue(a > 280, "no cold tail in cycle " + k + ": " + a);
        }
    }

    /**
     * Refused solves in the middle of a start, where the small beds' product is hottest: from the second refused bed cycle on the product
     * leaves with the feed's heat, the reservoir stands and the unit's energy settles; the tail is never cold, and the solved bed cycles
     * after them bring it back to where it comes without a refusal.
     */
    @Test void refusedBedCyclesInAStartAreAFrozenBed() {
        var small = new AdsorberCharge.Size(1, BEDS.beds());
        var rig = alone(GAS, FLOW, settings(true), full(small), small);
        int[] calls = {0};
        rig.operation().solves((unit, model, job, done) -> {
            int k = ++calls[0];
            done.accept(k >= 5 && k <= 9 ? new SwingJob.Refused("the test's") : SwingJob.solve(model, job, () -> { }));
            return true;
        });
        double lowest = Double.MAX_VALUE, reservoir = Double.NaN, tail = Double.NaN;
        double[] energy = new double[18];
        int inThis = 0;
        while (calls[0] < 17) {
            int was = calls[0];
            rig.cycles(1);
            if (rig.unit().state() == null || rig.unit().state().swing() == null) continue;
            inThis = calls[0] == was ? inThis + 1 : 0;
            tail = rig.shown().bed().tailTemperature();
            if (!Double.isNaN(tail)) lowest = Math.min(lowest, tail);
            energy[calls[0]] = rig.unit().holdup().energy();
            // the first engine cycle of a bed cycle has a part of the one before
            if (inThis == 0 || calls[0] < 5 || calls[0] > 9) continue;
            double now = rig.unit().state().swing().sequencer().reservoir();
            var c = rig.last();
            if (calls[0] == 5 && inThis == 1) reservoir = now;
            assertEquals(reservoir, now, "the beds store what they stored");
            assertEquals(c.feedEnergy() / sum(c.feed()), c.productEnergy() / sum(c.product()), 1e-6, "J/mol: the product has the feed's heat");
        }
        System.out.printf(Locale.ROOT, "PURIFIER_TAIL refused in a start: lowest %.1f K, last %.1f K, energy %s%n", lowest, tail, Arrays.toString(energy));
        assertTrue(lowest > 250, "no cold tail: " + lowest);
        for (int k = 7; k <= 8; k++) assertEquals(energy[k - 1], energy[k], 5e6, "the energy settles over the refused bed cycle " + k);
        assertEquals(rig.unit().state().swing().readings().tailKelvin(), tail, 10, "the model's tail again");
        rig.sound("refused in a start");
    }

    /** At a steady state the reservoir stands: over a bed cycle the tail gas carries what the product leaves of the feed's energy. */
    @Test void theReservoirStandsAtASteadyState() {
        var small = new AdsorberCharge.Size(1, BEDS.beds());
        var rig = alone(GAS, 90, settings(true), full(small), small);
        rig.cycles(900);
        double feed = 0, product = 0, tail = 0, moles = 0;
        for (int k = 0; k < 30; k++) {
            rig.cycles(1);
            var c = rig.last();
            feed += c.feedEnergy();
            product += c.productEnergy();
            tail += c.tailEnergy();
            moles += sum(c.tail());
        }
        var read = rig.unit().state().swing().readings();
        System.out.printf(Locale.ROOT, "PURIFIER_TAIL steady: %.3f J/mol booked, %.3f J/mol by the balance, %.2f K and the model's %.2f K%n", tail / moles, (feed - product) / moles, read.tailKelvin(tail / moles), read.tailKelvin());
        assertEquals((feed - product) / moles, tail / moles, 1, "J/mol");
        rig.sound("steady");
    }

    /** A changed charge drops the bed cycle and keeps what the beds hold; a gas another adsorbent does not hold leaves with the next tail gas. */
    @Test void aChangedChargeStartsANewBedCycle() {
        var rig = alone();
        rig.cycles(75);
        rig.set(settings(false));
        rig.cycles(2);
        assertEquals(0, rig.shown().feed(), "stopped");
        var holdup = rig.unit().holdup();
        assertNotNull(rig.unit().state().swing(), "a stopped set keeps its bed cycle");
        rig.charge(new PurifierUnit.Charge(CARBON, .6 * full()));
        var jobs = new ArrayList<SwingJob.Job>();
        rig.operation().solves((unit, model, job, done) -> {
            jobs.add(job);
            return PurifierOperation.INLINE.submit(unit, model, job, done);
        });
        rig.closes(() -> {
            rig.set(settings(true));
            assertEquals(holdup, rig.unit().holdup(), "the holdup stands until the next feed");
            rig.cycles(3);
        }, "less carbon");
        assertTrue(rig.unit().state().swing().basis().height() < .61 * AdsorberBeds.depth(BEDS.diameter()), "the model bed is the charged height");
        assertEquals(600, rig.shown().bed().seconds(), 1e-9);
        print("less carbon", rig.shown());
        assertEquals(1, jobs.size());
        assertNull(jobs.getFirst().profile(), "a new model bed");

        // Carbon molecular sieve holds nitrogen and oxygen: what the carbon held of the rest goes with the tail gas.
        rig.charge(new PurifierUnit.Charge("carbon_molecular_sieve", full() * 1.6));
        rig.closes(() -> rig.cycles(2), "another adsorbent");
        int hydrogen = MODEL.components().indexOf("Hydrogen");
        assertEquals(0, rig.unit().holdup().moles()[hydrogen], "no hydrogen left in the beds");
        rig.sound("another adsorbent");
    }

    /** A set gone from the world leaves with what its beds hold as well as its accounts, booked as destroyed. */
    @Test void aRemovedSetsHoldupIsBookedAsDestroyed() {
        var rig = alone();
        rig.cycles(20);
        double[] held = rig.held();
        assertTrue(sum(rig.unit().holdup().moles()) > 1000, "the beds hold gas");
        var before = rig.w.ledger.snapshot().destroyed();
        rig.w.ledger.removePurifier(rig.id);
        var after = rig.w.ledger.snapshot().destroyed();
        int n = MODEL.components().size();
        for (int i = 0; i < n; i++) assertEquals(held[i], after.moles()[i] - before.moles()[i], 1e-9 * Math.max(1, held[i]), MODEL.components().get(i));
        assertEquals(held[n], after.totalEnergy() - before.totalEnergy(), 1e-9 * Math.abs(held[n]), "the energy");
    }

    /** An edit on one of the unit's lines ends at it, and the networks of the other two keep their results (owner, 2026-12-24). */
    @Test void anEditOnOneLineEndsAtTheUnit() {
        var rig = alone();
        rig.cycles(30);
        Long feed = rig.island(PurifierCut.Nozzle.FEED), product = rig.island(PurifierCut.Nozzle.PRODUCT), tail = rig.island(PurifierCut.Nozzle.REGENERATION_OUTLET);
        rig.switched(false);
        assertNotEquals(feed, rig.island(PurifierCut.Nozzle.FEED), "the feed's network is another");
        assertEquals(product, rig.island(PurifierCut.Nozzle.PRODUCT), "the product's network stands");
        assertEquals(tail, rig.island(PurifierCut.Nozzle.REGENERATION_OUTLET), "the tail gas's network stands");
        rig.switched(true);
        feed = rig.island(PurifierCut.Nozzle.FEED);
        rig.edit(0, -1, r -> new WorldTopologyLedger.Registration(r.device(), r.spec(), r.revision() + 1));
        assertNotEquals(product, rig.island(PurifierCut.Nozzle.PRODUCT), "the product's network is another");
        assertEquals(feed, rig.island(PurifierCut.Nozzle.FEED), "the feed's network stands");
        rig.closes(() -> rig.cycles(20), "after the edits");
        rig.sound("edits");
    }

    /**
     * A compressor finds its gas when it starts, and holds the feed to what it takes: the product fills the unit's stock while nothing takes
     * it, and then no more feed comes; the compressor's flow is there from its first cycle and stays while the feed opens.
     */
    @Test void aCompressorFindsTheStockWhenItStarts() {
        var w = new EventPathWorld();
        w.runTo(100);
        var rig = new Rig(w, settings(true), full());
        line(w, 0, 1, NORTH);
        w.place(0, Y, 2, Kind.GENERATOR, NORTH, source(GAS), BORE);
        line(w, 1, 0, EAST);
        sink(w, 2, 0, EAST, 101325);
        line(w, 0, -1, NORTH);
        long compressor = compressor(w, 0);
        line(w, 0, -4, NORTH);
        sink(w, 0, -5, NORTH, 40e5);
        rig.cycles(300);
        double stock = mass(rig.unit().held(PurifierCut.Nozzle.PRODUCT).account().moles()), idle = rig.shown().feed();
        print("idle, stock=" + stock + " kg", rig.shown());
        double wanted = .25; // kg/s of hydrogen
        speed(w, compressor, wanted / 2.016e-3 * 8.314 * 315 / SET);
        rig.cycles(1);
        int from = rig.products.size();
        rig.cycles(90);
        double least = rig.products.subList(from, rig.products.size()).stream().mapToDouble(Double::doubleValue).min().orElseThrow();
        double held = mass(rig.unit().held(PurifierCut.Nozzle.PRODUCT).account().moles());
        print("compressor least=" + least + " held=" + held, rig.shown());
        assertEquals(0, idle, .02 * rate(GAS, FLOW), "no more feed once the stock stands");
        assertTrue(least > .9 * wanted, "it runs from the first cycle and never starves: " + least);
        assertEquals(stock, held, .3 * stock, "the stock comes back");
        double most = 0, fewest = Double.POSITIVE_INFINITY;
        for (int k = 0; k < 60; k++) {
            rig.cycles(1);
            most = Math.max(most, rig.shown().feed());
            fewest = Math.min(fewest, rig.shown().feed());
        }
        System.out.println("PURIFIER_COMPRESSOR feed " + fewest + " to " + most + " kg/s");
        rig.sound("a compressor");
    }

    /** A compressor of a set suction flow, m³/s, north of the product's line. */
    private static long compressor(EventPathWorld w, double flow) {
        PhysicalFluidTopology.Position in = ReactorWorldClosureTest.at(0, Y, -2), out = ReactorWorldClosureTest.at(0, Y, -3);
        var ports = List.of(new PhysicalFluidTopology.Port(in, SOUTH, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.SUCTION),
                new PhysicalFluidTopology.Port(out, NORTH, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.DISCHARGE));
        long id = w.ledger.nextIdentity();
        var device = PhysicalFluidTopology.Device.builder(id, in, Kind.COMPRESSOR, NORTH, new PipeResistance.Geometry(1, BORE, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Compressor(flow, 3)).ports(ports).build();
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(device, FluidDeviceSpec.nitrogen(w.catalog), 0))), id + 1, null);
        return id;
    }

    private static void speed(EventPathWorld w, long compressor, double flow) {
        var r = w.registry.registrations().get(compressor);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(compressor, new WorldTopologyLedger.Registration(r.device().withControl(((FlowControl.Compressor) r.device().control()).withDisplacement(flow)), r.spec(), r.revision() + 1))),
                w.ledger.nextIdentity(), null);
    }
}
