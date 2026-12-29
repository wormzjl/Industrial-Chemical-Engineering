package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.column.v3.V3AbsorberRun;
import com.wormzjl.icheme.science.plant.column.AbsorberTestCase;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.SolventFoaming;
import com.wormzjl.icheme.science.plant.column.WaterTrays;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * An absorber running in a plant (package A2 of batch 2026-12-25-amine-absorption) with the column's own solves: the diesel
 * hydrotreater's loop gas on 45 wt% methyldiethanolamine at 47 bar ({@link AbsorberTestCase#treater}). Built at once with everything
 * on; nothing here starts it. The flows of the two lines are held by valves of the plant's own.
 */
class AbsorberRunTest {
    private static final double BORE = .2;
    private static final int CYCLE = ColumnOperation.CYCLE_TICKS;
    private static final String H2S = AbsorberTestCase.H2S;

    /** The column's own solves, answered at once, and what was asked. */
    private static final class Solves implements ColumnOperation.Solves {
        final V3ColumnInput design;
        final List<String> log = new ArrayList<>();
        final List<ColumnSolve.Job> jobs = new ArrayList<>();
        EventPathWorld world;
        long gas;
        /** Why each solve fails in place of the column's own answer; null: the column's own. */
        String fails;
        /** Why the column has no design to solve; null: it has. */
        String undesigned;
        /** Every solve says that its profile is not settled. */
        boolean restless;

        Solves(V3ColumnInput design) {
            this.design = design;
        }

        public V3ColumnInput design(ColumnUnit unit) {
            return undesigned == null ? design : null;
        }

        public String undesigned(ColumnUnit unit) {
            return undesigned;
        }

        public boolean submit(long unit, ColumnSolve.Job job, Consumer<ColumnSolve.Outcome> done) {
            jobs.add(job);
            var outcome = fails != null ? new ColumnSolve.Failed(fails) : ColumnSolve.run(job, world.coordinator.model(world.registry.owner(gas)), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
            if (restless && outcome instanceof ColumnSolve.Solved s)
                outcome = new ColumnSolve.Solved(s.table(), s.enthalpy(), s.seed(), s.solvedCondenser(), s.route(), s.note(), s.inspection(), s.advisories(), s.drawCurves(), s.lagged(), false);
            log.add(String.format(Locale.ROOT, "tick %d %s: %s", world.ledger.onlineTick(), job.trigger(), outcome instanceof ColumnSolve.Solved s ? "solved" + (s.settled() ? "" : ", not settled")
                    : outcome instanceof ColumnSolve.Failed f ? f.reason() : outcome.toString()));
            done.accept(outcome);
            return true;
        }

        int asked() {
            return jobs.size();
        }
    }

    private record Rig(EventPathWorld world, ColumnOperation ops, ColumnTagsTest.Tally tally, Solves solves, AbsorberTestCase plant, long unit, long[] ports, long[] valves) {
        ColumnUnit column() {
            return world.ledger.column(unit);
        }

        ColumnOperation.Run run() {
            return ops.run(unit);
        }

        void cycles(int n) {
            world.runTo(world.ledger.onlineTick() + (long) n * CYCLE);
        }

        double seconds() {
            return world.model.time().seconds(CYCLE);
        }

        /** Holds the gas ({@code line} 0), the solvent (1), the treated gas (2) or the rich solvent (3) line's own valve at {@code share} of the design's flow. */
        void hold(int line, double share) {
            var r = world.ledger.latest().get(valves[line]);
            var law = (FlowControl.ControlValve) r.device().control();
            world.registry.submit(List.of(new WorldTopologyLedger.Edit(valves[line], new WorldTopologyLedger.Registration(
                    r.device().withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, share * mass(line == 0 ? plant.gas() : plant.solvent()), law.sensor(), law.revision() + 1)), r.spec(), r.revision() + 1))),
                    world.ledger.nextIdentity(), null);
        }

        /** Parts per million of {@code id} in the treated gas of the last cycle. */
        double top(String id) {
            var a = run().last.products().get(run().lastTable.product(Port.OFF_GAS, 0)).moles();
            return 1e6 * a[AbsorberTestCase.AXIS.indexOf(id)] / Arrays.stream(a).sum();
        }

        double loading() {
            return WaterTrays.on(AbsorberTestCase.AXIS).loading(run().last.products().get(run().lastTable.product(Port.BOTTOMS, 0)).moles());
        }

