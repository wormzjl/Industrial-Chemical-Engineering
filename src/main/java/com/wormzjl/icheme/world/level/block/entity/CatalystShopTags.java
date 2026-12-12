package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.world.item.CatalystDesignCodec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;

/**
 * The designs a catalyst shop keeps (batch 2026-12-12-catalyst-item-shop, C1.3): facts, at most {@link #MOST} entries, each
 * a name and a design through {@link CatalystDesignCodec} with {@link NbtOps}. An entry this build cannot read is kept as it
 * was and written back after the readable ones, never dropped; it counts toward {@link #MOST}. No Minecraft registry, so a
 * plain test reads it.
 */
public final class CatalystShopTags {
    private CatalystShopTags() {
    }

    /** The most designs a shop keeps. */
    public static final int MOST = 32;
    /** An entry's keys. */
    public static final String NAME = "Name", DESIGN = "Design";

    /** A kept design: the name the player saved it under, 1 to {@link CatalystDesign#LONGEST_NAME} characters, and its value. */
    public record Entry(String name, CatalystDesign design) {
        public Entry {
            Objects.requireNonNull(design);
            if (name == null || name.isBlank() || name.length() > CatalystDesign.LONGEST_NAME)
                throw new IllegalArgumentException("name: 1 to " + CatalystDesign.LONGEST_NAME + " characters");
        }
    }

    /** What a list read: the designs in order, the entries kept unread, and one line for each entry not read. */
    public record Read(List<Entry> designs, List<CompoundTag> unread, List<String> repairs) {
    }

    /** {@code designs} then {@code unread}, as a list of entries. */
    public static ListTag write(List<Entry> designs, List<CompoundTag> unread) {
        var list = new ListTag();
        for (var entry : designs) {
            var tag = new CompoundTag();
            tag.putString(NAME, entry.name());
            tag.put(DESIGN, CatalystDesignCodec.CODEC.encodeStart(NbtOps.INSTANCE, entry.design()).getOrThrow());
            list.add(tag);
        }
        for (var tag : unread) list.add(tag.copy());
        return list;
    }

    /** The entries of {@code list}, a list of compounds: a readable one becomes a design (a second of the same name is kept unread); any other is kept unread. */
    public static Read read(ListTag list) {
        var designs = new ArrayList<Entry>();
        var unread = new ArrayList<CompoundTag>();
        var repairs = new ArrayList<String>();
        var names = new HashSet<String>();
        for (int k = 0; k < list.size(); k++) {
            var tag = list.getCompound(k);
            String name = tag.getString(NAME);
            var saved = tag.get(DESIGN);
            var design = saved == null ? java.util.Optional.<CatalystDesign>empty() : CatalystDesignCodec.CODEC.parse(NbtOps.INSTANCE, saved).result();
            if (design.isEmpty() || name.isBlank() || name.length() > CatalystDesign.LONGEST_NAME || !names.add(name)) {
                unread.add(tag.copy());
                repairs.add("design " + k + " (" + name + "): kept unread");
                continue;
            }
            designs.add(new Entry(name, design.get()));
        }
        return new Read(designs, unread, repairs);
    }
}
