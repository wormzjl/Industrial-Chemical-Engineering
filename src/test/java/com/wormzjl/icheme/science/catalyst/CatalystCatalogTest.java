package com.wormzjl.icheme.science.catalyst;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The catalyst records (batch 2026-12-12-catalyst-records, K1): the bundled supports, phases and designs load and the
 * material catalog holds them; a design naming a missing support or phase, a record with no revision, a value outside the
 * plan's ranges, a zeolite block off a zeolite support and a noble metal with a sulfided pair are refused naming the file and
 * field; a design written and read back is equal.
 */
class CatalystCatalogTest {
    private static final String ROOT = "data/icheme/materials/";
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();

    @Test void theBundledRecordsLoad() {
        var c = CATALOG.catalysts();
        assertEquals(Set.of("gamma_alumina", "silica_alumina", "zeolite_y_alumina"), c.supports().keySet());
        assertEquals(Set.of("molybdenum", "tungsten", "cobalt", "nickel", "platinum", "palladium"), c.phases().keySet());
        assertEquals(Set.of("nickel_molybdenum_1994", "cobalt_molybdenum_1994", "residue_desulfurisation", "nickel_molybdenum_residue", "nickel_molybdenum_phosphorus_diesel"),
                c.designs().keySet());
        var alumina = c.supports().get("gamma_alumina");
        assertEquals(3200, alumina.skeletonDensity()); assertEquals(0, alumina.acidSites()); assertEquals(4.2e18, alumina.monolayerAtomsPerSquareMetre());
        assertTrue(alumina.kernel().isEmpty() && !alumina.zeolite());
        assertEquals(new CatalystSupport.Kernel(1, -.5, 1, 1.35, .2, .29), c.supports().get("zeolite_y_alumina").kernel().orElseThrow());
        assertTrue(c.supports().get("zeolite_y_alumina").zeolite());
        assertEquals(new CatalystSupport.Kernel(1, 1, .37), c.supports().get("silica_alumina").kernel().orElseThrow());
        var mo = c.phases().get("molybdenum");
        assertEquals("MoO3", mo.formula()); assertEquals(.14394, mo.molarMass()); assertEquals(4690, mo.density()); assertEquals(CatalystPhase.Role.BASE, mo.role());
        assertEquals(CatalystPhase.Role.NOBLE, c.phases().get("platinum").role());
        var reference = c.designs().get("nickel_molybdenum_1994");
        assertEquals("nickel_molybdenum_1994-r2", reference.revision());
        var d = reference.design();
        assertEquals(CatalystDesign.Form.TRILOBE, d.form()); assertEquals(1.72e-3, d.sizeMetres()); assertEquals(Optional.of("gamma_alumina"), d.support());
        assertEquals(.52e-3, d.poreVolume()); assertEquals(4000 * .52 / 273 * 1e-9, d.poreDiameterMetres(), "the record holds 4V/S with all its digits (K2)");
        assertEquals(List.of(new CatalystDesign.Loading("molybdenum", .149), new CatalystDesign.Loading("nickel", .031)), d.loadings());
        assertEquals(CatalystDesign.Preparation.STANDARD, d.preparation()); assertEquals(CatalystDesign.Delivery.OXIDE, d.delivery());
        assertEquals(.011, c.designs().get("nickel_molybdenum_phosphorus_diesel").design().additives().phosphorusPentoxide());
    }

    @Test void aDesignWrittenAndReadBackIsEqual() {
        for (var record : CATALOG.catalysts().designs().values()) {
            var written = CatalystJson.write(record.design());
            assertEquals(record.design(), CatalystJson.design(written, false), record.id());
            assertEquals(record.design().hashCode(), CatalystJson.design(JsonParser.parseString(written.toString()).getAsJsonObject(), false).hashCode(), record.id());
        }
        var zeolite = new CatalystDesign("Nickel-tungsten on zeolite Y", CatalystDesign.Form.CYLINDER, 1.6e-3, 3, Optional.of("zeolite_y_alumina"), .5e-3, 9e-9, 0,
                List.of(new CatalystDesign.Loading("tungsten", .22), new CatalystDesign.Loading("nickel", .05)), CatalystDesign.Additives.NONE,
                CatalystDesign.Preparation.CHELATED, Optional.of(new CatalystDesign.Zeolite(.5, 5.5)), CatalystDesign.Delivery.PRESULFIDED);
        assertEquals(zeolite, CatalystJson.design(CatalystJson.write(zeolite), false));
        CatalystCatalog.check(zeolite, CATALOG.catalysts().supports(), CATALOG.catalysts().phases());
    }

