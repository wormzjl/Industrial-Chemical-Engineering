package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.LinePaint;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.world.item.PipeLayingToolItem;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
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
        EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, "Paint Test Drum", shape.sizeY());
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
            assertShell(helper, world, origin, shellCells, Paint.DEFAULT);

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
