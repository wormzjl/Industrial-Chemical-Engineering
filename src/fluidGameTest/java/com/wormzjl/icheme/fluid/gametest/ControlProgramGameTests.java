package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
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
import com.wormzjl.icheme.world.level.block.ControlPanelBlock;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A control box's saved program in the real server (batch 2026-12-01-control-system, brief 3 step 5): the loop's template
 * saved as the box's program, applied through the box's menu, runs as a native pair and holds the flow where the simple form
 * holds it on the same line. Built beside {@link ControlLoopGameTests#aFlowControllerHoldsItsTargetThroughTheValvePlan},
 * with its helpers.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class ControlProgramGameTests {
    private ControlProgramGameTests() {}

    /**
     * A nitrogen line from 1.5 bar into a void passes a flowmeter and an unconfigured control valve, both wired to a local
     * controller. Its operator applies the flow loop's template as the box's program (a flow tag, a target of half the free
     * flow, a hold, the valve's mass flow handle): a cadence applies it, the box reads CONTROLLING and the flow settles on
     * the target. The operator then drops the program and enables the same loop as settings in one cadence: one revision,
     * and the simple form holds the flow at the same rate. The valve's saved law stays as installed throughout.
     */
    @GameTest(template = "empty", timeoutTicks = 6000, batch = "control-program")
    public static void theTemplateAsASavedProgramHoldsTheFlowAsTheSimpleForm(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var source = helper.absolutePos(new BlockPos(2, 1, 2));
        var meter = source.east();
        var valve = meter.east();
        var sink = valve.east(2);
        var controller = valve.south(2);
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
        var fitter = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ControlProgramFit"));
        fitter.setGameMode(GameType.CREATIVE);
        fitter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.FLOWMETER.get()));
        fitter.moveTo(meter.getX() + .5, meter.getY() + 1, meter.getZ() + .5, 0, 90);
        level.setBlock(controller, ModBlocks.LOCAL_CONTROLLER.get().defaultBlockState().setValue(ControlPanelBlock.FACING, Direction.NORTH), 3);
        var box = (ControlPanelBlockEntity) level.getBlockEntity(controller);
        world.controls().loaded(box);
        UUID panel = box.identity();
        var operator = ControlLoopGameTests.operator(level, controller);
        var cables = new ArrayList<DataBus.Site>();
        double[] free = {Double.NaN}, sample = {Double.NaN}, target = {0}, held = {Double.NaN};
        long[] sampled = {0}, revision = {0};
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
                helper.assertTrue(box.dataPort() != null && ControlLoopGameTests.port(level, meter) != null
                        && ControlLoopGameTests.port(level, valve) != null, "Waiting for the three data sockets");
                cables.addAll(ControlLoopGameTests.wire(level, world,
                        List.of(box.dataPort(), ControlLoopGameTests.port(level, meter), ControlLoopGameTests.port(level, valve))));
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
                ControlPanelMenu.open(operator.player, controller);
                revision[0] = world.controls().facts().panel(panel).revision();
                world.controls().program(ControlLoopGameTests.menu(helper, operator), 1, panel, revision[0],
                        template(flowmeter[0].instance(), valveId, target[0]));
                phase[0] = 2;
                helper.assertTrue(false, "Waiting for the cadence to apply the program");
            }
            if (phase[0] == 2) {
                helper.assertTrue(status(operator, panel).equals("CONTROLLING"), "Waiting for CONTROLLING: " + status(operator, panel));
                var answer = ControlLoopGameTests.lastCommandReply(operator, panel);
                helper.assertTrue(answer.getLong("sequence") == 1 && answer.getString("reply").equals("APPLIED"),
                        "The program edit was answered " + answer.getString("reply"));
                var facts = world.controls().facts().panel(panel);
                helper.assertTrue(facts.program() != null && facts.revision() == revision[0] + 1, "The box does not hold the program");
                double measured = ControlLoopGameTests.flow(helper, world, meterId);
                helper.assertTrue(near(measured, target[0]), "Waiting for the program to hold the target: " + measured + " of " + target[0]);
                helper.assertTrue(FlowControl.ControlValve.unconfigured().equals(world.registrations().get(valveId).device().control()),
                        "The plan was written into the valve's saved law");
                held[0] = measured;
                // The program dropped and the same loop enabled as settings, in one cadence: one revision.
                var settings = new ControlSettings("FIC-1", true, flowmeter[0].instance(), valveId, Sensor.Unit.KILOGRAM_PER_SECOND, target[0],
                        ControlSettings.Action.OUTLET);
                revision[0] = facts.revision();
                var menu = ControlLoopGameTests.menu(helper, operator);
                world.controls().program(menu, 2, panel, revision[0], null);
                world.controls().edit(menu, 3, panel, revision[0], settings);
                phase[0] = 3;
                helper.assertTrue(false, "Waiting for the cadence to apply the simple form");
            }
            if (phase[0] == 3) {
                var facts = world.controls().facts().panel(panel);
                helper.assertTrue(facts.program() == null && facts.settings().enabled() && facts.revision() == revision[0] + 1,
                        "Waiting for the simple form in one revision");
                helper.assertTrue(status(operator, panel).equals("CONTROLLING"), "Waiting for CONTROLLING: " + status(operator, panel));
                double measured = ControlLoopGameTests.flow(helper, world, meterId);
                helper.assertTrue(near(measured, target[0]) && near(measured, held[0]),
                        "Waiting for the simple form to hold the program's flow: " + measured + " of " + held[0]);
                for (var site : cables) world.controls().removeCable(site);
                level.removeBlock(controller, false);
                for (var p : line) level.removeBlock(p, false);
                phase[0] = 4;
                helper.assertTrue(false, "Waiting for cleanup");
            }
            for (long id : ids) helper.assertTrue(!world.registrations().containsKey(id), "Waiting for cleanup of " + id);
            helper.assertTrue(world.controls().facts().panel(panel) == null, "The removed controller kept its facts");
        });
    }

    /** The flow loop's template on {@code sensor} and valve {@code valve} at {@code target} kg/s, as a saved program. */
    static ProgramFacts template(UUID sensor, long valve, double target) {
        var out = ControlOutput.of(valve, ControlOutput.Kind.VALVE_MASS_FLOW);
        var blocks = List.<Block>of(
                new Block.Tag("pv", sensor, Dimension.MASS_FLOW),
                new Block.Constant("sp", Dimension.MASS_FLOW, target),
                new Block.Hold("hold", Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Block.Hold.Action.AUTO, Dimension.MASS_FLOW),
                new Block.Handle("out", out.id(), Block.Handle.Fail.HOLD, 0));
        var wires = List.of(new Wire("pv", 0, "hold", 0), new Wire("sp", 0, "hold", 1), new Wire("hold", 0, "out", 0));
        var places = Map.of("pv", new ProgramFacts.Place(0, 0), "sp", new ProgramFacts.Place(0, 40), "hold", new ProgramFacts.Place(60, 20),
                "out", new ProgramFacts.Place(120, 20));
        return new ProgramFacts(true, new Program(blocks, wires), places, Map.of("out", out));
    }

    /** The status the latest view of {@code panel} showed, or "" for none. */
    private static String status(ControlLoopGameTests.ViewCapture capture, UUID panel) {
        for (int i = capture.views.size() - 1; i >= 0; i--) {
            var view = capture.views.get(i);
            if (!view.panel().equals(panel)) continue;
            var rows = view.data().getList("controllers", Tag.TAG_COMPOUND);
            return rows.isEmpty() ? "" : rows.getCompound(0).getString("status");
        }
        return "";
    }

    private static boolean near(double value, double expected) {
        return Math.abs(value - expected) <= .02 * expected;
    }
}
