package com.wormzjl.icheme.science.material;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The amines and their bound-gas compounds over the bundled material resources, until package K1 of batch
 * 2026-12-25-amine-absorption brings their records to the main data: the measured records of
 * {@code tools/amine-absorption/records} (the anchored amines, the bound compounds of candidate H and its pair library), the
 * library put before the crude method's own, and the package {@code icheme:amine_test}, which extends the refinery's list.
 * The records are laid as {@code tools/amine-absorption/probe/AmineProbe.java} lays them.
 */
public final class AmineTestCatalog {
    public static final String PACKAGE_ID = "icheme:amine_test";
    private static final Path RECORDS = Path.of("tools/amine-absorption/records");
    private static final MaterialCatalog CATALOG = load();

    private AmineTestCatalog() {}

    /** The bundled catalog with the amine records added. */
    public static MaterialCatalog catalog() { return CATALOG; }

    /** The catalog with the test package reduced to {@code components}, which its method keeps in the package's order. */
    public static MaterialCatalog view(List<String> components) { return CATALOG.restrict(PACKAGE_ID, components); }

    private static MaterialCatalog load() {
        try {
            var resources = new LinkedHashMap<>(MaterialCatalog.bundled().resources());
            var ids = new ArrayList<String>();
            overlay(resources, RECORDS.resolve("amines-anchored"), ids);
            overlay(resources, RECORDS.resolve("bound-H"), ids);
            String library = Files.readString(RECORDS.resolve("pairs/H.json"));
            JsonObject method = JsonParser.parseString(resources.get("data/icheme/materials/methods/crude_pr78.json")).getAsJsonObject();
            method.addProperty("id", PACKAGE_ID);
            var libraries = new JsonArray();
            libraries.add(JsonParser.parseString(library).getAsJsonObject().get("id").getAsString());
            libraries.addAll(method.getAsJsonArray("interactions"));
            method.add("interactions", libraries);
            resources.put("data/icheme/materials/interactions/amine_test.json", library);
            resources.put("data/icheme/materials/methods/amine_test.json", method.toString());
            resources.put("data/icheme/materials/packages/amine_test.json", "{\"schema_version\":1,\"id\":\"" + PACKAGE_ID
                    + "\",\"revision\":\"r1\",\"method\":\"" + PACKAGE_ID + "\",\"extends\":\"icheme:refinery\",\"components\":["
                    + String.join(",", ids) + "]}");
            return MaterialCatalog.parse(resources);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    private static void overlay(Map<String, String> resources, Path folder, List<String> ids) throws IOException {
        for (String kind : List.of("components", "properties")) {
            try (var files = Files.list(folder.resolve(kind))) {
                for (Path file : files.sorted().toList()) {
                    String text = Files.readString(file);
                    if (resources.put("data/icheme/materials/" + kind + "/" + file.getFileName(), text) != null)
                        throw new IllegalStateException("The overlay replaces a bundled record: " + file);
                    if (kind.equals("components")) ids.add('"' + JsonParser.parseString(text).getAsJsonObject().get("id").getAsString() + '"');
                }
            }
        }
    }
}
