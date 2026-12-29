package com.wormzjl.icheme.runtime.fluid;

import com.google.gson.Gson;
import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.integrity.CorrosionDigest;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A bundled crude's preset carries its contents to a generator (batch 2026-11-16-solute-reaction-system, WP3b): the preset
 * states the assay's contents entry by entry, the edit names the preset by id and the server takes the contents from its own
 * presets, and a generator set from the preset corrodes by the crude's own sulfur.
 */
class PresetContentsTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String PACKAGE = FluidMaterialCatalog.networkPackage(CATALOG);
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final List<String> CRUDES = List.of("icheme:light_crude", "icheme:medium_crude", "icheme:heavy_crude", "icheme:oil_sand_dilbit");
    /** The oil state of the moved results: all liquid. */
    private static final double TEMPERATURE = 300, PRESSURE = 100e5;

    private static FluidPresetCatalog.Preset preset(String id) {
        return FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void aBundledCrudesPresetStatesItsAssaysContentsEntryByEntry() {
        var axis = CATALOG.conservedComponents(PACKAGE);
        for (String crude : CRUDES) {
            var preset = preset(crude);
            var content = CATALOG.assayContent(PACKAGE, crude).orElseThrow().contents();
            assertEquals(CATALOG.tags().size(), preset.contents().size(), crude + ": every tag is named");
            for (int t = 0; t < CATALOG.tags().size(); t++) {
                var row = preset.contents().get(CATALOG.tags().get(t).id());
                assertNotNull(row, crude + " " + CATALOG.tags().get(t).id());
                for (int k = 0; k < axis.size(); k++) {
                    double expected = content[t][k];
                    if (expected == 0) assertFalse(row.containsKey(axis.get(k)), crude + ": a zero entry is left out");
                    else assertEquals(expected, row.get(axis.get(k)), crude + " " + CATALOG.tags().get(t).id() + " " + axis.get(k));
                }
            }
        }
        for (var preset : FluidPresetCatalog.resolve(CATALOG))
            if (!CRUDES.contains(preset.id())) assertEquals(Map.of(), preset.contents(), preset.id() + ": a compound preset or the demo slurry states none");
    }

    @Test
    void controlsAndAPresetWithContentsRoundTripTheirJson() {
        var json = new Gson();
        var preset = preset("icheme:heavy_crude");
        var back = json.fromJson(json.toJson(preset), FluidPresetCatalog.Preset.class);
        assertEquals(preset.contents(), back.contents());
        assertArrayEquals(preset.moleFractions(), back.moleFractions());
        var plain = json.fromJson("{\"id\":\"water\",\"name\":\"Water\",\"moleFractions\":[1.0],\"solids\":{\"volumeFraction\":0.0,\"grades\":[]}}", FluidPresetCatalog.Preset.class);
        assertEquals(Map.of(), plain.contents(), "a preset without the field states none");
        var controls = new FluidNetwork.Controls(300, 2e5, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, .01, 5e5, preset.moleFractions());
        for (String id : Arrays.asList(null, "", "icheme:heavy_crude")) {
            var sent = controls.withContentsOf(id);
            assertEquals(id, json.fromJson(json.toJson(sent), FluidNetwork.Controls.class).contentsOf(), "contentsOf " + id);
        }
        assertThrows(IllegalArgumentException.class, () -> controls.withContentsOf("p".repeat(129)));
    }

    @Test
    void theServerSetsKeepsClearsOrRefusesAGeneratorsContents() {
        var presets = FluidPresetCatalog.resolve(CATALOG);
        var kept = Map.of("sulfur", Map.of("crude_pc05", 1e-3));
        assertSame(kept, FluidNetwork.contentsOf(null, kept, presets), "null keeps the spec's contents");
        assertEquals(Map.of(), FluidNetwork.contentsOf("", kept, presets), "the empty string clears them");
        assertEquals(preset("icheme:oil_sand_dilbit").contents(), FluidNetwork.contentsOf("icheme:oil_sand_dilbit", kept, presets), "an id takes that preset's");
        assertEquals(Map.of(), FluidNetwork.contentsOf("water", kept, presets), "a compound preset's: none");
        assertThrows(IllegalArgumentException.class, () -> FluidNetwork.contentsOf("icheme:no_such_crude", kept, presets), "an unknown id refuses the edit");
    }

    /** The digest of a generator set from {@code preset}'s composition at the moved results' state, with or without its contents. */
    private static CorrosionDigest digest(FluidPresetCatalog.Preset preset, boolean withContents) {
        var spec = new FluidDeviceSpec(1, TEMPERATURE, PRESSURE, preset.moleFractions());
        if (withContents) spec = spec.withContents(preset.contents());
        var device = PhysicalFluidTopology.Device.builder(1, new PhysicalFluidTopology.Position("minecraft:overworld", 0, 64, 0), TopologyCompiler.Kind.GENERATOR,
                PhysicalFluidTopology.Direction.EAST, new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive()).build();
        PassiveNetwork.Reservoir node = spec.initialize(device, MODEL, () -> {});
        var state = node.state();
        assertEquals(0, Arrays.stream(state.vaporAmountsView()).sum(), 1e-9 * Arrays.stream(node.inventory().moles()).sum(), preset.id() + ": all liquid at the state");
        var standard = FluidWorldAuthority.corrosionStandards(CATALOG, MODEL).apply(MODEL.components());
        var v = state.vaporAmountsView();
        var l = state.liquidAmountsView();
        var a = state.aqueousAmountsView();
        var total = new double[v.length];
        for (int c = 0; c < total.length; c++) total[c] = v[c] + l[c] + a[c];
        var tags = node.inventory().tags();
        if (tags == null) return standard.digest(total, state.temperature(), state.pressure(), l, a);
        var axis = MODEL.tagModel();
        double[][] perKg = new double[2][total.length];
        String[] ids = {"sulfur", "acid"};
        for (int i = 0; i < 2; i++) {
            int t = -1;
            for (int k = 0; k < axis.tagCount(); k++) if (axis.tags().get(k).id().equals(ids[i])) t = k;
            var moles = node.inventory().moles();
            for (int c = 0; c < total.length; c++) perKg[i][c] = moles[c] > 0 ? tags.get(t, c) / (moles[c] * axis.molarMassAt(c)) : 0;
        }
        return standard.digest(total, state.temperature(), state.pressure(), l, a, perKg[0], perKg[1], com.wormzjl.icheme.science.aqueous.WaterReader.Ions.NONE);
    }

    /**
     * One case per bundled crude: a generator set from its preset with the preset's contents reads the assay's sulfur target
     * in its digest; without contents it reads the cuts' static sulfur (the old value, printed with the new).
     */
    @Test
    void aGeneratorSetFromACrudesPresetCorrodesByTheCrudesOwnSulfur() {
        for (String crude : CRUDES) {
            var preset = preset(crude);
            var target = com.google.gson.JsonParser.parseString(CATALOG.resources().get("data/icheme/materials/assays/" + crude.substring("icheme:".length()) + ".json"))
                    .getAsJsonObject().getAsJsonObject("content").getAsJsonObject("targets").get("sulfur_mass_percent").getAsDouble();
            var old = digest(preset, false);
            var stated = digest(preset, true);
            System.out.println("WP3B_MOVED " + crude + " at " + TEMPERATURE + " K, " + PRESSURE / 1e5 + " bar: sulfur " + old.sulfur() + " -> " + stated.sulfur()
                    + " wt%, acid " + old.acid() + " -> " + stated.acid() + " mg KOH/g");
            assertTrue(old.oil() && stated.oil(), crude);
            assertEquals(target, stated.sulfur(), 1e-9 * target, crude + ": the assay's sulfur target");
        }
    }
}
