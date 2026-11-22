package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.solute.StockContents;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import org.jetbrains.annotations.Nullable;

/**
 * A stream's Contents under its composition (batch 2026-11-16-solute-reaction-system, the owner's 2026-11-22 pick: "show the
 * whole stream content below the composition"), and one carrier's own tags on its row's hover ("when mouse-over a
 * pseudocomponent, show its specific tags"). The whole stream's rows are the vessel's Contents rows ({@link FluidView.Contents}):
 * sulfur, nickel, vanadium, asphaltenes and salt where it holds an oil, the hydrolysable chloride under the salt, then resins,
 * the acid number, coke fines and the cracked share (these four and the hydrolysable chloride only above 0), the free water's
 * pH last where it holds free water. A carrier's rows read each of its
 * tags on that carrier alone, in its Contents row's unit (sulfur wt% of the cut, nickel mg/kg of the cut); a tag with no
 * Contents row in mg/kg of the carrier; a cut's salt in PTB on its own standard volume, the water's pH first. Minecraft-free.
 */
public final class ContentsTable {
    /** The acid number's shown unit, mg of KOH per g of oil: "mg/g" keeps the table in three columns at the smallest window; its hover names the KOH. */
    public static final String ACID_UNIT = "mg/g";
    /** Text keys under {@code gui.icheme.fluid.}. */
    static final String KEY = "contents_";

    private ContentsTable() {
    }

    /** One row: its text key under {@code gui.icheme.fluid.contents_} (its hover's with {@code .hint}), its value as shown and its unit (the pH none). */
    public record Row(String key, String value, String unit) {
    }

    /** The whole stream's rows of {@code c}; empty for none. */
    public static List<Row> rows(FluidView.@Nullable Contents c) {
        if (c == null) return List.of();
        var rows = new ArrayList<Row>();
        row(rows, "sulfur", c.sulfur(), "wt%", 2, true);
        row(rows, "nickel", c.nickel(), "mg/kg", 1, true);
        row(rows, "vanadium", c.vanadium(), "mg/kg", 1, true);
        row(rows, "asphaltenes", c.asphaltenes(), "wt%", 2, true);
        row(rows, "salt", c.salt(), "PTB", 1, true);
        row(rows, "hydrolysable", c.hydrolysableChloride(), "mg/kg", 1, false);
        row(rows, "resins", c.resins(), "wt%", 2, false);
        row(rows, "acid", c.acidNumber(), ACID_UNIT, 2, false);
        row(rows, "fines", c.cokeFines(), "mg/kg", 1, false);
        row(rows, "cracked", c.cracked(), "wt%", 2, false);
        row(rows, "ph", c.ph(), "", 2, true);
        return List.copyOf(rows);
    }

    /**
     * The tags a carrier row's hover names, by tag id: its Contents row's key, its unit and its scale from kg per kg. The
     * cracked share counts what a hot coil cracked and paid the heat of too ({@code cracked_paid}), as the whole stream's row does.
     */
    private record Unit(String key, String unit, double scale, int decimals) {
    }

    private static final Map<String, Unit> UNITS = units();

    private static Map<String, Unit> units() {
        var u = new LinkedHashMap<String, Unit>();
        u.put("sulfur", new Unit("sulfur", "wt%", 100, 2));
        u.put("nickel", new Unit("nickel", "mg/kg", 1e6, 1));
        u.put("vanadium", new Unit("vanadium", "mg/kg", 1e6, 1));
        u.put("asphaltenes", new Unit("asphaltenes", "wt%", 100, 2));
        u.put("resins", new Unit("resins", "wt%", 100, 2));
        // kg of KOH per kg of oil is g per g; mg KOH per g is 1000 times it.
        u.put("acid", new Unit("acid", ACID_UNIT, 1e3, 2));
        u.put("hydrolysable_chloride", new Unit("hydrolysable", "mg/kg", 1e6, 1));
        u.put("coke_fines", new Unit("fines", "mg/kg", 1e6, 1));
        u.put("cracked", new Unit("cracked", "wt%", 100, 2));
        u.put("cracked_paid", new Unit("cracked", "wt%", 100, 2));
        return Map.copyOf(u);
    }

