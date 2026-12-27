package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.machine.SteamEjector;
import com.wormzjl.icheme.science.plant.column.ColumnCycle;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * One running column with every product line of a parted condensate, its own solves, and a feed that is not what it was designed for: an oil that turns to
 * sour water and back ({@code UNIFIED_AQUEOUS_A3_DESIGN.md} section 4), and sour water under a steam ejector. Every compound closes over the whole run.
 */
class ColumnTurningFeedRunTest {
    private static final double BORE = .15;
    private static final List<Port> PRODUCTS = List.of(Port.OFF_GAS, Port.DISTILLATE, Port.SOUR_WATER, Port.BOTTOMS);

    private static final class Solves implements ColumnOperation.Solves {
        final V3ColumnInput design;
        final List<String> log = new ArrayList<>();
        EventPathWorld world;
        long feed;

        Solves(V3ColumnInput design) {
            this.design = design;
        }

        public V3ColumnInput design(ColumnUnit unit) {
            return design;
        }

        public boolean submit(long unit, ColumnSolve.Job job, java.util.function.Consumer<ColumnSolve.Outcome> done) {
            var outcome = ColumnSolve.run(job, world.coordinator.model(world.registry.owner(feed)), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
            String said = outcome instanceof ColumnSolve.Solved s ? "solved on " + (s.table().solvent() == null ? "oil" : "water") : String.valueOf(outcome);
            log.add("tick " + world.ledger.onlineTick() + " " + job.trigger() + ": " + said.substring(0, Math.min(200, said.length())));
            done.accept(outcome);
            return true;
        }
    }

    private record Rig(EventPathWorld world, ColumnOperation ops, ColumnTagsTest.Tally tally, Solves solves, long unit) {
        ColumnUnit column() {
            return world.ledger.column(unit);
        }

        ColumnOperation.Run state() {
            return ops.run(unit);
        }

        /** Mol of {@code compound}, its ion {@code tag} of {@code molar} kg/mol with it, that station {@code s} holds and has given (an inlet: taken in, below 0). */
        double all(ColumnUnit.Station s, String compound, String tag, double molar) {
            int c = world.model.components().indexOf(compound), t = tag == null ? -1 : world.model.tagModel().indexOf(tag);
            double n = s.account().moles()[c] + tally.movedMoles.getOrDefault(s.device(), new double[c + 1])[c];
            TagSet held = AccountTags.onAxis(s.tags(), world.model.tagModel());
            return t < 0 ? n : n + ((held == null ? 0 : held.total(t)) + tally.at(s.device())[t]) / molar;
        }

        /** What came in of each compound stands in an inlet or a product or has left by one, and the energy closes on the duties and the ledger's conversions. */
        void closes(String label) {
            Map<String, String> ions = Map.of("Ammonia", "ammonium", "HydrogenSulfide", "bisulfide");
            Map<String, Double> molar = Map.of("Ammonia", .014007, "HydrogenSulfide", .032065);
            for (String compound : world.model.components()) {
                double sum = 0, in = 0;
                for (var s : column().stations()) {
                    double n = all(s, compound, ions.get(compound), molar.getOrDefault(compound, 1.));
                    sum += n;
                    if (s.port().inlet()) in -= n;
                }
                if (in > 0) System.out.printf(Locale.ROOT, "TURNING_BOOKS %s %s: %.5e mol, off by %.1e of it%n", label, compound, in, sum / in);
                assertEquals(0, sum, 1e-9 * Math.max(1, in), label + " " + compound);
            }
            double given = column().stations().stream().mapToDouble(s -> s.account().energy() + tally.movedEnergy.getOrDefault(s.device(), 0.)).sum();
            var books = world.ledger.snapshot();
            var totals = column().totals();
            double off = totals.reboiler() + totals.condenser() + books.constructed().totalEnergy() - books.destroyed().totalEnergy() - given;
            System.out.printf(Locale.ROOT, "TURNING_BOOKS %s energy off by %.1e of the reboiler's %.3e J%n", label, off / totals.reboiler(), totals.reboiler());
            assertEquals(0, off, 1e-8 * totals.reboiler(), label + " energy");
            assertTrue(world.held.isEmpty(), "no island held: " + world.held);
        }

