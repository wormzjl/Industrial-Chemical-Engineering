package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.flowsheet.Params;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

/**
 * The picked equipment's readings on the Flowsheet page (review of brief 13, item 2): its own channels from the Tags page's
 * rows, a column part's from what its column carries for it, and plainly none where the column carries none.
 */
class PlantReadingsTest {
    static CompoundTag row(String id, long host, String channel, double value) {
        var t = new CompoundTag();
        t.putUUID("instance", UUID.nameUUIDFromBytes((host + ":" + channel).getBytes()));
        t.putString("id", id);
        t.putString("name", "");
        t.putDouble("value", value);
        t.putString("unit", "BAR");
        t.putString("quality", "AVAILABLE");
        t.putLong("host", host);
        t.putString("channel", channel);
        return t;
    }

    /** A pump P-0007 (host 7) with no sensor; a column (host 10, reflux pump member host 11, distillate valve 31). */
    static PlantSheet sheet() {
        var parts = List.of(new PlantSheet.Part("column", 0, List.of(10L), List.of("COL-0010"), ""),
                new PlantSheet.Part("reflux_pump", 0, List.of(11L), List.of("P-0011"), ""),
                new PlantSheet.Part("distillate_valve", 0, List.of(31L), List.of("CV-0031"), ""));
        return new PlantSheet(List.of(new PlantSheet.Tile("P-0007", "7", "", "pump", null, Params.none(), List.of(7L), "", 0, 0, false, List.of()),
                new PlantSheet.Tile("COL-0010", "1,2,3", "", "column", null, Params.none(), List.of(10L, 11L, 31L), "", 0, 0, false, parts)), List.of(), 0);
    }

    static ListTag tags() {
        var tags = new ListTag();
        tags.add(row("P-0007", 7, "discharge_pressure", 4.2));
        tags.add(row("P-0007", 7, "suction_pressure", 1.1));
        tags.add(row("COL-0010", 10, "top_pressure", 1.5));
        tags.add(row("COL-0010", 10, "reflux_pump_1_EQ11_discharge_pressure", 9.6));
        tags.add(row("PT-0099", 99, "pressure", 2.0));
        return tags;
    }

    @Test
    void aPumpWithNoSensorShowsItsOwnChannels() {
        var tag = PlantReadings.of(sheet(), "7", "", tags());
        var rows = tag.getList("rows", Tag.TAG_COMPOUND);
        assertEquals(2, rows.size());
        assertEquals(2, tag.getInt("count"));
        assertEquals(4.2, rows.getCompound(0).getDouble("value"));
    }

    @Test
    void aColumnsMemberShowsWhatItsColumnCarriesForItAndAValveItsNone() {
        var pump = PlantReadings.of(sheet(), "1,2,3", "reflux_pump:0", tags());
        assertEquals(1, pump.getInt("count"), "the column carries one channel for its reflux pump");
        assertEquals(9.6, pump.getList("rows", Tag.TAG_COMPOUND).getCompound(0).getDouble("value"));
        var valve = PlantReadings.of(sheet(), "1,2,3", "distillate_valve:0", tags());
        assertEquals(0, valve.getInt("count"));
        assertTrue(valve.getBoolean("member"), "a member: the panel says its column carries none");
    }

    @Test
    void aTileOrPartTheSheetDoesNotDrawGivesNothing() {
        assertNull(PlantReadings.of(sheet(), "nope", "", tags()));
        assertNull(PlantReadings.of(sheet(), "1,2,3", "feed_valve:0", tags()));
    }

    @Test
    void atMostMaxRowsAreSentAndAllAreCounted() {
        var tags = new ListTag();
        for (int i = 0; i < PlantReadings.MAX + 5; i++) tags.add(row("P-0007", 7, "c" + i, i));
        var tag = PlantReadings.of(sheet(), "7", "", tags);
        assertEquals(PlantReadings.MAX, tag.getList("rows", Tag.TAG_COMPOUND).size());
        assertEquals(PlantReadings.MAX + 5, tag.getInt("count"));
    }
}
