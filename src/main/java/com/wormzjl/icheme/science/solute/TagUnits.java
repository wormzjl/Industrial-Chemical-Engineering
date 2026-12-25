package com.wormzjl.icheme.science.solute;

import java.util.List;
import java.util.Map;

/**
 * Each tag's shown unit and its conversion from kg of tag per kg of its carrier, in one place (batch
 * 2026-11-16-solute-reaction-system, the owner, 2026-11-22: "try keep the tag's displayed unit unform when you can", and no
 * imperial units). The stock readings ({@link StockContents#of}), the Contents table and a carrier's hover, the crude's
 * entries, the desalter's meters and the column pages all read it. Sulfur, nitrogen, asphaltenes, resins and the cracked
 * share read wt%; nickel, vanadium, the hydrolysable chloride (as Cl), coke fines and every tag with no row of its own read
 * mg/kg; salt reads mg of sodium chloride per kg (the chlorine of the salt and the hydrolysable chloride, times
 * {@link #SODIUM_CHLORIDE_PER_CHLORINE}); the acid number reads mg KOH per g; the free water's conductivity reads µS/cm. No
 * Minecraft class.
 */
public final class TagUnits {
    /** kg of sodium chloride per kg of its chlorine: 58.443 / 35.453 (the molar masses of NaCl and Cl, plan 5.1). */
    public static final double SODIUM_CHLORIDE_PER_CHLORINE = 58.443 / 35.453;
    /** The acid number's shown unit, mg of KOH per g of oil: "mg/g" keeps the table in three columns at the smallest window; its hover names the KOH. */
    public static final String ACID_UNIT = "mg/g";

    /** One row's unit: its text key under {@code gui.icheme.fluid.contents_}, its unit, its scale from kg per kg and its shown decimals. */
    public record Unit(String key, String unit, double scale, int decimals) {
        /** {@code kgPerKg} in this unit. */
        public double shown(double kgPerKg) {
            return scale * kgPerKg;
        }
    }

    public static final Unit SULFUR = new Unit("sulfur", "wt%", 100, 2);
    public static final Unit NITROGEN = new Unit("tag.nitrogen", "wt%", 100, 2);
    public static final Unit NICKEL = new Unit("nickel", "mg/kg", 1e6, 1);
    public static final Unit VANADIUM = new Unit("vanadium", "mg/kg", 1e6, 1);
    public static final Unit ASPHALTENES = new Unit("asphaltenes", "wt%", 100, 2);
    /** Salt: kg of chlorine per kg of oil to mg of sodium chloride per kg. */
    public static final Unit SALT = new Unit("salt", "mg/kg", 1e6 * SODIUM_CHLORIDE_PER_CHLORINE, 1);
    public static final Unit HYDROLYSABLE = new Unit("hydrolysable", "mg/kg", 1e6, 1);
    public static final Unit RESINS = new Unit("resins", "wt%", 100, 2);
    /** kg of KOH per kg of oil is g per g; mg KOH per g is 1000 times it. */
    public static final Unit ACID = new Unit("acid", ACID_UNIT, 1e3, 2);
    public static final Unit FINES = new Unit("fines", "mg/kg", 1e6, 1);
    public static final Unit CRACKED = new Unit("cracked", "wt%", 100, 2);
    /** The oil's hydrogen atoms per carbon atom, a plain number. */
    public static final Unit HYDROGEN_CARBON = new Unit("hydrogen_carbon", "", 1, 2);
    public static final Unit PH = new Unit("ph", "", 1, 2);
    /**
     * The free water's rows, mg per kg of the free water (batch 2026-12-07-contents-readings): its salt as sodium chloride, the
     * hydrogen chloride, the ammonia and the caustic it holds. {@link StockContents#of} gives them in mg/kg (scale 1e6 from kg
     * per kg); the table shows them as they come.
     */
    public static final Unit WATER_SALT = new Unit("water_salt", "mg/kg", 1e6, 1);
    public static final Unit WATER_ACID = new Unit("water_acid", "mg/kg", 1e6, 1);
    public static final Unit WATER_BASE = new Unit("water_base", "mg/kg", 1e6, 1);
    public static final Unit WATER_CAUSTIC = new Unit("water_caustic", "mg/kg", 1e6, 1);
    /**
     * The free water's hardness (as calcium carbonate), its neutral dissolved salts (as sodium chloride) and its total dissolved
     * solids, mg per kg of the free water (batch 2026-12-04-steam-generation, WP1, plan 3.1): the total is the hardness, the
     * dissolved salts and the salt row (the chlorine of {@code salt} and {@code hydrolysable_chloride} as sodium chloride).
     */
    public static final Unit WATER_HARDNESS = new Unit("water_hardness", "mg/kg", 1e6, 1);
    public static final Unit WATER_DISSOLVED_SALTS = new Unit("water_dissolved_salts", "mg/kg", 1e6, 1);
    public static final Unit WATER_TDS = new Unit("water_tds", "mg/kg", 1e6, 1);
    /** µS/cm per mg/kg of total dissolved solids: 1/0.7, the usual factor for natural water (plan 3.1). Display only. */
    public static final double CONDUCTIVITY_PER_TDS = 1 / .7;
    /** The free water's conductivity from its total dissolved solids, µS/cm. */
    public static final Unit WATER_CONDUCTIVITY = new Unit("water_conductivity", "µS/cm", 1e6 * CONDUCTIVITY_PER_TDS, 0);

    /** The rows of an oil's Contents, in their order (salt counts the hydrolysable chloride's chlorine too). */
    public static final List<Unit> ROWS = List.of(SULFUR, NITROGEN, NICKEL, VANADIUM, ASPHALTENES, SALT, HYDROLYSABLE, RESINS, ACID, FINES, CRACKED);

    /** The unit of each tag with a row of its own, by tag id; the cracked share counts what a hot coil cracked and paid the heat of too. */
    private static final Map<String, Unit> BY_TAG = Map.ofEntries(Map.entry("sulfur", SULFUR), Map.entry("nitrogen", NITROGEN),
            Map.entry("nickel", NICKEL), Map.entry("vanadium", VANADIUM), Map.entry("asphaltenes", ASPHALTENES), Map.entry("salt", SALT),
            Map.entry("hydrolysable_chloride", HYDROLYSABLE), Map.entry("resins", RESINS), Map.entry("acid", ACID),
            Map.entry("coke_fines", FINES), Map.entry("cracked", CRACKED), Map.entry("cracked_paid", CRACKED));

    private TagUnits() {
    }

    /** {@code tag}'s unit on an oil; a tag with no row of its own reads mg/kg under {@code contents_tag.<id>}. */
    public static Unit of(String tag) {
        var unit = BY_TAG.get(tag);
        return unit != null ? unit : other(tag);
    }

    /** A tag's unit in mg/kg of its carrier under {@code contents_tag.<id>}: every tag with no row, and every tag dissolved in the water. */
    public static Unit other(String tag) {
        return new Unit("tag." + tag, "mg/kg", 1e6, 1);
    }

    /** Salt as its row reads it: {@code chlorine} kg on {@code kg} kg of oil in mg of sodium chloride per kg; NaN for no oil. */
    public static double salt(double chlorine, double kg) {
        return kg > 0 && Double.isFinite(kg) ? SALT.scale() * chlorine / kg : Double.NaN;
    }
}
