package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LoadedEquipmentTest {
    private static final EquipmentShape SHAPE = EquipmentShape.unit(EquipmentShape.Kind.NATURAL_DRAFT_COOLING_TOWER, 80, 104, EquipmentShape.Heading.NORTH, 0);

    /** The chunk of the tower's node leaves the view while a chunk of its rim stays: the tower stays with it. */
    @Test void aTowerStandsWhileAnyOfItsCellsIsLoaded() {
        var index = new LoadedEquipment();
        var origin = new BlockPos(16, 64, 16);
        var node = index.add(origin, SHAPE, Paint.DEFAULT);
        var rim = index.add(origin, SHAPE, Paint.DEFAULT);
        assertSame(node, rim, "One tower, however many cells");
        assertEquals(1, index.all().size());
        index.remove(node);
        assertEquals(1, index.all().size(), "Its rim is still loaded");
        index.remove(rim);
        assertTrue(index.all().isEmpty(), "Its last cell takes it");
    }

    /** The distance is to the shape's box, and follows the shape a cell brings. */
    @Test void aStructuresDistanceIsToTheBoxOfItsShape() {
        var index = new LoadedEquipment();
        var origin = new BlockPos(0, 64, 0);
        var drum = EquipmentShape.drum(2, 4, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 2);
        var structure = index.add(origin, drum, Paint.DEFAULT);
        assertEquals(0, structure.distanceSqr(.5, 64.5, .5));
        assertEquals(9 + 16, structure.distanceSqr(-3, 64, -4));
        assertEquals(9 + 16 + 25, structure.distanceSqr(drum.sizeX() + 3, 64 + drum.sizeY() + 4, drum.sizeZ() + 5));
        index.add(origin, SHAPE, Paint.DEFAULT);
        assertEquals(9 + 16 + 25, structure.distanceSqr(SHAPE.sizeX() + 3, 64 + SHAPE.sizeY() + 4, SHAPE.sizeZ() + 5));
    }

    @Test void towersAreToldApartByOrigin() {
        var index = new LoadedEquipment();
        index.add(new BlockPos(0, 64, 0), SHAPE, Paint.DEFAULT);
        index.add(new BlockPos(200, 64, 0), SHAPE, Paint.DEFAULT);
        assertEquals(2, index.all().size());
    }
}
