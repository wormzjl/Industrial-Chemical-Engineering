package com.wormzjl.icheme.science.pollution;

import com.wormzjl.icheme.science.solute.Speciation;
import com.wormzjl.icheme.science.solute.TagUnits;
import java.util.Map;

/**
 * The water of a chunk column's soil and the solute tags that reach it (batch 2026-12-04-steam-generation, WP12, plan section
 * 3.13; the owner took Q8 A, linear, 2026-12-08). A listed tag that a spill-law source lets out lies on the ground as an
 * inventory entry {@code tag:<id>} in moles, and adds to its column's amount its moles over its reference (the amount's unit,
 * index 1 per column) on the channel named here:
 * <ul>
 * <li>{@code acid_chloride} and {@code caustic}: CORROSIVE, each at the moles that take the natural column to its pH anchor at
 * index {@link #ANCHOR_INDEX}: pH 5.0 (the top of the USDA class "very strongly acid") and pH 9.0 (where "very strongly
 * alkaline" begins); the moles follow from section 3.1a's law ({@link Speciation#acidSidePh(double, double, double, double, double, double, double)})
 * at class load, so a change of Kw, K1, K2 or the background moves them visibly;</li>
 * <li>{@code ammonium}: TOXIC, index 0.1 at the EPA 2013 chronic criterion at pH 8.3 and 25 C, 0.35 mg N/kg;</li>
 * <li>the salts {@code hardness}, {@code dissolved_salts}, {@code salt} and {@code hydrolysable_chloride}: TOXIC, counted as
 * total dissolved solids (the free water's reading: the chlorine of {@code salt} and {@code hydrolysable_chloride} as sodium
 * chloride), index 1 at 10 000 mg/kg (USGS: highly saline).</li>
 * </ul>
 * The natural column holds the intake's moderate water: hardness 110 mg/kg as calcium carbonate (pH 8.32 at 25 C). Its pH
 * reads the column's {@code tag:acid_chloride}, {@code tag:ammonium} (a base: it takes the acid the caustic leaves),
 * {@code tag:caustic} and the background hardness plus {@code tag:hardness}. Pure, no Minecraft type.
 */
public final class SoilWater {
    private SoilWater() {}

    /** The prefix of a tag's inventory entry on the ground; no compound id holds a colon. */
    public static final String TAG_PREFIX = "tag:";
    /** kg/mol of water. */
    public static final double WATER_MOLAR_MASS = 0.01801528;
    /** The water of a column, kg ({@link GroundField#REFERENCE_WATER}): 1.024e6. */
    public static final double WATER_KG = GroundField.REFERENCE_WATER * WATER_MOLAR_MASS;
    /** The soil's temperature, K, and water's ionisation constant there (the {@code water_ionisation} record at 298.15 K). */
    public static final double KELVIN = 298.15, KW = 1e-14;
    /** The natural water's hardness, mg/kg as calcium carbonate (the intake's moderate water, plan 3.1), and its molar mass. */
    public static final double NATURAL_HARDNESS_MG_PER_KG = 110, HARDNESS_MOLAR_MASS = 0.10009;
    /** The natural water's hardness in a column, mol as calcium carbonate: 1125. */
    public static final double NATURAL_HARDNESS_MOLES = NATURAL_HARDNESS_MG_PER_KG * 1e-6 * WATER_KG / HARDNESS_MOLAR_MASS;
    /** The pH anchors of the acid and the caustic, and the index they stand at. */
    public static final double ACID_ANCHOR_PH = 5.0, CAUSTIC_ANCHOR_PH = 9.0, ANCHOR_INDEX = 0.3;
    /** Ammonium at index 1, mg of nitrogen per kg (0.1 at the EPA 2013 chronic criterion, 0.35), and nitrogen's molar mass. */
    public static final double AMMONIUM_MG_N_PER_KG = 3.5, NITROGEN_MOLAR_MASS = 0.014007;
    /** Total dissolved solids at index 1, mg/kg. */
    public static final double TDS_MG_PER_KG = 10_000;
    /** kg of sodium chloride per kg of its chlorine, as the free water's reading counts it ({@link TagUnits#SODIUM_CHLORIDE_PER_CHLORINE}). */
    public static final double SODIUM_CHLORIDE_PER_CHLORINE = TagUnits.SODIUM_CHLORIDE_PER_CHLORINE;

