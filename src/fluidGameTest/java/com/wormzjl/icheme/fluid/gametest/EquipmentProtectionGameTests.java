package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.equipment.*;
import com.wormzjl.icheme.world.level.block.*;
import com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class EquipmentProtectionGameTests {
    private EquipmentProtectionGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100, batch = "equipment-exchanger-bypass")
    public static void exchangerBypassAdmitsTheWholeBuildAndRemovesOnlyItsOriginalPipes(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var origin = helper.absolutePos(new BlockPos(8, 8, 8));
        var shape = EquipmentShape.unit(EquipmentShape.Kind.EXCHANGER, .5, 2, EquipmentShape.Heading.NORTH, 2)
                .withExchangerType(ExchangerType.CROSSFLOW).withExchangerBypass(EquipmentShape.ExchangerBypass.SHELL);
        var route = ExchangerBypassRoute.of(shape);
        var vessel = new EquipmentStructure.Vessel(origin, shape);
        for (var cell : route.reservedCells()) level.getChunkAt(origin.offset(cell.x(), cell.y(), cell.z()));
        var player = FakePlayerFactory.get(level, new GameProfile(new UUID(0, 7805), "ExchangerFitter"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(origin.getCenter());
        var valve = route.valve();
        var valveAt = origin.offset(valve.x(), valve.y(), valve.z());
        var keyedOrigin = Positions.of(level, origin);
        Runnable build = () -> EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, "", Integer.MAX_VALUE, player);
        level.setBlock(valveAt, Blocks.STONE.defaultBlockState(), 3);
        helper.assertTrue(refused(build), "A blocked valve refuses the whole build");
        helper.assertTrue(level.getBlockState(vessel.controller()).isAir() && world.structure(keyedOrigin) == null,
                "A refusal leaves no equipment cells or construction facts");
        level.removeBlock(valveAt, false);
        helper.assertTrue(refused(build), "Missing parts refuse the whole build");
        player.getInventory().setItem(0, new ItemStack(ModItems.FLUID_PIPE.get(), route.pipes().size()));
        player.getInventory().setItem(1, new ItemStack(ModItems.PRESSURE_CONTROL_VALVE.get()));
        player.getInventory().setItem(2, new ItemStack(ModItems.FLOWMETER.get()));
        player.getInventory().setItem(3, new ItemStack(Blocks.IRON_BARS, route.supports().size()));
        build.run();
        var held = world.structure(keyedOrigin);
        helper.assertTrue(held.bypassPipes().size() == route.pipes().size(), "Every pipe has a saved owned identity");
        for (var port : ExchangerPlantPorts.of(shape, route)) {
            if (!ExchangerPlantPorts.fitted(shape, port.id())) continue;
            var cell = port.cell();
            var at = origin.offset(cell.x(), cell.y(), cell.z());
            var pipe = (FluidDeviceBlockEntity) level.getBlockEntity(at);
            int marker = pipe.getUpdateTag(level.registryAccess()).getByte("PairedExchangerPort");
            int terminal = ExchangerPipeConnection.terminal(marker);
            helper.assertTrue(pipe.exchangerConnection() == ExchangerPipeConnection.ORDINARY
                            && ExchangerPipeConnection.id(terminal) == port.id()
                            && ExchangerPipeConnection.face(terminal).name().equals(port.face().name()),
                    "The original single-valve tie carries its decal without paired station attachment rules");
        }
        long valveId = held.bypassPipes().get(route.valveIndex());
        var control = (FlowControl.ControlValve) world.registrations().get(valveId).device().control();
        helper.assertTrue(FluidDeviceBlock.hasPressureValve(level.getBlockState(valveAt))
                && held.bypassMeter().equals(control.sensor()) && control.massTarget() == 0,
                "The fitted valve points down the branch and selects the real installed flowmeter");
        for (int slot = 0; slot < 4; slot++)
            helper.assertTrue(player.getInventory().getItem(slot).isEmpty(), "The build uses its actual parts");
        var replaced = route.pipes().get(1).cell();
        var replacementAt = origin.offset(replaced.x(), replaced.y(), replaced.z());
        level.removeBlock(replacementAt, false);
        level.setBlock(replacementAt, ModBlocks.FLUID_PIPE.get().defaultBlockState(), 3);
        long replacement = world.at(Positions.of(level, replacementAt)).orElseThrow().device().id();
        helper.assertTrue(replacement != held.bypassPipes().get(1), "The player pipe has an independent identity");
        EquipmentDeconstruction.remove(player, level, vessel);
        helper.assertTrue(level.getBlockState(vessel.controller()).isAir() && level.getBlockState(valveAt).isAir()
                && world.structure(keyedOrigin) == null, "Deconstruction removes all owned hardware");
        helper.assertTrue(world.at(Positions.of(level, replacementAt)).orElseThrow().device().id() == replacement,
                "Deconstruction preserves the replacement");
        level.removeBlock(replacementAt, false);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "equipment-exchanger-paired")
    public static void pairedExchangerBuildsBothValvesAndProtectsThePlantConnection(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var origin = helper.absolutePos(new BlockPos(8, 8, 8));
        var shape = EquipmentShape.unit(EquipmentShape.Kind.EXCHANGER, 1.5, 9, EquipmentShape.Heading.NORTH, 2)
                .withExchangerBypass(EquipmentShape.ExchangerBypass.TUBE_PAIRED);
        var route = ExchangerBypassRoute.of(shape);
        var vessel = new EquipmentStructure.Vessel(origin, shape);
        for (var cells : List.of(route.reservedCells(), route.externalPipeCells(shape)))
            for (var cell : cells) level.getChunkAt(origin.offset(cell.x(), cell.y(), cell.z()));
        var player = FakePlayerFactory.get(level, new GameProfile(new UUID(0, 7806), "ExchangerPlantFitter"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(origin.getCenter());
        var keyedOrigin = Positions.of(level, origin);
        Runnable build = () -> EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, "", Integer.MAX_VALUE, player);
        var feed = route.feedFace().from(route.feed());
        var firstPipe = origin.offset(feed.x(), feed.y(), feed.z());
        level.setBlock(firstPipe, Blocks.STONE.defaultBlockState(), 3);
        helper.assertTrue(refused(build), "An occupied first plant pipe cell refuses the whole build");
        helper.assertTrue(level.getBlockState(vessel.controller()).isAir() && world.structure(keyedOrigin) == null,
                "Nothing was placed while a station terminal was obstructed");
        level.removeBlock(firstPipe, false);

        var inventory = player.getInventory();
        inventory.setItem(0, new ItemStack(ModItems.FLUID_PIPE.get(), route.pipes().size()));
        inventory.setItem(1, new ItemStack(ModItems.PRESSURE_CONTROL_VALVE.get()));
        inventory.setItem(2, new ItemStack(ModItems.FLOWMETER.get(), 2));
        inventory.setItem(3, new ItemStack(Blocks.IRON_BARS, route.supports().size()));
        helper.assertTrue(refused(build), "A paired station budgets both valve items");
        inventory.setItem(1, new ItemStack(ModItems.PRESSURE_CONTROL_VALVE.get(), 2));
        build.run();
        var held = world.structure(keyedOrigin);
        helper.assertTrue(held.bypassPipes().size() == route.pipes().size(), "Every station pipe is owned");
        for (long packed : held.bypassSupports()) {
            var local = BlockPos.of(packed);
            var at = origin.offset(local);
            var support = level.getBlockState(at);
            helper.assertTrue(support.is(ModBlocks.EXCHANGER_PIPE_SUPPORT.get())
                            && support.getValue(ExchangerPipeSupportBlock.BASE) == !held.bypassSupports().contains(local.below().asLong()),
                    "Only the lowest segment of each installed station post has a base plate");
            helper.assertTrue(!level.setBlock(at, Blocks.STONE.defaultBlockState(), 3), "The station owns its steel support");
        }
        // Add one fixture post saved by the previous build and a neighbouring ordinary iron bar.
        var legacyPost = origin.offset(-2, -1, -2);
        var unrelatedBar = legacyPost.east();
        var ironBars = Blocks.IRON_BARS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        level.setBlock(legacyPost, ironBars, 3);
        level.setBlock(unrelatedBar, ironBars, 3);
        var supportCells = new ArrayList<>(held.bypassSupports());
        supportCells.add(legacyPost.subtract(origin).asLong());
        world.structure(keyedOrigin, WorldTopologyLedger.Structure.of(shape, Paint.DEFAULT, "",
                held.bypassPipes(), held.bypassMeter(), supportCells));
        EquipmentStructure.refreshBypassSupports(level, world, level.getChunkAt(legacyPost));
        var projected = level.getBlockState(legacyPost);
        helper.assertTrue(projected.is(ModBlocks.EXCHANGER_PIPE_SUPPORT.get()) && projected.getValue(ExchangerPipeSupportBlock.BASE)
                        && projected.getValue(BlockStateProperties.WATERLOGGED) && level.getBlockState(unrelatedBar).is(Blocks.IRON_BARS),
                "Refreshing a saved iron-bar post preserves its water and leaves ordinary bars alone");
        assertPairedPipeAnchors(helper, origin, shape, route);
        for (int index : new int[]{route.exchangerValveIndex(), route.valveIndex()}) {
            var pipe = route.pipes().get(index);
            var cell = pipe.cell();
            var at = origin.offset(cell.x(), cell.y(), cell.z());
            long id = held.bypassPipes().get(index);
            var control = (FlowControl.ControlValve) world.registrations().get(id).device().control();
            helper.assertTrue(FluidDeviceBlock.hasPressureValve(level.getBlockState(at))
                    && level.getBlockState(at).getValue(FluidDeviceBlock.FACING).name().equals(pipe.facing().name())
                    && control.sensor() != null, "Both valves are installed on straight runs with local flowmeters");
            if (index == route.valveIndex())
                helper.assertTrue(held.bypassMeter().equals(control.sensor()) && control.massTarget() == 0,
                        "CV2 starts closed on its own meter");
            else
                helper.assertTrue(!held.bypassMeter().equals(control.sensor()) && control.volumeTarget() > 0,
                        "CV1 uses its own meter and passes the initial feed");
        }
        for (int slot = 0; slot < 4; slot++)
            helper.assertTrue(inventory.getItem(slot).isEmpty(), "The player paid for all owned hardware");

        level.setBlock(firstPipe, ModBlocks.FLUID_PIPE.get().defaultBlockState(), 3);
        long externalId = world.at(Positions.of(level, firstPipe)).orElseThrow().device().id();
        EquipmentDeconstruction.remove(player, level, vessel);
        helper.assertTrue(world.structure(keyedOrigin) == null, "Deconstruction removes the paired station record");
        for (long packed : supportCells)
            helper.assertTrue(level.getBlockState(origin.offset(BlockPos.of(packed))).isAir(), "Every owned steel support was removed");
        for (var pipe : route.pipes()) {
            var cell = pipe.cell();
            helper.assertTrue(level.getBlockState(origin.offset(cell.x(), cell.y(), cell.z())).isAir(),
                    "Every owned pipe and both valves were removed");
        }
        helper.assertTrue(world.at(Positions.of(level, firstPipe)).orElseThrow().device().id() == externalId,
                "The independently installed plant feed pipe remains");
        level.removeBlock(firstPipe, false);
        level.removeBlock(unrelatedBar, false);
        helper.succeed();
    }

    private static void assertPairedPipeAnchors(GameTestHelper helper, BlockPos origin, EquipmentShape shape,
                                                ExchangerBypassRoute route) {
        var level = helper.getLevel();
        var settings = new LineProfile.Settings(LineProfile.FLUID, .05, PipeSizes.outside(.05), 0, 0);
        for (var port : ExchangerPlantPorts.of(shape, route)) {
            var host = port.cell();
            var at = origin.offset(host.x(), host.y(), host.z());
            var face = Direction.valueOf(port.face().name());
            var pick = new Vec3(.5 + .5 * face.getStepX(), .5 + .5 * face.getStepY(), .5 + .5 * face.getStepZ());
            var endpoint = LineAnchors.resolve(level, new LineTarget(null, at, face, pick, 0), settings);
            var next = port.firstPipe();
            helper.assertTrue(endpoint.anchor() != null
                            && endpoint.anchor().placement().cell().equals(origin.offset(next.x(), next.y(), next.z())),
                    port.id() + " resolves to the marked first pipe cell");
            if (ExchangerPlantPorts.fitted(shape, port.id())) {
                var wrongFace = new LineTarget(null, at, Direction.UP, new Vec3(.5, 1, .5), 0);
                helper.assertTrue(LineAnchors.resolve(level, wrongFace, settings).refusal() == PipeAnchor.Refusal.DEVICE_FACE,
                        port.id() + " accepts only its marked flange face");
            }
        }
        var internal = route.exchangerValve();
        var at = origin.offset(internal.x(), internal.y(), internal.z());
        var actuator = new LineTarget(null, at, Direction.UP, new Vec3(.5, 1, .5), 0);
        helper.assertTrue(LineAnchors.resolve(level, actuator, settings).refusal() == PipeAnchor.Refusal.DEVICE_FACE,
                "An internal valve is excluded from player pipe attachment");
    }

    private static boolean refused(Runnable build) {
        try {
            build.run();
            return false;
        } catch (IllegalStateException expected) {
            return true;
        }
    }

    private record Fixture(
            ServerLevel level,
            EquipmentConstructorBlockEntity constructor,
            EquipmentStructure.Vessel vessel) {
        BlockPos cell(ShapeRasterizer.Cell cell) {
            return vessel.origin().offset(cell.x(), cell.y(), cell.z());
        }

        BlockPos shell() {
            return cell(ShapeRasterizer.layout(vessel.shape()).controller());
        }

        BlockPos interior() {
            return cell(ShapeRasterizer.layout(vessel.shape()).interior().iterator().next());
        }

        void assertPresent(GameTestHelper helper) {
            for (var cells :
                    List.of(
                            ShapeRasterizer.layout(vessel.shape()).shell(),
                            ShapeRasterizer.layout(vessel.shape()).interior()))
                for (var cell : cells)
                    helper.assertTrue(
                            EquipmentProtection.cell(level.getBlockState(cell(cell))),
                            "Equipment cell changed at " + cell);
        }

        void assertAbsent(GameTestHelper helper) {
            for (var cells :
                    List.of(
                            ShapeRasterizer.layout(vessel.shape()).shell(),
                            ShapeRasterizer.layout(vessel.shape()).interior()))
                for (var cell : cells)
                    helper.assertTrue(
                            level.getBlockState(cell(cell)).isAir(),
                            "Equipment cell remains at " + cell);
        }

        void clear() {
            EquipmentTestCleanup.remove(level, shell());
            level.removeBlock(constructor.getBlockPos(), false);
        }
    }

    private static Fixture place(GameTestHelper helper, Direction facing) {
        var level = helper.getLevel();
        var at = helper.absolutePos(new BlockPos(8, 1, 8));
        level.setBlock(
                at,
                ModBlocks.EQUIPMENT_CONSTRUCTOR
                        .get()
                        .defaultBlockState()
                        .setValue(EquipmentConstructorBlock.FACING, facing),
                3);
        var constructor = (EquipmentConstructorBlockEntity) level.getBlockEntity(at);
        var vessel = constructor.vessel(constructor.design());
        for (int x = vessel.origin().getX() >> 4;
                x <= (vessel.origin().getX() + vessel.shape().sizeX()) >> 4;
                x++)
            for (int z = vessel.origin().getZ() >> 4;
                    z <= (vessel.origin().getZ() + vessel.shape().sizeZ()) >> 4;
                    z++) level.getChunk(x, z);
        EquipmentStructure.place(
                level, vessel.origin(), vessel.shape(), Paint.DEFAULT, Integer.MAX_VALUE);
        return new Fixture(level, constructor, vessel);
    }

    private static ServerPlayer player(Fixture fixture, GameType mode) {
        var player =
                FakePlayerFactory.get(
                        fixture.level(),
                        new GameProfile(new UUID(0, 7802 + mode.getId()), "EquipmentOperator"));
        player.setGameMode(mode);
        player.setPos(fixture.constructor().getBlockPos().getCenter());
        return player;
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "equipment-protection-world")
    public static void bothCellKindsRejectUnapprovedWorldAndChunkEdits(GameTestHelper helper) {
        var fixture = place(helper, Direction.SOUTH);
        try {
            for (var at : List.of(fixture.shell(), fixture.interior())) {
                var before = fixture.level().getBlockState(at);
                var entity = fixture.level().getBlockEntity(at);
                helper.assertTrue(
                        before.getDestroySpeed(fixture.level(), at) < 0,
                        "Survival mining is possible");
                helper.assertTrue(
                        !fixture.level().destroyBlock(at, false), "Direct destruction succeeded");
                helper.assertTrue(
                        !fixture.level().removeBlock(at, false), "Direct removal succeeded");
                helper.assertTrue(
                        !fixture.level().setBlock(at, Blocks.STONE.defaultBlockState(), 3),
                        "Replacement succeeded");
                helper.assertTrue(
                        fixture.level()
                                        .getChunkAt(at)
                                        .setBlockState(at, Blocks.AIR.defaultBlockState(), false)
                                == null,
                        "Direct chunk write succeeded");
                helper.assertTrue(
                        fixture.level().getBlockState(at) == before
                                && fixture.level().getBlockEntity(at) == entity,
                        "A rejected write changed the binding");
            }
            fixture.assertPresent(helper);
            helper.succeed();
        } finally {
            fixture.clear();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "equipment-protection-player")
    public static void survivalCannotBreakButCreativeRemovesTheWholeEquipment(
            GameTestHelper helper) {
        var fixture = place(helper, Direction.EAST);
        try {
            var at = fixture.interior();
            var state = fixture.level().getBlockState(at);
            helper.assertTrue(
                    !state.onDestroyedByPlayer(
                            fixture.level(),
                            at,
                            player(fixture, GameType.SURVIVAL),
                            true,
                            fixture.level().getFluidState(at)),
                    "Survival removed a cell");
            fixture.assertPresent(helper);
            helper.assertTrue(
                    player(fixture, GameType.CREATIVE).gameMode.destroyBlock(at),
                    "Creative breaking was refused");
            fixture.assertAbsent(helper);
            helper.succeed();
        } finally {
            fixture.clear();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "equipment-protection-blast")
    public static void blastsMobsAndPistonsCannotDismantleEitherCellKind(GameTestHelper helper) {
        var fixture = place(helper, Direction.SOUTH);
        try {
            for (var at : List.of(fixture.shell(), fixture.interior())) {
                var state = fixture.level().getBlockState(at);
                helper.assertTrue(
                        state.getPistonPushReaction()
                                == net.minecraft.world.level.material.PushReaction.BLOCK,
                        "Piston can move the equipment");
                helper.assertTrue(
                        !state.canEntityDestroy(
                                fixture.level(), at, player(fixture, GameType.SURVIVAL)),
                        "Entity can destroy equipment");
                state.onBlockExploded(fixture.level(), at, null);
            }
            var blast = fixture.shell().getCenter();
            fixture.level()
                    .explode(null, blast.x, blast.y, blast.z, 8, Level.ExplosionInteraction.TNT);
            fixture.assertPresent(helper);
            helper.succeed();
        } finally {
            fixture.clear();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "equipment-deconstruction")
    public static void aSurvivalConstructorRemovesItsPhysicalTargetAndKeepsConnectedPipes(
            GameTestHelper helper) {
        for (var facing : Direction.Plane.HORIZONTAL) {
            var fixture = place(helper, facing);
            BlockPos pipe = null;
            try {
                // Changing the draft's kind/size must not change which existing physical structure
                // is removed.
                fixture.constructor()
                        .apply(
                                fixture.constructor()
                                        .design()
                                        .landed(
                                                new SentDesign(
                                                        "P-101",
                                                        "",
                                                        1,
                                                        EquipmentShape.unit(
                                                                EquipmentShape.Kind.PUMP,
                                                                .1,
                                                                1,
                                                                EquipmentShape.Heading.NORTH,
                                                                0),
                                                        null)));
                var selected =
                        EquipmentDeconstruction.target(
                                fixture.level(),
                                fixture.constructor().getBlockPos(),
                                facing,
                                fixture.constructor().design().placement());
                helper.assertTrue(
                        fixture.vessel().equals(selected), "Wrong physical target for " + facing);
                var port = ShapeRasterizer.ports(fixture.vessel().shape()).getFirst();
                pipe =
                        fixture.vessel()
                                .origin()
                                .offset(
                                        port.cell().x() + port.dx(),
                                        port.cell().y() + port.dy(),
                                        port.cell().z() + port.dz());
                fixture.level().setBlock(pipe, ModBlocks.FLUID_PIPE.get().defaultBlockState(), 3);
                int count =
                        EquipmentDeconstruction.remove(
                                player(fixture, GameType.SURVIVAL),
                                fixture.constructor(),
                                selected.origin(),
                                EquipmentDeconstruction.stamp(selected));
                helper.assertTrue(count > 0, "No cells deconstructed");
                fixture.assertAbsent(helper);
                helper.assertTrue(
                        fixture.level().getBlockState(pipe).is(ModBlocks.FLUID_PIPE.get()),
                        "Deconstruction removed the pipe");
            } finally {
                fixture.clear();
                if (pipe != null) fixture.level().removeBlock(pipe, false);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "equipment-deconstruction-checks")
    public static void staleTargetsAndDeniedCellsLeaveTheEntireEquipmentIntact(
            GameTestHelper helper) {
        var fixture = place(helper, Direction.SOUTH);
        try {
            var player = player(fixture, GameType.SURVIVAL);
            refused(
                    () ->
                            EquipmentDeconstruction.remove(
                                    player,
                                    fixture.constructor(),
                                    fixture.vessel().origin().east(),
                                    EquipmentDeconstruction.stamp(fixture.vessel())),
                    "changed");
            refused(
                    () ->
                            EquipmentDeconstruction.remove(
                                    player,
                                    fixture.constructor(),
                                    fixture.vessel().origin(),
                                    EquipmentDeconstruction.stamp(fixture.vessel()) + 1),
                    "changed");
            fixture.assertPresent(helper);
            Consumer<BlockEvent.BreakEvent> deny =
                    event -> {
                        if (event.getPos().equals(fixture.interior())) event.setCanceled(true);
                    };
            NeoForge.EVENT_BUS.addListener(deny);
            try {
                refused(
                        () ->
                                EquipmentDeconstruction.remove(
                                        player,
                                        fixture.constructor(),
                                        fixture.vessel().origin(),
                                        EquipmentDeconstruction.stamp(fixture.vessel())),
                        "protected");
            } finally {
                NeoForge.EVENT_BUS.unregister(deny);
            }
            var far =
                    new EquipmentStructure.Vessel(
                            fixture.vessel().origin().south(fixture.vessel().shape().sizeZ() + 3),
                            fixture.vessel().shape());
            var high = far.origin().offset(far.shape().sizeX(), 0, far.shape().sizeZ());
            for (int x = far.origin().getX() >> 4; x <= high.getX() >> 4; x++)
                for (int z = far.origin().getZ() >> 4; z <= high.getZ() >> 4; z++)
                    fixture.level().getChunk(x, z);
            EquipmentStructure.place(
                    fixture.level(), far.origin(), far.shape(), Paint.DEFAULT, Integer.MAX_VALUE);
            try {
                refused(
                        () ->
                                EquipmentDeconstruction.remove(
                                        player,
                                        fixture.constructor(),
                                        far.origin(),
                                        EquipmentDeconstruction.stamp(far)),
                        "changed");
                EquipmentDeconstruction.remove(
                        player,
                        fixture.constructor(),
                        fixture.vessel().origin(),
                        EquipmentDeconstruction.stamp(fixture.vessel()));
                refused(
                        () ->
                                EquipmentDeconstruction.remove(
                                        player,
                                        fixture.constructor(),
                                        fixture.vessel().origin(),
                                        EquipmentDeconstruction.stamp(fixture.vessel())),
                        "changed");
                helper.assertTrue(
                        EquipmentProtection.cell(fixture.level().getBlockState(far.controller())),
                        "A repeated request removed the next unit");
            } finally {
                EquipmentTestCleanup.remove(fixture.level(), far.controller());
            }
            fixture.assertAbsent(helper);
            helper.succeed();
        } finally {
            fixture.clear();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "equipment-protection-scope")
    public static void internalEditAuthorityIsCellScopedThreadConfinedAndExceptionSafe(
            GameTestHelper helper) {
        var fixture = place(helper, Direction.SOUTH);
        try {
            EquipmentPermissionChecks.verify(fixture.level(), fixture.shell(), fixture.interior());
            helper.assertTrue(
                    !fixture.level().removeBlock(fixture.shell(), false),
                    "A scoped edit leaked authority");
            fixture.assertPresent(helper);
            helper.succeed();
        } finally {
            fixture.clear();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "equipment-deconstruction-wire")
    public static void repliesKeepTheirRequestIdentityOutcomeAndTranslatedMessage(
            GameTestHelper helper) {
        for (boolean done : List.of(false, true)) {
            var sent =
                    new com.wormzjl.icheme.network.EquipmentNetwork.DeconstructAnswer(
                            helper.absolutePos(BlockPos.ZERO),
                            71,
                            done,
                            net.minecraft.network.chat.Component.translatable(
                                    "message.icheme.equipment.deconstruct.done",
                                    "12, 64, -8",
                                    382));
            var buffer =
                    new net.minecraft.network.RegistryFriendlyByteBuf(
                            io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
            try {
                com.wormzjl.icheme.network.EquipmentNetwork.DeconstructAnswer.STREAM_CODEC.encode(
                        buffer, sent);
                var read =
                        com.wormzjl.icheme.network.EquipmentNetwork.DeconstructAnswer.STREAM_CODEC
                                .decode(buffer);
                helper.assertTrue(
                        sent.equals(read) && buffer.readableBytes() == 0,
                        "Deconstruction reply changed on the wire");
            } finally {
                buffer.release();
            }
        }
        helper.succeed();
    }

    private static void refused(Runnable action, String reason) {
        try {
            action.run();
            throw new AssertionError("Removal was not refused: " + reason);
        } catch (IllegalStateException refused) {
            if (!reason.equals(refused.getMessage())) throw refused;
        }
    }
}
