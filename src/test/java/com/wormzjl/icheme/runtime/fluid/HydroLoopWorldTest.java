package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.runtime.control.InventoryControl;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.testworld.HydroUnit;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * U-300's high-pressure separation and gas loop without its reactor (batch 2026-12-23-test-world-hydroprocessing, P4a): the
 * effluent and the wash water through the air cooler to the cold separator, its gas through the compressor, with the make-up, back
 * to the oil ahead of the wash water, the rest out through the purge valve, which holds the drum's pressure; the oil out on a level loop
 * down to 7 bar, the water out of the boot on an on/off valve with a metered valve behind it.
 *
 * <p>The source is the settled sheet's effluent after E-303 less the treat gas, which comes back round the loop. No hydrogen
 * reacts here, so the make-up is the sheet's less the 17 mol/s its reactor takes: what dissolves in the oil and leaves by the
 * purge. The drum then has the sheet's own balance, and its products are compared with the sheet's.
 */
class HydroLoopWorldTest {
    private static final int Y = 66, CADENCE = 100, REPORT = 600;
    /** The drum's level set, a share of its height; the boot's water, a share of its depth. */
    private static final double LEVEL = .5, BOOT = .5;
    private static final double OIL_BORE = HydroUnit.SIZED.bore("separator oil"), GAS_BORE = HydroUnit.SIZED.bore(com.wormzjl.icheme.testworld.LoopAbsorber.GAS), FEED_BORE = HydroUnit.SIZED.bore("effluent 6"),
            SMALL_BORE = HydroUnit.SIZED.bore(com.wormzjl.icheme.testworld.LoopAbsorber.PURGE);

    /** The bore at which one block of line takes about the 7 bar between the compressor's discharge and the drum at the treat gas's flow. */
    private static final double LOOP_BORE = .047;

    /**
     * Every booked interval's closure: what its nodes hold (vessels and junctions, the fixed boundaries aside) changes by what
     * crossed its boundaries and by the machines' work. A player's edit between two intervals is no part of it: it mints the island's junctions again,
     * and a junction's buffer is not inventory (owner decision D46).
     */
    static final class Closure implements IslandCoordinator.Ports {
        private final EventPathWorld w;
        /** The signed sums of the intervals' errors, and what crossed gross: mol by compound, J, kg by tag. */
        private final double[] moles, tags;
        private double through, energy, energyThrough, tagThrough;
        /** What crossed at each boundary node since the start, mol by compound, into the world positive. */
        final Map<Long, double[]> at = new HashMap<>();
        /** Each island's graph as its interval starts. The one {@link #booked} is handed is already the committed end. */
        private final Map<Long, PassiveNetwork> before = new HashMap<>();
        /** The fittings of the committed graphs, each on its island's model: a compile fills some anew, and its records come with the new island's first interval. */
        private final Map<Long, Map.Entry<PassiveNetwork.Reservoir, com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics>> fittings = new HashMap<>();
        /** The islands with an interval booked. */
        private final java.util.Set<Long> seen = new java.util.HashSet<>();
        int intervals;

        Closure(EventPathWorld w) {
            this.w = w;
            moles = new double[w.model.components().size()];
            tags = new double[w.model.tagModel().tagCount()];
        }

        @Override public boolean ready(long island, PassiveNetwork graph, long start) {
            return true;
        }

        @Override public Map<Long, PortPlan> plans(long island, PassiveNetwork graph, IslandClock.Slice slice) {
            before.put(island, graph);
            return Map.of();
        }

