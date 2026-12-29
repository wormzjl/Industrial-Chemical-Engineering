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
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.plant.column.WaterTrays;
import com.wormzjl.icheme.science.plant.column.SplitTable;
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
        /** Why each solve fails in place of the column's own answer; null: the column's own. */
        String fails;

        Solves(V3ColumnInput design) {
            this.design = design;
        }

        public V3ColumnInput design(ColumnUnit unit) {
            return design;
        }

        public boolean submit(long unit, ColumnSolve.Job job, java.util.function.Consumer<ColumnSolve.Outcome> done) {
            asked++;
            var outcome = fails != null ? new ColumnSolve.Failed(fails) : ColumnSolve.run(job, world.coordinator.model(world.registry.owner(feed)), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
            String said = outcome instanceof ColumnSolve.Solved s ? String.format(Locale.ROOT, "solved, feed %.1f °C, bottoms %.1f °C, condenser %.0f kW", s.table().reference().feedTemperature() - 273.15,
                    s.table().bottomsTemperature() - 273.15, s.table().condenserPerFeed() * s.table().reference().setpoints().feedRate() / 1e3) : ((ColumnSolve.Failed) outcome).reason();
            log.add(String.format(Locale.ROOT, "tick %d %s: %s", world.ledger.onlineTick(), job.trigger(), said.substring(0, Math.min(260, said.length()))));
            done.accept(outcome);
            return true;
        }
    }

    private record Rig(EventPathWorld world, ColumnOperation ops, ColumnTagsTest.Tally tally, Solves solves, WaterTrays service, long unit, long feed, long gas, long bottoms, String amine) {
        List<String> axis() {
            return world.model.components();
        }

        ColumnUnit column() {
            return world.ledger.column(unit);
        }

        /** Mol of the two gases per mol of amine, bound or not. */
        double loading(double[] moles) {
            double[] n = service.apparent(moles);
            return (n[axis().indexOf("CarbonDioxide")] + n[axis().indexOf("HydrogenSulfide")]) / n[axis().indexOf(amine)];
        }
    }

    private static PhysicalFluidTopology.Device port(long id, int x, int z, Kind kind, Direction toward, PipeResistance.Geometry g) {
        var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, z, PhysicalFluidTopology.PORT_LANE);
        return PhysicalFluidTopology.Device.builder(id, at, kind, toward, g, new FlowControl.Passive()).ports(List.of(new PhysicalFluidTopology.Port(at, toward, PassiveNetwork.PhasePort.BULK))).build();
    }

    private static PhysicalFluidTopology.Device side(long id, int z, HeatUnit heat) {
        return side(id, z, new PipeResistance.Geometry(3, BORE, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), heat);
    }

    private static PhysicalFluidTopology.Device side(long id, int z, PipeResistance.Geometry passage, HeatUnit heat) {
        var in = new PhysicalFluidTopology.Position(EventPathWorld.DIM, z == 12 ? 14 : 2, 64, z);
        var out = new PhysicalFluidTopology.Position(EventPathWorld.DIM, z == 12 ? 16 : 4, 64, z);
        var ports = List.of(new PhysicalFluidTopology.Port(in, Direction.WEST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                new PhysicalFluidTopology.Port(out, Direction.EAST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.OUTLET));
        return PhysicalFluidTopology.Device.builder(id, in, Kind.HEAT_SIDE, Direction.NORTH, passage, new FlowControl.Passive()).ports(ports).heat(heat).build();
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
        return rig(new Plant(V3AmineTestInputs.MEA, .45, 0, feedKelvin, designKelvin, watts, condenserKelvin, exchanger, salts, 0, diameter, false));
    }

    /**
     * A plant round 30 kg/s of {@code solvent} at these loadings, with {@code salts} mol of chloride and {@code ammonia} mol of
     * ammonia per mol of amine; {@code kettle}: steam through a kettle's tubes boils the sump.
     */
    private record Plant(V3AmineTestInputs.Solvent solvent, double carbon, double sulfur, double feedKelvin, double designKelvin, double watts, double condenserKelvin, double exchanger, double salts,
                         double ammonia, double diameter, boolean kettle) {
    }

    private static final double KETTLE = 1.6, KETTLE_TUBES = 6;

    private static Rig rig(Plant plant) {
        double feedKelvin = plant.feedKelvin, watts = plant.watts, condenserKelvin = plant.condenserKelvin, exchanger = plant.exchanger, salts = plant.salts;
        String amine = plant.solvent.amine();
        var world = new EventPathWorld();
        var model = world.model;
        int m = model.componentCount();
        List<String> axis = model.components();
        var d = V3AmineTestInputs.regenerator(plant.solvent, 30, plant.carbon, plant.sulfur, plant.designKelvin, 16, 3, 2e5, watts);
        var design = new V3ColumnInput(d.schemaVersion(), d.packageId(), d.assayId(), d.componentBasis(), d.feedComponentMolarFlowsMolPerSecond(), d.feedTemperatureKelvin(), d.stageCount(),
                d.feedStageNumber(), d.topPressurePascal(), d.stagePressureDropPascal(), List.of(new V3ColumnSpecification.CondenserOutletTemperature(condenserKelvin),
                new V3ColumnSpecification.TotalReflux(), new V3ColumnSpecification.ReboilerDuty(watts)), List.of()).withChemistry(d.chemistry()).withColumnDiameter(plant.diameter);
        var service = WaterTrays.on(axis);
        double[] rich = new double[m], flows = d.feedComponentMolarFlowsMolPerSecond();
        for (int c = 0; c < flows.length; c++) rich[axis.indexOf(d.componentBasis().componentId(c))] = flows[c];
        rich[axis.indexOf("Ammonia")] = plant.ammonia * rich[axis.indexOf(amine)];
        rich = service.network(rich, feedKelvin, com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER);
        double rate = Arrays.stream(rich).sum();
        var line = new FluidDeviceSpec(1, 330, 150000, rich);
        var source = new FluidDeviceSpec(1, feedKelvin, 6e5, rich);
        double chloride = salts * service.apparent(rich)[axis.indexOf(amine)] * .035453 / (rich[m - 1] * model.molecularWeight(m - 1));
        if (salts > 0) source = source.withContents(java.util.Map.of("acid_chloride", java.util.Map.of("Water", chloride)));
        world.place(0, 64, 0, Kind.GENERATOR, Direction.EAST, source, BORE);
        world.place(1, 64, 0, Kind.PIPE, Direction.EAST, line, BORE);
        if (!(exchanger > 0)) for (int x = 2; x < 5; x++) world.place(x, 64, 0, Kind.PIPE, Direction.EAST, line, BORE);
        world.place(5, 64, 0, Kind.PIPE, Direction.EAST, line, BORE);
        long feedValve = world.place(6, 64, 0, Kind.VALVE, Direction.EAST, line, BORE);
        // The gas line starts with no liquid in it: a plug of solvent would hold the off gas back for minutes.
        var empty = FluidDeviceSpec.nitrogen(world.catalog);
        long gasValve = world.place(11, 64, 8, Kind.VALVE, Direction.EAST, empty, BORE);
        world.place(12, 64, 8, Kind.PIPE, Direction.EAST, empty, BORE);
        world.place(13, 64, 8, Kind.VOID, Direction.EAST, new FluidDeviceSpec(1, 330, 150000, rich), BORE);
        long bottomsValve = world.place(12, 64, 12, Kind.VALVE, Direction.EAST, line, BORE);
        world.place(13, 64, 12, Kind.PIPE, Direction.EAST, line, BORE);
        if (!(exchanger > 0)) for (int x = 14; x < 17; x++) world.place(x, 64, 12, Kind.PIPE, Direction.EAST, line, BORE);
        world.place(17, 64, 12, Kind.PIPE, Direction.EAST, line, BORE);
        world.place(18, 64, 12, Kind.VOID, Direction.EAST, new FluidDeviceSpec(1, 330, 120000, rich), BORE);
        if (plant.kettle) {
            double[] steam = new double[m];
            steam[m - 1] = 1;
            world.place(0, 64, 20, Kind.GENERATOR, Direction.EAST, new FluidDeviceSpec(1, 470, 1.2e6, steam), BORE);
            world.place(1, 64, 20, Kind.PIPE, Direction.EAST, line, BORE);
            world.place(5, 64, 20, Kind.PIPE, Direction.EAST, line, BORE);
            world.place(6, 64, 20, Kind.VOID, Direction.EAST, new FluidDeviceSpec(1, 330, 1e6, steam), BORE);
        }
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
                new WorldTopologyLedger.Edit(gas, new WorldTopologyLedger.Registration(port(gas, 10, 8, Kind.GENERATOR, Direction.EAST, g), new FluidDeviceSpec(1, 330, 200000, empty.composition()), 0)),
                new WorldTopologyLedger.Edit(bottoms, new WorldTopologyLedger.Registration(port(bottoms, 11, 12, Kind.GENERATOR, Direction.EAST, g), new FluidDeviceSpec(1, 330, 211200, rich), 0))));
        long last = bottoms;
        if (exchanger > 0) {
            edits.add(new WorldTopologyLedger.Edit(tube, new WorldTopologyLedger.Registration(side(tube, 0, new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, exchanger, shell)), line, 0)));
            edits.add(new WorldTopologyLedger.Edit(shell, new WorldTopologyLedger.Registration(side(shell, 12, new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.SHELL, exchanger, tube)), line, 0)));
            last = shell;
        }
        var column = new ColumnUnit(unit, new PhysicalFluidTopology.Position(EventPathWorld.DIM, 8, 70, 0), true, setpoints, stations, ColumnUnit.Totals.empty(m));
        if (plant.kettle) {
            long steamTubes = last + 1;
            edits.addAll(kettle(world, steamTubes, unit));
            last = steamTubes + 1;
            column = heatedBy(column, steamTubes);
        }
        world.ledger.column(column);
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
        return new Rig(world, ops, tally, solves, service, unit, feed, gas, bottoms, amine);
    }

    /** A kettle's tubes, side {@code tube} on row 20, and its shell, held by {@code holder} (0: by nothing). */
    private static List<WorldTopologyLedger.Edit> kettle(EventPathWorld world, long tube, long holder) {
        long shell = tube + 1;
        var geometry = HeatSides.kettleShell(KETTLE, KETTLE_TUBES);
        double area = com.wormzjl.icheme.science.equipment.design.UnitRatings.tubeSurface(KETTLE, KETTLE_TUBES);
        var nitrogen = FluidDeviceSpec.nitrogen(world.catalog);
        var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 40, 64, 40);
        var pool = PhysicalFluidTopology.Device.builder(shell, at, Kind.RESERVOIR, Direction.NORTH, new PipeResistance.Geometry(1, BORE, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(at, Direction.WEST, PassiveNetwork.PhasePort.BULK))).heat(new HeatUnit(HeatSides.Unit.KETTLE, HeatSides.Side.SHELL, area, tube)).build();
        if (holder != 0) pool = pool.withSuspendedBy(holder);
        return List.of(new WorldTopologyLedger.Edit(tube, new WorldTopologyLedger.Registration(side(tube, 20, HeatSides.tubePassage(KETTLE, KETTLE_TUBES), new HeatUnit(HeatSides.Unit.KETTLE, HeatSides.Side.TUBE, area, shell)), nitrogen, 0)),
                new WorldTopologyLedger.Edit(shell, new WorldTopologyLedger.Registration(pool, new FluidDeviceSpec(geometry.capacity(), 298.15, 101325, nitrogen.composition(), nitrogen.solids(), geometry.height(), false, geometry, null), 0)));
    }

    /** {@code u} with the tubes {@code tube} as its reboiler's heating side. */
    private static ColumnUnit heatedBy(ColumnUnit u, long tube) {
        return new ColumnUnit(u.id(), u.master(), u.running(), u.setpoints(), u.stations(), u.totals(), u.condensers(), u.state(), u.leaving(),
                u.airSurface(), new ColumnUnit.Utilities(List.of(tube), List.of()), u.members(), u.trayFouling(), u.wallLoss(), u.material());
    }

    /** {@code r}'s world as a save holds it, read again, with new solves of its own. */
    private static Rig reload(Rig r) {
        var islands = r.world.entries();
        var saved = FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(r.world.ledger.snapshot()), r.world.ledger.onlineTick(), k -> r.world.model);
        var again = new EventPathWorld(1, saved, islands);
        var ops = new ColumnOperation(again.ledger, again.registry, again.coordinator, again.model);
        r.world.coordinator.transits().forEach(again.coordinator::transit);
        var solves = new Solves(r.solves.design);
        solves.world = again;
        solves.feed = r.feed;
        ops.solves(solves);
        again.coordinator.ports(ops);
        ops.refresh();
        again.columns = ops;
        again.beforeSolves = () -> {
            ops.grow(e -> again.registry.submit(e, again.ledger.nextIdentity(), null));
            ops.move(e -> again.registry.submit(e, again.ledger.nextIdentity(), null));
        };
        return new Rig(again, ops, r.tally, solves, r.service, r.unit, r.feed, r.gas, r.bottoms, r.amine);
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
        // A gas that comes and goes as ions too is made of them and becomes them: the ledger holds both.
        var plan = r.world.model.tagModel().aqueous();
        var ionising = java.util.Arrays.stream(plan.tagged()).filter(m -> !plan.strong(m)).map(plan::compound).boxed().collect(java.util.stream.Collectors.toSet());
        for (int c = 0; c < arrived.length; c++) if (!ionising.contains(c)) worst = Math.max(worst, Math.abs(-arrived[c] - held[c] - taken[c]));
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
            double lost = c == r.axis().indexOf(r.amine) ? degraded(r) / r.world.model.molecularWeight(c) : 0;
            if (ionising.contains(c)) worst = Math.max(worst, Math.abs(-arrived[c] - held[c] + books.constructed().moles()[c] - books.destroyed().moles()[c] - out[c]));
            else parts = Math.max(parts, Math.abs(after[c] + lost - before[c]));
            if (r.axis().get(c).startsWith(r.amine) && c != r.axis().indexOf(r.amine)) booked = Math.max(booked, Math.abs(books.constructed().moles()[c] - books.destroyed().moles()[c] - (made[c] - taken[c])));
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

    /** A column that stands on a 10 m skirt gives its bottoms the head of the solvent in it, once its first solve knows that solvent; the other ports stand where they stood. */
    @Test
    void aSkirtGivesTheBottomsItsHead() {
        double[] stood = new double[2], gas = new double[2];
        double metres = 0;
        for (int tall = 0; tall < 2; tall++) {
            var r = rig(373.15, 373.15, 7.5e6, 323.15, 0, 0, 2.4);
            if (tall == 1) {
                var shape = com.wormzjl.icheme.science.equipment.EquipmentShape.column(2.5, com.wormzjl.icheme.science.equipment.ColumnTrays.simple(16, 3), com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.NORTH, 10);
                r.world.ledger.structure(r.world.ledger.columns().get(r.unit).master(), new WorldTopologyLedger.Structure(shape, com.wormzjl.icheme.science.equipment.Paint.DEFAULT, "", ""));
                metres = shape.sumpLevel() - .5 + 6;
            }
            run(r, 3_000, 10, "AMINE_SKIRT");
            stood[tall] = r.world.registry.registrations().get(r.bottoms).spec().pressure();
            gas[tall] = r.world.registry.registrations().get(r.gas).spec().pressure();
        }
        // The rig's outlet stands 6 m under the column's origin.
        double density = (stood[1] - stood[0]) / 9.80665 / metres;
        assertTrue(density > 900 && density < 1050, "the head of the lean solvent: " + density + " kg/m3 over " + metres + " m");
        assertEquals(gas[0], gas[1], 1e-6);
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
        r.world.registry.submit(kettle(r.world, tube, 0), shell + 1, null);
        r.world.runTo(r.world.ledger.onlineTick() + 20);
        var u = r.column();
        assertEquals(0, r.ops.kettlePools(u), 0, "a column that states its duty has none");
        assertEquals(HeatSides.kettlePool(HeatSides.kettleShell(KETTLE, KETTLE_TUBES)), r.ops.kettlePools(heatedBy(u, tube)), 0);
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
        // The operation page's feed target beside the design, per mole of the network's feed: the design's mass, not 4.8 % less (review F3).
        // 30 kg/s of solvent and the carbon dioxide it holds: 147.3 mol/s of amine at 0.45, 2.92 kg/s.
        var view = r.ops.view(r.unit, r.world.ledger.onlineTick(), com.wormzjl.icheme.science.equipment.ColumnOperatingPoint.of(r.solves.design), 3);
        var bottoms = view.compositions().stream().filter(c -> c.kind() == com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind.BOTTOMS).findFirst().orElseThrow().fractions();
        assertEquals(lean, WaterTrays.loading(bottoms.stream().map(f -> f.component()).toList(), bottoms.stream().mapToDouble(f -> f.moleFraction()).toArray()), .005, "the page's loading is the bottoms' own");
        var fed = view.streams().stream().filter(s -> s.port() == Port.FEED).findFirst().orElseThrow();
        assertEquals(30 + 30 * .3 / 61.083 * .45 * 44.0095, fed.targetMassRate(), 1e-2);
        assertEquals(fed.massRate(), fed.targetMassRate(), .3, "at rest it runs at its set point");
        int asked = r.solves.asked;
        var ports = List.of(r.feed, r.gas, r.bottoms);
        int[] rested = new int[ports.size()];
        for (int c = 0; c < 200; c++) {
            r.world.runTo(r.world.ledger.onlineTick() + ColumnOperation.CYCLE_TICKS);
            for (int k = 0; k < rested.length; k++) if (r.world.coordinator.certified(r.world.registry.owner(ports.get(k)))) rested[k]++;
        }
        System.out.println("AMINE_REST the feed's, the gas's and the lean line's islands rested over " + Arrays.toString(rested) + " of 200 cycles; solves " + asked + " then " + r.solves.asked);
        assertTrue(rested[0] >= 160 && rested[1] >= 160, "the feed's and the gas's lines rest: " + Arrays.toString(rested));
        // The lean line gives the last credit's makeup, so its dissolved carbon dioxide does not swing it.
        assertTrue(rested[2] >= 160, "the lean line rests: " + Arrays.toString(rested));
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
        assertTrue(r.ops.conditions(r.unit).stream().anyMatch(c -> c.condition() == Condition.ADVISORY && c.text().contains("the condenser takes no duty")), () -> "the player reads it: " + r.ops.conditions(r.unit));
        closes(r);
        // A reload resumes on the saved table, its solvent's part with it, and asks no solve.
        double lean = r.loading(r.ops.run(r.unit).last.products().get(r.ops.run(r.unit).lastTable.product(Port.BOTTOMS, 0)).moles());
        var again = reload(r);
        same(r.ops.run(r.unit).table, again.ops.run(r.unit).table);
        run(again, r.world.ledger.onlineTick() + 2_000, 5, "AMINE_IDLE_AGAIN");
        var after = again.ops.run(r.unit);
        assertEquals(0, again.solves.asked, () -> "no solve after the reload: " + again.solves.log);
        assertTrue(after.lastTable.solvent().idle() && !after.last.passing(), () -> again.ops.status(r.unit));
        assertEquals(lean, again.loading(after.last.products().get(after.lastTable.product(Port.BOTTOMS, 0)).moles()), .002);
        assertTrue(again.world.held.isEmpty(), "no island held: " + again.world.held);
    }

    /** {@code read} holds the solvent's part of {@code saved}, to the bit. */
    private static void same(SplitTable saved, SplitTable read) {
        var a = saved.solvent();
        var b = read.solvent();
        assertEquals(a.trays().names(), b.trays().names());
        assertArrayEquals(a.bound(), b.bound());
        assertArrayEquals(a.ionised(), b.ionised());
        assertArrayEquals(a.arriving(), b.arriving());
        assertArrayEquals(a.leaving(), b.leaving());
        assertEquals(a.strong(), b.strong());
        assertArrayEquals(new double[] {a.oil(), a.boiling()}, new double[] {b.oil(), b.boiling()});
        assertEquals(List.of(a.idle(), a.unboiled()), List.of(b.idle(), b.unboiled()));
        for (int k = 0; k < saved.products().size(); k++) assertArrayEquals(saved.products().get(k).recovery(), read.products().get(k).recovery());
        assertEquals(saved.reboilerPerFeed(), read.reboilerPerFeed());
        assertEquals(saved.condenserPerFeed(), read.condenserPerFeed());
    }

    /** A saved amine this build does not know drops the column's table and nothing else: the unit stands with its facts and solves again. */
    @Test
    void aSolventPartThatDoesNotReadDropsTheTableAlone() {
        var r = rig(373.15, 373.15, 7.5e6, 323.15, 0);
        run(r, 700, 4, "AMINE_UNREAD");
        var u = r.column();
        assertNotNull(u.state().table().solvent());
        var state = FluidFacts.topologyState(List.of(), java.util.Map.of(u.id(), u));
        assertNotNull(FluidFacts.topologyState(state, 0, state.length).columns().get(u.id()), "as written it reads");
        // The solvent's part starts with the amine's name, the last place the state names it; one letter makes it no amine.
        byte[] name = AMINE.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int at = -1;
        for (int i = 0; i + name.length <= state.length; i++) if (Arrays.equals(state, i, i + name.length, name, 0, name.length)) at = i;
        assertTrue(at > 0, "the amine's name in the state");
        state[at] = 'X';
        assertNull(FluidFacts.topologyState(state, 0, state.length).columns().get(u.id()), "the state is dropped");
        var again = reload(r);
        again.world.ledger.column(again.column().withState(null));
        assertEquals(u.setpoints(), again.column().setpoints());
        assertEquals(u.stations().stream().map(s -> List.of(s.port(), s.device(), s.valve(), s.account().total())).toList(),
                again.column().stations().stream().map(s -> List.of(s.port(), s.device(), s.valve(), s.account().total())).toList());
    }

    /** A cold loop saved before its reboiler boils: the reload heats its solvent on and it boils as one never saved does. */
    @Test
    void aColdLoopReloadedUnboiledBoilsByItself() {
        var r = rig(313.15, 313.15, 6e6, 323.15, 600);
        run(r, 700, 4, "AMINE_SAVED");
        assertTrue(r.ops.run(r.unit).lastTable.unboiled(), () -> "still cold: " + r.solves.log);
        var again = reload(r);
        same(r.ops.run(r.unit).table, again.ops.run(r.unit).table);
        run(again, 6_000, 8, "AMINE_LOADED");
        var after = again.ops.run(r.unit);
        assertFalse(after.lastTable.unboiled() || after.last.passing(), () -> "it boils: " + again.solves.log);
        assertTrue(again.world.held.isEmpty(), "no island held: " + again.world.held);
    }

    /**
     * An unboiled column whose solvent has reached its boiling point and whose solve then fails for another reason: asked once,
     * the reason shown, as any refused state; and so for set points the player asks then.
     */
    @Test
    void aRefusalThatIsNotTheBoilingOneStandsWhileTheColumnIsUnboiled() {
        var r = rig(313.95, 313.15, 6.3e6, 323.15, 0);
        r.world.runTo(400);
        assertTrue(r.ops.run(r.unit).table.unboiled(), () -> "refused at its design's 40 °C: " + r.solves.log);
        r.solves.fails = "NONCONVERGENCE: the test's own";
        int before = r.solves.asked;
        run(r, 1_500, 5, "AMINE_REFUSED");
        int asked = r.solves.asked;
        assertTrue(asked > before, "the feed boils, so its state is asked");
        run(r, 6_000, 10, "AMINE_REFUSED");
        assertEquals(asked, r.solves.asked, () -> "a refused state is not asked again: " + r.solves.log);
        assertTrue(Condition.find(r.ops.conditions(r.unit), Condition.SOLVE_REFUSED).text().contains("the test's own"), () -> "with its reason: " + r.ops.conditions(r.unit));
        var u = r.column();
        r.world.ledger.column(u.withSetpoints(u.setpoints().withCondenserTemperature(328.15)));
        run(r, 9_000, 10, "AMINE_EDITED");
        assertEquals(asked + 1, r.solves.asked, () -> "refused set points are asked once: " + r.solves.log);
        assertTrue(Condition.find(r.ops.conditions(r.unit), Condition.SETPOINT_REFUSED).text().contains("the test's own"), () -> "with their reason: " + r.ops.conditions(r.unit));
        assertTrue(r.world.held.isEmpty(), "no island held: " + r.world.held);
        // Set points the column can run at: asked, and it strips.
        r.solves.fails = null;
        r.world.ledger.column(r.column().withSetpoints(r.column().setpoints().withCondenserTemperature(326.15)));
        run(r, 10_500, 10, "AMINE_EDITED");
        assertFalse(r.ops.run(r.unit).lastTable.unboiled() || r.ops.run(r.unit).last.passing(), () -> r.ops.status(r.unit));
        closes(r);
    }

    /** A steady feed next to the least the reboiler boils: the column and its cycles agree, so it asks no solve after it has come up. */
    @Test
    void aSteadyFeedAtTheBoilingLimitAsksNoMoreSolves() {
        double watts = 6.3e6;
        var probe = rig(313.15, 313.15, 6e6, 323.15, 0);
        probe.world.runTo(400);
        var table = probe.ops.run(probe.unit).table;
        // The temperature at which this reboiler just boils the feed, on the network's own heat.
        var reference = table.reference();
        double limit = reference.feedTemperature() + (table.solvent().boiling() - reference.feedEnthalpy() - watts / reference.setpoints().feedRate()) / reference.enthalpySlope();
        for (double past : new double[] {-.25, .25}) {
            var r = rig(limit + past, limit + past, watts, 323.15, 0);
            run(r, 3_000, 10, "AMINE_EDGE " + past);
            int asked = r.solves.asked;
            r.world.runTo(9_000);
            assertEquals(asked, r.solves.asked, () -> past + " K: " + r.solves.log);
            assertEquals(past < 0, r.ops.run(r.unit).last.passing(), () -> past + " K: " + r.ops.status(r.unit) + r.solves.log);
            closes(r);
        }
    }

    /** The other two amines and hydrogen sulfide in a plant: each gas leaves with the off gas, and both bound compounds are in the books. */
    @Test
    void theOtherAminesReleaseBothGases() {
        for (var plant : List.of(new Plant(V3AmineTestInputs.DEA, .05, .30, 373.15, 373.15, 5e6, 323.15, 0, 0, 0, V3ColumnInput.PRESCRIBED_DROP_DIAMETER, false),
                new Plant(V3AmineTestInputs.MDEA, .30, .20, 373.15, 373.15, 6e6, 323.15, 0, 0, 0, V3ColumnInput.PRESCRIBED_DROP_DIAMETER, false))) {
            var r = rig(plant);
            run(r, 5_000, 10, "AMINE_" + r.amine);
            var last = r.ops.run(r.unit);
            assertFalse(last.last.passing(), () -> "it strips: " + r.ops.status(r.unit) + r.solves.log);
            double[] fed = r.service.apparent(last.last.feed().moles()), gas = last.last.products().get(last.lastTable.product(Port.OFF_GAS, 0)).moles();
            double[] lean = last.last.products().get(last.lastTable.product(Port.BOTTOMS, 0)).moles();
            int sulfide = r.axis().indexOf("HydrogenSulfide"), carbon = r.axis().indexOf("CarbonDioxide");
            System.out.printf(Locale.ROOT, "AMINE_%s: of the feed's hydrogen sulfide %.3f, of its carbon dioxide %.3f leave with the gas; lean loading %.4f, sulfur bound %.4f mol%n", r.amine,
                    gas[sulfide] / fed[sulfide], gas[carbon] / fed[carbon], r.loading(lean), lean[r.axis().indexOf(r.amine + "HydrogenSulfide")]);
            assertTrue(gas[sulfide] > .5 * fed[sulfide] && gas[carbon] > .3 * fed[carbon]);
            assertTrue(lean[r.axis().indexOf(r.amine + "HydrogenSulfide")] > lean[sulfide], "what stays is bound");
            assertEquals(0, gas[r.axis().indexOf(r.amine + "HydrogenSulfide")], 0);
            closes(r);
        }
    }

    /**
     * Ammonia in an amine's feed goes where the trays take it and none of it is lost: with the acid gas out of a methyldiethanolamine whose steam rises through all
     * of them, back with the solvent in a monoethanolamine at 100 °C, whose upper trays see 0.05 mol of vapour per mol of liquid.
     */
    @Test
    void ammoniaLeavesWithTheGasWhereSteamStripsIt() {
        double strong = ammonia(new Plant(V3AmineTestInputs.MDEA, .05, .30, 373.15, 373.15, 6e6, 323.15, 0, 0, .005, V3ColumnInput.PRESCRIBED_DROP_DIAMETER, false)),
                weak = ammonia(new Plant(V3AmineTestInputs.MEA, .45, 0, 373.15, 373.15, 7.5e6, 323.15, 0, 0, .005, V3ColumnInput.PRESCRIBED_DROP_DIAMETER, false));
        assertTrue(strong > .9, "of the methyldiethanolamine's: " + strong);
        assertTrue(weak > .05 && weak < .3, "of the monoethanolamine's: " + weak);
    }

    /** The share of {@code plant}'s ammonia its column sends to the gas. */
    private static double ammonia(Plant plant) {
        var r = rig(plant);
        run(r, 5_000, 10, "AMINE_AMMONIA");
        var tags = r.world.model.tagModel();
        int ion = java.util.stream.IntStream.range(0, tags.tagCount()).filter(t -> tags.tags().get(t).id().equals("ammonium")).findFirst().orElseThrow(), ammonia = r.axis().indexOf("Ammonia");
        var last = r.ops.run(r.unit);
        assertFalse(last.last.passing(), () -> "it strips: " + r.ops.status(r.unit) + r.solves.log);
        var u = r.column();
        double[] held = new double[2], none = new double[r.axis().size()];
        for (int k = 0; k < 2; k++) {
            var s = u.station(k == 0 ? Port.OFF_GAS : Port.BOTTOMS, 0);
            held[k] = s.account().moles()[ammonia] + r.tally.movedMoles.getOrDefault(s.device(), none)[ammonia]
                    + (AccountTags.onAxis(s.tags(), tags).total(ion) + r.tally.at(s.device())[ion]) / .014007;
        }
        double fed = -r.tally.movedMoles.getOrDefault(r.feed, none)[ammonia] - u.station(Port.FEED, 0).account().moles()[ammonia]
                - (r.tally.at(r.feed)[ion] + AccountTags.onAxis(u.station(Port.FEED, 0).tags(), tags).total(ion)) / .014007;
        System.out.printf(Locale.ROOT, "AMINE_AMMONIA fed %.4f mol, in the gas %.4f, in the lean solvent %.4f%n", fed, held[0], held[1]);
        assertTrue(fed > 0);
        assertEquals(fed, held[0] + held[1], 1e-9 * fed);
        closes(r);
        return held[0] / fed;
    }

    /** L1: a kettle on the reboiler loses amine from its own pool too, at the same rate. */
    @Test
    void aKettlesPoolLosesAmineWithTheSump() {
        var r = rig(new Plant(V3AmineTestInputs.MEA, .45, 0, 373.15, 373.15, 7.5e6, 323.15, 0, 0, 0, 2.4, true));
        run(r, 6_000, 10, "AMINE_KETTLE");
        var run = r.ops.run(r.unit);
        assertFalse(run.last.passing(), () -> r.ops.status(r.unit) + r.solves.log);
        double[] bottoms = run.last.products().get(run.lastTable.product(Port.BOTTOMS, 0)).moles();
        var t = run.lastTable;
        double pool = r.ops.kettlePools(r.column()), before = degraded(r);
        assertEquals(HeatSides.kettlePool(HeatSides.kettleShell(KETTLE, KETTLE_TUBES)), pool, 0);
        r.world.runTo(r.world.ledger.onlineTick() + 40 * ColumnOperation.CYCLE_TICKS);
        int amine = r.axis().indexOf(AMINE);
        double kelvin = t.products().get(t.product(Port.BOTTOMS, 0)).temperature(), rate = 2 * 1.05e16 * Math.exp(-17312 / kelvin) / 24 * r.loading(bottoms);
        double molar = r.service.apparent(bottoms)[amine] / Arrays.stream(bottoms).sum() / t.sump().molarVolume() / 1000;
        double sump = 1000 * molar * r.world.model.molecularWeight(amine) * t.sump().volume() * rate * molar * 40 * seconds(r) / 3600 * 8760 / 500, lost = degraded(r) - before;
        System.out.printf(Locale.ROOT, "AMINE_KETTLE sump %.2f m3, kettle %.2f m3: %.4f kg lost, the sump's own %.4f%n", t.sump().volume(), pool, lost, sump);
        assertEquals(sump * (1 + pool / t.sump().volume()), lost, .01 * lost);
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
        var taken = r.ops.run(r.unit).lastTable.solvent();
        assertEquals(.02 / com.wormzjl.icheme.science.column.v3.V3Chemistry.KILOGRAMS_PER_AMINE, taken.strong().strongAnion(), 1e-5, "the column was solved with 0.02 mol per mol of amine");
        assertEquals(0, u.totals().produced().moles()[r.axis().indexOf("HydrogenChloride")], 0);
        closes(r);
    }

    /** A regenerator's wall meets the water it returns, at the top tray and in the receiver, before a reload and after it, which asks no solve. */
    @Test
    void theWallMeetsTheReturnedWaterAcrossAReload() {
        var r = rig(373.15, 373.15, 7.5e6, 323.15, 0);
        r.ops.wear(() -> Integrity.Settings.DEFAULT, FluidWorldAuthority.corrosionStandards(r.world.catalog, r.world.model));
        run(r, 4_000, 10, "AMINE_WALL");
        var again = reload(r);
        again.ops.wear(() -> Integrity.Settings.DEFAULT, FluidWorldAuthority.corrosionStandards(again.world.catalog, again.world.model));
        run(again, r.world.ledger.onlineTick() + 1_000, 10, "AMINE_WALL_AGAIN");
        assertEquals(0, again.solves.asked, () -> "no solve after the reload: " + again.solves.log);
        for (var kind : List.of(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.TOP, com.wormzjl.icheme.science.integrity.ColumnParts.Kind.CONDENSER)) {
            double[] rate = new double[2];
            for (int k = 0; k < 2; k++) {
                var digest = (k == 0 ? r : again).ops.run(r.unit).spots.stream().filter(s -> s.part().kind() == kind).findFirst().orElseThrow().digest();
                assertTrue(digest.wet(), kind + " is wet");
                rate[k] = com.wormzjl.icheme.science.integrity.CorrosionLaw.inside(com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL, digest).rate();
            }
            System.out.printf(Locale.ROOT, "AMINE_WALL %s: %.3f mm/y of carbon steel, %.3f after the reload%n", kind, rate[0], rate[1]);
            assertTrue(rate[0] > .1);
            assertEquals(rate[0], rate[1], 1e-3 * rate[0]);
        }
        assertTrue(again.column().wallLoss() > r.column().wallLoss() && r.column().wallLoss() > 0, "a wall's loss is a fact");
    }
}
