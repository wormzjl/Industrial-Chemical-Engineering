package com.wormzjl.icheme.world.level.block;

import com.wormzjl.icheme.science.equipment.PipeRoute.Cell;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Shared horizontal station origin for the steelwork of each face-connected grid rack: the least X and Z of its loaded
 * bays and of the anchors they hold. Each bay saves its anchor ({@link PipeRackBlockEntity#writeAnchor}), so a bay
 * keeps its stations while the rest of its rack is unloaded, and removing bays never moves them; extending the rack to
 * the west or north does. A bay saved before the anchor starts from its own position, so its rack's origin comes from
 * its loaded part, as before. The girder alignments ({@link RackGeometry#gridAlignments}) are not saved: they come from
 * the loaded bays.
 */
public final class PipeRackAnchors {
    public record Anchor(int x, int z) {}

    // Each seed set belongs to its level's server thread. Only the map is shared.
    private static final Map<ServerLevel, LongOpenHashSet> PENDING = new WeakHashMap<>();

    private PipeRackAnchors() {}

    /** Queues one rebuild for all affected loaded components after the placement, removal or load finishes. */
    public static void changed(ServerLevel level, BlockPos position) {
        long packed = position.asLong();
        var server = level.getServer();
        if (!server.isSameThread()) {
            server.tell(new TickTask(server.getTickCount(), () -> changed(level, BlockPos.of(packed))));
            return;
        }

        var directions = Direction.values();
        LongOpenHashSet seeds;
        boolean schedule;
        synchronized (PENDING) {
            schedule = !PENDING.containsKey(level);
            seeds = PENDING.computeIfAbsent(level, ignored -> new LongOpenHashSet());
        }
        seeds.add(packed);
        for (var direction : directions) seeds.add(position.relative(direction).asLong());

        // Always defer: a load callback may fire before getBlockEntity can see the new chunk.
        if (schedule) server.tell(new TickTask(server.getTickCount(), () -> refresh(level)));
    }

    /** A new bay can join several groups, including the bays immediately above and below it. */
    static Anchor prospective(BlockGetter level, BlockPos position) {
        int x = position.getX(), z = position.getZ();
        for (var direction : Direction.values()) {
            var rack = gridAt(level, position.relative(direction));
            if (rack == null) continue;
            var anchor = rack.gridAnchor();
            x = Math.min(x, anchor.x());
            z = Math.min(z, anchor.z());
        }
        return new Anchor(x, z);
    }

    private static void refresh(ServerLevel level) {
        LongOpenHashSet seeds;
        synchronized (PENDING) {
            seeds = PENDING.remove(level);
        }
        var visited = new LongOpenHashSet();
        var directions = Direction.values();
        for (var it = seeds.iterator(); it.hasNext();) {
            long seed = it.nextLong();
            if (!visited.add(seed)) continue;
            var first = gridAt(level, BlockPos.of(seed));
            if (first == null) continue;

            var component = new ArrayList<PipeRackBlockEntity>();
            component.add(first);
            int x = first.getBlockPos().getX(), z = first.getBlockPos().getZ();
            for (int i = 0; i < component.size(); i++) {
                var rack = component.get(i);
                var position = rack.getBlockPos();
                // A bay's own anchor carries the origin of the bays beyond it that are not loaded.
                x = Math.min(x, Math.min(position.getX(), rack.gridAnchor().x()));
                z = Math.min(z, Math.min(position.getZ(), rack.gridAnchor().z()));
                for (var direction : directions) {
                    var next = position.relative(direction);
                    if (!level.isLoaded(next) || !visited.add(next.asLong())) continue;
                    var nextRack = gridAt(level, next);
                    if (nextRack != null) component.add(nextRack);
                }
            }
            var anchor = new Anchor(x, z);
            var bays = new HashSet<Cell>();
            for (var rack : component) {
                var pos = rack.getBlockPos();
                bays.add(new Cell(pos.getX(), pos.getY(), pos.getZ()));
            }
            var alignments = RackGeometry.gridAlignments(bays, x, z);
            for (var rack : component) {
                var pos = rack.getBlockPos();
                rack.cacheGridLayout(anchor, alignments.getOrDefault(new Cell(pos.getX(), pos.getY(), pos.getZ()), 0));
            }
            for (var rack : component) rack.redrawGridComponent();
        }
    }

    private static @Nullable PipeRackBlockEntity gridAt(BlockGetter level, BlockPos position) {
        if (level instanceof Level world && !world.isLoaded(position)) return null;
        return level.getBlockEntity(position) instanceof PipeRackBlockEntity rack && !rack.isRemoved() && rack.rack().grid()
                ? rack : null;
    }
}
