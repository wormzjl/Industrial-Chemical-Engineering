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
 * pseudocomponent, show its specific tags"). The whole stream's rows are the vessel's Contents rows ({@link FluidView.Contents})
 * in two groups (the owner's 2026-12-07 pick, batch 2026-12-07-contents-readings), each under its heading row where it has a
 * row. Oil, per kg of oil: sulfur, nitrogen, nickel, vanadium, asphaltenes and salt, the hydrolysable chloride under the salt, then
 * resins, the acid number, coke fines and the cracked share (these four and the hydrolysable chloride only above 0), its H/C ratio last. Free
 * water, per kg of that water: salt, hardness, dissolved salts, total dissolved solids and conductivity (batch
 * 2026-12-04-steam-generation, WP1), hydrogen chloride, ammonia and caustic (all but the salt only above 0), the pH last, a
 * result of them. A carrier's rows read each of its tags on that carrier alone, in its Contents row's unit (sulfur wt% of the cut,
 * nickel mg/kg of the cut, salt mg of sodium chloride per kg of the cut); a tag with no Contents row in mg/kg of the carrier;
 * the water leads with the free water's rows. Every unit is {@link TagUnits}'. Minecraft-free.
 */
public final class ContentsTable {
    /** Text keys under {@code gui.icheme.fluid.}. */
    static final String KEY = "contents_";

    private ContentsTable() {
    }

    /** The heading rows' keys under {@code contents_}: the oil's group and the free water's. */
    public static final String OIL = "group.oil", WATER = "group.water";

    /**
     * One row: its text key under {@code gui.icheme.fluid.contents_} (its hover's with {@code .hint}), its value as shown and its
     * unit (the pH none); a group's heading row ({@code heading}) has neither.
     */
    public record Row(String key, String value, String unit, boolean heading) {
        public Row(String key, String value, String unit) {
            this(key, value, unit, false);
        }

        /** The heading row of the group {@code key} ({@link #OIL}, {@link #WATER}). */
        public static Row heading(String key) {
            return new Row(key, "", "", true);
        }
    }

    /** The whole stream's rows of {@code c}, each group under its heading row where it has a row; empty for none. */
    public static List<Row> rows(FluidView.@Nullable Contents c) {
        if (c == null) return List.of();
        var oil = new ArrayList<Row>();
        row(oil, TagUnits.SULFUR, c.sulfur(), true);
        row(oil, TagUnits.NITROGEN, c.nitrogen(), true);
        row(oil, TagUnits.NICKEL, c.nickel(), true);
        row(oil, TagUnits.VANADIUM, c.vanadium(), true);
        row(oil, TagUnits.ASPHALTENES, c.asphaltenes(), true);
        row(oil, TagUnits.SALT, c.salt(), true);
        row(oil, TagUnits.HYDROLYSABLE, c.hydrolysableChloride(), false);
        row(oil, TagUnits.RESINS, c.resins(), false);
        row(oil, TagUnits.ACID, c.acidNumber(), false);
        row(oil, TagUnits.FINES, c.cokeFines(), false);
        row(oil, TagUnits.CRACKED, c.cracked(), false);
        row(oil, TagUnits.HYDROGEN_CARBON, c.hydrogenCarbon(), false);
        var water = waterRows(c);
        var rows = new ArrayList<Row>();
        if (!oil.isEmpty()) { rows.add(Row.heading(OIL)); rows.addAll(oil); }
        if (!water.isEmpty()) { rows.add(Row.heading(WATER)); rows.addAll(water); }
        return List.copyOf(rows);
    }

    /**
     * The free water's rows of {@code c}: salt and the pH whenever they are numbers; hardness, dissolved salts, total dissolved
     * solids, conductivity, hydrogen chloride, ammonia and caustic above 0.
     */
    static List<Row> waterRows(FluidView.@Nullable Contents c) {
        if (c == null) return List.of();
        var rows = new ArrayList<Row>();
        row(rows, TagUnits.WATER_SALT, c.waterSalt(), true);
        row(rows, TagUnits.WATER_HARDNESS, c.waterHardness(), false);
        row(rows, TagUnits.WATER_DISSOLVED_SALTS, c.waterDissolvedSalts(), false);
        row(rows, TagUnits.WATER_TDS, c.waterTds(), false);
        row(rows, TagUnits.WATER_CONDUCTIVITY, c.waterConductivity(), false);
        row(rows, TagUnits.WATER_ACID, c.waterAcid(), false);
        row(rows, TagUnits.WATER_BASE, c.waterBase(), false);
        row(rows, TagUnits.WATER_CAUSTIC, c.waterCaustic(), false);
        row(rows, TagUnits.PH, c.ph(), true);
        return rows;
    }

    /** The water's tags its free water's rows show (salt as sodium chloride with the hydrolysable chloride, the caustic, the hardness and the dissolved salts): no line of their own on its hover. */
    private static final java.util.Set<String> WATER_ROWS = java.util.Set.of("salt", "hydrolysable_chloride", "caustic", "hardness", "dissolved_salts");

    /**
     * {@code carrier}'s own rows, in the order of the whole stream's rows, then the tags with no Contents row by id: each row's
     * key under {@code contents_} (a tag with no row: {@code contents_tag.<id>}), its value on the carrier and its unit. A cut's
     * salt reads mg of sodium chloride per kg of the cut (its salt and hydrolysable chloride, as the whole stream's row counts
     * both), with the hydrolysable chloride beside it. The water leads with the free water's rows of {@code whole} (the whole
     * stream's contents; null for none): salt, hydrogen chloride, ammonia, caustic and the pH; then its other dissolved tags in
     * mg/kg of water.
     */
    public static List<Row> carrierRows(FluidView.Contents.@Nullable Carrier carrier, FluidView.@Nullable Contents whole) {
        if (carrier == null) return List.of();
        var shown = new LinkedHashMap<TagUnits.Unit, double[]>();
        var other = new ArrayList<Row>();
        for (var tag : carrier.tags()) {
            if (carrier.water() && WATER_ROWS.contains(tag.id())) continue;
            var unit = carrier.water() ? TagUnits.other(tag.id()) : TagUnits.of(tag.id());
            // The salt row counts the hydrolysable chloride's chlorine too, on the same kg of the cut.
            if (unit == TagUnits.HYDROLYSABLE) shown.computeIfAbsent(TagUnits.SALT, k -> new double[1])[0] += tag.kgPerKg();
            if (!TagUnits.ROWS.contains(unit)) other.add(new Row(unit.key(), format(unit.shown(tag.kgPerKg()), unit.decimals()), unit.unit()));
            else shown.computeIfAbsent(unit, k -> new double[1])[0] += tag.kgPerKg();
        }
        var rows = new ArrayList<Row>();
        if (carrier.water()) rows.addAll(waterRows(whole));
        for (var unit : TagUnits.ROWS) {
            var value = shown.get(unit);
            if (value != null) rows.add(new Row(unit.key(), format(unit.shown(value[0]), unit.decimals()), unit.unit()));
        }
        other.sort((a, b) -> a.key().compareTo(b.key()));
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
        var rows = carrierRows(contents.carrier(component), contents);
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

    /**
     * The whole stream's Contents table under its heading, or null for none; each row's hover is its line's. A group's heading
     * row is the table's group row ({@link CompositionTable#rows(List, List, boolean[])}): its name alone, its hover the group's.
     */
    public static @Nullable CompositionTable table(FluidView.@Nullable Contents contents, BiFunction<String, Object[], String> tr) {
        var rows = rows(contents);
        if (rows.isEmpty()) return null;
        var cells = new ArrayList<String[]>();
        var hints = new ArrayList<String>();
        var groups = new boolean[rows.size() + 1];
        cells.add(new String[]{tr.apply(KEY + "heading", new Object[0]), tr.apply(KEY + "value", new Object[0]), tr.apply(KEY + "unit", new Object[0])});
        hints.add(tr.apply(contents.stated() ? "contents.hint" : "contents.default_hint", new Object[0]) + "\n" + tr.apply("contents.fold.hint", new Object[0]));
        for (var row : rows) {
            groups[cells.size()] = row.heading();
            cells.add(new String[]{tr.apply(KEY + row.key(), new Object[0]), row.value(), row.unit()});
            hints.add(tr.apply(KEY + row.key() + ".hint", new Object[0]));
        }
        return CompositionTable.rows(cells, hints, groups);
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
