package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.runtime.assembly.AssemblyStore;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.assembly.AssemblyReport.State;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Assembly validation in a world (batch 2026-10-26-multi-machine-framework, plan sections 6 and 7, gate W5): a column
 * plant built as its design asks validates complete; a removed pipe reverts the report; a pipe added at an open end keeps a
 * partial one; a reload keeps a complete report without a walk; a dropped store rebuilds with one walk per column. Each
 * test removes what it placed, its result held until the cleanup is done, so a failure leaves nothing registered.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class AssemblyGameTests {
    private AssemblyGameTests() {}

    /**
     * Removes the GameTest framework's start controls from a review world: the command block ({@code test runclosest}) and
     * its button that {@code GameTestInfo.prepareTestStructure} sets beside the structure block, at (1, 0, -1) and (1, 0, -2)
     * in the test's frame. A hand-test world opens in a client that has no {@code /test} command, so they do nothing
     * there, and where they could run they would rebuild the test over the plant. The button first, so it drops nothing.
     */
    static void clearStartControls(GameTestHelper helper) {
        var level = helper.getLevel();
        var button = helper.absolutePos(new BlockPos(1, 0, -2));
        if (level.getBlockState(button).is(net.minecraft.world.level.block.Blocks.STONE_BUTTON))
            level.setBlock(button, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        var command = helper.absolutePos(new BlockPos(1, 0, -1));
        if (level.getBlockState(command).is(net.minecraft.world.level.block.Blocks.COMMAND_BLOCK))
            level.setBlock(command, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /** A {@link PlantBuilder} at the test's default place: a base at (8, 4, 18) of its frame, its box round it. */
    static PlantBuilder plant(GameTestHelper helper) {
        return plant(helper, helper.absolutePos(new BlockPos(8, 4, 18)), new BlockPos(-8, -3, -18), new BlockPos(32, 22, 14));
    }

    /** A {@link PlantBuilder} in the test's level from {@code base}, its pipes kept inside the box from {@code base + below} to {@code base + above}. */
    static PlantBuilder plant(GameTestHelper helper, BlockPos base, BlockPos below, BlockPos above) {
        return new PlantBuilder(helper.getLevel(), base, below, above);
    }

    /** A step of a test on its plant: it records a failure in {@code failure[0]}. */
    @FunctionalInterface
    private interface Step {
        void run(PlantBuilder plant, String[] failure);
    }

    /**
     * Builds a plant, waits for its valves, runs {@code steps} 20 ticks apart (each only while none failed), then removes
     * the plant and waits for it to leave; only then does the test pass or fail.
     */
    private static void withPlant(GameTestHelper helper, boolean offgasTank, Step... steps) {
        withPlant(helper, plant -> plant.build(offgasTank), steps);
    }

    /** {@link #withPlant} with the plant built by {@code build}. */
    private static void withPlant(GameTestHelper helper, java.util.function.Consumer<PlantBuilder> build, Step... steps) {
        var plant = plant(helper);
        String[] failure = {null};
        var sequence = helper.startSequence();
        try {
            build.accept(plant);
            sequence = sequence.thenWaitUntil(() -> helper.assertTrue(plant.valvesInstalled(), "Waiting for the valves"));
            for (int i = 0; i < steps.length; i++) {
                var step = steps[i];
                if (i > 0) sequence = sequence.thenIdle(20);
                sequence = sequence.thenExecute(() -> {
                    if (failure[0] != null) return;
                    try {
                        step.run(plant, failure);
                    } catch (RuntimeException e) {
                        failure[0] = e.toString();
                    }
                });
            }
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            com.wormzjl.icheme.IChemE.LOGGER.error("assembly_gametest build failed", e);
        }
        sequence.thenExecute(plant::remove).thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the plant to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (failure[0] != null) helper.fail(failure[0]);
                }).thenSucceed();
    }

    /** Validates the plant's column; a report that is not complete is a failure. */
    private static void complete(PlantBuilder plant, String[] failure) {
        var entry = AssemblyService.validate(plant.level, plant.controller());
        if (entry == null || entry.status() != AssemblyStore.Status.COMPLETE) failure[0] = "not complete: " + plant.faults();
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "assembly-complete")
    public static void aPlantBuiltAsDesignedValidatesComplete(GameTestHelper helper) {
        withPlant(helper, true, (plant, failure) -> {
            complete(plant, failure);
            if (failure[0] == null && plant.entry().report().slots().size() != ColumnBlueprint.of(plant.column.shape().trays()).slots().size())
                failure[0] = "slots: " + plant.entry().report().slots();
            // Every nozzle a line starts or ends at is met as the player sees it, the column's too (NOZZLE_JOIN_REVIEW.md).
            if (failure[0] == null) failure[0] = plant.unjoined();
        });
    }

    /**
     * A regenerator (batch 2026-12-25-amine-absorption, C6b): 30 kg/s of 30 wt% amine at a loading of 0.45 over
     * 16 trays at 2 bar, its saved design on the shell. Built without a tee, a distillate valve or a water valve, on a drum
     * without a boot, it validates complete and starts with two products.
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "assembly-amine")
    public static void anAmineColumnValidatesAndStartsWithTwoProducts(GameTestHelper helper) {
        started(helper, plant(helper, helper.absolutePos(new BlockPos(28, 4, 24)), new BlockPos(-28, -3, -22), new BlockPos(28, 28, 18)), AssemblyGameTests::amineColumn,
                AssemblyGameTests::amineSlots, AssemblyGameTests::amineRuns);
    }

    /**
     * An absorber (batch 2026-12-25-amine-absorption, A2): a column without a condenser and its four valves validates, starts, and has its
     * gas, its solvent, its treated gas and its bottoms.
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "assembly-absorber")
    public static void anAbsorberValidatesAndStartsWithItsFourValves(GameTestHelper helper) {
        started(helper, plant(helper, helper.absolutePos(new BlockPos(28, 4, 24)), new BlockPos(-10, -3, -10), new BlockPos(10, 28, 10)), AssemblyGameTests::absorber, (p, failure) -> {
            complete(p, failure);
            if (failure[0] != null) return;
            var slots = p.entry().report().slots().stream().map(s -> s.slot().part()).sorted().toList();
            if (!slots.equals(List.of("bottoms_valve", "column", "feed_valve", "offgas_valve", "solvent_valve"))) failure[0] = "slots: " + slots;
            if (failure[0] == null) failure[0] = p.unjoined();
        }, (p, failure) -> {
            var unit = p.world.column(p.position(p.column.origin()));
            var view = p.world.columnView(p.position(p.column.origin()));
            if (unit == null || !unit.running()) failure[0] = "the absorber does not run";
            else {
                var ports = unit.stations().stream().map(s -> s.port().name()).sorted().toList();
                if (!ports.equals(List.of("BOTTOMS", "FEED", "OFF_GAS", "SOLVENT"))) failure[0] = "ports: " + ports;
                else if (!view.setpoints().absorber() || Math.abs(view.setpoints().solventFlow() - 1.35) > .1) failure[0] = "set points: " + view.setpoints();
            }
            AssemblyService.stop(p.level, p.column.origin());
        });
    }

    /** The absorber of {@code AbsorberTestCase.treater}: 265 mol/s of a hydrotreater's loop gas on 1.35 kg/s of 45 wt% amine, 15 trays at 47 bar. */
    private static void absorber(PlantBuilder plant) {
        plant.hold();
        double amine = 1.35 * 1000 * .45 / 119.163, water = 1.35 * 1000 * .55 / 18.0153;
        var input = new com.wormzjl.icheme.science.column.v3.V3ColumnInput(com.wormzjl.icheme.science.column.v3.V3ColumnInput.SCHEMA_VERSION, "icheme:refinery", "icheme:absorber",
                new com.wormzjl.icheme.science.column.v3.V3ComponentBasis(List.of("Hydrogen", "HydrogenSulfide", "Methyldiethanolamine", "Water")), new double[] {0, .005 * amine, amine, water}, 323.15, 15, 1, 47e5, 700,
                List.of(new com.wormzjl.icheme.science.column.v3.V3ColumnSpecification.Absorber()), List.of(), List.of(), List.of(), 1, 0,
                com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER,
                List.of(new com.wormzjl.icheme.science.column.v3.V3FeedSpec(16, 318.15, new double[] {262.8, 1.528, 0, .65})));
        var column = plant.column = plant.place(EquipmentShape.column(1, com.wormzjl.icheme.science.equipment.ColumnDesign.of(input, ColumnComponents.Choices.DEFAULT).trays(),
                EquipmentShape.Heading.NORTH, EquipmentShape.minimumSkirt(1)), 0, 0, 0);
        plant.outside(column, Role.FEED, false, true);
        plant.outside(column, Role.REFLUX, false, true);
        plant.offgasEnd = plant.outside(column, Role.VAPOUR_OUTLET, true, true);
        plant.outside(column, Role.BOTTOMS, true, true);
        for (var valve : plant.valves.entrySet()) plant.install(valve.getKey(), valve.getValue());
    }

    /** {@code plant} as {@code build} makes it, checked by {@code slots}, started as a player asks it, then read by {@code runs}. */
    private static void started(GameTestHelper helper, PlantBuilder plant, java.util.function.Consumer<PlantBuilder> build, java.util.function.BiConsumer<PlantBuilder, String[]> slots,
                                java.util.function.BiConsumer<PlantBuilder, String[]> runs) {
        String[] failure = {null}, refused = {null};
        int[] asked = {0};
        try {
            build.accept(plant);
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            com.wormzjl.icheme.IChemE.LOGGER.error("assembly_gametest build failed", e);
        }
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(failure[0] != null || plant.valvesInstalled(), "Waiting for the valves")).thenExecute(() -> {
            if (failure[0] == null) slots.accept(plant, failure);
        }).thenWaitUntil(() -> {
            // The parts' registrations are engine events of their own: Start is asked again until they are in, as a player asks it.
            if (failure[0] != null) return;
            refused[0] = AssemblyService.start(plant.level, plant.column.origin());
            if (refused[0] != null && ++asked[0] > 600) failure[0] = "Start: " + refused[0];
            helper.assertTrue(refused[0] == null || failure[0] != null, "Start: " + refused[0]);
        }).thenExecute(() -> {
            if (failure[0] == null) runs.accept(plant, failure);
            plant.remove();
        }).thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the plant to leave")).thenExecute(() -> {
            plant.release();
            if (failure[0] != null) helper.fail(failure[0]);
        }).thenSucceed();
    }

    private static void amineSlots(PlantBuilder p, String[] failure) {
        complete(p, failure);
        if (failure[0] != null) return;
        var slots = p.entry().report().slots().stream().map(s -> s.slot().part()).toList();
        if (slots.contains("reflux_tee") || slots.contains("distillate_valve") || slots.contains("water_valve")) failure[0] = "slots: " + slots;
        if (failure[0] == null) failure[0] = p.unjoined();
    }

    private static void amineRuns(PlantBuilder p, String[] failure) {
        var unit = p.world.column(p.position(p.column.origin()));
        var view = p.world.columnView(p.position(p.column.origin()));
        if (unit == null || !unit.running()) failure[0] = "the column does not run";
        else {
            var ports = unit.stations().stream().map(s -> s.port().name()).sorted().toList();
            if (!ports.equals(List.of("BOTTOMS", "FEED", "OFF_GAS"))) failure[0] = "ports: " + ports;
            // What its trays hold follows from its first solve, which waits for a feed.
            else if (view.condensate() != com.wormzjl.icheme.science.equipment.Condensate.RETURNED || view.water()) failure[0] = "condensate: " + view.condensate() + ", water trays before a feed: " + view.water();
        }
        AssemblyService.stop(p.level, p.column.origin());
    }

    /** The regenerator's plant, on {@code ColumnReviewWorld}'s places: the overhead train west of the column, the kettle east of it. */
    private static void amineColumn(PlantBuilder plant) {
        plant.hold();
        double amine = 30 * 1000 * .3 / 61.083, water = 30 * 1000 * .7 / 18.0153;
        var input = new com.wormzjl.icheme.science.column.v3.V3ColumnInput(com.wormzjl.icheme.science.column.v3.V3ColumnInput.SCHEMA_VERSION, "icheme:refinery", "icheme:none",
                new com.wormzjl.icheme.science.column.v3.V3ComponentBasis(List.of("Water", "Monoethanolamine", "CarbonDioxide")), new double[] {water, amine, .45 * amine}, 373.15, 16, 3, 2e5, 700,
                List.of(new com.wormzjl.icheme.science.column.v3.V3ColumnSpecification.CondenserOutletTemperature(323.15), new com.wormzjl.icheme.science.column.v3.V3ColumnSpecification.TotalReflux(),
                        new com.wormzjl.icheme.science.column.v3.V3ColumnSpecification.ReboilerDuty(7.5e6)), List.of(), List.of(), List.of(),
                3).withChemistry(com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER);
        var trays = com.wormzjl.icheme.science.equipment.ColumnDesign.of(input,
                ColumnComponents.Choices.DEFAULT.withCondenser(ColumnComponents.Condenser.AIR_COOLER).withCondensate(com.wormzjl.icheme.science.equipment.Condensate.RETURNED)).trays();
        var column = plant.column = plant.place(EquipmentShape.column(3, trays, EquipmentShape.Heading.NORTH, EquipmentShape.minimumSkirt(3)), 0, 0, 0);
        var cooler = plant.place(PlantBuilder.unit(EquipmentShape.Kind.AIR_COOLER), -15, 0, -13);
        var drum = plant.drum = plant.place(EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 5,
                EquipmentShape.defaultConnections(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, 5, false), false), -16, 0, -1);
        var pump = plant.place(PlantBuilder.unit(EquipmentShape.Kind.PUMP), -8, 0, -3);
        var kettle = plant.place(PlantBuilder.unit(EquipmentShape.Kind.KETTLE), 12, 0, 0);
        plant.outside(column, Role.FEED, false, true);
        plant.outside(kettle, Role.LIQUID_OUTLET, true, true);
        plant.offgasEnd = plant.outside(drum, Role.VAPOUR_OUTLET, true, true);
        plant.route(PlantBuilder.front(column, Role.VAPOUR_OUTLET), PlantBuilder.front(cooler, Role.PROCESS_INLET));
        plant.route(PlantBuilder.front(cooler, Role.PROCESS_OUTLET), PlantBuilder.front(drum, Role.SIDE));
        plant.route(PlantBuilder.front(drum, Role.LIQUID_OUTLET), PlantBuilder.front(pump, Role.SUCTION));
        var reflux = plant.route(PlantBuilder.front(pump, Role.DISCHARGE), PlantBuilder.front(column, Role.REFLUX));
        for (int i = 1; i < reflux.size() - 1; i++)
            if (PlantBuilder.straight(reflux, i)) {
                var step = reflux.get(i + 1).subtract(reflux.get(i));
                plant.valves.put(reflux.get(i), Direction.fromDelta(step.getX(), step.getY(), step.getZ()));
                break;
            }
        plant.route(PlantBuilder.front(column, Role.BOTTOMS), PlantBuilder.front(kettle, Role.FEED));
        plant.route(PlantBuilder.front(kettle, Role.VAPOUR_OUTLET), PlantBuilder.front(column, Role.VAPOUR_RETURN));
        for (var valve : plant.valves.entrySet()) plant.install(valve.getKey(), valve.getValue());
        plant.drive(pump);
    }

    /**
     * A click on a unit of the plant opens nothing of the column's before a validation holds it; after it, the column's GUI
     * with the unit selected, found through a shell cell of the column (plan section 10). A click on the column opens its own.
     */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "assembly-click")
    public static void aClickOnAMemberOpensItsColumnsGuiWithTheMemberSelected(GameTestHelper helper) {
        withPlant(helper, true, (plant, failure) -> {
            if (com.wormzjl.icheme.network.AssemblyNetwork.target(plant.level, plant.drum) != null) {
                failure[0] = "a drum no report holds opens a column";
                return;
            }
            complete(plant, failure);
            if (failure[0] != null) return;
            var origin = plant.column.origin();
            var drum = com.wormzjl.icheme.network.AssemblyNetwork.target(plant.level, plant.drum);
            var own = com.wormzjl.icheme.network.AssemblyNetwork.target(plant.level, plant.column);
            if (drum == null || !drum.origin().equals(origin) || drum.selected() != plant.drum.origin().asLong()) failure[0] = "drum: " + drum;
            else if (own == null || !own.origin().equals(origin) || own.selected() != com.wormzjl.icheme.science.assembly.AssemblyReport.NONE) failure[0] = "column: " + own;
            else for (var target : List.of(drum, own)) {
                var found = EquipmentStructure.find(plant.level, target.column());
                if (found == null || !found.origin().equals(origin)) failure[0] = "the column cell " + target.column() + " finds " + found;
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "assembly-removed-pipe")
    public static void onlyAnInternalPipeRemovalRevertsTheColumn(GameTestHelper helper) {
        withPlant(helper, true, (plant, failure) -> {
            complete(plant, failure);
            if (failure[0] != null) return;
            // The off-gas line runs nozzle -> pipe -> valve -> external pipe -> tank.
            plant.level.removeBlock(plant.offgasEnd, false);
            plant.devices.remove(plant.offgasEnd);
        }, (plant, failure) -> {
            if (plant.entry().status() != AssemblyStore.Status.COMPLETE) failure[0] = "external removal reverted the column";
            plant.pipe(plant.offgasEnd);
        }, (plant, failure) -> {
            if (plant.entry().status() != AssemblyStore.Status.COMPLETE) failure[0] = "external reconnection reverted the column";
            var inside = plant.offgasEnd.relative(PlantBuilder.out(plant.drum, Role.VAPOUR_OUTLET).getOpposite(), 2);
            plant.level.removeBlock(inside, false);
            plant.devices.remove(inside);
        }, (plant, failure) -> {
            var after = plant.entry();
            if (after == null || after.status() != AssemblyStore.Status.NOT_VALIDATED) failure[0] = "not reverted: " + (after == null ? null : after.status());
        });
    }

    /** Removing an external pipe disarms paired automatic trim. Restoring it rearms the saved target. */
    @GameTest(template = "empty", timeoutTicks = 800, batch = "assembly-exchanger")
    public static void anExchangersBypassValidatesAndARemovedPipeReverts(GameTestHelper helper) {
        var plant = plant(helper);
        var station = ExchangerChunkGameTests.buildBypass(plant, false);
        var feed = station.feedPipe();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ExchangerChunkGameTests.armed(station), "Waiting for the paired station and both flowmeters"))
                .thenExecute(() -> ExchangerChunkGameTests.setBypass(station))
                .thenWaitUntil(() -> helper.assertTrue(ExchangerChunkGameTests.automatic(station), "Waiting for the queued temperature target"))
                .thenExecute(() -> {
                    plant.level.removeBlock(feed, false);
                    plant.devices.remove(feed);
                })
                .thenWaitUntil(() -> helper.assertTrue(!ExchangerChunkGameTests.armed(station), "Trim still controls with the feed pipe missing"))
                .thenExecute(() -> plant.pipe(feed))
                .thenWaitUntil(() -> helper.assertTrue(ExchangerChunkGameTests.automatic(station), "Restoring the feed did not rearm trim"))
                .thenExecute(() -> {
                    plant.remove();
                    plant.release();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "assembly-open-end")
    public static void aPipeAddedAtAnOpenEndKeepsAPartialReport(GameTestHelper helper) {
        var before = new AssemblyStore.Entry[1];
        withPlant(helper, false, (plant, failure) -> {
            var entry = AssemblyService.validate(plant.level, plant.controller());
            if (entry == null || entry.status() != AssemblyStore.Status.CHECKED || entry.report().slot(ColumnBlueprint.OFFGAS_VALVE).state() != State.OPEN_END) {
                failure[0] = "expected a checked report with the off-gas line open: " + plant.faults();
                return;
            }
            before[0] = entry;
            plant.pipe(plant.offgasEnd.relative(PlantBuilder.out(plant.drum, Role.VAPOUR_OUTLET)));
        }, (plant, failure) -> {
            if (!before[0].equals(plant.entry())) failure[0] = "the partial report changed: " + plant.faults();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "assembly-reload")
    public static void aReloadKeepsACompleteReportWithoutAWalk(GameTestHelper helper) {
        var walks = new long[1];
        withPlant(helper, true, (plant, failure) -> {
            complete(plant, failure);
            if (failure[0] != null) return;
            // The store saved and read back, as a reload does; the column's controller and the plant's chunks load again.
            var registries = plant.level.registryAccess();
            var store = AssemblyStore.of(plant.level);
            plant.level.getDataStorage().set(AssemblyStore.DATA_NAME, AssemblyStore.load(store.save(new CompoundTag(), registries), registries));
            walks[0] = AssemblyService.walks(plant.level.getServer());
            ((EquipmentShellBlockEntity) plant.level.getBlockEntity(plant.controller())).onLoad();
            for (var chunk : plant.chunks()) AssemblyService.chunkLoaded(plant.level, chunk);
        }, (plant, failure) -> {
            var entry = plant.entry();
            if (entry == null || entry.status() != AssemblyStore.Status.COMPLETE) failure[0] = "not kept: " + plant.faults();
            else if (AssemblyService.walks(plant.level.getServer()) != walks[0]) failure[0] = "a reload walked";
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "assembly-rebuild")
    public static void aDroppedStoreRebuildsWithOneWalkPerColumn(GameTestHelper helper) {
        var walks = new long[1];
        withPlant(helper, true, (plant, failure) -> {
            complete(plant, failure);
            if (failure[0] != null) return;
            // A store of another state format reads as dropped; the column's controller loads.
            var registries = plant.level.registryAccess();
            var tag = AssemblyStore.of(plant.level).save(new CompoundTag(), registries);
            tag.putInt("format", AssemblyStore.FORMAT + 1);
            plant.level.getDataStorage().set(AssemblyStore.DATA_NAME, AssemblyStore.load(tag, registries));
            walks[0] = AssemblyService.walks(plant.level.getServer());
            ((EquipmentShellBlockEntity) plant.level.getBlockEntity(plant.controller())).onLoad();
        }, (plant, failure) -> {
            var entry = plant.entry();
            if (entry == null || entry.status() != AssemblyStore.Status.COMPLETE) failure[0] = "not rebuilt: " + plant.faults();
            else if (AssemblyService.walks(plant.level.getServer()) != walks[0] + 1) failure[0] = "walks: " + (AssemblyService.walks(plant.level.getServer()) - walks[0]);
            // A later load finds the entry: no second walk.
            ((EquipmentShellBlockEntity) plant.level.getBlockEntity(plant.controller())).onLoad();
        }, (plant, failure) -> {
            if (AssemblyService.walks(plant.level.getServer()) != walks[0] + 1) failure[0] = "a second load walked";
            // The level keeps a store that is not rebuilding: later runs reuse this world.
            plant.level.getDataStorage().set(AssemblyStore.DATA_NAME, new AssemblyStore());
        });
    }
}
