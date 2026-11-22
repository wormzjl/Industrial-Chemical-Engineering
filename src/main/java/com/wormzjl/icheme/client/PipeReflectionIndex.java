package com.wormzjl.icheme.client;

import com.wormzjl.icheme.client.model.FluidDeviceModel;
import com.wormzjl.icheme.client.model.PipeRackModel;
import com.wormzjl.icheme.client.model.PipeSurface;
import com.wormzjl.icheme.client.model.ReflectionMesh;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.ModelledBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Client thread only. Reflective pipe surfaces from the same cell-local inputs as the chunk models. */
public final class PipeReflectionIndex {
    // Values contain only geometry, positions and weak owners, so they cannot retain the level.
    private static final Map<ClientLevel, LevelCells> LEVELS = new WeakHashMap<>();

    record Cell(BlockPos pos, List<PipeSurface> sources) {
        Cell {
            pos = pos.immutable();
            sources = List.copyOf(sources);
        }
    }

    /** Reused between changes within this region. The renderer can compare snapshots by identity. */
    record Region(List<Cell> cells) {}

    private record Entry(WeakReference<Object> owner, Cell cell) {}

    private static final class RegionCells {
        final Long2ObjectLinkedOpenHashMap<Entry> entries = new Long2ObjectLinkedOpenHashMap<>();
        @Nullable Region snapshot;
    }

    static final class LevelCells {
        private final Long2ObjectOpenHashMap<RegionCells> regions = new Long2ObjectOpenHashMap<>();
        private long revision;

        long revision() {
            return revision;
        }

        @Nullable Region region(long id) {
            var region = regions.get(id);
            if (region == null) return null;
            if (region.snapshot == null) {
                region.snapshot = new Region(region.entries.values().stream().map(Entry::cell).toList());
            }
            return region.snapshot;
        }

        void put(Object owner, Cell cell) {
            var pos = cell.pos();
            long id = ReflectionMesh.region(pos.getX(), pos.getZ());
            var region = regions.computeIfAbsent(id, unused -> new RegionCells());
            long at = pos.asLong();
            var previous = region.entries.get(at);
            boolean same = previous != null && previous.cell().equals(cell);
            if (same && previous.owner().get() == owner) return;
            region.entries.put(at, new Entry(new WeakReference<>(owner), cell));
            if (!same) {
                revision++;
                region.snapshot = null;
            }
        }

        void remove(Object owner, BlockPos pos) {
            long id = ReflectionMesh.region(pos.getX(), pos.getZ());
            var region = regions.get(id);
            if (region == null) return;
            long at = pos.asLong();
            var existing = region.entries.get(at);
            if (existing == null || existing.owner().get() != owner) return;
            region.entries.remove(at);
            revision++;
            if (region.entries.isEmpty()) regions.remove(id);
            else region.snapshot = null;
        }
    }

    private PipeReflectionIndex() {}

    static long revision(ClientLevel level) {
        var cells = LEVELS.get(level);
        return cells == null ? 0 : cells.revision();
    }

    static @Nullable Region region(ClientLevel level, long id) {
        var cells = LEVELS.get(level);
        return cells == null ? null : cells.region(id);
    }

    /** Called after any chunk model input changes, including the initial load. */
    public static void update(ModelledBlockEntity entity) {
        if (!(entity.getLevel() instanceof ClientLevel level) || entity.isRemoved()) return;
        List<PipeSurface> sources;
        if (entity instanceof FluidDeviceBlockEntity pipe) {
            var surface = FluidDeviceModel.lineLook(pipe.getBlockState(), pipe.getModelData());
            sources = surface == null ? List.of() : List.of(surface);
        } else if (entity instanceof PipeRackBlockEntity rack) {
            sources = rack.lanes().isEmpty() ? List.of() : List.copyOf(PipeRackModel.lineLooks(rack.getModelData()));
        } else if (entity instanceof EquipmentShellBlockEntity shell) {
            var key = shell.key();
            sources = key != null && ShapeRasterizer.hasNozzles(key) ? List.of(new PipeSurface.Nozzle(key)) : List.of();
        } else {
            return;
        }
        if (sources.isEmpty()) remove(entity);
        else LEVELS.computeIfAbsent(level, unused -> new LevelCells()).put(entity, new Cell(entity.getBlockPos(), sources));
    }

    public static void remove(ModelledBlockEntity entity) {
        if (entity.getLevel() instanceof ClientLevel level) {
            var cells = LEVELS.get(level);
            if (cells != null) cells.remove(entity, entity.getBlockPos());
        }
    }
}
