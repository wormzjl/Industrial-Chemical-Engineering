package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.network.ControlNetwork;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.ConduitGeometry;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A display wall's facts (batch 2026-12-01-control-system, brief 20, step 3): the appended compound {@code wall} of a console's
 * panel saved and loaded, absent on every other panel; the corpus image; the wall edit's refusals and its one revision; the
 * message's codec.
 */
class WallFactsTest {
    private static final String DIM = "minecraft:overworld";
    private static final UUID WALL = new UUID(0, 2), LEVEL = new UUID(0, 3), PRESSURE = new UUID(0, 5);

    private static ControlFacts.Panel wall(WallFacts facts) {
        return ControlFacts.Panel.wall(WALL, DIM, new BlockPos(3, 0, 0), facts);
    }

    @Test
    void aWallsFactsRoundTripAndANewWallTakesTheDefaults() {
        var fresh = WallFacts.of(Direction.SOUTH, 4, 2);
        assertEquals(WallFacts.Layout.SHEET_READINGS, fresh.layout());
        assertEquals("", fresh.title());
        assertEquals(List.of(), fresh.readings());
        assertNull(fresh.view(), "Fit all");
        var panel = wall(fresh);
        assertTrue(panel.dcs());
        assertEquals(panel, ControlFacts.Panel.load(panel.save()));
        var saved = fresh.save();
        assertFalse(saved.contains("readings"), "written only when not empty");
        assertFalse(saved.contains("view"), "absent: Fit all");
        var set = fresh.set(WallFacts.Layout.SHEET_CALLOUTS, "CRUDE UNIT 1", List.of(PRESSURE, LEVEL), new WallFacts.View(-10, 5, 300, 200));
        var loaded = WallFacts.load(set.save());
        assertEquals(set, loaded);
        assertEquals(List.of(PRESSURE, LEVEL), loaded.readings(), "the order chosen");
        assertEquals("SHEET_CALLOUTS", set.save().getString("layout"), "by name");
        assertEquals("SOUTH", set.save().getString("facing"), "by name");
    }

    @Test
    void olderWallsHaveNoSourceAndAnExplicitBindingSurvivesSaveAndReshape() throws Exception {
        UUID console = new UUID(9, 1);
        var original = wall(WallFacts.of(Direction.SOUTH, 2, 1));
        assertNull(ControlFacts.Panel.load(original.save()).wall().source());
        var linked = original.linkWall(console);
        assertEquals(original.revision() + 1, linked.revision());
        assertEquals(linked, ControlFacts.Panel.load(linked.save()));
        var expanded = linked.wall().shaped(16, 10);
        assertEquals(console, expanded.source());
        assertEquals(expanded, WallFacts.load(expanded.save()));
        assertFalse(linked.linkWall(null).wall().save().contains("source"));
        var image = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-wall-source.snbt"))));
        assertEquals(new UUID(0, 9), image.panel(WALL).wall().source(), "the corpus image of a paired wall");

        var damaged = linked.wall().save();
        damaged.putString("source", console.toString());
        assertThrows(IllegalArgumentException.class, () -> WallFacts.load(damaged));
    }

