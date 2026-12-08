package com.wormzjl.icheme.world.level.block;

import com.wormzjl.icheme.science.equipment.BoundedCache;
import com.wormzjl.icheme.science.equipment.ConduitGeometry;
import com.wormzjl.icheme.science.equipment.LineSelection;

import net.minecraft.world.phys.shapes.*;

import java.util.List;

/**
 * Shared, bounded pipe/data/power selection shapes; render tessellation never controls
 * break-particle counts.
 */
public final class LineShapes {
    private record Key(int joints, int facing, int outside, long offsets) {}

    private static final BoundedCache<Key, VoxelShape> CACHE = new BoundedCache<>(2048);
    private static final BoundedCache<ConduitGeometry.Key, VoxelShape> CONDUITS = new BoundedCache<>(2048);

    private LineShapes() {}

    public static VoxelShape shape(int joints, int facing, int outside, long offsets) {
        return CACHE.computeIfAbsent(
                new Key(LineSelection.joints(joints, facing), 0, outside, offsets),
                key -> fromBoxes(LineSelection.boxes(key.joints(), key.facing(), key.outside(), key.offsets())));
    }

    public static VoxelShape conduit(ConduitGeometry.Key key) {
        return CONDUITS.computeIfAbsent(key, geometry -> fromBoxes(ConduitGeometry.boxes(geometry)));
    }

    private static VoxelShape fromBoxes(List<double[]> boxes) {
        var shape = Shapes.empty();
        for (var b : boxes)
            shape = Shapes.or(shape, Shapes.box(b[0], b[1], b[2], b[3], b[4], b[5]));
        return shape.optimize();
    }
}
