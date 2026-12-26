package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The equipment constructor's column templates (owner request 2026-10-28: "it should allow default templates"): the
 * column calculator's library on its default input, every bundled crude template a column the server accepts, the pot
 * listed but off, the player's own templates after the bundled ones.
 */
class ColumnTemplatesTest {
    @TempDir Path game;

    /** Save as writes a template's conditions, Templates reads them back, and a mixture by mass comes to moles; one the sheet's axis cannot hold stays out of the list. */
    @org.junit.jupiter.api.Test
    void aStreamTemplateKeepsItsConditions() throws Exception {
        var catalog = MaterialCatalog.bundled();
        var network = catalog.presets().network().packageId();
        var fluids = new com.wormzjl.icheme.client.gui.flowsheet.StreamProps.Fluids(com.wormzjl.icheme.science.material.MaterialRuntime.with(catalog, network, () -> com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(catalog, network)), catalog.requirePackage(network), id -> id, network);
        var library = library();
        var json = V3ClientPresets.streamJson("My feed", java.util.Map.of("Water", 2.0), 350, 4, 90);
        library.save(V3ClientPresets.Kind.MIXTURE, "My feed", json);
        library.save(V3ClientPresets.Kind.MIXTURE, "Elsewhere", V3ClientPresets.streamJson("Elsewhere", java.util.Map.of("Unobtainium", 2.0), 350, 4, 90));
        var listed = ColumnTemplates.streams(java.util.List.of(), library.refresh(V3ClientPresets.Kind.MIXTURE), fluids, com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog.Preset::name, V3ClientPresets.Preset::name);
        var mine = listed.stream().filter(s -> s.name().equals("My feed")).findFirst().orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals(350, mine.temperature());
        org.junit.jupiter.api.Assertions.assertEquals(4e5, mine.pressure(), 1e-9);
        org.junit.jupiter.api.Assertions.assertEquals(25, mine.flow(), 1e-9);
        org.junit.jupiter.api.Assertions.assertTrue(listed.stream().noneMatch(s -> s.name().equals("Elsewhere")));
        org.junit.jupiter.api.Assertions.assertTrue(listed.stream().anyMatch(s -> Double.isNaN(s.temperature())), "a bundled mixture with no conditions lists all the same");
    }

    /**
     * The catalog's own mixtures are named in the player's language: each row takes its name from the names function, and every
     * catalog preset of the bundled catalog, the demo slurry too, has its English line under its key.
     */
    @Test
    void theCatalogsStreamTemplatesAreLocalized() throws Exception {
        var catalog = MaterialCatalog.bundled();
        var network = catalog.presets().network().packageId();
        var fluids = new com.wormzjl.icheme.client.gui.flowsheet.StreamProps.Fluids(com.wormzjl.icheme.science.material.MaterialRuntime.with(catalog, network, () -> com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(catalog, network)), catalog.requirePackage(network), id -> id, network);
        var presets = com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog.resolve(catalog);
        var listed = ColumnTemplates.streams(presets, library().refresh(V3ClientPresets.Kind.MIXTURE), fluids, p -> "named " + ColumnTemplates.key(p), V3ClientPresets.Preset::name);
        for (int i = 0; i < presets.size(); i++) assertEquals("named " + ColumnTemplates.key(presets.get(i)), listed.get(i).name());

        com.google.gson.JsonObject english;
        try (var in = getClass().getResourceAsStream("/assets/icheme/lang/en_us.json")) {
            english = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(java.util.Objects.requireNonNull(in), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        }
        var all = new java.util.ArrayList<>(presets);
        all.add(new com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog.Preset("icheme:demo_slurry", "Water slurry", new double[]{1}));
        for (var preset : all) assertTrue(english.has(ColumnTemplates.key(preset)), preset.id() + " has no line " + ColumnTemplates.key(preset));
        assertEquals("gui.icheme.fluid_preset.light_crude", ColumnTemplates.key(new com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog.Preset("icheme:light_crude", "Light crude", new double[]{1})));
        assertEquals("gui.icheme.fluid_preset.water", ColumnTemplates.key(new com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog.Preset("water", "Water", new double[]{1})));
        assertEquals("gui.icheme.fluid_preset.pack.brine", ColumnTemplates.key(new com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog.Preset("pack:brine", "Brine", new double[]{1})));
    }

    /** Delete takes a player's own file and can reach nothing else. */
    @org.junit.jupiter.api.Test
    void deleteTakesAPlayersOwnTemplateAndNothingOutsideItsFolder() throws Exception {
        var library = library();
        var own = library.save(V3ClientPresets.Kind.COLUMN, "Mine", V3ClientPresets.columnJson("Mine", base()));
        var bundled = library.refresh(V3ClientPresets.Kind.COLUMN).entries().size();
        library.delete(V3ClientPresets.Kind.COLUMN, own.getFileName().toString());
        org.junit.jupiter.api.Assertions.assertFalse(java.nio.file.Files.exists(own));
        org.junit.jupiter.api.Assertions.assertEquals(bundled - 1, library.refresh(V3ClientPresets.Kind.COLUMN).entries().size());
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class, () -> library.delete(V3ClientPresets.Kind.COLUMN, "../mixturepreset/x.json"));
    }