        @Override public void booked(long island, PassiveNetwork graph, long start, long end, PassiveIntervalSolver.Result result) {
            var model = w.coordinator.model(island);
            var own = model.components();
            boolean first = seen.add(island);
            for (var node : before.put(island, result.graph()).reservoirs()) if (!first || !node.junction()) held(node, model, -1);
            if (first) {
                // The fittings as the island before it left them, and those the compile took away.
                var ids = new java.util.HashSet<Long>();
                for (var node : result.graph().reservoirs()) ids.add(node.id());
                for (var b : result.boundaries()) if (b.kind() == com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.MINT) ids.add(b.nodeId());
                for (long id : ids) {
                    var was = fittings.remove(id);
                    if (was != null) held(was.getKey(), was.getValue(), -1);
                }
            }
            for (var node : result.graph().reservoirs()) {
                held(node, model, 1);
                if (node.junction()) fittings.put(node.id(), Map.entry(node, model));
            }
            for (var b : result.boundaries()) {
                var n = b.moles();
                var here = at.computeIfAbsent(b.nodeId(), k -> new double[moles.length]);
                for (int i = 0; i < n.length; i++) {
                    int c = w.model.components().indexOf(own.get(i));
                    here[c] += n[i];
                    moles[c] -= n[i];
                    through += Math.abs(n[i]);
                }
                energy -= b.totalEnergyJoule();
                energyThrough += Math.abs(b.totalEnergyJoule());
            }
            energy -= result.pumpWorkJoule();
            energyThrough += Math.abs(result.pumpWorkJoule());
            for (var b : result.tagBoundaries())
                for (int t = 0; t < tags.length; t++) {
                    tags[t] -= b.direction() * b.kg().total(t);
                    tagThrough += Math.abs(b.kg().total(t));
                }
            intervals++;
        }

        private void held(PassiveNetwork.Reservoir node, com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model, int sign) {
            if (node.fixed()) return;
            var n = node.inventory().moles();
            for (int i = 0; i < n.length; i++) moles[w.model.components().indexOf(model.components().get(i))] += sign * n[i];
            energy += sign * node.inventory().internalEnergy();
            var kg = node.inventory().tags() == null ? model.tagModel().defaults(n) : node.inventory().tags();
            for (int t = 0; t < tags.length; t++) tags[t] += sign * kg.total(t);
        }

        void check() {
            double worst = Arrays.stream(moles).map(Math::abs).max().orElseThrow() / through, joule = Math.abs(energy) / energyThrough, tag = Arrays.stream(tags).map(Math::abs).max().orElseThrow() / tagThrough;
            System.out.printf(Locale.ROOT, "HYDRO_LOOP closure over %d intervals: components %.3e energy %.3e tags %.3e%n", intervals, worst, joule, tag);
            assertTrue(worst < 1e-12, "components close: " + worst);
            assertTrue(joule < 1e-12, "energy closes: " + joule);
            assertTrue(tag < 1e-12, "tags close: " + tag);
        }
    }

    /** The rig: its world, its devices and what its loops hold between two scans. */
    static final class Rig {
        final EventPathWorld w = new EventPathWorld();
        final Closure boundaries = new Closure(w);
        /** The two loops' outputs, as the game's controllers give theirs: slice inputs over the valves' own settings, no edit. */
        private final Map<Long, Double> outputs = new HashMap<>();
        final Map<String, Long> ids = new HashMap<>();
        final VesselGeometry shell = HydroUnit.SIZED.shape(HydroUnit.HP_SEPARATOR).fluidGeometry();
        final double effluent, makeup;
        /** What the compressor takes in, m³/s. */
        final double suction;
        private double volume = Double.NaN;
        private long read;
        private IslandCoordinator.Transported transported;
        private boolean draining;

