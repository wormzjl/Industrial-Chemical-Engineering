package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.science.equipment.BlanketValveGeometry;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.equipment.ReliefValveGeometry;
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

import java.util.ArrayList;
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
        var laid = new ArrayList<BlockPos>();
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
            laid.addAll(layFromValve(helper, player, outlet, drumRelief(origin, shape, outlet.face()), true));
            laid.addAll(layFromValve(helper, player, inlet, drumBlanket(origin, shape), false));
        } finally {
            for (var cell : laid) level.removeBlock(cell, false);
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
        var flange = drumRelief(origin, shape, outlet.face());
        var laid = layFromValve(helper, player, outlet, flange, true);
        var entry = flange.entry();
        var pipe = (FluidDeviceBlockEntity) level.getBlockEntity(entry);
        var shell = level.getBlockEntity(owner);
        // The pipe's chunk loads first: the drum is not in the accessory index when the pipe works out its faces.
        InstrumentHosts.unloaded(shell);
        pipe.refreshFacesAndSync();
        helper.assertTrue(!flange.drawnBy(pipe),
                "Without its drum indexed the pipe must lose the flange offset, or this test proves nothing");
        InstrumentHosts.loaded(shell);
        helper.runAfterDelay(2, () -> {
            try {
                assertConnected(helper, flange);
            } finally {
                for (var cell : laid) level.removeBlock(cell, false);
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
        var flange = pipeRelief(owner, Direction.NORTH, host.bore());
        var entry = flange.entry();
        helper.assertTrue(outlet.cell().equals(owner) && outlet.face() == Direction.NORTH,
                "The outlet must face north from the straight host pipe");
        helper.assertTrue(host.joints() == straight, "Fitting the relief valve alone added a north joint");

        List<BlockPos> route;
        if (useTool) {
            route = layFromValve(helper, player, outlet, flange, true);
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
            assertConnected(helper, flange);
            route = List.of(entry);
        }
        int branched = straight | (1 << Direction.NORTH.ordinal());
        helper.assertTrue(world.at(Positions.of(level, owner)).orElseThrow().device().joints() == branched
                        && !host.getBlockState().getValue(FluidDeviceBlock.connection(Direction.NORTH))
                        && host.instruments().safetyValve(),
                "The new joint must reach the relief valve while the guarded pipe retains its straight run");

        // The discharge pipe stays. The wrench works from above, so the pipe north of the valve is off its line of sight.
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ACCESSORY_WRENCH.get()));
        aim(player, place.bounds().getCenter().add(0, 2.5, -.4), place.bounds().getCenter());
        world.instruments().request(player, InteractionHand.MAIN_HAND, true);
        helper.assertTrue(!host.instruments().safetyValve(), "The relief valve was not removed");
        helper.assertTrue(world.at(Positions.of(level, owner)).orElseThrow().device().joints() == straight
                        && FluidDeviceBlock.connectionMask(host.getBlockState()) == straight,
                "Removing the relief valve must leave the host pipe straight, without the joint its discharge pipe gave it");
        helper.assertTrue(level.getBlockEntity(entry) instanceof FluidDeviceBlockEntity
                        && !world.at(Positions.of(level, entry)).orElseThrow().device().jointAt(PhysicalFluidTopology.Direction.SOUTH)
                        && !level.getBlockState(entry).getValue(FluidDeviceBlock.connection(Direction.SOUTH)),
                "The kept discharge pipe stayed joined to the process line after its relief valve was removed");
        for (var cell : route) level.removeBlock(cell, false);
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
        // The host run and the hand pipe's support leave with the test.
        for (var cell : List.of(owner.west(), owner, owner.east(), entry.below())) level.removeBlock(cell, false);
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
                                               InstrumentHosts.ValvePort valve, Flange flange, boolean valveFirst) {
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
        helper.assertTrue(flange.entry().equals(entry), "The " + valve.type() + " port is not where its geometry puts the flange");
        assertConnected(helper, flange);
        return route;
    }

    /**
     * A fitted valve's flange as the valve's own geometry places it ({@link ReliefValveGeometry},
     * {@link BlanketValveGeometry}): the cell the valve stands in, the face its flange opens through, the flange centre.
     */
    private record Flange(String name, BlockPos cell, Direction face, Vec3 centre) {
        BlockPos entry() {
            return cell.relative(face);
        }

        /** Whether {@code pipe}'s end toward the valve is drawn at the flange centre: its offset across the face, in 1/32 block steps. */
        boolean drawnBy(FluidDeviceBlockEntity pipe) {
            var offset = centre.subtract(cell.getCenter());
            double[] across = {offset.x, offset.y, offset.z};
            int axis = face.getAxis().ordinal();
            int u = (int) Math.round(across[(axis + 1) % 3] * 32), v = (int) Math.round(across[(axis + 2) % 3] * 32);
            var drawn = RackGeometry.steps((int) (pipe.lineOffsets() >>> (10 * face.getOpposite().ordinal())) & 1023);
            return drawn[0] == u && drawn[1] == v;
        }
    }

    private static Flange drumRelief(BlockPos origin, EquipmentShape shape, Direction face) {
        var place = ReliefValveGeometry.of(shape, face.getAxis().ordinal(), face.getAxisDirection().getStep());
        return new Flange("pressure safety valve", at(origin, place.cell()), face, point(origin, place.outletCentre()));
    }

    private static Flange drumBlanket(BlockPos origin, EquipmentShape shape) {
        var place = BlanketValveGeometry.of(shape);
        var face = Direction.fromDelta(place.face()[0], place.face()[1], place.face()[2]);
        return new Flange("gas blanketing valve", at(origin, place.cell()), face, point(origin, place.inletCentre()));
    }

    /** A safety valve on a straight east-west pipe at {@code owner} of bore {@code bore}, its outlet out of {@code face}. */
    private static Flange pipeRelief(BlockPos owner, Direction face, double bore) {
        var place = ReliefValveGeometry.onPipe(face.getAxis().ordinal(), face.getAxisDirection().getStep(),
                Direction.Axis.X.ordinal(), PipeSizes.outside(bore));
        return new Flange("pressure safety valve", owner, face, point(owner, place.outletCentre()));
    }

    private static BlockPos at(BlockPos origin, int[] cell) {
        return origin.offset(cell[0], cell[1], cell[2]);
    }

    private static Vec3 point(BlockPos origin, double[] local) {
        return Vec3.atLowerCornerOf(origin).add(local[0], local[1], local[2]);
    }

    private static void assertConnected(GameTestHelper helper, Flange flange) {
        var level = helper.getLevel();
        var entry = flange.entry();
        helper.assertTrue(level.getBlockEntity(entry) instanceof FluidDeviceBlockEntity
                        && level.getBlockState(entry).getValue(FluidDeviceBlock.connection(flange.face().getOpposite())),
                "The " + flange.name() + " pipe did not join the flange");
        helper.assertTrue(flange.drawnBy((FluidDeviceBlockEntity) level.getBlockEntity(entry)),
                "The pipe model did not follow the " + flange.name() + " flange centre");
    }
}
