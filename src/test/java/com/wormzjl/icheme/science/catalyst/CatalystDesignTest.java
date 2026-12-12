package com.wormzjl.icheme.science.catalyst;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A catalyst design as a value (batch 2026-12-12-catalyst-records, K2): each range refusal names its field and nothing is
 * repaired; equal designs are equal and read back equal; the {@code texture} field's two readings, and what each does to the
 * pellet; the finished pore volume's floor.
 */
class CatalystDesignTest {
    private static final CatalystCatalog CATALOG = MaterialCatalog.bundled().catalysts();

    private static CatalystDesign design(CatalystDesign.Texture texture) {
        return new CatalystDesign("Test", CatalystDesign.Form.TRILOBE, 1.3e-3, 3, Optional.of("gamma_alumina"), .75e-3, 10e-9, 0,
                List.of(new CatalystDesign.Loading("molybdenum", .18), new CatalystDesign.Loading("nickel", .04)), CatalystDesign.Additives.NONE,
                CatalystDesign.Preparation.STANDARD, Optional.empty(), CatalystDesign.Delivery.OXIDE, texture);
    }
    private static JsonObject json(CatalystDesign design) { return CatalystJson.write(design); }
    private static void refused(Consumer<JsonObject> change, String field) {
        var o = json(design(CatalystDesign.Texture.SUPPORT));
        change.accept(o);
        var e = assertThrows(IllegalArgumentException.class, () -> CatalystJson.design(o, false));
        assertTrue(e.getMessage().startsWith(field), "expected a refusal naming " + field + ", got " + e.getMessage());
    }

    @Test void eachRangeRefusalNamesItsField() {
        refused(o -> o.addProperty("size_metres", .5e-3), "size_metres");
        refused(o -> o.addProperty("size_metres", 7e-3), "size_metres");
        refused(o -> o.addProperty("length_ratio", .5), "length_ratio");
        refused(o -> o.addProperty("pore_volume_m3_per_kg", .1e-3), "pore_volume_m3_per_kg");
        refused(o -> o.addProperty("pore_volume_m3_per_kg", 1.5e-3), "pore_volume_m3_per_kg");
        refused(o -> o.addProperty("pore_diameter_metres", 2e-9), "pore_diameter_metres");
        refused(o -> o.addProperty("pore_diameter_metres", 60e-9), "pore_diameter_metres");
        refused(o -> o.addProperty("macropore_share", .6), "macropore_share");
        refused(o -> o.addProperty("name", ""), "name");
        refused(o -> o.add("phases", JsonParser.parseString("[]")), "phases");
        refused(o -> o.add("phases", JsonParser.parseString("[{\"phase\":\"molybdenum\",\"mass_share\":0.3},{\"phase\":\"nickel\",\"mass_share\":0.15}]")), "phases");
        refused(o -> o.add("phases", JsonParser.parseString("[{\"phase\":\"molybdenum\",\"mass_share\":0.1},{\"phase\":\"molybdenum\",\"mass_share\":0.1}]")), "phases");
        refused(o -> o.add("phases", JsonParser.parseString("[{\"phase\":\"molybdenum\",\"mass_share\":0}]")), "phases[0].mass_share");
        refused(o -> o.addProperty("form", "pyramid"), "form");
        refused(o -> o.addProperty("texture", "polished"), "texture");
        refused(o -> o.addProperty("colour", "blue"), "colour");
        var held = json(design(CatalystDesign.Texture.SUPPORT));
        held.addProperty("size_metres", 7e-3);
        assertThrows(IllegalArgumentException.class, () -> CatalystJson.design(held, false));
        assertEquals(7e-3, held.get("size_metres").getAsDouble(), "a refusal repairs nothing");
    }

    @Test void equalDesignsAreEqualAndReadBackEqual() {
        assertEquals(design(CatalystDesign.Texture.SUPPORT), design(CatalystDesign.Texture.SUPPORT));
        assertEquals(design(CatalystDesign.Texture.SUPPORT).hashCode(), design(CatalystDesign.Texture.SUPPORT).hashCode());
        assertNotEquals(design(CatalystDesign.Texture.SUPPORT), design(CatalystDesign.Texture.FINISHED));
        for (var texture : CatalystDesign.Texture.values()) assertEquals(design(texture), CatalystJson.design(json(design(texture)), false));
        for (var record : CATALOG.designs().values()) assertEquals(record.design(), CatalystJson.design(json(record.design()), false), record.id());
    }

    @Test void theTextureFieldHasTwoReadings() {
        var o = json(design(CatalystDesign.Texture.FINISHED));
        assertEquals("finished", o.get("texture").getAsString());
        o.remove("texture");
        assertEquals(CatalystDesign.Texture.SUPPORT, CatalystJson.design(o, false).texture(), "absent: the support's");
        o.addProperty("texture", "support");
        assertEquals(CatalystDesign.Texture.SUPPORT, CatalystJson.design(o, false).texture());
        o.addProperty("texture", "finished");
        assertEquals(CatalystDesign.Texture.FINISHED, CatalystJson.design(o, false).texture());
        // The support's texture: the oxides (18 % MoO3 at 4.69 g/cm3, 4 % NiO at 6.6) take their volume; the surface stays per kg of support.
        var support = Pellet.of(design(CatalystDesign.Texture.SUPPORT), CATALOG);
        double w = .22, volume = .75e-3 * (1 - w) - .18 / 4690 - .04 / 6600, surface = 4 * .75e-3 / 10e-9 * (1 - w);
        assertEquals(volume, support.poreVolume(), 1e-18);
        assertEquals(surface, support.surface(), 1e-6);
        assertEquals(4 * volume / surface, support.poreDiameter(), 1e-21);
        var finished = Pellet.of(design(CatalystDesign.Texture.FINISHED), CATALOG);
        assertEquals(.75e-3, finished.poreVolume()); assertEquals(10e-9, finished.poreDiameter());
        // Every bundled design prints the finished catalyst's texture (K2, the main thread's decision).
        for (var record : CATALOG.designs().values()) {
            assertEquals(CatalystDesign.Texture.FINISHED, record.design().texture(), record.id());
            assertEquals(record.id() + "-r2", record.revision(), record.id());
        }
    }

    @Test void aSupportWhosePoresTheOxidesFillIsRefused() {
        var d = design(CatalystDesign.Texture.SUPPORT);
        var full = new CatalystDesign(d.name(), d.form(), d.sizeMetres(), d.lengthRatio(), d.support(), .25e-3, d.poreDiameterMetres(), 0,
                List.of(new CatalystDesign.Loading("molybdenum", .3), new CatalystDesign.Loading("nickel", .08)), d.additives(), d.preparation(), d.zeolite(), d.delivery(), d.texture());
        var e = assertThrows(IllegalArgumentException.class, () -> Pellet.of(CatalystDesign.checked(full), CATALOG));
        assertTrue(e.getMessage().startsWith("phases: the finished pore volume"), e.getMessage());
    }
}
