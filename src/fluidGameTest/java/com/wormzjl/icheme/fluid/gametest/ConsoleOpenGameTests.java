package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.network.ControlNetwork;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.DataBus;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;
import com.wormzjl.icheme.world.inventory.FluidDeviceMenu;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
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

/**
 * A console's Open page in the real server (batch 2026-12-01-control-system, brief 14, step 8): a DCS console wired by data
 * cable to a control valve 20 blocks away opens the valve's own page from the Flowsheet's tile, an edit made there is accepted
 * (the page's reach is the distance it was opened from, plus 8 blocks), and Back to console opens the console again. The edit
 * selects the flowmeter fitted on the valve and sets its mass flow: a valve with no sensor selected keeps its targets
 * ({@code ValveSignal.select}), so an edit of the target alone would be acknowledged and change nothing.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class ConsoleOpenGameTests {
    private ConsoleOpenGameTests() {}

    /** The valve's mass flow set point the page's edit sends, kg/s. */
    static final double TARGET = .25;

    @GameTest(template = "empty", timeoutTicks = 2400, batch = "console-open")
    public static void aConsoleOpensAValvePageTwentyBlocksAwayAndBackReturnsToIt(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        // At (2, 2, 2), outside the barrier shell the GameTest framework builds around its one-cell template (x and z 1 hold
        // barriers): a player's placement needs a free cell.
        var console = helper.absolutePos(new BlockPos(2, 2, 2));
        var valve = console.east(20);
        var source = valve.west();
        var sink = valve.east(2);
        var line = List.of(source, valve, valve.east(), sink);
        // The console, placed as a player places it: two cells, one identity.
        var placer = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ConsoleOpenPlacer"));
        placer.setGameMode(GameType.SURVIVAL);
        placer.setPos(console.getX() + .5, console.getY(), console.getZ() - 2);
        placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.DCS.get()));
        level.setBlock(console.below(), Blocks.STONE.defaultBlockState(), 3);
        var place = new BlockPlaceContext(placer, InteractionHand.MAIN_HAND, placer.getMainHandItem(),
                new BlockHitResult(Vec3.atBottomCenterOf(console), Direction.UP, console.below(), false));
        // Why a placement is refused, read before it: the two cells, the block's own rule, the player's rights.
        var why = "cell " + level.getBlockState(console) + ", above " + level.getBlockState(console.above()) + ", can place " + place.canPlace() + ", state "
                + ModBlocks.DCS.get().getStateForPlacement(place) + ", may interact " + level.mayInteract(placer, console.above()) + ", may use "
                + placer.mayUseItemAt(console.above(), Direction.UP, placer.getMainHandItem()) + ", may build " + placer.getAbilities().mayBuild;
        var placed = ModItems.DCS.get().place(place);
        helper.assertTrue(placed.consumesAction(), "The console was not placed (" + placed + "): " + why);
        var box = (ControlPanelBlockEntity) level.getBlockEntity(console);
        world.controls().loaded(box);
        UUID panel = box.identity();
        // A nitrogen line into a void through a control valve, 20 blocks east of the console.
        level.setBlock(source, ModBlocks.FLUID_GENERATOR.get().defaultBlockState(), 3);
        for (var pipe : List.of(valve, valve.east()))
            level.setBlock(pipe, ModBlocks.FLUID_PIPE.get().defaultBlockState().setValue(FluidDeviceBlock.FACING, Direction.EAST), 3);
        level.setBlock(sink, ModBlocks.FLUID_VOID.get().defaultBlockState(), 3);
        long[] ids = line.stream().mapToLong(p -> ControlLoopGameTests.identity(level, p)).toArray();
        long valveId = ids[1];
        helper.assertTrue(world.installPipePressureValve(valveId, PhysicalFluidTopology.Direction.EAST), "The control valve was not queued");
        world.instruments().legacyInstalled(valveId, com.wormzjl.icheme.runtime.instrument.Instrument.Type.PRESSURE_VALVE);
        var valveEntity = (FluidDeviceBlockEntity) level.getBlockEntity(valve);
        valveEntity.refreshGeometry(valveEntity.bore(), true);
        // The operator stands at the console.
        var operator = ControlLoopGameTests.operator(level, console);
        var player = operator.player;
        var cables = new ArrayList<DataBus.Site>();
        int[] phase = {0};
        String[] tile = {""};
        UUID[] meter = {null};
        helper.succeedWhen(() -> {
            if (phase[0] == 0) {
                helper.assertTrue(world.committedDevice(valveId).map(d -> d.control() instanceof FlowControl.ControlValve).orElse(false),
                        "Waiting for the committed control valve");
                // Not a wait: a fitting either takes at once or never does.
                if (meter[0] == null && (meter[0] = flowmeter(level, world, valve)) == null) throw new IllegalStateException("The valve's flowmeter was not fitted");
                helper.assertTrue(box.dataPort() != null && ControlLoopGameTests.port(level, valve) != null, "Waiting for the two data sockets");
                cables.addAll(ControlLoopGameTests.wire(level, world, List.of(box.dataPort(), ControlLoopGameTests.port(level, valve))));
                ControlPanelMenu.open(player, console);
                phase[0] = 1;
                helper.assertTrue(false, "Waiting for the console's Flowsheet");
            }
            if (phase[0] == 1) {
                // The console's Flowsheet draws the valve as a tile: Open page on it opens the valve's own page.
                for (var view : operator.views) {
                    if (!view.panel().equals(panel) || !view.data().contains("plant", Tag.TAG_COMPOUND)) continue;
                    for (var t : PlantSheet.load(view.data().getCompound("plant")).tiles()) if (t.hosts().contains(valveId)) tile[0] = t.key();
                }
                helper.assertTrue(!tile[0].isEmpty(), "Waiting for the console to draw the valve");
                world.controls().consoleOpen(player, ControlLoopGameTests.menu(helper, operator), 1, tile[0], "", 0);
                helper.assertTrue(player.containerMenu instanceof FluidDeviceMenu page && page.identity() == valveId,
                        "Open page did not open the valve's page: " + player.containerMenu);
                var page = (FluidDeviceMenu) player.containerMenu;
                helper.assertTrue(page.stillValid(player), "The page opened from 20 blocks closed itself");
                helper.assertTrue(!page.atEquipment(player), "Items moved at a page opened from afar");
                // An edit on the page: the valve's mass flow set point, through the page's own edit packet.
                var record = world.registrations().get(valveId);
                var c = FluidNetwork.Controls.from(record);
                var edited = new FluidNetwork.Controls(c.temperature(), c.pressure(), c.diameter(), c.roughness(), c.volumeFlow(), c.maximumAddedPressure(),
                        c.composition(), c.solids(), c.maximumPressureRatio(), c.power(), FlowControl.ValveSource.MASS_FLOW, TARGET, c.heat(), c.tower(),
                        c.fixedMover(), c.still(), c.blanket(), c.relief(), meter[0], c.contentsOf(), c.desalter());
                FluidNetwork.edit(new FluidNetwork.EditPayload(page.containerId, page.position(), page.identity(), record.revision(), 1,
                        new com.google.gson.Gson().toJson(edited)), player);
                phase[0] = 2;
                helper.assertTrue(false, "Waiting for the edit");
            }
            if (phase[0] == 2) {
                double set = FluidNetwork.Controls.from(world.registrations().get(valveId)).massFlow();
                var replies = player.containerMenu instanceof FluidDeviceMenu open ? world.deliveries(open).stream().map(d -> d.reply()).filter(r -> !r.isEmpty()).toList() : List.of();
                helper.assertTrue(Math.abs(set - TARGET) < 1e-9, "Waiting for the edit to be applied: " + set + "; the page's replies " + replies);
                // Back to console: the console opens again for the player at it.
                ControlNetwork.back(player, console);
                helper.assertTrue(player.containerMenu instanceof ControlPanelMenu menu && menu.dcs() && menu.panel().equals(panel),
                        "Back to console did not open the console: " + player.containerMenu);
                player.closeContainer();
                for (var site : cables) world.controls().removeCable(site);
                level.removeBlock(console, false);
                for (var p : line) level.removeBlock(p, false);
                phase[0] = 3;
                helper.assertTrue(false, "Waiting for cleanup");
            }
            for (long id : ids) helper.assertTrue(!world.registrations().containsKey(id), "Waiting for cleanup of " + id);
            helper.assertTrue(world.controls().facts().panel(panel) == null, "The removed console kept its facts");
        });
    }

    /** A flowmeter fitted on the pipe at {@code pipe} as a player fits one, aimed at each of its mounts in turn: its instance, or null. */
    static UUID flowmeter(net.minecraft.server.level.ServerLevel level, FluidWorldAuthority world, BlockPos pipe) {
        var host = com.wormzjl.icheme.runtime.instrument.InstrumentHosts.at(level, pipe);
        if (host == null) return null;
        var fitter = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ConsoleOpenFitter"));
        fitter.setGameMode(GameType.CREATIVE);
        fitter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.FLOWMETER.get()));
        for (var m : com.wormzjl.icheme.runtime.instrument.Sensor.mounts(host, com.wormzjl.icheme.runtime.instrument.Sensor.Kind.FLOW)) {
            var eye = m.centre().add(m.normal().scale(1.6));
            fitter.moveTo(eye.x, eye.y - fitter.getEyeHeight(), eye.z);
            fitter.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, m.centre());
            world.instruments().requestSensor(fitter, InteractionHand.MAIN_HAND, com.wormzjl.icheme.runtime.instrument.Sensor.Kind.FLOW);
            for (var s : world.instruments().allSensors())
                if (s.key().host() == host.identity() && s.kind() == com.wormzjl.icheme.runtime.instrument.Sensor.Kind.FLOW) return s.instance();
        }
        return null;
    }
}
