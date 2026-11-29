package com.wormzjl.icheme.client.gui.flowsheet;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.wormzjl.icheme.client.gui.common.VesselComposition;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.plant.column.OperationView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * The one clipboard (batch 2026-11-02-process-simulator, plan section 3.8): client memory, shared by every screen, so a tank's page copies and a feed's door pastes. Copying reads what a
 * screen already holds and sends nothing, and pasting changes a sheet alone. It holds a composition, a temperature and a pressure, not solids. A paste maps by component id, since a tank
 * and a sheet may stand on different packages, and names what it could not place. Minecraft-free.
 */
public final class SheetClipboard {
    /**
     * What it holds: words for where it came from, parts by component id in any unit, temperature (K) and pressure (Pa), and a
     * feed's crude (WP8a of batch 2026-11-16-solute-reaction-system; null for none), which travels with the parts, and the
     * carriers' own tags (the owner's 2026-11-22 "the copy function should copy tags as well"): per component id, kg of each
     * tag per kg of that component; empty where the copy states none.
     */
    public record Held(String source, Map<String, Double> amounts, double temperature, double pressure, Flowsheet.@Nullable Crude crude,
                       Map<String, Map<String, Double>> tags) {
        public Held {
            amounts = Map.copyOf(new LinkedHashMap<>(amounts));
            var copied = new LinkedHashMap<String, Map<String, Double>>();
            for (var carrier : tags.entrySet()) copied.put(carrier.getKey(), Map.copyOf(carrier.getValue()));
            tags = Map.copyOf(copied);
        }

        public Held(String source, Map<String, Double> amounts, double temperature, double pressure, Flowsheet.@Nullable Crude crude) {
            this(source, amounts, temperature, pressure, crude, Map.of());
        }

        public Held(String source, Map<String, Double> amounts, double temperature, double pressure) {
            this(source, amounts, temperature, pressure, null);
        }

        /** This copy with {@code value} as its carriers' tags. */
        public Held withTags(Map<String, Map<String, Double>> value) {
            return new Held(source, amounts, temperature, pressure, crude, value);
        }
    }

    /** {@code contents}' carriers' tags, by component id, then tag id: kg per kg of the component; empty for none. */
    public static Map<String, Map<String, Double>> tags(FluidView.@Nullable Contents contents) {
        if (contents == null) return Map.of();
        var out = new LinkedHashMap<String, Map<String, Double>>();
        for (var carrier : contents.carriers()) {
            var tags = new LinkedHashMap<String, Double>();
            for (var tag : carrier.tags()) tags.put(tag.id(), tag.kgPerKg());
            out.put(carrier.component(), tags);
        }
        return out;
    }

    /** The carriers' tags as clipboard JSON, one entry each: the tag's id, its carrier's component id and kg of it per kg of the carrier. */
    static JsonArray tagsJson(Map<String, Map<String, Double>> tags, Comparator<String> componentOrder) {
        var rows = new JsonArray();
        tags.keySet().stream().sorted(componentOrder).forEach(component -> tags.get(component).forEach((tag, kgPerKg) -> {
            var row = new JsonObject();
            row.addProperty("tag", tag);
            row.addProperty("compound", component);
            row.addProperty("kg_per_kg", kgPerKg);
            rows.add(row);
        }));
        return rows;
    }

    /** A paste: the feed it makes, and the ids it could not place. */
    public record Pasted(Flowsheet.Feed feed, int placed, List<String> left) {
    }

    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final double FLOW_WHEN_NONE = 100 * SheetUnits.KMOL_PER_HOUR;
    private static @Nullable Held held;

    private SheetClipboard() {
    }

    public static @Nullable Held held() {
        return held;
    }

    public static void copy(@Nullable Held next) {
        held = next;
    }

    /**
     * The system clipboard, as the game reads and writes it (owner 2026-11-28, option A: a feed's Paste reads the JSON a copy
     * leaves there). The simulator screen installs it; until then, and in a test that installs none, it reads nothing and
     * writes nowhere.
     */
    public interface Board {
        String read();

        void write(String text);
    }

    private static final Board NO_BOARD = new Board() {
        @Override
        public String read() {
            return "";
        }

        @Override
        public void write(String text) {
        }
    };
    private static Board board = NO_BOARD;

    /** Installs the system clipboard; null takes it away. */
    public static void board(@Nullable Board next) {
        board = next == null ? NO_BOARD : next;
    }

