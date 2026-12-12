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
import com.wormzjl.icheme.runtime.fluid.BoilerCut;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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

    /**
     * A shell boiler on a console's cable (batch 2026-12-12-dcs-boiler-lines; the owner's report of 2026-12-12, "steam generator
     * not showing on dcs correctly ... not connected"): a fuel-fired boiler whose steam line runs into a lying drum's side nozzle,
     * its feedwater and fuel from generators and its blowdown to a void, with the boiler and the drum cabled to a console. The
     * sheet draws the boiler as a shell boiler tile labelled {@code B-}, its steam line from the tile's {@code steam} port to the
     * drum's {@code side/1}, and its feedwater, fuel and blowdown lines at its {@code feed}, {@code fuel} and {@code blowdown} ports,
     * each ending open where the cable stops (the generators and the void have no socket). Each line ends at a boiler port node
     * ({@code BoilerCut}), not at the boiler's own device.
     */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "plant-sheet-boiler")
    public static void aShellBoilersLinesMeetItsTilesPorts(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper);
        var world = plant.world;
        var design = UnitDesign.of(EquipmentShape.Kind.SHELL_BOILER);
        double size = design.minSize();
        var shape = EquipmentShape.unit(EquipmentShape.Kind.SHELL_BOILER, size, design.defaultLength(size), EquipmentShape.Heading.NORTH, 0)
                .withBoilerHeater(EquipmentShape.BoilerHeater.FUEL);
        var water = FluidDeviceSpec.water(MaterialRuntime.active()).composition();
        var u = new UnitRig();
        var ends = new EnumMap<BoilerCut.Nozzle, BlockPos>(BoilerCut.Nozzle.class);
        Vessel[] drum = {null};
        long[] id = {0};
        plant.hold();
        try {
            u.unit = plant.place(shape, 0, 3, 0);
            drum[0] = plant.place(EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 2), 14, 3, 0);
            ends.put(BoilerCut.Nozzle.FEEDWATER, KettleSteamGameTests.line(plant, u.unit, Role.FEEDWATER, ModBlocks.FLUID_GENERATOR.get().defaultBlockState()));
            ends.put(BoilerCut.Nozzle.BLOWDOWN, KettleSteamGameTests.line(plant, u.unit, Role.DRAIN, ModBlocks.FLUID_VOID.get().defaultBlockState()));
            ends.put(BoilerCut.Nozzle.FUEL, KettleSteamGameTests.line(plant, u.unit, Role.FUEL, ModBlocks.FLUID_GENERATOR.get().defaultBlockState()));
            plant.route(PlantBuilder.front(u.unit, Role.VAPOUR_OUTLET), PlantBuilder.front(drum[0], Role.SIDE));
            KettleSteamGameTests.generator(plant, ends.get(BoilerCut.Nozzle.FEEDWATER), 378.15, 20e5, water);
            KettleSteamGameTests.sink(plant, ends.get(BoilerCut.Nozzle.BLOWDOWN), 101_325, water);
            KettleSteamGameTests.generator(plant, ends.get(BoilerCut.Nozzle.FUEL), 298.15, 3e5, ReliefFlareGameTests.methane());
            u.console = consoleSpot(plant, u.unit.origin());
        } catch (RuntimeException e) {
            u.failure = "build: " + e.getMessage();
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (u.failure != null) return;
                    var cell = ShapeRasterizer.fluidCell(u.unit.shape());
                    var held = world.at(plant.position(u.unit.origin().offset(cell.x(), cell.y(), cell.z()))).orElse(null);
                    helper.assertTrue(held != null && held.spec().boiler() != null, "Waiting for the boiler's registration");
                    id[0] = held.device().id();
                    for (var nozzle : List.of(BoilerCut.Nozzle.FEEDWATER, BoilerCut.Nozzle.STEAM, BoilerCut.Nozzle.BLOWDOWN, BoilerCut.Nozzle.FUEL))
                        helper.assertTrue(world.portIslandOf(BoilerCut.identity(id[0], nozzle, true)) != null, "Waiting for the " + nozzle + " port node's island");
                })
                .thenExecute(() -> {
                    if (u.failure == null) u.box = ColumnFailureModesReviewWorld.panel(plant, u.console, Direction.EAST, true);
                })
                .thenWaitUntil(() -> {
                    if (u.failure != null) return;
                    helper.assertTrue(u.ports(plant, drum[0]) != null, "Waiting for the data sockets");
                })
                .thenExecute(() -> u.open(plant, helper, drum[0]))
                .thenWaitUntil(() -> u.settled(helper, sheet -> boilerLines(sheet, id[0], drum[0] == null ? List.of() : drumHosts(plant, drum[0]))))
                .thenExecute(() -> u.finish(plant))
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the plant to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (u.failure != null) helper.fail(u.failure);
                })
                .thenSucceed();
    }

    /**
     * An induced-draft cooling tower on a console's cable (batch 2026-12-12-dcs-boiler-lines, the owner's report's other cut
     * unit): its makeup from a generator and its blowdown to a void. The sheet draws the tower as its tile labelled {@code CT-},
     * the makeup line at its {@code makeup} port and the blowdown at its {@code blowdown}, each ending open where the cable stops.
     * Those lines end at the tower's hidden makeup void and blowdown generator ({@code TowerUnit}), not at its basin.
     */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "plant-sheet-tower")
    public static void aCoolingTowersMakeupAndBlowdownMeetItsTilesPorts(GameTestHelper helper) {
        var plant = AssemblyGameTests.plant(helper);
        var world = plant.world;
        var water = FluidDeviceSpec.water(MaterialRuntime.active()).composition();
        var shape = EquipmentShape.unit(EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER, 8, 2, EquipmentShape.Heading.NORTH, 0);
        var u = new UnitRig();
        long[] basin = {0};
        plant.hold();
        try {
            u.unit = plant.place(shape, 0, 0, 0);
            var makeup = KettleSteamGameTests.line(plant, u.unit, Role.WATER, ModBlocks.FLUID_GENERATOR.get().defaultBlockState());
            KettleSteamGameTests.line(plant, u.unit, Role.BLOWDOWN, ModBlocks.FLUID_VOID.get().defaultBlockState());
            KettleSteamGameTests.generator(plant, makeup, 298.15, 3e5, water);
            u.console = consoleSpot(plant, u.unit.origin());
        } catch (RuntimeException e) {
            u.failure = "build: " + e.getMessage();
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (u.failure != null) return;
                    var cell = ShapeRasterizer.fluidCell(u.unit.shape());
                    var held = world.at(plant.position(u.unit.origin().offset(cell.x(), cell.y(), cell.z()))).orElse(null);
                    helper.assertTrue(held != null && held.spec().tower() != null, "Waiting for the basin's registration");
                    basin[0] = held.device().id();
                    var unit = world.powerTopology().tower(basin[0]);
                    helper.assertTrue(unit != null && world.islandOf(unit.makeupIn()) != null && world.islandOf(unit.blowdownOut()) != null,
                            "Waiting for the makeup's and the blowdown's islands");
                })
                .thenExecute(() -> {
                    if (u.failure == null) u.box = ColumnFailureModesReviewWorld.panel(plant, u.console, Direction.EAST, true);
                })
                .thenWaitUntil(() -> {
                    if (u.failure != null) return;
                    helper.assertTrue(u.ports(plant, null) != null, "Waiting for the data sockets");
                })
                .thenExecute(() -> u.open(plant, helper, null))
                .thenWaitUntil(() -> u.settled(helper, sheet -> towerLines(sheet, basin[0])))
                .thenExecute(() -> u.finish(plant))
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the plant to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (u.failure != null) helper.fail(u.failure);
                })
                .thenSucceed();
    }

    /** A cut unit's rig on a console's cable: the unit, the console, the operator, the tick the cable was laid and the first failure. */
    private static final class UnitRig {
        Vessel unit;
        BlockPos console;
        @Nullable ControlPanelBlockEntity box;
        ControlLoopGameTests.@Nullable ViewCapture operator;
        long cabled = -1;
        @Nullable String failure;

        /** The console's, the unit's and {@code other}'s (null: none) data sockets, or null while one is not yet there. */
        @Nullable List<DataPort> ports(PlantBuilder plant, @Nullable Vessel other) {
            var console = box == null ? null : box.dataPort();
            var own = PlantBuilder.port(plant, unit.origin(), CableMedium.DATA);
            var second = other == null ? null : PlantBuilder.port(plant, other.origin(), CableMedium.DATA);
            if (console == null || own == null || other != null && second == null) return null;
            return other == null ? List.of(console, own) : List.of(console, own, second);
        }

        void open(PlantBuilder plant, GameTestHelper helper, @Nullable Vessel other) {
            if (failure != null) return;
            PlantBuilder.lay(plant, ports(plant, other), CableMedium.DATA);
            operator = ControlLoopGameTests.operator(plant.level, console);
            ControlPanelMenu.open(operator.player, console);
            cabled = plant.level.getGameTime();
        }

        /**
         * Waits for the console's plant until {@code check} passes on it (null) or 600 ticks (six publications) pass after the
         * cable; then keeps {@code check}'s complaint as the failure, so the plant still leaves on a red run.
         */
        void settled(GameTestHelper helper, java.util.function.Function<PlantSheet, String> check) {
            if (failure != null) return;
            var sheet = latest(operator, box);
            helper.assertTrue(sheet != null, "Waiting for the console's plant");
            String complaint = check.apply(sheet);
            if (complaint == null) return;
            helper.assertTrue(operator.player.serverLevel().getGameTime() - cabled > 600, "Waiting for the unit's lines: " + complaint);
            failure = complaint;
        }

        void finish(PlantBuilder plant) {
            if (operator != null) operator.player.closeContainer();
            plant.remove();
        }
    }

    /** A free cell for a console (two blocks tall) at the base's height, nearest {@code near} first; the box's corner where none is. */
    private static BlockPos consoleSpot(PlantBuilder plant, BlockPos near) {
        BlockPos best = null;
        for (int dx = -8; dx <= 32; dx++)
            for (int dz = -18; dz <= 14; dz++) {
                var at = plant.base.offset(dx, 0, dz);
                if (!plant.free(at, Set.of()) || !plant.free(at.above(), Set.of(at)) || !plant.free(at.east(), Set.of(at))) continue;
                if (best == null || at.distManhattan(near) < best.distManhattan(near)) best = at;
            }
        if (best == null) throw new IllegalStateException("No free cell for the console");
        return best;
    }

    /** The registered devices at {@code drum}'s nodes. */
    private static List<Long> drumHosts(PlantBuilder plant, Vessel drum) {
        var cell = ShapeRasterizer.fluidCell(drum.shape());
        return plant.world.at(plant.position(drum.origin().offset(cell.x(), cell.y(), cell.z()))).map(r -> List.of(r.device().id())).orElse(List.of());
    }

    /** What is wrong with {@code sheet}'s boiler {@code boiler} and its lines, or null. */
    static @Nullable String boilerLines(PlantSheet sheet, long boiler, List<Long> drumHosts) {
        var tile = tileOf(sheet, boiler);
        if (tile == null) return "no tile holds the boiler: " + describe(sheet);
        if (!tile.type().equals("shell_boiler") || !tile.id().startsWith("B-")) return "the boiler's tile is " + tile.id() + "=" + tile.type() + ": " + describe(sheet);
        var drum = drumHosts.isEmpty() ? null : tileOf(sheet, drumHosts.getFirst());
        if (drum == null) return "no tile holds the drum: " + describe(sheet);
        if (!has(sheet, new PlantSheet.End(tile.id(), "steam", ""), new PlantSheet.End(drum.id(), "side/1", ""))) return "no steam line from the boiler to the drum: " + describe(sheet);
        if (!hasOpen(sheet, tile.id(), "feed", true)) return "no feedwater line into the boiler's feed: " + describe(sheet);
        if (!hasOpen(sheet, tile.id(), "fuel", true)) return "no fuel line into the boiler's fuel: " + describe(sheet);
        if (!hasOpen(sheet, tile.id(), "blowdown", false)) return "no blowdown line out of the boiler's blowdown: " + describe(sheet);
        return null;
    }

    /** What is wrong with {@code sheet}'s tower of basin {@code basin} and its makeup and blowdown lines, or null. */
    static @Nullable String towerLines(PlantSheet sheet, long basin) {
        var tile = tileOf(sheet, basin);
        if (tile == null) return "no tile holds the basin: " + describe(sheet);
        if (!tile.type().equals(CoolingTowerUnit.INDUCED) || !tile.id().startsWith("CT-")) return "the tower's tile is " + tile.id() + "=" + tile.type() + ": " + describe(sheet);
        if (!hasOpen(sheet, tile.id(), CoolingTowerUnit.MAKEUP_IN, true)) return "no makeup line into the tower: " + describe(sheet);
        if (!hasOpen(sheet, tile.id(), CoolingTowerUnit.BLOWDOWN_OUT, false)) return "no blowdown line out of the tower: " + describe(sheet);
        return null;
    }

    private static PlantSheet.@Nullable Tile tileOf(PlantSheet sheet, long host) {
        for (var t : sheet.tiles()) if (t.hosts().contains(host)) return t;
        return null;
    }

    private static boolean has(PlantSheet sheet, PlantSheet.End from, PlantSheet.End to) {
        return sheet.streams().stream().anyMatch(s -> s.from().tile().equals(from.tile()) && s.from().port().equals(from.port())
                && s.to().tile().equals(to.tile()) && s.to().port().equals(to.port()));
    }

    /** Whether a stream runs from an open end into ({@code into}) or out of tile {@code tile}'s port {@code port}. */
    private static boolean hasOpen(PlantSheet sheet, String tile, String port, boolean into) {
        return sheet.streams().stream().anyMatch(s -> {
            var at = into ? s.to() : s.from();
            var other = into ? s.from() : s.to();
            return at.tile().equals(tile) && at.port().equals(port) && other.isOpen();
        });
    }

    private static String describe(PlantSheet sheet) {
        return "tiles " + sheet.tiles().stream().map(t -> t.id() + "=" + t.type() + t.hosts()).toList() + ", streams "
                + sheet.streams().stream().map(s -> end(s.from()) + ">" + end(s.to())).toList();
    }

    private static String end(PlantSheet.End e) {
        return e.isOpen() ? "(" + e.name() + ")" : e.tile() + ":" + e.port();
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
        return latest(b.operator, b.box);
    }

    /** The plant of {@code operator}'s latest view of console {@code box} that carried one, else null. */
    private static @Nullable PlantSheet latest(ControlLoopGameTests.@Nullable ViewCapture operator, @Nullable ControlPanelBlockEntity box) {
        if (operator == null || box == null) return null;
        var id = box.identity();
        for (int i = operator.views.size() - 1; i >= 0; i--) {
            var view = operator.views.get(i);
            if (!view.panel().equals(id)) continue;
            CompoundTag data = view.data();
            if (data.contains("plant", Tag.TAG_COMPOUND)) return PlantSheet.load(data.getCompound("plant"));
        }
        return null;
    }
}
