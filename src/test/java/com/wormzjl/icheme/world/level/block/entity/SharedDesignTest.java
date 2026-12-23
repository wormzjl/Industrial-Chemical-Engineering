package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Cells read from tags share their structure's design ({@link EquipmentShellBlockEntity#design}, batch 2026-12-23-codebase-optimization). */
class SharedDesignTest {
    private static CompoundTag cell(EquipmentShape shape, int x) {
        var tag = new CompoundTag();
        EquipmentShellBlockEntity.writeShape(tag, shape);
        tag.putInt("x", 100 + x);
        tag.putIntArray("Cell", new int[]{x, 0, 0});
        tag.putLong("Nozzles", x);
        tag.putIntArray("Paint", new int[]{x, x});
        tag.putString("Name", "V-" + x);
        tag.putLong("FluidIdentity", x);
        tag.putBoolean("Weeping", x > 1);
        return tag;
    }

    @Test void theCellsOfAStructureHoldOneShape() {
        var drum = EquipmentShape.drum(2, 4, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 2);
        var tag = cell(drum, 1);
        var first = EquipmentShellBlockEntity.design(tag);
        assertEquals(EquipmentShellBlockEntity.readShape(tag), first);
        assertSame(first.shape(), EquipmentShellBlockEntity.design(cell(drum, 2)).shape());
        // The caller's tag may change afterwards; the kept design does not.
        tag.putDouble("Diameter", 3);
        assertEquals(3, EquipmentShellBlockEntity.design(tag).shape().diameter());
        assertSame(first.shape(), EquipmentShellBlockEntity.design(cell(drum, 3)).shape());
    }

    /** Every field of a design tells it apart, a repaired one keeps its repairs, and a refused one is refused each time. */
    @Test void anotherDesignIsReadApart() {
        var drum = EquipmentShape.drum(2, 4, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 2);
        assertEquals(drum.withDemister(true), EquipmentShellBlockEntity.design(cell(drum.withDemister(true), 1)).shape());
        assertEquals(drum, EquipmentShellBlockEntity.design(cell(drum, 1)).shape());
        var repaired = cell(drum, 1);
        repaired.putString("Service", "STEAM_GENERATOR");
        for (int k = 0; k < 2; k++) assertEquals(EquipmentShellBlockEntity.readShape(repaired).repairs(), EquipmentShellBlockEntity.design(repaired).repairs());
        var refused = cell(EquipmentShape.unit(EquipmentShape.Kind.EXCHANGER, 1.5, 6, EquipmentShape.Heading.EAST, 3), 1);
        refused.putString("ExchangerBypass", "NO_SUCH_BYPASS");
        for (int k = 0; k < 2; k++) assertThrows(IllegalArgumentException.class, () -> EquipmentShellBlockEntity.design(refused));
    }
}
