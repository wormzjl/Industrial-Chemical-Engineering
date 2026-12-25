package com.wormzjl.icheme.science.adsorption;

import java.util.HashMap;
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
}
