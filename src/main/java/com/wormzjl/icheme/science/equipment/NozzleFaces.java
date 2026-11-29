package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute.Face;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell;
import org.jetbrains.annotations.Nullable;

/** Where a shape's nozzle of a role meets its plant pipe: its port cell and the face it leaves through, on the rotated layout. */
public final class NozzleFaces {
    public record At(Cell cell, Face face) {
        /** The free cell across the exposed face, in the equipment's local grid. */
        public Cell firstPipe() { return face.from(cell); }
    }

    private NozzleFaces() {
    }

    /** The first port of a nozzle of {@code role} on {@code shape}; null where it has none. */
    public static @Nullable At of(EquipmentShape shape, Role role) {
        for (var port : ShapeRasterizer.ports(shape)) {
            if (shape.nozzles().get(port.nozzle()).role() != role) continue;
            var cell = port.cell();
            var out = new Cell(cell.x() + port.dx(), cell.y() + port.dy(), cell.z() + port.dz());
            return new At(cell, Face.between(cell, out));
        }
        return null;
    }
}
