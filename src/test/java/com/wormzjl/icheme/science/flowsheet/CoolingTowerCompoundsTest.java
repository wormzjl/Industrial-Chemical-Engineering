package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import com.wormzjl.icheme.science.material.PilotCryogenicTestCatalog;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class CoolingTowerCompoundsTest {
    @Test
    void eitherWaterTowerIncludesDissolvedAirOnAWaterOnlySheet() {
        var catalog = PilotCryogenicTestCatalog.withPilot();
        String network = catalog.presets().network().packageId();
        var compounds = catalog.requirePackage(network).components();
        var air = compounds.stream().filter(id -> id.equals("Nitrogen") || id.equals("Oxygen")).toList();
        assertEquals(2, air.size());
        var basis = new Flowsheet.Basis(network, "", compounds);
        var inlet = new Flowsheet.Stream("warm", "Warm water", null, new Flowsheet.End("T", "in"),
                new Flowsheet.Feed(308.15, 101_325, Map.of("Water", 5.0), List.of()));
        for (String type : List.of(CoolingTowerUnit.INDUCED, CoolingTowerUnit.NATURAL, "cooling_tower")) {
            var tower = new Flowsheet.Unit("T", type, "T", 0, 0, Params.none());
            var sheet = new Flowsheet(basis, List.of(tower), List.of(inlet), FlowsheetSolver.Settings.DEFAULT);
            var actual = SheetCompounds.of(sheet, catalog);
            assertEquals(type.equals("cooling_tower") ? List.of("Nitrogen") : air, actual, type);
            assertFalse(actual.contains("Water"), "Water stays on the separate water axis.");
        }
    }
}