    private static Map<String, String> changed(String path, Consumer<JsonObject> edit) {
        var resources = new HashMap<>(CATALOG.resources());
        var json = JsonParser.parseString(resources.get(ROOT + path)).getAsJsonObject(); edit.accept(json);
        resources.put(ROOT + path, json.toString()); return resources;
    }
    private static void refused(Map<String, String> resources, String path, String field) {
        var failure = assertThrows(IllegalArgumentException.class, () -> MaterialCatalog.parse(resources));
        assertTrue(failure.getMessage().contains(ROOT + path + ": " + field), failure.getMessage());
    }

    @Test void anInvalidRecordIsRefusedNamingItsFileAndField() {
        String d = "catalyst_designs/nickel_molybdenum_1994.json", s = "catalyst_supports/gamma_alumina.json", p = "catalyst_phases/molybdenum.json";
        refused(changed(d, o -> o.addProperty("support", "titania")), d, "support: unknown catalyst support titania");
        refused(changed(d, o -> o.getAsJsonArray("phases").get(0).getAsJsonObject().addProperty("phase", "rhenium")), d, "phases[0].phase: unknown catalyst phase rhenium");
        for (var path : List.of(d, s, p)) refused(changed(path, o -> o.remove("revision")), path, "revision: ");
        refused(changed(d, o -> o.addProperty("revision", "other-r1")), d, "revision: ");
        refused(changed(d, o -> o.addProperty("size_metres", 7e-3)), d, "size_metres: ");
        refused(changed(d, o -> o.addProperty("length_ratio", .5)), d, "length_ratio: ");
        refused(changed(d, o -> o.addProperty("pore_volume_m3_per_kg", .1e-3)), d, "pore_volume_m3_per_kg: ");
        refused(changed(d, o -> o.addProperty("pore_diameter_metres", 60e-9)), d, "pore_diameter_metres: ");
        refused(changed(d, o -> o.addProperty("macropore_share", .6)), d, "macropore_share: ");
        refused(changed(d, o -> o.addProperty("form", "star")), d, "form: ");
        refused(changed(d, o -> o.addProperty("colour", "green")), d, "colour: unknown field");
        refused(changed(d, o -> o.getAsJsonArray("phases").get(0).getAsJsonObject().addProperty("mass_share", .39)), d, "phases: the oxides are ");
        refused(changed(d, o -> o.add("zeolite", JsonParser.parseString("{\"share\":0.5,\"silicon_aluminium_ratio\":5}"))), d, "zeolite: only on a zeolite support");
        refused(changed(d, o -> o.getAsJsonArray("phases").get(1).getAsJsonObject().addProperty("phase", "platinum")), d, "phases: a noble metal and a sulfided pair");
        refused(changed(s, o -> o.addProperty("skeleton_density_kg_per_m3", 0)), s, "skeleton_density_kg_per_m3: ");
        refused(changed("catalyst_supports/silica_alumina.json", o -> o.getAsJsonObject("kernel").addProperty("b", -3)), "catalyst_supports/silica_alumina.json", "kernel.b: ");
        refused(changed(p, o -> o.addProperty("role", "binder")), p, "role: ");
        refused(changed(p, o -> o.add("functions", JsonParser.parseString("[]"))), p, "functions: ");
        // A catalytic record's reference catalyst is a design: removing the design refuses the record.
        var gone = new HashMap<>(CATALOG.resources()); gone.remove(ROOT + d);
        var failure = assertThrows(IllegalArgumentException.class, () -> MaterialCatalog.parse(gone));
        assertTrue(failure.getMessage().contains("law.reference_catalyst: unknown catalyst design nickel_molybdenum_1994"), failure.getMessage());
    }
}
