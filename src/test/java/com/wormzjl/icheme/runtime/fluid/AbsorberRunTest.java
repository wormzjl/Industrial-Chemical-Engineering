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
 * on; nothing here starts it. The flows of the two lines are held by valves of the plant's own. The gas goes by in the column's gas space, a vessel between its two gas valves
 * ({@code ABSORBER_GAS_SIDE_PLAN.md}), built holding cold hydrogen as the loop it stands in is; the treated gas's own valve holds it at the column's pressure.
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
        ColumnOperation ops;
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
            var outcome = fails != null ? new ColumnSolve.Failed(fails) : ColumnSolve.run(job, world.coordinator.model(java.util.Objects.requireNonNull(ops.feedIsland(world.ledger.column(unit)), "the world sends no solve of a feed in no network")), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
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

    /** {@code ports}: what stands for the gas inlet, the solvent, the treated gas and the rich solvent: the gas space for both gases. */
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

        /** The pressure in the gas space, Pa. */
        double pressure() {
            return world.coordinator.lastResult(world.registry.owner(ports[0])).orElseThrow().graph().reservoirs().stream().filter(n -> n.id() == ports[0]).findFirst().orElseThrow().state().pressure();
        }

        /** The treated gas's own valve holds the gas space at the column's pressure again. */
        void open() {
            law(2, FlowControl.ValveSource.PRESSURE, plant.design().topPressurePascal());
        }

        /** Holds the gas ({@code line} 0), the solvent (1), the treated gas (2) or the rich solvent (3) line's own valve at {@code share} of the design's flow. */
        void hold(int line, double share) {
            law(line, FlowControl.ValveSource.MASS_FLOW, share * mass(line % 2 == 0 ? plant.gas() : plant.solvent()));
        }

        private void law(int line, FlowControl.ValveSource source, double target) {
            var r = world.ledger.latest().get(valves[line]);
            var law = (FlowControl.ControlValve) r.device().control();
            world.registry.submit(List.of(new WorldTopologyLedger.Edit(valves[line], new WorldTopologyLedger.Registration(
                    r.device().withControl(new FlowControl.ControlValve(source, target, law.sensor(), law.revision() + 1)), r.spec(), r.revision() + 1))),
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

    /** The gas space of T-302's shell, m³. */
    private static final double GAS_SPACE = 9;

    private static FluidWorldAuthority.PortSpot spot(Port port, long valve, int x, int z, Direction toward) {
        return new FluidWorldAuthority.PortSpot(port, 0, valve, new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, z), toward, 1e5, 300);
    }

    /** What the gas space is built holding: hydrogen at {@code pressure} and 45 °C. */
    private static StartingCharge cold(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model, double pressure) {
        double[] n = new double[model.componentCount()];
        n[model.components().indexOf("Hydrogen")] = 1;
        return new StartingCharge(Map.of("Hydrogen", GAS_SPACE / model.flashTP(318, pressure, n, () -> {}).volume()), 318);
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
        var leanLine = new FluidDeviceSpec(1, plant.solventKelvin(), top + 10e5, solvent);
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
                    : world.place(14, 64, z, Kind.VALVE, Direction.EAST, line == 2 ? new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE, top, sensors[line], 1)
                    : new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 1000, sensors[line], 1), spec, BORE);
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
        long[] ports = {first, first + 1, first, first + 2};
        var g = world.registry.registrations().get(own[0]).device().geometry();
        var stations = List.of(new ColumnUnit.Station(Port.FEED, 0, 0, own[0], Account.empty(m)), new ColumnUnit.Station(Port.OFF_GAS, 0, 0, own[2], Account.empty(m)),
                new ColumnUnit.Station(Port.BOTTOMS, 0, ports[3], own[3], Account.empty(m)), new ColumnUnit.Station(Port.SOLVENT, 0, ports[1], own[1], Account.empty(m)));
        world.ledger.column(new ColumnUnit(unit, new PhysicalFluidTopology.Position(EventPathWorld.DIM, 9, 70, 0), true, plant.setpoints(), stations, ColumnUnit.Totals.empty(m), List.of(), null, false, 0,
                ColumnUnit.Utilities.NONE, ColumnUnit.Members.NONE, 0, 0, com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL, ports[0]));
        world.registry.submit(List.of(
                new WorldTopologyLedger.Edit(ports[0], FluidWorldAuthority.gasSpace(ports[0], new FluidWorldAuthority.GasSpace(GAS_SPACE, 8, cold(model, .97 * top)), spot(Port.FEED, own[0], 7, 0, Direction.WEST),
                        spot(Port.OFF_GAS, own[2], 11, 8, Direction.EAST), g, FluidDeviceSpec.nitrogen(world.catalog).composition(), null)),
                new WorldTopologyLedger.Edit(ports[1], new WorldTopologyLedger.Registration(port(ports[1], 7, 20, Kind.VOID, Direction.WEST, g), new FluidDeviceSpec(1, 323, top, solvent), 0)),
                new WorldTopologyLedger.Edit(ports[3], new WorldTopologyLedger.Registration(port(ports[3], 11, 12, Kind.GENERATOR, Direction.EAST, g), new FluidDeviceSpec(1, 320, bottom, solvent), 0))), first + 3, null);
        var solves = new Solves(plant.design());
        return wired(new Rig(world, ops, tally, solves, plant, unit, ports, valves));
    }

    private static Rig wired(Rig r) {
        r.solves.world = r.world;
        r.solves.ops = r.ops;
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
            long at = s.port() == Port.FEED ? u.vessel() : s.device();
            double[] a = s.account().moles(), b = r.tally.movedMoles.getOrDefault(at, none);
            for (int c = 0; c < n; c++) if (s.port().inlet()) arrived[c] += -b[c] - a[c];
            else out[c] += a[c] + b[c];
            if (s.port() == Port.BOTTOMS) given += s.account().energy() + r.tally.movedEnergy.getOrDefault(at, 0.);
        }
        double[] taken = totals.taken().moles(), made = totals.produced().moles(), before = taken, after = made;
        // What the solvent gives the gas is freed on its way: the inlets close with their bound gas taken apart.
        if (r.plant.amine() != null) {
            var service = WaterTrays.on(AbsorberTestCase.AXIS);
            before = service.apparent(taken);
            after = service.apparent(made);
            arrived = service.apparent(arrived);
        }
        double scale = totals.taken().total(), in = 0, products = 0, parts = 0;
        for (int c = 0; c < n; c++) {
            in = Math.max(in, Math.abs(arrived[c] - before[c]));
            products = Math.max(products, Math.abs(out[c] - made[c]));
            parts = Math.max(parts, Math.abs(after[c] - before[c]));
        }
        var books = r.world.ledger.snapshot();
        double energy = totals.taken().energy() + totals.condenser() - given + books.constructed().totalEnergy() - books.destroyed().totalEnergy();
        System.out.printf(Locale.ROOT, "%s_BOOKS taken %.4e mol; off by: inlets %.2e, products %.2e, parts %.2e of it; energy %.2e of %.3e J; %d solves%n", label, scale, in / scale, products / scale, parts / scale,
                energy / Math.abs(totals.taken().energy()), totals.taken().energy(), r.solves.asked());
        assertTrue(in < 1e-9 * scale && products < 1e-9 * scale && parts < 1e-9 * scale, "the moles close");
        assertEquals(0, energy, 1e-9 * Math.abs(totals.taken().energy()), "the energy closes");
        assertEquals(0, held(r, Port.OFF_GAS), 0, "the treated gas waits nowhere");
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
        r.cycles(400); // the dissolved gas of the start leaves the bottoms and the rich solvent's line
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

    /** The gas passes as it comes, whenever in a cycle its line solves: a swing of a fifth every 40 s goes through at the column's pressure, and at a steady gas the loop rests. */
    @Test
    void theGasPassesAsItComes() {
        for (int stands : new int[] {20, 60, 100}) {
            var r = rig(AbsorberTestCase.treater(), Built.FULL, stands);
            r.cycles(260); // the first gas leaves the gas space, a minute's flow of it
            int rested = 0;
            for (int c = 0; c < 200; c++) {
                r.cycles(1);
                if (r.world.coordinator.certified(r.world.registry.owner(r.ports[0]))) rested++;
            }
            double low = 1e9, high = 0, least = 1e9, most = 0, top = r.plant.design().topPressurePascal();
            for (int c = 0; c < 240; c++) {
                r.hold(0, 1 + .2 * Math.sin(2 * Math.PI * c / 8));
                r.cycles(1);
                low = Math.min(low, r.pressure());
                high = Math.max(high, r.pressure());
                least = Math.min(least, flow(r));
                most = Math.max(most, flow(r));
            }
            System.out.printf(Locale.ROOT, "ABSORBER_PASS line at %d: at rest over %d of 200 cycles; in a 40 s swing %.3f to %.3f bar, treated gas %.3f to %.3f kg/s of %.3f%n", stands, rested, low / 1e5, high / 1e5, least, most, mass(r.plant.gas()));
            assertTrue(rested > 150, "line at " + stands + " rests over " + rested + " of 200 cycles");
            assertEquals(top, low, .01 * top);
            assertEquals(top, high, .01 * top);
            assertTrue(most > 1.1 * least, "the swing goes through");
            closes(r, "ABSORBER_PASS");
        }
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
            for (int c = 0; c < 240; c++) {
                r.hold(0, 1 + .2 * Math.sin(2 * Math.PI * c / period));
                r.cycles(1);
                double shown = r.top(H2S), at = Math.max(0, Math.min(11.999, (r.run().last.feedMoles() / r.seconds() / 265 - .8) * 30));
                worst = Math.max(worst, shown);
                best = Math.min(best, shown);
                under = Math.max(under, truth[(int) at] * (1 - at % 1) + truth[(int) at + 1] * (at % 1) - shown);
            }
            int count = r.solves.asked() - asked;
            System.out.printf(Locale.ROOT, "ABSORBER_SWING of 20 %% every %.0f s: %d solves in %.0f process seconds, the treated gas between %.2f and %.2f ppm, at most %.1f under a fresh solve%n",
                    period * r.seconds(), count, 240 * r.seconds(), best, worst, under);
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

    /** At two and a half times the design's gas nothing limits. At nine times the trays flood (it stands at seven and a third with this solvent): a notice, and the gas goes on. */
    @Test
    void theTraysSayTheyFloodAndCutNothing() {
        var r = rig(AbsorberTestCase.treater(), new Built(1, 1, 40e5, Map.of()));
        run(r, 50, 50, "ABSORBER_MORE");
        r.hold(0, 2.5);
        run(r, 150, 25, "ABSORBER_MORE");
        assertEquals(2.5 * 265, r.run().last.feedMoles() / r.seconds(), 8);
        assertFalse(r.says(Condition.HIGH_LOAD), r.ops.conditions(r.unit)::toString);
        r.hold(0, 7);
        run(r, 100, 25, "ABSORBER_NEAR");
        assertEquals(7 * 265, r.run().last.feedMoles() / r.seconds(), 20);
        var near = Condition.find(r.ops.conditions(r.unit), Condition.HIGH_LOAD);
        assertNotNull(near, r.ops.conditions(r.unit)::toString);
        assertTrue(near.value() < 1, near::toString);
        r.hold(0, 9);
        run(r, 150, 25, "ABSORBER_FLOODS");
        var floods = Condition.find(r.ops.conditions(r.unit), Condition.HIGH_LOAD);
        System.out.printf(Locale.ROOT, "ABSORBER_FLOODS %.0f mol/s; %s%n", r.run().last.feedMoles() / r.seconds(), r.ops.conditions(r.unit));
        assertTrue(floods != null && floods.value() > 1 && floods.text().contains("floods"), r.ops.conditions(r.unit)::toString);
        assertEquals(9 * 265, r.run().last.feedMoles() / r.seconds(), 25, "nothing is cut");
        assertEquals(1.35, mass(r.run().last.solvent().moles()) / r.seconds(), .01, "the solvent goes on");
        closes(r, "ABSORBER_FLOODS");
    }

    /** The treated gas's line shut and opened: the gas space rises to what its gas line stands at, and nothing passes; the solvent goes on. Open again it all passes, treated. */
    @Test
    void aBlockedTreatedGasRaisesTheGasSpace() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        run(r, 50, 50, "ABSORBER_BLOCK");
        double before = r.top(H2S), top = r.plant.design().topPressurePascal();
        r.hold(2, 0);
        run(r, 80, 10, "ABSORBER_BLOCK");
        System.out.printf(Locale.ROOT, "ABSORBER_BLOCK the gas space stands at %.2f bar%n", r.pressure() / 1e5);
        assertEquals(top + 5e5, r.pressure(), .1e5, "its line's own pressure");
        assertEquals(0, r.run().last.feedMoles(), 1e-3 * 265 * r.seconds());
        assertEquals(1.35, mass(r.run().last.solvent().moles()) / r.seconds(), .01, "the solvent goes on");
        r.open();
        double worst = 0;
        for (int c = 0; c < 20; c++) {
            r.cycles(1);
            if (r.run().last.feedMoles() > 0) worst = Math.max(worst, r.top(H2S));
        }
        run(r, 40, 10, "ABSORBER_FREED");
        System.out.printf(Locale.ROOT, "ABSORBER_FREED at most %.1f ppm on the way, %.2f after, %.2f before%n", worst, r.top(H2S), before);
        assertEquals(265, r.run().last.feedMoles() / r.seconds(), 3, "the flow of before");
        assertEquals(top, r.pressure(), .01 * top);
        assertEquals(before, r.top(H2S), .05 * before);
        closes(r, "ABSORBER_BLOCK");
    }

    /** A treated gas's line that takes less than comes: the gas space rises until the gas line gives just that, and there both rest, with nothing limited. */
    @Test
    void aLineThatTakesLessRaisesTheGasSpace() {
        for (double[] c : new double[][] {{20, .2}, {100, .2}, {40, .01}}) {
            var r = rig(AbsorberTestCase.treater(), Built.FULL, (int) c[0]);
            r.cycles(60);
            double steady = r.run().last.feedMoles(), top = r.plant.design().topPressurePascal(), line = flow(r);
            r.hold(2, (1 - c[1]) * line / mass(r.plant.gas()));
            r.cycles(600);
            int rested = 0;
            for (int cycle = 0; cycle < 200; cycle++) {
                r.cycles(1);
                if (r.world.coordinator.certified(r.world.registry.owner(r.ports[0]))) rested++;
            }
            double taken = r.run().last.feedMoles() / steady, stands = r.pressure();
            var said = r.ops.conditions(r.unit);
            r.open();
            r.cycles(40);
            System.out.printf(Locale.ROOT, "ABSORBER_LESS line at %.0f, %.0f %% less: %.3f taken at %.2f bar, at rest over %d of 200; %s%n", c[0], 100 * c[1], taken, stands / 1e5, rested, said);
            assertEquals(1 - c[1], taken, .004, "what its line takes");
            assertTrue(stands > top && stands <= top + 5.01e5, "at " + stands);
            assertTrue(said.stream().allMatch(x -> x.condition() == Condition.ADVISORY), said::toString);
            assertTrue(rested > 150, "rests over " + rested + " of 200 cycles");
            assertEquals(steady, r.run().last.feedMoles(), 1e-3 * steady, "the flow of before");
            closes(r, "ABSORBER_LESS");
        }
    }

    /** The column stands at the pressure of its gas lines: 5 bar over its design its table is solved there, and its solvent inlet and its bottoms follow it, as they come back with it. */
    @Test
    void itsSolveAndItsLiquidPortsFollowItsPressure() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        r.cycles(60);
        double solvent = port(r, 1), rich = port(r, 3), clean = r.top(H2S), top = r.plant.design().topPressurePascal();
        for (double bar : new double[] {51, 47}) {
            int asked = r.solves.asked();
            r.law(2, FlowControl.ValveSource.PRESSURE, bar * 1e5);
            r.cycles(80);
            double at = r.run().table.products().get(r.run().table.product(Port.OFF_GAS, 0)).pressure();
            System.out.printf(Locale.ROOT, "ABSORBER_PRESSURE %.2f bar, table of %.2f bar, treated %.3f ppm, solvent inlet %.2f bar, bottoms %.2f bar; %s%n", r.pressure() / 1e5, at / 1e5, r.top(H2S), port(r, 1) / 1e5, port(r, 3) / 1e5,
                    r.solves.log.subList(asked, r.solves.asked()));
            assertEquals(bar * 1e5, r.pressure(), 1e3);
            assertEquals(bar * 1e5, at, .02e5, "the table's own pressure");
            assertTrue(r.solves.jobs.subList(asked, r.solves.asked()).stream().anyMatch(j -> j.trigger() == DriftBands.Trigger.PRESSURE), "the pressure asks");
            assertEquals(solvent + bar * 1e5 - top, port(r, 1), ColumnOperation.FOLLOW_PASCAL);
            assertEquals(rich + bar * 1e5 - top, port(r, 3), ColumnOperation.FOLLOW_PASCAL);
            assertEquals(port(r, 1) - solvent, port(r, 3) - rich, 1, "both by one step");
        }
        assertEquals(clean, r.top(H2S), .05 * clean, "as before");
        closes(r, "ABSORBER_PRESSURE");
    }

    /** The pressure the node of a liquid port stands at, Pa. */
    private static double port(Rig r, int which) {
        return r.world.coordinator.lastResult(r.world.registry.owner(r.ports[which])).orElseThrow().graph().reservoirs().stream().filter(n -> n.id() == r.ports[which]).findFirst().orElseThrow().state().pressure();
    }

    /** Behind a compressor: turned down it draws less and the gas space rises, turned up again it draws its volume of the gas space at once, and the gas is treated all the while. */
    @Test
    void aCompressorDrawsTheGasSpace() {
        var plant = AbsorberTestCase.treater();
        double volume = 265 * 8.314 * 323 / plant.design().topPressurePascal() * 1.05;
        for (int stands : new int[] {20, 60}) {
            var r = rig(plant, new Built(1, 1, 5e5, Map.of(), new FlowControl.Compressor(volume, 1.2)), stands);
            r.cycles(80);
            double before = r.top(H2S), line = flow(r), worst = 0;
            displace(r, .02 * volume);
            r.cycles(30);
            double least = flow(r), stood = r.pressure();
            displace(r, volume);
            var flow = new StringBuilder();
            double second = 0;
            for (int cycle = 0; cycle < 20; cycle++) {
                r.cycles(1);
                if (cycle == 1) second = flow(r);
                if (cycle < 8) flow.append(String.format(Locale.ROOT, " %.2f", flow(r) / line));
                if (r.run().last.feedMoles() > 0) worst = Math.max(worst, r.top(H2S));
            }
            r.cycles(60);
            System.out.printf(Locale.ROOT, "ABSORBER_AGAIN line at %d: turned down to %.3f it stood at %.2f bar; again%s; at most %.1f ppm for %.1f%n", stands, least / line, stood / 1e5, flow, worst, before);
            assertTrue(least < .1 * line, "it was turned down");
            assertTrue(second >= .95 * line, "all it draws in the second cycle: " + second / line);
            assertTrue(worst < 60, "treated on the way: " + worst);
            assertEquals(line, flow(r), .02 * line);
            closes(r, "ABSORBER_AGAIN");
        }
    }

    private static void displace(Rig r, double volume) {
        var at = r.world.ledger.latest().get(r.valves[2]);
        r.world.registry.submit(List.of(new WorldTopologyLedger.Edit(r.valves[2], new WorldTopologyLedger.Registration(at.device().withControl(((FlowControl.Compressor) at.device().control()).withDisplacement(volume)), at.spec(),
                at.revision() + 1))), r.world.ledger.nextIdentity(), null);
    }

    /** kg/s in the treated gas's line at the end of its last slice. */
    private static double flow(Rig r) {
        long owner = r.world.registry.owner(r.ports[0]);
        var result = r.world.coordinator.lastResult(owner).orElseThrow();
        var graph = result.graph();
        for (int e = 0; e < graph.pipes().size(); e++) {
            var pipe = graph.pipes().get(e);
            for (int end = 0; end < 2; end++) if (graph.reservoirs().get(end == 0 ? pipe.first() : pipe.second()).id() == r.ports[0] && (end == 0 ? pipe.firstPort() : pipe.secondPort()) == PassiveNetwork.PhasePort.VAPOR)
                return Math.abs(result.averageMassFlows()[e]);
        }
        throw new AssertionError("no treated gas line");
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
            assertEquals(0, r.tally.at(r.ports[0])[q], 0, "nothing dissolved leaves with the gas");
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
     * A lean solvent with dissolved nitrogen, 5e-5 by moles, against a gas that holds none (U-300's and U-500's in the joined world of 2026-12-30): the gas strips the nitrogen and
     * nothing else. The solvent's account stands at its aim and its line at the set flow; the rich line, whose slices are planned on all the bottoms hold, gets no more than that.
     */
    @Test
    void aGasStripsTheNitrogenAndLeavesTheSolvent() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        int n2 = AbsorberTestCase.AXIS.indexOf("Nitrogen");
        source(r, 1, spec -> {
            double[] n = r.plant.solvent().clone();
            n[n2] = 5e-5 * Arrays.stream(n).sum();
            return new FluidDeviceSpec(1, r.plant.solventKelvin(), spec.pressure(), n);
        });
        r.hold(1, 1.5); // the column's own valve meters the solvent
        run(r, 200, 40, "ABSORBER_STRIPS");
        double set = mass(r.plant.solvent()), aim = set * r.ops.inletAimSeconds();
        double least = Double.POSITIVE_INFINITY, most = 0, took = 0;
        double[] zero = new double[AbsorberTestCase.AXIS.size()], rich = r.tally.movedMoles.getOrDefault(r.ports[3], zero).clone(), lean = r.tally.movedMoles.getOrDefault(r.ports[1], zero).clone();
        for (int c = 0; c < 100; c++) {
            r.cycles(1);
            double kg = mass(r.column().station(Port.SOLVENT, 0).account().moles());
            least = Math.min(least, kg);
            most = Math.max(most, kg);
            took += mass(r.run().last.solvent().moles());
        }
        double[] out = r.tally.movedMoles.get(r.ports[3]), in = r.tally.movedMoles.get(r.ports[1]);
        double seconds = 100 * r.seconds(), leanFlow = -(mass(in) - mass(lean)) / seconds, richFlow = (mass(out) - mass(rich)) / seconds;
        double brought = -(in[n2] - lean[n2]) / seconds, stays = (out[n2] - rich[n2]) / seconds;
        System.out.printf(Locale.ROOT, "ABSORBER_STRIPS solvent %.4f kg/s of %.4f set, its account %.2f to %.2f kg of %.2f, rich %.4f kg/s; nitrogen %.3e mol/s in, %.3e out with the rich solvent; on the trays %.3e mol%n", leanFlow, set, least, most, aim, richFlow,
                brought, stays, held(r, Port.FEED));
        assertEquals(set, leanFlow, .005 * set, "the solvent's line at its set");
        assertEquals(set, took / seconds, .005 * set, "the cycles take the set");
        assertTrue(least > .99 * aim && most < 1.01 * (aim + set * r.seconds()), "its account at its aim, a cycle's solvent on top as the line has booked");
        assertEquals(leanFlow + 1.52 * AbsorberTestCase.WORLD.molecularWeight(AbsorberTestCase.AXIS.indexOf(H2S)), richFlow, .01 * set, "rich is lean and the gas taken up");
        assertTrue(brought > 0 && stays < .2 * brought, "the gas has most of the nitrogen");
        closes(r, "ABSORBER_STRIPS");
    }

    /** A gas that left with more of a compound than any liquid held is owed that, and what comes of it next pays it: nothing is made. */
    @Test
    void whatTheGasTookBeyondEveryLiquidIsOwed() {
        var r = rig(AbsorberTestCase.treater(), Built.FULL);
        r.cycles(20);
        int propane = AbsorberTestCase.AXIS.indexOf("Propane");
        double held = held(r, Port.FEED), before = r.ops.clamped();
        // Under the solver's zero (T-302's gas space lines of 1e-45 mol): owed, and no overdraw.
        caught(r, propane, 1e-45);
        assertEquals(1e-45, r.column().station(Port.FEED, 0).owed().account().moles()[propane], 0);
        assertEquals(before, r.ops.clamped(), 0, "it is not reported");
        caught(r, propane, 1e-3);
        assertEquals(1e-3, r.column().station(Port.FEED, 0).owed().account().moles()[propane], 1e-18);
        assertEquals(1e-3, r.ops.clamped() - before, 1e-15, "and it is reported");
        assertEquals(held, held(r, Port.FEED), 1e-9 * Math.max(1, held));
        caught(r, propane, -4e-4);
        assertEquals(6e-4, r.column().station(Port.FEED, 0).owed().account().moles()[propane], 1e-17, "paid in part");
        caught(r, propane, -1e-3);
        assertNull(r.column().station(Port.FEED, 0).owed(), "and in full");
        assertEquals(4e-4, r.column().station(Port.FEED, 0).account().moles()[propane], 1e-17, "the rest is held");
    }

    /** Books `mol` of compound `c` as gone with the gas (below 0: left in the solvent), and nothing else. */
    private static void caught(Rig r, int c, double mol) {
        var moles = new double[AbsorberTestCase.AXIS.size()];
        moles[c] = mol;
        long tick = r.world.ledger.onlineTick();
        r.ops.caught(r.column(), r.run(), moles, 0, com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY, null, null, tick - 20, tick);
    }

    /** The gas brings a trace of a compound its line never carried: it goes by with the gas, and the solvent's vapour with it, and nothing stands. */
    @Test
    void aNewCompoundGoesByWithTheGas() {
        for (int stands : new int[] {20, 60}) {
            var r = rig(AbsorberTestCase.treater(), Built.FULL, stands);
            r.cycles(40);
            assertFalse(r.run().table.untreated());
            int propane = AbsorberTestCase.AXIS.indexOf("Propane");
            double[] gas = r.plant.gas().clone();
            assertEquals(0, gas[propane], 0);
            gas[propane] = 1e-4 * Arrays.stream(gas).sum();
            source(r, 0, spec -> new FluidDeviceSpec(1, spec.temperature(), spec.pressure(), gas));
            r.cycles(60);
            System.out.printf(Locale.ROOT, "ABSORBER_GROWS line at %d: %.0f ppm of propane in the treated gas, its line carries the amine: %s%n", stands, r.top("Propane"), carries(r, r.ports[0], AbsorberTestCase.MDEA));
            assertTrue(carries(r, r.ports[0], "Propane"), "its line carries the propane");
            assertEquals(100, r.top("Propane"), 10);
            assertEquals(265, r.run().last.feedMoles() / r.seconds(), 3);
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
