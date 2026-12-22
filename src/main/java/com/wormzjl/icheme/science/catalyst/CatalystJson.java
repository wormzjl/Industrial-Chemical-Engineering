package com.wormzjl.icheme.science.catalyst;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * The one reader and writer of the catalyst records and of a design as a {@link JsonObject} (batch
 * 2026-12-12-catalyst-records, K1): the records, a process simulator sheet and the tests use it. Every key is read by name,
 * an unknown key is refused, and a refusal names the field. Enums are written by name in lower case.
 */
public final class CatalystJson {
    private CatalystJson() {}

    /** A record id: lower case, digits and underscores, at most 64 characters. */
    public static final String ID_PATTERN = "[a-z][a-z0-9_]{0,63}";
    /** The keys every record carries besides its values. */
    private static final List<String> RECORD_KEYS = List.of("schema_version", "id", "revision", "source");
    private static final List<String> DESIGN_KEYS = List.of("name", "form", "size_metres", "length_ratio", "support", "pore_volume_m3_per_kg",
            "pore_diameter_metres", "macropore_share", "phases", "additives", "preparation", "zeolite", "delivery", "texture");

    /** A design read from {@code o}: its {@link #DESIGN_KEYS} and, if {@code record}, the record keys; checked ({@link CatalystDesign#checked}). */
    public static CatalystDesign design(JsonObject o, boolean record) {
        for (var key : o.keySet()) if (!DESIGN_KEYS.contains(key) && !(record && RECORD_KEYS.contains(key))) throw new IllegalArgumentException(key + ": unknown field");
        var loadings = new ArrayList<CatalystDesign.Loading>();
        var phases = array(o, "phases");
        for (int k = 0; k < phases.size(); k++) {
            try {
                var p = object(phases.get(k));
                keys(p, "phase", "mass_share");
                loadings.add(new CatalystDesign.Loading(text(p, "phase"), number(p, "mass_share")));
            } catch (RuntimeException invalid) { throw new IllegalArgumentException("phases[" + k + "]." + invalid.getMessage(), invalid); }
        }
        var additives = CatalystDesign.Additives.NONE;
        if (o.has("additives")) {
            var a = object(o.get("additives"));
            try {
                keys(a, "phosphorus_pentoxide", "boron", "fluorine");
                additives = new CatalystDesign.Additives(optional(a, "phosphorus_pentoxide"), optional(a, "boron"), optional(a, "fluorine"));
            } catch (RuntimeException invalid) { throw new IllegalArgumentException(prefix("additives.", invalid), invalid); }
        }
        Optional<CatalystDesign.Zeolite> zeolite = Optional.empty();
        if (o.has("zeolite")) {
            var z = object(o.get("zeolite"));
            try {
                keys(z, "share", "silicon_aluminium_ratio");
                zeolite = Optional.of(new CatalystDesign.Zeolite(number(z, "share"), number(z, "silicon_aluminium_ratio")));
            } catch (RuntimeException invalid) { throw new IllegalArgumentException(prefix("zeolite.", invalid), invalid); }
        }
        return CatalystDesign.checked(new CatalystDesign(text(o, "name"), parse(CatalystDesign.Form.class, "form", text(o, "form")), number(o, "size_metres"),
                number(o, "length_ratio"), o.has("support") ? Optional.of(text(o, "support")) : Optional.empty(), number(o, "pore_volume_m3_per_kg"),
                number(o, "pore_diameter_metres"), number(o, "macropore_share"), loadings, additives,
                parse(CatalystDesign.Preparation.class, "preparation", text(o, "preparation")), zeolite,
                parse(CatalystDesign.Delivery.class, "delivery", text(o, "delivery")),
                o.has("texture") ? parse(CatalystDesign.Texture.class, "texture", text(o, "texture")) : CatalystDesign.Texture.SUPPORT));
    }

    /** {@code design} as a JSON object with the keys {@link #design} reads (no record keys); a design read back is equal. */
    public static JsonObject write(CatalystDesign design) {
        var o = new JsonObject();
        o.addProperty("name", design.name());
        o.addProperty("form", name(design.form()));
        o.addProperty("size_metres", design.sizeMetres());
        o.addProperty("length_ratio", design.lengthRatio());
        design.support().ifPresent(s -> o.addProperty("support", s));
        o.addProperty("pore_volume_m3_per_kg", design.poreVolume());
        o.addProperty("pore_diameter_metres", design.poreDiameterMetres());
        o.addProperty("macropore_share", design.macroporeShare());
        var phases = new JsonArray();
        for (var l : design.loadings()) { var p = new JsonObject(); p.addProperty("phase", l.phase()); p.addProperty("mass_share", l.massShare()); phases.add(p); }
        o.add("phases", phases);
        var a = new JsonObject();
        a.addProperty("phosphorus_pentoxide", design.additives().phosphorusPentoxide());
        a.addProperty("boron", design.additives().boron());
        a.addProperty("fluorine", design.additives().fluorine());
        o.add("additives", a);
        o.addProperty("preparation", name(design.preparation()));
        design.zeolite().ifPresent(z -> { var j = new JsonObject(); j.addProperty("share", z.share()); j.addProperty("silicon_aluminium_ratio", z.siliconAluminiumRatio()); o.add("zeolite", j); });
        o.addProperty("delivery", name(design.delivery()));
        o.addProperty("texture", name(design.texture()));
        return o;
    }

