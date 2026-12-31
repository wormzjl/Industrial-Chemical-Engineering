package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.flowsheet.SheetLayout;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The page of a unit's Control station: all the equipment of its process simulator's sheet has a place on it, and no piece and no open end's name stands on another piece. */
final class UnitPageTest {
    private static final Map<String, String> CASES = Map.of("U-300", HydroUnit.CASE, "U-400", HydroResidueUnit.CASE, "U-500", HydroCrackerUnit.CASE, "U-600", TreatingUnit.CASE, "U-700", SourWaterUnit.CASE,
            "U-800", HydrogenUnit.CASE);

    /** The equipment of {@code unit}'s stored sheet at its places on the page, its lines left out. A station has its own tees for the sheet's mixers and splitters. */
    private static Flowsheet onItsPage(String unit) throws Exception {
        var sheet = FlowsheetFile.read(SheetBody.unpack(HydroUnit.simulatorCase(CASES.get(unit))).sheet());
        var places = UnitPages.of(unit).places();
        var units = new ArrayList<Flowsheet.Unit>();
        for (var piece : sheet.units()) {
            if (piece.type().equals("mixer") || piece.type().equals("splitter")) continue;
            var at = places.getOrDefault(piece.id(), places.get(UnitPage.valve(piece.id())));
            assertNotNull(at, unit + " has no place for " + piece.id());
            units.add(new Flowsheet.Unit(piece.id(), piece.type(), piece.name(), at.x(), at.y(), piece.params(), piece.unknown()));
        }
        return new Flowsheet(sheet.basis(), units, List.of(), sheet.settings(), sheet.sizing(), sheet.unknown(), sheet.catalysts());
    }

    @Test
    void nothingStandsOnAnotherPiece() throws Exception {
        for (var unit : CASES.keySet()) {
            var measure = Measure.fixed(5);
            var pieces = new LinkedHashMap<String, Rect>();
            for (var box : SheetLayout.forPlant(onItsPage(unit), measure).boxes()) pieces.put(box.unit().id(), box.rect());
            UnitPages.of(unit).places().forEach((name, at) -> {
                if (!name.startsWith("end ")) return;
                int w = measure.width(UnitPage.label(name.substring(4))) + SheetLayout.PILL_PAD;
                pieces.put(name, new Rect(at.x() - w / 2, at.y() - SheetLayout.PILL_HALF, w, 2 * SheetLayout.PILL_HALF));
            });
            var names = List.copyOf(pieces.keySet());
            for (int i = 0; i < names.size(); i++) for (int j = i + 1; j < names.size(); j++)
                assertFalse(pieces.get(names.get(i)).overlaps(pieces.get(names.get(j))), unit + ": " + names.get(i) + " and " + names.get(j));
        }
    }

    @Test
    void anOpenEndIsNamedAsASentenceWithTheUnitsTagAsItIs() {
        assertEquals("Lean solvent to U-300", UnitPage.label("LEAN SOLVENT TO U-300"));
        assertEquals("Cooling water return", UnitPage.label(UnitPage.water("T-301", false)));
    }
}
