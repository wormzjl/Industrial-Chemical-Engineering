package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.item.GaugeSettings;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.Positions;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class AccessoryInstallGameTests {
    private AccessoryInstallGameTests() {}

    private record Fitting(Item item, Instrument.Type type) {}

    @GameTest(template = "empty", timeoutTicks = 80, batch = "accessory-item-install")
    public static void everyInlineFittingInstallsOnAStraightPipeBesideSolidBlocks(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var player = fitter(level);
        var fittings = List.of(
                new Fitting(ModItems.PIPELINE_SIGHT_GLASS.get(), Instrument.Type.SIGHT_GLASS),
                new Fitting(ModItems.PIPELINE_SHUTOFF_VALVE.get(), Instrument.Type.SHUTOFF),
                new Fitting(ModItems.PIPELINE_CHECK_VALVE.get(), Instrument.Type.CHECK),
                new Fitting(ModItems.PRESSURE_CONTROL_VALVE.get(), Instrument.Type.PRESSURE_VALVE),
                new Fitting(ModItems.INLINE_FILTER.get(), Instrument.Type.FILTER),
                new Fitting(ModItems.FLUID_PUMP.get(), Instrument.Type.PUMP),
                new Fitting(ModItems.FLUID_COMPRESSOR.get(), Instrument.Type.COMPRESSOR),
                new Fitting(ModItems.ORIFICE_PLATE.get(), Instrument.Type.ORIFICE),
                new Fitting(ModItems.AUTOMATED_SHUTOFF_VALVE.get(), Instrument.Type.ACTUATED_VALVE));
        var placed = new ArrayList<BlockPos>();
        try {
        for (int i = 0; i < fittings.size(); i++) {
            var fitting = fittings.get(i);
            var pos = helper.absolutePos(new BlockPos(3, 9 + i / 3 * 3, 3 + i % 3 * 3));
            var pipe = straightPipe(level, world, pos);
            placed.addAll(List.of(pos.west(), pos, pos.east(), pos.north(), pos.above()));
            long id = pipe.fluidIdentity();
            level.setBlock(pos.north(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(pos.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);

            var stack = new ItemStack(fitting.item(), 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var south = pos.getCenter().add(0, 0, .55);
            aim(player, south.add(0, 0, 1.5), south);
            var hit = new BlockHitResult(south, Direction.SOUTH, pos, false);
            var result = stack.getItem().onItemUseFirst(stack, new UseOnContext(player, InteractionHand.MAIN_HAND, hit));

            var installed = world.instruments().fitting(id);
            helper.assertTrue(result.consumesAction() && installed == fitting.type(),
                    "Could not install " + fitting.type() + " beside solid blocks");
            helper.assertTrue(stack.getCount() == 1 && level.getBlockEntity(pos) == pipe && pipe.fluidIdentity() == id,
                    "Installing " + fitting.type() + " did not preserve the pipe or consume one item");
            var state = level.getBlockState(pos);
            helper.assertTrue(state.getValue(FluidDeviceBlock.connection(Direction.WEST))
                            && state.getValue(FluidDeviceBlock.connection(Direction.EAST)),
                    "Installing " + fitting.type() + " changed the straight pipe's connections");
            helper.assertTrue(level.getBlockState(pos.north()).is(Blocks.STONE) && level.getBlockState(pos.above()).is(Blocks.STONE),
                    "Installing " + fitting.type() + " changed an adjacent block");
        }
        } finally {
            clear(level, placed);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "accessory-item-install")
    public static void aPipeSafetyValveInstallsFromThePipeOrItsPlaceInSight(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var player = fitter(level);
        var placed = new ArrayList<BlockPos>();
        try {
        for (boolean aimAtPipe : List.of(false, true)) {
            var pos = helper.absolutePos(new BlockPos(3, 3, aimAtPipe ? 8 : 3));
            var pipe = straightPipe(level, world, pos);
            placed.addAll(List.of(pos.west(), pos, pos.east(), pos.above()));
            var host = InstrumentHosts.at(level, pos);
            var north = InstrumentHosts.ReliefValve.of(host, Direction.NORTH);
            var preview = north.bounds().getCenter();
            var target = aimAtPipe ? pos.getCenter() : preview;
            var eye = target.add(0, 0, -2.5);
            if (aimAtPipe) {
                // A block beside the pipe that neither the click nor the valve meets.
                level.setBlock(pos.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                aim(player, eye, target);
                helper.assertTrue(InstrumentHosts.pipeReachable(player, host), "The fixture must click the host pipe");
                helper.assertTrue(north.bounds().clip(eye, eye.add(player.getLookAngle().scale(player.blockInteractionRange()))).isEmpty(),
                        "The pipe click must miss the relief preview");
            } else {
                // A wall between the eye and the valve's place: no line of sight, no click on the pipe.
                var wall = BlockPos.containing(target.add(0, 0, -1));
                placed.add(wall);
                level.setBlock(wall, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                aim(player, eye, target);
                var hit = level.clip(new ClipContext(eye, preview, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                helper.assertTrue(hit.getBlockPos().equals(wall) && !InstrumentHosts.pipeReachable(player, host),
                        "The wall must cross the mounting ray");
                var hidden = use(player, ModItems.PRESSURE_SAFETY_VALVE.get());
                helper.assertTrue(!hidden.isEmpty() && !pipe.instruments().safetyValve(),
                        "A pipe safety valve installed on a place hidden behind a wall");
                level.setBlock(wall, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }

            var valve = use(player, ModItems.PRESSURE_SAFETY_VALVE.get());
            helper.assertTrue(valve.isEmpty() && pipe.instruments().safetyValve()
                            && pipe.instruments().reliefFace() == Direction.NORTH,
                    "The pipe safety valve did not install on the selected north outlet");
        }
        } finally {
            clear(level, placed);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "accessory-item-install")
    public static void aDrumTakesBothAnalogGaugesOnlyInSight(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(4, 3, 4));
        var shape = EquipmentShape.drum(3, 3, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 0);
        EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, shape.sizeY());
        var node = ShapeRasterizer.fluidCell(shape);
        var host = InstrumentHosts.at(level, origin.offset(node.x(), node.y(), node.z()));
        var player = fitter(level);
        var placed = new ArrayList<BlockPos>();
        try {
        for (var gauge : List.of(ModItems.PRESSURE_GAUGE.get(), ModItems.TEMPERATURE_GAUGE.get())) {
            var mount = host.mounts().stream().filter(m -> m.kinds().contains(gauge.kind())).findFirst().orElseThrow();
            var target = mount.centre();
            var eye = target.add(0, 0, -3);
            var wall = BlockPos.containing(target.add(0, 0, -2));
            helper.assertTrue(level.getBlockState(wall).isAir(), "The test wall must stand outside the drum");
            placed.add(wall);
            level.setBlock(wall, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            aim(player, eye, target);
            var hit = level.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            helper.assertTrue(hit.getBlockPos().equals(wall), "The wall must cross the mounting ray");
            var hidden = use(player, gauge);
            helper.assertTrue(!hidden.isEmpty() && host.metadata().installed().stream().noneMatch(i -> i.key().mount().equals(mount.id())),
                    "The drum took a " + gauge.kind() + " gauge on a place hidden behind a wall");

            level.setBlock(wall, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            var stack = use(player, gauge);
            helper.assertTrue(stack.isEmpty() && host.metadata().installed().stream().anyMatch(i ->
                            i.key().mount().equals(mount.id()) && i.settings().kind() == gauge.kind()),
                    "The drum did not take its " + gauge.kind() + " gauge in sight");
        }
        } finally {
            clear(level, placed);
            EquipmentTestCleanup.remove(level, origin.offset(node.x(), node.y(), node.z()));
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "accessory-item-install")
    public static void aGaugeInstallsWithItsDialAgainstAStoneBlock(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var player = fitter(level);
        var pos = helper.absolutePos(new BlockPos(3, 3, 3));
        straightPipe(level, world, pos);
        var placed = List.of(pos.west(), pos, pos.east(), pos.above());
        try {
        var host = InstrumentHosts.at(level, pos);
        level.setBlock(pos.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        aim(player, pos.getCenter().add(0, 0, 2.5), pos.getCenter());
        var selection = InstrumentHosts.pipeSelection(player, GaugeSettings.Kind.PRESSURE);
        helper.assertTrue(selection != null && selection.host().identity() == host.identity(), "The fixture must click the host pipe");
        var mount = selection.mount();
        helper.assertTrue(mount.bounds().maxY > pos.getY() + 1.015 && InstrumentHosts.aimed(player, host, mount),
                "The dial must reach into the block above the pipe while the click aims the install");

        // Blocks round an accessory's place do not refuse it: only the aim decides.
        var stack = use(player, ModItems.PRESSURE_GAUGE.get());
        helper.assertTrue(stack.isEmpty() && host.metadata().installed().stream().anyMatch(i -> i.key().mount().equals(mount.id())),
                "A pressure gauge was refused because its dial meets the stone block above the pipe");
        } finally {
            clear(level, placed);
        }
        helper.succeed();
    }

    /**
     * Removes what a test placed: its pipes leave the fluid world with their blocks. A test leaves nothing behind, or a
     * neighbouring plant whose bounds reach into this cell waits for it to leave.
     */
    private static void clear(ServerLevel level, List<BlockPos> placed) {
        for (var at : placed) level.removeBlock(at, false);
    }

    private static FluidDeviceBlockEntity straightPipe(ServerLevel level, FluidWorldAuthority world, BlockPos pos) {
        var state = ModBlocks.FLUID_PIPE.get().defaultBlockState().setValue(FluidDeviceBlock.FACING, Direction.EAST);
        level.setBlock(pos.west(), state, Block.UPDATE_ALL);
        level.setBlock(pos.east(), state, Block.UPDATE_ALL);
        int faces = world.placedFaces(Positions.of(level, pos), TopologyCompiler.Kind.PIPE, PhysicalFluidTopology.Direction.EAST);
        level.setBlock(pos, FluidDeviceBlock.withFaces(state, faces), Block.UPDATE_ALL);
        return (FluidDeviceBlockEntity) level.getBlockEntity(pos);
    }

    private static ServerPlayer fitter(ServerLevel level) {
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "AccessoryFitter"));
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void aim(ServerPlayer player, Vec3 eye, Vec3 at) {
        player.moveTo(eye.x, eye.y - player.getEyeHeight(), eye.z);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, at);
    }

    private static ItemStack use(ServerPlayer player, Item item) {
        var stack = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        item.use(player.level(), player, InteractionHand.MAIN_HAND);
        return stack;
    }
}
