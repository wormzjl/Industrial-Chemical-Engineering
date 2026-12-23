package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;

import net.minecraft.core.BlockPos;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * The equipment structures of one client level that have a cell loaded. A structure's still parts
 * are one mesh drawn from its origin and it spans many chunks, so it stands while any of its cells
 * is loaded, whichever chunks the view leaves out.
 */
public final class LoadedEquipment {
    /** One structure, with how many of its cells are loaded. */
    public static final class Structure {
        private final BlockPos origin;
        private EquipmentShape shape;
        /** The shape's box, held here: {@link EquipmentShape#size} hashes the whole design at each call. */
        private int sizeX, sizeY, sizeZ;
        private Paint paint;
        private int cells;

        private Structure(BlockPos origin) {
            this.origin = origin;
        }

        public BlockPos origin() {
            return origin;
        }

        public EquipmentShape shape() {
            return shape;
        }

        /** The squared distance from a point to the structure's box, 0 inside it. */
        public double distanceSqr(double x, double y, double z) {
            double dx = Math.max(Math.max(origin.getX() - x, 0), x - origin.getX() - sizeX);
            double dy = Math.max(Math.max(origin.getY() - y, 0), y - origin.getY() - sizeY);
            double dz = Math.max(Math.max(origin.getZ() - z, 0), z - origin.getZ() - sizeZ);
            return dx * dx + dy * dy + dz * dz;
        }

        public Paint paint() {
            return paint;
        }
    }

    private final Map<BlockPos, Structure> structures = new HashMap<>();

    /**
     * One more cell of the structure at {@code origin} is loaded; the structure takes the shape and
     * paint it carries.
     */
    public Structure add(BlockPos origin, EquipmentShape shape, Paint paint) {
        var structure = structures.computeIfAbsent(origin.immutable(), Structure::new);
        if (structure.shape != shape) {
            int[] size = shape.size();
            structure.shape = shape;
            structure.sizeX = size[0];
            structure.sizeY = size[1];
            structure.sizeZ = size[2];
        }
        structure.paint = paint;
        structure.cells++;
        return structure;
    }

    /** One cell of {@code structure} left; its last takes the structure with it. */
    public void remove(Structure structure) {
        if (--structure.cells == 0) structures.remove(structure.origin);
    }

    public Collection<Structure> all() {
        return Collections.unmodifiableCollection(structures.values());
    }
}
