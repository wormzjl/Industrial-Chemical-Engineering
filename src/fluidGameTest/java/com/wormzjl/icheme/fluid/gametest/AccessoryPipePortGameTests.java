package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.world.item.PipeLayingToolItem;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.LineAnchors;
import com.wormzjl.icheme.world.level.block.LineLaying;
import com.wormzjl.icheme.world.level.block.LineProfile;
import com.wormzjl.icheme.world.level.block.LineTarget;
import com.wormzjl.icheme.world.level.block.PipeAnchor;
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

@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class AccessoryPipePortGameTests {
    private AccessoryPipePortGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 80, batch = "accessory-pipe-ports")
    public static void aVesselReliefOutletAndBlanketingInletAnchorLaidPipes(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(5, 4, 5));
        var shape = EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 1);
        EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, shape.sizeY());
        var node = ShapeRasterizer.fluidCell(shape);
        var owner = origin.offset(node.x(), node.y(), node.z());
        var host = InstrumentHosts.at(level, owner);
        var player = builder(level);
        try {
            helper.assertTrue(InstrumentHosts.valvePorts(level, owner.getCenter(), 12).stream().noneMatch(p -> p.owner().equals(owner)),
                    "An unfitted drum exposed an accessory port");
            var relief = InstrumentHosts.ReliefValve.of(host);
            install(helper, player, ModItems.PRESSURE_SAFETY_VALVE.get(), relief.bounds().getCenter(), Direction.valueOf(relief.face().name()));
            var blanket = InstrumentHosts.BlanketValve.of(host);
            install(helper, player, ModItems.GAS_BLANKETING_VALVE.get(), blanket.bounds().getCenter(), Direction.UP);

            var outlet = port(level, owner, Instrument.Type.SAFETY_VALVE);
            var inlet = port(level, owner, Instrument.Type.BLANKET_VALVE);
            helper.assertTrue(outlet.face().name().equals(relief.port().face().name()) && inlet.face() == Direction.UP,
                    "The drum's installed valve ports face the wrong way");
            helper.assertTrue(!outlet.cell().equals(owner) && !inlet.cell().equals(owner),
                    "The test must target separate flange cells beyond the owning block");
            layFromValve(helper, player, outlet, true);
            layFromValve(helper, player, inlet, false);
        } finally {
            EquipmentTestCleanup.remove(level, owner);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "accessory-pipe-ports")
    public static void aPipeLoadedBeforeItsDrumTakesTheReliefFlangeWhenTheDrumLoads(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(5, 4, 5));
        var shape = EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 1);
        EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, shape.sizeY());
        var node = ShapeRasterizer.fluidCell(shape);
        var owner = origin.offset(node.x(), node.y(), node.z());
        var player = builder(level);
        var relief = InstrumentHosts.ReliefValve.of(InstrumentHosts.at(level, owner));
        install(helper, player, ModItems.PRESSURE_SAFETY_VALVE.get(), relief.bounds().getCenter(), Direction.valueOf(relief.face().name()));
        var outlet = port(level, owner, Instrument.Type.SAFETY_VALVE);
        layFromValve(helper, player, outlet, true);
        var entry = outlet.cell().relative(outlet.face());
        var pipe = (FluidDeviceBlockEntity) level.getBlockEntity(entry);
        var shell = level.getBlockEntity(owner);
        // The pipe's chunk loads first: the drum is not in the accessory index when the pipe works out its faces.
        InstrumentHosts.unloaded(shell);
        pipe.refreshFacesAndSync();
        int towardValve = outlet.face().getOpposite().ordinal();
        helper.assertTrue(((int) (pipe.lineOffsets() >>> (10 * towardValve)) & 1023) != outlet.point(),
                "Without its drum indexed the pipe must lose the flange offset, or this test proves nothing");
        InstrumentHosts.loaded(shell);
        helper.runAfterDelay(2, () -> {
            try {
                assertConnected(helper, outlet, entry);
            } finally {
                EquipmentTestCleanup.remove(level, owner);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "accessory-pipe-ports")
    public static void aLaidPipesReliefOutletAnchorsALaidPipe(GameTestHelper helper) {
        pipeReliefOutlet(helper, true);
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "accessory-pipe-ports")
    public static void aLaidPipesReliefOutletJoinsAHandPlacedPipe(GameTestHelper helper) {
        pipeReliefOutlet(helper, false);
    }

    private static void pipeReliefOutlet(GameTestHelper helper, boolean useTool) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var owner = helper.absolutePos(new BlockPos(6, 5, 8));
        var player = builder(level);
        var straightPipe = ModBlocks.FLUID_PIPE.get().defaultBlockState().setValue(FluidDeviceBlock.FACING, Direction.EAST);
        level.setBlock(owner.west(), straightPipe, Block.UPDATE_ALL);
        level.setBlock(owner.east(), straightPipe, Block.UPDATE_ALL);
        aim(player, owner.getCenter().add(0, 0, -2), owner.getCenter());
        equipPipeTool(player);
        var initial = LayingTestCommands.lay(player, InteractionHand.MAIN_HAND,
                new PipeAnchor.Click(owner.west(), Direction.EAST), new PipeAnchor.Click(owner.east(), Direction.WEST),
                List.of(owner), List.of(-1));
        helper.assertTrue(initial == null, "Could not lay the straight host pipe: " + initial);
        var host = (FluidDeviceBlockEntity) level.getBlockEntity(owner);
        int straight = (1 << Direction.WEST.ordinal()) | (1 << Direction.EAST.ordinal());
        helper.assertTrue(host.joints() == straight, "The host pipe must start without a north joint");

        var place = InstrumentHosts.ReliefValve.of(InstrumentHosts.at(level, owner), Direction.NORTH);
        install(helper, player, ModItems.PRESSURE_SAFETY_VALVE.get(), place.bounds().getCenter(), Direction.NORTH);
        var outlet = port(level, owner, Instrument.Type.SAFETY_VALVE);
        var entry = outlet.cell().relative(outlet.face());
        helper.assertTrue(outlet.cell().equals(owner) && outlet.face() == Direction.NORTH,
                "The outlet must face north from the straight host pipe");
        helper.assertTrue(host.joints() == straight, "Fitting the relief valve alone added a north joint");

        List<BlockPos> route;
        if (useTool) {
            route = layFromValve(helper, player, outlet, true);
        } else {
            var support = entry.below();
            level.setBlock(support, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            var handPipe = new ItemStack(ModItems.FLUID_PIPE.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, handPipe);
            var top = support.getCenter().add(0, .5, 0);
            aim(player, top.add(0, 2, -1), top);
            var result = handPipe.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(top, Direction.UP, support, false)));
            helper.assertTrue(result.consumesAction(), "Hand placement refused the pipe beside the relief flange");
            assertConnected(helper, outlet, entry);
            route = List.of(entry);
        }
        int branched = straight | (1 << Direction.NORTH.ordinal());
        helper.assertTrue(world.at(Positions.of(level, owner)).orElseThrow().device().joints() == branched
                        && !host.getBlockState().getValue(FluidDeviceBlock.connection(Direction.NORTH))
                        && host.instruments().safetyValve(),
                "The new joint must reach the relief valve while the guarded pipe retains its straight run");

        for (var cell : route) level.removeBlock(cell, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ACCESSORY_WRENCH.get()));
        aim(player, outlet.centre().add(0, 0, -2), place.bounds().getCenter());
        world.instruments().request(player, InteractionHand.MAIN_HAND, true);
        helper.assertTrue(!host.instruments().safetyValve(), "The relief valve was not removed");
        helper.assertTrue(world.at(Positions.of(level, owner)).orElseThrow().device().joints() == branched,
                "Removing the relief valve erased a built joint from the host pipe");
        var settings = LineProfile.FLUID.settings(equipPipeTool(player));
        helper.assertTrue(LineAnchors.resolve(level, outlet.target(), settings).anchor() == null,
                "A stale explicit valve target resolved after removal");
        if (useTool) {
            install(helper, player, ModItems.PRESSURE_SAFETY_VALVE.get(), place.bounds().getCenter(), Direction.NORTH);
            var replacement = port(level, owner, Instrument.Type.SAFETY_VALVE);
            helper.assertTrue(LineAnchors.resolve(level, replacement.target(), settings).anchor() != null
                            && LineAnchors.resolve(level, outlet.target(), settings).anchor() == null,
                    "Only the fitted replacement should resolve after a valve is fitted again");
        }
        helper.succeed();
    }

    private static ServerPlayer builder(ServerLevel level) {
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ValvePipeTest"));
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void aim(ServerPlayer player, Vec3 eye, Vec3 target) {
        player.moveTo(eye.x, eye.y - player.getEyeHeight(), eye.z);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
    }

    private static void install(GameTestHelper helper, ServerPlayer player, Item item, Vec3 centre, Direction face) {
        var stack = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var normal = Vec3.atLowerCornerOf(face.getNormal());
        aim(player, centre.add(normal.scale(2.5)), centre);
        item.use(player.level(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(stack.isEmpty(), "Could not install " + item.getDescription().getString());
    }

    private static InstrumentHosts.ValvePort port(ServerLevel level, BlockPos owner, Instrument.Type type) {
        return InstrumentHosts.valvePorts(level, owner.getCenter(), 12).stream()
                .filter(port -> port.owner().equals(owner) && port.type() == type)
                .findFirst().orElseThrow(() -> new IllegalStateException("No fitted port for " + type));
    }

    private static ItemStack equipPipeTool(ServerPlayer player) {
        var tool = new ItemStack(ModItems.PIPE_LAYING_TOOL.get());
        tool.set(ModItems.PIPE_LAYING_SETTINGS.get(), new PipeLayingToolItem.Settings(.05));
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        if (player.getInventory().countItem(ModItems.FLUID_PIPE.get()) < 4)
            player.getInventory().add(new ItemStack(ModItems.FLUID_PIPE.get(), 12));
        return tool;
    }

    private static List<BlockPos> layFromValve(GameTestHelper helper, ServerPlayer player,
                                               InstrumentHosts.ValvePort valve, boolean valveFirst) {
        var level = helper.getLevel();
        var normal = Vec3.atLowerCornerOf(valve.face().getNormal());
        var eye = valve.centre().add(normal.scale(2.5));
        aim(player, eye, valve.centre());
        var aimed = InstrumentHosts.aimValvePort(player);
        helper.assertTrue(aimed != null && aimed.target().equals(valve.target()),
                "The pipe tool could not aim at the " + valve.type() + " flange");
        var valveTarget = aimed.target();
        var far = valve.cell().relative(valve.face(), 2);
        var freeTarget = LineTarget.of(new PipeAnchor.Click(far, valve.face().getOpposite()));
        var first = valveFirst ? valveTarget : freeTarget;
        var last = valveFirst ? freeTarget : valveTarget;
        var settings = LineProfile.FLUID.settings(equipPipeTool(player));
        var design = LineLaying.search(level, first, last, settings);
        helper.assertTrue(design.refusal() == null, "The " + valve.type() + " route was refused: " + design.refusal());
        var fixed = (valveFirst ? design.start() : design.end()).placement();
        var entry = valve.cell().relative(valve.face());
        helper.assertTrue(fixed.kind() == PipeAnchor.Kind.NOZZLE && fixed.cell().equals(entry)
                        && fixed.joint() == valve.face().getOpposite(),
                "The " + valve.type() + " route did not anchor on the flange");
        var route = design.route().cells().stream().map(PipeAnchor::block).toList();
        var refused = LayingTestCommands.run(player, InteractionHand.MAIN_HAND, LineProfile.FLUID, LineLaying.Action.LAY,
                first, last, route, design.route().options());
        helper.assertTrue(refused == null, "Could not commit the " + valve.type() + " route: " + refused);
        assertConnected(helper, valve, entry);
        return route;
    }

    private static void assertConnected(GameTestHelper helper, InstrumentHosts.ValvePort valve, BlockPos entry) {
        var level = helper.getLevel();
        var towardValve = valve.face().getOpposite();
        helper.assertTrue(level.getBlockEntity(entry) instanceof FluidDeviceBlockEntity
                        && level.getBlockState(entry).getValue(FluidDeviceBlock.connection(towardValve)),
                "The " + valve.type() + " pipe did not join the flange");
        var pipe = (FluidDeviceBlockEntity) level.getBlockEntity(entry);
        int point = (int) (pipe.lineOffsets() >>> (10 * towardValve.ordinal())) & 1023;
        helper.assertTrue(point == valve.point(), "The pipe model did not follow the " + valve.type() + " flange centre");
    }
}