    /** A copy: kept here, and as {@code json} on the system clipboard, so the newest copy, made in the game or out of it, is the one a paste takes. */
    public static void copy(Held next, String json) {
        held = next;
        board.write(json);
    }

    /** What a paste takes: {@code held} the copy (null for none), {@code refused} where the clipboard's JSON names components it cannot read. */
    public record Taken(@Nullable Held held, boolean refused) {
    }

    private static final Taken NOTHING = new Taken(null, false), REFUSED = new Taken(null, true);

    /** The most text a paste reads, in characters: a copy of a few hundred components is a few tens of kB. */
    static final int MOST_TEXT = 1 << 20;

    /** The amounts a component may state, in the order a paste prefers them; every component must state the one taken. */
    private static final List<String> BASES = List.of("mole_fraction", "molar_amount_mol", "molar_flow_mol_s");

    /**
     * What a feed's Paste takes (owner 2026-11-28, option A): the composition the system clipboard holds as JSON ({@link #read}),
     * named {@code unnamed} where it names no source, which this clipboard then holds; else the last copy in the game. JSON that
     * names components but cannot be read is refused, not passed over for an older copy.
     */
    public static Taken pasting(String unnamed) {
        var read = read(board.read(), unnamed);
        if (read.refused()) return read;
        // What the system clipboard gave is now the one clipboard's: the feed's door names it.
        if (read.held() != null) held = read.held();
        return new Taken(held, false);
    }

    /**
     * A clipboard text as a composition: a JSON object with a {@code components} array, as every copy writes (a tank's, a
     * column's, a feed's) or a player writes by hand. Each component has an {@code id} and one amount every component states, by
     * {@link #BASES}; then, each where present, {@code source}, {@code temperature_kelvin}, {@code pressure_pascal}, {@code tags}
     * and a feed's {@code crude}. Phases and solids are not read: a copy holds the whole composition. Text that is no such
     * object is no composition; one that is, but damaged, is refused.
     */
    public static Taken read(@Nullable String text, String unnamed) {
        if (text == null || text.isBlank()) return NOTHING;
        JsonObject json;
        try {
            if (text.length() > MOST_TEXT) return text.stripLeading().startsWith("{") ? REFUSED : NOTHING;
            var element = com.google.gson.JsonParser.parseString(text);
            if (!element.isJsonObject() || !element.getAsJsonObject().has("components")) return NOTHING;
            json = element.getAsJsonObject();
        } catch (com.google.gson.JsonParseException notJson) {
            return NOTHING;
        }
        try {
            return new Taken(composition(json, unnamed), false);
        } catch (IllegalArgumentException | com.wormzjl.icheme.science.flowsheet.FlowsheetFailure damaged) {
            return REFUSED;
        }
    }

    private static Held composition(JsonObject json, String unnamed) {
        var rows = new ArrayList<JsonObject>();
        if (!json.get("components").isJsonArray()) throw new IllegalArgumentException("components");
        for (var row : json.getAsJsonArray("components")) {
            if (!row.isJsonObject()) throw new IllegalArgumentException("components");
            rows.add(row.getAsJsonObject());
        }
        var amounts = new LinkedHashMap<String, Double>();
        if (!rows.isEmpty()) {
            String basis = BASES.stream().filter(b -> rows.stream().allMatch(row -> row.has(b))).findFirst().orElseThrow(() -> new IllegalArgumentException("amounts"));
            for (var row : rows) amounts.merge(text(row, "id"), amount(row, basis), Double::sum);
        }
        var tags = new LinkedHashMap<String, Map<String, Double>>();
        if (json.has("tags")) {
            if (!json.get("tags").isJsonArray()) throw new IllegalArgumentException("tags");
            for (var row : json.getAsJsonArray("tags")) {
                if (!row.isJsonObject()) throw new IllegalArgumentException("tags");
                var tag = row.getAsJsonObject();
                tags.computeIfAbsent(text(tag, "compound"), k -> new LinkedHashMap<>()).put(text(tag, "tag"), amount(tag, "kg_per_kg"));
            }
        }
        Flowsheet.Crude crude = null;
        if (json.has("crude")) {
            if (!json.get("crude").isJsonObject()) throw new IllegalArgumentException("crude");
            crude = com.wormzjl.icheme.science.flowsheet.FlowsheetFile.crude(json.getAsJsonObject("crude").deepCopy());
        }
        String source = json.has("source") ? text(json, "source") : unnamed;
        return new Held(source, amounts, condition(json, "temperature_kelvin"), condition(json, "pressure_pascal"), crude, tags);
    }