        void run(long tick, String label) {
            world.runTo(tick);
            System.out.println("TURNING " + label + " " + ops.status(unit) + " " + solves.log);
        }

        void feed(double[] moles, double kelvin) {
            var at = world.registry.registrations().values().stream().filter(x -> x.device().kind() == Kind.GENERATOR && x.device().position().x() == 0 && x.device().position().z() == 0).findFirst().orElseThrow();
            world.registry.submit(List.of(new WorldTopologyLedger.Edit(at.device().id(), new WorldTopologyLedger.Registration(at.device(), new FluidDeviceSpec(1, kelvin, at.spec().pressure(), moles), at.revision() + 1))),
                    world.ledger.nextIdentity(), null);
        }
    }

    private static PhysicalFluidTopology.Device port(long id, int x, int z, Kind kind, Direction toward, PassiveNetwork.PhasePort phase) {
        var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, z, PhysicalFluidTopology.PORT_LANE);
        return PhysicalFluidTopology.Device.builder(id, at, kind, toward, new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(1, BORE, com.wormzjl.icheme.science.fluid.network.PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(at, toward, phase))).build();
    }

    /** {@code design} on {@code feed} (mol on the world list) at {@code kelvin}, its products into voids at {@code outside} Pa, on a steam ejector or none. */
    private static Rig rig(V3ColumnInput design, double rate, double[] feed, double kelvin, double inside, double outside, boolean ejector) {
        var world = new EventPathWorld();
        var model = world.model;
        int m = model.componentCount();
        double[] water = new double[m];
        water[m - 1] = 1;
        var line = new FluidDeviceSpec(1, kelvin, inside * 1.5, feed);
        world.place(0, 64, 0, Kind.GENERATOR, Direction.EAST, new FluidDeviceSpec(1, kelvin, inside * 2, feed), BORE);
        for (int x = 1; x < 6; x++) world.place(x, 64, 0, Kind.PIPE, Direction.EAST, line, BORE);
        var valves = new ArrayList<Long>(List.of(world.place(6, 64, 0, Kind.VALVE, Direction.EAST, line, BORE)));
        var nitrogen = FluidDeviceSpec.nitrogen(world.catalog);
        for (int k = 0; k < PRODUCTS.size(); k++) {
            valves.add(world.place(11, 64, 8 + 4 * k, Kind.VALVE, Direction.EAST, nitrogen, BORE));
            for (int x = 12; x < 14; x++) world.place(x, 64, 8 + 4 * k, Kind.PIPE, Direction.EAST, nitrogen, BORE);
            world.place(14, 64, 8 + 4 * k, Kind.VOID, Direction.EAST, new FluidDeviceSpec(1, 330, outside, nitrogen.composition()), BORE);
        }
        long motiveValve = 0;
        if (ejector) {
            world.place(0, 64, 36, Kind.GENERATOR, Direction.EAST, new FluidDeviceSpec(1, 520, 1e6, water), .05);
            world.place(1, 64, 36, Kind.PIPE, Direction.EAST, new FluidDeviceSpec(1, 500, 9e5, water), .05);
            motiveValve = world.place(2, 64, 36, Kind.VALVE, Direction.EAST, new FluidDeviceSpec(1, 500, 9e5, water), .05);
        }
        var ops = new ColumnOperation(world.ledger, world.registry, world.coordinator, model);
        var tally = new ColumnTagsTest.Tally(ops, model.tagModel().tagCount());
        tally.coordinator = world.coordinator;
        tally.worldList = model.components();
        world.coordinator.ports(tally);
        world.runTo(40);
        double watts = 0, receiver = 0, reflux = 0;
        for (var s : design.specifications()) {
            if (s instanceof V3ColumnSpecification.ReboilerDuty d) watts = d.watts();
            if (s instanceof V3ColumnSpecification.CondenserOutletTemperature c) receiver = c.kelvin();
            if (s instanceof V3ColumnSpecification.OrganicRefluxRatio r) reflux = r.ratio();
        }
        long unit = world.ledger.reserve(1), id = world.ledger.nextIdentity(), first = id;
        var stations = new ArrayList<ColumnUnit.Station>();
        var edits = new ArrayList<WorldTopologyLedger.Edit>();
        stations.add(new ColumnUnit.Station(Port.FEED, 0, id, valves.getFirst(), Account.empty(m)));
        edits.add(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(port(id, 7, 0, Kind.VOID, Direction.WEST, PassiveNetwork.PhasePort.BULK), new FluidDeviceSpec(1, kelvin, inside, feed), 0)));
        for (int k = 0; k < PRODUCTS.size(); k++) {
            id++;
            stations.add(new ColumnUnit.Station(PRODUCTS.get(k), 0, id, valves.get(k + 1), Account.empty(m)));
            edits.add(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(port(id, 10, 8 + 4 * k, Kind.GENERATOR, Direction.EAST, PassiveNetwork.PhasePort.BULK), new FluidDeviceSpec(1, 330, Math.max(inside, 1.2e5), nitrogen.composition()), 0)));
        }
        var members = ColumnUnit.Members.NONE;
        if (ejector) {
            id++;
            stations.add(new ColumnUnit.Station(Port.MOTIVE, 0, id, motiveValve, Account.empty(m)));
            edits.add(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(port(id, 3, 36, Kind.VOID, Direction.WEST, PassiveNetwork.PhasePort.BULK), new FluidDeviceSpec(1, 450, SteamEjector.LEAST_MOTIVE, nitrogen.composition()), 0)));
            id++;
            var in = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 10, 64, 40);
            var ports = List.of(new PhysicalFluidTopology.Port(in, Direction.WEST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.SUCTION),
                    new PhysicalFluidTopology.Port(in, Direction.EAST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.DISCHARGE),
                    new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM, 10, 65, 40), Direction.UP, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET));
            var held = PhysicalFluidTopology.Device.builder(id, in, Kind.EJECTOR, Direction.EAST, HeatSides.tubePassage(.5, 3), new FlowControl.Ejector(new SteamEjector(.05))).ports(ports).build();
            edits.add(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(held.withSuspendedBy(unit), nitrogen, 0)));
            members = new ColumnUnit.Members(List.of(), List.of(), List.of(), List.of(new ColumnUnit.ProductPump(Port.OFF_GAS, 0, List.of(id))));
        }
        var setpoints = new Setpoints(rate, rate, receiver, reflux, watts / rate, new double[0], new double[0], new double[0]);
        world.ledger.column(new ColumnUnit(unit, new PhysicalFluidTopology.Position(EventPathWorld.DIM, 8, 70, 0), true, setpoints, stations, ColumnUnit.Totals.empty(m), List.of(), null, false, 0, ColumnUnit.Utilities.NONE, members));
        world.registry.submit(edits, id + 1, null);
        if (ejector) {
            var stores = new ElectricStores(world.ledger, d -> null, world.coordinator, () -> new ElectricStores.Settings(2.5, false));
            var shafts = new ShaftTrains(world.ledger, d -> null, world.coordinator);
            shafts.electric(stores);
            shafts.host(ShaftTrains.Host.NONE);
            ops.power(new ColumnPower(world.ledger, stores, shafts));
        }
        var solves = new Solves(design);
        solves.world = world;
        solves.feed = first;
        ops.solves(solves);
        ops.refresh();
        world.columns = ops;
        world.beforeSolves = () -> {
            ops.grow(e -> world.registry.submit(e, world.ledger.nextIdentity(), null));
            ops.move(e -> world.registry.submit(e, world.ledger.nextIdentity(), null));
        };
        return new Rig(world, ops, tally, solves, unit);
    }

    private static double[] moles(EventPathWorld world, Object... pairs) {
        double[] out = new double[world.model.componentCount()];
        for (int i = 0; i < pairs.length; i += 2) out[world.model.components().indexOf((String) pairs[i])] = ((Number) pairs[i + 1]).doubleValue();
        return out;
    }

    private static V3ColumnInput design(List<String> ids, double[] feed, double kelvin, double top, double receiver, double reflux, double watts, boolean water) {
        return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, "icheme:refinery", "icheme:light_ends", new V3ComponentBasis(ids), feed, kelvin, 10, 5, top, 700,
                List.of(new V3ColumnSpecification.CondenserOutletTemperature(receiver), new V3ColumnSpecification.OrganicRefluxRatio(reflux), new V3ColumnSpecification.ReboilerDuty(watts)), List.of(), List.of(), List.of(),
                V3ColumnInput.PRESCRIBED_DROP_DIAMETER, 0, water ? com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER : null);
    }

    /** An oil's column whose feed turns to sour water and back to the oil: the trays turn with it, and nothing is lost on either way. */
    @Test
    void aFeedThatTurnsToWaterAndBackKeepsItsBooks() {
        var names = new EventPathWorld();
        double[] oil = moles(names, "Propane", 30, "N-butane", 40, "N-pentane", 30), sour = moles(names, "Water", 99.1, "Ammonia", .54, "HydrogenSulfide", .36);
        var r = rig(design(List.of("Propane", "N-butane", "N-pentane"), new double[] {30, 40, 30}, 330, 8e5, 333.15, 2, 2.5e6, false), 100, oil, 330, 8e5, 6e5, false);
        r.run(6_000, "OIL");
        assertFalse(r.state().last.passing(), () -> r.ops.status(r.unit));
        assertNull(r.state().lastTable.solvent(), "oil on the trays");
        r.closes("OIL");
        r.feed(sour, 330);
        r.run(24_000, "WATER");
        assertFalse(r.state().last.passing(), () -> r.ops.status(r.unit));
        assertNotNull(r.state().lastTable.solvent(), "water on the trays");
        r.closes("WATER");
        r.feed(oil, 330);
        r.run(48_000, "OIL AGAIN");
        assertFalse(r.state().last.passing(), () -> r.ops.status(r.unit));
        assertNull(r.state().lastTable.solvent(), "oil again");
        r.closes("OIL AGAIN");
    }

    /** Sour water under a vacuum, its condensate parted: the ejector's steam condenses at the receiver, so it leaves with the distillate, and the sump gets none of it. */
    @Test
    void anEjectorsSteamLeavesWithTheDistillateOfAWaterColumn() {
        var names = new EventPathWorld();
        double[] sour = moles(names, "Water", 99.1, "Ammonia", .54, "HydrogenSulfide", .36);
        var r = rig(design(List.of("Water", "Ammonia", "HydrogenSulfide"), new double[] {99.1, .54, .36}, 340, 5e4, 323.15, 2, 1.2e6, true), 100, sour, 340, 5e4, 1.05e5, true);
        r.run(9_000, "EJECTOR");
        var last = r.state().last;
        var table = r.state().lastTable;
        assertFalse(last.passing(), () -> r.ops.status(r.unit));
        assertTrue(last.motive().total() > 0, () -> r.ops.status(r.unit));
        assertNotNull(table.solvent());
        int distillate = table.product(Port.DISTILLATE, 0), bottoms = table.product(Port.BOTTOMS, 0), water = names.model.componentCount() - 1;
        double[][] alone = table.split(last.feed().moles());
        assertEquals(alone[bottoms][water], last.products().get(bottoms).moles()[water], 1e-9 * alone[bottoms][water], "the sump gets the feed's water alone");
        assertEquals(alone[distillate][water] + last.motive().moles()[water], last.products().get(distillate).moles()[water], 1e-9 * alone[bottoms][water]);
        assertTrue(last.motiveDuty() < 0, "the condenser takes its heat");
        double perMole = last.motiveDuty() / last.motive().total();
        System.out.printf(Locale.ROOT, "TURNING motive %.3f mol/s of %.1f, %.2f kJ/mol to the condenser%n", last.motive().total() / r.state().lastSeconds, last.feedMoles() / r.state().lastSeconds, perMole / 1e3);
        assertEquals(-49.2, perMole / 1e3, .5, "steam of 247 °C at 10 bar to water of 50 °C: 2.73 MJ/kg");
        r.closes("EJECTOR");
    }
}
