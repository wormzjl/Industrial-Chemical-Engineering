package com.wormzjl.icheme.client;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * The display walls' views this client received (control system brief 20, section 4.3), by wall origin: what each watched wall
 * shows until the next view arrives. A received view is never asked for again; the watch decides what arrives.
 */
public final class DisplayWallViews {
    private DisplayWallViews() {}

    /** A received picture and its serial, with live arrow data that can change without a new picture. */
    public record Received(CompoundTag view, long tick, long serial, CompoundTag flowDirections) {}

    private static final Map<BlockPos, Received> VIEWS = new HashMap<>();
    private static long serial;

    public static void accept(BlockPos origin, CompoundTag view, long tick) {
        var directions = view.getCompound("flowDirections");
        var picture = view;
        if (view.contains("flowDirections", Tag.TAG_COMPOUND)) {
            picture = new CompoundTag();
            for (String key : view.getAllKeys())
                if (!key.equals("flowDirections")) picture.put(key, view.get(key));
        }
        var old = VIEWS.get(origin);
        long pictureSerial = old != null && old.view().equals(picture) ? old.serial() : ++serial;
        VIEWS.put(origin.immutable(), new Received(picture, tick, pictureSerial, directions));
    }

    public static @Nullable Received get(BlockPos origin) {
        return VIEWS.get(origin);
    }

    /** The origins of the walls whose view this client holds. */
    public static java.util.Set<BlockPos> origins() {
        return java.util.Set.copyOf(VIEWS.keySet());
    }

    public static void forget(BlockPos origin) {
        VIEWS.remove(origin);
    }

    /** The level unloaded: every view goes. */
    public static void clear() {
        VIEWS.clear();
    }
}