    @Test
    void noTerminalIsImplicitAndOnlyTheSavedTerminalIsReturnedWhileOnTheBus() {
        UUID first = new UUID(9, 1), second = new UUID(9, 2);
        var facts = new ControlFacts();
        var firstTerminal = new ControlFacts.Panel(first, DIM, new BlockPos(1, 0, 0), true, 0, ControlSettings.EMPTY, null);
        var secondTerminal = new ControlFacts.Panel(second, DIM, new BlockPos(2, 0, -1), true, 0, ControlSettings.EMPTY, null);
        var screen = wall(WallFacts.of(Direction.SOUTH, 2, 1));
        facts.panel(firstTerminal);
        facts.panel(secondTerminal);
        facts.panel(screen);
        var cell = new BlockPos(2, 0, 0);
        var site = new DataBus.Site(DIM, cell, 0);
        var geometry = new ConduitGeometry.Key(0, 0);
        var endpoints = Map.of(Direction.WEST, first, Direction.NORTH, second, Direction.EAST, WALL);
        for (var face : endpoints.keySet()) {
            UUID id = endpoints.get(face);
            var owner = facts.panel(id).position();
            facts.port(new DataPort(id, DataPort.Kind.DCS, 0, DIM, owner, Vec3.atCenterOf(owner), cell, face, 0, 0));
            geometry = geometry.connect(face.ordinal(), 0, 0);
        }
        facts.cable(new DataBus.Cable(site, geometry, 0, endpoints));
        var hosts = new ControlHosts(null, facts);
        assertTrue(hosts.canLinkWall(firstTerminal, screen));
        assertTrue(hosts.canLinkWall(secondTerminal, screen));
        assertNull(hosts.wallSource(screen));
        var options = ControlPublication.wallSettingsView(facts, hosts, WALL, 0);
        var rows = options.getList("wallLinks", 10);
        assertFalse(options.getBoolean("wallLinked"));
        assertEquals(Set.of(first, second), Set.of(rows.getCompound(0).getUUID("id"), rows.getCompound(1).getUUID("id")));
        assertTrue(rows.getCompound(0).getBoolean("reachable"));
        assertTrue(rows.getCompound(1).getBoolean("reachable"));

        var linked = screen.linkWall(second);
        facts.panel(linked);
        assertEquals(secondTerminal, hosts.wallSource(linked));
        facts.holdPanel(second, true);
        assertNull(hosts.wallSource(linked), "A different terminal on the bus does not take over");
        facts.holdPanel(second, false);
        facts.hold(site, true);
        assertNull(hosts.wallSource(linked));
        assertEquals(second, linked.wall().source(), "A split does not erase the player's selection");
        var disconnected = ControlPublication.wallSettingsView(facts, hosts, WALL, 0);
        assertTrue(disconnected.getBoolean("wallLinked"));
        assertEquals(linked.revision(), disconnected.getLong("wallRevision"));
        var disconnectedRows = disconnected.getList("wallLinks", 10);
        assertEquals(1, disconnectedRows.size(), "the saved choice remains available for unlinking");
        var selected = disconnectedRows.getCompound(0);
        assertEquals(second, selected.getUUID("id"));
        assertTrue(selected.getBoolean("linked"));
        assertFalse(selected.getBoolean("reachable"));
        facts.hold(site, false);
        assertEquals(secondTerminal, hosts.wallSource(linked));
    }

    @Test
    void terminalLinkAndViewportMessagesRoundTrip() {
        UUID terminal = new UUID(0, 20);
        var link = new ControlNetwork.WallLink(8, 4, terminal, 11, true);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ControlNetwork.WallLink.CODEC.encode(buf, link);
        assertEquals(link, ControlNetwork.WallLink.CODEC.decode(buf));
        var unlink = new ControlNetwork.WallLink(8, 5, WALL, 12, false);
        ControlNetwork.WallLink.CODEC.encode(buf, unlink);
        assertEquals(unlink, ControlNetwork.WallLink.CODEC.decode(buf));
        DcsDisplay.WALL_SETTINGS.write(buf);
        assertEquals(DcsView.Tab.WALL, DcsDisplay.read(buf).tab());
        var display = new DcsDisplay(DcsView.Tab.TRENDS, DcsView.TagKind.LEVEL, "drum", 2, DcsView.Span.TWO_HOURS,
                true, LEVEL, new WallFacts.View(-50, 80, 500, 700), "instrument", LEVEL.toString(), "", 15,
                TemperatureUnit.CELSIUS, PressureUnit.PASCAL, FlowRateUnit.PER_SECOND);
        var change = new ControlNetwork.DcsViewport(8, display);
        ControlNetwork.DcsViewport.CODEC.encode(buf, change);
        assertEquals(change, ControlNetwork.DcsViewport.CODEC.decode(buf));
        assertThrows(IllegalArgumentException.class, () -> new WallFacts.View(Integer.MIN_VALUE, 0, 100, 100));
        buf.release();
    }

    @Test
    void aRecordWithoutAWallLoadsAsBeforeAndTheCorpusImageLoads() throws Exception {
        var trends = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-trends.snbt"))));
        for (var p : trends.panels()) {
            assertNull(p.wall());
            assertFalse(p.save().contains("wall"), "absent on every other panel");
        }
        var image = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-wall.snbt"))));
        var wall = image.panel(WALL);
        assertTrue(wall.isWall());
        assertEquals(new WallFacts(Direction.SOUTH, 2, 1, WallFacts.Layout.PANES, "CRUDE UNIT 1", List.of(PRESSURE, LEVEL),
                new WallFacts.View(-40, -20, 400, 240)), wall.wall());
        assertEquals(List.of(LEVEL, PRESSURE), wall.trends(), "its plotted readings, a console's");
        assertEquals(wall, ControlFacts.Panel.load(wall.save()));
        // Its chunk list holds its rectangle's chunks, so a chunk load queues it.
        assertEquals(List.of(WALL), image.panelsIn(DIM, 0L));
    }

