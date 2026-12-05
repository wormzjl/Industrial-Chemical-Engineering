package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.DataBus;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.science.equipment.*;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.LinePieces;
import com.wormzjl.icheme.world.level.block.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class SocketLeadCleanupGameTests {
    private SocketLeadCleanupGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100, batch = "socket-lead-cleanup")
    public static void wrenchRemovalKeepsThePipeAndCable(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var pos = helper.absolutePos(new BlockPos(3, 3, 3));
        level.setBlock(pos, FluidPumpStartupGameTests.inlinePump(Direction.EAST), Block.UPDATE_ALL);
        var pump = (FluidDeviceBlockEntity) level.getBlockEntity(pos);
        long id = pump.fluidIdentity();
        world.instruments().legacyInstalled(id, Instrument.Type.PUMP);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(pump.instruments().powerPort() != null,
                "Waiting for the in-line pump's power socket")).thenExecute(() -> {
            var port = pump.instruments().powerPort();
            var cable = wireSocket(level, port);
            LinePieces.flush(level.getServer());
            helper.assertTrue(LinePieces.visible(level).contains(new LinePieces.Piece(port, cable.site())),
                    "The wired pump has no lead");

            var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "SocketWrench"));
            player.setGameMode(GameType.CREATIVE);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ACCESSORY_WRENCH.get()));
            var target = InstrumentHosts.PipeAccessory.of(pump).bounds().getCenter();
            player.setPos(target.x, target.y - player.getEyeHeight(), target.z - 2);
            player.setYRot(0);
            player.setXRot(0);
            world.instruments().request(player, InteractionHand.MAIN_HAND, true);
            LinePieces.flush(level.getServer());

            helper.assertTrue(level.getBlockEntity(pos) == pump && pump.fluidIdentity() == id,
                    "Removing the fitting removed its pipe");
            helper.assertTrue(!FluidDeviceBlock.hasMover(level.getBlockState(pos)), "The wrench did not remove the pump");
            helper.assertTrue(pump.instruments().powerPort() == null, "The surviving pipe still carries a power socket");
            assertDetached(helper, world.controls().facts(), port, cable);
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "socket-lead-cleanup")
    public static void dismantlingAnAirCoolerDetachesPowerAndDataLeads(GameTestHelper helper) {
        var level = helper.getLevel();
        var facts = FluidWorldAuthority.find(level.getServer()).orElseThrow().controls().facts();
        var origin = helper.absolutePos(new BlockPos(2, 3, 14));
        var shape = PlantBuilder.unit(EquipmentShape.Kind.AIR_COOLER);
        EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, shape.sizeY());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(sockets(level, facts, origin).size() == 2,
                "Waiting for the air cooler's power and data sockets")).thenExecute(() -> {
            var ports = sockets(level, facts, origin);
            helper.assertTrue(ports.get(0).kind().medium() != ports.get(1).kind().medium(),
                    "Air cooler fixture needs a socket of each medium");
            var cables = ports.stream().map(port -> wireSocket(level, port)).toList();
            LinePieces.flush(level.getServer());
            for (int i = 0; i < ports.size(); i++)
                helper.assertTrue(LinePieces.visible(level).contains(new LinePieces.Piece(ports.get(i), cables.get(i).site())),
                        "The cooler must have both leads before dismantling");

            var target = ShapeRasterizer.layout(shape).shell().stream()
                    .map(cell -> origin.offset(cell.x(), cell.y(), cell.z()))
                    .filter(pos -> ports.stream().noneMatch(port -> port.owner().equals(pos)))
                    .findFirst().orElseThrow();
            PlantBuilder.removeStructure(level, target);
            LinePieces.flush(level.getServer());

            helper.assertTrue(level.getBlockState(target).isAir(), "The cooler remained after dismantling");
            for (int i = 0; i < ports.size(); i++) assertDetached(helper, facts, ports.get(i), cables.get(i));
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "socket-lead-cleanup")
    public static void loadedLeadCopiesFollowTheirCanonicalSockets(GameTestHelper helper) {
        var level = helper.getLevel();
        var facts = FluidWorldAuthority.find(level.getServer()).orElseThrow().controls().facts();
        var dimension = level.dimension().location().toString();
        for (boolean hasPort : List.of(false, true)) {
            var owner = helper.absolutePos(new BlockPos(2, 3, hasPort ? 5 : 2));
            var cell = owner.east();
            var port = new DataPort(UUID.randomUUID(), DataPort.Kind.POWER_INPUT, 0, dimension,
                    owner, owner.getCenter().add(.45, 0, 0), owner.east(2), Direction.WEST, 0, 0);
            var cable = wireSocket(level, port);
            LinePieces.flush(level.getServer());
            if (hasPort) facts.port(port);

            var piece = new LinePieces.Piece(port, cable.site());
            level.setBlock(cell, ModBlocks.LINE_PIECE.get().defaultBlockState(), Block.UPDATE_ALL);
            var copy = (LinePieceBlockEntity) level.getBlockEntity(cell);
            var saved = new CompoundTag();
            saved.put("LinePieces", LinePieces.save(List.of(piece)));
            copy.loadWithComponents(saved, level.registryAccess());
            copy.onLoad();
            helper.assertTrue(!copy.shape().isEmpty(), "The saved copy should cover the test cell before reconciliation");
            LinePieces.flush(level.getServer());

            helper.assertTrue(cable.equals(facts.cable(cable.site())), "Reloading the lead changed its cable");
            if (hasPort) {
                helper.assertTrue(level.getBlockEntity(cell) == copy && !copy.shape().isEmpty(),
                        "Reconciliation discarded a live lead");
                facts.removePort(port.id());
                LinePieces.flush(level.getServer());
            } else helper.assertTrue(level.getBlockState(cell).isAir(), "A saved orphan still occupies the lead cell");
        }
        helper.succeed();
    }

    private static DataBus.Cable wireSocket(ServerLevel level, DataPort port) {
        var site = new DataBus.Site(port.dimension(), port.cell(), 0);
        var block = port.kind().power() ? ModBlocks.POWER_CABLE.get() : ModBlocks.DATA_CABLE.get();
        level.setBlock(site.cell(), block.defaultBlockState(), Block.UPDATE_ALL);
        var key = new ConduitGeometry.Key(0, 0, port.kind().medium())
                .connect(port.face().ordinal(), port.u(), port.v());
        var cable = new DataBus.Cable(site, key, 0, Map.of(port.face(), port.id()));
        ((ConduitBlockEntity) level.getBlockEntity(site.cell())).configure(cable);
        return cable;
    }

    private static List<DataPort> sockets(ServerLevel level, ControlFacts facts, BlockPos origin) {
        return facts.ports().values().stream()
                .filter(port -> level.hasChunkAt(port.owner())
                        && level.getBlockEntity(port.owner()) instanceof EquipmentShellBlockEntity shell
                        && origin.equals(shell.origin()))
                .toList();
    }

    private static void assertDetached(GameTestHelper helper, ControlFacts facts, DataPort port, DataBus.Cable cable) {
        helper.assertTrue(facts.port(port.id()) == null, "The removed socket is still registered");
        helper.assertTrue(!LinePieces.visible(helper.getLevel()).contains(new LinePieces.Piece(port, cable.site())),
                "The removed socket's lead is still present");
        helper.assertTrue(cable.equals(facts.cable(cable.site())), "Removing the socket changed the laid cable");
    }
}