        boolean says(Condition c) {
            return Condition.find(ops.conditions(unit), c) != null;
        }
    }

    private static double mass(double[] rates) {
        double kg = 0;
        for (int i = 0; i < rates.length; i++) kg += rates[i] * AbsorberTestCase.WORLD.molecularWeight(i);
        return kg;
    }

    private static PhysicalFluidTopology.Device port(long id, int x, int z, Kind kind, Direction toward, PipeResistance.Geometry g) {
        var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, z, PhysicalFluidTopology.PORT_LANE);
        return PhysicalFluidTopology.Device.builder(id, at, kind, toward, g, new FlowControl.Passive()).ports(List.of(new PhysicalFluidTopology.Port(at, toward, PassiveNetwork.PhasePort.BULK))).build();
    }

    /** What a rig is built with: each line's flow, a share of the design's, and the gas source's pressure over the column's top, Pa. */
    private record Built(double gas, double solvent, double over, Map<String, Map<String, Double>> contents, FlowControl.@org.jetbrains.annotations.Nullable Compressor behind) {
        static final Built FULL = new Built(1, 1, 5e5, Map.of());

        Built(double gas, double solvent, double over, Map<String, Map<String, Double>> contents) {
            this(gas, solvent, over, contents, null);
        }
    }

    /** Two sources with their flow valves, the column's four valves and ports, the treated gas's and the rich solvent's lines to voids. */
    private static Rig rig(AbsorberTestCase plant, Built built) {
        return rig(plant, built, 40);
    }

    /** The same with the column built at tick {@code stands}, after its lines: their slices start as much after its cycles. */
    private static Rig rig(AbsorberTestCase plant, Built built, int stands) {
        var world = new EventPathWorld();
        var model = world.model;
        assertEquals(AbsorberTestCase.AXIS, model.components());
        int m = model.componentCount();
        double top = plant.design().topPressurePascal(), bottom = top + 14 * plant.design().stagePressureDropPascal();
        double[] solvent = plant.solvent();
        var gasLine = new FluidDeviceSpec(1, plant.gasKelvin(), top + built.over, plant.gas());
        var leanLine = new FluidDeviceSpec(1, plant.solventKelvin(), top + 5e5, solvent);
        long[] valves = new long[4], own = new long[4];
        UUID[] sensors = {new UUID(5, 1), new UUID(5, 2), new UUID(5, 3), new UUID(5, 4)};
        for (int line = 0; line < 2; line++) {
            int z = 20 * line;
            var spec = line == 0 ? gasLine : leanLine;
            world.place(0, 64, z, Kind.GENERATOR, Direction.EAST, line == 1 ? spec.withContents(built.contents) : spec, BORE);
            world.place(1, 64, z, Kind.PIPE, Direction.EAST, spec, BORE);
            valves[line] = world.place(2, 64, z, Kind.VALVE, Direction.EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, (line == 0 ? built.gas * mass(plant.gas()) : built.solvent * mass(solvent)), sensors[line], 1), spec, BORE);
            for (int x = 3; x < 6; x++) world.place(x, 64, z, Kind.PIPE, Direction.EAST, spec, BORE);
            own[line] = world.place(6, 64, z, Kind.VALVE, Direction.EAST, spec, BORE);
        }
        var treated = new FluidDeviceSpec(1, 323, top - 2e5, plant.gas());
        var rich = new FluidDeviceSpec(1, 320, 10e5, solvent);
        for (int line = 2; line < 4; line++) {
            int z = line == 2 ? 8 : 12;
            var spec = line == 2 ? treated : rich;
            own[line] = world.place(12, 64, z, Kind.VALVE, Direction.EAST, spec, BORE);
            world.place(13, 64, z, Kind.PIPE, Direction.EAST, spec, BORE);
            valves[line] = line == 2 && built.behind != null ? world.place(14, 64, z, Kind.COMPRESSOR, Direction.EAST, built.behind, spec, BORE)
                    : world.place(14, 64, z, Kind.VALVE, Direction.EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 1000, sensors[line], 1), spec, BORE);
            world.place(15, 64, z, Kind.PIPE, Direction.EAST, spec, BORE);
            world.place(16, 64, z, Kind.VOID, Direction.EAST, spec, BORE);
        }
        var ops = new ColumnOperation(world.ledger, world.registry, world.coordinator, model);
        var tally = new ColumnTagsTest.Tally(ops, model.tagModel().tagCount());
        tally.coordinator = world.coordinator;
        tally.worldList = model.components();
        world.coordinator.ports(tally);
        world.runTo(stands);
        long unit = world.ledger.reserve(1), first = world.ledger.nextIdentity();
        long[] ports = {first, first + 1, first + 2, first + 3};
        var g = world.registry.registrations().get(own[0]).device().geometry();
        var stations = List.of(new ColumnUnit.Station(Port.FEED, 0, ports[0], own[0], Account.empty(m)), new ColumnUnit.Station(Port.OFF_GAS, 0, ports[2], own[2], Account.empty(m)),
                new ColumnUnit.Station(Port.BOTTOMS, 0, ports[3], own[3], Account.empty(m)), new ColumnUnit.Station(Port.SOLVENT, 0, ports[1], own[1], Account.empty(m)));
        world.ledger.column(new ColumnUnit(unit, new PhysicalFluidTopology.Position(EventPathWorld.DIM, 9, 70, 0), true, plant.setpoints(), stations, ColumnUnit.Totals.empty(m)));
        world.registry.submit(List.of(
                new WorldTopologyLedger.Edit(ports[0], new WorldTopologyLedger.Registration(port(ports[0], 7, 0, Kind.VOID, Direction.WEST, g), new FluidDeviceSpec(1, 318, bottom, plant.gas()), 0)),
                new WorldTopologyLedger.Edit(ports[1], new WorldTopologyLedger.Registration(port(ports[1], 7, 20, Kind.VOID, Direction.WEST, g), new FluidDeviceSpec(1, 323, top, solvent), 0)),
                new WorldTopologyLedger.Edit(ports[2], new WorldTopologyLedger.Registration(port(ports[2], 11, 8, Kind.GENERATOR, Direction.EAST, g), new FluidDeviceSpec(1, 323, top, plant.gas()), 0)),
                new WorldTopologyLedger.Edit(ports[3], new WorldTopologyLedger.Registration(port(ports[3], 11, 12, Kind.GENERATOR, Direction.EAST, g), new FluidDeviceSpec(1, 320, bottom, solvent), 0))), first + 4, null);
        var solves = new Solves(plant.design());
        return wired(new Rig(world, ops, tally, solves, plant, unit, ports, valves));
    }

    private static Rig wired(Rig r) {
        r.solves.world = r.world;
        r.solves.gas = r.ports[0];
        r.ops.solves(r.solves);
        r.ops.refresh();
        r.world.columns = r.ops;
        r.world.beforeSolves = () -> {
            r.ops.grow(e -> r.world.registry.submit(e, r.world.ledger.nextIdentity(), null));
            r.ops.move(e -> r.world.registry.submit(e, r.world.ledger.nextIdentity(), null));
        };
        return r;
    }

    /** {@code r}'s world as a save holds it, read again, with new solves of its own. */
    private static Rig reload(Rig r) {
        // As the game saves (FluidWorldAuthority.capture): the islands first, whose steady ones book what their lines moved up to this tick.
        var islands = r.world.entries();
        var saved = FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(r.world.ledger.snapshot()), r.world.ledger.onlineTick(), k -> r.world.model);
        var again = new EventPathWorld(1, saved, islands);
        var ops = new ColumnOperation(again.ledger, again.registry, again.coordinator, again.model);
        r.world.coordinator.transits().forEach(again.coordinator::transit);
        again.coordinator.ports(ops);
        return wired(new Rig(again, ops, r.tally, new Solves(r.solves.design), r.plant, r.unit, r.ports, r.valves));
    }

    /** Runs {@code cycles} cycles with a line per {@code every}. */
    private static void run(Rig r, int cycles, int every, String label) {
        int said = r.solves.log.size();
        for (int c = 0; c < cycles; c++) {
            r.cycles(1);
            for (; said < r.solves.log.size(); said++) System.out.println(label + "   " + r.solves.log.get(said));
            if (c % every != 0) continue;
            var last = r.run().last;
            if (last == null) System.out.printf(Locale.ROOT, "%s tick %d: %s%n", label, r.world.ledger.onlineTick(), r.ops.status(r.unit));
            else System.out.printf(Locale.ROOT, "%s tick %d: gas %.1f mol/s, solvent %.2f kg/s, treated %.4g ppm; accounts %.0f, %.0f, %.0f, %.0f mol; %s%n", label, r.world.ledger.onlineTick(), last.feedMoles() / r.seconds(),
                    mass(last.solvent().moles()) / r.seconds(), last.feedMoles() > 0 ? r.top(H2S) : Double.NaN, held(r, Port.FEED), held(r, Port.SOLVENT), held(r, Port.OFF_GAS), held(r, Port.BOTTOMS), r.ops.status(r.unit));
        }
    }

    private static double held(Rig r, Port port) {
        return r.column().station(port, 0).account().total();
    }

    /** What arrived is held or taken, what was made is held or given, and what was made is what was taken with its gas bound; the energy alike. */
    private static void closes(Rig r, String label) {
        var u = r.column();
        var totals = u.totals();
        int n = AbsorberTestCase.AXIS.size();
        double[] arrived = new double[n], out = new double[n], none = new double[n];
        double given = 0;
        for (var s : u.stations()) {
            double[] a = s.account().moles(), b = r.tally.movedMoles.getOrDefault(s.device(), none);
            for (int c = 0; c < n; c++) if (s.port().inlet()) arrived[c] += -b[c] - a[c];
            else out[c] += a[c] + b[c];
            if (!s.port().inlet()) given += s.account().energy() + r.tally.movedEnergy.getOrDefault(s.device(), 0.);
        }
        double[] taken = totals.taken().moles(), made = totals.produced().moles(), before = taken, after = made;
        if (r.plant.amine() != null) {
            var service = WaterTrays.on(AbsorberTestCase.AXIS);
            before = service.apparent(taken);
            after = service.apparent(made);
        }
        double scale = totals.taken().total(), in = 0, products = 0, parts = 0;
        for (int c = 0; c < n; c++) {
            in = Math.max(in, Math.abs(arrived[c] - taken[c]));
            products = Math.max(products, Math.abs(out[c] - made[c]));
            parts = Math.max(parts, Math.abs(after[c] - before[c]));
        }
        var books = r.world.ledger.snapshot();
        double energy = totals.taken().energy() + totals.condenser() - given + books.constructed().totalEnergy() - books.destroyed().totalEnergy();
        System.out.printf(Locale.ROOT, "%s_BOOKS taken %.4e mol; off by: inlets %.2e, products %.2e, parts %.2e of it; energy %.2e of %.3e J; %d solves%n", label, scale, in / scale, products / scale, parts / scale,
                energy / Math.abs(totals.taken().energy()), totals.taken().energy(), r.solves.asked());
        assertTrue(in < 1e-9 * scale && products < 1e-9 * scale && parts < 1e-9 * scale, "the moles close");
        assertEquals(0, energy, 1e-9 * Math.abs(totals.taken().energy()), "the energy closes");
        assertTrue(r.world.held.isEmpty(), "no island held: " + r.world.held);
        assertEquals(0, r.ops.clamped(), "no account's clamp made moles");
    }

    /** Row 1, row 5: both streams from the first tick; it comes up by itself, stays at rest and lets its lines rest. */
    @Test
    void anAbsorberComesUpByItselfAndRests() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 60, 5, "ABSORBER_START");
        assertEquals(8.2, r.top(H2S), .5, "the first solve's treated gas");
        assertEquals(.305, r.loading(), .01);
        assertEquals(265, r.run().last.feedMoles() / r.seconds(), 3);
        assertEquals(1.35, mass(r.run().last.solvent().moles()) / r.seconds(), .01, "the set flow");
        assertTrue(r.ops.conditions(r.unit).stream().allMatch(c -> c.condition() == Condition.ADVISORY), r.ops.conditions(r.unit)::toString);
        closes(r, "ABSORBER_START");
        int asked = r.solves.asked();
        double before = r.top(H2S);
        int[] rested = new int[4];
        r.cycles(200); // the dissolved gas of the start leaves the rich solvent's line
        for (int c = 0; c < 200; c++) {
            r.cycles(1);
            for (int k = 0; k < 4; k++) if (r.world.coordinator.certified(r.world.registry.owner(r.ports[k]))) rested[k]++;
        }
        System.out.println("ABSORBER_REST gas, solvent, treated gas and rich solvent rested over " + Arrays.toString(rested) + " of 200 cycles; solves " + asked + " then " + r.solves.asked());
        assertEquals(asked, r.solves.asked(), "no solve at a steady feed");
        assertEquals(before, r.top(H2S), .02 * before);
        for (int k = 0; k < 4; k++) assertTrue(rested[k] > 100, "the lines rest: " + Arrays.toString(rested));
        closes(r, "ABSORBER_REST");
        var view = r.ops.view(r.unit, r.world.ledger.onlineTick(), com.wormzjl.icheme.science.equipment.ColumnOperatingPoint.of(r.solves.design), 1);
        var gas = view.streams().stream().filter(s -> s.port() == Port.FEED).findFirst().orElseThrow();
        var solvent = view.streams().stream().filter(s -> s.port() == Port.SOLVENT).findFirst().orElseThrow();
        assertTrue(Double.isNaN(gas.targetMassRate()), "the gas has no set");
        var bottoms = view.compositions().stream().filter(c -> c.kind() == com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind.BOTTOMS).findFirst().orElseThrow().fractions();
        assertEquals(r.loading(), WaterTrays.loading(bottoms.stream().map(f -> f.component()).toList(), bottoms.stream().mapToDouble(f -> f.moleFraction()).toArray()), .005, "the page's loading is the bottoms' own");
        assertEquals(r.plant.setpoints().solventFlow(), solvent.targetMassRate(), 0);
        assertTrue(view.duties().isEmpty());
        assertEquals(323.15, solvent.temperature(), 1);
    }

    /**
     * S37: no condenser, no receiver: the treated gas is at 95 % of what the trays pass within five cycles of the first gas, whenever in a
     * cycle its line solves. What chose the buffer's four cycles: at every phase the line rests, and a gas that swings every 40 s is not cut.
     */
    @Test
    void theTreatedGasFollowsItsMake() {
        for (int stands : new int[] {20, 40, 60, 80, 100}) {
            var r = rig(AbsorberTestCase.treater(), Built.FULL, stands);
            double gave = given(r, Port.OFF_GAS);
            int first = -1, reached = -1;
            for (int c = 0; c < 9; c++) {
                r.cycles(1);
                var run = r.run();
                double made = run.last == null ? 0 : run.last.products().get(run.lastTable.product(Port.OFF_GAS, 0)).total(), all = given(r, Port.OFF_GAS), out = all - gave;
                gave = all;
                if (first < 0 && made > 0) first = c;
                if (first < 0) continue;
                System.out.printf(Locale.ROOT, "ABSORBER_MAKE line at %d, cycle %d: made %.1f mol/s, given %.1f, held %.0f mol%n", stands, c - first, made / r.seconds(), out / r.seconds(), held(r, Port.OFF_GAS));
                if (reached < 0 && out >= .95 * made) reached = c - first;
                assertTrue(held(r, Port.OFF_GAS) < 3 * 265 * r.seconds(), "no receiver fills: " + held(r, Port.OFF_GAS));
            }
            assertTrue(reached > 0 && reached <= 5, "line at " + stands + ": 95 % of the make in cycle " + reached);
            r.cycles(50);
            int rested = 0, cut = 0;
            for (int c = 0; c < 200; c++) {
                r.cycles(1);
                if (r.world.coordinator.certified(r.world.registry.owner(r.ports[2]))) rested++;
            }
            for (int c = 0; c < 240; c++) {
                r.hold(0, 1 + .2 * Math.sin(2 * Math.PI * c / 8));
                r.cycles(1);
                if (r.says(Condition.PRODUCT_FULL)) cut++;
            }
            System.out.printf(Locale.ROOT, "ABSORBER_PHASE line at %d: 95 %% of the make in cycle %d, at rest over %d of 200 cycles, a 40 s swing cut in %d of 240%n", stands, reached, rested, cut);
            assertTrue(rested > 150, "line at " + stands + " rests over " + rested + " of 200 cycles");
            assertEquals(0, cut, "line at " + stands + ": a 40 s swing is not cut");
            closes(r, "ABSORBER_MAKE");
        }
    }

    /** Mol a port's line has taken from its account since the rig stood. */
    private static double given(Rig r, Port port) {
        var moved = r.tally.movedMoles.get(r.column().station(port, 0).device());
        return moved == null ? 0 : Arrays.stream(moved).sum();
    }

    /** Row 2 and proof 4 of section 12: whichever stream comes first passes, and the same column stands at the end. */
    @Test
    void theOrderOfTheStreamsDoesNotMatter() {
        double[] end = new double[2];
        for (int first = 0; first < 2; first++) {
            var r = rig(AbsorberTestCase.treater(), new Built(first == 0 ? 1 : 0, first, 5e5, Map.of()));
            run(r, 24, 6, first == 0 ? "ABSORBER_GAS_FIRST" : "ABSORBER_SOLVENT_FIRST");
            assertEquals(0, r.solves.asked(), "nothing to solve with one stream");
            var last = r.run().last;
            if (first == 0) {
                assertEquals(1e6 * 1.528 / 264.978, r.top(H2S), 50, "untreated");
                assertTrue(r.says(Condition.UNTREATED), r.ops.conditions(r.unit)::toString);
            } else {
                assertEquals(1.35, mass(last.products().get(1).moles()) / r.seconds(), .01, "the set flow runs to the bottoms");
                assertTrue(r.says(Condition.IDLE), r.ops.conditions(r.unit)::toString);
            }
            r.hold(1 - first, 1);
            run(r, 60, 10, first == 0 ? "ABSORBER_THEN_SOLVENT" : "ABSORBER_THEN_GAS");
            end[first] = r.top(H2S);
            closes(r, "ABSORBER_ORDER");
        }
        System.out.printf(Locale.ROOT, "ABSORBER_ORDER gas first %.3f ppm, solvent first %.3f ppm%n", end[0], end[1]);
        assertEquals(end[0], end[1], .05 * end[0]);
    }

    /** Row 3: the solvent fails and comes back. */
    @Test
    void aLostSolventLetsTheGasByAndItRecovers() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 50, 50, "ABSORBER_LOSS");
        double before = r.top(H2S);
        int asked = r.solves.asked();
        r.hold(1, 0);
        run(r, 30, 5, "ABSORBER_LOSS");
        assertEquals(1e6 * 1.528 / 264.978, r.top(H2S), 50, "untreated");
        assertTrue(r.says(Condition.UNTREATED), r.ops.conditions(r.unit)::toString);
        assertTrue(r.run().last.feedMoles() / r.seconds() > 260, "the gas goes on");
        r.hold(1, 1);
        run(r, 50, 10, "ABSORBER_BACK");
        System.out.printf(Locale.ROOT, "ABSORBER_LOSS %.3f ppm before, %.3f after; solves %d then %d%n", before, r.top(H2S), asked, r.solves.asked());
        assertEquals(before, r.top(H2S), .05 * before);
        assertFalse(r.says(Condition.UNTREATED));
        closes(r, "ABSORBER_LOSS");
    }

    /** Row 6: a reload stands on the saved table; nothing is solved again. */
    @Test
    void aReloadKeepsTheTable() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 50, 50, "ABSORBER_RELOAD");
        var table = r.run().table;
        double before = r.top(H2S);
        var again = reload(r);
        again.cycles(1);
        assertEquals(1, r.run().last.solvent().total() / again.run().last.solvent().total(), 1e-6, "the first cycle has what the lines brought");
        run(again, 29, 10, "ABSORBER_RELOADED");
        assertEquals(0, again.solves.asked());
        assertEquals(table.reference().solvent().ratio(), again.run().table.reference().solvent().ratio(), 0);
        assertEquals(table.reference().solvent().limit(), again.run().table.reference().solvent().limit(), 0);
        assertEquals(table.solvent().foaming(), again.run().table.solvent().foaming());
        assertFalse(again.run().table.untreated());
        assertEquals(before, again.top(H2S), .02 * before);
        // One that waits for its solvent is read back as it waits.
        var waiting = rig(AbsorberTestCase.treater(), new Built(1, 0, 5e5, Map.of()));
        run(waiting, 10, 10, "ABSORBER_WAITS");
        var read = reload(waiting);
        read.cycles(10);
        assertTrue(read.run().table.untreated());
        read.hold(1, 1);
        run(read, 50, 25, "ABSORBER_WAITED");
        assertEquals(before, read.top(H2S), .05 * before);
    }

    /** Proof 1 of section 12 and the parent's case: the gas at half, once and one and a half of the design's, and swinging by a fifth of it: a swing asks no solve a cycle, and a turn-down gets its table. */
    @Test
    void theGasIsTakenAsItComesAndASwingAsksFewSolves() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 50, 50, "ABSORBER_FLOW");
        for (double share : new double[] {.5, 1.5, 1}) {
            r.hold(0, share);
            run(r, 40, 20, "ABSORBER_FLOW");
            assertEquals(265 * share, r.run().last.feedMoles() / r.seconds(), 5);
            assertEquals(1.35, mass(r.run().last.solvent().moles()) / r.seconds(), .01, "nothing follows the gas");
            assertTrue(held(r, Port.FEED) < 2 * 265 * share * r.seconds(), "the account does not grow");
            assertFalse(r.says(Condition.FEED_SHORT));
        }
        r.cycles(DriftBands.LIGHTER_STANDING);
        // What a settled solve of its own gives at each gas rate, ppm.
        double[] truth = new double[13];
        for (int i = 0; i < truth.length; i++) truth[i] = fresh(r.plant, .8 + .4 * i / 12);
        System.out.println("ABSORBER_SWING fresh solves from 0.8 to 1.2 of the gas: " + Arrays.toString(truth));
        for (int period : new int[] {8, 12, 60, 240}) {
            int asked = r.solves.asked();
            double worst = 0, best = 1e9, under = 0;
            int full = 0;
            for (int c = 0; c < 240; c++) {
                r.hold(0, 1 + .2 * Math.sin(2 * Math.PI * c / period));
                r.cycles(1);
                double shown = r.top(H2S), at = Math.max(0, Math.min(11.999, (r.run().last.feedMoles() / r.seconds() / 265 - .8) * 30));
                worst = Math.max(worst, shown);
                best = Math.min(best, shown);
                if (r.says(Condition.PRODUCT_FULL)) full++;
                under = Math.max(under, truth[(int) at] * (1 - at % 1) + truth[(int) at + 1] * (at % 1) - shown);
            }
            int count = r.solves.asked() - asked;
            System.out.printf(Locale.ROOT, "ABSORBER_SWING of 20 %% every %.0f s: %d solves in %.0f process seconds, the treated gas between %.2f and %.2f ppm, at most %.1f under a fresh solve, cut by a full buffer in %d cycles%n",
                    period * r.seconds(), count, 240 * r.seconds(), best, worst, under, full);
            assertEquals(0, full, "the treated gas's short buffer never cuts a swing (S37)");
            for (var line : r.solves.log.subList(asked, r.solves.asked())) System.out.println("ABSORBER_SWING   " + line);
            assertTrue(count <= (period < 24 ? 0 : 12), "a swing of " + period + " cycles asked " + count);
            // The peak's own fresh solve is the measure: it gives 128 ppm, 34 times the trough's.
            assertTrue(worst < 1.5 * truth[12], "a fresh solve at the peak gives " + truth[12] + " ppm: " + worst);
            assertTrue(under < .9 * truth[12], "shown under a fresh solve by " + under);
        }
        // A lasting load gets its table: a heavier one after 6 cycles, a lighter one after 60.
        r.hold(0, 1);
        run(r, 90, 90, "ABSORBER_FLOW");
        for (double share : new double[] {1.15, 1}) {
            int stands = share > 1 ? DriftBands.HEAVIER_STANDING : DriftBands.LIGHTER_STANDING;
            var table = r.run().table;
            r.hold(0, share);
            int cycles = 0;
            while (r.run().table == table && cycles < 90) {
                r.cycles(1);
                cycles++;
            }
            System.out.printf(Locale.ROOT, "ABSORBER_SWING a lasting %.2f of the gas has its table after %d cycles%n", share, cycles);
            assertTrue(cycles >= stands && cycles <= stands + 5, "gas " + share + ": " + cycles);
            assertEquals(share, r.run().table.reference().alpha(), .02);
            r.cycles(30);
        }
        closes(r, "ABSORBER_SWING");
    }

    /** Parts per million of hydrogen sulfide in the treated gas of a settled solve at {@code share} of the case's gas. */
    private static double fresh(AbsorberTestCase plant, double share) {
        var gas = Arrays.stream(plant.gas()).map(n -> n * share).toArray();
        var c = plant.with(gas, plant.solvent());
        V3AbsorberRun.Lagged last = null;
        for (int i = 0; ; i++) {
            var solved = assertInstanceOf(ColumnSolve.Solved.class, c.solve(SolventFoaming.Dirt.NONE, last));
            if (!solved.settled() && i < 9) {
                last = solved.lagged();
                continue;
            }
            double[] top = solved.table().meet(gas, plant.solvent()).top();
            return 1e6 * top[AbsorberTestCase.AXIS.indexOf(H2S)] / Arrays.stream(top).sum();
        }
    }

    /** Proof 3 of section 12: at two and a half times the design's gas nothing limits; at nine times the trays' flood does, and says so (it stands at seven and a third with this solvent). */
    @Test
    void onlyTheTraysLimitTheGas() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 50, 50, "ABSORBER_MORE");
        r.hold(0, 2.5);
        run(r, 150, 25, "ABSORBER_MORE");
        assertEquals(2.5 * 265, r.run().last.feedMoles() / r.seconds(), 8);
        assertFalse(r.says(Condition.PRODUCT_FULL) || r.says(Condition.FLOODING), r.ops.conditions(r.unit)::toString);
        r.hold(0, 7);
        run(r, 100, 25, "ABSORBER_NEAR");
        assertEquals(7 * 265, r.run().last.feedMoles() / r.seconds(), 20);
        assertTrue(r.says(Condition.HIGH_LOAD), r.ops.conditions(r.unit)::toString);
        r.hold(0, 9);
        run(r, 150, 25, "ABSORBER_FLOODS");
        double carried = r.run().lastTable.flood().fraction(r.run().last.feedMoles() / r.seconds());
        System.out.printf(Locale.ROOT, "ABSORBER_FLOODS %.0f mol/s at %.3f of flood; %s%n", r.run().last.feedMoles() / r.seconds(), carried, r.ops.conditions(r.unit));
        assertTrue(r.says(Condition.FLOODING), r.ops.conditions(r.unit)::toString);
        assertFalse(r.says(Condition.PRODUCT_FULL), r.ops.conditions(r.unit)::toString);
        assertEquals(1, carried, 1e-6);
        assertTrue(r.ops.status(r.unit).contains("LIMITED: flooding"), r.ops.status(r.unit));
        assertEquals(1.35, mass(r.run().last.solvent().moles()) / r.seconds(), .01, "the solvent goes on");
        closes(r, "ABSORBER_FLOODS");
    }

    /** Proof 2 of section 12: the treated gas's line shut and opened. */
    @Test
    void aBlockedTreatedGasClosesTheGasInletAlone() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 50, 50, "ABSORBER_BLOCK");
        double before = r.top(H2S);
        r.hold(2, 0);
        int cut = 0;
        while (cut < 40 && r.run().last.feedMoles() > 1e-6) {
            r.cycles(1);
            cut++;
            System.out.printf(Locale.ROOT, "ABSORBER_SHUT cycle %d: gas taken %.1f mol/s, treated gas held %.0f mol%n", cut, r.run().last.feedMoles() / r.seconds(), held(r, Port.OFF_GAS));
        }
        assertTrue(cut <= 5, "the gas has no receiver to fill (S37): " + cut + " cycles");
        run(r, 80 - cut, 10, "ABSORBER_BLOCK");
        assertEquals(0, r.run().last.feedMoles(), 1e-6);
        assertTrue(r.says(Condition.PRODUCT_FULL), r.ops.conditions(r.unit)::toString);
        assertEquals(1.35, mass(r.run().last.solvent().moles()) / r.seconds(), .01, "the solvent goes on");
        assertTrue(held(r, Port.FEED) < 12 * 265 * r.seconds(), "the account stays bounded: " + held(r, Port.FEED));
        r.hold(2, 1000);
        int back = 0;
        while (back < 40 && r.run().last.feedMoles() < .95 * 265 * r.seconds()) {
            r.cycles(1);
            back++;
        }
        assertTrue(back <= 6, "the gas is back in cycle " + back);
        run(r, 60 - back, 10, "ABSORBER_FREED");
        assertEquals(265, r.run().last.feedMoles() / r.seconds(), 3, "the flow of before");
        assertEquals(before, r.top(H2S), .05 * before);
        closes(r, "ABSORBER_BLOCK");
    }

    /**
     * S45: no vessel at the gas's nozzle either. A treated gas's line that takes less than the column makes sets its flow: the outlet's room fills, the gas's
     * line feels it within a few cycles, and there both rest, whenever in a cycle the lines solve, with nothing limited. The line open again finds a cycle's gas.
     */
    @Test
    void aLineThatTakesLessReachesTheGasLine() {
        for (double[] c : new double[][] {{20, .2}, {40, .2}, {60, .2}, {80, .2}, {100, .2}, {40, .01}}) {
            int stands = (int) c[0];
            double less = c[1];
            var r = rig(AbsorberTestCase.treater(), Built.FULL, stands);
            r.cycles(60);
            double steady = r.run().last.feedMoles(), arrived = -given(r, Port.FEED);
            // The valve's own mass flow: the treated gas's, less that share, over the rich solvent's it is stated by.
            r.hold(2, (1 - less) * mass(r.run().last.products().get(0).moles()) / r.seconds() / mass(r.plant.solvent()));
            int full = -1, felt = -1, solves = r.solves.asked();
            for (int cycle = 1; cycle <= 600; cycle++) {
                r.cycles(1);
                double all = -given(r, Port.FEED), came = all - arrived;
                arrived = all;
                if (full < 0 && r.says(Condition.PRODUCT_FULL)) full = cycle;
                if (full >= 0 && felt < 0 && came < (1 - .5 * less) * steady) felt = cycle - full;
            }
            int rested = 0, limited = 0;
            // A line at rest is solved again now and then, the treated gas's for some 17 cycles in 370.
            for (int cycle = 0; cycle < 400; cycle++) {
                r.cycles(1);
                if (r.world.coordinator.certified(r.world.registry.owner(r.ports[0])) && r.world.coordinator.certified(r.world.registry.owner(r.ports[2]))) rested++;
                if (r.says(Condition.PRODUCT_FULL) || r.says(Condition.FLOODING)) limited++;
            }
            double left = r.run().levels.get(r.ports[0]).peekLast().held() / steady, taken = r.run().last.feedMoles() / steady;
            assertTrue(full > 0 && felt >= 0 && felt <= (less > .1 ? 6 : 100), "line at " + stands + ": full in cycle " + full + ", felt " + felt + " later");
            assertEquals(1 - less, taken, .004, "what its line takes");
            assertEquals(1 - less, left, .02, "a cycle of what it takes waits");
            assertEquals(0, limited, "the line sets the flow, nothing is limited");
            assertTrue(rested > 340, "rests over " + rested + " of 400 cycles");
            r.hold(2, 1000);
            double peak = 0;
            for (int cycle = 0; cycle < 20; cycle++) {
                r.cycles(1);
                peak = Math.max(peak, r.run().last.feedMoles() / steady);
            }
            r.cycles(20);
            System.out.printf(Locale.ROOT, "ABSORBER_LESS line at %d, %.0f %% less: full in cycle %d, felt %d later, %.3f cycles wait, %.3f taken, at rest over %d of 400, %d solves; open again: at most %.2f%n",
                    stands, 100 * less, full, felt, left, taken, rested, r.solves.asked() - solves, peak);
            assertTrue(peak < 2, "no more than the waiting cycle on top: " + peak);
            assertEquals(steady, r.run().last.feedMoles(), 1e-6 * steady, "the flow of before");
            closes(r, "ABSORBER_LESS");
        }
    }

    /**
     * A line that took next to nothing asks for all of the gas again (T-502 behind K-501, 2026-12-27): the full account gives it at once, by the make it holds and
     * not by the last one, which it closed down itself; the gas behind it is back before the account has run out.
     */
    @Test
    void aFullAccountGivesWhatItsLineAsksAgain() {
        for (double share : new double[] {.02, 0}) for (int stands : new int[] {20, 40, 60, 80, 100}) {
            var r = rig(AbsorberTestCase.treater(), Built.FULL, stands);
            r.cycles(60);
            double least = share * mass(r.run().last.products().get(0).moles()) / r.seconds() / mass(r.plant.solvent());
            asksAgain(r, () -> r.hold(2, least), () -> r.hold(2, 1000), String.format(Locale.ROOT, "valve at %.0f %%, line at %d", 100 * share, stands));
        }
    }

    /** The same behind a compressor, which takes its own volume of what stands at its suction. */
    @Test
    void aFullAccountGivesWhatItsCompressorAsksAgain() {
        var plant = AbsorberTestCase.treater();
        double volume = 265 * 8.314 * 323 / (plant.design().topPressurePascal() - 2e5) * 1.05;
        for (int stands : new int[] {20, 60, 100}) {
            var r = rig(plant, new Built(1, 1, 5e5, Map.of(), new FlowControl.Compressor(volume, 1.2)), stands);
            r.cycles(60);
            asksAgain(r, () -> displace(r, .02 * volume), () -> displace(r, volume), "compressor, line at " + stands);
        }
    }

    private static void displace(Rig r, double volume) {
        var at = r.world.ledger.latest().get(r.valves[2]);
        r.world.registry.submit(List.of(new WorldTopologyLedger.Edit(r.valves[2], new WorldTopologyLedger.Registration(at.device().withControl(((FlowControl.Compressor) at.device().control()).withDisplacement(volume)), at.spec(),
                at.revision() + 1))), r.world.ledger.nextIdentity(), null);
    }

    /** kg/s in the treated gas's line over its last slice. */
    private static double flow(Rig r) {
        double[] flows = r.world.coordinator.lastResult(r.world.registry.owner(r.ports[2])).orElseThrow().averageMassFlows();
        return Math.abs(flows[flows.length - 1]);
    }

    private static void asksAgain(Rig r, Runnable less, Runnable all, String label) {
        double steady = r.run().last.feedMoles(), before = r.top(H2S), line = flow(r);
        less.run();
        int full = 0;
        for (int after = 0; after < 10; full++) {
            r.cycles(1);
            if (after > 0 || r.says(Condition.PRODUCT_FULL)) after++;
            assertTrue(full < 60, label + ": the account fills");
        }
        double held = held(r, Port.OFF_GAS) / steady, peak = 0, through = 0, worst = 0;
        all.run();
        var flow = new StringBuilder();
        double[] each = new double[20];
        for (int cycle = 0; cycle < each.length; cycle++) {
            r.cycles(1);
            each[cycle] = flow(r) / line;
            peak = Math.max(peak, each[cycle]);
            through = Math.max(through, r.run().last.feedMoles() / steady);
            if (r.run().last.feedMoles() > 0) worst = Math.max(worst, r.top(H2S));
            if (cycle < 10) flow.append(String.format(Locale.ROOT, " %.2f", each[cycle]));
        }
        System.out.printf(Locale.ROOT, "ABSORBER_AGAIN %s: %.2f cycles held; gives%s; at most %.2f, through the trays %.2f, treated gas %.1f ppm for %.1f%n", label, held, flow, peak, through, worst, before);
        for (int cycle = 2; cycle < each.length; cycle++) assertTrue(each[cycle] > .9, label + ": cycle " + cycle + " gives " + each[cycle]);
        assertTrue(each[1] >= .95, label + ": all it is asked in the second cycle: " + each[1]);
        r.cycles(40);
        assertEquals(steady, r.run().last.feedMoles(), 1e-3 * steady, "the flow of before");
        closes(r, "ABSORBER_AGAIN");
    }

    /** The parent's notice: a gas line under the column's own pressure says so, with both. */
    @Test
    void aGasLineUnderTheColumnsPressureSaysBoth() {
        var r = rig(AbsorberTestCase.treater(), new Built(1, 1, -2e5, Map.of()));
        run(r, 20, 5, "ABSORBER_LOW");
        assertEquals(0, r.run().last.feedMoles(), 1e-6);
        var said = Condition.find(r.ops.conditions(r.unit), Condition.LOW_LINE);
        assertNotNull(said, r.ops.conditions(r.unit)::toString);
        assertEquals("the gas line stands at 45.00 bar, under the column's 47.10 bar: raise its pressure", said.text());
    }

    /** F1b in a plant: a solvent full of salts foams, the trays say so and by what, and the solve holds it. */
    @Test
    void aSaltySolventFoams() {
        var r = rig(AbsorberTestCase.treater(), new Built(1, 1, 5e5, Map.of("acid_chloride", Map.of("Water", .03), "degraded_amine", Map.of("Water", .02))));
        run(r, 50, 25, "ABSORBER_SALTS");
        var foaming = r.run().foaming;
        System.out.println("ABSORBER_SALTS " + foaming + ", flood " + r.run().table.flood().perFeed());
        assertTrue(foaming.salts() > 1 && foaming.degraded() > .8, foaming::toString);
        assertTrue(r.says(Condition.FOAMING), r.ops.conditions(r.unit)::toString);
        assertEquals(foaming.factor(), r.run().table.solvent().foaming().factor(), .02);
        var tags = r.world.model.tagModel();
        for (int q = 0; q < tags.tagCount(); q++) if (tags.tags().get(q).id().equals("degraded_amine")) {
            assertEquals(0, r.tally.at(r.ports[2])[q], 0, "nothing dissolved leaves with the gas");
            assertTrue(r.tally.at(r.ports[3])[q] > 0);
        }
        closes(r, "ABSORBER_SALTS");
    }

    /** A changed solvent flow is a set point: it runs at once and asks its solve at once, up and down. */
    @Test
    void aChangedSolventAsksAtOnce() {
        var r = rig(AbsorberTestCase.treater(), new Built(1, 2, 5e5, Map.of()));
        run(r, 60, 60, "ABSORBER_SET");
        for (double kilograms : new double[] {1.8, 1.35}) {
            int asked = r.solves.asked();
            var u = r.column();
            r.world.ledger.column(u.withSetpoints(u.setpoints().withSolventFlow(kilograms)));
            r.ops.edited(r.unit);
            r.cycles(3);
            System.out.printf(Locale.ROOT, "ABSORBER_SET %.2f kg/s: %d solves, treated %.3f ppm; %s%n", kilograms, r.solves.asked() - asked, r.top(H2S), r.ops.status(r.unit));
            assertEquals(kilograms, mass(r.run().last.solvent().moles()) / r.seconds(), .01);
            assertEquals(DriftBands.Trigger.SETPOINT, r.solves.jobs.get(asked).trigger());
            assertEquals(kilograms, r.run().table.reference().setpoints().solventFlow(), 0);
            r.cycles(60);
            assertTrue(r.solves.asked() - asked <= 1 + ColumnOperation.PROFILE_SOLVES, "asked " + (r.solves.asked() - asked));
        }
        // A solve of it that fails keeps the table and the new flow, and is not asked every cycle.
        r.solves.fails = "no such column";
        int asked = r.solves.asked();
        var u = r.column();
        r.world.ledger.column(u.withSetpoints(u.setpoints().withSolventFlow(1.5)));
        r.ops.edited(r.unit);
        r.cycles(30);
        assertEquals(1.5, mass(r.run().last.solvent().moles()) / r.seconds(), .01);
        assertTrue(r.solves.asked() - asked <= 2, "asked " + (r.solves.asked() - asked));
        assertTrue(r.says(Condition.SOLVE_REFUSED), r.ops.conditions(r.unit)::toString);
        closes(r, "ABSORBER_SET");
    }

    /** Proof 2's other half: the rich solvent's line shut and opened. The solvent stands, the gas goes by. */
    @Test
    void aBlockedBottomsStopsTheSolventAlone() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 50, 50, "ABSORBER_RICH");
        double before = r.top(H2S);
        r.hold(3, 0);
        run(r, 80, 10, "ABSORBER_RICH");
        assertEquals(0, r.run().last.solvent().total(), 1e-6);
        assertEquals(265, r.run().last.feedMoles() / r.seconds(), 3, "the gas goes by");
        assertEquals(1e6 * 1.528 / 264.978, r.top(H2S), 50, "untreated");
        var said = Condition.find(r.ops.conditions(r.unit), Condition.PRODUCT_FULL);
        assertNotNull(said, r.ops.conditions(r.unit)::toString);
        assertEquals(Port.BOTTOMS, said.outlet().port());
        assertEquals(0, said.value(), 1e-9);
        r.hold(3, 1000);
        run(r, 60, 10, "ABSORBER_RICH_FREED");
        assertEquals(before, r.top(H2S), .05 * before);
        closes(r, "ABSORBER_RICH");
    }

    /**
     * A refusal is of a state (merged-engine faults, 2026-12-26): it is said while the table kept does not serve what the column takes, and no longer once the gas is back
     * inside that table's bands.
     */
    @Test
    void aRefusalLeavesWithItsState() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 50, 50, "ABSORBER_OUTAGE");
        var table = r.run().table;
        double[] poor = r.plant.gas().clone();
        poor[AbsorberTestCase.AXIS.indexOf(H2S)] *= .6;
        r.solves.fails = "no such column";
        for (int outage = 0; outage < 2; outage++) {
            source(r, 0, spec -> new FluidDeviceSpec(1, r.plant.gasKelvin() - 12, spec.pressure(), poor));
            int asked = r.solves.asked();
            run(r, 30, 10, "ABSORBER_OUTAGE");
            assertTrue(r.says(Condition.SOLVE_REFUSED), r.ops.conditions(r.unit)::toString);
            assertTrue(r.ops.status(r.unit).contains("no such column"), r.ops.status(r.unit));
            assertTrue(r.solves.asked() - asked <= 2, "the gas on its way and the gas that came, not one a cycle: " + (r.solves.asked() - asked));
            source(r, 0, spec -> new FluidDeviceSpec(1, r.plant.gasKelvin(), spec.pressure(), r.plant.gas()));
            run(r, 30, 10, "ABSORBER_BACK");
            assertSame(table, r.run().table, "the table of before serves");
            assertFalse(r.says(Condition.SOLVE_REFUSED), r.ops.conditions(r.unit)::toString);
        }
        closes(r, "ABSORBER_OUTAGE");
    }

    /** The gas's or the solvent's source ({@code line} 0 or 1) with another make-up. */
    private static void source(Rig r, int line, java.util.function.UnaryOperator<FluidDeviceSpec> change) {
        var at = r.world.registry.registrations().values().stream().filter(x -> x.device().kind() == Kind.GENERATOR && x.device().position().x() == 0 && x.device().position().z() == 20 * line).findFirst().orElseThrow();
        r.world.registry.submit(List.of(new WorldTopologyLedger.Edit(at.device().id(), new WorldTopologyLedger.Registration(at.device(), change.apply(at.spec()), at.revision() + 1))), r.world.ledger.nextIdentity(), null);
    }

    /** F1b while it runs: the solvent's amine degrades, the foam's band asks a solve, and the new table holds the factor. (A strong acid's salt asks by the anion's own band first.) */
    @Test
    void aSolventThatDegradesAsksASolve() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 50, 50, "ABSORBER_TURNS");
        int asked = r.solves.asked();
        double clean = r.run().table.flood().perFeed();
        assertFalse(r.says(Condition.FOAMING));
        // A hundredth of a degree with it: an edit of a source's dissolved matter alone does not reach the running line (FluidDeviceSpec.equals leaves it out).
        source(r, 1, spec -> new FluidDeviceSpec(1, spec.temperature() + .01, spec.pressure(), r.plant.solvent()).withContents(Map.of("degraded_amine", Map.of("Water", .06))));
        run(r, 80, 20, "ABSORBER_TURNS");
        System.out.println("ABSORBER_TURNS " + r.solves.log.subList(asked, r.solves.asked()) + "; " + r.run().foaming);
        assertTrue(r.solves.jobs.subList(asked, r.solves.asked()).stream().anyMatch(j -> j.trigger() == DriftBands.Trigger.FOAMING), "the foam asks");
        assertTrue(r.says(Condition.FOAMING), r.ops.conditions(r.unit)::toString);
        assertTrue(r.run().table.flood().perFeed() > 1.05 * clean, "the trays flood sooner");
        assertEquals(r.run().foaming.factor(), r.run().table.solvent().foaming().factor(), DriftBands.SYSTEM_FACTOR);
        closes(r, "ABSORBER_TURNS");
    }

    /** F7 in a plant: the hydrogen sulfide of the gas moves by a tenth and back every few cycles, and asks no solve. */
    @Test
    void aSwingOfTheGassSulfurAsksNoSolve() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 50, 50, "ABSORBER_SULFUR");
        int asked = r.solves.asked(), h2s = AbsorberTestCase.AXIS.indexOf(H2S);
        double least = 1, most = 0;
        for (int half = 0; half < 24; half++) {
            double[] gas = r.plant.gas().clone();
            gas[h2s] *= half % 2 == 0 ? 1.1 : .9;
            source(r, 0, spec -> new FluidDeviceSpec(1, r.plant.gasKelvin(), spec.pressure(), gas));
            for (int c = 0; c < 4; c++) {
                r.cycles(1);
                double[] taken = r.run().last.feed().moles();
                double share = taken[h2s] / Arrays.stream(taken).sum();
                least = Math.min(least, share);
                most = Math.max(most, share);
            }
        }
        System.out.printf(Locale.ROOT, "ABSORBER_SULFUR %.4f to %.4f %% in the gas; asked %s%n", 100 * least, 100 * most, r.solves.log.subList(asked, r.solves.asked()));
        assertTrue(most > 1.15 * least, "the gas did swing");
        assertEquals(asked, r.solves.asked());
        closes(r, "ABSORBER_SULFUR");
    }

    /** The owner's case, D10: liquid oil in the gas leaves with the rich solvent, the books close and the notice names it. */
    @Test
    void oilInTheGasLeavesWithTheRichSolvent() {
        var dry = AbsorberTestCase.treater();
        int oil = AbsorberTestCase.AXIS.indexOf("crude_pc08");
        double[] gas = dry.gas().clone();
        gas[oil] = 1.35 * 1000e-6 / AbsorberTestCase.WORLD.molecularWeight(oil);
        var r = rig(dry.with(gas, dry.solvent()), Built.FULL);
        run(r, 80, 20, "ABSORBER_WET_GAS");
        double up = r.run().last.products().get(0).moles()[oil], down = r.run().last.products().get(1).moles()[oil];
        System.out.printf(Locale.ROOT, "ABSORBER_WET_GAS %.3e mol of oil up and %.3e down a cycle; %s%n", up, down, r.run().foaming);
        assertTrue(down > 0 && up < .02 * down, up + " up, " + down + " down");
        var said = Condition.find(r.ops.conditions(r.unit), Condition.FOAMING);
        assertNotNull(said, r.ops.conditions(r.unit)::toString);
        assertTrue(said.text().endsWith("oil that comes with the gas as a liquid"), said.text());
        closes(r, "ABSORBER_WET_GAS");
    }

    /** A profile that never settles: five solves, then the table stands and says so; a refused start is asked at the solves' own spacing. */
    @Test
    void anUnsettledProfileEndsAndARefusedStartIsNotPressed() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        r.solves.restless = true;
        run(r, 120, 40, "ABSORBER_RESTLESS");
        assertEquals(ColumnOperation.PROFILE_SOLVES, r.solves.asked());
        assertTrue(r.ops.conditions(r.unit).stream().anyMatch(c -> c.condition() == Condition.ADVISORY && c.text().contains("did not settle")), r.ops.conditions(r.unit)::toString);
        assertEquals(8.2, r.top(H2S), .5);

        var refused = rig(AbsorberTestCase.treater(), Built.FULL);
        refused.solves.fails = "no such column";
        run(refused, 100, 25, "ABSORBER_REFUSED");
        System.out.println("ABSORBER_REFUSED " + refused.solves.asked() + " solves in 100 cycles");
        assertTrue(refused.solves.asked() <= 5, "asked " + refused.solves.asked());
        assertTrue(refused.says(Condition.SOLVE_REFUSED) && refused.says(Condition.UNTREATED), refused.ops.conditions(refused.unit)::toString);
        assertEquals(265, refused.run().last.feedMoles() / refused.seconds(), 3, "the loop runs on");
        closes(refused, "ABSORBER_REFUSED");
    }

    /** A saved point its service cannot run on: the reason shows while the table in force goes on, and leaves with the point. */
    @Test
    void theReasonShowsBesideATableInForce() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 30, 30, "ABSORBER_UNDESIGNED");
        int asked = r.solves.asked();
        r.solves.undesigned = "the saved point's solvent holds no amine";
        r.hold(0, 1.5);
        run(r, 20, 10, "ABSORBER_UNDESIGNED");
        assertEquals(asked, r.solves.asked());
        assertFalse(r.run().table.untreated());
        assertEquals(1.5 * 265, r.run().last.feedMoles() / r.seconds(), 5, "the column runs on");
        var said = Condition.find(r.ops.conditions(r.unit), Condition.SOLVE_REFUSED);
        assertNotNull(said, r.ops.conditions(r.unit)::toString);
        assertEquals("the saved point's solvent holds no amine", said.text());
        assertTrue(r.ops.status(r.unit).contains(said.text()), r.ops.status(r.unit));
        r.solves.undesigned = null;
        run(r, 20, 10, "ABSORBER_DESIGNED");
        assertTrue(r.solves.asked() > asked);
        assertFalse(r.says(Condition.SOLVE_REFUSED));
    }

    /**
     * The treated gas's line runs on when the first solved table puts the solvent's vapour in it, and when the gas brings a trace of a compound
     * its line never carried, whenever in a cycle it solves: it gives what its list carries, and the rest waits in the account.
     */
    @Test
    void aNewCompoundDoesNotStopTheTreatedGas() {
        for (int stands : new int[] {20, 40, 60, 80, 100}) {
            var r = rig(AbsorberTestCase.treater(), Built.FULL, stands);
            long treated = r.ports[2];
            r.cycles(40);
            assertFalse(r.run().table.untreated());
            assertTrue(carries(r, treated, AbsorberTestCase.MDEA), "its line carries the solvent's vapour");
            assertEquals(List.of(), r.tally.stood.get(treated), "line at " + stands + ": slices the treated gas stood in as the first solved table took force");
            closes(r, "ABSORBER_GROWS");

            int propane = AbsorberTestCase.AXIS.indexOf("Propane");
            double[] gas = r.plant.gas().clone();
            assertEquals(0, gas[propane], 0);
            gas[propane] = 1e-4 * Arrays.stream(gas).sum();
            var source = r.world.ledger.latestAt(new PhysicalFluidTopology.Position(EventPathWorld.DIM, 0, 64, 0));
            var spec = source.spec();
            r.world.registry.submit(List.of(new WorldTopologyLedger.Edit(source.device().id(), new WorldTopologyLedger.Registration(source.device(), new FluidDeviceSpec(1, spec.temperature(), spec.pressure(), gas), source.revision() + 1))),
                    r.world.ledger.nextIdentity(), null);
            int waited = 0;
            // Tick by tick through the cycles in which the propane waits for the list.
            for (int t = 0; t < 600; t++) {
                r.world.runTo(r.world.ledger.onlineTick() + 1);
                if (r.column().station(Port.OFF_GAS, 0).account().moles()[propane] > 0 && !carries(r, treated, "Propane") && waited++ % 10 == 0) closes(r, "ABSORBER_WAITS");
            }
            r.cycles(24);
            System.out.printf(Locale.ROOT, "ABSORBER_GROWS line at %d: the propane waited %d ticks, %.0f ppm of it in the treated gas; slices stood in %s%n", stands, waited, r.top("Propane"), r.tally.stood.get(treated));
            assertTrue(waited > 0, "the case has a compound that waits");
            assertTrue(carries(r, treated, "Propane"), "its line carries the propane");
            assertEquals(List.of(), r.tally.stood.get(treated), "line at " + stands + ": slices the treated gas stood in as the propane came");
            closes(r, "ABSORBER_GROWS");
        }
    }

    private static boolean carries(Rig r, long port, String compound) {
        return r.world.coordinator.model(r.world.registry.owner(port)).components().contains(compound);
    }

    /** Row 7, Q6: a lean oil in the solvent's place. */
    @Test
    void aLeanOilsAbsorberRuns() {
        var r = rig(AbsorberTestCase.oil(), Built.FULL);
        run(r, 50, 10, "ABSORBER_OIL");
        int asked = r.solves.asked();
        double left = r.top("Propane");
        System.out.printf(Locale.ROOT, "ABSORBER_OIL %.0f ppm of propane left%n", left);
        assertTrue(left < 7e4 && left > 100);
        r.cycles(60);
        assertEquals(asked, r.solves.asked());
        closes(r, "ABSORBER_OIL");
    }
}
