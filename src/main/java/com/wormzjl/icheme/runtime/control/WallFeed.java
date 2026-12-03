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
 * {@link #MAX} walls; a new watcher gets the wall's cached view at once (the first watcher, the view read from the station's last
 * published snapshot), and every watcher one view a cadence, built once a wall however many watch it. A player gets a wall's view
 * at most once a cadence, however often it asks, and a view equal to the one it holds not again (brief 23: each arrival makes the
 * client draw the wall's picture again). With no watcher nothing is built. The view is a cached read of the station's snapshot:
 * it solves nothing and applies nothing.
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
    /** The walls whose view each player got since the last cadence. */
    private final Map<UUID, Set<UUID>> sent = new HashMap<>();
    /**
     * The view each player was last sent of each wall it watches (brief 23). A watch drops it: a new watcher holds nothing, and a
     * client that asks again ({@code DisplayWallClient.ASK_AGAIN}) has no view.
     */
    private final Map<UUID, Map<UUID, CompoundTag>> held = new HashMap<>();

    /**
     * Player {@code player} watches wall {@code wall}: refused (false) beyond {@link #MAX} walls; the wall's cached view goes to it
     * at once, or, with none cached, the view {@code latest} reads from the station's last published snapshot (null: none yet);
     * nothing where the player got the wall's view this cadence already.
     */
    boolean watch(UUID player, UUID wall, Function<UUID, @Nullable CompoundTag> latest, Sender sender) {
        var walls = byPlayer.computeIfAbsent(player, k -> new LinkedHashSet<>());
        if (!walls.contains(wall) && walls.size() >= MAX) return false;
        walls.add(wall);
        drop(player, wall);
        if (sent.getOrDefault(player, Set.of()).contains(wall)) return true;
        var view = cached.get(wall);
        if (view == null && (view = latest.apply(wall)) != null) cached.put(wall, view);
        if (view != null) send(player, wall, view, sender);
        return true;
    }

    private void send(UUID player, UUID wall, CompoundTag view, Sender sender) {
        sent.computeIfAbsent(player, k -> new java.util.HashSet<>()).add(wall);
        held.computeIfAbsent(player, k -> new HashMap<>()).put(wall, view);
        sender.send(player, wall, view);
    }

    /** Player {@code player} no longer holds wall {@code wall}'s view. */
    private void drop(UUID player, UUID wall) {
        var views = held.get(player);
        if (views != null && views.remove(wall) != null && views.isEmpty()) held.remove(player);
    }

    void unwatch(UUID player, UUID wall) {
        var walls = byPlayer.get(player);
        if (walls == null) return;
        walls.remove(wall);
        drop(player, wall);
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
     * A cadence: each watched wall's view built once by {@code view} (null: none to send) and sent to each of its watchers that does
     * not hold an equal one; walls {@code gone} refuses are forgotten first.
     */
    void publish(Predicate<UUID> gone, Function<UUID, @Nullable CompoundTag> view, Sender sender) {
        sent.clear();
        for (var wall : walls()) if (gone.test(wall)) forget(wall);
        for (var wall : walls()) {
            var built = view.apply(wall);
            if (built == null) continue;
            cached.put(wall, built);
            for (var player : watchers(wall)) {
                var views = held.get(player);
                if (views == null || !built.equals(views.get(wall))) send(player, wall, built, sender);
            }
        }
    }
}
