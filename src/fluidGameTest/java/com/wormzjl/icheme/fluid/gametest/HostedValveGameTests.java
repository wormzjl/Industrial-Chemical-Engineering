package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.ControlService;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A valve's own controller (batch 2026-12-01-control-system, brief 7) in the real server. Water from a generator at 1.2 bar
 * fills a lying 1.5 m by 4 m drum, vented to a 1 atm void; its liquid leaves through a control valve 6 m down to a 1 atm
 * void. A digital level meter on the drum is a data cable away from the valve. The valve's own controller is opened from
 * the valve (as its Control tab does) and enabled on the level at 50 %: a LEVEL tag on a control valve is its volume flow
 * handle, the balance law. Its view says AUTO and CONTROLLING, and the drum's level settles in 50 ± 10 %. A control box is
 * then cabled to the valve and enabled on the same level and valve: the box wins, the valve's controller reads
 * "HELD BY XC-1" and its mode REMOTE. The box switched off gives the valve back: AUTO and CONTROLLING again. The plant
 * removed, the valve's controller leaves with its valve. The test removes everything it placed.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class HostedValveGameTests {
    private HostedValveGameTests() {}

    static final double SETPOINT = 50, BAND = 10;

    /** The run's state between the sequence's steps. */
    private static final class State {
        long valve, drum;
        UUID sensor, hosted;
        BlockPos valveAt, boxAt;
        ControlPanelBlockEntity box;
        ControlLoopGameTests.ViewCapture operator, boxOperator;
        long settled = -1;
        String failure;
    }

    @GameTest(template = "empty", timeoutTicks = 20000, batch = "hosted-valve")
    public static void aLevelValvesOwnControllerHoldsItsDrumAndYieldsToABox(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper, helper.absolutePos(new BlockPos(8, 4, 8)), new BlockPos(-8, -3, -8), new BlockPos(16, 24, 16));
        var level = plant.level;
        var world = plant.world;
        var s = new State();
        plant.hold();
        var drum = plant.place(EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 2), 0, 6, 0);
        var water = LevelLoopGameTests.water();
        // The feed: a generator four cells out along the drum's side inlet, its pipes placed from it toward the drum.
        var feed = LevelLoopGameTests.line(plant, drum, Role.SIDE, 4, 0);
        var generator = feed.getLast();
        level.setBlock(generator, ModBlocks.FLUID_GENERATOR.get().defaultBlockState(), Block.UPDATE_ALL);
        plant.devices.add(generator);
        for (int k = feed.size() - 2; k >= 0; k--) plant.pipe(feed.get(k));
        // The liquid out through the level valve, then 6 m down to a void at 1 atm; the vapour to a void at 1 atm.
        var outlet = LevelLoopGameTests.line(plant, drum, Role.LIQUID_OUTLET, 2, 6);
        for (int k = 0; k < outlet.size() - 1; k++) plant.pipe(outlet.get(k));
        level.setBlock(outlet.getLast(), ModBlocks.FLUID_VOID.get().defaultBlockState(), Block.UPDATE_ALL);
        plant.devices.add(outlet.getLast());
        s.valveAt = outlet.get(1);
        plant.valves.put(s.valveAt, PlantBuilder.out(drum, Role.LIQUID_OUTLET));
        var vent = LevelLoopGameTests.line(plant, drum, Role.VAPOUR_OUTLET, 3, 0);
        for (int k = 0; k < vent.size() - 1; k++) plant.pipe(vent.get(k));
        level.setBlock(vent.getLast(), ModBlocks.FLUID_VOID.get().defaultBlockState(), Block.UPDATE_ALL);
        plant.devices.add(vent.getLast());
        for (var line : List.of(feed, outlet, vent))
            world.resizeLine(LevelLoopGameTests.id(plant, line.get(1)), LevelLoopGameTests.BORE, x -> com.wormzjl.icheme.science.equipment.PipeSizes.MAX_BORE);
        for (var v : plant.valves.entrySet()) plant.install(v.getKey(), v.getValue());
        TankCharge.run(world, LevelLoopGameTests.id(plant, generator), new FluidDeviceSpec(1, 300, 120_000, water));
        TankCharge.run(world, LevelLoopGameTests.id(plant, outlet.getLast()), new FluidDeviceSpec(1, 300, 101_325, water));
        TankCharge.run(world, LevelLoopGameTests.id(plant, vent.getLast()), new FluidDeviceSpec(1, 300, 101_325,
                FluidDeviceSpec.nitrogen(MaterialRuntime.active()).composition()));
        s.valve = LevelLoopGameTests.id(plant, s.valveAt);
        s.hosted = ControlFacts.hosted(s.valve);
        long cadence = ControlService.CADENCE;
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(plant.valvesInstalled()
                        && world.committedDevice(s.valve).map(d -> d.control() instanceof FlowControl.ControlValve).orElse(false)
                        && InstrumentHosts.at(level, drum.controller()) != null
                        && world.view(InstrumentHosts.at(level, drum.controller()).identity()).tank() != null,
                        "Waiting for the committed control valve and the drum"))
                .thenExecute(() -> {
                    s.drum = InstrumentHosts.at(level, drum.controller()).identity();
                    world.instruments().legacyInstalled(s.valve, Instrument.Type.PRESSURE_VALVE);
                    var e = (FluidDeviceBlockEntity) level.getBlockEntity(s.valveAt);
                    e.refreshGeometry(e.bore(), true);
                    s.sensor = LevelLoopGameTests.fit(plant, drum.controller(), Sensor.Kind.LEVEL, ModItems.DIGITAL_LEVEL_METER.get());
                    s.boxAt = drum.origin().relative(Direction.EAST, 6);
                    s.box = ColumnFailureModesReviewWorld.panel(plant, s.boxAt, Direction.WEST, false);
                })
                .thenWaitUntil(() -> helper.assertTrue(PlantBuilder.port(plant, drum.origin(), CableMedium.DATA) != null
                        && ColumnFailureModesReviewWorld.pipePort(plant, s.valveAt) != null && s.box.dataPort() != null, "Waiting for the data sockets"))
                // The level meter a data cable away from the valve; the box not yet cabled.
                .thenExecute(() -> {
                    PlantBuilder.lay(plant, List.<DataPort>of(PlantBuilder.port(plant, drum.origin(), CableMedium.DATA),
                            ColumnFailureModesReviewWorld.pipePort(plant, s.valveAt)), CableMedium.DATA);
                    // The valve's Control tab: the server opens its own controller, made at the first open, off.
                    s.operator = ControlLoopGameTests.operator(level, s.valveAt);
                    world.controls().openHosted(s.operator.player, s.valve, s.valveAt);
                    var menu = ControlLoopGameTests.menu(helper, s.operator);
                    helper.assertTrue(menu.panel().equals(s.hosted) && menu.host() == s.valve, "The valve's Control tab opened another panel");
                    var panel = world.controls().facts().panel(s.hosted);
                    helper.assertTrue(panel != null && panel.hosted() && panel.host() == s.valve && !panel.settings().enabled(),
                            "The first open did not make the valve's own controller, off");
                    world.controls().edit(menu, s.hosted, panel.revision(),
                            new ControlSettings("LIC-20", true, s.sensor, s.valve, Sensor.Unit.HEIGHT_PERCENT, SETPOINT, ControlSettings.Action.OUTLET));
                })
                // AUTO: the valve's own controller holds the level by the balance law.
                .thenWaitUntil(() -> {
                    var row = row(s.operator, s.hosted);
                    helper.assertTrue(row != null && row.getString("status").startsWith("CONTROLLING"), "Waiting for CONTROLLING: " + status(row));
                    helper.assertTrue(mode(row, s.valve).equals("AUTO"), "Waiting for AUTO: " + mode(row, s.valve));
                    double l = level(world, s.drum);
                    if (!(Math.abs(l - SETPOINT) <= BAND)) {
                        s.settled = -1;
                        helper.assertTrue(false, "Waiting for the level in " + SETPOINT + " ± " + BAND + " %: " + l);
                    }
                    if (s.settled < 0) s.settled = world.onlineTick();
                    helper.assertTrue(world.onlineTick() - s.settled >= 2 * cadence, "Waiting two cadences inside the band");
                })
                // REMOTE: a control box cabled to the valve, on the same level and valve, takes the valve's handle.
                .thenExecute(() -> {
                    PlantBuilder.lay(plant, List.<DataPort>of(s.box.dataPort(), ColumnFailureModesReviewWorld.pipePort(plant, s.valveAt)), CableMedium.DATA);
                    s.boxOperator = ControlLoopGameTests.operator(level, s.boxAt);
                    ControlPanelMenu.open(s.boxOperator.player, s.boxAt);
                    var id = s.box.identity();
                    world.controls().edit(ControlLoopGameTests.menu(helper, s.boxOperator), id, world.controls().facts().panel(id).revision(),
                            new ControlSettings("XC-1", true, s.sensor, s.valve, Sensor.Unit.HEIGHT_PERCENT, SETPOINT, ControlSettings.Action.OUTLET));
                })
                .thenWaitUntil(() -> {
                    var box = row(s.boxOperator, s.box.identity());
                    helper.assertTrue(box != null && box.getString("status").startsWith("CONTROLLING"), "Waiting for the box to control: " + status(box));
                    var row = row(s.operator, s.hosted);
                    helper.assertTrue(row != null && row.getString("status").startsWith("HELD BY "), "Waiting for HELD BY XC-1: " + status(row));
                    helper.assertTrue(mode(row, s.valve).equals("REMOTE"), "Waiting for REMOTE: " + mode(row, s.valve));
                })
                // The box switched off gives the valve back.
                .thenExecute(() -> {
                    var id = s.box.identity();
                    world.controls().edit(ControlLoopGameTests.menu(helper, s.boxOperator), id, world.controls().facts().panel(id).revision(),
                            new ControlSettings("XC-1", false, s.sensor, s.valve, Sensor.Unit.HEIGHT_PERCENT, SETPOINT, ControlSettings.Action.OUTLET));
                })
                .thenWaitUntil(() -> {
                    var row = row(s.operator, s.hosted);
                    helper.assertTrue(row != null && row.getString("status").startsWith("CONTROLLING"), "Waiting for CONTROLLING again: " + status(row));
                    helper.assertTrue(mode(row, s.valve).equals("AUTO"), "Waiting for AUTO again: " + mode(row, s.valve));
                    helper.assertTrue(FlowControl.ControlValve.class.isInstance(world.registrations().get(s.valve).device().control()),
                            "The valve lost its registry law");
                })
                .thenExecute(() -> {
                    s.operator.player.closeContainer();
                    s.boxOperator.player.closeContainer();
                    plant.remove();
                })
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the plant to leave"))
                .thenExecute(() -> {
                    plant.release();
                    helper.assertTrue(world.controls().facts().panel(s.hosted) == null, "The valve's own controller stayed after its valve");
                })
                .thenSucceed();
    }

    /** The first controller row of the latest view of {@code panel} {@code capture} received, or null. */
    static CompoundTag row(ControlLoopGameTests.ViewCapture capture, UUID panel) {
        if (capture == null) return null;
        for (int i = capture.views.size() - 1; i >= 0; i--) {
            var view = capture.views.get(i);
            if (!view.panel().equals(panel)) continue;
            var rows = view.data().getList("controllers", Tag.TAG_COMPOUND);
            return rows.isEmpty() ? null : rows.getCompound(0);
        }
        return null;
    }

    static String status(CompoundTag row) {
        return row == null ? "no view" : row.getString("status");
    }

    /** The mode the row's handles on {@code host} show, by the screen's rule (ProgramPage.mode; a client class, not loaded here). */
    static String mode(CompoundTag row, long host) {
        if (row == null) return "no view";
        var modes = new ArrayList<String>();
        var outputs = row.getList("outputs", Tag.TAG_COMPOUND);
        for (int i = 0; i < outputs.size(); i++) {
            var out = outputs.getCompound(i);
            if (out.getLong("id") != host) continue;
            var handles = out.getList("handles", Tag.TAG_COMPOUND);
            for (int j = 0; j < handles.size(); j++) modes.add(handles.getCompound(j).getString("mode"));
        }
        return modes.contains("REMOTE") ? "REMOTE" : modes.contains("AUTO") ? "AUTO" : "HAND";
    }

    /** The drum's level, % of its height, from its condensed volume. */
    static double level(FluidWorldAuthority world, long drum) {
        var view = world.view(drum);
        return view.tank() == null || view.state() == null ? Double.NaN : 100 * view.tank().level(view.state()) / view.tank().levelHeight();
    }
}
