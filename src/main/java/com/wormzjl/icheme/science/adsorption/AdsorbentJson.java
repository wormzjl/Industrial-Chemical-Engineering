package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.wormzjl.icheme.science.material.JsonFields;
import java.util.LinkedHashMap;
import java.util.Set;

/**
 * The reader of the adsorbent and adsorption process records (batch 2026-12-25-pressure-swing-adsorption, A2). Every key is
 * read by name, an unknown key is refused, and a refusal names the field.
 */
public final class AdsorbentJson {
    private AdsorbentJson() {}

    /** A record id: lower case, digits and underscores, at most 64 characters. */
    public static final String ID_PATTERN = "[a-z][a-z0-9_]{0,63}";

    /** An adsorbent record. */
    public static Adsorbent adsorbent(JsonObject o) {
        keys(o, "schema_version", "id", "revision", "source", "bulk_density_kg_per_m3", "pellet_density_kg_per_m3", "bed_void", "pellet_void",
                "pellet_diameter_m", "heat_capacity_j_per_kg_k", "gases");
        var gases = new LinkedHashMap<String, Adsorbent.Gas>();
        var entries = JsonFields.object(o, "gases");
        for (var id : entries.keySet()) {
            try { gases.put(id, gas(JsonFields.object(entries, id))); }
            catch (RuntimeException invalid) { throw within("gases." + id, id, invalid); }
        }
        return new Adsorbent(JsonFields.text(o, "id"), JsonFields.text(o, "revision"), JsonFields.text(o, "source"),
                JsonFields.number(o, "bulk_density_kg_per_m3"), JsonFields.number(o, "pellet_density_kg_per_m3"), JsonFields.number(o, "bed_void"),
                JsonFields.number(o, "pellet_void"), JsonFields.number(o, "pellet_diameter_m"), JsonFields.number(o, "heat_capacity_j_per_kg_k"), gases);
    }

    private static Adsorbent.Gas gas(JsonObject o) {
        keys(o, "sites", "heat_j_per_mol", "rate_per_s");
        var rows = JsonFields.array(o, "sites");
        var sites = new double[rows.size()][];
        for (int s = 0; s < sites.length; s++) {
            String field = "sites[" + s + "]";
            if (!(rows.get(s) instanceof JsonArray row)) throw new IllegalArgumentException(field + ": expected an array");
            sites[s] = new double[row.size()];
            for (int m = 0; m < sites[s].length; m++) {
                if (!(row.get(m) instanceof JsonPrimitive p) || !p.isNumber()) throw new IllegalArgumentException(field + ": expected numbers");
                sites[s][m] = p.getAsDouble();
            }
        }
        return new Adsorbent.Gas(sites, JsonFields.number(o, "heat_j_per_mol"), JsonFields.number(o, "rate_per_s"));
    }

    /** An adsorption process record. */
    public static AdsorptionProcess process(JsonObject o) {
        keys(o, "schema_version", "id", "revision", "source", "product", "adsorbent", "trial");
        var trial = JsonFields.object(o, "trial");
        AdsorptionProcess.Trial read;
        try { read = trial(trial); }
        catch (RuntimeException invalid) { throw within("trial", null, invalid); }
        return new AdsorptionProcess(JsonFields.text(o, "id"), JsonFields.text(o, "revision"), JsonFields.text(o, "source"),
                JsonFields.text(o, "product"), JsonFields.text(o, "adsorbent"), read);
    }

    private static AdsorptionProcess.Trial trial(JsonObject o) {
        keys(o, "feed", "feed_kelvin", "feed_mol_per_s", "adsorption_pascal", "tail_pascal", "beds", "equalizations", "adsorption_seconds",
                "purge_ratio", "bed_diameter_m", "bed_height_m");
        var feed = new LinkedHashMap<String, Double>();
        var shares = JsonFields.object(o, "feed");
        for (var id : shares.keySet()) {
            try { feed.put(id, JsonFields.number(shares, id)); }
            catch (RuntimeException invalid) { throw within("feed." + id, id, invalid); }
        }
        return new AdsorptionProcess.Trial(feed, JsonFields.number(o, "feed_kelvin"), JsonFields.number(o, "feed_mol_per_s"),
                JsonFields.number(o, "adsorption_pascal"), JsonFields.number(o, "tail_pascal"), JsonFields.integer(o, "beds"),
                JsonFields.integer(o, "equalizations"), JsonFields.number(o, "adsorption_seconds"), JsonFields.number(o, "purge_ratio"),
                JsonFields.number(o, "bed_diameter_m"), JsonFields.number(o, "bed_height_m"));
    }

    // ---------------- shared checks ----------------

    /** A record's id, revision ({@code <id>-r<n>}) and source; a refusal names the field. */
    static void record(String id, String revision, String source) {
        if (id == null || !id.matches(ID_PATTERN)) throw new IllegalArgumentException("id: expected " + ID_PATTERN + ", got " + id);
        if (revision == null || !revision.matches(id + "-r[1-9][0-9]*")) throw new IllegalArgumentException("revision: expected " + id + "-r<n>, got " + revision);
        if (source == null || source.isBlank()) throw new IllegalArgumentException("source: required");
    }
    static void positive(String field, double value) {
        if (!(value > 0) || Double.isInfinite(value)) throw new IllegalArgumentException(field + ": above 0 and finite, got " + value);
    }
    static void notNegative(String field, double value) {
        if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException(field + ": not below 0 and finite, got " + value);
    }
    private static void keys(JsonObject o, String... allowed) {
        var set = Set.of(allowed);
        for (var key : o.keySet()) if (!set.contains(key)) throw new IllegalArgumentException(key + ": unknown field");
    }
    /** {@code invalid} with the field it lies in: {@code outer.field: ...}, or {@code outer: ...} where the message names {@code own}. */
    private static IllegalArgumentException within(String outer, String own, RuntimeException invalid) {
        String m = invalid.getMessage();
        return new IllegalArgumentException(own != null && m.startsWith(own + ":") ? outer + m.substring(own.length()) : outer + "." + m, invalid);
    }
}
