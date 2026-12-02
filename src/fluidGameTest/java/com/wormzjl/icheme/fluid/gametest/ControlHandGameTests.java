package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.AlarmSettings;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.runtime.control.ControlService;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.runtime.control.DataBus;
import com.wormzjl.icheme.runtime.control.ProgramFacts;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.Wire;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;
import com.wormzjl.icheme.world.level.block.AlarmBeaconBlock;
import com.wormzjl.icheme.world.level.block.ControlPanelBlock;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.AlarmBeaconBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;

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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Hand and the console's Acknowledge in the real server (batch 2026-12-01-control-system, brief 15 step 8). Built beside
 * {@link ControlLoopGameTests#aFlowControllerHoldsItsTargetThroughTheValvePlan}, with its helpers. Compiled only in the batch;
 * the owner's lane runs it.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class ControlHandGameTests {
    private ControlHandGameTests() {}

    /**
     * A nitrogen line from 1.5 bar into a void passes a flowmeter and an unconfigured control valve. On one data cable: a box
     * (FIC-1) on the flowmeter and the valve, a second box whose program raises an alarm while the flow stands above a tenth of
     * the free flow, a DCS console and a beacon on Any alarm.
     * <ol>
     *   <li>The console applies FIC-1 in Auto at half the free flow: the flow settles on it; the program alarm lights the beacon.
     *   <li>The console switches FIC-1 to Hand (off with {@code holdOutput}): its settings hold the valve's mass flow at the
     *       target, and the flow stays on it over two cadences.
     *   <li>A typed output of 0.3 of the free flow: the flow moves to it.
     *   <li>Release: no hand value, the valve back on its own (unconfigured) law, the free flow returns.
     *   <li>The console acknowledges the program alarm: APPLIED, and the beacon reads ACKNOWLEDGED.
     * </ol>
     * The valve's saved law stays as installed throughout. The test removes every block, cable and fact it made.
     */
    @GameTest(template = "empty", timeoutTicks = 8000, batch = "control-hand")
    public static void aBoxInHandHoldsTypesAndReleasesAndTheConsoleAcknowledges(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        // Clear of the barrier ring around the one-cell template, as the control loop's line.
        var source = helper.absolutePos(new BlockPos(2, 1, 2));
        var meter = source.east();
        var valve = meter.east();
        var sink = valve.east(2);
        var beaconAt = source.south(2);
        var alarmBoxAt = meter.south(2);
        var controller = valve.south(2);
        var consoleAt = sink.south(2);
        var line = List.of(source, meter, valve, valve.east(), sink);
        level.setBlock(source, ModBlocks.FLUID_GENERATOR.get().defaultBlockState(), 3);
        for (var pipe : List.of(meter, valve, valve.east()))
            level.setBlock(pipe, ModBlocks.FLUID_PIPE.get().defaultBlockState().setValue(FluidDeviceBlock.FACING, Direction.EAST), 3);
        level.setBlock(sink, ModBlocks.FLUID_VOID.get().defaultBlockState(), 3);
        long[] ids = line.stream().mapToLong(p -> ControlLoopGameTests.identity(level, p)).toArray();
        long meterId = ids[1], valveId = ids[2];
        var nitrogen = FluidDeviceSpec.nitrogen(MaterialRuntime.active()).composition();
        TankCharge.run(world, ids[0], new FluidDeviceSpec(1, 298.15, 150_000, nitrogen));
        helper.assertTrue(world.installPipePressureValve(valveId, PhysicalFluidTopology.Direction.EAST), "The control valve was not queued");
        world.instruments().legacyInstalled(valveId, Instrument.Type.PRESSURE_VALVE);
        var valveEntity = (FluidDeviceBlockEntity) level.getBlockEntity(valve);
        valveEntity.refreshGeometry(valveEntity.bore(), true);
        var fitter = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ControlHandFit"));
        fitter.setGameMode(GameType.CREATIVE);
        fitter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.FLOWMETER.get()));
        fitter.moveTo(meter.getX() + .5, meter.getY() + 1, meter.getZ() + .5, 0, 90);
        for (var at : List.of(controller, alarmBoxAt))
            level.setBlock(at, ModBlocks.LOCAL_CONTROLLER.get().defaultBlockState().setValue(ControlPanelBlock.FACING, Direction.NORTH), 3);
        var box = (ControlPanelBlockEntity) level.getBlockEntity(controller);
        var alarmBox = (ControlPanelBlockEntity) level.getBlockEntity(alarmBoxAt);
        world.controls().loaded(box);
        world.controls().loaded(alarmBox);
        UUID panel = box.identity(), alarmPanel = alarmBox.identity();
        // The console placed as a player places it: two cells, one identity.
        var placer = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ControlHandPlace"));
        placer.setGameMode(GameType.CREATIVE);
        placer.setPos(consoleAt.getX() + .5, consoleAt.getY(), consoleAt.getZ() + 2.5);
        placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.DCS.get()));
        level.setBlock(consoleAt.below(), Blocks.STONE.defaultBlockState(), 3);
        helper.assertTrue(ModItems.DCS.get().place(new BlockPlaceContext(placer, InteractionHand.MAIN_HAND, placer.getMainHandItem(),
                new BlockHitResult(Vec3.atBottomCenterOf(consoleAt), Direction.UP, consoleAt.below(), false))).consumesAction(),
                "The console was not placed");
        var console = (ControlPanelBlockEntity) level.getBlockEntity(consoleAt);
        world.controls().loaded(console);
        UUID consolePanel = console.identity();
        level.setBlock(beaconAt, ModBlocks.ALARM_BEACON.get().defaultBlockState().setValue(AlarmBeaconBlock.FACING, Direction.UP), 3);
        var beacon = (AlarmBeaconBlockEntity) level.getBlockEntity(beaconAt);
        world.controls().loaded(beacon);
        UUID beaconId = beacon.identity();
        var operator = ControlLoopGameTests.operator(level, consoleAt);
        var programmer = ControlLoopGameTests.operator(level, alarmBoxAt);
        // The program alarm's id (AlarmBook.programAlarm): its box's and its Alarm block's.
        UUID alarm = UUID.nameUUIDFromBytes(("icheme:program-alarm:" + alarmPanel + ":hi").getBytes(StandardCharsets.UTF_8));
        var cables = new ArrayList<DataBus.Site>();
        var auto = new ControlSettings[1];
        double[] free = {Double.NaN}, sample = {Double.NaN}, target = {0}, typed = {0};
        long[] sampled = {0}, heldSince = {0};
        int[] phase = {0};
        Sensor.Installed[] flowmeter = {null};
        helper.succeedWhen(() -> {
            if (phase[0] == 0) {
                helper.assertTrue(world.committedDevice(valveId).map(d -> d.control() instanceof FlowControl.ControlValve).orElse(false),
                        "Waiting for the committed control valve");
                if (flowmeter[0] == null) {
                    world.instruments().requestSensor(fitter, InteractionHand.MAIN_HAND, Sensor.Kind.FLOW);
                    flowmeter[0] = world.instruments().allSensors().stream()
                            .filter(s -> s.key().host() == meterId && s.kind() == Sensor.Kind.FLOW).findFirst().orElse(null);
                    if (flowmeter[0] == null)
                        throw new IllegalStateException("The flowmeter was not fitted: " + ControlLoopGameTests.fitting(level, fitter, meter));
                }
                helper.assertTrue(box.dataPort() != null && alarmBox.dataPort() != null && console.dataPort() != null && beacon.dataPort() != null
                        && ControlLoopGameTests.port(level, meter) != null && ControlLoopGameTests.port(level, valve) != null,
                        "Waiting for the six data sockets");
                cables.addAll(ControlLoopGameTests.wire(level, world, List.of(beacon.dataPort(), alarmBox.dataPort(),
                        ControlLoopGameTests.port(level, meter), ControlLoopGameTests.port(level, valve), box.dataPort(), console.dataPort())));
                phase[0] = 1;
            }
            if (phase[0] == 1) {
                helper.assertTrue(world.controls().connectedHosts(meterId).contains(valveId), "The data cable does not join the flowmeter and the valve");
                double flow = ControlLoopGameTests.flow(helper, world, meterId);
                helper.assertTrue(flow > 0, "Waiting for flow east through the flowmeter: " + flow);
                double previous = sample[0];
                if (!Double.isNaN(previous))
                    helper.assertTrue(world.onlineTick() - sampled[0] >= ControlService.CADENCE, "Waiting a cadence between samples");
                sample[0] = flow;
                sampled[0] = world.onlineTick();
                helper.assertTrue(Math.abs(sample[0] - previous) <= 2e-3 * sample[0], "Waiting for a steady free flow");
                free[0] = sample[0];
                target[0] = free[0] / 2;
                typed[0] = free[0] * .3;
                // FIC-1 in Auto, applied at the console.
                ControlPanelMenu.open(operator.player, consoleAt);
                auto[0] = new ControlSettings("FIC-1", true, flowmeter[0].instance(), valveId, Sensor.Unit.KILOGRAM_PER_SECOND, target[0],
                        ControlSettings.Action.OUTLET);
                world.controls().edit(menu(helper, operator), 1, panel, world.controls().facts().panel(panel).revision(), auto[0]);
                // The alarm box's program, applied at its own menu.
                ControlPanelMenu.open(programmer.player, alarmBoxAt);
                world.controls().program(menu(helper, programmer), 1, alarmPanel, world.controls().facts().panel(alarmPanel).revision(),
                        alarmProgram(flowmeter[0].instance(), free[0] / 10));
                // The beacon on Any alarm (a screen's Apply queues the same edit).
                var facts = world.controls().facts();
                facts.alarm(facts.alarm(beaconId).edit(new AlarmSettings("XA-1", true, AlarmSettings.Source.ANY_ALARM, null, Sensor.Unit.METRE,
                        AlarmSettings.Comparison.ABOVE, 0)));
                phase[0] = 2;
                helper.assertTrue(false, "Waiting for the cadence to apply FIC-1, the program and the beacon");
            }
            if (phase[0] == 2) {
                helper.assertTrue(reply(operator, consolePanel, 1).equals("APPLIED"), "The console's Auto edit was answered " + reply(operator, consolePanel, 1));
                helper.assertTrue(world.controls().facts().panel(alarmPanel).program() != null, "Waiting for the alarm box's program");
                double measured = ControlLoopGameTests.flow(helper, world, meterId);
                helper.assertTrue(near(measured, target[0]), "Waiting for Auto to hold the target: " + measured + " of " + target[0]);
                helper.assertTrue(shown(level, beaconAt) == AlarmBeaconBlock.Shown.ACTIVE, "Waiting for the program alarm to light the beacon: "
                        + shown(level, beaconAt));
                // Hand from the console: switched off with holdOutput, the loop keeps its last write.
                var off = new ControlSettings(auto[0].name(), false, auto[0].sensor(), auto[0].output(), auto[0].unit(), auto[0].target(), auto[0].action());
                world.controls().edit(menu(helper, operator), 2, panel, world.controls().facts().panel(panel).revision(), off, true);
                phase[0] = 3;
                helper.assertTrue(false, "Waiting for the cadence to switch FIC-1 to Hand");
            }
            if (phase[0] == 3) {
                var settings = world.controls().facts().panel(panel).settings();
                helper.assertTrue(!settings.enabled() && settings.hand() != null, "Waiting for the hand value: " + settings);
                helper.assertTrue(settings.hand().kind() == ControlOutput.Kind.VALVE_MASS_FLOW && near(settings.hand().value(), target[0]),
                        "The hand value is not the loop's last write: " + settings.hand() + ", target " + target[0]);
                if (heldSince[0] == 0) heldSince[0] = world.onlineTick();
                helper.assertTrue(world.onlineTick() - heldSince[0] >= 2L * ControlService.CADENCE, "Waiting two cadences in Hand");
                double measured = ControlLoopGameTests.flow(helper, world, meterId);
                helper.assertTrue(near(measured, target[0]), "Hand does not hold the target: " + measured + " of " + target[0]);
                // A typed output.
                world.controls().edit(menu(helper, operator), 3, panel, world.controls().facts().panel(panel).revision(),
                        settings.withHand(new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, typed[0])));
                phase[0] = 4;
                helper.assertTrue(false, "Waiting for the cadence to take the typed output");
            }
            if (phase[0] == 4) {
                var settings = world.controls().facts().panel(panel).settings();
                helper.assertTrue(settings.hand() != null && settings.hand().value() == typed[0], "Waiting for the typed hand value: " + settings);
                double measured = ControlLoopGameTests.flow(helper, world, meterId);
                helper.assertTrue(near(measured, typed[0]), "Waiting for the flow to follow the typed output: " + measured + " of " + typed[0]);
                // Release.
                world.controls().edit(menu(helper, operator), 4, panel, world.controls().facts().panel(panel).revision(), settings.withHand(null));
                phase[0] = 5;
                helper.assertTrue(false, "Waiting for the cadence to release the valve");
            }
            if (phase[0] == 5) {
                var settings = world.controls().facts().panel(panel).settings();
                helper.assertTrue(!settings.enabled() && settings.hand() == null, "Waiting for Release: " + settings);
                double measured = ControlLoopGameTests.flow(helper, world, meterId);
                helper.assertTrue(near(measured, free[0]), "Waiting for the valve's own law to return the free flow: " + measured + " of " + free[0]);
                helper.assertTrue(FlowControl.ControlValve.unconfigured().equals(world.registrations().get(valveId).device().control()),
                        "A plan was written into the valve's saved law");
                helper.assertTrue(shown(level, beaconAt) == AlarmBeaconBlock.Shown.ACTIVE, "The program alarm is not raised: " + shown(level, beaconAt));
                world.controls().acknowledge(menu(helper, operator), 5, alarm, false);
                phase[0] = 6;
                helper.assertTrue(false, "Waiting for the cadence to take the console's acknowledgement");
            }
            if (phase[0] == 6) {
                helper.assertTrue(reply(operator, consolePanel, 5).equals("APPLIED"), "Waiting for the acknowledgement's answer: " + reply(operator, consolePanel, 5));
                helper.assertTrue(shown(level, beaconAt) == AlarmBeaconBlock.Shown.ACKNOWLEDGED, "Waiting for ACKNOWLEDGED: " + shown(level, beaconAt));
                operator.player.closeContainer();
                programmer.player.closeContainer();
                for (var site : cables) world.controls().removeCable(site);
                for (var at : List.of(controller, alarmBoxAt, consoleAt, beaconAt)) level.removeBlock(at, false);
                for (var p : line) level.removeBlock(p, false);
                phase[0] = 7;
                helper.assertTrue(false, "Waiting for cleanup");
            }
            for (long id : ids) helper.assertTrue(!world.registrations().containsKey(id), "Waiting for cleanup of " + id);
            var facts = world.controls().facts();
            helper.assertTrue(facts.panel(panel) == null && facts.panel(alarmPanel) == null && facts.panel(consolePanel) == null
                    && facts.alarm(beaconId) == null, "A removed block kept its facts");
            helper.assertTrue(world.instruments().allSensors().stream().noneMatch(s -> s.key().host() == meterId), "The removed pipe kept its flowmeter");
        });
    }

    /** A program raising alarm "hi" (priority 2) while the flow through {@code sensor} stands above {@code limit} kg/s. */
    static ProgramFacts alarmProgram(UUID sensor, double limit) {
        var blocks = List.<Block>of(
                new Block.Tag("pv", sensor, Dimension.MASS_FLOW),
                new Block.Constant("lim", Dimension.MASS_FLOW, limit),
                new Block.Compare("above", Block.Compare.Mode.ABOVE, 0, false),
                new Block.Alarm("hi", 2, "Flow above limit"));
        var wires = List.of(new Wire("pv", 0, "above", 0), new Wire("lim", 0, "above", 1), new Wire("above", 0, "hi", 0));
        var places = Map.of("pv", new ProgramFacts.Place(0, 0), "lim", new ProgramFacts.Place(0, 40), "above", new ProgramFacts.Place(60, 20),
                "hi", new ProgramFacts.Place(120, 20));
        return new ProgramFacts(true, new Program(blocks, wires), places, Map.of());
    }

    private static ControlPanelMenu menu(GameTestHelper helper, ControlLoopGameTests.ViewCapture operator) {
        return ControlLoopGameTests.menu(helper, operator);
    }

    private static AlarmBeaconBlock.Shown shown(net.minecraft.server.level.ServerLevel level, BlockPos at) {
        var state = level.getBlockState(at);
        return state.hasProperty(AlarmBeaconBlock.STATE) ? state.getValue(AlarmBeaconBlock.STATE) : null;
    }

    /** The answer the views of {@code panel} carried for command {@code sequence}, or "" for none yet. */
    private static String reply(ControlLoopGameTests.ViewCapture capture, UUID panel, long sequence) {
        for (int i = capture.views.size() - 1; i >= 0; i--) {
            var view = capture.views.get(i);
            if (!view.panel().equals(panel)) continue;
            var replies = view.data().getList("commandReplies", Tag.TAG_COMPOUND);
            for (int j = 0; j < replies.size(); j++)
                if (replies.getCompound(j).getLong("sequence") == sequence) return replies.getCompound(j).getString("reply");
        }
        return "";
    }

    private static boolean near(double value, double expected) {
        return Math.abs(value - expected) <= .02 * expected;
    }
}
