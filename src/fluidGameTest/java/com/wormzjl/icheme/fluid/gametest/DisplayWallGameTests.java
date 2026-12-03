package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.control.WallShapes;
import com.wormzjl.icheme.world.level.block.DisplayPanelBlock;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * The display wall's rules in a world (control system brief 20, step 2): panels placed and removed make, move and remove a
 * wall's record; a join of two walls is refused. Every panel's screen faces south: its columns run west to east, its origin
 * is the lowest, westmost panel.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class DisplayWallGameTests {
    private DisplayWallGameTests() {}

    private static ControlFacts facts(GameTestHelper helper) {
        return FluidWorldAuthority.find(helper.getLevel().getServer()).orElseThrow().controls().facts();
    }

    private static List<ControlFacts.Panel> walls(GameTestHelper helper) {
        var dimension = helper.getLevel().dimension().location().toString();
        return facts(helper).panels().stream().filter(p -> p.isWall() && p.dimension().equals(dimension)).toList();
    }

    private static void panel(GameTestHelper helper, BlockPos at) {
        helper.getLevel().setBlock(at, ModBlocks.DISPLAY_PANEL.get().defaultBlockState().setValue(DisplayPanelBlock.FACING, Direction.SOUTH), 3);
    }

    private static void clear(GameTestHelper helper, BlockPos at) {
        helper.getLevel().setBlock(at, Blocks.AIR.defaultBlockState(), 3);
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "display-wall")
    public static void twoPanelsMakeOneWallAndTheLastRemovalRemovesIt(GameTestHelper helper) {
        var a = helper.absolutePos(new BlockPos(1, 2, 1));
        var b = a.east();
        panel(helper, a);
        helper.assertTrue(walls(helper).isEmpty(), "One panel is no wall");
        panel(helper, b);
        var walls = walls(helper);
        helper.assertTrue(walls.size() == 1, "Two panels side by side make one wall");
        var wall = walls.getFirst();
        helper.assertTrue(wall.dcs() && wall.position().equals(a) && wall.wall().cols() == 2 && wall.wall().rows() == 1,
                "The wall's origin is its lower-left panel seen from the front, 2 by 1");
        var port = facts(helper).port(wall.id());
        helper.assertTrue(port != null && port.owner().equals(a) && port.face() != Direction.SOUTH,
                "Its one socket stands on the origin panel, never on the screen");
        helper.assertTrue(helper.getLevel().getBlockEntity(a) instanceof DisplayPanelBlockEntity be
                        && wall.id().equals(be.wall()) && be.state() == WallShapes.State.WALL && be.origin(),
                "The origin panel shows its wall");
        helper.assertTrue(helper.getLevel().getBlockState(a).getValue(DisplayPanelBlock.RIGHT)
                        && !helper.getLevel().getBlockState(a).getValue(DisplayPanelBlock.LEFT),
                "The origin panel joins its neighbour on the viewer's right and has a bezel on its left");
        clear(helper, b);
        helper.assertTrue(walls(helper).size() == 1 && walls(helper).getFirst().id().equals(wall.id()),
                "A record whose wall became too small stays (rule 2)");
        clear(helper, a);
        helper.assertTrue(walls(helper).isEmpty() && facts(helper).port(wall.id()) == null,
                "The last panel's removal removes the record and its socket (rule 5)");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "display-wall")
    public static void aSplitKeepsTheRecordWithTheLargerPart(GameTestHelper helper) {
        var origin = helper.absolutePos(new BlockPos(0, 2, 1));
        for (int i = 0; i < 5; i++) panel(helper, origin.east(i));
        helper.assertTrue(walls(helper).size() == 1 && walls(helper).getFirst().wall().cols() == 5, "Five panels make a wall 5 by 1");
        var id = walls(helper).getFirst().id();
        clear(helper, origin.east(1));
        var walls = walls(helper);
        helper.assertTrue(walls.size() == 1, "The single panel left of the gap is no wall");
        var kept = walls.getFirst();
        helper.assertTrue(kept.id().equals(id) && kept.position().equals(origin.east(2)) && kept.wall().cols() == 3,
                "The record follows the part with the most panels (rule 4), its revision up");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "display-wall")
    public static void aPanelThatWouldJoinTwoWallsIsRefused(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(0, 2, 1));
        panel(helper, origin);
        panel(helper, origin.east());
        panel(helper, origin.east(3));
        panel(helper, origin.east(4));
        helper.assertTrue(walls(helper).size() == 2, "Two walls of 2 by 1 with a gap");
        var gap = origin.east(2);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "DisplayWall"));
        player.setGameMode(GameType.SURVIVAL);
        // The player stands south of the gap facing north, so the screen faces south as the walls'.
        player.moveTo(gap.getX() + .5, gap.getY(), gap.getZ() + 3.5, 180, 0);
        var item = new ItemStack(ModItems.DISPLAY_PANEL.get(), 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        level.setBlock(gap.below(), Blocks.STONE.defaultBlockState(), 3);
        var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, item,
                new BlockHitResult(Vec3.atBottomCenterOf(gap), Direction.UP, gap.below(), false));
        helper.assertFalse(ModItems.DISPLAY_PANEL.get().place(context).consumesAction(), "The joining panel must be refused");
        helper.assertTrue(level.getBlockState(gap).isAir() && item.getCount() == 1, "Nothing is placed and the item stays");
        helper.assertTrue(walls(helper).size() == 2, "No record is dropped by a refused join (rule 3)");
        helper.succeed();
    }
}