    /**
     * {@code carrier}'s own rows, in the order of the whole stream's rows, then the tags with no Contents row by id: each row's
     * key under {@code contents_} (a tag with no row: {@code contents_tag.<id>}), its value on the carrier and its unit. A cut's
     * salt reads PTB on the cut's own standard volume (its salt and hydrolysable chloride, as the whole stream's row counts
     * both), with the hydrolysable chloride beside it; the water leads with the free water's pH ({@code ph}, null for none) and
     * reads its dissolved tags in mg/kg of water.
     */
    public static List<Row> carrierRows(FluidView.Contents.@Nullable Carrier carrier, @Nullable Double ph) {
        if (carrier == null) return List.of();
        var shown = new LinkedHashMap<String, double[]>();
        var other = new ArrayList<Row>();
        double chlorine = carrier.kgPerKg("salt") + carrier.kgPerKg("hydrolysable_chloride");
        boolean ptb = carrier.standardDensity() != null && chlorine > 0;
        for (var tag : carrier.tags()) {
            var unit = carrier.water() ? null : UNITS.get(tag.id());
            if (unit == null) {
                if (ptb && tag.id().equals("salt")) continue;
                other.add(new Row("tag." + tag.id(), format(1e6 * tag.kgPerKg(), 1), "mg/kg"));
                continue;
            }
            shown.computeIfAbsent(unit.key(), k -> new double[1])[0] += unit.scale() * tag.kgPerKg();
        }
        var rows = new ArrayList<Row>();
        if (carrier.water() && ph != null) rows.add(new Row("ph", format(ph, 2), ""));
        for (var unit : List.of("sulfur", "nickel", "vanadium", "asphaltenes", "salt", "hydrolysable_chloride", "resins", "acid", "coke_fines", "cracked")) {
            if (unit.equals("salt")) {
                // kg of chlorine per kg of the cut, times its kg per m³ at 60 °F, over the kg of chlorine in one PTB per m³.
                if (ptb) rows.add(new Row("salt", format(chlorine * carrier.standardDensity() / StockContents.CHLORINE_PER_PTB, 1), "PTB"));
                continue;
            }
            var u = UNITS.get(unit);
            var value = shown.get(u.key());
            if (value != null) rows.add(new Row(u.key(), format(value[0], u.decimals()), u.unit()));
        }
        other.sort((a, b) -> a.key().equals("tag.salt") ? -1 : b.key().equals("tag.salt") ? 1 : a.key().compareTo(b.key()));
        rows.addAll(other);
        return List.copyOf(rows);
    }

    /**
     * The hover of {@code component}'s row: its name over its own rows, one line each ("Sulfur  2.10 wt%"); null where it
     * carries no tag. {@code tr} gives a text under {@code gui.icheme.fluid.}.
     */
    public static @Nullable String carrierHint(FluidView.@Nullable Contents contents, String component, String name,
                                               BiFunction<String, Object[], String> tr) {
        if (contents == null) return null;
        var rows = carrierRows(contents.carrier(component), contents.ph());
        if (rows.isEmpty()) return null;
        var lines = new ArrayList<String>();
        lines.add(tr.apply(KEY + "carrier", new Object[]{name}));
        for (var row : rows)
            lines.add(tr.apply(KEY + "carrier.line", new Object[]{tr.apply(KEY + row.key(), new Object[0]), row.value(), row.unit()}).strip());
        return String.join("\n", lines);
    }

    /**
     * A column stream's contents ({@code OperationView.Tagged}, published with the Operation view) as a {@link FluidView.Contents}
     * with its carriers; null for none.
     */
    public static FluidView.@Nullable Contents of(com.wormzjl.icheme.science.plant.column.OperationView.@Nullable Tagged tagged) {
        if (tagged == null) return null;
        var whole = FluidView.Contents.of(tagged.reading());
        if (whole == null) return null;
        var carriers = new ArrayList<FluidView.Contents.Carrier>();
        for (var c : tagged.carriers())
            carriers.add(new FluidView.Contents.Carrier(c.component(), c.tags().stream().map(s -> new FluidView.Contents.Tag(s.id(), s.kgPerKg())).toList(),
                    c.standardDensity() > 0 ? c.standardDensity() : null, c.water()));
        return whole.withCarriers(carriers);
    }

    /** The whole stream's Contents table under its heading, or null for none; each row's hover is its line's. */
    public static @Nullable CompositionTable table(FluidView.@Nullable Contents contents, BiFunction<String, Object[], String> tr) {
        var rows = rows(contents);
        if (rows.isEmpty()) return null;
        var cells = new ArrayList<String[]>();
        var hints = new ArrayList<String>();
        cells.add(new String[]{tr.apply(KEY + "heading", new Object[0]), tr.apply(KEY + "value", new Object[0]), tr.apply(KEY + "unit", new Object[0])});
        hints.add(tr.apply(contents.stated() ? "contents.hint" : "contents.default_hint", new Object[0]));
        for (var row : rows) {
            cells.add(new String[]{tr.apply(KEY + row.key(), new Object[0]), row.value(), row.unit()});
            hints.add(tr.apply(KEY + row.key() + ".hint", new Object[0]));
        }
        return CompositionTable.rows(cells, hints);
    }

    private static void row(List<Row> rows, String key, @Nullable Double value, String unit, int decimals, boolean core) {
        if (value == null || !core && !(value > 0)) return;
        rows.add(new Row(key, format(value, decimals), unit));
    }

    /** A positive value below the shown resolution reads as below it, not as 0. */
    static String format(double value, int decimals) {
        double least = Math.pow(10, -decimals);
        if (value > 0 && value < least) return "<" + String.format(Locale.ROOT, "%." + decimals + "f", least);
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }
}
