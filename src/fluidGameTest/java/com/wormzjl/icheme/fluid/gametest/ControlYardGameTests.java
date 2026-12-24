package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.runtime.control.DataBus;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.testworld.ColumnTestWorld;
import com.wormzjl.icheme.testworld.ControlYard;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.YardKit;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.UUID;

/**
 * The control yard's monitoring station on the column test world's plant (batch 2026-12-01-control-system, brief 21, step 2):
 * the plant built and started as the world starts it, the yard built after it; once the start and the yard's jobs have ended,
 * the Control station plots three readings of the plant and holds the sheet's arrangement. Each display wall is paired
 * with its own station, and the monitoring station's cable reaches the hosts of its readings.
 *
 * <p>Runs only when named: {@code ./gradlew runReviewWorldServer -PreviewBatch=review-control-yard}.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class ControlYardGameTests {
    private ControlYardGameTests() {}

    static final String BATCH = "review-control-yard";

    static final int TIMEOUT = 24000;

    /** How far a boiler's, and the tower's and its pump's, places on the station's sheet may stand from the column's, design px. */
    static final int NEAR_BOILER = 850, NEAR_TOWER = 250;

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void theStationsReadThePlant(GameTestHelper helper) {
        AssemblyGameTests.clearStartControls(helper);
        if (!ReviewBatch.named(BATCH)) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var options = CrudeUnitPlant.review(MaterialRuntime.active());
        var base = ColumnOperationReviewWorld.rig(helper, options).plant.base;
        var rig = ColumnTestWorld.build(level, base);
        boolean[] ended = {false, false};
        ControlLoopGameTests.ViewCapture[] operator = {null};
        long[] opened = {-1};
        var start = new ColumnTestWorld.Start(rig, ok -> {
            ended[0] = true;
            ended[1] = ok;
        }, true);
        ColumnTestWorld.begin(start);
        var spawn = ColumnTestWorld.spawnPosition(rig.plant);
        // As the preset builds it: the station cables as soon as its sockets bind, beside the running start.
        var layout = ControlYard.build(level, rig, spawn, spawn.offset(2, 0, 2));
        helper.assertTrue(layout != null, "The yard was not built (see the log)");
        // A test still running near its timeout stops the yard's jobs and lets the plant's and the yard's chunks go.
        helper.onEachTick(() -> {
            if (helper.getTick() < TIMEOUT - ControlExamplesGameTests.TEARDOWN) return;
            ControlYard.stop();
            rig.plant.release();
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ended[0], "Waiting for the column test world's start: " + start.state()))
                // The station cabled beside the start: every plant socket it lists bound (named where not), and the start still ended done.
                .thenWaitUntil(() -> helper.assertFalse(ControlYard.busy(), "Waiting for the yard's jobs"))
                .thenExecute(() -> {
                    var unbound = ControlYard.stationUnbound();
                    if (unbound == null || !unbound.isEmpty() || !ended[1]) rig.plant.release();
                    helper.assertTrue(unbound != null, "The station never cabled");
                    helper.assertTrue(unbound.isEmpty(), "The station left " + unbound.size() + " sockets unbound: " + String.join(", ", unbound)
                            + (ended[1] ? "" : "; the start stopped at " + start.state()));
                    if (!ended[1]) helper.fail("The column test world's start stopped at " + start.state());
                    // In the same step, so a failure above ends the test before the stations are read.
                    try {
                        assertStations(helper, rig, layout);
                    } catch (RuntimeException e) {
                        rig.plant.release();
                        throw e;
                    }
                    // The station's Flowsheet page, as a player opens it (batch 2026-12-12-dcs-boiler-lines).
                    operator[0] = ControlLoopGameTests.operator(level, layout.station());
                    ControlPanelMenu.open(operator[0].player, layout.station());
                    opened[0] = helper.getTick();
                })
                // The sheet is the plant's as the engine last published it: the column's lines join it some ticks after the settings, before or after the station is cabled.
                .thenWaitUntil(() -> {
                    var sheet = stationSheet(helper, operator[0], layout);
                    helper.assertTrue(sheet != null, "Waiting for the station's plant sheet");
                    assertUtilities(helper, rig, sheet);
                })
                .thenExecute(() -> {
                    IChemE.LOGGER.info("control_yard station_sheet t={} opened={} {}", helper.getTick(), opened[0], stationSheet(helper, operator[0], layout).save());
                    operator[0].player.closeContainer();
                    rig.plant.release();
                })
                .thenSucceed();
    }

    /** The plant of {@code operator}'s latest view of the station at {@code layout}, else null. */
    private static @Nullable PlantSheet stationSheet(GameTestHelper helper, ControlLoopGameTests.@Nullable ViewCapture operator, ControlYard.Layout layout) {
        if (operator == null || !(helper.getLevel().getBlockEntity(layout.station()) instanceof ControlPanelBlockEntity box)) return null;
        for (int i = operator.views.size() - 1; i >= 0; i--) {
            var view = operator.views.get(i);
            if (view.panel().equals(box.identity()) && view.data().contains("plant", Tag.TAG_COMPOUND)) return PlantSheet.load(view.data().getCompound("plant"));
        }
        return null;
    }

    /**
     * The plant's utilities on the station's sheet (batch 2026-12-12-dcs-boiler-lines; the owner, 2026-12-12: "steam generator
     * not showing on dcs correctly ... not connected", and they "need to be placed close to the column"): each boiler a
     * {@code B-} shell boiler tile whose steam port starts a stream; the column's steam inlet takes a stream from a boiler or
     * from the header's mixer; the tower a {@code CT-} tile. Each boiler stands within {@link #NEAR_BOILER} design px of the
     * column's place, the tower and its circulation pump within {@link #NEAR_TOWER} (Manhattan; the auto arrangement left
     * the boilers 1000 px and more away, the tower 350 and its pump 350).
     */
    private static void assertUtilities(GameTestHelper helper, CrudeUnitPlant.Rig rig, PlantSheet sheet) {
        String all = sheet.tiles().stream().map(t -> t.id() + "=" + t.type() + "@" + t.x() + "," + t.y()).toList() + " streams "
                + sheet.streams().stream().map(s -> (s.from().isOpen() ? "()" : s.from().tile() + ":" + s.from().port()) + ">"
                + (s.to().isOpen() ? "()" : s.to().tile() + ":" + s.to().port())).toList();
        var column = sheet.tiles().stream().filter(t -> t.key().equals(YardKit.key(rig.plant.column.origin()))).findFirst().orElse(null);
        helper.assertTrue(column != null && column.type().equals("column"), "No column tile: " + all);
        var boilers = new java.util.HashSet<String>();
        for (var b : rig.boilers) {
            var tile = sheet.tiles().stream().filter(t -> t.key().equals(YardKit.key(b.origin()))).findFirst().orElse(null);
            helper.assertTrue(tile != null && tile.type().equals("shell_boiler") && tile.id().startsWith("B-"), "Boiler " + b.origin().toShortString() + " is no B- shell boiler tile: " + all);
            helper.assertTrue(sheet.streams().stream().anyMatch(s -> s.from().tile().equals(tile.id()) && s.from().port().equals("steam") && !s.to().isOpen()),
                    tile.id() + "'s steam reaches nothing: " + all);
            boilers.add(tile.id());
            helper.assertTrue(Math.abs(tile.x() - column.x()) + Math.abs(tile.y() - column.y()) <= NEAR_BOILER, tile.id() + " stands far from the column: " + all);
        }
        var mixers = sheet.tiles().stream().filter(t -> t.type().equals("mixer")).map(PlantSheet.Tile::id).toList();
        helper.assertTrue(sheet.streams().stream().anyMatch(s -> s.to().tile().equals(column.id()) && s.to().port().startsWith("steam")
                && (boilers.contains(s.from().tile()) || mixers.contains(s.from().tile()))), "The column's steam inlet takes no boiler's steam: " + all);
        if (rig.tower != null) {
            var tower = sheet.tiles().stream().filter(t -> t.key().equals(YardKit.key(rig.tower.origin()))).findFirst().orElse(null);
            helper.assertTrue(tower != null && tower.id().startsWith("CT-"), "The tower is no CT- tile: " + all);
            for (var unit : java.util.Arrays.asList(rig.tower, rig.cwPump)) {
                if (unit == null) continue;
                var tile = sheet.tiles().stream().filter(t -> t.key().equals(YardKit.key(unit.origin()))).findFirst().orElse(null);
                helper.assertTrue(tile != null && Math.abs(tile.x() - column.x()) + Math.abs(tile.y() - column.y()) <= NEAR_TOWER,
                        "The " + unit.shape().kind() + " stands far from the column: " + all);
            }
        }
    }

    private static void assertStations(GameTestHelper helper, CrudeUnitPlant.Rig rig, ControlYard.Layout layout) {
        var level = helper.getLevel();
        var facts = rig.plant.world.controls().facts();
        helper.assertTrue(level.getBlockEntity(layout.station()) instanceof ControlPanelBlockEntity, "No Control station at " + layout.station().toShortString());
        var station = facts.panel(((ControlPanelBlockEntity) level.getBlockEntity(layout.station())).identity());
        helper.assertTrue(station != null && station.dcs(), "The station holds no console record");
        helper.assertTrue(station.trends().size() == 3, "The station plots Crude feed, Heater outlet and Column top: " + station.trends().size() + " readings");
        helper.assertTrue(station.places().size() == rig.plant.structures.size(), "The station's sheet is arranged: " + station.places().size() + " places of "
                + rig.plant.structures.size() + " units");
        helper.assertTrue(level.getBlockEntity(layout.wall()) instanceof DisplayPanelBlockEntity panel && panel.origin(), "No wall origin at " + layout.wall().toShortString());
        var wall = facts.panel(((DisplayPanelBlockEntity) level.getBlockEntity(layout.wall())).wall());
        helper.assertTrue(wall != null && wall.isWall() && wall.wall().cols() == ControlYard.WALL_COLUMNS && wall.wall().rows() == ControlYard.WALL_ROWS,
                "The main wall is 7 by 4");
        // The yard links the wall at build; it shows the station only while its bus reaches it, which wallSource checks.
        var paired = rig.plant.world.controls().wallSource(wall.id());
        helper.assertTrue(paired != null && paired.id().equals(station.id()), "The generated wall is paired with the monitoring station");
        helper.assertTrue(level.getBlockEntity(layout.displayGuide()) instanceof SignBlockEntity, "Missing display-pairing guide beside the DCS");
        for (var pad : layout.pads()) {
            var source = level.getBlockEntity(pad.station());
            var display = level.getBlockEntity(pad.wall());
            helper.assertTrue(source instanceof ControlPanelBlockEntity && display instanceof DisplayPanelBlockEntity,
                    "Missing console or display for " + pad.example());
            var pair = rig.plant.world.controls().wallSource(((DisplayPanelBlockEntity) display).wall());
            helper.assertTrue(pair != null && pair.id().equals(((ControlPanelBlockEntity) source).identity()),
                    "The display is not paired with its own console for " + pad.example());
        }
        // Every reading on a socket the station's cable reaches.
        var ports = new HashMap<UUID, DataPort>();
        for (var e : facts.ports().entrySet()) if (e.getValue().kind().medium() == CableMedium.DATA) ports.put(e.getKey(), e.getValue());
        var bus = new DataBus(facts.cables(), ports, CableMedium.DATA);
        var stationPort = facts.port(station.id());
        var wallPort = facts.port(wall.id());
        helper.assertTrue(stationPort != null && wallPort != null && bus.connected(stationPort.id(), wallPort.id()), "The wall is not on the station's cable");
        var readings = new java.util.LinkedHashSet<UUID>(station.trends());
        for (var reading : readings) {
            var port = portOf(rig, ports, reading);
            helper.assertTrue(port != null, "Reading " + reading + " is on no data socket");
            helper.assertTrue(bus.connected(stationPort.id(), port.id()), "Reading " + reading + " is on the socket at " + port.cell().toShortString() + ", off the station's cable");
        }
        // Every unit's data socket on the station's cable (batch 2026-12-11-minor-tasks, item 3), the boilers and the tower
        // among them; a unit with no socket (a drum the column holds) has none to reach.
        var socketed = new java.util.ArrayList<>(rig.boilers);
        if (rig.tower != null) socketed.add(rig.tower);
        if (rig.cwPump != null) socketed.add(rig.cwPump);
        for (var unit : rig.plant.structures) {
            var port = com.wormzjl.icheme.testworld.PlantBuilder.port(rig.plant, unit.origin(), CableMedium.DATA);
            String name = "The " + unit.shape().kind() + " at " + unit.origin().toShortString();
            if (port == null) {
                helper.assertFalse(socketed.contains(unit), name + " has no data socket bound");
                continue;
            }
            helper.assertTrue(bus.connected(stationPort.id(), port.id()), name + " is off the station's cable");
        }
    }

    /** The data socket of the host that offers {@code reading}: a sensor's pipe or unit, or a unit's built-in channel. */
    private static DataPort portOf(CrudeUnitPlant.Rig rig, java.util.Map<UUID, DataPort> ports, UUID reading) {
        for (var s : rig.plant.world.instruments().allSensors())
            if (s.instance().equals(reading))
                for (var p : ports.values()) if (p.host() == s.key().host()) return p;
        for (var p : ports.values())
            for (var channel : new String[] {"differential_pressure", "interface"})
                if (YardKit.builtIn(p, channel).equals(reading)) return p;
        return null;
    }
}
