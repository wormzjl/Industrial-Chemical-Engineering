package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The adsorbent and adsorption process records read as written, and a value outside its range is refused naming its field. */
class AdsorbentJsonTest {
    static final String ADSORBENT = """
            {"schema_version": 1, "id": "test_carbon", "revision": "test_carbon-r2", "source": "A test.",
             "bulk_density_kg_per_m3": 482, "pellet_density_kg_per_m3": 850, "bed_void": 0.433, "pellet_void": 0.61,
             "pellet_diameter_m": 0.0023, "heat_capacity_j_per_kg_k": 1046,
             "gases": {
               "Hydrogen": {"sites": [[19.1, 0, 1.9e-05, 1170, 1, 0], [0.873, 0, 4.98e-06, 1901.46, 1, 0]], "heat_j_per_mol": 12049.9, "rate_per_s": 0.7},
               "Argon": {"sites": [[0, 0, 0, 0, 1, 0]], "heat_j_per_mol": 0, "rate_per_s": 0}}}""";
    static final String PROCESS = """
            {"schema_version": 1, "id": "test_process", "revision": "test_process-r1", "source": "A test.",
             "product": "Hydrogen", "adsorbent": "test_carbon",
             "trial": {"feed": {"Hydrogen": 0.75, "Argon": 0.25}, "feed_kelvin": 310, "feed_mol_per_s": 226,
               "adsorption_pascal": 2200000, "tail_pascal": 150000, "beds": 4, "equalizations": 2, "adsorption_seconds": 150,
               "purge_ratio": 1.2, "bed_diameter_m": 2.6, "bed_height_m": 5.2}}""";

    private static JsonObject json(String text) { return JsonParser.parseString(text).getAsJsonObject(); }
    /** {@code text} with one edit. */
    static String edited(String text, Consumer<JsonObject> edit) { var o = json(text); edit.accept(o); return o.toString(); }

    private static void adsorbentRefused(String field, Consumer<JsonObject> edit) {
        var failure = assertThrows(IllegalArgumentException.class, () -> AdsorbentJson.adsorbent(json(edited(ADSORBENT, edit))));
        assertTrue(failure.getMessage().startsWith(field + ": "), field + " <- " + failure.getMessage());
    }
    private static void processRefused(String field, Consumer<JsonObject> edit) {
        var failure = assertThrows(IllegalArgumentException.class, () -> AdsorbentJson.process(json(edited(PROCESS, edit))));
        assertTrue(failure.getMessage().startsWith(field + ": "), field + " <- " + failure.getMessage());
    }
    private static JsonObject hydrogen(JsonObject adsorbent) { return adsorbent.getAsJsonObject("gases").getAsJsonObject("Hydrogen"); }

    @Test void anAdsorbentReadsAsWritten() {
        var gases = new LinkedHashMap<String, Adsorbent.Gas>();
        gases.put("Hydrogen", new Adsorbent.Gas(new double[][] {{19.1, 0, .000019, 1170, 1, 0}, {.873, 0, .00000498, 1901.46, 1, 0}}, 12049.9, .7));
        gases.put("Argon", new Adsorbent.Gas(new double[][] {{0, 0, 0, 0, 1, 0}}, 0, 0));
        var read = AdsorbentJson.adsorbent(json(ADSORBENT));
        assertEquals(new Adsorbent("test_carbon", "test_carbon-r2", "A test.", 482, 850, .433, .61, .0023, 1046, gases), read);
        assertEquals(List.of("Hydrogen", "Argon"), List.copyOf(read.gases().keySet()), "the record's order");
    }

    @Test void aGasKeepsItsConstantsToItself() {
        double[][] given = {{1, 0, 2, 0, 1, 0}};
        var gas = new Adsorbent.Gas(given, 1, 1);
        given[0][0] = 9;
        assertEquals(1, gas.sites()[0][0]);
        gas.sites()[0][0] = 9;
        assertEquals(1, gas.sites()[0][0]);
        assertThrows(UnsupportedOperationException.class, () -> AdsorbentJson.adsorbent(json(ADSORBENT)).gases().clear());
    }

    @Test void aProcessReadsAsWritten() {
        var feed = new LinkedHashMap<String, Double>();
        feed.put("Hydrogen", .75); feed.put("Argon", .25);
        var read = AdsorbentJson.process(json(PROCESS));
        assertEquals(new AdsorptionProcess("test_process", "test_process-r1", "A test.", "Hydrogen", "test_carbon",
                new AdsorptionProcess.Trial(feed, 310, 226, 2.2e6, 1.5e5, 4, 2, 150, 1.2, 2.6, 5.2)), read);
        assertEquals(List.of("Hydrogen", "Argon"), List.copyOf(read.trial().feed().keySet()), "the record's order");
    }

