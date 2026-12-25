package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.science.column.v3.V3AmineTestInputs;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnOutcome;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.plant.column.SolventService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * An amine regenerator running in a plant (package C6 of batch 2026-12-25-amine-absorption), with the column's own solves: the
 * plan's check M5 at full size, 30 kg/s of 30 wt% monoethanolamine at a loading of 0.45, 16 trays at 2 bar. Built at once with
 * everything on; nothing here starts it.
 */
class AmineColumnRunTest {
    private static final String AMINE = "Monoethanolamine";
    private static final double BORE = .2;

    /** The column's own solves, answered at once, and what was asked. */
    private static final class Solves implements ColumnOperation.Solves {
        final V3ColumnInput design;
        final List<String> log = new ArrayList<>();
        EventPathWorld world;
        long feed;
        int asked;

        Solves(V3ColumnInput design) {
            this.design = design;
        }

        public V3ColumnInput design(ColumnUnit unit) {
            return design;
        }

        public boolean submit(long unit, ColumnSolve.Job job, java.util.function.Consumer<ColumnSolve.Outcome> done) {
            asked++;
            var outcome = ColumnSolve.run(job, world.coordinator.model(world.registry.owner(feed)), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
            String said = outcome instanceof ColumnSolve.Solved s ? String.format(Locale.ROOT, "solved, feed %.1f °C, bottoms %.1f °C, condenser %.0f kW", s.table().reference().feedTemperature() - 273.15,
                    s.table().bottomsTemperature() - 273.15, s.table().condenserPerFeed() * s.table().reference().setpoints().feedRate() / 1e3) : ((ColumnSolve.Failed) outcome).reason();
            log.add(String.format(Locale.ROOT, "tick %d %s: %s", world.ledger.onlineTick(), job.trigger(), said.substring(0, Math.min(260, said.length()))));
            done.accept(outcome);
            return true;
        }
    }

    private record Rig(EventPathWorld world, ColumnOperation ops, ColumnTagsTest.Tally tally, Solves solves, SolventService service, long unit, long feed, long gas, long bottoms) {
        List<String> axis() {
            return world.model.components();
        }

        ColumnUnit column() {
            return world.ledger.column(unit);
        }

        double loading(double[] moles) {
            double[] n = service.apparent(moles);
            return n[axis().indexOf("CarbonDioxide")] / n[axis().indexOf(AMINE)];
        }
    }

    private static PhysicalFluidTopology.Device port(long id, int x, int z, Kind kind, Direction toward, PipeResistance.Geometry g) {
        var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, z, PhysicalFluidTopology.PORT_LANE);
        return PhysicalFluidTopology.Device.builder(id, at, kind, toward, g, new FlowControl.Passive()).ports(List.of(new PhysicalFluidTopology.Port(at, toward, PassiveNetwork.PhasePort.BULK))).build();
    }

