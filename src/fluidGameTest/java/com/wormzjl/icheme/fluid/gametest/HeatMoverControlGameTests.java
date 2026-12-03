package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.ControlService;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.HeatControl;
import com.wormzjl.icheme.science.fluid.network.HeatSide;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.testworld.PlantBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * A heat side's and an in-line pump's own controllers (batch 2026-12-01-control-system, brief 9) in the real server.
 * <ul>
 * <li>An exchanger whose shell side has its bypass fitted (ExchangerChunkGameTests' paired station), its trim left in manual: the
 * shell side's own controller, opened from the side as its Control tab does, enabled on the side's own outlet temperature at
 * 45 °C, plans the station's two valves (owner decision of 2026-12-02): the operation's controller becomes the order's
 * (OUTLET_TEMPERATURE at 318.15 K, the trim's own low limit and share), while the exchanger's own heat side in the slice takes
 * no controller (no internal bypass). Switched off, the trim's own controller stands again.</li>
 * <li>Water from a generator at 1.2 bar, bounded by a feed valve at 2 % of the drum a cadence, fills a lying drum, vented to a 1 atm void; its liquid leaves through an in-line pump 6 m
 * down to a 1 atm void. The pump's own controller, enabled on the drum's level at 50 %, holds it in 50 ± 10 % by the pump's set
 * flow (MOVER_FLOW, the valve's balance with the pump's pipe as the actuator). Its registration keeps its own set flow.</li>
 * </ul>
 * Compiled only in brief 9 (no GameTest run: the batch's final lane). Each test removes what it placed.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class HeatMoverControlGameTests {
    private HeatMoverControlGameTests() {}

    static final double OUTLET = 318.15, SETPOINT = 50, BAND = 10, OWN_FLOW = .002;

    @GameTest(template = "empty", timeoutTicks = 6000, batch = "heat-own-controller")
    public static void aFittedExchangerSidesOwnControllerHoldsItsOutletThroughItsBypassValves(GameTestHelper helper) {
        var plant = new PlantBuilder(helper.getLevel(), helper.absolutePos(new BlockPos(8, 2, 8)), new BlockPos(-16, -2, -16), new BlockPos(32, 16, 32));
        var station = ExchangerChunkGameTests.buildBypass(plant, false);
        var world = plant.world;
        long side = station.shell();
        var hosted = ControlFacts.hosted(side);
        var operator = new ControlLoopGameTests.ViewCapture[1];
        var failure = new String[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ExchangerChunkGameTests.armed(station), "Waiting for the paired station and both flowmeters"))
                .thenExecute(() -> {
                    var record = world.registrations().get(side);
                    helper.assertTrue(record.device().heat().fittedBypass() && record.device().heat().trim().mode() == HeatUnit.Mode.OFF,
                            "The shell side has no fitted bypass in manual");
                    helper.assertTrue(world.controls().hostsController(side), "The fitted side may not hold its own controller");
                    // The side's Control tab: opened from a cell of the exchanger whose registration is the shell side.
                    var cell = cellOf(plant, side);
                    helper.assertTrue(cell != null, "No cell of the exchanger is its shell side");
                    operator[0] = ControlLoopGameTests.operator(plant.level, cell);
                    world.controls().openHosted(operator[0].player, side, cell);
                    var panel = world.controls().facts().panel(hosted);
                    helper.assertTrue(panel != null && panel.hosted() && panel.host() == side, "The side's Control tab made no controller of its own");
                    var menu = ControlLoopGameTests.menu(helper, operator[0]);
                    world.controls().edit(menu, hosted, panel.revision(), new ControlSettings("TIC-1", true, outletChannel(plant, side), side,
                            Sensor.Unit.KELVIN, OUTLET, ControlSettings.Action.OUTLET));
                })
                .thenWaitUntil(() -> {
                    var operation = station.operation();
                    var trim = world.registrations().get(side).device().heat().trim();
                    var expected = new HeatControl(HeatControl.Target.OUTLET_TEMPERATURE, OUTLET, trim.lowLimit(), 1 - trim.share());
                    helper.assertTrue(operation != null && expected.equals(operation.controller()),
                            "Waiting for the order to reach the bypass valves: " + (operation == null ? null : operation.controller()));
                    for (var snapshot : world.diagnosticSnapshots())
                        for (var pipe : snapshot.graph().pipes())
                            if (pipe.heat() instanceof HeatSide law && law.control() != null)
                                failure[0] = "The exchanger's heat side took a controller: " + law.control();
                    helper.assertTrue(failure[0] == null, failure[0]);
                })
                .thenExecute(() -> {
                    var panel = world.controls().facts().panel(hosted);
                    world.controls().edit(ControlLoopGameTests.menu(helper, operator[0]), hosted, panel.revision(),
                            new ControlSettings("TIC-1", false, panel.settings().sensor(), side, Sensor.Unit.KELVIN, OUTLET, ControlSettings.Action.OUTLET));
                })
                .thenWaitUntil(() -> {
                    var operation = station.operation();
                    var own = world.registrations().get(side).device().heat().trimController();
                    helper.assertTrue(operation != null && java.util.Objects.equals(own, operation.controller()),
                            "Waiting for the trim's own controller again: " + (operation == null ? null : operation.controller()));
                })
                .thenExecute(() -> {
                    operator[0].player.closeContainer();
                    plant.hold();
                    plant.remove();
                    plant.release();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000, batch = "pump-own-controller")
    public static void anInLinePumpsOwnControllerHoldsItsDrumsLevel(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper, helper.absolutePos(new BlockPos(8, 4, 8)), new BlockPos(-8, -3, -8), new BlockPos(16, 24, 16));
        var level = plant.level;
        var world = plant.world;
        plant.hold();
        var drum = plant.place(EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 2), 0, 6, 0);
        var water = LevelLoopGameTests.water();
        var feed = LevelLoopGameTests.line(plant, drum, Role.SIDE, 4, 0);
        var generator = feed.getLast();
        level.setBlock(generator, ModBlocks.FLUID_GENERATOR.get().defaultBlockState(), Block.UPDATE_ALL);
        plant.devices.add(generator);
        for (int k = feed.size() - 2; k >= 0; k--) plant.pipe(feed.get(k));
        // The feed's control valve two cells out, its flow toward the drum, its flowmeter on the next pipe out (the rig's bound,
        // HostedValveGameTests.fitFeed and bindFeed).
        var feedValveAt = feed.get(2);
        var feedMeterAt = feed.get(3);
        plant.valves.put(feedValveAt, PlantBuilder.out(drum, Role.SIDE).getOpposite());
        var outlet = LevelLoopGameTests.line(plant, drum, Role.LIQUID_OUTLET, 2, 6);
        for (int k = 0; k < outlet.size() - 1; k++) plant.pipe(outlet.get(k));
        level.setBlock(outlet.getLast(), ModBlocks.FLUID_VOID.get().defaultBlockState(), Block.UPDATE_ALL);
        plant.devices.add(outlet.getLast());
        var pumpAt = outlet.get(1);
        var vent = LevelLoopGameTests.line(plant, drum, Role.VAPOUR_OUTLET, 3, 0);
        for (int k = 0; k < vent.size() - 1; k++) plant.pipe(vent.get(k));
        level.setBlock(vent.getLast(), ModBlocks.FLUID_VOID.get().defaultBlockState(), Block.UPDATE_ALL);
        plant.devices.add(vent.getLast());
        for (var line : List.of(feed, outlet, vent))
            world.resizeLine(LevelLoopGameTests.id(plant, line.get(1)), LevelLoopGameTests.BORE, x -> com.wormzjl.icheme.science.equipment.PipeSizes.MAX_BORE);
        for (var v : plant.valves.entrySet()) plant.install(v.getKey(), v.getValue());
        // The generator level with the drum's inlet: at 1 atm until the feed valve has its law, so nothing flows before.
        long generatorId = LevelLoopGameTests.id(plant, generator), feedValve = LevelLoopGameTests.id(plant, feedValveAt);
        TankCharge.run(world, generatorId, new FluidDeviceSpec(1, 300, 101_325, water));
        TankCharge.run(world, LevelLoopGameTests.id(plant, outlet.getLast()), new FluidDeviceSpec(1, 300, 101_325, water));
        TankCharge.run(world, LevelLoopGameTests.id(plant, vent.getLast()), new FluidDeviceSpec(1, 300, 101_325,
                FluidDeviceSpec.nitrogen(MaterialRuntime.active()).composition()));
        long pump = LevelLoopGameTests.id(plant, pumpAt);
        var hosted = ControlFacts.hosted(pump);
        var s = new Object() {
            long drumId, settled = -1;
            UUID sensor, feedMeter;
            ControlLoopGameTests.ViewCapture operator;
        };
        long cadence = ControlService.CADENCE;
        helper.startSequence()
                .thenExecute(() -> {
                    // The outlet's second pipe made an in-line pump as the item installs it (its block state, the pipe's mover, the drawn
                    // geometry), discharging down the line, with its own set flow.
                    var towards = Direction.fromDelta(outlet.get(2).getX() - pumpAt.getX(), outlet.get(2).getY() - pumpAt.getY(), outlet.get(2).getZ() - pumpAt.getZ());
                    var state = level.getBlockState(pumpAt).setValue(com.wormzjl.icheme.world.level.block.FluidDeviceBlock.FACING, towards)
                            .setValue(com.wormzjl.icheme.world.level.block.FluidDeviceBlock.INLINE_MOVER, com.wormzjl.icheme.world.level.block.FluidDeviceBlock.InlineMover.PUMP);
                    level.setBlock(pumpAt, com.wormzjl.icheme.world.level.block.FluidDeviceBlock.connectedState(state, level, pumpAt), Block.UPDATE_ALL);
                    if (!world.installPipeMover(pump, com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.valueOf(towards.name()),
                            com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PUMP))
                        throw new IllegalStateException("The pipe at " + pumpAt.toShortString() + " takes no pump");
                    if (level.getBlockEntity(pumpAt) instanceof com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity entity) entity.refreshGeometry(entity.bore(), true);
                    var old = world.registrations().get(pump);
                    world.edit(pump, old.revision(), old.device().withControl(new FlowControl.Pump(OWN_FLOW, 300_000, true)), old.spec());
                })
                .thenWaitUntil(() -> helper.assertTrue(world.committedDevice(pump).map(d -> d.control() instanceof FlowControl.Pump).orElse(false)
                        && plant.valvesInstalled() && world.committedDevice(feedValve).map(d -> d.control() instanceof FlowControl.ControlValve).orElse(false)
                        && InstrumentHosts.at(level, drum.controller()) != null
                        && world.view(InstrumentHosts.at(level, drum.controller()).identity()).tank() != null,
                        "Waiting for the committed pump and the drum"))
                .thenExecute(() -> {
                    s.drumId = InstrumentHosts.at(level, drum.controller()).identity();
                    s.sensor = LevelLoopGameTests.fit(plant, drum.controller(), Sensor.Kind.LEVEL, ModItems.DIGITAL_LEVEL_METER.get());
                    s.feedMeter = HostedValveGameTests.fitFeed(plant, world, feedValveAt, feedMeterAt);
                })
                .thenWaitUntil(() -> helper.assertTrue(PlantBuilder.port(plant, drum.origin(), CableMedium.DATA) != null
                        && ColumnFailureModesReviewWorld.pipePort(plant, pumpAt) != null
                        && HostedValveGameTests.feedSockets(plant, feedValveAt, feedMeterAt), "Waiting for the data sockets"))
                .thenExecute(() -> {
                    HostedValveGameTests.bindFeed(plant, world, feedValveAt, feedMeterAt, s.feedMeter, generatorId, s.drumId, new FluidDeviceSpec(1, 300, 120_000, water));
                    // The pump's FE, as a player gives it: a creative source on a free side, off its data socket's cable cells (a
                    // placed in-line mover's store starts empty, M-04).
                    var socket = ColumnFailureModesReviewWorld.pipePort(plant, pumpAt);
                    var lead = java.util.Set.of(socket.cell().relative(socket.face()), com.wormzjl.icheme.runtime.control.DataPorts.leadCell(socket.centre(), socket.face()));
                    boolean powered = false;
                    for (var face : Direction.values()) {
                        var beside = pumpAt.relative(face);
                        if (!level.isEmptyBlock(beside) || plant.devices.contains(beside) || lead.contains(beside)) continue;
                        plant.devices.add(FluidPumpStartupGameTests.powerInlineMover(level, pumpAt, face));
                        powered = true;
                        break;
                    }
                    helper.assertTrue(powered, "No free side for the in-line pump's power source");
                    PlantBuilder.lay(plant, List.<DataPort>of(PlantBuilder.port(plant, drum.origin(), CableMedium.DATA),
                            ColumnFailureModesReviewWorld.pipePort(plant, pumpAt)), CableMedium.DATA);
                    helper.assertTrue(world.controls().hostsController(pump), "The in-line pump may not hold its own controller");
                    s.operator = ControlLoopGameTests.operator(level, pumpAt);
                    world.controls().openHosted(s.operator.player, pump, pumpAt);
                    var panel = world.controls().facts().panel(hosted);
                    helper.assertTrue(panel != null && panel.host() == pump && !panel.settings().enabled(), "The pump's Control tab made no controller, off");
                    world.controls().edit(ControlLoopGameTests.menu(helper, s.operator), hosted, panel.revision(),
                            new ControlSettings("LIC-30", true, s.sensor, pump, Sensor.Unit.HEIGHT_PERCENT, SETPOINT, ControlSettings.Action.OUTLET));
                })
                .thenWaitUntil(() -> {
                    var row = HostedValveGameTests.row(s.operator, hosted);
                    helper.assertTrue(row != null && row.getString("status").startsWith("CONTROLLING"), "Waiting for CONTROLLING: " + HostedValveGameTests.status(row));
                    helper.assertTrue(HostedValveGameTests.mode(row, pump).equals("AUTO"), "Waiting for AUTO: " + HostedValveGameTests.mode(row, pump));
                    // Regulating, not inside the band by luck: the pump runs and passes the bounded feed.
                    double l = HostedValveGameTests.level(world, s.drumId), flow = HostedValveGameTests.flow(world, pump);
                    if (!(Math.abs(l - SETPOINT) <= BAND) || !(flow > 0)) {
                        s.settled = -1;
                        helper.assertTrue(false, "Waiting for the level in " + SETPOINT + " ± " + BAND + " % with flow through the pump: " + l + " %, " + flow + " kg/s");
                    }
                    if (s.settled < 0) s.settled = world.onlineTick();
                    helper.assertTrue(world.onlineTick() - s.settled >= 2 * cadence, "Waiting two cadences inside the band");
                    helper.assertTrue(world.registrations().get(pump).device().control() instanceof FlowControl.Pump own && own.requestedVolumeFlow() == OWN_FLOW,
                            "The order changed the pump's registration");
                })
                .thenExecute(() -> {
                    s.operator.player.closeContainer();
                    plant.remove();
                })
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the plant to leave"))
                .thenExecute(() -> {
                    plant.release();
                    helper.assertTrue(world.controls().facts().panel(hosted) == null, "The pump's own controller stayed after its pump");
                })
                .thenSucceed();
    }

    /** A cell of the plant's equipment whose registration is {@code id} (an equipment side's cell), or null. */
    static BlockPos cellOf(PlantBuilder plant, long id) {
        for (var at : BlockPos.betweenClosed(plant.low, plant.high))
            if (plant.level.getBlockEntity(at) instanceof com.wormzjl.icheme.runtime.fluid.FluidView.Receiver r && r.fluidIdentity() == id)
                return at.immutable();
        return null;
    }

    /** Heat side {@code side}'s own outlet temperature channel: as {@code BuiltInInputs} names it on its equipment's host. */
    static UUID outletChannel(PlantBuilder plant, long side) {
        var heat = plant.world.registrations().get(side).device().heat();
        var host = InstrumentHosts.at(plant.level, plant.column.controller());
        String channel = (heat.side() == com.wormzjl.icheme.science.equipment.HeatSides.Side.SHELL ? "shell_outlet" : "tube_outlet") + "_temperature";
        return UUID.nameUUIDFromBytes(("icheme:equipment-input:" + host.identity() + ":" + channel).getBytes(StandardCharsets.UTF_8));
    }
}
