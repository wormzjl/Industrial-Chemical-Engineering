package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.science.catalyst.CatalystCatalog;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.Pellet;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The catalyst shop's draft (batch 2026-12-12-catalyst-item-shop, C2.2): what the Design page's entries hold as typed, in the
 * door's units (mm, cm³/g, nm, % and wt%), and its choices; {@link #design} reads it into a design in SI and checks it as the
 * server will ({@link CatalystDesign#checked}, the catalog's records, {@link Pellet#of}), a refusal naming the field. A
 * value is never repaired. Minecraft-free.
 */
public final class CatalystShopDraft {
    /** The additives a design may carry, by their key after {@code additive:}. */
    public static final List<String> ADDITIVES = List.of("phosphorus_pentoxide", "boron", "fluorine");

    /** The entries as typed, by key: name, size, ratio, volume, pore, macro, zeolite_share, zeolite_ratio, metal:id, additive:id. */
    private final Map<String, String> text = new LinkedHashMap<>();
    /** The values a load put in, exactly, in SI, by key: read back while their entry's text is unchanged. */
    private final Map<String, Double> loaded = new LinkedHashMap<>();
    private final Map<String, String> loadedText = new LinkedHashMap<>();
    public CatalystDesign.Form form = CatalystDesign.Form.TRILOBE;
    public Optional<String> support = Optional.empty();
    public final List<String> metals = new ArrayList<>(), additives = new ArrayList<>();
    public CatalystDesign.Preparation preparation = CatalystDesign.Preparation.STANDARD;
    public CatalystDesign.Delivery delivery = CatalystDesign.Delivery.OXIDE;
    public CatalystDesign.Texture texture = CatalystDesign.Texture.SUPPORT;

    /** A draft holding {@code design}. */
    public static CatalystShopDraft of(CatalystDesign design) {
        var d = new CatalystShopDraft();
        d.load(design);
        return d;
    }

    /** Takes every value of {@code design} into the entries and choices. */
    public void load(CatalystDesign design) {
        text.clear();
        loaded.clear();
        loadedText.clear();
        metals.clear();
        additives.clear();
        text.put("name", design.name());
        form = design.form();
        put("size", design.sizeMetres(), 1e3);
        put("ratio", design.lengthRatio(), 1);
        support = design.support();
        put("volume", design.poreVolume(), 1e3);
        put("pore", design.poreDiameterMetres(), 1e9);
        put("macro", design.macroporeShare(), 100);
        design.zeolite().ifPresent(z -> {
            put("zeolite_share", z.share(), 100);
            put("zeolite_ratio", z.siliconAluminiumRatio(), 1);
        });
        for (var l : design.loadings()) {
            metals.add(l.phase());
            put("metal:" + l.phase(), l.massShare(), 100);
        }
        var a = design.additives();
        double[] values = {a.phosphorusPentoxide(), a.boron(), a.fluorine()};
        for (int i = 0; i < values.length; i++)
            if (values[i] > 0) {
                additives.add(ADDITIVES.get(i));
                put("additive:" + ADDITIVES.get(i), values[i], 100);
            }
        preparation = design.preparation();
        delivery = design.delivery();
        texture = design.texture();
    }

    /** Puts {@code si} in entry {@code key}, shown in the door's unit ({@code scale} of SI). */
    private void put(String key, double si, double scale) {
        String shown = number(si * scale);
        text.put(key, shown);
        loaded.put(key, si);
        loadedText.put(key, shown);
    }

    /** A number as the entries show it: six significant figures, no trailing zeros. */
    public static String number(double value) {
        if (value == 0) return "0";
        return new BigDecimal(value).round(new MathContext(6)).stripTrailingZeros().toPlainString();
    }

    /** The entry {@code key} as typed; empty where none. */
    public String text(String key) {
        return text.getOrDefault(key, "");
    }

    public void set(String key, String value) {
        text.put(key, value);
    }

    /** Adds the phase {@code id} with an empty entry. */
    public void addMetal(String id) {
        if (!metals.contains(id)) metals.add(id);
    }

    /** Adds the additive {@code id} with an empty entry. */
    public void addAdditive(String id) {
        if (ADDITIVES.contains(id) && !additives.contains(id)) additives.add(id);
    }

    /**
     * Picks the support {@code id} (empty: none). A support with a zeolite gets its block's entries where they are empty; a
     * support without one leaves them unread.
     */
    public void support(Optional<String> id) {
        support = id;
    }

    /**
     * A refusal in the door's words: its key under {@code catalyst_shop.refuse.}, and its arguments, an entry's label key (under
     * {@code catalyst_shop.}) first where it names one. {@link #text} words it.
     */
    public static final class Refusal extends IllegalArgumentException {
        public final String key;
        public final @org.jetbrains.annotations.Nullable String label;
        private final Object[] args;

        Refusal(String key, @org.jetbrains.annotations.Nullable String label, Object... args) {
            super(key + (label == null ? "" : " " + label) + " " + java.util.Arrays.toString(args));
            this.key = key;
            this.label = label;
            this.args = args.clone();
        }

        /** The refusal's line: its label's words first where it has one. */
        public String text(HeatControlColumn.Texts t) {
            var all = new ArrayList<Object>();
            if (label != null) all.add(t.get(CatalystShopColumn.KEY + label));
            all.addAll(List.of(args));
            return t.get(CatalystShopColumn.KEY + "refuse." + key, all.toArray());
        }
    }

    /**
     * An entry's range: its key (its label's too), the design's bounds in SI, the door's unit and its scale of SI. A value
     * typed as a bound is shown reads as that bound exactly, so a unit's scaling never refuses it by a last digit.
     */
    private record Range(String key, double least, double most, String unit, double scale) {
        double si(double typed) {
            if (Math.abs(typed - least * scale) <= 1e-9 * Math.abs(least * scale)) return least;
            if (Math.abs(typed - most * scale) <= 1e-9 * Math.abs(most * scale)) return most;
            return typed / scale;
        }
    }

    private static final List<Range> RANGES = List.of(
            new Range("size", CatalystDesign.SMALLEST_SIZE, CatalystDesign.LARGEST_SIZE, " mm", 1e3),
            new Range("ratio", CatalystDesign.SHORTEST, CatalystDesign.LONGEST, "", 1),
            new Range("volume", CatalystDesign.LEAST_PORE_VOLUME, CatalystDesign.MOST_PORE_VOLUME, " cm³/g", 1e3),
            new Range("pore", CatalystDesign.NARROWEST_PORE, CatalystDesign.WIDEST_PORE, " nm", 1e9),
            new Range("macro", 0, CatalystDesign.MOST_MACROPORES, " %", 100));

    private static Range range(String key) {
        for (var r : RANGES) if (r.key().equals(key)) return r;
        return null;
    }

    /**
     * The draft read in SI and checked against {@code catalog}. A value the door can word is refused with a {@link Refusal}
     * (an entry not a number, out of its range, no metal, too much oxide, a name too long); the rest throws the catalog's
     * own reason.
     */
    public CatalystDesign design(CatalystCatalog catalog) {
        String name = text("name").trim();
        if (name.isEmpty() || name.length() > CatalystDesign.LONGEST_NAME) throw new Refusal("name", null, CatalystDesign.LONGEST_NAME);
        for (var r : RANGES) {
            String typed = text(r.key()).trim();
            if (typed.isEmpty()) throw new Refusal("empty", r.key());
            double si = typed.equals(loadedText.get(r.key())) ? loaded.get(r.key()) : r.si(number(typed, r.key()));
            if (!(si >= r.least() && si <= r.most()))
                throw new Refusal("range", r.key(), number(r.least() * r.scale()), number(r.most() * r.scale()), r.unit(), typed);
        }
        var loadings = new ArrayList<CatalystDesign.Loading>();
        for (String id : metals) {
            double share = optional("metal:" + id, "phase." + id, 100);
            if (share > 0) loadings.add(new CatalystDesign.Loading(id, share));
        }
        if (loadings.isEmpty()) throw new Refusal("metals", null);
        double[] add = new double[ADDITIVES.size()];
        for (String id : additives) add[ADDITIVES.indexOf(id)] = optional("additive:" + id, "additive." + id, 100);
        double oxides = add[0];
        for (var l : loadings) oxides += l.massShare();
        if (oxides > CatalystDesign.MOST_OXIDES) throw new Refusal("oxides", null, number(100 * oxides), number(100 * CatalystDesign.MOST_OXIDES));
        boolean zeolite = support.map(s -> catalog.supports().get(s)).map(s -> s.zeolite()).orElse(false);
        Optional<CatalystDesign.Zeolite> block = zeolite
                ? Optional.of(new CatalystDesign.Zeolite(required("zeolite_share", "zeolite_share", 100), required("zeolite_ratio", "zeolite_ratio", 1)))
                : Optional.empty();
        var design = new CatalystDesign(name, form, required("size", "size", 1e3), required("ratio", "ratio", 1), support,
                required("volume", "volume", 1e3), required("pore", "pore", 1e9), required("macro", "macro", 100),
                loadings, new CatalystDesign.Additives(add[0], add[1], add[2]), preparation, block, delivery, texture);
        CatalystDesign.checked(design);
        CatalystCatalog.check(design, catalog.supports(), catalog.phases());
        Pellet.of(design, catalog);
        return design;
    }

    /** Entry {@code key} in SI, its text {@code scale} of it; a refusal naming {@code field} where empty or not a number. */
    private double required(String key, String field, double scale) {
        String t = text(key).trim();
        if (t.isEmpty()) throw new Refusal("empty", key);
        return exact(key, t, field, scale);
    }

    private double optional(String key, String field, double scale) {
        String t = text(key).trim();
        return t.isEmpty() ? 0 : exact(key, t, field, scale);
    }

    /** The loaded value where the entry still shows it (a copied design reads back equal, its items stack), else the text read. */
    private double exact(String key, String t, String field, double scale) {
        if (t.equals(loadedText.get(key))) return loaded.get(key);
        var r = range(key);
        return r != null ? r.si(number(t, field)) : number(t, field) / scale;
    }

    /** {@code t} read as a number (a comma as the decimal point too); a refusal naming the entry's label {@code label} where it is none. */
    private static double number(String t, String label) {
        try {
            double v = Double.parseDouble(t.replace(',', '.'));
            if (!Double.isFinite(v)) throw new NumberFormatException();
            return v;
        } catch (NumberFormatException e) {
            throw new Refusal("number", label, t);
        }
    }

    /** The draft's id of a form, support or the like as the keys write it: its name in lower case. */
    public static String key(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
