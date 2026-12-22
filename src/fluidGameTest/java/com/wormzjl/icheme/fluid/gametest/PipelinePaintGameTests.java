package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.LinePaint;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.world.item.PipeLayingToolItem;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.Positions;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class PipelinePaintGameTests {
    @GameTest(template = "empty", timeoutTicks = 40, batch = "pipeline-paint")
    public static void paintsSelectedPipesAndAConstructedShell(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var first = helper.absolutePos(new BlockPos(2, 2, 2));
        var second = first.east();
        var pipeState = ModBlocks.FLUID_PIPE.get().defaultBlockState();
        for (var pos : List.of(first, second)) level.setBlock(pos, pipeState, Block.UPDATE_ALL);
        var origin = helper.absolutePos(new BlockPos(6, 1, 2));
        var shape = EquipmentShape.drum(3, 3, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 0);
        // Built as a new machine is, with the configured finish that Bare must give back.
        var fresh = com.wormzjl.icheme.IChemE.defaultPaint(shape.kind());
        EquipmentStructure.place(level, origin, shape, fresh, "Paint Test Drum", shape.sizeY());
        var shellCells = ShapeRasterizer.layout(shape).shell().stream().map(c -> origin.offset(c.x(), c.y(), c.z())).toList();
        try {
            var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PipelinePaintTest"));
            player.setGameMode(GameType.CREATIVE);
            var tool = new ItemStack(ModItems.PIPE_LAYING_TOOL.get());
            tool.set(ModItems.PIPE_LAYING_MODE.get(), PipelineToolMode.PAINT);
            player.setItemInHand(InteractionHand.MAIN_HAND, tool);
            var finish = new LinePaint(0x587246, 0xE25303);
            var bare = new LinePaint(Paint.BARE, Paint.BARE);
            apply(helper, player, first, false, finish);
            assertPipe(helper, world, first, finish);
            assertPipe(helper, world, second, bare);
            apply(helper, player, first, true, finish);
            assertPipe(helper, world, second, finish);
            apply(helper, player, shellCells.getFirst(), false, finish);
            assertShell(helper, world, origin, shellCells, new Paint(finish.primary(), finish.secondary()));

            apply(helper, player, first, true, bare);
            assertPipe(helper, world, first, bare);
            assertPipe(helper, world, second, bare);
            apply(helper, player, shellCells.getFirst(), false, bare);
            assertShell(helper, world, origin, shellCells, fresh);

            var pipe = (FluidDeviceBlockEntity) level.getBlockEntity(first);
            var position = Positions.of(level, first);
            var before = world.at(position).orElseThrow();
            double appliedBore = pipe.bore();
            double targetBore = .12;
            tool.set(ModItems.PIPE_LAYING_MODE.get(), PipelineToolMode.RESIZE);
            tool.set(ModItems.PIPE_LAYING_SETTINGS.get(), new PipeLayingToolItem.Settings(targetBore));
            click(helper, player, first, false);
            var queued = world.at(position).orElseThrow();
            helper.assertTrue(queued.device().id() == before.device().id() && queued.revision() == before.revision() + 1
                    && queued.device().geometry().diameter() == targetBore && pipe.bore() == appliedBore,
                    "Resize must queue the new bore on the same pipe and leave its applied bore unchanged until the engine update");
        } finally {
            EquipmentTestCleanup.remove(level, shellCells.getFirst());
            for (var pos : List.of(first, second)) level.removeBlock(pos, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "pipeline-paint")
    public static void paintsPipeWhileColumnOwnsItsFlow(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var column = Positions.of(level, pos.above());
        var pipe = Positions.of(level, pos);
        level.setBlock(pos, ModBlocks.FLUID_PIPE.get().defaultBlockState(), Block.UPDATE_ALL);
        long id = world.at(pipe).orElseThrow().device().id();

        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(world.committedDevice(id).isPresent(), "The pipe registration has not committed");
        }).thenExecute(() -> {
            var empty = new double[0];
            var noFeed = new Setpoints(1, 0, 300, 0, 0, empty, empty, empty);
            try {
                var refusal = world.startColumn(new FluidWorldAuthority.ColumnStart(column, noFeed, List.of(pipe), List.of()));
                helper.assertTrue(refusal == null, "Could not assign the pipe to the column: " + refusal);
                var before = world.at(pipe).orElseThrow();
                helper.assertTrue(before.device().suspended(), "The pipe should belong to the column");

                var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ColumnPipePaintTest"));
                player.setGameMode(GameType.CREATIVE);
                var tool = new ItemStack(ModItems.PIPE_LAYING_TOOL.get());
                tool.set(ModItems.PIPE_LAYING_MODE.get(), PipelineToolMode.PAINT);
                player.setItemInHand(InteractionHand.MAIN_HAND, tool);
                var finish = new LinePaint(0x658CAE, 0xD19442);
                apply(helper, player, pos, false, finish);

                assertPipe(helper, world, pos, finish);
                helper.assertTrue(world.at(pipe).orElseThrow().equals(before), "Paint must leave the pipe registration intact");
            } finally {
                world.columnRemoved(column);
                level.removeBlock(pos, false);
            }
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "nozzle-paint")
    public static void publishesTheFinishOfEachConnectedNozzle(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var origin = helper.absolutePos(new BlockPos(3, 1, 3));
        var shape = EquipmentShape.drum(3, 3, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 0);
        EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, "Nozzle Paint Test Drum", shape.sizeY());
        var port = ShapeRasterizer.ports(shape).getFirst();
        var shellPos = origin.offset(port.cell().x(), port.cell().y(), port.cell().z());
        var pipePos = shellPos.offset(port.dx(), port.dy(), port.dz());
        var pipe = ModBlocks.FLUID_PIPE.get().defaultBlockState();
        try {
            assertNozzleFinish(helper, origin, shape, port, Paint.BARE, Paint.BARE);
            var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "NozzlePaintTest"));
            player.setGameMode(GameType.CREATIVE);
            var direction = Objects.requireNonNull(Direction.fromDelta(port.dx(), port.dy(), port.dz()));
            var pipeItem = ModItems.FLUID_PIPE.get();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(pipeItem));
            var hit = Vec3.atCenterOf(shellPos).add(.5 * port.dx(), .5 * port.dy(), .5 * port.dz());
            player.setPos(hit.x + 2 * port.dx(), hit.y + 2 * port.dy(), hit.z + 2 * port.dz());
            var place = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, player.getMainHandItem(),
                    new BlockHitResult(hit, direction, shellPos, false));
            helper.assertTrue(pipeItem.place(place).consumesAction(), "The pipe must place beside the nozzle");
            helper.assertTrue(level.getBlockState(pipePos).getValue(FluidDeviceBlock.connection(direction.getOpposite())),
                    "The pipe must join the nozzle face");
            var tool = new ItemStack(ModItems.PIPE_LAYING_TOOL.get());
            tool.set(ModItems.PIPE_LAYING_MODE.get(), PipelineToolMode.PAINT);
            player.setItemInHand(InteractionHand.MAIN_HAND, tool);

            var first = new LinePaint(0x446C9A, 0xBE6F28);
            apply(helper, player, pipePos, false, first);
            assertPipe(helper, world, pipePos, first);
            assertNozzleFinish(helper, origin, shape, port, first.primary(), first.secondary());
            var repainted = new LinePaint(Paint.BARE, 0x7AB47B);
            apply(helper, player, pipePos, false, repainted);
            assertNozzleFinish(helper, origin, shape, port, repainted.primary(), repainted.secondary());

            level.removeBlock(pipePos, false);
            assertNozzleFinish(helper, origin, shape, port, Paint.BARE, Paint.BARE);
        } finally {
            EquipmentTestCleanup.remove(level, shellPos);
            if (level.getBlockState(pipePos).is(pipe.getBlock())) level.removeBlock(pipePos, false);
        }
        helper.succeed();
    }

    private static void assertNozzleFinish(GameTestHelper helper, BlockPos origin, EquipmentShape shape,
            ShapeRasterizer.Port port, int primary, int secondary) {
        var level = helper.getLevel();
        var portCell = port.cell();
        var shell = (EquipmentShellBlockEntity) level.getBlockEntity(origin.offset(portCell.x(), portCell.y(), portCell.z()));
        int[] indices = ShapeRasterizer.nozzleIndices(shell.key());
        int[] finish = shell.getUpdateTag(level.registryAccess()).getIntArray("NozzleFinishes");
        for (int i = 0; i < indices.length; i++) {
            int expectedPrimary = indices[i] == port.nozzle() ? primary : Paint.BARE;
            int expectedSecondary = indices[i] == port.nozzle() ? secondary : Paint.BARE;
            helper.assertTrue((finish.length == 0 ? Paint.BARE : finish[2 * i]) == expectedPrimary
                    && (finish.length == 0 ? Paint.BARE : finish[2 * i + 1]) == expectedSecondary,
                    "Wrong published finish for nozzle " + indices[i] + " of " + shape.kind());
        }
        helper.assertTrue(indices.length != 0, "The tested shell cell must draw its nozzle");
    }

    private static void apply(GameTestHelper helper, ServerPlayer player, BlockPos pos, boolean wholeLine, LinePaint paint) {
        var tool = player.getMainHandItem();
        tool.set(ModItems.PIPE_LAYING_PAINT.get(), paint.primary());
        tool.set(ModItems.PIPE_LAYING_SECONDARY.get(), paint.secondary());
        click(helper, player, pos, wholeLine);
    }

    private static void click(GameTestHelper helper, ServerPlayer player, BlockPos pos, boolean wholeLine) {
        var tool = player.getMainHandItem();
        var hit = Vec3.atCenterOf(pos).add(0, 0, .5);
        player.setPos(hit.x, hit.y, hit.z + 1.5);
        player.setShiftKeyDown(wholeLine);
        var context = new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.SOUTH, pos, false));
        helper.assertTrue(tool.getItem().onItemUseFirst(tool, context).consumesAction(), "The pipe laying tool did not handle the click");
    }

    private static void assertPipe(GameTestHelper helper, FluidWorldAuthority world, BlockPos at, LinePaint expected) {
        var pipe = (FluidDeviceBlockEntity) helper.getLevel().getBlockEntity(at);
        helper.assertTrue(pipe != null && pipe.fluidIdentity() != 0 && pipe.paint() == expected.primary()
                && pipe.secondary() == expected.secondary()
                && Objects.equals(world.linePaint(pipe.fluidIdentity()), expected.bare() ? null : expected), "Wrong registry or drawn pipe paint at " + at);
    }

    private static void assertShell(GameTestHelper helper, FluidWorldAuthority world, BlockPos origin, List<BlockPos> cells, Paint expected) {
        var level = helper.getLevel();
        var record = world.structure(Positions.of(level, origin));
        helper.assertTrue(record != null && record.paint().equals(expected) && record.name().equals("Paint Test Drum"),
                "The equipment record must keep its name and take both paint channels");
        for (var cell : cells) {
            helper.assertTrue(level.getBlockEntity(cell) instanceof EquipmentShellBlockEntity shell && shell.paint().equals(expected),
                    "The equipment shell paint is wrong at " + cell);
        }
    }
}