        Rig() {
            w.coordinator.ports(IslandCoordinator.Ports.both(w.cut, boundaries));
            w.coordinator.controls(graph -> {
                var pipes = new java.util.ArrayList<>(graph.pipes());
                for (int e = 0; e < pipes.size(); e++) {
                    var output = outputs.get(graph.reservoirs().get(pipes.get(e).first()).id());
                    if (output != null && pipes.get(e).control() instanceof FlowControl.ControlValve v) pipes.set(e, pipes.get(e).withControl(retarget(v, output)));
                }
                return outputs.isEmpty() ? graph : new PassiveNetwork(graph.reservoirs(), pipes);
            });
            var run = sheet();
            var sheet = run.streams();
            var out = sheet.get("effluent 4");
            var gas = sheet.get(HydroUnit.TREAT_GAS);
            double[] oil = out.amounts().clone();
            int hydrogen = w.model.components().indexOf("Hydrogen");
            makeup = HydroUnit.MAKEUP_FLOW - (gas.amounts()[hydrogen] - oil[hydrogen]);
            for (int i = 0; i < oil.length; i++) oil[i] = Math.max(0, oil[i] - gas.amounts()[i]);
            oil[hydrogen] = 0;
            effluent = mass(oil);

            pipe(1, Y + 1, 0, EAST, FEED_BORE);
            source("effluent", 0, Y + 1, 0, EAST, new FluidDeviceSpec(1, out.temperature(), out.pressure(), oil).withContents(contents(run.reports().get(HydroUnit.REACTOR).readings())), FEED_BORE);
            valve("effluent valve", 2, Y + 1, 0, EAST, FlowControl.ValveSource.MASS_FLOW, 0, FEED_BORE);
            for (int x = 3; x <= 5; x++) pipe(x, Y + 1, 0, EAST, FEED_BORE);
            pipe(4, Y + 1, 1, NORTH, SMALL_BORE);
            valve("wash valve", 4, Y + 1, 2, NORTH, FlowControl.ValveSource.MASS_FLOW, 0, SMALL_BORE);
            pipe(4, Y + 1, 3, NORTH, SMALL_BORE);
            source("wash", 4, Y + 1, 4, NORTH, pure("Water", 60e5), SMALL_BORE);
            cooler();
            for (int x = 9; x <= 11; x++) pipe(x, Y + 1, 0, EAST, FEED_BORE);
            drum();

            // The gas: up from the drum; the purge east; the compressor north, the make-up into its discharge, and back.
            pipe(12, Y + 4, 0, UP, GAS_BORE);
            pipe(12, Y + 5, 0, UP, GAS_BORE);
            pipe(13, Y + 5, 0, EAST, SMALL_BORE);
            valve("purge valve", 14, Y + 5, 0, EAST, FlowControl.ValveSource.PRESSURE, HydroUnit.SEPARATOR_PRESSURE, SMALL_BORE);
            pipe(15, Y + 5, 0, EAST, SMALL_BORE);
            sink("purge", 16, Y + 5, 0, EAST, 101325, SMALL_BORE);
            pipe(12, Y + 5, -1, NORTH, GAS_BORE);
            suction = suctionVolume(sheet.get(HydroUnit.RECYCLE));
            compressor(suction);
            pipe(12, Y + 5, -4, WEST, GAS_BORE);
            pipe(13, Y + 5, -4, WEST, SMALL_BORE);
            valve("makeup valve", 14, Y + 5, -4, WEST, FlowControl.ValveSource.MASS_FLOW, 0, SMALL_BORE);
            pipe(15, Y + 5, -4, WEST, SMALL_BORE);
            source("makeup", 16, Y + 5, -4, WEST, pure("Hydrogen", 60e5), SMALL_BORE);
            for (int x = 11; x >= 3; x--) pipe(x, Y + 5, -4, WEST, GAS_BORE);
            // It stands for the exchanger, the heater and the reactor: a line narrow enough to take the loop's pressure drop.
            pipe(3, Y + 5, -3, SOUTH, LOOP_BORE);
            for (int y = Y + 5; y > Y; y--) pipe(3, y, -2, DOWN, GAS_BORE);
            pipe(3, Y + 1, -1, SOUTH, GAS_BORE);

            pipe(12, Y, 1, SOUTH, OIL_BORE);
            valve("oil valve", 12, Y, 2, SOUTH, FlowControl.ValveSource.VOLUME_FLOW, 0, OIL_BORE);
            pipe(12, Y, 3, SOUTH, OIL_BORE);
            sink("oil", 12, Y, 4, SOUTH, HydroUnit.FLASH_PRESSURE, OIL_BORE);
            pipe(12, Y - 2, 0, DOWN, SMALL_BORE);
            valve("water shutoff", 12, Y - 2, 1, SOUTH, FlowControl.ValveSource.ON_OFF, 0, SMALL_BORE);
            pipe(12, Y - 2, 2, SOUTH, SMALL_BORE);
            valve("water valve", 12, Y - 2, 3, SOUTH, FlowControl.ValveSource.MASS_FLOW, 1.5 * mass("Water", HydroUnit.WASH_FLOW), SMALL_BORE);
            pipe(12, Y - 2, 4, SOUTH, SMALL_BORE);
            sink("water", 12, Y - 2, 5, SOUTH, 101325, SMALL_BORE);
        }

