package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.item.PipeLayingToolItem;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.PipeAnchor;
import com.wormzjl.icheme.world.level.block.LineLaying;
import com.wormzjl.icheme.world.level.block.LineProfile;
import com.wormzjl.icheme.world.level.block.LineTarget;
import com.wormzjl.icheme.world.level.block.PipeRackBlock;
import com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.NozzleBore;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.PipeRoute;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The laying tool's server commands in a real world (batch 2026-10-26-pipe-laying-system, W2): a line laid between two
 * tanks joins them and nothing it runs beside, a refused lay changes nothing, and a dismantle removes one block whose
 * neighbours stay open ends that a new line joins again.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class PipeLayingGameTests {
    private static final int ALONG_X = 1 << Direction.WEST.ordinal() | 1 << Direction.EAST.ordinal();
    /** RAL 5015 sky blue and RAL 3000 flame red: the primary and secondary paints the rack test lays its line in. */
    private static final int SKY_BLUE = 0x2271B3, FLAME_RED = 0xA72920;

    private PipeLayingGameTests() {
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "pipe-laying")
    public static void aLaidLineJoinsItsTanksOnlyAndComesOutOneBlockAtATime(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var west = helper.absolutePos(new BlockPos(0, 1, 1));
        var east = west.east(5);
        var beside = west.east(2).south();
        var cells = List.of(west.east(), west.east(2), west.east(3), west.east(4));
        var placed = new ArrayList<BlockPos>(List.of(west, east, beside));
        placed.addAll(cells);
        // The line runs past the empty template's barrier ring: clear its path, as the other line tests overwrite it.
        for (var cell : cells) level.setBlock(cell, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(west, ModBlocks.FLUID_RESERVOIR.get().defaultBlockState(), 3);
        level.setBlock(east, ModBlocks.FLUID_RESERVOIR.get().defaultBlockState(), 3);
        // A hand-placed pipe beside the path: it joins every neighbour that has a joint towards it, and a laid line has none.
        level.setBlock(beside, ModBlocks.FLUID_PIPE.get().defaultBlockState(), 3);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PipeLayingTest"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(west.getX() + 2.5, west.getY(), west.getZ() - 1.5);
        var tool = new ItemStack(ModItems.PIPE_LAYING_TOOL.get());
        tool.set(ModItems.PIPE_LAYING_SETTINGS.get(), new PipeLayingToolItem.Settings(.1));
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        player.getInventory().add(new ItemStack(ModItems.FLUID_PIPE.get(), 3));
        try {
            int registered = world.registrations().size();
            helper.assertTrue(cells.stream().allMatch(c -> level.getBlockState(c).canBeReplaced()), "The path is not clear: " + cells.stream().map(c -> c.toShortString() + "=" + level.getBlockState(c)).toList());
            var refused = lay(player, west, Direction.EAST, east, Direction.WEST, cells);
            helper.assertTrue(refused != null && refused.getString().equals(net.minecraft.network.chat.Component.translatable("message.icheme.conduit.items",4,ModItems.FLUID_PIPE.get().getDescription()).getString()), "Laid four blocks with three pipe items: " + refused);
            helper.assertTrue(level.getBlockState(cells.getFirst()).isAir() && world.registrations().size() == registered,
                    "A refused lay changed the world: " + level.getBlockState(cells.getFirst()) + ", registrations " + registered + " -> " + world.registrations().size());
            player.getInventory().add(new ItemStack(ModItems.FLUID_PIPE.get(), 1));
            helper.assertTrue(lay(player, west, Direction.EAST, east, Direction.WEST, List.of(cells.get(0), cells.get(2), cells.get(3))) != null,
                    "A route with a gap was laid");
            helper.assertTrue(lay(player, west, Direction.EAST, east, Direction.WEST, cells) == null, "The line was refused");
            helper.assertTrue(world.registrations().size() == registered + 4, "Not one registration per laid block");
            helper.assertTrue(player.getInventory().countItem(ModItems.FLUID_PIPE.get()) == 0, "The pipe items were not taken");
            for (var cell : cells) {
                var record = world.at(position(level, cell)).orElseThrow();
                helper.assertTrue(record.device().kind() == TopologyCompiler.Kind.PIPE && record.device().joints() == ALONG_X && record.device().geometry().diameter() == .1,
                        "Laid block " + cell.toShortString() + " registered as " + record.device());
                helper.assertTrue(level.getBlockEntity(cell) instanceof FluidDeviceBlockEntity entity && entity.fluidIdentity() == record.device().id() && entity.joints() == ALONG_X && entity.openEnds() == 0 && entity.paint() == Paint.BARE && entity.secondary() == Paint.BARE,
                        "Laid block " + cell.toShortString() + " not bound to its registration");
                helper.assertTrue(connected(level, cell, Direction.WEST) && connected(level, cell, Direction.EAST), "Laid block " + cell.toShortString() + " not joined along the line");
            }
            helper.assertTrue(!connected(level, cells.get(1), Direction.SOUTH) && !connected(level, beside, Direction.NORTH), "The line joined the pipe it runs beside");
            helper.assertTrue(world.at(position(level, beside)).orElseThrow().device().joints() == PhysicalFluidTopology.ALL_FACES, "The hand-placed pipe lost its automatic joints");

            // One block out at once: its neighbours keep their joints towards it and show open ends.
            helper.assertTrue(LayingTestCommands.dismantle(player, InteractionHand.MAIN_HAND, new PipeAnchor.Click(cells.get(1), Direction.UP)) == null, "The dismantle was refused");
            helper.assertTrue(level.getBlockState(cells.get(1)).isAir() && world.at(position(level, cells.get(1))).isEmpty(), "The dismantled block remains");
            helper.assertTrue(world.at(position(level, cells.get(0))).orElseThrow().device().joints() == ALONG_X && !connected(level, cells.get(0), Direction.EAST),
                    "The neighbour did not become an open end");
            helper.assertTrue(((FluidDeviceBlockEntity) level.getBlockEntity(cells.get(0))).openEnds() == 1 << Direction.EAST.ordinal(), "The open end is not marked towards the gap");
            helper.assertTrue(LayingTestCommands.dismantle(player, InteractionHand.MAIN_HAND, new PipeAnchor.Click(west, Direction.UP)) != null, "Dismantled a tank");

            // A one-block line between the two open ends joins them again; the ends need no edit.
            player.getInventory().add(new ItemStack(ModItems.FLUID_PIPE.get(), 1));
            helper.assertTrue(lay(player, cells.get(0), Direction.EAST, cells.get(2), Direction.WEST, List.of(cells.get(1))) == null, "The gap was not refilled");
            for (var cell : cells)
                helper.assertTrue(connected(level, cell, Direction.WEST) && connected(level, cell, Direction.EAST), "Block " + cell.toShortString() + " not joined after the refill");
            helper.killAllEntities();
            helper.succeed();
        } finally {
            for (var at : placed) level.removeBlock(at, false);
        }
    }

    /**
     * W3: the route between two tanks follows three rack cells and turns in the corner one; it lays as plain pipes at
     * both ends and lanes in the racks, and joins the tanks into one island. A rack that carries a lane is not broken;
     * one lane comes out alone, and a one-cell lane between the two open ends it leaves joins them again.
     */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "pipe-laying")
    public static void aLineThroughARackCornerJoinsItsTanksAndALaneComesOutAlone(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var west = helper.absolutePos(new BlockPos(0, 1, 1));
        var first = west.east();
        var straight = west.east(2);
        var corner = west.east(3);
        var turned = corner.south();
        var last = turned.south();
        var south = last.south();
        var placed = List.of(west, first, straight, corner, turned, last, south);
        for (var at : placed) level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(west, ModBlocks.FLUID_RESERVOIR.get().defaultBlockState(), 3);
        level.setBlock(south, ModBlocks.FLUID_RESERVOIR.get().defaultBlockState(), 3);
        var rackState = ModBlocks.PIPE_RACK.get().defaultBlockState().setValue(PipeRackBlock.SHAPE, PipeRackBlock.Shape.STRAIGHT);
        level.setBlock(straight, rackState.setValue(PipeRackBlock.FACING, Direction.EAST), 3);
        level.setBlock(corner, rackState.setValue(PipeRackBlock.FACING, Direction.SOUTH).setValue(PipeRackBlock.SHAPE, PipeRackBlock.Shape.FRONT_RIGHT), 3);
        level.setBlock(turned, rackState.setValue(PipeRackBlock.FACING, Direction.SOUTH), 3);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PipeRackTest"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(west.getX() + 2.5, west.getY(), west.getZ() - 1.5);
        var tool = new ItemStack(ModItems.PIPE_LAYING_TOOL.get());
        tool.set(ModItems.PIPE_LAYING_SETTINGS.get(), new PipeLayingToolItem.Settings(.1));
        // A painted tool: its lines take the paints, the pipes and lanes they end at keep theirs.
        tool.set(ModItems.PIPE_LAYING_PAINT.get(), SKY_BLUE);
        tool.set(ModItems.PIPE_LAYING_SECONDARY.get(), FLAME_RED);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        player.getInventory().add(new ItemStack(ModItems.FLUID_PIPE.get(), 6));
        try {
            helper.assertTrue(level.getBlockState(straight).getValue(PipeRackBlock.SHAPE) == PipeRackBlock.Shape.STRAIGHT
                    && level.getBlockState(corner).getValue(PipeRackBlock.SHAPE) == PipeRackBlock.Shape.FRONT_RIGHT
                    && level.getBlockState(corner).getValue(PipeRackBlock.FACING) == Direction.SOUTH
                    && level.getBlockState(turned).getValue(PipeRackBlock.SHAPE) == PipeRackBlock.Shape.STRAIGHT, "The racks did not take their shapes: " + level.getBlockState(corner));
            // The route the client searches: into the rack run, round its corner, out to the far tank.
            var start = new PipeAnchor.Click(west, Direction.EAST);
            var end = new PipeAnchor.Click(south, Direction.NORTH);
            double outside = com.wormzjl.icheme.science.equipment.PipeSizes.outside(.1);
            var from = PipeAnchor.resolve(level, start, outside).anchor();
            var to = PipeAnchor.resolve(level, end, outside).anchor();
            // Aimed on the empty straight rack's tier (owner 2026-10-26, "Aim on the tier"): near its east face and its
            // left (north) side, the slot is position 0, passing through the east face and open at the west.
            var aimed = PipeAnchor.resolve(level, new PipeAnchor.Click(straight, Direction.UP, new net.minecraft.world.phys.Vec3(.9, .37, .3)), outside).anchor();
            helper.assertTrue(aimed != null && aimed.kind() == PipeAnchor.Kind.RACK && new RackGeometry.Aim(0, Direction.EAST.ordinal(), Direction.WEST.ordinal(), true).equals(aimed.aim())
                    && aimed.leaving() == Direction.EAST.ordinal(), "The aimed slot: " + aimed);
            var route = PipeRoute.search(from.end(), from.leaving(), to.end(), outside, PipeAnchor.space(level), PipeRoute.Limits.DEFAULT);
            var path = List.of(first, straight, corner, turned, last);
            helper.assertTrue(route.found() && route.cells().equals(path.stream().map(PipeAnchor::cell).toList()), "The route does not follow the racks: " + route);
            // One tier lane through the run and round the corner, each rack numbering it from its own facing's left.
            var options = route.options();
            helper.assertTrue(options.get(0) == -1 && options.get(4) == -1 && options.subList(1, 4).stream().allMatch(o -> o >= 0 && RackGeometry.tier(o) && RackGeometry.level(o) == RackGeometry.TIER),
                    "Not one lane through the racks: " + options);
            helper.assertTrue(LayingTestCommands.lay(player, InteractionHand.MAIN_HAND, start, end, path, route.options()) == null, "The line was refused");
            var laidPaint = new WorldTopologyLedger.LinePaint(SKY_BLUE, FLAME_RED);
            for (var cell : List.of(first, last))
                helper.assertTrue(level.getBlockEntity(cell) instanceof FluidDeviceBlockEntity pipe && pipe.paint() == SKY_BLUE && pipe.secondary() == FLAME_RED, "Laid pipe " + cell.toShortString() + " not painted");
            for (var cell : List.of(straight, corner, turned)) {
                var lane = ((PipeRackBlockEntity) level.getBlockEntity(cell)).lanes().getFirst();
                helper.assertTrue(lane.paint() == SKY_BLUE && lane.secondary() == FLAME_RED, "Lane at " + cell.toShortString() + " not painted");
                helper.assertTrue(laidPaint.equals(world.linePaint(lane.identity())), "The registry does not hold the lane's paint at " + cell.toShortString());
            }
            // Registry first (batch 2026-11-03-save-corruption): the paint is the registry's, the blocks copy it at bind. A
            // copy that differs takes the registry's; a painted block whose line the registry holds bare teaches it.
            var firstPipe = (FluidDeviceBlockEntity) level.getBlockEntity(first);
            long firstLine = firstPipe.fluidIdentity();
            helper.assertTrue(laidPaint.equals(world.linePaint(firstLine)), "The registry does not hold the pipe's paint: " + world.linePaint(firstLine));
            world.paint(firstLine, FLAME_RED, FLAME_RED);
            firstPipe.bind(world, world.registrations().get(firstLine).device());
            helper.assertTrue(firstPipe.paint() == FLAME_RED && firstPipe.secondary() == FLAME_RED, "The pipe did not take the registry's paint");
            world.paint(firstLine, Paint.BARE, Paint.BARE);
            firstPipe.bind(world, world.registrations().get(firstLine).device());
            helper.assertTrue(new WorldTopologyLedger.LinePaint(FLAME_RED, FLAME_RED).equals(world.linePaint(firstLine)), "The painted pipe did not teach the registry");
            world.paint(firstLine, SKY_BLUE, FLAME_RED);
            firstPipe.bind(world, world.registrations().get(firstLine).device());
            // Aimed at the laid lane's slot from under the tier, the nearest free slot is taken instead.
            var laid = ((PipeRackBlockEntity) level.getBlockEntity(straight)).lanes().getFirst();
            double across = RackGeometry.centre(RackGeometry.position(laid.option()), laid.width());
            var beside = PipeAnchor.resolve(level, new PipeAnchor.Click(straight, Direction.UP, new net.minecraft.world.phys.Vec3(.9, .37, across)), outside).anchor();
            helper.assertTrue(beside != null && beside.aim() != null && beside.aim().option() != laid.option() && beside.aim().fits(), "Aimed at a taken slot: " + beside);
            helper.assertTrue(player.getInventory().countItem(ModItems.FLUID_PIPE.get()) == 1, "Not one pipe item per cell, lanes included");
            int[] expected = {1 << Direction.WEST.ordinal() | 1 << Direction.EAST.ordinal(), 1 << Direction.WEST.ordinal() | 1 << Direction.SOUTH.ordinal(),
                    1 << Direction.NORTH.ordinal() | 1 << Direction.SOUTH.ordinal()};
            for (int i = 0; i < 3; i++) {
                var rack = (PipeRackBlockEntity) level.getBlockEntity(path.get(i + 1));
                int option = options.get(i + 1);
                helper.assertTrue(rack.lanes().size() == 1 && rack.lanes().getFirst().option() == option && rack.lanes().getFirst().joints() == expected[i]
                        && rack.drawnLanes().getFirst().joined() == expected[i], "Rack " + path.get(i + 1).toShortString() + " lanes " + rack.lanes() + " drawn " + rack.drawnLanes());
                var record = world.registrations().get(rack.lanes().getFirst().identity());
                helper.assertTrue(record != null && record.device().position().lane() == option + 1 && record.device().slots() == 1
                        && record.device().points() == RackGeometry.points(rack.rack(), rack.drawnLanes().getFirst()), "Lane not registered on its option and points: " + record);
            }
            helper.assertTrue(connected(level, first, Direction.WEST) && connected(level, first, Direction.EAST) && connected(level, last, Direction.NORTH) && connected(level, last, Direction.SOUTH),
                    "The plain ends do not join the tanks and the lanes");
            // W4: the plain ends are transition pipes to the lane's point, off centre as every resting 4" line's is; a tee
            // there would cut the lane off.
            for (var at : List.of(first, last))
                helper.assertTrue(level.getBlockEntity(at) instanceof FluidDeviceBlockEntity pipe && pipe.transition(), "Not a transition pipe at " + at.toShortString());
            helper.assertTrue(PipeAnchor.resolve(level, new PipeAnchor.Click(first, Direction.UP), outside).refusal() == PipeAnchor.Refusal.TRANSITION, "A tee beside a rack lane was offered");
            long westTank = world.at(position(level, west)).orElseThrow().device().id(), southTank = world.at(position(level, south)).orElseThrow().device().id();
            helper.assertTrue(joined(world, westTank, southTank), "The tanks are not one island through the racks");

            // D9: a rack carrying a lane stands; one lane comes out alone, its neighbours keep their joints towards it.
            helper.assertTrue(!player.gameMode.destroyBlock(straight) && level.getBlockState(straight).getBlock() instanceof PipeRackBlock && ((PipeRackBlockEntity) level.getBlockEntity(straight)).lanes().size() == 1,
                    "A rack with a lane was broken");
            var cornerRack = (PipeRackBlockEntity) level.getBlockEntity(corner);
            long cornerLane = cornerRack.lanes().getFirst().identity();
            helper.assertTrue(LayingTestCommands.dismantle(player, InteractionHand.MAIN_HAND, onLane(corner, cornerRack, 0)) == null, "The lane dismantle was refused");
            helper.assertTrue(cornerRack.lanes().isEmpty() && world.at(position(level, corner).withLane(options.get(2) + 1)).isEmpty(), "The corner lane remains");
            helper.assertTrue(level.getBlockState(corner).getValue(PipeRackBlock.SHAPE) == PipeRackBlock.Shape.FRONT_RIGHT, "The empty corner lost its shape");
            helper.assertTrue(player.getInventory().countItem(ModItems.FLUID_PIPE.get()) == 2, "The lane's pipe was not refunded");
            var straightRack = (PipeRackBlockEntity) level.getBlockEntity(straight);
            helper.assertTrue(straightRack.lanes().getFirst().joints() == expected[0] && straightRack.drawnLanes().getFirst().joined() == 1 << Direction.WEST.ordinal(),
                    "The lane next to the gap did not become an open end: " + straightRack.drawnLanes());
            helper.assertTrue(straightRack.openFaces(0) == 1 << Direction.EAST.ordinal(), "The lane's open end is not towards the gap");
            helper.assertTrue(!joined(world, westTank, southTank), "The tanks are still joined across the gap");
            // The removal applied (the tanks parted): the lane's paint left the registry with it.
            helper.assertTrue(world.linePaint(cornerLane) == null, "The removed lane's paint stayed in the registry");

            // A one-cell lane from one open end to the other: both lanes keep their joints, the gap lane takes the corner.
            var refill = LayingTestCommands.lay(player, InteractionHand.MAIN_HAND, onLane(straight, straightRack, 0), onLane(turned, (PipeRackBlockEntity) level.getBlockEntity(turned), 0), List.of(corner), List.of(options.get(2)));
            helper.assertTrue(refill == null, "The gap was not refilled: " + refill);
            helper.assertTrue(cornerRack.lanes().getFirst().paint() == SKY_BLUE, "The refilled lane is not painted");
            helper.assertTrue(cornerRack.lanes().size() == 1 && cornerRack.lanes().getFirst().joints() == expected[1] && cornerRack.drawnLanes().getFirst().joined() == expected[1],
                    "The refilled corner lane " + cornerRack.drawnLanes());
            helper.assertTrue(joined(world, westTank, southTank), "The tanks are not joined again");
            helper.killAllEntities();
            helper.succeed();
        } finally {
            for (var at : placed) level.removeBlock(at, false);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "rack-grid-stacking")
    public static void aRackItemPlacesTwoTiersThroughAnEmptyBay(GameTestHelper helper) {
        var level = helper.getLevel();
        var base = helper.absolutePos(new BlockPos(2, 1, 2));
        var rack = ModBlocks.PIPE_RACK.get();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "RackStackingTest"));
        player.setGameMode(GameType.SURVIVAL);
        var hand = InteractionHand.MAIN_HAND;
        // The ray is between the corner posts and beside both floor ties throughout the bay.
        var bay = Vec3.atLowerCornerOf(base).add(5.0 / 16, .01, 5.0 / 16);
        var eye = bay.add(0, 3.25, 0);
        var rackStack = new ItemStack(ModItems.PIPE_RACK.get(), 2);
        level.setBlock(base, rack.defaultBlockState(), 3);
        try {
            player.setPos(eye.x, eye.y - player.getEyeHeight(), eye.z);
            for (var held : List.of(ItemStack.EMPTY, new ItemStack(ModItems.PIPE_LAYING_TOOL.get()))) {
                player.setItemInHand(hand, held);
                var hit = level.clip(new ClipContext(eye, bay, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
                helper.assertTrue(hit.getType() == HitResult.Type.MISS, "The open bay should only catch a rack placement aim: " + hit);
            }
            player.setItemInHand(hand, rackStack);
            var collider = level.clip(new ClipContext(eye, bay, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            helper.assertTrue(collider.getType() == HitResult.Type.MISS, "Holding a rack should leave the bay's physical opening clear");

            for (int tier = 0; tier < 2; tier++) {
                var lower = base.above(tier);
                var from = eye.add(0, tier, 0);
                player.setPos(from.x, from.y - player.getEyeHeight(), from.z);
                var hit = level.clip(new ClipContext(from, bay.add(0, tier, 0), ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE, player));
                helper.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(lower)
                                && hit.getDirection() == Direction.UP,
                        "The rack placement aim missed the top of tier " + tier + ": " + hit);
                var placed = rackStack.useOn(new UseOnContext(player, hand, hit));
                helper.assertTrue(placed.consumesAction() && level.getBlockState(lower.above()).is(rack),
                        "The rack item refused to stack above tier " + tier);
            }
            helper.assertTrue(rackStack.isEmpty(), "Stacking two tiers should use two rack items");
            helper.succeed();
        } finally {
            for (int tier = 2; tier >= 0; tier--) level.removeBlock(base.above(tier), false);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "rack-grid-climbing")
    public static void exposedRackSidesClimbFromOutsideAndThroughStackedBays(GameTestHelper helper) {
        var level = helper.getLevel();
        var base = helper.absolutePos(new BlockPos(2, 1, 2));
        var upper = base.above();
        var joined = base.east();
        var support = ModBlocks.PIPE_RACK.get().defaultBlockState();
        level.setBlock(base, support, 3);
        level.setBlock(upper, support, 3);
        level.setBlock(joined, support, 3);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "RackClimbTest"));
        player.setGameMode(GameType.SURVIVAL);
        try {
            player.setPos(base.getX() - .45, base.getY() + .4, base.getZ() + .06);
            player.move(MoverType.SELF, new Vec3(.3, 0, 0));
            helper.assertTrue(player.horizontalCollision && player.blockPosition().equals(base.west())
                            && player.onClimbable() && player.getLastClimbablePos().orElseThrow().equals(base),
                    "The player should catch the exposed rack while pressing against its post from outside");
            // The same place without pushing into the post (walking or sprinting past): no ladder, so no slowdown and the fall is kept.
            player.horizontalCollision = false;
            helper.assertTrue(!player.onClimbable(), "Beside the rack without pushing into it, the player is not on a ladder");
            player.horizontalCollision = true;
            double outside = player.getX();
            player.setPos(outside, upper.getY(), base.getZ() + .06);
            helper.assertTrue(player.onClimbable() && player.getLastClimbablePos().orElseThrow().equals(upper),
                    "Climbing should continue at the next rack tier");
            player.setPos(outside, upper.getY() + 1, base.getZ() + .06);
            helper.assertTrue(!player.onClimbable(), "Climbing should end above the rack");

            player.setPos(base.getX() + .98, base.getY() + .4, base.getZ() + .5);
            helper.assertTrue(!player.onClimbable(), "The shared edge between adjacent racks is not a ladder");
            player.setPos(base.getX() + .5, base.getY() + .4, base.getZ() + .5);
            helper.assertTrue(!player.onClimbable(), "The centre of the bay is not a ladder");
            player.setPos(base.getX() - .6, base.getY() + .4, base.getZ() + .5);
            helper.assertTrue(!player.onClimbable(), "The player must stay within reach of the exposed side");
            helper.succeed();
        } finally {
            level.removeBlock(upper, false);
            level.removeBlock(joined, false);
            level.removeBlock(base, false);
        }
    }

    /**
     * The rack's steel since 2026-12-29: a bay on the ground is a flat sill, and the columns stand in the legs under a raised tier. A
     * leg under a turn is a tower, a column at each corner; where the tier does not turn, the leg has columns on its open sides alone.
     */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "rack-grid-center")
    public static void aLegIsATowerOnlyWhileItsTierTurnsAndNoPostStandsOnTheGround(GameTestHelper helper) {
        var level = helper.getLevel();
        var leg = helper.absolutePos(new BlockPos(3, 1, 3));
        var support = ModBlocks.PIPE_RACK.get().defaultBlockState();
        var turn = List.of(leg, leg.east(), leg.south());
        var fourth = leg.south().east();
        helper.startSequence()
                .thenExecute(() -> turn.forEach(bay -> level.setBlock(bay, support, 3)))
                .thenIdle(1)
                .thenExecute(() -> {
                    assertFlatSills(helper, turn);
                    level.setBlock(fourth, support, 3);
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    assertFlatSills(helper, List.of(leg, leg.east(), leg.south(), fourth));
                    for (var bay : List.of(leg.east(), leg.south(), fourth)) level.removeBlock(bay, false);
                    // The same turn one block up, on the north-west bay as its leg.
                    turn.forEach(bay -> level.setBlock(bay.above(), support, 3));
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    assertColumns(helper, leg, true, "A leg under a turn");
                    level.setBlock(fourth.above(), support, 3);
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    // Two bays by two turn nowhere: the bay over the leg is open to the west and the north, which meet at one corner.
                    assertColumns(helper, leg, false, "A leg under the corner of a two-by-two tier");
                    level.removeBlock(fourth.above(), false);
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    assertColumns(helper, leg, true, "A leg under a turn that came back");
                    turn.forEach(bay -> level.removeBlock(bay.above(), false));
                    level.removeBlock(leg, false);
                })
                .thenSucceed();
    }

    /** Each rack bay's collision is its sill at the floor: no post at any corner. */
    private static void assertFlatSills(GameTestHelper helper, List<BlockPos> bays) {
        for (var bay : bays) {
            var shape = helper.getLevel().getBlockState(bay).getCollisionShape(helper.getLevel(), bay);
            helper.assertTrue(!shape.isEmpty() && shape.max(Direction.Axis.Y) < .1, "Steel stands in a rack bay on the ground at " + bay + ": " + shape);
        }
    }

    /** At half its height, a leg has a column at its north-west corner, and at its other three corners as {@code tower} says. */
    private static void assertColumns(GameTestHelper helper, BlockPos leg, boolean tower, String what) {
        var shape = helper.getLevel().getBlockState(leg).getCollisionShape(helper.getLevel(), leg);
        for (boolean east : new boolean[]{false, true}) for (boolean south : new boolean[]{false, true}) {
            double x = east ? .95 : .01, z = south ? .95 : .01;
            boolean stands = Shapes.joinIsNotEmpty(shape, Shapes.box(x, .45, z, x + .04, .55, z + .04), BooleanOp.AND);
            helper.assertTrue(stands == (tower || !east && !south), what + (stands ? " has a" : " has no") + " column at its "
                    + (south ? "south-" : "north-") + (east ? "east" : "west") + " corner");
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "rack-grid-routing")
    public static void twoOutsideEdgeClicksLayOneDirectRunInsideTheRacks(GameTestHelper helper) {
        var level = helper.getLevel();
        var a = helper.absolutePos(new BlockPos(1, 1, 1));
        var b = a.east();
        var grid = ModBlocks.PIPE_RACK.get().defaultBlockState();
        level.setBlock(a, grid, 3);
        level.setBlock(b, grid, 3);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "RackRouteTest"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(a.getX() + 1, a.getY(), a.getZ() - 1);
        var hand = InteractionHand.MAIN_HAND;
        var tool = new ItemStack(ModItems.PIPE_LAYING_TOOL.get());
        player.setItemInHand(hand, tool);
        player.getInventory().add(new ItemStack(ModItems.FLUID_PIPE.get(), 2));
        try {
            var first = new PipeAnchor.Click(a, Direction.UP, new Vec3(.10, .01, .70));
            var last = new PipeAnchor.Click(b, Direction.UP, new Vec3(.90, .01, .70));
            var preview = LineLaying.search(level, LineTarget.of(first), LineTarget.of(last), LineProfile.FLUID.settings(tool));
            helper.assertTrue(preview.refusal() == null && preview.layout() != null
                            && preview.route().cells().equals(List.of(PipeAnchor.cell(a), PipeAnchor.cell(b))),
                    "The preview left the two adjacent racks: " + preview.route());
            var refusal = LayingTestCommands.lay(player, hand, first, last, List.of(a, b), preview.route().options());
            helper.assertTrue(refusal == null, "The server refused the interior route: " + refusal);
            var firstRack = (PipeRackBlockEntity) level.getBlockEntity(a);
            var lastRack = (PipeRackBlockEntity) level.getBlockEntity(b);
            helper.assertTrue(firstRack.lanes().getFirst().joints() == 1 << Direction.EAST.ordinal()
                            && lastRack.lanes().getFirst().joints() == 1 << Direction.WEST.ordinal()
                            && player.getInventory().countItem(ModItems.FLUID_PIPE.get()) == 0,
                    "The new lanes should join through the shared face and consume two pipes");
            helper.succeed();
        } finally {
            level.removeBlock(a, false);
            level.removeBlock(b, false);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "rack-grid-seam")
    public static void aWidePipeUsesBothGridSupportsAndComesOutFromEitherSide(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var owner = helper.absolutePos(new BlockPos(2, 1, 2));
        var flank = owner.west();
        var support = ModBlocks.PIPE_RACK.get().defaultBlockState();
        level.setBlock(owner, support, 3);
        level.setBlock(flank, support, 3);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PipeRackSpanTest"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(owner.getX() + .5, owner.getY(), owner.getZ() - 1.5);
        var tool = new ItemStack(ModItems.PIPE_LAYING_TOOL.get());
        double bore = PipeSizes.MAX_LINE_BORE;
        tool.set(ModItems.PIPE_LAYING_SETTINGS.get(), new PipeLayingToolItem.Settings(bore));
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        player.getInventory().add(new ItemStack(ModItems.FLUID_PIPE.get()));
        try {
            var click = new PipeAnchor.Click(owner, Direction.UP, new Vec3(.3, .5, .1));
            for (var upper : List.of(owner.above(), flank.above())) {
                level.setBlock(upper, Blocks.STONE.defaultBlockState(), 3);
                helper.assertTrue(PipeAnchor.resolve(level, click, PipeSizes.outside(bore)).anchor() == null,
                        "A solid in either upper cell must obstruct a wide pipe");
                level.removeBlock(upper, false);
            }
            var resolved = PipeAnchor.resolve(level, click, PipeSizes.outside(bore));
            var anchor = resolved.anchor();
            helper.assertTrue(anchor != null && anchor.aim() != null
                            && RackGeometry.seamSide(anchor.aim().option()) == Direction.WEST.ordinal(),
                    "The paired racks do not accept the widest pipe: " + resolved);
            var refusal = LayingTestCommands.lay(player, InteractionHand.MAIN_HAND, click, click,
                    List.of(owner), List.of(anchor.aim().option()));
            helper.assertTrue(refusal == null, "The wide pipe lay was refused: " + refusal);
            var ownerRack = (PipeRackBlockEntity) level.getBlockEntity(owner);
            var flankRack = (PipeRackBlockEntity) level.getBlockEntity(flank);
            var installed = ownerRack.lanes().getFirst();
            helper.assertTrue(ownerRack.lanes().size() == 1 && flankRack.lanes().isEmpty() && flankRack.hasSpanningLane(),
                    "The wide pipe did not reserve the neighboring support");
            var rooms = PipeAnchor.space(level);
            var hand = InteractionHand.MAIN_HAND;
            var stone = new ItemStack(Items.STONE, 2);
            var framing = new ItemStack(ModItems.PIPE_RACK.get(), 2);
            for (var lower : List.of(owner, flank)) {
                var upper = lower.above();
                helper.assertTrue(PipeRackBlockEntity.seamHeadroomReserved(level, upper)
                                && rooms.room(PipeAnchor.cell(upper)).admit() == PipeRoute.Admit.BLOCKED,
                        "The wide pipe must reserve both upper bays while they are empty");
                var hit = new BlockHitResult(Vec3.atBottomCenterOf(upper), Direction.UP, lower, false);
                player.setItemInHand(hand, stone);
                stone.useOn(new UseOnContext(player, hand, hit));
                helper.assertTrue(level.isEmptyBlock(upper), "A solid block filled the reserved headroom");
                player.setItemInHand(hand, framing);
                var framed = framing.useOn(new UseOnContext(player, hand, hit));
                helper.assertTrue(framed.consumesAction() && level.getBlockState(upper).is(ModBlocks.PIPE_RACK.get())
                                && rooms.room(PipeAnchor.cell(upper)).admit() == PipeRoute.Admit.BLOCKED,
                        "An empty grid rack should frame the opening without offering a lane");
            }
            var upperOwner = (PipeRackBlockEntity) level.getBlockEntity(owner.above());
            var upperFlank = (PipeRackBlockEntity) level.getBlockEntity(flank.above());
            helper.assertTrue(upperOwner.wideHeadroom() == (1 << Direction.WEST.ordinal())
                            && upperFlank.wideHeadroom() == (1 << Direction.EAST.ordinal()),
                    "The two upper frames do not show the shared opening");
            double small = .05;
            var spareClick = new PipeAnchor.Click(flank, Direction.UP, new Vec3(.15, .5, .1));
            var spare = PipeAnchor.resolve(level, spareClick, PipeSizes.outside(small)).anchor();
            helper.assertTrue(spare != null && spare.aim() != null, "The spare lower side must remain available");
            tool.set(ModItems.PIPE_LAYING_SETTINGS.get(), new PipeLayingToolItem.Settings(small));
            player.setItemInHand(hand, tool);
            player.getInventory().add(new ItemStack(ModItems.FLUID_PIPE.get()));
            var spareRefused = LayingTestCommands.lay(player, hand, spareClick, spareClick, List.of(flank), List.of(spare.aim().option()));
            helper.assertTrue(spareRefused == null && flankRack.lanes().size() == 1 && flankRack.hasSpanningLane(),
                    "A small pipe could not occupy the spare lower rack space: " + spareRefused);
            tool.set(ModItems.PIPE_LAYING_SETTINGS.get(), new PipeLayingToolItem.Settings(bore));
            var fromFlank = new PipeAnchor.Click(flank, Direction.UP, new Vec3(.95, .5, .5));
            var removed = LayingTestCommands.dismantle(player, InteractionHand.MAIN_HAND, fromFlank);
            helper.assertTrue(removed == null, "The wide pipe could not be dismantled from the neighboring support: " + removed);
            helper.assertTrue(ownerRack.lanes().isEmpty() && !flankRack.hasSpanningLane()
                    && !world.registrations().containsKey(installed.identity()), "Dismantling left a rack lane or span behind");
            helper.assertTrue(upperOwner.wideHeadroom() == 0 && upperFlank.wideHeadroom() == 0
                            && rooms.room(PipeAnchor.cell(owner.above())).admit() == PipeRoute.Admit.RACK
                            && rooms.room(PipeAnchor.cell(flank.above())).admit() == PipeRoute.Admit.RACK,
                    "Dismantling did not release both upper bays");
            helper.assertTrue(level.getBlockState(owner).is(ModBlocks.PIPE_RACK.get()) && level.getBlockState(flank).is(ModBlocks.PIPE_RACK.get())
                    && player.getInventory().countItem(ModItems.FLUID_PIPE.get()) == 1, "Dismantling should keep both supports and return one pipe");
            helper.succeed();
        } finally {
            level.removeBlock(owner.above(), false);
            level.removeBlock(flank.above(), false);
            level.removeBlock(owner, false);
            level.removeBlock(flank, false);
        }
    }

    /**
     * Owner report 2026-10-27: a one-block pipe laid on a rack showed only after the world was reopened. Its lane has no
     * joint, so nothing the rack draws changed and the copy was never sent. Laid now, the rack is queued in its chunk's
     * block updates, which reach the clients at the end of the tick.
     */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "pipe-laying")
    public static void aOneBlockLaneOnARackIsSentToTheClients(GameTestHelper helper) {
        var level = helper.getLevel();
        var cell = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(cell, ModBlocks.PIPE_RACK.get().defaultBlockState()
                .setValue(PipeRackBlock.SHAPE, PipeRackBlock.Shape.STRAIGHT).setValue(PipeRackBlock.FACING, Direction.EAST), 3);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PipeRackOneBlockTest"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(cell.getX() + .5, cell.getY(), cell.getZ() - 1.5);
        var tool = new ItemStack(ModItems.PIPE_LAYING_TOOL.get());
        tool.set(ModItems.PIPE_LAYING_SETTINGS.get(), new PipeLayingToolItem.Settings(.1));
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        player.getInventory().add(new ItemStack(ModItems.FLUID_PIPE.get(), 1));
        // Two ticks on, the placing update has gone out: whatever is queued after the lay, the lay queued.
        helper.runAfterDelay(2, () -> {
            try {
                helper.assertTrue(!queued(level, cell), "The rack's placing update is still queued");
                // Both clicks on one slot of the tier: position 0, near the east face (as in the corner test).
                var click = new PipeAnchor.Click(cell, Direction.UP, new net.minecraft.world.phys.Vec3(.9, .37, .3));
                var refusal = LayingTestCommands.lay(player, InteractionHand.MAIN_HAND, click, click, List.of(cell), List.of(RackGeometry.option(0, RackGeometry.TIER)));
                helper.assertTrue(refusal == null, "The one-block lane was refused: " + refusal);
                var rack = (PipeRackBlockEntity) level.getBlockEntity(cell);
                helper.assertTrue(rack.lanes().size() == 1 && rack.lanes().getFirst().joints() == 0 && rack.lanes().getFirst().arms() == ALONG_X, "The one-block lane: " + rack.lanes());
                helper.assertTrue(queued(level, cell), "The one-block lane was not sent to the clients");
                helper.assertTrue(LayingTestCommands.dismantle(player, InteractionHand.MAIN_HAND, onLane(cell, rack, 0)) == null, "The one-block lane did not come out");
                helper.killAllEntities();
                helper.succeed();
            } finally {
                level.removeBlock(cell, false);
            }
        });
    }

    /**
     * Owner decision 2026-10-27 (batch 2026-10-26-multi-machine-framework, NOZZLE_ROOM_GATE_REVIEW option (C)): a column's
     * nozzle takes a pipe up to the largest its place clears. On a 0.5 m column the reflux's neck is wider than the cladding
     * above 0.25 m: the tool's anchor there refuses a larger line and takes that one, and a pipe in front of the nozzle
     * takes no more. The column comes out whole, its registration with it.
     */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "pipe-laying")
    public static void aColumnNozzleTakesNoLargerPipeThanItsPlaceClears(GameTestHelper helper) {
        var level = helper.getLevel();
        var shape = EquipmentShape.column(.5, new ColumnTrays(3, 2, List.of(), List.of(), List.of()), EquipmentShape.Heading.NORTH, EquipmentShape.minimumSkirt(.5));
        var origin = helper.absolutePos(new BlockPos(1, 1, 1));
        EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, Integer.MAX_VALUE);
        var vessel = new EquipmentStructure.Vessel(origin, shape);
        try {
            var port = ShapeRasterizer.ports(shape).stream().filter(p -> shape.nozzles().get(p.nozzle()).role() == EquipmentShape.Role.REFLUX).findFirst().orElseThrow();
            var cell = origin.offset(port.cell().x(), port.cell().y(), port.cell().z());
            var face = Direction.fromDelta(port.dx(), port.dy(), port.dz());
            double largest = NozzleBore.largest(shape, port.nozzle());
            helper.assertTrue(Math.abs(largest - .25) < 1e-9, "The 0.5 m column's reflux takes " + largest + " m, not 0.25 m");
            var click = new PipeAnchor.Click(cell, face);
            var refused = PipeAnchor.resolve(level, click, PipeSizes.outside(largest + NozzleBore.STEP));
            helper.assertTrue(refused.anchor() == null && refused.refusal() == PipeAnchor.Refusal.NOZZLE_SIZE, "A larger line at the reflux: " + refused);
            var taken = PipeAnchor.resolve(level, click, PipeSizes.outside(largest));
            helper.assertTrue(taken.anchor() != null && taken.anchor().kind() == PipeAnchor.Kind.NOZZLE, "The reflux's own largest line: " + taken);
            double beside = EquipmentShellBlockEntity.largestBoreBeside(level, cell.relative(face), PhysicalFluidTopology.ALL_FACES);
            helper.assertTrue(Math.abs(beside - largest) < 1e-9, "A pipe in front of the reflux takes " + beside + " m");
        } finally {
            EquipmentTestCleanup.remove(level, vessel.controller());
        }
        helper.runAfterDelay(2, () -> {
            var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
            for (var record : world.registrations().values()) {
                var p = record.device().position();
                helper.assertTrue(p.x() < origin.getX() - 1 || p.x() > origin.getX() + 4 || p.z() < origin.getZ() - 1 || p.z() > origin.getZ() + 4
                        || p.y() < origin.getY() - 1 || p.y() > origin.getY() + 32, "A registration stayed behind at " + p);
            }
            helper.assertTrue(!(level.getBlockEntity(vessel.controller()) instanceof EquipmentShellBlockEntity), "The column stayed");
            helper.succeed();
        });
    }

    /** Whether the block at {@code at} is queued in its chunk's block updates, which go to the clients at the end of the tick. */
    private static boolean queued(net.minecraft.server.level.ServerLevel level, BlockPos at) {
        var holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(net.minecraft.world.level.ChunkPos.asLong(at));
        it.unimi.dsi.fastutil.shorts.ShortSet[] sections = net.neoforged.fml.util.ObfuscationReflectionHelper.getPrivateValue(net.minecraft.server.level.ChunkHolder.class, holder, "changedBlocksPerSection");
        var section = sections[level.getSectionIndex(at.getY())];
        return section != null && section.contains(net.minecraft.core.SectionPos.sectionRelativePos(at));
    }

    /** A click on the middle of lane {@code index}'s first arm. */
    private static PipeAnchor.Click onLane(BlockPos at, PipeRackBlockEntity rack, int index) {
        var box = RackGeometry.boxes(rack.rack(), rack.drawnLanes().get(index)).getFirst();
        return new PipeAnchor.Click(at, Direction.UP, new net.minecraft.world.phys.Vec3((box[0] + box[3]) / 2, (box[1] + box[4]) / 2, (box[2] + box[5]) / 2));
    }

    /** Whether the two tanks lie in one island once the queued topology applies. */
    private static boolean joined(FluidWorldAuthority world, long a, long b) {
        return world.diagnosticSnapshots().stream().anyMatch(s -> s.graph().reservoirs().stream().anyMatch(n -> n.id() == a) && s.graph().reservoirs().stream().anyMatch(n -> n.id() == b));
    }

    /** A plain line laid with the tool in the main hand: no cell is a rack lane. */
    static net.minecraft.network.chat.Component lay(net.minecraft.server.level.ServerPlayer player, BlockPos start, Direction startFace, BlockPos end, Direction endFace, List<BlockPos> cells) {
        return LayingTestCommands.lay(player, InteractionHand.MAIN_HAND, new PipeAnchor.Click(start, startFace), new PipeAnchor.Click(end, endFace), cells, java.util.Collections.nCopies(cells.size(), -1));
    }

    private static boolean connected(net.minecraft.world.level.Level level, BlockPos at, Direction face) {
        var state = level.getBlockState(at);
        return state.getBlock() instanceof FluidDeviceBlock && state.getValue(FluidDeviceBlock.connection(face));
    }

    private static PhysicalFluidTopology.Position position(net.minecraft.world.level.Level level, BlockPos at) {
        return new PhysicalFluidTopology.Position(level.dimension().location().toString(), at.getX(), at.getY(), at.getZ());
    }
}
