package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** A unit's arrangement on its screens: every piece of its sheet has a cell of its own, the flow reads from left to right, and it fits. */
final class UnitSheetTest {
    /** Every piece of {@code sheet} has its cell in {@code arranged}, and nothing else but the motors has one. */
    private static void holds(Flowsheet sheet, UnitSheet arranged) {
        var pieces = new HashSet<String>();
        for (var unit : sheet.units()) pieces.add(unit.id());
        var tags = new HashSet<>(arranged.cells().keySet());
        tags.removeIf(tag -> tag.endsWith(" motor"));
        assertEquals(pieces, tags);
    }

    /** {@code tags} stand in one row from left to right. */
    private static void flows(UnitSheet sheet, String... tags) {
        for (int i = 1; i < tags.length; i++) {
            assertEquals(sheet.cell(tags[0]).row(), sheet.cell(tags[i]).row(), tags[i]);
            assertTrue(sheet.cell(tags[i]).column() > sheet.cell(tags[i - 1]).column(), tags[i]);
        }
    }

    /** The cell under {@code tag}, which its tile reaches into, is free. */
    private static void stands(UnitSheet sheet, String tag) {
        var cell = sheet.cell(tag);
        assertFalse(sheet.cells().containsValue(new UnitSheet.Cell(cell.column(), cell.row() + 1)), "under " + tag);
    }

    /** The two strippers read alike: what goes to the column over what comes back from it, its exchanger over the cooler. */
    @Test
    void theStrippersReadAsTheirFlow() {
        var amine = UnitSheet.treating();
        holds(TreatingUnitSheets.treating(HydroSizing.CATALOG), amine);
        flows(amine, "D-601", "E-601", "T-601");
        flows(amine, "A-601", "M-601", "D-602", "S-601", "P-602", "P-603", "P-604");
        assertEquals(amine.cell("E-601").column(), amine.cell("A-601").column());
        stands(amine, "T-601");
        var water = UnitSheet.sourWater();
        holds(SourWaterUnitSheets.stripping(HydroSizing.CATALOG), water);
        flows(water, "D-701", "P-701", "E-701", "T-701");
        flows(water, "A-701", "D-702", "S-701", "P-702");
        assertEquals(water.cell("E-701").column(), water.cell("A-701").column());
        stands(water, "T-701");
    }

    /** A station's tiles take their pieces' cells, a motor's below its machine's; a piece with no cell of its own takes none. */
    @Test
    void aStationsTilesTakeTheirCells() {
        var sheet = UnitSheet.sourWater();
        var pump = new BlockPos(4, 1, 7);
        var motor = new BlockPos(4, 1, 9);
        var places = sheet.places(Map.of("P-702", pump, "C-701", new BlockPos(0, 9, 0)), Map.of("P-702", motor));
        assertEquals(Map.of(YardKit.key(pump), sheet.cell("P-702").place(), YardKit.key(motor), sheet.cell("P-702 motor").place()), places);
        assertEquals(YardKit.GRID_Y, places.get(YardKit.key(motor)).y() - places.get(YardKit.key(pump)).y());
        assertEquals(places.get(YardKit.key(pump)).x(), places.get(YardKit.key(motor)).x());
    }

    @Test
    void theHydrogenUnitIsOneRow() {
        var sheet = UnitSheet.hydrogen();
        holds(HydrogenUnitSheets.hydrogen(HydroSizing.CATALOG), sheet);
        flows(sheet, "M-801", "X-801", "S-801");
        stands(sheet, "X-801");
    }

    @Test
    void theDieselUnitReadsAsItsFlow() {
        var sheet = UnitSheet.diesel();
        holds(HydroUnitSheets.diesel(HydroSizing.CATALOG, HydroUnitSheets.DIESEL, 0, HydroUnit.MAKEUP_FLOW), sheet);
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
