package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class CrudeUnitSimulatorSheetTest {
    @Test
    void theExportUsesTheBundledFurnaceConnectionsAndKeepsPhysicalSizingFacts() throws IOException {
        var baseline = read("/flowsheet-baselines/crude_unit.json");
        var original = baseline.copy();
        var example = read("/assets/icheme/flowsheet_examples/crude_unit.json");
        var sizing = baseline.sizing().with(CrudeUnitPlant.CHARGE, SizingFacts.LineFacts.AUTO.lasting(32.0));
        var sized = baseline.with(sizing);

        var exported = CrudeUnitPlant.simulatorSheet(baseline);
        var atSpawn = CrudeUnitPlant.simulatorSheet(sized);

        assertEquals(example, FlowsheetFile.read(FlowsheetFile.write(exported)));
        assertEquals(example.with(sizing), FlowsheetFile.read(FlowsheetFile.write(atSpawn)));
        assertEquals(original, baseline);
    }

    private static Flowsheet read(String resource) throws IOException {
        try (var input = CrudeUnitSimulatorSheetTest.class.getResourceAsStream(resource)) {
            assertNotNull(input, resource);
            return FlowsheetFile.read(input.readAllBytes());
        }
    }
}
