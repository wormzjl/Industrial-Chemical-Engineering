package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The cached box size (bench F4) gives what a fresh build gives, for every heading and a spread of kinds and sizes. */
class EquipmentShapeSizeCacheTest {
    @Test
    void cachedSizesEqualAFreshBuild() {
        var shapes = new ArrayList<EquipmentShape>();
        for (var front : Heading.values()) {
            shapes.add(EquipmentShape.drum(2, 6, Orientation.HORIZONTAL, front, EquipmentShape.defaultSupport(2, Orientation.HORIZONTAL)));
            shapes.add(EquipmentShape.drum(1.5, 4, Orientation.VERTICAL, front, EquipmentShape.defaultSupport(1.5, Orientation.VERTICAL)));
            shapes.add(EquipmentShape.drum(4, 10, Orientation.HORIZONTAL, front, 6));
            shapes.add(EquipmentShape.column(2, ColumnTrays.simple(20, 10), front, EquipmentShape.minimumSkirt(2)));
            shapes.add(EquipmentShape.unit(Kind.EXCHANGER, 1.5, 6, front, 2));
            shapes.add(EquipmentShape.unit(Kind.PUMP, .25, 1, front, 0));
        }
        for (var shape : shapes) {
            var fresh = shape.buildBox();
            for (int pass = 0; pass < 2; pass++) {
                assertEquals(fresh[0], shape.sizeX(), shape::toString);
                assertEquals(fresh[1], shape.sizeY(), shape::toString);
                assertEquals(fresh[2], shape.sizeZ(), shape::toString);
                assertArrayEquals(fresh, shape.size(), shape::toString);
            }
            // The array handed out is a copy: changing it leaves the cached size.
            shape.size()[0] = -1;
            assertEquals(fresh[0], shape.sizeX(), shape::toString);
        }
    }
}
