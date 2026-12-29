package com.wormzjl.icheme.runtime.control;

import java.util.HashSet;
import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * The readings of the equipment picked on a console's Flowsheet page (batch 2026-12-01-control-system, brief 13 section 5.4):
 * its own channels and the instruments on it, taken from the Tags page's rows (each row's {@code host} and {@code channel}). A
 * tile reads every row of its hosts; a column's part the rows of its devices, and the channels its column carries for that
 * member ({@code ControlHosts.refreshColumnMembers} names them {@code <part>_<index + 1>_EQ<member host>_<channel>} on the
 * column's host). No Minecraft class but NBT.
 */
public final class PlantReadings {
    private PlantReadings() {}

    /** At most this many rows are sent; {@code count} says how many there are. */
    public static final int MAX = 32;

    /**
     * The picked tile {@code key}'s readings (at its part {@code slot}, {@code part:index}, where not empty), from {@code tags};
     * null where the sheet draws no such tile or part. {@code rows} (instance, id, name, value, unit, quality), {@code count}, and
     * {@code member} for a part.
     */
    public static @Nullable CompoundTag of(PlantSheet sheet, String key, String slot, ListTag tags) {
        PlantSheet.Tile tile = null;
        for (var t : sheet.tiles()) if (t.key().equals(key)) tile = t;
        if (tile == null) return null;
        PlantSheet.Part part = null;
        if (!slot.isEmpty()) {
            for (var p : tile.parts()) if ((p.part() + ":" + p.index()).equals(slot)) part = p;
            if (part == null) return null;
        }
        var own = new HashSet<>(part == null ? tile.hosts() : part.devices());
        var columnHosts = new HashSet<>(tile.hosts());
        String prefix = part == null ? "" : (part.part() + "_" + (part.index() + 1) + "_EQ").toUpperCase(Locale.ROOT);
        var rows = new ListTag();
        int count = 0;
        for (var e : tags) {
            var row = (CompoundTag) e;
            long host = row.getLong("host");
            boolean mine = own.contains(host) || part != null && columnHosts.contains(host) && carries(row.getString("channel"), prefix, part);
            if (!mine) continue;
            count++;
            if (rows.size() >= MAX) continue;
            var out = new CompoundTag();
            if (row.hasUUID("instance")) out.putUUID("instance", row.getUUID("instance"));
            out.putString("id", row.getString("id"));
            out.putString("name", row.getString("name"));
            if (row.contains("value", Tag.TAG_DOUBLE)) out.putDouble("value", row.getDouble("value"));
            out.putString("unit", row.getString("unit"));
            if (row.contains("quality", Tag.TAG_STRING)) out.putString("quality", row.getString("quality"));
            if (row.getBoolean("stale")) out.putBoolean("stale", true);
            rows.add(out);
        }
        var tag = new CompoundTag();
        tag.putString("tile", key);
        tag.putString("slot", slot);
        tag.put("rows", rows);
        tag.putInt("count", count);
        if (part != null) tag.putBoolean("member", true);
        return tag;
    }

    /** Whether a column's channel {@code channel} is one it carries for a unit of {@code part} (its prefix, then one of the part's devices). */
    static boolean carries(String channel, String prefix, PlantSheet.Part part) {
        var c = channel.toUpperCase(Locale.ROOT);
        if (!c.startsWith(prefix)) return false;
        for (long d : part.devices()) if (c.startsWith(prefix + d + "_")) return true;
        return false;
    }
}
