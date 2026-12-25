package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The catalog of adsorbents and adsorption processes: what it reads, and the checks from one record to another. */
class AdsorbentCatalogTest {
    private static final String CARBON = "data/icheme/materials/adsorbents/test_carbon.json", PROCESS = "data/icheme/materials/adsorption_processes/test_process.json";

    private static Map<String, String> inline() {
        return new HashMap<>(Map.of(CARBON, AdsorbentJsonTest.ADSORBENT, PROCESS, AdsorbentJsonTest.PROCESS, "data/icheme/materials/solids/other.json", "not read"));
    }
    private static void refused(String message, Map<String, String> resources) {
        var failure = assertThrows(IllegalArgumentException.class, () -> AdsorbentCatalog.parse(resources));
        assertTrue(failure.getMessage().startsWith(message), failure.getMessage());
    }

    @Test void theTwoKindsAreReadInTheOrderOfTheirIds() {
        var resources = inline();
        // The path's order is not the id's.
        resources.put("data/icheme/materials/adsorbents/a_file.json", AdsorbentJsonTest.ADSORBENT.replace("test_carbon", "z_carbon"));
        resources.put("data/icheme/materials/adsorption_processes/z_file.json", AdsorbentJsonTest.PROCESS.replace("test_process", "a_process"));
        var c = AdsorbentCatalog.parse(resources);
        assertEquals(List.of("test_carbon", "z_carbon"), List.copyOf(c.adsorbents().keySet()));
        assertEquals(List.of("a_process", "test_process"), List.copyOf(c.processes().keySet()));
        assertThrows(UnsupportedOperationException.class, () -> c.adsorbents().clear());
        assertTrue(AdsorbentCatalog.parse(Map.of()).adsorbents().isEmpty());
    }

    @Test void aRecordIsRefusedNamingItsFileAndField() {
        var resources = inline(); resources.put(CARBON, AdsorbentJsonTest.edited(AdsorbentJsonTest.ADSORBENT, o -> o.addProperty("bed_void", 1)));
        refused(CARBON + ": bed_void: ", resources);
        for (var file : List.of(CARBON, PROCESS)) {
            var other = inline(); other.put(file, AdsorbentJsonTest.edited(other.get(file), o -> o.addProperty("schema_version", 2)));
            refused(file + ": schema_version: ", other);
            var twice = inline(); String second = file.replace("test_", "x_"); twice.put(second, twice.get(file));
            refused(second + ": id: duplicate ", twice);
        }
    }

    @Test void aProcessNeedsItsAdsorbentAndAnEntryForEachFeedGas() {
        var gone = inline(); gone.remove(CARBON);
        refused(PROCESS + ": adsorbent: unknown adsorbent test_carbon", gone);
        var bare = inline(); bare.put(CARBON, AdsorbentJsonTest.edited(AdsorbentJsonTest.ADSORBENT, o -> o.getAsJsonObject("gases").remove("Argon")));
        refused(PROCESS + ": trial.feed.Argon: the adsorbent test_carbon has no entry for it", bare);
    }

    @Test void aGasThatIsNoComponentIsRefused() {
        var c = AdsorbentCatalog.parse(inline());
        c.checkComponents(Set.of("Hydrogen", "Argon", "Methane"));
        var failure = assertThrows(IllegalArgumentException.class, () -> c.checkComponents(Set.of("Hydrogen")));
        assertEquals(CARBON + ": gases.Argon: unknown component", failure.getMessage());
    }

    /** The law check's constants and cases, which the bundled records copy. */
    private static JsonObject law() throws IOException {
        return JsonParser.parseString(Files.readString(Path.of("tools/psa-law/adsorbents.json"))).getAsJsonObject();
    }
    private static void sameGas(double[][] sites, double heat, double rate, Adsorbent.Gas gas, String name) {
        assertEquals(new Adsorbent.Gas(sites, heat, rate), gas, name);
    }
    private static double[] row(JsonObject gas, String key) {
        var a = gas.getAsJsonArray(key);
        var row = new double[a.size()];
        for (int m = 0; m < row.length; m++) row[m] = a.get(m).getAsDouble();
        return row;
    }

