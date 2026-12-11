import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The bundled example "Crude unit (CDU)" (batch 2026-11-24-test-world-desalter): the column test world's crude unit as the
 * process simulator sizes it ({@link CrudeUnitPlant#sized}: the preheat train, the startup heater, the desalter with its wash
 * water, the column and its members), written before Size all as a sheet file with separate furnace ports and drawn
 * convection-to-radiant crossovers. The player sizes this sheet.
 * Prints the sizing lines (the log); "-write" writes assets/icheme/flowsheet_examples/crude_unit.json.
 * Usage, from the worktree root: ./gradlew --offline --init-script tools/crude-unit-sample/record.init.gradle recordCrudeUnitSample -Pwrite
 */
public final class CrudeUnitSample {
    public static final String PATH = "src/main/resources/assets/icheme/flowsheet_examples/crude_unit.json";

    public static void main(String[] args) throws Exception {
        var root = Path.of(args.length > 0 ? args[0] : ".");
        boolean write = false;
        for (int i = 1; i < args.length; i++) if (args[i].equals("-write")) write = true;
        var catalog = MaterialCatalog.bundled();
        // The example as it stands before this run writes it: its column's steam, bottoms and heater, for the review's moved numbers.
        var bundled = com.wormzjl.icheme.science.flowsheet.FlowsheetFile.read(Files.readAllBytes(root.resolve(PATH)));
        var before = com.wormzjl.icheme.science.material.MaterialRuntime.with(catalog, bundled.basis().packageId(),
                () -> com.wormzjl.icheme.science.flowsheet.FlowsheetEngine.run(bundled, catalog, () -> {
                }, null, com.wormzjl.icheme.science.flowsheet.FlowsheetSolver.Progress.NONE));
        var tower = before.reports().get("T-101");
        System.out.println("bundled before: status=" + before.status() + " bottoms_K=" + before.streams().get(CrudeUnitPlant.BOTTOMS).temperature()
                + " steam_K=" + before.streams().get("STEAM").temperature() + " condenser_W=" + tower.readings().get("condenser")
                + " H-101 duty_W=" + new com.wormzjl.icheme.client.gui.flowsheet.SheetResults(bundled, before).reading(CrudeUnitPlant.HEATER, "duty"));
        var plant = CrudeUnitPlant.sized(catalog);
        byte[] sheet = plant.sheetFile();
        System.out.println("sized: desalter " + plant.desalter().diameter() + " x " + plant.desalter().tangentLength() + " m, wash pump " + plant.washPump().diameter()
                + " m, startup heater " + plant.startupHeater().kind() + " " + plant.startupHeater().diameter() + " x " + plant.startupHeater().tangentLength() + " m, sheet " + sheet.length + " bytes");
        if (write) {
            var out = root.resolve(PATH);
            Files.write(out, sheet);
            System.out.println("wrote " + out);
        }
    }
}
