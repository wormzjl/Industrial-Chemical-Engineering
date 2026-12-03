package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.network.ControlNetwork;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A console's chosen readings (batch 2026-12-01-control-system, brief 11 step 1): the appended fact {@code trends} saved
 * and loaded, absent for none, a box holding none; the edit's refusals (a ninth, a reading the bus does not reach, a reading
 * twice) and its one revision; the message's codec.
 */
class TrendFactsTest {
    private static final String DIM = "minecraft:overworld";
    private static final UUID CONSOLE = new UUID(0, 2), LEVEL = new UUID(0, 3), PRESSURE = new UUID(0, 5);

    private static ControlFacts.Panel console(List<UUID> trends) {
        return new ControlFacts.Panel(CONSOLE, DIM, BlockPos.ZERO, true, 4, ControlSettings.EMPTY, null, 0, trends);
    }

    @Test
    void aConsolesReadingsRoundTripInTheirOrder() {
        var panel = console(List.of(PRESSURE, LEVEL));
        var loaded = ControlFacts.Panel.load(panel.save());
        assertEquals(panel, loaded);
        assertEquals(List.of(PRESSURE, LEVEL), loaded.trends(), "the order chosen");
        assertFalse(console(List.of()).save().contains("trends"), "saved only where not empty");
    }

    @Test
    void aRecordWithoutTrendsLoadsEmptyAndTheCorpusImageLoads() throws Exception {
        var hosted = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-hosted.snbt"))));
        for (var p : hosted.panels()) assertEquals(List.of(), p.trends());
        var image = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-trends.snbt"))));
        var console = image.panel(CONSOLE);
        assertTrue(console.dcs());
        assertEquals(List.of(LEVEL, PRESSURE), console.trends());
        // Saved again, it reads the same.
        assertEquals(console, ControlFacts.Panel.load(console.save()));
    }

    @Test
    void aBoxWithTrendsAndADamagedListAreRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> new ControlFacts.Panel(new UUID(0, 9), DIM, BlockPos.ZERO, false, 0, ControlSettings.EMPTY, null, 0, List.of(LEVEL)), "a box plots nothing");
        var box = new ControlFacts.Panel(new UUID(0, 9), DIM, BlockPos.ZERO, false, 0, ControlSettings.EMPTY).save();
        var list = new ListTag();
        list.add(NbtUtils.createUUID(LEVEL));
        box.put("trends", list);
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.Panel.load(box), "a box's saved trends");
        var empty = console(List.of(LEVEL)).save();
        empty.put("trends", new ListTag());
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.Panel.load(empty), "an empty list is never saved");
        var nine = new ArrayList<UUID>();
        for (int i = 0; i < 9; i++) nine.add(new UUID(1, i));
        assertThrows(IllegalArgumentException.class, () -> console(nine), "a ninth");
        assertThrows(IllegalArgumentException.class, () -> console(List.of(LEVEL, LEVEL)), "a reading twice");
    }

    @Test
    void theEditRefusesANinthAnUnreachedAndATwiceReading() {
        var level = ControlInput.builtIn(10, 10, "level", Sensor.Kind.LEVEL, "");
        var pressure = ControlInput.builtIn(11, 11, "pressure", Sensor.Kind.PRESSURE, "");
        Map<UUID, ControlInput> sensors = Map.of(LEVEL, level, PRESSURE, pressure);
        var plotting = console(List.of(LEVEL));
        Set<Long> visible = Set.of(10L);
        assertNull(ControlService.trendRefusal(plotting, List.of(LEVEL), sensors, visible));
        assertEquals(ColumnCommands.NO_DATA_LINK, ControlService.trendRefusal(plotting, List.of(LEVEL, PRESSURE), sensors, visible), "host 11 not reached");
        assertNull(ControlService.trendRefusal(plotting, List.of(LEVEL, PRESSURE), sensors, Set.of(10L, 11L)));
        assertEquals(ColumnCommands.NO_DATA_LINK, ControlService.trendRefusal(plotting, List.of(LEVEL, new UUID(7, 7)), sensors, visible), "no such reading");
        // A reading already plotted stays though its link went: removing another never fails on it.
        assertNull(ControlService.trendRefusal(console(List.of(LEVEL, PRESSURE)), List.of(PRESSURE), sensors, Set.of()));
        assertEquals(ProgramRun.INVALID_SETTINGS, ControlService.trendRefusal(plotting, List.of(LEVEL, LEVEL), sensors, visible));
        var nine = new ArrayList<UUID>(List.of(LEVEL));
        for (int i = 0; i < 8; i++) nine.add(new UUID(1, i));
        assertEquals(ControlService.TOO_MANY_READINGS, ControlService.trendRefusal(plotting, nine, sensors, visible), "a ninth");
    }

    @Test
    void theIntentSetsTheReadingsInOneRevisionAndKeepsTheRest() {
        var before = console(List.of(LEVEL));
        var after = ControlService.Intent.NONE.trends(List.of(PRESSURE, LEVEL)).apply(before);
        assertEquals(before.revision() + 1, after.revision());
        assertEquals(List.of(PRESSURE, LEVEL), after.trends());
        assertEquals(before.settings(), after.settings());
        assertEquals(List.of(LEVEL), ControlService.Intent.NONE.settings(ControlSettings.EMPTY).apply(before).trends(), "a settings edit keeps them");
    }

    @Test
    void theMessageRoundTripsAndRefusesALongList() {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        var sent = new ControlNetwork.TrendEdit(7, 42, 5, List.of(PRESSURE, LEVEL));
        ControlNetwork.TrendEdit.CODEC.encode(buf, sent);
        assertEquals(sent, ControlNetwork.TrendEdit.CODEC.decode(buf));
        var many = new ArrayList<UUID>();
        for (int i = 0; i <= ControlNetwork.TrendEdit.MAX_READINGS; i++) many.add(new UUID(2, i));
        var big = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ControlNetwork.TrendEdit.CODEC.encode(big, new ControlNetwork.TrendEdit(7, 43, 5, many));
        assertThrows(RuntimeException.class, () -> ControlNetwork.TrendEdit.CODEC.decode(big));
    }
}
