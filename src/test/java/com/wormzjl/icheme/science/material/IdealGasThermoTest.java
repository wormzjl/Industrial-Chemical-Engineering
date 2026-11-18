package com.wormzjl.icheme.science.material;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.fluid.thermo.HydrocarbonModel;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The ideal-gas thermochemistry to flame temperatures (CK-0 of batch 2026-11-16-solute-reaction-system): the NASA Glenn
 * blocks of the ten species as the catalog exposes them, their heat capacities at 2 000 K, their joints, the agreement with
 * the records' own {@code ideal_gas_cp} fits inside those fits' range, the rule outside the data, and the engine's datum
 * enthalpies at 298.15 K for comparison.
 */
class IdealGasThermoTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String ROOT = "data/icheme/materials/";
    /** Each species by its catalog key, and the record that carries its block. */
    static final Map<String, String> RECORDS = new LinkedHashMap<>();
    static {
        RECORDS.put("Methane", "properties/tjl20_methane.json"); RECORDS.put("Oxygen", "properties/chemsep_oxygen.json");
        RECORDS.put("Nitrogen", "properties/nitrogen.json"); RECORDS.put("CarbonMonoxide", "properties/chemsep_carbon_monoxide.json");
        RECORDS.put("CarbonDioxide", "properties/chemsep_carbon_dioxide.json"); RECORDS.put("Hydrogen", "properties/chemsep_hydrogen.json");
        RECORDS.put("Water", "water/water.json"); RECORDS.put("SulfurDioxide", "properties/chemsep_sulfur_dioxide.json");
        RECORDS.put("HydrogenChloride", "properties/chemsep_hydrogen_chloride.json"); RECORDS.put("icheme:coke", "solids/coke.json");
    }
    /**
     * cp at 2 000 K, J/mol K, within 2 %: the brief's values. Methane's is the source's own (101.44, within 0.5 %): the
     * rigid-rotor table's 94.4 lies 7.5 % below the Gurvich (1991) data the CEA line cites, the conflict MethaneSpineTest and
     * ReferenceSpineTest record, where the spine sides with CEA.
     */
    private static final Map<String, Double> CP_2000 = Map.of("Methane", 101.44, "CarbonMonoxide", 36.3, "CarbonDioxide", 60.4,
            "Hydrogen", 34.3, "Water", 51.2, "Oxygen", 37.7, "Nitrogen", 36.0);

    static IdealGasThermo species(String id) { return CATALOG.idealGasThermo(id).orElseThrow(() -> new AssertionError("no block for " + id)); }

    @Test void theTenSpeciesCarryABlockWithTheirRecordsFormationEnthalpy() {
        for (var e : RECORDS.entrySet()) {
            var o = JsonParser.parseString(CATALOG.resources().get(ROOT + e.getValue())).getAsJsonObject();
            var thermo = species(e.getKey());
            double hf = o.has("thermochemistry") ? o.getAsJsonObject("thermochemistry").get("formation_enthalpy_j_per_mol").getAsDouble() : 0;
            assertEquals(hf, thermo.formationEnthalpy(), e.getKey());
            // The reference point is the first range's polynomial at 298.15 K, also where that range starts at 300 K.
            assertEquals(thermo.block().standardEntropy(), thermo.referenceEntropy(), 1e-8 * thermo.referenceEntropy(), e.getKey());
            if (!thermo.outside(IdealGasThermo.REFERENCE_KELVIN)) {
                assertEquals(hf, thermo.enthalpy(IdealGasThermo.REFERENCE_KELVIN), 1e-9, e.getKey() + ": H(298.15) is the record's formation enthalpy");
                assertEquals(thermo.referenceEntropy(), thermo.entropy(IdealGasThermo.REFERENCE_KELVIN), 1e-9, e.getKey());
            } else {
                // A request at 298.15 K below a 300 K start takes the held cp: the size of the choice, printed.
                double dh = thermo.enthalpy(IdealGasThermo.REFERENCE_KELVIN) - hf, ds = thermo.entropy(IdealGasThermo.REFERENCE_KELVIN) - thermo.referenceEntropy();
                System.out.printf(Locale.ROOT, "CK0_REFERENCE %s: H(298.15) by the held cp less by the polynomial %.4f J/mol; S %.6f J/mol K%n", e.getKey(), dh, ds);
                assertEquals(300, thermo.minimumKelvin(), e.getKey());
                assertTrue(Math.abs(dh) < .1 && Math.abs(ds) < 1e-3, e.getKey() + ": " + dh + ", " + ds);
            }
            assertEquals("nasa-glenn-r1", thermo.block().revision(), e.getKey());
            assertEquals(6000, thermo.maximumKelvin(), e.getKey());
            System.out.printf(Locale.ROOT, "CK0_SPECIES %s: %s; Hf %.1f J/mol; S298 %.4f J/mol K; ranges %s%n", e.getKey(), e.getValue(), hf,
                    thermo.block().standardEntropy(), thermo.block().ranges().stream().map(r -> r.from() + "-" + r.to()).toList());
        }
        assertTrue(CATALOG.idealGasThermo("N-pentane").isEmpty(), "no other species carries one (T4 gave the light compounds theirs)");
    }

    @Test void theHeatCapacitiesAt2000KAreTheSources() {
        for (var e : CP_2000.entrySet()) {
            double cp = species(e.getKey()).cp(2000);
            System.out.printf(Locale.ROOT, "CK0_CP2000 %s %.3f (pinned %.2f)%n", e.getKey(), cp, e.getValue());
            assertEquals(e.getValue(), cp, (e.getKey().equals("Methane") ? .005 : .02) * e.getValue(), e.getKey());
        }
    }

    @Test void theJointsAgree() {
        for (var id : RECORDS.keySet()) for (var j : species(id).joints()) {
            for (int k = 1; k < 7; k += 2)
                assertEquals(j[k], j[k + 1], .005 * Math.max(Math.abs(j[k]), Math.abs(j[k + 1])), id + " at " + j[0] + " K, column " + k);
        }
    }

    /** The records' {@code ideal_gas_cp} fits: within 1 % of the source at 600 K, inside their range; far off at 2 000 K, outside it. */
    @Test void theRecordsFitsAgreeAt600KAndNotAt2000K() {
        for (var e : RECORDS.entrySet()) {
            var o = JsonParser.parseString(CATALOG.resources().get(ROOT + e.getValue())).getAsJsonObject();
            if (!o.has("ideal_gas_cp")) {
                assertTrue(e.getKey().equals("Water") || e.getKey().equals("icheme:coke"), e.getKey() + ": the water model and the solid have no fit");
                continue;
            }
            var fit = o.getAsJsonObject("ideal_gas_cp"); assertEquals("shifted_polynomial_5", fit.get("type").getAsString());
            var c = fit.getAsJsonArray("coefficients"); double ref = fit.get("reference_kelvin").getAsDouble();
            java.util.function.DoubleUnaryOperator poly = t -> { double s = 0; for (int k = c.size() - 1; k >= 0; k--) s = s * (t - ref) + c.get(k).getAsDouble(); return s; };
            var thermo = species(e.getKey());
            System.out.printf(Locale.ROOT, "CK0_FIT %s: 600 K %.3f / %.3f; 2000 K %.3f / %.3f%n", e.getKey(), thermo.cp(600), poly.applyAsDouble(600), thermo.cp(2000), poly.applyAsDouble(2000));
            assertEquals(thermo.cp(600), poly.applyAsDouble(600), .01 * thermo.cp(600), e.getKey() + " at 600 K");
            if (e.getKey().equals("Methane")) assertTrue(Math.abs(poly.applyAsDouble(2000) - thermo.cp(2000)) > thermo.cp(2000), "methane's fit is far outside its range at 2 000 K");
        }
    }

    /** Outside the data the heat capacity is held at the end's value: below sulfur dioxide's 300 K start, and above 6 000 K. */
    @Test void outsideTheDataTheHeatCapacityIsHeld() {
        var so2 = species("SulfurDioxide");
        assertEquals(300, so2.minimumKelvin()); assertTrue(so2.outside(298.15)); assertFalse(so2.outside(300));
        assertEquals(so2.cp(300), so2.cp(298.15), 0); assertEquals(so2.cp(300), so2.cp(250), 0);
        assertEquals(so2.enthalpy(300) - so2.cp(300) * 50, so2.enthalpy(250), 1e-9);
        assertEquals(so2.entropy(300) - so2.cp(300) * Math.log(300 / 250.0), so2.entropy(250), 1e-12);
        var h2 = species("Hydrogen");
        assertTrue(h2.outside(6500)); assertEquals(h2.cp(6000), h2.cp(6500), 0);
        assertEquals(h2.enthalpy(6000) + h2.cp(6000) * 500, h2.enthalpy(6500), 1e-6);
        // Continuous at the data's ends, in value and slope.
        assertEquals(so2.enthalpy(300), so2.enthalpy(300 - 1e-7), 1e-4);
        assertThrows(IllegalArgumentException.class, () -> so2.cp(0));
    }

    /**
     * The engine's datum enthalpies of the nine gases at 298.15 K, J/mol, printed beside the records' formation enthalpies:
     * the eight compounds' ideal gas on the refinery package's model (the network's sensible datum); the water, which that
     * list does not carry in its cubic, by its water model's ideal-gas steam ({@code SteamIdealGas}, the Shomate integral
     * on the steam's own datum, the one {@code WaterDatum} sets the liquid against).
     */
    @Test void theEngineDatumEnthalpiesAt298K() {
        var model = new HydrocarbonModel(CATALOG, "icheme:refinery");
        System.out.println("CK0_DATUM refinery spine: " + model.spine().isPresent());
        assertFalse(model.wet(), "the refinery list carries its water outside the cubic");
        for (var id : RECORDS.keySet()) {
            if (id.equals("icheme:coke")) continue;
            int i = model.components().indexOf(id);
            assertTrue(i >= 0 || id.equals("Water"), id);
            double h = i >= 0 ? model.idealGasEnthalpy(i, IdealGasThermo.REFERENCE_KELVIN)
                    : com.wormzjl.icheme.science.thermo.water.SteamIdealGas.enthalpy(WaterRecords.constants(CATALOG.requirePackage("icheme:refinery").water()), IdealGasThermo.REFERENCE_KELVIN);
            System.out.printf(Locale.ROOT, "CK0_DATUM %s: engine %.6f J/mol at 298.15 K; record Hf %.1f%n", id, h, species(id).formationEnthalpy());
            assertTrue(Double.isFinite(h), id);
        }
    }
}