    /**
     * An amine column's template names its service (batch 2026-12-25-amine-absorption), and its door takes it with the reflux ratio it
     * had. On the constructor's crude it is listed with its reason. A hydrocarbon column's file names none; an unknown name does not read.
     */
    @org.junit.jupiter.api.Test
    void anAmineColumnsTemplateKeepsItsService() throws Exception {
        var input = com.wormzjl.icheme.science.column.v3.V3AmineTestInputs.regenerator(com.wormzjl.icheme.science.column.v3.V3AmineTestInputs.MEA, 30, .45, 0, 373.15, 16, 3, 2e5, 7.5e6).withColumnDiameter(3);
        String json = V3ClientPresets.columnJson("Regenerator", input);
        assertFalse(V3ClientPresets.columnJson("Mine", base()).contains("service"));
        var template = ((V3ClientPresets.Column) V3ClientPresets.decode(json, V3ClientPresets.Kind.COLUMN)).template();
        assertEquals("AMINE", template.service());
        var set = com.wormzjl.icheme.science.plant.column.Setpoints.of(com.wormzjl.icheme.science.equipment.ColumnOperatingPoint.of(input), com.wormzjl.icheme.science.equipment.ColumnService.AMINE);
        assertEquals(set.feedRate() * 3.6, template.designFeed(), 1e-9, "the design feed as its stream carries it");
        var door = com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.from(base(), com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser.EXCHANGER);
        double ratio = com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.of(door).reflux();
        var loaded = com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.template(door, template);
        var column = com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.of(loaded);
        assertEquals(com.wormzjl.icheme.science.equipment.ColumnService.AMINE, column.service());
        assertEquals(7.5e6, column.reboilerDuty(), 1e-6);
        assertEquals(ratio, loaded.number("reflux"), 0, "the ratio for the way back");
        library().save(V3ClientPresets.Kind.COLUMN, "Regenerator", json);
        var listed = templates().templates().getLast();
        assertEquals("Regenerator", listed.name());
        assertFalse(listed.usable());
        assertEquals("The column is set to amine solvent; its feed holds no amine: add one, or set another service", listed.problem());
        assertThrows(IllegalArgumentException.class, () -> V3ClientPresets.decode(json.replace("AMINE", "BRINE"), V3ClientPresets.Kind.COLUMN));
    }

    /** A template holds a column with a condenser: an absorber has no file to be. */
    @org.junit.jupiter.api.Test
    void anAbsorberIsNoTemplate() {
        var absorber = com.wormzjl.icheme.science.plant.column.AbsorberTestCase.treater().design();
        assertThrows(IllegalArgumentException.class, () -> V3ClientPresets.columnJson("Absorber", absorber));
    }

    private V3ClientPresets library() {
        return new V3ClientPresets(game, n -> getClass().getClassLoader().getResourceAsStream(n));
    }

    private static V3ColumnInput base() {
        var c = MaterialCatalog.bundled();
        return com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(c.presets().column(c.presets().network().defaultColumnPreset()), c);
    }

    private ColumnTemplates.Library templates() {
        return ColumnTemplates.of(library().refresh(V3ClientPresets.Kind.COLUMN), base(), V3ClientPresets.Preset::name);
    }

    @Test
    void everyBundledCrudeTemplateBuildsAColumnAndThePotIsOff() {
        var library = templates();
        assertEquals(0, library.unreadable());
        assertEquals(Set.of("Crude tower (Heavy crude)", "Crude tower (Light crude)", "Crude tower (Medium crude)", "Crude tower (Oil sand dilbit)", "Small crude tower (Medium crude)",
                "Two-tray pot"),
                library.templates().stream().map(ColumnTemplates.Template::name).collect(Collectors.toSet()));
        assertEquals(6, library.templates().size());
        for (var template : library.templates()) {
            assertTrue(template.bundled(), template.name());
            if (template.name().equals("Two-tray pot")) {
                assertFalse(template.usable(), "a pot has no tray between its condenser and reboiler");
                assertTrue(template.problem().contains("tray"), template.problem());
                continue;
            }
            assertTrue(template.usable(), template.name() + ": " + template.problem());
            // As the server makes it: the template's own trays between the condenser and the reboiler, at its own diameter.
            var design = ColumnDesign.of(template.input(), ColumnTemplates.choices(template.input()));
            assertEquals(template.input().stageCount(), design.trays().trays(), template.name());
            assertEquals(template.input().columnDiameterMetres(), design.diameter(), template.name());
            assertEquals(template.input().pumparounds().size(), design.components().pumparoundPumps().size(), template.name() + ": a pump each pumparound");
        }
    }

    /** The constructor's operating point stands at the template's own design feed, on the default input's mixture and temperature. */
    @Test
    void aTemplateBuildsAtItsDesignFeed() {
        for (var template : templates().templates()) {
            double feed = java.util.Arrays.stream(template.input().feedComponentMolarFlowsMolPerSecond()).sum() * 3.6;
            double design = template.name().equals("Two-tray pot") ? 360 : template.name().equals("Crude tower (Heavy crude)") ? 1897.651207174458 : feed;
            assertEquals(design, feed, 1e-9, template.name());
            assertEquals(base().feedTemperatureKelvin(), template.input().feedTemperatureKelvin(), 1e-9, template.name());
        }
    }

    @Test
    void aPlayersOwnTemplateFollowsTheBundledOnes() throws Exception {
        var bundled = templates().templates();
        var own = bundled.stream().filter(t -> t.name().equals("Crude tower (Heavy crude)")).findFirst().orElseThrow();
        var directory = library().directory(V3ClientPresets.Kind.COLUMN);
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("my_column.json"), V3ClientPresets.columnJson("My column", own.input()));
        Files.writeString(directory.resolve("broken.json"), "{");
        var library = templates();
        assertEquals(1, library.unreadable(), "the broken file counted, not listed");
        var last = library.templates().getLast();
        assertEquals("My column", last.name());
        assertFalse(last.bundled());
        assertTrue(last.usable(), last.problem());
        assertEquals(bundled.size() + 1, library.templates().size());
    }
}