    /** A support record. */
    public static CatalystSupport support(JsonObject o) {
        keys(o, "schema_version", "id", "revision", "source", "skeleton_density_kg_per_m3", "acid_sites_mol_per_kg", "largest_surface_m2_per_kg",
                "largest_kelvin", "monolayer_atoms_per_m2", "zeolite", "kernel");
        Optional<CatalystSupport.Kernel> kernel = Optional.empty();
        if (o.has("kernel")) {
            var k = object(o.get("kernel"));
            try {
                keys(k, "a", "b", "c", "activity", "reference_share", "share_power");
                kernel = Optional.of(new CatalystSupport.Kernel(number(k, "a"), number(k, "b"), number(k, "c"),
                        k.has("activity") ? number(k, "activity") : CatalystSupport.Kernel.ACTIVITY,
                        k.has("reference_share") ? number(k, "reference_share") : CatalystSupport.Kernel.REFERENCE_SHARE,
                        k.has("share_power") ? number(k, "share_power") : CatalystSupport.Kernel.SHARE_POWER));
            }
            catch (RuntimeException invalid) { throw new IllegalArgumentException(prefix("kernel.", invalid), invalid); }
        }
        return new CatalystSupport(text(o, "id"), text(o, "revision"), text(o, "source"), number(o, "skeleton_density_kg_per_m3"), number(o, "acid_sites_mol_per_kg"),
                number(o, "largest_surface_m2_per_kg"), number(o, "largest_kelvin"), number(o, "monolayer_atoms_per_m2"), o.has("zeolite") && bool(o, "zeolite"), kernel);
    }

    /** A phase record. */
    public static CatalystPhase phase(JsonObject o) {
        keys(o, "schema_version", "id", "revision", "source", "formula", "molar_mass_kg_per_mol", "density_kg_per_m3", "role", "functions");
        var functions = EnumSet.noneOf(CatalystPhase.Function.class);
        for (var f : array(o, "functions")) {
            if (!f.isJsonPrimitive() || !f.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("functions: names");
            if (!functions.add(parse(CatalystPhase.Function.class, "functions", f.getAsString()))) throw new IllegalArgumentException("functions: " + f.getAsString() + " twice");
        }
        return new CatalystPhase(text(o, "id"), text(o, "revision"), text(o, "source"), text(o, "formula"), number(o, "molar_mass_kg_per_mol"),
                number(o, "density_kg_per_m3"), parse(CatalystPhase.Role.class, "role", text(o, "role")), functions);
    }

    // ---------------- shared checks and fields ----------------

    /** A record's id, revision ({@code <id>-r<n>}) and source; a refusal names the field. */
    static void record(String id, String revision, String source) {
        if (id == null || !id.matches(ID_PATTERN)) throw new IllegalArgumentException("id: expected " + ID_PATTERN + ", got " + id);
        if (revision == null || !revision.matches(java.util.regex.Pattern.quote(id) + "-r[1-9][0-9]*")) throw new IllegalArgumentException("revision: expected " + id + "-r<n>, got " + revision);
        if (source == null || source.isBlank()) throw new IllegalArgumentException("source: required");
    }
    static void positive(String field, double value) {
        if (!(value > 0) || Double.isInfinite(value)) throw new IllegalArgumentException(field + ": above 0 and finite, got " + value);
    }
    /** The JSON name of an enum constant: its name in lower case. */
    public static String name(Enum<?> constant) { return constant.name().toLowerCase(Locale.ROOT); }
    /** The constant of {@code type} whose JSON name is {@code name}; a refusal names the field. */
    public static <E extends Enum<E>> E parse(Class<E> type, String field, String name) {
        for (E constant : type.getEnumConstants()) if (name(constant).equals(name)) return constant;
        var allowed = new StringBuilder();
        for (E constant : type.getEnumConstants()) allowed.append(allowed.isEmpty() ? "" : ", ").append(name(constant));
        throw new IllegalArgumentException(field + ": expected one of " + allowed + ", got " + name);
    }
    private static void keys(JsonObject o, String... allowed) {
        var set = Set.of(allowed);
        for (var key : o.keySet()) if (!set.contains(key)) throw new IllegalArgumentException(key + ": unknown field");
    }
    private static String prefix(String prefix, RuntimeException invalid) {
        String m = invalid.getMessage();
        return m != null && m.startsWith(prefix) ? m : prefix + m;
    }
    private static JsonElement required(JsonObject o, String key) {
        var e = o.get(key);
        if (e == null || e.isJsonNull()) throw new IllegalArgumentException(key + ": required");
        return e;
    }
    private static JsonObject object(JsonElement e) {
        if (!e.isJsonObject()) throw new IllegalArgumentException("expected an object");
        return e.getAsJsonObject();
    }
    private static JsonArray array(JsonObject o, String key) {
        var e = required(o, key);
        if (!e.isJsonArray()) throw new IllegalArgumentException(key + ": expected an array");
        return e.getAsJsonArray();
    }
    private static String text(JsonObject o, String key) {
        var e = required(o, key);
        if (!(e instanceof JsonPrimitive p) || !p.isString()) throw new IllegalArgumentException(key + ": expected text");
        return p.getAsString();
    }
    private static double number(JsonObject o, String key) {
        var e = required(o, key);
        if (!(e instanceof JsonPrimitive p) || !p.isNumber()) throw new IllegalArgumentException(key + ": expected a number");
        double v = p.getAsDouble();
        if (!Double.isFinite(v)) throw new IllegalArgumentException(key + ": expected a finite number");
        return v;
    }
    private static double optional(JsonObject o, String key) { return o.has(key) ? number(o, key) : 0; }
    private static boolean bool(JsonObject o, String key) {
        var e = required(o, key);
        if (!(e instanceof JsonPrimitive p) || !p.isBoolean()) throw new IllegalArgumentException(key + ": expected true or false");
        return p.getAsBoolean();
    }
}
