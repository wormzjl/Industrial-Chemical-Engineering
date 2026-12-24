package com.wormzjl.icheme.testworld;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The test world's one ledger of forced chunks: each claim has an owner (a plant's builder, the plant's start, the control
 * yard), and a chunk is un-forced only when its last owner lets go, so one owner's end never unloads a chunk another still
 * works in. A claim forces its chunks every time (a test may have un-forced one by hand); a release un-forces only the
 * chunks no other owner holds. One ledger per level, dropped when its server stops ({@link #forget}): an owner holds its level.
 */
public final class ForcedChunks {
    private ForcedChunks() {}

    private static final Map<ServerLevel, Ledger> LEDGERS = new WeakHashMap<>();

    /** {@code chunks} of {@code level} forced and loaded for {@code owner}. */
    public static synchronized void claim(ServerLevel level, Object owner, Collection<ChunkPos> chunks) {
        var ledger = LEDGERS.computeIfAbsent(level, k -> new Ledger());
        for (var chunk : chunks) {
            ledger.claim(owner, chunk.toLong());
            level.setChunkForced(chunk.x, chunk.z, true);
            level.getChunk(chunk.x, chunk.z);
        }
    }

    /** {@code owner}'s claims on {@code level} let go: the chunks no other owner holds un-forced. */
    public static synchronized void release(ServerLevel level, Object owner) {
        var ledger = LEDGERS.get(level);
        if (ledger == null) return;
        for (long chunk : ledger.release(owner)) level.setChunkForced(ChunkPos.getX(chunk), ChunkPos.getZ(chunk), false);
    }

    /**
     * {@code chunks} of {@code level} that no owner holds un-forced: chunks a closed world saved forced (the plant's start
     * cut short), which no claim of this server owns.
     */
    public static synchronized void unowned(ServerLevel level, long[] chunks) {
        var ledger = LEDGERS.get(level);
        for (long chunk : chunks)
            if (ledger == null || !ledger.owned(chunk)) level.setChunkForced(ChunkPos.getX(chunk), ChunkPos.getZ(chunk), false);
    }

    /** The ledgers of the levels of {@code server}, which has stopped, dropped; what the world saved forced stays saved ({@link #unowned}). */
    public static synchronized void forget(net.minecraft.server.MinecraftServer server) {
        LEDGERS.keySet().removeIf(level -> level.getServer() == server);
    }

    /** The pure ledger: each chunk's owners. */
    static final class Ledger {
        private final Map<Long, Set<Object>> owners = new LinkedHashMap<>();

        /** {@code chunk} claimed by {@code owner}; true where no owner held it before. */
        boolean claim(Object owner, long chunk) {
            var set = owners.computeIfAbsent(chunk, k -> new LinkedHashSet<>());
            boolean first = set.isEmpty();
            set.add(owner);
            return first;
        }

        /** {@code owner}'s claims dropped; the chunks it held that no other owner holds (to un-force), in claim order. */
        List<Long> release(Object owner) {
            var free = new ArrayList<Long>();
            for (var it = owners.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (!e.getValue().remove(owner) || !e.getValue().isEmpty()) continue;
                free.add(e.getKey());
                it.remove();
            }
            return free;
        }

        boolean owned(long chunk) {
            return owners.containsKey(chunk);
        }
    }
}
