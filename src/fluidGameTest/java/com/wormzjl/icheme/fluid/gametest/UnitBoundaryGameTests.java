package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.UnitBoundary;
import com.wormzjl.icheme.runtime.fluid.StartingCharge;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A check valve as a unit boundary in the world (batch 2026-12-25-amine-absorption, {@code CHECK_VALVE_CUT_PLAN.md} section 16): a drum, an in-line pump, a check valve and a
 * second drum. As it is fitted the valve stands in one network; marked, its two sides are two networks and the pump's flow passes both; the mark taken off, it passes its stock on
 * and the two are one again with nothing lost; marked once more, it leaves with its line. The test removes everything it placed.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class UnitBoundaryGameTests {
    private static final double WATER = .0180153, PUMPED = .0005, FLOW = .4985;
    /** Fifteen cycles of the valve, online ticks. */
    private static final long RUN = 1500;

    private UnitBoundaryGameTests() {}

    /** What the run knows: its plant's cells and identities, and the first thing that went wrong. */
    private static final class State {
        Vessel first, second;
        BlockPos pump, valve, before, behind;
        long firstId, secondId, valveId, since = -1;
        double began;
        String failure;
    }

    @GameTest(template = "empty", timeoutTicks = 14000, batch = "unit-boundary")
    public static void aMarkedCheckValvePartsItsLineAndJoinsItAgain(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper);
        var world = plant.world;
        var s = new State();
        try {
            build(plant, s);
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("unit_boundary setup failed", e);
            s.failure = "build: " + e;
        }
        var run = helper.startSequence();
        until(helper, s, run, "the drums, the pump and the valve", () -> {
            var a = InstrumentHosts.at(plant.level, s.first.controller());
            var b = InstrumentHosts.at(plant.level, s.second.controller());
            if (a == null || b == null || plant.joined(s.first, Role.LIQUID_OUTLET) != null || plant.joined(s.second, Role.SIDE) != null) return false;
            s.firstId = a.identity();
            s.secondId = b.identity();
            return world.committedDevice(s.valveId).map(d -> d.cutoff() == PhysicalFluidTopology.Cutoff.CHECK).orElse(false) && world.view(s.firstId).state() != null && world.view(s.secondId).state() != null;
        });
        until(helper, s, run, "the plain line to flow", () -> flows(plant, s));
        step(s, run, () -> {
            if (!one(plant, s)) s.failure = "a check valve that is no unit boundary parts its line";
            s.began = held(plant, s);
            if (world.unitBoundary(s.valveId, true) == null) s.failure = "the mark was not taken";
        });
        until(helper, s, run, "the marked line to run " + RUN + " ticks", () -> {
            if (one(plant, s) || !flows(plant, s)) return false;
            if (s.since < 0) s.since = world.onlineTick();
            return world.onlineTick() >= s.since + RUN;
        });
        step(s, run, () -> {
            var shown = world.checks().shown(s.valveId);
            double in = flow(plant, s.before), out = flow(plant, s.behind);
            IChemE.LOGGER.info("unit_boundary marked in={} out={} kg/s stock={} kg settled={} law={}", in, out, shown.kilograms(), shown.settled(), world.checks().law(s.valveId));
            if (Math.abs(in - FLOW) > .03 || Math.abs(out - FLOW) > .03) s.failure = "the marked line passes " + in + " and " + out + " kg/s, for " + FLOW;
            else if (!(shown.kilograms() > 1) || !shown.settled()) s.failure = "the valve holds " + shown.kilograms() + " kg, settled " + shown.settled();
            else if (world.unitBoundary(s.valveId, false) == null) s.failure = "the mark was not taken off";
        });
        until(helper, s, run, "the valve to join its two sides", () -> boundary(plant, s) == UnitBoundary.NONE && one(plant, s) && flows(plant, s));
        step(s, run, () -> {
            double now = held(plant, s), left = world.checks().shown(s.valveId).kilograms();
            IChemE.LOGGER.info("unit_boundary joined: the drums held {} kg and hold {} kg, the valve {} kg", s.began, now, left);
            if (left > 1e-6) s.failure = "the joined valve still holds " + left + " kg";
            else if (Math.abs(now - s.began) > 1) s.failure = "the drums held " + s.began + " kg and hold " + now;
            else if (world.unitBoundary(s.valveId, true) == null) s.failure = "the second mark was not taken";
        });
        until(helper, s, run, "the line marked again to flow", () -> !one(plant, s) && flows(plant, s));
        run.thenExecute(plant::remove)
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the drums and their line to leave"))
                .thenWaitUntil(() -> helper.assertTrue(s.failure != null || !world.capture().world().checks().containsKey(s.valveId), "Waiting for the valve's stock to leave with it"))
                .thenExecute(() -> {
                    plant.release();
                    if (s.failure != null) helper.fail(s.failure);
                }).thenSucceed();
    }

    private static void build(PlantBuilder plant, State s) {
        plant.hold();
        var shape = EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 2);
        s.first = plant.place(shape, null, new StartingCharge(Map.of("Water", 3000 / WATER, "Nitrogen", 360.), 298.15), 0, 6, 0);
        s.second = plant.place(shape, null, new StartingCharge(Map.of("Water", 1000 / WATER, "Nitrogen", 260.), 298.15), 14, 6, 0);
        var line = plant.route(PlantBuilder.front(s.first, Role.LIQUID_OUTLET), PlantBuilder.front(s.second, Role.SIDE));
        // The pump on the first level straight pipe with room for its power above it, the check valve on the next one that leaves a plain pipe on either side.
        int pump = -1, valve = -1;
        for (int i = 1; i < line.size() - 1 && valve < 0; i++) {
            if (!PlantBuilder.straight(line, i) || line.get(i).getY() != line.get(i - 1).getY()) continue;
            if (pump < 0) {
                if (plant.level.getBlockState(line.get(i).above()).isAir()) pump = i;
            } else if (i >= pump + 2 && i + 2 < line.size()) valve = i;
        }
        if (valve < 0) throw new IllegalStateException("No room for the pump and the valve on " + line);
        s.pump = line.get(pump);
        s.valve = line.get(valve);
        s.before = line.get(valve - 1);
        s.behind = line.get(valve + 1);
        s.valveId = LevelLoopGameTests.id(plant, s.valve);
        plant.installCheck(s.valve, towards(line, valve));
        // The pump as its item installs it, with its own set flow and power beside it.
        var level = plant.level;
        var out = towards(line, pump);
        long id = LevelLoopGameTests.id(plant, s.pump);
        var state = level.getBlockState(s.pump).setValue(FluidDeviceBlock.FACING, out).setValue(FluidDeviceBlock.FITTING, FluidDeviceBlock.Fitting.PUMP);
        level.setBlock(s.pump, FluidDeviceBlock.connectedState(state, level, s.pump), Block.UPDATE_ALL);
        if (!plant.world.installPipeMover(id, PhysicalFluidTopology.Direction.valueOf(out.name()), TopologyCompiler.Kind.PUMP)) throw new IllegalStateException("The pipe at " + s.pump.toShortString() + " takes no pump");
        if (level.getBlockEntity(s.pump) instanceof FluidDeviceBlockEntity entity) entity.refreshGeometry(entity.bore(), true);
        var old = plant.world.registrations().get(id);
        plant.world.edit(id, old.revision(), old.device().withControl(new FlowControl.Pump(PUMPED, 300_000, true)), old.spec());
        plant.devices.add(FluidPumpStartupGameTests.powerInlineMover(level, s.pump));
    }

    private static Direction towards(List<BlockPos> line, int i) {
        var d = line.get(i + 1).subtract(line.get(i));
        return Direction.fromDelta(d.getX(), d.getY(), d.getZ());
    }

    /** Waits for {@code done}, unless the run already failed; a held network of the line's fails it. */
    private static void until(GameTestHelper helper, State s, GameTestSequence run, String what, java.util.function.BooleanSupplier done) {
        run.thenWaitUntil(() -> {
            if (s.failure == null) helper.assertTrue(done.getAsBoolean(), "Waiting for " + what);
        });
    }

    private static void step(State s, GameTestSequence run, Runnable body) {
        run.thenExecute(() -> {
            if (s.failure == null) body.run();
        });
    }

    private static UnitBoundary boundary(PlantBuilder plant, State s) {
        return plant.world.committedDevice(s.valveId).map(PhysicalFluidTopology.Device::unitBoundary).orElse(null);
    }

    /** Whether the pipes before and behind the valve stand in one network. */
    private static boolean one(PlantBuilder plant, State s) {
        var a = plant.world.islandOf(LevelLoopGameTests.id(plant, s.before));
        return a != null && a.equals(plant.world.islandOf(LevelLoopGameTests.id(plant, s.behind)));
    }

    private static boolean flows(PlantBuilder plant, State s) {
        for (long id : new long[] {s.firstId, s.secondId}) if (plant.world.view(id).status().startsWith("HELD")) {
            s.failure = "held: " + plant.world.view(id).status();
            return true;
        }
        return flow(plant, s.before) > .9 * FLOW && flow(plant, s.behind) > .9 * FLOW;
    }

    private static double flow(PlantBuilder plant, BlockPos at) {
        var reading = plant.world.instrumentPipeReading(LevelLoopGameTests.id(plant, at));
        return reading == null ? 0 : Math.abs(reading.massFlow());
    }

    /** What the two drums hold, kg. */
    private static double held(PlantBuilder plant, State s) {
        return plant.world.view(s.firstId).state().mass() + plant.world.view(s.secondId).state().mass();
    }
}
