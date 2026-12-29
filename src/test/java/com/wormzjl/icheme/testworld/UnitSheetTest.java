package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.flowsheet.SheetLayout;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** A unit's arrangement on its screens: every piece of its sheet has a cell of its own, the stored case has it there, nothing stands on another piece, and the flow reads from left to right. */
final class UnitSheetTest {
    /** Each unit's arrangement by its stored case. */
    private static final Map<String, UnitSheet> UNITS = Map.of(HydroUnit.CASE, UnitSheet.diesel(), HydroResidueUnit.CASE, UnitSheet.residue(), HydroCrackerUnit.CASE, UnitSheet.cracker(),
            TreatingUnit.CASE, UnitSheet.treating(), SourWaterUnit.CASE, UnitSheet.sourWater(), HydrogenUnit.CASE, UnitSheet.hydrogen());

    private static Flowsheet stored(String path) throws Exception {
        return FlowsheetFile.read(SheetBody.unpack(HydroUnit.simulatorCase(path)).sheet());
    }

    /** The process simulator opens each piece at its cell's corner, where the Control station has its tile. */
    @Test
    void theStoredCasesStandOnTheCells() throws Exception {
        for (var unit : UNITS.entrySet()) {
            var sheet = stored(unit.getKey());
            holds(sheet, unit.getValue());
            for (var piece : sheet.units()) {
                var cell = unit.getValue().cell(piece.id());
                assertEquals(List.of(84 * cell.column(), 70 * cell.row()), List.of(piece.x(), piece.y()), unit.getKey() + " " + piece.id());
            }
        }
    }

    /**
     * A piece takes what its drawing takes, a column with its condenser and its drums some three cells by five: no two of them meet on either screen, and on the simulator's, whose streams all have their names, no
     * tag and no name of an open end lies on another piece.
     */
    @Test
    void nothingStandsOnAnotherPiece() throws Exception {
        for (var path : UNITS.keySet()) {
            var sheet = stored(path);
            for (var layout : List.of(SheetLayout.of(sheet, Measure.fixed(6)), SheetLayout.forPlant(sheet, Measure.fixed(6)))) {
                var boxes = layout.boxes();
                for (int i = 0; i < boxes.size(); i++) for (int j = i + 1; j < boxes.size(); j++)
                    assertFalse(boxes.get(i).rect().overlaps(boxes.get(j).rect()), path + ": " + boxes.get(i).unit().id() + " and " + boxes.get(j).unit().id());
            }
            var layout = SheetLayout.of(sheet, Measure.fixed(6));
            var labels = new LinkedHashMap<String, Rect>();
            for (var box : layout.boxes()) labels.put(box.unit().id(), layout.tag(box));
            for (var line : layout.lines()) for (var end : new SheetLayout.Pill[] {line.start(), line.end()}) if (end != null) labels.put(end.text(), end.rect());
            labels.forEach((name, label) -> {
                for (var box : layout.boxes()) assertFalse(!box.unit().id().equals(name) && label.overlaps(box.rect()), path + ": " + name + " on " + box.unit().id());
            });
        }
    }

    /** Every piece of {@code sheet} has its cell in {@code arranged}, and nothing else has one. */
    private static void holds(Flowsheet sheet, UnitSheet arranged) {
        var pieces = new HashSet<String>();
        for (var unit : sheet.units()) pieces.add(unit.id());
        assertEquals(pieces, arranged.cells().keySet());
    }

    /** {@code tags} stand in one row from left to right. */
    private static void flows(UnitSheet sheet, String... tags) {
        for (int i = 1; i < tags.length; i++) {
            assertEquals(sheet.cell(tags[0]).row(), sheet.cell(tags[i]).row(), tags[i]);
            assertTrue(sheet.cell(tags[i]).column() > sheet.cell(tags[i - 1]).column(), tags[i]);
        }
    }

    /** {@code tags} stand in one row from right to left. */
    private static void returns(UnitSheet sheet, String... tags) {
        flows(sheet, List.of(tags).reversed().toArray(String[]::new));
    }

