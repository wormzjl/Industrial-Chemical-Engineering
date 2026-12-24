package com.wormzjl.icheme.science.flowsheet;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Lamp;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.unit.PurifierUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.purifier.GasPurifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The adsorber set as a gas purifier on a sheet (batch 2026-12-23-test-world-hydroprocessing, PG): a sour recycle of 1,000 mol/s at
 * 45 °C and 145 bar. Each compound, the mass, the contents and the energy close, both outlets leave at one temperature, and
 * Size all takes two beds of the diameter that carries the gas at 0.1 m/s.
 */
final class PurifierUnitTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
    private static final FlowThermo THERMO = new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
    });
    private static final double PRESSURE = 145e5, TEMPERATURE = 318.15;

    /** The gas with a little naphtha, whose default contents hold sulfur. */
    private static Flowsheet sheet(String settings, Map<String, Double> gas) {
        var feed = new Flowsheet.Feed(TEMPERATURE, PRESSURE, gas, List.of(), new JsonObject(), new Flowsheet.Crude("gas", Map.of()));
        return new Flowsheet(new Flowsheet.Basis(NETWORK, "test", MODEL.components()), List.of(new Flowsheet.Unit("X", PurifierUnit.TYPE, "X-101", 0, 0, new Params(JsonParser.parseString(settings).getAsJsonObject()))),
                List.of(new Flowsheet.Stream("gas", "gas", null, new Flowsheet.End("X", PurifierUnit.IN), feed), new Flowsheet.Stream("product", "product", new Flowsheet.End("X", PurifierUnit.PRODUCT), null, null),
                        new Flowsheet.Stream("off", "off", new Flowsheet.End("X", PurifierUnit.OFF_GAS), null, null)), FlowsheetSolver.Settings.DEFAULT);
    }

    private static FlowsheetRun run(Flowsheet sheet) {
        var run = FlowsheetRuns.run(sheet, CATALOG, () -> {
        });
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    @Test
    void theSourGasPartsAndEverythingCloses() {
        var run = run(sheet("{}", Map.of("Hydrogen", 975.0, "HydrogenSulfide", 20.0, "Methane", 4.0, "crude_pc02", 1.0)));
        var gas = run.streams().get("gas");
        var product = run.streams().get("product");
        var off = run.streams().get("off");
        for (int c = 0; c < MODEL.components().size(); c++)
            assertEquals(gas.amountsView()[c], product.amountsView()[c] + off.amountsView()[c], 1e-12 * gas.total(), MODEL.components().get(c));
        assertEquals(gas.mass(), product.mass() + off.mass(), 1e-12 * gas.mass());
        assertEquals(gas.enthalpy(), product.enthalpy() + off.enthalpy(), 1e-9 * (Math.abs(gas.enthalpy()) + Math.abs(off.enthalpy())));
        int sulfur = MODEL.tagModel().indexOf("sulfur");
        assertTrue(gas.tags().total(sulfur) > 0);
        assertEquals(gas.tags().total(sulfur), off.tags().total(sulfur), 1e-15, "what the liquid carries leaves with the off gas");
        assertEquals(product.temperature(), off.temperature(), 1e-4);
        assertEquals(TEMPERATURE, product.temperature(), 2, "the gas is let down by little");
        assertEquals(PRESSURE - GasPurifier.PRESSURE_DROP, product.pressure());
        assertEquals(GasPurifier.OFF_GAS_PRESSURE, off.pressure());
        var read = run.reports().get("X").readings();
        assertEquals(product.temperature(), read.get(PurifierUnit.TEMPERATURE));
        assertEquals(.02, read.get(PurifierUnit.SULFIDE_IN), 1e-12);
        assertEquals(20.7e-6, read.get(PurifierUnit.SULFIDE_OUT), 1e-7);
        assertEquals(9.75, read.get(PurifierUnit.HYDROGEN_LOST), 1e-9);
        assertEquals(off.pressure(), read.get(PurifierUnit.OFF_GAS_PRESSURE));
        assertTrue(run.reports().get("X").notes().isEmpty());
    }

    /** A start: the product's set far under the feed. Hydrogen warms a little as it is let down, and the gas warms as a whole. */
    @Test
    void aGasLetDownFarWarmsAsAWhole() {
        for (double sulfide : new double[]{0, 20}) {
            var run = run(sheet("{\"pressure_mode\":\"set\",\"pressure\":10e5}", Map.of("Hydrogen", 995 - sulfide, "HydrogenSulfide", sulfide)));
            var product = run.streams().get("product");
            var off = run.streams().get("off");
            assertEquals(product.temperature(), off.temperature(), 1e-4);
            assertEquals(320.8, product.temperature(), 1);
            double in = run.streams().get("gas").enthalpy();
            assertEquals(in, product.enthalpy() + off.enthalpy(), 1e-9 * (Math.abs(product.enthalpy()) + Math.abs(off.enthalpy())));
        }
    }

    @Test
    void theSetPressureHoldsAndOneTheGasCannotReachIsNamed() {
        var gas = Map.of("Hydrogen", 975.0);
        var held = run(sheet("{\"pressure_mode\":\"set\",\"pressure\":144e5}", gas));
        assertEquals(144e5, held.streams().get("product").pressure());
        assertTrue(held.reports().get("X").notes().isEmpty());
        // The off gas leaves as the built set gives it: at the feed's pressure there, half a bar over the product's.
        assertEquals(3.5e5, run(sheet("{\"pressure_mode\":\"set\",\"pressure\":3e5}", gas)).streams().get("off").pressure());
        var over = run(sheet("{\"pressure_mode\":\"set\",\"pressure\":146e5}", gas));
        assertEquals(List.of("purifier.pressure"), over.reports().get("X").notes().stream().map(Note::key).toList());
    }

    @Test
    void sizeAllTakesTwoBedsForTheGas() throws Exception {
        var sheet = sheet("{}", Map.of("Hydrogen", 975.0, "HydrogenSulfide", 20.0));
        var all = FlowsheetRuns.sizeAll(sheet, run(sheet), THERMO);
        var unit = all.sized().units().get("X");
        var size = (AdsorberSizing.Size) unit.size();
        // 995 mol/s at 145 bar and 45 °C is 0.197 m³/s; at 1.1 times that and 0.1 m/s a bed is 1.66 m.
        assertEquals(new AdsorberSizing.Size(1.8, AdsorberSizing.BEDS), size);
        assertEquals(Lamp.GREEN, unit.rating().lamp());
        assertEquals(EquipmentShape.Kind.ADSORBER, size.shape().kind());
        var again = FlowsheetFile.read(FlowsheetFile.write(all.sheet()));
        assertEquals(size, again.sizing().unit("X").size());
        assertEquals(SizingFacts.Mode.AUTO, again.sizing().unit("X").mode());
    }
}
