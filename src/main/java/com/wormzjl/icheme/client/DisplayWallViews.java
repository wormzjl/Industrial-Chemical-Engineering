package com.wormzjl.icheme.client;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * The display walls' views this client received (control system brief 20, section 4.3), by wall origin: what each watched wall
 * shows until the next view arrives. A received view is never asked for again; the watch decides what arrives.
 */
public final class DisplayWallViews {
    private DisplayWallViews() {}

    /** A received view, the online tick it was published at, and its arrival's serial (a new picture to draw). */
    public record Received(CompoundTag view, long tick, long serial) {}

    private static final Map<BlockPos, Received> VIEWS = new HashMap<>();
    private static long serial;

    public static void accept(BlockPos origin, CompoundTag view, long tick) {
        VIEWS.put(origin.immutable(), new Received(view, tick, ++serial));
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
