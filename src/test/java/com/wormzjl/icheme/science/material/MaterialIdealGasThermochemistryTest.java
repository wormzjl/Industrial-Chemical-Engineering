package com.wormzjl.icheme.science.material;

import com.google.gson.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The {@code ideal_gas_thermochemistry} and {@code carbon_thermochemistry} sub-records (CK-0 of batch
 * 2026-11-16-solute-reaction-system): how they are refused, naming the field, and that they are in no identity and move no
 * record's revision.
 */
class MaterialIdealGasThermochemistryTest {
    private static final String ROOT = "data/icheme/materials/";
    private static final String METHANE = "properties/tjl20_methane.json";
    private static final String COKE = "solids/coke.json";
    /** The records' own revisions, which a sub-record leaves alone (it carries its own). */
    private static final Map<String, String> REVISIONS = Map.of(METHANE, "tjl20-methane-spine-r4", COKE, "coke-r1");

    private static JsonObject range(JsonObject block, int k) { return block.getAsJsonArray("ranges").get(k).getAsJsonObject(); }

    @Test void anInvalidBlockRefusesTheCatalog() {
        Map<String, Consumer<JsonObject>> edits = new LinkedHashMap<>();
        edits.put("ranges[1].from_kelvin: a gap", b -> range(b, 1).addProperty("from_kelvin", 1001));
        edits.put("ranges[1].from_kelvin: an overlap", b -> range(b, 1).addProperty("from_kelvin", 999));
        edits.put("ranges[0].from_kelvin: the first range must start at or below 300", b -> range(b, 0).addProperty("from_kelvin", 310));
        edits.put("ranges[0].coefficients: nonfinite", b -> range(b, 0).getAsJsonArray("coefficients").set(2, new JsonPrimitive(new BigDecimal("1e400"))));
        edits.put("ranges[1].coefficients: nine", b -> range(b, 1).getAsJsonArray("coefficients").remove(8));
        edits.put("ranges[0].to_kelvin: required field", b -> range(b, 0).remove("to_kelvin"));
        edits.put("ranges: at least one", b -> b.add("ranges", new JsonArray()));
        edits.put("standard_entropy_j_per_mol_kelvin: ", b -> b.addProperty("standard_entropy_j_per_mol_kelvin", 186.5));
        edits.put("standard_entropy_j_per_mol_kelvin: nonfinite", b -> b.add("standard_entropy_j_per_mol_kelvin", new JsonPrimitive(new BigDecimal("1e400"))));
        edits.put("source: required field", b -> b.remove("source"));
        edits.put("revision: ", b -> b.addProperty("revision", "nasa glenn"));
        for (var e : edits.entrySet()) {
            var error = assertThrows(IllegalArgumentException.class,
                    () -> MaterialCatalog.parse(MaterialCatalogTest.changed(METHANE, o -> e.getValue().accept(o.getAsJsonObject("ideal_gas_thermochemistry")))), e.getKey());
            assertTrue(error.getMessage().contains(METHANE) && error.getMessage().contains("ideal_gas_thermochemistry." + e.getKey()), e.getKey() + ": " + error.getMessage());
        }
        var coke = assertThrows(IllegalArgumentException.class,
                () -> MaterialCatalog.parse(MaterialCatalogTest.changed(COKE, o -> range(o.getAsJsonObject("carbon_thermochemistry"), 2).addProperty("from_kelvin", 2100))));
        assertTrue(coke.getMessage().contains(COKE) && coke.getMessage().contains("carbon_thermochemistry.ranges[2].from_kelvin: a gap"), coke.getMessage());
        // A block needs its record's formation enthalpy.
        var bare = assertThrows(IllegalArgumentException.class, () -> MaterialCatalog.parse(MaterialCatalogTest.changed(METHANE, o -> o.remove("thermochemistry"))));
        assertTrue(bare.getMessage().contains("thermochemistry: required field"), bare.getMessage());
    }

    /** Removing every block or editing one moves no package identity; the records keep their revisions. */
    @Test void theBlocksAreInNoIdentity() {
        var bundled = MaterialCatalog.bundled(); var resources = new HashMap<>(bundled.resources()); int blocks = 0;
        for (var entry : resources.entrySet()) {
            var o = JsonParser.parseString(entry.getValue()).getAsJsonObject();
            boolean removed = o.remove("ideal_gas_thermochemistry") != null | o.remove("carbon_thermochemistry") != null;
            if (removed) { blocks++; entry.setValue(o.toString()); }
        }
        assertEquals(18, blocks, "the seventeen gases and graphite (T4: eight light compounds)");
        // The mechanism's steps (CK-1) rest on the blocks: they leave with them.
        var without = MaterialCatalog.parse(MaterialCatalogTest.withoutKinetic(resources));
        assertTrue(without.idealGasThermo("Methane").isEmpty());
        var edited = MaterialCatalog.parse(MaterialCatalogTest.changed(METHANE, o -> {
            var b = o.getAsJsonObject("ideal_gas_thermochemistry"); b.addProperty("revision", "nasa-glenn-r1-edited");
            for (int k = 0; k < b.getAsJsonArray("ranges").size(); k++) {
                var c = range(b, k).getAsJsonArray("coefficients"); c.set(7, new JsonPrimitive(c.get(7).getAsDouble() + 10));
            }
        }));
        assertEquals(bundled.idealGasThermo("Methane").orElseThrow().enthalpy(1500), edited.idealGasThermo("Methane").orElseThrow().enthalpy(1500), 1e-6,
                "b1 in every range shifts the source's datum only: the enthalpy is the record's formation enthalpy plus H(T) - H(298.15)");
        for (var other : List.of(without, edited)) for (var p : bundled.packages().values()) {
            assertEquals(p.scientificRevision(), other.requirePackage(p.id()).scientificRevision(), p.id());
            assertEquals(bundled.fluidRevision(p.id()), other.fluidRevision(p.id()), p.id());
            assertEquals(bundled.spineRevision(p.id()), other.spineRevision(p.id()), p.id());
            assertEquals(bundled.physicsContent(p.id(), p.components()), other.physicsContent(p.id(), p.components()), p.id());
        }
        for (var e : REVISIONS.entrySet())
            assertEquals(e.getValue(), JsonParser.parseString(bundled.resources().get(ROOT + e.getKey())).getAsJsonObject().get("revision").getAsString(), e.getKey());
    }
}
