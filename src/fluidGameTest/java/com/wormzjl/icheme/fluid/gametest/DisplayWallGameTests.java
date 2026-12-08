package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.control.WallShapes;
import com.wormzjl.icheme.world.level.block.ControlPanelBlock;
import com.wormzjl.icheme.world.level.block.DisplayPanelBlock;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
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
 * is the lowest, westmost panel. The five tests of the batch start in one tick on pads 6 cells apart, so each counts only the
 * walls on its own pad ({@link #walls}: a rig stands at x 0 to 4, the pad's x 5 free), never another test's, and each removes
 * its panels when it passes.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class DisplayWallGameTests {
    private DisplayWallGameTests() {}

    private static ControlFacts facts(GameTestHelper helper) {
        return FluidWorldAuthority.find(helper.getLevel().getServer()).orElseThrow().controls().facts();
    }

    /** The walls whose record stands on this test's pad: x 0 to 5, y 0 to 4, z 0 to 3 from its corner (the rigs use x 0 to 4). */
    private static List<ControlFacts.Panel> walls(GameTestHelper helper) {
        var dimension = helper.getLevel().dimension().location().toString();
        var pad = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(helper.absolutePos(BlockPos.ZERO), helper.absolutePos(new BlockPos(5, 4, 3)));
        return facts(helper).panels().stream().filter(p -> p.isWall() && p.dimension().equals(dimension) && pad.isInside(p.position())).toList();
    }

    /** A panel set as {@code /setblock} sets it: its joins from the panels already beside and below it. */
    private static void panel(GameTestHelper helper, BlockPos at) {
        var level = helper.getLevel();
        var state = ModBlocks.DISPLAY_PANEL.get().defaultBlockState().setValue(DisplayPanelBlock.FACING, Direction.SOUTH);
        level.setBlock(at, Block.updateFromNeighbourShapes(state, level, at), 3);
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
        helper.assertTrue(helper.getLevel().getBlockState(b).getValue(DisplayPanelBlock.LEFT)
                        && !helper.getLevel().getBlockState(a).getValue(DisplayPanelBlock.LEFT)
                        && !helper.getLevel().getBlockState(a).getValue(DisplayPanelBlock.DOWN),
                "The neighbour joins the origin on its left; the origin, with no panel on its left or below, draws the rear service assembly");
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
        for (int i = 0; i < 5; i++) clear(helper, origin.east(i));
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
        for (int i = 0; i < 5; i++) clear(helper, origin.east(i));
        level.setBlock(gap.below(), Blocks.AIR.defaultBlockState(), 3);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "display-wall")
    public static void aBrokenOriginLeavesItsCellFreeForABox(GameTestHelper helper) {
        var level = helper.getLevel();
        var a = helper.absolutePos(new BlockPos(1, 2, 1));
        var b = a.east();
        panel(helper, a);
        panel(helper, b);
        var id = walls(helper).getFirst().id();
        clear(helper, a);
        var wall = facts(helper).panel(id);
        helper.assertTrue(wall != null && wall.position().equals(b) && wall.wall().cols() == 2,
                "The record of a wall too small stands on its panel left, its columns kept: " + (wall == null ? null : wall.position().toShortString()));
        // A Controller box in the broken origin's cell: its own record, and the facts still load.
        level.setBlock(a, ModBlocks.LOCAL_CONTROLLER.get().defaultBlockState().setValue(ControlPanelBlock.FACING, Direction.SOUTH), 3);
        var box = (ControlPanelBlockEntity) level.getBlockEntity(a);
        FluidWorldAuthority.find(level.getServer()).orElseThrow().controls().loaded(box);
        try {
            ControlFacts.load(facts(helper).save(new CompoundTag(), level.registryAccess()));
        } catch (IllegalArgumentException e) {
            helper.fail("The facts refuse to load: " + e.getMessage());
        } finally {
            clear(helper, a);
            clear(helper, b);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "display-wall")
    public static void aPanelSetInTheGapJoinsNothingAndItsRemovalPartsTheWalls(GameTestHelper helper) {
        var origin = helper.absolutePos(new BlockPos(0, 2, 1));
        panel(helper, origin);
        panel(helper, origin.east());
        panel(helper, origin.east(3));
        panel(helper, origin.east(4));
        var before = walls(helper);
        helper.assertTrue(before.size() == 2, "Two walls of 2 by 1 with a gap");
        // As /setblock does: no item placement, so rule 3 never runs.
        var gap = origin.east(2);
        panel(helper, gap);
        helper.assertTrue(java.util.Set.copyOf(walls(helper)).equals(java.util.Set.copyOf(before)), "Neither record moves or changes");
        for (int i = 0; i < 5; i++)
            helper.assertTrue(helper.getLevel().getBlockEntity(origin.east(i)) instanceof DisplayPanelBlockEntity be && be.wall() == null
                    && be.state() == WallShapes.State.TWO_WALLS_JOINED, "Every panel shows TWO WALLS JOINED and holds no wall");
        clear(helper, gap);
        helper.assertTrue(java.util.Set.copyOf(walls(helper)).equals(java.util.Set.copyOf(before)), "Both walls as they were");
        helper.assertTrue(helper.getLevel().getBlockEntity(origin) instanceof DisplayPanelBlockEntity be && be.origin()
                && helper.getLevel().getBlockEntity(origin.east(3)) instanceof DisplayPanelBlockEntity be3 && be3.origin(), "Both origins show their walls again");
        for (int i = 0; i < 5; i++) clear(helper, origin.east(i));
        helper.succeed();
    }
}
