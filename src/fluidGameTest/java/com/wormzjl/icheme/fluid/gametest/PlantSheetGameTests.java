package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

/**
 * The DCS Flowsheet page's plant sheet in a world (batch 2026-12-01-control-system, brief 13 step 8): a console wired to a
 * lying drum, a centrifugal pump and a control valve, with a level sensor on the drum, publishes the drum, the pump and the
 * valve as tiles, the product void as an open end with no name (its cable does not reach it), three streams (drum to pump,
 * pump to valve, valve to the open end) and one
 * bubble, the level sensor's.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class PlantSheetGameTests {
    private PlantSheetGameTests() {}

    /** What the build leaves for the waits: the plant's parts, the console and its operator. */
    private static final class Built {
        PlantBuilder plant;
        Vessel drum, pump;
        BlockPos valve, console;
        @Nullable ControlPanelBlockEntity box;
        @Nullable UUID level;
        ControlLoopGameTests.@Nullable ViewCapture operator;
    }

    @GameTest(template = "empty", timeoutTicks = 3000, batch = "plant-sheet")
    public static void aConsoleWiredToADrumAPumpAValveAndALevelSensorPublishesItsPlant(GameTestHelper helper) {
        var b = new Built();
        b.plant = AssemblyGameTests.plant(helper, helper.absolutePos(new BlockPos(8, 4, 8)), new BlockPos(-8, -3, -8), new BlockPos(16, 24, 16));
        var plant = b.plant;
        var level = plant.level;
        var world = plant.world;
        plant.hold();
        try {
            // The drum 6 m up, the pump on the ground beside it.
            b.drum = plant.place(EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 2), 0, 6, 0);
            b.pump = plant.place(PlantBuilder.unit(EquipmentShape.Kind.PUMP), 8, 0, 0);
            // The discharge: four pipes straight out of the pump, the control valve on the third, a void (the product pill) after.
            var d = PlantBuilder.out(b.pump, Role.DISCHARGE);
            var from = PlantBuilder.front(b.pump, Role.DISCHARGE);
            var discharge = new ArrayList<BlockPos>();
            for (int k = 0; k <= 4; k++) discharge.add(from.relative(d, k));
            for (var at : discharge) if (!plant.free(at, new HashSet<>(discharge))) throw new IllegalStateException("discharge blocked at " + at.toShortString());
            for (int k = 0; k < 4; k++) plant.pipe(discharge.get(k));
            level.setBlock(discharge.getLast(), ModBlocks.FLUID_VOID.get().defaultBlockState(), Block.UPDATE_ALL);
            plant.devices.add(discharge.getLast());
            b.valve = discharge.get(2);
            plant.valves.put(b.valve, d);
            // The suction: the drum's liquid outlet to the pump's suction, the shortest free line.
            plant.route(PlantBuilder.front(b.drum, Role.LIQUID_OUTLET), PlantBuilder.front(b.pump, Role.SUCTION));
            plant.install(b.valve, d);
            b.console = b.drum.origin().offset(-6, -6, 0);
        } catch (RuntimeException e) {
            plant.remove();
            plant.release();
            throw new net.minecraft.gametest.framework.GameTestAssertException("plant sheet setup: " + e.getMessage());
        }
        long valveId = LevelLoopGameTests.id(plant, b.valve);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(plant.valvesInstalled() && InstrumentHosts.at(level, b.drum.controller()) != null
                        && world.view(InstrumentHosts.at(level, b.drum.controller()).identity()).tank() != null, "waiting for the valve and the drum"))
                .thenExecute(() -> {
                    // The valve's data socket, as the fitting item gives it; the level sensor on the drum; the console.
                    world.instruments().legacyInstalled(valveId, Instrument.Type.PRESSURE_VALVE);
                    var e = (FluidDeviceBlockEntity) level.getBlockEntity(b.valve);
                    e.refreshGeometry(e.bore(), true);
                    b.level = LevelLoopGameTests.fit(plant, b.drum.controller(), Sensor.Kind.LEVEL, ModItems.DIGITAL_LEVEL_METER.get());
                    b.box = ColumnFailureModesReviewWorld.panel(plant, b.console, Direction.EAST, true);
                })
                .thenWaitUntil(() -> helper.assertTrue(ports(b) != null, "waiting for the data sockets"))
                .thenExecute(() -> {
                    PlantBuilder.lay(plant, ports(b), CableMedium.DATA);
                    b.operator = ControlLoopGameTests.operator(level, b.console);
                    ControlPanelMenu.open(b.operator.player, b.console);
                })
                // The Flowsheet page is the console's first: its views carry the plant once the islands are presented.
                .thenWaitUntil(() -> {
                    var sheet = latest(b);
                    helper.assertTrue(sheet != null, "waiting for the console's plant");
                    helper.assertTrue(sheet.tiles().size() == 3, "tiles: " + sheet.tiles().stream().map(t -> t.id() + "=" + t.type()).toList());
                    var types = sheet.tiles().stream().map(PlantSheet.Tile::type).toList();
                    helper.assertTrue(types.contains("pump") && types.contains("valve"), "the pump and the valve are tiles: " + types);
                    helper.assertTrue(sheet.streams().size() == 3, "streams: " + sheet.streams().stream().map(s -> s.from().tile() + ">" + s.to().tile()).toList());
                    // The product void has no data socket, so the console's cable does not reach it: an open end with no name (the
                    // owner's rule of 2026-12-02, a console sees only what its cable reaches, e111850d6).
                    long open = sheet.streams().stream().filter(s -> s.to().tile().isEmpty() && s.to().name().isEmpty()).count();
                    helper.assertTrue(open == 1, "one stream ends open with no name: " + open);
                    helper.assertTrue(sheet.streams().stream().noneMatch(s -> s.from().tile().isEmpty()), "no stream starts open");
                    helper.assertTrue(sheet.bubbles().size() == 1, "bubbles: " + sheet.bubbles().stream().map(x -> x.id()).toList());
                    var bubble = sheet.bubbles().getFirst();
                    helper.assertTrue(!bubble.controller() && bubble.key().equals(b.level.toString()), "the bubble is the level sensor's: " + bubble.key());
                    helper.assertTrue(sheet.hidden() == 0, "nothing hidden: " + sheet.hidden());
                })
                .thenExecute(() -> {
                    b.operator.player.closeContainer();
                    plant.remove();
                    plant.release();
                })
                .thenSucceed();
    }

    /** The console's, the drum's, the pump's and the valve's data sockets, or null while one is not yet there. */
    private static @Nullable List<DataPort> ports(Built b) {
        var console = b.box == null ? null : b.box.dataPort();
        var drum = PlantBuilder.port(b.plant, b.drum.origin(), CableMedium.DATA);
        var pump = PlantBuilder.port(b.plant, b.pump.origin(), CableMedium.DATA);
        var valve = ColumnFailureModesReviewWorld.pipePort(b.plant, b.valve);
        if (console == null || drum == null || pump == null || valve == null) return null;
        return List.of(console, drum, pump, valve);
    }

    /** The plant of the latest view of the console that carried one, else null. */
    private static @Nullable PlantSheet latest(Built b) {
        if (b.operator == null || b.box == null) return null;
        var id = b.box.identity();
        for (int i = b.operator.views.size() - 1; i >= 0; i--) {
            var view = b.operator.views.get(i);
            if (!view.panel().equals(id)) continue;
            CompoundTag data = view.data();
            if (data.contains("plant", Tag.TAG_COMPOUND)) return PlantSheet.load(data.getCompound("plant"));
        }
        return null;
    }
}
