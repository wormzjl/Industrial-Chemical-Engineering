package com.wormzjl.icheme.science.tutorial.cards;

import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * The recording of the card {@code contents} (batch 2026-11-16-solute-reaction-system, WP9 P6), {@code crude_contents.json}:
 * the medium crude's Contents rows as a generator of its preset shows them; the sample crude unit's column run with that
 * crude, its top's acid water pH and carbon steel rate (mm/y) and its bottom's carbon steel rate; the thermal cracking
 * record's lower temperature (K); the kg of sulfur dioxide one kg of the sulfur tag burns to. Written offline by
 * {@code tools/tutorial-recordings/CrudeContents}, held to the model by {@code SampleMaterialsTest}. Read once; no Minecraft type.
 */
public final class CrudeContentsData {
    public static final String PATH = "/assets/icheme/tutorial/recordings/crude_contents.json";

    /** The Contents rows in the page's units: salt mg of sodium chloride per kg, hydrolysable chloride mg/kg, sulfur, asphaltenes, resins wt%, nickel, vanadium mg/kg. */
    public record Contents(double salt, double hydrolysableChloride, double sulfur, double asphaltenes, double resins, double nickel, double vanadium) {
    }

    /** The column's readings: its top's pH and carbon steel rate, its bottom's carbon steel rate, mm/y. */
    public record Column(double topPh, double topRate, double bottomRate) {
    }

    public record Recording(String crude, Contents contents, Column column, double crackingKelvin, double so2PerKgSulfur) {
    }

    private static Recording loaded;

    private CrudeContentsData() {
    }

    public static synchronized Recording load() {
        if (loaded != null) return loaded;
        try (var in = CrudeContentsData.class.getResourceAsStream(PATH)) {
            var root = JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in, PATH), StandardCharsets.UTF_8)).getAsJsonObject();
            var c = root.getAsJsonObject("contents");
            var col = root.getAsJsonObject("column");
            loaded = new Recording(root.get("crude").getAsString(),
                    new Contents(c.get("salt_mg_per_kg").getAsDouble(), c.get("hydrolysable_chloride_mg_per_kg").getAsDouble(), c.get("sulfur_wt_percent").getAsDouble(),
                            c.get("asphaltenes_wt_percent").getAsDouble(), c.get("resins_wt_percent").getAsDouble(), c.get("nickel_mg_per_kg").getAsDouble(),
                            c.get("vanadium_mg_per_kg").getAsDouble()),
                    new Column(col.get("top_ph").getAsDouble(), col.get("top_carbon_steel_mm_per_year").getAsDouble(), col.get("bottom_carbon_steel_mm_per_year").getAsDouble()),
                    root.get("cracking_kelvin").getAsDouble(), root.get("sulfur_dioxide_kg_per_kg_sulfur").getAsDouble());
            return loaded;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
