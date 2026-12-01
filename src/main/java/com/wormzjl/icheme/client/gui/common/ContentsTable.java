package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.solute.TagUnits;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import org.jetbrains.annotations.Nullable;

/**
 * A stream's Contents under its composition (batch 2026-11-16-solute-reaction-system, the owner's 2026-11-22 pick: "show the
 * whole stream content below the composition"), and one carrier's own tags on its row's hover ("when mouse-over a
 * pseudocomponent, show its specific tags"). The whole stream's rows are the vessel's Contents rows ({@link FluidView.Contents}):
 * sulfur, nickel, vanadium, asphaltenes and salt where it holds an oil, the hydrolysable chloride under the salt, then resins,
 * the acid number, coke fines and the cracked share (these four and the hydrolysable chloride only above 0), the free water's
 * pH last where it holds free water. A carrier's rows read each of its
 * tags on that carrier alone, in its Contents row's unit (sulfur wt% of the cut, nickel mg/kg of the cut, salt mg of sodium
 * chloride per kg of the cut); a tag with no Contents row in mg/kg of the carrier, the water's pH first. Every unit is
 * {@link TagUnits}'. Minecraft-free.
 */
public final class ContentsTable {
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
        row(rows, TagUnits.SULFUR, c.sulfur(), true);
        row(rows, TagUnits.NICKEL, c.nickel(), true);
        row(rows, TagUnits.VANADIUM, c.vanadium(), true);
        row(rows, TagUnits.ASPHALTENES, c.asphaltenes(), true);
        row(rows, TagUnits.SALT, c.salt(), true);
        row(rows, TagUnits.HYDROLYSABLE, c.hydrolysableChloride(), false);
        row(rows, TagUnits.RESINS, c.resins(), false);
        row(rows, TagUnits.ACID, c.acidNumber(), false);
        row(rows, TagUnits.FINES, c.cokeFines(), false);
        row(rows, TagUnits.CRACKED, c.cracked(), false);
        row(rows, TagUnits.PH, c.ph(), true);
        return List.copyOf(rows);
    }

    /**
     * {@code carrier}'s own rows, in the order of the whole stream's rows, then the tags with no Contents row by id: each row's
     * key under {@code contents_} (a tag with no row: {@code contents_tag.<id>}), its value on the carrier and its unit. A cut's
     * salt reads mg of sodium chloride per kg of the cut (its salt and hydrolysable chloride, as the whole stream's row counts
     * both), with the hydrolysable chloride beside it; the water leads with the free water's pH ({@code ph}, null for none) and
     * reads its dissolved tags in mg/kg of water.
     */
    public static List<Row> carrierRows(FluidView.Contents.@Nullable Carrier carrier, @Nullable Double ph) {
        if (carrier == null) return List.of();
        var shown = new LinkedHashMap<TagUnits.Unit, double[]>();
        var other = new ArrayList<Row>();
        for (var tag : carrier.tags()) {
            var unit = carrier.water() ? TagUnits.other(tag.id()) : TagUnits.of(tag.id());
            // The salt row counts the hydrolysable chloride's chlorine too, on the same kg of the cut.
            if (unit == TagUnits.HYDROLYSABLE) shown.computeIfAbsent(TagUnits.SALT, k -> new double[1])[0] += tag.kgPerKg();
            if (!TagUnits.ROWS.contains(unit)) other.add(new Row(unit.key(), format(unit.shown(tag.kgPerKg()), unit.decimals()), unit.unit()));
            else shown.computeIfAbsent(unit, k -> new double[1])[0] += tag.kgPerKg();
        }
        var rows = new ArrayList<Row>();
        if (carrier.water() && ph != null) rows.add(new Row(TagUnits.PH.key(), format(ph, TagUnits.PH.decimals()), TagUnits.PH.unit()));
        for (var unit : TagUnits.ROWS) {
            var value = shown.get(unit);
            if (value != null) rows.add(new Row(unit.key(), format(unit.shown(value[0]), unit.decimals()), unit.unit()));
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
            carriers.add(new FluidView.Contents.Carrier(c.component(), c.tags().stream().map(s -> new FluidView.Contents.Tag(s.id(), s.kgPerKg())).toList(), c.water()));
        return whole.withCarriers(carriers);
    }

    /** The whole stream's Contents table under its heading, or null for none; each row's hover is its line's. */
    public static @Nullable CompositionTable table(FluidView.@Nullable Contents contents, BiFunction<String, Object[], String> tr) {
        var rows = rows(contents);
        if (rows.isEmpty()) return null;
        var cells = new ArrayList<String[]>();
        var hints = new ArrayList<String>();
        cells.add(new String[]{tr.apply(KEY + "heading", new Object[0]), tr.apply(KEY + "value", new Object[0]), tr.apply(KEY + "unit", new Object[0])});
        hints.add(tr.apply(contents.stated() ? "contents.hint" : "contents.default_hint", new Object[0]) + "\n" + tr.apply("contents.fold.hint", new Object[0]));
        for (var row : rows) {
            cells.add(new String[]{tr.apply(KEY + row.key(), new Object[0]), row.value(), row.unit()});
            hints.add(tr.apply(KEY + row.key() + ".hint", new Object[0]));
        }
        return CompositionTable.rows(cells, hints);
    }

    private static void row(List<Row> rows, TagUnits.Unit unit, @Nullable Double value, boolean core) {
        if (value == null || !core && !(value > 0)) return;
        rows.add(new Row(unit.key(), format(value, unit.decimals()), unit.unit()));
    }

    /** A positive value below the shown resolution reads as below it, not as 0. */
    static String format(double value, int decimals) {
        double least = Math.pow(10, -decimals);
        if (value > 0 && value < least) return "<" + String.format(Locale.ROOT, "%." + decimals + "f", least);
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }
}
