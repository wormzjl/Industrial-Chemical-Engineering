package com.wormzjl.icheme.testworld;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** A unit's arrangement on its screens: every piece of its sheet has a cell of its own, the flow reads from left to right, and it fits. */
final class UnitSheetTest {
    @Test
    void theDieselUnitReadsAsItsFlow() {
        var sheet = UnitSheet.diesel();
        var pieces = new HashSet<String>();
        for (var unit : HydroUnitSheets.diesel(HydroSizing.CATALOG, HydroUnitSheets.DIESEL, 0, HydroUnit.MAKEUP_FLOW).units()) pieces.add(unit.id());
        var arranged = new HashSet<>(sheet.cells().keySet());
        arranged.removeIf(tag -> tag.endsWith(" motor"));
        assertEquals(pieces, arranged);
        var train = List.of("P-301", "E-301", "H-301", "R-301", "E-302", "E-303", "M-301", "A-301", "D-301");
        for (int i = 0; i < train.size(); i++) assertEquals(new UnitSheet.Cell(i, 2), sheet.cell(train.get(i)));
        // The gas comes back from right to left above it.
        var loop = List.of("T-302", "S-301", "K-301", "M-302", "S-302");
        for (int i = 1; i < loop.size(); i++) assertTrue(sheet.cell(loop.get(i)).column() < sheet.cell(loop.get(i - 1)).column());
        for (var tag : loop) assertTrue(sheet.cell(tag).row() < 2, tag);
        assertEquals(UnitSheet.COLUMNS - 1, sheet.cell("T-301").column(), "its products leave at the right edge");
        // A fired heater is taller than its cell.
        assertFalse(sheet.cells().containsValue(new UnitSheet.Cell(2, 3)));
        assertFalse(sheet.cells().containsValue(new UnitSheet.Cell(9, 4)), "nor the column");
        assertThrows(IllegalArgumentException.class, () -> new UnitSheet.Cell(10, 0));
    }
}
