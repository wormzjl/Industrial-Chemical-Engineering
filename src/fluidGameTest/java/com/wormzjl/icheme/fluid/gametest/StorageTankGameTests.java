package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.StartingCharge;
import com.wormzjl.icheme.runtime.fluid.StorageUnit;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A storage tank as a player builds it (batch 2026-12-25-amine-absorption, {@code STORAGE_CUT_PLAN.md}): a 4 m tank placed holding 10 t of water, a line
 * on each of its two inlets and its two bottom outlets. Every pipe meets its nozzle as the player sees it; the placed blocks are one unit with its
 * charge; water at 3 bar runs in and the outlets run to the open air, no two of the four lines in one network; and the tank leaves with its lines. The
 * test removes everything it placed.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class StorageTankGameTests {
    private static final double WATER = .0180153, CHARGE = 10_000;

    private StorageTankGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 4000, batch = "storage-tank")
    public static void aTankTakesALineOnEachOfItsNozzles(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper);
        var world = plant.world;
        String[] failure = {null};
        Vessel[] tank = {null};
        long[] id = {0};
        double[] began = {0};
        var joins = new ArrayList<ShapeRasterizer.Port>();
        var lines = new ArrayList<List<BlockPos>>();
        try {
            plant.hold();
            var shape = EquipmentShape.storage(EquipmentShape.Kind.TANK, 4, 4, EquipmentShape.Heading.NORTH, 0);
            tank[0] = plant.place(shape, null, new StartingCharge(Map.of("Water", CHARGE / WATER), 298.15), 0, 0, 0);
            var water = FluidDeviceSpec.water(MaterialRuntime.active()).composition();
            for (var port : ShapeRasterizer.ports(shape)) {
                var role = shape.nozzles().get(port.nozzle()).role();
                if (role != Role.FEED && role != Role.LIQUID_OUTLET) continue;
                joins.add(port);
                var out = Direction.fromDelta(port.dx(), port.dy(), port.dz());
                var first = PlantBuilder.front(tank[0], port);
                var line = List.of(first, first.relative(out), first.relative(out, 2));
                for (var at : line) plant.pipe(at);
                lines.add(line);
                var end = first.relative(out, 3);
                plant.level.setBlock(end, (role == Role.FEED ? ModBlocks.FLUID_GENERATOR : ModBlocks.FLUID_VOID).get().defaultBlockState(), Block.UPDATE_ALL);
                plant.devices.add(end);
                TankCharge.run(world, LevelLoopGameTests.id(plant, end), new FluidDeviceSpec(1, 298.15, role == Role.FEED ? 300_000 : 101_325, water));
            }
            if (joins.size() != 4) failure[0] = joins.size() + " nozzles for lines on a 4 m tank, for 4";
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("storage_tank setup failed", e);
            failure[0] = "build: " + e;
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    for (var port : joins) helper.assertTrue(plant.joined(tank[0], port) == null, "Waiting for a pipe to meet the tank: " + plant.joined(tank[0], port));
                    var host = InstrumentHosts.at(plant.level, tank[0].controller());
                    helper.assertTrue(host != null && unit(plant, host.identity()) != null, "Waiting for the tank's unit");
                    id[0] = host.identity();
                    began[0] = mass(unit(plant, id[0]));
                })
                .thenExecute(() -> {
                    if (failure[0] == null && !(began[0] > .5 * CHARGE)) failure[0] = "the tank holds " + began[0] + " kg of its " + CHARGE;
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    for (var line : lines) {
                        double flow = flow(plant, line.get(1));
                        helper.assertTrue(Math.abs(flow) > .1, "Waiting for a line to flow: " + flow + " kg/s at " + line.get(1).toShortString() + ", " + world.view(LevelLoopGameTests.id(plant, line.get(1))).status());
                    }
                    helper.assertTrue(Math.abs(mass(unit(plant, id[0])) - began[0]) > 10, "Waiting for the contents to move: " + mass(unit(plant, id[0])) + " kg");
                })
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    var ends = lines.stream().map(l -> LevelLoopGameTests.id(plant, l.getFirst())).toList();
                    for (var island : world.diagnosticSnapshots()) {
                        if (island.graph().reservoirs().stream().filter(r -> ends.contains(r.id())).count() > 1) failure[0] = "two of the tank's lines stand in one network";
                        if (island.status().startsWith("HELD")) failure[0] = "held: " + island.status();
                    }
                    IChemE.LOGGER.info("storage_tank began={} kg now={} kg flows={}", began[0], mass(unit(plant, id[0])), lines.stream().map(l -> flow(plant, l.get(1))).toList());
                })
                .thenExecute(plant::remove)
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the tank and its lines to leave"))
                .thenWaitUntil(() -> helper.assertTrue(failure[0] != null || unit(plant, id[0]) == null, "Waiting for the tank's unit to leave with its contents"))
                .thenExecute(() -> {
                    plant.release();
                    if (failure[0] != null) helper.fail(failure[0]);
                }).thenSucceed();
    }

    private static StorageUnit unit(PlantBuilder plant, long id) {
        return plant.world.capture().world().storages().get(id);
    }

    private static double mass(StorageUnit unit) {
        double n = 0;
        for (double x : unit.contents().account().moles()) n += x;
        return n * WATER;
    }

    private static double flow(PlantBuilder plant, BlockPos at) {
        var reading = plant.world.instrumentPipeReading(LevelLoopGameTests.id(plant, at));
        return reading == null ? 0 : reading.massFlow();
    }
}
