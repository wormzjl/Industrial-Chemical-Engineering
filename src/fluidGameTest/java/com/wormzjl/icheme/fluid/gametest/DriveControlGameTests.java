package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.ControlService;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.ShaftTrains;
import com.wormzjl.icheme.runtime.fluid.ShaftUnit;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.machine.Motor;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A drive's and a generator's own controller (batch 2026-12-01-control-system, brief 8) in the real server. Three plants:
 * <ul>
 * <li>a variable-speed motor holds its pump's discharge pressure: water from a generator at 2 bar through the pump to a void
 * at 1 atm, a pressure probe on the discharge line a data cable from the motor. The motor's own settings first run it at its
 * full and at 60 % speed, each pressure read; its own controller then holds their mean, and the motor settles between the
 * two speeds;</li>
 * <li>a level pump: water from a generator at 1.2 bar fills a lying drum vented to 1 atm; its liquid leaves through a pump on
 * a variable motor to a void at 1 atm. A level meter on the drum is a data cable from the motor; the motor's own controller
 * holds 50 % by the balance law (the casing's flow);</li>
 * <li>a generator's power order: HP steam turns a steam turbine and the generator it drives, the generator's store drained
 * every tick. The generator's own controller holds half the power it gave unordered, on its own electric power; the
 * turbine's governor follows: its shaft power falls with the generator's.</li>
 * </ul>
 * Each test removes everything it placed before it passes or fails.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class DriveControlGameTests {
    private DriveControlGameTests() {}

    static final BlockPos BASE = new BlockPos(8, 4, 8);

    @GameTest(template = "empty", timeoutTicks = 20000, batch = "drive-control-pressure")
    public static void aMotorHoldsItsPumpsDischargePressure(GameTestHelper helper) {
        var base = helper.absolutePos(BASE);
        var plant = AssemblyGameTests.plant(helper, base, new BlockPos(-8, -3, -8), new BlockPos(16, 12, 16));
        var level = plant.level;
        var world = plant.world;
        String[] failure = {null};
        Vessel[] motor = {null}, casing = {null};
        BlockPos[] probeAt = {null};
        long[] unit = {0};
        double[] high = {Double.NaN}, low = {Double.NaN}, top = {Double.NaN};
        UUID[] sensor = {null};
        long[] settled = {-1};
        var sequence = helper.startSequence();
        try {
            plant.hold();
            var pump = plant.place(PlantBuilder.unit(EquipmentShape.Kind.PUMP), 0, 0, 0);
            casing[0] = pump;
            var suction = PlantBuilder.front(pump, Role.SUCTION);
            var generator = suction.relative(PlantBuilder.out(pump, Role.SUCTION));
            plant.pipe(suction);
            level.setBlock(generator, ModBlocks.FLUID_GENERATOR.get().defaultBlockState(), Block.UPDATE_ALL);
            plant.devices.add(generator.immutable());
            // The discharge line: four pipes out, then a void at 1 atm; the probe on its second pipe.
            var discharge = PlantBuilder.front(pump, Role.DISCHARGE);
            var d = PlantBuilder.out(pump, Role.DISCHARGE);
            for (int k = 0; k < 4; k++) plant.pipe(discharge.relative(d, k));
            var sink = discharge.relative(d, 4);
            level.setBlock(sink, ModBlocks.FLUID_VOID.get().defaultBlockState(), Block.UPDATE_ALL);
            plant.devices.add(sink.immutable());
            probeAt[0] = discharge.relative(d, 1).immutable();
            var water = FluidDeviceSpec.water(MaterialRuntime.active()).composition();
            TankCharge.run(world, LevelLoopGameTests.id(plant, generator), new FluidDeviceSpec(1, 298.15, 2e5, water));
            // The void a quarter of the pump's rated rise above its suction: the pump makes head at every speed the test runs
            // (60 % speed still lifts about a third of it), so its discharge pressure rises with its speed on its own curve. At
            // 1 atm the 2 bar suction pushed the flow through a pump turning as a throttle, below its suction at every speed.
            double rise = .25 * 997 * 9.81 * pump.shape().duty().head();
            TankCharge.run(world, LevelLoopGameTests.id(plant, sink), new FluidDeviceSpec(1, 298.15, 2e5 + rise, water));
            motor[0] = variableMotor(plant, base, pump);
        } catch (RuntimeException e) {
            failure[0] = "build: " + e;
        }
        helper.onEachTick(() -> feed(plant, motor[0], failure));
        Supplier<String> status = () -> unit[0] == 0 ? "no motor unit" : world.shafts().view(unit[0]).status();
        if (failure[0] == null) {
            sequence = sequence.thenWaitUntil(() -> {
                        var u = world.shafts().unitAt(plant.position(motor[0].origin()));
                        helper.assertTrue(u != null && PlantBuilder.port(plant, motor[0].origin(), CableMedium.DATA) != null
                                && PlantBuilder.port(plant, casing[0].origin(), CableMedium.DATA) != null, "Waiting for the motor's and the pump's data sockets");
                        unit[0] = u.id();
                    })
                    // The probe fitted on the discharge pipe: the pipe's data socket comes with it.
                    .thenExecute(() -> sensor[0] = LevelLoopGameTests.fit(plant, probeAt[0], Sensor.Kind.PRESSURE, ModItems.PRESSURE_PROBE.get()))
                    .thenWaitUntil(() -> helper.assertTrue(ColumnFailureModesReviewWorld.pipePort(plant, probeAt[0]) != null, "Waiting for the probe's data socket"))
                    .thenExecute(() -> {
                        // The motor regulates the casing its cable reaches: the cable joins the motor, its pump and the probe.
                        PlantBuilder.lay(plant, List.<DataPort>of(PlantBuilder.port(plant, motor[0].origin(), CableMedium.DATA),
                                PlantBuilder.port(plant, casing[0].origin(), CableMedium.DATA), ColumnFailureModesReviewWorld.pipePort(plant, probeAt[0])), CableMedium.DATA);
                        world.shafts().queue(new ShaftTrains.Configure(unit[0], new ShaftUnit.Settings(true, ShaftTrain.Mode.SPEED, 1, 0, 0)));
                    });
            // The motor's own settings: full speed, then 60 %, each pressure read after two cadences.
            sequence = steady(helper, world, sequence, () -> reading(world, plant, probeAt[0], sensor[0]), status, high, top, unit);
            sequence = sequence.thenExecute(() -> world.shafts().queue(new ShaftTrains.Configure(unit[0], new ShaftUnit.Settings(true, ShaftTrain.Mode.SPEED, .6, 0, 0))));
            sequence = steady(helper, world, sequence, () -> reading(world, plant, probeAt[0], sensor[0]), status, low, new double[1], unit);
            // Its own controller on the discharge pressure: the mean of the two, held between the two speeds.
            sequence = sequence.thenExecute(() -> {
                if (!(high[0] > low[0])) failure[0] = "the discharge pressure did not rise with the speed: " + low[0] + " to " + high[0] + " Pa";
                var operator = ControlLoopGameTests.operator(level, motor[0].origin());
                world.controls().openHosted(operator.player, unit[0], motor[0].origin());
                var menu = ControlLoopGameTests.menu(helper, operator);
                var panel = world.controls().facts().panel(ControlFacts.hosted(unit[0]));
                helper.assertTrue(panel != null && menu.host() == unit[0], "The motor's Control tab opened no controller of its own");
                world.controls().edit(menu, panel.id(), panel.revision(),
                        new ControlSettings("PIC-1", true, sensor[0], unit[0], Sensor.Unit.ABSOLUTE_PASCAL, (high[0] + low[0]) / 2, ControlSettings.Action.OUTLET));
                operator.player.closeContainer();
            }).thenWaitUntil(() -> {
                if (failure[0] != null) return;
                double p = reading(world, plant, probeAt[0], sensor[0]), goal = (high[0] + low[0]) / 2, speed = world.shafts().view(unit[0]).speed();
                if (!(Math.abs(p - goal) <= .25 * (high[0] - low[0])) || !(speed < top[0])) {
                    settled[0] = -1;
                    helper.assertTrue(false, "Waiting for " + goal + " Pa below full speed: " + p + " Pa at " + speed + " rpm, " + status.get());
                }
                if (settled[0] < 0) settled[0] = world.onlineTick();
                helper.assertTrue(world.onlineTick() - settled[0] >= 2 * ControlService.CADENCE, "Waiting two cadences at the pressure");
            });
        }
        finish(helper, plant, sequence, failure);
    }

    @GameTest(template = "empty", timeoutTicks = 24000, batch = "drive-control-level")
    public static void aLevelPumpsMotorHoldsItsDrum(GameTestHelper helper) {
        var base = helper.absolutePos(BASE);
        var plant = AssemblyGameTests.plant(helper, base, new BlockPos(-10, -3, -10), new BlockPos(20, 16, 20));
        var level = plant.level;
        var world = plant.world;
        String[] failure = {null};
        Vessel[] motor = {null}, drum = {null}, casing = {null};
        long[] unit = {0}, drumId = {0}, settled = {-1};
        UUID[] sensor = {null};
        var sequence = helper.startSequence();
        try {
            plant.hold();
            drum[0] = plant.place(EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 2), 0, 6, 0);
            var water = FluidDeviceSpec.water(MaterialRuntime.active()).composition();
            // The feed: a generator at 1.2 bar four cells out along the drum's side inlet; the vent to a void at 1 atm.
            var feed = LevelLoopGameTests.line(plant, drum[0], Role.SIDE, 4, 0);
            level.setBlock(feed.getLast(), ModBlocks.FLUID_GENERATOR.get().defaultBlockState(), Block.UPDATE_ALL);
            plant.devices.add(feed.getLast());
            for (int k = feed.size() - 2; k >= 0; k--) plant.pipe(feed.get(k));
            var vent = LevelLoopGameTests.line(plant, drum[0], Role.VAPOUR_OUTLET, 3, 0);
            for (int k = 0; k < vent.size() - 1; k++) plant.pipe(vent.get(k));
            level.setBlock(vent.getLast(), ModBlocks.FLUID_VOID.get().defaultBlockState(), Block.UPDATE_ALL);
            plant.devices.add(vent.getLast());
            // The pump on the ground below the drum, its suction routed from the drum's liquid outlet; its discharge to a void at 1 atm.
            var pump = plant.place(PlantBuilder.unit(EquipmentShape.Kind.PUMP), 6, 0, 6);
            casing[0] = pump;
            plant.route(PlantBuilder.front(drum[0], Role.LIQUID_OUTLET), PlantBuilder.front(pump, Role.SUCTION));
            var discharge = PlantBuilder.front(pump, Role.DISCHARGE);
            var d = PlantBuilder.out(pump, Role.DISCHARGE);
            for (int k = 0; k < 3; k++) plant.pipe(discharge.relative(d, k));
            var sink = discharge.relative(d, 3);
            level.setBlock(sink, ModBlocks.FLUID_VOID.get().defaultBlockState(), Block.UPDATE_ALL);
            plant.devices.add(sink.immutable());
            TankCharge.run(world, LevelLoopGameTests.id(plant, feed.getLast()), new FluidDeviceSpec(1, 300, 120_000, water));
            TankCharge.run(world, LevelLoopGameTests.id(plant, sink), new FluidDeviceSpec(1, 300, 101_325, water));
            TankCharge.run(world, LevelLoopGameTests.id(plant, vent.getLast()), new FluidDeviceSpec(1, 300, 101_325,
                    FluidDeviceSpec.nitrogen(MaterialRuntime.active()).composition()));
            motor[0] = variableMotor(plant, base, pump);
        } catch (RuntimeException e) {
            failure[0] = "build: " + e;
        }
        helper.onEachTick(() -> feed(plant, motor[0], failure));
        if (failure[0] == null) {
            sequence = sequence.thenWaitUntil(() -> {
                        var u = world.shafts().unitAt(plant.position(motor[0].origin()));
                        var host = InstrumentHosts.at(level, drum[0].controller());
                        helper.assertTrue(u != null && host != null && world.view(host.identity()).tank() != null
                                && PlantBuilder.port(plant, motor[0].origin(), CableMedium.DATA) != null
                                && PlantBuilder.port(plant, drum[0].origin(), CableMedium.DATA) != null
                                && PlantBuilder.port(plant, casing[0].origin(), CableMedium.DATA) != null, "Waiting for the motor, the drum, the pump and their data sockets");
                        unit[0] = u.id();
                        drumId[0] = host.identity();
                    })
                    .thenExecute(() -> {
                        sensor[0] = LevelLoopGameTests.fit(plant, drum[0].controller(), Sensor.Kind.LEVEL, ModItems.DIGITAL_LEVEL_METER.get());
                        // The motor regulates the casing its cable reaches: the cable joins the drum, the motor and its pump.
                        PlantBuilder.lay(plant, List.<DataPort>of(PlantBuilder.port(plant, drum[0].origin(), CableMedium.DATA),
                                PlantBuilder.port(plant, motor[0].origin(), CableMedium.DATA), PlantBuilder.port(plant, casing[0].origin(), CableMedium.DATA)), CableMedium.DATA);
                        var operator = ControlLoopGameTests.operator(level, motor[0].origin());
                        world.controls().openHosted(operator.player, unit[0], motor[0].origin());
                        var menu = ControlLoopGameTests.menu(helper, operator);
                        var panel = world.controls().facts().panel(ControlFacts.hosted(unit[0]));
                        helper.assertTrue(panel != null && panel.hosted() && !panel.settings().enabled(), "The first open did not make the motor's own controller, off");
                        world.controls().edit(menu, panel.id(), panel.revision(),
                                new ControlSettings("LIC-1", true, sensor[0], unit[0], Sensor.Unit.HEIGHT_PERCENT, HostedValveGameTests.SETPOINT, ControlSettings.Action.OUTLET));
                        operator.player.closeContainer();
                    })
                    .thenWaitUntil(() -> {
                        if (failure[0] != null) return;
                        double l = HostedValveGameTests.level(world, drumId[0]);
                        if (!(Math.abs(l - HostedValveGameTests.SETPOINT) <= HostedValveGameTests.BAND)) {
                            settled[0] = -1;
                            helper.assertTrue(false, "Waiting for the level in " + HostedValveGameTests.SETPOINT + " ± " + HostedValveGameTests.BAND + " %: " + l
                                    + ", " + world.shafts().view(unit[0]).status());
                        }
                        if (settled[0] < 0) settled[0] = world.onlineTick();
                        helper.assertTrue(world.onlineTick() - settled[0] >= 2 * ControlService.CADENCE, "Waiting two cadences inside the band");
                    });
        }
        finish(helper, plant, sequence, failure);
    }

    @GameTest(template = "empty", timeoutTicks = 20000, batch = "drive-control-generator")
    public static void aGeneratorsPowerOrderIsFollowedByItsTurbinesGovernor(GameTestHelper helper) {
        var base = helper.absolutePos(BASE);
        var plant = AssemblyGameTests.plant(helper, base, new BlockPos(-10, -3, -10), new BlockPos(20, 12, 20));
        var level = plant.level;
        var world = plant.world;
        String[] failure = {null};
        Vessel[] generator = {null}, turbine = {null};
        long[] unit = {0}, driver = {0}, settled = {-1};
        double[] free = {Double.NaN}, shaft = {Double.NaN};
        boolean[] drain = {false};
        var sequence = helper.startSequence();
        try {
            plant.hold();
            turbine[0] = plant.place(PlantBuilder.unit(EquipmentShape.Kind.STEAM_TURBINE), 0, 0, 0);
            var duty = turbine[0].shape().duty();
            double speed = UnitDesign.designSpeed(turbine[0].shape());
            // A generator as large as the turbine, built for its speed, on its coupling.
            var design = UnitDesign.of(EquipmentShape.Kind.GENERATOR);
            double size = design.snap(duty.power());
            generator[0] = coupled(plant, base, turbine[0], EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT, heading -> {
                var shape = EquipmentShape.designed(EquipmentShape.Kind.GENERATOR, size, design.defaultLength(size), heading, 0, ProcessUnit.Bank.ONE);
                return shape.withDuty(shape.duty().withBaseSpeed(speed));
            }, EquipmentShape.ShaftEnd.Role.DRIVEN_INPUT);
            // HP steam at its class into the steam nozzle; the exhaust to a void at its design exhaust.
            var steam = MachineDuty.Steam.HP;
            var inlet = PlantBuilder.front(turbine[0], Role.STEAM);
            var supply = inlet.relative(PlantBuilder.out(turbine[0], Role.STEAM));
            plant.pipe(inlet);
            level.setBlock(supply, ModBlocks.FLUID_GENERATOR.get().defaultBlockState(), Block.UPDATE_ALL);
            plant.devices.add(supply.immutable());
            var exhaust = PlantBuilder.front(turbine[0], Role.EXHAUST);
            var sink = exhaust.relative(PlantBuilder.out(turbine[0], Role.EXHAUST));
            plant.pipe(exhaust);
            level.setBlock(sink, ModBlocks.FLUID_VOID.get().defaultBlockState(), Block.UPDATE_ALL);
            plant.devices.add(sink.immutable());
            var water = FluidDeviceSpec.water(MaterialRuntime.active()).composition();
            TankCharge.run(world, LevelLoopGameTests.id(plant, supply), new FluidDeviceSpec(1, steam.temperature, 1000 * steam.pressure, water));
            TankCharge.run(world, LevelLoopGameTests.id(plant, sink), new FluidDeviceSpec(1, 450, 1000 * duty.exhaust(), water));
        } catch (RuntimeException e) {
            failure[0] = "build: " + e;
        }
        helper.onEachTick(() -> {
            if (!drain[0] || failure[0] != null || generator[0] == null || plant.removing()) return;
            try {
                port(plant, generator[0]).extractEnergy(Integer.MAX_VALUE, false);
            } catch (RuntimeException e) {
                failure[0] = "drain: " + e;
            }
        });
        Supplier<ShaftTrains.View> view = () -> world.shafts().view(unit[0]);
        if (failure[0] == null) {
            // Unordered: the generator gives what the turbine turns, its store drained.
            sequence = sequence.thenWaitUntil(() -> {
                        var g = world.shafts().unitAt(plant.position(generator[0].origin()));
                        var t = world.shafts().unitAt(plant.position(turbine[0].origin()));
                        helper.assertTrue(g != null && t != null, "Waiting for the turbine's train");
                        unit[0] = g.id();
                        driver[0] = t.id();
                        drain[0] = true;
                    })
                    .thenWaitUntil(() -> helper.assertTrue(view.get().electricPower() > 0, "Waiting for the generator to give power: " + view.get().status()))
                    .thenWaitUntil(() -> {
                        if (settled[0] < 0) settled[0] = world.onlineTick();
                        helper.assertTrue(world.onlineTick() - settled[0] >= 2 * ControlService.CADENCE, "Waiting two cadences unordered");
                    })
                    .thenExecute(() -> {
                        free[0] = view.get().electricPower();
                        shaft[0] = world.shafts().view(driver[0]).shaftPower();
                        settled[0] = -1;
                        // Its own controller on its own electric power: half the power it gave.
                        var operator = ControlLoopGameTests.operator(level, generator[0].origin());
                        world.controls().openHosted(operator.player, unit[0], generator[0].origin());
                        var menu = ControlLoopGameTests.menu(helper, operator);
                        var panel = world.controls().facts().panel(ControlFacts.hosted(unit[0]));
                        helper.assertTrue(panel != null && menu.host() == unit[0], "The generator's Control tab opened no controller of its own");
                        world.controls().edit(menu, panel.id(), panel.revision(),
                                new ControlSettings("JIC-1", true, ownPower(unit[0]), unit[0], Sensor.Unit.WATT, free[0] / 2, ControlSettings.Action.OUTLET));
                        operator.player.closeContainer();
                    })
                    // The order holds the generator at half; the turbine's governor follows with its shaft power.
                    .thenWaitUntil(() -> {
                        double given = view.get().electricPower(), turned = world.shafts().view(driver[0]).shaftPower();
                        if (!(Math.abs(given - free[0] / 2) <= .1 * free[0]) || !(turned < .75 * shaft[0])) {
                            settled[0] = -1;
                            helper.assertTrue(false, "Waiting for " + free[0] / 2 + " W and the turbine below " + .75 * shaft[0] + " W: " + given + " W, "
                                    + turned + " W, " + view.get().status() + " / " + world.shafts().view(driver[0]).status());
                        }
                        if (settled[0] < 0) settled[0] = world.onlineTick();
                        helper.assertTrue(world.onlineTick() - settled[0] >= 2 * ControlService.CADENCE, "Waiting two cadences at the order");
                    });
        }
        finish(helper, plant, sequence, failure);
    }

    /** A unit's own electric power channel's instance: as {@code ControlInput.builtIn} names it. */
    /**
     * A motor whose structure's origin is no cell of it binds its data socket (batch 2026-12-01-control-system): a 1400 kW
     * motor facing south has no shell at the corner of its bounding box, where its unit is registered; the bind reaches its
     * shell at its shaft end (ShaftParts.shell), and its socket stands on its structure. Before, it never bound, and the
     * column test world's start stopped at its drive step.
     */
    @GameTest(template = "empty", timeoutTicks = 2000, batch = "drive-control-bind")
    public static void aMotorWithNoCellAtItsOriginBindsItsDataSocket(GameTestHelper helper) {
        var base = helper.absolutePos(BASE);
        var plant = AssemblyGameTests.plant(helper, base, new BlockPos(-8, -3, -8), new BlockPos(16, 12, 16));
        var world = plant.world;
        String[] failure = {null};
        Vessel[] motor = {null};
        var sequence = helper.startSequence();
        try {
            plant.hold();
            var design = UnitDesign.of(EquipmentShape.Kind.MOTOR);
            var shape = EquipmentShape.designed(EquipmentShape.Kind.MOTOR, 1400, design.defaultLength(1400), EquipmentShape.Heading.SOUTH, 0, ProcessUnit.Bank.ONE);
            if (ShapeRasterizer.layout(shape).shell().contains(new ShapeRasterizer.Cell(0, 0, 0)))
                failure[0] = "the 1400 kW motor facing south has a shell cell at its origin: this test no longer covers a cornerless motor";
            else motor[0] = plant.place(shape, 0, 0, 0);
        } catch (RuntimeException e) {
            failure[0] = "build: " + e;
        }
        if (failure[0] == null)
            sequence = sequence.thenWaitUntil(() -> {
                var u = world.shafts().unitAt(plant.position(motor[0].origin()));
                helper.assertTrue(u != null && u.kind() == com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, "Waiting for the motor's unit");
                helper.assertTrue(PlantBuilder.port(plant, motor[0].origin(), CableMedium.DATA) != null, "Waiting for the motor's data socket (bound every 100 ticks)");
            });
        finish(helper, plant, sequence, failure);
    }

    /**
     * Brief 23's review: a port's copy follows the port. A motor whose origin is a shell cell bound its data socket there before
     * {@code ShaftParts.shell}; bound again through its first shaft end, the origin's copy goes and one cell holds the port.
     */
    @GameTest(template = "empty", timeoutTicks = 2000, batch = "drive-control-bind")
    public static void aMotorBoundAtItsOriginAndThenAtItsFirstShaftEndLeavesOneCopyOfItsPort(GameTestHelper helper) {
        var base = helper.absolutePos(BASE);
        var plant = AssemblyGameTests.plant(helper, base, new BlockPos(-8, -3, -8), new BlockPos(16, 12, 16));
        var world = plant.world;
        String[] failure = {null};
        Vessel[] motor = {null};
        var sequence = helper.startSequence();
        try {
            plant.hold();
            var design = UnitDesign.of(EquipmentShape.Kind.MOTOR);
            EquipmentShape found = null;
            for (double size : design.sizes()) {
                for (var heading : EquipmentShape.Heading.values()) {
                    var shape = EquipmentShape.designed(EquipmentShape.Kind.MOTOR, size, design.defaultLength(size), heading, 0, ProcessUnit.Bank.ONE);
                    var origin = new ShapeRasterizer.Cell(0, 0, 0);
                    if (ShapeRasterizer.layout(shape).shell().contains(origin) && !ShapeRasterizer.shafts(shape).getFirst().cell().equals(origin)) {
                        found = shape;
                        break;
                    }
                }
                if (found != null) break;
            }
            if (found == null) failure[0] = "no motor with a shell cell at its origin and its first shaft end elsewhere: the test covers nothing";
            else motor[0] = plant.place(found, 0, 0, 0);
        } catch (RuntimeException e) {
            failure[0] = "build: " + e;
        }
        if (failure[0] == null)
            sequence = sequence.thenWaitUntil(() -> {
                var u = world.shafts().unitAt(plant.position(motor[0].origin()));
                helper.assertTrue(u != null && u.kind() == com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, "Waiting for the motor's unit");
                helper.assertTrue(helper.getLevel().getBlockEntity(motor[0].origin()) instanceof com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity, "Waiting for the origin's shell");
            }).thenExecute(() -> {
                var level = helper.getLevel();
                var unit = world.shafts().unitAt(plant.position(motor[0].origin()));
                var atOrigin = (com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity) level.getBlockEntity(motor[0].origin());
                // The bind before ShaftParts.shell: at the origin's shell.
                world.controls().bindMotor(atOrigin, unit);
                var port = atOrigin.instruments().dataPort();
                if (port == null) {
                    failure[0] = "the bind at the origin wrote no port";
                    return;
                }
                var atEnd = com.wormzjl.icheme.world.level.block.ShaftParts.shell(level, unit);
                if (atEnd == null || atEnd == atOrigin) {
                    failure[0] = "ShaftParts.shell found no first shaft end cell apart from the origin";
                    return;
                }
                world.controls().bindMotor(atEnd, unit);
                var holders = new java.util.ArrayList<BlockPos>();
                for (var cell : ShapeRasterizer.layout(motor[0].shape()).shell()) {
                    var at = motor[0].origin().offset(cell.x(), cell.y(), cell.z());
                    if (level.getBlockEntity(at) instanceof com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity shell
                            && shell.instruments().dataPort() != null && shell.instruments().dataPort().id().equals(port.id()))
                        holders.add(at);
                }
                if (!holders.equals(List.of(atEnd.getBlockPos())))
                    failure[0] = "port " + port.id() + " held at " + holders + ", expected only the first shaft end " + atEnd.getBlockPos();
            });
        finish(helper, plant, sequence, failure);
    }

    static UUID ownPower(long unit) {
        return UUID.nameUUIDFromBytes(("icheme:equipment-input:" + unit + ":electric_power").getBytes(StandardCharsets.UTF_8));
    }

    /**
     * A variable-speed motor on {@code pump}'s driven coupling, twice its design shaft power with the design spare, at its poles
     * and its built speed: as {@link PlantBuilder#motor(Vessel)}, with a variable drive, so an order may change its speed.
     */
    static Vessel variableMotor(PlantBuilder plant, BlockPos base, Vessel pump) {
        var duty = pump.shape().duty();
        double power = Motor.ratingFor(2 * 1000 * 9.81 * duty.flow() / 3600 * duty.head() / .6) / 1000;
        int poles = duty.poles() == 0 ? 2 : duty.poles();
        var design = UnitDesign.of(EquipmentShape.Kind.MOTOR);
        double size = design.snap(power);
        return coupled(plant, base, pump, EquipmentShape.ShaftEnd.Role.DRIVEN_INPUT,
                heading -> EquipmentShape.designed(EquipmentShape.Kind.MOTOR, size, design.defaultLength(size), heading, 0, ProcessUnit.Bank.ONE)
                        .withDuty(MachineDuty.motor(size, poles, MachineDuty.Drive.VARIABLE).withBaseSpeed(duty.baseSpeed())),
                EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT);
    }

    /**
     * A machine of {@code shapes} (by heading) beyond a shaft block on {@code placed}'s {@code end} coupling, its own {@code
     * facing} coupling turned back along the shaft: the plant's, removed with it.
     */
    static Vessel coupled(PlantBuilder plant, BlockPos base, Vessel placed, EquipmentShape.ShaftEnd.Role end,
                          Function<EquipmentShape.Heading, EquipmentShape> shapes, EquipmentShape.ShaftEnd.Role facing) {
        var level = plant.level;
        for (var s : ShapeRasterizer.shafts(placed.shape())) {
            if (s.role() != end) continue;
            var d = Direction.fromDelta(s.dx(), s.dy(), s.dz());
            var shaft = placed.origin().offset(s.block().x(), s.block().y(), s.block().z());
            var beyond = shaft.relative(d);
            for (var heading : EquipmentShape.Heading.values()) {
                var shape = shapes.apply(heading);
                for (var m : ShapeRasterizer.shafts(shape)) {
                    if (m.role() != facing || m.dx() != -s.dx() || m.dy() != -s.dy() || m.dz() != -s.dz()) continue;
                    var origin = beyond.offset(-m.cell().x(), -m.cell().y(), -m.cell().z());
                    boolean clear = level.getBlockState(shaft).canBeReplaced();
                    for (var cell : ShapeRasterizer.layout(shape).shell()) clear &= level.getBlockState(origin.offset(cell.x(), cell.y(), cell.z())).canBeReplaced();
                    if (!clear) continue;
                    level.setBlock(shaft, ModBlocks.SHAFT.get().defaultBlockState().setValue(com.wormzjl.icheme.world.level.block.ShaftBlock.AXIS, d.getAxis()), Block.UPDATE_ALL);
                    plant.devices.add(shaft.immutable());
                    return plant.place(shape, origin.getX() - base.getX(), origin.getY() - base.getY(), origin.getZ() - base.getZ());
                }
            }
            throw new IllegalStateException("No room for a " + shapes.apply(EquipmentShape.Heading.NORTH).kind() + " on the coupling at " + shaft.toShortString());
        }
        throw new IllegalStateException("No " + end + " coupling on the " + placed.shape().kind());
    }

    /** Waits two cadences at a steady state, then reads {@code value} into {@code into} and the unit's speed into {@code speed}. */
    private static GameTestSequence steady(GameTestHelper helper, FluidWorldAuthority world, GameTestSequence sequence, Supplier<Double> value,
                                           Supplier<String> status, double[] into, double[] speed, long[] unit) {
        long[] since = {-1};
        return sequence.thenWaitUntil(() -> {
            helper.assertTrue(status.get().equals("RUNNING") && Double.isFinite(value.get()), "Waiting for the motor to run: " + status.get());
            if (since[0] < 0) since[0] = world.onlineTick();
            helper.assertTrue(world.onlineTick() - since[0] >= 2 * ControlService.CADENCE, "Waiting two cadences at the speed");
        }).thenExecute(() -> {
            into[0] = value.get();
            speed[0] = world.shafts().view(unit[0]).speed();
        });
    }

    /** Sensor {@code sensor}'s reading on the pipe at {@code at}, NaN while none. */
    private static double reading(FluidWorldAuthority world, PlantBuilder plant, BlockPos at, UUID sensor) {
        long id = LevelLoopGameTests.id(plant, at);
        return world.instruments().sensorReadings(id, world.view(id)).stream().filter(r -> r.instance().equals(sensor))
                .mapToDouble(Sensor.Reading::value).findFirst().orElse(Double.NaN);
    }

    /** Fills {@code motor}'s store each tick, so it never stands for power. */
    private static void feed(PlantBuilder plant, Vessel motor, String[] failure) {
        // The creative supply a player wires stops with the plant's removal: its terminal box goes with it.
        if (motor == null || failure[0] != null || plant.removing()) return;
        try {
            port(plant, motor).receiveEnergy(Integer.MAX_VALUE, false);
        } catch (RuntimeException e) {
            failure[0] = "feed: " + e;
        }
    }

    /** The FE port of {@code vessel}'s terminal box, from its top face. */
    private static IEnergyStorage port(PlantBuilder plant, Vessel vessel) {
        var t = ShapeRasterizer.terminal(vessel.shape());
        if (t == null) throw new IllegalStateException("No terminal box on the " + vessel.shape().kind());
        var at = vessel.origin().offset(t.x(), t.y(), t.z());
        var port = plant.level.getCapability(Capabilities.EnergyStorage.BLOCK, at, Direction.UP);
        if (port == null) throw new IllegalStateException("No FE port at " + at.toShortString());
        return port;
    }

    /** Removes the plant and its shaft parts, then passes or fails. */
    private static void finish(GameTestHelper helper, PlantBuilder plant, GameTestSequence sequence, String[] failure) {
        sequence.thenExecute(plant::remove).thenWaitUntil(() -> helper.assertTrue(plant.removed() && plant.world.shafts().units().stream()
                        .noneMatch(u -> plant.inside(new BlockPos(u.position().x(), u.position().y(), u.position().z()))), "Waiting for the plant and its shaft parts to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (failure[0] != null) helper.fail(failure[0]);
                }).thenSucceed();
    }
}