    @Test void anAdsorbentOutOfRangeIsRefusedNamingItsField() {
        for (var field : List.of("bulk_density_kg_per_m3", "pellet_density_kg_per_m3", "pellet_diameter_m", "heat_capacity_j_per_kg_k"))
            for (double value : new double[] {0, -1}) adsorbentRefused(field, o -> o.addProperty(field, value));
        for (var field : List.of("bed_void", "pellet_void"))
            for (double value : new double[] {0, 1, -.1, 1.1}) adsorbentRefused(field, o -> o.addProperty(field, value));
        for (var field : List.of("heat_j_per_mol", "rate_per_s")) adsorbentRefused("gases.Hydrogen." + field, o -> hydrogen(o).addProperty(field, -1));
        for (var rows : List.of("[]", "[[1,0,1,0,1,0],[1,0,1,0,1,0],[1,0,1,0,1,0]]")) adsorbentRefused("gases.Hydrogen.sites", o -> hydrogen(o).add("sites", JsonParser.parseString(rows)));
        for (var rows : List.of("[[1,0,1,0,1]]", "[[1,0,1,0,1,0,0]]", "[[1,0,1,0,1,\"x\"]]", "[7]", "[[1,0,1,0,1,1e999]]"))
            adsorbentRefused("gases.Hydrogen.sites[0]", o -> hydrogen(o).add("sites", JsonParser.parseString(rows)));
        adsorbentRefused("gases", o -> o.add("gases", new JsonObject()));
        adsorbentRefused("gases.Hydrogen", o -> o.getAsJsonObject("gases").addProperty("Hydrogen", 1));
        adsorbentRefused("id", o -> o.addProperty("id", "Test Carbon"));
        adsorbentRefused("revision", o -> o.addProperty("revision", "other-r1"));
        adsorbentRefused("revision", o -> o.remove("revision"));
        adsorbentRefused("source", o -> o.remove("source"));
        adsorbentRefused("colour", o -> o.addProperty("colour", "black"));
        adsorbentRefused("gases.Hydrogen.colour", o -> hydrogen(o).addProperty("colour", "none"));
    }

    @Test void aNumberThatIsNotFiniteIsRefused() {
        double[][] site = {{1, 0, 1, 0, 1, 0}};
        for (double value : new double[] {Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new Adsorbent.Gas(site, value, 1));
            assertThrows(IllegalArgumentException.class, () -> new Adsorbent.Gas(site, 1, value));
            assertThrows(IllegalArgumentException.class, () -> new Adsorbent.Gas(new double[][] {{1, 0, value, 0, 1, 0}}, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> new Adsorbent("a", "a-r1", "A test.", value, 1, .5, .5, 1, 1, Map.of("Argon", new Adsorbent.Gas(site, 1, 1))));
        }
    }

    @Test void aProcessOutOfRangeIsRefusedNamingItsField() {
        for (var field : List.of("feed_kelvin", "feed_mol_per_s", "adsorption_pascal", "tail_pascal", "adsorption_seconds", "bed_diameter_m", "bed_height_m"))
            for (double value : new double[] {0, -1}) processRefused("trial." + field, o -> o.getAsJsonObject("trial").addProperty(field, value));
        processRefused("trial.purge_ratio", o -> o.getAsJsonObject("trial").addProperty("purge_ratio", -.1));
        for (double value : new double[] {2.2e6, 3e6}) processRefused("trial.tail_pascal", o -> o.getAsJsonObject("trial").addProperty("tail_pascal", value));
        for (double value : new double[] {1, 2.5}) processRefused("trial.beds", o -> o.getAsJsonObject("trial").addProperty("beds", value));
        processRefused("trial.equalizations", o -> o.getAsJsonObject("trial").addProperty("equalizations", -1));
        processRefused("trial.feed", o -> o.getAsJsonObject("trial").getAsJsonObject("feed").addProperty("Argon", .25 + 1e-8));
        processRefused("trial.feed.Argon", o -> o.getAsJsonObject("trial").getAsJsonObject("feed").addProperty("Argon", 0));
        processRefused("trial.feed.Argon", o -> o.getAsJsonObject("trial").getAsJsonObject("feed").addProperty("Argon", "x"));
        processRefused("trial.colour", o -> o.getAsJsonObject("trial").addProperty("colour", "none"));
        processRefused("product", o -> o.addProperty("product", "Oxygen"));
        processRefused("adsorbent", o -> o.remove("adsorbent"));
        processRefused("trial", o -> o.remove("trial"));
        processRefused("revision", o -> o.addProperty("revision", "test_process"));
    }
}