    @Test
    void aBoxOrABuiltInControllerWithAWallAndDamagedFactsAreRefused() {
        var facts = WallFacts.of(Direction.SOUTH, 2, 1);
        assertThrows(IllegalArgumentException.class, () -> new ControlFacts.Panel(WALL, DIM, BlockPos.ZERO, false, 0, ControlSettings.EMPTY, null, 0,
                List.of(), Map.of(), facts), "a box is no wall");
        assertThrows(IllegalArgumentException.class, () -> WallFacts.of(Direction.UP, 2, 1), "a wall stands upright");
        assertThrows(IllegalArgumentException.class, () -> WallFacts.of(Direction.SOUTH, 1, 1), "too small");
        assertThrows(IllegalArgumentException.class, () -> WallFacts.of(Direction.SOUTH, 17, 1), "too wide");
        assertThrows(IllegalArgumentException.class, () -> WallFacts.of(Direction.SOUTH, 16, 11), "too high");
        assertThrows(IllegalArgumentException.class, () -> facts.set(WallFacts.Layout.PANES, "x".repeat(33), List.of(), null), "a long title");
        assertThrows(IllegalArgumentException.class, () -> facts.set(WallFacts.Layout.PANES, "", List.of(LEVEL, LEVEL), null), "a reading twice");
        var nine = new ArrayList<UUID>();
        for (int i = 0; i < 9; i++) nine.add(new UUID(1, i));
        assertThrows(IllegalArgumentException.class, () -> facts.set(WallFacts.Layout.PANES, "", nine, null), "a ninth");
        assertThrows(IllegalArgumentException.class, () -> new WallFacts.View(0, 0, 0, 10), "an empty frame");
        var extra = facts.save();
        extra.putInt("depth", 4);
        assertThrows(IllegalArgumentException.class, () -> WallFacts.load(extra), "an unknown key");
        var layout = facts.save();
        layout.putString("layout", "MOSAIC");
        assertThrows(IllegalArgumentException.class, () -> WallFacts.load(layout), "an unknown layout");
        var empty = facts.save();
        empty.put("readings", new ListTag());
        assertThrows(IllegalArgumentException.class, () -> WallFacts.load(empty), "an empty list is never saved");
        var panel = wall(facts).save();
        panel.put("wall", new ListTag());
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.Panel.load(panel), "a wall that is no compound");
    }

    @Test
    void aWallsSocketMayStandOnAnyOfItsPanelsButNotOffIt() throws Exception {
        var tag = TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-wall.snbt")));
        // The socket on the second panel, (4, 0, 0): inside the 2 by 1 rectangle facing south.
        var ports = tag.getList("ports", 10);
        ((CompoundTag) ports.get(1)).putLong("owner", new BlockPos(4, 0, 0).asLong());
        assertNotNull(ControlFacts.load(tag).panel(WALL));
        ((CompoundTag) ports.get(1)).putLong("owner", new BlockPos(5, 0, 0).asLong());
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(tag), "off the wall");
    }

    @Test
    void theEditRefusesWhatTheFactsCannotHoldAndAnUnreachedReading() {
        var level = ControlInput.builtIn(10, 10, "level", Sensor.Kind.LEVEL, "");
        var pressure = ControlInput.builtIn(11, 11, "pressure", Sensor.Kind.PRESSURE, "");
        Map<UUID, ControlInput> sensors = Map.of(LEVEL, level, PRESSURE, pressure);
        var showing = wall(WallFacts.of(Direction.SOUTH, 2, 1).set(WallFacts.Layout.SHEET_READINGS, "", List.of(LEVEL), null));
        Set<Long> visible = Set.of(10L);
        var ok = new ControlService.WallSet(WallFacts.Layout.PANES, "CRUDE UNIT 1", List.of(LEVEL), null);
        assertNull(ControlService.wallRefusal(showing, ok, sensors, visible));
        assertEquals(ColumnCommands.NO_DATA_LINK, ControlService.wallRefusal(showing,
                new ControlService.WallSet(WallFacts.Layout.PANES, "", List.of(LEVEL, PRESSURE), null), sensors, visible), "host 11 not reached");
        assertNull(ControlService.wallRefusal(wall(WallFacts.of(Direction.SOUTH, 2, 1).set(WallFacts.Layout.PANES, "", List.of(PRESSURE), null)),
                new ControlService.WallSet(WallFacts.Layout.PANES, "", List.of(PRESSURE), null), sensors, Set.of()), "a reading shown stays");
        assertEquals(ProgramRun.INVALID_SETTINGS, ControlService.wallRefusal(showing,
                new ControlService.WallSet(WallFacts.Layout.PANES, "", List.of(LEVEL, LEVEL), null), sensors, visible), "a reading twice");
        assertEquals(ProgramRun.INVALID_SETTINGS, ControlService.wallRefusal(showing,
                new ControlService.WallSet(WallFacts.Layout.PANES, "x".repeat(33), List.of(), null), sensors, visible), "a long title");
        var nine = new ArrayList<UUID>(List.of(LEVEL));
        for (int i = 0; i < 8; i++) nine.add(new UUID(1, i));
        assertEquals(ControlService.TOO_MANY_READINGS, ControlService.wallRefusal(showing,
                new ControlService.WallSet(WallFacts.Layout.PANES, "", nine, null), sensors, visible), "a ninth");
        var console = new ControlFacts.Panel(new UUID(0, 9), DIM, BlockPos.ZERO, true, 0, ControlSettings.EMPTY);
        assertEquals(ColumnCommands.CHANGED, ControlService.wallRefusal(console, ok, sensors, visible), "a console is no wall");
    }

    @Test
    void theIntentSetsTheWallInOneRevisionAndKeepsItsShape() {
        var before = wall(WallFacts.of(Direction.SOUTH, 3, 2));
        var view = new WallFacts.View(0, 0, 200, 100);
        var after = ControlService.Intent.NONE.wall(new ControlService.WallSet(WallFacts.Layout.PANES, "T", List.of(LEVEL), view))
                .trends(List.of(PRESSURE)).apply(before);
        assertEquals(before.revision() + 1, after.revision());
        assertEquals(new WallFacts(Direction.SOUTH, 3, 2, WallFacts.Layout.PANES, "T", List.of(LEVEL), view), after.wall());
        assertEquals(List.of(PRESSURE), after.trends());
        assertEquals(before.wall(), ControlService.Intent.NONE.trends(List.of(LEVEL)).apply(before).wall(), "a trend edit keeps the wall");
        // A move keeps the operator's facts and counts one revision.
        var moved = before.moved(new BlockPos(2, 0, 0), before.wall().shaped(4, 2));
        assertEquals(before.revision() + 1, moved.revision());
        assertEquals(new BlockPos(2, 0, 0), moved.position());
        assertEquals(4, moved.wall().cols());
    }

    @Test
    void theMessageRoundTripsAndRefusesALongList() {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        var sent = new ControlNetwork.WallEdit(7, 42, 5, WallFacts.Layout.SHEET_CALLOUTS, "CRUDE UNIT 1", List.of(PRESSURE, LEVEL),
                new WallFacts.View(-3, 4, 50, 60));
        ControlNetwork.WallEdit.CODEC.encode(buf, sent);
        assertEquals(sent, ControlNetwork.WallEdit.CODEC.decode(buf));
        var fit = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        var all = new ControlNetwork.WallEdit(7, 43, 5, WallFacts.Layout.PANES, "", List.of(), null);
        ControlNetwork.WallEdit.CODEC.encode(fit, all);
        assertEquals(all, ControlNetwork.WallEdit.CODEC.decode(fit));
        var many = new ArrayList<UUID>();
        for (int i = 0; i <= ControlNetwork.WallEdit.MAX_READINGS; i++) many.add(new UUID(2, i));
        var big = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ControlNetwork.WallEdit.CODEC.encode(big, new ControlNetwork.WallEdit(7, 44, 5, WallFacts.Layout.PANES, "", many, null));
        assertThrows(RuntimeException.class, () -> ControlNetwork.WallEdit.CODEC.decode(big));
    }
}
