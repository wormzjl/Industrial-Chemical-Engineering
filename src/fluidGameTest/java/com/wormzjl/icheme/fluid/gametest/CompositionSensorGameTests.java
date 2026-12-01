package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.instrument.CompositionReading;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.PartialVolumes;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * The composition sensor in a world (batch 2026-12-01-control-system, brief 6, step 7): a lying drum charged from a generator
 * with methane, n-hexane, toluene and water at 320 K and 5 bar holds an oil, an aqueous liquid and a gas; a player fits the
 * sensor on its sample tap and chooses three channels; each channel's reading is the share the drum's committed state gives
 * (section 6.3, rule B for the volume share). Everything placed is removed at the end (the GameTest world is reused).
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class CompositionSensorGameTests {
    private CompositionSensorGameTests() {}

    private static final List<Sensor.Channel> CHANNELS = List.of(
            new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OIL, Sensor.Basis.VOLUME, "Toluene"),
            new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, Sensor.Basis.MASS, ""),
            new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, Sensor.Basis.MOLE, ""));

    @GameTest(template = "empty", timeoutTicks = 12000, batch = "composition-sensor")
    public static void aDrumsSampleTapReadsItsLiquidsAndItsGas(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper, helper.absolutePos(new BlockPos(8, 4, 8)), new BlockPos(-8, -3, -8), new BlockPos(16, 16, 16));
        var level = plant.level;
        var world = plant.world;
        plant.hold();
        var shape = EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 2);
        var drum = plant.place(shape, 0, 6, 0);
        var cell = ShapeRasterizer.fluidCell(shape);
        var node = drum.origin().offset(cell.x(), cell.y(), cell.z());
        // The charge: a generator out along the drum's side inlet, its pipes placed from it toward the drum.
        var feed = LevelLoopGameTests.line(plant, drum, Role.SIDE, 3, 0);
        var generator = feed.getLast();
        level.setBlock(generator, ModBlocks.FLUID_GENERATOR.get().defaultBlockState(), Block.UPDATE_ALL);
        plant.devices.add(generator);
        for (int k = feed.size() - 2; k >= 0; k--) plant.pipe(feed.get(k));
        var axis = world.components();
        double[] mixture = new double[axis.size()];
        String[] ids = {"Methane", "N-hexane", "Toluene", "Water"};
        double[] moles = {2, 3, 1, 4};
        for (int k = 0; k < ids.length; k++) mixture[axis.indexOf(ids[k])] = moles[k] / 10;
        String[] failure = {null};
        long[] host = {0};
        UUID[] sensor = {null};
        helper.startSequence()
                .thenExecute(() -> PlantBuilder.charge(world, ((FluidDeviceBlockEntity) level.getBlockEntity(generator)).fluidIdentity(), new FluidDeviceSpec(1, 320, 5e5, mixture)))
                .thenWaitUntil(() -> {
                    host[0] = ((EquipmentShellBlockEntity) level.getBlockEntity(node)).fluidIdentity();
                    var state = world.view(host[0]).state();
                    helper.assertTrue(state != null && state.pressure() > 5e5 * .99, "Waiting for the drum's charge");
                })
                // The charge stops: the generator and its line go, and the drum keeps its contents.
                .thenExecute(() -> {
                    for (var at : feed) level.removeBlock(at, false);
                    plant.devices.clear();
                })
                .thenWaitUntil(() -> helper.assertTrue(world.capture().world().events().isEmpty(), "Waiting for the line's removal"))
                .thenExecute(() -> {
                    var h = InstrumentHosts.at(level, node);
                    var fitter = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "CompositionFitter"));
                    fitter.setGameMode(GameType.CREATIVE);
                    fitter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.COMPOSITION_SENSOR.get()));
                    var mount = Sensor.mounts(h, Sensor.Kind.COMPOSITION).stream().filter(m -> m.id().equals(Sensor.SAMPLE_TAP)).findFirst().orElse(null);
                    if (mount == null) {failure[0] = "the drum has no sample tap";return;}
                    var eye = mount.centre().add(mount.normal().scale(1.6));
                    fitter.moveTo(eye.x, eye.y - fitter.getEyeHeight(), eye.z);
                    fitter.lookAt(EntityAnchorArgument.Anchor.EYES, mount.centre());
                    world.instruments().requestSensor(fitter, InteractionHand.MAIN_HAND, Sensor.Kind.COMPOSITION);
                    var fitted = world.instruments().sensors(h.identity()).stream().filter(s -> s.kind() == Sensor.Kind.COMPOSITION).findFirst().orElse(null);
                    if (fitted == null) {failure[0] = "the sensor did not fit on the sample tap";return;}
                    sensor[0] = fitted.instance();
                    var key = new Instrument.Key(h.identity(), Sensor.SAMPLE_TAP);
                    if (!world.instruments().channels(fitter, key, fitted.instance(), h.metadata().revision(), CHANNELS)) failure[0] = "the channels were refused";
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    var view = world.view(host[0]);
                    var readings = world.instruments().sensorReadings(host[0], view);
                    helper.assertTrue(readings.size() == CHANNELS.size() && readings.stream().allMatch(r -> r.availability() == Instrument.Availability.AVAILABLE),
                            "Waiting for the channels' readings");
                    var state = view.state();
                    double[][] n = state.phaseMoles();
                    for (int i = 0; i < CHANNELS.size(); i++) {
                        var channel = CHANNELS.get(i);
                        var r = readings.get(i);
                        double expected = CompositionReading.value(channel, n, state.phaseVolumes(), world.model().molecularWeights(), axis,
                                row -> PartialVolumes.of(world.model(), state.temperature(), state.pressure(), n, row));
                        if (!r.instance().equals(channel.tag(sensor[0])) || Math.abs(r.value() - expected) > 1e-12 || !(r.value() > 0 && r.value() < 1))
                            failure[0] = channel.label() + " reads " + r.value() + ", the state gives " + expected;
                    }
                    // The drum holds three phases.
                    for (int row = 0; row < 3; row++) if (failure[0] == null && !(state.phaseVolumes()[row] > 0)) failure[0] = "row " + row + " is empty";
                })
                .thenExecute(() -> {
                    plant.remove();
                    plant.release();
                })
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the plant's removal"))
                .thenExecute(() -> {if (failure[0] != null) helper.fail(failure[0]);})
                .thenSucceed();
    }
}