    /** The moles at index 1 per column: of {@code acid_chloride} (7216), {@code caustic} (353) and {@code ammonium} (256). */
    public static final double ACID_REFERENCE = molesTo(ACID_ANCHOR_PH, true) / ANCHOR_INDEX,
            CAUSTIC_REFERENCE = molesTo(CAUSTIC_ANCHOR_PH, false) / ANCHOR_INDEX,
            AMMONIUM_REFERENCE = AMMONIUM_MG_N_PER_KG * 1e-6 * WATER_KG / NITROGEN_MOLAR_MASS;
    /** The kg of total dissolved solids at index 1 per column: 10 238. */
    public static final double TDS_REFERENCE_KG = TDS_MG_PER_KG * 1e-6 * WATER_KG;

    /** A listed tag: its channel, its moles at index 1 (0 for a salt), and its kg of total dissolved solids per kg (0 for none). */
    public record Tag(String id, Channel channel, double referenceMoles, double tdsPerKg) {}

    private static final Map<String, Tag> TAGS = Map.of(
            "acid_chloride", new Tag("acid_chloride", Channel.CORROSIVE, ACID_REFERENCE, 0),
            "caustic", new Tag("caustic", Channel.CORROSIVE, CAUSTIC_REFERENCE, 0),
            "ammonium", new Tag("ammonium", Channel.TOXIC, AMMONIUM_REFERENCE, 0),
            "hardness", new Tag("hardness", Channel.TOXIC, 0, 1),
            "dissolved_salts", new Tag("dissolved_salts", Channel.TOXIC, 0, 1),
            "salt", new Tag("salt", Channel.TOXIC, 0, SODIUM_CHLORIDE_PER_CHLORINE),
            "hydrolysable_chloride", new Tag("hydrolysable_chloride", Channel.TOXIC, 0, SODIUM_CHLORIDE_PER_CHLORINE));

    /** The listed tag {@code id}; null for a tag that does not reach the ground. */
    public static Tag tag(String id) {
        return TAGS.get(id);
    }

    /** The ground's inventory name of tag {@code id}. */
    public static String entry(String id) {
        return TAG_PREFIX + id;
    }

    /** Whether an inventory name is a tag's. */
    public static boolean isTag(String name) {
        return name.startsWith(TAG_PREFIX);
    }

    /**
     * The index a column gains from {@code kg} of listed tag {@code tag} whose record weighs {@code molarMass} kg/mol: its moles
     * over its reference, or its total dissolved solids over {@link #TDS_REFERENCE_KG}. 0 for no amount.
     */
    public static double index(Tag tag, double kg, double molarMass) {
        if (!(kg > 0) || Double.isInfinite(kg)) return 0;
        if (tag.tdsPerKg() > 0) return kg * tag.tdsPerKg() / TDS_REFERENCE_KG;
        return molarMass > 0 ? kg / molarMass / tag.referenceMoles() : 0;
    }

    /**
     * The pH of a column's water at 25 C holding {@code acid} mol of {@code acid_chloride}, {@code ammonium} mol of
     * {@code ammonium}, {@code caustic} mol of {@code caustic} and {@code hardness} mol of {@code hardness} above the natural
     * water's.
     */
    public static double ph(double acid, double ammonium, double caustic, double hardness) {
        double alkalinity = com.wormzjl.icheme.science.aqueous.WaterReader.ALKALINITY_PER_HARDNESS * (NATURAL_HARDNESS_MOLES + Math.max(0, hardness));
        return Speciation.acidSidePh(acid, ammonium, caustic, alkalinity, WATER_KG, KW, KELVIN);
    }

    /** The pH of {@code column} in {@code field}; NaN where it holds none of the four entries the pH reads. */
    public static double ph(GroundField field, long column) {
        double acid = field.moles(column, ACID), ammonium = field.moles(column, AMMONIUM), caustic = field.moles(column, CAUSTIC),
                hardness = field.moles(column, HARDNESS);
        if (!(acid > 0) && !(ammonium > 0) && !(caustic > 0) && !(hardness > 0)) return Double.NaN;
        return ph(acid, ammonium, caustic, hardness);
    }

    private static final String ACID = entry("acid_chloride"), AMMONIUM = entry("ammonium"), CAUSTIC = entry("caustic"), HARDNESS = entry("hardness");

    /** The moles of acid ({@code acid} true) or caustic that take the natural column to {@code target}: bisection, 200 halvings. */
    private static double molesTo(double target, boolean acid) {
        double low = 0, high = 1e6;
        for (int i = 0; i < 200; i++) {
            double mid = (low + high) / 2;
            double ph = acid ? ph(mid, 0, 0, 0) : ph(0, 0, mid, 0);
            if ((ph > target) == acid) low = mid; else high = mid;
        }
        return (low + high) / 2;
    }
}