    /** The two strippers read alike: what goes to the column over what comes back from it. */
    @Test
    void theStrippersReadAsTheirFlow() {
        var amine = UnitSheet.treating();
        holds(TreatingUnitSheets.treating(HydroSizing.CATALOG), amine);
        flows(amine, "D-601", "E-601");
        assertTrue(amine.cell("T-601").column() > amine.cell("E-601").column());
        flows(amine, "A-601", "M-601", "D-602", "S-601", "P-603");
        // A pump for each absorber, one over the other.
        for (var pump : List.of("P-602", "P-603", "P-604")) assertEquals(amine.cell("P-603").column(), amine.cell(pump).column());
        var water = UnitSheet.sourWater();
        holds(SourWaterUnitSheets.stripping(HydroSizing.CATALOG), water);
        flows(water, "D-701", "P-701", "E-701");
        assertTrue(water.cell("T-701").column() > water.cell("E-701").column());
        flows(water, "A-701", "D-702", "S-701", "P-702");
    }

    /** A station's tiles take their pieces' cells; a piece with no cell of its own takes none. */
    @Test
    void aStationsTilesTakeTheirCells() {
        var sheet = UnitSheet.sourWater();
        var pump = new BlockPos(4, 1, 7);
        assertEquals(Map.of(YardKit.key(pump), sheet.cell("P-702").place()), sheet.places(Map.of("P-702", pump, "C-701", new BlockPos(0, 9, 0))));
    }

    @Test
    void theHydrogenUnitIsOneRow() {
        var sheet = UnitSheet.hydrogen();
        holds(HydrogenUnitSheets.hydrogen(HydroSizing.CATALOG), sheet);
        flows(sheet, "M-801", "X-801", "S-801");
    }

    @Test
    void theDieselUnitReadsAsItsFlow() {
        var sheet = UnitSheet.diesel();
        holds(HydroUnitSheets.diesel(HydroSizing.CATALOG, HydroUnitSheets.DIESEL, 0, HydroUnit.MAKEUP_FLOW), sheet);
        var train = List.of("P-301", "E-301", "H-301", "R-301", "E-302", "M-301", "A-301", "D-301");
        for (int i = 0; i < train.size(); i++) assertEquals(new UnitSheet.Cell(i, 2), sheet.cell(train.get(i)));
        // The gas comes back from right to left above it.
        var loop = List.of("T-302", "S-301", "K-301", "M-302", "S-302");
        for (int i = 1; i < loop.size(); i++) assertTrue(sheet.cell(loop.get(i)).column() < sheet.cell(loop.get(i - 1)).column());
        for (var tag : loop) assertTrue(sheet.cell(tag).row() < 2, tag);
        assertTrue(sheet.cells().values().stream().allMatch(c -> c.column() <= sheet.cell("T-301").column()), "its products leave at the right edge");
        assertThrows(IllegalArgumentException.class, () -> new UnitSheet.Cell(UnitSheet.COLUMNS, 0));
    }

    /** The two reactors in series; the product section under them, its two columns side by side. */
    @Test
    void theResidueUnitReadsAsItsFlow() {
        var sheet = UnitSheet.residue();
        holds(HydroUnitSheets.residue(HydroSizing.CATALOG, HydroUnitSheets.RESIDUE, 0, HydroResidueUnit.REACTOR_INLET, HydroResidueUnit.MAKEUP_FLOW), sheet);
        flows(sheet, "P-401", "E-401", "H-401", "R-401", "R-402", "E-402", "D-401", "M-401", "A-401", "D-402", "V-402");
        flows(sheet, "K-402", "A-403", "K-403", "A-404", "K-404", "A-405", "M-402");
        flows(sheet, "V-405", "M-404");
        flows(sheet, "T-402", "T-403");
        flows(sheet, "D-405", "P-402", "H-402");
        returns(sheet, "T-401", "S-401", "K-401", "M-402");
    }

    /** The treating stage over the cracking stage, one gas loop over both, T-501 at the right edge. */
    @Test
    void theCrackerReadsAsItsFlow() {
        var sheet = UnitSheet.cracker();
        holds(HydroCrackerSheet.sheet(HydroSizing.CATALOG, HydroUnitSheets.GAS_OIL, 0, HydroCrackerUnit.MAKEUP_FLOW), sheet);
        flows(sheet, "P-501", "E-501", "H-501", "R-501", "E-504", "M-501", "A-501", "D-501");
        flows(sheet, "P-502", "H-502", "R-502", "E-502", "D-504");
        returns(sheet, "T-502", "S-501", "M-502");
        returns(sheet, "K-501", "S-502");
        assertTrue(sheet.cells().values().stream().allMatch(c -> c.column() <= sheet.cell("T-501").column()), "its products leave at the right edge");
    }
}
