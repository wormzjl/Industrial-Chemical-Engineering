package com.wormzjl.icheme.science.catalyst;

import com.google.gson.JsonParser;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * The catalyst records (batch 2026-12-12-catalyst-records, K1): supports, phases and designs (kinds
 * {@code catalyst_supports}, {@code catalyst_phases}, {@code catalyst_designs}), read apart from the thermodynamic catalog,
 * whose records they name nothing of. Each record declares its own {@code revision}; none is in a package identity.
 * {@link #parse} refuses a design naming a missing support or phase, a zeolite block on a support that holds none, and a
 * noble metal with a sulfided pair (composition plan 5).
 */
public final class CatalystCatalog {
    /** A design record: its id, revision and source, and its value. */
    public record DesignRecord(String id, String revision, String source, CatalystDesign design) {
        public DesignRecord {
            CatalystJson.record(id, revision, source);
            Objects.requireNonNull(design);
        }
    }

    public static final CatalystCatalog EMPTY = new CatalystCatalog(Map.of(), Map.of(), Map.of());
    private final Map<String, CatalystSupport> supports;
    private final Map<String, CatalystPhase> phases;
    private final Map<String, DesignRecord> designs;

    private CatalystCatalog(Map<String, CatalystSupport> supports, Map<String, CatalystPhase> phases, Map<String, DesignRecord> designs) {
        this.supports = Map.copyOf(supports); this.phases = Map.copyOf(phases); this.designs = Map.copyOf(designs);
    }

    public Map<String, CatalystSupport> supports() { return supports; }
    public Map<String, CatalystPhase> phases() { return phases; }
    public Map<String, DesignRecord> designs() { return designs; }

    /**
     * The records among {@code resources} (path to JSON text) under {@code /materials/catalyst_supports/},
     * {@code /materials/catalyst_phases/} and {@code /materials/catalyst_designs/}; a refusal names the file and the field.
     */
    public static CatalystCatalog parse(Map<String, String> resources) {
        var supports = new TreeMap<String, CatalystSupport>();
        var phases = new TreeMap<String, CatalystPhase>();
        var designs = new TreeMap<String, DesignRecord>();
        var designFiles = new TreeMap<String, String>();
        for (var entry : new TreeMap<>(resources).entrySet()) {
            String path = entry.getKey();
            boolean support = path.contains("/materials/catalyst_supports/"), phase = path.contains("/materials/catalyst_phases/"), design = path.contains("/materials/catalyst_designs/");
            if (!support && !phase && !design) continue;
            try {
                var o = JsonParser.parseString(entry.getValue()).getAsJsonObject();
                if (!o.has("schema_version") || o.get("schema_version").getAsDouble() != 1) throw new IllegalArgumentException("schema_version: must be 1");
                if (support) {
                    var s = CatalystJson.support(o);
                    if (supports.putIfAbsent(s.id(), s) != null) throw new IllegalArgumentException("id: duplicate support " + s.id());
                } else if (phase) {
                    var p = CatalystJson.phase(o);
                    if (phases.putIfAbsent(p.id(), p) != null) throw new IllegalArgumentException("id: duplicate phase " + p.id());
                } else {
                    var d = new DesignRecord(text(o, "id"), text(o, "revision"), text(o, "source"), CatalystJson.design(o, true));
                    if (designs.putIfAbsent(d.id(), d) != null) throw new IllegalArgumentException("id: duplicate design " + d.id());
                    designFiles.put(d.id(), path);
                }
            } catch (RuntimeException invalid) { throw new IllegalArgumentException(path + ": " + invalid.getMessage(), invalid); }
        }
        for (var d : designs.values()) {
            try { check(d.design(), supports, phases); }
            catch (RuntimeException invalid) { throw new IllegalArgumentException(designFiles.get(d.id()) + ": " + invalid.getMessage(), invalid); }
        }
        return new CatalystCatalog(supports, phases, designs);
    }

    /** {@code design} against the records: its support and phases exist, a zeolite block sits on a zeolite support, no noble metal with a pair. */
    public static void check(CatalystDesign design, Map<String, CatalystSupport> supports, Map<String, CatalystPhase> phases) {
        if (design.support().isPresent()) {
            var s = supports.get(design.support().get());
            if (s == null) throw new IllegalArgumentException("support: unknown catalyst support " + design.support().get());
            if (design.zeolite().isPresent() != s.zeolite()) throw new IllegalArgumentException("zeolite: " + (s.zeolite() ? "the support " + s.id() + " needs its zeolite block" : "only on a zeolite support"));
        }
        boolean noble = false, sulfided = false;
        for (int k = 0; k < design.loadings().size(); k++) {
            var p = phases.get(design.loadings().get(k).phase());
            if (p == null) throw new IllegalArgumentException("phases[" + k + "].phase: unknown catalyst phase " + design.loadings().get(k).phase());
            if (p.role() == CatalystPhase.Role.NOBLE) noble = true; else sulfided = true;
        }
        if (noble && sulfided) throw new IllegalArgumentException("phases: a noble metal and a sulfided pair in one catalyst");
    }

    private static String text(com.google.gson.JsonObject o, String key) {
        var e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) throw new IllegalArgumentException(key + ": required text");
        return e.getAsString();
    }
}
