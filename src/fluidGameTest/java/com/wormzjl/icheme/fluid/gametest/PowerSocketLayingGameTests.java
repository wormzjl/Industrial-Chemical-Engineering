package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.equipment.*;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import com.wormzjl.icheme.world.level.block.ControlPanelBlock;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.LineLaying;
import com.wormzjl.icheme.world.level.block.LineTarget;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.*;

@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class PowerSocketLayingGameTests {
    private PowerSocketLayingGameTests() {}

    /**
     * A power cable from a creative supply and a data cable from a controller each lay to an air cooler's glands on its
     * leg's service case, at every heading. The FE gland's lead slants to its entry (its datum is off the cable grid);
     * that slant is no clash with the case it stands on.
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "power-socket-laying")
    public static void cablesLayToAnAirCoolersGlandsAtEveryHeading(GameTestHelper helper) {
        var design = UnitDesign.of(EquipmentShape.Kind.AIR_COOLER);
        double size = design.minSize();
        var failures = new ArrayList<String>();
        var sequence = helper.startSequence();
        for (var heading : EquipmentShape.Heading.values())
            sequence = cycle(helper, sequence, cooler(size, heading, ProcessUnit.Bank.ONE), heading.toString(), true, failures);
        sequence.thenExecute(() -> helper.assertTrue(failures.isEmpty(), "Cables refused at the air cooler: " + failures)).thenSucceed();
    }

    /**
     * The cable previews to both glands of an air cooler of every bay width at every heading, and of a bank of three bays
     * and a bank of two by two; the glands' datums move with the bay, so their leads slant or run straight.
     */
    @GameTest(template = "empty", timeoutTicks = 6000, batch = "power-socket-sizes")
    public static void cablesReachTheGlandsOfEveryAirCoolerSize(GameTestHelper helper) {
        var design = UnitDesign.of(EquipmentShape.Kind.AIR_COOLER);
        var failures = new ArrayList<String>();
        var sequence = helper.startSequence();
        for (var heading : EquipmentShape.Heading.values()) {
            for (double size : design.sizes())
                sequence = cycle(helper, sequence, cooler(size, heading, ProcessUnit.Bank.ONE), size + " m " + heading, false, failures);
            for (var bank : List.of(new ProcessUnit.Bank(3, 1), new ProcessUnit.Bank(2, 2)))
                sequence = cycle(helper, sequence, cooler(design.minSize(), heading, bank), bank + " " + heading, false, failures);
        }
        sequence.thenExecute(() -> helper.assertTrue(failures.isEmpty(), "Cables refused at the air cooler: " + failures)).thenSucceed();
    }

    private static EquipmentShape cooler(double size, EquipmentShape.Heading heading, ProcessUnit.Bank bank) {
        var design = UnitDesign.of(EquipmentShape.Kind.AIR_COOLER);
        int length = design.defaultLength(size);
        return EquipmentShape.designed(EquipmentShape.Kind.AIR_COOLER, size, length, heading, design.defaultSupport(size, length), bank);
    }

    /**
     * Places {@code shape}, a creative supply and a controller five cells out from its FE and data glands, previews a
     * cable from each (and lays it where {@code lay}), then removes everything; a refusal is added to {@code failures}.
     */
    private static GameTestSequence cycle(GameTestHelper helper, GameTestSequence sequence, EquipmentShape shape, String name,
            boolean lay, List<String> failures) {
        var level = helper.getLevel();
        var facts = FluidWorldAuthority.find(level.getServer()).orElseThrow().controls().facts();
        var origin = helper.absolutePos(new BlockPos(2, 3, 14));
        var first = ShapeRasterizer.layout(shape).shell().getFirst();
        Map<CableMedium, DataPort> unit = new EnumMap<>(CableMedium.class);
        Map<CableMedium, BlockPos> station = new EnumMap<>(CableMedium.class);
        List<BlockPos> laid = new ArrayList<>();
        return sequence
                .thenExecute(() -> EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, shape.sizeY()))
                .thenWaitUntil(() -> {
                    for (var medium : CableMedium.values()) unit.put(medium, socket(level, facts, origin, medium));
                    helper.assertTrue(!unit.containsValue(null), "Waiting for the air cooler's sockets: " + name);
                })
                .thenExecute(() -> {
                    for (var medium : CableMedium.values()) {
                        var port = unit.get(medium);
                        var outward = port.face().getOpposite();
                        var at = port.cell().relative(outward, 5).relative(outward.getClockWise(), 2);
                        while (!level.getBlockState(at).isAir()) at = at.relative(outward);
                        station.put(medium, at);
                        level.setBlock(at, medium == CableMedium.POWER
                                ? ModBlocks.CREATIVE_POWER.get().defaultBlockState()
                                : ModBlocks.LOCAL_CONTROLLER.get().defaultBlockState().setValue(ControlPanelBlock.FACING, outward), 3);
                    }
                })
                .thenWaitUntil(() -> {
                    for (var medium : CableMedium.values())
                        helper.assertTrue(source(facts, station.get(medium), medium) != null, "Waiting for the " + medium + " source's socket");
                })
                .thenExecute(() -> {
                    for (var medium : CableMedium.values()) {
                        var port = unit.get(medium);
                        var source = source(facts, station.get(medium), medium);
                        var failure = lay ? lay(level, port, source, medium, laid) : preview(level, port, source, medium);
                        if (failure != null) failures.add(name + " " + medium + ": " + failure);
                    }
                    for (var cell : laid) EquipmentTestCleanup.remove(level, cell);
                    for (var at : station.values()) EquipmentTestCleanup.remove(level, at);
                    EquipmentTestCleanup.remove(level, unit.get(CableMedium.POWER).owner());
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getBlockState(origin.offset(first.x(), first.y(), first.z())).isAir(),
                        "Waiting for the air cooler's removal: " + name));
    }

    /** Previews a cable from {@code source} to {@code port}; null, or why it was refused. */
    private static String preview(ServerLevel level, DataPort port, DataPort source, CableMedium medium) {
        var design = LineLaying.search(level, end(source), end(port), LayingTestCommands.settings(medium));
        return design.refusal() == null ? null : "preview refused: " + describe(design.refusal()) + " (socket " + port.centre() + ", entry " + port.cell() + ")";
    }

    /** Previews and lays a cable from {@code source} to {@code port} as a player does; null, or why it failed. */
    private static String lay(ServerLevel level, DataPort port, DataPort source, CableMedium medium, List<BlockPos> laid) {
        var design = LineLaying.search(level, end(source), end(port), LayingTestCommands.settings(medium));
        if (design.refusal() != null) return "preview refused: " + describe(design.refusal());
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "GlandLaying"));
        player.setGameMode(GameType.CREATIVE);
        var tool = new ItemStack(ModItems.PIPE_LAYING_TOOL.get());
        tool.set(ModItems.PIPE_LAYING_MODE.get(), medium == CableMedium.POWER ? PipelineToolMode.POWER : PipelineToolMode.DATA);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var eye = port.centre().add(Vec3.atLowerCornerOf(port.face().getOpposite().getNormal()).scale(2.5));
        player.setPos(eye.x, eye.y - player.getEyeHeight(), eye.z);
        var path = design.route().cells().stream().map(LayingTestCommands::block).toList();
        var refusal = LayingTestCommands.lay(player, InteractionHand.MAIN_HAND, end(source), end(port), path, design.route().options(), medium);
        if (refusal != null) return "lay refused: " + describe(refusal);
        laid.addAll(path);
        var cable = FluidWorldAuthority.find(level.getServer()).orElseThrow().controls().facts().cables().stream()
                .filter(c -> c.site().cell().equals(port.cell()) && c.site().lane() == 0)
                .findFirst().orElse(null);
        if (cable == null || !port.id().equals(cable.endpoints().get(port.face()))) return "the laid cable is not bound to the gland";
        return null;
    }

    private static DataPort socket(ServerLevel level, ControlFacts facts, BlockPos origin, CableMedium medium) {
        return facts.ports().values().stream()
                .filter(p -> p.kind().medium() == medium
                        && level.hasChunkAt(p.owner())
                        && level.getBlockEntity(p.owner()) instanceof EquipmentShellBlockEntity shell
                        && origin.equals(shell.origin()))
                .findFirst().orElse(null);
    }

    private static DataPort source(ControlFacts facts, BlockPos station, CableMedium medium) {
        var outward = facts.ports().values().stream()
                .filter(p -> p.kind().medium() == medium && p.owner().equals(station))
                .toList();
        return outward.isEmpty() ? null : outward.getFirst();
    }

    private static LineTarget end(DataPort p) {
        return new LineTarget(p.id(), p.owner(), p.face().getOpposite(), new Vec3(.5, .5, .5), 0);
    }

    private static String describe(Component c) {
        return c.getContents() instanceof TranslatableContents t ? t.getKey() + Arrays.toString(t.getArgs()) : c.getString();
    }
}