        /** The settled sheet's streams, as the mod stores them. */
        private FlowsheetRun sheet() {
            try {
                var body = SheetBody.unpack(HydroUnit.simulatorCase());
                var stored = SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), w.model);
                assertNotNull(stored, "the stored case reads");
                return stored.run();
            } catch (SheetBody.Refused damaged) {
                throw new AssertionError(damaged);
            }
        }

        /** What the reactor leaves in the oil by the sheet's own readings, kg/kg of oil, on its two large cuts alike (a stored sheet's streams keep no tags). */
        private static Map<String, Map<String, Double>> contents(Map<String, Double> readings) {
            double sulfur = readings.get(TrickleBedUnit.SULFUR_OUT), nitrogen = readings.get(TrickleBedUnit.NITROGEN_OUT);
            System.out.printf(Locale.ROOT, "HYDRO_LOOP the oil's sulfur %.4f and nitrogen %.4f mg/kg%n", sulfur * 1e6, nitrogen * 1e6);
            return Map.of("sulfur", Map.of("crude_pc04", sulfur, "crude_pc05", sulfur), "nitrogen", Map.of("crude_pc04", nitrogen, "crude_pc05", nitrogen));
        }

        private double suctionVolume(FlowStream s) {
            return w.model.flashTP(s.temperature(), s.pressure(), s.amounts(), () -> {
            }).volume();
        }

        double mass(double[] moles) {
            double kg = 0;
            for (int i = 0; i < moles.length; i++) kg += moles[i] * w.model.molecularWeights()[i];
            return kg;
        }

        double mass(String component, double moles) {
            return moles * w.model.molecularWeights()[w.model.components().indexOf(component)];
        }

        private FluidDeviceSpec pure(String component, double pressure) {
            double[] n = new double[w.model.components().size()];
            n[w.model.components().indexOf(component)] = 1;
            return new FluidDeviceSpec(1, HydroUnit.SUPPLY_TEMPERATURE, pressure, n);
        }

        private void pipe(int x, int y, int z, PhysicalFluidTopology.Direction facing, double bore) {
            w.place(x, y, z, Kind.PIPE, facing, bore);
        }

        private void source(String name, int x, int y, int z, PhysicalFluidTopology.Direction facing, FluidDeviceSpec spec, double bore) {
            ids.put(name, w.place(x, y, z, Kind.GENERATOR, facing, spec, bore));
        }

        private void sink(String name, int x, int y, int z, PhysicalFluidTopology.Direction facing, double pressure, double bore) {
            ids.put(name, w.place(x, y, z, Kind.VOID, facing, pure("Nitrogen", pressure), bore));
        }

        private void valve(String name, int x, int y, int z, PhysicalFluidTopology.Direction facing, FlowControl.ValveSource source, double target, double bore) {
            ids.put(name, w.place(x, y, z, Kind.VALVE, facing, new FlowControl.ControlValve(source, target, new UUID(30, ids.size()), 1), null, bore));
        }

        /** The frame as its structure registers it, stopped, at the speed that moves the set flow; the pressure ratio is a frame's 3. */
        private void compressor(double flow) {
            var in = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 12, Y + 5, -2);
            var out = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 12, Y + 5, -3);
            var ports = List.of(new PhysicalFluidTopology.Port(in, SOUTH, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.SUCTION),
                    new PhysicalFluidTopology.Port(out, NORTH, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.DISCHARGE));
            long id = w.ledger.nextIdentity();
            var device = PhysicalFluidTopology.Device.builder(id, in, Kind.COMPRESSOR, NORTH, new PipeResistance.Geometry(1, GAS_BORE, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0),
                    new FlowControl.Compressor(flow, 3, false)).ports(ports).build();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(device, FluidDeviceSpec.nitrogen(w.catalog), 0))), id + 1, null);
            ids.put("compressor", id);
        }

        private void cooler() {
            var side = HeatSides.of(HydroUnit.SIZED.shape(HydroUnit.EFFLUENT_COOLER)).getFirst();
            var in = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 6, Y + 1, 0);
            var out = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 8, Y + 1, 0);
            var ports = List.of(new PhysicalFluidTopology.Port(in, WEST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                    new PhysicalFluidTopology.Port(out, EAST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.OUTLET));
            long id = w.ledger.nextIdentity();
            var device = PhysicalFluidTopology.Device.builder(id, in, Kind.HEAT_SIDE, NORTH, side.passage(), new FlowControl.Passive()).ports(ports)
                    .heat(new HeatUnit(HeatSides.Unit.AIR_COOLER, HeatSides.Side.PROCESS, side.area(), 0)
                            .withControl(new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, HydroUnit.SEPARATOR_TEMPERATURE, 0, 1))).build();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(device, FluidDeviceSpec.nitrogen(w.catalog), 0))), id + 1, null);
            ids.put("cooler", id);
        }

        /** The cold separator, its nozzles at their heights on the built drum. A vessel is built holding air at 1 atm, whatever its facts state. */
        private void drum() {
            var node = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 12, Y, 0);
            var ports = List.of(new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM, 12, Y + 1, 0), WEST, PassiveNetwork.PhasePort.BULK),
                    new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM, 12, Y + 3, 0), UP, PassiveNetwork.PhasePort.VAPOR),
                    new PhysicalFluidTopology.Port(node, SOUTH, PassiveNetwork.PhasePort.BOOT_HC),
                    new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM, 12, Y - 1, 0), DOWN, PassiveNetwork.PhasePort.BOOT_WATER));
            long id = w.ledger.nextIdentity();
            var device = PhysicalFluidTopology.Device.builder(id, node, Kind.RESERVOIR, NORTH, new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive())
                    .ports(ports).build();
            var spec = new FluidDeviceSpec(shell.capacity(), 298.15, 101325, FluidDeviceSpec.nitrogen(w.catalog).composition(), SlurryFeed.NONE, shell.height(), false,
                    shell, null);
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(device, spec, 0))), id + 1, null);
            ids.put("drum", id);
        }

        IslandCoordinator.Snapshot island(String name) {
            return w.onWorld(w.coordinator.presentation(w.registry.owner(ids.get(name))));
        }

        PassiveNetwork.Reservoir node(String name) {
            long id = ids.get(name);
            return island(name).graph().reservoirs().stream().filter(n -> n.id() == id).findFirst().orElseThrow();
        }

        /** The drum's liquid, m³, and its water. */
        double liquid() {
            var s = node("drum").state();
            return TestPhases.liquidVolume(s) + TestPhases.waterVolume(s);
        }

        /** The drum's water, mol. */
        double water() {
            return node("drum").inventory().moles()[w.model.components().indexOf("Water")];
        }

        double level() {
            return shell.heightAt(liquid()) / shell.height();
        }

        double boot() {
            double water = TestPhases.waterVolume(node("drum").state());
            return water == 0 ? 0 : (shell.heightAt(water) + shell.bootDepth()) / shell.bootDepth();
        }

        private static FlowControl.ControlValve retarget(FlowControl.ControlValve v, double target) {
            boolean volumetric = v.source() == FlowControl.ValveSource.VOLUME_FLOW;
            return new FlowControl.ControlValve(v.source(), v.targetPressure(), volumetric ? v.massTarget() : target, volumetric ? target : v.volumeTarget(), v.sensor(), v.revision());
        }

        /** A player's setting of a metered valve. */
        void set(String name, double target) {
            control(name, retarget((FlowControl.ControlValve) w.registry.registrations().get(ids.get(name)).device().control(), target));
        }

        private void control(String name, FlowControl next) {
            long id = ids.get(name);
            var r = w.registry.registrations().get(id);
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(r.device().withControl(next), r.spec(), r.revision() + 1))), w.ledger.nextIdentity(), null);
        }

        void compress(boolean on) {
            control("compressor", ((FlowControl.Compressor) w.registry.registrations().get(ids.get("compressor")).device().control()).withEnabled(on));
        }

        void makeup(double moles) {
            set("makeup valve", mass("Hydrogen", moles));
        }

        void oil(boolean on) {
            set("effluent valve", on ? effluent : 0);
        }

        double pressure() {
            return node("drum").state().pressure();
        }

        /** The plan's start: hydrogen to 95 % of the set, the compressor, the make-up at its set, then the wash water and the oil. */
        void start() {
            run(CADENCE);
            makeup(200);
            while (pressure() < .95 * HydroUnit.SEPARATOR_PRESSURE) {
                run(CADENCE);
                assertTrue(w.held.isEmpty() && w.ledger.onlineTick() < 20_000, () -> "the loop fills: " + pressure() + " Pa at " + w.ledger.onlineTick() + ", " + w.held);
            }
            compress(true);
            makeup(makeup);
            run(3 * CADENCE);
            set("wash valve", mass("Water", HydroUnit.WASH_FLOW));
            oil(true);
        }

        /** The two loops as the game's controllers run them each cadence: the oil's level balance ({@link InventoryControl}, as {@code HoldLaws.level}), the boot's on/off rule. */
        void scan() {
            if (w.registry.owner(ids.get("drum")) == null || node("drum").empty()) return;
            var tick = island("drum").clock().committedTick();
            if (tick != read) {
                double now = liquid(), previous = volume, elapsed = Double.isNaN(previous) ? 0 : (tick - read) / 20.0;
                var booked = w.coordinator.transported(w.registry.owner(ids.get("oil valve")), ids.get("oil valve")).orElse(null);
                double mean = booked != null && booked.continues(transported) && elapsed > 0 ? Math.max(0, (booked.volume() - transported.volume()) / elapsed) : 0;
                outputs.put(ids.get("oil valve"), InventoryControl.target(now, shell.volumeAt(LEVEL * shell.height()), mean, previous, elapsed, InventoryControl.horizon(CADENCE / 20.0, elapsed, Double.NaN), true));
                volume = now;
                read = tick;
                transported = booked;
            }
            if (boot() > 1.02 * BOOT) draining = true;
            else if (boot() < .98 * BOOT) draining = false;
            outputs.put(ids.get("water shutoff"), draining ? 1.0 : 0.0);
        }

        void run(int ticks) {
            for (long end = w.ledger.onlineTick() + ticks; w.ledger.onlineTick() < end; ) {
                if (w.ledger.onlineTick() % CADENCE == 0) scan();
                w.tick();
            }
        }
    }

    /** The flow of {@code name}'s own connection over its island's last step, mol/s by compound; positive the way it is built. */
    private static double[] flow(Rig rig, String name) {
        var s = rig.w.coordinator.presentation(rig.w.registry.owner(rig.ids.get(name)));
        var last = s.lastResult().orElseThrow();
        var graph = last.graph();
        double[] out = new double[rig.w.model.components().size()];
        var own = rig.w.coordinator.model(rig.w.registry.owner(rig.ids.get(name))).components();
        for (var pipe : graph.pipes()) {
            boolean device = !(pipe.control() instanceof FlowControl.Passive) || pipe.heat() != null;
            if (!device || graph.reservoirs().get(pipe.first()).id() != rig.ids.get(name)) continue;
            for (var moved : last.pipeTransfers())
                if (moved.pipeId() == pipe.id())
                    for (int phase = 0; phase < 3; phase++)
                        for (int c = 0; c < own.size(); c++)
                            out[rig.w.model.components().indexOf(own.get(c))] += (moved.forward().phaseMoles()[phase][c] - moved.reverse().phaseMoles()[phase][c]) / last.advancedSeconds();
        }
        return out;
    }

    private static double total(double[] n) {
        return Arrays.stream(n).sum();
    }

    static String line(Rig rig, String label) {
        var recycle = flow(rig, "compressor");
        var purge = flow(rig, "purge valve");
        var oil = flow(rig, "oil valve");
        int h = rig.w.model.components().indexOf("Hydrogen"), w = rig.w.model.components().indexOf("Water");
        return String.format(Locale.ROOT, "HYDRO_LOOP %-9s t=%d P=%.4f bar T=%.2f level=%.4f boot=%.4f recycle=%.2f (H2 %.5f) purge=%.3f oil=%.2f (H2 %.3f, water %.4f) water=%.2f mol/s held=%d", label,
                rig.w.ledger.onlineTick(), rig.pressure() / 1e5, rig.node("drum").state().temperature(), rig.level(), rig.boot(), total(recycle), recycle[h] / total(recycle), total(purge), total(oil), oil[h], oil[w],
                total(flow(rig, "water valve")), rig.w.held.size());
    }

    /** The held levels and pressure at one report: within 2 % of 47 bar and 10 % of the two sets; the boot's on/off rule swings by 2 % and a cadence's flow. */
    private static void holds(Rig rig, String label) {
        assertTrue(rig.w.held.isEmpty(), () -> label + ": no held island: " + rig.w.held);
        assertEquals(HydroUnit.SEPARATOR_PRESSURE, rig.pressure(), .02 * HydroUnit.SEPARATOR_PRESSURE, () -> label + ": the drum's pressure\n" + line(rig, label));
        assertEquals(LEVEL, rig.level(), .1 * LEVEL, () -> label + ": the oil's level\n" + line(rig, label));
        assertEquals(BOOT, rig.boot(), .1 * BOOT, () -> label + ": the boot's water\n" + line(rig, label));
    }

    /** Gas, oil and water each leave by their own nozzle, and the recycle is hydrogen. */
    private static void separates(Rig rig) {
        long drum = rig.ids.get("drum");
        int water = rig.w.model.components().indexOf("Water");
        var last = rig.w.coordinator.presentation(rig.w.registry.owner(drum)).lastResult().orElseThrow();
        var own = rig.w.coordinator.model(rig.w.registry.owner(drum)).components();
        for (var pipe : last.graph().pipes()) {
            if (last.graph().reservoirs().get(pipe.first()).id() != drum) continue;
            var moved = last.pipeTransfers().stream().filter(t -> t.pipeId() == pipe.id()).findFirst().orElseThrow().forward().phaseMoles();
            double liquid = total(moved[0]) + total(moved[1]), gas = total(moved[2]), wet = moved[0][own.indexOf("Water")] + moved[1][own.indexOf("Water")];
            switch (pipe.firstPort()) {
                case VAPOR -> assertTrue(gas > 0 && liquid == 0, "the gas nozzle: " + gas + " mol gas, " + liquid + " mol liquid");
                case BOOT_HC -> assertTrue(liquid > 0 && gas == 0 && wet < .01 * liquid, "the oil nozzle: " + liquid + " mol liquid, " + wet + " water, " + gas + " gas");
                case BOOT_WATER -> assertTrue(gas == 0 && wet >= .99 * liquid, "the boot's drain: " + liquid + " mol liquid, " + wet + " water, " + gas + " gas");
                default -> throw new AssertionError("an outlet on " + pipe.firstPort());
            }
        }
        var recycle = flow(rig, "compressor");
        assertTrue(recycle[rig.w.model.components().indexOf("Hydrogen")] > .95 * total(recycle), "the recycle's hydrogen");
        // the compressor moves the sheet's volume of the gas this drum holds: colder and purer than the sheet's, it is more moles
        var gas = rig.node("drum").state();
        double moved = rig.suction * total(gas.vaporAmounts()) / gas.vaporVolume();
        assertEquals(moved, total(recycle), .03 * moved, "the recycle");
        assertTrue(total(flow(rig, "oil valve")) > 0 && flow(rig, "oil valve")[water] < 1, "the oil runs");
    }

    /** What left at {@code name} since {@code before}, mol/s over the two minutes run, of one compound or (below 0) of all. */
    private static double left(Rig rig, Map<String, double[]> before, String name, int compound) {
        double[] was = before.get(name), now = rig.boundaries.at.get(rig.ids.get(name));
        return (compound < 0 ? total(was) - total(now) : was[compound] - now[compound]) / (4 * REPORT / 20.0);
    }

    /** Runs whole reports until the drum's temperature stands: a loop that cools at one pressure still takes hydrogen in. */
    private static void rest(Rig rig) {
        double was = Double.NaN;
        for (int k = 0; k < 30; k++) {
            double now = rig.node("drum").state().temperature();
            if (Math.abs(now - was) < .03) return;
            was = now;
            rig.run(REPORT);
        }
        throw new AssertionError("the drum's temperature still moves\n" + line(rig, "steady"));
    }

    /**
     * Two minutes of the loop at rest, its hydrogen counted at the boundaries. No reactor burns any here (the make-up is the sheet's less
     * that): what the oil and the water do not take up leaves by the purge. The wash water leaves or stands in the drum: its drain opens for some
     * 30 s of every 45, so the two minutes may start on a full boot and end on an empty one.
     */
    private static void balance(Rig rig) {
        var before = new HashMap<String, double[]>();
        for (var name : List.of("purge", "water", "oil", "makeup")) before.put(name, rig.boundaries.at.get(rig.ids.get(name)).clone());
        double stood = rig.water();
        rig.run(4 * REPORT);
        holds(rig, "steady");
        int hydrogen = rig.w.model.components().indexOf("Hydrogen");
        double given = -left(rig, before, "makeup", hydrogen), dissolved = left(rig, before, "oil", hydrogen) + left(rig, before, "water", hydrogen);
        double purge = left(rig, before, "purge", hydrogen), water = left(rig, before, "water", -1), rise = (rig.water() - stood) / (4 * REPORT / 20.0);
        System.out.printf(Locale.ROOT, "HYDRO_LOOP mean hydrogen: make-up %.3f, purge %.3f, with the oil and the water %.3f; purge in all %.3f, water %.3f and %.3f more in the drum mol/s%n", given, purge, dissolved, left(rig, before, "purge", -1), water, rise);
        assertEquals(rig.makeup, given, .01 * rig.makeup, "the make-up at its set");
        assertEquals(given - dissolved, purge, .03 * (given - dissolved), "the purge's hydrogen");
        assertEquals(HydroUnit.WASH_FLOW, water + rise, .03 * HydroUnit.WASH_FLOW, "the wash water comes out of the boot or stands in it");
    }

    /** Runs whole reports until three in a row hold, at most {@code reports}. */
    private static void settle(Rig rig, String label, int reports) {
        for (int k = 0, good = 0; k < reports && good < 3; k++) {
            rig.run(REPORT);
            assertTrue(rig.w.held.isEmpty(), () -> label + ": no held island: " + rig.w.held);
            System.out.println(line(rig, label));
            good = Math.abs(rig.pressure() / HydroUnit.SEPARATOR_PRESSURE - 1) < .02 && Math.abs(rig.level() / LEVEL - 1) < .1 && Math.abs(rig.boot() / BOOT - 1) < .1 ? good + 1 : 0;
        }
        holds(rig, label);
    }

    @Test
    void theLoopHoldsItsPressureAndLevelsAndComesBack() {
        var rig = new Rig();
        rig.start();
        settle(rig, "steady", 30);
        separates(rig);
        rest(rig);
        balance(rig);

        // Upset 1: no oil for 30 s, and back. The line's fittings, sized on oil, fill with hydrogen: with what their volume takes, not
        // with their mass, which was 12 of the drum's 47 bar (HYDROPROCESSING_REVIEW.md, fault 9).
        rig.oil(false);
        rig.run(600);
        System.out.println(line(rig, "no oil"));
        assertEquals(HydroUnit.SEPARATOR_PRESSURE, rig.pressure(), .01 * HydroUnit.SEPARATOR_PRESSURE, () -> "the drum without its oil\n" + line(rig, "no oil"));
        rig.oil(true);
        settle(rig, "oil back", 40);

        // Upset 2: half the make-up, less than what the oil dissolves and the purge needs, and back.
        rig.makeup(rig.makeup / 2);
        for (int k = 0; k < 6; k++) {
            rig.run(REPORT);
            System.out.println(line(rig, "half H2"));
        }
        rig.makeup(rig.makeup);
        settle(rig, "H2 back", 30);
        separates(rig);
        rig.boundaries.check();
    }
}
