package com.wormzjl.icheme.runtime.control;

import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Who watches which display wall (control system brief 20, section 4.3): a gauge's watch, for a wall. A client asks for at most
 * {@link #MAX} walls; a new watcher gets the wall's cached view at once, and every watcher one view a cadence, built once a wall
 * however many watch it. With no watcher nothing is built. The view is a cached read of the station's snapshot: it solves nothing
 * and applies nothing.
 */
final class WallFeed {
    /** The most walls one player watches. */
    static final int MAX = 8;

    /** Sends wall {@code wall}'s view to player {@code player}. */
    @FunctionalInterface
    interface Sender {
        void send(UUID player, UUID wall, CompoundTag view);
    }

    private final Map<UUID, LinkedHashSet<UUID>> byPlayer = new HashMap<>();
    /** Each wall's view at its last cadence. */
    private final Map<UUID, CompoundTag> cached = new HashMap<>();

    /**
     * Player {@code player} watches wall {@code wall}: refused (false) beyond {@link #MAX} walls; the wall's cached view, where
     * one is, goes to it at once.
     */
    boolean watch(UUID player, UUID wall, Sender sender) {
        var walls = byPlayer.computeIfAbsent(player, k -> new LinkedHashSet<>());
        if (!walls.contains(wall) && walls.size() >= MAX) return false;
        walls.add(wall);
        var view = cached.get(wall);
        if (view != null) sender.send(player, wall, view);
        return true;
    }

    void unwatch(UUID player, UUID wall) {
        var walls = byPlayer.get(player);
        if (walls == null) return;
        walls.remove(wall);
        if (walls.isEmpty()) byPlayer.remove(player);
        if (watchers(wall).isEmpty()) cached.remove(wall);
    }

    /** Drops every watcher {@code keep} refuses (a player gone, or too far from the wall it watches). */
    void retain(java.util.function.BiPredicate<UUID, UUID> keep) {
        for (var e : Map.copyOf(byPlayer).entrySet())
            for (var wall : Set.copyOf(e.getValue()))
                if (!keep.test(e.getKey(), wall)) unwatch(e.getKey(), wall);
    }

    /** A removed wall: its watchers and its view. */
    void forget(UUID wall) {
        for (var player : Set.copyOf(byPlayer.keySet())) unwatch(player, wall);
        cached.remove(wall);
    }

    /** The walls someone watches, in id order. */
    Set<UUID> walls() {
        var out = new TreeSet<UUID>();
        for (var walls : byPlayer.values()) out.addAll(walls);
        return Collections.unmodifiableSet(out);
    }

    /** The players that watch wall {@code wall}. */
    Set<UUID> watchers(UUID wall) {
        var out = new TreeSet<UUID>();
        for (var e : byPlayer.entrySet()) if (e.getValue().contains(wall)) out.add(e.getKey());
        return out;
    }

    boolean idle() {
        return byPlayer.isEmpty();
    }

    /**
     * A cadence: each watched wall's view built once by {@code view} (null: none to send) and sent to each of its watchers; walls
     * {@code gone} refuses are forgotten first. A view equal to the wall's cached one goes nowhere (brief 23): every watcher
     * already holds it, from the last cadence or from its watch, and its client draws no new picture.
     */
    void publish(Predicate<UUID> gone, Function<UUID, @Nullable CompoundTag> view, Sender sender) {
        for (var wall : walls()) if (gone.test(wall)) forget(wall);
        for (var wall : walls()) {
            var built = view.apply(wall);
            if (built == null || built.equals(cached.get(wall))) continue;
            cached.put(wall, built);
            for (var player : watchers(wall)) sender.send(player, wall, built);
        }
    }
}