    @Test void theBundledAdsorbentsHoldTheLawChecksNumbers() throws IOException {
        var c = MaterialCatalog.bundled().adsorbents();
        var names = Map.of("activated_carbon_pcb", "activated_carbon", "zeolite_13x", "zeolite_13x", "carbon_molecular_sieve_ct350", "carbon_molecular_sieve");
        assertEquals(names.keySet(), c.adsorbents().keySet());
        for (var a : c.adsorbents().values()) {
            var law = law().getAsJsonObject("adsorbents").getAsJsonObject(names.get(a.id()));
            assertEquals(law.get("bulkDensity").getAsDouble(), a.bulkDensity(), a.id());
            assertEquals(law.get("pelletDensity").getAsDouble(), a.pelletDensity(), a.id());
            assertEquals(law.get("bedVoid").getAsDouble(), a.bedVoid(), a.id());
            assertEquals(law.get("pelletVoid").getAsDouble(), a.pelletVoid(), a.id());
            assertEquals(law.get("pelletDiameter").getAsDouble(), a.pelletDiameter(), a.id());
            assertEquals(law.get("heatCapacity").getAsDouble(), a.heatCapacity(), a.id());
            var gases = law.getAsJsonObject("gases");
            var held = new HashSet<>(gases.keySet());
            // The sieve holds no argon: the record says so, where the law check has no entry.
            if (a.id().equals("carbon_molecular_sieve_ct350")) {
                assertTrue(held.add("Argon"));
                sameGas(new double[][] {{0, 0, 0, 0, 1, 0}}, 0, 0, a.gases().get("Argon"), a.id() + " Argon");
            }
            assertEquals(held, a.gases().keySet(), a.id());
            for (var id : gases.keySet()) {
                var g = gases.getAsJsonObject(id);
                sameGas(g.has("k2") ? new double[][] {row(g, "k"), row(g, "k2")} : new double[][] {row(g, "k")}, g.get("heat").getAsDouble(), g.get("ldf").getAsDouble(),
                        a.gases().get(id), a.id() + " " + id);
            }
        }
    }

    @Test void theBundledTrialsAreTheLawChecksCases() throws IOException {
        var c = MaterialCatalog.bundled().adsorbents();
        assertEquals(List.of("hydrogen_purification", "nitrogen_from_air", "oxygen_from_air"), List.copyOf(c.processes().keySet()));
        sameTrial(c.processes().get("hydrogen_purification"), "Hydrogen", "activated_carbon_pcb", "h2_carbon", 1.2);
        sameTrial(c.processes().get("oxygen_from_air"), "Oxygen", "zeolite_13x", "o2_13x", 1);
        // Not the case's own ratio, 0.31, which goes with step times of its own.
        sameTrial(c.processes().get("nitrogen_from_air"), "Nitrogen", "carbon_molecular_sieve_ct350", "n2_cms", 1);
    }
    private static void sameTrial(AdsorptionProcess process, String product, String adsorbent, String name, double purge) throws IOException {
        assertEquals(product, process.product()); assertEquals(adsorbent, process.adsorbent());
        var law = law().getAsJsonObject("cases").getAsJsonObject(name);
        var feed = law.getAsJsonObject("feed"); var set = law.getAsJsonObject("set");
        var shares = new LinkedHashMap<String, Double>();
        for (var id : feed.getAsJsonObject("shares").keySet()) shares.put(id, feed.getAsJsonObject("shares").get(id).getAsDouble());
        assertEquals(new AdsorptionProcess.Trial(shares, feed.get("kelvin").getAsDouble(), feed.get("flow").getAsDouble(), set.get("high").getAsDouble(),
                set.get("low").getAsDouble(), set.get("beds").getAsInt(), set.get("equalizations").getAsInt(), set.get("adsorption").getAsDouble(), purge,
                law.get("diameter").getAsDouble(), law.getAsJsonArray("layers").get(0).getAsJsonObject().get("height").getAsDouble()), process.trial(), name);
    }

    @Test void theMaterialCatalogRefusesAGasThatIsNoComponent() {
        String file = "data/icheme/materials/adsorbents/activated_carbon_pcb.json";
        var resources = new HashMap<>(MaterialCatalog.bundled().resources());
        resources.put(file, AdsorbentJsonTest.edited(resources.get(file), o -> o.getAsJsonObject("gases").add("Unobtainium", o.getAsJsonObject("gases").get("Methane"))));
        var failure = assertThrows(IllegalArgumentException.class, () -> MaterialCatalog.parse(resources));
        assertTrue(failure.getMessage().contains(file + ": gases.Unobtainium: unknown component"), failure.getMessage());
    }
}