    /** A text field, not blank. */
    private static String text(JsonObject json, String key) {
        var value = json.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString() || value.getAsString().isBlank()) throw new IllegalArgumentException(key);
        return value.getAsString();
    }

    /** An amount: a number, finite and not negative. */
    private static double amount(JsonObject json, String key) {
        double value = number(json, key);
        if (!(value >= 0)) throw new IllegalArgumentException(key);
        return value;
    }

    /** A temperature or a pressure: absent, none (NaN); else a number above zero. */
    private static double condition(JsonObject json, String key) {
        if (!json.has(key)) return Double.NaN;
        double value = number(json, key);
        if (!(value > 0)) throw new IllegalArgumentException(key);
        return value;
    }

    private static double number(JsonObject json, String key) {
        var value = json.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException(key);
        double number = value.getAsDouble();
        if (!Double.isFinite(number)) throw new IllegalArgumentException(key);
        return number;
    }

    /**
     * A held copy as clipboard JSON, in {@code componentOrder}: its source, its conditions where they are numbers, each part's
     * mole fraction, its carriers' tags and a feed's crude. {@link #read} reads it back to the same composition.
     */
    public static String json(Held held, Comparator<String> componentOrder) {
        var json = new JsonObject();
        json.addProperty("source", held.source());
        addConditions(json, held.temperature(), held.pressure());
        double total = 0;
        for (double part : held.amounts().values()) if (part > 0) total += part;
        var components = new JsonArray();
        for (var id : held.amounts().keySet().stream().sorted(componentOrder).toList()) {
            double part = held.amounts().get(id);
            if (!(part > 0)) continue;
            var component = new JsonObject();
            component.addProperty("id", id);
            component.addProperty("mole_fraction", part / total);
            components.add(component);
        }
        json.add("components", components);
        if (!held.tags().isEmpty()) json.add("tags", tagsJson(held.tags(), componentOrder));
        if (held.crude() != null) json.add("crude", com.wormzjl.icheme.science.flowsheet.FlowsheetFile.crude(held.crude()));
        return JSON.toJson(json);
    }

    /** What a vessel's snapshot shows, its phases summed: {@code phases} are mol by phase and component, in {@code components}' order. */
    public static Held vessel(String source, List<String> components, double[][] phases, double temperature, double pressure) {
        var amounts = new LinkedHashMap<String, Double>();
        for (int i = 0; i < components.size(); i++) {
            double total = 0;
            for (double[] phase : phases) total += i < phase.length ? phase[i] : 0;
            if (total > 0) amounts.put(components.get(i), total);
        }
        return new Held(source, amounts, temperature, pressure);
    }

    /** A solved stream, on its sheet's {@code axis}. */
    public static Held stream(String source, FlowStream stream, List<String> axis) {
        var amounts = new LinkedHashMap<String, Double>();
        double[] parts = stream.amountsView();
        for (int i = 0; i < parts.length && i < axis.size(); i++) if (parts[i] > 0) amounts.put(axis.get(i), parts[i]);
        return new Held(source, amounts, stream.temperature(), stream.pressure());
    }

    /** A published column stream, in mole fractions and SI, regardless of which phase is displayed. */
    public static @Nullable Held columnStream(String source, OperationView.Composition stream) {
        var amounts = new LinkedHashMap<String, Double>();
        for (var fraction : stream.fractions()) {
            if (fraction.moleFraction() > 0) amounts.merge(fraction.component(), fraction.moleFraction(), Double::sum);
        }
        if (amounts.isEmpty()) return null;
        var state = stream.state();
        return new Held(source, amounts, state == null ? Double.NaN : state.temperature(), state == null ? Double.NaN : state.pressure());
    }

    /** The full fluid composition can also be pasted into a simulator sheet, with its carriers' tags from {@code contents} (null: none). */
    public static @Nullable Held vesselComposition(String source, VesselComposition sample, FluidView.@Nullable Contents contents) {
        var held = vesselComposition(source, sample);
        return held == null ? null : held.withTags(tags(contents));
    }

    /** The full fluid composition can also be pasted into a simulator sheet. */
    public static @Nullable Held vesselComposition(String source, VesselComposition sample) {
        var amounts = new LinkedHashMap<String, Double>();
        for (var component : sample.whole().components()) amounts.merge(component.id(), component.moles(), Double::sum);
        return amounts.isEmpty() ? null : new Held(source, amounts, sample.temperature(), sample.pressure());
    }

    /** The published bulk composition and available stream conditions as clipboard JSON, in the display's component order. */
    public static String columnStreamJson(String source, OperationView.Composition stream, Comparator<String> componentOrder) {
        var json = new JsonObject();
        json.addProperty("source", source);
        json.addProperty("kind", stream.kind().name());
        json.addProperty("index", stream.index());
        var state = stream.state();
        double molarFlow = Double.NaN, massFlow = Double.NaN;
        if (state != null) {
            addConditions(json, state.temperature(), state.pressure());
            molarFlow = state.molarFlow();
            massFlow = state.massFlow();
            QuantityFields.FLOW.write(json, molarFlow, massFlow);
        }

        var fractions = new ArrayList<>(stream.fractions());
        fractions.sort(Comparator.comparing(OperationView.Fraction::component, componentOrder));
        var components = new JsonArray();
        for (var fraction : fractions) {
            var component = componentJson(fraction.component(), fraction.moleFraction(), fraction.massFraction());
            QuantityFields.FLOW.write(component, molarFlow * fraction.moleFraction(), massFlow * fraction.massFraction());
            components.add(component);
        }
        json.add("components", components);
        return JSON.toJson(json);
    }

    /** As {@link #vesselCompositionJson(String, VesselComposition, Comparator)}, with the carriers' tags of {@code contents} (null: none) under "tags". */
    public static String vesselCompositionJson(String source, VesselComposition sample, Comparator<String> componentOrder, FluidView.@Nullable Contents contents) {
        var json = JSON.fromJson(vesselCompositionJson(source, sample, componentOrder), JsonObject.class);
        var tags = tags(contents);
        if (!tags.isEmpty()) json.add("tags", tagsJson(tags, componentOrder));
        return JSON.toJson(json);
    }

    /** Full vessel sample in SI and normal-boiling-point order, independent of the card's basis or phase selection. */
    public static String vesselCompositionJson(String source, VesselComposition sample, Comparator<String> componentOrder) {
        var fields = sample.kind() == VesselComposition.Kind.INVENTORY ? QuantityFields.AMOUNT : QuantityFields.FLOW;
        var json = new JsonObject();
        json.addProperty("source", source);
        json.addProperty("kind", sample.kind().name());
        addConditions(json, sample.temperature(), sample.pressure());
        double mass = sample.mass(), moles = sample.whole().moles();
        fields.write(json, moles, mass);
        json.add("components", vesselComponents(sample.whole(), mass, componentOrder, fields));
        var phases = new JsonArray();
        for (var phase : sample.availablePhases()) {
            var parts = sample.phase(phase);
            var phaseJson = new JsonObject();
            phaseJson.addProperty("phase", phase.name());
            addFinite(phaseJson, "mole_fraction", parts.moles() / moles);
            addFinite(phaseJson, "mass_fraction", parts.mass() / mass);
            fields.write(phaseJson, parts.moles(), parts.mass());
            phaseJson.add("components", vesselComponents(parts, parts.mass(), componentOrder, fields));
            phases.add(phaseJson);
        }
        json.add("phases", phases);
        var solids = new JsonArray();
        for (var solid : sample.solids()) {
            var component = componentJson(solid.id(), Double.NaN, solid.mass() / mass);
            fields.write(component, Double.NaN, solid.mass());
            solids.add(component);
        }
        json.add("solids", solids);
        return JSON.toJson(json);
    }

    private static JsonArray vesselComponents(VesselComposition.Contents parts, double mass, Comparator<String> order, QuantityFields fields) {
        var rows = new JsonArray();
        parts.components().stream().sorted(Comparator.comparing(VesselComposition.Component::id, order)).forEach(part -> {
            var component = componentJson(part.id(), part.moles() / parts.moles(), part.mass() / mass);
            fields.write(component, part.moles(), part.mass());
            rows.add(component);
        });
        return rows;
    }

    private static JsonObject componentJson(String id, double moleFraction, double massFraction) {
        var component = new JsonObject();
        component.addProperty("id", id);
        addFinite(component, "mole_fraction", moleFraction);
        addFinite(component, "mass_fraction", massFraction);
        return component;
    }

    private record QuantityFields(String molar, String mass) {
        private static final QuantityFields AMOUNT = new QuantityFields("molar_amount_mol", "mass_kg");
        private static final QuantityFields FLOW = new QuantityFields("molar_flow_mol_s", "mass_flow_kg_s");

        void write(JsonObject json, double molarValue, double massValue) {
            addFinite(json, molar, molarValue);
            addFinite(json, mass, massValue);
        }
    }

    private static void addConditions(JsonObject json, double temperature, double pressure) {
        addFinite(json, "temperature_kelvin", temperature);
        addFinite(json, "pressure_pascal", pressure);
    }

    private static void addFinite(JsonObject json, String key, double value) {
        if (Double.isFinite(value)) json.addProperty(key, value);
    }

    /** A feed as set on the sheet. */
    public static Held feed(String source, Flowsheet.Feed feed) {
        return new Held(source, feed.amounts(), feed.temperature(), feed.pressure(), feed.crude());
    }

    /**
     * {@code held} laid on {@code feed}: the feed keeps its flow as a part's edit does, or takes 100 kmol/h if it has none; {@code conditions} takes T and P too. A component the
     * sheet's {@code axis} does not hold stays out, and is named: the rest take the whole flow between them.
     */
    public static Pasted paste(Held held, Flowsheet.Feed feed, List<String> axis, boolean conditions) {
        return paste(held, feed, axis, Double.NaN, conditions);
    }

    /**
     * As {@link #paste(Held, Flowsheet.Feed, List, boolean)}, at {@code flow} mol/s where it is a number (a stream template's own flow); with {@code conditions}, the held
     * temperature and pressure each where it is a number (a template may hold neither). A part of none is no part.
     */
    public static Pasted paste(Held held, Flowsheet.Feed feed, List<String> axis, double flow, boolean conditions) {
        double placed = 0;
        var left = new ArrayList<String>();
        for (var part : held.amounts().entrySet()) {
            if (!(part.getValue() > 0)) continue;
            if (axis.contains(part.getKey())) placed += part.getValue();
            else left.add(part.getKey());
        }
        left.sort(null);
        double total = Double.isNaN(flow) ? feed.amounts().values().stream().mapToDouble(Double::doubleValue).sum() : flow;
        if (total == 0) total = FLOW_WHEN_NONE;
        var amounts = new LinkedHashMap<String, Double>();
        int count = 0;
        if (placed > 0) for (var component : axis) {
            var part = held.amounts().get(component);
            if (part == null || !(part > 0)) continue;
            amounts.put(component, part / placed * total);
            count++;
        }
        double temperature = conditions && !Double.isNaN(held.temperature()) ? held.temperature() : feed.temperature(), pressure = conditions && !Double.isNaN(held.pressure()) ? held.pressure() : feed.pressure();
        // The held crude comes with its parts: a paste of parts that held none states none.
        var next = placed > 0 ? new Flowsheet.Feed(temperature, pressure, amounts, feed.solids(), feed.unknown(), crude(held)) : feed;
        return new Pasted(next, count, left);
    }

    /**
     * The crude a paste states: where the copy carries its carriers' tags, each tag stated exactly on its carriers
     * ({@link Flowsheet.Crude#carriers}), labelled as the held crude was (else by the copy's source), the held crude's factors
     * and targets kept for the tags the copy does not state; else the held crude as it is (null: none).
     */
    static Flowsheet.@Nullable Crude crude(Held held) {
        if (held.tags().isEmpty()) return held.crude();
        var carriers = new java.util.TreeMap<String, Map<String, Double>>();
        held.tags().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(carrier -> carrier.getValue().forEach((tag, kgPerKg) ->
                carriers.computeIfAbsent(tag, k -> new LinkedHashMap<>()).put(carrier.getKey(), kgPerKg)));
        var factors = new LinkedHashMap<String, Double>();
        var targets = new LinkedHashMap<String, Double>();
        var unknown = new com.google.gson.JsonObject();
        if (held.crude() != null) {
            held.crude().factors().forEach((tag, x) -> { if (!carriers.containsKey(tag)) factors.put(tag, x); });
            held.crude().targets().forEach((tag, x) -> { if (!carriers.containsKey(tag)) targets.put(tag, x); });
            unknown = held.crude().unknown().deepCopy();
        }
        String label = held.crude() != null ? held.crude().label() : held.source();
        return new Flowsheet.Crude(label, factors, unknown, targets, carriers);
    }
}
