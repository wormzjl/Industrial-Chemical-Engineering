package com.wormzjl.icheme.science.flowsheet;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The sheet's column on a sour water: the column model's reference stripper on a stream's water, with part of its ammonia as ions. */
public final class FlowsheetSourWaterTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
    private static final List<String> AXIS = MODEL.components();
    private static final FlowThermo THERMO = new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
    });
    private static final double NITROGEN = .014007, SULFUR = .032065, CHLORIDE = .035453;

    private static Flowsheet sheet(V3ColumnInput design, double chloride, double ammonium) {
        return sheet(design, chloride, ammonium, 0, 6e5);
    }

    /** {@code design} on its feed at {@code pascal}, with {@code chloride} mol/kg of a strong acid's anion and {@code ammonium} and {@code bisulfide} of its gases as ions. */
    public static Flowsheet sheet(V3ColumnInput design, double chloride, double ammonium, double bisulfide, double pascal) {
        var amounts = new LinkedHashMap<String, Double>();
        double[] flows = design.feedComponentMolarFlowsMolPerSecond();
        for (int c = 0; c < flows.length; c++) if (flows[c] > 0) amounts.put(design.componentBasis().componentId(c), flows[c]);
        amounts.merge("Ammonia", -10 * ammonium, Double::sum);
        amounts.merge("HydrogenSulfide", -10 * bisulfide, Double::sum);
        var stated = new LinkedHashMap<String, Map<String, Double>>();
        if (chloride > 0) stated.put("acid_chloride", Map.of("Water", chloride * CHLORIDE));
        if (ammonium > 0) stated.put("ammonium", Map.of("Water", ammonium * NITROGEN));
        if (bisulfide > 0) stated.put("bisulfide", Map.of("Water", bisulfide * SULFUR));
        var crude = stated.isEmpty() ? null : new Flowsheet.Crude("sour water", Map.of(), new JsonObject(), Map.of(), stated);
        var unit = new Flowsheet.Unit("T", "column", "T", 0, 0, ColumnDoor.from(design, ColumnComponents.Condenser.EXCHANGER));
        var streams = List.of(new Flowsheet.Stream("feed", "feed", null, new Flowsheet.End("T", "feed"), new Flowsheet.Feed(design.feedTemperatureKelvin(), pascal, amounts, List.of(), new JsonObject(), crude)),
                new Flowsheet.Stream("overhead", "overhead", new Flowsheet.End("T", "overhead"), null, null),
                new Flowsheet.Stream("bottoms", "bottoms", new Flowsheet.End("T", "bottoms"), null, null));
        return new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), List.of(unit), streams, FlowsheetSolver.Settings.DEFAULT);
    }

    public static FlowsheetRun run(Flowsheet sheet) {
        var run = FlowsheetRuns.run(sheet, CATALOG, () -> {
        }, null);
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    /** Mol/s of {@code compound} in {@code stream} with its ion. */
    private static double all(FlowStream stream, String compound, String tag, double molarMass) {
        double n = stream.amounts()[AXIS.indexOf(compound)];
        int t = THERMO.tagModel().indexOf(tag);
        return stream.tags() == null || t < 0 ? n : n + stream.tags().total(t) / molarMass;
    }

    private static void closes(FlowsheetRun run) {
        var feed = run.streams().get("feed");
        var gas = run.streams().get("overhead");
        var bottoms = run.streams().get("bottoms");
        assertEquals(all(feed, "Ammonia", "ammonium", NITROGEN), all(gas, "Ammonia", "ammonium", NITROGEN) + all(bottoms, "Ammonia", "ammonium", NITROGEN), 1e-9, "ammonia");
        assertEquals(all(feed, "HydrogenSulfide", "bisulfide", .032065), all(gas, "HydrogenSulfide", "bisulfide", .032065) + all(bottoms, "HydrogenSulfide", "bisulfide", .032065), 1e-9, "hydrogen sulfide");
        assertEquals(run.massIn(), run.massOut(), 1e-9 * run.massIn(), "mass");
        assertEquals(run.heatIn(), run.heatOut(), 1e-6 * run.duties(), "energy");
    }

    /** 135 and 8 mg/kg at 3 MW, as the column model has them; every ion the bottoms hold stands on their water. */
    @Test
    void theSheetsStripperIsTheModels() {
        var design = V3SourWaterTestInputs.reference(3);
        var run = run(sheet(design, 0, 0));
        closes(run);
        var readings = run.reports().get("T").readings();
        assertEquals(135, 1e6 * readings.get("stripped/Ammonia"), 5);
        assertEquals(7.9, 1e6 * readings.get("stripped/HydrogenSulfide"), 1);
        assertTrue(run.streams().get("bottoms").tags().total(THERMO.tagModel().indexOf("ammonium")) > 0, "some of the ammonia ionises");
    }

    /** A third of the ammonia as ammonium beside chloride gives the bottoms of a feed that holds it all as molecules. */
    @Test
    void ionsAreStrippedAsTheirGas() {
        var design = V3SourWaterTestInputs.reference(3);
        var ions = run(sheet(design, .1, .1));
        var molecules = run(sheet(design, .1, 0));
        closes(ions);
        closes(molecules);
        double expected = molecules.reports().get("T").readings().get("stripped/Ammonia");
        assertTrue(expected > .0017, "the chloride keeps 0.1 mol/kg: " + expected);
        assertEquals(expected, ions.reports().get("T").readings().get("stripped/Ammonia"), .01 * expected);
        assertEquals(molecules.reports().get("T").readings().get("feed_temperature"), ions.reports().get("T").readings().get("feed_temperature"), .1);
    }

    /** Live steam into the sump, from the door's own row, in place of the reboiler: the column model's 85 mg/kg, and its water leaves with the bottoms. */
    @Test
    void liveSteamStripsOnTheSheet() {
        var d = V3SourWaterTestInputs.reference(0);
        var design = new V3ColumnInput(d.schemaVersion(), d.packageId(), d.assayId(), d.componentBasis(), d.feedComponentMolarFlowsMolPerSecond(), d.feedTemperatureKelvin(), d.stageCount(), d.feedStageNumber(),
                d.topPressurePascal(), d.stagePressureDropPascal(), d.specifications(), List.of(), List.of(new com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec(d.stageCount() + 1, 77, 406.7)), List.of(), d.columnDiameterMetres()).withChemistry(d.chemistry());
        var run = run(sheet(design, 0, 0));
        closes(run);
        assertEquals(84.8, 1e6 * run.reports().get("T").readings().get("stripped/Ammonia"), 5);
        int water = AXIS.indexOf("Water");
        assertTrue(run.streams().get("bottoms").amounts()[water] > run.streams().get("feed").amounts()[water] + 60);
    }

    /** A condenser at 30 °C is under the point of the salt, about 40 °C for its drier gas at 1.6 bar: the sheet says so with both temperatures, in the player's unit. */
    @Test
    void anOffGasThatSaltsIsAWarningWithItsTemperature() {
        var design = V3SourWaterTestInputs.condensedAt(303.15);
        var sheet = sheet(design, 0, 0);
        var run = run(sheet);
        closes(run);
        var note = run.reports().get("T").notes().stream().filter(n -> n.key().equals("column.salt")).findFirst().orElseThrow();
        assertEquals(303.15, Double.parseDouble(note.arguments().get(0)), .01);
        assertEquals(313, Double.parseDouble(note.arguments().get(1)), 1);
        assertTrue(run(sheet(V3SourWaterTestInputs.reference(3), 0, 0)).reports().get("T").notes().stream().noneMatch(n -> n.key().equals("column.salt")), "none at the reference's own condenser");
    }

    /** A reflux ratio on water trays: the distillate is the condensate that does not go back, water with its ammonia, and every balance closes over it too. */
    @Test
    void aRefluxRatioGivesADistillateOfWater() {
        var sheet = sheet(V3SourWaterTestInputs.reference(3), 0, 0);
        var json = sheet.units().getFirst().params().json().deepCopy();
        json.remove(ColumnDoor.CONDENSATE);
        json.addProperty("reflux", 3);
        var streams = new java.util.ArrayList<>(sheet.streams());
        streams.add(new Flowsheet.Stream("distillate", "distillate", new Flowsheet.End("T", "distillate"), null, null));
        var run = run(new Flowsheet(sheet.basis(), List.of(new Flowsheet.Unit("T", "column", "T", 0, 0, new com.wormzjl.icheme.science.flowsheet.Params(json))), streams, sheet.settings()));
        var distillate = run.streams().get("distillate");
        double water = distillate.amounts()[AXIS.indexOf("Water")], ammonia = all(distillate, "Ammonia", "ammonium", NITROGEN);
        System.out.printf(java.util.Locale.ROOT, "SHEET water distillate %.2f mol/s of water, %.3f of ammonia, bottoms %.1f mg/kg%n", water, ammonia, 1e6 * run.reports().get("T").readings().get("stripped/Ammonia"));
        assertTrue(water > 1 && ammonia > .1);
        double[] out = new double[2];
        for (String id : List.of("overhead", "distillate", "bottoms")) {
            out[0] += all(run.streams().get(id), "Ammonia", "ammonium", NITROGEN);
            out[1] += all(run.streams().get(id), "HydrogenSulfide", "bisulfide", .032065);
        }
        assertEquals(all(run.streams().get("feed"), "Ammonia", "ammonium", NITROGEN), out[0], 1e-9);
        assertEquals(all(run.streams().get("feed"), "HydrogenSulfide", "bisulfide", .032065), out[1], 1e-9);
        assertEquals(run.massIn(), run.massOut(), 1e-9 * run.massIn(), "mass");
        assertEquals(run.heatIn(), run.heatOut(), 1e-6 * run.duties(), "energy");
    }

    /** Water without a gas has nothing to strip, and the sheet says so. */
    @Test
    void aStripperOnWaterAloneSaysWhatIsMissing() {
        var sheet = sheet(V3SourWaterTestInputs.stripper(V3SourWaterTestInputs.moles(0, 0, 0, 0), 95, 10, 1.6, 3, com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER), 0, 0);
        var run = FlowsheetRuns.run(sheet, CATALOG, () -> {
        }, null);
        assertNotEquals(FlowsheetRun.Status.STEADY, run.status());
        assertTrue(run.log().toString().contains(com.wormzjl.icheme.science.plant.column.WaterTrays.NO_GAS), () -> "log " + run.log());
    }
}