    private static PhysicalFluidTopology.Device side(long id, int z, HeatUnit heat) {
        var in = new PhysicalFluidTopology.Position(EventPathWorld.DIM, z == 0 ? 2 : 14, 64, z);
        var out = new PhysicalFluidTopology.Position(EventPathWorld.DIM, z == 0 ? 4 : 16, 64, z);
        var ports = List.of(new PhysicalFluidTopology.Port(in, Direction.WEST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                new PhysicalFluidTopology.Port(out, Direction.EAST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.OUTLET));
        return PhysicalFluidTopology.Device.builder(id, in, Kind.HEAT_SIDE, Direction.NORTH, new PipeResistance.Geometry(3, BORE, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive()).ports(ports).heat(heat).build();
    }

    /**
     * The rich solvent's source at {@code feedKelvin} and 6 bar, a feed valve, the column, an off gas line and a lean line to
     * voids; with {@code exchanger} m² of surface (0: none), the lean solvent warms the feed on its way out.
     */
    private static Rig rig(double feedKelvin, double designKelvin, double watts, double condenserKelvin, double exchanger) {
        return rig(feedKelvin, designKelvin, watts, condenserKelvin, exchanger, 0);
    }

    /** The same with {@code salts} mol of chloride per mol of amine in the feed's water. */
    private static Rig rig(double feedKelvin, double designKelvin, double watts, double condenserKelvin, double exchanger, double salts) {
        return rig(feedKelvin, designKelvin, watts, condenserKelvin, exchanger, salts, V3ColumnInput.PRESCRIBED_DROP_DIAMETER);
    }

    /** The same column of {@code diameter} m, whose sump holds the bottoms (0: a prescribed pressure drop, no sump). */
    private static Rig rig(double feedKelvin, double designKelvin, double watts, double condenserKelvin, double exchanger, double salts, double diameter) {
        var world = new EventPathWorld();
        var model = world.model;
        int m = model.componentCount();
        List<String> axis = model.components();
        var d = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, .45, 0, designKelvin, 16, 3, 2e5, watts);
        var design = new V3ColumnInput(d.schemaVersion(), d.packageId(), d.assayId(), d.componentBasis(), d.feedComponentMolarFlowsMolPerSecond(), d.feedTemperatureKelvin(), d.stageCount(),
                d.feedStageNumber(), d.topPressurePascal(), d.stagePressureDropPascal(), List.of(new V3ColumnSpecification.CondenserOutletTemperature(condenserKelvin),
                new V3ColumnSpecification.TotalReflux(), new V3ColumnSpecification.ReboilerDuty(watts)), List.of()).withChemistry(d.chemistry()).withColumnDiameter(diameter);
        var service = new SolventService(AMINE, axis);
        double[] rich = new double[m], flows = d.feedComponentMolarFlowsMolPerSecond();
        for (int c = 0; c < flows.length; c++) rich[axis.indexOf(d.componentBasis().componentId(c))] = flows[c];
        rich = service.network(rich, feedKelvin, 0);
        double rate = Arrays.stream(rich).sum();
        var line = new FluidDeviceSpec(1, 330, 150000, rich);
        var source = new FluidDeviceSpec(1, feedKelvin, 6e5, rich);
        double chloride = salts * service.apparent(rich)[axis.indexOf(AMINE)] * .035453 / (rich[m - 1] * model.molecularWeight(m - 1));
        if (salts > 0) source = source.withContents(java.util.Map.of("acid_chloride", java.util.Map.of("Water", chloride)));
        world.place(0, 64, 0, Kind.GENERATOR, Direction.EAST, source, BORE);
        world.place(1, 64, 0, Kind.PIPE, Direction.EAST, line, BORE);
        if (!(exchanger > 0)) for (int x = 2; x < 5; x++) world.place(x, 64, 0, Kind.PIPE, Direction.EAST, line, BORE);
        world.place(5, 64, 0, Kind.PIPE, Direction.EAST, line, BORE);
        long feedValve = world.place(6, 64, 0, Kind.VALVE, Direction.EAST, line, BORE);
        long gasValve = world.place(11, 64, 8, Kind.VALVE, Direction.EAST, line, BORE);
        world.place(12, 64, 8, Kind.PIPE, Direction.EAST, line, BORE);
        world.place(13, 64, 8, Kind.VOID, Direction.EAST, new FluidDeviceSpec(1, 330, 150000, rich), BORE);
        long bottomsValve = world.place(12, 64, 12, Kind.VALVE, Direction.EAST, line, BORE);
        world.place(13, 64, 12, Kind.PIPE, Direction.EAST, line, BORE);
        if (!(exchanger > 0)) for (int x = 14; x < 17; x++) world.place(x, 64, 12, Kind.PIPE, Direction.EAST, line, BORE);
        world.place(17, 64, 12, Kind.PIPE, Direction.EAST, line, BORE);
        world.place(18, 64, 12, Kind.VOID, Direction.EAST, new FluidDeviceSpec(1, 330, 120000, rich), BORE);
        var ops = new ColumnOperation(world.ledger, world.registry, world.coordinator, model);
        var tally = new ColumnTagsTest.Tally(ops, model.tagModel().tagCount());
        tally.coordinator = world.coordinator;
        tally.worldList = axis;
        world.coordinator.ports(tally);
        world.runTo(40);
        long unit = world.ledger.reserve(1), feed = world.ledger.nextIdentity(), gas = feed + 1, bottoms = feed + 2, tube = feed + 3, shell = feed + 4;
        var g = world.registry.registrations().get(feedValve).device().geometry();
        var setpoints = new Setpoints(rate, rate, condenserKelvin, 1, watts / rate, new double[0], new double[0], new double[0]);
        var stations = List.of(new ColumnUnit.Station(Port.FEED, 0, feed, feedValve, Account.empty(m)), new ColumnUnit.Station(Port.OFF_GAS, 0, gas, gasValve, Account.empty(m)),
                new ColumnUnit.Station(Port.BOTTOMS, 0, bottoms, bottomsValve, Account.empty(m)));
        var edits = new ArrayList<>(List.of(
                new WorldTopologyLedger.Edit(feed, new WorldTopologyLedger.Registration(port(feed, 7, 0, Kind.VOID, Direction.WEST, g), new FluidDeviceSpec(1, 330, 201400, rich), 0)),
                new WorldTopologyLedger.Edit(gas, new WorldTopologyLedger.Registration(port(gas, 10, 8, Kind.GENERATOR, Direction.EAST, g), new FluidDeviceSpec(1, 330, 200000, rich), 0)),
                new WorldTopologyLedger.Edit(bottoms, new WorldTopologyLedger.Registration(port(bottoms, 11, 12, Kind.GENERATOR, Direction.EAST, g), new FluidDeviceSpec(1, 330, 211200, rich), 0))));
        long last = bottoms;
        if (exchanger > 0) {
            edits.add(new WorldTopologyLedger.Edit(tube, new WorldTopologyLedger.Registration(side(tube, 0, new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, exchanger, shell)), line, 0)));
            edits.add(new WorldTopologyLedger.Edit(shell, new WorldTopologyLedger.Registration(side(shell, 12, new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.SHELL, exchanger, tube)), line, 0)));
            last = shell;
        }
        world.ledger.column(new ColumnUnit(unit, new PhysicalFluidTopology.Position(EventPathWorld.DIM, 8, 70, 0), true, setpoints, stations, ColumnUnit.Totals.empty(m)));
        world.registry.submit(edits, last + 1, null);
        var solves = new Solves(design);
        solves.world = world;
        solves.feed = feed;
        ops.solves(solves);
        ops.refresh();
        world.columns = ops;
        // The islands grow their lists and the ports move as in a world (FluidWorldAuthority.tick).
        world.beforeSolves = () -> {
            ops.grow(e -> world.registry.submit(e, world.ledger.nextIdentity(), null));
            ops.move(e -> world.registry.submit(e, world.ledger.nextIdentity(), null));
        };
        return new Rig(world, ops, tally, solves, service, unit, feed, gas, bottoms);
    }

    /** Runs {@code r} to {@code tick}, a line per {@code every} cycles. */
    private static void run(Rig r, long tick, int every, String label) {
        var world = r.world;
        int said = r.solves.log.size();
        for (int cycle = 0; world.ledger.onlineTick() < tick; cycle++) {
            world.runTo(Math.min(tick, world.ledger.onlineTick() + ColumnOperation.CYCLE_TICKS));
            for (; said < r.solves.log.size(); said++) System.out.println(label + "   " + r.solves.log.get(said));
            if (cycle % every != 0) continue;
            var run = r.ops.run(r.unit);
            var last = run.last;
            if (last == null || last.tripped() || !(last.feedMoles() > 0)) {
                System.out.printf(Locale.ROOT, "%s tick %d: %s%n", label, world.ledger.onlineTick(), r.ops.status(r.unit));
                continue;
            }
            int k = run.lastTable.product(Port.BOTTOMS, 0);
            var bottoms = last.products().get(k);
            var feed = world.model.flashTP(300, 6e5, last.feed().moles(), () -> {});
            System.out.printf(Locale.ROOT, "%s tick %d: feed %.1f kg/s at %.1f °C, %s, reboiler %.3f MW, condenser %.3f MW, bottoms %.1f °C, loading %.4f%n", label, world.ledger.onlineTick(),
                    feed.mass() / r.world.model.time().seconds(ColumnOperation.CYCLE_TICKS), kelvin(r, last.feed()) - 273.15, last.passing() ? "passing" : "stripping", last.reboiler() / seconds(r) / 1e6,
                    last.condenser() / seconds(r) / 1e6, kelvin(r, bottoms) - 273.15, r.loading(bottoms.moles()));
        }
    }

    private static double seconds(Rig r) {
        return r.world.model.time().seconds(ColumnOperation.CYCLE_TICKS);
    }

    /** The temperature of {@code a} as a liquid at 6 bar. */
    private static double kelvin(Rig r, Account a) {
        var model = r.world.model;
        double[] none = new double[a.moles().length];
        double low = 280, high = 420;
        for (int i = 0; i < 40; i++) {
            double t = (low + high) / 2;
            if (model.state(t, 6e5, none, none, a.moles()).enthalpy() < a.energy()) low = t;
            else high = t;
        }
        return (low + high) / 2;
    }

    /** What arrived is held or taken, what was made is held or given, and what was made is what was taken with its bound gas taken apart and bound again; the energy with the two duties. */
    private static void closes(Rig r) {
        var u = r.column();
        var totals = u.totals();
        var none = new double[r.axis().size()];
        double[] arrived = r.tally.movedMoles.getOrDefault(r.feed, none), taken = totals.taken().moles(), made = totals.produced().moles();
        double[] held = u.station(Port.FEED, 0).account().moles();
        double scale = totals.taken().total(), worst = 0;
        for (int c = 0; c < arrived.length; c++) worst = Math.max(worst, Math.abs(-arrived[c] - held[c] - taken[c]));
        double[] out = new double[none.length];
        double given = 0;
        for (var p : new Port[] {Port.OFF_GAS, Port.BOTTOMS}) {
            var s = u.station(p, 0);
            double[] a = s.account().moles(), b = r.tally.movedMoles.getOrDefault(s.device(), none);
            for (int c = 0; c < out.length; c++) out[c] += a[c] + b[c];
            given += s.account().energy() + r.tally.movedEnergy.getOrDefault(s.device(), 0.);
        }
        double products = 0, parts = 0, booked = 0;
        double[] before = r.service.apparent(taken), after = r.service.apparent(made);
        var books = r.world.ledger.snapshot();
        for (int c = 0; c < out.length; c++) {
            products = Math.max(products, Math.abs(out[c] - made[c]));
            // What heat has taken of the amine stands in its tag, kg for kg (L1).
            double lost = c == r.axis().indexOf(AMINE) ? degraded(r) / r.world.model.molecularWeight(c) : 0;
            parts = Math.max(parts, Math.abs(after[c] + lost - before[c]));
            if (c == r.axis().indexOf(AMINE + "CarbonDioxide")) booked = Math.abs(books.constructed().moles()[c] - books.destroyed().moles()[c] - (made[c] - taken[c]));
        }
        double energy = totals.taken().energy() + totals.reboiler() + totals.condenser() - given + books.constructed().totalEnergy() - books.destroyed().totalEnergy();
        System.out.printf(Locale.ROOT, "AMINE_BOOKS taken %.4e mol; off by: feed %.2e, products %.2e, parts %.2e, ledger %.2e of it; energy %.2e of the reboiler's %.3e J%n",
                scale, worst / scale, products / scale, parts / scale, booked / scale, energy / totals.reboiler(), totals.reboiler());
        assertTrue(worst < 1e-9 * scale && products < 1e-9 * scale && parts < 1e-9 * scale, "the moles close");
        assertTrue(booked < 1e-9 * scale, "the ledger books the bound gas released");
        assertEquals(0, energy, 1e-9 * Math.abs(totals.produced().energy()), "the energy closes");
        assertTrue(r.world.held.isEmpty(), "no island held: " + r.world.held);
        assertEquals(0, r.ops.clamped(), "no account's clamp made moles");
    }

    /** The degraded amine the ledger booked, kg. */
    private static double degraded(Rig r) {
        return -r.world.ledger.snapshot().destroyed().tagMasses().getOrDefault("degraded_amine", 0.);
    }

    /**
     * L1: the hot hold-up of a regenerator loses amine at the law's rate on the corrosion year's clock (500 process hours), and
     * the lean solvent carries it as the tag, kg for kg.
     */
    @Test
    void theHotBottomLosesAmineAtTheLawsRate() {
        var r = rig(373.15, 373.15, 7.5e6, 323.15, 0, 0, 2.4);
        run(r, 6_000, 10, "AMINE_LOSS");
        var run = r.ops.run(r.unit);
        var t = run.lastTable;
        int k = t.product(Port.BOTTOMS, 0), amine = r.axis().indexOf(AMINE);
        double kg = degraded(r);
        long from = r.world.ledger.onlineTick();
        r.world.runTo(from + 40 * ColumnOperation.CYCLE_TICKS);
        double hours = 40 * seconds(r) / 3600, weight = r.world.model.molecularWeight(amine);
        double[] bottoms = run.last.products().get(k).moles();
        double moles = r.service.apparent(bottoms)[amine] / Arrays.stream(bottoms).sum(), molar = moles / t.sump().molarVolume() / 1000;
        double kelvin = t.products().get(k).temperature(), rate = 2 * 1.05e16 * Math.exp(-17312 / kelvin) / 24 * molar * r.loading(bottoms);
        double held = 1000 * molar * weight * t.sump().volume(), lost = degraded(r) - kg;
        System.out.printf(Locale.ROOT, "AMINE_LOSS %.1f °C, loading %.3f, %.2f mol/L, %.0f kg of amine in the sump: %.4f kg in %.2f process hours, law %.4f kg; a corrosion year loses %.0f %% of the hold-up%n",
                kelvin - 273.15, r.loading(bottoms), molar, held, lost, hours, held * rate * hours * 8760 / 500, 100 * rate * 8760);
        assertTrue(lost > 0);
        assertEquals(held * rate * hours * 8760 / 500, lost, .01 * lost);
        // The lost amine's enthalpy stands in the ledger's constructed total, in the record of its moles and its tag; closes() below
        // holds the products' energy, the duties and that total together.
        double joule = r.world.ledger.snapshot().constructed().totalEnergy(), given = r.column().totals().produced().energy();
        System.out.printf(Locale.ROOT, "AMINE_LOSS the ledger holds %.3e J of %.3f kg lost, %.1e of the products' energy%n", joule, degraded(r), joule / given);
        assertTrue(Math.abs(joule) > 1e-6 * Math.abs(given), "far above the closure's tolerance");
        assertEquals("monoethanolamine_degradation", r.ops.view(r.unit, r.world.ledger.onlineTick()).bottom().conversions().getFirst().id());
        var tags = r.world.model.tagModel();
        int q = java.util.stream.IntStream.range(0, tags.tagCount()).filter(i -> tags.tags().get(i).id().equals("degraded_amine")).findFirst().orElseThrow();
        assertEquals(degraded(r), AccountTags.onAxis(r.column().station(Port.BOTTOMS, 0).tags(), tags).total(q) + r.tally.at(r.bottoms)[q], 1e-9 * degraded(r), "it leaves with the lean solvent");
        closes(r);
    }

    /** The hot hold-up of a reboiler's kettle (L1): its pool to the top of its bundle, less the tubes. */
    @Test
    void aReboilersKettleHoldsHotSolventToo() {
        var r = rig(373.15, 373.15, 7.5e6, 323.15, 0);
        long tube = r.world.ledger.nextIdentity(), shell = tube + 1;
        var geometry = HeatSides.kettleShell(1, 6);
        double area = com.wormzjl.icheme.science.equipment.design.UnitRatings.tubeSurface(1, 6);
        var nitrogen = FluidDeviceSpec.nitrogen(r.world.catalog);
        var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 40, 64, 40);
        var pool = PhysicalFluidTopology.Device.builder(shell, at, Kind.RESERVOIR, Direction.NORTH, new PipeResistance.Geometry(1, BORE, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(at, Direction.WEST, PassiveNetwork.PhasePort.BULK))).heat(new HeatUnit(HeatSides.Unit.KETTLE, HeatSides.Side.SHELL, area, tube)).build();
        r.world.registry.submit(List.of(new WorldTopologyLedger.Edit(tube, new WorldTopologyLedger.Registration(side(tube, 30, new HeatUnit(HeatSides.Unit.KETTLE, HeatSides.Side.TUBE, area, shell)), nitrogen, 0)),
                new WorldTopologyLedger.Edit(shell, new WorldTopologyLedger.Registration(pool, new FluidDeviceSpec(geometry.capacity(), 298.15, 101325, nitrogen.composition(), nitrogen.solids(), geometry.height(), false, geometry, null), 0))),
                shell + 1, null);
        r.world.runTo(r.world.ledger.onlineTick() + 20);
        var u = r.column();
        assertEquals(0, r.ops.kettlePools(u), 0, "a column that states its duty has none");
        assertEquals(HeatSides.kettlePool(geometry), r.ops.kettlePools(new ColumnUnit(u.id(), u.master(), u.running(), u.setpoints(), u.stations(), u.totals(), u.condensers(), u.state(), u.leaving(),
                u.airSurface(), new ColumnUnit.Utilities(List.of(tube), List.of()), u.members(), u.trayFouling(), u.wallLoss(), u.material())), 0);
    }

    /** A feed at its design temperature: up by itself, the test-scope column's lean loading, and at rest. */
    @Test
    void aRegeneratorComesUpByItselfAndRestsAtASteadyFeed() {
        var r = rig(373.15, 373.15, 7.5e6, 323.15, 0);
        run(r, 12_000, 10, "AMINE_STEADY");
        var run = r.ops.run(r.unit);
        assertFalse(run.last.passing(), () -> "it strips: " + r.ops.status(r.unit));
        double lean = r.loading(run.last.products().get(run.lastTable.product(Port.BOTTOMS, 0)).moles());
        // The column alone at the feed's own heat: the line's 100 °C is that of a solvent whose gas has not yet left it.
        var reference = run.lastTable.reference();
        assertEquals(372, reference.feedTemperature(), .5);
        var alone = assertInstanceOf(V3ColumnOutcome.Success.class, V3ColumnCalculator.calculate(V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, .45, 0,
                reference.feedTemperature(), 16, 3, 2e5, 7.5e6), com.wormzjl.icheme.science.column.v3.V3SolveControl.UNBOUNDED, 0, 0, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
        var sump = alone.result().streams().stream().filter(q -> q.streamId().equals("bottoms_liquid")).findFirst().orElseThrow().moleFractions();
        assertEquals(sump.get(2).moleFraction() / sump.get(1).moleFraction(), lean, .002, "the lean loading of the column alone");
        closes(r);
        int asked = r.solves.asked;
        var ports = List.of(r.feed, r.gas, r.bottoms);
        int[] rested = new int[ports.size()];
        for (int c = 0; c < 200; c++) {
            r.world.runTo(r.world.ledger.onlineTick() + ColumnOperation.CYCLE_TICKS);
            for (int k = 0; k < rested.length; k++) if (r.world.coordinator.certified(r.world.registry.owner(ports.get(k)))) rested[k]++;
        }
        System.out.println("AMINE_REST the feed's, the gas's and the lean line's islands rested over " + Arrays.toString(rested) + " of 200 cycles; solves " + asked + " then " + r.solves.asked);
        assertTrue(rested[0] >= 160 && rested[1] >= 160, "the feed's and the gas's lines rest: " + Arrays.toString(rested));
        // The lean line wakes on its dissolved carbon dioxide, 2e-5 of its moles, whose account drifts by a thousandth of itself in some
        // 25 cycles (PassiveStepSolver.stands), and takes 13 to rest again.
        assertTrue(rested[2] >= 90, "the lean line rests about half of the time: " + Arrays.toString(rested));
        assertEquals(asked, r.solves.asked, "no solve at a steady feed");
        closes(r);
    }

    /** The plan's cold loop: a reboiler that cannot boil the cold solvent warms it through the plant's own exchanger until it boils. */
    @Test
    void aColdLoopBoilsByItself() {
        var r = rig(313.15, 313.15, 6e6, 323.15, 600);
        run(r, 1_800, 4, "AMINE_COLD");
        assertFalse(r.ops.run(r.unit).lastTable.unboiled(), () -> "it boils: " + r.solves.log);
        while (r.world.ledger.onlineTick() < 13_000) {
            r.world.runTo(r.world.ledger.onlineTick() + ColumnOperation.CYCLE_TICKS);
            assertFalse(r.ops.run(r.unit).last.passing(), () -> "no pass once it strips, tick " + r.world.ledger.onlineTick() + ": " + r.ops.status(r.unit));
        }
        closes(r);
        assertFalse(r.ops.run(r.unit).last.passing(), () -> "it boils: " + r.ops.status(r.unit));
        var last = r.ops.run(r.unit);
        assertEquals(.207, r.loading(last.last.products().get(last.lastTable.product(Port.BOTTOMS, 0)).moles()), .003, "the lean loading of 6 MW on a feed its own bottoms warmed to 110 °C");
    }

    /** A condenser set hotter than the overhead takes no duty: the column runs without a trip. */
    @Test
    void aHotCondenserIdlesWithoutATrip() {
        var r = rig(373.15, 373.15, 7.5e6, 393.15, 0);
        run(r, 6_000, 10, "AMINE_IDLE");
        assertFalse(r.ops.run(r.unit).last.passing());
        assertEquals(0, r.ops.run(r.unit).last.condenser(), 0);
        assertTrue(r.ops.run(r.unit).lastTable.solvent().idle());
        closes(r);
    }

    /** A refused state is asked again once the reboiler brings the solvent to its boiling point, though the feed stands inside the refusal's bands. */
    @Test
    void aSolventThatReachesItsBoilingPointIsSolvedAgain() {
        // At 40 °C the feed takes 6.34 MW, at 40.8 °C 6.25.
        var r = rig(313.95, 313.15, 6.3e6, 323.15, 0);
        run(r, 700, 5, "AMINE_LIMIT");
        var before = r.ops.run(r.unit);
        assertTrue(before.last.passing());
        double passed = kelvin(r, before.last.products().getFirst());
        run(r, 3_000, 5, "AMINE_LIMIT");
        assertTrue(r.solves.log.getFirst().contains("cannot boil"), r.solves.log::getFirst);
        assertFalse(r.ops.run(r.unit).lastTable.unboiled(), () -> "it boils: " + r.solves.log);
        // The pass and the solved column meet at the limit: the bottoms leave at the boiling point, and nearly no gas.
        var after = r.ops.run(r.unit);
        assertFalse(after.last.passing());
        var bottoms = after.last.products().get(after.lastTable.product(Port.BOTTOMS, 0));
        assertEquals(passed, kelvin(r, bottoms), .5);
        assertEquals(.45, r.loading(bottoms.moles()), .005);
        closes(r);
    }

    /** A strong acid's chloride is the amine's salt: it stands in the lean solvent and never leaves as hydrogen chloride (plan D9). */
    @Test
    void theChlorideLeavesWithTheLeanSolvent() {
        var r = rig(373.15, 373.15, 7.5e6, 323.15, 0, .02);
        run(r, 6_000, 10, "AMINE_SALTS");
        var tags = r.world.model.tagModel();
        int chloride = java.util.stream.IntStream.range(0, tags.tagCount()).filter(t -> tags.tags().get(t).id().equals("acid_chloride")).findFirst().orElseThrow();
        var u = r.column();
        double fed = -r.tally.at(r.feed)[chloride] - AccountTags.onAxis(u.station(Port.FEED, 0).tags(), tags).total(chloride);
        double lean = AccountTags.onAxis(u.station(Port.BOTTOMS, 0).tags(), tags).total(chloride) + r.tally.at(r.bottoms)[chloride];
        double gas = AccountTags.onAxis(u.station(Port.OFF_GAS, 0).tags(), tags).total(chloride) + r.tally.at(r.gas)[chloride];
        System.out.printf(Locale.ROOT, "AMINE_SALTS chloride taken %.6f kg, in the lean solvent %.6f kg, in the gas %.3e kg%n", fed, lean, gas);
        assertTrue(fed > 0);
        assertEquals(fed, lean, 1e-9 * fed);
        assertEquals(0, gas, 0);
        assertEquals(.02, r.ops.run(r.unit).lastTable.solvent().anion(), 1e-4, "the column was solved with it");
        assertEquals(0, u.totals().produced().moles()[r.axis().indexOf("HydrogenChloride")], 0);
        closes(r);
    }
}
